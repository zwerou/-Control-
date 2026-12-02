import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名信息从 local.properties 读取（该文件不入库），避免私钥/密码泄露到公开仓库。
// 未配置时 release 自动降级为 debug 签名，保证 clone 后仍可直接构建。
val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}
val hasReleaseKeystore = !localProperties.getProperty("keystore.file").isNullOrBlank()

android {
    namespace = "com.example.bluetoothremote"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.bluetoothremote"
        minSdk = 28
        targetSdk = 35
        versionCode = 101
        versionName = "1.0.87"
    }

    signingConfigs {
        getByName("debug") {
            // 使用 Android SDK 自动生成的 debug 签名，便于直接安装测试
        }
        create("release") {
            // 正式签名（自签）：信息从 local.properties 读取，不入库。
            // 有配置时读取本地 keystore，保证与既有版本同一签名、可覆盖升级。
            if (hasReleaseKeystore) {
                storeFile = file(localProperties.getProperty("keystore.file"))
                storePassword = localProperties.getProperty("keystore.storePassword")
                keyAlias = localProperties.getProperty("keystore.keyAlias")
                keyPassword = localProperties.getProperty("keystore.keyPassword")
            }
        }
    }
    buildTypes {
        release {
            // 关闭 R8：Compose 大量使用编译期生成类与反射，混淆会裁剪导致 UI 组件不显示。
            // 体积已从移除 44MB 图标库得到根本优化，无需再用混淆换取几 MB。
            isMinifyEnabled = false
            isShrinkResources = false
            // 本地有 keystore 用正式签名；他人 clone 无密钥时降级 debug 签名，仍能构建
            signingConfig = signingConfigs.getByName(
                if (hasReleaseKeystore) "release" else "debug"
            )
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // 精简图标库 + 自绘所需图标，避免 extended 版带来的 ~44MB dex
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
