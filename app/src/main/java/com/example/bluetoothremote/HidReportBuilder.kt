package com.example.bluetoothremote

import kotlin.math.roundToInt

/** HID 报告字节构建 + ASCII 到 HID KeyCode 映射 */
object HidReportBuilder {

    const val MOD_LEFT_CTRL = 0x01
    const val MOD_LEFT_SHIFT = 0x02
    const val MOD_LEFT_ALT = 0x04
    const val MOD_LEFT_GUI = 0x08
    const val MOD_RIGHT_CTRL = 0x10
    const val MOD_RIGHT_SHIFT = 0x20
    const val MOD_RIGHT_ALT = 0x40
    const val MOD_RIGHT_GUI = 0x80

    // 字母
    const val KEY_A = 0x04; const val KEY_B = 0x05; const val KEY_C = 0x06
    const val KEY_D = 0x07; const val KEY_E = 0x08; const val KEY_F = 0x09
    const val KEY_G = 0x0A; const val KEY_H = 0x0B; const val KEY_I = 0x0C
    const val KEY_J = 0x0D; const val KEY_K = 0x0E; const val KEY_L = 0x0F
    const val KEY_M = 0x10; const val KEY_N = 0x11; const val KEY_O = 0x12
    const val KEY_P = 0x13; const val KEY_Q = 0x14; const val KEY_R = 0x15
    const val KEY_S = 0x16; const val KEY_T = 0x17; const val KEY_U = 0x18
    const val KEY_V = 0x19; const val KEY_W = 0x1A; const val KEY_X = 0x1B
    const val KEY_Y = 0x1C; const val KEY_Z = 0x1D

    // 数字
    const val KEY_1 = 0x1E; const val KEY_2 = 0x1F; const val KEY_3 = 0x20
    const val KEY_4 = 0x21; const val KEY_5 = 0x22; const val KEY_6 = 0x23
    const val KEY_7 = 0x24; const val KEY_8 = 0x25; const val KEY_9 = 0x26
    const val KEY_0 = 0x27

    // 常用
    const val KEY_ENTER = 0x28; const val KEY_ESC = 0x29
    const val KEY_BACKSPACE = 0x2A; const val KEY_TAB = 0x2B; const val KEY_SPACE = 0x2C
    const val KEY_MINUS = 0x2D; const val KEY_EQUAL = 0x2E
    const val KEY_LEFT_BRACKET = 0x2F; const val KEY_RIGHT_BRACKET = 0x30
    const val KEY_BACKSLASH = 0x31; const val KEY_SEMICOLON = 0x32
    const val KEY_QUOTE = 0x33; const val KEY_BACKTICK = 0x34
    const val KEY_COMMA = 0x36; const val KEY_DOT = 0x37; const val KEY_SLASH = 0x38
    const val KEY_CAPS_LOCK = 0x39
    const val KEY_PRINT_SCREEN = 0x46
    const val KEY_SCROLL_LOCK = 0x47
    const val KEY_PAUSE = 0x48

    // 功能键
    const val KEY_F1 = 0x3A; const val KEY_F2 = 0x3B; const val KEY_F3 = 0x3C
    const val KEY_F4 = 0x3D; const val KEY_F5 = 0x3E; const val KEY_F6 = 0x3F
    const val KEY_F7 = 0x40; const val KEY_F8 = 0x41; const val KEY_F9 = 0x42
    const val KEY_F10 = 0x43; const val KEY_F11 = 0x44; const val KEY_F12 = 0x45

    // 导航
    const val KEY_INSERT = 0x49; const val KEY_HOME = 0x4A
    const val KEY_PAGE_UP = 0x4B; const val KEY_DELETE = 0x4C
    const val KEY_END = 0x4D; const val KEY_PAGE_DOWN = 0x4E
    const val KEY_RIGHT_ARROW = 0x4F; const val KEY_LEFT_ARROW = 0x50
    const val KEY_DOWN_ARROW = 0x51; const val KEY_UP_ARROW = 0x52

    // 鼠标按键位
    const val MOUSE_LEFT = 0x01
    const val MOUSE_RIGHT = 0x02
    const val MOUSE_MIDDLE = 0x04

    /** 一个待输入的字符：修饰键位 + HID 键码。 */
    data class TypedKey(val modifier: Int, val code: Int)

    /**
     * ASCII 字符到 HID 键码的映射，供输入框「整段文字直发电脑」使用。
     * 只覆盖美式键盘可打出的 0x20–0x7E；中文等非 ASCII 字符返回 null（需电脑端输入法）。
     */
    fun charToKey(ch: Char): TypedKey? = when (ch) {
        ' ' -> TypedKey(0, KEY_SPACE)
        '\n' -> TypedKey(0, KEY_ENTER)
        '\t' -> TypedKey(0, KEY_TAB)
        in 'a'..'z' -> TypedKey(0, KEY_A + (ch - 'a'))
        in 'A'..'Z' -> TypedKey(MOD_LEFT_SHIFT, KEY_A + (ch - 'A'))
        in '1'..'9' -> TypedKey(0, KEY_1 + (ch - '1'))
        '0' -> TypedKey(0, KEY_0)
        '`' -> TypedKey(0, KEY_BACKTICK)
        '~' -> TypedKey(MOD_LEFT_SHIFT, KEY_BACKTICK)
        '-' -> TypedKey(0, KEY_MINUS)
        '_' -> TypedKey(MOD_LEFT_SHIFT, KEY_MINUS)
        '=' -> TypedKey(0, KEY_EQUAL)
        '+' -> TypedKey(MOD_LEFT_SHIFT, KEY_EQUAL)
        '[' -> TypedKey(0, KEY_LEFT_BRACKET)
        '{' -> TypedKey(MOD_LEFT_SHIFT, KEY_LEFT_BRACKET)
        ']' -> TypedKey(0, KEY_RIGHT_BRACKET)
        '}' -> TypedKey(MOD_LEFT_SHIFT, KEY_RIGHT_BRACKET)
        '\\' -> TypedKey(0, KEY_BACKSLASH)
        '|' -> TypedKey(MOD_LEFT_SHIFT, KEY_BACKSLASH)
        ';' -> TypedKey(0, KEY_SEMICOLON)
        ':' -> TypedKey(MOD_LEFT_SHIFT, KEY_SEMICOLON)
        '\'' -> TypedKey(0, KEY_QUOTE)
        '"' -> TypedKey(MOD_LEFT_SHIFT, KEY_QUOTE)
        ',' -> TypedKey(0, KEY_COMMA)
        '<' -> TypedKey(MOD_LEFT_SHIFT, KEY_COMMA)
        '.' -> TypedKey(0, KEY_DOT)
        '>' -> TypedKey(MOD_LEFT_SHIFT, KEY_DOT)
        '/' -> TypedKey(0, KEY_SLASH)
        '?' -> TypedKey(MOD_LEFT_SHIFT, KEY_SLASH)
        '!' -> TypedKey(MOD_LEFT_SHIFT, KEY_1)
        '@' -> TypedKey(MOD_LEFT_SHIFT, KEY_2)
        '#' -> TypedKey(MOD_LEFT_SHIFT, KEY_3)
        '$' -> TypedKey(MOD_LEFT_SHIFT, KEY_4)
        '%' -> TypedKey(MOD_LEFT_SHIFT, KEY_5)
        '^' -> TypedKey(MOD_LEFT_SHIFT, KEY_6)
        '&' -> TypedKey(MOD_LEFT_SHIFT, KEY_7)
        '*' -> TypedKey(MOD_LEFT_SHIFT, KEY_8)
        '(' -> TypedKey(MOD_LEFT_SHIFT, KEY_9)
        ')' -> TypedKey(MOD_LEFT_SHIFT, KEY_0)
        else -> null
    }

    fun keyboardReport(modifier: Int, vararg keys: Int): ByteArray {
        val report = ByteArray(8)
        report[0] = modifier.toByte()
        keys.take(6).forEachIndexed { index, key -> report[2 + index] = key.toByte() }
        return report
    }

    fun keyboardRelease(): ByteArray = ByteArray(8)

    fun mouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int, pan: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-127, 127).toByte(),
        dy.coerceIn(-127, 127).toByte(),
        wheel.coerceIn(-127, 127).toByte(),
        pan.coerceIn(-127, 127).toByte()
    )

    fun consumerReport(usage: Int): ByteArray = byteArrayOf(
        (usage and 0xFF).toByte(),
        ((usage shr 8) and 0xFF).toByte()
    )

    fun clampByte(v: Int): Byte = v.coerceIn(-127, 127).toByte()

    /** 指针整体增益：设置值仍为 40%–100%，实际位移在此基础上再放大 50%。 */
    private const val POINTER_GAIN = 1.5f

    fun applySpeed(delta: Float, speedPercent: Float): Int =
        (delta * (speedPercent / 100f) * POINTER_GAIN).roundToInt()
}
