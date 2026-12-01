package com.example.bluetoothremote.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bluetoothremote.ButtonAction
import com.example.bluetoothremote.ButtonZone
import com.example.bluetoothremote.HidConstants
import com.example.bluetoothremote.HidRemoteManager
import com.example.bluetoothremote.HidReportBuilder
import com.example.bluetoothremote.PressMode
import com.example.bluetoothremote.SettingsStore
import com.example.bluetoothremote.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 遥控器主页：竖屏自上而下（快捷键 → 音量 → 方向盘 → 触控板 + 滚动条 → 底部工具），
 * 横屏改为三栏（方向盘 / 快捷键 / 触控板），保证矮屏也不会被裁切。
 */
@Composable
fun RemoteScreen(
    modifier: Modifier = Modifier,
    settings: SettingsStore,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onKeyboard: () -> Unit,
    onShortcuts: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val vibrate by settings.vibrateOnTap.collectAsState()

    fun tap() = vibrateFeedback(context, vibrate, 14)

    BoxWithConstraints(modifier.background(BgBase)) {
        val landscape = maxWidth > maxHeight * 1.12f
        if (landscape) {
            LandscapeLayout(
                settings = settings,
                onTap = ::tap,
                onKeyboard = onKeyboard,
                onShortcuts = onShortcuts,
                onDevices = onDevices,
                onSettings = onSettings,
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                airActive = airActive,
                onAirActiveChange = onAirActiveChange
            )
        } else {
            PortraitLayout(
                settings = settings,
                onTap = ::tap,
                onKeyboard = onKeyboard,
                onShortcuts = onShortcuts,
                onDevices = onDevices,
                onSettings = onSettings,
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                airActive = airActive,
                onAirActiveChange = onAirActiveChange
            )
        }
    }
}

// ==================== 竖屏 ====================

@Composable
private fun PortraitLayout(
    settings: SettingsStore,
    onTap: () -> Unit,
    onKeyboard: () -> Unit,
    onShortcuts: () -> Unit,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    availableWidth: Dp,
    availableHeight: Dp,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit
) {
    val railWidth = 58.dp
    val touchpadHeightPct by settings.touchpadHeight.collectAsState()
    // 模块化按钮布局：从持久化配置读取各区域绑定的功能列表
    val buttonLayout by settings.buttonLayout.collectAsState()
    val nav = NavActions(onShortcuts, onKeyboard, onDevices, onSettings)
    // 方向盘尽量大，但必须给两侧圆形按键留出空间（尺寸锁定，不受侧键调整影响）
    val dpadSize = minOf(
        (availableHeight * 0.30f).coerceIn(150.dp, 212.dp),
        (availableWidth - railWidth * 2 - 48.dp).coerceAtLeast(132.dp)
    )
    // 上方快捷键行单个按钮宽度（KeyStrip：左右 padding 16*2 + 间距 8*4），
    // 六个侧键按同样大小做正方形；上限保证三个能放进方向盘高度、不挤压触控板。
    val shortcutKeyWidth = (availableWidth - 64.dp) / 5f
    val sideKeySize = shortcutKeyWidth.coerceAtMost((dpadSize - 16.dp) / 3f)
    // 触控板高度：100% 时占满上方按键区之外的全部剩余空间（默认行为）；
    // 调低后触控板变矮、底边仍贴底部工具栏，顶边下移带动整组上半按键同步下移。
    val touchHeightFrac = (touchpadHeightPct / 100f).coerceIn(0.35f, 1f)
    Column(Modifier.fillMaxSize()) {
        // 触控板压矮后空出的空间放到顶部：整组上半按键跟着触控板一起下移，
        // 触控板底边仍贴紧底部工具栏，不会凭空多出中间断层。
        // 注意：Modifier.weight() 要求权重严格 > 0；全高(100%)时 1f-1f=0f 会抛
        // IllegalArgumentException 直接闪退。权重为 0 时不渲染此 Spacer，
        // 此时触控板 Column 的 weight(1f) 自然占满剩余空间，布局效果完全等价。
        if (touchHeightFrac < 1f) {
            Spacer(Modifier.weight(1f - touchHeightFrac))
        }
        KeyStrip(actions = buttonLayout.actionsIn(ButtonZone.TOP), onTap = onTap, nav = nav)
        Row(
            Modifier.fillMaxWidth().height(dpadSize).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VolumeRail(
                modifier = Modifier.width(sideKeySize).fillMaxHeight(),
                keySize = sideKeySize,
                actions = buttonLayout.actionsIn(ButtonZone.LEFT),
                onTap = onTap,
                nav = nav
            )
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                DpadSection(size = dpadSize, onTap = onTap)
            }
            NavRail(
                modifier = Modifier.width(sideKeySize).fillMaxHeight(),
                keySize = sideKeySize,
                actions = buttonLayout.actionsIn(ButtonZone.RIGHT),
                onTap = onTap,
                nav = nav
            )
        }
        Column(Modifier.fillMaxWidth().weight(touchHeightFrac).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(10.dp))
            TouchpadPanel(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                settings = settings,
                onTap = onTap,
                compact = false,
                airActive = airActive,
                onAirActiveChange = onAirActiveChange
            )
        }
        BottomTools(
            actions = buttonLayout.actionsIn(ButtonZone.BOTTOM),
            onTap = onTap,
            nav = nav
        )
    }
}

// ==================== 方向盘两侧功能键 ====================

@Composable
private fun VolumeRail(
    modifier: Modifier = Modifier,
    keySize: Dp,
    actions: List<ButtonAction>,
    onTap: () -> Unit,
    nav: NavActions
) {
    ActionRail(modifier, keySize, actions, onTap, nav)
}

@Composable
private fun NavRail(
    modifier: Modifier = Modifier,
    keySize: Dp,
    actions: List<ButtonAction>,
    onTap: () -> Unit,
    nav: NavActions
) {
    ActionRail(modifier, keySize, actions, onTap, nav)
}

/** 左右两侧功能列：由 action 列表驱动，外观与原 SideKey 一致。 */
@Composable
private fun ActionRail(
    modifier: Modifier = Modifier,
    keySize: Dp,
    actions: List<ButtonAction>,
    onTap: () -> Unit,
    nav: NavActions
) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        actions.forEachIndexed { i, action ->
            if (i > 0) Spacer(Modifier.height(6.dp))
            SideKey(action, keySize, onTap, nav)
        }
    }
}

@Composable
private fun SideKey(
    action: ButtonAction,
    keySize: Dp,
    onTap: () -> Unit,
    nav: NavActions
) {
    val icon = actionIcon(action.icon)
    // 与上方快捷键行按钮同样大小的正方形，三枚在 rail 内垂直居中
    Column(
        Modifier
            .size(keySize)
            .clip(RoundedCornerShape(8.dp))
            .background(BgSurface)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
            .actionPress(action, onTap, nav),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, action.label, tint = Accent, modifier = Modifier.size(20.dp))
        } else {
            Text(actionGlyph(action), color = Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(3.dp))
        Text(action.label, color = TextTertiary, fontSize = 9.sp, maxLines = 1)
    }
}

// ==================== 横屏（三栏） ====================

@Composable
private fun LandscapeLayout(
    settings: SettingsStore,
    onTap: () -> Unit,
    onKeyboard: () -> Unit,
    onShortcuts: () -> Unit,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    availableWidth: Dp,
    availableHeight: Dp,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit
) {
    // 方向盘同时受屏高与左栏宽度约束，吃掉纵向剩余空间
    val dpadSize = minOf(
        (availableHeight - 92.dp).coerceIn(112.dp, 230.dp),
        (availableWidth * 0.26f).coerceIn(112.dp, 230.dp)
    )
    Row(
        // 底部多留 12dp：触控板整体上抬，不再贴着屏幕下沿
        Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 横屏左栏：音量条在上、方向盘在下（两者位置互换）
            VolumeBar(onTap = onTap)
            Spacer(Modifier.height(10.dp))
            DpadSection(size = dpadSize, onTap = onTap)
        }
        // 中栏：快捷键两列（与右侧触控板互换位置，右手拇指可直接够到触控板）
        SideRail(
            onTap = onTap,
            onKeyboard = onKeyboard,
            onShortcuts = onShortcuts,
            onDevices = onDevices,
            onSettings = onSettings,
            modifier = Modifier.width(140.dp).fillMaxHeight()
        )
        // 右栏：触控板，滚动条放到左侧，避免贴屏幕右边缘
        TouchpadPanel(
            modifier = Modifier.weight(1.5f).fillMaxHeight(),
            settings = settings,
            onTap = onTap,
            compact = true,
            stripLeading = true,
            airActive = airActive,
            onAirActiveChange = onAirActiveChange
        )
    }
}

/**
 * 横屏右侧功能栏：6 行 × 2 列，行高均分整栏高度，
 * 不再出现按钮挤在上半截、下半截大片空白的情况。
 */
@Composable
private fun SideRail(
    onTap: () -> Unit,
    onKeyboard: () -> Unit,
    onShortcuts: () -> Unit,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RailRow {
            RailKey("Esc", Modifier.weight(1f)) { onTap(); HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ESC) }
            RailKey("F11", Modifier.weight(1f)) { onTap(); HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_F11) }
        }
        RailRow {
            RailKey("F5", Modifier.weight(1f)) { onTap(); HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_F5) }
            RailKey("Tab", Modifier.weight(1f)) { onTap(); HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_TAB) }
        }
        RailRow {
            RailHoldKey("⌫", Modifier.weight(1f), HidReportBuilder.KEY_BACKSPACE, onTap)
            RailHoldKey("Del", Modifier.weight(1f), HidReportBuilder.KEY_DELETE, onTap)
        }
        RailRow {
            RailTool("开始", Modifier.weight(1f), icon = AppIcons.Windows) { onTap(); HidRemoteManager.sendGuiKey() }
            RailTool("快捷键", Modifier.weight(1f), textIcon = "F1") { onTap(); onShortcuts() }
        }
        RailRow {
            RailTool("键盘", Modifier.weight(1f), icon = AppIcons.Keyboard) { onTap(); onKeyboard() }
            RailTool("设备", Modifier.weight(1f), icon = AppIcons.Bluetooth) { onTap(); onDevices() }
        }
        RailRow {
            RailTool("设置", Modifier.weight(1f), icon = Icons.Default.Settings) { onTap(); onSettings() }
            RailTool("桌面", Modifier.weight(1f), icon = Icons.Default.Home) {
                onTap(); HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_D)
            }
        }
    }
}

/**
 * 消费者控制（音量等）不经过键盘报告，主机不会自动重复，
 * 所以按住时由 App 端定时连发：首按立即执行，340ms 后每 105ms 一次，松手停止。
 */
@Composable
private fun Modifier.repeatPress(onFirst: () -> Unit, onRepeat: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val first by rememberUpdatedState(onFirst)
    val repeat by rememberUpdatedState(onRepeat)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            first()
            val job = scope.launch {
                delay(340)
                while (isActive) {
                    repeat()
                    delay(105)
                }
            }
            try {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    ch.consume()
                    if (!ch.pressed) break
                }
            } finally {
                job.cancel()
            }
        }
    }
}

/**
 * 按住重复：按下即发 keyDown 并保持，由主机按键盘重复率连续触发，松手 keyUp。
 * 用于退格/删除这类"长按要连续删除"的键。
 */
private fun Modifier.holdPress(onDown: () -> Unit, onUp: () -> Unit): Modifier =
    this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            onDown()
            try {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    ch.consume()
                    if (!ch.pressed) break
                }
            } finally {
                onUp()
            }
        }
    }

// ==================== 模块化按钮：功能分发 ====================
// 按钮的「外观/所在位置」由 slot 决定，「行为」由绑定的 ButtonAction 决定。
// 编辑界面暂不提供，但分发、持久化、渲染接入已全部打通，后续加编辑 UI 即可生效。

/** 四个页面导航回调，供导航类按钮分发使用。 */
private data class NavActions(
    val onShortcuts: () -> Unit,
    val onKeyboard: () -> Unit,
    val onDevices: () -> Unit,
    val onSettings: () -> Unit
)

/** 执行一个按钮功能。repeatOnly=true 时只重发 HID 动作，不再触发震动与页面跳转。 */
private fun performAction(
    action: ButtonAction,
    onTap: () -> Unit,
    nav: NavActions,
    repeatOnly: Boolean = false
) {
    if (!repeatOnly) onTap()
    when (action) {
        ButtonAction.ESC -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ESC)
        ButtonAction.F11 -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_F11)
        ButtonAction.F5 -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_F5)
        ButtonAction.TAB -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_TAB)
        ButtonAction.BACKSPACE -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_BACKSPACE)
        ButtonAction.VOL_UP -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP)
        ButtonAction.MUTE -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
        ButtonAction.VOL_DOWN -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
        ButtonAction.SWITCH_WIN -> HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_TAB)
        ButtonAction.DESKTOP -> HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_D)
        ButtonAction.BACK -> HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_LEFT_ARROW)
        ButtonAction.START -> HidRemoteManager.sendGuiKey()
        ButtonAction.SHORTCUTS -> if (!repeatOnly) nav.onShortcuts()
        ButtonAction.KEYBOARD -> if (!repeatOnly) nav.onKeyboard()
        ButtonAction.DEVICES -> if (!repeatOnly) nav.onDevices()
        ButtonAction.SETTINGS -> if (!repeatOnly) nav.onSettings()
    }
}

/** 图标 key → Compose 图标；返回 null 表示该按钮以文字形式展示。 */
private fun actionIcon(key: String): ImageVector? = when (key) {
    "vol_up" -> Icons.Default.Add
    "mute" -> AppIcons.VolumeOff
    "vol_down" -> AppIcons.Remove
    "switch" -> AppIcons.SwitchWindow
    "home" -> Icons.Default.Home
    "back" -> AppIcons.ArrowBack
    "windows" -> AppIcons.Windows
    "keyboard" -> AppIcons.Keyboard
    "bluetooth" -> AppIcons.Bluetooth
    "settings" -> Icons.Default.Settings
    else -> null
}

/** 无图标按钮的文字图形（顶部文字键 / 快捷键 F1 用）。 */
private fun actionGlyph(action: ButtonAction): String = when (action.icon) {
    "f1" -> "F1"
    else -> action.label
}

/** 按 action 的按压模式套上对应手势：单击 / 长按连发 / 按住不放。 */
@Composable
private fun Modifier.actionPress(
    action: ButtonAction,
    onTap: () -> Unit,
    nav: NavActions
): Modifier = when (action.press) {
    PressMode.CLICK -> this.clickable { performAction(action, onTap, nav) }
    PressMode.REPEAT -> this.repeatPress(
        onFirst = { performAction(action, onTap, nav) },
        onRepeat = { performAction(action, onTap, nav, repeatOnly = true) }
    )
    PressMode.HOLD -> this.holdPress(
        onDown = {
            onTap()
            // 当前 HOLD 类型仅退格；如后续扩展可在此按 action 分派 keyDown。
            HidRemoteManager.sendKeyDown(0, HidReportBuilder.KEY_BACKSPACE)
        },
        onUp = { HidRemoteManager.sendKeyUp() }
    )
}

/** 可长按连续触发的侧栏键（退格 / Delete）。 */
@Composable
private fun RailHoldKey(
    label: String,
    modifier: Modifier = Modifier,
    code: Int,
    onTap: () -> Unit
) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
            .holdPress(
                onDown = { onTap(); HidRemoteManager.sendKeyDown(0, code) },
                onUp = { HidRemoteManager.sendKeyUp() }
            ),
        contentAlignment = Alignment.Center
    ) { Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun ColumnScope.RailRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().weight(1f),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun RailKey(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun RailTool(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textIcon: String? = null,
    onClick: () -> Unit
) {
    // 横屏格子偏扁，图标与文字横向排列；无图标时保持纯文字居中
    Row(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(16.dp))
        } else if (textIcon != null) {
            Text(textIcon, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(4.dp))
        Text(label, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

// ==================== 快捷键行 ====================

@Composable
private fun KeyStrip(actions: List<ButtonAction>, onTap: () -> Unit, nav: NavActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { action ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BgSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .actionPress(action, onTap, nav)
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(actionGlyph(action), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(action.hint, color = TextTertiary, fontSize = 10.sp)
            }
        }
    }
}

// ==================== 音量条 ====================

@Composable
private fun VolumeBar(onTap: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(BgSurface)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VolBtn(
            AppIcons.Remove, "音量−", repeatable = true,
            onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN) }
        ) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.VolumeUp, null, tint = Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("音量", color = TextSecondary, fontSize = 13.sp)
            }
        }
        VolBtn(AppIcons.VolumeOff, "静音") {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
        }
        VolBtn(
            Icons.Default.Add, "音量+", repeatable = true,
            onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP) }
        ) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP)
        }
    }
}

@Composable
private fun VolBtn(
    icon: ImageVector,
    desc: String,
    repeatable: Boolean = false,
    onRepeat: () -> Unit = {},
    onClick: () -> Unit
) {
    val actionModifier = if (repeatable) {
        Modifier.repeatPress(onFirst = onClick, onRepeat = onRepeat)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface2)
            .then(actionModifier),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
}

// ==================== 方向盘（中心确认） ====================

@Composable
private fun DpadSection(size: Dp, onTap: () -> Unit) {
    val px = with(LocalDensity.current) { size.toPx() }
    // 当前按下方位：0 无 / 1 上 / 2 下 / 3 左 / 4 右 / 5 中心
    var pressed by remember { mutableIntStateOf(0) }

    /** 把触点映射到方位：中心圆内算 OK，其余按角度落在四个 90° 象限里。 */
    fun hitTest(pos: Offset): Int {
        val d = pos - Offset(px / 2f, px / 2f)
        val r = d.getDistance()
        if (r > px * 0.5f) return 0
        if (r < px * 0.175f) return 5
        val deg = Math.toDegrees(atan2(d.y.toDouble(), d.x.toDouble()))
        return when {
            deg >= -45.0 && deg < 45.0 -> 4      // 右
            deg >= 45.0 && deg < 135.0 -> 2      // 下
            deg >= 135.0 || deg < -135.0 -> 3    // 左
            else -> 1                            // 上
        }
    }

    fun codeOf(dir: Int): Int = when (dir) {
        1 -> HidReportBuilder.KEY_UP_ARROW
        2 -> HidReportBuilder.KEY_DOWN_ARROW
        3 -> HidReportBuilder.KEY_LEFT_ARROW
        4 -> HidReportBuilder.KEY_RIGHT_ARROW
        else -> HidReportBuilder.KEY_ENTER
    }

    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(px) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        // 按住即 keyDown 并保持：主机按键盘重复率自动连发，
                        // 播放器的"长按方向键倍速播放"必须依赖按键持续按下，
                        // 逐次 down/up 只会被当成一次次快进。
                        var held = 0
                        fun hold(dir: Int) {
                            if (dir == 5) {
                                // 中心 OK 保持单击语义，避免长按连续触发确认
                                if (held != 0) { HidRemoteManager.sendKeyUp(); held = 0 }
                                pressed = 5
                                onTap()
                                HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ENTER)
                                return
                            }
                            if (dir == held) return
                            if (held != 0) HidRemoteManager.sendKeyUp()
                            held = dir
                            pressed = dir
                            if (dir != 0) {
                                onTap()
                                HidRemoteManager.sendKeyDown(0, codeOf(dir))
                            }
                        }

                        hold(hitTest(down.position))
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) break
                                // 手指滑到别的象限时切换按键（先松开旧的再按新的）
                                hold(hitTest(ch.position))
                            }
                        } finally {
                            if (held != 0) HidRemoteManager.sendKeyUp()
                            pressed = 0
                        }
                    }
                }
        ) {
            val radius = this.size.minDimension / 2f
            val c = center
            // 底盘
            drawCircle(brush = DpadGradient, radius = radius * 0.98f, center = c)
            drawCircle(
                color = Color.White.copy(alpha = 0.07f),
                radius = radius * 0.98f,
                center = c,
                style = Stroke(1.dp.toPx())
            )
            // 四个方向键各占 90° 扇形，平分整个圆盘（中心圆留给 OK）
            // 内缘 0.36r：正好让开中心 OK（半径 0.35r），扇形不被遮挡、面积最大
            val inner = radius * 0.36f
            val outer = radius * 0.965f
            val mids = listOf(1 to -90f, 2 to 90f, 3 to 180f, 4 to 0f)
            mids.forEach { (dir, mid) ->
                val path = Path().apply {
                    arcTo(Rect(c, outer), mid - 41f, 82f, true)
                    arcTo(Rect(c, inner), mid + 41f, -82f, false)
                    close()
                }
                drawPath(
                    path,
                    if (pressed == dir) Accent.copy(alpha = 0.5f) else BgSurface2
                )
                drawPath(path, Color.White.copy(alpha = 0.06f), style = Stroke(1.dp.toPx()))
            }
        }

        // 方位箭头
        val iconSize = size * 0.17f
        val off = size * 0.33f
        val arrowTint = Accent.copy(alpha = 0.92f)
        Icon(AppIcons.KeyboardArrowUp, null, tint = arrowTint,
            modifier = Modifier.size(iconSize).offset(y = -off))
        Icon(AppIcons.KeyboardArrowDown, null, tint = arrowTint,
            modifier = Modifier.size(iconSize).offset(y = off))
        Icon(AppIcons.KeyboardArrowLeft, null, tint = arrowTint,
            modifier = Modifier.size(iconSize).offset(x = -off))
        Icon(AppIcons.KeyboardArrowRight, null, tint = arrowTint,
            modifier = Modifier.size(iconSize).offset(x = off))

        // 中心确认键
        Box(
            Modifier
                .size(size * 0.35f)
                .clip(CircleShape)
                .background(AccentGradient)
                .clickable {
                    onTap()
                    HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ENTER)
                },
            contentAlignment = Alignment.Center
        ) {
            Text("OK", color = Color(0xFF0B0E14), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==================== 触控板 + 右侧滚动条 ====================

@Composable
private fun TouchpadPanel(
    modifier: Modifier = Modifier,
    settings: SettingsStore,
    onTap: () -> Unit,
    compact: Boolean,
    stripLeading: Boolean = false,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit
) {
    val pointerSpeed by settings.pointerSpeed.collectAsState()
    val pointerInertia by settings.pointerInertia.collectAsState()
    val scrollSpeed by settings.scrollSpeed.collectAsState()
    val naturalScroll by settings.naturalScroll.collectAsState()
    val stripWidth by settings.scrollStripWidth.collectAsState()
    val scrollHaptic by settings.scrollHaptic.collectAsState()
    val airMouse by settings.airMouse.collectAsState()
    val airSens by settings.airMouseSensitivity.collectAsState()
    val invX by settings.airMouseInvertX.collectAsState()
    val invY by settings.airMouseInvertY.collectAsState()

    AirMouseEffect(
        active = airMouse && airActive,
        sensitivity = airSens,
        invertX = invX,
        invertY = invY
    )

    // 横屏（compact）或设置里关闭飞鼠时，重置激活态，避免状态残留
    LaunchedEffect(compact, airMouse) {
        if ((compact || !airMouse) && airActive) onAirActiveChange(false)
    }

    Column(modifier) {
        // 飞鼠开关入口：仅当设置里启用飞鼠且非横屏时显示，靠右对齐；关闭时整行不渲染，不留空白
        if (!compact && airMouse) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (airActive) Accent.copy(alpha = 0.18f) else BgSurface)
                        .clickable { onAirActiveChange(!airActive) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.Mouse, null,
                        tint = if (airActive) Accent else TextTertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (airActive) "飞鼠 开" else "飞鼠 关",
                        color = if (airActive) Accent else TextTertiary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        val stripModifier = Modifier
            .width(stripWidth.coerceIn(22f, 76f).dp)
            .fillMaxHeight()
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (stripLeading) {
                ScrollStrip(
                    modifier = stripModifier,
                    scrollSpeed = scrollSpeed,
                    naturalScroll = naturalScroll,
                    hapticEnabled = scrollHaptic
                )
            }
            TouchSurface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                pointerSpeed = pointerSpeed,
                inertiaEnabled = pointerInertia,
                airMouseActive = airMouse && airActive,
                hint = if (airMouse && airActive) "转动手机 → 光标跟随移动"
                else "滑动移动光标\n轻点左键 · 长按拖动 · 松手右键 · 双指中键",
                onTap = onTap
            )
            if (!stripLeading) {
                ScrollStrip(
                    modifier = stripModifier,
                    scrollSpeed = scrollSpeed,
                    naturalScroll = naturalScroll,
                    hapticEnabled = scrollHaptic
                )
            }
        }
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
    }
}

@Composable
private fun TouchSurface(
    modifier: Modifier,
    pointerSpeed: Float,
    inertiaEnabled: Boolean,
    airMouseActive: Boolean,
    hint: String,
    onTap: () -> Unit
) {
    var lastTapAt by remember { mutableLongStateOf(0L) }
    // 飞鼠拖动锁定：长按后左键保持按下，转手机即可拖动，再轻点一次结束
    var dragLocked by remember { mutableStateOf(false) }
    // 惯性滑行任务：新手势按下时立即终止
    var flingJob by remember { mutableStateOf<Job?>(null) }
    // 拖动收尾时左键的释放被推迟到滑行结束，这里记录"还欠一次松开"
    var flingPendingLeftRelease by remember { mutableStateOf(false) }
    val gestureScope = rememberCoroutineScope()

    /**
     * 惯性滑行：按松手瞬间的速度继续移动光标，每 16ms 衰减一次。
     * releaseLeftAtEnd = true 时（拖动结束）滑行期间保持左键按下，等惯性走完再松开，
     * 避免"手一松画面立刻钉死"的僵硬感。
     */
    fun startFling(vxIn: Float, vyIn: Float, releaseLeftAtEnd: Boolean) {
        var vx = vxIn.coerceIn(-46f, 46f)
        var vy = vyIn.coerceIn(-46f, 46f)
        flingJob?.cancel()
        // 视觉停止点：低于 1.6px/帧（约 100px/s）时人眼已经看不出在动，
        // 直接结束滑行并同步松开左键，避免"光标停住了手还按着"的拖尾。
        val stopSpeed = 1.6f
        if (abs(vx) < stopSpeed && abs(vy) < stopSpeed) {
            if (releaseLeftAtEnd) HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
            return
        }
        if (releaseLeftAtEnd) flingPendingLeftRelease = true
        flingJob = gestureScope.launch {
            try {
                var accX = 0f
                var accY = 0f
                while (abs(vx) >= stopSpeed || abs(vy) >= stopSpeed) {
                    delay(16)
                    accX += vx
                    accY += vy
                    val ix = accX.toInt()
                    val iy = accY.toInt()
                    accX -= ix
                    accY -= iy
                    if (ix != 0 || iy != 0) {
                        HidRemoteManager.sendMouseMove(
                            HidReportBuilder.applySpeed(ix.toFloat(), pointerSpeed),
                            HidReportBuilder.applySpeed(iy.toFloat(), pointerSpeed)
                        )
                    }
                    vx *= 0.86f
                    vy *= 0.86f
                    // 弱轴直接归零，只让主方向滑完，减少慢速漂移造成的拖尾
                    if (abs(vx) < 1f) vx = 0f
                    if (abs(vy) < 1f) vy = 0f
                }
            } finally {
                if (releaseLeftAtEnd && flingPendingLeftRelease) {
                    flingPendingLeftRelease = false
                    HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                }
            }
        }
    }

    // 飞鼠关闭时立刻释放，避免电脑端一直处于按住状态
    LaunchedEffect(airMouseActive) {
        if (!airMouseActive && dragLocked) {
            dragLocked = false
            HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (dragLocked) HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
            if (flingPendingLeftRelease) HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
        }
    }

    val edgeColor = if (dragLocked) Accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.05f)
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(BgSurface, BgSurface2)))
            .border(1.dp, edgeColor, RoundedCornerShape(18.dp))
            .pointerInput(pointerSpeed, airMouseActive, inertiaEnabled) {
                var carryX = 0f
                var carryY = 0f
                val moveSlop = 8.dp.toPx()
                val dragSlop = 3.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    // 新手势立刻接管，终止上一段惯性滑行
                    flingJob?.cancel()
                    flingJob = null
                    // 上一段拖动收尾还没松开左键：这里补上，避免一直按住
                    if (flingPendingLeftRelease) {
                        flingPendingLeftRelease = false
                        HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                    }
                    // 开始时是否已处于飞鼠拖动锁定
                    val wasLocked = dragLocked
                    // 双击窗口放宽到 420ms，第二次按下立刻进入拖动
                    val doubleTap = !wasLocked && System.currentTimeMillis() - lastTapAt < 420L
                    var totalMove = 0f
                    var moved = false
                    var maxPointers = 1
                    var armed = false          // 长按已识别：松手=右键，一动=拖动
                    var dragging = doubleTap
                    // 甩动速度估计（折算成每帧 16ms 的位移）
                    var velX = 0f
                    var velY = 0f
                    var lastT = System.currentTimeMillis()
                    if (doubleTap) {
                        lastTapAt = 0L
                        HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
                    }

                    var longJob: Job? = null
                    if (!doubleTap && !wasLocked) {
                        longJob = gestureScope.launch {
                            delay(if (airMouseActive) 360 else 520)
                            if (!moved && maxPointers == 1) {
                                if (airMouseActive) {
                                    // 飞鼠模式：长按 = 按住左键并锁定，松手后保持，转手机继续拖
                                    dragLocked = true
                                    onTap()
                                    HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
                                } else {
                                    // 长按识别成功立即振动，此时还没发右键：不动松手才是右键
                                    armed = true
                                    onTap()
                                }
                            }
                        }
                    }

                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.all { !it.pressed }) break
                        maxPointers = maxOf(maxPointers, ev.changes.count { it.pressed })
                        if (maxPointers > 1) {
                            longJob?.cancel()
                            armed = false
                        }

                        if (maxPointers == 1) {
                            val c = ev.changes.firstOrNull { it.pressed } ?: break
                            val dx = c.position.x - c.previousPosition.x
                            val dy = c.position.y - c.previousPosition.y
                            c.consume()
                            totalMove += abs(dx) + abs(dy)
                            if (totalMove > moveSlop) moved = true
                            // 速度估计：瞬时位移折算到 16ms 一帧，再做轻量平滑
                            val now = System.currentTimeMillis()
                            val dtMs = (now - lastT).coerceIn(4L, 48L)
                            lastT = now
                            velX = velX * 0.55f + (dx / dtMs * 16f) * 0.45f
                            velY = velY * 0.55f + (dy / dtMs * 16f) * 0.45f
                            // 长按后只要移动 3dp 就按住左键拖动，不必先双击
                            if (armed && !dragging && totalMove > dragSlop) {
                                armed = false
                                dragging = true
                                HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
                            }
                            carryX += dx
                            carryY += dy
                            val mx = carryX.toInt()
                            val my = carryY.toInt()
                            carryX -= mx
                            carryY -= my
                            if (mx != 0 || my != 0) {
                                HidRemoteManager.sendMouseMove(
                                    HidReportBuilder.applySpeed(mx.toFloat(), pointerSpeed),
                                    HidReportBuilder.applySpeed(my.toFloat(), pointerSpeed)
                                )
                            }
                        } else {
                            // 双指只吞事件（滚动统一走右侧滚动条），双指轻点 = 中键
                            ev.changes.forEach { it.consume() }
                        }
                    }

                    longJob?.cancel()
                    when {
                        // 锁定中轻点 = 结束拖动；有滑动则保持锁定，继续拖着走
                        wasLocked -> {
                            if (!moved) {
                                dragLocked = false
                                onTap()
                                HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                            }
                        }
                        // 本次手势里刚锁定：松手继续保持按住
                        dragLocked -> Unit
                        dragging -> {
                            // 拖动松手：左键不立刻放开，先按惯性滑完再松，画面不会瞬间停住
                            lastTapAt = 0L
                            if (inertiaEnabled) {
                                startFling(velX, velY, releaseLeftAtEnd = true)
                            } else {
                                HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                            }
                        }
                        armed -> {
                            onTap()
                            HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_RIGHT)
                        }
                        maxPointers >= 2 && !moved -> {
                            HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_MIDDLE)
                        }
                        !moved -> {
                            // 轻点 = 左键单击，触控板不振动（避免频繁点击时的手感干扰）
                            HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_LEFT)
                            lastTapAt = System.currentTimeMillis()
                        }
                    }

                    // 普通滑动松手后按甩动速度继续滑行（不涉及左键）
                    if (inertiaEnabled && moved && maxPointers == 1 &&
                        !wasLocked && !dragLocked && !dragging
                    ) {
                        startFling(velX, velY, releaseLeftAtEnd = false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            when {
                dragLocked -> "拖动锁定中\n转手机拖动 · 轻点结束"
                airMouseActive -> "转动手机 → 光标移动\n长按触控板 → 按住拖动"
                else -> hint
            },
            color = if (dragLocked) Accent else TextTertiary, fontSize = 11.sp, lineHeight = 17.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** 触控板右侧滚动条：中间上下滑动滚页面、左右滑动横向平移；上下三角支持长按连续滚动。 */
/**
 * 滚动条"表冠"振动：极短的低幅脉冲，速度越快幅度略高，
 * 慢速时更轻、快速滑动时段落感更实，模拟机械表冠的逐格回馈。
 */
private fun scrollTick(context: Context, enabled: Boolean, speedPx: Float) {
    if (!enabled) return
    val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vib == null || !vib.hasVibrator()) return
    // 固定轻幅度：单帧位移 0..40px 映射 0..1，快滑时略增（0.30 → 0.52），慢滑保持"点到为止"
    val boost = (speedPx / 40f).coerceIn(0f, 1f)
    val amp = ((0.30f + 0.22f * boost) * 255f).toInt().coerceIn(1, 255)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = if (vib.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(5L, amp)
        } else {
            VibrationEffect.createOneShot(5L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vib.vibrate(effect)
    } else {
        @Suppress("DEPRECATION") vib.vibrate(6L)
    }
}

@Composable
private fun ScrollStrip(
    modifier: Modifier,
    scrollSpeed: Float,
    naturalScroll: Boolean,
    hapticEnabled: Boolean
) {
    val context = LocalContext.current
    // 用普通数组做节流时间戳，避免每次 tick 都触发重组
    val gate = remember { longArrayOf(0L) }
    val hapticOn by rememberUpdatedState(hapticEnabled)
    val scrollSign = if (naturalScroll) 1f else -1f
    // 三角按钮单次滚动格数、拖动灵敏度共用同一个"滚动速度"设置
    val step = (scrollSpeed / 100f).roundToInt().coerceAtLeast(1)
    // 拖动灵敏度：80% 时每 dp 位移约 0.24 格，按屏幕密度把 px 归一成 dp，
    // 不同分辨率的手机手感一致（此前固定 0.45/px 且再乘一次速度，导致过快且调低无效）
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val dragScale = 0.30f * (scrollSpeed / 100f) / density
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(BgSurface2, BgSurface)))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RepeatScrollArrow("▲", 1, step, hapticEnabled, Modifier.fillMaxWidth())
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(scrollSpeed, naturalScroll) {
                    var carryX = 0f
                    var carryY = 0f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.all { !it.pressed }) break
                            val c = ev.changes.firstOrNull { it.pressed } ?: break
                            val dx = c.position.x - c.previousPosition.x
                            val dy = c.position.y - c.previousPosition.y
                            c.consume()
                            carryY += dy * dragScale * scrollSign
                            carryX -= dx * dragScale * scrollSign
                            val v = carryY.toInt()
                            val h = carryX.toInt()
                            carryY -= v
                            carryX -= h
                            if (v != 0 || h != 0) {
                                // 灵敏度已在 dragScale 里乘过速度，这里不再二次缩放
                                HidRemoteManager.sendScroll2(v, h)
                                // 表冠段落感：每滚过一格一次轻脉冲，22ms 节流防止马达糊成一片
                                val now = System.nanoTime() / 1_000_000L
                                if (hapticOn && now - gate[0] >= 22L) {
                                    gate[0] = now
                                    scrollTick(context, true, abs(dy).coerceAtLeast(abs(dx)))
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "滚\n动", color = TextTertiary, fontSize = 10.sp,
                lineHeight = 13.sp, textAlign = TextAlign.Center
            )
        }
        RepeatScrollArrow("▼", -1, step, hapticEnabled, Modifier.fillMaxWidth())
    }
}

/** 滚动条三角：点一下滚一格，按住 360ms 后每 85ms 连续滚。 */
@Composable
private fun RepeatScrollArrow(
    label: String,
    direction: Int,
    step: Int,
    hapticEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, hapticEnabled) {
        if (!pressed) return@LaunchedEffect
        HidRemoteManager.sendScroll2(direction * step, 0)
        scrollTick(context, hapticEnabled, 12f)
        delay(360)
        while (true) {
            HidRemoteManager.sendScroll2(direction * step, 0)
            scrollTick(context, hapticEnabled, 12f)
            delay(85)
        }
    }
    Box(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Accent.copy(alpha = 0.20f) else Color.Transparent)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (pressed) Accent else TextTertiary,
            fontSize = 11.sp, fontWeight = FontWeight.Medium
        )
    }
}

// ==================== 飞鼠：陀螺仪指向 ====================

@Composable
private fun AirMouseEffect(
    active: Boolean,
    sensitivity: Float,
    invertX: Boolean,
    invertY: Boolean
) {
    val context = LocalContext.current
    DisposableEffect(active, sensitivity, invertX, invertY) {
        if (!active) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (sm == null || gyro == null) return@DisposableEffect onDispose { }

        var smoothPitch = 0f   // 重力对齐坐标系下的俯仰角速度
        var smoothYaw = 0f     // 重力对齐坐标系下的水平角速度
        var carryX = 0f
        var carryY = 0f
        var lastT = 0L

        // 世界"上"在设备坐标中的单位向量：由重力传感器实时更新。
        // 有了它，左右永远绕重力轴、上下永远绕水平横轴——竖持、平放、斜着拿灵敏度都一致。
        var upX = 0f; var upY = 0f; var upZ = 1f
        var hasGravity = false

        // 重低通：0.72 的时间常数约 55ms，把陀螺仪的高频噪声压掉大半，光标更"定"
        val alpha = 0.72f
        // 100% 对应旧版 180 的 1.67 倍，整体更跟手；位移严格与转过的角度成正比
        val gain = sensitivity / 100f * 3000f

        // 运动门控（迟滞 + 保持）：一旦确认在动就 1:1 透传所有角速度，
        // 只有真正静止 180ms 后才归零。逐帧死区会砍掉慢速移动的大半位移，这里不再使用。
        val enter = 0.022f             // rad/s，越过即判定"开始移动"
        val exit = 0.012f              // rad/s，低于此值持续 140ms 判定"已静止"
        val quietMs = 140L
        var yawMoving = false
        var pitchMoving = false
        var yawQuietAt = 0L
        var pitchQuietAt = 0L
        // 陀螺零偏：静止时缓慢吸收，避免 bias 悄悄抵消慢速移动、造成"慢移少走一截"
        var biasYaw = 0f
        var biasPitch = 0f

        val gravityListener = object : SensorEventListener {
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                val v = e.values
                val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
                if (n < 1f) return
                val nx = v[0] / n; val ny = v[1] / n; val nz = v[2] / n
                if (!hasGravity) {
                    upX = nx; upY = ny; upZ = nz; hasGravity = true
                } else {
                    // 权重 0.35 + 20ms 采样：时间常数约 40ms，倾斜手机时 up 立刻跟上，
                    // 否则重力方向滞后会让倾斜动作"漏"进水平通道，表现为拿歪就飘。
                    upX = upX * 0.65f + nx * 0.35f
                    upY = upY * 0.65f + ny * 0.35f
                    upZ = upZ * 0.65f + nz * 0.35f
                    val m = sqrt(upX * upX + upY * upY + upZ * upZ).coerceAtLeast(0.001f)
                    upX /= m; upY /= m; upZ /= m
                }
            }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val now = e.timestamp
                val dt = if (lastT != 0L)
                    ((now - lastT) / 1_000_000_000f).coerceIn(0.002f, 0.05f) else 0.016f
                lastT = now

                val gx = e.values[0]
                val gy = e.values[1]
                val gz = e.values[2]

                // 左右：绕重力轴的角速度，与手机怎么拿无关
                val rawYaw = gx * upX + gy * upY + gz * upZ
                // 垂直于重力轴的分量 = 倾斜/俯仰动作的大小。倾斜占主导、水平分量只是"漏进来"的那点时，
                // 说明用户只是在调整握姿，把水平分量压到 20%，避免拿歪就飘。
                val mag2 = gx * gx + gy * gy + gz * gz
                val tiltRate = sqrt((mag2 - rawYaw * rawYaw).coerceAtLeast(0f))
                val yawRate =
                    if (tiltRate > 0.30f && abs(rawYaw) < tiltRate * 0.35f) rawYaw * 0.2f
                    else rawYaw
                // 上下：水平面内垂直于机身朝向的轴；接近平放时该轴退化，退回设备 X 轴
                var ax = -upY
                var ay = upX
                val an = sqrt(ax * ax + ay * ay)
                val pitchRate: Float
                if (an < 0.3f) {
                    pitchRate = gx
                } else {
                    ax /= an; ay /= an
                    pitchRate = gx * ax + gy * ay
                }

                val cy = yawRate - biasYaw
                val cp = pitchRate - biasPitch
                smoothYaw = smoothYaw * alpha + cy * (1 - alpha)
                smoothPitch = smoothPitch * alpha + cp * (1 - alpha)

                val nowMs = now / 1_000_000L
                if (abs(smoothYaw) > enter) {
                    yawMoving = true; yawQuietAt = 0L
                } else if (yawMoving && abs(smoothYaw) < exit) {
                    if (yawQuietAt == 0L) yawQuietAt = nowMs
                    else if (nowMs - yawQuietAt >= quietMs) { yawMoving = false; yawQuietAt = 0L }
                }
                if (abs(smoothPitch) > enter) {
                    pitchMoving = true; pitchQuietAt = 0L
                } else if (pitchMoving && abs(smoothPitch) < exit) {
                    if (pitchQuietAt == 0L) pitchQuietAt = nowMs
                    else if (nowMs - pitchQuietAt >= quietMs) { pitchMoving = false; pitchQuietAt = 0L }
                }

                if (!yawMoving && !pitchMoving) {
                    if (abs(cy) < 0.02f) biasYaw += cy * 0.03f
                    if (abs(cp) < 0.02f) biasPitch += cp * 0.03f
                }

                val yaw = if (yawMoving) smoothYaw else 0f
                val pitch = if (pitchMoving) smoothPitch else 0f

                // 左右与上下共用同一增益，八方向灵敏度严格一致
                var dx = -yaw * gain * dt
                var dy = -pitch * gain * dt
                if (invertX) dx = -dx
                if (invertY) dy = -dy

                dx = dx.coerceIn(-55f, 55f)
                dy = dy.coerceIn(-55f, 55f)

                carryX += dx
                carryY += dy
                val ix = carryX.toInt()
                val iy = carryY.toInt()
                carryX -= ix
                carryY -= iy
                if (ix != 0 || iy != 0) HidRemoteManager.sendMouseMove(ix, iy)
            }

            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
        val gravitySensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (gravitySensor != null) {
            sm.registerListener(gravityListener, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
        }
        onDispose {
            sm.unregisterListener(listener)
            sm.unregisterListener(gravityListener)
        }
    }
}

// ==================== 底部工具栏 ====================

@Composable
private fun BottomTools(actions: List<ButtonAction>, onTap: () -> Unit, nav: NavActions) {
    // 与上方快捷键行（KeyStrip）完全同款：一排等宽圆角卡片，由 action 列表驱动。
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { action ->
            ToolBtn(action, Modifier.weight(1f), onTap, nav)
        }
    }
}

@Composable
private fun ToolBtn(
    action: ButtonAction,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    nav: NavActions
) {
    val icon = actionIcon(action.icon)
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
            .actionPress(action, onTap, nav)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Icon(icon, action.label, tint = Accent, modifier = Modifier.size(20.dp))
        } else {
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                Text(actionGlyph(action), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(action.label, color = TextSecondary, fontSize = 10.sp, maxLines = 1)
    }
}
