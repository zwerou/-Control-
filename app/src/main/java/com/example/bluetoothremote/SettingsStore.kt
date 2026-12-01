package com.example.bluetoothremote

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 精简设置：只保留真正影响操作手感的项。 */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("remote_settings", Context.MODE_PRIVATE)

    private fun float(key: String, def: Float) = prefs.getFloat(key, def)
    private fun bool(key: String, def: Boolean) = prefs.getBoolean(key, def)

    // ---------- 触控板 ----------
    private val _vibrateOnTap = MutableStateFlow(bool("vibrateOnTap", true))
    val vibrateOnTap: StateFlow<Boolean> = _vibrateOnTap.asStateFlow()

    private val _pointerSpeed = MutableStateFlow(float("pointerSpeed", 100f))
    val pointerSpeed: StateFlow<Float> = _pointerSpeed.asStateFlow()

    /** 指针惯性：松手后光标按滑动速度继续滑行并逐帧衰减。 */
    private val _pointerInertia = MutableStateFlow(bool("pointerInertia", true))
    val pointerInertia: StateFlow<Boolean> = _pointerInertia.asStateFlow()

    private val _scrollSpeed = MutableStateFlow(float("scrollSpeed", 80f))
    val scrollSpeed: StateFlow<Float> = _scrollSpeed.asStateFlow()

    /** 自然滚动：内容跟随手指（与手机触摸屏一致）；关闭则为传统鼠标滚轮方向。默认关闭。 */
    private val _naturalScroll = MutableStateFlow(bool("naturalScroll", false))
    val naturalScroll: StateFlow<Boolean> = _naturalScroll.asStateFlow()

    /** 滚动条"表冠"触感：开关式，开启后每滚一格给一次固定轻脉冲。 */
    private val _scrollHaptic = MutableStateFlow(bool("scrollHapticOn", true))
    val scrollHaptic: StateFlow<Boolean> = _scrollHaptic.asStateFlow()

    /** 触控板右侧滚动条的宽度（dp）。 */
    private val _scrollStripWidth = MutableStateFlow(float("scrollStripWidth", 65f))
    val scrollStripWidth: StateFlow<Float> = _scrollStripWidth.asStateFlow()

    /**
     * 竖屏触控板高度（占可用高度的百分比）。100 = 全高，默认 75；
     * 调低后触控板变矮，上方按键区整体上移，给拇指留出更靠近底部的操作区。
     */
    private val _touchpadHeight = MutableStateFlow(float("touchpadHeight", 75f))
    val touchpadHeight: StateFlow<Float> = _touchpadHeight.asStateFlow()

    // ---------- 飞鼠（陀螺仪指向） ----------
    private val _airMouse = MutableStateFlow(bool("airMouse", false))
    val airMouse: StateFlow<Boolean> = _airMouse.asStateFlow()

    /**
     * 飞鼠灵敏度，百分比语义：100% = 旧版的绝对值 180（手感与升级前完全一致）。
     * 旧版本存的是绝对值，这里做一次性换算迁移。
     */
    private val _airMouseSensitivity = MutableStateFlow(
        if (prefs.contains("airMouseSensPct")) prefs.getFloat("airMouseSensPct", 100f)
        else prefs.getFloat("airMouseSensitivity", 180f) / 1.8f
    )
    val airMouseSensitivity: StateFlow<Float> = _airMouseSensitivity.asStateFlow()

    private val _airMouseInvertX = MutableStateFlow(bool("airMouseInvertX", false))
    val airMouseInvertX: StateFlow<Boolean> = _airMouseInvertX.asStateFlow()

    private val _airMouseInvertY = MutableStateFlow(bool("airMouseInvertY", false))
    val airMouseInvertY: StateFlow<Boolean> = _airMouseInvertY.asStateFlow()

    // ---------- 键盘 ----------
    private val _keyVibrate = MutableStateFlow(bool("keyVibrate", true))
    val keyVibrate: StateFlow<Boolean> = _keyVibrate.asStateFlow()

    // ---------- 常规 ----------
    private val _allowRotation = MutableStateFlow(bool("allowRotation", true))
    val allowRotation: StateFlow<Boolean> = _allowRotation.asStateFlow()

    private val _startFullscreen = MutableStateFlow(bool("startFullscreen", true))
    val startFullscreen: StateFlow<Boolean> = _startFullscreen.asStateFlow()

    private val _reconnectOnStart = MutableStateFlow(bool("reconnectOnStart", true))
    val reconnectOnStart: StateFlow<Boolean> = _reconnectOnStart.asStateFlow()

    /**
     * 目标设备系统：false=Windows/Mac 电脑（默认），true=安卓设备（手机/电视/盒子）。
     * 影响「返回」「桌面」两个键：电脑用 Alt+← / Win+D，安卓用 HID Consumer 的 AC Back(0x224)/AC Home(0x223)。
     */
    private val _androidDevice = MutableStateFlow(bool("androidDevice", false))
    val androidDevice: StateFlow<Boolean> = _androidDevice.asStateFlow()

    // ---------- 模块化按钮布局 ----------
    /** 按钮网格布局：位置(slot) → 功能(action)。编辑界面暂不提供，但底层读写 API 已就绪。 */
    private val _buttonLayout = MutableStateFlow(
        ButtonLayout.fromSerialized(prefs.getString("buttonLayout", null))
    )
    val buttonLayout: StateFlow<ButtonLayout> = _buttonLayout.asStateFlow()

    /** 编辑功能：把某格换成指定功能（id）。无效 id 忽略。 */
    fun setButtonAction(ref: SlotRef, actionId: String) {
        val action = ButtonAction.fromId(actionId) ?: return
        val next = _buttonLayout.value.withAction(ref, action)
        _buttonLayout.value = next
        save { putString("buttonLayout", next.serialize()) }
    }

    /** 编辑位置：交换两个格子的功能。 */
    fun swapButtonActions(a: SlotRef, b: SlotRef) {
        val next = _buttonLayout.value.swapped(a, b)
        _buttonLayout.value = next
        save { putString("buttonLayout", next.serialize()) }
    }

    /** 恢复默认按钮布局。 */
    fun resetButtonLayout() {
        _buttonLayout.value = ButtonLayout.DEFAULT
        save { putString("buttonLayout", ButtonLayout.DEFAULT.serialize()) }
    }

    private fun save(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
    }

    fun setVibrateOnTap(v: Boolean) { _vibrateOnTap.value = v; save { putBoolean("vibrateOnTap", v) } }
    fun setPointerSpeed(v: Float) { _pointerSpeed.value = v; save { putFloat("pointerSpeed", v) } }
    fun setPointerInertia(v: Boolean) { _pointerInertia.value = v; save { putBoolean("pointerInertia", v) } }
    fun setScrollSpeed(v: Float) { _scrollSpeed.value = v; save { putFloat("scrollSpeed", v) } }
    fun setNaturalScroll(v: Boolean) { _naturalScroll.value = v; save { putBoolean("naturalScroll", v) } }
    fun setScrollStripWidth(v: Float) { _scrollStripWidth.value = v; save { putFloat("scrollStripWidth", v) } }
    fun setTouchpadHeight(v: Float) { _touchpadHeight.value = v; save { putFloat("touchpadHeight", v) } }
    fun setScrollHaptic(v: Boolean) { _scrollHaptic.value = v; save { putBoolean("scrollHapticOn", v) } }
    fun setAirMouse(v: Boolean) { _airMouse.value = v; save { putBoolean("airMouse", v) } }
    fun setAirMouseSensitivity(v: Float) { _airMouseSensitivity.value = v; save { putFloat("airMouseSensPct", v) } }
    fun setAirMouseInvertX(v: Boolean) { _airMouseInvertX.value = v; save { putBoolean("airMouseInvertX", v) } }
    fun setAirMouseInvertY(v: Boolean) { _airMouseInvertY.value = v; save { putBoolean("airMouseInvertY", v) } }
    fun setKeyVibrate(v: Boolean) { _keyVibrate.value = v; save { putBoolean("keyVibrate", v) } }
    fun setAllowRotation(v: Boolean) { _allowRotation.value = v; save { putBoolean("allowRotation", v) } }
    fun setStartFullscreen(v: Boolean) { _startFullscreen.value = v; save { putBoolean("startFullscreen", v) } }
    fun setReconnectOnStart(v: Boolean) { _reconnectOnStart.value = v; save { putBoolean("reconnectOnStart", v) } }
    fun setAndroidDevice(v: Boolean) { _androidDevice.value = v; save { putBoolean("androidDevice", v) } }

    fun resetAll() {
        save {
            putBoolean("vibrateOnTap", true); putFloat("pointerSpeed", 100f); putFloat("scrollSpeed", 80f)
            putBoolean("pointerInertia", true)
            putBoolean("naturalScroll", false); putFloat("scrollStripWidth", 65f); putFloat("touchpadHeight", 75f); putBoolean("scrollHapticOn", true)
            putBoolean("airMouse", false); putFloat("airMouseSensPct", 100f)
            putBoolean("airMouseInvertX", false); putBoolean("airMouseInvertY", false)
            putBoolean("keyVibrate", true)
            putBoolean("allowRotation", true); putBoolean("startFullscreen", true)
            putBoolean("reconnectOnStart", true)
            putBoolean("androidDevice", false)
            putString("buttonLayout", ButtonLayout.DEFAULT.serialize())
        }
        _vibrateOnTap.value = true; _pointerSpeed.value = 100f; _scrollSpeed.value = 80f
        _pointerInertia.value = true
        _naturalScroll.value = false; _scrollStripWidth.value = 65f; _touchpadHeight.value = 75f; _scrollHaptic.value = true
        _airMouse.value = false; _airMouseSensitivity.value = 100f
        _airMouseInvertX.value = false; _airMouseInvertY.value = false
        _keyVibrate.value = true
        _allowRotation.value = true; _startFullscreen.value = true
        _reconnectOnStart.value = true
        _androidDevice.value = false
        _buttonLayout.value = ButtonLayout.DEFAULT
    }
}
