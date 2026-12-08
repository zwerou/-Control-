package com.justl.bluetoothremote.ui

import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justl.bluetoothremote.HidRemoteManager
import com.justl.bluetoothremote.ui.theme.*

@Composable
fun DevicesScreen(
    modifier: Modifier = Modifier,
    onMakeDiscoverable: () -> Unit,
    connected: Boolean
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = object : androidx.lifecycle.DefaultLifecycleObserver {
            // 从系统蓝牙设置回来时刷新：已取消配对的设备会被自动清理掉
            override fun onResume(owner: androidx.lifecycle.LifecycleOwner) { refreshTick++ }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    // 配对成功 / 忘记设备时 HidRemoteManager 会自增版本号：
    // 停在本页时也能立刻看到新设备，不用退出重进。
    val listRevision by HidRemoteManager.deviceListRevision.collectAsState()
    var devices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    LaunchedEffect(refreshTick, listRevision) {
        // 固定按名称排序，避免每次进页顺序乱跳
        devices = HidRemoteManager.pairedDevices
            .sortedBy { it.safeName().lowercase(java.util.Locale.ROOT) }
    }
    // 连接状态可观察：状态变化时重新读取地址，避免标记停留在旧值
    val hidState by HidRemoteManager.state.collectAsState()
    val connectedAddr = remember(hidState) { HidRemoteManager.connectedAddress }
    val message by HidRemoteManager.lastMessage.collectAsState()

    var pendingRemove by remember { mutableStateOf<BluetoothDevice?>(null) }
    pendingRemove?.let { device ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("移除这个设备？", color = TextPrimary, fontSize = 17.sp) },
            text = {
                Text(
                    "「${device.safeName()}」将从本 App 的设备列表移除。\n\n" +
                        "手机系统里的蓝牙配对不受影响；如果以后还想遥控它，需要先在系统设置里取消配对，" +
                        "再从电脑端重新配对连接。",
                    color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    HidRemoteManager.forgetRemoteDevice(device.address)
                    pendingRemove = null
                    refreshTick++
                }) { Text("移除", color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text("取消", color = TextSecondary)
                }
            },
            containerColor = BgSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }

    Column(
        modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())
    ) {
        // 已配对设备无法直接遥控的说明
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Accent.copy(alpha = 0.07f))
                .border(1.dp, Accent.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.HelpOutline, null,
                    tint = Accent, modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("已配对的设备不能直接遥控", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "若目标设备（如电脑）已和本设备（这台手机）配对过，直接连接会失败。请按下面顺序重新配对：",
                color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp
            )
            Spacer(Modifier.height(4.dp))
            listOf(
                "在目标设备的「蓝牙设置」里找到本设备，取消配对（删除设备）；",
                "回到这里点「让设备可被发现」；",
                "在目标设备上搜索本设备，从目标设备端发起配对连接。"
            ).forEachIndexed { i, step ->
                Text(
                    "${i + 1}. $step",
                    color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        // 让手机可被发现（主操作）：开启后按钮本身显示剩余秒数
        val discoverLeft by HidRemoteManager.discoverRemainingSec.collectAsState()
        val discovering = discoverLeft > 0
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (discovering) Accent.copy(alpha = 0.75f) else Accent)
                .clickable { onMakeDiscoverable() },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.Bluetooth, null,
                    tint = Color(0xFF0B0E14),
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    if (discovering) "可被发现中 · ${discoverLeft}s" else "让手机可被发现",
                    color = Color(0xFF0B0E14), fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        if (discovering) {
            Spacer(Modifier.height(6.dp))
            Text(
                "电脑端现在可以搜索到本机，${discoverLeft} 秒后自动关闭。",
                color = TextTertiary, fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (message.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(message, color = Accent, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }

        Spacer(Modifier.height(18.dp))

        if (devices.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(BgSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(18.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(AppIcons.Bluetooth, null, tint = TextTertiary, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    "还没有遥控设备\n先让手机可被发现，再从电脑端配对连接",
                    color = TextTertiary, fontSize = 12.sp, lineHeight = 18.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }

        devices.forEach { device ->
            val isThisConnected = connected && device.address == connectedAddr
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BgSurface)
                    .border(
                        1.dp,
                        if (isThisConnected) OnlineGreen.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(16.dp)
                    )
                    .clickable {
                        if (isThisConnected) HidRemoteManager.disconnect()
                        else HidRemoteManager.connectToDevice(device)
                        refreshTick++
                    }
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isThisConnected) OnlineGreen.copy(alpha = 0.14f) else BgSurface2),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Bluetooth, null,
                        tint = if (isThisConnected) OnlineGreen else TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        device.safeName(),
                        color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        if (isThisConnected) "已连接 · 点按断开" else "点按连接",
                        color = if (isThisConnected) OnlineGreen else TextTertiary,
                        fontSize = 11.sp
                    )
                }
                // 删除按钮：只从 App 列表移除，不动系统配对
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgSurface2)
                        .clickable { pendingRemove = device }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.DeleteOutline, null,
                        tint = DangerRed.copy(alpha = 0.9f),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("移除", color = DangerRed.copy(alpha = 0.9f), fontSize = 11.sp)
                }
            }
        }

        if (devices.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "在手机系统设置里取消配对后，对应设备会自动从列表消失。",
                color = TextTertiary, fontSize = 11.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** 读取设备名需要 BLUETOOTH_CONNECT；权限被拒时退回地址，避免 SecurityException 崩溃。 */
private fun BluetoothDevice.safeName(): String =
    try {
        name ?: address
    } catch (_: SecurityException) {
        address
    }
