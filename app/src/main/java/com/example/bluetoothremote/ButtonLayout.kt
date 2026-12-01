package com.example.bluetoothremote

/**
 * 模块化按钮的底层数据模型（纯 Kotlin，不依赖 Compose / UI）。
 *
 * 设计目标：把主页按钮抽象成「位置网格(slot) + 功能(action)」两层，
 * 位置与功能解耦，为后续「编辑功能 / 编辑位置」的界面提供完整的读写 API。
 * 当前阶段只做底层 + 渲染接入，编辑界面暂不提供。
 */

/** 按压行为，决定渲染层用哪种手势修饰符。 */
enum class PressMode { CLICK, REPEAT, HOLD }

/**
 * 一个按钮可绑定的功能。id 为持久化用的稳定标识，不要随意改动。
 * icon 为图标 key，由 UI 层映射到具体 ImageVector；空串表示该按钮以文字显示。
 */
enum class ButtonAction(
    val id: String,
    val label: String,
    val hint: String,
    val icon: String,
    val press: PressMode
) {
    ESC("esc", "Esc", "退出", "", PressMode.CLICK),
    F11("f11", "F11", "全屏", "", PressMode.CLICK),
    F5("f5", "F5", "刷新", "", PressMode.CLICK),
    TAB("tab", "Tab", "切换", "", PressMode.CLICK),
    BACKSPACE("backspace", "⌫", "退格", "backspace", PressMode.HOLD),

    VOL_UP("vol_up", "音量+", "", "vol_up", PressMode.REPEAT),
    MUTE("mute", "静音", "", "mute", PressMode.CLICK),
    VOL_DOWN("vol_down", "音量−", "", "vol_down", PressMode.REPEAT),

    SWITCH_WIN("switch_win", "切换", "", "switch", PressMode.CLICK),
    DESKTOP("desktop", "桌面", "", "home", PressMode.CLICK),
    BACK("back", "返回", "", "back", PressMode.CLICK),

    START("start", "开始", "", "windows", PressMode.CLICK),
    SHORTCUTS("shortcuts", "快捷键", "", "f1", PressMode.CLICK),
    KEYBOARD("keyboard", "键盘", "", "keyboard", PressMode.CLICK),
    DEVICES("devices", "设备", "", "bluetooth", PressMode.CLICK),
    SETTINGS("settings", "设置", "", "settings", PressMode.CLICK);

    companion object {
        fun fromId(id: String?): ButtonAction? = entries.find { it.id == id }
    }
}

/** 按钮网格中的一个区域（一行或一列），count 为该区域的格子数。 */
enum class ButtonZone(val key: String, val count: Int) {
    TOP("top", 5),      // 竖屏顶部快捷键行
    LEFT("left", 3),    // 方向盘左列
    RIGHT("right", 3),  // 方向盘右列
    BOTTOM("bottom", 5) // 底部工具栏
}

/** 网格中的一个格子：区域 + 区域内序号。 */
data class SlotRef(val zone: ButtonZone, val index: Int) {
    val key: String get() = "${zone.key}$index"
}

/** 默认布局：与改造前的主页按钮完全一致。 */
private val DEFAULT_BY_ZONE: Map<ButtonZone, List<ButtonAction>> = mapOf(
    ButtonZone.TOP to listOf(
        ButtonAction.ESC, ButtonAction.F11, ButtonAction.F5,
        ButtonAction.TAB, ButtonAction.BACKSPACE
    ),
    ButtonZone.LEFT to listOf(ButtonAction.VOL_UP, ButtonAction.MUTE, ButtonAction.VOL_DOWN),
    ButtonZone.RIGHT to listOf(ButtonAction.SWITCH_WIN, ButtonAction.DESKTOP, ButtonAction.BACK),
    ButtonZone.BOTTOM to listOf(
        ButtonAction.START, ButtonAction.SHORTCUTS, ButtonAction.KEYBOARD,
        ButtonAction.DEVICES, ButtonAction.SETTINGS
    )
)

/**
 * 按钮布局：slot key → 绑定的功能。
 * 不可变对象；每次编辑返回新实例，由 SettingsStore 负责持久化与分发。
 */
class ButtonLayout private constructor(private val slots: Map<String, ButtonAction>) {

    /** 取某格当前绑定的功能；缺失/越界时回退到默认布局，保证渲染永远有值。 */
    fun actionAt(zone: ButtonZone, index: Int): ButtonAction =
        slots[SlotRef(zone, index).key]
            ?: DEFAULT_BY_ZONE[zone]?.getOrNull(index)
            ?: ButtonAction.SETTINGS

    fun actionsIn(zone: ButtonZone): List<ButtonAction> =
        (0 until zone.count).map { actionAt(zone, it) }

    /** 编辑功能：把某格换成指定功能。 */
    fun withAction(ref: SlotRef, action: ButtonAction): ButtonLayout {
        val next = slots.toMutableMap()
        next[ref.key] = action
        return ButtonLayout(next)
    }

    /** 编辑位置：交换两个格子的功能。 */
    fun swapped(a: SlotRef, b: SlotRef): ButtonLayout {
        if (a == b) return this
        val next = slots.toMutableMap()
        val va = actionAt(a.zone, a.index)
        val vb = actionAt(b.zone, b.index)
        next[a.key] = vb
        next[b.key] = va
        return ButtonLayout(next)
    }

    /** 序列化：区域按固定顺序、格内按顺序，用 "," 分隔 action id，区域间用 "|" 分隔。 */
    fun serialize(): String = ButtonZone.entries.joinToString("|") { zone ->
        (0 until zone.count).joinToString(",") { actionAt(zone, it).id }
    }

    companion object {
        /** 从序列化字符串还原；任何异常都回退到默认布局，避免坏数据导致崩溃。 */
        fun fromSerialized(raw: String?): ButtonLayout {
            if (raw.isNullOrBlank()) return DEFAULT
            return try {
                val zoneParts = raw.split("|")
                if (zoneParts.size != ButtonZone.entries.size) return DEFAULT
                val map = mutableMapOf<String, ButtonAction>()
                ButtonZone.entries.forEachIndexed { zi, zone ->
                    val ids = zoneParts[zi].split(",")
                    if (ids.size != zone.count) return DEFAULT
                    ids.forEachIndexed { i, id ->
                        val action = ButtonAction.fromId(id) ?: return DEFAULT
                        map[SlotRef(zone, i).key] = action
                    }
                }
                ButtonLayout(map)
            } catch (e: Exception) {
                DEFAULT
            }
        }

        val DEFAULT: ButtonLayout by lazy {
            val map = mutableMapOf<String, ButtonAction>()
            DEFAULT_BY_ZONE.forEach { (zone, list) ->
                list.forEachIndexed { i, action -> map[SlotRef(zone, i).key] = action }
            }
            ButtonLayout(map)
        }
    }
}
