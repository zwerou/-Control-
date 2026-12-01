package com.example.bluetoothremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import com.example.bluetoothremote.ButtonAction
import com.example.bluetoothremote.ControlPage
import com.example.bluetoothremote.ItemKind
import com.example.bluetoothremote.PageItem
import com.example.bluetoothremote.PickerGroup
import com.example.bluetoothremote.PressMode
import com.example.bluetoothremote.SettingsStore
import com.example.bluetoothremote.ui.theme.*
import kotlin.math.roundToInt

/**
 * 页面面板：切换 / 新建 / 删除页面。
 * 页面以卡片网格平铺，点一下就切过去并收起面板；当前页的操作（恢复默认 / 删除）放在最下方。
 * 布局的编辑（长按拖动、增删按钮）在遥控器界面完成，不在这里。
 */
@Composable
fun PageMenuOverlay(
    settings: SettingsStore,
    onDismiss: () -> Unit
) {
    val pages by settings.pages.collectAsState()
    val activeId by settings.activePageId.collectAsState()
    val page by settings.activePage.collectAsState()
    var showNewDialog by remember { mutableStateOf(false) }

    fun switchTo(id: String) {
        settings.setActivePage(id)
        onDismiss()
    }

    OverlayScaffold(onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            PanelHeader("页面", onDismiss)

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
            ) {
                // ===== 页面卡片：两列网格，末尾一张「新建」 =====
                val total = pages.size + 1
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (start in 0 until total step 2) {
                        val count = minOf(2, total - start)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (i in start until start + count) {
                                val p = pages.getOrNull(i)
                                if (p == null) {
                                    NewPageCard(Modifier.weight(1f)) { showNewDialog = true }
                                } else {
                                    PageCard(
                                        page = p,
                                        active = p.id == activeId,
                                        modifier = Modifier.weight(1f)
                                    ) { switchTo(p.id) }
                                }
                            }
                            if (count == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // ===== 当前页操作 =====
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "当前：${page.name}",
                            color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            "${page.items.count { it.kind == ItemKind.KEY }} 个按键 · " +
                                "${page.items.count { it.kind != ItemKind.KEY }} 个组件",
                            color = TextTertiary, fontSize = 11.sp
                        )
                    }
                    Text(
                        "恢复默认", color = TextSecondary, fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgSurface2)
                            .clickable { settings.resetPage(page.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    if (page.preset == ControlPage.Preset.CUSTOM) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "删除", color = DangerRed, fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BgSurface2)
                                .clickable { settings.deletePage(page.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    "点卡片直接切换页面；新建页面是一张空白画布，用顶栏「＋」添加按键和组件。",
                    color = TextTertiary, fontSize = 11.sp, lineHeight = 16.sp
                )
            }
        }

        if (showNewDialog) {
            NewPageDialog(
                onConfirm = { name ->
                    settings.addPage(name)
                    showNewDialog = false
                    onDismiss()
                },
                onDismiss = { showNewDialog = false }
            )
        }
    }
}

/** 页面卡片：名称 + 元素统计 + 当前页标记。 */
@Composable
private fun PageCard(
    page: ControlPage,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Accent.copy(alpha = 0.14f) else BgSurface2)
            .border(
                1.dp,
                if (active) Accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                page.name,
                color = if (active) Accent else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (active) {
                Icon(AppIcons.Check, null, tint = Accent, modifier = Modifier.size(14.dp))
            }
        }
        Text(
            "${page.items.count { it.kind == ItemKind.KEY }} 键 · " +
                "${page.items.count { it.kind != ItemKind.KEY }} 组件",
            color = TextTertiary,
            fontSize = 10.sp
        )
    }
}

/** 新建页面入口，与页面卡片同尺寸。 */
@Composable
private fun NewPageCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(BgSurface2.copy(alpha = 0.45f))
            .border(1.dp, Accent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Add, null, tint = Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(4.dp))
        Text("新建页面", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

// ==================== 功能 / 组件选择 ====================

/**
 * 功能选择面板。
 *
 * 左侧是始终可见的分类栏，右侧只放当前分类的键帽；顶部可以搜索，
 * 键名、功能、组合键都能直接命中，不用记分类也不用横向翻页。
 */
@Composable
fun ActionPickerOverlay(
    title: String,
    current: ButtonAction?,
    showWidgets: Boolean,
    onPickAction: (String) -> Unit,
    onPickWidget: (ItemKind) -> Unit,
    onDismiss: () -> Unit
) {
    var help by remember { mutableStateOf<HelpInfo?>(null) }
    var query by remember { mutableStateOf("") }

    val widgetTab = "组件"
    val tabs = remember(showWidgets) {
        buildList {
            if (showWidgets) add(widgetTab)
            ButtonAction.PICKER_GROUPS.forEach { add(it.title) }
        }
    }
    var tab by remember(showWidgets) { mutableStateOf(tabs.first()) }

    // 搜索按分类顺序展开（常用在前），同一条目只出现一次
    val allActions = remember {
        buildList {
            ButtonAction.PICKER_GROUPS.forEach { addAll(it.actions) }
            addAll(ButtonAction.entries)
        }.distinct()
    }
    val results = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else allActions.filter {
            it.label.contains(q, true) || it.hint.contains(q, true) ||
                it.keyFace.contains(q, true) || it.id.contains(q, true) ||
                it.name.contains(q, true)
        }
    }
    val searching = query.isNotBlank()

    Box(Modifier.fillMaxSize()) {
        OverlayScaffold(onDismiss) {
            Column(Modifier.fillMaxWidth()) {
                PanelHeader(title, onDismiss)

                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    // ===== 左：分类栏，一眼能看到全部分类 =====
                    Column(
                        Modifier
                            .width(90.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 6.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        tabs.forEach { name ->
                            CategoryRailItem(
                                label = name,
                                selected = !searching && name == tab
                            ) {
                                query = ""
                                tab = name
                            }
                        }
                    }

                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.05f))
                    )

                    // ===== 右：搜索 + 当前分类 =====
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 10.dp, end = 12.dp)
                    ) {
                        SearchField(query) { query = it }
                        Spacer(Modifier.height(8.dp))

                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 14.dp)
                        ) {
                            when {
                                searching -> {
                                    if (results.isEmpty()) {
                                        EmptySearch(query)
                                    } else {
                                        Text(
                                            "找到 ${results.size} 个按键",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                        Spacer(Modifier.height(7.dp))
                                        ActionGrid(
                                            group = PickerGroup("", results, cols = 2),
                                            current = current,
                                            showHint = true,
                                            onPick = onPickAction,
                                            onHelp = { help = actionHelp(it) }
                                        )
                                    }
                                }

                                tab == widgetTab -> WidgetGrid(
                                    onPick = onPickWidget,
                                    onHelp = { help = widgetHelp(it, it.label) }
                                )

                                else -> {
                                    val group = ButtonAction.PICKER_GROUPS.firstOrNull { it.title == tab }
                                    if (group != null) {
                                        ActionGrid(
                                            group = group,
                                            current = current,
                                            onPick = onPickAction,
                                            onHelp = { help = actionHelp(it) }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Text(
                                "点一下直接添加 · 长按查看功能说明",
                                color = TextTertiary, fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        help?.let { info -> HelpOverlay(info) { help = null } }
    }
}

/** 左侧分类项：选中时左侧亮一条主色竖线，背景淡淡铺一层。 */
@Composable
private fun CategoryRailItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .padding(start = 2.dp)
                .width(3.dp)
                .height(15.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) Accent else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            color = if (selected) Accent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 搜索框：输入即时过滤，右侧「✕」一键清空。 */
@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
        cursorBrush = SolidColor(Accent),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgSurface2)
                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("搜索按键 / 组合键", color = TextTertiary, fontSize = 12.sp)
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    Text(
                        "✕",
                        color = TextTertiary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable { onValueChange("") }
                            .padding(7.dp)
                    )
                }
            }
        }
    )
}

/** 搜索无结果。 */
@Composable
private fun EmptySearch(query: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("没有找到「$query」", color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "可以试试键名（F5）、功能（复制）或组合键（Ctrl）",
            color = TextTertiary, fontSize = 11.sp, textAlign = TextAlign.Center
        )
    }
}

/** 当前分类的按键网格：标题 + 数量，下面按 cols 平铺。 */
@Composable
private fun ActionGrid(
    group: PickerGroup,
    current: ButtonAction?,
    showHint: Boolean = false,
    onPick: (String) -> Unit,
    onHelp: (ButtonAction) -> Unit
) {
    if (group.title.isNotBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(group.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Text("${group.actions.size} 个", color = TextTertiary, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
    }

    val gap = if (group.compact) 6.dp else 8.dp
    group.actions.chunked(group.cols).forEach { row ->
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            row.forEach { a ->
                ActionChip(
                    action = a,
                    active = a == current,
                    compact = group.compact,
                    subtitle = if (showHint) a.hint.ifBlank { a.keyFace } else "",
                    modifier = Modifier.weight(1f),
                    onLongClick = { onHelp(a) }
                ) { onPick(a.id) }
            }
            if (row.size < group.cols) {
                Spacer(Modifier.weight((group.cols - row.size).toFloat()))
            }
        }
        Spacer(Modifier.height(if (group.compact) 5.dp else 7.dp))
    }
}

/** 组件分类：方向盘 / 触控板 / 音量条三个卡片。 */
@Composable
private fun WidgetGrid(onPick: (ItemKind) -> Unit, onHelp: (ItemKind) -> Unit) {
    Text("组件", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ItemKind.DPAD to "方向盘",
            ItemKind.TOUCHPAD to "触控板",
            ItemKind.VOLUME to "音量条"
        ).forEach { (kind, label) ->
            WidgetChip(
                label, kind, Modifier.weight(1f),
                onClick = onPick,
                onLongClick = { onHelp(kind) }
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "同类组件每页只放一个，会自动找空位落座；长按卡片查看用法。",
        color = TextTertiary, fontSize = 11.sp, lineHeight = 16.sp
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WidgetChip(
    label: String,
    kind: ItemKind,
    modifier: Modifier,
    onClick: (ItemKind) -> Unit,
    onLongClick: () -> Unit = {}
) {
    Column(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface2)
            .border(1.dp, Accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = { onClick(kind) },
                onLongClick = onLongClick
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("组件", color = TextTertiary, fontSize = 9.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionChip(
    action: ButtonAction,
    active: Boolean,
    compact: Boolean = false,
    subtitle: String = "",
    modifier: Modifier,
    onLongClick: () -> Unit,
    onClick: () -> Unit
) {
    val icon: ImageVector? = actionIcon(action.icon)
    // 符号键 / 键名键以 keyFace 为主，其余用功能名
    val face = action.keyFace.ifBlank { actionGlyph(action) }
    Column(
        modifier
            .height(if (compact) 44.dp else 58.dp)
            .clip(RoundedCornerShape(if (compact) 9.dp else 11.dp))
            .background(if (active) Accent.copy(alpha = 0.16f) else BgSurface2)
            .border(
                1.dp,
                if (active) Accent else Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(if (compact) 9.dp else 11.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 2.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(if (compact) 15.dp else 17.dp))
        }
        Text(
            face,
            color = Accent,
            fontSize = if (compact) 15.sp else 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        // 普通键帽补一行说明：分类里是功能名，搜索结果是组合键 / 键名
        val sub = subtitle.ifBlank { if (action.label != face) action.label else "" }
        if (!compact && sub.isNotBlank() && sub != face) {
            Spacer(Modifier.height(2.dp))
            Text(
                sub,
                color = TextSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ==================== 公共外壳 ====================

/** 长按查看的说明内容。 */
private data class HelpInfo(
    val title: String,
    val subtitle: String,
    val body: String,
    val press: String = ""
)

private fun actionHelp(a: ButtonAction) = HelpInfo(
    title = a.label,
    subtitle = actionGroup(a),
    body = actionDescription(a),
    press = actionPressText(a)
)

private fun widgetHelp(kind: ItemKind, title: String) = HelpInfo(
    title = title,
    subtitle = "组件",
    body = widgetDescription(kind)
)

/** 说明浮层：盖在选择面板上，点空白或「知道了」关闭。 */
@Composable
private fun HelpOverlay(info: HelpInfo, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(horizontal = 26.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(BgSurface)
                .border(1.dp, Accent.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    info.title,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(info.subtitle, color = TextTertiary, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(info.body, color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
            if (info.press.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text("触发方式 · ${info.press}", color = TextTertiary, fontSize = 11.sp)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "知道了",
                color = BgBase,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Accent)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun OverlayScaffold(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f))
                .clickable { onDismiss() }
        )
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(12.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = (maxHeight - 24.dp).coerceAtLeast(200.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(BgSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            ) {
                content()
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(
            "关闭", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onDismiss() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun Label(title: String) {
    Text(title, color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun NewPageDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgSurface,
        title = { Text("新建页面", color = TextPrimary) },
        text = {
            Column {
                Text("新建一张空白画布，不复制当前页面；创建后点顶栏「＋」添加按键和组件。", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("页面名称", fontSize = 12.sp) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = TextPrimary)
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onConfirm(name.trim()) }) {
                Text("创建", color = Accent)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) }
        }
    )
}

// ==================== 单击元素的二级菜单 ====================

/**
 * 编辑态单击元素后弹出的二级菜单，行为对齐桌面图标的长按菜单：
 * 贴着元素下方（放不下就翻到上方），列出更换功能 / 移除 / 详情说明。
 */
@Composable
internal fun EditItemMenu(
    item: PageItem,
    canvasW: Float,
    canvasH: Float,
    originX: Float,
    originY: Float,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onDetail: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val menuW = 182.dp
    val menuH = 172.dp
    val gap = 8.dp
    val margin = 8.dp
    val dismissSource = remember { MutableInteractionSource() }

    val hFrac = item.h
    val itemBottomPx = originY + (item.cy + hFrac / 2f) * canvasH
    val itemTopPx = originY + (item.cy - hFrac / 2f) * canvasH

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .matchParentSize()
                .clickable(interactionSource = dismissSource, indication = null) { onDismiss() }
        )
        Column(
            Modifier
                .offset {
                    val wPx = with(density) { menuW.toPx() }
                    val hPx = with(density) { menuH.toPx() }
                    val gapPx = with(density) { gap.toPx() }
                    val marginPx = with(density) { margin.toPx() }
                    val left = (originX + item.cx * canvasW - wPx / 2f)
                        .coerceIn(
                            originX + marginPx,
                            (originX + canvasW - wPx - marginPx).coerceAtLeast(originX + marginPx)
                        )
                    var top = itemBottomPx + gapPx
                    if (top + hPx > originY + canvasH - marginPx) {
                        top = (itemTopPx - hPx - gapPx).coerceAtLeast(originY + marginPx)
                    }
                    IntOffset(left.roundToInt(), top.roundToInt())
                }
                .width(menuW)
                .zIndex(300f)
                .clip(RoundedCornerShape(14.dp))
                .background(BgSurface)
                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
                .padding(vertical = 4.dp)
        ) {
            val action = item.action
            val icon = action?.let { actionIcon(it.icon) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(icon, null, tint = Accent, modifier = Modifier.size(15.dp))
                } else if (action != null) {
                    Text(actionGlyph(action), color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(AppIcons.Dashboard, null, tint = Accent, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    action?.label ?: item.kind.label,
                    color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text("当前", color = TextTertiary, fontSize = 9.sp)
            }
            Divider()
            if (item.kind == ItemKind.KEY) {
                MenuAction(AppIcons.SwitchWindow, "更换功能") { onDismiss(); onReplace() }
            }
            MenuAction(AppIcons.DeleteOutline, "移除", DangerRed) { onDismiss(); onRemove() }
            MenuAction(AppIcons.HelpOutline, "详情说明") { onDismiss(); onDetail() }
        }
    }
}

@Composable
private fun MenuAction(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, null,
            tint = if (tint == TextPrimary) TextSecondary else tint,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = tint, fontSize = 12.sp)
    }
}

// ==================== 详情说明 ====================

/** 元素详情：这个按钮到底做什么、怎么触发、走哪条 HID 通道。 */
@Composable
internal fun ItemDetailOverlay(
    item: PageItem,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val action = item.action
    OverlayScaffold(onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            PanelHeader(if (action != null) "按钮详情" else "组件详情", onDismiss)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = action?.let { actionIcon(it.icon) }
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Accent.copy(alpha = 0.14f))
                            .border(1.dp, Accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (icon != null) {
                            Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
                        } else if (action != null) {
                            Text(
                                actionGlyph(action), color = Accent,
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(AppIcons.Dashboard, null, tint = Accent, modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            action?.label ?: item.kind.label,
                            color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (action != null) actionGroup(action) else "组件",
                            color = TextTertiary, fontSize = 11.sp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    if (action != null) actionDescription(action) else widgetDescription(item.kind),
                    color = TextSecondary, fontSize = 13.sp, lineHeight = 20.sp
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoChip(
                        if (action != null) actionPressText(action) else "拖动可移动"
                    )
                    InfoChip(
                        if (action != null) actionChannel(action)
                        else "${colsOf(item.w)}×${rowsOf(item.h)} 格"
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (action != null) {
                        DetailButton("更换功能", Accent, Modifier.weight(1f), onReplace)
                    }
                    DetailButton("移除", DangerRed, Modifier.weight(1f), onRemove)
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "提示：编辑态长按按钮可拖动换位置，拖动右下角标记可改大小（按键和方向盘按格子等比缩放），移动和缩放都会自动对齐网格。",
                    color = TextTertiary, fontSize = 11.sp, lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun InfoChip(label: String) {
    Text(
        label,
        color = Accent.copy(alpha = 0.9f),
        fontSize = 11.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Accent.copy(alpha = 0.10f))
            .border(1.dp, Accent.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp)
    )
}

@Composable
private fun DetailButton(label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** 功能所属分组，用于详情页的副标题。 */
private fun actionGroup(a: ButtonAction): String =
    ButtonAction.PICKER_GROUPS.firstOrNull { it.title != "常用" && it.actions.contains(a) }?.title
        ?: ButtonAction.PICKER_GROUPS.firstOrNull { it.actions.contains(a) }?.title
        ?: "其他"

/** 触发方式。 */
private fun actionPressText(a: ButtonAction): String = when (a.press) {
    PressMode.CLICK -> "单击触发一次"
    PressMode.REPEAT -> "按住连续触发"
    PressMode.HOLD -> "按住保持按下"
}

/** 发送通道，帮助用户判断会不会被目标设备识别。 */
private fun actionChannel(a: ButtonAction): String = when (a) {
    ButtonAction.ANDROID_BACK, ButtonAction.ANDROID_HOME, ButtonAction.ANDROID_TASKS,
    ButtonAction.VOL_UP, ButtonAction.MUTE, ButtonAction.VOL_DOWN,
    ButtonAction.PLAY_PAUSE, ButtonAction.PREV_TRACK, ButtonAction.NEXT_TRACK,
    ButtonAction.STOP ->
        "消费者控制通道"

    ButtonAction.SHORTCUTS, ButtonAction.KEYBOARD -> "仅本机操作"
    ButtonAction.SWITCH_WIN, ButtonAction.DESKTOP, ButtonAction.BACK,
    ButtonAction.FORWARD, ButtonAction.START ->
        "键盘组合键"
    else -> if (a.mod != 0) "键盘组合键" else "键盘通道"
}

/** 每个功能的实际作用，写清楚"按下去会发生什么"。 */
private fun actionDescription(a: ButtonAction): String = when (a) {
    ButtonAction.ESC -> "发送 Esc 键：退出全屏、关闭弹窗、取消当前操作。"
    ButtonAction.F11 -> "发送 F11：在浏览器和资源管理器中切换全屏显示。"
    ButtonAction.F5 -> "发送 F5：刷新网页，或在 PowerPoint 中开始放映。"
    ButtonAction.TAB -> "发送 Tab：在输入框与可点击控件之间切换焦点。"
    ButtonAction.ENTER -> "发送回车键：确认输入、打开选中项、PPT 下一张。"
    ButtonAction.SPACE -> "发送空格：翻页，或在多数播放器中播放 / 暂停。"
    ButtonAction.BACKSPACE -> "发送退格并保持按住：连续删除光标前一个字符。"
    ButtonAction.DEL -> "发送 Delete 并保持按住：连续删除光标后的内容。"
    ButtonAction.PAGE_UP -> "发送 PageUp：演示文稿回到上一张幻灯片。"
    ButtonAction.PAGE_DOWN -> "发送 PageDown：演示文稿翻到下一张幻灯片。"
    ButtonAction.BLACK_SCREEN -> "发送 B 键：PowerPoint 放映时切换黑屏 / 恢复。"
    ButtonAction.PLAY_PAUSE -> "发送播放 / 暂停媒体键，控制音乐和视频。"
    ButtonAction.PREV_TRACK -> "发送上一曲媒体键。"
    ButtonAction.NEXT_TRACK -> "发送下一曲媒体键。"
    ButtonAction.VOL_UP -> "发送音量加，按住会连续调大。"
    ButtonAction.MUTE -> "发送静音键：切换目标设备的静音状态。"
    ButtonAction.VOL_DOWN -> "发送音量减，按住会连续调小。"
    ButtonAction.SWITCH_WIN -> "发送 Alt+Tab：在打开的应用窗口之间切换。"
    ButtonAction.DESKTOP -> "发送 Win+D：显示桌面，再次按下恢复窗口。"
    ButtonAction.BACK -> "发送 Alt+←：浏览器、资源管理器后退一步。"
    ButtonAction.START -> "发送 Win 键：打开开始菜单。"
    ButtonAction.ANDROID_BACK -> "发送安卓返回键（AC Back）：返回上一级，适合遥控电视、盒子。"
    ButtonAction.ANDROID_HOME -> "发送安卓主页键（AC Home）：直接回到主屏幕。"
    ButtonAction.ANDROID_TASKS -> "发送安卓最近任务键：打开多任务 / 最近应用列表。"
    ButtonAction.LEFT_CLICK -> "发送鼠标左键单击，用于选中、打开、点击。"
    ButtonAction.MIDDLE_CLICK -> "发送鼠标中键单击，常用于关闭标签页、打开新窗口。"
    ButtonAction.RIGHT_CLICK -> "发送鼠标右键单击，弹出上下文菜单。"
    ButtonAction.SCROLL_UP -> "鼠标滚轮向上滚动，按住会持续滚动。"
    ButtonAction.SCROLL_DOWN -> "鼠标滚轮向下滚动，按住会持续滚动。"
    ButtonAction.SHORTCUTS -> "打开 App 内的快捷键面板，不会向电脑发送任何按键。"
    ButtonAction.KEYBOARD -> "打开 App 内的悬浮键盘，不会向电脑发送任何按键。"
    ButtonAction.STOP -> "发送停止媒体键：停止当前播放。"
    ButtonAction.FORWARD -> "发送 Alt+→：浏览器、资源管理器前进一步。"
    ButtonAction.INSERT -> "发送 Insert：切换插入 / 覆盖输入模式。"
    ButtonAction.HOME_KEY -> "发送 Home：回到行首或列表顶部。"
    ButtonAction.END_KEY -> "发送 End：跳到行尾或列表底部。"
    ButtonAction.ARROW_UP -> "发送 ↑：光标上移一行、列表上移一项。"
    ButtonAction.ARROW_DOWN -> "发送 ↓：光标下移一行、列表下移一项。"
    ButtonAction.ARROW_LEFT -> "发送 ←：光标左移一格。"
    ButtonAction.ARROW_RIGHT -> "发送 →：光标右移一格。"
    ButtonAction.CAPS_LOCK -> "发送 CapsLock：切换大小写锁定。"
    ButtonAction.PRINT_SCREEN -> "发送 PrtSc：截取整个屏幕（部分系统需配合 Win 键）。"
    // 字母 / 数字 / 符号 / F 键 / 组合键共用一条说明，避免给 60 多个键逐个写分支
    else -> when {
        a.hidKey != 0 && a.mod != 0 -> "发送组合键 ${a.hint}：${a.label}。"
        a.hidKey != 0 -> "发送 ${a.keyFace.ifBlank { a.label }} 键。"
        else -> a.label
    }
}

private fun widgetDescription(kind: ItemKind): String = when (kind) {
    ItemKind.DPAD -> "四向方向盘加中心确认键：滑动方向键移动焦点或光标，中心键相当于回车。长按方向键会连续触发。"
    ItemKind.TOUCHPAD -> "触控板：单指滑动移动光标，轻点为左键，长按后可拖动窗口，双指滑动滚动页面。右侧自带一条滚动条，编辑态拖动中间的分隔线可以调整两者宽度（触控板至少 2 格、滚动条至少半格）。鼠标左/中/右键是独立按键，可从「＋ → 鼠标」添加，默认模板已摆在触控板下方。"
    ItemKind.SCROLL -> "独立滚动条（旧版组件）：上下滑动发送滚轮信号。新版已并入触控板，一般无需单独添加。"
    ItemKind.VOLUME -> "音量条：音量加、静音、音量减三个按键，按住音量键连续调整。"
    ItemKind.KEY -> "功能按键。"
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
}
