using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;

namespace LazyTap.Agent;

/// <summary>Exact system volume and mute via Windows Core Audio (the default speakers/headphones).</summary>
internal static class AudioService
{
    private static readonly object Gate = new();
    private static MMDeviceEnumerator? _enumerator;

    public static (int Level, bool Muted)? Get()
    {
        lock (Gate)
        {
            try
            {
                using var device = DefaultDevice();
                if (device is null) return null;
                var volume = device.AudioEndpointVolume;
                return ((int)Math.Round(volume.MasterVolumeLevelScalar * 100), volume.Mute);
            }
            catch (COMException)
            {
                return null;
            }
        }
    }

    /// <summary>0–100. Also un-mutes when you raise the volume.</summary>
    public static void SetLevel(int percent)
    {
        lock (Gate)
        {
            try
            {
                using var device = DefaultDevice();
                if (device is null) return;
                var volume = device.AudioEndpointVolume;
                volume.MasterVolumeLevelScalar = Math.Clamp(percent, 0, 100) / 100f;
                if (percent > 0 && volume.Mute) volume.Mute = false;
            }
            catch (COMException ex)
            {
                Log.Warn($"Couldn't set volume: {ex.Message}");
            }
        }
    }

    public static void SetMute(bool muted)
    {
        lock (Gate)
        {
            try
            {
                using var device = DefaultDevice();
                if (device is null) return;
                device.AudioEndpointVolume.Mute = muted;
            }
            catch (COMException ex)
            {
                Log.Warn($"Couldn't change mute: {ex.Message}");
            }
        }
    }

    // Looked up every time so switching to headphones/Bluetooth speakers just works.
    private static MMDevice? DefaultDevice()
    {
        _enumerator ??= new MMDeviceEnumerator();
        return _enumerator.HasDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia)
            ? _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia)
            : null;
    }
}
