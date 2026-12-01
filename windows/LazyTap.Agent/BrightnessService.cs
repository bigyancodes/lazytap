using System.Management;
using System.Runtime.InteropServices;

namespace LazyTap.Agent;

/// <summary>
/// Built-in laptop screen brightness via WMI. Most desktop monitors don't support this
/// (external-monitor brightness via DDC/CI comes in a later version), so Get() returns null there.
/// </summary>
internal static class BrightnessService
{
    private static readonly ManagementScope Scope = new(@"\\.\root\WMI");

    /// <summary>0–100, or null if this screen's brightness can't be controlled.</summary>
    public static int? Get()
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

    public static bool Set(int percent)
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
                    item.InvokeMethod("WmiSetBrightness", new object[] { (uint)1, (byte)Math.Clamp(percent, 0, 100) });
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
