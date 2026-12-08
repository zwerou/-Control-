package com.justl.bluetoothremote.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** 固定深色主题，简洁专注。调色板随防烧屏开关切换，此处在组合期读取以触发刷新。 */
@Composable
fun RemoteTheme(content: @Composable () -> Unit) {
    val darkColors = darkColorScheme(
        primary = Accent,
        onPrimary = Color(0xFF0B0E14),
        primaryContainer = AccentDeep,
        onPrimaryContainer = TextPrimary,
        secondary = AccentAlt,
        onSecondary = Color(0xFF0B0E14),
        background = BgBase,
        onBackground = TextPrimary,
        surface = BgSurface,
        onSurface = TextPrimary,
        surfaceVariant = BgSurface2,
        onSurfaceVariant = TextSecondary,
        outline = BgElevated,
        error = DangerRed
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.setBackgroundDrawable(ColorDrawable(Color(0xFF000000).toArgb()))
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    MaterialTheme(colorScheme = darkColors, content = content)
}
