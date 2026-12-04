using System.Text;
using System.Text.Json;

namespace LazyTap.Agent;

/// <summary>Runs one command line from the phone (see docs/protocol-v2.md).</summary>
internal sealed class CommandHandler
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web); // camelCase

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
                case "MOVEAT":  // "MOVEAT <monitor> <x 0-1> <y 0-1>" (Screen tab)
                case "CLICKAT": // "CLICKAT <monitor> <x 0-1> <y 0-1> [L|R|D]" (D = double-click)
                {
                    var at = argument.Split(' ', StringSplitOptions.RemoveEmptyEntries);
                    if (at.Length >= 3 &&
                        int.TryParse(at[0], out var atMonitor) &&
                        double.TryParse(at[1], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var atX) &&
                        double.TryParse(at[2], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var atY))
                    {
                        InputService.MoveTo(atMonitor, atX, atY);
                        if (command == "CLICKAT")
                        {
                            var atButton = at.Length > 3 ? at[3] : "L";
                            if (atButton == "D")
                            {
                                InputService.Click("L");
                                InputService.Click("L");
                            }
                            else
                            {
                                InputService.Click(atButton);
                            }
                        }
                    }
                    return null;
                }
                case "MOVE": // used over Bluetooth, where there's no UDP: "MOVE dx dy"
                {
                    var parts = argument.Split(' ');
                    if (parts.Length == 2 && int.TryParse(parts[0], out var dx) && int.TryParse(parts[1], out var dy))
                        InputService.Move(dx, dy);
                    return null; // no state refresh needed for pointer movement
                }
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

                // ----- per-app volume (v0.6) -----
                case "MIXER":     // → MIXER <base64 JSON [{id,name,level,muted,active}]>
                    return MixerReply();
                case "APPVOL":    // APPVOL <id> <0-100>
                {
                    var parts = argument.Split(' ');
                    if (parts.Length == 2 && int.TryParse(parts[1], out var appLevel)) MixerService.SetLevel(parts[0], appLevel);
                    return null;
                }
                case "APPMUTE":   // APPMUTE <id> ON|OFF
                {
                    var parts = argument.Split(' ');
                    if (parts.Length == 2) MixerService.SetMute(parts[0], parts[1] == "ON");
                    return MixerReply();
                }

                // ----- clipboard & links (v0.6) -----
                case "CLIP":      // CLIP <base64 text>: put text on the PC's clipboard
                    ClipboardService.SetText(Encoding.UTF8.GetString(Convert.FromBase64String(argument)));
                    return null;
                case "GETCLIP":   // → CLIP <base64 text>
                    return $"CLIP {Convert.ToBase64String(Encoding.UTF8.GetBytes(ClipboardService.GetText() ?? ""))}";
                case "OPEN":      // OPEN <base64 url>: http(s) links only
                    LinkService.Open(Encoding.UTF8.GetString(Convert.FromBase64String(argument)));
                    return null;

                // ----- screen -----
                case "BRIGHT":    // 0-100
                    if (int.TryParse(argument, out var brightness)) BrightnessService.Set(brightness);
                    break;

                // ----- power -----
                case "POWER":
                    PowerService.Run(argument);
                    break;
                case "TIMER":     // "TIMER SLEEP 30", "TIMER SHUTDOWN 60", "TIMER LOCK 5", "TIMER CANCEL"
                {
                    var timerParts = argument.Split(' ', StringSplitOptions.RemoveEmptyEntries);
                    if (timerParts.Length == 1 && timerParts[0] == "CANCEL")
                        _monitor.SleepTimer.Cancel();
                    else if (timerParts.Length == 2 && int.TryParse(timerParts[1], out var minutes))
                        _monitor.SleepTimer.Start(timerParts[0], minutes);
                    break;
                }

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

    private static string MixerReply() =>
        $"MIXER {Convert.ToBase64String(Encoding.UTF8.GetBytes(JsonSerializer.Serialize(MixerService.List(), Json)))}";
}
