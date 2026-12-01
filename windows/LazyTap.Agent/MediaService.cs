using System.Drawing.Imaging;
using System.Runtime.InteropServices;
using Windows.Media.Control;

namespace LazyTap.Agent;

/// <summary>What's playing right now, as Windows sees it.</summary>
internal sealed record MediaSnapshot(
    string App,
    string Title,
    string Artist,
    string Album,
    string Status,      // "playing" | "paused" | "stopped"
    long PositionMs,
    long DurationMs,
    bool CanSeek,
    bool CanNext,
    bool CanPrev,
    string ArtKey);     // changes when the track changes

/// <summary>
/// Talks to Windows' System Media Transport Controls (the media pop-up you see when you press
/// a volume key). Works with Spotify, browsers (YouTube, Netflix…), Media Player, VLC 4 and more.
/// </summary>
internal sealed class MediaService
{
    private const int ArtworkMaxSize = 320;
    private GlobalSystemMediaTransportControlsSessionManager? _manager;

    private async Task<GlobalSystemMediaTransportControlsSession?> SessionAsync()
    {
        _manager ??= await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
        return _manager.GetCurrentSession();
    }

    public async Task<MediaSnapshot?> GetAsync()
    {
        var session = await SessionAsync();
        if (session is null) return null;

        var props = await session.TryGetMediaPropertiesAsync();
        var playback = session.GetPlaybackInfo();
        var timeline = session.GetTimelineProperties();

        var status = playback.PlaybackStatus switch
        {
            GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing => "playing",
            GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused => "paused",
            _ => "stopped",
        };

        var duration = timeline.EndTime - timeline.StartTime;
        var position = timeline.Position - timeline.StartTime;

        // Many apps only report the position now and then, so estimate it while playing.
        if (status == "playing")
        {
            var sinceUpdate = DateTimeOffset.Now - timeline.LastUpdatedTime;
            if (sinceUpdate > TimeSpan.Zero && sinceUpdate < TimeSpan.FromHours(6)) position += sinceUpdate;
        }
        if (position < TimeSpan.Zero) position = TimeSpan.Zero;
        if (duration > TimeSpan.Zero && position > duration) position = duration;

        var controls = playback.Controls;
        var title = props?.Title ?? "";
        var artist = props?.Artist ?? "";
        var album = props?.AlbumTitle ?? "";

        return new MediaSnapshot(
            App: FriendlyAppName(session.SourceAppUserModelId ?? ""),
            Title: title,
            Artist: artist,
            Album: album,
            Status: status,
            PositionMs: (long)position.TotalMilliseconds,
            DurationMs: duration > TimeSpan.Zero ? (long)duration.TotalMilliseconds : 0,
            CanSeek: controls.IsPlaybackPositionEnabled && duration > TimeSpan.Zero,
            CanNext: controls.IsNextEnabled,
            CanPrev: controls.IsPreviousEnabled,
            ArtKey: $"{session.SourceAppUserModelId}|{title}|{artist}|{album}");
    }

    /// <summary>Album art / video thumbnail as a small JPEG, or null if the app doesn't provide one.</summary>
    public async Task<byte[]?> GetArtworkJpegAsync()
    {
        var session = await SessionAsync();
        if (session is null) return null;
        var props = await session.TryGetMediaPropertiesAsync();
        if (props?.Thumbnail is null) return null;

        using var winStream = await props.Thumbnail.OpenReadAsync();
        using var input = winStream.AsStreamForRead();
        using var buffer = new MemoryStream();
        await input.CopyToAsync(buffer);
        if (buffer.Length == 0) return null;
        buffer.Position = 0;

        using var image = Image.FromStream(buffer);
        var scale = Math.Min(1.0, (double)ArtworkMaxSize / Math.Max(image.Width, image.Height));
        var size = new Size(Math.Max(1, (int)(image.Width * scale)), Math.Max(1, (int)(image.Height * scale)));
        using var resized = new Bitmap(image, size);
        using var output = new MemoryStream();
        resized.Save(output, ImageFormat.Jpeg);
        return output.ToArray();
    }

    /// <summary>PLAYPAUSE / NEXT / PREV / STOP. False if there's no media app or it refused.</summary>
    public async Task<bool> TryCommandAsync(string action)
    {
        try
        {
            var session = await SessionAsync();
            if (session is null) return false;
            return action switch
            {
                "PLAYPAUSE" => await session.TryTogglePlayPauseAsync(),
                "NEXT" => await session.TrySkipNextAsync(),
                "PREV" => await session.TrySkipPreviousAsync(),
                "STOP" => await session.TryStopAsync(),
                _ => false,
            };
        }
        catch (Exception ex) when (ex is COMException or InvalidOperationException)
        {
            return false;
        }
    }

    /// <summary>Jumps to an absolute position.</summary>
    public async Task<bool> TrySeekAsync(TimeSpan to)
    {
        try
        {
            var session = await SessionAsync();
            if (session is null) return false;
            var timeline = session.GetTimelineProperties();
            var duration = timeline.EndTime - timeline.StartTime;
            if (to < TimeSpan.Zero) to = TimeSpan.Zero;
            if (duration > TimeSpan.Zero && to > duration) to = duration;
            return await session.TryChangePlaybackPositionAsync((timeline.StartTime + to).Ticks);
        }
        catch (Exception ex) when (ex is COMException or InvalidOperationException)
        {
            return false;
        }
    }

    /// <summary>Jumps forward/back by <paramref name="delta"/>. False if the app can't seek.</summary>
    public async Task<bool> TrySeekByAsync(TimeSpan delta)
    {
        MediaSnapshot? now;
        try
        {
            now = await GetAsync();
        }
        catch (Exception ex) when (ex is COMException or InvalidOperationException)
        {
            return false;
        }
        if (now is null || !now.CanSeek) return false;
        return await TrySeekAsync(TimeSpan.FromMilliseconds(now.PositionMs) + delta);
    }

    private static string FriendlyAppName(string appId)
    {
        var id = appId.ToLowerInvariant();
        if (id.Contains("spotify")) return "Spotify";
        if (id.Contains("chrome")) return "Chrome";
        if (id.Contains("msedge") || id.Contains("microsoftedge")) return "Edge";
        if (id.Contains("firefox") || id.Contains("308046b0af4a39cb")) return "Firefox";
        if (id.Contains("brave")) return "Brave";
        if (id.Contains("opera")) return "Opera";
        if (id.Contains("zunemusic")) return "Media Player";
        if (id.Contains("zunevideo")) return "Movies & TV";
        if (id.Contains("vlc")) return "VLC";

        var name = appId;
        var bang = name.IndexOf('!');
        if (bang > 0) name = name[..bang];
        if (name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) name = name[..^4];
        return name.Length is > 0 and <= 40 ? name : "Media";
    }
}
