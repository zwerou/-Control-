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

internal class ResizeBox(val left: Float, val top: Float, val w: Float, val h: Float)

/** 缩放角：拖哪个角，就固定对面的角。 */
internal enum class ResizeCorner { TL, TR, BL, BR }

/**
 * 四角缩放：用镜像变换把「上 / 左」方向的角都翻成右下角，
 * 复用 [resizeBox] 那套已验证的锚点 / 邻居 / 吸附约束，再把结果镜像回来。
 *
 * 水平镜像 x' = 1 - x（左列角），垂直镜像 y' = 1 - y（上行角）；
 * 镜像后「向外拖」= 镜像空间里的「向右下拖」，位移相应取反。
 */
internal fun resizeBoxAtCorner(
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
internal fun maxColsFrom(left: Float): Int =
    (((1f - left) / PageGrid.CELL_W) + 0.02f).toInt().coerceIn(1, PageGrid.COLS)

internal fun maxRowsFrom(top: Float): Int =
    (((1f - top) / PageGrid.CELL_H) + 0.02f).toInt().coerceIn(1, PageGrid.ROWS)

internal fun resizeBox(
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
    // 音量条只要求「容积 ≥ 3 格」而不按当前形态锁方向：横条(3×1)与竖条(1×3)可以
    // 直接沿对角线拖动互相切换，中途允许 2×1 这类临时小尺寸，松手时再补足到 3 格。
    val minCols = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 3
        else -> if (item.kind.isStick) 2 else 1
    }
    val minRows = when (item.kind) {
        ItemKind.DPAD -> 2
        ItemKind.TOUCHPAD -> 2
        else -> if (item.kind.isStick) 2 else 1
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

    // 松手时取整吸附。以「当前预览尺寸离哪一格更近」为准，位移方向只在
    // 正中间那一小段（0.35~0.65 格）作辅助判断。
    // 旧实现完全按整段手势的累计位移方向决定进位/退位：手已经拖到 2.9 格，
    // 但后半段轻微回拖让累计位移变成负数，就会被 floor 成 2 格——
    // 表现就是「明明停在 3×2，松手却吸成 2×2」。
    if (snap) {
        fun snapAxis(v: Float, d: Float, lo: Int): Float {
            val base = floor(v)
            val frac = v - base
            val n = when {
                frac >= 0.65f -> base + 1f      // 已明显进入下一格，直接进位
                frac <= 0.35f -> base           // 明显不足一格，退回
                d >= 0f -> base + 1f            // 正中间才看拖动方向
                else -> base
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
            // 音量条：容积至少 3 格才能摆下「− / 静音 / +」。
            // 拖动中允许 2×1 / 1×2 过渡，松手时先沿较长边补到 3 格；
            // 那个方向空间不够（贴着画布边缘）就换另一个方向，保证最终一定放得下。
            if (item.kind == ItemKind.VOLUME && c * r < 3f) {
                if (c >= r) {
                    c = minOf(3f, gridMaxCols)
                    if (c * r < 3f) r = minOf(3f, gridMaxRows)
                } else {
                    r = minOf(3f, gridMaxRows)
                    if (c * r < 3f) c = minOf(3f, gridMaxCols)
                }
            }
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
        // 放不下就退回原尺寸，不再额外 floor 出一个更小的尺寸。
        // 旧实现失败时会 floor 到更小的格子，导致「拖 3×3 结果变成 2×2」这种
        // 和手指位置完全无关的结果。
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
internal fun Modifier.splitHandle(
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
internal fun Modifier.resizeHandle(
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
    val rotation = LocalCanvasRotation.current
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
                    val (dx, dy) = rotateDelta(ev.rawX - gesture.startX, ev.rawY - gesture.startY, rotation)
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
                    val (dx, dy) = rotateDelta(ev.rawX - gesture.startX, ev.rawY - gesture.startY, rotation)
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
internal class ResizeGesture {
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
internal fun ResizeGrip(modifier: Modifier = Modifier) {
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
internal fun ResizeHandleArrow(corner: ResizeCorner, tint: Color = Accent) {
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

