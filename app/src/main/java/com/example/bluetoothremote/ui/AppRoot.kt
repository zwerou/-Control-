package com.example.bluetoothremote.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.bluetoothremote.HidRemoteManager
import com.example.bluetoothremote.SettingsStore
import com.example.bluetoothremote.ui.theme.*

private enum class Page(val title: String) {
    Remote("遥控器"), Devices("设备"), Settings("设置")
}

/** 极简三页结构：遥控器 / 设备 / 设置。 */
@Composable
fun AppRoot(settings: SettingsStore) {
    var page by remember { mutableStateOf(Page.Remote) }
    // 悬浮面板：0 无 / 1 键盘 / 2 快捷键。作为应用内覆盖层绘制，不依赖对话框窗口尺寸。
    var overlay by remember { mutableIntStateOf(0) }
    // 飞鼠开关提升到页面根：横竖屏切换会重建整棵布局树，留在触控板里会被重置为"关"
    var airActive by rememberSaveable { mutableStateOf(false) }
    val hidState by HidRemoteManager.state.collectAsState()

    // 系统返回键：先收起悬浮面板，再回到遥控器，最后才退出
    BackHandler(enabled = overlay != 0) { overlay = 0 }
    BackHandler(enabled = page != Page.Remote) { page = Page.Remote }

    // 退到后台 / 页面销毁时释放所有按住状态，避免电脑端鼠标键盘"卡住"
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) HidRemoteManager.releaseAll()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            HidRemoteManager.releaseAll()
        }
    }

    val connected = hidState is HidRemoteManager.HidState.Connected
    val statusText = when (val s = hidState) {
        is HidRemoteManager.HidState.Connected -> s.deviceName
        is HidRemoteManager.HidState.Registering -> "初始化中…"
        is HidRemoteManager.HidState.Registered -> "等待连接"
        is HidRemoteManager.HidState.Error -> s.message
        else -> "未就绪"
    }
    val needsRetry = hidState is HidRemoteManager.HidState.Idle ||
            hidState is HidRemoteManager.HidState.Error

    val discoverLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    Box(Modifier.fillMaxSize().background(BgBase)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            AppHeader(
                page = page,
                connected = connected,
                statusText = statusText,
                needsRetry = needsRetry,
                onRetry = { HidRemoteManager.retryRegister() },
                onBack = { page = Page.Remote }
            )

            Box(Modifier.fillMaxSize().weight(1f)) {
                when (page) {
                    Page.Remote -> RemoteScreen(
                        modifier = Modifier.fillMaxSize(),
                        settings = settings,
                        onDevices = { page = Page.Devices },
                        onSettings = { page = Page.Settings },
                        onKeyboard = { overlay = 1 },
                        onShortcuts = { overlay = 2 },
                        airActive = airActive,
                        onAirActiveChange = { airActive = it }
                    )
                    Page.Devices -> DevicesScreen(
                        modifier = Modifier.fillMaxSize(),
                        onMakeDiscoverable = {
                            discoverLauncher.launch(HidRemoteManager.getDiscoverableIntent())
                        },
                        connected = connected
                    )
                    Page.Settings -> SettingsScreen(settings)
                }
            }
        }

        // 覆盖层放在安全区之外的最外层：遮罩能盖住状态栏，面板自身再按 safeDrawing 约束
        if (overlay == 1) FloatingKeyboardPanel(settings) { overlay = 0 }
        if (overlay == 2) FloatingShortcutPanel(settings) { overlay = 0 }
    }
}

@Composable
private fun AppHeader(
    page: Page,
    connected: Boolean,
    statusText: String,
    needsRetry: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = 18.dp, end = 6.dp,
                top = if (landscape) 3.dp else 12.dp,
                bottom = if (landscape) 3.dp else 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (page != Page.Remote) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(AppIcons.ArrowBack, "返回", tint = TextPrimary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(6.dp))
        }

        if (landscape) {
            // 横屏把标题与连接状态并到一行，省下的高度全部留给遥控区
            Text(
                if (page == Page.Remote) "掌控" else page.title,
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(14.dp))
            StatusLine(connected, statusText, needsRetry, onRetry, Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    if (page == Page.Remote) "掌控" else page.title,
                    color = TextPrimary,
                    fontSize = if (page != Page.Remote) 18.sp else 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                StatusLine(connected, statusText, needsRetry, onRetry)
            }
        }
    }
}

/** 连接状态：小圆点 + 设备名/提示 + 重试入口。 */
@Composable
private fun StatusLine(
    connected: Boolean,
    statusText: String,
    needsRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(7.dp)
                .background(if (connected) OnlineGreen else TextTertiary, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            statusText, color = if (connected) OnlineGreen else TextSecondary,
            fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        if (needsRetry) {
            Spacer(Modifier.width(8.dp))
            Text(
                "重试", color = Accent, fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onRetry() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
