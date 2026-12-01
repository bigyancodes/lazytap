using System.Text;

namespace LazyTap.Agent;

/// <summary>Parses one text command line from the phone (see docs/protocol-v0.md).</summary>
internal static class CommandHandler
{
    /// <returns>A reply line to send back, or null when the command needs no reply.</returns>
    public static string? Handle(string line)
    {
        var space = line.IndexOf(' ');
        var command = space < 0 ? line : line[..space];
        var argument = space < 0 ? string.Empty : line[(space + 1)..];

        try
        {
            switch (command)
            {
                case "PING":
                    return $"PONG {argument}";
                case "CLICK":
                    InputService.Click(argument);
                    break;
                case "DOWN":
                    InputService.Button(argument, pressed: true);
                    break;
                case "UP":
                    InputService.Button(argument, pressed: false);
                    break;
                case "SCROLL":
                    if (int.TryParse(argument, out var amount)) InputService.Scroll(amount);
                    break;
                case "KEY":
                    InputService.PressKey(argument);
                    break;
                case "COMBO":
                    InputService.Combo(argument);
                    break;
                case "TEXT":
                    InputService.TypeText(Encoding.UTF8.GetString(Convert.FromBase64String(argument)));
                    break;
                case "VOL":
                    InputService.Volume(argument);
                    break;
                case "MEDIA":
                    InputService.Media(argument);
                    break;
                case "POWER":
                    PowerService.Run(argument);
                    break;
                default:
                    Log.Warn($"Unknown command: {command}");
                    break;
            }
        }
        catch (FormatException)
        {
            Log.Warn($"Malformed command ignored: {command}");
        }

        return null;
    }
}
