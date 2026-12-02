using System.ComponentModel;
using System.Diagnostics;
using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;
using NAudio.CoreAudioApi.Interfaces;

namespace LazyTap.Agent;

/// <summary>
/// Per-app volume, like the Windows volume mixer. One entry per app even if it plays several
/// streams (Chrome tabs…); the id is the app's process name, e.g. "spotify".
/// </summary>
internal static class MixerService
{
    public sealed record AppVolume(string Id, string Name, int Level, bool Muted, bool Active);

    private static readonly object Gate = new();
    private static readonly Dictionary<int, (string Id, string Name)> Known = new();
    private static MMDeviceEnumerator? _enumerator;

    /// <summary>Apps that currently have audio, playing ones first.</summary>
    public static List<AppVolume> List()
    {
        var apps = new Dictionary<string, AppVolume>();
        ForEachSession((session, id, name) =>
        {
            var volume = session.SimpleAudioVolume;
            var level = (int)Math.Round(volume.Volume * 100);
            var active = session.State == AudioSessionState.AudioSessionStateActive;
            apps[id] = apps.TryGetValue(id, out var seen)
                ? seen with { Level = Math.Max(seen.Level, level), Muted = seen.Muted && volume.Mute, Active = seen.Active || active }
                : new AppVolume(id, name, level, volume.Mute, active);
        });
        return apps.Values
            .OrderByDescending(a => a.Active)
            .ThenBy(a => a.Id == "system" ? 1 : 0)
            .ThenBy(a => a.Name, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    /// <summary>0–100 for every stream of the app. Raising the volume also un-mutes it.</summary>
    public static void SetLevel(string id, int percent)
    {
        var scalar = Math.Clamp(percent, 0, 100) / 100f;
        ForEachSession((session, sessionId, _) =>
        {
            if (sessionId != id) return;
            session.SimpleAudioVolume.Volume = scalar;
            if (scalar > 0 && session.SimpleAudioVolume.Mute) session.SimpleAudioVolume.Mute = false;
        });
    }

    public static void SetMute(string id, bool muted)
    {
        ForEachSession((session, sessionId, _) =>
        {
            if (sessionId == id) session.SimpleAudioVolume.Mute = muted;
        });
    }

    private static void ForEachSession(Action<AudioSessionControl, string, string> action)
    {
        lock (Gate)
        {
            try
            {
                _enumerator ??= new MMDeviceEnumerator();
                if (!_enumerator.HasDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia)) return;
                using var device = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
                var manager = device.AudioSessionManager;
                manager.RefreshSessions();
                var sessions = manager.Sessions;
                for (var i = 0; i < sessions.Count; i++)
                {
                    var session = sessions[i];
                    if (session.State == AudioSessionState.AudioSessionStateExpired) continue;
                    var (id, name) = Identify(session);
                    action(session, id, name);
                }
            }
            catch (COMException ex)
            {
                Log.Warn($"Volume mixer: {ex.Message}");
            }
        }
    }

    private static (string Id, string Name) Identify(AudioSessionControl session)
    {
        if (session.IsSystemSoundsSession) return ("system", "System sounds");

        var pid = (int)session.GetProcessID;
        if (Known.TryGetValue(pid, out var known)) return known;

        (string Id, string Name) result;
        try
        {
            using var process = Process.GetProcessById(pid);
            result = (process.ProcessName.ToLowerInvariant().Replace(' ', '_'), FriendlyName(process));
        }
        catch (Exception ex) when (ex is ArgumentException or InvalidOperationException or Win32Exception)
        {
            var display = session.DisplayName;
            result = ($"pid{pid}", string.IsNullOrWhiteSpace(display) ? "App" : display);
        }
        if (Known.Count > 500) Known.Clear();
        Known[pid] = result;
        return result;
    }

    /// <summary>"Spotify", "Google Chrome"… from the exe's description, else its file name.</summary>
    private static string FriendlyName(Process process)
    {
        try
        {
            var description = process.MainModule?.FileVersionInfo.FileDescription;
            if (!string.IsNullOrWhiteSpace(description)) return description.Trim();
        }
        catch (Exception ex) when (ex is Win32Exception or InvalidOperationException or NotSupportedException)
        {
            // Elevated or protected process: fall back to its name.
        }
        var name = process.ProcessName;
        return name.Length > 0 ? char.ToUpperInvariant(name[0]) + name[1..] : "App";
    }
}
