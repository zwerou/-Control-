package com.example.bluetoothremote

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.example.bluetoothremote.ui.sendHidAction

/**
 * 音量键映射器：总开关打开后，把手机物理音量加/减键改派到用户指定的 HID 功能，
 * 并由本类消费按键事件，使安卓系统音量不受影响。
 *
 * 长按语义与各功能本身一致：
 * - 鼠标左右键：按下即按住不放，松手释放（支持拖动）；
 * - 键盘类（方向键、字母等带 hidKey）：按下即 keyDown，交给主机自动重复，松手 keyUp；
 * - 消费者控制 / 单击类（音量、媒体、滚动等）：首按立即执行，之后由 App 定时连发。
 */
class VolumeKeyMapper(private val settings: SettingsStore) {
    private val handler = Handler(Looper.getMainLooper())

    private var repeatRunnable: Runnable? = null
    private var heldMouseButton: Int = 0
    private var heldHidKey: Boolean = false

    /** 返回 true 表示已消费该按键事件（系统音量不再变化）。 */
    fun handle(event: KeyEvent): Boolean {
        if (!settings.volumeKeyMapEnabled.value) return false
        val isUp = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        val isDown = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!isUp && !isDown) return false

        val actionId = if (isUp) settings.volumeUpAction.value else settings.volumeDownAction.value
        val action = ButtonAction.fromId(actionId) ?: return true // 已失效的映射也吞掉，避免误调系统音量

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                // 忽略系统自带的重复 down，连发由本类统一控制，避免双发
                if (event.repeatCount > 0) return true
                onPress(action)
            }
            KeyEvent.ACTION_UP -> onRelease()
            else -> Unit
        }
        return true
    }

    private fun onPress(action: ButtonAction) {
        val mouse = mouseBit(action)
        if (mouse != 0) {
            heldMouseButton = mouse
            HidRemoteManager.sendMouseButton(mouse, true)
            return
        }
        if (action.hidKey != 0) {
            heldHidKey = true
            HidRemoteManager.sendKeyDown(action.mod, action.hidKey)
            return
        }
        // 消费者控制 / 单击类：立即一次，长按定时连发
        sendHidAction(action)
        val r = object : Runnable {
            override fun run() {
                sendHidAction(action)
                handler.postDelayed(this, REPEAT_MS)
            }
        }
        repeatRunnable = r
        handler.postDelayed(r, FIRST_DELAY_MS)
    }

    private fun onRelease() {
        stopRepeat()
        if (heldMouseButton != 0) {
            HidRemoteManager.sendMouseButton(heldMouseButton, false)
            heldMouseButton = 0
        }
        if (heldHidKey) {
            HidRemoteManager.sendKeyUp()
            heldHidKey = false
        }
    }

    private fun stopRepeat() {
        repeatRunnable?.let { handler.removeCallbacks(it) }
        repeatRunnable = null
    }

    /** 退到后台 / 断开连接时兜底释放，避免目标设备一直处于按住状态。 */
    fun releaseAll() = onRelease()

    private fun mouseBit(action: ButtonAction): Int = when (action) {
        ButtonAction.LEFT_CLICK -> HidReportBuilder.MOUSE_LEFT
        ButtonAction.MIDDLE_CLICK -> HidReportBuilder.MOUSE_MIDDLE
        ButtonAction.RIGHT_CLICK -> HidReportBuilder.MOUSE_RIGHT
        else -> 0
    }

    companion object {
        private const val FIRST_DELAY_MS = 340L
        private const val REPEAT_MS = 105L
    }
}
