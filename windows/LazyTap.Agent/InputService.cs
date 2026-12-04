using System.Runtime.InteropServices;
using static LazyTap.Agent.Native;

namespace LazyTap.Agent;

/// <summary>Turns LazyTap commands into Windows mouse and keyboard input via SendInput.</summary>
internal static class InputService
{
    private readonly record struct Key(ushort Vk, bool Extended);

    private static readonly int InputSize = Marshal.SizeOf<INPUT>();
    private static bool _warnedBlocked;

    private static readonly Dictionary<string, Key> NamedKeys = new(StringComparer.OrdinalIgnoreCase)
    {
        ["ENTER"] = new(0x0D, false),
        ["BACKSPACE"] = new(0x08, false),
        ["TAB"] = new(0x09, false),
        ["ESC"] = new(0x1B, false),
        ["SPACE"] = new(0x20, false),
        ["LEFT"] = new(0x25, true),
        ["UP"] = new(0x26, true),
        ["RIGHT"] = new(0x27, true),
        ["DOWN"] = new(0x28, true),
        ["HOME"] = new(0x24, true),
        ["END"] = new(0x23, true),
        ["PGUP"] = new(0x21, true),
        ["PGDN"] = new(0x22, true),
        ["DELETE"] = new(0x2E, true),
        ["INSERT"] = new(0x2D, true),
        ["WIN"] = new(0x5B, true),
        ["CTRL"] = new(0x11, false),
        ["ALT"] = new(0x12, false),
        ["SHIFT"] = new(0x10, false),
    };

    // ---------- Mouse ----------

    public static void Move(int dx, int dy)
    {
        if (dx != 0 || dy != 0) Send(Mouse(MOUSEEVENTF_MOVE, dx, dy));
    }

    /// <summary>Vertical wheel. 120 = one notch; positive = up.</summary>
    public static void Scroll(int amount)
    {
        if (amount != 0) Send(Mouse(MOUSEEVENTF_WHEEL, data: amount));
    }

    /// <summary>
    /// Puts the pointer at a spot on a monitor: <paramref name="x"/> and <paramref name="y"/> go from 0 (left/top)
    /// to 1 (right/bottom). Used when you tap the picture in the Screen tab.
    /// </summary>
    public static void MoveTo(int monitorIndex, double x, double y)
    {
        var monitor = ScreenGeometry.Monitor(monitorIndex);
        var px = monitor.X + Math.Clamp(x, 0, 1) * (monitor.Width - 1);
        var py = monitor.Y + Math.Clamp(y, 0, 1) * (monitor.Height - 1);
        var (vx, vy, vw, vh) = ScreenGeometry.VirtualScreen();
        // Absolute coordinates are 0–65535 across the whole desktop (all monitors).
        var ax = (int)Math.Round((px - vx) * 65535.0 / Math.Max(1, vw - 1));
        var ay = (int)Math.Round((py - vy) * 65535.0 / Math.Max(1, vh - 1));
        Send(Mouse(MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK, ax, ay));
    }

    public static void Click(string button)
    {
        var (down, up) = ButtonFlags(button);
        Send(Mouse(down), Mouse(up));
    }

    public static void Button(string button, bool pressed)
    {
        var (down, up) = ButtonFlags(button);
        Send(Mouse(pressed ? down : up));
    }

    private static (uint Down, uint Up) ButtonFlags(string button) => button.Trim().ToUpperInvariant() switch
    {
        "R" => (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP),
        "M" => (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP),
        _ => (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP),
    };

    // ---------- Keyboard ----------

    public static void PressKey(string name)
    {
        if (TryGetKey(name, out var key)) Send(KeyDown(key), KeyUp(key));
        else Log.Warn($"Unknown key: {name}");
    }

    /// <summary>Shortcut such as "ALT+TAB" or "CTRL+SHIFT+ESC".</summary>
    public static void Combo(string combo)
    {
        var keys = new List<Key>();
        foreach (var part in combo.Split('+', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            if (!TryGetKey(part, out var key))
            {
                Log.Warn($"Unknown key in combo: {part}");
                return;
            }
            keys.Add(key);
        }
        if (keys.Count == 0) return;

        var inputs = new List<INPUT>(keys.Count * 2);
        foreach (var key in keys) inputs.Add(KeyDown(key));
        for (var i = keys.Count - 1; i >= 0; i--) inputs.Add(KeyUp(keys[i]));
        Send(inputs.ToArray());
    }

    /// <summary>Types text exactly as given (works with any keyboard layout or language).</summary>
    public static void TypeText(string text)
    {
        var enter = NamedKeys["ENTER"];
        var inputs = new List<INPUT>(text.Length * 2);
        foreach (var c in text)
        {
            if (c == '\r') continue;
            if (c == '\n')
            {
                inputs.Add(KeyDown(enter));
                inputs.Add(KeyUp(enter));
                continue;
            }
            inputs.Add(Unicode(c, keyUp: false));
            inputs.Add(Unicode(c, keyUp: true));
        }
        Send(inputs.ToArray());
    }

    public static void Volume(string action) => TapVirtualKey(action.Trim().ToUpperInvariant() switch
    {
        "UP" => 0xAF,   // VK_VOLUME_UP
        "DOWN" => 0xAE, // VK_VOLUME_DOWN
        "MUTE" => 0xAD, // VK_VOLUME_MUTE
        _ => 0,
    });

    public static void Media(string action) => TapVirtualKey(action.Trim().ToUpperInvariant() switch
    {
        "PLAYPAUSE" => 0xB3, // VK_MEDIA_PLAY_PAUSE
        "NEXT" => 0xB0,      // VK_MEDIA_NEXT_TRACK
        "PREV" => 0xB1,      // VK_MEDIA_PREV_TRACK
        "STOP" => 0xB2,      // VK_MEDIA_STOP
        _ => 0,
    });

    private static void TapVirtualKey(int vk)
    {
        if (vk == 0) return;
        var key = new Key((ushort)vk, false);
        Send(KeyDown(key), KeyUp(key));
    }

    private static bool TryGetKey(string name, out Key key)
    {
        name = name.Trim();
        if (NamedKeys.TryGetValue(name, out key)) return true;

        // Single letter or digit: virtual-key code equals the uppercase ASCII code.
        if (name.Length == 1 && char.IsAsciiLetterOrDigit(name[0]))
        {
            key = new Key(char.ToUpperInvariant(name[0]), false);
            return true;
        }

        // F1..F12 -> 0x70..0x7B
        if (name.Length is 2 or 3 && (name[0] == 'F' || name[0] == 'f')
            && int.TryParse(name.AsSpan(1), out var n) && n is >= 1 and <= 12)
        {
            key = new Key((ushort)(0x70 + n - 1), false);
            return true;
        }

        key = default;
        return false;
    }

    // ---------- INPUT builders ----------

    private static INPUT Mouse(uint flags, int dx = 0, int dy = 0, int data = 0) => new()
    {
        type = INPUT_MOUSE,
        U = new InputUnion { mi = new MOUSEINPUT { dx = dx, dy = dy, mouseData = data, dwFlags = flags } },
    };

    private static INPUT KeyDown(Key key) => KeyInput(key, 0);

    private static INPUT KeyUp(Key key) => KeyInput(key, KEYEVENTF_KEYUP);

    private static INPUT KeyInput(Key key, uint flags) => new()
    {
        type = INPUT_KEYBOARD,
        U = new InputUnion
        {
            ki = new KEYBDINPUT
            {
                wVk = key.Vk,
                dwFlags = flags | (key.Extended ? KEYEVENTF_EXTENDEDKEY : 0),
            },
        },
    };

    private static INPUT Unicode(char c, bool keyUp) => new()
    {
        type = INPUT_KEYBOARD,
        U = new InputUnion
        {
            ki = new KEYBDINPUT
            {
                wVk = 0,
                wScan = c,
                dwFlags = KEYEVENTF_UNICODE | (keyUp ? KEYEVENTF_KEYUP : 0),
            },
        },
    };

    private static void Send(params INPUT[] inputs)
    {
        if (inputs.Length == 0) return;
        var sent = SendInput((uint)inputs.Length, inputs, InputSize);
        if (sent != inputs.Length && !_warnedBlocked)
        {
            _warnedBlocked = true;
            Log.Warn("Windows blocked some input. This happens when an admin window, the UAC prompt " +
                     "or the lock screen is in front. Switch to a normal window and try again.");
        }
    }
}
