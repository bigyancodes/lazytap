using System.Diagnostics;

namespace LazyTap.Agent;

/// <summary>Lock, sleep, restart and shut down.</summary>
internal static class PowerService
{
    private const int CountdownSeconds = 30;

    public static void Run(string action)
    {
        switch (action.Trim().ToUpperInvariant())
        {
            case "LOCK":
                if (!Native.LockWorkStation()) Log.Warn("Lock failed.");
                Log.Info("Power: locked");
                break;

            case "SLEEP":
                Log.Info("Power: going to sleep");
                // SetSuspendState only returns after the PC wakes up, so don't block the connection thread.
                _ = Task.Run(() => Native.SetSuspendState(0, 0, 0));
                break;

            case "SHUTDOWN":
                RunShutdown($"/s /t {CountdownSeconds} /c \"LazyTap: shutting down in {CountdownSeconds} seconds\"");
                Log.Info($"Power: shutdown in {CountdownSeconds} s (send CANCEL to abort)");
                break;

            case "RESTART":
                RunShutdown($"/r /t {CountdownSeconds} /c \"LazyTap: restarting in {CountdownSeconds} seconds\"");
                Log.Info($"Power: restart in {CountdownSeconds} s (send CANCEL to abort)");
                break;

            case "CANCEL":
                RunShutdown("/a");
                Log.Info("Power: shutdown/restart cancelled");
                break;

            default:
                Log.Warn($"Unknown power action: {action}");
                break;
        }
    }

    private static void RunShutdown(string arguments)
    {
        try
        {
            using var process = Process.Start(new ProcessStartInfo("shutdown.exe", arguments)
            {
                CreateNoWindow = true,
                UseShellExecute = false,
            });
        }
        catch (Exception ex)
        {
            Log.Error($"shutdown.exe failed: {ex.Message}");
        }
    }
}
