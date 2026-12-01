package com.example.bluetoothremote

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.bluetoothremote.ui.AppRoot
import com.example.bluetoothremote.ui.theme.RemoteTheme

class MainActivity : ComponentActivity() {

    private lateinit var settings: SettingsStore

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        HidRemoteManager.init(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsStore(applicationContext)
        // 先同步设置再初始化：保证冷启动的第一轮自动重连就遵循「启动自动重连」开关
        HidRemoteManager.autoReconnectEnabled = settings.reconnectOnStart.value
        HidRemoteManager.androidMode = settings.androidDevice.value
        requestBluetoothPermissions()
        HidRemoteManager.init(applicationContext)

        setContent {
            RemoteTheme {
                // 设置页改动即时生效：旋转、全屏、自动重连不再需要退出重进
                val rotation by settings.allowRotation.collectAsState()
                val fullscreen by settings.startFullscreen.collectAsState()
                val autoReconnect by settings.reconnectOnStart.collectAsState()
                val androidDevice by settings.androidDevice.collectAsState()
                LaunchedEffect(rotation, fullscreen) { applyWindowSettings() }
                LaunchedEffect(autoReconnect) {
                    HidRemoteManager.autoReconnectEnabled = autoReconnect
                }
                LaunchedEffect(androidDevice) {
                    HidRemoteManager.androidMode = androidDevice
                }
                AppRoot(settings = settings)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 从后台回到前台时自动恢复 HID 服务，避免"未就绪"必须退出重进
        HidRemoteManager.ensureReady()
        applyWindowSettings()
    }

    private fun applyWindowSettings() {
        requestedOrientation = if (settings.allowRotation.value)
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        else
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        if (settings.startFullscreen.value) {
            // targetSdk 35 下 FLAG_FULLSCREEN 已失效，用 insets controller 真正隐藏状态栏
            WindowCompat.getInsetsController(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.statusBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun requestBluetoothPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_CONNECT
            permissions += Manifest.permission.BLUETOOTH_SCAN
        } else {
            permissions += Manifest.permission.BLUETOOTH
            permissions += Manifest.permission.BLUETOOTH_ADMIN
        }
        val needed = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) requestPermissions.launch(needed.toTypedArray())
    }
}
