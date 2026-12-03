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
import com.example.bluetoothremote.ButtonAction
import com.example.bluetoothremote.ControlPage
import com.example.bluetoothremote.HidConstants
import com.example.bluetoothremote.HidRemoteManager
import com.example.bluetoothremote.HidReportBuilder
import com.example.bluetoothremote.ItemKind
import com.example.bluetoothremote.PageGrid
import com.example.bluetoothremote.PageItem
import com.example.bluetoothremote.PageLayout
import com.example.bluetoothremote.PressMode
import com.example.bluetoothremote.SettingsStore
import com.example.bluetoothremote.ui.theme.*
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
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 编辑态长按拿起阈值：与竖屏保持一致。 */
private const val LONG_PRESS_MS = 320L

/**
 * 遥控器主页。
 *
 * 竖屏使用**自由画布**：每个元素（按键、方向盘、触控板、滚动条、音量条）都能拖到任意位置；
 * 横屏改用紧凑三栏布局——把纵向空间让给触控板，避免自由坐标在宽屏上互相压叠。
 */
@Composable
fun RemoteScreen(
    modifier: Modifier = Modifier,
    settings: SettingsStore,
    onKeyboard: () -> Unit,
    onShortcuts: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession? = null
) {
    val context = LocalContext.current
    val vibrate by settings.vibrateOnTap.collectAsState()
    val page by settings.activePage.collectAsState()
    // 滚动速度同步到管理器：独立上/下滚按钮、音量映射滚动、滚动条三角共用同一换算入口。
    val globalScrollSpeed by settings.scrollSpeed.collectAsState()
    LaunchedEffect(globalScrollSpeed) { HidRemoteManager.scrollSpeed = globalScrollSpeed }

    fun tap() = vibrateFeedback(context, vibrate, 14)

    val nav = NavActions(
        onShortcuts = onShortcuts,
        onKeyboard = onKeyboard
    )

    BoxWithConstraints(
        modifier
            .background(BgBase)
            .fillMaxSize()
    ) {
        val landscape = maxWidth > maxHeight * 1.12f
        if (landscape) {
            LandscapeRemote(
                page = page,
                settings = settings,
                nav = nav,
                onTap = ::tap,
                airActive = airActive,
                onAirActiveChange = onAirActiveChange,
                edit = edit
            )
        } else {
            PortraitCanvas(
                page = page,
                settings = settings,
                nav = nav,
                onTap = ::tap,
                airActive = airActive,
                onAirActiveChange = onAirActiveChange,
                edit = edit
            )
        }
    }
}

/** 竖屏自由画布：所有元素按页面里保存的归一化坐标摆放。 */
@Composable
private fun PortraitCanvas(
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?
) {
    // 「＋ 添加」已经挪到顶栏，和切换 / 编辑 / 设备 / 设置排在同一行，画布占满全部高度
    BoxWithConstraints(Modifier.fillMaxSize()) {            // 正方形格子：边长取宽、高两个方向的较小值，5×9 网格整体居中。
            // 这样背景方格与按键都是真正的正方形，不会被屏幕比例拉成长条。
            val cellPx = minOf(
                constraints.maxWidth / PageGrid.COLS.toFloat(),
                constraints.maxHeight / PageGrid.ROWS.toFloat()
            )
            val gridW = cellPx * PageGrid.COLS
            val gridH = cellPx * PageGrid.ROWS
            val originX = (constraints.maxWidth - gridW) / 2f
            val originY = (constraints.maxHeight - gridH) / 2f

            val canvasW = gridW
            val canvasH = gridH
            val canvasWDp = with(LocalDensity.current) { gridW.toDp() }
            val canvasHDp = with(LocalDensity.current) { gridH.toDp() }

            if (edit != null) {
                EditBackdrop(originX, originY, cellPx, Modifier.matchParentSize())
            }

            // 空白页给一句引导，避免新建后面对整屏网格不知道下一步
            if (page.items.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "空白页面",
                        color = TextTertiary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (edit != null) "点顶栏「＋」添加按键或组件"
                        else "点右上角铅笔进入编辑，再点「＋」添加",
                        color = TextTertiary.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            page.items.forEach { item ->
                key(item.id) {
                    ItemHost(
                        item = item,
                        siblings = page.items,
                        canvasW = canvasW,
                        canvasH = canvasH,
                        canvasWDp = canvasWDp,
                        canvasHDp = canvasHDp,
                        originX = originX,
                        originY = originY,
                        settings = settings,
                        nav = nav,
                        onTap = onTap,
                        airActive = airActive,
                        onAirActiveChange = onAirActiveChange,
                        edit = edit
                    )
                }
            }

            // 落点提示：可互换时提示换位，被占用时提示放不下，避免用户误以为是拖不动
            if (edit != null) {
                DropHint(
                    page = page,
                    edit = edit,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .zIndex(220f)
                )
            }

        }
}

/**
 * 拖动落点的提示：能互换时提示"松手换位"，被占用时提示放不下。
 *
 * 单独成一个 composable：拖动偏移在这里读取，只有它自己每帧重组，
 * 不会连带整张画布一起重组。
 */
@Composable
private fun DropHint(
    page: ControlPage,
    edit: EditSession,
    canvasW: Float,
    canvasH: Float,
    modifier: Modifier = Modifier
) {
    val drag = edit.drag
    val id = drag.itemId ?: return
    if (canvasW <= 0f || canvasH <= 0f) return
    val target = page.items.firstOrNull { it.id == id } ?: return
    val left = snapToCellX(target.cx - target.w / 2f + drag.dx / canvasW)
        .coerceIn(0f, 1f - target.w)
    val top = snapToCellY(target.cy - target.h / 2f + drag.dy / canvasH)
        .coerceIn(0f, 1f - target.h)
    val cx = left + target.w / 2f
    val cy = top + target.h / 2f
    when (PageLayout.dropState(page.items, target.id, cx, cy, target.w, target.h)) {
        PageLayout.DropState.BLOCKED -> DragHintBubble(modifier, "该位置已被占用", DangerRed)
        PageLayout.DropState.SWAP -> {
            val ids = PageLayout.swapRegionIds(page.items, target.id, cx, cy).orEmpty()
            val name = page.items.firstOrNull { it.id in ids }?.action?.label
            val text = when {
                ids.size > 1 -> "松手互换整片区域"
                name.isNullOrBlank() -> "松手互换位置"
                else -> "松手与「$name」互换位置"
            }
            DragHintBubble(modifier, text, OnlineGreen)
        }
        PageLayout.DropState.FREE -> Unit
    }
}

// ==================== 横屏紧凑布局 ====================

/**
 * 横屏拖动状态。三大组件与竖屏元素用同一套「长按拿起 → 跟手 → 落位」体验：
 * 拿起的组件用 graphicsLayer 平移跟手，落点组件亮绿边、无效落点亮红边，
 * 松手后两个组件以弹簧动画滑到对方槽位，再交换顺序写回数据。
 */
@Stable
private class LandscapeDrag {
    /** 每个槽位的水平视觉偏移（px），拖动/交换动画时逐帧更新。 */
    val offsets = mutableStateListOf(0f, 0f, 0f)
    /** 正在拖动的源槽位序号，-1 表示未在拖。 */
    var activeIndex by mutableIntStateOf(-1)
    /** 落点槽位序号，-1=悬空(无效)、-2=拖到自己。 */
    var targetIndex by mutableIntStateOf(-1)
    var dy by mutableFloatStateOf(0f)

    /** 按键拖动：正在拖的按键 id 与位移。 */
    var keyId by mutableStateOf<String?>(null)
    var keyDx by mutableFloatStateOf(0f)
    var keyDy by mutableFloatStateOf(0f)
    var keyTargetId by mutableStateOf<String?>(null)

    /** 分隔条(栏间 / 触控板内)正在拖动：期间整块 zone 拖动必须让位，避免两个手势并发。 */
    var dividerActive by mutableStateOf(false)

    val active: Boolean get() = activeIndex >= 0 || keyId != null
}

/**
 * 横屏三栏：左栏音量 + 方向盘，中栏按键网格，右栏触控板。
 *
 * 横屏的自由坐标会被压扁导致按钮互相压叠，所以这里只读取页面"有哪些组件、哪些按键"，
 * 位置由横屏自己重排，编辑态下可长按拖动三大组件互换（同竖屏体验）。
 */
@Composable
private fun LandscapeRemote(
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?
) {
    val editing = edit != null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyItems = page.items.filter { it.kind == ItemKind.KEY }
    val keys = keyItems.mapNotNull { it.action }
    val hasDpad = page.items.any { it.kind == ItemKind.DPAD }
    val hasTouchpad = page.items.any { it.kind == ItemKind.TOUCHPAD }
    val hasVolume = page.items.any { it.kind == ItemKind.VOLUME }
    val hasScroll = page.items.any { it.kind == ItemKind.SCROLL }

    val order by settings.landscapeOrder.collectAsState()
    val weights by settings.landscapeWeights.collectAsState()
    // 某些模板没有触控板/没有按键，空区域不占位，权重按比例保留给可见区域
    val zoneVisible = mapOf(
        SettingsStore.LandscapeZone.CTRL to (hasDpad || hasVolume),
        SettingsStore.LandscapeZone.KEYS to keys.isNotEmpty(),
        SettingsStore.LandscapeZone.PAD to (hasTouchpad || hasScroll)
    )
    val visibleZones = order.filter { zoneVisible[it] == true }
    val visibleWeights = visibleZones.mapIndexed { i, z ->
        weights.getOrNull(order.indexOf(z)) ?: 1f
    }

    val drag = remember { LandscapeDrag() }
    val zoneLabels = mapOf(
        SettingsStore.LandscapeZone.CTRL to "控制区",
        SettingsStore.LandscapeZone.KEYS to "按键区",
        SettingsStore.LandscapeZone.PAD to "触控区"
    )
    // 槽位布局（px，相对 Row），onGloballyPositioned 更新、手势里读取，不参与重组
    val slotLeft = remember { FloatArray(3) }
    val slotWidth = remember { FloatArray(3) }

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

        /** 手指在 Row 坐标系的 x 落在哪个槽位；槽位外返回 -1。 */
        fun slotAt(rowX: Float): Int {
            for (i in 0 until visibleZones.size) {
                if (rowX >= slotLeft[i] && rowX <= slotLeft[i] + slotWidth[i]) return i
            }
            return -1
        }

        /**
         * 三大组件共用的拖动 Modifier：长按/快速移动拿起，跟手，松手带动画互换。
         *
         * 必须挂在"不随拖动移动"的外层槽位 Box 上：视觉位移放到内层 Box 用 offset 实现，
         * 这样 pointerInput 的局部坐标始终稳定，不会像旧版那样被 graphicsLayer 的
         * scale/translation 反向映射干扰，导致跟手发粘。
         *
         * [headerOnly] = true 时只认顶部标题栏区域的按下（按键区用，避免与区内按键拖动冲突）。
         */
        val headerH = with(LocalDensity.current) { 26.dp.toPx() }
        fun zoneDragModifier(vi: Int, headerOnly: Boolean = false): Modifier {
            if (!editing) return Modifier
            return Modifier.pointerInput(vi, headerOnly) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 按键区：只有按在标题栏上才拿起整块，区内按键交给它们自己的拖动
                    if (headerOnly && down.position.y > headerH) return@awaitEachGesture
                    // 分隔条(栏间/触控板)先消费了这次按下 -> 整块拖动直接让位，避免两个手势并发
                    if (drag.dividerActive) return@awaitEachGesture
                    down.consume()
                    val downX = down.position.x
                    val downY = down.position.y
                    var movedX = 0f
                    var movedY = 0f
                    // 长按 320ms 或移动超过 18dp 任一成立即拿起
                    val lifted = withTimeoutOrNull(LONG_PRESS_MS) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                            if (!ch.pressed) return@withTimeoutOrNull false
                            // 等待期间分隔条被抢先按下也要放弃
                            if (drag.dividerActive) return@withTimeoutOrNull false
                            movedX = ch.position.x - downX
                            movedY = ch.position.y - downY
                            if (kotlin.math.hypot(movedX, movedY) > 18.dp.toPx()) {
                                ch.consume()
                                return@withTimeoutOrNull true
                            }
                            ch.consume()
                        }
                        false
                    }
                    if (lifted == false) return@awaitEachGesture

                    editLiftHaptic(context)
                    drag.activeIndex = vi
                    drag.targetIndex = vi
                    drag.offsets[vi] = 0f
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            movedX = ch.position.x - downX
                            movedY = ch.position.y - downY
                            drag.dy = movedY * 0.12f
                            drag.offsets[vi] = movedX
                            val hit = slotAt(slotLeft[vi] + ch.position.x)
                            drag.targetIndex = if (hit < 0) -1 else hit
                            ch.consume()
                        }
                    } finally {
                        val src = vi
                        val tgt = drag.targetIndex
                        val startX = drag.offsets[src]
                        scope.launch {
                            if (tgt in visibleZones.indices && tgt != src) {
                                // 两个槽位对向滑行：源滑到目标、目标滑到源
                                val delta = slotLeft[tgt] - slotLeft[src]
                                val spec = spring<Float>(stiffness = 420f, dampingRatio = 0.82f, visibilityThreshold = 0.5f)
                                val a1 = Animatable(startX)
                                val a2 = Animatable(0f)
                                a1.animateTo(delta, spec) { drag.offsets[src] = value }
                                a2.animateTo(-delta, spec) { drag.offsets[tgt] = value }
                                val swapped = order.toMutableList().apply {
                                    val a = this[src]
                                    this[src] = this[tgt]
                                    this[tgt] = a
                                }
                                settings.setLandscapeOrder(swapped)
                                editSwapHaptic(context)
                            } else {
                                Animatable(startX).animateTo(
                                    0f,
                                    spring(stiffness = 460f, dampingRatio = 0.86f, visibilityThreshold = 0.5f)
                                ) { drag.offsets[src] = value }
                                if (tgt == -1) editBlockedHaptic(context) else editDropHaptic(context)
                            }
                            drag.offsets[src] = 0f
                            if (tgt in visibleZones.indices && tgt != src) drag.offsets[tgt] = 0f
                            drag.dy = 0f
                            drag.activeIndex = -1
                            drag.targetIndex = -1
                        }
                    }
                }
            }
        }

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
                val isDragging = drag.activeIndex == vi
                val isTarget = editing && drag.activeIndex >= 0 && drag.activeIndex != vi && drag.targetIndex == vi
                // 各区域固定最小宽度，保证组件不会被相邻栏挤压变形：
                // 控制区(音量条+方向盘) 160dp、按键区 160dp、触控区(触控板+滚动条) 200dp。
                // 这里刻意不随屏宽退让——退让正是方向盘被压扁、触控板被压太小的根因。
                val minZoneWidth = when (zone) {
                    SettingsStore.LandscapeZone.CTRL -> 160.dp
                    SettingsStore.LandscapeZone.KEYS -> 160.dp
                    else -> 200.dp
                }
                // 外层槽位：位置固定，只负责捕获手势与记录落点区域，局部坐标始终稳定
                Box(
                    Modifier
                        .weight(zoneWeight, fill = false)
                        .widthIn(min = minZoneWidth)
                        .fillMaxHeight()
                        .onGloballyPositioned { c ->
                            slotLeft[vi] = c.positionInParent().x
                            slotWidth[vi] = c.size.width.toFloat()
                        }
                        // 按键区只有标题栏能拿起整块，避免与区内按键拖动冲突
                        .then(zoneDragModifier(vi, headerOnly = zone == SettingsStore.LandscapeZone.KEYS))
                ) {
                    // 内层视觉层：跟手位移只放在这里（offset 不改变父级局部坐标），
                    // 拖动时不再放大，仅用加粗边框提示落点。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .offset {
                                IntOffset(
                                    (drag.offsets.getOrNull(vi) ?: 0f).roundToInt(),
                                    (if (isDragging) drag.dy else 0f).roundToInt()
                                )
                            }
                            .zIndex(if (isDragging) 20f else 0f)
                    ) {
                        LandscapeZoneBox(
                            zone = zone,
                            zoneIndex = order.indexOf(zone),
                            order = order,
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
                            hasVolume = hasVolume,
                            hasTouchpad = hasTouchpad,
                            hasScroll = hasScroll,
                            drag = drag
                        )
                        // 红绿落点提示：目标绿、拖起后悬空红（加粗边框，不再放大）
                        if (editing && isDragging) {
                            val ok = drag.targetIndex in visibleZones.indices && drag.targetIndex != vi
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .border(3.dp, if (ok) OnlineGreen else DangerRed, RoundedCornerShape(14.dp))
                            )
                        }
                        if (isTarget) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .border(3.dp, OnlineGreen, RoundedCornerShape(14.dp))
                            )
                        }
                    }
                }
            }
        }

        if (editing) {
            val src = drag.activeIndex
            val tgt = drag.targetIndex
            if (src in visibleZones.indices) {
                val ok = tgt in visibleZones.indices && tgt != src
                val text = if (ok) {
                    "松手与「${zoneLabels[visibleZones[tgt]]}」互换位置"
                } else "该位置放不下 · 松手回到原位"
                DragHintBubble(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).zIndex(230f),
                    text,
                    if (ok) OnlineGreen else DangerRed
                )
            } else {
                Text(
                    "长按组件拖动换位 · 拖灰色分隔条调宽度",
                    color = Accent, fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

/** 横屏栏间分隔条：编辑态拖动调整相邻两栏宽度；样式与触控板调节条一致（竖线 + 握把）。 */
@Composable
private fun LandscapeDivider(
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

/** 单个横屏区域：编辑态整个组件可长按拖动（拖动在外层 Box 上处理）。 */
@Composable
private fun LandscapeZoneBox(
    zone: String,
    zoneIndex: Int,
    order: List<String>,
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
    hasVolume: Boolean,
    hasTouchpad: Boolean,
    hasScroll: Boolean,
    drag: LandscapeDrag
) {
    val editing = edit != null
    val zoneLabel = when (zone) {
        SettingsStore.LandscapeZone.CTRL -> "控制区"
        SettingsStore.LandscapeZone.KEYS -> "按键区"
        else -> "触控区"
    }
    Column(Modifier.fillMaxSize()) {
        // 只有按键区保留标题栏：区内按键也要单独拖动换位，整块换位改由标题栏承担；
        // 控制区 / 触控区没有内部拖动冲突，整块本身就是抓手，不再显示标题。
        if (editing && zone == SettingsStore.LandscapeZone.KEYS) {
            LandscapeZoneHeader(label = zoneLabel)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (zone) {
                SettingsStore.LandscapeZone.CTRL -> LandscapeCtrlZone(
                    hasVolume, hasDpad, dpadSize, editing, onTap, edit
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
}

/** 区域标题栏：仅作可拖动标识（真正的拖动手势在外层整块组件上）。 */
@Composable
private fun LandscapeZoneHeader(label: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⋮⋮ $label", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Text("长按拖动换位", color = TextTertiary, fontSize = 9.sp)
        }
    }
}

/** 控制区：音量条 + 方向盘。 */
@Composable
private fun LandscapeCtrlZone(
    hasVolume: Boolean, hasDpad: Boolean, dpadSize: Dp,
    editing: Boolean, onTap: () -> Unit, edit: EditSession? = null
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 方向盘按控制区实际可用宽高取较小值，始终画正圆，不会被相邻栏挤压变形。
        val safeDpad = minOf(dpadSize, maxWidth - 8.dp, maxHeight - 8.dp)
            .coerceAtLeast(72.dp)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (hasVolume) {
                // 横屏控制区：三个音量按钮横向紧凑排列（− 静音 +）；编辑态和竖屏一样描边
                Box(Modifier.fillMaxWidth().editFrame(edit, 11.dp)) {
                    VolumeBar(Modifier.fillMaxWidth(), onTap, !editing, vertical = false)
                }
            }
            if (hasVolume && hasDpad) Spacer(Modifier.height(8.dp))
            if (hasDpad) {
                Box(Modifier.editFrame(edit, safeDpad / 2f)) {
                    DpadSection(size = safeDpad, interactive = !editing, onTap = onTap)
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
private fun PadSplitHandle(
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
                        gesture.moved = 0f
                        gesture.ratio = gesture.base
                        latestOnStart()
                        editLiftHaptic(context)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        gesture.moved = ev.rawX - gesture.startX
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

private class SplitGesture {
    var lo = 0f
    var hi = 1f
    var base = 0f
    var startX = 0f
    var moved = 0f
    var ratio = 0f
}

/** 触控区：触控板 + 滚动条（比例可编辑调整），或无触控板时的独立滚动条。 */
@Composable
private fun LandscapePadZone(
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
        // 触控板至少占 60%，避免被压得太小（对应 PadSplitHandle 的 minRatio）。
        val padShare = pad.split.coerceIn(0.6f, 0.92f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val zoneWidthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(padShare).fillMaxHeight().editFrame(edit, 12.dp)) {
                    TouchpadPanel(
                        modifier = Modifier.fillMaxSize(),
                        settings = settings, onTap = onTap, airActive = airActive,
                        onAirActiveChange = onAirActiveChange, interactive = !editing
                    )
                }
                if (editing) {
                    PadSplitHandle(
                        startRatio = { pad.split },
                        widthPx = zoneWidthPx,
                        minRatio = 0.6f, maxRatio = 0.92f,
                        touchWidth = 8.dp,
                        onStart = { drag.dividerActive = true },
                        onPreview = { settings.setItemSplit(pad.id, it) },
                        onCommit = { settings.setItemSplit(pad.id, it) },
                        onFinish = { drag.dividerActive = false }
                    )
                } else {
                    Spacer(Modifier.width(6.dp))
                }
                Box(Modifier.weight(1f - padShare).fillMaxHeight().editFrame(edit, 12.dp)) {
                    ScrollStrip(
                        modifier = Modifier.fillMaxSize(),
                        scrollSpeed = scrollSpeed, naturalScroll = naturalScroll,
                        hapticEnabled = scrollHaptic, interactive = !editing
                    )
                }
            }
        }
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
private fun LandscapeKeyGrid(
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

    // 显示序列：按键 + 末尾一枚「＋」；用 nullable 表示添加位，统一参与自动排列
    val tiles: List<PageItem?> = if (editing) keyItems + null else keyItems
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        tiles.chunked(cols).forEach { row ->
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { item ->
                    if (item == null) {
                        // 「＋」作为列表中一枚普通按钮
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Accent.copy(alpha = 0.14f))
                                .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .clickable { edit?.onAdd() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, "添加按键", tint = Accent, modifier = Modifier.size(22.dp))
                        }
                        return@forEach
                    }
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
                                                // 轻点按键 → 详情
                                                edit?.onDetail(item)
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

/**
 * 画布上的一个元素：绝对定位 + 编辑态拖动。
 *
 * 拖动用 graphicsLayer 平移，不触发重新测量；松手后由手势层把位移折算成新坐标写回数据层，
 * 位置变更才会引起一次真正的布局更新。
 */
@Composable
private fun ItemHost(
    item: PageItem,
    siblings: List<PageItem>,
    canvasW: Float,
    canvasH: Float,
    canvasWDp: Dp,
    canvasHDp: Dp,
    originX: Float,
    originY: Float,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?
) {
    val density = LocalDensity.current
    val drag = edit?.drag
    // 缩放时读取实时尺寸（松手才写回数据层），拖动时读取像素偏移
    val resizing = drag?.resizeId == item.id
    val itemW = if (resizing) drag!!.rw else item.w
    val itemH = if (resizing) drag!!.rh else item.h
    val itemCx = if (resizing) drag!!.rcx else item.cx
    val itemCy = if (resizing) drag!!.rcy else item.cy

    // 所有元素都按网格换算尺寸：宽 1 格 = 1/5 屏宽，高 1 格 = 1/9 屏高。
    // 每个元素在自己的格子里收进一点，给相邻按键留出缝隙，避免贴成一整块。
    val cellWDp = canvasWDp * itemW
    val cellHDp = canvasHDp * itemH.coerceAtLeast(0.03f)
    val gapDp = if (item.kind == ItemKind.KEY) 6.dp else 4.dp
    val wDp = (cellWDp - gapDp).coerceAtLeast(4.dp)
    val hDp = (cellHDp - gapDp).coerceAtLeast(4.dp)
    val cellWPx = with(density) { cellWDp.toPx() }
    val cellHPx = with(density) { cellHDp.toPx() }
    val gapPx = with(density) { gapDp.toPx() }
    val wPx = with(density) { wDp.toPx() }
    val leftPx = originX + itemCx * canvasW - cellWPx / 2f + gapPx / 2f
    val topPx = originY + itemCy * canvasH - cellHPx / 2f + gapPx / 2f

    val dragging = drag?.itemId == item.id
    val dx = if (dragging) drag!!.dx else 0f
    val dy = if (dragging) drag!!.dy else 0f
    // 吸附后的落点状态：空位 / 可与压住的元素互换 / 放不下，描边颜色跟着变
    val dropState = if (dragging && canvasW > 0f && canvasH > 0f) {        val targetLeft = snapToCellX(item.cx - item.w / 2f + dx / canvasW)
            .coerceIn(0f, 1f - item.w)
        val targetTop = snapToCellY(item.cy - item.h / 2f + dy / canvasH)
            .coerceIn(0f, 1f - item.h)
        PageLayout.dropState(
            siblings, item.id,
            targetLeft + item.w / 2f, targetTop + item.h / 2f, item.w, item.h
        )
    } else PageLayout.DropState.FREE

    // 别的元素正在拖、落点又能和我互换：自己亮一圈绿边，提前告诉用户"松手就换位"
    val swapTargeted = if (drag?.itemId != null && drag.itemId != item.id &&
        drag.resizeId == null && drag.splitId == null && canvasW > 0f && canvasH > 0f
    ) {
        val dragged = siblings.firstOrNull { it.id == drag.itemId }
        if (dragged != null) {
            val l = snapToCellX(dragged.cx - dragged.w / 2f + drag.dx / canvasW)
                .coerceIn(0f, 1f - dragged.w)
            val t = snapToCellY(dragged.cy - dragged.h / 2f + drag.dy / canvasH)
                .coerceIn(0f, 1f - dragged.h)
            val mx = l + dragged.w / 2f
            val my = t + dragged.h / 2f
            PageLayout.dropState(siblings, dragged.id, mx, my, dragged.w, dragged.h) ==
                PageLayout.DropState.SWAP &&
                PageLayout.swapRegionIds(siblings, dragged.id, mx, my)?.contains(item.id) == true
        } else false
    } else false
    val corner = if (item.kind == ItemKind.KEY) 13.dp else 16.dp
    val editing = edit != null

    // 拿起的放大幅度按"固定的视觉增量"换算：小按钮仍接近 1.07，触控板这类大组件
    // 用更小的比例，抬手反馈和小按钮一致，又不会因为体积大放大后溢出屏幕。
    val liftInset = 6.dp
    val liftScaleX = if (dragging) (1f + liftInset / wDp).coerceAtMost(1.07f) else 1f
    val liftScaleY = if (dragging) (1f + liftInset / hDp).coerceAtMost(1.07f) else 1f

    Box(
        Modifier
            .offset { IntOffset((leftPx + dx).roundToInt(), (topPx + dy).roundToInt()) }
            .size(wDp, hDp)
            .zIndex(if (dragging || resizing) 100f else 0f)
            .graphicsLayer {
                scaleX = liftScaleX
                scaleY = liftScaleY
                alpha = if (dragging) 0.97f else 1f
            }
            .canvasEdit(item, edit, canvasW, canvasH),
        contentAlignment = Alignment.Center
    ) {
        when (item.kind) {
            ItemKind.KEY -> item.action?.let { action ->
                KeyTile(
                    action = action,
                    width = wDp,
                    height = hDp,
                    interactive = !editing,
                    nav = nav,
                    onTap = onTap
                )
            }

            // 方向盘按较窄的一边绘制，始终居中，不会被网格格子拉成椭圆
            ItemKind.DPAD -> DpadSection(
                size = minOf(wDp, hDp),
                interactive = !editing,
                onTap = onTap
            )

            ItemKind.TOUCHPAD -> {
                // 触控板 + 滚动条合并成一个组件：左侧触控板，右侧滚动条，
                // 中间的分隔线只在编辑态出现，可以拖动改变两者占比。
                val minPad = 2f * PageGrid.CELL_W / itemW
                val maxPad = 1f - 0.5f * PageGrid.CELL_W / itemW
                val rawSplit = if (drag?.splitId == item.id) drag!!.splitRatio else item.split
                val splitFrac = rawSplit.coerceIn(minPad.coerceAtMost(maxPad), maxPad)

                val scrollSpeed by settings.scrollSpeed.collectAsState()
                val naturalScroll by settings.naturalScroll.collectAsState()
                val scrollHaptic by settings.scrollHaptic.collectAsState()

                Box(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxSize()) {
                        TouchpadPanel(
                            modifier = Modifier.weight(splitFrac).fillMaxHeight(),
                            settings = settings,
                            onTap = onTap,
                            airActive = airActive,
                            onAirActiveChange = onAirActiveChange,
                            interactive = !editing
                        )
                        Spacer(Modifier.width(2.dp))
                        ScrollStrip(
                            modifier = Modifier.weight(1f - splitFrac).fillMaxHeight(),
                            scrollSpeed = scrollSpeed,
                            naturalScroll = naturalScroll,
                            hapticEnabled = scrollHaptic,
                            interactive = !editing
                        )
                    }

                    if (editing) {
                        PadSplitHandle(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset {
                                    val half = 11.dp.toPx()
                                    IntOffset((wPx * splitFrac - half).roundToInt(), 0)
                                },
                            startRatio = { if (drag?.splitId == item.id) drag.splitRatio else item.split },
                            widthPx = wPx,
                            minRatio = minPad,
                            maxRatio = maxPad,
                            onStart = { drag?.beginSplit(item.id, splitFrac) },
                            onPreview = { drag?.updateSplit(it) },
                            onCommit = { edit!!.onCommitSplit(item, it) },
                            onFinish = { drag?.endSplit() }
                        )
                    }
                }
            }

            ItemKind.SCROLL -> {
                val scrollSpeed by settings.scrollSpeed.collectAsState()
                val naturalScroll by settings.naturalScroll.collectAsState()
                val scrollHaptic by settings.scrollHaptic.collectAsState()
                ScrollStrip(
                    modifier = Modifier.fillMaxSize(),
                    scrollSpeed = scrollSpeed,
                    naturalScroll = naturalScroll,
                    hapticEnabled = scrollHaptic,
                    interactive = !editing
                )
            }

            ItemKind.VOLUME -> {
                // 按占位格数自动切换排列：列数>行数=宽条(3×1)用横排，否则竖条(1×3)用竖排。
                val cols = (item.w / PageGrid.CELL_W).roundToInt().coerceAtLeast(1)
                val rows = (item.h / PageGrid.CELL_H).roundToInt().coerceAtLeast(1)
                VolumeBar(
                    modifier = Modifier.fillMaxSize(),
                    onTap = onTap,
                    interactive = !editing,
                    vertical = rows >= cols
                )
            }
        }

        // 编辑态描边画在最上层，不影响组件自身的圆角与内容
        Box(Modifier.matchParentSize().editFrame(edit, corner))

        if (dragging) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        2.dp,
                        when (dropState) {
                            PageLayout.DropState.BLOCKED -> DangerRed
                            PageLayout.DropState.SWAP -> OnlineGreen
                            PageLayout.DropState.FREE -> Accent
                        },
                        RoundedCornerShape(corner)
                    )
            )
        }

        // 互换目标：绿色内描边，和拖动中的元素区分开
        if (swapTargeted) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(2.dp, OnlineGreen, RoundedCornerShape(corner))
            )
        }

        // 详情改为轻点组件本体（见 canvasEdit），不再显示左上角 ? 圆按钮。

        // 缩放手柄：右下角一枚精致把手，向任意方向拖动都能四向调整大小（同安卓桌面）。
        // 触控区完全落在元素内部，避免探到邻居 Box 上被抢走 DOWN 事件。
        if (editing) {
            ResizeGrip(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .resizeHandle(edit!!, item, siblings, canvasW, canvasH, ResizeCorner.BR)
            )
        }
    }
}

/**
 * 缩放计算：固定左上角，向右下扩展。
 * 按键 / 方向盘按格子等比（1×1、3×3、4×4…），其他组件宽高各自按格。
 *
 * [snap] = false：返回连续尺寸，拖动过程 1:1 跟手，不会一格格跳；
 * [snap] = true：把格数取整，只在松手时调用，完成"自动吸附"。
 */
private class ResizeBox(val left: Float, val top: Float, val w: Float, val h: Float)

/** 缩放角：拖哪个角，就固定对面的角。 */
private enum class ResizeCorner { TL, TR, BL, BR }

/**
 * 四角缩放：用镜像变换把「上 / 左」方向的角都翻成右下角，
 * 复用 [resizeBox] 那套已验证的锚点 / 邻居 / 吸附约束，再把结果镜像回来。
 *
 * 水平镜像 x' = 1 - x（左列角），垂直镜像 y' = 1 - y（上行角）；
 * 镜像后「向外拖」= 镜像空间里的「向右下拖」，位移相应取反。
 */
private fun resizeBoxAtCorner(
    item: PageItem,
    siblings: List<PageItem>,
    corner: ResizeCorner,
    dxPx: Float,
    dyPx: Float,
    canvasW: Float,
    canvasH: Float,
    snap: Boolean
): ResizeBox {
    val mirrorX = corner == ResizeCorner.TL || corner == ResizeCorner.BL
    val mirrorY = corner == ResizeCorner.TL || corner == ResizeCorner.TR

    fun mirror(it: PageItem): PageItem = it.copy(
        cx = if (mirrorX) 1f - it.cx else it.cx,
        cy = if (mirrorY) 1f - it.cy else it.cy
    )

    val box = resizeBox(
        mirror(item),
        if (mirrorX || mirrorY) siblings.map { mirror(it) } else siblings,
        if (mirrorX) -dxPx else dxPx,
        if (mirrorY) -dyPx else dyPx,
        canvasW, canvasH, snap
    )

    val left = if (mirrorX) 1f - box.left - box.w else box.left
    val top = if (mirrorY) 1f - box.top - box.h else box.top
    return ResizeBox(left, top, box.w, box.h)
}

/** 从当前左上角出发，还能向右 / 向下占多少格（至少 1 格）。 */
private fun maxColsFrom(left: Float): Int =
    (((1f - left) / PageGrid.CELL_W) + 0.02f).toInt().coerceIn(1, PageGrid.COLS)

private fun maxRowsFrom(top: Float): Int =
    (((1f - top) / PageGrid.CELL_H) + 0.02f).toInt().coerceIn(1, PageGrid.ROWS)

private fun resizeBox(
    item: PageItem,
    siblings: List<PageItem>,
    dxPx: Float,
    dyPx: Float,
    canvasW: Float,
    canvasH: Float,
    snap: Boolean
): ResizeBox {
    val left = item.cx - item.w / 2f
    val top = item.cy - item.h / 2f

    val curCols = (item.w / PageGrid.CELL_W).coerceAtLeast(0.5f)
    val curRows = (item.h / PageGrid.CELL_H).coerceAtLeast(0.5f)

    // 各类组件的最小尺寸：方向盘 2×2，触控板整体至少 3×2（内部再保证触控板 2 格、滚动条半格）。
    // 音量条要能放下「− / 静音 / +」三个按钮，所以排列方向那一维至少 3 格、另一维 1 格即可：
    // 宽条(4×3 等)缩到 4×1 必须放行，竖条(1×3)仍保持 3 行高，避免太短不好按。
    val volumeLandscape = item.w >= item.h
    val minCols = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 3
        ItemKind.VOLUME -> if (volumeLandscape) 3 else 1
        else -> 1
    }
    val minRows = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 2
        ItemKind.VOLUME -> if (volumeLandscape) 1 else 3
        else -> 1
    }

    // 手指位移换算成格数变化
    val dCols = dxPx / (canvasW * PageGrid.CELL_W)
    val dRows = dyPx / (canvasH * PageGrid.CELL_H)
    val dUniform = if (abs(dCols) >= abs(dRows)) dCols else dRows

    // 网格右 / 下边界
    val gridMaxCols = maxColsFrom(left).toFloat()
    val gridMaxRows = maxRowsFrom(top).toFloat()

    /**
     * 邻居边界：**只限制放大**。
     * 判定用的宽高固定为按下时的尺寸，整个手势期间不随预览变大而变，
     * 否则目标越大纳入判断的邻居越多、上限越小，继续外拖就会缩回去。
     */
    fun limitGrow(cols: Float, rows: Float): Pair<Float, Float> {
        val (maxW, maxH) = PageLayout.growLimit(
            siblings, item.id, left, top, item.w, item.h
        )
        var c = cols
        var r = rows
        if (c > curCols) c = minOf(c, maxW / PageGrid.CELL_W)
        if (r > curRows) r = minOf(r, maxH / PageGrid.CELL_H)
        return c to r
    }

    // 等比组件的「墙」：沿对角线第一次碰到邻居或画布边界，手势期间恒定
    val uniformCap = PageLayout.uniformGrowLimit(
        siblings, item.id, left, top, PageGrid.CELL_W, PageGrid.CELL_H
    ).toFloat()

    var cols: Float
    var rows: Float
    if (item.kind.uniform) {
        // 等比：横纵位移里取变化更大的方向，最终宽高格数相同
        var k = (curCols + dUniform).coerceAtLeast(minCols.toFloat())
        if (k > curCols) {
            // 上限低于当前尺寸说明历史布局本来就压着邻居，保持原样（不回缩也不放大）
            k = minOf(k, if (uniformCap >= curCols) uniformCap else curCols)
        }
        cols = k
        rows = k
    } else {
        // 边界只限制「放大」：靠右/下边缘时 gridMaxCols 可能小于当前格数，
        // 若无条件 coerceAtMost 会把缩小/微调也夹死，表现为边缘元素拖不动缩放。
        var c = (curCols + dCols).coerceAtLeast(minCols.toFloat())
        var r = (curRows + dRows).coerceAtLeast(minRows.toFloat())
        if (c > curCols) c = c.coerceAtMost(gridMaxCols)
        if (r > curRows) r = r.coerceAtMost(gridMaxRows)
        val (c2, r2) = limitGrow(c, r)
        cols = c2
        rows = r2
    }

    // 松手时取整吸附。按拖动方向决定进 / 退，避免"只差一点点就整格跳回去"
    if (snap) {
        fun snapAxis(v: Float, d: Float, lo: Int): Float {
            val n = when {
                d > 0.25f -> ceil(v - 0.001f)
                d < -0.25f -> floor(v + 0.001f)
                else -> v.roundToInt().toFloat()
            }
            return n.coerceAtLeast(lo.toFloat())
        }
        var c: Float
        var r: Float
        if (item.kind.uniform) {
            var k = snapAxis(cols, dUniform, minCols)
            if (k > curCols) k = minOf(k, if (uniformCap >= curCols) uniformCap else curCols)
            c = k
            r = k
        } else {
            c = snapAxis(cols, dCols, minCols).coerceAtMost(gridMaxCols)
            r = snapAxis(rows, dRows, minRows).coerceAtMost(gridMaxRows)
        }

        // 判定标准必须是「重叠不比当前更糟」，而不是「完全不许重叠」。
        // 旧实现用 isOccupied：只要方向盘原本就压着邻居（历史布局或邻居放大过），
        // 即使缩小后重叠面积变小，也会被判成"放不下"直接回弹到原尺寸，
        // 表现就是往里拖怎么都缩不小。
        fun overlapCount(cc: Int, rr: Int): Int = siblings.count { s ->
            PageLayout.overlaps(
                left + cc * PageGrid.CELL_W / 2f, top + rr * PageGrid.CELL_H / 2f,
                cc * PageGrid.CELL_W, rr * PageGrid.CELL_H,
                s.cx, s.cy, s.w, s.h
            )
        }
        val baseOverlap = siblings.count { s ->
            PageLayout.overlaps(item.cx, item.cy, item.w, item.h, s.cx, s.cy, s.w, s.h)
        }
        fun fits(cc: Int, rr: Int): Boolean = overlapCount(cc, rr) <= baseOverlap
        if (!fits(c.toInt(), r.toInt())) {
            c = floor(cols + 0.001f).coerceAtLeast(minCols.toFloat())
            r = floor(rows + 0.001f).coerceAtLeast(minRows.toFloat())
            if (item.kind.uniform) {
                val k = minOf(c, r)
                c = k
                r = k
            }
        }
        // 退让后仍然更糟才保持原尺寸；单纯的缩小永远优先放行
        if (!fits(c.toInt(), r.toInt())) {
            c = curCols
            r = curRows
        }
        cols = c
        rows = r
        if (item.kind.uniform) {
            val k = minOf(cols, rows)
            cols = k
            rows = k
        }
    }

    return ResizeBox(left, top, cols * PageGrid.CELL_W, rows * PageGrid.CELL_H)
}

/**
 * 触控板内部分隔线：左右拖动改变「触控板 / 滚动条」的宽度占比。
 *
 * 与缩放手柄一样用根坐标累计位移；松手才写回数据层。
 */
@Composable
private fun Modifier.splitHandle(
    session: EditSession,
    item: PageItem,
    widthPx: Float,
    cellPx: Float
): Modifier {
    if (widthPx <= 0f || cellPx <= 0f) return this
    val context = LocalContext.current
    val drag = session.drag
    val latest by rememberUpdatedState(item)
    val latestWidth by rememberUpdatedState(widthPx)
    val latestCell by rememberUpdatedState(cellPx)
    val coords = remember { CoordRef() }

    return this
        .onGloballyPositioned { coords.value = it }
        .pointerInput(item.id) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val cur = latest
                val w = latestWidth
                val cell = latestCell
                if (w <= 0f || cell <= 0f) return@awaitEachGesture

                // 触控板至少 2 格、滚动条至少半格
                val lo = (2f * cell / w).coerceIn(0.05f, 0.92f)
                val hi = (1f - 0.5f * cell / w).coerceIn(lo, 0.95f)
                val startRatio = (if (drag.splitId == cur.id) drag.splitRatio else cur.split)
                    .coerceIn(lo, hi)
                drag.beginSplit(cur.id, startRatio)
                editLiftHaptic(context)

                val startX = coords.toRoot(down.position).x
                var ratio = startRatio
                var moved = 0f
                try {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        moved = coords.toRoot(ch.position).x - startX
                        ratio = (startRatio + moved / w).coerceIn(lo, hi)
                        drag.updateSplit(ratio)
                        if (!ch.pressed) break
                        ch.consume()
                    }
                    if (abs(moved) > 2f) {
                        drag.updateSplit(ratio)
                        session.onCommitSplit(cur, ratio)
                        editDropHaptic(context)
                    }
                } finally {
                    drag.endSplit()
                }
            }
        }
}

/**
 * 四角缩放手柄的手势：按下即锁定缩放，避免和长按移动同时生效。
 *
 * 这里刻意用 MotionEvent 的 **rawX / rawY**（屏幕绝对坐标）算位移，而不是
 * Compose 的 `change.position`。手柄挂在元素角上，元素一边放大手柄一边跟着走，
 * `change.position` 是相对手柄自身的局部坐标，会把手柄自己挪动的距离一起算进去，
 * 于是每帧位移被抵消、总位移忽大忽小——表现就是尺寸乱跳、松手回到原样。
 * raw 坐标只跟手指在屏幕上的位置有关，与元素怎么伸缩无关。
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.resizeHandle(
    session: EditSession,
    item: PageItem,
    siblings: List<PageItem>,
    canvasW: Float,
    canvasH: Float,
    corner: ResizeCorner
): Modifier {
    val context = LocalContext.current
    val drag = session.drag
    val latest by rememberUpdatedState(item)
    // 页面上其他元素：缩放时用来"顶住"邻居，不让自己覆盖别人
    val latestSiblings by rememberUpdatedState(siblings)
    val latestCanvasW by rememberUpdatedState(canvasW)
    val latestCanvasH by rememberUpdatedState(canvasH)
    val gesture = remember { ResizeGesture() }

    return this.pointerInteropFilter { ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val cur = latest
                gesture.item = cur
                gesture.startX = ev.rawX
                gesture.startY = ev.rawY
                gesture.moved = false
                drag.beginResize(cur.id, cur.w, cur.h, cur.cx, cur.cy)
                editLiftHaptic(context)
                true
            }

            MotionEvent.ACTION_MOVE -> {
                val cur = gesture.item
                if (cur != null) {
                    val dx = ev.rawX - gesture.startX
                    val dy = ev.rawY - gesture.startY
                    if (abs(dx) > 3f || abs(dy) > 3f) gesture.moved = true
                    if (latestCanvasW > 0f && latestCanvasH > 0f) {
                        val box = resizeBoxAtCorner(
                            cur, latestSiblings, corner, dx, dy,
                            latestCanvasW, latestCanvasH, snap = false
                        )
                        drag.updateResize(box.w, box.h, box.left + box.w / 2f, box.top + box.h / 2f)
                    }
                }
                true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val cur = gesture.item
                if (cur != null && ev.actionMasked == MotionEvent.ACTION_UP &&
                    gesture.moved && latestCanvasW > 0f && latestCanvasH > 0f
                ) {
                    val dx = ev.rawX - gesture.startX
                    val dy = ev.rawY - gesture.startY
                    // 松手取整：预览与落库用同一套计算，避免松手瞬间跳一下
                    val box = resizeBoxAtCorner(
                        cur, latestSiblings, corner, dx, dy,
                        latestCanvasW, latestCanvasH, snap = true
                    )
                    val cx = box.left + box.w / 2f
                    val cy = box.top + box.h / 2f
                    drag.updateResize(box.w, box.h, cx, cy)
                    session.onCommitResize(cur, cx, cy, box.w, box.h)
                    editDropHaptic(context)
                }
                gesture.item = null
                drag.endResize()
                true
            }

            else -> true
        }
    }
}

/** 一次缩放手势的临时状态：起点屏幕坐标 + 按下时的元素快照。 */
private class ResizeGesture {
    var startX = 0f
    var startY = 0f
    var item: PageItem? = null
    var moved = false
}

/**
 * 四角缩放箭头：只画一枚朝角外侧的折角箭头，没有圆框，尽量不遮挡内容。
 * 箭头顶点贴在角上，两条短线沿边指向元素外侧，暗示「往这个方向拖」。
 */
/**
 * 右下角缩放把手：圆角小方块 + 柔和阴影 + 强调色描边，内嵌双向对角箭头。
 * 比旧的实心圆更精致，也和编辑态的强调色描边风格统一。
 */
@Composable
private fun ResizeGrip(modifier: Modifier = Modifier) {
    // 右下角小圆按钮：强调色圆形底 + 对角双向箭头，提示可向内/外两个方向缩放
    Box(
        modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Accent.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center
    ) {
        ResizeHandleArrow(ResizeCorner.BR, tint = BgBase)
    }
}

@Composable
private fun ResizeHandleArrow(corner: ResizeCorner, tint: Color = Accent) {
    val sx = if (corner == ResizeCorner.TL || corner == ResizeCorner.BL) -1f else 1f
    val sy = if (corner == ResizeCorner.TL || corner == ResizeCorner.TR) -1f else 1f
    Canvas(Modifier.size(16.dp)) {
        val stroke = 2.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val arm = size.width * 0.28f
        val wing = arm * 0.62f
        // 对角主线：从内下角到外上角（以 BR 为例就是 ↗）
        val innerX = cx - sx * arm
        val innerY = cy - sy * arm
        val outerX = cx + sx * arm
        val outerY = cy + sy * arm
        drawLine(tint, Offset(innerX, innerY), Offset(outerX, outerY), stroke)
        // 外端箭头尖（朝角外 ↗）
        drawLine(tint, Offset(outerX - sx * wing, outerY), Offset(outerX, outerY), stroke)
        drawLine(tint, Offset(outerX, outerY - sy * wing), Offset(outerX, outerY), stroke)
        // 内端箭头尖（朝角内 ↙）——双向，提示可向内缩小 / 向外放大
        drawLine(tint, Offset(innerX + sx * wing, innerY), Offset(innerX, innerY), stroke)
        drawLine(tint, Offset(innerX, innerY + sy * wing), Offset(innerX, innerY), stroke)
    }
}

/** 一个功能按键。尺寸随容器缩放，图标与文字同步放大，大按钮不会显得空。 */
@Composable
private fun KeyTile(
    action: ButtonAction,
    width: Dp,
    height: Dp = width,
    interactive: Boolean,
    nav: NavActions,
    onTap: () -> Unit
) {
    val icon = actionIcon(action.icon)
    // 按键可以拉成 2×1、3×2 等任意宽高，字号按较短边缩放，扁按钮不会撑破
    val scale = (minOf(width, height).value / 60f).coerceIn(0.80f, 2.4f)
    val pressMod = if (interactive) Modifier.actionPress(action, onTap, nav) else Modifier
    val bg = BgSurface
    val edge = Color.White.copy(alpha = 0.06f)

    // 键面文字为主、图标为辅：F5 / Esc / Tab / 空格这类键名才是按钮主体，
    // 图标（如全屏）只做提示，缩小放在文字上方。
    // 注意用 icon 是否为 null 判断：部分功能声明了 icon key 但暂无对应图标（如退格、鼠标键），
    // 这类必须回退成文字，否则会取到 null 图标。
    val face = action.keyFace.ifBlank { if (icon == null) actionGlyph(action) else "" }
    val wide = width > height * 1.35f

    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .border(1.dp, edge, RoundedCornerShape(13.dp))
            .then(pressMod)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 键面只留键名 / 功能名：组合键、功能说明这类小字统一放进按键详情，
        // 小格子里堆三行反而看不清。
        if (wide) {
            // 扁平按键（3×1、2×1…）：图标 + 键名横向排列，竖向堆叠会挤爆
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        icon, action.label,
                        tint = Accent.copy(alpha = 0.80f),
                        modifier = Modifier.size((12 * scale).dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    if (face.isNotBlank()) face else action.label,
                    color = Accent,
                    fontSize = (15 * scale).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (face.isNotBlank()) {
            if (icon != null) {
                Icon(
                    icon, action.label,
                    tint = Accent.copy(alpha = 0.80f),
                    modifier = Modifier.size((12 * scale).dp)
                )
                Spacer(Modifier.height(1.dp))
            }
            Text(
                face,
                color = Accent,
                fontSize = (17 * scale).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else if (icon != null) {
            Icon(
                icon, action.label,
                tint = Accent,
                modifier = Modifier.size(minOf((19 * scale).dp, width * 0.46f))
            )
            Text(
                action.label,
                color = Accent,
                fontSize = (12 * scale).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            // 兜底：既没有图标也没有键名时，至少把功能名显示出来
            Text(
                action.label,
                color = Accent,
                fontSize = (15 * scale).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ==================== 功能分发 ====================

/** 页面导航回调，供功能按钮分发使用。 */
private class NavActions(
    val onShortcuts: () -> Unit,
    val onKeyboard: () -> Unit
)

/** 执行一个按钮功能。repeatOnly=true 时只重发 HID 动作，不再触发震动与页面动作。 */
private fun performAction(
    action: ButtonAction,
    onTap: () -> Unit,
    nav: NavActions,
    repeatOnly: Boolean = false
) {
    if (!repeatOnly) onTap()
    when (action) {
        ButtonAction.SHORTCUTS -> if (!repeatOnly) nav.onShortcuts()
        ButtonAction.KEYBOARD -> if (!repeatOnly) nav.onKeyboard()
        else -> sendHidAction(action)
    }
}

/**
 * 发送一个按钮动作对应的 HID 报告（不含震动与页面导航）。
 * 音量键映射等 UI 之外的场景复用同一套动作表，避免两处发送逻辑漂移。
 */
internal fun sendHidAction(action: ButtonAction) {
    // 字母 / 数字 / F 键 / 符号键 / 组合键都把键码挂在动作上，一条逻辑覆盖全部
    if (action.hidKey != 0) {
        HidRemoteManager.sendKeyPress(action.mod, action.hidKey)
        return
    }
    when (action) {
        ButtonAction.ESC -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ESC)
        ButtonAction.ENTER -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ENTER)
        ButtonAction.SPACE -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_SPACE)
        ButtonAction.TAB -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_TAB)
        ButtonAction.PAGE_UP -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_PAGE_UP)
        ButtonAction.PAGE_DOWN -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_PAGE_DOWN)
        ButtonAction.BLACK_SCREEN -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_B)
        ButtonAction.BACKSPACE -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_BACKSPACE)
        ButtonAction.DEL -> HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_DELETE)
        ButtonAction.PLAY_PAUSE -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_PLAY_PAUSE)
        ButtonAction.PREV_TRACK -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_PREV_TRACK)
        ButtonAction.NEXT_TRACK -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_NEXT_TRACK)
        ButtonAction.STOP -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_STOP)
        ButtonAction.VOL_UP -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP)
        ButtonAction.MUTE -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
        ButtonAction.VOL_DOWN -> HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
        ButtonAction.SWITCH_WIN -> HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_TAB)
        ButtonAction.DESKTOP -> HidRemoteManager.sendHome()
        ButtonAction.BACK -> HidRemoteManager.sendBack()
        ButtonAction.FORWARD -> HidRemoteManager.sendKeyPress(HidReportBuilder.MOD_LEFT_ALT, HidReportBuilder.KEY_RIGHT_ARROW)
        ButtonAction.START -> HidRemoteManager.sendGuiKey()
        ButtonAction.ANDROID_BACK -> HidRemoteManager.sendAndroidBack()
        ButtonAction.ANDROID_HOME -> HidRemoteManager.sendAndroidHome()
        ButtonAction.ANDROID_TASKS -> HidRemoteManager.sendAndroidTasks()
        ButtonAction.LEFT_CLICK, ButtonAction.MIDDLE_CLICK, ButtonAction.RIGHT_CLICK ->
            HidRemoteManager.sendMouseActionClick(action)
        ButtonAction.SCROLL_UP -> HidRemoteManager.sendScroll2(HidRemoteManager.scrollStep(), 0)
        ButtonAction.SCROLL_DOWN -> HidRemoteManager.sendScroll2(-HidRemoteManager.scrollStep(), 0)
        else -> Unit
    }
}

/** 图标 key → Compose 图标；返回 null 表示该按钮以文字图形展示。 */
internal fun actionIcon(key: String): ImageVector? = when (key) {
    "vol_up" -> Icons.Default.Add
    "mute" -> AppIcons.VolumeOff
    "vol_down" -> AppIcons.Remove
    "play_pause" -> AppIcons.PlayPause
    "prev_track" -> AppIcons.FastRewind
    "next_track" -> AppIcons.FastForward
    "switch" -> AppIcons.SwitchWindow
    "home" -> Icons.Default.Home
    "back" -> AppIcons.ArrowBack
    "android_back" -> AppIcons.ArrowBack
    "android_home" -> Icons.Default.Home
    "android_tasks" -> AppIcons.Dashboard
    "windows" -> AppIcons.Windows
    "keyboard" -> AppIcons.Keyboard
    "shortcuts" -> AppIcons.Shortcuts
    "bluetooth" -> AppIcons.Bluetooth
    "settings" -> Icons.Default.Settings
    "page_up" -> AppIcons.KeyboardArrowUp
    "page_down" -> AppIcons.KeyboardArrowDown
    "scroll_up" -> AppIcons.KeyboardArrowUp
    "scroll_down" -> AppIcons.KeyboardArrowDown
    "fullscreen" -> AppIcons.Fullscreen
    "mouse" -> AppIcons.Mouse
    else -> null
}

/** 无图标按钮的文字图形。 */
internal fun actionGlyph(action: ButtonAction): String = when (action) {
    ButtonAction.SCROLL_UP -> "▲"
    ButtonAction.SCROLL_DOWN -> "▼"
    ButtonAction.BLACK_SCREEN -> "B"
    else -> action.label
}

/** 按 action 的按压模式套上对应手势：单击 / 长按连发 / 按住不放。 */
@Composable
private fun Modifier.actionPress(
    action: ButtonAction,
    onTap: () -> Unit,
    nav: NavActions
): Modifier = when {
    // 独立鼠标左/右键：都用「按住」语义，短按即一次点击，长按则按住不放，
    // 配合触控板/飞鼠移动即可拖动，松手释放。原先右键走 CLICK 只发单击、长按无反应。
    // 独立鼠标左/中/右键共用统一入口：按下即含飞鼠点击保护，松手释放同一键位。
    HidRemoteManager.mouseBit(action) != 0 -> {
        this.holdPress(
            onDown = {
                onTap()
                HidRemoteManager.sendMouseActionDown(action)
            },
            onUp = { HidRemoteManager.sendMouseActionUp(HidRemoteManager.mouseBit(action)) }
        )
    }
    // 独立上/下滚按钮：连发间隔随滚动速度变化（越高越快），与滚动条三角一致。
    action == ButtonAction.SCROLL_UP || action == ButtonAction.SCROLL_DOWN -> {
        val interval = HidRemoteManager.scrollRepeatDelayMs()
        this.repeatPress(
            onFirst = { performAction(action, onTap, nav) },
            onRepeat = { performAction(action, onTap, nav, repeatOnly = true) },
            intervalMs = interval
        )
    }
    else -> when (action.press) {
    PressMode.CLICK -> this.clickable { performAction(action, onTap, nav) }
    PressMode.REPEAT -> this.repeatPress(
        onFirst = { performAction(action, onTap, nav) },
        onRepeat = { performAction(action, onTap, nav, repeatOnly = true) }
    )
    PressMode.HOLD -> this.holdPress(
        onDown = {
            onTap()
            val code = if (action == ButtonAction.DEL) HidReportBuilder.KEY_DELETE
            else HidReportBuilder.KEY_BACKSPACE
            HidRemoteManager.sendKeyDown(0, code)
        },
        onUp = { HidRemoteManager.sendKeyUp() }
    )
    }
}

/**
 * 消费者控制（音量等）不经过键盘报告，主机不会自动重复，
 * 所以按住时由 App 端定时连发：首按立即执行，340ms 后每 105ms 一次，松手停止。
 */
@Composable
private fun Modifier.repeatPress(
    onFirst: () -> Unit,
    onRepeat: () -> Unit,
    intervalMs: Long = 105L
): Modifier {
    val scope = rememberCoroutineScope()
    val first by rememberUpdatedState(onFirst)
    val repeat by rememberUpdatedState(onRepeat)
    val interval by rememberUpdatedState(intervalMs)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            first()
            val job = scope.launch {
                delay(340)
                while (isActive) {
                    repeat()
                    delay(interval)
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

// ==================== 方向盘（中心确认） ====================

@Composable
private fun DpadSection(size: Dp, interactive: Boolean, onTap: () -> Unit) {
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
                .then(
                    if (!interactive) Modifier else Modifier.pointerInput(px) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            // 按住即 keyDown 并保持：主机按键盘重复率自动连发，
                            // 播放器的"长按方向键倍速播放"必须依赖按键持续按下。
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
                                    hold(hitTest(ch.position))
                                }
                            } finally {
                                if (held != 0) HidRemoteManager.sendKeyUp()
                                pressed = 0
                            }
                        }
                    }
                )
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
                .then(
                    if (!interactive) Modifier else Modifier.clickable {
                        onTap()
                        HidRemoteManager.sendKeyPress(0, HidReportBuilder.KEY_ENTER)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("OK", color = Color(0xFF0B0E14), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==================== 触控板 + 滚动条 ====================

@Composable
private fun TouchpadPanel(
    modifier: Modifier = Modifier,
    settings: SettingsStore,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    interactive: Boolean
) {
    val pointerSpeed by settings.pointerSpeed.collectAsState()
    val pointerInertia by settings.pointerInertia.collectAsState()
    val airMouse by settings.airMouse.collectAsState()
    val airSens by settings.airMouseSensitivity.collectAsState()
    val invX by settings.airMouseInvertX.collectAsState()
    val invY by settings.airMouseInvertY.collectAsState()

    // 长按后是否进入拖动由两条来源共同决定：
    // 手指在触控板上滑动，或陀螺仪产生了大范围净位移。手持微抖不算。
    val airHold = remember { AirHoldState() }

    AirMouseEffect(
        active = airActive,
        sensitivity = airSens,
        invertX = invX,
        invertY = invY,
        airHold = airHold
    )

    // 触控板不再内嵌滚动条：滚动条是独立的 1×3 格组件，可单独摆放
    Box(modifier) {
        TouchSurface(
            modifier = Modifier.fillMaxSize(),
            pointerSpeed = pointerSpeed,
            inertiaEnabled = pointerInertia,
            airMouseActive = airActive,
            airHold = airHold,
            interactive = interactive,
            hint = if (airActive) "转动手机 → 光标跟随移动"
            else if (interactive) "滑动移动光标\n轻点左键 · 长按拖动\n松手右键 · 双指中键"
            else "轻点左键 · 长按拖动\n松手右键 · 双指中键",
            onTap = onTap
        )
        if (!interactive) {
            // 编辑态只压一层很淡的遮罩，名称收成左上角小标签，
            // 不能盖在中间，否则会和触控板自己的手势提示叠字。
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.10f))
            )
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(BgSurface.copy(alpha = 0.92f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text("触控板", color = TextTertiary, fontSize = 9.sp)
            }
        }
        // 飞鼠快捷开关：只有开启飞鼠设置时才出现
        if (airMouse && interactive) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (airActive) Accent.copy(alpha = 0.85f) else BgSurface.copy(alpha = 0.9f))
                    .clickable { onAirActiveChange(!airActive) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    AppIcons.Mouse, null,
                    tint = if (airActive) Color(0xFF0B0E14) else TextTertiary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(5.dp))
                // 文案固定为「飞鼠」，开关只改配色，按钮尺寸不会跳
                Text(
                    "飞鼠",
                    color = if (airActive) Color(0xFF0B0E14) else TextTertiary,
                    fontSize = 10.sp
                )
            }
        }
    }
}

/**
 * 长按后「是否已进入拖动」的跨线程状态。
 *
 * 手指滑动由 UI 线程判定，陀螺仪大范围移动由传感器线程判定，两边共用
 * dragging 防止重复按键；armed 表示长按已触发、正在等待判断是否拖动。
 */
private class AirHoldState {
    /** 长按已触发、等待拖动判定（飞鼠下由传感器据此冻结光标并判大范围转动）。 */
    @Volatile var armed = false
    @Volatile var dragging = false
    /** 当前拖动按住的鼠标键（0 表示未按下）。单击长按 = 左键。 */
    @Volatile var dragButton = 0

    /** 统一释放本次拖动按住的键并复位，避免各处释放错键或残留。 */
    fun releaseButton() {
        val b = dragButton
        dragButton = 0
        dragging = false
        armed = false
        if (b != 0) HidRemoteManager.sendMouseButton(b, false)
    }
}

@Composable
private fun TouchSurface(
    modifier: Modifier,
    pointerSpeed: Float,
    inertiaEnabled: Boolean,
    airMouseActive: Boolean,
    airHold: AirHoldState,
    interactive: Boolean,
    hint: String,
    onTap: () -> Unit
) {
    // 惯性滑行任务：新手势按下时立即终止
    var flingJob by remember { mutableStateOf<Job?>(null) }
    // 拖动收尾时按键的释放被推迟到滑行结束，这里记录"还欠一次松开"的键（0=无）
    var flingPendingReleaseButton by remember { mutableIntStateOf(0) }
    val gestureScope = rememberCoroutineScope()

    /**
     * 惯性滑行：按松手瞬间的速度继续移动光标，每 16ms 衰减一次。
     * releaseButton != 0 时（拖动结束）滑行期间保持该键按下，等惯性走完再松开；
     * 传实际按下的键（单击长按=左键），保证释放的键与按下的键一致。
     */
    fun startFling(vxIn: Float, vyIn: Float, releaseButton: Int) {
        var vx = vxIn.coerceIn(-46f, 46f)
        var vy = vyIn.coerceIn(-46f, 46f)
        flingJob?.cancel()
        val stopSpeed = 1.6f
        if (abs(vx) < stopSpeed && abs(vy) < stopSpeed) {
            if (releaseButton != 0) HidRemoteManager.sendMouseButton(releaseButton, false)
            return
        }
        // 记住滑行结束要释放的键，供新手势打断 / 组件销毁时兜底释放
        flingPendingReleaseButton = releaseButton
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
                    // 衰减系数越大滑得越远；0.83 比上一版 0.86 收得更快，滑行距离约短 18%
                    vx *= 0.83f
                    vy *= 0.83f
                    if (abs(vx) < 1f) vx = 0f
                    if (abs(vy) < 1f) vy = 0f
                }
            } finally {
                if (flingPendingReleaseButton != 0) {
                    HidRemoteManager.sendMouseButton(flingPendingReleaseButton, false)
                    flingPendingReleaseButton = 0
                }
            }
        }
    }

    // 飞鼠关闭 / 组件销毁时，若还按着拖动键立即释放
    LaunchedEffect(airMouseActive) {
        if (!airMouseActive) {
            airHold.armed = false
            HidRemoteManager.clearAirClickGuard()
            airHold.releaseButton()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            airHold.armed = false
            HidRemoteManager.clearAirClickGuard()
            airHold.releaseButton()
            if (flingPendingReleaseButton != 0) {
                HidRemoteManager.sendMouseButton(flingPendingReleaseButton, false)
                flingPendingReleaseButton = 0
            }
        }
    }

    val edgeColor = Color.White.copy(alpha = 0.05f)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(BgSurface, BgSurface2)))
            .border(1.dp, edgeColor, RoundedCornerShape(16.dp))
            .then(
                if (!interactive) Modifier else Modifier.pointerInput(pointerSpeed, airMouseActive, inertiaEnabled) {
                    var carryX = 0f
                    var carryY = 0f
                    // 长按容差用「离按下点的净位移」，不能累计路径：
                    // 手指按住不动时的细微抖动会一点点累加，几秒就超过阈值，
                    // 长按因此偶发失效。飞鼠时手只是搭在触控板上，更容易滑，
                    // 容差再放宽到 20dp，轻微移动不再取消长按。
                    val moveSlop = (if (airMouseActive) 20.dp else 10.dp).toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val downPos = down.position
                        // 每个新手势都从零累计位移：否则上一次残留的小数像素会在本次
                        // 第一帧一次性发出，导致拖动起点偏移、快慢不一。
                        carryX = 0f
                        carryY = 0f
                        // 新手势立刻接管，终止上一段惯性滑行
                        flingJob?.cancel()
                        flingJob = null
                        airHold.armed = false
                        // 兜底：上一手势若因竞态残留了按住的拖动键，先释放
                        airHold.releaseButton()
                        if (flingPendingReleaseButton != 0) {
                            HidRemoteManager.sendMouseButton(flingPendingReleaseButton, false)
                            flingPendingReleaseButton = 0
                        }
                        // 飞鼠：按下瞬间开启点击保护窗口（320ms，统一入口维护）。
                        // 过滤手指点按屏幕时机身冲击带来的传感器抖动；更重要的是让光标
                        // 停在原点，双击第二下、长按松手的右键都落在同一位置。
                        // 长按触发待拖时会清零此窗口，改为「抖动抵消 + 大范围拖动」，
                        // 因此长按拖动不会被引擎冻结、依然灵敏。
                        if (airMouseActive) {
                            HidRemoteManager.guardAirClick()
                        }
                        // 手势语义（简化版）：
                        //  - 短按松手 = 左键单击；双击就是系统层面的两次单击，不再有拖动语义。
                        //  - 单击长按 = 振动 + 左键待拖；滑动即左键拖动，不动松手即左键单击。
                        //  - 多指轻点 = 中键；多指滑动 = 滚动。
                        var moved = false
                        // 整个手势累计位移：收尾时区分「点击带微移」与「自由移动光标」。
                        var endDist = 0f
                        var maxPointers = 1
                        var armed = false
                        var dragging = false
                        // 判定「进入长按拖动」的那一帧：arm 已清掉，但这一帧位移也须冻结，
                        // 否则快速滑动时单帧位移很大，按键按下瞬间光标已跳出原点。
                        var dragJustStarted = false
                        var velX = 0f
                        var velY = 0f
                        var lastT = System.currentTimeMillis()

                        // 两个来源（手指滑动 / 陀螺仪大范围移动）共用 dragging 标志，
                        // 谁先到谁按下，避免重复按下。
                        fun beginDrag(button: Int) {
                            dragging = true
                            // 进入拖动就终止长按待拖状态：传感器不再冻结光标。
                            airHold.armed = false
                            if (!airHold.dragging) {
                                airHold.dragging = true
                                airHold.dragButton = button
                                HidRemoteManager.sendMouseButton(button, true)
                            }
                        }

                        // 长按定时器：到点振动 + 进入左键待拖。
                        // 单击长按即可触发，不再区分单击/双击第二下。
                        var longJob: Job? = gestureScope.launch {
                            delay(if (airMouseActive) 320 else 420)
                            if (!moved && maxPointers == 1) {
                                armed = true
                                if (airMouseActive) {
                                    airHold.armed = true
                                    // 长按改为「抖动抵消 + 大范围拖动」模式：
                                    // 清掉单击的保护窗口，避免长按拖动被冻结卡住。
                                    // 光标靠 pending 分支继续留在原点、只抵消小抖动。
                                    HidRemoteManager.clearAirClickGuard()
                                }
                                onTap()  // 振动反馈
                            }
                        }

                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.all { !it.pressed }) break
                            maxPointers = maxOf(maxPointers, ev.changes.count { it.pressed })
                            if (maxPointers > 1) {
                                longJob?.cancel()
                                armed = false
                                airHold.armed = false
                                airHold.releaseButton()
                                // 飞鼠下多指 = 滚动意图，不是点击：解除点击保护，
                                // 传感器/触控板滑动恢复正常灵敏度，不受 10% 单击保护限制。
                                if (airMouseActive) HidRemoteManager.clearAirClickGuard()
                            }

                            if (maxPointers == 1) {
                                val c = ev.changes.firstOrNull { it.pressed } ?: break
                                val dx = c.position.x - c.previousPosition.x
                                val dy = c.position.y - c.previousPosition.y
                                c.consume()
                                val dist = (c.position - downPos).getDistance()
                                endDist = maxOf(endDist, dist)
                                if (dist > moveSlop) moved = true
                                // 飞鼠下单指明确滑动 = 移动/拖动意图，不是点击：立即解除
                                // 点击保护，传感器/触控板恢复 100% 灵敏度。仅点击（含双击、
                                // 长按落原点）才保留 320ms 保护，滑动不再被 10% 限制。
                                if (airMouseActive && moved && !airHold.dragging) {
                                    HidRemoteManager.clearAirClickGuard()
                                }
                                val now = System.currentTimeMillis()
                                val dtMs = (now - lastT).coerceIn(4L, 48L)
                                lastT = now
                                velX = velX * 0.55f + (dx / dtMs * 16f) * 0.45f
                                velY = velY * 0.55f + (dy / dtMs * 16f) * 0.45f
                                // 长按后判断「是否真的滑动」用与长按一致的容差，
                                // 手指按住时的细微挪动不会被误判成拖动。
                                if (!dragging && armed && dist > moveSlop) {
                                    // 单击长按后明确滑动 → 左键拖动，判定帧冻结保证从原点起拖。
                                    longJob?.cancel()
                                    armed = false
                                    dragJustStarted = true
                                    beginDrag(HidReportBuilder.MOUSE_LEFT)
                                }
                                // 完全冻结来源（长按拖动从原点起）：
                                //  1) 长按已触发、尚未判定拖动 —— 光标留在原点；
                                //  2) 判定长按拖动的那一帧 —— 该帧位移可能很大，丢弃以保证原点。
                                val hardFreeze = (armed && !dragging) || dragJustStarted
                                // 飞鼠点击保护窗口内：手指微滑灵敏度降到 10%（不是锁死），
                                // 配合传感器让双击第二下、右键近似落在原点。
                                val inClickGuard = airMouseActive && !airHold.dragging &&
                                    HidRemoteManager.isAirClickGuarded()
                                if (hardFreeze) {
                                    // 完全冻结，不累加也不发送
                                } else {
                                    val gain = if (inClickGuard) 0.10f else 1f
                                    carryX += dx * gain
                                    carryY += dy * gain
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
                                }
                                dragJustStarted = false
                            } else {
                                ev.changes.forEach { it.consume() }
                            }
                        }

                        longJob?.cancel()
                        // 陀螺仪大范围移动也会置 dragging，两个来源统一处理
                        val airDragged = airHold.dragging
                        val dragBtn = airHold.dragButton
                        airHold.armed = false
                        airHold.dragging = false
                        airHold.dragButton = 0
                        when {
                            dragging || airDragged -> {
                                // 拖动过：松手释放左键（取消拖动），不另发单击
                                if (inertiaEnabled && dragging && !airMouseActive) {
                                    startFling(velX, velY, dragBtn)
                                } else if (dragBtn != 0) {
                                    HidRemoteManager.sendMouseButton(dragBtn, false)
                                }
                            }
                            armed -> {
                                // 单击长按、没滑动就松手：振动 + 右键单击
                                onTap()
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_RIGHT)
                            }
                            maxPointers >= 2 && !moved -> {
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_MIDDLE)
                            }
                            !moved -> {
                                // 短按松手 = 一次左键单击；双击交给电脑系统识别
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_LEFT)
                            }
                            maxPointers == 1 && endDist < moveSlop * 2.4f -> {
                                // 带轻微滑动的点击仍算一次左键单击
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_LEFT)
                            }
                        }

                        if (inertiaEnabled && moved && maxPointers == 1 &&
                            !dragging && !airDragged && !armed
                        ) {
                            startFling(velX, velY, releaseButton = 0)
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (airMouseActive) "转动手机 → 光标跟随\n长按到振动 → 待拖\n不动松手 → 右键单击\n滑动 / 大幅转动 → 左键拖动" else hint,
            color = TextTertiary, fontSize = 11.sp, lineHeight = 17.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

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

/** 滚动条：中间上下滑动滚页面、左右滑动横向平移；上下三角支持长按连续滚动。 */
@Composable
private fun ScrollStrip(
    modifier: Modifier,
    scrollSpeed: Float,
    naturalScroll: Boolean,
    hapticEnabled: Boolean,
    interactive: Boolean
) {
    val context = LocalContext.current
    val gate = remember { longArrayOf(0L) }
    val hapticOn by rememberUpdatedState(hapticEnabled)
    val scrollSign = if (naturalScroll) 1f else -1f
    // 点击式滚动格数统一由 HidRemoteManager 换算（速度 40%→1 格、100%→3 格）。
    // 旧写法 (scrollSpeed/100f).roundToInt() 因速度范围 40~100 恒等于 1，调节无效。
    val step = HidRemoteManager.scrollStep()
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
        RepeatScrollArrow("▲", 1, step, hapticEnabled, interactive, Modifier.fillMaxWidth())
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (!interactive) Modifier else Modifier.pointerInput(scrollSpeed, naturalScroll) {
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
                                    HidRemoteManager.sendScroll2(v, h)
                                    val now = System.nanoTime() / 1_000_000L
                                    if (hapticOn && now - gate[0] >= 22L) {
                                        gate[0] = now
                                        scrollTick(context, true, abs(dy).coerceAtLeast(abs(dx)))
                                    }
                                }
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "滚\n动", color = TextTertiary, fontSize = 10.sp,
                lineHeight = 13.sp, textAlign = TextAlign.Center
            )
        }
        RepeatScrollArrow("▼", -1, step, hapticEnabled, interactive, Modifier.fillMaxWidth())
    }
}

/** 滚动条三角：点一下滚一格，按住 360ms 后每 85ms 连续滚。 */
@Composable
private fun RepeatScrollArrow(
    label: String,
    direction: Int,
    step: Int,
    hapticEnabled: Boolean,
    interactive: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, hapticEnabled) {
        if (!pressed) return@LaunchedEffect
        // 连发间隔由滚动速度统一换算：速度越高越频繁（越快），振动随每次连发触发，
        // 频率自然随速度变化；振动强度也随速度提升。
        val interval = HidRemoteManager.scrollRepeatDelayMs()
        val hapticPx = 8f + (HidRemoteManager.scrollSpeed - 40f) / 60f * 16f
        HidRemoteManager.sendScroll2(direction * step, 0)
        scrollTick(context, hapticEnabled, hapticPx)
        delay(360)
        while (true) {
            HidRemoteManager.sendScroll2(direction * step, 0)
            scrollTick(context, hapticEnabled, hapticPx)
            delay(interval)
        }
    }
    Box(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Accent.copy(alpha = 0.20f) else Color.Transparent)
            .then(
                if (!interactive) Modifier else Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        pressed = true
                        waitForUpOrCancellation()
                        pressed = false
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (pressed) Accent else TextTertiary,
            fontSize = 11.sp, fontWeight = FontWeight.Medium
        )
    }
}

// ==================== 音量条 ====================

@Composable
private fun VolumeBar(
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    interactive: Boolean,
    vertical: Boolean = false
) {
    val container = modifier
        .clip(RoundedCornerShape(16.dp))
        .background(BgSurface)
        .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
        .padding(horizontal = 6.dp, vertical = 4.dp)

    if (vertical) {
        // 竖屏按 1 列 × 4 格摆放：音量加 / 静音 / 音量减 从上到下
        Column(container, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            VolBtn(
                Icons.Default.Add, "音量+", interactive, Modifier.weight(1f).fillMaxWidth(),
                repeatable = true,
                onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP) }
            ) {
                onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_UP)
            }
            VolBtn(
                AppIcons.VolumeOff, "静音", interactive, Modifier.weight(1f).fillMaxWidth()
            ) {
                onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
            }
            VolBtn(
                AppIcons.Remove, "音量−", interactive, Modifier.weight(1f).fillMaxWidth(),
                repeatable = true,
                onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN) }
            ) {
                onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
            }
        }
        return
    }

    // 横向：三个按钮等宽紧凑排列（音量− / 静音 / 音量+），不再夹「音量」文字
    Row(container, verticalAlignment = Alignment.CenterVertically) {
        VolBtn(
            AppIcons.Remove, "音量−", interactive, Modifier.weight(1f).height(40.dp),
            repeatable = true,
            onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN) }
        ) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
        }
        Spacer(Modifier.width(5.dp))
        VolBtn(AppIcons.VolumeOff, "静音", interactive, Modifier.weight(1f).height(40.dp)) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
        }
        Spacer(Modifier.width(5.dp))
        VolBtn(
            Icons.Default.Add, "音量+", interactive, Modifier.weight(1f).height(40.dp),
            repeatable = true,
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
    interactive: Boolean,
    modifier: Modifier = Modifier.size(40.dp),
    repeatable: Boolean = false,
    onRepeat: () -> Unit = {},
    onClick: () -> Unit
) {
    val actionModifier = when {
        !interactive -> Modifier
        repeatable -> Modifier.repeatPress(onFirst = onClick, onRepeat = onRepeat)
        else -> Modifier.clickable(onClick = onClick)
    }
    Box(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(BgSurface2)
            .then(actionModifier),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = TextPrimary, modifier = Modifier.size(20.dp)) }
}

// ==================== 飞鼠：绝对姿态指向 ====================

@Composable
private fun AirMouseEffect(
    active: Boolean,
    sensitivity: Float,
    invertX: Boolean,
    invertY: Boolean,
    airHold: AirHoldState
) {
    val context = LocalContext.current
    DisposableEffect(active, sensitivity, invertX, invertY) {
        if (!active) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose { }
        // 用绝对姿态而不是陀螺仪积分：手机头部指向哪，光标就往哪走。
        // GAME_ROTATION_VECTOR 不含磁力计、抗室内干扰，优先；缺失时退回 ROTATION_VECTOR。
        val rv = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: return@DisposableEffect onDispose { }

        val rot = FloatArray(9)
        val pi = 3.1415927f
        val twoPi = 6.2831855f

        var baseAz = 0f
        var baseEl = 0f
        var hasBase = false
        var startAt = 0L

        var smoothTx = 0f
        var smoothTy = 0f
        var lastTx = 0f
        var lastTy = 0f
        var carryX = 0f
        var carryY = 0f
        // 长按触发后的衰减累计位移（仅传感器线程读写）。
        // 每帧先衰减再累加：小抖动来回抵消、且会随时间消失，
        // 只有明确的转动才会在几帧内累积到拖动阈值。
        var accX = 0f
        var accY = 0f
        // 上一次的「待拖状态」：0 无 / 1 长按左键待拖。
        // 状态刚进入时清零累计，状态消失时也清零，避免上一手势残位移带进来。
        var wasPending = 0

        // 灵敏度 80% 时，指向偏离中立位 20° 约对应 700px 位移
        val pxPerRad = (sensitivity / 80f) * 2000f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (e.values.size < 3) return
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                // 手机头部 = 设备 +y 轴，把它变换到世界坐标
                val vx = rot[1]
                val vy = rot[4]
                val vz = rot[7]
                val az = atan2(vx, vy)              // 水平方位：东为正
                val el = asin(vz.coerceIn(-1f, 1f)) // 仰角：竖直向上为 +90°

                val now = e.timestamp

                // 开启后前 250ms 视为"摆姿势"：持续刷新基准，不输出位移
                if (!hasBase || now - startAt < 250_000_000L) {
                    if (!hasBase) startAt = now
                    baseAz = az
                    baseEl = el
                    hasBase = true
                    return
                }

                var dAz = az - baseAz
                if (dAz > pi) dAz -= twoPi
                if (dAz < -pi) dAz += twoPi
                val dEl = el - baseEl

                // 位置映射：指向偏离中立位多少角度，光标就离开起点多少像素。
                // 与转动快慢、保持时间无关；手停光标即停，指回原处光标回到原点。
                var tx = dAz * pxPerRad
                var ty = -dEl * pxPerRad
                if (invertX) tx = -tx
                if (invertY) ty = -ty

                // 自适应低通：按指向变化幅度动态调跟随强度，大幅降抖动但不牺牲速度。
                //  - 静止 / 机身微抖：偏差小 → alpha 低(≈0.18) → 强平滑，抖动被滤掉；
                //  - 快速大幅移动：偏差大 → alpha 高(≈0.86) → 几乎无延迟跟手，速度不降。
                val devX = tx - smoothTx
                val devY = ty - smoothTy
                val dev = kotlin.math.hypot(devX, devY)
                val alpha = (0.18f + (dev / 80f).coerceIn(0f, 1f) * 0.68f).coerceAtMost(0.86f)
                smoothTx += devX * alpha
                smoothTy += devY * alpha

                var dx = smoothTx - lastTx
                var dy = smoothTy - lastTy
                // 单帧限幅：姿态突变时也不让指针瞬移
                dx = dx.coerceIn(-90f, 90f)
                dy = dy.coerceIn(-90f, 90f)
                // 微动死区：亚像素级残留抖动（肉眼不可见）直接丢弃，不累积也不发送，
                // 避免它在 carry 里攒够 1px 后变成一次可见跳动；不影响正常移动速度。
                if (abs(dx) < 0.35f && abs(dy) < 0.35f) {
                    dx = 0f
                    dy = 0f
                }
                lastTx += dx
                lastTy += dy

                // 三种互斥状态：
                //  pending=1 长按待拖 → 抖动抵消、大范围转动进入左键拖动
                //  guard=1    点击保护窗口 → 灵敏度降到 10%，双击第二下 / 右键仍近似落在原点
                //  否则       正常跟随头部指向
                val pending = if (airHold.armed && !airHold.dragging) 1 else 0
                if (pending != wasPending) {
                    accX = 0f
                    accY = 0f
                }
                wasPending = pending
                if (pending == 0) {
                    accX = 0f
                    accY = 0f
                }
                // 保护窗口由 HidRemoteManager 统一维护（墙钟），所有鼠标键入口共用
                val guard = !airHold.dragging && pending == 0 &&
                    HidRemoteManager.isAirClickGuarded()
                // 保护窗口内灵敏度降到 10%（不是锁死）：点按冲击与手抖被压到几乎不动，
                // 双击第二下、右键仍近似落在原点；窗口外恢复 100%，速度不受影响。
                val gain = if (guard) 0.10f else 1f

                carryX += dx * gain
                carryY += dy * gain
                val ix = carryX.toInt()
                val iy = carryY.toInt()
                carryX -= ix
                carryY -= iy
                if (ix != 0 || iy != 0) {
                    if (pending != 0) {
                        // 长按待拖：抖动抵消、大范围转动进入左键拖动，不锁死。
                        if (!airHold.dragging) {
                            accX = accX * 0.82f + ix
                            accY = accY * 0.82f + iy
                            if (abs(accX) + abs(accY) >= 14f) {
                                // 判定这一帧同样不发送，拖动从原点开始；
                                // 下一帧起恢复发送，光标连续跟随。
                                airHold.armed = false
                                airHold.dragging = true
                                airHold.dragButton = HidReportBuilder.MOUSE_LEFT
                                HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
                            }
                        }
                    } else {
                        // 正常跟随 / 保护窗口降灵敏度后的位移，统一发送。
                        HidRemoteManager.sendMouseMove(ix, iy)
                    }
                }
            }

            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, rv, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sm.unregisterListener(listener)
        }
    }
}
