package com.justl.bluetoothremote.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.justl.bluetoothremote.ButtonAction
import com.justl.bluetoothremote.ControlPage
import com.justl.bluetoothremote.HidConstants
import com.justl.bluetoothremote.HidRemoteManager
import com.justl.bluetoothremote.HidReportBuilder
import com.justl.bluetoothremote.DEFAULT_STICK_KEYS
import com.justl.bluetoothremote.ItemKind
import com.justl.bluetoothremote.PageGrid
import com.justl.bluetoothremote.PageItem
import com.justl.bluetoothremote.PageLayout
import com.justl.bluetoothremote.PressMode
import com.justl.bluetoothremote.SettingsStore
import com.justl.bluetoothremote.ui.theme.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ==================== 横屏紧凑布局 ====================

/**
 * 横屏编辑态拖动状态。三大区域固定顺序、不可整块换位；
 * 编辑态只保留两类拖动：按键区内部按键互换、分隔条调整宽度。
 */
@Stable
internal class LandscapeDrag {
    /** 按键拖动：正在拖的按键 id 与位移。 */
    var keyId by mutableStateOf<String?>(null)
    var keyDx by mutableFloatStateOf(0f)
    var keyDy by mutableFloatStateOf(0f)
    var keyTargetId by mutableStateOf<String?>(null)

    /** 分隔条(栏间 / 触控板内)正在拖动。 */
    var dividerActive by mutableStateOf(false)
}

/**
 * 横屏三栏：左栏音量 + 方向键盘，中栏按键网格，右栏触控板。
 *
 * 横屏的自由坐标会被压扁导致按钮互相压叠，所以这里只读取页面"有哪些组件、哪些按键"，
 * 位置由横屏自己重排，编辑态下可长按拖动三大组件互换（同竖屏体验）。
 */
@Composable
internal fun LandscapeRemote(
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?
) {
    val editing = edit != null
    val keyItems = page.items.filter { it.kind == ItemKind.KEY }
    val keys = keyItems.mapNotNull { it.action }
    val dpadItem = page.items.firstOrNull { it.kind.isDpad }
    val stickItem = page.items.firstOrNull { it.kind.isStick }
    val hasDpad = dpadItem != null
    val hasJoystick = stickItem != null
    val hasTouchpad = page.items.any { it.kind == ItemKind.TOUCHPAD }
    val hasVolume = page.items.any { it.kind == ItemKind.VOLUME }
    val hasScroll = page.items.any { it.kind == ItemKind.SCROLL }

    val order by settings.landscapeOrder.collectAsState()
    val weights by settings.landscapeWeights.collectAsState()
    // 某些模板没有触控板/没有按键，空区域不占位，权重按比例保留给可见区域
    val zoneVisible = mapOf(
        SettingsStore.LandscapeZone.CTRL to (hasDpad || hasJoystick || hasVolume),
        SettingsStore.LandscapeZone.KEYS to keys.isNotEmpty(),
        SettingsStore.LandscapeZone.PAD to (hasTouchpad || hasScroll)
    )
    val visibleZones = order.filter { zoneVisible[it] == true }
    val visibleWeights = visibleZones.mapIndexed { i, z ->
        weights.getOrNull(order.indexOf(z)) ?: 1f
    }

    val drag = remember { LandscapeDrag() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp)
    ) {
        val dpadSize = minOf(
            (maxHeight - 92.dp).coerceIn(96.dp, 240.dp),
            (maxWidth * 0.24f).coerceIn(96.dp, 240.dp)
        )
        val totalWidthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)

        // 编辑态栏间不加 spacedBy，改由分隔条本体占满 8dp（与正常态间距一致）；
        // 若这里再给 8dp，分隔条作为额外子项会让编辑态间距变成 16dp。
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(if (editing) 0.dp else 8.dp)
        ) {
            visibleZones.forEachIndexed { vi, zone ->
                if (vi > 0 && editing) {
                    // 两栏之间的分隔条：左右拖动调整相邻两栏宽度比例
                    LandscapeDivider(
                        onDrag = { deltaPx ->
                            val idx = order.indexOf(zone) - 1
                            if (idx in 0..1) {
                                val total = (weights.getOrNull(idx) ?: 1f) + (weights.getOrNull(idx + 1) ?: 1f)
                                val step = (deltaPx / totalWidthPx * total).coerceIn(-total + 1f, total - 1f)
                                val lw = (weights.getOrNull(idx) ?: 1f) + step
                                val rw = (weights.getOrNull(idx + 1) ?: 1f) - step
                                settings.setLandscapeWeightsAt(idx, lw, rw)
                            }
                        },
                        onActiveChange = { drag.dividerActive = it }
                    )
                }
                val zoneWeight = visibleWeights.getOrNull(vi) ?: 1f
                // 各区域固定最小宽度，保证组件不会被相邻栏挤压变形：
                // 控制区(音量条+方向键盘) 160dp、按键区 160dp、触控区(触控板+滚动条) 200dp。
                // 这里刻意不随屏宽退让——退让正是方向键盘被压扁、触控板被压太小的根因。
                val minZoneWidth = when (zone) {
                    SettingsStore.LandscapeZone.CTRL -> 160.dp
                    SettingsStore.LandscapeZone.KEYS -> 160.dp
                    else -> 200.dp
                }
                Box(
                    Modifier
                        .weight(zoneWeight, fill = false)
                        .widthIn(min = minZoneWidth)
                        .fillMaxHeight()
                ) {
                    LandscapeZoneBox(
                        zone = zone,
                        page = page,
                        settings = settings,
                        nav = nav,
                        onTap = onTap,
                        airActive = airActive,
                        onAirActiveChange = onAirActiveChange,
                        edit = edit,
                        dpadSize = dpadSize,
                        keys = keys,
                        keyItems = keyItems,
                        hasDpad = hasDpad,
                        hasJoystick = hasJoystick,
                        dpadHat = dpadItem?.kind == ItemKind.DPAD_HAT,
                        stickKind = stickItem?.kind ?: ItemKind.JOYSTICK,
                        stickKeys = stickItem?.stickKeys ?: DEFAULT_STICK_KEYS,
                        hasVolume = hasVolume,
                        hasTouchpad = hasTouchpad,
                        hasScroll = hasScroll,
                        drag = drag
                    )
                }
            }
        }

        if (editing) {
            Text(
                "拖灰色分隔条调宽度 · 长按按键可换位",
                color = Accent, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/** 横屏栏间分隔条：编辑态拖动调整相邻两栏宽度；样式与触控板调节条一致（竖线 + 握把）。 */
@Composable
internal fun LandscapeDivider(
    onDrag: (Float) -> Unit,
    onActiveChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val coords = remember { CoordRef() }
    // 外层占 8dp，正好等于栏间距；竖线+握把画在这 8dp 中间，视觉间距与正常态一致。
    // 22dp 的透明触摸盒相对 8dp 居中（offset -7dp）向两侧扩展，保证好按又不多占间距。
    Box(
        Modifier.width(8.dp).fillMaxHeight().zIndex(1f),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(1.dp))
                .background(Accent.copy(alpha = 0.85f))
        )
        Box(
            Modifier
                .size(width = 7.dp, height = 34.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Accent)
        )
        Box(
            Modifier
                .width(22.dp)
                .fillMaxHeight()
                .offset { IntOffset(-(7.dp.toPx()).roundToInt(), 0) }
                .onGloballyPositioned { coords.value = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        // 与 zone 拖动争抢：分隔条优先，按下必须能抢到（requireUnconsumed=false）。
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val startX = coords.toRoot(down.position).x
                        var lastX = startX
                        onActiveChange(true)
                        editLiftHaptic(context)
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                if (ev.changes.all { !it.pressed }) break
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) break
                                val x = coords.toRoot(c.position).x
                                val dx = x - lastX
                                lastX = x
                                c.consume()
                                if (abs(dx) > 0.5f) onDrag(dx)
                            }
                        } finally {
                            // 有实际位移才给「放下」反馈，纯按下不误触振动。
                            if (abs(lastX - startX) > 2f) editDropHaptic(context)
                            onActiveChange(false)
                        }
                    }
                }
        )
    }
}

/** 单个横屏区域：三区顺序固定，不接受整块拖动换位。 */
@Composable
internal fun LandscapeZoneBox(
    zone: String,
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?,
    dpadSize: Dp,
    keys: List<ButtonAction>,
    keyItems: List<PageItem>,
    hasDpad: Boolean,
    hasJoystick: Boolean,
    dpadHat: Boolean,
    stickKind: ItemKind,
    stickKeys: List<Int>,
    hasVolume: Boolean,
    hasTouchpad: Boolean,
    hasScroll: Boolean,
    drag: LandscapeDrag
) {
    val editing = edit != null
    // 横屏三区不支持整块拖动换位，也不再挂长按提示——父级长按检测会和
    // 分隔条拖动、按键长按抢事件，导致拖动分隔条时误弹提示。
    Box(Modifier.fillMaxSize()) {
        when (zone) {
            SettingsStore.LandscapeZone.CTRL -> LandscapeCtrlZone(
                hasVolume, hasDpad, hasJoystick, dpadHat, stickKind, stickKeys, dpadSize, editing, onTap, edit
            )
            SettingsStore.LandscapeZone.KEYS -> LandscapeKeyGrid(
                keys = keys,
                interactive = !editing,
                nav = nav,
                onTap = onTap,
                keyItems = keyItems,
                edit = edit,
                drag = drag,
                modifier = Modifier.fillMaxSize()
            )
            else -> LandscapePadZone(
                page, settings, onTap, airActive, onAirActiveChange, editing,
                hasTouchpad, hasScroll, drag, edit
            )
        }
    }
}

/** 控制区：音量条 + 方向键盘 + 摇杆。 */
@Composable
internal fun LandscapeCtrlZone(
    hasVolume: Boolean, hasDpad: Boolean, hasJoystick: Boolean,
    dpadHat: Boolean, stickKind: ItemKind, stickKeys: List<Int>, dpadSize: Dp,
    editing: Boolean, onTap: () -> Unit, edit: EditSession? = null
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 方向键盘/摇杆按控制区实际可用宽高取较小值，始终画正圆，不被相邻栏挤压变形。
        // 可用高度要扣掉音量条（3:1，高 = 宽/3）、间距，并在方向键盘与摇杆之间再均分。
        val volH = if (hasVolume) maxWidth / 3 else 0.dp
        val controlCount = (if (hasDpad) 1 else 0) + (if (hasJoystick) 1 else 0)
        val gapH = if (hasVolume && controlCount > 0) 8.dp else 0.dp
        val innerGap = if (controlCount > 1) 8.dp else 0.dp
        val availH = maxHeight - volH - gapH - innerGap - 8.dp
        val perControlH = if (controlCount > 1) availH / 2 else availH
        val safeSize = minOf(dpadSize, maxWidth - 8.dp, perControlH).coerceAtLeast(72.dp)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (hasVolume) {
                // 横屏控制区：三个音量按钮横向排列（− 静音 +）；编辑态和竖屏一样描边。
                // 用 3:1 固定宽高比（宽 = 3 × 高），与竖屏 3×1 的标准长条一致；
                // 之前写死 56dp 高，控制区变宽后就成了扁长条，比例不对。
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f)
                        .editFrame(edit, 11.dp)
                ) {
                    VolumeBar(Modifier.fillMaxWidth(), onTap, !editing, vertical = false)
                }
            }
            if (hasVolume && controlCount > 0) Spacer(Modifier.height(8.dp))
            if (hasDpad) {
                Box(Modifier.editFrame(edit, safeSize / 2f)) {
                    if (dpadHat) {
                        HatDpadSection(
                            size = safeSize,
                            interactive = !editing,
                            onTap = onTap
                        )
                    } else {
                        DpadSection(
                            size = safeSize,
                            interactive = !editing,
                            onTap = onTap
                        )
                    }
                }
            }
            if (hasDpad && hasJoystick) Spacer(Modifier.height(8.dp))
            if (hasJoystick) {
                Box(Modifier.editFrame(edit, safeSize / 2f)) {
                    JoystickSection(
                        size = safeSize,
                        interactive = !editing,
                        onTap = onTap,
                        kind = stickKind,
                        stickKeys = stickKeys
                    )
                }
            }
        }
    }
}

/**
 * 触控板 / 滚动条之间的调节手柄：横竖屏共用同一套样式与手势逻辑。
 *
 * 必须用 MotionEvent.rawX（屏幕绝对坐标）算位移，不能用 change.position / coords.toRoot：
 * 竖屏调用方用 Modifier.offset{} 把分隔条叠在分界处，横屏则随 weight 改变位置，
 * 两者都会让「手柄自身」在拖动过程中移动，局部坐标与 root 坐标相互抵消，
 * 表现就是按下乱跳回原位、拖动不跟手。rawX 只跟手指在屏幕上的绝对位置有关。
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun PadSplitHandle(
    modifier: Modifier = Modifier,
    startRatio: () -> Float,
    widthPx: Float,
    minRatio: Float,
    maxRatio: Float,
    /** 触摸区宽度：竖屏叠放用 22dp，横屏作 Row 子项用 8dp（= 正常态栏间距）。 */
    touchWidth: Dp = 22.dp,
    onStart: () -> Unit = {},
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onFinish: () -> Unit = {}
) {
    val context = LocalContext.current
    val latestStart by rememberUpdatedState(startRatio)
    val latestPreview by rememberUpdatedState(onPreview)
    val latestCommit by rememberUpdatedState(onCommit)
    val latestFinish by rememberUpdatedState(onFinish)
    val latestOnStart by rememberUpdatedState(onStart)
    val rotation = LocalCanvasRotation.current
    val gesture = remember { SplitGesture() }
    Box(
        modifier
            .width(touchWidth)
            .fillMaxHeight()
            .zIndex(1f)
            .pointerInteropFilter { ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (widthPx <= 0f) return@pointerInteropFilter false
                        val lo = minRatio.coerceIn(0.05f, 0.92f)
                        val hi = maxRatio.coerceIn(lo, 0.95f)
                        gesture.lo = lo
                        gesture.hi = hi
                        gesture.base = latestStart().coerceIn(lo, hi)
                        gesture.startX = ev.rawX
                        gesture.startY = ev.rawY
                        gesture.moved = 0f
                        gesture.ratio = gesture.base
                        latestOnStart()
                        editLiftHaptic(context)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val (moved, _) = rotateDelta(
                            ev.rawX - gesture.startX, ev.rawY - gesture.startY, rotation
                        )
                        gesture.moved = moved
                        gesture.ratio = (gesture.base + gesture.moved / widthPx).coerceIn(gesture.lo, gesture.hi)
                        latestPreview(gesture.ratio)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (ev.actionMasked == MotionEvent.ACTION_UP && abs(gesture.moved) > 2f) {
                            latestCommit(gesture.ratio)
                            editDropHaptic(context)
                        }
                        latestFinish()
                        true
                    }
                    else -> true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(1.dp))
                .background(Accent.copy(alpha = 0.85f))
        )
        Box(
            Modifier
                .size(width = 7.dp, height = 34.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Accent)
        )
    }
}

internal class SplitGesture {
    var lo = 0f
    var hi = 1f
    var base = 0f
    var startX = 0f
    var startY = 0f
    var moved = 0f
    var ratio = 0f
}

/**
 * 触控板 + 可选滚动条 + 编辑态分隔条 —— 三处（竖屏网格 / 横屏 / 全屏画布）共用的唯一实现。
 *
 * 三个宿主只负责各自的「比例换算与持久化」，视觉与手势全部收敛到这里，避免复制导致行为漂移：
 *  - [padRatio]：当前布局里触控板占内容宽的比例（调用方已完成横竖屏换算 / 预览覆盖），
 *    范围已被夹在 [minRatio]..[maxRatio] 内；
 *  - [showScroll]=false 时整块都是触控板，不画滚动条、不画分隔条；
 *  - [editing]=true 且显示滚动条时叠 [PadSplitHandle]，拖动回调交给调用方换算并落库；
 *  - [gapDp] 触控板与滚动条之间的间隔，分隔条画在间隔正中；
 *  - [dividerTouchWidth] 分隔条触摸宽度：网格叠放用 22dp，横屏作 Row 子项用 8dp。
 */
@Composable
internal fun TouchpadGroup(
    modifier: Modifier = Modifier,
    settings: SettingsStore,
    padRatio: Float,
    showScroll: Boolean,
    editing: Boolean,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    minRatio: Float,
    maxRatio: Float,
    gapDp: Dp = 2.dp,
    dividerTouchWidth: Dp = 22.dp,
    /** 横屏在触控板/滚动条外框绘制编辑边框；竖屏与画布不传。 */
    padFrame: @Composable (Modifier) -> Modifier = { it },
    scrollFrame: @Composable (Modifier) -> Modifier = { it },
    onStart: () -> Unit = {},
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onFinish: () -> Unit = {}
) {
    val scrollSpeed by settings.scrollSpeed.collectAsState()
    val natural by settings.naturalScroll.collectAsState()
    val haptic by settings.scrollHaptic.collectAsState()
    val density = LocalDensity.current
    val gapPx = with(density) { gapDp.toPx() }
    val ratio = padRatio.coerceIn(minRatio, maxRatio)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                TouchpadPanel(
                    modifier = padFrame(
                        Modifier
                            .weight(if (showScroll) ratio else 1f)
                            .fillMaxHeight()
                    ),
                    settings = settings, onTap = onTap, airActive = airActive,
                    onAirActiveChange = onAirActiveChange, interactive = !editing
                )
                if (showScroll) {
                    Spacer(Modifier.width(gapDp))
                    ScrollStrip(
                        modifier = scrollFrame(Modifier.weight(1f - ratio).fillMaxHeight()),
                        scrollSpeed = scrollSpeed, naturalScroll = natural,
                        hapticEnabled = haptic, interactive = !editing
                    )
                }
            }
            // 分隔条叠在分界处：Row 按 weight 分配的是「扣掉间隔后的宽度」，
            // 线落在间隔正中才严格跟手。偏移含描边半宽。
            if (editing && showScroll) {
                val padWidthPx = (widthPx - gapPx).coerceAtLeast(1f) * ratio
                val dividerPx = padWidthPx + gapPx / 2f
                PadSplitHandle(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset {
                            val half = dividerTouchWidth.toPx() / 2f
                            IntOffset((dividerPx - half).roundToInt(), 0)
                        },
                    startRatio = { ratio },
                    widthPx = (widthPx - gapPx).coerceAtLeast(1f),
                    minRatio = minRatio, maxRatio = maxRatio,
                    touchWidth = dividerTouchWidth,
                    onStart = onStart, onPreview = onPreview,
                    onCommit = onCommit, onFinish = onFinish
                )
            }
        }
    }
}

/** 触控区：触控板 + 滚动条（比例可编辑调整），或无触控板时的独立滚动条。 */
@Composable
internal fun LandscapePadZone(
    page: ControlPage,
    settings: SettingsStore,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    editing: Boolean,
    hasTouchpad: Boolean,
    hasScroll: Boolean,
    drag: LandscapeDrag,
    edit: EditSession? = null
) {
    val scrollSpeed by settings.scrollSpeed.collectAsState()
    val naturalScroll by settings.naturalScroll.collectAsState()
    val scrollHaptic by settings.scrollHaptic.collectAsState()
    if (hasTouchpad) {
        val pad = page.items.first { it.kind == ItemKind.TOUCHPAD }
        TouchpadGroup(
            settings = settings,
            padRatio = pad.split,
            showScroll = pad.showScroll,
            editing = editing,
            onTap = onTap, airActive = airActive, onAirActiveChange = onAirActiveChange,
            minRatio = 0.6f, maxRatio = 0.92f,
            gapDp = 6.dp, dividerTouchWidth = 8.dp,
            padFrame = { it.editFrame(edit, 12.dp) },
            scrollFrame = { it.editFrame(edit, 12.dp) },
            onStart = { drag.dividerActive = true },
            onPreview = { settings.setItemSplit(pad.id, it) },
            onCommit = { settings.setItemSplit(pad.id, it) },
            onFinish = { drag.dividerActive = false }
        )
    } else if (hasScroll) {
        Box(Modifier.fillMaxSize().editFrame(edit, 12.dp)) {
            ScrollStrip(
                modifier = Modifier.fillMaxSize(),
                scrollSpeed = scrollSpeed, naturalScroll = naturalScroll,
                hapticEnabled = scrollHaptic, interactive = !editing
            )
        }
    }
}

/**
 * 横屏按键网格：4 列，行高均分。编辑态下按键可长按拖动换位并自动重排；
 * 「＋」作为一枚普通按键显示在列表末尾，点它进入添加。
 */
@Composable
internal fun LandscapeKeyGrid(
    keys: List<ButtonAction>,
    interactive: Boolean,
    nav: NavActions,
    onTap: () -> Unit,
    keyItems: List<PageItem> = emptyList(),
    edit: EditSession? = null,
    drag: LandscapeDrag,
    modifier: Modifier = Modifier
) {
    val cols = 4
    val editing = edit != null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 每个按键 tile 的根坐标范围与原点，拖动时用来换算手指根坐标、判定落点
    val tileBounds = remember { mutableStateMapOf<String, Rect>() }
    val tileOrigin = remember { mutableStateMapOf<String, Offset>() }
    // 拖动中的按键 id 与它当前在哪一格（松手时按此顺序写回）
    val orderState = remember(keyItems) { keyItems.map { it.id }.toMutableList() }

    /** 手指根坐标落在哪枚按键上（排除自己）。 */
    fun keyAt(rootX: Float, rootY: Float, selfId: String): String? =
        tileBounds.entries.firstOrNull { (id, r) ->
            id != selfId && rootX >= r.left && rootX <= r.right && rootY >= r.top && rootY <= r.bottom
        }?.key

    // 只显示已有按键；添加统一走顶部「＋」按钮，列表里不再放「＋」tile。
    val tiles: List<PageItem> = keyItems
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        tiles.chunked(cols).forEach { row ->
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { item ->
                    val action = item.action
                    val itemId = item.id
                    val dragging = editing && drag.keyId == itemId
                    val targeted = editing && drag.keyId != null &&
                        drag.keyId != itemId && drag.keyTargetId == itemId

                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { c ->
                                val p = c.localToRoot(Offset.Zero)
                                tileOrigin[itemId] = p
                                tileBounds[itemId] = Rect(
                                    p.x, p.y,
                                    p.x + c.size.width.toFloat(), p.y + c.size.height.toFloat()
                                )
                            }
                            .zIndex(if (dragging) 30f else 0f)
                            // 手势挂外层不动的 Box，局部坐标稳定；缩放/平移只作用到内层视觉层，
                            // 避免 graphicsLayer 反向映射局部坐标导致拖动发粘（同竖屏 canvasEdit）。
                            .then(
                                if (editing) {
                                    Modifier.pointerInput(itemId) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            val origin = tileOrigin[itemId] ?: Offset.Zero
                                            val downRoot = origin + down.position
                                            var moved = false
                                            val lifted = withTimeoutOrNull(LONG_PRESS_MS) {
                                                while (true) {
                                                    val ev = awaitPointerEvent()
                                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                                        ?: return@withTimeoutOrNull false
                                                    if (!ch.pressed) return@withTimeoutOrNull false
                                                    val root = origin + ch.position
                                                    if (kotlin.math.hypot(root.x - downRoot.x, root.y - downRoot.y) > 16.dp.toPx()) {
                                                        moved = true
                                                        return@withTimeoutOrNull true
                                                    }
                                                    ch.consume()
                                                }
                                                false
                                            }
                                            if (lifted == false && !moved) {
                                                // 横屏编辑态只保留「长按拖动换位」。
                                                // 轻点不再打开详情/更换功能——横屏按键是自动重排的，
                                                // 在这里改功能会连带改掉竖屏布局里的同一个按键。
                                                return@awaitEachGesture
                                            }
                                            editLiftHaptic(context)
                                            drag.keyId = itemId
                                            drag.keyTargetId = null
                                            var dx = 0f
                                            var dy = 0f
                                            try {
                                                while (true) {
                                                    val ev = awaitPointerEvent()
                                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!ch.pressed) break
                                                    val root = origin + ch.position
                                                    dx = root.x - downRoot.x
                                                    dy = root.y - downRoot.y
                                                    drag.keyDx = dx
                                                    drag.keyDy = dy
                                                    drag.keyTargetId = keyAt(root.x, root.y, itemId)
                                                    ch.consume()
                                                }
                                            } finally {
                                                val target = drag.keyTargetId
                                                scope.launch {
                                                    if (target != null) {
                                                        // 交换顺序 → 网格自动重排；先动画滑回，再写回数据
                                                        Animatable(0f).animateTo(
                                                            1f,
                                                            spring(stiffness = 520f, dampingRatio = 0.86f)
                                                        ) { }
                                                        val from = orderState.indexOf(itemId)
                                                        val to = orderState.indexOf(target)
                                                        if (from in orderState.indices && to in orderState.indices) {
                                                            orderState[from] = target
                                                            orderState[to] = itemId
                                                            edit?.onReorderKeys(orderState.toList())
                                                            editSwapHaptic(context)
                                                        }
                                                    } else {
                                                        editDropHaptic(context)
                                                    }
                                                    drag.keyDx = 0f
                                                    drag.keyDy = 0f
                                                    drag.keyId = null
                                                    drag.keyTargetId = null
                                                }
                                            }
                                        }
                                    }
                                } else Modifier
                            )
                    ) {
                        // 内层视觉层：位移/缩放只作用在这里，pointerInput 用的外层局部坐标不受影响
                        Box(
                            Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    translationX = if (dragging) drag.keyDx else 0f
                                    translationY = if (dragging) drag.keyDy else 0f
                                    val s = if (dragging) 1.09f else 1f
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            if (action != null) {
                                KeyTile(
                                    action = action,
                                    width = 44.dp,
                                    interactive = interactive && !editing,
                                    nav = nav,
                                    onTap = onTap
                                )
                            }
                            if (editing) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            1.dp,
                                            if (targeted) OnlineGreen else Accent.copy(alpha = 0.5f),
                                            RoundedCornerShape(10.dp)
                                        )
                                )
                            }
                            if (dragging) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BgSurface.copy(alpha = 0.55f))
                                        .border(
                                            2.dp,
                                            if (drag.keyTargetId != null) OnlineGreen else DangerRed,
                                            RoundedCornerShape(10.dp)
                                        )
                                )
                            }
                        }
                    }
                }
                val missing = cols - row.size
                if (missing > 0) Spacer(Modifier.weight(missing.toFloat()))
            }
        }
    }
}

