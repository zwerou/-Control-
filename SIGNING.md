# 签名说明

出于安全考虑，本项目**不包含正式签名私钥**（`keystore/` 与 `local.properties` 已加入 `.gitignore`）。

## 直接构建（无需密钥）

克隆后可直接构建，release 会自动降级为 Android debug 签名，仅用于本地调试：

```bash
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

## 使用自己的签名（推荐）

1. 生成自己的 keystore：

```bash
keytool -genkeypair -v -keystore keystore/my-release.jks \
  -alias remote -keyalg RSA -keysize 2048 -validity 10000
```

2. 在项目根目录创建 `local.properties`（此文件不会入库），填入：

```properties
sdk.dir=/你的/Android/Sdk 路径
keystore.file=../keystore/my-release.jks
keystore.storePassword=你的store密码
keystore.keyAlias=remote
keystore.keyPassword=你的key密码
```

3. 再次构建即为正式签名：

```bash
./gradlew assembleRelease
```

## 为什么要自己签名？

Android 用签名识别应用身份。**同一个签名**才能让新版本覆盖安装旧版本、保留数据。
公开仓库泄露私钥等于任何人都能伪造你的签名 App，因此私钥绝不入库。

## 现成安装包

开发者正式签名的安装包发布在 [GitHub Releases](https://github.com/zwerou/-Control-/releases) 页面，可直接下载安装。
如果你要自行修改后分发，请用上面的方式换成自己的签名。
