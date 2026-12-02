package com.bigyancodes.lazytap.hid

/**
 * USB/Bluetooth HID report descriptor for a combo device:
 *  - Report 1: keyboard  [modifiers, reserved, key1..key6]   (8 bytes)
 *  - Report 2: mouse     [buttons, dx, dy, wheel]            (4 bytes)
 *  - Report 3: media     [usage low, usage high]             (2 bytes, Consumer Control)
 *
 * Windows, macOS, Linux, Android TV and iPadOS all understand this without any drivers.
 */
object HidDescriptor {
    const val ID_KEYBOARD = 1
    const val ID_MOUSE = 2
    const val ID_CONSUMER = 3

    val REPORT_MAP: ByteArray = intArrayOf(
        // ----- Keyboard -----
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_KEYBOARD, //   Report ID (1)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0xE0,       //   Usage Minimum (Left Control)
        0x29, 0xE7,       //   Usage Maximum (Right GUI)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data, Variable, Absolute)   ; modifier byte
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x08,       //   Report Size (8)
        0x81, 0x01,       //   Input (Constant)                   ; reserved byte
        0x95, 0x06,       //   Report Count (6)
        0x75, 0x08,       //   Report Size (8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x65,       //   Logical Maximum (101)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0x00,       //   Usage Minimum (0)
        0x29, 0x65,       //   Usage Maximum (101)
        0x81, 0x00,       //   Input (Data, Array)                ; 6 key slots
        0xC0,             // End Collection

        // ----- Mouse -----
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x02,       // Usage (Mouse)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_MOUSE,   //   Report ID (2)
        0x09, 0x01,       //   Usage (Pointer)
        0xA1, 0x00,       //   Collection (Physical)
        0x05, 0x09,       //     Usage Page (Buttons)
        0x19, 0x01,       //     Usage Minimum (1)
        0x29, 0x03,       //     Usage Maximum (3)
        0x15, 0x00,       //     Logical Minimum (0)
        0x25, 0x01,       //     Logical Maximum (1)
        0x95, 0x03,       //     Report Count (3)
        0x75, 0x01,       //     Report Size (1)
        0x81, 0x02,       //     Input (Data, Variable, Absolute)  ; 3 buttons
        0x95, 0x01,       //     Report Count (1)
        0x75, 0x05,       //     Report Size (5)
        0x81, 0x01,       //     Input (Constant)                  ; padding
        0x05, 0x01,       //     Usage Page (Generic Desktop)
        0x09, 0x30,       //     Usage (X)
        0x09, 0x31,       //     Usage (Y)
        0x09, 0x38,       //     Usage (Wheel)
        0x15, 0x81,       //     Logical Minimum (-127)
        0x25, 0x7F,       //     Logical Maximum (127)
        0x75, 0x08,       //     Report Size (8)
        0x95, 0x03,       //     Report Count (3)
        0x81, 0x06,       //     Input (Data, Variable, Relative)
        0xC0,             //   End Collection
        0xC0,             // End Collection

        // ----- Media keys (Consumer Control) -----
        0x05, 0x0C,       // Usage Page (Consumer)
        0x09, 0x01,       // Usage (Consumer Control)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_CONSUMER, //   Report ID (3)
        0x15, 0x00,       //   Logical Minimum (0)
        0x26, 0xFF, 0x03, //   Logical Maximum (1023)
        0x19, 0x00,       //   Usage Minimum (0)
        0x2A, 0xFF, 0x03, //   Usage Maximum (1023)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x00,       //   Input (Data, Array)
        0xC0,             // End Collection
    ).map { it.toByte() }.toByteArray()

    /** An all-zero report of the right size, for hosts that ask for the current state. */
    fun emptyReport(id: Int): ByteArray = when (id) {
        ID_KEYBOARD -> ByteArray(8)
        ID_MOUSE -> ByteArray(4)
        ID_CONSUMER -> ByteArray(2)
        else -> ByteArray(0)
    }
}

/** Consumer Control usages (media keys). */
object MediaUsage {
    const val PLAY_PAUSE = 0xCD
    const val NEXT = 0xB5
    const val PREVIOUS = 0xB6
    const val STOP = 0xB7
    const val MUTE = 0xE2
    const val VOLUME_UP = 0xE9
    const val VOLUME_DOWN = 0xEA
    const val BRIGHTNESS_UP = 0x6F
    const val BRIGHTNESS_DOWN = 0x70
}

/** Keyboard usages (US layout) for named keys and typed characters. */
object HidKeys {
    const val MOD_CTRL = 0x01
    const val MOD_SHIFT = 0x02
    const val MOD_ALT = 0x04
    const val MOD_GUI = 0x08 // Windows / Command key

    /** (modifier bits, key usage) */
    data class Stroke(val modifiers: Int, val usage: Int)

    private val named = mapOf(
        "ENTER" to 0x28, "ESC" to 0x29, "BACKSPACE" to 0x2A, "TAB" to 0x2B, "SPACE" to 0x2C,
        "RIGHT" to 0x4F, "LEFT" to 0x50, "DOWN" to 0x51, "UP" to 0x52,
        "INSERT" to 0x49, "HOME" to 0x4A, "PGUP" to 0x4B, "DELETE" to 0x4C, "END" to 0x4D, "PGDN" to 0x4E,
    )

    private val modifiers = mapOf("CTRL" to MOD_CTRL, "SHIFT" to MOD_SHIFT, "ALT" to MOD_ALT, "WIN" to MOD_GUI)

    // Unshifted symbol -> usage, and the symbol you get with Shift on the same key.
    private val symbols = mapOf(
        '-' to 0x2D, '=' to 0x2E, '[' to 0x2F, ']' to 0x30, '\\' to 0x31, ';' to 0x33,
        '\'' to 0x34, '`' to 0x35, ',' to 0x36, '.' to 0x37, '/' to 0x38,
    )
    private val shiftedSymbols = mapOf(
        '_' to 0x2D, '+' to 0x2E, '{' to 0x2F, '}' to 0x30, '|' to 0x31, ':' to 0x33,
        '"' to 0x34, '~' to 0x35, '<' to 0x36, '>' to 0x37, '?' to 0x38,
        '!' to 0x1E, '@' to 0x1F, '#' to 0x20, '$' to 0x21, '%' to 0x22,
        '^' to 0x23, '&' to 0x24, '*' to 0x25, '(' to 0x26, ')' to 0x27,
    )

    /** A key by protocol name (ENTER, LEFT, F5, A, 7…), or a modifier alone (WIN). */
    fun named(name: String): Stroke? {
        val key = name.trim().uppercase()
        named[key]?.let { return Stroke(0, it) }
        modifiers[key]?.let { return Stroke(it, 0) }
        if (key.length == 1) return forChar(key[0].lowercaseChar())
        if (key.length in 2..3 && key[0] == 'F') {
            val n = key.substring(1).toIntOrNull()
            if (n != null && n in 1..12) return Stroke(0, 0x3A + n - 1)
        }
        return null
    }

    /** "ALT+TAB", "CTRL+SHIFT+ESC", "WIN+D"… */
    fun combo(text: String): Stroke? {
        var mods = 0
        var usage = 0
        for (part in text.split('+').map { it.trim().uppercase() }.filter { it.isNotEmpty() }) {
            val mod = modifiers[part]
            if (mod != null) {
                mods = mods or mod
            } else {
                val stroke = named(part) ?: return null
                mods = mods or stroke.modifiers
                usage = stroke.usage
            }
        }
        return Stroke(mods, usage)
    }

    /** A typed character on a US keyboard layout, or null if it can't be typed this way. */
    fun forChar(c: Char): Stroke? = when (c) {
        in 'a'..'z' -> Stroke(0, 0x04 + (c - 'a'))
        in 'A'..'Z' -> Stroke(MOD_SHIFT, 0x04 + (c - 'A'))
        in '1'..'9' -> Stroke(0, 0x1E + (c - '1'))
        '0' -> Stroke(0, 0x27)
        ' ' -> Stroke(0, 0x2C)
        '\n' -> Stroke(0, 0x28)
        '\t' -> Stroke(0, 0x2B)
        else -> symbols[c]?.let { Stroke(0, it) } ?: shiftedSymbols[c]?.let { Stroke(MOD_SHIFT, it) }
    }
}
