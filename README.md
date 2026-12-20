# 设备伪装（DeviceSpoof）

一个 Xposed / LSPosed 模块，功能参考「Device Mask」：按应用把设备型号、标识、网络与运营商信息伪装成另一台设备，所有改动只对勾选的目标应用生效，不修改系统本身。

## 功能

- **机型库（v1.2.0，20 个品牌 · 167 款）**：数据在 `assets/models.json`，全部来自公开的真实设备指纹（TheFreeman193/PIFS），Build 字段（BRAND / MANUFACTURER / MODEL / DEVICE / PRODUCT / ID / FINGERPRINT）原样保留；机型库未提供的 board / hardware / display / bootloader 留空不写入。品牌：三星、Google、小米、红米、华为/荣耀、金立、一加、魅族、中兴、努比亚、传音 Infinix、摩托罗拉、索尼、华硕、联想、HTC、LG、TCL、诺基亚、酷派。可用 `tools/gen_models.js`（配合 `tools/pifs.csv`）重新生成。
- **两级机型选择（v1.2.0）**：点「选择机型」弹出对话框，顶部为模糊搜索框（支持品牌名、机型名、型号代码、设备代号，空格分词），上方为品牌框、下方为该品牌的型号框，点型号直接填充并关闭；不可用字段自动清空。
- **GPS 定位伪装 + 地图选点（v1.3.0）**：新增字段 `GPS 纬度 Latitude` / `GPS 经度 Longitude`。选择或随机国家/地区时，自动填入该国首都坐标（103 个国家/地区全部内置首都名称与坐标）；点纬度右侧「地图选点」打开对话框：顶部可搜索内置离线地名库（`assets/places.json`，各国首都 + 主要城市），中部内嵌 Leaflet + OpenStreetMap 瓦片地图（可点击/拖动标记选点，瓦片需联网，无网时仍可选点），底部经纬度可直接手动输入。Hook 点：`LocationManager.getLastKnownLocation / getLastLocation`、`Location.getLatitude / getLongitude`。仅影响 `android.location` 框架 API，Google Play 服务 `FusedLocationProviderClient` 的定位来自 GMS 进程，无法拦截。
- **一键随机**：从全部 167 款机型中随机 + 随机 Android ID / IMEI（带 Luhn 校验位）/ MEID / 序列号 / Wi-Fi MAC / BSSID / SSID / 蓝牙 MAC。
- **国家/地区档案（103 个）**：亚洲 40、非洲 12、北美 3、南美 10、欧洲 34、大洋洲 4；运营商代码、运营商名称、国家码、IMSI、ICCID、手机号、时区、语言一起切换并保持自洽。
- **语言地区下拉 + 模糊搜索**：语言地区字段右侧点「选择」打开下拉列表，可按 `en`、`日本`、`zh-TW` 等关键字模糊搜索；选中后**自动把时区设为该地区默认时区**（如 `ja-JP → Asia/Tokyo`）。手动输入语言地区后失焦也会自动匹配。
- **生效应用模糊搜索**：生效应用选择框顶部有搜索框，可按应用名或包名模糊搜索（支持空格分词），勾选状态在过滤时不会丢失。
- **按应用单独配置（v1.4.0，继承默认 + 单独覆盖）**：所有已勾选的生效应用默认共用一份「默认配置」；首页「当前编辑：默认配置」按钮可切换配置对象——选择「为某个已生效应用单独配置」会先复制一份默认配置作为该 APP 的初始配置，修改并保存后只对该 APP 生效，其它 APP 继续跟随默认。单独配置过的 APP 可随时点「恢复为跟随默认」删除。配置同步时远程偏好写入 `json_blob`（默认）与 `app_blobs`（`{包名: blob}`）；目标进程优先取自己包名的单独配置，没有则用默认配置；单独配置是否生效仍以默认配置的 `targets` 白名单为准。
- **运营商 / 定位加强（v1.4.1）**：运营商相关除 `TelephonyManager.getSimOperator / getSimOperatorName / getNetworkOperator / getNetworkOperatorName / getSimCountryIso` 外，新增拦截 `TelephonyManager.getSimCarrierIdName / getSimSpecificCarrierIdName`、`ServiceState.getOperatorAlphaLong / getOperatorAlphaShort / getOperatorNumeric`、`SubscriptionInfo.getCarrierName / getDisplayName / getIsoCountryCode / getCountryIso / getMcc / getMnc / getMccString / getMncString`（覆盖通过 `SubscriptionManager` 读取运营商的 APP）。定位新增 `LocationManager.getCurrentLocation(...)`（Android 11+ 异步回调接口）。仍无法拦截 Google Play 服务 FusedLocationProviderClient 与 TelephonyCallback 推送。
- **网卡 MAC 补漏（v1.4.3）**：新增 Hook `java.net.NetworkInterface.getHardwareAddress()`，对 `wlan* / eth* / swlan* / ap* / p2p*` 接口返回配置的 `wifi_mac`，防止设备信息类 APP 绕过 `WifiInfo.getMacAddress()` 读到真实 Wi-Fi MAC。
- **逐项开关**：每个字段前有复选框，只对勾选且非空的字段生效。
- **生效应用**：可指定只对某些应用生效；不选时作用于 LSPosed 作用域内的全部应用。
- **配置同步**：通过 `XSharedPreferences` + 模块导出的 `ContentProvider` 双通道把配置传给被 Hook 的应用。

## 实现方式（v1.1.0 起）

- 使用 **LSPosed 现代 API（libxposed API 101）**：`META-INF/xposed/module.prop`（`minApiVersion=101`）+ `META-INF/xposed/java_init.list`（入口 `com.devicespoof.module.ModuleMain`），不再使用旧版 Xposed API 82。
- 配置走 LSPosed **远程偏好**：模块 App（`App` + `RemotePrefs`）通过 `io.github.libxposed:service` 的 `XposedServiceHelper` 连接框架，用 `XposedService.getRemotePreferences("devicespoof")` 写入；目标进程用 `XposedInterface.getRemotePreferences("devicespoof")` 读取。依赖合并进清单的 `io.github.libxposed.service.XposedProvider`（authority=`com.devicespoof.module.XposedService`）。
- 读不到远程偏好时退回 `ContextWrapper.attachBaseContext` + `ConfigProvider` 兜底。
- 保存配置使用同步 `commit()` 落盘，避免刚保存就打开目标应用时读到旧配置。
- 日志统一写入 LSPosed 日志，标签 `DeviceSpoof`（成功时可见 `hooked <包名> with N fields`）。

## 覆盖的 Hook 点

| 分类 | Hook 点 |
| --- | --- |
| Build | `Build.BRAND / MANUFACTURER / MODEL / DEVICE / PRODUCT / BOARD / HARDWARE / DISPLAY / ID / BOOTLOADER / FINGERPRINT / SERIAL`、`Build.getSerial()` |
| 系统属性 | `android.os.SystemProperties.get(...)`（`ro.product.*`、`ro.serialno`、`ro.build.fingerprint`、`persist.sys.timezone` 等） |
| 设备标识 | `Settings.Secure.getString(..., "android_id")` / `getStringForUser`、`TelephonyManager.getDeviceId / getImei / getMeid` |
| 网络 | `WifiInfo.getMacAddress / getBSSID / getSSID`、`BluetoothAdapter.getAddress` |
| SIM / 运营商 | `TelephonyManager.getSubscriberId / getSimSerialNumber / getSimOperator / getSimOperatorName / getNetworkOperator / getNetworkOperatorName / getSimCountryIso / getNetworkCountryIso / getLine1Number / getMsisdn` |
| 系统环境 | `TimeZone.getDefault()`、`Locale.getDefault()` |

## 目录结构

```
DeviceSpoof/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── assets/xposed_init              # Xposed 入口类声明
│   ├── java/com/devicespoof/module/
│   │   ├── MainActivity.kt             # 配置界面（纯代码构建 UI）
│   │   ├── HookEntry.kt                # IXposedHookLoadPackage 入口
│   │   ├── HookEngine.kt               # 各项 Hook 实现
│   │   ├── ConfigProvider.kt           # 配置读取 ContentProvider
│   │   ├── Presets.kt                  # 机型/国家预设 + 随机生成器
│   │   └── Schema.kt                   # 字段定义与配置打包
│   └── res/values/{strings,colors,styles}.xml
├── build.gradle.kts / settings.gradle.kts
└── .github/workflows/build.yml         # GitHub Actions 自动构建
```

## 构建

本地（需 JDK 17 + Android SDK 35）：

```bash
gradle assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

或推送到 GitHub 后由 Actions 自动构建，在 Actions 的 Artifacts 里下载 `DeviceSpoof-debug`。

## 使用

1. 在 LSPosed（或 Xposed）管理器中启用「设备伪装」，勾选需要伪装的目标应用（作用域）。
2. 打开「设备伪装」，点「选择机型」或「随机全部」，按需调整字段开关；在「生效应用」里可进一步限定应用（不选 = 作用域内全部）。
3. 点「保存并应用」。
4. **强行停止目标应用**（设置 → 应用 → 强行停止）再重新打开。

## 已知限制

- 只影响被 Hook 应用通过 Java/Kotlin 层读取到的值；应用若带反调试/反 Hook 检测（校验 `/proc`、maps、签名、原生层直读 syscall），可能被识别。
- 原生层直读 `/proc/cpuinfo`、`/sys` 等文件的内容未做伪装。
- GPS 位置、eSIM/EID、OAID、CPU/GPU 渲染器信息未包含在本版本中。
- IMEI / IMSI / SIM 相关字段只在目标应用有对应读取权限时才会被读取，伪装本身不会授予权限。