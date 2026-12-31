# 蓝牙雷达 · BtRadar

一个用来「找东西」的安卓小工具：**实时显示已连接 / 已配对蓝牙设备的信号强度（RSSI）**，
配合「越近越急促、音调越高」的提示音和震动，帮你找到蓝牙耳机、手环、防丢器等小物件。

- 版本：**v1.1.6**（versionCode 8，个人发布签名）
- 安装包：`BtRadar-v1.1.6.apk`（约 1.6 MB，Android 8.0 及以上，SHA-256 `662ab1a5404dfbd35012a74022158b8fa46bc990a66602f9e6811a755f8829f8`）
- 下载地址（GitHub Releases）：<https://github.com/pekingchanghai/BtRadar/releases/latest>
- 图文下载页（镜像）：<https://btradar-download.app.workbuddy.host/?sharecode=XEQ2BINTOV>（下载按钮同样指向 GitHub Releases）
- GitHub 仓库：<https://github.com/pekingchanghai/BtRadar>
- 隐私政策：<https://btradar-download.app.workbuddy.host/privacy.html?sharecode=XEQ2BINTOV>（应用内「关于 → 隐私政策」也有）
- 源代码：`BtRadar/`（Kotlin + Jetpack Compose，Kotlin 2.5 / AGP 9.5 / compileSdk 37）
- 应用名：蓝牙雷达（English: Bluetooth Radar）　包名：`com.eric.btradar`
- 开发者：Eric · 个人开发者
- 开源许可：[MIT License](LICENSE)（第三方依赖遵循各自许可）

[![Android CI](https://github.com/pekingchanghai/BtRadar/actions/workflows/android.yml/badge.svg)](https://github.com/pekingchanghai/BtRadar/actions/workflows/android.yml)

## 界面预览

以下图片由 `ScreenshotTest` 用 Robolectric 原生图形**真实渲染应用内的 Compose 组件**后导出（不是手绘稿），尺寸 411×914 dp @420dpi。测试分别以简体中文、繁體中文、English 三种环境渲染，确保三套文案都能正常显示、不溢出。

| 设备列表 | 雷达页（已锁定信号） | 关于 | 打赏支持 |
| --- | --- | --- | --- |
| ![设备列表](screenshots/01_device_list.png) | ![雷达页](screenshots/03_radar_signal.png) | ![关于](screenshots/05_about.png) | ![打赏支持](screenshots/06_donate_wechat.png) |

| English 设备列表 | English 雷达页 | 繁體中文设备列表 | 隐私政策 |
| --- | --- | --- | --- |
| ![EN list](screenshots/en_01_device_list.png) | ![EN radar](screenshots/en_03_radar_signal.png) | ![Hant list](screenshots/hant_01_device_list.png) | ![隐私政策](screenshots/08_privacy.png) |

> 截图中的设备与信号曲线是测试里的模拟数据；打赏页展示的是真实的微信 / 支付宝收款码（收款人姓名已做马赛克处理）。实机上「经典搜索」会变成 `有信号`、扫描扇面随信号变色并出现脉冲波纹。

---

## 一、安装

**方式 A：手机直接装**

用手机浏览器打开 GitHub Releases 页 <https://github.com/pekingchanghai/BtRadar/releases/latest>，在 **Assets** 里下载 `BtRadar-v1.1.6.apk`；也可以在图文下载页 <https://btradar-download.app.workbuddy.host/?sharecode=XEQ2BINTOV> 点「下载 APK 安装包」（会跳转到 GitHub Releases 下载）。下载后在通知栏或文件管理器里点击安装；首次安装需允许「安装未知应用」。

**方式 B：adb（手机开启 USB 调试）**

```bash
adb install -r BtRadar-v1.1.6.apk
```

**从旧版本升级**：v1.0.0 是测试签名（debug key），v1.1.0 起改为正式发布签名，签名不同无法覆盖安装——若还在 v1.0.0，请先卸载旧版再装；**v1.1.0 及之后的小版本（同签名）可直接覆盖升级**，无需卸载。

首次打开需要授予「附近的设备」权限（Android 11 及以下为「位置信息」权限，系统用于蓝牙扫描）。如果提示「蓝牙未开启」，点页面上的按钮开启即可。

---

## 二、怎么用

1. **配对**：先在系统「设置 → 蓝牙」里正常配对 / 连接目标设备（比如耳机）。
2. **选设备**：打开「蓝牙雷达」，列表会分两栏显示 **已连接** 和 **已配对** 设备，点选目标设备进入雷达页。
3. **看读数 / 听声音**：拿着手机慢慢走动、转方向——
   - 大盘里的数字是平滑后的信号强度（dBm），**越接近 0 越近**（例如 -50 比 -85 近得多）；
   - 刻度弧越长、颜色越偏亮绿、脉冲波纹越快，表示越近；
   - 打开「提示音」后，越近「嘀」声越急、音调越高，可以像「冷热游戏」一样只靠耳朵找；
   - 「震动」与提示音同节奏；「峰值」记录你走到过的最强读数，帮你判断刚才的方向对不对。

### 雷达页各项含义

| 元素 | 说明 |
| --- | --- |
| 中间大数字 | 指数平滑后的 RSSI（dBm），约每 0.5 秒更新一次 |
| 数字下方胶囊 | 接近度档位（就在手边 / 非常近 / 较近 / 有点远 / 还很远）+ 粗略估算距离 |
| 270° 刻度弧 | 信号强弱刻度：-95 dBm（空）→ -45 dBm（满） |
| 三个信号源小卡 | `BLE 连接`（GATT 轮询）、`BLE 广播`（扫描广播包）、`经典搜索`（经典蓝牙 discovery）各自的状态，有信号的那一路会高亮 |
| 瞬时 / 平滑 / 峰值 | 最近一次原始读数 / 平滑值 / 本次测得的最强读数 |
| 最近 60 秒曲线 | 平滑值随时间的变化，纵轴自动缩放 |

### 排查「已连接但没有信号」：诊断日志

从「关于 → 诊断日志」可以查看、复制或一键分享应用运行日志（日志只保存在本机 `filesDir/diag.log`，不联网；分享时请注意其中可能包含附近蓝牙设备的名称与地址）。日志记录：

- 系统快照：厂商/型号、Android 版本、ROM 版本、蓝牙/定位权限、**系统定位开关**（Android 11 及以下 BLE 扫描与经典搜索必需）、蓝牙适配器状态与能力（是否支持 BLE、扩展广播等）；
- 目标设备：系统缓存的经典 / LE / 双模类型、绑定状态、UUID、已连接协议；每路协议代理（A2DP / HEADSET / LE Audio / HID 等）是否就绪与当前已连接设备；
- BLE 扫描：`startScan` 是否被接受、`onScanFailed` 错误码、扫描到的每个新广播设备（地址、名称、RSSI、可连接性，最多 40 个），以及地址 / 名称匹配计数；
- BLE GATT：每次连接尝试的目标地址、`onConnectionStateChange` 状态码（如 133 `GATT_ERROR`）、`readRemoteRssi` 成功 / 失败 / 超时计数与连接超时；
- 经典搜索：`startDiscovery` 返回值、`ACTION_DISCOVERY_STARTED/FINISHED`、看到的其它设备数量（最多记录 20 个）以及是否发现目标；经典类型设备还支持直接用该地址发起一次 LE GATT 探测；
- 每 5 秒一条 `DiagTick` 汇总三路状态；10 秒仍无读数时输出一条 `DiagHint` 自动判断（无任何扫描结果 / 有广播但未匹配 / 已匹配但 GATT 未连通等）。

复现后收集日志的步骤：保持设备在系统蓝牙里已连接 → 打开本应用进入该设备的雷达页，停留 15–30 秒 → 返回首页 → 右上角 ⓘ → 诊断日志 → 分享日志（或先复制）。也可以直接看「关于」页的入口。调试时 `adb logcat -s BtRadar` 也能看到同样内容。

---

## 三、多语言支持

应用支持 **简体中文、繁體中文、English** 三种语言：

- **跟随系统**（默认）：使用系统语言；繁体中文地区（台湾、香港、澳门）自动显示繁體中文，其他未支持的语言回退英文。
- **应用内切换**：设备列表右上角 ⓘ →「语言」，可选「跟随系统 / 简体中文 / 繁體中文 / English」，选择后立即生效并记住（保存在本地偏好设置）。
- Android 13+ 还会在系统「设置 → 应用 → 蓝牙雷达 → 语言」里列出这三种语言（通过 `android:localeConfig` 声明，文件 `res/xml/locales_config.xml`）。

资源组织：

```
res/values/strings.xml              英文（默认，兜底）
res/values-b+zh+Hans/strings.xml    简体中文
res/values-b+zh+Hant/strings.xml    繁體中文
```

实现要点：

- 所有界面文案（含设备类型、连接协议标签、距离、接近度档位、信号源状态、隐私政策、打赏页）都在字符串资源里，代码中不再硬编码中文；三套资源键完全一致（128 个键）。
- `TargetDevice.connectedProfiles` 用 `ProfileTag` 枚举（带 `labelRes`）表达，界面按当前语言解析；设备名为空时界面显示「未知设备」。
- 语言覆盖在 `MainActivity.attachBaseContext` 里通过 `AppLocale.wrap(base)` 完成（`createConfigurationContext`）；「跟随系统」时不覆盖，交给系统（含系统级应用语言设置）。切换语言后 `recreate()`，`rememberSaveable` 会保留当前页面（例如停在关于页看到新语言）。

---

## 四、打赏支持

- 入口：首页标题右侧「打赏」快捷入口，以及设备列表右上角 ⓘ →「关于」→「打赏支持」。页面提供 **微信支付 / 支付宝** 两个标签页，展示收款码与扫码提示。
- v1.1.6 起打赏页增加「你的打赏用在哪里」用途说明和「分享给朋友」按钮（不想打赏也能帮忙传播），并收紧排版使收款码、用途说明和分享按钮在一屏内完整显示。
- 打赏完全自愿，不解锁任何功能，应用内不接入任何支付 SDK，也不接触支付信息；应用本身不申请网络权限。
- 应用内已内置真实的微信支付与支付宝收款码（`BtRadar/app/src/main/res/drawable-nodpi/donate_wechat.png`、`donate_alipay.png`，均为 1024×1024 白底方图）：

  | 文件 | 用途 | 来源 |
  | --- | --- | --- |
  | `donate_wechat.png` | 微信支付 | 微信收款码海报 → 裁出二维码与姓名项 |
  | `donate_alipay.png` | 支付宝 | 支付宝收款码海报 → 裁出二维码与姓名项 |

  两张图均由 `BtRadar/tools/prepare_donate_qr.py` 处理：自动识别二维码与下方姓名项，**对姓名区域做马赛克打码**，再合成 1024×1024 的方形纯白画布（二维码 760 px，四周静区充足）。
  原始海报含个人信息，未存入仓库；若以后要换码，把新海报放到仓库外的临时位置重新执行即可：

  ```bash
  cd BtRadar
  python tools/prepare_donate_qr.py wechat /path/to/wechat.png app/src/main/res/drawable-nodpi/donate_wechat.png
  python tools/prepare_donate_qr.py alipay /path/to/alipay.png app/src/main/res/drawable-nodpi/donate_alipay.png
  ```

  处理后可自行用手机扫码验证；**不要将含真实姓名 / 头像的原始海报或收款码提交到公开仓库**。占位图生成脚本 `BtRadar/tools/make_donate_placeholders.py` 仅作备用。
- 想改打赏文案，改三套 `strings.xml` 里的 `donate_*` 键；想改入口说明改 `about_donate_*`。
- 应用内「分享给朋友」的链接来自 `util/AppConfig.kt`：`DOWNLOAD_URL` 为 GitHub Releases 最新版页面，`MIRROR_URL` 为国内镜像下载页；分享文案 `about_share_text` 同时包含两者。

---

## 五、以个人开发者身份发布

### 发布签名

- 密钥库：`BtRadar/keystore/btradar-release.jks`（PKCS12，RSA 4096，有效期约 30 年，别名 `btradar`）
- 口令与路径：`BtRadar/keystore.properties`（已 `.gitignore`，权限 600）
- 证书 SHA-256 指纹：`ff5d990d0113e4fe8ebacfefb493886a73a59449953f4fad7511f0211aa2ac54`（`CN=Eric, OU=Personal, O=BtRadar, C=CN`）
- `app/build.gradle.kts` 的 `release` 构建类型读取 `keystore.properties` 并使用 `signingConfigs.release`；缺少该文件时退回 debug 签名方便本地编译。v1.1.6 的 APK 已用 v2 + v3 方案签名（`apksigner verify` 通过）。
- **务必备份** `keystore/btradar-release.jks` 与 `keystore.properties`（例如加密存到网盘 / U 盘）。丢失后将无法为 `com.eric.btradar` 发布可覆盖升级的新版本。

### 发布内容清单

| 内容 | 位置 |
| --- | --- |
| 签名 APK | 工作区根 `BtRadar-v1.1.6.apk`（与 `BtRadar/app/build/outputs/apk/release/app-release.apk` 一致），同时上传到 GitHub Releases |
| GitHub 仓库 / Releases | <https://github.com/pekingchanghai/BtRadar>（公开仓库，MIT；`BtRadar-v*.apk` 不入库，只作为 Release 附件分发） |
| GitHub Actions 持续集成 | `.github/workflows/android.yml`：每次 push / PR 自动跑 `testDebugUnitTest` 与 `assembleDebug`，上传 debug APK 与截图 artifact |
| 下载 / 发布页（双语、更新日志、开发者介绍、分享二维码） | `download/index.html`，已发布到 <https://btradar-download.app.workbuddy.host/?sharecode=XEQ2BINTOV>；页面上的下载按钮与分享链接均指向 GitHub Releases |
| 隐私政策（双语网页） | `download/privacy.html` → <https://btradar-download.app.workbuddy.host/privacy.html>；应用内「关于 → 隐私政策」有对应本地化文本 |
| 界面截图（15 张，三种语言） | `screenshots/` |
| 分享二维码 | `download/qr.svg`（指向 GitHub Releases） |
| 推广素材与方案 | `promo/`（`推广方案.md`、`应用商店投稿包.md`、`社区投稿文案.md`、图标 / 宣传图 / 海报 / 社交卡片；`promo/make_assets.py` 可重新生成图片） |

### 发新版本时的步骤

1. 改 `BtRadar/app/build.gradle.kts` 的 `versionCode`（+1）与 `versionName`；同步 `util/AppConfig.kt` 的 `FALLBACK_VERSION`。
2. `./gradlew testDebugUnitTest assembleRelease assembleDebug`，确认测试通过、`apksigner verify` 通过。
3. 把 `app-release.apk` 复制为 `BtRadar-v<版本>.apk`（放工作区根；**不再需要**放进 `download/`）。更新 `download/index.html` 里的版本号、SHA-256、下载链接（`https://github.com/pekingchanghai/BtRadar/releases/latest/download/BtRadar-v<版本>.apk`，文件名随版本变化，务必同步改）、更新日志与二维码（二维码指向 `releases/latest`，一般无需重生成），并更新 README。
4. 提交并推送源码到 GitHub（`git add -A && git commit -m "Release v<版本>" && git push`），等待 Actions 通过；然后创建 tag 与 Release，附上签名 APK：
   ```bash
   gh release create v1.1.6 BtRadar-v1.1.6.apk --title "BtRadar v1.1.6" --notes-file <更新说明>
   ```
   注意 `.gitignore` 已排除 `BtRadar-v*.apk`、`download/` 里的 APK，以及 `keystore/` 和 `keystore.properties`，推送前用 `git status` 确认没有密钥入库。
5. 确认 Release 已发布后，重新发布 `download/` 镜像页（下载页链接不变，页面上的下载按钮会跳到 GitHub Releases；旧版本 APK 文件从 `download/` 删除即可）。
6. 备份 keystore。

---

## 六、工作原理

Android 并没有一个「读取任意已连接设备 RSSI」的通用接口，所以应用同时尝试三路来源，谁先给出读数就用谁：

1. **BLE GATT 轮询（主力）**
   对该设备发起 BLE 连接（`connectGatt`），连上后每 0.5 秒调用一次 `readRemoteRssi()`，
   回调里拿到 RSSI。适合双模设备（大多数 TWS 耳机、手环、防丢器都支持 BLE）。
   断线自动重连；连续失败 3 次则标记为「不可用」。
2. **BLE 广播监听**
   用低延迟模式扫描（`SCAN_MODE_LOW_LATENCY`）该地址的广播包，从 `ScanResult.rssi` 实时取值。
   设备还在广播时无需连接即可持续得到 RSSI。
3. **经典蓝牙搜索（兜底）**
   如果 2.8 秒内上面两路都没有结果，且设备支持经典蓝牙，则开始 `startDiscovery()`，
   从 `BluetoothDevice.ACTION_FOUND` 广播的 `EXTRA_RSSI` 取值，每轮约 12 秒。
   适合只有经典蓝牙的设备（部分老耳机、音箱）。

每一路的状态都会显示在雷达页的「信号源」卡片上；读数无效（≥0 或 ≤-127）会被丢弃。
界面状态由 `StateFlow` 驱动：原始读数做 EMA 平滑（α=0.3），保留最近 60 秒历史。

**几点实现细节**

- **提示音从手机扬声器出，而不是耳机**：定位时耳机往往正连着手机，普通播放会被路由到耳机里「自己响给自己听」。
  应用用 `AudioTrack` 实时合成正弦波（越近音调越高 620→1720 Hz、间隔越短 1.25s→0.15s），
  并通过 `setPreferredDevice(内置扬声器)` 强制走手机喇叭；同时不申请音频焦点，不会打断耳机里的音乐。
- **省电与生命周期**：退到后台（`onStop`）时停止 GATT、扫描、discovery、提示音和震动；回到前台自动恢复。
  定位页保持屏幕常亮。
- **权限**：Android 12+ 只需 `BLUETOOTH_SCAN`（声明 `neverForLocation`，不用于推断位置）+ `BLUETOOTH_CONNECT`；
  Android 11 及以下使用旧蓝牙权限 + 定位权限。设备列表通过 `BluetoothManager.getConnectedDevices` 汇总
  A2DP / HEADSET / GATT / GATT_SERVER / HID_HOST / A2DP_SINK / HEADSET_CLIENT 等 profile 的连接状态。
- **不联网**：没有网络权限，没有第三方 SDK，所有数据只在本机内存里。

---

## 七、局限与注意事项

- **RSSI 很“抖”**：受人体遮挡、握持姿势、墙体、设备发射功率影响，同一位置上下浮动 5~10 dB 很正常。
  请缓慢移动、多换方向，用「平滑」值和「峰值」综合判断，不要只看某一个瞬时读数。
- **距离是估算**：按对数路径损耗模型 `d = 10^((TxPower − RSSI) / (10·n))` 粗算（TxPower 取 -60 dBm@1m，n=2.2），
  只适合判断「相对远近」，不能当卷尺用。
- **部分设备读不到**：如果三路信号源都显示「不可用」，说明这台设备的系统蓝牙栈不允许读取它的 RSSI
  （例如某些只支持经典蓝牙且已停止可发现/可查询的设备，或系统限制）。点击右上角刷新可重试。
- **经典搜索较慢**：一轮约 12 秒才更新一次，且个别机型在搜索瞬间可能让音频轻微卡顿——这是经典蓝牙 inquiry 的固有特性；
  BLE 两路正常工作时不会启动经典搜索。
- **不要用于安全用途**：信号可以被反射、遮挡，距离估算也不精确，仅适合在室内「找东西」。

---

## 八、从源码构建

环境：JDK 17+（本机为 JDK 21）、Android SDK（Platform `android-37.2`、Build-Tools 37.x）。`local.properties` 里 `sdk.dir` 指向本机 SDK 路径。

```bash
cd BtRadar
./gradlew assembleDebug      # 调试版：app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # 发布版（R8 压缩 + 发布签名，约 1.51 MB）
./gradlew testDebugUnitTest  # 单元测试 + 多语言资源测试 + 三语言 Compose 渲染截图（输出到 app/build/screenshots/）
```

测试说明：

- `SignalMathTest`：距离模型、接近度分档、颜色插值等纯逻辑断言。
- `LocaleResourcesTest`：验证 `en / zh-CN / zh-TW / fr-FR`（回退英文）下字符串解析正确，包括简体 / 繁体差异与格式化参数。
- `ScreenshotTest`（简体中文）、`ScreenshotEnTest`（English）、`ScreenshotHantTest`（繁體中文）：
  在 JVM 上用 Robolectric 原生图形（`@GraphicsMode(NATIVE)`）真实组合并绘制
  `DeviceListContent` / `RadarContent` / `AboutContent` / `DonateContent` / `PrivacyContent` 并导出 PNG；同时保证界面在各种状态下不会抛异常。
  （开发机上的 Android 模拟器软件渲染与 API 36/37 系统镜像的 SurfaceFlinger 不兼容，故用这种方式做界面渲染验证。）

- 只有 **调试版** 的设备列表底部会出现「调试预览 · 进入演示模式（模拟信号）」入口：
  不接真实蓝牙设备也能查看雷达页的完整动效、图表与提示音节奏（模拟信号在 -88 ~ -50 dBm 之间起伏）。
  发布版不包含该入口。
- 技术栈：AGP 9.5.3（内置 Kotlin）、Gradle 9.6.1、Kotlin 2.5.0 的 Compose 编译器插件、Compose BOM 2026.12.00（Material3）。
  没有使用图标库或图表库，刻度盘、曲线、图标均为自绘 / 矢量路径；打赏收款码是唯一的位图资源。

### 代码结构

```
BtRadar/app/src/main/
├── AndroidManifest.xml              # 权限、localeConfig 声明
├── java/com/eric/btradar/
│   ├── MainActivity.kt              # 入口、语言 Context 包装、页面路由（列表/雷达/关于/打赏/隐私）
│   ├── MainViewModel.kt             # 设备列表 / 选中设备 / 提示音开关 / 演示模式
│   ├── audio/Sonar.kt               # 声呐提示音（AudioTrack 实时合成 + 扬声器路由）+ 震动
│   ├── bt/
│   │   ├── BtModels.kt              # TargetDevice / DeviceKind / ProfileTag
│   │   ├── BtDeviceRepository.kt    # 已连接 + 已配对设备枚举
│   │   └── RssiLocator.kt           # 三路 RSSI 采集引擎、状态机、平滑与历史
│   ├── ui/
│   │   ├── DeviceListScreen.kt      # 设备列表页（容器 + DeviceListContent 无状态内容）
│   │   ├── RadarScreen.kt           # 雷达定位页（RadarScreen 容器 + RadarContent 无状态内容）
│   │   ├── AboutScreen.kt           # 关于页（开发者信息、打赏/分享入口、语言切换弹窗）
│   │   ├── DonateScreen.kt          # 打赏页（微信 / 支付宝收款码）
│   │   ├── PrivacyScreen.kt         # 隐私政策页
│   │   ├── SignalLabels.kt          # 接近度 / 距离的本地化文案
│   │   ├── components/RadarDial.kt  # 刻度盘（Canvas：刻度弧、扫描扇面、脉冲波纹）
│   │   ├── components/Sparkline.kt  # 最近 60 秒 RSSI 曲线
│   │   ├── components/Icons.kt      # 自绘矢量图标
│   │   └── theme/                   # 暗色主题与配色
│   └── util/
│       ├── SignalMath.kt            # RSSI → 接近度 / 距离 / 颜色 / 档位（纯数学）
│       ├── AppLocale.kt             # 语言设置与 Context 包装
│       └── AppConfig.kt             # 下载链接、兜底版本号
└── res/
    ├── values/strings.xml           # 英文（默认）
    ├── values-b+zh+Hans/strings.xml # 简体中文
    ├── values-b+zh+Hant/strings.xml # 繁體中文
    ├── xml/locales_config.xml       # Android 13+ 应用语言列表
    └── drawable-nodpi/donate_*.png  # 收款码（真实收款码，姓名已打马赛克）

BtRadar/app/src/test/java/com/eric/btradar/
├── SignalMathTest.kt                # 信号换算单元测试
├── LocaleResourcesTest.kt           # 多语言资源测试
├── ScreenshotTest.kt                # 简体中文界面渲染截图
├── ScreenshotEnTest.kt              # 英文界面渲染截图
└── ScreenshotHantTest.kt            # 繁体中文界面渲染截图

BtRadar/tools/make_donate_placeholders.py  # 生成占位收款码图片（备用）
BtRadar/tools/prepare_donate_qr.py         # 把真实收款码海报裁成方形图并对姓名打马赛克
download/                                 # 发布站点源文件（index.html / privacy.html / APK / 预览图 / qr.svg）
```
