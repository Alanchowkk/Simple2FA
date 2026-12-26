# 极简 2FA（Simple2FA）

Android 上的 TOTP(类似谷歌身份验证器) 管理工具，解决了明文密钥不方便导出，多账号管理有点麻烦的问题。完全本地，自己在受信任的手机上弄这个。导入导出都非常方便。支持扫码和手动添加、按 JSON 文件分组、从剪贴板批量导入，以及复制或导出账号文本。

数据保存在设备的 `Documents/Simple2FA/`，默认分组文件为 `默认分组.json`。JSON 和 TXT 中的密钥、密码和接码链接均为明文。请仅在可信设备上保存和分享这些文件。

## 界面预览

| 粘贴导入 | 分组与验证码 | 账号详情 |
| --- | --- | --- |
| <img src="docs/screenshots/clipboard-import.png" width="220" alt="从剪贴板批量导入账号"> | <img src="docs/screenshots/account-list.png" width="220" alt="分组选择和验证码列表"> | <img src="docs/screenshots/account-details.png" width="220" alt="查看和编辑账号详情"> |

- **粘贴导入**可以把多条账号文本一次加入当前分组，省去逐条录入。支持多种格式比如：username@gmail.com----psw----5up5amzz5pz6leactyj2zw123124  或者： username@gmail.com ||  psw  ||  5up5amzz5pz6leactyj2zw123124 或者其他正则兼容，或许后面还带了其他字段，直接复制导入即可。
- **分组与验证码**方便把工作和个人账号分开。登录时从标题栏切到对应分组，就能查看倒计时并一键复制验证码。
- **账号详情**把密码、2FA 密钥、电话号码和接码链接放在同一张表单里。换设备时可以复制整条账号信息，再粘贴导入。

## 安装

在 [GitHub Releases](https://github.com/Alanchowkk/Simple2FA/releases) 下载 APK。需要 Android 7.0 或以上版本。

## 构建

配置 JDK 17 和 Android SDK 34 后，在项目目录运行：

```sh
./gradlew testDebugUnitTest assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
