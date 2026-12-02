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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
                editing = edit != null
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
 * 横屏三栏：左栏音量 + 方向盘，中栏按键网格，右栏触控板。
 *
 * 横屏的自由坐标会被压扁导致按钮互相压叠，所以这里只读取页面"有哪些组件、哪些按键"，
 * 位置由横屏自己重排。竖屏才是自由拖动的主场。
 */
@Composable
private fun LandscapeRemote(
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    editing: Boolean
) {
    val keys = page.items.filter { it.kind == ItemKind.KEY }.mapNotNull { it.action }
    val hasDpad = page.items.any { it.kind == ItemKind.DPAD }
    val hasTouchpad = page.items.any { it.kind == ItemKind.TOUCHPAD }
    val hasVolume = page.items.any { it.kind == ItemKind.VOLUME }
    val hasScroll = page.items.any { it.kind == ItemKind.SCROLL }
    val interactive = !editing

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp)
    ) {
        val dpadSize = minOf(
            (maxHeight - 92.dp).coerceIn(96.dp, 240.dp),
            (maxWidth * 0.24f).coerceIn(96.dp, 240.dp)
        )
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasDpad || hasVolume) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (hasVolume) VolumeBar(Modifier.fillMaxWidth(), onTap, interactive)
                    if (hasVolume && hasDpad) Spacer(Modifier.height(8.dp))
                    if (hasDpad) DpadSection(size = dpadSize, interactive = interactive, onTap = onTap)
                }
            }
            if (keys.isNotEmpty()) {
                LandscapeKeyGrid(
                    keys = keys,
                    interactive = interactive,
                    nav = nav,
                    onTap = onTap,
                    modifier = Modifier.width(198.dp).fillMaxHeight()
                )
            }
            if (hasTouchpad) {
                // 横屏同样保留触控板右侧的滚动条，比例沿用竖屏里的分隔设置
                val pad = page.items.first { it.kind == ItemKind.TOUCHPAD }
                val padShare = pad.split.coerceIn(0.65f, 0.88f)
                val scrollSpeed by settings.scrollSpeed.collectAsState()
                val naturalScroll by settings.naturalScroll.collectAsState()
                val scrollHaptic by settings.scrollHaptic.collectAsState()
                Row(Modifier.weight(1.5f).fillMaxHeight()) {
                    TouchpadPanel(
                        modifier = Modifier.weight(padShare).fillMaxHeight(),
                        settings = settings,
                        onTap = onTap,
                        airActive = airActive,
                        onAirActiveChange = onAirActiveChange,
                        interactive = interactive
                    )
                    Spacer(Modifier.width(6.dp))
                    ScrollStrip(
                        modifier = Modifier.weight(1f - padShare).fillMaxHeight(),
                        scrollSpeed = scrollSpeed,
                        naturalScroll = naturalScroll,
                        hapticEnabled = scrollHaptic,
                        interactive = interactive
                    )
                }
            } else if (hasScroll) {
                val scrollSpeed by settings.scrollSpeed.collectAsState()
                val naturalScroll by settings.naturalScroll.collectAsState()
                val scrollHaptic by settings.scrollHaptic.collectAsState()
                ScrollStrip(
                    modifier = Modifier.width(64.dp).fillMaxHeight(),
                    scrollSpeed = scrollSpeed,
                    naturalScroll = naturalScroll,
                    hapticEnabled = scrollHaptic,
                    interactive = interactive
                )
            }
        }
        if (editing) {
            Text(
                "横屏为紧凑布局 · 竖屏可自由拖动",
                color = Accent, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/** 横屏按键网格：4 列，行高均分，放得下就放大、放不下就自动换行。 */
@Composable
private fun LandscapeKeyGrid(
    keys: List<ButtonAction>,
    interactive: Boolean,
    nav: NavActions,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cols = 4
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        keys.chunked(cols).forEach { row ->
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { action ->
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        KeyTile(
                            action = action,
                            width = 44.dp,
                            interactive = interactive,
                            nav = nav,
                            onTap = onTap
                        )
                    }
                }
                val missing = cols - row.size
                if (missing > 0) {
                    Spacer(Modifier.weight(missing.toFloat()))
                }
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

    Box(
        Modifier
            .offset { IntOffset((leftPx + dx).roundToInt(), (topPx + dy).roundToInt()) }
            .size(wDp, hDp)
            .zIndex(if (dragging || resizing) 100f else 0f)
            .graphicsLayer {
                scaleX = if (dragging) 1.07f else 1f
                scaleY = if (dragging) 1.07f else 1f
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
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .offset {
                                    val half = 10.dp.toPx()
                                    IntOffset((wPx * splitFrac - half).roundToInt(), 0)
                                }
                                .width(20.dp)
                                .fillMaxHeight()
                                .splitHandle(edit!!, item, wPx, canvasW / PageGrid.COLS),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .width(2.dp)
                                    .background(Accent.copy(alpha = 0.8f))
                            )
                            // 中间的拖动小握把
                            Box(
                                Modifier
                                    .size(width = 6.dp, height = 34.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Accent)
                            )
                        }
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

            ItemKind.VOLUME -> VolumeBar(
                modifier = Modifier.fillMaxSize(),
                onTap = onTap,
                interactive = !editing,
                vertical = true
            )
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

        // 四角缩放手柄：只画一枚朝外的小箭头，紧贴边角、四方向都能拖。
        // 触控区缩小并往角外偏，把中心留给「轻点本体打开详情」。
        if (editing) {
            val handles = listOf(
                Triple(Alignment.TopStart, ResizeCorner.TL, IntOffset(-5, -5)),
                Triple(Alignment.TopEnd, ResizeCorner.TR, IntOffset(5, -5)),
                Triple(Alignment.BottomStart, ResizeCorner.BL, IntOffset(-5, 5)),
                Triple(Alignment.BottomEnd, ResizeCorner.BR, IntOffset(5, 5))
            )
            handles.forEach { (align, c, off) ->
                Box(
                    Modifier
                        .align(align)
                        .offset { off }
                        .size(24.dp)
                        .resizeHandle(edit!!, item, siblings, canvasW, canvasH, c),
                    contentAlignment = Alignment.Center
                ) {
                    ResizeHandleArrow(c)
                }
            }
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

    // 各类组件的最小尺寸：方向盘 2×2，触控板整体至少 3×2（内部再保证触控板 2 格、滚动条半格），
    // 音量条至少 1×3（竖条太短不好按）
    val minCols = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 3
        else -> 1
    }
    val minRows = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 2
        ItemKind.VOLUME -> 3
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
        cols = (curCols + dCols).coerceAtLeast(minCols.toFloat()).coerceAtMost(gridMaxCols)
        rows = (curRows + dRows).coerceAtLeast(minRows.toFloat()).coerceAtMost(gridMaxRows)
        val (c2, r2) = limitGrow(cols, rows)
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
@Composable
private fun ResizeHandleArrow(corner: ResizeCorner) {
    val sx = if (corner == ResizeCorner.TL || corner == ResizeCorner.BL) -1f else 1f
    val sy = if (corner == ResizeCorner.TL || corner == ResizeCorner.TR) -1f else 1f
    Canvas(Modifier.size(16.dp)) {
        val stroke = 1.8.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val arm = size.width * 0.30f
        // 箭头顶点朝角外，两条臂往中心收
        val tipX = cx + sx * arm
        val tipY = cy + sy * arm
        drawLine(Accent, Offset(cx - sx * arm, tipY), Offset(tipX, tipY), stroke)
        drawLine(Accent, Offset(tipX, cy - sy * arm), Offset(tipX, tipY), stroke)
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
        ButtonAction.LEFT_CLICK -> HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_LEFT)
        ButtonAction.MIDDLE_CLICK -> HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_MIDDLE)
        ButtonAction.RIGHT_CLICK -> HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_RIGHT)
        ButtonAction.SCROLL_UP -> HidRemoteManager.sendScroll2(1, 0)
        ButtonAction.SCROLL_DOWN -> HidRemoteManager.sendScroll2(-1, 0)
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
    // 独立鼠标左键：改为「按住」语义，短按即一次点击，长按则按住左键不放，
    // 配合触控板/飞鼠移动即可拖动，松手释放。原先 CLICK 模式只发单击，长按无反应。
    action == ButtonAction.LEFT_CLICK -> this.holdPress(
        onDown = {
            onTap()
            HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
        },
        onUp = { HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false) }
    )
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
 * dragging 防止重复按左键；armed 表示长按已触发、正在等待判断是否拖动。
 */
private class AirHoldState {
    /** 长按已触发、等待拖动判定（飞鼠下由传感器据此冻结光标并判大范围转动）。 */
    @Volatile var armed = false
    /** 双击第二下已按下、等待拖动判定（与 armed 互斥，用于飞鼠下双击左键拖动）。 */
    @Volatile var doublePending = false
    @Volatile var dragging = false
    /** 当前拖动按住的鼠标键（0 表示未按下）。长按/飞鼠=右键，双击=左键。 */
    @Volatile var dragButton = 0

    /** 统一释放本次拖动按住的键并复位，避免各处释放错键或残留。 */
    fun releaseButton() {
        val b = dragButton
        dragButton = 0
        dragging = false
        armed = false
        doublePending = false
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
    var lastTapAt by remember { mutableLongStateOf(0L) }
    // 惯性滑行任务：新手势按下时立即终止
    var flingJob by remember { mutableStateOf<Job?>(null) }
    // 拖动收尾时按键的释放被推迟到滑行结束，这里记录"还欠一次松开"的键（0=无）
    var flingPendingReleaseButton by remember { mutableIntStateOf(0) }
    val gestureScope = rememberCoroutineScope()

    /**
     * 惯性滑行：按松手瞬间的速度继续移动光标，每 16ms 衰减一次。
     * releaseButton != 0 时（拖动结束）滑行期间保持该键按下，等惯性走完再松开；
     * 传实际按下的键（长按/飞鼠=右键，双击=左键），保证释放的键与按下的键一致。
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
            airHold.releaseButton()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            airHold.armed = false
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
                    val dragSlop = 3.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val downPos = down.position
                        // 每个新手势都从零累计位移：否则上一次点击残留的小数像素
                        // 会在本次解冻后第一帧一次性发出，导致拖动起点偏移、快慢不一。
                        carryX = 0f
                        carryY = 0f
                        // 新手势立刻接管，终止上一段惯性滑行
                        flingJob?.cancel()
                        flingJob = null
                        airHold.armed = false
                        // 兜底：上一手势若因竞态残留了按住的拖动键，先释放（按实际按下的键）
                        airHold.releaseButton()
                        if (flingPendingReleaseButton != 0) {
                            HidRemoteManager.sendMouseButton(flingPendingReleaseButton, false)
                            flingPendingReleaseButton = 0
                        }
                        val doubleTap = System.currentTimeMillis() - lastTapAt < 420L
                        // 双击第二下：通知传感器进入「双击待拖」状态，用左键拖动；
                        // 与长按互斥，避免左键拖动后 longJob 到点又触发长按右键。
                        if (doubleTap) airHold.doublePending = true
                        var moved = false
                        var maxPointers = 1
                        var armed = false
                        // 上一次点击在 420ms 内，本次可能是双击的第二下。
                        // 但不能因此跳过长按判定：长按任务照常创建，只有手指移动
                        // 超过 dragSlop 才转成「双击后拖动」。否则「点一下再按住」
                        // 会被双击窗口吞掉，表现为长按一次正常、下一次没反应。
                        var maybeDouble = doubleTap
                        var dragging = false
                        // 双击第二下是否已在「按下瞬间」提前按下左键（仅非飞鼠）。
                        // 触控板双击拖动：若等滑动超过阈值才按左键，判定延迟会让光标先跑掉、
                        // 起点偏移；改为按下即按左键，位移从第一帧连续跟手，不冻结。
                        // 飞鼠模式双击拖动走传感器路径（原点已验证正常），这里不碰。
                        var doubleLeftHeld = false
                        if (doubleTap && !airMouseActive) {
                            HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, true)
                            doubleLeftHeld = true
                            airHold.dragButton = HidReportBuilder.MOUSE_LEFT
                        }
                        // 判定「进入长按拖动」的那一帧：arm 已被清掉，但这一帧位移也必须冻结，
                        // 否则快速滑动时单帧位移很大，右键按下瞬间光标已经跳出原点。
                        var dragJustStarted = false
                        var velX = 0f
                        var velY = 0f
                        var lastT = System.currentTimeMillis()
                        if (doubleTap) lastTapAt = 0L

                        // 两个来源（手指滑动 / 陀螺仪大范围移动）共用 dragging 标志，
                        // 谁先到谁按下，避免重复按下。
                        // 按键按触发方式区分：长按/飞鼠拖动走右键（用户要求），
                        // 双击第二下拖动走左键（双击拖动按常规左键触发）。
                        fun beginDrag(button: Int) {
                            dragging = true
                            // 进入拖动就终止长按/双击待拖状态：传感器不再冻结光标，
                            // 也避免长按定时器到点后再补一次右键拖动。
                            airHold.armed = false
                            airHold.doublePending = false
                            if (!airHold.dragging) {
                                airHold.dragging = true
                                airHold.dragButton = button
                                HidRemoteManager.sendMouseButton(button, true)
                            }
                        }

                        // 双击第二下不启动长按定时器：否则飞鼠下手指搭着不动，
                        // 320ms 后长按到点会抢走这次按下，变成右键长按而不是双击左键拖动。
                        // 双击待拖（doublePending）与长按（armed）互斥，二者只进一个。
                        var longJob: Job? = if (doubleTap) null else gestureScope.launch {
                            // 阈值略缩短：按得稍快一点也能稳定进入长按，
                            // 避免「差几十毫秒没触发 → 退化成短按 → 记 lastTapAt
                            // → 下一次落进双击窗口」这种交替失效。
                            delay(if (airMouseActive) 320 else 420)
                            // 已经进入左键拖动（双击拖动）就不再触发长按，避免同一次
                            // 手势先按左键拖动、又补一次长按右键。
                            if (dragging || airHold.dragging) return@launch
                            if (!moved && maxPointers == 1) {
                                // 长按只振动并置 armed，是否拖动留到后面判断：
                                // 手指明确滑动，或陀螺仪大范围移动，二者任一才算。
                                armed = true
                                // 一旦进入长按，本次手势就与双击彻底无关，
                                // 避免上一次短按留下的 maybeDouble 干扰松手结果。
                                maybeDouble = false
                                // 长按与双击待拖互斥：清掉双击状态，传感器改走右键长按。
                                airHold.doublePending = false
                                if (airMouseActive) airHold.armed = true
                                onTap()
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
                                // 双击提前按下的左键也要释放，并取消待拖状态
                                if (doubleLeftHeld) {
                                    HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                                    doubleLeftHeld = false
                                    if (airHold.dragButton == HidReportBuilder.MOUSE_LEFT) airHold.dragButton = 0
                                }
                            }

                            if (maxPointers == 1) {
                                val c = ev.changes.firstOrNull { it.pressed } ?: break
                                val dx = c.position.x - c.previousPosition.x
                                val dy = c.position.y - c.previousPosition.y
                                c.consume()
                                val dist = (c.position - downPos).getDistance()
                                if (dist > moveSlop) moved = true
                                val now = System.currentTimeMillis()
                                val dtMs = (now - lastT).coerceIn(4L, 48L)
                                lastT = now
                                velX = velX * 0.55f + (dx / dtMs * 16f) * 0.45f
                                velY = velY * 0.55f + (dy / dtMs * 16f) * 0.45f
                                // 长按后判断「是否真的滑动」必须用与长按一致的容差。
                                // 旧逻辑用 3dp，手指按住时轻微挪动就被判成拖动，
                                // 松手只释放左键，振动和右键随机消失。
                                val startSlop = if (armed) moveSlop else dragSlop
                                if (!dragging && dist > startSlop) {
                                    if (armed) {
                                        // 长按已触发，手指明确滑动 → 右键拖动。
                                        // 光标此刻仍停在手指按下的原点，右键从这里按下，
                                        // 之后的位移才连续计入拖动，起点不会再偏。
                                        longJob?.cancel()
                                        armed = false
                                        dragJustStarted = true
                                        beginDrag(HidReportBuilder.MOUSE_RIGHT)
                                    } else if (maybeDouble) {
                                        // 双击第二下滑动 → 左键已在按下瞬间锁定（见 doubleLeftHeld），
                                        // 这里只标记进入拖动，绝不能重复 sendMouseButton(true)。
                                        longJob?.cancel()
                                        maybeDouble = false
                                        if (doubleLeftHeld) {
                                            // 已在原点按下左键，直接置拖动状态，位移继续跟手
                                            dragging = true
                                            airHold.armed = false
                                            airHold.doublePending = false
                                            if (!airHold.dragging) {
                                                airHold.dragging = true
                                                airHold.dragButton = HidReportBuilder.MOUSE_LEFT
                                            }
                                        } else {
                                            beginDrag(HidReportBuilder.MOUSE_LEFT)
                                        }
                                    }
                                }
                                // 冻结只用于长按（用户认可长按从原点起拖）：
                                //  1) 长按已触发、尚未判定拖动 —— 光标留在原点；
                                //  2) 判定长按拖动的那一帧 —— 该帧位移可能很大，丢弃以保证原点。
                                // 双击拖动不冻结：左键在按下瞬间就锁定，位移从第一帧连续跟手，
                                // 起点恒为按下点，没有「等阈值判定」带来的延迟偏移。
                                if ((armed && !dragging) || dragJustStarted) {
                                    // 冻结，不累加也不发送
                                } else {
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
                                }
                                dragJustStarted = false
                            } else {
                                ev.changes.forEach { it.consume() }
                            }
                        }

                        longJob?.cancel()
                        // 陀螺仪大范围移动也会置 dragging，两个来源统一处理
                        val airDragged = airHold.dragging
                        // 取出本次拖动实际按下的键（长按/飞鼠=右键，双击=左键），
                        // 释放时按同一个键，避免按下左键却松开右键。
                        val dragBtn = airHold.dragButton
                        airHold.armed = false
                        airHold.doublePending = false
                        airHold.dragging = false
                        airHold.dragButton = 0
                        when {
                            dragging || airDragged -> {
                                // 拖动过：松手立即释放按住的键（取消拖动），不另发单击
                                lastTapAt = 0L
                                if (inertiaEnabled && dragging && !airMouseActive) {
                                    // 惯性滑行期间保持该键按下，滑完再释放
                                    startFling(velX, velY, dragBtn)
                                } else if (dragBtn != 0) {
                                    HidRemoteManager.sendMouseButton(dragBtn, false)
                                }
                            }
                            doubleLeftHeld -> {
                                // 双击第二下按下即按了左键，但没进入拖动（纯双击 / 微小移动）：
                                // 松手释放这次按下即构成一次完整单击，不能再用 sendMouseClick 重复按。
                                HidRemoteManager.sendMouseButton(HidReportBuilder.MOUSE_LEFT, false)
                                // 保留双击节奏：这一下算有效单击，供后续可能的连续双击
                                lastTapAt = System.currentTimeMillis()
                            }
                            armed -> {
                                // 长按后手指没滑动、陀螺仪也只是微抖：无条件振动 + 右键。
                                // 与正常触控板完全一致。这里不能再按 maybeDouble 改发左键：
                                // 上一下短按刚记过 lastTapAt 时，连续长按就会隔一次被吞掉
                                // 振动和右键，正是「间隔性失效」的来源。
                                onTap()
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_RIGHT)
                                // 不能把 lastTapAt 记成当前时间：连续两次长按时，
                                // 第二次按下会落进 420ms 双击窗口而被跳过长按。
                                lastTapAt = 0L
                            }
                            maxPointers >= 2 && !moved -> {
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_MIDDLE)
                            }
                            !moved -> {
                                HidRemoteManager.sendMouseClick(HidReportBuilder.MOUSE_LEFT)
                                lastTapAt = System.currentTimeMillis()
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
            if (airMouseActive) "转动手机 → 光标跟随\n长按不动松手 → 右键\n大幅转动 → 按住右键拖动" else hint,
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
    val step = (scrollSpeed / 100f).roundToInt().coerceAtLeast(1)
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

    Row(container, verticalAlignment = Alignment.CenterVertically) {
        VolBtn(
            AppIcons.Remove, "音量−", interactive, repeatable = true,
            onRepeat = { HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN) }
        ) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_VOLUME_DOWN)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.VolumeUp, null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("音量", color = TextSecondary, fontSize = 12.sp)
            }
        }
        VolBtn(AppIcons.VolumeOff, "静音", interactive) {
            onTap(); HidRemoteManager.sendConsumer(HidConstants.CONSUMER_MUTE)
        }
        VolBtn(
            Icons.Default.Add, "音量+", interactive, repeatable = true,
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
        // 上一次的「待拖状态」：0 无 / 1 长按右键 / 2 双击左键。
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

                // 低通只滤传感器噪声，权重偏向当前值以压低延迟
                smoothTx = smoothTx * 0.35f + tx * 0.65f
                smoothTy = smoothTy * 0.35f + ty * 0.65f

                var dx = smoothTx - lastTx
                var dy = smoothTy - lastTy
                // 单帧限幅：姿态突变时也不让指针瞬移
                dx = dx.coerceIn(-90f, 90f)
                dy = dy.coerceIn(-90f, 90f)
                lastTx += dx
                lastTy += dy

                // 待拖状态每帧同步：1=长按右键，2=双击左键，0=无。
                // 两种状态都冻结光标、都靠「大范围净转动」判定进入拖动，
                // 唯一区别是按下的键不同（长按右键 / 双击左键）。
                // 状态刚进入时清零累计，状态消失时也清零，避免上一手势残位移带进来。
                val pending = when {
                    airHold.armed -> 1
                    airHold.doublePending -> 2
                    else -> 0
                }
                if (pending != wasPending) {
                    accX = 0f
                    accY = 0f
                }
                wasPending = pending
                if (pending == 0) {
                    accX = 0f
                    accY = 0f
                }

                carryX += dx
                carryY += dy
                val ix = carryX.toInt()
                val iy = carryY.toInt()
                carryX -= ix
                carryY -= iy
                if (ix != 0 || iy != 0) {
                    if (pending != 0) {
                        // 待拖（长按或双击）：冻结光标位移，让光标留在按下时的原点。
                        // 冻结期间累计带符号位移作为「是否大范围转动」的判据：
                        // 抖动来回抵消且随时间衰减，松手不会误触发拖动。
                        if (!airHold.dragging) {
                            accX = accX * 0.82f + ix
                            accY = accY * 0.82f + iy
                            if (abs(accX) + abs(accY) >= 14f) {
                                // 判定这一帧同样不发送，拖动从原点开始；
                                // 下一帧起恢复发送，光标连续跟随。
                                val button = if (pending == 2)
                                    HidReportBuilder.MOUSE_LEFT else HidReportBuilder.MOUSE_RIGHT
                                airHold.armed = false
                                airHold.doublePending = false
                                airHold.dragging = true
                                airHold.dragButton = button
                                HidRemoteManager.sendMouseButton(button, true)
                            }
                        }
                    } else {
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
