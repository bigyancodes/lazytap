using static LazyTap.Agent.Native;

namespace LazyTap.Agent;

/// <summary>A monitor's position on the Windows desktop, in real (physical) pixels.</summary>
internal readonly record struct MonitorRect(int X, int Y, int Width, int Height, bool Primary);

/// <summary>
/// Where the monitors are. The agent runs per-monitor DPI aware (Program.cs), so these are physical
/// pixels even on laptops with 125–150 % scaling.
/// </summary>
internal static class ScreenGeometry
{
    /// <summary>Main monitor first, then the others from left to right. Never empty.</summary>
    public static List<MonitorRect> Monitors()
    {
        var monitors = new List<MonitorRect>();
        EnumDisplayMonitors(IntPtr.Zero, IntPtr.Zero, (handle, _, _, _) =>
        {
            var info = new MONITORINFO { cbSize = System.Runtime.InteropServices.Marshal.SizeOf<MONITORINFO>() };
            if (GetMonitorInfo(handle, ref info))
            {
                var r = info.rcMonitor;
                monitors.Add(new MonitorRect(
                    r.Left, r.Top, r.Right - r.Left, r.Bottom - r.Top,
                    (info.dwFlags & MONITORINFOF_PRIMARY) != 0));
            }
            return true;
        }, IntPtr.Zero);

        if (monitors.Count == 0)
        {
            var (x, y, w, h) = VirtualScreen();
            monitors.Add(new MonitorRect(x, y, w, h, true));
        }
        return monitors
            .OrderByDescending(m => m.Primary)
            .ThenBy(m => m.X)
            .ThenBy(m => m.Y)
            .ToList();
    }

    /// <summary>The rectangle covering all monitors.</summary>
    public static (int X, int Y, int Width, int Height) VirtualScreen() => (
        GetSystemMetrics(SM_XVIRTUALSCREEN),
        GetSystemMetrics(SM_YVIRTUALSCREEN),
        Math.Max(1, GetSystemMetrics(SM_CXVIRTUALSCREEN)),
        Math.Max(1, GetSystemMetrics(SM_CYVIRTUALSCREEN)));

    public static MonitorRect Monitor(int index)
    {
        var monitors = Monitors();
        return monitors[Math.Clamp(index, 0, monitors.Count - 1)];
    }
}
