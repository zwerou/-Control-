package com.example.bluetoothremote.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ===== 深空配色：低饱和深底 + 电光蓝强调，层次分明 =====
val BgBase = Color(0xFF07090D)          // 最底：深空黑
val BgSurface = Color(0xFF10141C)       // 卡片
val BgSurface2 = Color(0xFF171C27)      // 次级表面 / 按键
val BgElevated = Color(0xFF222938)      // 高层 / 描边
val BgButton = Color(0xFF1C2230)        // 按钮

val TextPrimary = Color(0xFFEDF1FA)
val TextSecondary = Color(0xFF8B94A9)
val TextTertiary = Color(0xFF5A6275)

val OnlineGreen = Color(0xFF3DDC97)
val DangerRed = Color(0xFFFF6B6B)

// 强调色
val Accent = Color(0xFF6D8BFF)          // 电光蓝
val AccentDeep = Color(0xFF4A6AE8)
val AccentAlt = Color(0xFF9B7BFF)       // 紫（渐变尾）

// 渐变
val AccentGradient = Brush.linearGradient(listOf(Accent, AccentAlt))
val DpadGradient = Brush.verticalGradient(
    listOf(Color(0xFF232B3D), Color(0xFF141924))
)
