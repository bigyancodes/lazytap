using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text.Json;

namespace LazyTap.Agent;

/// <summary>
/// Watches what's playing, the volume and the brightness (every 0.5 s, or right after a command),
/// and keeps a JSON snapshot that's pushed to connected phones.
/// </summary>
internal sealed class StateMonitor
{
    private const int PollMs = 500;
    private const int BrightnessEveryNPolls = 6;   // WMI is slow; ~every 3 s
    private const long PositionJumpMs = 1500;     // a seek or skip, not normal playback

    private readonly SemaphoreSlim _wake = new(0, 1);
    private readonly object _gate = new();

    // Published snapshot (guarded by _gate)
    private int _version;
    private string _json = "{}";
    private string? _artId;
    private byte[]? _art;

    // Poll-loop bookkeeping (only touched by the loop)
    private string? _artKey;
    private bool _hdCovers = AgentSettings.HdCovers;
    private string? _publishedArtKey;   // guarded by _gate: which song the published artwork is for
    private string _comparable = "";
    private long _lastPositionMs;
    private long _lastPositionAt;
    private bool _lastPlaying;
    private bool _brightnessSupported;
    private int _brightness;
    private int _tick;
    private bool _warned;

    public MediaService Media { get; } = new();

    /// <summary>"Sleep / shut down in N minutes" set from the phone.</summary>
    public PowerTimer SleepTimer { get; } = new();

    public StateMonitor() => SleepTimer.Changed += Wake;

    private void SetArtLocked(byte[]? art)
    {
        _art = art;
        _artId = art is null ? null : Convert.ToHexString(SHA256.HashData(art))[..12];
    }

    public (int Version, string Json, string? ArtId, byte[]? Art) Snapshot()
    {
        lock (_gate) return (_version, _json, _artId, _art);
    }

    /// <summary>Refresh now instead of waiting for the next tick (called after every command).</summary>
    public void Wake()
    {
        try
        {
            _wake.Release();
        }
        catch (SemaphoreFullException)
        {
            // Already scheduled.
        }
    }

    public async Task RunAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try
            {
                await PollAsync();
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            {
                if (!_warned)
                {
                    _warned = true;
                    Log.Warn($"Couldn't read media/volume state: {ex.Message}");
                }
            }

            try
            {
                await _wake.WaitAsync(PollMs, ct);
            }
            catch (OperationCanceledException)
            {
                break;
            }
        }
    }

    private async Task PollAsync()
    {
        MediaSnapshot? media = null;
        try
        {
            media = await Media.GetAsync();
        }
        catch (Exception ex) when (ex is COMException or InvalidOperationException)
        {
            // Media app closed mid-read; try again next tick.
        }

        var audio = AudioService.Get();

        if (_tick++ % BrightnessEveryNPolls == 0)
        {
            var level = BrightnessService.Get();
            _brightnessSupported = level is not null;
            _brightness = level ?? 0;
        }

        // Switching "Sharper album covers" on or off reloads the current cover.
        if (AgentSettings.HdCovers != _hdCovers)
        {
            _hdCovers = AgentSettings.HdCovers;
            _artKey = null;
        }

        // Artwork: only re-read when the track changes.
        if (media?.ArtKey != _artKey)
        {
            _artKey = media?.ArtKey;
            byte[]? art = null;
            if (media is not null)
            {
                try
                {
                    art = await Media.GetArtworkJpegAsync();
                }
                catch (Exception ex) when (ex is COMException or InvalidOperationException or ArgumentException or IOException)
                {
                    art = null;
                }
            }
            lock (_gate)
            {
                _publishedArtKey = _artKey;
                SetArtLocked(art);
            }

            // Optional: fetch a sharper cover in the background, then swap it in if the song hasn't changed.
            if (_hdCovers && media is not null)
            {
                var forKey = _artKey;
                var (title, artist, album) = (media.Title, media.Artist, media.Album);
                _ = Task.Run(async () =>
                {
                    var hd = await CoverLookup.FindAsync(title, artist, album);
                    if (hd is null) return;
                    lock (_gate)
                    {
                        if (_publishedArtKey != forKey) return; // a newer song is playing now
                        SetArtLocked(hd);
                    }
                    Wake();
                });
            }
        }

        string? artId;
        lock (_gate) artId = _artId;

        var mediaJson = media is null
            ? null
            : new
            {
                app = media.App,
                title = media.Title,
                artist = media.Artist,
                album = media.Album,
                status = media.Status,
                positionMs = media.PositionMs,
                durationMs = media.DurationMs,
                canSeek = media.CanSeek,
                canNext = media.CanNext,
                canPrev = media.CanPrev,
                artId,
            };
        var volumeJson = audio is null ? null : new { level = audio.Value.Level, muted = audio.Value.Muted };
        var brightnessJson = new { supported = _brightnessSupported, level = _brightness };
        var timer = SleepTimer.Current;
        // Absolute time (Unix ms), so every phone can count down on its own.
        var timerJson = timer is null
            ? null
            : new { action = timer.Value.Action, endsAtMs = timer.Value.EndsAt.ToUnixTimeMilliseconds() };

        var json = JsonSerializer.Serialize(new
        {
            media = mediaJson,
            volume = volumeJson,
            brightness = brightnessJson,
            timer = timerJson,
        });

        // Normal playback moves the position every tick; the phone animates that itself.
        // So only publish when something else changed, or the position jumped (seek / new track).
        var comparable = JsonSerializer.Serialize(new
        {
            media = media is null ? null : media with { PositionMs = 0 },
            artId,
            volume = volumeJson,
            brightness = brightnessJson,
            timer = timerJson,
        });
        var now = Environment.TickCount64;
        var jumped = false;
        if (media is not null)
        {
            var predicted = _lastPositionMs + (_lastPlaying ? now - _lastPositionAt : 0);
            jumped = Math.Abs(media.PositionMs - predicted) > PositionJumpMs;
        }

        if (comparable == _comparable && !jumped) return;

        _comparable = comparable;
        _lastPositionMs = media?.PositionMs ?? 0;
        _lastPositionAt = now;
        _lastPlaying = media?.Status == "playing";
        lock (_gate)
        {
            _json = json;
            _version++;
        }
    }
}
