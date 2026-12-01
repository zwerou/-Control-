package com.example.bluetoothremote.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bluetoothremote.HidRemoteManager
import com.example.bluetoothremote.HidReportBuilder
import com.example.bluetoothremote.SettingsStore
import com.example.bluetoothremote.ui.theme.*

/** 统一的轻触反馈。 */
internal fun vibrateFeedback(context: Context, enabled: Boolean, ms: Long = 12) {
    if (!enabled) return
    val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    vib?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
}

/**
 * 悬浮面板外壳：不再用 Dialog（其窗口高度由系统按内容撑开，横屏必然顶出屏幕），
 * 改为普通布局里的全屏覆盖层，面板高度直接由可用区域约束，底部永远在屏幕内。
 */
@Composable
private fun PanelScaffold(
    title: String,
    onDismiss: () -> Unit,
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    Box(Modifier.fillMaxSize()) {
        // 遮罩铺满整个窗口（含状态栏区域），点击空白处收起
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { onDismiss() }
        )
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.BottomCenter
        ) {
            val hPad = if (landscape) 10.dp else 0.dp
            // 竖屏底边距 28dp、横屏 22dp：竖屏上一版 50dp 抬得过高，下移约 3mm 回到拇指自然区
            val bottomGap = if (landscape) 22.dp else 28.dp
            val panelMaxHeight = (maxHeight - bottomGap).coerceAtLeast(150.dp)
            val panelMaxWidth = if (landscape)
                minOf(maxWidth - hPad * 2, 660.dp).coerceAtLeast(240.dp)
            else maxWidth

            Surface(
                color = BgSurface,
                shape = RoundedCornerShape(if (landscape) 20.dp else 26.dp),
                modifier = Modifier
                    .padding(start = hPad, end = hPad, bottom = bottomGap)
                    .widthIn(max = panelMaxWidth)
                    .fillMaxWidth()
                    .heightIn(max = panelMaxHeight)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    // 抓手 + 标题
                    Box(
                        Modifier.fillMaxWidth().padding(top = if (landscape) 6.dp else 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .width(38.dp).height(4.dp)
                                .background(BgElevated, RoundedCornerShape(2.dp))
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(
                            start = 20.dp, end = 12.dp,
                            top = if (landscape) 4.dp else 10.dp,
                            bottom = if (landscape) 2.dp else 4.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            title, color = TextPrimary,
                            fontSize = if (landscape) 15.sp else 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "收起",
                            color = Accent, fontSize = 14.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDismiss() }
                                .padding(horizontal = 12.dp, vertical = if (landscape) 4.dp else 6.dp)
                        )
                    }
                    // weight(fill=false)：内容不足时按内容高度收缩，超出时在面板内部滚动
                    if (header != null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (landscape) 10.dp else 12.dp)
                        ) { header() }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = if (landscape) 10.dp else 12.dp)
                            .padding(top = 4.dp, bottom = if (landscape) 10.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(if (landscape) 5.dp else 7.dp),
                        content = content
                    )
                }
            }
        }
    }
}

// ==================== 全键盘悬浮窗 ====================

@Composable
fun FloatingKeyboardPanel(settings: SettingsStore, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val keyVibrate by settings.keyVibrate.collectAsState()

    var stickyMod by remember { mutableIntStateOf(0) }
    var shiftOn by remember { mutableStateOf(false) }

    // 横屏可用高度小，按键压扁并缩小间距，保证一屏能看全键盘
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val compactKeys = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val keyH = if (compactKeys) 36.dp else 46.dp
    val arrowH = if (compactKeys) 32.dp else 44.dp
    val modH = if (compactKeys) 32.dp else 38.dp
    val rowGap = if (compactKeys) 4.dp else 6.dp

    fun press(mod: Int, code: Int) {
        vibrateFeedback(context, keyVibrate, 10)
        HidRemoteManager.sendKeyPress(mod, code)
    }

    /**
     * 按住类按键：按下只发 keyDown 并保持，由主机侧自动重复，松手才 keyUp。
     * 播放器的"长按方向键倍速播放"依赖按键持续按下的语义，
     * 反复 down/up 会被当成连续快进，不会进入倍速。
     */
    fun pressDown(mod: Int, code: Int) {
        vibrateFeedback(context, keyVibrate, 10)
        HidRemoteManager.sendKeyDown(mod, code)
    }

    // ---- 输入框：调用安卓输入法打字，点发送后整段直接输入到电脑 ----
    var draft by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val imeController = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }

    fun sendDraft() {
        val body = draft
        if (body.isBlank()) return
        val supported = body.count { HidReportBuilder.charToKey(it) != null }
        vibrateFeedback(context, keyVibrate, 14)
        HidRemoteManager.sendText(body)
        draft = ""
        notice = if (supported < body.count { !it.isWhitespace() })
            "已发送 $supported 个字符，中文/表情需在电脑上用输入法输入"
        else "已发送 $supported 个字符"
    }

    // 面板收起时打断未发完的文字，避免退出后还在往电脑里敲
    DisposableEffect(Unit) { onDispose { HidRemoteManager.cancelTyping() } }

    PanelScaffold(title = "键盘", onDismiss = onDismiss, header = {
        Column(Modifier.fillMaxWidth().padding(top = if (compactKeys) 4.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(if (compactKeys) 38.dp else 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgSurface2)
                        .clickable {
                            fieldFocus.requestFocus()
                            imeController?.show()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            "点这里用输入法打字，发送到电脑",
                            color = TextTertiary, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it; notice = "" },
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus)
                    )
                }
                Spacer(Modifier.width(8.dp))
                val canSend = draft.isNotBlank()
                Box(
                    Modifier
                        .height(if (compactKeys) 38.dp else 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (canSend) Accent else BgButton)
                        .clickable(enabled = canSend) {
                            imeController?.show()
                            sendDraft()
                        }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "发送",
                        color = if (canSend) Color.White else TextTertiary,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (notice.isNotEmpty()) {
                Text(
                    notice, color = TextSecondary, fontSize = 11.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
        }
    }) {
        // 修饰键
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModKey("Ctrl", stickyMod and HidReportBuilder.MOD_LEFT_CTRL != 0, Modifier.weight(1f), modH) {
                stickyMod = stickyMod xor HidReportBuilder.MOD_LEFT_CTRL
            }
            ModKey("Shift", shiftOn, Modifier.weight(1f), modH) { shiftOn = !shiftOn }
            ModKey("Alt", stickyMod and HidReportBuilder.MOD_LEFT_ALT != 0, Modifier.weight(1f), modH) {
                stickyMod = stickyMod xor HidReportBuilder.MOD_LEFT_ALT
            }
            ModKey("Win", stickyMod and HidReportBuilder.MOD_LEFT_GUI != 0, Modifier.weight(1f), modH) {
                stickyMod = stickyMod xor HidReportBuilder.MOD_LEFT_GUI
            }
        }

        // 按键区（整体随面板滚动，兼容横屏与小屏）
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            val rows = listOf(
                listOf("1","2","3","4","5","6","7","8","9","0"),
                listOf("q","w","e","r","t","y","u","i","o","p"),
                listOf("a","s","d","f","g","h","j","k","l",";"),
                listOf("z","x","c","v","b","n","m",",",".","/")
            )
            val codeOf = remember {
                mapOf(
                    "1" to HidReportBuilder.KEY_1,"2" to HidReportBuilder.KEY_2,"3" to HidReportBuilder.KEY_3,
                    "4" to HidReportBuilder.KEY_4,"5" to HidReportBuilder.KEY_5,"6" to HidReportBuilder.KEY_6,
                    "7" to HidReportBuilder.KEY_7,"8" to HidReportBuilder.KEY_8,"9" to HidReportBuilder.KEY_9,
                    "0" to HidReportBuilder.KEY_0,"q" to HidReportBuilder.KEY_Q,"w" to HidReportBuilder.KEY_W,
                    "e" to HidReportBuilder.KEY_E,"r" to HidReportBuilder.KEY_R,"t" to HidReportBuilder.KEY_T,
                    "y" to HidReportBuilder.KEY_Y,"u" to HidReportBuilder.KEY_U,"i" to HidReportBuilder.KEY_I,
                    "o" to HidReportBuilder.KEY_O,"p" to HidReportBuilder.KEY_P,"a" to HidReportBuilder.KEY_A,
                    "s" to HidReportBuilder.KEY_S,"d" to HidReportBuilder.KEY_D,"f" to HidReportBuilder.KEY_F,
                    "g" to HidReportBuilder.KEY_G,"h" to HidReportBuilder.KEY_H,"j" to HidReportBuilder.KEY_J,
                    "k" to HidReportBuilder.KEY_K,"l" to HidReportBuilder.KEY_L,"z" to HidReportBuilder.KEY_Z,
                    "x" to HidReportBuilder.KEY_X,"c" to HidReportBuilder.KEY_C,"v" to HidReportBuilder.KEY_V,
                    "b" to HidReportBuilder.KEY_B,"n" to HidReportBuilder.KEY_N,"m" to HidReportBuilder.KEY_M,
                    "," to HidReportBuilder.KEY_COMMA,"." to HidReportBuilder.KEY_DOT,"/" to HidReportBuilder.KEY_SLASH,
                    ";" to HidReportBuilder.KEY_SEMICOLON
                )
            }
            // WASD 与方向键一样按"按住"处理：连续移动、游戏/播放器长按操作才有效
            val holdKeys = remember { setOf("w", "a", "s", "d") }
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEach { ch ->
                        val label = if (shiftOn) ch.uppercase() else ch
                        val mod = stickyMod or if (shiftOn) HidReportBuilder.MOD_LEFT_SHIFT else 0
                        val code = codeOf[ch]
                        if (code != null && ch in holdKeys) {
                            HoldKeyCap(
                                label = label,
                                modifier = Modifier.weight(1f),
                                height = keyH,
                                onDown = { pressDown(mod, code) },
                                onUp = { HidRemoteManager.sendKeyUp() }
                            )
                        } else {
                            KeyCap(label, Modifier.weight(1f), keyH) {
                                code?.let { press(mod, it) }
                            }
                        }
                    }
                }
            }
            // 功能键两行
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                KeyCap("Esc", Modifier.weight(1.2f), keyH) { press(0, HidReportBuilder.KEY_ESC) }
                KeyCap("Tab", Modifier.weight(1f), keyH) { press(stickyMod, HidReportBuilder.KEY_TAB) }
                HoldKeyCap("Space", Modifier.weight(3.6f), keyH,
                    onDown = { pressDown(stickyMod, HidReportBuilder.KEY_SPACE) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                HoldKeyCap("⌫", Modifier.weight(1.2f), keyH,
                    onDown = { pressDown(stickyMod, HidReportBuilder.KEY_BACKSPACE) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                KeyCap("Enter", Modifier.weight(1.4f), keyH) { press(stickyMod, HidReportBuilder.KEY_ENTER) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                HoldKeyCap("←", Modifier.weight(1f), arrowH,
                    onDown = { pressDown(0, HidReportBuilder.KEY_LEFT_ARROW) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                HoldKeyCap("↑", Modifier.weight(1f), arrowH,
                    onDown = { pressDown(0, HidReportBuilder.KEY_UP_ARROW) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                HoldKeyCap("↓", Modifier.weight(1f), arrowH,
                    onDown = { pressDown(0, HidReportBuilder.KEY_DOWN_ARROW) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                HoldKeyCap("→", Modifier.weight(1f), arrowH,
                    onDown = { pressDown(0, HidReportBuilder.KEY_RIGHT_ARROW) },
                    onUp = { HidRemoteManager.sendKeyUp() })
                HoldKeyCap("Del", Modifier.weight(1.2f), arrowH,
                    onDown = { pressDown(0, HidReportBuilder.KEY_DELETE) },
                    onUp = { HidRemoteManager.sendKeyUp() })
            }
        }
    }
}

// ==================== 通用按键 ====================

/**
 * 按住类按键：按下发 keyDown 并保持，松手发 keyUp。
 * 由主机按系统键盘重复率自动重复，长按方向键触发播放器倍速、长按 WASD 连续移动都正常。
 */
@Composable
private fun HoldKeyCap(
    label: String,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 44.dp,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    val downCb by rememberUpdatedState(onDown)
    val upCb by rememberUpdatedState(onUp)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Accent.copy(alpha = 0.32f) else BgSurface2)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    downCb()
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            if (!ch.pressed) break
                        }
                    } finally {
                        // 抬手、面板关闭、手势被打断都保证释放，避免电脑端卡键
                        pressed = false
                        upCb()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = if (pressed) Accent else TextPrimary, fontSize = 15.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun KeyCap(
    label: String,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 46.dp,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = TextPrimary, fontSize = 15.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun ModKey(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 38.dp,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(if (active) Accent else BgSurface2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) Color(0xFF0B0E14) else TextSecondary,
            fontSize = 12.sp, fontWeight = FontWeight.Medium
        )
    }
}

// ==================== 快捷键悬浮窗 ====================

private data class ShortcutDef(
    val label: String,
    val combo: String,
    val modifier: Int,
    val key: Int,
    /** 语义动作：让「返回/桌面」在安卓模式下改发系统键，null 表示普通组合键 */
    val semantic: String? = null
)

@Composable
fun FloatingShortcutPanel(settings: SettingsStore, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val keyVibrate by settings.keyVibrate.collectAsState()

    fun press(mod: Int, code: Int) {
        vibrateFeedback(context, keyVibrate, 10)
        HidRemoteManager.sendKeyPress(mod, code)
    }

    // 横屏高度紧张：功能键更矮，组合键改为 6 列排列，减少行数与滚动
    val compactF = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val fKeyH = if (compactF) 34.dp else 44.dp
    val cols = if (compactF) 6 else 3
    val gridGap = if (compactF) 4.dp else 6.dp

    val shortcuts = remember {
        listOf(
            ShortcutDef("复制", "Ctrl+C", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_C),
            ShortcutDef("粘贴", "Ctrl+V", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_V),
            ShortcutDef("剪切", "Ctrl+X", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_X),
            ShortcutDef("撤销", "Ctrl+Z", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_Z),
            ShortcutDef("重做", "Ctrl+Y", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_Y),
            ShortcutDef("全选", "Ctrl+A", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_A),
            ShortcutDef("保存", "Ctrl+S", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_S),
            ShortcutDef("查找", "Ctrl+F", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_F),
            ShortcutDef("打印", "Ctrl+P", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_P),
            ShortcutDef("关闭标签", "Ctrl+W", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_W),
            ShortcutDef("刷新页面", "Ctrl+R", HidReportBuilder.MOD_LEFT_CTRL, HidReportBuilder.KEY_R),
            ShortcutDef("切换窗口", "Alt+Tab", HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_TAB),
            ShortcutDef("关闭窗口", "Alt+F4", HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_F4),
            ShortcutDef("后退", "Alt+←", HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_LEFT_ARROW, semantic = "back"),
            ShortcutDef("前进", "Alt+→", HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_RIGHT_ARROW),
            ShortcutDef("任务管理器", "Ctrl+Shift+Esc",
                HidReportBuilder.MOD_LEFT_CTRL or HidReportBuilder.MOD_LEFT_SHIFT, HidReportBuilder.KEY_ESC),
            ShortcutDef("显示桌面", "Win+D", HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_D, semantic = "home"),
            ShortcutDef("资源管理", "Win+E", HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_E),
            ShortcutDef("锁定电脑", "Win+L", HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_L),
            ShortcutDef("任务视图", "Win+Tab", HidReportBuilder.MOD_LEFT_GUI, HidReportBuilder.KEY_TAB),
            ShortcutDef("开始菜单", "Win", HidReportBuilder.MOD_LEFT_GUI, 0)
        )
    }

    PanelScaffold(title = "快捷键", onDismiss = onDismiss) {
        Text("功能键", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        val fKeys = listOf(
            HidReportBuilder.KEY_F1, HidReportBuilder.KEY_F2, HidReportBuilder.KEY_F3,
            HidReportBuilder.KEY_F4, HidReportBuilder.KEY_F5, HidReportBuilder.KEY_F6,
            HidReportBuilder.KEY_F7, HidReportBuilder.KEY_F8, HidReportBuilder.KEY_F9,
            HidReportBuilder.KEY_F10, HidReportBuilder.KEY_F11, HidReportBuilder.KEY_F12
        )
        fKeys.chunked(6).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEachIndexed { col, code ->
                    KeyCap("F${rowIndex * 6 + col + 1}", Modifier.weight(1f), fKeyH) {
                        press(0, code)
                    }
                }
            }
        }

        Spacer(Modifier.height(if (compactF) 2.dp else 4.dp))
        Text("常用快捷键", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        shortcuts.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gridGap)) {
                row.forEach { sc ->
                    ShortcutKey(sc.label, sc.combo, Modifier.weight(1f), compactF) {
                        when (sc.semantic) {
                            "back" -> { vibrateFeedback(context, keyVibrate, 10); HidRemoteManager.sendBack() }
                            "home" -> { vibrateFeedback(context, keyVibrate, 10); HidRemoteManager.sendHome() }
                            else -> if (sc.key == 0) {
                                vibrateFeedback(context, keyVibrate, 10)
                                HidRemoteManager.sendGuiKey()
                            } else {
                                press(sc.modifier, sc.key)
                            }
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutKey(
    label: String,
    combo: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier
            .height(if (compact) 42.dp else 52.dp)
            .clip(RoundedCornerShape(if (compact) 10.dp else 12.dp))
            .background(BgSurface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            label, color = TextPrimary,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1
        )
        Spacer(Modifier.height(if (compact) 1.dp else 2.dp))
        Text(
            combo, color = TextTertiary,
            fontSize = if (compact) 9.sp else 10.sp,
            maxLines = 1
        )
    }
}
