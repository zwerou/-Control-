package com.justl.bluetoothremote

/**
 * HID 报告描述符（采用主流兼容方案）：
 *  - Report ID 1 : 键盘 (8 bytes)
 *  - Report ID 2 : 鼠标 (5 bytes: buttons, X, Y, wheel, pan-horizontal)
 *  - Report ID 3 : 消费者控制/媒体键 (2 bytes)
 *  - Report ID 4 : 游戏手柄 (9 bytes: 11 按钮 + Hat 十字键 + 双摇杆 + 双扳机)
 *
 * 键盘与鼠标的布局与 Android 开源 HID 实现一致，Windows / Mac / Linux / Android TV 兼容性最好。
 */
object HidConstants {
    const val REPORT_ID_KEYBOARD = 1
    const val REPORT_ID_MOUSE = 2
    const val REPORT_ID_CONSUMER = 3
    const val REPORT_ID_GAMEPAD = 4

    val HID_DESCRIPTOR: ByteArray = intArrayOf(
        // ---------- Keyboard (Report ID 1) ----------
        0x05, 0x01,                 // Usage Page (Generic Desktop)
        0x09, 0x06,                 // Usage (Keyboard)
        0xA1, 0x01,                 // Collection (Application)
        0x85, 0x01,                 //   Report ID (1)
        0x05, 0x07,                 //   Usage Page (Keyboard)
        0x19, 0xE0,                 //   Usage Minimum (Left Control)
        0x29, 0xE7,                 //   Usage Maximum (Right GUI)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x01,                 //   Logical Maximum (1)
        0x75, 0x01,                 //   Report Size (1)
        0x95, 0x08,                 //   Report Count (8)
        0x81, 0x02,                 //   Input (Data,Var,Abs) - modifier
        0x75, 0x08,                 //   Report Size (8)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x03,                 //   Input (Const) - reserved
        0x95, 0x06,                 //   Report Count (6)
        0x75, 0x08,                 //   Report Size (8)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x65,                 //   Logical Maximum (101)
        0x05, 0x07,                 //   Usage Page (Keyboard)
        0x19, 0x00,                 //   Usage Minimum (0)
        0x29, 0x65,                 //   Usage Maximum (101)
        0x81, 0x00,                 //   Input (Data,Array) - 6 key slots
        0xC0,                       // End Collection

        // ---------- Mouse (Report ID 2) ----------
        0x05, 0x01,                 // Usage Page (Generic Desktop)
        0x09, 0x02,                 // Usage (Mouse)
        0xA1, 0x01,                 // Collection (Application)
        0x85, 0x02,                 //   Report ID (2)
        0x09, 0x01,                 //   Usage (Pointer)
        0xA1, 0x00,                 //   Collection (Physical)
        0x05, 0x09,                 //     Usage Page (Button)
        0x19, 0x01,                 //     Usage Minimum (1)
        0x29, 0x03,                 //     Usage Maximum (3)
        0x15, 0x00,                 //     Logical Minimum (0)
        0x25, 0x01,                 //     Logical Maximum (1)
        0x75, 0x01,                 //     Report Size (1)
        0x95, 0x03,                 //     Report Count (3)
        0x81, 0x02,                 //     Input (Data,Var,Abs) - 3 buttons
        0x75, 0x05,                 //     Report Size (5)
        0x95, 0x01,                 //     Report Count (1)
        0x81, 0x03,                 //     Input (Const) - padding
        0x05, 0x01,                 //     Usage Page (Generic Desktop)
        0x09, 0x30,                 //     Usage (X)
        0x09, 0x31,                 //     Usage (Y)
        0x15, 0x81,                 //     Logical Minimum (-127)
        0x25, 0x7F,                 //     Logical Maximum (127)
        0x75, 0x08,                 //     Report Size (8)
        0x95, 0x02,                 //     Report Count (2)
        0x81, 0x06,                 //     Input (Data,Var,Rel) - X, Y
        0x09, 0x38,                 //     Usage (Wheel)
        0x15, 0x81,                 //     Logical Minimum (-127)
        0x25, 0x7F,                 //     Logical Maximum (127)
        0x75, 0x08,                 //     Report Size (8)
        0x95, 0x01,                 //     Report Count (1)
        0x81, 0x06,                 //     Input (Data,Var,Rel) - wheel (vertical scroll)
        0x05, 0x0C,                 //     Usage Page (Consumer)
        0x0A, 0x38, 0x02,           //     Usage (AC Pan) - horizontal scroll
        0x15, 0x81,                 //     Logical Minimum (-127)
        0x25, 0x7F,                 //     Logical Maximum (127)
        0x75, 0x08,                 //     Report Size (8)
        0x95, 0x01,                 //     Report Count (1)
        0x81, 0x06,                 //     Input (Data,Var,Rel) - pan (horizontal scroll)
        0xC0,                       //   End Collection
        0xC0,                       // End Collection

        // ---------- Consumer Control (Report ID 3) ----------
        0x05, 0x0C,                 // Usage Page (Consumer)
        0x09, 0x01,                 // Usage (Consumer Control)
        0xA1, 0x01,                 // Collection (Application)
        0x85, 0x03,                 //   Report ID (3)
        0x75, 0x10,                 //   Report Size (16)
        0x95, 0x01,                 //   Report Count (1)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x26, 0xFF, 0x03,           //   Logical Maximum (1023)
        0x19, 0x00,                 //   Usage Minimum (0)
        0x2A, 0xFF, 0x03,           //   Usage Maximum (1023)
        0x81, 0x00,                 //   Input (Data,Array)
        0xC0,                       // End Collection

        // ---------- Game Pad (Report ID 4) ----------
        // 10 字节报告，字段按**主机实际的读取位置**对齐（多次实测反推得出）：
        //
        //   [0] 左摇杆 X      [1] 左摇杆 Y
        //   [2] 右摇杆 X      [3] 右摇杆 Y
        //   [4] Hat（标准位置，保险用）
        //   [5] 按钮 1-8      A / B / X / Y / LB / RB / LT / RT
        //   [6] Hat 副本（保险用）
        //   [7] 右摇杆 Y 副本
        //   [8] 低 4 位 = 按钮 9-12（View / Menu / L3 / R3）
        //       高 4 位 = **Hat（主机真正读十字键的位置）**
        //   [9] 低 4 位 = **Hat（主机把十字键读在最后一字节的低 4 位）**
        //       高 4 位 = 按钮 13-16（**Guide = bit4，值 0x10**）
        //
        // 主机的实际读法：把**报告最后一字节 [9]** 拆成「低 4 位 Hat + 高 4 位按钮」。
        //   实测对比：v1.11.10 把 Guide 写成 0x11 → bit0 落在低 4 位被读成 Hat=上、
        //   bit4 落在高 4 位 Guide 生效；v1.11.11 只写 0x01 → 只剩上、Guide 失效。
        //   据此确认低 4 位是 Hat、高 4 位是按钮。本版把二者对调，四键恢复、Guide 不串。
        //
        // Hat 编码用标准 HID D-pad 0..7：0 上、2 右、4 下、6 左（1/3/5/7 为四个斜向），
        // 15 超出 Logical 范围 = Null 居中。四个冗余位置（[4]/[6]/[8]高4位/[9]低4位）
        // 都写同一标准编码，兼容不同主机的解析偏移；Guide 独立占按钮位，不碰 Hat。
        0x05, 0x01,                 // Usage Page (Generic Desktop)
        0x09, 0x05,                 // Usage (Game Pad)
        0xA1, 0x01,                 // Collection (Application)
        0x85, 0x04,                 //   Report ID (4)
        // ---- 四个摇杆轴 [0..3] ----
        0x05, 0x01,                 //   Usage Page (Generic Desktop)
        0x09, 0x30,                 //   Usage (X)  - 左摇杆 X
        0x09, 0x31,                 //   Usage (Y)  - 左摇杆 Y
        0x09, 0x32,                 //   Usage (Z)  - 右摇杆 X
        0x09, 0x35,                 //   Usage (Rz) - 右摇杆 Y
        0x15, 0x00,                 //   Logical Minimum (0)
        0x26, 0xFF, 0x00,           //   Logical Maximum (255)
        0x75, 0x08,                 //   Report Size (8)
        0x95, 0x04,                 //   Report Count (4)
        0x81, 0x02,                 //   Input - [0..3]
        // ---- Hat（标准位置）[4] ----
        0x09, 0x39,                 //   Usage (Hat switch)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x07,                 //   Logical Maximum (7)
        0x35, 0x00,                 //   Physical Minimum (0)
        0x46, 0x3B, 0x01,           //   Physical Maximum (315)
        0x65, 0x14,                 //   Unit (Eng Rot: Degree)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x42,                 //   Input (Data,Var,Abs,Null State)
        0x65, 0x00,                 //   Unit (None)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x03,                 //   Input (Const) - [4]
        // ---- 按钮 1-8 [5] ----
        0x05, 0x09,                 //   Usage Page (Button)
        0x19, 0x01,                 //   Usage Minimum (Button 1)
        0x29, 0x08,                 //   Usage Maximum (Button 8)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x01,                 //   Logical Maximum (1)
        0x75, 0x01,                 //   Report Size (1)
        0x95, 0x08,                 //   Report Count (8)
        0x81, 0x02,                 //   Input - [5]
        // ---- Hat 副本 [6] ----
        0x05, 0x01,                 //   Usage Page (Generic Desktop)
        0x09, 0x39,                 //   Usage (Hat switch)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x07,                 //   Logical Maximum (7)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x42,                 //   Input (Data,Var,Abs,Null State)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x03,                 //   Input (Const) - [6]
        // ---- 右摇杆 Y 副本（声明成 Rx）[7] ----
        0x05, 0x01,                 //   Usage Page (Generic Desktop)
        0x09, 0x33,                 //   Usage (Rx)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x26, 0xFF, 0x00,           //   Logical Maximum (255)
        0x75, 0x08,                 //   Report Size (8)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x02,                 //   Input - [7]
        // ---- [8] 低 4 位按钮 9-12 + 高 4 位 Hat（主机实际读法）----
        0x05, 0x09,                 //   Usage Page (Button)
        0x19, 0x09,                 //   Usage Minimum (Button 9)
        0x29, 0x0C,                 //   Usage Maximum (Button 12)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x01,                 //   Logical Maximum (1)
        0x75, 0x01,                 //   Report Size (1)
        0x95, 0x04,                 //   Report Count (4)
        0x81, 0x02,                 //   Input - [8] 低 4 位
        0x05, 0x01,                 //   Usage Page (Generic Desktop)
        0x09, 0x39,                 //   Usage (Hat switch)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x07,                 //   Logical Maximum (7)
        0x35, 0x00,                 //   Physical Minimum (0)
        0x46, 0x3B, 0x01,           //   Physical Maximum (315)
        0x65, 0x14,                 //   Unit (Eng Rot: Degree)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x42,                 //   Input (Data,Var,Abs,Null State) - [8] 高 4 位
        0x65, 0x00,                 //   Unit (None)
        // ---- [9] 低 4 位 Hat + 高 4 位按钮 13-16 ----
        // 实测主机把最后一字节 [9] 的低 4 位读成 Hat、高 4 位读成按钮。
        // 上一版写反了：Hat 在高 4 位主机不读（四键全废），Guide 在低 4 位（值 1）
        // 又正好被读成 Hat=1=上。这里对调后两者互不干扰。
        0x05, 0x01,                 //   Usage Page (Generic Desktop)
        0x09, 0x39,                 //   Usage (Hat switch)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x07,                 //   Logical Maximum (7)
        0x35, 0x00,                 //   Physical Minimum (0)
        0x46, 0x3B, 0x01,           //   Physical Maximum (315)
        0x65, 0x14,                 //   Unit (Eng Rot: Degree)
        0x75, 0x04,                 //   Report Size (4)
        0x95, 0x01,                 //   Report Count (1)
        0x81, 0x42,                 //   Input (Data,Var,Abs,Null State) - [9] 低 4 位
        0x65, 0x00,                 //   Unit (None)
        0x05, 0x09,                 //   Usage Page (Button)
        0x19, 0x0D,                 //   Usage Minimum (Button 13)
        0x29, 0x10,                 //   Usage Maximum (Button 16)
        0x15, 0x00,                 //   Logical Minimum (0)
        0x25, 0x01,                 //   Logical Maximum (1)
        0x75, 0x01,                 //   Report Size (1)
        0x95, 0x04,                 //   Report Count (4)
        0x81, 0x02,                 //   Input - [9] 高 4 位（Guide = 按钮 13）
        0xC0                        // End Collection
    ).map { it.toByte() }.toByteArray()

    // ---- Consumer Control Usage IDs ----
    const val CONSUMER_VOLUME_UP = 0xE9
    const val CONSUMER_VOLUME_DOWN = 0xEA
    const val CONSUMER_MUTE = 0xE2
    const val CONSUMER_PLAY_PAUSE = 0xCD
    const val CONSUMER_NEXT_TRACK = 0xB5
    const val CONSUMER_PREV_TRACK = 0xB6
    const val CONSUMER_STOP = 0xB7
    const val CONSUMER_HOME = 0x223
    const val CONSUMER_BACK = 0x224
    /** 安卓「最近任务 / 多任务」键：安卓 TV/盒子普遍把 0x225 映射为 KEYCODE_APP_SWITCH。 */
    const val CONSUMER_TASKS = 0x225
    const val CONSUMER_FORWARD = 0x225
    const val CONSUMER_SNAPSHOT = 0xE12
    // ---- 扩充的 Consumer Control Usage IDs ----
    const val CONSUMER_FAST_FORWARD = 0xB3
    const val CONSUMER_REWIND = 0xB4
    const val CONSUMER_EJECT = 0xB8
    const val CONSUMER_REFRESH = 0x197
    const val CONSUMER_SEARCH = 0x221
    const val CONSUMER_SLEEP = 0xCF
    const val CONSUMER_BRIGHTNESS_UP = 0x6F
    const val CONSUMER_BRIGHTNESS_DOWN = 0x70
    const val CONSUMER_EMAIL = 0x18A
    const val CONSUMER_CALCULATOR = 0x192
    const val CONSUMER_BROWSER = 0x194
}
