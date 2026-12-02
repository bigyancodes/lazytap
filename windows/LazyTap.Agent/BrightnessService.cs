using System.Management;
using System.Runtime.InteropServices;

namespace LazyTap.Agent;

/// <summary>
/// Screen brightness: the laptop's built-in screen via WMI, or external monitors via DDC/CI
/// (most monitors support it; some have it switched off in their on-screen menu).
/// </summary>
internal static class BrightnessService
{
    private static readonly ManagementScope Scope = new(@"\\.\root\WMI");

    /// <summary>null until checked; then whether this PC has a WMI-controllable (laptop) screen.</summary>
    private static bool? _laptopScreen;

    /// <summary>0–100, or null if no screen's brightness can be controlled.</summary>
    public static int? Get()
    {
        if (_laptopScreen != false)
        {
            var level = GetWmi();
            _laptopScreen = level is not null;
            if (level is not null) return level;
        }
        return MonitorBrightness.Get();
    }

    public static bool Set(int percent)
    {
        percent = Math.Clamp(percent, 0, 100);
        if (_laptopScreen == true) return SetWmi(percent);
        MonitorBrightness.Set(percent);
        return true;
    }

    private static int? GetWmi()
    {
        try
        {
            using var searcher = new ManagementObjectSearcher(Scope,
                new ObjectQuery("SELECT CurrentBrightness FROM WmiMonitorBrightness WHERE Active=TRUE"));
            foreach (ManagementObject item in searcher.Get())
            {
                using (item)
                {
                    return Convert.ToInt32(item["CurrentBrightness"]);
                }
            }
        }
        catch (Exception ex) when (ex is ManagementException or COMException or UnauthorizedAccessException)
        {
            // Not supported on this screen.
        }
        return null;
    }

    private static bool SetWmi(int percent)
    {
        try
        {
            using var searcher = new ManagementObjectSearcher(Scope,
                new ObjectQuery("SELECT * FROM WmiMonitorBrightnessMethods WHERE Active=TRUE"));
            foreach (ManagementObject item in searcher.Get())
            {
                using (item)
                {
                    // WmiSetBrightness(Timeout in seconds, Brightness 0-100)
                    item.InvokeMethod("WmiSetBrightness", new object[] { (uint)1, (byte)percent });
                    return true;
                }
            }
        }
        catch (Exception ex) when (ex is ManagementException or COMException or UnauthorizedAccessException)
        {
            Log.Warn($"Couldn't set brightness: {ex.Message}");
        }
        return false;
    }
}

/// <summary>
/// External monitors over DDC/CI. Talking to a monitor is slow (tens of ms each), so readings are
/// cached and slider changes are applied in the background, latest value wins.
/// </summary>
internal static class MonitorBrightness
{
    private const long CacheMs = 10_000;

    private static readonly object Gate = new();
    private static int? _cached;
    private static long _cachedAt = long.MinValue;
    private static int _pending = -1;
    private static bool _working;

    public static int? Get()
    {
        lock (Gate)
        {
            if (Environment.TickCount64 - _cachedAt < CacheMs) return _cached;
        }

        int? level = null;
        ForEachMonitor(handle =>
        {
            if (level is null && Native.GetMonitorBrightness(handle, out var min, out var current, out var max) && max > min)
            {
                var percent = ((long)current - min) * 100.0 / ((long)max - min);
                level = (int)Math.Round(Math.Clamp(percent, 0, 100));
            }
        });

        lock (Gate)
        {
            _cached = level;
            _cachedAt = Environment.TickCount64;
        }
        return level;
    }

    /// <summary>Sets every monitor that supports it.</summary>
    public static void Set(int percent)
    {
        lock (Gate)
        {
            _pending = percent;
            _cached = percent;
            _cachedAt = Environment.TickCount64;
            if (_working) return;
            _working = true;
        }

        _ = Task.Run(() =>
        {
            while (true)
            {
                int target;
                lock (Gate)
                {
                    target = _pending;
                    _pending = -1;
                    if (target < 0)
                    {
                        _working = false;
                        return;
                    }
                }
                ForEachMonitor(handle =>
                {
                    if (Native.GetMonitorBrightness(handle, out var min, out _, out var max) && max > min)
                    {
                        Native.SetMonitorBrightness(handle, (uint)Math.Round(min + (max - min) * target / 100.0));
                    }
                });
            }
        });
    }

    private static void ForEachMonitor(Action<IntPtr> action)
    {
        try
        {
            var screens = new List<IntPtr>();
            Native.EnumDisplayMonitors(IntPtr.Zero, IntPtr.Zero, (screen, _, _, _) =>
            {
                screens.Add(screen);
                return true;
            }, IntPtr.Zero);

            foreach (var screen in screens)
            {
                if (!Native.GetNumberOfPhysicalMonitorsFromHMONITOR(screen, out var count) || count == 0) continue;
                var monitors = new Native.PHYSICAL_MONITOR[count];
                if (!Native.GetPhysicalMonitorsFromHMONITOR(screen, count, monitors)) continue;
                try
                {
                    foreach (var monitor in monitors) action(monitor.hPhysicalMonitor);
                }
                finally
                {
                    Native.DestroyPhysicalMonitors(count, monitors);
                }
            }
        }
        catch (Exception ex) when (ex is DllNotFoundException or EntryPointNotFoundException)
        {
            // Very old or unusual Windows without DDC/CI support.
        }
    }
}
