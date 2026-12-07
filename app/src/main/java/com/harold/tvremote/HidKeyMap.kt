package com.harold.tvremote

/** What to send over Bluetooth HID for a key: a keyboard key (with modifier bits) or a consumer-control usage. */
sealed class HidAction {
    data class Keyboard(val usage: Int, val modifier: Int = 0) : HidAction()
    data class Consumer(val usage: Int) : HidAction()
}

/** Special PC / laptop keys and shortcuts sent over Bluetooth HID. */
enum class PcKey(val label: String) {
    ESCAPE("Esc"),
    TAB("Tab"),
    BACKSPACE("Bksp"),
    DELETE("Del"),
    WIN("Win"),
    SPACE("Space"),
    CTRL_C("Ctrl+C"),
    CTRL_V("Ctrl+V"),
    CTRL_Z("Ctrl+Z"),
    CTRL_A("Ctrl+A"),
    ALT_TAB("Alt+Tab"),
    PAGE_UP("PgUp"),
    PAGE_DOWN("PgDn")
}

/** Maps keys and characters to USB HID usages. Pure logic, no Bluetooth calls. */
object HidKeyMap {
    const val CTRL = 0x01
    const val SHIFT = 0x02
    const val ALT = 0x04
    const val META = 0x08

    const val MOUSE_LEFT = 0x01
    const val MOUSE_RIGHT = 0x02
    const val MOUSE_MIDDLE = 0x04

    /** Null means Bluetooth has no way to send this key (Source). */
    fun forKey(key: RemoteKey): HidAction? = when (key) {
        RemoteKey.UP -> HidAction.Keyboard(0x52)
        RemoteKey.DOWN -> HidAction.Keyboard(0x51)
        RemoteKey.LEFT -> HidAction.Keyboard(0x50)
        RemoteKey.RIGHT -> HidAction.Keyboard(0x4F)
        RemoteKey.OK, RemoteKey.ENTER -> HidAction.Keyboard(0x28)
        RemoteKey.BACK -> HidAction.Consumer(0x0224) // AC Back
        RemoteKey.HOME -> HidAction.Consumer(0x0223) // AC Home
        RemoteKey.MENU -> HidAction.Consumer(0x0040) // Menu
        RemoteKey.POWER -> HidAction.Consumer(0x0030) // Power, many TVs ignore it
        RemoteKey.SOURCE -> null
        RemoteKey.VOL_UP -> HidAction.Consumer(0x00E9)
        RemoteKey.VOL_DOWN -> HidAction.Consumer(0x00EA)
        RemoteKey.MUTE -> HidAction.Consumer(0x00E2)
        RemoteKey.CH_UP -> HidAction.Consumer(0x009C)
        RemoteKey.CH_DOWN -> HidAction.Consumer(0x009D)
        RemoteKey.PLAY -> HidAction.Consumer(0x00B0)
        RemoteKey.PAUSE -> HidAction.Consumer(0x00B1)
        RemoteKey.REWIND -> HidAction.Consumer(0x00B4)
        RemoteKey.FAST_FORWARD -> HidAction.Consumer(0x00B3)
        else -> {
            val d = key.name.removePrefix("DIGIT_").toInt()
            HidAction.Keyboard(if (d == 0) 0x27 else 0x1E + d - 1)
        }
    }

    /** Maps PC/laptop keys and shortcuts to HID keyboard usages and modifiers. */
    fun forPcKey(key: PcKey): HidAction.Keyboard = when (key) {
        PcKey.ESCAPE -> HidAction.Keyboard(0x29)
        PcKey.TAB -> HidAction.Keyboard(0x2B)
        PcKey.BACKSPACE -> HidAction.Keyboard(0x2A)
        PcKey.DELETE -> HidAction.Keyboard(0x4C)
        PcKey.WIN -> HidAction.Keyboard(0x00, META)
        PcKey.SPACE -> HidAction.Keyboard(0x2C)
        PcKey.CTRL_C -> HidAction.Keyboard(0x06, CTRL)
        PcKey.CTRL_V -> HidAction.Keyboard(0x19, CTRL)
        PcKey.CTRL_Z -> HidAction.Keyboard(0x1D, CTRL)
        PcKey.CTRL_A -> HidAction.Keyboard(0x04, CTRL)
        PcKey.ALT_TAB -> HidAction.Keyboard(0x2B, ALT)
        PcKey.PAGE_UP -> HidAction.Keyboard(0x4B)
        PcKey.PAGE_DOWN -> HidAction.Keyboard(0x4E)
    }

    /** Builds a 4-byte HID mouse report: [buttons, dx, dy, wheel]. */
    fun mouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-127, 127).toByte(),
        dy.coerceIn(-127, 127).toByte(),
        wheel.coerceIn(-127, 127).toByte()
    )

    /** Consumer Control HID usages for advanced TV shortcuts, or null when unsupported over HID. */
    fun forShortcut(shortcut: TvShortcut): HidAction? = when (shortcut) {
        TvShortcut.SETTINGS -> HidAction.Consumer(0x019F)
        TvShortcut.GUIDE -> HidAction.Consumer(0x008D)
        TvShortcut.CAPTIONS -> HidAction.Consumer(0x0061)
        TvShortcut.SLEEP -> HidAction.Consumer(0x0032)
        TvShortcut.WIFI,
        TvShortcut.BLUETOOTH,
        TvShortcut.INFO,
        TvShortcut.PICTURE_MODE,
        TvShortcut.AUDIO_OUTPUT -> null
    }

    private const val PUNCTUATION = "-=[]\\;'`,./" // usages 0x2D..0x38 without 0x32 (non-US #)
    private val punctuationUsages = intArrayOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
    private const val SHIFTED = "_+{}|:\"~<>?"
    private const val SHIFTED_DIGITS = "!@#$%^&*("

    /** US-layout keyboard usage for a typed character, or null if it cannot be typed. */
    fun forChar(c: Char): HidAction.Keyboard? = when {
        c in 'a'..'z' -> HidAction.Keyboard(0x04 + (c - 'a'))
        c in 'A'..'Z' -> HidAction.Keyboard(0x04 + (c - 'A'), SHIFT)
        c in '1'..'9' -> HidAction.Keyboard(0x1E + (c - '1'))
        c == '0' -> HidAction.Keyboard(0x27)
        c == ' ' -> HidAction.Keyboard(0x2C)
        c == '\n' -> HidAction.Keyboard(0x28)
        c in SHIFTED_DIGITS -> HidAction.Keyboard(0x1E + SHIFTED_DIGITS.indexOf(c), SHIFT)
        c == ')' -> HidAction.Keyboard(0x27, SHIFT)
        PUNCTUATION.indexOf(c) >= 0 -> HidAction.Keyboard(punctuationUsages[PUNCTUATION.indexOf(c)])
        SHIFTED.indexOf(c) >= 0 -> HidAction.Keyboard(punctuationUsages[SHIFTED.indexOf(c)], SHIFT)
        else -> null
    }

    /** Keyboard, consumer-control and (optional) mouse reports in one descriptor. */
    fun descriptor(withMouse: Boolean): ByteArray {
        val keyboard = intArrayOf(
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
            0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
            0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
            0xC0
        )
        val consumer = intArrayOf(
            0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x02,
            0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
            0xC0
        )
        val mouse = intArrayOf(
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x03, 0x09, 0x01, 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
            0xC0, 0xC0
        )
        val all = keyboard + consumer + if (withMouse) mouse else intArrayOf()
        return ByteArray(all.size) { all[it].toByte() }
    }
}
