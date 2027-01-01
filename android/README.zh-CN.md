# nsg 安卓遥控端

[English](README.md) | 中文

这个安卓 App 把一台闲置手机变成尼康 Z 相机的 GPS 源。手机通过蓝牙 smart-device 模式连接相机，持续把位置写进相机，拍出来的照片就会带地理坐标。

它是 [hurui200320/nsg](https://github.com/hurui200320/nsg) 的安卓实现。SnapBridge 的配对协议来自 [gkoh/furble](https://github.com/gkoh/furble) 的逆向成果，设备标识恢复算法单独放在 [snapbridge-id-extractor](https://github.com/HowenXu/snapbridge-id-extractor)。

## 现在的情况

App 已经能正常使用，当前版本是 1.1.0。

相机实测过尼康 Z7 II 和 Z30。理论上，所有支持 SnapBridge 蓝牙 smart-device 模式的 Z 相机都可以用。目前只做了蓝牙模式，所以主要覆盖 Z 卡口微单和部分带蓝牙的末代单反。

手机实测过华为 Mate 40 Pro、华为 MatePad Pro 10.8，以及一台 Android 17（API 37）设备。最低支持 Android 13（API 33），目标版本是 Android 17（API 37）。

## 功能

- 通过引导流程搜索并配对新的相机。
- 连接已保存相机，可以设置启动时默认连接的那一台；相机重新开机时自动重连。
- 从相机已有的 SnapBridge 配对记录里恢复设备标识，不需要先删掉 SnapBridge 的配对。
- 把真实的 GPS 和网络定位写入相机，并可在设置里选择更新频率（省电、均衡、实时）。
- 用持久化的「启用 GPS」开关控制定位采集：只有 App 在前台，或相机会话进行中/正在连接（已连接、连接中、重连中、绑定中）时才定位。后台没有相机会话时会暂停定位以省电，并保留最新位置，连接相机后再写入。
- 主页显示实时位置地图（预览卡片，可展开为全屏地图），使用免密钥地图源：全球默认 OpenFreeMap 矢量瓦片，中国大陆使用高德栅格瓦片（仅显示时转换为 GCJ-02），其他地区可选 Google 栅格瓦片；地图源可在设置中切换并会记住选择。
- 连接时通过相机的 `TIME` 特征同步手机时钟（UTC 时间加时区偏移）。
- 前台服务保活，后台使用自适应 BLE 监听：活动后短时间快速扫描，其余时间低功耗扫描。
- 能识别“相机开机但已休眠”（屏幕关闭、蓝牙仍在广播）的状态，并且不会主动唤醒：只低功耗等待，半按快门或点「唤醒相机」时再连接。
- 使用 Material 3 Expressive Compose UI：主页（状态、位置、最近活动、相机详情）、配对流程、设置、相机详情面板，支持浅色/深色/动态配色和中英文。
- 相机提供时显示型号、电量与序列号；测试和 Compose 预览使用 mock 数据。

## 文档

- [Android 17 配对与 BLE 可靠性笔记](../doc/android17-pairing-notes.md)
- [相机休眠唤醒与 BLE 可用性笔记](../doc/android-standby-wake.md)
- [尼康 Z 蓝牙 smart-device 协议](../doc/nikon-z-gps.md)
- [界面设计规范](../doc/ui-design/README.md)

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
4. 如果相机已有 SnapBridge 配对记录，App 会自动恢复或采用设备标识，进度会显示在配对页面。
5. 完成后自动连接，状态变成「已连接」。

之后日常使用在主页点「连接」即可。切回 SnapBridge 也不需要删除任何配对记录。

### 全新相机

点「配对相机」，选中相机，然后在系统弹窗里确认蓝牙配对。

## 使用

状态变成「已连接」后，相机 LCD 会显示 GPS 图标或坐标。这时拍的照片，EXIF 里会带位置信息。

主页以一张主卡片呈现连接状态，连接后同时显示实时定位状态；下方用信息块概括相机时间、电量与位置更新频率（未连接时显示自动连接、时间同步与上次发送时间），再往下是最近动态与相机信息。序列号与配对信息放在「相机详情」面板里。「同步时钟与位置」会立即推送时间和当前位置；「相机详情」会打开信息面板和重置配对入口。

连接后可以直接把 App 放到后台。前台服务会保持连接，并在相机连接时按设置里的频率继续发送位置。只有「启用 GPS」打开，并且 App 在前台、或相机会话已连接/正在连接（连接中、重连中、绑定中）时才会采集位置；后台没有相机会话（相机关闭、休眠或等待中）时，位置更新和保活发送循环都会暂停，通知改为显示相机/等待状态而不是仅定位文案。后台相机开机时会在连接尝试期间恢复定位；回到前台也会恢复，未连接相机时通知显示仅定位状态和「关闭 GPS」操作。关闭「启用 GPS」会在所有情况下停止定位；在后台打开它但未连接相机时会保持暂停，直到回到前台或相机连接。相机开机但进入休眠时，主页会显示「相机休眠中」并提供「唤醒相机」；应用不会自行唤醒相机，半按快门也会唤醒相机并自动重连。

## 设置

在主页打开「设置」。主要选项：

- **连接与同步**：**自动连接**（相机开机后自动重连）、**设置相机时钟**（连接时写入 `TIME` 特征）、**启用 GPS**（仅在应用打开或相机已连接/正在连接时采集位置；后台未连接相机时暂停；关闭它不影响相机连接）。
- **位置更新**：**省电**（连接时发送一次，之后每 5 分钟）、**均衡**（约每分钟，或移动时发送）、**实时**（移动时每 15 秒）。
- **地图**：**显示地图预览**（显示主页地图卡片；关闭后展开按钮也会隐藏，无法进入全屏地图）与**地图源**（OpenFreeMap、高德、Google，下方显示所选地图源的地区和坐标系说明）。中国大陆地区默认高德，其他地区默认 OpenFreeMap；手动选择会保存并覆盖默认值。
- **首选相机**：保存了多台相机时使用哪一台。
- **后台运行**：电池优化豁免状态及跳转入口。
- **权限**：定位与通知权限状态。
- **相机**：立即连接、设为自动/停止自动连接、从 SnapBridge 恢复控制器标识、使用已保存的控制器 ID 连接、重置配对、忘记相机。
- **高级**：相机上显示的控制器名称，以及控制器 ID（通常会自动填入）。

## 网络使用

App 只在两处联网：可选实时地图的地图数据，以及「关于 → 更新」里的手动检查更新。相机的位置数据只走蓝牙。

地图由 MapLibre Native（BSD-2-Clause）渲染，和其它第三方库一起列在「关于 → 开源许可」里。

### 地图流量

主页地图预览或全屏地图显示时，App 会向所选地图源的域名请求数据：

| 地图源 | 域名 | 请求内容 |
| --- | --- | --- |
| OpenFreeMap | `tiles.openfreemap.org` | 样式 JSON、矢量瓦片、样式引用的栅格图层、字体和精灵图 |
| 高德 | `wprd01.is.autonavi.com` 至 `wprd04.is.autonavi.com` | 栅格瓦片；URL 带瓦片 `x`、`y`、`z` 和固定样式参数 |
| Google | `mt0.google.com` 至 `mt3.google.com` | 栅格瓦片；URL 带瓦片 `x`、`y`、`z` 和固定图层参数 |

瓦片请求包含当前视野范围的瓦片坐标（`x`、`y`、`z`）和固定参数。地图会跟着当前位置居中，所以这些瓦片坐标会暴露手机大致所在的区域。App 不会给地图请求附加账号、设备或位置标识；标记是本地绘制的，地图服务器除所看区域的瓦片坐标外拿不到定位结果。和普通 HTTP 请求一样，服务器能看到手机的 IP 地址。

选择高德时，标记和地图镜头使用由定位转换出的 GCJ-02 坐标。转换只用于显示：发给尼康相机的 GEO 数据和界面上的数字坐标始终是 WGS-84。

每个地图源都会在地图上显示署名：`© OpenFreeMap © OpenStreetMap contributors`、`© AMap (AutoNavi)` 或 `© Google`。

高德和 Google 的瓦片地址是厂商公开的免密钥瓦片 CDN，不是官方 SDK 服务。它们不需要 API key 或账号，但可用性和条款可能变化。

要关闭地图流量，在**设置 → 地图**里关闭**显示地图预览**。主页地图卡片和展开按钮都会消失，无法进入全屏地图，App 也不会再发地图请求。

### 手动更新

**关于 → 更新 → 检查** 是唯一的更新入口，只在点击时运行；启动和后台都不会检查更新。检查会向 `github.com` 请求 `releases/latest/download/update-manifest.json`，不走 GitHub API。清单里有新版本时，点**下载**会通过系统 DownloadManager 下载清单里的 APK 地址（GitHub Release 附件），校验 `sha256` 后交给系统安装器。检查请求只带 `User-Agent: NSG-Android`，不带账号或设备标识。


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

产物是 `app/build/outputs/apk/release/app-release-unsigned.apk`。

运行单元测试、lint 和 debug 构建：

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

主要页面的 Compose 预览位于
`app/src/main/java/info/skyblond/nsp/ui/Previews.kt`。端到端 UI 流程测试位于
`app/src/androidTest/java/info/skyblond/nsp/NikonAppFlowTest.kt`，在已连接的设备或模拟器上运行
`./gradlew :app:connectedDebugAndroidTest`。

debug 构建使用 `info.skyblond.nsp.dev` 作为 application ID，可以和 release 同时安装。但不要在同一台手机上同时运行两个包：两个前台服务会同时扫描并抢连同一台相机。

推送 `v*` tag 时，release 工作流会构建、签名、校验并上传签名好的 `nsg.apk` 和更新清单
`update-manifest.json`，创建 **草稿** Release；更新说明和正式发布由维护者用 `gh` CLI 完成。完整流程见
[`doc/release.md`](../doc/release.md)。

应用内的「关于 → 更新 → 检查更新」是手动触发的：读取 `releases/latest/download/update-manifest.json`，
有新版时展示更新说明并下载 APK（校验 `sha256`），再交给系统安装器安装。工作流需要这些仓库 secrets：

| Secret | 含义 |
| --- | --- |
| `KEYSTORE_BASE64` | release keystore 的 Base64 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | key 别名 |
| `KEY_PASSWORD` | key 密码 |

项目整体协议以仓库根目录为准。贡献者名单见 [CONTRIBUTORS.md](../CONTRIBUTORS.md)。
