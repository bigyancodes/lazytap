namespace LazyTap.Agent;

/// <summary>Tiny coloured console logger.</summary>
internal static class Log
{
    private static readonly object Gate = new();

    public static void Info(string message) => Write(ConsoleColor.Gray, "INFO ", message);

    public static void Ok(string message) => Write(ConsoleColor.Green, "OK   ", message);

    public static void Warn(string message) => Write(ConsoleColor.Yellow, "WARN ", message);

    public static void Error(string message) => Write(ConsoleColor.Red, "ERROR", message);

    private static void Write(ConsoleColor color, string level, string message)
    {
        lock (Gate)
        {
            var previous = Console.ForegroundColor;
            Console.ForegroundColor = ConsoleColor.DarkGray;
            Console.Write($"{DateTime.Now:HH:mm:ss} ");
            Console.ForegroundColor = color;
            Console.Write($"{level} ");
            Console.ForegroundColor = previous;
            Console.WriteLine(message);
        }
    }
}
