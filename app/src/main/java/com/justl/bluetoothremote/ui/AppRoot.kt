package com.justl.bluetoothremote.ui

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justl.bluetoothremote.ButtonAction
import com.justl.bluetoothremote.HidRemoteManager
import com.justl.bluetoothremote.SettingsStore
import com.justl.bluetoothremote.ui.theme.*

private enum class Page(val title: String) {
    Remote("遥控器"), Devices("设备"), Settings("设置")
}

/** 编辑态弹出的面板。 */
private sealed interface PickerState {
    /** itemId 为 null 表示「添加」；否则是替换该元素的功能 */
    data class Action(val itemId: String?, val current: ButtonAction?) : PickerState
    /** 点「详情说明」，查看这个按钮到底做什么 */
    data class Detail(val itemId: String) : PickerState
}

/** 极简三页结构：遥控器 / 设备 / 设置。 */
@Composable
fun AppRoot(settings: SettingsStore) {
    var page by remember { mutableStateOf(Page.Remote) }
    // 悬浮面板：0 无 / 1 键盘 / 2 快捷键 / 3 页面模板
    var overlay by remember { mutableIntStateOf(0) }
    // 飞鼠开关提升到页面根：横竖屏切换会重建布局树，留在组件里会被重置
    var airActive by rememberSaveable { mutableStateOf(false) }
    // 布局编辑：关闭 / 编辑
    var editMode by remember { mutableStateOf(EditMode.OFF) }
    var picker by remember { mutableStateOf<PickerState?>(null) }
    // HID 注册失败说明框：点状态栏「重试」时先解释原因，再决定是否重试
    var showHidHelp by remember { mutableStateOf(false) }
    val dragState = remember { DragState() }
    val currentPage by settings.activePage.collectAsState()

    val hidState by HidRemoteManager.state.collectAsState()
    val context = LocalContext.current
    // 横屏三区按列表自动排列、不占竖屏画布坐标，添加时允许超出 5×9 画布空位，
    // 避免「页面没有空位」导致横屏无法继续加按键。
    val configuration = LocalConfiguration.current
    val landscapeAdd = configuration.screenWidthDp > configuration.screenHeightDp * 1.12f

    fun exitEdit() {
        editMode = EditMode.OFF
        picker = null
        dragState.end()
    }

    // 离开遥控器页时结束编辑，避免顶栏入口消失后无法退出
    LaunchedEffect(page) {
        if (page != Page.Remote) exitEdit()
    }

    // 切换页面时收起面板，避免指向上一页的元素
    LaunchedEffect(currentPage.id) {
        picker = null
    }

    // 系统返回键：面板 → 详情/选择面板 → 编辑 → 页面
    BackHandler(enabled = overlay != 0) { overlay = 0 }
    BackHandler(enabled = picker != null) { picker = null }
    BackHandler(enabled = editMode != EditMode.OFF) { exitEdit() }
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

    val editSession = if (editMode != EditMode.OFF) {
        EditSession(
            mode = editMode,
            drag = dragState,
            onReplace = { item ->
                picker = PickerState.Action(item.id, item.action)
            },
            onRemove = { id ->
                editRemoveHaptic(context)
                settings.removeItem(id)
            },
            onDetail = { item ->
                picker = PickerState.Detail(item.id)
            },
            onCommitMove = { item, cx, cy ->
                // 空位直接落；压住别的元素时尝试互换，两边都放不下才弹回原位
                when {
                    settings.canPlace(item.id, cx, cy, item.w, item.h) -> {
                        settings.moveItem(item.id, cx, cy)
                        DropResult.PLACED
                    }
                    settings.swapWithTarget(item.id, cx, cy) -> DropResult.SWAPPED
                    else -> DropResult.BLOCKED
                }
            },
            onCommitResize = { item, cx, cy, w, h -> settings.setItemBox(item.id, cx, cy, w, h) },
            onCommitSplit = { item, split -> settings.setItemSplit(item.id, split) },
            onAdd = {
                picker = PickerState.Action(null, null)
            },
            onReorderKeys = { ids -> settings.reorderKeys(ids) }
        )
    } else null

    Box(Modifier.fillMaxSize().background(BgBase)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            AppHeader(
                page = page,
                pageName = currentPage.name,
                connected = connected,
                statusText = statusText,
                needsRetry = needsRetry,
                editMode = editMode,
                onRetry = {
                    if (hidState is HidRemoteManager.HidState.Error) showHidHelp = true
                    else HidRemoteManager.retryRegister()
                },
                onBack = { page = Page.Remote },
                onSwitch = { overlay = 3 },
                onEdit = {
                    if (editMode == EditMode.OFF) editMode = EditMode.EDIT else exitEdit()
                },
                onDevices = { page = Page.Devices },
                onSettings = { page = Page.Settings },
                // 编辑态在顶栏多一个「＋ 添加」，横屏不提供入口：
                // 横屏按键区是自动重排的，新加的按键回到竖屏会挤成一堆。
                onAdd = if (editMode != EditMode.OFF && !landscapeAdd) {
                    { picker = PickerState.Action(null, null) }
                } else null
            )

            Box(Modifier.fillMaxSize().weight(1f)) {
                when (page) {
                    Page.Remote -> RemoteScreen(
                        modifier = Modifier.fillMaxSize(),
                        settings = settings,
                        onKeyboard = { overlay = 1 },
                        onShortcuts = { overlay = 2 },
                        airActive = airActive,
                        onAirActiveChange = { airActive = it },
                        edit = editSession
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
        if (overlay == 3) PageMenuOverlay(settings) { overlay = 0 }

        // HID 注册失败的原因说明
        if (showHidHelp) {
            HidHelpDialog(
                huaweiSuspected = (hidState as? HidRemoteManager.HidState.Error)?.huaweiSuspected == true,
                onDismiss = { showHidHelp = false },
                onRetry = {
                    showHidHelp = false
                    HidRemoteManager.retryRegister()
                }
            )
        }

        // 功能 / 组件 / 详情面板
        when (val ps = picker) {
            is PickerState.Action -> {
                ActionPickerOverlay(
                    title = if (ps.itemId == null) "添加元素" else "更换功能",
                    current = ps.current,
                    showWidgets = ps.itemId == null,
                    onPickAction = { id ->
                        val itemId = ps.itemId
                        // 统一按竖屏画布规则放置：横屏已不提供添加入口，
                        // 也就不会再把按键塞到没有坐标的空位上。
                        if (itemId != null) {
                            settings.setItemAction(itemId, id)
                        } else if (!settings.addAction(id)) {
                            Toast.makeText(context, "当前页面没有空位了，先移除或缩小其他元素", Toast.LENGTH_SHORT).show()
                        }
                        picker = null
                    },
                    onPickWidget = { kind ->
                        if (!settings.addWidget(kind)) {
                            Toast.makeText(context, "放不下：已存在同类组件或页面没有空位", Toast.LENGTH_SHORT).show()
                        }
                        picker = null
                    },
                    onDismiss = { picker = null }
                )
            }

            is PickerState.Detail -> {
                val item = currentPage.items.find { it.id == ps.itemId }
                if (item == null) {
                    LaunchedEffect(ps.itemId) { picker = null }
                } else {
                    ItemDetailOverlay(
                        item = item,
                        onReplace = { picker = PickerState.Action(item.id, item.action) },
                        onRemove = {
                            settings.removeItem(item.id)
                            picker = null
                        },
                        onDismiss = { picker = null }
                    )
                }
            }

            null -> Unit
        }
    }
}

@Composable
private fun AppHeader(
    page: Page,
    pageName: String,
    connected: Boolean,
    statusText: String,
    needsRetry: Boolean,
    editMode: EditMode,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onAdd: (() -> Unit)? = null
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = 18.dp, end = 10.dp,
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
            Text(
                if (page == Page.Remote) "掌控" else page.title,
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            if (page == Page.Remote) {
                Spacer(Modifier.width(7.dp))
                HeaderPageBadge(pageName)
            }
            Spacer(Modifier.width(12.dp))
            HeaderStatus(
                connected, statusText, needsRetry, editMode, landscape, onRetry,
                Modifier.weight(1f)
            )
        } else {
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (page == Page.Remote) "掌控" else page.title,
                        color = TextPrimary,
                        fontSize = if (page != Page.Remote) 18.sp else 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    // 当前页面名紧跟在「掌控」右边，切换后立即能确认在哪个布局
                    if (page == Page.Remote) {
                        Spacer(Modifier.width(8.dp))
                        // weight(fill = false)：名字短就贴合内容，长则自动省略，不挤压右侧按钮
                        Box(Modifier.weight(1f, fill = false)) {
                            HeaderPageBadge(pageName)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                HeaderStatus(connected, statusText, needsRetry, editMode, landscape, onRetry)
            }
        }

        // 遥控器页的固定入口：编辑态多一个「＋ 添加」，和四个按钮排在同一行
        if (page == Page.Remote) {
            Spacer(Modifier.width(6.dp))
            if (onAdd != null) {
                HeaderAddButton(onAdd)
                Spacer(Modifier.width(8.dp))
            }
            HeaderIconButton(
                icon = if (editMode == EditMode.OFF) Icons.Default.Edit else AppIcons.Check,
                desc = if (editMode == EditMode.OFF) "编辑布局" else "完成编辑",
                active = editMode != EditMode.OFF,
                tint = if (editMode != EditMode.OFF) OnlineGreen else null,
                onClick = onEdit
            )
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(AppIcons.GridView, "切换页面", onClick = onSwitch)
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(AppIcons.Bluetooth, "设备", onClick = onDevices)
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(Icons.Default.Settings, "设置", onClick = onSettings)
        }
    }
}

/** 顶栏里的当前页面名小徽章：跟随「掌控」标题，过长自动省略。 */
@Composable
private fun HeaderPageBadge(name: String) {
    Row(
        Modifier
            .widthIn(max = 104.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Accent.copy(alpha = 0.13f))
            .border(1.dp, Accent.copy(alpha = 0.30f), RoundedCornerShape(7.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(Accent)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            name,
            color = Accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 连接状态 / 编辑提示：编辑态下把状态行换成操作说明，不额外占高度。 */
@Composable
private fun HeaderStatus(
    connected: Boolean,
    statusText: String,
    needsRetry: Boolean,
    editMode: EditMode,
    landscape: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (editMode != EditMode.OFF) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(OnlineGreen, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(
                if (landscape) "横屏为紧凑布局 · 请竖屏编辑"
                else "拖动 · 单击 · 缩放",
                color = OnlineGreen, fontSize = 11.sp, maxLines = 1
            )
        }
    } else {
        StatusLine(connected, statusText, needsRetry, onRetry, modifier)
    }
}

@Composable
private fun HeaderAddButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.16f))
            .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.Add, "添加元素", tint = Accent, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    desc: String,
    active: Boolean = false,
    tint: Color? = null,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) OnlineGreen.copy(alpha = 0.16f) else BgSurface2)
            .border(
                1.dp,
                if (active) OnlineGreen.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, desc,
            tint = tint ?: if (active) Accent else TextSecondary,
            modifier = Modifier.size(19.dp)
        )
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

/** HID 注册失败说明：列出常见原因，疑似华为/鸿蒙设备时把兼容环境置顶。 */
@Composable
private fun HidHelpDialog(
    huaweiSuspected: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("HID 注册失败", color = TextPrimary) },
        text = {
            Column {
                if (huaweiSuspected) {
                    Text(
                        "检测到华为 / 荣耀设备，如果你在鸿蒙系统上通过「卓易通」等兼容环境打开本应用，",
                        color = DangerRed, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                    Text(
                        "这类兼容环境通常无法注册蓝牙 HID（把手机模拟成键盘 / 鼠标）。请改用原生安卓设备，或等待兼容层适配。",
                        color = TextSecondary, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("其他可能原因：", color = TextTertiary, fontSize = 12.sp)
                }
                Text(
                    "• 其他蓝牙鼠标 / 键盘类 App 占用了 HID，退出后重试\n" +
                            "• 蓝牙刚开关或状态异常，关开蓝牙后重试\n" +
                            "• 应用上次未正常退出，重启应用或手机后重试",
                    color = TextSecondary, fontSize = 13.sp
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onRetry) {
                Text("重试注册", color = Accent)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("知道了", color = TextSecondary)
            }
        }
    )
}
