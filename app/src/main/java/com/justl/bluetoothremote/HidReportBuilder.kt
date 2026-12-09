package com.justl.bluetoothremote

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
    // 系统键：0x65 = Application / Menu（安卓 KEYCODE_MENU，Windows 右键菜单键）
    //         0x66 = Power（Windows 睡眠，安卓映射 KEYCODE_POWER）
    const val KEY_MENU = 0x65
    const val KEY_POWER = 0x66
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

    // 数字小键盘（标准 HID usage 0x53–0x63，落在键盘描述符 0x00–0x65 范围内）
    const val KEY_NUM_LOCK = 0x53
    const val KEY_KP_DIV = 0x54; const val KEY_KP_MUL = 0x55
    const val KEY_KP_SUB = 0x56; const val KEY_KP_ADD = 0x57
    const val KEY_KP_ENTER = 0x58
    const val KEY_KP_1 = 0x59; const val KEY_KP_2 = 0x5A; const val KEY_KP_3 = 0x5B
    const val KEY_KP_4 = 0x5C; const val KEY_KP_5 = 0x5D; const val KEY_KP_6 = 0x5E
    const val KEY_KP_7 = 0x5F; const val KEY_KP_8 = 0x60; const val KEY_KP_9 = 0x61
    const val KEY_KP_0 = 0x62; const val KEY_KP_DOT = 0x63

    // 鼠标按键位
    const val MOUSE_LEFT = 0x01
    const val MOUSE_RIGHT = 0x02
    const val MOUSE_MIDDLE = 0x04

    /**
     * 手柄报告（10 字节），字节位置与描述符严格一致：
     *
     * [0] 左摇杆 X、[1] 左摇杆 Y、[2] 右摇杆 X、[3] 右摇杆 Y、
     * [4] Hat、[5] 按钮 1-8、[6] Hat 副本、[7] 右摇杆 Y 副本、
     * [8] 低 4 位按钮 9-12 + 高 4 位 Hat、
     * [9] 低 4 位 = **Hat**（主机实际读取的位置）、高 4 位 = 按钮 13-16（Guide = bit4）。
     *
     * 实测定位（v1.11.10 vs v1.11.11 的唯一差别）：主机把最后一字节 [9] 的
     * **低 4 位读成 Hat、高 4 位读成按钮**。之前写反了 —— Hat 放在高 4 位主机不读，
     * Guide 放低 4 位（值 1）又正好被读成 Hat=1=上。现在二者对调：
     * Guide 值 1 移到高 4 位（0x10），低 4 位只留给真正的 Hat，互不串扰。
     *
     * Hat 编码用标准 HID（D-pad）0..7 + Null：0 上、2 右、4 下、6 左，
     * 1/3/5/7 为四个斜向，15 = 居中（Null State）。
     *
     * 关键教训：主机按标准 0..7 解读 Hat 的 4 位值。曾改成 1..8（1上/3右/5下/7左、0居中），
     * 结果居中值 0 被主机读成「上」（按 Guide 就串上键），四方向 1/3/5/7 被读成斜向、
     * 游戏不响应（看似四键全废）。字节位置怎么调都没用 —— 根子是编码。
     * 恢复 v1.11.4 验证过的标准编码后，四键与 Guide 互不串扰。
     *
     * 扳机不进轴槽位 —— 只占按钮位，避免被当成右摇杆 Y 拖着走。
     */
    fun gamepadReport(
        buttons: Int,
        hat: Int = HAT_CENTER,
        lx: Int = 128,
        ly: Int = 128,
        rx: Int = 128,
        ry: Int = 128
    ): ByteArray {
        val h = hat.coerceIn(0, 15)
        val ryv = ry.coerceIn(0, 255)
        // [9] 低 4 位 = Hat、高 4 位 = 按钮 13-16（实测主机的读取方式）。
        // Guide（按钮 13）写进高 4 位 → 值 1 变成 0x10，不会落在低 4 位被读成 Hat=上。
        return byteArrayOf(
            lx.coerceIn(0, 255).toByte(),
            ly.coerceIn(0, 255).toByte(),
            rx.coerceIn(0, 255).toByte(),
            ryv.toByte(),
            (h and 0x0F).toByte(),
            (buttons and 0xFF).toByte(),
            (h and 0x0F).toByte(),
            ryv.toByte(),
            ((((buttons shr 8) and 0x0F) or (h shl 4)) and 0xFF).toByte(),
            ((((buttons shr 12) and 0x0F) shl 4 or (h and 0x0F)) and 0xFF).toByte()
        )
    }

    /** Hat 居中（Null State）：标准 0..7 范围外的值，15 = 全 1，主机稳定识别为居中。 */
    const val HAT_CENTER = 15

    fun keyboardReport(modifier: Int, vararg keys: Int): ByteArray {
        val report = ByteArray(8)
        report[0] = modifier.toByte()
        keys.take(6).forEachIndexed { index, key -> report[2 + index] = key.toByte() }
        return report
    }

    fun keyboardRelease(): ByteArray = ByteArray(8)

    /** 单条 HID 报告每个 8 位轴的有效上限（有符号字节）。 */
    const val MOUSE_AXIS_MAX = 127
    /** 单次位移最多拆成多少条报告：防异常大值灌爆发送线程，正常位移远达不到。 */
    private const val MAX_MOUSE_REPORTS = 32

    fun mouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int, pan: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-MOUSE_AXIS_MAX, MOUSE_AXIS_MAX).toByte(),
        dy.coerceIn(-MOUSE_AXIS_MAX, MOUSE_AXIS_MAX).toByte(),
        wheel.coerceIn(-MOUSE_AXIS_MAX, MOUSE_AXIS_MAX).toByte(),
        pan.coerceIn(-MOUSE_AXIS_MAX, MOUSE_AXIS_MAX).toByte()
    )

    /**
     * 把一次累计位移拆成多条 8 位鼠标报告，每条各轴都在 -127..127 内。
     *
     * HID 相对位移是单字节，旧实现只发一条并 [coerceIn] 截断，超过 127 的部分被直接丢弃，
     * 快速滑动 / 飞鼠大幅转动时表现为「指针少走一截、高速不跟手」。这里把超界部分拆成
     * 连续多条报告按序发出，位移总量守恒；各轴独立拆分、对齐到相同条数，短轴补 0。
     *
     * 返回空列表表示没有位移（按键状态报告由调用方按需单独发）。
     */
    fun mouseMoveReports(
        buttons: Int,
        dx: Int,
        dy: Int,
        wheel: Int,
        pan: Int = 0
    ): List<ByteArray> {
        fun split(v: Int, out: MutableList<Int>) {
            var left = v
            while (left != 0 && out.size < MAX_MOUSE_REPORTS) {
                val step = left.coerceIn(-MOUSE_AXIS_MAX, MOUSE_AXIS_MAX)
                out.add(step)
                left -= step
            }
        }
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        val ws = ArrayList<Int>(); val ps = ArrayList<Int>()
        split(dx, xs); split(dy, ys); split(wheel, ws); split(pan, ps)
        val n = maxOf(xs.size, ys.size, ws.size, ps.size)
        if (n == 0) return emptyList()
        val b = buttons and 0x07
        val reports = ArrayList<ByteArray>(n)
        for (i in 0 until n) {
            reports += byteArrayOf(
                b.toByte(),
                xs.getOrElse(i) { 0 }.toByte(),
                ys.getOrElse(i) { 0 }.toByte(),
                ws.getOrElse(i) { 0 }.toByte(),
                ps.getOrElse(i) { 0 }.toByte()
            )
        }
        return reports
    }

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
