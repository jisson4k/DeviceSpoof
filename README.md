# Offline Device Mask 0.5.3

独立 Android / LSPosed Modern Xposed 模块，最低 Android 9.0（API 28），使用 libxposed API 101，compileSdk/targetSdk 36。运行时离线，无账号、激活、广告、统计、远程配置或网络请求。管理界面和 Hook 入口合并在同一个 APK。

## 0.5.3 更新

- 新增每应用独立 Android ID 配置，支持手动输入和随机生成。
- Android ID 留空时保持系统原始返回值；输入校验为 16 位十六进制。
- Hook 仅拦截 `Settings.Secure.getString()` 的 `ANDROID_ID` 查询，不修改系统真实 ID。

## 0.5.2 更新

- 在管理器内增加“应用列表使用说明”：找不到目标 App 时，先确认 LSPosed 模块与作用域勾选，再启动目标 App；若仍未出现，进入会读取 SIM/运营商/Wi-Fi 信息的页面后刷新列表。
- 明确应用列表是 Hook 触发登记列表，不承诺实时同步 LSPosed Scope。

## 0.5.1 更新

- 将应用配置改为每个目标包名独立保存，不再用一个全局启用开关控制全部目标应用。
- 新增三种状态：未配置、已配置并启用、已配置但暂停。
- 首次被 Hook 加载并调用受支持 API 的目标应用会登记到控制器列表。
- 取消 LSPosed 勾选不会删除配置；重新勾选并再次启动后可重新登记。
- 模板保存为预设；应用配置保存时复制字段快照，后续修改模板不会联动覆盖应用配置。
- 增加 MCC/MNC 成对配置与 `getNetworkOperator()` / `getSimOperator()` Hook。
- 随机运营商使用成对的国家、MCC、MNC 数据；随机 Wi-Fi SSID；随机结果只填入编辑框，保存前可检查。

## Scope 列表限制

普通模块管理 APP 没有可依赖的公开接口来完整、实时读取 LSPosed Manager 当前勾选清单。因此本版使用 Hook 加载登记列表：应用必须在 LSPosed 中勾选，并至少启动且调用一次本模块支持的 API，才会出现在列表中。它不是 LSPosed Scope 的实时镜像。取消勾选后旧配置保留；旧登记记录可能继续显示，直到应用卸载或本地数据清理。该限制不会让未勾选应用加载 Hook。

## Hook 范围

- `TelephonyManager.getNetworkOperatorName()` / `getSimOperatorName()`
- `TelephonyManager.getNetworkCountryIso()` / `getSimCountryIso()`
- `TelephonyManager.getNetworkOperator()` / `getSimOperator()`（MCC+MNC 拼接）
- `WifiInfo.getSSID()`
- `Settings.Secure.getString(ContentResolver, ANDROID_ID)`（仅当 setting name 为 `android_id` 时替换）

仅影响目标应用通过这些 API 读取到的值，不改变真实 SIM、基带或硬件。MCC/MNC 的有效性取决于目标 API、系统版本和运营商实现；内置随机数据用于测试，不保证模拟真实订阅状态。Android ID 支持每应用独立配置，Hook `Settings.Secure.getString(contentResolver, ANDROID_ID)`；其他读取路径、应用缓存或其他标识 API 不保证覆盖。暂不实现 IMEI、IMSI、序列号、MAC/BSSID、GPS、广告 ID 等标识或定位字段。

## 配置与安全

- 管理器与 Hook 同处一个 APK。
- 配置保存在模块自身 SharedPreferences；目标进程通过导出的 ContentProvider 读取自身包名对应的配置。
- Provider 根据 Binder UID 解析调用方包名，只返回该调用方自己的配置；诊断写入也校验调用 UID 是否拥有所报包名。导出 Provider 仍不是系统级隔离边界，配置只应放置非敏感测试值。
- 配置保存/暂停后需要强制停止并重启目标应用，Hook 在进程启动期间缓存配置。
- 未配置或暂停状态下，Hook 调用原始系统方法。

## 构建

需要 Android Studio、Android SDK Platform 36、JDK 17。打开项目目录并同步 Gradle；选择 Build > Build APK(s)。首次构建需要下载 Android Gradle Plugin、Kotlin 插件和 libxposed API 依赖。本源码包未附 Gradle Wrapper，也未在交付环境执行 Android SDK 编译；请在本地 Android Studio 构建验证。

## 使用

1. 编译安装 APK。
2. 在 LSPosed 中启用模块，并勾选要测试的目标应用。
3. 启动目标应用并触发其读取运营商/Wi-Fi 信息的功能，使模块登记该应用。
4. 打开 Offline Device Mask，在应用列表选择该应用，编辑字段并保存。
5. 强制停止目标应用后重新启动。
6. 可暂停配置；暂停保留配置，恢复后重新启动目标应用即可再次应用。

Android 9–16 的实际 Hook 命中情况取决于 ROM、LSPosed 版本、目标应用调用路径和系统权限，需要在真实设备验证。


## Android ID（v0.5.3）
管理器支持为每个目标应用单独设置 16 位十六进制 Android ID，也可随机生成。留空表示不替代。Hook 目标为 `Settings.Secure.getString(contentResolver, ANDROID_ID)`；其他读取路径（例如直接访问底层服务、应用自行缓存或其他标识 API）不保证覆盖。此功能只改变目标进程通过该 API 取得的返回值，不修改系统真实 Android ID。保存/暂停/恢复后均需强制停止并重启目标应用。
