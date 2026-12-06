# Pocket Clipboard Android

手机拍照或从相册选图，将照片发送到电脑端 macOS 接收器的六位配对码。

## 主页

- 输入并保存六位配对码。
- “拍照并发送”：调用系统相机，返回后压缩并上传。
- “从相册选择”：通过系统文件选择器选图，不需要额外申请相册读取权限。
- 显示发送状态和最近发送的照片；右上角进入独立设置页。

## 设置页

- **服务器 URL**：默认 `https://pocket.emptydust.com`，支持自建中继；两端应使用同一地址。
- **7bu Token**：可留空；使用 Android Keystore 加密保存，仅发给配置的服务器。建议使用 HTTPS。
- **保存拍摄原图到手机相册**：默认开启。关闭时，拍摄文件会在上传完成或失败后删除；相册选中的原图不受影响。
- **外观**：日间模式、夜间模式、跟随系统，默认跟随系统。点击“保存设置”后应用；返回不保存。

升级沿用之前保存的配置和 Token。仅拍照需要相机权限；Android 9 及以下写入拍摄照片还需要存储权限。

## 构建与验证

配置 JDK 17 和 Android SDK 35，将 SDK 路径写入本地 `local.properties`，然后在本目录运行：

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。

Robolectric 回归覆盖 API 26、28、35；原生图形渲染生成的日夜布局预览位于 `app/build/reports/ui-previews/`。真实相机和厂商兼容性仍需真机验证。

完整说明与界面预览见 [项目 README](../README.md)。
