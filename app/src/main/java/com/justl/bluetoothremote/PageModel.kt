package com.justl.bluetoothremote

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 页面模型：自由画布 + 5×9 网格。
 *
 * 每个页面由一组 [PageItem] 组成，位置与尺寸都用**归一化坐标**（0..1）描述，
 * 但会吸附到 [PageGrid] 定义的网格上：横向 5 格、竖向 9 格。
 * 这样横竖屏、不同分辨率共用同一份布局，编辑时按键又能自动对齐。
 */

/**
 * 底层布局网格：横向 5 格、竖向 9 格。
 * 触控板默认占 4×4 格，滚动条默认 1×3 格，普通按键 1×1 格。
 */
object PageGrid {
    const val COLS = 5
    const val ROWS = 9
    const val CELL_W = 1f / COLS   // 0.2
    const val CELL_H = 1f / ROWS   // ≈0.111

    /** 第 col 列（跨 spanX 格）的中心横坐标。 */
    fun cx(col: Int, spanX: Int = 1): Float = (col + spanX / 2f) * CELL_W

    /** 第 row 行（跨 spanY 格）的中心纵坐标。 */
    fun cy(row: Int, spanY: Int = 1): Float = (row + spanY / 2f) * CELL_H
}

/** 功能选择面板的一组按键：cols 控制每行列数，compact 用小键帽（字母 / 数字 / F 键）。 */
data class PickerGroup(
    val title: String,
    val actions: List<ButtonAction>,
    val cols: Int = 3,
    val compact: Boolean = false
)

/** 按压行为，决定渲染层用哪种手势修饰符。 */
enum class PressMode { CLICK, REPEAT, HOLD }

/**
 * 一个可绑定到按键的功能。id 为持久化用的稳定标识，不要随意改动。
 * icon 为图标 key，由 UI 层映射到具体 ImageVector；空串表示以文字图形显示。
 */
enum class ButtonAction(
    val id: String,
    val label: String,
    val hint: String,
    val icon: String,
    val press: PressMode,
    /** 键面文字：有值时按键以它为主显示（如 F5 键主显 F5），图标只做辅助。 */
    val keyFace: String = "",
    /** 非 0 时直接按这个 HID 键码发送，字母 / 数字 / F 键共用同一条发送逻辑。 */
    val hidKey: Int = 0,
    /** 组合键的修饰键位（Ctrl / Shift / Alt / Win），与 hidKey 一起发送。 */
    val mod: Int = 0
) {
    // ---- 功能键 F1–F12 ----
    F1("f1", "F1", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F1),
    F2("f2", "F2", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F2),
    F3("f3", "F3", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F3),
    F4("f4", "F4", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F4),
    F5("f5", "F5", "刷新 · 全屏", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F5),
    F6("f6", "F6", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F6),
    F7("f7", "F7", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F7),
    F8("f8", "F8", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F8),
    F9("f9", "F9", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F9),
    F10("f10", "F10", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F10),
    F11("f11", "F11", "全屏", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F11),
    F12("f12", "F12", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F12),

    // ---- 编辑键 ----
    ESC("esc", "Esc", "退出", "", PressMode.CLICK),
    TAB("tab", "Tab", "切换焦点", "", PressMode.CLICK),
    ENTER("enter", "Enter", "确认", "", PressMode.CLICK),
    SPACE("space", "空格", "翻页", "", PressMode.CLICK),
    BACKSPACE("backspace", "⌫", "退格", "", PressMode.HOLD),
    DEL("del", "Del", "删除", "", PressMode.HOLD),

    // ---- 演示 / 翻页 ----
    PAGE_UP("page_up", "PgUp", "上一页", "page_up", PressMode.CLICK),
    PAGE_DOWN("page_down", "PgDn", "下一页", "page_down", PressMode.CLICK),
    BLACK_SCREEN("black", "B", "黑屏", "", PressMode.CLICK),

    // ---- 媒体 ----
    PLAY_PAUSE("play_pause", "播放", "", "play_pause", PressMode.CLICK),
    PREV_TRACK("prev_track", "上一曲", "", "prev_track", PressMode.CLICK),
    NEXT_TRACK("next_track", "下一曲", "", "next_track", PressMode.CLICK),

    // ---- 音量 ----
    VOL_UP("vol_up", "音量+", "", "vol_up", PressMode.REPEAT),
    MUTE("mute", "静音", "", "mute", PressMode.CLICK),
    VOL_DOWN("vol_down", "音量−", "", "vol_down", PressMode.REPEAT),

    // ---- 窗口 / 系统 ----
    SWITCH_WIN("switch_win", "切换窗口", "Alt+Tab", "switch", PressMode.CLICK),
    DESKTOP("desktop", "桌面", "Win+D", "home", PressMode.CLICK),
    BACK("back", "后退", "Alt+←", "back", PressMode.CLICK),
    START("start", "开始", "", "windows", PressMode.CLICK),

    // ---- 安卓系统键（直接发 Consumer，不依赖任何模式开关） ----
    ANDROID_BACK("android_back", "安卓返回", "", "android_back", PressMode.CLICK),
    ANDROID_HOME("android_home", "安卓主页", "", "android_home", PressMode.CLICK),
    ANDROID_TASKS("android_tasks", "安卓任务", "", "android_tasks", PressMode.CLICK),

    // ---- 鼠标：三个键共用同款鼠标图标，靠文字区分 ----
    LEFT_CLICK("left_click", "左键", "", "mouse", PressMode.CLICK),
    MIDDLE_CLICK("middle_click", "中键", "", "mouse", PressMode.CLICK),
    RIGHT_CLICK("right_click", "右键", "", "mouse", PressMode.CLICK),
    SCROLL_UP("scroll_up", "上滚", "", "scroll_up", PressMode.REPEAT),
    SCROLL_DOWN("scroll_down", "下滚", "", "scroll_down", PressMode.REPEAT),

    // ---- 面板 ----
    SHORTCUTS("shortcuts", "快捷键", "", "shortcuts", PressMode.CLICK),
    KEYBOARD("keyboard", "键盘", "", "keyboard", PressMode.CLICK),

    // ---- 字母键 ----
    LETTER_A("key_a", "A", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_A),
    LETTER_B("key_b", "B", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_B),
    LETTER_C("key_c", "C", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_C),
    LETTER_D("key_d", "D", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_D),
    LETTER_E("key_e", "E", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_E),
    LETTER_F("key_f", "F", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_F),
    LETTER_G("key_g", "G", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_G),
    LETTER_H("key_h", "H", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_H),
    LETTER_I("key_i", "I", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_I),
    LETTER_J("key_j", "J", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_J),
    LETTER_K("key_k", "K", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_K),
    LETTER_L("key_l", "L", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_L),
    LETTER_M("key_m", "M", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_M),
    LETTER_N("key_n", "N", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_N),
    LETTER_O("key_o", "O", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_O),
    LETTER_P("key_p", "P", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_P),
    LETTER_Q("key_q", "Q", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_Q),
    LETTER_R("key_r", "R", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_R),
    LETTER_S("key_s", "S", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_S),
    LETTER_T("key_t", "T", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_T),
    LETTER_U("key_u", "U", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_U),
    LETTER_V("key_v", "V", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_V),
    LETTER_W("key_w", "W", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_W),
    LETTER_X("key_x", "X", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_X),
    LETTER_Y("key_y", "Y", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_Y),
    LETTER_Z("key_z", "Z", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_Z),

    // ---- 数字键 ----
    DIGIT_1("num_1", "1", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_1),
    DIGIT_2("num_2", "2", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_2),
    DIGIT_3("num_3", "3", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_3),
    DIGIT_4("num_4", "4", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_4),
    DIGIT_5("num_5", "5", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_5),
    DIGIT_6("num_6", "6", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_6),
    DIGIT_7("num_7", "7", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_7),
    DIGIT_8("num_8", "8", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_8),
    DIGIT_9("num_9", "9", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_9),
    DIGIT_0("num_0", "0", "", "", PressMode.CLICK, hidKey = HidReportBuilder.KEY_0),

    // ---- 符号键 ----
    MINUS("sym_minus", "减号", "", "", PressMode.CLICK, keyFace = "-", hidKey = HidReportBuilder.KEY_MINUS),
    EQUAL("sym_equal", "等号", "", "", PressMode.CLICK, keyFace = "=", hidKey = HidReportBuilder.KEY_EQUAL),
    LBRACKET("sym_lbracket", "左方括号", "", "", PressMode.CLICK, keyFace = "[", hidKey = HidReportBuilder.KEY_LEFT_BRACKET),
    RBRACKET("sym_rbracket", "右方括号", "", "", PressMode.CLICK, keyFace = "]", hidKey = HidReportBuilder.KEY_RIGHT_BRACKET),
    BACKSLASH("sym_backslash", "反斜杠", "", "", PressMode.CLICK, keyFace = "\\", hidKey = HidReportBuilder.KEY_BACKSLASH),
    SEMICOLON("sym_semicolon", "分号", "", "", PressMode.CLICK, keyFace = ";", hidKey = HidReportBuilder.KEY_SEMICOLON),
    QUOTE("sym_quote", "单引号", "", "", PressMode.CLICK, keyFace = "'", hidKey = HidReportBuilder.KEY_QUOTE),
    BACKTICK("sym_backtick", "反引号", "", "", PressMode.CLICK, keyFace = "`", hidKey = HidReportBuilder.KEY_BACKTICK),
    COMMA("sym_comma", "逗号", "", "", PressMode.CLICK, keyFace = ",", hidKey = HidReportBuilder.KEY_COMMA),
    DOT("sym_dot", "句点", "", "", PressMode.CLICK, keyFace = ".", hidKey = HidReportBuilder.KEY_DOT),
    SLASH("sym_slash", "斜杠", "", "", PressMode.CLICK, keyFace = "/", hidKey = HidReportBuilder.KEY_SLASH),

    // ---- 编辑 / 导航 ----
    INSERT("insert", "插入", "", "", PressMode.CLICK, keyFace = "Ins", hidKey = HidReportBuilder.KEY_INSERT),
    HOME_KEY("home", "回到行首", "", "", PressMode.CLICK, keyFace = "Home", hidKey = HidReportBuilder.KEY_HOME),
    END_KEY("end", "跳到行尾", "", "", PressMode.CLICK, keyFace = "End", hidKey = HidReportBuilder.KEY_END),
    ARROW_UP("arrow_up", "方向上", "", "", PressMode.CLICK, keyFace = "↑", hidKey = HidReportBuilder.KEY_UP_ARROW),
    ARROW_DOWN("arrow_down", "方向下", "", "", PressMode.CLICK, keyFace = "↓", hidKey = HidReportBuilder.KEY_DOWN_ARROW),
    ARROW_LEFT("arrow_left", "方向左", "", "", PressMode.CLICK, keyFace = "←", hidKey = HidReportBuilder.KEY_LEFT_ARROW),
    ARROW_RIGHT("arrow_right", "方向右", "", "", PressMode.CLICK, keyFace = "→", hidKey = HidReportBuilder.KEY_RIGHT_ARROW),
    CAPS_LOCK("caps", "大写锁定", "", "", PressMode.CLICK, keyFace = "Caps", hidKey = HidReportBuilder.KEY_CAPS_LOCK),
    PRINT_SCREEN("print_screen", "截屏", "", "", PressMode.CLICK, keyFace = "PrtSc", hidKey = HidReportBuilder.KEY_PRINT_SCREEN),

    // ---- 常用组合键：hidKey + mod 一次发完 ----
    COPY("copy", "复制", "Ctrl+C", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_C, mod = HidReportBuilder.MOD_LEFT_CTRL),
    PASTE("paste", "粘贴", "Ctrl+V", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_V, mod = HidReportBuilder.MOD_LEFT_CTRL),
    CUT("cut", "剪切", "Ctrl+X", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_X, mod = HidReportBuilder.MOD_LEFT_CTRL),
    UNDO("undo", "撤销", "Ctrl+Z", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_Z, mod = HidReportBuilder.MOD_LEFT_CTRL),
    REDO("redo", "重做", "Ctrl+Y", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_Y, mod = HidReportBuilder.MOD_LEFT_CTRL),
    SELECT_ALL("select_all", "全选", "Ctrl+A", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_A, mod = HidReportBuilder.MOD_LEFT_CTRL),
    SAVE("save", "保存", "Ctrl+S", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_S, mod = HidReportBuilder.MOD_LEFT_CTRL),
    FIND("find", "查找", "Ctrl+F", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_F, mod = HidReportBuilder.MOD_LEFT_CTRL),
    NEW_TAB("new_tab", "新标签", "Ctrl+T", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_T, mod = HidReportBuilder.MOD_LEFT_CTRL),
    CLOSE_TAB("close_tab", "关标签", "Ctrl+W", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_W, mod = HidReportBuilder.MOD_LEFT_CTRL),
    REOPEN_TAB("reopen_tab", "恢复标签", "Ctrl+Shift+T", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_T,
        mod = HidReportBuilder.MOD_LEFT_CTRL or HidReportBuilder.MOD_LEFT_SHIFT),
    TASK_MGR("task_mgr", "任务管理", "Ctrl+Shift+Esc", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_ESC,
        mod = HidReportBuilder.MOD_LEFT_CTRL or HidReportBuilder.MOD_LEFT_SHIFT),
    ALT_F4("alt_f4", "关窗口", "Alt+F4", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_F4, mod = HidReportBuilder.MOD_LEFT_ALT),
    WIN_E("win_e", "文件管理", "Win+E", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_E, mod = HidReportBuilder.MOD_LEFT_GUI),
    WIN_R("win_r", "运行", "Win+R", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_R, mod = HidReportBuilder.MOD_LEFT_GUI),
    LOCK_PC("lock", "锁屏", "Win+L", "", PressMode.CLICK,
        hidKey = HidReportBuilder.KEY_L, mod = HidReportBuilder.MOD_LEFT_GUI),

    // ---- 媒体 / 导航补充 ----
    STOP("stop", "停止", "", "", PressMode.CLICK, keyFace = "■"),
    FORWARD("forward", "前进", "Alt+→", "", PressMode.CLICK, keyFace = "→");

    companion object {
        fun fromId(id: String?): ButtonAction? = entries.find { it.id == id }
            ?: if (id == "fullscreen") F5 else null   // 旧版「全屏」动作并入 F5

        /** 功能选择面板的分组，顺序即展示顺序；cols / compact 控制紧凑键盘区。 */
        val PICKER_GROUPS: List<PickerGroup> = listOf(
            PickerGroup(
                "常用",
                listOf(
                    ESC, ENTER, TAB, SPACE, BACKSPACE, DEL,
                    PLAY_PAUSE, VOL_UP, VOL_DOWN, MUTE,
                    LEFT_CLICK, RIGHT_CLICK, F5, F11, PAGE_UP, PAGE_DOWN, SWITCH_WIN, DESKTOP
                ),
                cols = 3
            ),
            // 字母 / 数字 / 符号合并到「键盘区」，一次进入按小节查找，不用在多个分类间切换
            PickerGroup(
                "键盘区",
                listOf(
                    LETTER_A, LETTER_B, LETTER_C, LETTER_D, LETTER_E, LETTER_F, LETTER_G, LETTER_H,
                    LETTER_I, LETTER_J, LETTER_K, LETTER_L, LETTER_M, LETTER_N, LETTER_O, LETTER_P,
                    LETTER_Q, LETTER_R, LETTER_S, LETTER_T, LETTER_U, LETTER_V, LETTER_W, LETTER_X,
                    LETTER_Y, LETTER_Z,
                    DIGIT_1, DIGIT_2, DIGIT_3, DIGIT_4, DIGIT_5, DIGIT_6, DIGIT_7, DIGIT_8, DIGIT_9, DIGIT_0,
                    MINUS, EQUAL, LBRACKET, RBRACKET, BACKSLASH, SEMICOLON, QUOTE, BACKTICK, COMMA, DOT, SLASH
                ),
                cols = 6, compact = true
            ),
            PickerGroup("功能键", listOf(F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12), cols = 4, compact = true),
            PickerGroup(
                "快捷键",
                listOf(
                    COPY, PASTE, CUT, UNDO, REDO, SELECT_ALL,
                    SAVE, FIND, NEW_TAB, CLOSE_TAB, REOPEN_TAB,
                    TASK_MGR, ALT_F4, WIN_E, WIN_R, LOCK_PC
                ),
                cols = 3
            ),
            PickerGroup(
                "编辑 / 导航",
                listOf(
                    ENTER, TAB, SPACE, BACKSPACE, DEL,
                    INSERT, HOME_KEY, END_KEY,
                    ARROW_UP, ARROW_DOWN, ARROW_LEFT, ARROW_RIGHT,
                    CAPS_LOCK, PAGE_UP, PAGE_DOWN
                ),
                cols = 4
            ),
            PickerGroup(
                "系统 / 导航",
                listOf(START, BACK, FORWARD, DESKTOP, SWITCH_WIN, PRINT_SCREEN),
                cols = 4
            ),
            PickerGroup(
                "鼠标",
                listOf(LEFT_CLICK, MIDDLE_CLICK, RIGHT_CLICK, SCROLL_UP, SCROLL_DOWN),
                cols = 3
            ),
            PickerGroup(
                "媒体 / 音量",
                listOf(PLAY_PAUSE, PREV_TRACK, NEXT_TRACK, STOP, VOL_UP, MUTE, VOL_DOWN),
                cols = 3
            ),
            PickerGroup("演示", listOf(ESC, PAGE_UP, PAGE_DOWN, BLACK_SCREEN, F5, F11), cols = 3),
            PickerGroup("安卓键", listOf(ANDROID_BACK, ANDROID_HOME, ANDROID_TASKS), cols = 3),
            PickerGroup("面板", listOf(SHORTCUTS, KEYBOARD), cols = 3)
        )
    }
}

/** 页面上的元素类型。方向盘 / 触控板 / 滚动条 / 音量条都是和按键平级的组件。 */
enum class ItemKind(val key: String, val label: String) {
    KEY("key", "按键"),
    DPAD("dpad", "方向盘"),
    TOUCHPAD("touchpad", "触控板"),
    SCROLL("scroll", "滚动条"),
    VOLUME("volume", "音量条");

    /** 只有方向盘强制等比（2×2、3×3…）；按键可以自由宽高，如 2×1、1×2、3×2。 */
    val uniform: Boolean get() = this == DPAD

    /**
     * 新建时的宽度格数：一律用最小形态落地，添加后再拖右下角放大。
     * 方向盘最小 2×2，触控板最小 3×2（内部触控板 2 格 + 滚动条半格），音量条 1×3。
     */
    val defaultCols: Int
        get() = when (this) {
            KEY -> 1
            DPAD -> 2
            TOUCHPAD -> 3
            SCROLL -> 1
            VOLUME -> 1
        }

    /** 新建时的高度格数：与 [defaultCols] 一起构成最小形态。 */
    val defaultRows: Int
        get() = when (this) {
            KEY -> 1
            DPAD -> 2
            TOUCHPAD -> 2
            SCROLL -> 3
            VOLUME -> 3
        }

    companion object {
        fun fromKey(k: String?): ItemKind = entries.find { it.key == k } ?: KEY
    }
}

/**
 * 页面上的一个元素。
 *
 * @param cx 中心点横坐标，0..1（相对可用宽度），对齐到 1/5 网格
 * @param cy 中心点纵坐标，0..1（相对可用高度），对齐到 1/10 网格
 * @param w  宽度，0..1，通常是 0.2 的整数倍
 * @param h  高度，0..1，通常是 0.1 的整数倍
 */
data class PageItem(
    val id: String,
    val kind: ItemKind,
    val action: ButtonAction? = null,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    /** 触控板内部的比例：左侧触控板占总宽度的百分比，右侧为滚动条。其他类型忽略。 */
    val split: Float = 0.8f
) {
    fun moved(nx: Float, ny: Float) = copy(cx = nx, cy = ny)
    fun resized(nw: Float, nh: Float) = copy(w = nw, h = nh)
    fun withAction(a: ButtonAction) = copy(action = a)

    fun toJson(): JSONObject = JSONObject().apply {
        put("i", id)
        put("k", kind.key)
        if (action != null) put("a", action.id)
        put("x", cx.toDouble())
        put("y", cy.toDouble())
        put("w", w.toDouble())
        put("h", h.toDouble())
        if (kind == ItemKind.TOUCHPAD) put("s", split.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject): PageItem? {
            val id = o.optString("i", "")
            if (id.isBlank()) return null
            val kind = ItemKind.fromKey(o.optString("k", "key"))
            val action = ButtonAction.fromId(o.optString("a", ""))
            if (kind == ItemKind.KEY && action == null) return null
            val wRaw = o.optDouble("w", PageGrid.CELL_W.toDouble()).toFloat().coerceIn(0.06f, 1f)
            val rawH = o.optDouble("h", 0.0).toFloat()
            // 旧版本没有给正方形元素存高度，按类型补一个默认格数
            val hRaw = if (rawH > 0.02f) rawH else when (kind) {
                ItemKind.KEY -> PageGrid.CELL_H
                ItemKind.DPAD -> PageGrid.CELL_H * 3
                ItemKind.SCROLL -> PageGrid.CELL_H * 3
                ItemKind.VOLUME -> PageGrid.CELL_H * 4
                ItemKind.TOUCHPAD -> PageGrid.CELL_H * 4
            }
            var w = wRaw
            var h = hRaw.coerceIn(0.04f, 1f)
            var cx = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f)
            var cy = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)

            // 方向盘：把历史上被写成 1×3 / 2×3 的竖条纠正回正方形。
            // w 是画布宽占比、h 是画布高占比，两者量纲不同，必须先换算成格数再对齐。
            // 取较小边：纠正时只可能比原占位更小，绝不会压到旁边的按键。
            if (kind.uniform) {
                val cols = (w / PageGrid.CELL_W).roundToInt().coerceAtLeast(2)
                val rows = (h / PageGrid.CELL_H).roundToInt().coerceAtLeast(2)
                val side = minOf(cols, rows).coerceAtMost(PageGrid.COLS)
                w = side * PageGrid.CELL_W
                h = side * PageGrid.CELL_H
                val halfW = w / 2f
                val halfH = h / 2f
                cx = cx.coerceIn(halfW, (1f - halfW).coerceAtLeast(halfW))
                cy = cy.coerceIn(halfH, (1f - halfH).coerceAtLeast(halfH))
            }

            return PageItem(
                id = id,
                kind = kind,
                action = action,
                cx = cx,
                cy = cy,
                w = w,
                h = h,
                split = o.optDouble("s", 0.8).toFloat().coerceIn(0.2f, 0.92f)
            )
        }
    }
}

/**
 * 元素占位判定：编辑时不允许把元素放到已被占用的区域。
 *
 * 坐标都是归一化值（0..1）。比较留一点容差——刚好贴边不算重叠，
 * 否则网格吸附后的相邻元素（左边缘 0.2、宽 0.2）会被误判成压在一起。
 */
object PageLayout {
    private const val EPS = 0.001f

    /** 拖动松手时的落点状态：空位可放 / 可与压住的元素互换 / 放不下。 */
    enum class DropState { FREE, SWAP, BLOCKED }

    /** 两个矩形是否真正相交（贴边不算）。 */
    fun overlaps(
        ax: Float, ay: Float, aw: Float, ah: Float,
        bx: Float, by: Float, bw: Float, bh: Float
    ): Boolean =
        ax + aw / 2f > bx - bw / 2f + EPS &&
            bx + bw / 2f > ax - aw / 2f + EPS &&
            ay + ah / 2f > by - bh / 2f + EPS &&
            by + bh / 2f > ay - ah / 2f + EPS

    /** 目标矩形是否压到了别的元素（忽略 [ignoreId] 自己）。 */
    fun isOccupied(
        items: List<PageItem>,
        ignoreId: String?,
        cx: Float, cy: Float, w: Float, h: Float
    ): Boolean = items.any {
        it.id != ignoreId && overlaps(cx, cy, w, h, it.cx, it.cy, it.w, it.h)
    }

    /**
     * 固定左上角向右下放大时，允许的最大宽高（归一化）。
     *
     * 只统计"右边 / 下边"会挡路的元素：纵向有交集才限制宽度，横向有交集才限制高度。
     * 传入的 [w]/[h] 是这次想放到的尺寸，用来判断横向 / 纵向是否真的会碰上。
     */
    fun growLimit(
        items: List<PageItem>,
        ignoreId: String,
        left: Float,
        top: Float,
        w: Float,
        h: Float
    ): Pair<Float, Float> {
        var maxW = 1f - left
        var maxH = 1f - top
        items.forEach {
            if (it.id == ignoreId) return@forEach
            val l = it.cx - it.w / 2f
            val r = it.cx + it.w / 2f
            val t = it.cy - it.h / 2f
            val b = it.cy + it.h / 2f
            if (l > left + EPS && t < top + h - EPS && b > top + EPS) {
                maxW = minOf(maxW, l - left)
            }
            if (t > top + EPS && l < left + w - EPS && r > left + EPS) {
                maxH = minOf(maxH, t - top)
            }
        }
        return maxW.coerceAtLeast(0f) to maxH.coerceAtLeast(0f)
    }

    /**
     * 固定左上角、按格子等比向右下放大时，最大能放到几格（正方形）。
     *
     * 与 [growLimit] 的关键区别：这里算的是「沿对角线扫过去第一次碰到邻居」的墙，
     * 结果只跟左上角和邻居位置有关，**不随每帧目标尺寸变化**。
     * 旧实现把每帧目标宽高带进 growLimit，目标越大覆盖到的邻居越多、算出的上限越小，
     * 于是拖到某一格后继续往外拖，预览反而缩回去。
     */
    fun uniformGrowLimit(
        items: List<PageItem>,
        ignoreId: String,
        left: Float,
        top: Float,
        cellW: Float,
        cellH: Float
    ): Int {
        // 画布右 / 下边界
        var cap = minOf(
            ((1f - left) / cellW + 0.001f).toInt(),
            ((1f - top) / cellH + 0.001f).toInt()
        ).coerceAtLeast(1)

        items.forEach {
            if (it.id == ignoreId) return@forEach
            val l = it.cx - it.w / 2f
            val r = it.cx + it.w / 2f
            val t = it.cy - it.h / 2f
            val b = it.cy + it.h / 2f
            // 完全在左上方向，向右下扩张永远碰不到
            if (r <= left + EPS || b <= top + EPS) return@forEach

            // 第几格开始压上：横纵分别算，取先到的那个
            val reach = maxOf((l - left) / cellW, (t - top) / cellH)
            cap = if (reach <= 0f) 0 else minOf(cap, floor(reach + 0.001f).toInt())
        }
        return cap.coerceAtLeast(0)
    }

    /** 网格矩形：左上角列 / 行 + 宽高格数。 */
    private class CellBox(val col: Int, val row: Int, val cols: Int, val rows: Int) {
        val left get() = col * PageGrid.CELL_W
        val top get() = row * PageGrid.CELL_H
        val w get() = cols * PageGrid.CELL_W
        val h get() = rows * PageGrid.CELL_H
        val cx get() = left + w / 2f
        val cy get() = top + h / 2f
    }

    /** 把元素换算成整格矩形；尺寸或位置不贴合格线（历史脏数据）时返回 null。 */
    private fun cellBox(cx: Float, cy: Float, w: Float, h: Float): CellBox? {
        val fw = w / PageGrid.CELL_W
        val fh = h / PageGrid.CELL_H
        val cols = fw.roundToInt()
        val rows = fh.roundToInt()
        if (cols < 1 || rows < 1) return null
        if (abs(fw - cols) > 0.06f || abs(fh - rows) > 0.06f) return null
        val fl = (cx - w / 2f) / PageGrid.CELL_W
        val ft = (cy - h / 2f) / PageGrid.CELL_H
        val col = fl.roundToInt()
        val row = ft.roundToInt()
        if (abs(fl - col) > 0.06f || abs(ft - row) > 0.06f) return null
        return CellBox(col, row, cols, rows)
    }

    /**
     * 整片区域互换 / 滑动换位：把拖动元素 A 与落点区域 R 内的元素整体交换。
     *
     * 两种情形：
     * 1) S 与 R 完全不重叠：A 与 R 内元素整片互换（R 允许有空格，不要求填满）；
     * 2) S 与 R 部分重叠（如 5×4 触控板上移一行、重叠 3 行）：滑动换位——
     *    R 比 S 多出来的那一条边上的元素，整体搬到 S 比 R 多出来的那条空边上
     *    （例：触控板正上方的一排 5×1 按键，搬到触控板下移后空出的底行）。
     *
     * 全部满足才返回方案：
     * - A 的源区域 S 与落点区域 R 格数完全相同（宽、高都一致）；
     * - 压在 R 上的元素必须对齐网格、完整落在 R 内、彼此不重叠；R 允许有空格；
     * - 若有元素跨出 R 边界或压在重叠带上，整片不换位；
     * - S 里除 A 外没有别的元素。
     *
     * 返回「元素 id → 新中心点」；换不了返回 null，调用方保持原布局。
     */
    fun regionSwapPlan(
        items: List<PageItem>,
        movingId: String,
        cx: Float,
        cy: Float
    ): Map<String, Pair<Float, Float>>? {
        val a = items.firstOrNull { it.id == movingId } ?: return null
        val src = cellBox(a.cx, a.cy, a.w, a.h) ?: return null
        val dst = cellBox(cx, cy, a.w, a.h) ?: return null
        // 只交换"同样大小的整片区域"
        if (src.cols != dst.cols || src.rows != dst.rows) return null

        val others = items.filter { it.id != movingId }
        // 源区域必须只有 A 自己，目标区元素才能整体搬进来
        if (others.any {
                overlaps(it.cx, it.cy, it.w, it.h, src.cx, src.cy, src.w, src.h)
            }
        ) return null

        val dCol = dst.col - src.col
        val dRow = dst.row - src.row
        if (dCol == 0 && dRow == 0) return null

        val srcDstOverlap = overlaps(src.cx, src.cy, src.w, src.h, dst.cx, dst.cy, dst.w, dst.h)
        val moves = LinkedHashMap<String, Pair<Float, Float>>()
        moves[movingId] = dst.cx to dst.cy

        if (!srcDstOverlap) {
            // ---- 完全不重叠：整片互换（目标区元素整体平移到源区）----
            val cells = IntArray(dst.cols * dst.rows)
            val covered = ArrayList<PageItem>()
            for (e in others) {
                if (!overlaps(e.cx, e.cy, e.w, e.h, dst.cx, dst.cy, dst.w, dst.h)) continue
                val b = cellBox(e.cx, e.cy, e.w, e.h) ?: return null
                if (b.col < dst.col || b.row < dst.row ||
                    b.col + b.cols > dst.col + dst.cols ||
                    b.row + b.rows > dst.row + dst.rows
                ) return null
                covered += e
                for (r in 0 until b.rows) {
                    for (c in 0 until b.cols) {
                        cells[(b.row - dst.row + r) * dst.cols + (b.col - dst.col + c)]++
                    }
                }
            }
            // 允许空格，但不允许重叠（>1 表示数据异常）；covered 为空交给 FREE 分支
            if (covered.isEmpty() || cells.any { it > 1 }) return null
            val dc = (src.col - dst.col) * PageGrid.CELL_W
            val dr = (src.row - dst.row) * PageGrid.CELL_H
            covered.forEach { moves[it.id] = (it.cx + dc) to (it.cy + dr) }
            return moves
        }

        // ---- 部分重叠：滑动换位 ----
        // 例：5×4 触控板上移一行，源区 row4..7 / 目标区 row3..6 重叠 3 行。
        // 目标区顶部新覆盖的那一排按钮，整体搬到源区底部空出来的那一排。
        for (e in others) {
            if (!overlaps(e.cx, e.cy, e.w, e.h, dst.cx, dst.cy, dst.w, dst.h)) continue
            val b = cellBox(e.cx, e.cy, e.w, e.h) ?: return null
            // 必须完整落在目标区内，压到边界就整片不换
            if (b.col < dst.col || b.row < dst.row ||
                b.col + b.cols > dst.col + dst.cols ||
                b.row + b.rows > dst.row + dst.rows
            ) return null
            // 同时压到源区（重叠带）= 那块始终被 A 占着，换不了
            if (overlaps(e.cx, e.cy, e.w, e.h, src.cx, src.cy, src.w, src.h)) return null

            // 环绕映射：目标区相对源区多出来的边 → 源区相对目标区多出来的边
            var nc = b.col
            var nr = b.row
            if (dCol < 0 && b.col < src.col) nc = b.col + src.cols
            else if (dCol > 0 && b.col >= src.col + src.cols) nc = b.col - src.cols
            if (dRow < 0 && b.row < src.row) nr = b.row + src.rows
            else if (dRow > 0 && b.row >= src.row + src.rows) nr = b.row - src.rows

            // 搬过去后必须完整落在源区空出带内，且不再压到目标区
            if (nc < src.col || nr < src.row ||
                nc + b.cols > src.col + src.cols ||
                nr + b.rows > src.row + src.rows
            ) return null
            val ecx = (nc + b.cols / 2f) * PageGrid.CELL_W
            val ecy = (nr + b.rows / 2f) * PageGrid.CELL_H
            if (overlaps(ecx, ecy, b.cols * PageGrid.CELL_W, b.rows * PageGrid.CELL_H,
                    dst.cx, dst.cy, dst.w, dst.h)
            ) return null
            moves[e.id] = ecx to ecy
        }
        return moves
    }

    /** 落点区域可整体互换时，返回会被换走的元素 id（用于高亮）；否则 null。 */
    fun swapRegionIds(
        items: List<PageItem>,
        movingId: String,
        cx: Float,
        cy: Float
    ): Set<String>? = regionSwapPlan(items, movingId, cx, cy)
        ?.keys
        ?.filter { it != movingId }
        ?.toSet()

    /** 拖动落点判定：空位 / 可与整片区域互换 / 完全放不下。UI 描边与松手提交共用这一套规则。 */
    fun dropState(
        items: List<PageItem>,
        movingId: String,
        cx: Float, cy: Float, w: Float, h: Float
    ): DropState {
        if (!isOccupied(items, movingId, cx, cy, w, h)) return DropState.FREE
        return if (regionSwapPlan(items, movingId, cx, cy) != null) DropState.SWAP
        else DropState.BLOCKED
    }
}

/**
 * 一个遥控页面：预设类型 + 自由摆放的元素列表。
 *
 * 内置四个模板：电脑 / 电视 / 纯触控板 / 演示，另可基于任意页新建自定义页。
 * 所有模板都按 5×9 网格排布：普通按键 1×1，方向盘 3×3，触控板 4×4～5×4（右侧自带滚动条）。
 */
data class ControlPage(
    val id: String,
    val name: String,
    val preset: Preset,
    val items: List<PageItem>
) {
    enum class Preset(val key: String, val label: String) {
        PC("pc", "电脑"),
        TV("tv", "电视"),
        TOUCHPAD("touchpad", "纯触控板"),
        PRESENTER("presenter", "演示"),
        CUSTOM("custom", "自定义");

        companion object {
            fun fromKey(key: String?): Preset = entries.find { it.key == key } ?: CUSTOM
        }
    }

    fun renamed(newName: String) = copy(name = newName)
    fun withItems(list: List<PageItem>) = copy(items = list)

    fun serialize(): String = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("preset", preset.key)
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        put("items", arr)
    }.toString()

    companion object {
        private class Builder {
            val list = mutableListOf<PageItem>()

            private fun add(
                kind: ItemKind,
                action: ButtonAction?,
                col: Int,
                row: Int,
                spanX: Int,
                spanY: Int,
                split: Float = 0.8f
            ) {
                list += PageItem(
                    id = "${kind.key}_${list.size}",
                    kind = kind,
                    action = action,
                    cx = PageGrid.cx(col.coerceIn(0, PageGrid.COLS - 1), spanX.coerceAtMost(PageGrid.COLS - col)),
                    cy = PageGrid.cy(row.coerceIn(0, PageGrid.ROWS - 1), spanY.coerceAtMost(PageGrid.ROWS - row)),
                    w = spanX.coerceAtMost(PageGrid.COLS - col) * PageGrid.CELL_W,
                    h = spanY.coerceAtMost(PageGrid.ROWS - row) * PageGrid.CELL_H,
                    split = split
                )
            }

            fun key(a: ButtonAction, col: Int, row: Int, spanX: Int = 1, spanY: Int = 1) =
                add(ItemKind.KEY, a, col, row, spanX, spanY)

            fun dpad(col: Int, row: Int, span: Int) = add(ItemKind.DPAD, null, col, row, span, span)

            /** 触控板：右侧自带滚动条，[split] 是触控板占整个组件宽度的比例。 */
            fun pad(col: Int, row: Int, spanX: Int, spanY: Int, split: Float = 0.8f) =
                add(ItemKind.TOUCHPAD, null, col, row, spanX, spanY, split)

            fun volume(col: Int, row: Int, spanY: Int = 4) =
                add(ItemKind.VOLUME, null, col, row, 1, spanY)
        }

        private inline fun page(id: String, name: String, preset: Preset, block: Builder.() -> Unit) =
            ControlPage(id, name, preset, Builder().apply(block).list)

        // ==================== 内置模板（5 列 × 9 行） ====================

        /** 电脑：顶部 5 键 / 左音量右导航 / 中间 3×3 方向盘 / 下方 5×4 触控板（右侧自带滚动条）。 */
        val PC: ControlPage = page("preset_pc", "电脑", Preset.PC) {
            key(ButtonAction.ESC, 0, 0)
            key(ButtonAction.F11, 1, 0)
            key(ButtonAction.F5, 2, 0)
            key(ButtonAction.TAB, 3, 0)
            key(ButtonAction.BACKSPACE, 4, 0)

            key(ButtonAction.VOL_UP, 0, 1)
            key(ButtonAction.MUTE, 0, 2)
            key(ButtonAction.VOL_DOWN, 0, 3)
            dpad(1, 1, 3)
            key(ButtonAction.SWITCH_WIN, 4, 1)
            key(ButtonAction.DESKTOP, 4, 2)
            key(ButtonAction.BACK, 4, 3)

            pad(0, 4, 5, 4)

            key(ButtonAction.LEFT_CLICK, 0, 8)
            key(ButtonAction.START, 1, 8)
            key(ButtonAction.SHORTCUTS, 2, 8)
            key(ButtonAction.KEYBOARD, 3, 8)
            key(ButtonAction.RIGHT_CLICK, 4, 8)
        }

        /** 电视：上方媒体键，中间音量 + 方向盘 + 安卓三键，底部 5×4 触控板（含滚动条）。 */
        val TV: ControlPage = page("preset_tv", "电视", Preset.TV) {
            key(ButtonAction.PREV_TRACK, 1, 1)
            key(ButtonAction.PLAY_PAUSE, 2, 1)
            key(ButtonAction.NEXT_TRACK, 3, 1)
            key(ButtonAction.KEYBOARD, 4, 1)

            key(ButtonAction.VOL_UP, 0, 2)
            key(ButtonAction.MUTE, 0, 3)
            key(ButtonAction.VOL_DOWN, 0, 4)
            dpad(1, 2, 3)
            key(ButtonAction.ANDROID_TASKS, 4, 2)
            key(ButtonAction.ANDROID_HOME, 4, 3)
            key(ButtonAction.ANDROID_BACK, 4, 4)

            pad(0, 5, 5, 4)
        }

        /** 纯触控板：5×8 大触控板（含滚动条），底栏左中右鼠标键 + 面板入口。 */
        val TOUCHPAD: ControlPage = page("preset_touchpad", "纯触控板", Preset.TOUCHPAD) {
            pad(0, 0, 5, 8)
            key(ButtonAction.LEFT_CLICK, 0, 8)
            key(ButtonAction.MIDDLE_CLICK, 1, 8)
            key(ButtonAction.RIGHT_CLICK, 2, 8)
            key(ButtonAction.SHORTCUTS, 3, 8)
            key(ButtonAction.KEYBOARD, 4, 8)
        }

        /** 演示：2×2 大号上/下一页 + 4×4 触控板当激光笔（含滚动条）+ 全屏 / 黑屏 / 结束。 */
        val PRESENTER: ControlPage = page("preset_presenter", "演示", Preset.PRESENTER) {
            key(ButtonAction.PAGE_UP, 0, 0, 2, 2)
            key(ButtonAction.PAGE_DOWN, 3, 0, 2, 2)

            pad(0, 2, 4, 4)

            key(ButtonAction.F5, 0, 6)
            key(ButtonAction.BLACK_SCREEN, 1, 6)
            key(ButtonAction.ESC, 2, 6)
            key(ButtonAction.SWITCH_WIN, 3, 6)
            volume(4, 6, 3)

            key(ButtonAction.BACK, 0, 7)
            key(ButtonAction.DESKTOP, 1, 7)

            key(ButtonAction.SHORTCUTS, 1, 8)
            key(ButtonAction.KEYBOARD, 3, 8)
        }

        val BUILT_IN = listOf(PC, TV, TOUCHPAD, PRESENTER)

        fun builtInFor(preset: Preset): ControlPage? = when (preset) {
            Preset.PC -> PC
            Preset.TV -> TV
            Preset.TOUCHPAD -> TOUCHPAD
            Preset.PRESENTER -> PRESENTER
            Preset.CUSTOM -> null
        }

        /** 从某页派生一个自定义页（复制元素，重新分配 id 避免与源页冲突）。 */
        /** 新建空白页：不预置任何元素，按键和组件全部由用户自己添加。 */
        fun blank(id: String, name: String): ControlPage = ControlPage(
            id = id,
            name = name,
            preset = Preset.CUSTOM,
            items = emptyList()
        )

        fun customFrom(base: ControlPage, id: String, name: String): ControlPage = base.copy(
            id = id,
            name = name,
            preset = Preset.CUSTOM,
            items = base.items.mapIndexed { i, item -> item.copy(id = "c${i}_${item.id}") }
        )

        // ==================== 反序列化（含旧版迁移） ====================

        /**
         * 触控板与滚动条已经合并成一个组件。旧数据里如果两者同时存在，
         * 把紧贴右侧的滚动条并进触控板，并按原宽度比例设置内部分隔位置。
         */
        private fun mergeScrollIntoPad(items: List<PageItem>): List<PageItem> {
            val pad = items.firstOrNull { it.kind == ItemKind.TOUCHPAD } ?: return items
            val scroll = items.firstOrNull { it.kind == ItemKind.SCROLL } ?: return items
            val padLeft = pad.cx - pad.w / 2f
            val padRight = pad.cx + pad.w / 2f
            val scrollLeft = scroll.cx - scroll.w / 2f
            val scrollRight = scroll.cx + scroll.w / 2f
            val adjacent = kotlin.math.abs(padRight - scrollLeft) <= PageGrid.CELL_W * 0.75f &&
                kotlin.math.abs(scroll.cy - pad.cy) < (pad.h + scroll.h) / 2f
            val merged = if (adjacent) {
                val right = scrollRight.coerceAtLeast(padRight).coerceAtMost(1f)
                val avail = (1f - padLeft).coerceAtLeast(PageGrid.CELL_W)
                val minW = minOf(PageGrid.CELL_W * 3f, avail)
                val newW = (right - padLeft).coerceIn(minW, avail)
                pad.copy(
                    cx = padLeft + newW / 2f,
                    w = newW,
                    split = (pad.w / newW).coerceIn(0.3f, 0.9f)
                )
            } else pad
            return items
                .filterNot { it.kind == ItemKind.SCROLL }
                .map { if (it.id == pad.id) merged else it }
        }

        fun fromSerialized(raw: String?): ControlPage? {
            if (raw.isNullOrBlank()) return null
            return try {
                val o = JSONObject(raw)
                val id = o.optString("id", "")
                if (id.isBlank()) return null
                // 飞鼠模板已下线：旧版本保存过的独立飞鼠页直接丢弃
                if (id == "preset_fly" || o.optString("preset", "") == "fly") return null
                val itemsArr = o.optJSONArray("items")
                if (itemsArr == null) {
                    // 更早版本是固定网格的 layout 字符串，做一次近似迁移
                    val migrated = migrateLegacy(o) ?: return null
                    return migrated.copy(
                        id = id,
                        name = o.optString("name", migrated.name),
                        items = mergeScrollIntoPad(migrated.items)
                    )
                }
                val items = (0 until itemsArr.length()).mapNotNull { i ->
                    (itemsArr.opt(i) as? JSONObject)?.let { PageItem.fromJson(it) }
                }
                // 空 items 数组是合法的空白自定义页；只有“有元素但全部解析失败”才视为损坏
                if (itemsArr.length() > 0 && items.isEmpty()) return null
                ControlPage(
                    id = id,
                    name = o.optString("name", "自定义"),
                    preset = Preset.fromKey(o.optString("preset", "custom")),
                    items = mergeScrollIntoPad(items)
                )
            } catch (e: Exception) {
                null
            }
        }

        /**
         * 旧版（v1.0.44 及以前）把主页拆成 TOP/LEFT/RIGHT/BOTTOM 四个固定区域，
         * 每区容量 5/3/3/5，用 `|` 和 `,` 连接。这里把它换算成 5×9 网格坐标。
         */
        private fun migrateLegacy(o: JSONObject): ControlPage? {
            val layoutRaw = o.optString("layout", "")
            if (layoutRaw.isBlank()) return null
            val zones = layoutRaw.split("|")
            if (zones.size != 4) return null
            val b = Builder()

            fun ids(zoneIdx: Int): List<String?> =
                zones[zoneIdx].split(",").map { if (it.isBlank() || it == "_") null else it }

            if (o.optBoolean("showTop", true)) {
                ids(0).take(5).forEachIndexed { i, id ->
                    ButtonAction.fromId(id)?.let { b.key(it, i, 0) }
                }
            }
            if (o.optBoolean("showSides", true)) {
                ids(1).take(3).forEachIndexed { i, id ->
                    ButtonAction.fromId(id)?.let { b.key(it, 0, 1 + i) }
                }
                ids(2).take(3).forEachIndexed { i, id ->
                    ButtonAction.fromId(id)?.let { b.key(it, 4, 1 + i) }
                }
            }
            if (o.optBoolean("showDpad", true)) b.dpad(1, 1, 3)
            if (o.optBoolean("showTouchpad", true)) {
                b.pad(0, 4, 5, 4)
            }
            if (o.optBoolean("showBottom", true)) {
                val kept = ids(3).mapNotNull { ButtonAction.fromId(it) }
                val cols = when (kept.size) {
                    1 -> listOf(2)
                    2 -> listOf(1, 3)
                    else -> listOf(1, 2, 3)
                }
                kept.take(cols.size).forEachIndexed { i, a -> b.key(a, cols[i], 8) }
            }
            if (b.list.isEmpty()) return null
            // 保留原来的预设类型，否则「电脑」会被误判为自定义页，升级时还会重复补一份新模板
            return ControlPage("", "自定义", Preset.fromKey(o.optString("preset", "custom")), b.list)
        }
    }
}
