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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justl.bluetoothremote.ButtonAction
import com.justl.bluetoothremote.DEFAULT_STICK_KEYS
import com.justl.bluetoothremote.HidRemoteManager
import com.justl.bluetoothremote.ItemKind
import com.justl.bluetoothremote.PageItem
import com.justl.bluetoothremote.isPinnedItem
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
    /** 自由画布：添加按钮 / 组件到画布上 */
    object FreeChild : PickerState
    /** 自由画布里的按钮换功能（按画布子项下标定位，不在 page.items 里） */
    data class FreeAction(val index: Int, val current: ButtonAction?) : PickerState
    /** 自由画布里的按钮详情页（老样式，可更换 / 删除） */
    data class FreeDetail(val index: Int) : PickerState
    /** 按键摇杆的四向键选择：itemId 非空为网格画布，freeIndex >= 0 为画布子项 */
    data class StickKey(
        val itemId: String?,
        val freeIndex: Int,
        val dir: Int,
        val currentCode: Int
    ) : PickerState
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

    // 系统返回键：面板 → 详情/选择面板 → 编辑 → 页面。
    // 必须合成一个 BackHandler：多个 BackHandler 是后注册优先，
    // 按旧写法「退出编辑」会抢在「关闭面板」前面，编辑态里按返回直接退编辑、面板还挂在那儿。
    BackHandler(
        enabled = overlay != 0 || picker != null || editMode != EditMode.OFF || page != Page.Remote
    ) {
        when {
            overlay != 0 -> overlay = 0
            picker != null -> picker = null
            editMode != EditMode.OFF -> exitEdit()
            else -> page = Page.Remote
        }
    }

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
    ) { result ->
        // ACTION_REQUEST_DISCOVERABLE 正常返回时 resultCode 是授予的秒数；
        // 个别机型返回 RESULT_OK(-1)，此时按默认 60 秒处理。取消为 RESULT_CANCELED(0)。
        val granted = result.resultCode
        if (granted == android.app.Activity.RESULT_CANCELED) {
            HidRemoteManager.onDiscoverableDenied()
        } else {
            HidRemoteManager.onDiscoverableGranted(
                if (granted in 1..300) granted else HidRemoteManager.discoverableSeconds
            )
        }
    }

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
                picker = if (currentPage.freeform) PickerState.FreeChild
                else PickerState.Action(null, null)
            },
            onReplaceFree = { index, current ->
                picker = PickerState.FreeAction(index, current)
            },
            onDetailFree = { index ->
                picker = PickerState.FreeDetail(index)
            },
            onReorderKeys = { ids -> settings.reorderKeys(ids) }
        )
    } else null

    BoxWithConstraints(Modifier.fillMaxSize().background(BgBase)) {
        // 与下方遥控器画布用完全相同的横屏判定，供详情页滚动条开关的宽度门槛换算复用。
        // 详情页覆盖层不在画布的旋转 Provider 内，拿不到 LocalCanvasRotation，只能在这里统一算。
        val landscape = maxWidth > maxHeight * 1.12f
        // 顶栏是独立于网格的固定组件：编辑 / 设备 / 设置 / 状态+页面切换。
        // 状态信息通过 CompositionLocal 提供给顶栏状态组件，避免层层透传。
        CompositionLocalProvider(
            LocalRemoteStatus provides RemoteStatusInfo(
                connected = connected,
                statusText = statusText,
                needsRetry = needsRetry,
                onRetry = {
                    if (hidState is HidRemoteManager.HidState.Error) showHidHelp = true
                    else HidRemoteManager.retryRegister()
                }
            )
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // 状态栏已隐藏，只剩底部手势条需要避让。
                    // 左右 / 顶部一律不吃 inset：横屏时挖孔落在屏幕左边，留着 left inset
                    // 会把整条顶栏往右推一截，看起来「没贴到最左边」，画布也少一条。
                    // 挖孔位置由顶栏「页面 / 设备」两段之间的留白避开。
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                    )
            ) {
                when (page) {
                    Page.Remote -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        // 横屏 = 同一套竖屏布局整体逆时针转 90°：顶栏变成左侧竖排一栏，
                        // 画布仍是 5×10、坐标和编辑规则完全不变，只是整块转个方向并铺满屏幕。
                        val rotated = maxWidth > maxHeight * 1.12f
                        val angle = if (rotated) -90f else 0f
                        val canvasW = if (rotated) maxHeight else maxWidth
                        val canvasH = if (rotated) maxWidth else maxHeight
                        CompositionLocalProvider(LocalCanvasRotation provides angle) {
                            // 用 requiredSize 而不是 size：横屏时逻辑画布的「高」比屏幕高得多，
                            // 普通 size 会被父约束裁掉，导致整块缩小躲在中间。
                            Box(
                                Modifier
                                    .requiredSize(canvasW, canvasH)
                                    .align(Alignment.Center)
                                    .graphicsLayer { rotationZ = angle }
                            ) {
                                Column(Modifier.fillMaxSize()) {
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
                                        onAdd = if (editMode != EditMode.OFF) {
                                            {
                                                picker = if (currentPage.freeform) PickerState.FreeChild
                                                else PickerState.Action(null, null)
                                            }
                                        } else null
                                    )
                                    RemoteScreen(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        settings = settings,
                                        onKeyboard = { overlay = 1 },
                                        onShortcuts = { overlay = 2 },
                                        onEdit = {
                                            if (editMode == EditMode.OFF) editMode = EditMode.EDIT else exitEdit()
                                        },
                                        onSwitchPage = { overlay = 3 },
                                        onDevices = { page = Page.Devices },
                                        onSettings = { page = Page.Settings },
                                        airActive = airActive,
                                        onAirActiveChange = { airActive = it },
                                        edit = editSession
                                    )
                                }
                            }
                        }
                    }
                    Page.Devices -> Column(Modifier.fillMaxSize()) {
                        // 返回栏单独占一行，不再浮在内容上方遮挡列表
                        SubPageHeader(title = "设备", onBack = { page = Page.Remote })
                        DevicesScreen(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            onMakeDiscoverable = {
                                discoverLauncher.launch(HidRemoteManager.getDiscoverableIntent())
                            },
                            connected = connected
                        )
                    }
                    Page.Settings -> Column(Modifier.fillMaxSize()) {
                        SubPageHeader(title = "设置", onBack = { page = Page.Remote })
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            SettingsScreen(settings)
                        }
                    }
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
                compatSuspected = (hidState as? HidRemoteManager.HidState.Error)?.compatSuspected == true,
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
                    multiSelectable = ps.itemId == null,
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
                    onPickActions = { ids ->
                        val added = settings.addActions(ids)
                        if (added < ids.size) {
                            Toast.makeText(
                                context,
                                "已添加 $added 个，剩余 ${ids.size - added} 个页面放不下",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        picker = null
                    },
                    onPickWidget = { kind ->
                        if (!settings.addWidget(kind)) {
                            Toast.makeText(
                                context,
                                "放不下：已存在同类组件或页面没有空位",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        picker = null
                    },
                    onDismiss = { picker = null }
                )
            }

            PickerState.FreeChild -> {
                ActionPickerOverlay(
                    title = "添加按钮",
                    current = null,
                    showWidgets = true,
                    multiSelectable = true,
                    // 已经在自由画布里，组件仍可添加
                    onPickAction = { id ->
                        if (!settings.addAction(id)) {
                            Toast.makeText(context, "添加失败，请重试", Toast.LENGTH_SHORT).show()
                        }
                        picker = null
                    },
                    onPickActions = { ids ->
                        val added = settings.addActions(ids)
                        if (added < ids.size) {
                            Toast.makeText(
                                context,
                                "已添加 $added 个，剩余 ${ids.size - added} 个没放下",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        picker = null
                    },
                    onPickWidget = { kind ->
                        if (!settings.appendFreeChild(kind)) {
                            Toast.makeText(context, "添加失败，请重试", Toast.LENGTH_SHORT).show()
                        }
                        picker = null
                    },
                    onDismiss = { picker = null }
                )
            }

            is PickerState.FreeAction -> {
                ActionPickerOverlay(
                    title = "更换功能",
                    current = ps.current,
                    showWidgets = false,
                    onPickAction = { id ->
                        settings.setFreeChildAction(ps.index, id)
                        picker = null
                    },
                    onPickWidget = {},
                    onDismiss = { picker = null }
                )
            }

            is PickerState.StickKey -> {
                ActionPickerOverlay(
                    title = "绑定" + listOf("上", "左", "下", "右")[ps.dir] + "方向按键",
                    current = ButtonAction.entries.firstOrNull {
                        it.hidKey == ps.currentCode && it.mod == 0
                    },
                    showWidgets = false,
                    onPickAction = { id ->
                        val action = ButtonAction.fromId(id)
                        if (action == null || action.hidKey == 0) {
                            Toast.makeText(context, "只能绑定键盘按键", Toast.LENGTH_SHORT).show()
                        } else {
                            if (ps.itemId != null) {
                                settings.setStickKey(ps.itemId, ps.dir, action.hidKey)
                            } else {
                                settings.setFreeChildStickKey(ps.freeIndex, ps.dir, action.hidKey)
                            }
                            picker = null
                        }
                    },
                    onPickWidget = {},
                    onDismiss = { picker = null }
                )
            }

            is PickerState.FreeDetail -> {
                val child = currentPage.freeChildren.getOrNull(ps.index)
                if (child == null) {
                    LaunchedEffect(ps.index) { picker = null }
                } else {
                    // 画布里的按钮不在 page.items 里，构造一个临时 PageItem 给详情页用
                    val temp = PageItem(
                        id = "free_${ps.index}",
                        kind = child.kind,
                        action = child.action,
                        cx = child.x,
                        cy = child.y,
                        w = child.w,
                        h = child.h,
                        mode = child.mode,
                        stickKeys = child.stickKeys,
                        showScroll = child.showScroll
                    )
                    ItemDetailOverlay(
                        item = temp,
                        onReplace = { picker = PickerState.FreeAction(ps.index, child.action) },
                        onRemove = {
                            settings.removeFreeChild(ps.index)
                            picker = null
                        },
                        onDismiss = { picker = null },
                        freeLayout = true,
                        onEditStickKey = if (child.kind == ItemKind.STICK_DIR) {
                            { dir ->
                                picker = PickerState.StickKey(
                                    itemId = null,
                                    freeIndex = ps.index,
                                    dir = dir,
                                    currentCode = child.stickKeys.getOrElse(dir) { DEFAULT_STICK_KEYS[dir] }
                                )
                            }
                        } else null,
                        onToggleScroll = if (child.kind == ItemKind.TOUCHPAD) {
                            { show ->
                                if (show && !com.justl.bluetoothremote.CanvasChild.canShowScroll(child.w, child.h, true, landscape)) {
                                    Toast.makeText(context, "触控板宽度需超过 5 格才能开启滚动条", Toast.LENGTH_SHORT).show()
                                } else settings.setFreeChildShowScroll(ps.index, show, landscape)
                            }
                        } else null
                    )
                }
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
                        onDismiss = { picker = null },
                        pinned = isPinnedItem(item),
                        onEditStickKey = if (item.kind == ItemKind.STICK_DIR) {
                            { dir ->
                                picker = PickerState.StickKey(
                                    itemId = item.id,
                                    freeIndex = -1,
                                    dir = dir,
                                    currentCode = item.stickKeys.getOrElse(dir) { DEFAULT_STICK_KEYS[dir] }
                                )
                            }
                        } else null,
                        onToggleScroll = if (item.kind == ItemKind.TOUCHPAD) {
                            { show ->
                                if (show && !com.justl.bluetoothremote.CanvasChild.canShowScroll(item.w, item.h, false, landscape)) {
                                    Toast.makeText(context, "触控板宽度需超过 2.5 格才能开启滚动条", Toast.LENGTH_SHORT).show()
                                } else settings.setItemShowScroll(item.id, show, landscape)
                            }
                        } else null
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
    // 横屏时外层整块转了 -90°，顶栏按钮内容反向补偿，保持图标与文字正立
    val rotation = -LocalCanvasRotation.current
    Row(
        Modifier
            .fillMaxWidth()
            // 顶部只留 4dp：状态栏已隐藏，之前那截留白纯粹浪费画布高度
            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (page != Page.Remote) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(AppIcons.ArrowBack, "返回", tint = TextPrimary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(6.dp))
        }

        if (page == Page.Remote) {
            // 左半边：页面 / 编辑 / 添加（顺序按使用频率从外到内：先切页，再进编辑，最后才是添加）
            HeaderPageTile(pageName = pageName, onSwitch = onSwitch, rotation = rotation)
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(
                icon = if (editMode == EditMode.OFF) Icons.Default.Edit else AppIcons.Check,
                desc = if (editMode == EditMode.OFF) "编辑布局" else "完成编辑",
                active = editMode != EditMode.OFF,
                tint = if (editMode != EditMode.OFF) OnlineGreen else null,
                rotation = rotation,
                onClick = onEdit
            )
            if (onAdd != null) {
                Spacer(Modifier.width(8.dp))
                HeaderAddButton(onAdd, rotation = rotation)
            }

            // 中间留给前置摄像头（挖孔在屏幕水平正中），左边页面、右边设备分开放
            Spacer(Modifier.weight(1f))

            // 右半边：设备 / 设置
            HeaderDeviceTile(
                connected = connected,
                statusText = statusText,
                onClick = onDevices
            )
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(Icons.Default.Settings, "设置", rotation = rotation, onClick = onSettings)
        }
    }
}

/** 顶栏的页面名按钮：显示当前页面名，点击打开页面切换面板。 */
@Composable
private fun HeaderPageTile(pageName: String, onSwitch: () -> Unit, rotation: Float = 0f) {
    val outerW = 64.dp
    val outerH = 38.dp
    Row(
        Modifier
            .width(outerW)
            .height(outerH)
            // 用带形状的 background 代替 clip：横屏内容要超出按钮外框铺开，不能被裁掉
            .background(BgSurface2, RoundedCornerShape(10.dp))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
            .clickable(onClick = onSwitch),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 横屏：外框不变，内容按交换后的尺寸布局后旋转 90°，视觉上图标与文字变成竖排
        Box(
            Modifier
                // requiredSize：横屏内容交换后高度超过按钮外框，用 size 会被父约束压小
                .requiredSize(
                    if (rotation == 0f) outerW else outerH,
                    if (rotation == 0f) outerH else outerW
                )
                .graphicsLayer { rotationZ = rotation },
            contentAlignment = Alignment.Center
        ) {
            if (rotation == 0f) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 外框固定 64×38 不改：只收缩图标与间距，把宽度让给页面名——
                    // 4 个汉字约 44dp，此前文字上限 36dp 会被截成省略号。
                    Icon(AppIcons.GridView, "切换页面", tint = Accent, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(
                        pageName, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 50.dp)
                    )
                }
            } else {
                // 横屏：按钮外框位置不变，内容改成竖排——图标在上，页面名逐字往下排，不截断
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Icon(AppIcons.GridView, "切换页面", tint = Accent, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        verticalLabel(pageName, 4),
                        color = Accent, fontSize = 10.sp, lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 5, overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

/**
 * 顶栏的设备按钮：蓝牙图标 + 连接圆点 + 当前设备名。
 * 圆点绿色 = 已连接、灰色 = 未连接；点它进入设备页配对 / 重连。
 *
 * 横屏不做任何特殊处理：保持竖屏这套布局，跟着外层整块转 -90°，
 * 竖屏的「从左往右」到横屏自然就是「从下往上」，按钮也不会撑出左栏。
 */
@Composable
private fun HeaderDeviceTile(
    connected: Boolean,
    statusText: String,
    onClick: () -> Unit
) {
    val dotColor = if (connected) OnlineGreen else TextTertiary
    Row(
        Modifier
            .width(112.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface2)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            AppIcons.Bluetooth, "设备",
            tint = if (connected) Accent else TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(5.dp))
        Text(
            statusText,
            color = if (connected) TextPrimary else TextSecondary,
            fontSize = 11.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 74.dp)
        )
    }
}

/**
 * 横屏竖排文字：把字符串拆成逐字换行，配合内容已转正的按钮，视觉上就是汉字竖排。
 * 超过 [maxChars] 个字符时截断，避免把窄按钮撑破。
 */
private fun verticalLabel(text: String, maxChars: Int): String {
    val t = text.trim().replace("...", "…")
    if (t.isEmpty()) return t
    val cut = if (t.length > maxChars) t.take(maxChars - 1) + "…" else t
    return cut.map { it.toString() }.joinToString("\n")
}

/** 设备 / 设置页的顶部返回栏：独立一行，把内容整体下移，避免遮挡第一项。 */
@Composable
private fun SubPageHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(AppIcons.ArrowBack, "返回", tint = TextPrimary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(4.dp))
        Text(
            title,
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HeaderAddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rotation: Float = 0f
) {
    Box(
        modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.16f))
            .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.Add, "添加元素",
            tint = Accent,
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer { rotationZ = rotation }
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    desc: String,
    active: Boolean = false,
    tint: Color? = null,
    rotation: Float = 0f,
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
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer { rotationZ = rotation }
        )
    }
}

/** HID 注册失败说明：列出常见原因，疑似鸿蒙兼容环境时把兼容环境置顶。 */
@Composable
private fun HidHelpDialog(
    compatSuspected: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("HID 注册失败", color = TextPrimary) },
        text = {
            Column {
                if (compatSuspected) {
                    Text(
                        "检测到本应用运行在鸿蒙兼容环境（卓易通 / 出境易）中。",
                        color = DangerRed, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                    Text(
                        "这类容器通常无法注册蓝牙 HID（把手机模拟成键盘 / 鼠标），重试也无法解决。请改用原生安卓设备，或等待兼容层适配。",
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
