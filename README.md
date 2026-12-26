# 极简 2FA（Simple2FA）

Android 上的 TOTP 管理工具，支持扫码和手动添加、按 JSON 文件分组、从剪贴板批量导入，以及复制或导出账号文本。

数据保存在设备的 `Documents/Simple2FA/`，默认分组文件为 `默认分组.json`。JSON 和 TXT 中的密钥、密码和接码链接均为明文。请仅在可信设备上保存和分享这些文件。

## 安装

在 [GitHub Releases](https://github.com/Alanchowkk/Simple2FA/releases) 下载 APK。需要 Android 7.0 或以上版本。

## 构建

配置 JDK 17 和 Android SDK 34 后，在项目目录运行：

```sh
./gradlew testDebugUnitTest assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
