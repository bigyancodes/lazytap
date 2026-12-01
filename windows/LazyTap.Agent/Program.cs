namespace LazyTap.Agent;

internal static class Program
{
    [STAThread]
    private static int Main()
    {
        // Only one agent per Windows user.
        using var mutex = new Mutex(initiallyOwned: true, @"Local\LazyTapAgent", out var isFirstInstance);
        if (!isFirstInstance)
        {
            MessageBox.Show(
                "LazyTap Agent is already running.\nLook for the LazyTap icon in the system tray (bottom-right, near the clock).",
                "LazyTap", MessageBoxButtons.OK, MessageBoxIcon.Information);
            return 0;
        }

        Application.SetHighDpiMode(HighDpiMode.PerMonitorV2);
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.ThreadException += (_, e) => Log.Error($"UI error: {e.Exception}");
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Log.Error($"Fatal: {e.ExceptionObject}");

        Log.Info("LazyTap Agent v0.2 starting.");
        try
        {
            Application.Run(new TrayApp());
        }
        catch (Exception ex)
        {
            Log.Error($"Couldn't start: {ex}");
            MessageBox.Show($"LazyTap Agent couldn't start:\n\n{ex.Message}", "LazyTap",
                MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
        Log.Info("LazyTap Agent stopped.");
        return 0;
    }
}
