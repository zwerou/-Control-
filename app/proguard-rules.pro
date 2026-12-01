# 保留本 App 所有类（HID 回调、Compose 生成的 singleton 类都在本包下）
-keep class com.example.bluetoothremote.** { *; }
-keepnames class com.example.bluetoothremote.**

# 保留系统 HID 相关类
-keep class android.bluetooth.BluetoothHidDevice* { *; }

# 保留注解，Compose runtime 会读取
-keepattributes *Annotation*
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn kotlin.**
