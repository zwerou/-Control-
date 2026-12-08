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

/** 竖屏自由画布：所有元素按页面里保存的归一化坐标摆放。 */
@Composable
internal fun PortraitCanvas(
    page: ControlPage,
    settings: SettingsStore,
    nav: NavActions,
    onTap: () -> Unit,
    airActive: Boolean,
    onAirActiveChange: (Boolean) -> Unit,
    edit: EditSession?,
    cols: Int = PageGrid.COLS,
    rows: Int = PageGrid.ROWS,
    itemRotation: Float = 0f,
    // 横屏时铺满整个可用区域：行列数、归一化坐标都不变，只是格子按宽高各自计算（不再强制正方形）
    stretch: Boolean = false
) {
    // 全屏画布页：整页脱离 5×10 网格，直接铺满并自由摆放
    if (page.freeform) {
        FreeformCanvas(
            page = page,
            settings = settings,
            nav = nav,
            onTap = onTap,
            airActive = airActive,
            onAirActiveChange = onAirActiveChange,
            edit = edit
        )
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
            // 竖屏：格子取正方形，整张网格居中；横屏（stretch）：格子按屏幕宽高铺满。
            val cellW: Float
            val cellH: Float
            if (stretch) {
                cellW = constraints.maxWidth / cols.toFloat()
                cellH = constraints.maxHeight / rows.toFloat()
            } else {
                val c = minOf(
                    constraints.maxWidth / cols.toFloat(),
                    constraints.maxHeight / rows.toFloat()
                )
                cellW = c
                cellH = c
            }
            val gridW = cellW * cols
            val gridH = cellH * rows
            val originX = (constraints.maxWidth - gridW) / 2f
            val originY = (constraints.maxHeight - gridH) / 2f

            val canvasW = gridW
            val canvasH = gridH
            val canvasWDp = with(LocalDensity.current) { gridW.toDp() }
            val canvasHDp = with(LocalDensity.current) { gridH.toDp() }

            if (edit != null) {
                EditBackdrop(originX, originY, cellW, cellH, cols, rows, Modifier.matchParentSize())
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
                        else "点顶栏铅笔进入编辑，再点「＋」添加",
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
                        contentRotation = itemRotation,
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
internal fun DropHint(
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

/**
 * 画布上的一个元素：绝对定位 + 编辑态拖动。
 *
 * 拖动用 graphicsLayer 平移，不触发重新测量；松手后由手势层把位移折算成新坐标写回数据层，
 * 位置变更才会引起一次真正的布局更新。
 */
@Composable
internal fun ItemHost(
    item: PageItem,
    siblings: List<PageItem>,
    canvasW: Float,
    canvasH: Float,
    canvasWDp: Dp,
    canvasHDp: Dp,
    originX: Float,
    originY: Float,
    contentRotation: Float,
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

    // 所有元素都按网格换算尺寸：宽 1 格 = 1/5 屏宽，高 1 格 = 1/10 屏高。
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
        // 外框位置/大小不动，内容反向补偿外层旋转，使图标与文字在屏幕上保持正立。
        // 外层转了 -90° 后，外框在屏幕上的宽高本身是交换过的，所以内容层也要按交换后的
        // 宽高布局，再转 +90°，净旋转为 0 时才与外框严丝合缝。
        // 必须用 requiredSize：交换后的宽常大于父约束，用 size 会被压小，
        // 表现为组件缩在框中间、上下（或左右）各空一块。
        val outerRotation = LocalCanvasRotation.current
        val rot = if (contentRotation != 0f) contentRotation else -outerRotation
        val contentW = if (rot == 0f) wDp else hDp
        val contentH = if (rot == 0f) hDp else wDp
        val contentWPx = with(density) { contentW.toPx() }
        // 内容层的旋转与外层抵消，净旋转为 0：分隔条等用物理坐标的手势必须按「净角度」换算
        CompositionLocalProvider(
            LocalCanvasRotation provides outerRotation + rot
        ) {
            Box(
                Modifier
                    .requiredSize(contentW, contentH)
                    .graphicsLayer { rotationZ = rot },
                contentAlignment = Alignment.Center
            ) {
        when (item.kind) {
            ItemKind.KEY -> item.action?.let { action ->
                KeyTile(
                    action = action,
                    width = contentW,
                    height = contentH,
                    interactive = !editing,
                    nav = nav,
                    onTap = onTap
                )
            }

            // 方向盘按较窄的一边绘制，始终居中，不会被网格格子拉成椭圆
            ItemKind.DPAD -> DpadSection(
                size = minOf(contentW, contentH),
                interactive = !editing,
                onTap = onTap,
                hatMode = item.mode == 1
            )

            ItemKind.JOYSTICK, ItemKind.JOYSTICK_R,
            ItemKind.STICK_DIR, ItemKind.STICK_WASD -> JoystickSection(
                size = minOf(contentW, contentH),
                interactive = !editing,
                onTap = onTap,
                kind = item.kind
            )

            // 全屏画布是页面形态，不会作为网格元素出现
            ItemKind.FULLCANVAS -> Unit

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

                // 排列始终是「左触控板 · 右滚动条」：横屏只是整块画布转 90°、内容再转回来，
                // 净旋转为 0，视觉左右与竖屏一致，不需要调换顺序。
                //
                // 滚动条的绝对宽度必须和竖屏一致：竖屏内容层宽 = wDp，横屏被换成 hDp，
                // 直接按比例分会让滚动条跟着变粗。这里把「占竖屏宽度的比例」换算成
                // 「占当前内容宽度的比例」再布局，两种方向下滚动条像素宽度就一样了。
                val gapDp = 2.dp
                val gapPx = with(density) { gapDp.toPx() }
                val widthScale = if (wDp.value > 0f) contentW.value / wDp.value else 1f
                val toContentRatio = { s: Float -> 1f - (1f - s) / widthScale }
                val toSplitRatio = { r: Float -> 1f - (1f - r) * widthScale }

                // 触控板至少 2 格、滚动条最多半格。格子边长要按「内容层宽轴」取：
                // 横屏时内容层宽度对应的是竖屏的高度方向，边长是 CELL_H 而不是 CELL_W，
                // 沿用竖屏比例算出来的下限会偏小，能把触控板一路拖到不足 2 格。
                val cellPx = with(density) {
                    val cell = if (outerRotation == 0f) canvasWDp * PageGrid.CELL_W
                    else canvasHDp * PageGrid.CELL_H
                    cell.toPx()
                }
                val minContentRatio = (2f * cellPx / contentWPx).coerceIn(0.05f, 0.92f)
                val maxContentRatio = (1f - 0.5f * cellPx / contentWPx)
                    .coerceIn(minContentRatio, 0.95f)
                // 横屏换算后再夹一次：宁可滚动条窄一点，也不让触控板小于 2 格
                val padWeight = toContentRatio(splitFrac).coerceIn(minContentRatio, maxContentRatio)
                val stripWeight = 1f - padWeight
                // Row 按 weight 分配的是「扣掉间隔后的宽度」，分隔线画在这段间隔的中心。
                // 用整宽乘比例会让线落在实际分界右侧约一个间隔，横竖屏都看得出偏右。
                val padWidthPx = (contentWPx - gapPx).coerceAtLeast(1f) * padWeight
                val dividerPx = padWidthPx + gapPx / 2f

                Box(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxSize()) {
                        TouchpadPanel(
                            modifier = Modifier.weight(padWeight).fillMaxHeight(),
                            settings = settings,
                            onTap = onTap,
                            airActive = airActive,
                            onAirActiveChange = onAirActiveChange,
                            interactive = !editing
                        )
                        Spacer(Modifier.width(gapDp))
                        ScrollStrip(
                            modifier = Modifier.weight(stripWeight).fillMaxHeight(),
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
                                    IntOffset((dividerPx - half).roundToInt(), 0)
                                },
                            startRatio = {
                                if (drag?.splitId == item.id) {
                                    toContentRatio(drag.splitRatio)
                                        .coerceIn(minContentRatio, maxContentRatio)
                                } else padWeight
                            },
                            // 拖动按「扣掉间隔后」的宽度换算，分隔线才会严格跟手
                            widthPx = (contentWPx - gapPx).coerceAtLeast(1f),
                            minRatio = minContentRatio,
                            maxRatio = maxContentRatio,
                            onStart = { drag?.beginSplit(item.id, splitFrac) },
                            onPreview = { drag?.updateSplit(toSplitRatio(it)) },
                            onCommit = {
                                edit!!.onCommitSplit(
                                    item,
                                    toSplitRatio(it).coerceIn(minPad.coerceAtMost(maxPad), maxPad)
                                )
                            },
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

            ItemKind.STATUS -> StatusTile(
                modifier = Modifier.fillMaxSize(),
                pageName = settings.activePage.collectAsState().value.name,
                onTap = onTap
            )
        }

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

        // 方向盘轻点本体是「切换键盘 / 手柄十字键」，详情（更换、删除）由这个小按钮打开。
        if (editing && item.kind == ItemKind.DPAD) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { edit?.onDetail(item) },
                contentAlignment = Alignment.Center
            ) {
                Text("⋯", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 缩放手柄：右下角一枚精致把手，向任意方向拖动都能四向调整大小（同安卓桌面）。
        // 触控区完全落在元素内部，避免探到邻居 Box 上被抢走 DOWN 事件。
        if (edit != null) {
            ResizeGrip(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .resizeHandle(edit, item, siblings, canvasW, canvasH, ResizeCorner.BR)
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
