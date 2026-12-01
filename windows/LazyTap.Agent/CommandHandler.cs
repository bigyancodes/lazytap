using System.Text;

namespace LazyTap.Agent;

/// <summary>Runs one command line from the phone (see docs/protocol-v2.md and v3 additions).</summary>
internal sealed class CommandHandler
{
    private readonly StateMonitor _monitor;

    public CommandHandler(StateMonitor monitor) => _monitor = monitor;

    /// <returns>A reply line to send back, or null when the command needs no reply.</returns>
    public async Task<string?> HandleAsync(string line)
    {
        var space = line.IndexOf(' ');
        var command = space < 0 ? line : line[..space];
        var argument = space < 0 ? string.Empty : line[(space + 1)..];

        if (command == "PING") return $"PONG {argument}";

        try
        {
            switch (command)
            {
                // ----- mouse & keyboard -----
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

                // ----- media (real media controls first, media keys as a fallback) -----
                case "MEDIA":
                    if (!await _monitor.Media.TryCommandAsync(argument)) InputService.Media(argument);
                    break;
                case "SEEK":
                    if (long.TryParse(argument, out var toMs))
                        await _monitor.Media.TrySeekAsync(TimeSpan.FromMilliseconds(toMs));
                    break;
                case "SEEKBY":
                    if (long.TryParse(argument, out var byMs)
                        && !await _monitor.Media.TrySeekByAsync(TimeSpan.FromMilliseconds(byMs)))
                    {
                        InputService.PressKey(byMs < 0 ? "LEFT" : "RIGHT"); // players that don't support seeking
                    }
                    break;

                // ----- volume -----
                case "VOL":       // UP / DOWN / MUTE as media keys (shows the Windows volume pop-up)
                    InputService.Volume(argument);
                    break;
                case "VOLSET":    // exact level 0-100
                    if (int.TryParse(argument, out var level)) AudioService.SetLevel(level);
                    break;
                case "MUTE":      // ON / OFF
                    AudioService.SetMute(argument == "ON");
                    break;

                // ----- screen -----
                case "BRIGHT":    // 0-100
                    if (int.TryParse(argument, out var brightness)) BrightnessService.Set(brightness);
                    break;

                // ----- power -----
                case "POWER":
                    PowerService.Run(argument);
                    break;

                default:
                    Log.Warn($"Unknown command: {command}");
                    return null;
            }
        }
        catch (FormatException)
        {
            Log.Warn($"Malformed command ignored: {command}");
        }

        _monitor.Wake(); // push the new volume / track / brightness to the phone straight away
        return null;
    }
}
