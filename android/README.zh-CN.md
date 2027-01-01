# nsg 安卓遥控端

[English](README.md) | 中文

这个安卓 App 把一台闲置手机变成尼康 Z 相机的 GPS 源。手机通过蓝牙 smart-device 模式连接相机，把位置写进相机，拍出来的照片就会带地理坐标。

<p align="center">
  <img src="../doc/home-and-settings.png" alt="主页显示已连接的尼康 Z30，以及分组后的设置首页" width="80%">
</p>

这个 App 位于 [Chilfish 的 fork](https://github.com/Chilfish/nsg) 中，上游项目是 [hurui200320/nsg](https://github.com/hurui200320/nsg)。它在 [HowenXu](https://github.com/HowenXu) 编写并合入上游的安卓实现上继续开发，和上游的关系见[根目录 README](../README.md#relationship-to-upstream)。SnapBridge 的配对协议来自 [gkoh/furble](https://github.com/gkoh/furble) 的逆向成果，设备标识恢复算法放在 [snapbridge-id-extractor](https://github.com/HowenXu/snapbridge-id-extractor)。

## 功能

- 通过引导流程配对相机，并连接已保存的相机；启动时可以自动连接首选相机。
- 从已有 SnapBridge 配对里恢复设备标识，切换 SnapBridge 时不用删除配对。
- 通过蓝牙把 GPS 和网络定位写入相机，可选更新频率和精度。
- 以低功耗前台服务运行。后台没有相机连接时暂停定位，相机连上后再发送最新位置。
- 后台使用低功耗 BLE 监听：活动后短时间快扫，之后低频扫描。
- 主页和全屏都能看实时地图，地图源免密钥，中国大陆和海外都能用。
- 连接时同步手机时钟；相机支持时显示型号、电量和序列号。
- 识别开机但休眠的相机，只等待半按快门或「唤醒相机」，不会主动唤醒。
- 使用 Material 3 Expressive Compose 界面，支持浅色、深色、动态配色和中英文。

## 兼容性

最新发布版本是 1.2.0，版本记录见 [CHANGELOG.md](../CHANGELOG.md)。

相机实测过尼康 Z7 II 和 Z30。理论上支持所有带 SnapBridge 蓝牙 smart-device 模式的 Z 相机，目前只实现了蓝牙模式。手机实测过华为 Mate 40 Pro、华为 MatePad Pro 10.8 和一台 Android 17（API 37）设备。最低支持 Android 13（API 33），目标版本是 Android 17（API 37）。

## 安装

从 [Releases](https://github.com/Chilfish/nsg/releases) 下载 `nsg.apk` 安装。

第一次打开需要给这些权限：

- 位置权限，用来获取 GPS。
- 蓝牙权限，用来连接相机。
- 通知权限，前台服务需要。
- 电池优化豁免。国产 ROM 还要把 App 加进自启动和后台白名单。

## 配对相机

### 相机已经和 SnapBridge 配对过

这是最常见的情况。

1. 打开 App，点「配对相机」。
2. 在相机上进入配对模式：**连接到智能设备 → 配对（蓝牙）→ 开始配对**。
3. 在列表里选中相机。
4. 如果相机已有 SnapBridge 配对记录，App 会自动恢复或采用设备标识，进度显示在配对页面。
5. 完成后自动连接，状态变成「已连接」。

之后日常使用在主页点「连接」即可。切回 SnapBridge 也不需要删除任何配对记录。

### 全新相机

点「配对相机」，选中相机，然后在系统弹窗里确认蓝牙配对。

## 使用

状态变成「已连接」后，相机 LCD 会显示 GPS 图标或坐标。这时拍的照片，EXIF 里会带位置信息。

主页卡片显示连接状态和一行定位状态。下方是相机时间、电量和更新频率等信息块，再往下是最近动态与相机信息。序列号、配对信息、完整定位信息和「立即发送」都在「相机详情」里。「同步时钟与位置」会立即推送时间和当前位置。

点主页的地图卡片可以打开全屏地图。地图显示当前位置，有重新居中按钮；离线或地图数据不可用时才显示提示。界面上的数字坐标始终是 WGS-84。

把 App 放到后台后，前台服务会保持相机连接。相机连接期间，按设置里的频率继续发送位置。

采集位置需要两个条件：「启用 GPS」打开，并且 App 在前台或相机会话已连接、正在连接。正在连接包括连接中、重连中和绑定中。后台没有相机会话时，定位暂停。主页显示「相机连接后再定位」，通知显示相机/等待状态。后台相机开机时，会在连接尝试期间恢复定位。在后台打开「启用 GPS」但没连相机时，会保持暂停，直到回到前台或相机连接。

重新连接、点「同步时钟与位置」或「立即发送」时，App 会发送最新已知位置。持续的自动更新仍要求定位足够新，并且水平误差不超过「发送精度」。没有海拔的定位按海拔 0 米发送。

相机开机但进入休眠时，主页显示「相机休眠中」并提供「唤醒相机」。App 不会自己唤醒相机。半按快门也会唤醒相机并自动重连。

## 设置

设置首页分为四个分组。每一项显示一行实时摘要，点开后进入子页；返回键或系统返回会先回到设置首页。

**相机**
- **相机**：立即连接、设为默认、相机详情、从 SnapBridge 恢复控制器 ID、使用已保存的控制器 ID 连接、移除配对数据、添加或忘记相机。
- **连接与同步**：**自动连接**与**设置相机时钟**。

**位置**
- **位置**：**启用 GPS**、**位置更新频率**（省电、标准、实时）与**发送精度**（10 至 100 米）。
- **地图**：**显示地图预览**与**地图源**（OpenFreeMap、高德、Google）。

**应用**
- **后台与权限**：后台运行、位置权限与通知状态。
- **高级**：控制器名称、控制器 ID 与事件日志。

**关于**
- **关于本应用**：版本、源码链接、检查更新与开源许可。

省电模式在连接时发送一次，之后每 5 分钟；标准约每分钟一次或移动时发送；实时在移动时每 15 秒发送。**发送精度**会忽略水平误差更大的定位。

**地图源**在中国大陆默认高德，其他地区默认 OpenFreeMap，手动选择会保存。关闭**显示地图预览**也会隐藏全屏地图。

关闭**启用 GPS** 只停止定位，不会断开相机。

## 网络使用

App 只在两处联网：实时地图的地图数据，以及「关于 → 更新」里的手动检查更新。相机的位置数据只走蓝牙。

地图由 MapLibre Native（BSD-2-Clause）渲染，和其它第三方库一起列在「关于 → 开源许可」里。

### 地图流量

主页地图预览或全屏地图显示时，App 会向所选地图源的域名请求数据：

| 地图源 | 域名 | 请求内容 |
| --- | --- | --- |
| OpenFreeMap | `tiles.openfreemap.org` | 样式 JSON、矢量瓦片、样式引用的栅格图层、字体和精灵图 |
| 高德 | `wprd01.is.autonavi.com` 至 `wprd04.is.autonavi.com` | 栅格瓦片；URL 带瓦片 `x`、`y`、`z` 和固定样式参数 |
| Google | `mt0.google.com` 至 `mt3.google.com` | 栅格瓦片；URL 带瓦片 `x`、`y`、`z` 和固定图层参数 |

瓦片请求包含当前视野的瓦片坐标（`x`、`y`、`z`）和固定参数。地图会跟着当前位置居中，所以这些坐标会暴露手机大致所在的区域。App 不会附加账号、设备或位置标识，标记也是本地绘制的。地图服务器只看到所看区域的瓦片坐标和手机 IP 地址。

选择高德时，标记和地图镜头使用由定位转换出的 GCJ-02 坐标。转换只用于显示：发给尼康相机的 GEO 数据和界面上的数字坐标始终是 WGS-84。

每个地图源都会在地图上显示署名：`© OpenFreeMap © OpenStreetMap contributors`、`© AMap (AutoNavi)` 或 `© Google`。高德和 Google 的瓦片地址是厂商公开的免密钥瓦片 CDN，不是官方 SDK 服务。它们不需要 API key 或账号，但可用性和条款可能变化。

要关闭地图流量，打开**设置 → 位置 → 地图**并关闭**显示地图预览**。主页地图卡片和展开按钮都会消失，无法进入全屏地图，App 也不会再发地图请求。

### 手动更新

**关于 → 更新 → 检查** 是唯一的更新入口，只在点击时运行；启动和后台都不会检查更新。检查会向 `github.com` 请求 `releases/latest/download/update-manifest.json`，不走 GitHub API。清单里有新版本时，点**下载**会通过系统 DownloadManager 下载清单里的 APK。下载后校验 `sha256`，再交给系统安装器。检查请求只带 `User-Agent: NSG-Android`，不带账号或设备标识。

## 已知问题

- 不要清除 SnapBridge 的数据，也不要重装它。它会重新生成设备标识，需要重新跑一次恢复。
- 尼康相机 LCD 有时会把小数分钟显示错，例如 `51.002'` 显示成 `51.2'`。照片 EXIF 里的坐标是正确的。
- 目前只支持蓝牙 smart-device 模式，只走 Wi-Fi 的机型不在范围内。
- 部分国产 ROM 会积极杀后台。电池优化和自启动白名单比 App 本身的设置更重要。

## 构建

本地 release 默认不签名，干净仓库不需要 keystore 也能直接构建：

```bash
cd android
./gradlew assembleRelease
```

产物是 `app/build/outputs/apk/release/app-release-unsigned.apk`。release 构建启用 R8 压缩，使用 MapLibre 的 OpenGL ES 后端，只包含 `arm64-v8a` 和 `armeabi-v7a`；debug 构建保留全部 ABI，方便模拟器调试。

运行单元测试、lint 和 debug 构建：

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

主要页面的 Compose 预览位于 `app/src/main/java/info/skyblond/nsp/ui/Previews.kt`。端到端 UI 流程测试位于 `app/src/androidTest/java/info/skyblond/nsp/NikonAppFlowTest.kt`，在已连接的设备或模拟器上运行 `./gradlew :app:connectedDebugAndroidTest`。

debug 构建使用 `info.skyblond.nsp.dev` 作为 application ID，可以和 release 同时安装。不要在同一台手机上同时运行两个包：两个前台服务会同时扫描并抢连同一台相机。

推送 `v*` tag 时，release 工作流会构建、签名并上传签名好的 `nsg.apk` 和 `update-manifest.json`，创建 **草稿** Release。更新说明和正式发布由维护者用 `gh` CLI 完成，完整流程见 [`doc/release.md`](../doc/release.md)。工作流需要这些仓库 secrets：

| Secret | 含义 |
| --- | --- |
| `KEYSTORE_BASE64` | release keystore 的 Base64 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | key 别名 |
| `KEY_PASSWORD` | key 密码 |

## 文档

- [Android 17 配对与 BLE 可靠性笔记](../doc/android17-pairing-notes.md)
- [相机休眠唤醒与 BLE 可用性笔记](../doc/android-standby-wake.md)
- [尼康 Z 蓝牙 smart-device 协议](../doc/nikon-z-gps.md)
- [界面设计规范](../doc/ui-design/README.md)

贡献者名单见 [CONTRIBUTORS.md](../CONTRIBUTORS.md)。项目整体协议以仓库根目录为准。
