<div align="center">

# Pocket Clipboard

**拍一张照片，接着在电脑上粘贴。**

原生 Android 发送端 · 原生 macOS 接收器 · 可自建的轻量中继

[![Android](https://img.shields.io/badge/Android-8.0%2B-3D7A57?style=flat-square)](android-app/)
[![macOS](https://img.shields.io/badge/macOS-Native-303B35?style=flat-square)](mac-app/)
[![Node.js](https://img.shields.io/badge/Node.js-20%2B-5A7546?style=flat-square)](server.mjs)

[下载应用](https://github.com/EmptyDust/pocket-clipboard/releases/latest) · [项目网站](https://pocket.emptydust.com/) · [接口文档](docs/api.md) · [更新日志](CHANGELOG.md)

</div>

---

手机拍照或从相册选图，输入电脑上的六位配对码，即可将图片发送到 macOS 系统剪贴板。电脑收到图片后自动复制并发出通知，接着在支持粘贴图片的应用中按下 **⌘V**。

## 界面预览

主页保留配对码、拍照和相册选择。服务器地址、图床 Token、照片保存与外观选项集中在独立设置页。

<table>
  <tr><th>日间模式</th><th>夜间模式</th></tr>
  <tr>
    <td align="center"><img src="docs/images/android-home-light.png" width="300" alt="Android 日间主页，包含配对码、拍照和相册选择"></td>
    <td align="center"><img src="docs/images/android-home-dark.png" width="300" alt="Android 夜间主页，包含配对码、拍照和相册选择"></td>
  </tr>
</table>

<details>
<summary>查看独立设置页</summary>

<table>
  <tr><th>日间设置</th><th>夜间设置</th></tr>
  <tr>
    <td align="center"><img src="docs/images/android-settings-light.png" width="300" alt="Android 日间设置页"></td>
    <td align="center"><img src="docs/images/android-settings-dark.png" width="300" alt="Android 夜间设置页，包含日间、夜间和跟随系统三个选项"></td>
  </tr>
</table>

</details>

<sub>预览由实际 Android 布局通过 Robolectric 原生图形渲染生成；不代表真机相机或系统文件选择器的外观。</sub>

## 三步开始

1. **电脑打开接收器。** 启动 macOS 应用，获得六位配对码。
2. **手机填写配对码。** 在 Android 主页输入该配对码；两端使用同一个服务器 URL，默认地址为 `https://pocket.emptydust.com`。
3. **拍照或选图。** 点击“拍照并发送”或“从相册选择”，收到成功提示后在电脑粘贴图片。

需要更换中继时，手机点击右上角“设置”，电脑选择应用菜单中的“配置服务器 URL…”。电脑切换服务器后会生成新的配对码，手机需同步修改。

## 功能一览

| 功能 | 使用方式 |
| --- | --- |
| 拍照与相册 | 调用系统相机或系统文件选择器；选图不额外申请相册读取权限 |
| 独立设置页 | 保存服务器地址、7bu Token、拍摄原图保存选项和外观偏好 |
| 三种外观 | **日间模式 / 夜间模式 / 跟随系统**；默认跟随系统，保存后生效 |
| 自动复制 | macOS 通过 SSE 接收通知，按需下载图片并写入系统剪贴板 |
| 可选图床归档 | 由服务端将图片归档到 7bu；归档失败不影响电脑接收 |
| 自建中继 | 两端支持自定义 HTTP/HTTPS 地址，包括局域网地址与反向代理路径 |

### 配置说明

| 配置项 | 所在位置 | 说明 |
| --- | --- | --- |
| 配对码 | Android 主页 | 六位数字，保存在本机；电脑刷新后手机需更新 |
| 服务器 URL | Android 设置 / macOS 应用菜单 | 两端地址应一致；自动清理末尾斜杠，公网建议使用 HTTPS |
| 7bu Token | Android 设置 | 可留空；使用 Android Keystore 和 AES-GCM 加密保存 |
| 保存拍摄原图 | Android 设置 | 默认开启；关闭时，拍摄文件在上传完成或失败后删除；相册选中的原图不会被删除 |
| 外观 | Android 设置 | 手动选择日间或夜间会覆盖系统主题；跟随系统会随手机主题切换 |

升级会沿用原有的配对码、服务器地址、Token 和照片保存偏好。设置页点击“返回”不保存修改；点击“保存设置”统一校验并保存。

## 图片如何到达电脑

```mermaid
flowchart LR
    A["Android<br/>拍照 / 选图"] -->|"配对码 + 图片"| R["Node.js 中继<br/>内存房间"]
    R -->|"SSE 通知 + 按需下载"| M["macOS<br/>系统剪贴板 + 通知"]
    R -.->|"可选 Token 归档"| H["7bu 图床"]
```

中继在内存中保留房间的最新图片，图片上传 30 分钟后过期；活跃配对可继续使用，空闲房间在没有活动连接时清理。服务重启会清空房间，电脑会自动重新配对。开启 7bu 归档时，图床保存周期由图床决定。

macOS 优先通过 SSE 获取新图片通知，断线时使用条件元数据轮询兜底。图片只在出现新版本时下载，图床状态更新不会重复覆盖剪贴板。容量与接口详情见 [API 文档](docs/api.md)。

## 本地构建

Android 需要 **JDK 17、Android SDK 35**；macOS 需要安装 Xcode Command Line Tools。两端均使用原生界面，无前端构建步骤。

### Android

在 `android-app/local.properties` 中配置本机 SDK 路径（不要提交该文件），然后运行：

```sh
cd android-app
./gradlew assembleDebug
```

APK 位于 `android-app/app/build/outputs/apk/debug/app-debug.apk`。公开下载目前使用 Debug 签名，安装更新需要与已安装版本使用相同证书。

### macOS

```sh
cd mac-app
./build.sh "$PWD/build/Pocket Clipboard.app"
```

输出为 `mac-app/build/Pocket Clipboard.app`，使用本机 ad-hoc 签名。

### 自建中继

运行环境为 **Node.js 20+**，中继没有额外的 npm 运行依赖：

```sh
HOST=127.0.0.1 PORT=8787 npm start
```

公网部署时，通过 HTTPS 反向代理该监听地址，并为 `/api/` 禁用 SSE 缓冲、配置合适的长连接超时。示例 systemd 配置见 [pocket-clipboard.service](pocket-clipboard.service)，使用前需修改路径、用户和监听设置。

两端的服务器 URL 填写中继的基础地址，客户端会在其后拼接 `/api/...`；如果包含路径前缀，需要反向代理对应转发。首次自建时网页中的下载文件需要自行构建打包。

## 验证与打包

```sh
# 中继回归
npm test

# Android 界面、设置与主题回归，以及静态检查
cd android-app
./gradlew testDebugUnitTest lintDebug
```

Android 回归覆盖 API 26、28、35，检查偏好兼容、设置校验、主题覆盖、主页配对码和系统选图流程。UI 预览输出到 `android-app/app/build/reports/ui-previews/`。

macOS 接收器回归在仓库根目录运行：

```sh
swiftc mac-app/RelayClient.swift tests/mac-receiver/main.swift -framework Cocoa -o /tmp/pocket-receiver-tests
/tmp/pocket-receiver-tests
```

两端构建完成后，在仓库根目录执行：

```sh
npm run package:release
```

安装包、两端源码包、API 文档和 `SHA256SUMS.txt` 会生成到 `dist/` 及 `public/downloads/`。这些生成文件不提交到源码仓库，通过 [GitHub Releases](https://github.com/EmptyDust/pocket-clipboard/releases) 和项目网站分发。

## 项目结构

```text
android-app/     Android 主页、设置页、主题资源与回归测试
mac-app/         macOS 原生接收器和 SSE 客户端
server.mjs      Node.js 内存中继
public/         下载网站
scripts/        安装包和源码归档脚本
tests/          中继与 macOS 接收器回归
docs/           API 文档、界面预览与历史诊断
```

## 数据与凭据

- 六位配对码用于定位接收房间，请仅分享给需要发送照片的人。
- 7bu Token 在 Android 本机加密保存，上传时交给所配置的中继进行归档，电脑端不会收到 Token。请使用可信中继，携带凭据时优先使用 HTTPS。
- 不提交真实 Token、服务端环境文件、Android `local.properties` 或签名密钥。界面预览使用示例配对码和空 Token。
- 自动回归与布局渲染不代替 Android 真机相机、后台切换和厂商系统兼容性验收。
