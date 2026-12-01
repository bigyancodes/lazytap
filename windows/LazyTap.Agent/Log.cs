using System.Diagnostics;

namespace LazyTap.Agent;

/// <summary>
/// Writes to %LOCALAPPDATA%\LazyTap\agent.log (tray menu → Open log).
/// Never logs typed text or keys.
/// </summary>
internal static class Log
{
    private const long MaxBytes = 1_000_000;
    private static readonly object Gate = new();

    public static void Info(string message) => Write("INFO ", message);

    public static void Ok(string message) => Write("OK   ", message);

    public static void Warn(string message) => Write("WARN ", message);

    public static void Error(string message) => Write("ERROR", message);

    private static void Write(string level, string message)
    {
        var line = $"{DateTime.Now:yyyy-MM-dd HH:mm:ss} {level} {message}";
        Debug.WriteLine(line);
        lock (Gate)
        {
            try
            {
                var file = new FileInfo(AppPaths.LogFile);
                if (file.Exists && file.Length > MaxBytes)
                    File.Move(file.FullName, file.FullName + ".old", overwrite: true);
                File.AppendAllText(AppPaths.LogFile, line + Environment.NewLine);
            }
            catch (IOException)
            {
                // Logging must never crash the agent.
            }
            catch (UnauthorizedAccessException)
            {
            }
        }
    }
}
