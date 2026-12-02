package com.example.bluetoothremote.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 精简自绘图标：只包含 material-icons-core 缺失的图标。
 * 使用标准 Material Design path data，避免引入 ~44MB 的 material-icons-extended。
 * 用法与 Icons.Default.X 完全一致：AppIcons.Bluetooth
 */
object AppIcons {

    private fun icon(name: String, pathData: String): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            stroke = null,
            strokeLineWidth = 0f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Butt,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Miter,
            strokeLineMiter = 4f,
            pathFillType = PathFillType.NonZero
        ) {
            parsePathData(pathData, this)
        }
    }.build()

    /**
     * 解析 Material path data。
     * 关键修复：Material 图标使用紧凑写法（如 "M17.71 7.71 L12 2"），命令字母与首个数字
     * 之间没有空格。旧实现按空格切分后得到 "M17.71" 这类 token，匹配不到 "M" 命令，
     * 导致整条路径被忽略——这就是所有自绘图标消失的根因。
     * 这里先把命令字母拆成独立 token，再逐段解析，并支持隐式重复命令。
     */
    private fun parsePathData(data: String, builder: androidx.compose.ui.graphics.vector.PathBuilder) {
        val tokens = data
            .replace(Regex("([A-Za-z])"), " $1 ")   // 命令字母分离：M17.71 -> M 17.71
            .replace(',', ' ')
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return
        var i = 0
        fun num(): Float = tokens[i++].toFloat()
        var cx = 0f; var cy = 0f          // 当前点
        var sx = 0f; var sy = 0f          // 子路径起点
        var cmd = ' '
        fun exec(c: Char) {
            when (c) {
                'M' -> { cx = num(); cy = num(); sx = cx; sy = cy; builder.moveTo(cx, cy) }
                'L' -> { cx = num(); cy = num(); builder.lineTo(cx, cy) }
                'H' -> { cx = num(); builder.lineTo(cx, cy) }
                'V' -> { cy = num(); builder.lineTo(cx, cy) }
                'C' -> {
                    val x1 = num(); val y1 = num(); val x2 = num(); val y2 = num()
                    cx = num(); cy = num(); builder.curveTo(x1, y1, x2, y2, cx, cy)
                }
                'Z', 'z' -> { builder.close(); cx = sx; cy = sy }
            }
        }
        while (i < tokens.size) {
            val t = tokens[i++]
            if (t.length == 1 && t[0].isLetter()) {
                cmd = t[0]
                exec(cmd)
                // 隐式重复命令：M 之后的坐标对视为 L（如 M0 0 10 10）
                if (cmd == 'M') cmd = 'L'
            } else {
                i--                      // 该 token 是上一命令的后续坐标组
                exec(cmd)
            }
        }
    }

    val Bluetooth = icon("Bluetooth",
        "M17.71 7.71 L12 2 L11 2 L11 9.59 L6.41 5 L5 6.41 L10.59 12 L5 17.59 L6.41 19 L11 14.41 L11 22 L12 22 L17.71 16.29 L13 12 L17.71 7.71 Z M13 4.83 L15.88 7.71 L13 10.59 L13 4.83 Z M15.88 16.29 L13 19.17 L13 13.41 L15.88 16.29 Z")
    val Brightness7 = icon("Brightness7",
        "M12 7 C9.24 7 7 9.24 7 12 C7 14.76 9.24 17 12 17 C14.76 17 17 14.76 17 12 C17 9.24 14.76 7 12 7 Z M12 2 L12 4 L12 4 L12 2 Z M12 20 L12 22 L12 22 L12 20 Z M4.93 4.93 L6.34 6.34 L6.34 6.34 L4.93 4.93 Z M17.66 17.66 L19.07 19.07 L19.07 19.07 L17.66 17.66 Z M2 12 L4 12 L4 12 L2 12 Z M20 12 L22 12 L22 12 L20 12 Z M4.93 19.07 L6.34 17.66 L6.34 17.66 L4.93 19.07 Z M17.66 6.34 L19.07 4.93 L19.07 4.93 L17.66 6.34 Z")
    val BrightnessHigh = Brightness7
    val BrightnessLow = icon("BrightnessLow",
        "M12 7 C9.24 7 7 9.24 7 12 C7 14.76 9.24 17 12 17 C14.76 17 17 14.76 17 12 C17 9.24 14.76 7 12 7 Z M12 2 L12 5 L12 5 L12 2 Z M12 19 L12 22 L12 22 L12 19 Z M4.93 4.93 L7.05 7.05 L7.05 7.05 L4.93 4.93 Z M16.95 16.95 L19.07 19.07 L19.07 19.07 L16.95 16.95 Z M2 12 L5 12 L5 12 L2 12 Z M19 12 L22 12 L22 12 L19 12 Z M4.93 19.07 L7.05 16.95 L7.05 16.95 L4.93 19.07 Z M16.95 7.05 L19.07 4.93 L19.07 4.93 L16.95 7.05 Z")
    val Dashboard = icon("Dashboard",
        "M3 3 L11 3 L11 11 L3 11 L3 3 Z M13 3 L21 3 L21 8 L13 8 L13 3 Z M13 10 L21 10 L21 21 L13 21 L13 10 Z M3 13 L11 13 L11 21 L3 21 L3 13 Z")
    val DeleteOutline = icon("DeleteOutline",
        "M6 19 C6 20.1 6.9 21 8 21 L16 21 C17.1 21 18 20.1 18 19 L18 7 L6 7 L6 19 Z M9 9 L15 9 L15 19 L9 19 L9 9 Z M17 4 L14.5 1.5 L13.5 2.5 L16 5 L8 5 L10.5 2.5 L9.5 1.5 L7 4 L4 4 L4 6 L20 6 L20 4 L17 4 Z")
    val ExpandLess = icon("ExpandLess", "M12 8 L6 14 L7.41 15.41 L12 10.83 L16.59 15.41 L18 14 L12 8 Z")
    val ExpandMore = icon("ExpandMore", "M16.59 8.59 L12 13.17 L7.41 8.59 L6 10 L12 16 L18 10 L16.59 8.59 Z")
    /** 闪电：代表"快捷操作"，用于快捷键面板按钮，避免再用 F1 字样造成误导。 */
    val Shortcuts = icon("Shortcuts", "M13 2 L3 14 L11 14 L10 22 L21 9 L13 9 Z")
    val FastForward = icon("FastForward", "M4 18 L12.5 12 L4 6 L4 18 Z M13 18 L21.5 12 L13 6 L13 18 Z")
    val FastRewind = icon("FastRewind", "M11 18 L11 6 L2.5 12 L11 18 Z M20 18 L20 6 L11.5 12 L20 18 Z")
    val Fullscreen = icon("Fullscreen",
        "M7 14 L5 14 L5 19 L10 19 L10 17 L7 17 L7 14 Z M5 10 L7 10 L7 7 L10 7 L10 5 L5 5 L5 10 Z M17 17 L14 17 L14 19 L19 19 L19 14 L17 14 L17 17 Z M17 7 L17 10 L19 10 L19 5 L14 5 L14 7 L17 7 Z")
    val HelpOutline = icon("HelpOutline",
        "M11 18 L13 18 L13 16 L11 16 L11 18 Z M12 2 C6.48 2 2 6.48 2 12 C2 17.52 6.48 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M12 20 C7.59 20 4 16.41 4 12 C4 7.59 7.59 4 12 4 C16.41 4 20 7.59 20 12 C20 16.41 16.41 20 12 20 Z M12 6 C9.79 6 8 7.79 8 10 L10 10 C10 8.9 10.9 8 12 8 C13.1 8 14 8.9 14 10 C14 12 12 12 12 14 L14 14 C14 13 16 12.5 16 10 C16 7.79 14.21 6 12 6 Z")
    val Highlight = icon("Highlight",
        "M6 14 L6 17 L8 17 L16 17 L18 17 L18 14 L6 14 Z M9 3 L7 5 L7 11 L9 13 L9 14 L15 14 L15 13 L17 11 L17 5 L15 3 L9 3 Z M11 20 L13 20 L13 16 L11 16 L11 20 Z")
    val Keyboard = icon("Keyboard",
        "M20 5 L4 5 C2.9 5 2 5.9 2 7 L2 17 C2 18.1 2.9 19 4 19 L20 19 C21.1 19 22 18.1 22 17 L22 7 C22 5.9 21.1 5 20 5 Z M11 8 L13 8 L13 10 L11 10 L11 8 Z M8 8 L10 8 L10 10 L8 10 L8 8 Z M14 15 L10 15 L10 13 L14 13 L14 15 Z M16 8 L18 8 L18 10 L16 10 L16 8 Z M4 8 L6 8 L6 10 L4 10 L4 8 Z M7 15 L5 15 L5 13 L7 13 L7 15 Z M19 15 L17 15 L17 13 L19 13 L19 15 Z M13 11 L11 11 L11 13 L13 13 L13 11 Z")
    val Mouse = icon("Mouse",        "M11 1.07 L11 8.07 L13 8.07 L13 1.07 C13 0.48 12.55 0 12 0 C11.45 0 11 0.48 11 1.07 Z M12 9 C9.24 9 7 11.24 7 14 L7 10 C7 7.24 9.24 5 12 5 C14.76 5 17 7.24 17 10 L17 14 C17 11.24 14.76 9 12 9 Z M12 2 C7.03 2 3 6.03 3 11 L3 13 C3 17.97 7.03 22 12 22 C16.97 22 21 17.97 21 13 L21 11 C21 6.03 16.97 2 12 2 Z M13 15 L13 20.92 C16.78 20.43 19.5 17.42 19.93 13.83 L17 13.83 L17 14 C17 16.21 15.21 18 13 18 L13 15 Z")
    val OpenWith = icon("OpenWith",
        "M12 20 L12 4 L10 4 L10 10 L4 10 L4 12 L10 12 L10 20 L12 20 Z M16.83 7 C15.62 7 14 8.39 14 9.39 C14 10.4 15.25 11.3 15.25 11.3 L13.6 12.9 L16.83 16 L19.42 13.3 L19.42 12.5 C19.42 12.5 20.83 11.4 20.83 9.39 C20.83 8.39 19.21 7 16.83 7 Z")
    val Remove = icon("Remove", "M19 13 L5 13 L5 11 L19 11 L19 13 Z")
    val SkipNext = icon("SkipNext", "M6 18 L14.5 12 L6 6 L6 18 Z M16 6 L18 6 L18 18 L16 18 L16 6 Z")
    val SkipPrevious = icon("SkipPrevious", "M16 6 L16 18 L7.5 12 L16 6 Z M6 6 L8 6 L8 18 L6 18 L6 6 Z")
    /** 页面网格：四等分方块，用于顶栏「切换页面」，与「切换窗口」区分。 */
    val GridView = icon("GridView",
        "M3 3 L10.5 3 L10.5 10.5 L3 10.5 Z M13.5 3 L21 3 L21 10.5 L13.5 10.5 Z M3 13.5 L10.5 13.5 L10.5 21 L3 21 Z M13.5 13.5 L21 13.5 L21 21 L13.5 21 Z")

    /** 播放 / 暂停：左侧实心三角 + 右侧双竖条，一眼能看出是「⏯」。 */
    val PlayPause = icon("PlayPause",
        "M5 5 L5 19 L13 12 Z M15.6 5 L17.6 5 L17.6 19 L15.6 19 Z M19 5 L21 5 L21 19 L19 19 Z")
    /** Windows 徽标：四象限斜切方块，用于"开始"（Win）键，避免与"桌面"的房子图标混淆。 */
    val Windows = icon(
        "Windows",
        "M3 5.6 L10.5 4.55 L10.5 11.4 L3 11.4 Z " +
            "M11.7 4.4 L21 3 L21 11.4 L11.7 11.4 Z " +
            "M3 12.6 L10.5 12.6 L10.5 19.45 L3 18.4 Z " +
            "M11.7 12.6 L21 12.6 L21 21 L11.7 19.6 Z"
    )

    val SwitchWindow = icon("SwitchWindow",
        "M7 7 L17 7 L17 4 L21 8 L17 12 L17 9 L7 9 L7 7 Z M17 15 L7 15 L7 12 L3 16 L7 20 L7 17 L17 17 L17 15 Z")
    val SportsEsports = icon("SportsEsports",
        "M21.58 16.09 L20.79 8.29 C20.66 6.67 19.29 5.5 17.67 5.5 L6.33 5.5 C4.71 5.5 3.34 6.67 3.21 8.29 L2.42 16.09 C2.23 18.28 4.13 20 6.35 20 C7.38 20 8.33 19.59 9 18.89 L10 17.83 L14 17.83 L15 18.89 C15.67 19.59 16.62 20 17.65 20 C19.87 20 21.77 18.28 21.58 16.09 Z M6.5 15 C5.67 15 5 14.33 5 13.5 C5 12.67 5.67 12 6.5 12 C7.33 12 8 12.67 8 13.5 C8 14.33 7.33 15 6.5 15 Z M9.5 12 C8.67 12 8 11.33 8 10.5 C8 9.67 8.67 9 9.5 9 C10.33 9 11 9.67 11 10.5 C11 11.33 10.33 12 9.5 12 Z M14.5 12 C13.67 12 13 11.33 13 10.5 C13 9.67 13.67 9 14.5 9 C15.33 9 16 9.67 16 10.5 C16 11.33 15.33 12 14.5 12 Z M17.5 15 C16.67 15 16 14.33 16 13.5 C16 12.67 16.67 12 17.5 12 C18.33 12 19 12.67 19 13.5 C19 14.33 18.33 15 17.5 15 Z")
    val TextFields = icon("TextFields",
        "M2.5 4 L3.5 7 L8 7 L8 20 L10 20 L10 7 L14.5 7 L15.5 4 L2.5 4 Z M19 20 L21 20 L15 4 L13 4 L19 20 Z")
    val VolumeOff = icon("VolumeOff",
        "M16.5 12 C16.5 10.5 15.5 9.2 14 9.2 L14 11.2 L16.5 14.2 C16.5 13.5 16.5 12.8 16.5 12 Z M19 12 C19 13.4 18.6 14.8 18 16 L19.5 17.5 C20.5 15.8 21 13.9 21 12 C21 7.6 18.1 4 14 4 L14 6 C17 6 19 8.7 19 12 Z M4.27 3 L3 4.27 L7.73 9 L3 9 L3 15 L7 15 L12 20 L12 14.73 L9.27 12 L7 12 L7 9.73 L4.27 3 Z M12 4 L9.91 6.09 L12 8.18 L12 4 Z")
    val VolumeUp = icon("VolumeUp",
        "M3 9 L3 15 L7 15 L12 20 L12 4 L7 9 L3 9 Z M16.5 12 C16.5 10.5 15.5 9.2 14 9.2 L14 14.8 C15.5 14.8 16.5 13.5 16.5 12 Z M14 3.23 L14 5.35 C17 6.19 19 8.86 19 12 C19 15.14 17 17.81 14 18.65 L14 20.77 C18.01 19.82 21 16.28 21 12 C21 7.72 18.01 4.18 14 3.23 Z")
    val KeyboardArrowUp = icon("KeyboardArrowUp", "M7.41 15.41 L12 10.83 L16.59 15.41 L18 14 L12 8 L6 14 L7.41 15.41 Z")
    val KeyboardArrowDown = icon("KeyboardArrowDown", "M16.59 8.59 L12 13.17 L7.41 8.59 L6 10 L12 16 L18 10 L16.59 8.59 Z")
    val KeyboardArrowLeft = icon("KeyboardArrowLeft", "M15.41 16.59 L10.83 12 L15.41 7.41 L14 6 L8 12 L14 18 L15.41 16.59 Z")
    val KeyboardArrowRight = icon("KeyboardArrowRight", "M8.59 7.41 L13.17 12 L8.59 16.59 L10 18 L16 12 L10 6 L8.59 7.41 Z")
    val ArrowBack = icon("ArrowBack", "M20 11 L7.83 11 L13.41 5.41 L12 4 L4 12 L12 20 L13.41 18.59 L7.83 13 L20 13 L20 11 Z")
    val Check = icon("Check", "M9 16.17 L4.83 12 L3.41 13.41 L9 19 L21 7 L19.59 5.59 L9 16.17 Z")
    /** 外链：跳转 GitHub 仓库 / Release 页面。 */
    val OpenInNew = icon("OpenInNew",
        "M19 19 L5 19 L5 5 L12 5 L12 3 L5 3 C3.9 3 3 3.9 3 5 L3 19 C3 20.1 3.9 21 5 21 L19 21 C20.1 21 21 20.1 21 19 L21 12 L19 12 L19 19 Z M14 3 L14 5 L17.59 5 L7.76 14.83 L9.17 16.24 L19 6.41 L19 10 L21 10 L21 3 L14 3 Z")
    /** 刷新：检查 GitHub 上是否有新版本。 */
    val Refresh = icon("Refresh",
        "M17.65 6.35 C16.2 4.9 14.21 4 12 4 C7.58 4 4.01 7.58 4.01 12 C4.01 16.42 7.58 20 12 20 C15.73 20 18.84 17.45 19.73 14 L17.65 14 C16.83 16.33 14.61 18 12 18 C8.69 18 6 15.31 6 12 C6 8.69 8.69 6 12 6 C13.66 6 15.14 6.69 16.22 7.78 L13 11 L20 11 L20 4 L17.65 6.35 Z")
    val Palette = icon("Palette",
        "M12 3 C7.03 3 3 7.03 3 12 C3 16.97 7.03 21 12 21 C12.55 21 13 20.55 13 20 C13 19.68 12.84 19.39 12.58 19.21 C12.22 18.96 12 18.54 12 18.1 C12 17.49 12.5 17 13.1 17 L14 17 C17.87 17 21 13.87 21 9.9 C21 6.02 17.2 3 12 3 Z M6.5 12 C5.67 12 5 11.33 5 10.5 C5 9.67 5.67 9 6.5 9 C7.33 9 8 9.67 8 10.5 C8 11.33 7.33 12 6.5 12 Z M9.5 8 C8.67 8 8 7.33 8 6.5 C8 5.67 8.67 5 9.5 5 C10.33 5 11 5.67 11 6.5 C11 7.33 10.33 8 9.5 8 Z M14.5 8 C13.67 8 13 7.33 13 6.5 C13 5.67 13.67 5 14.5 5 C15.33 5 16 5.67 16 6.5 C16 7.33 15.33 8 14.5 8 Z M17.5 12 C16.67 12 16 11.33 16 10.5 C16 9.67 16.67 9 17.5 9 C18.33 9 19 9.67 19 10.5 C19 11.33 18.33 12 17.5 12 Z")
}
