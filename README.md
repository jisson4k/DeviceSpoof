# Offline Device Mask (development preview 0.1.0)

独立的 Android / LSPosed 模块项目，面向 Android 16（compileSdk/targetSdk 36），采用 Modern libxposed API 102。无账号、激活、试用、广告、统计或网络请求。

## 当前版本的安全范围

这是一个**隐私测试/应用兼容性测试**起步版，只覆盖目标应用读取到的展示字段：

- `TelephonyManager.getNetworkOperatorName()` / `getSimOperatorName()`
- `TelephonyManager.getNetworkCountryIso()` / `getSimCountryIso()`
- `WifiInfo.getSSID()`

不会修改真实硬件或 SIM 信息，也不实现 IMEI、IMSI、MEID、序列号、Android ID、MAC/BSSID、GPS、广告 ID 等唯一标识/定位字段。不会用于规避应用授权、试用限制、设备封禁或风控。

## 项目结构

- `app/`：管理界面、离线配置存储、受限只读 ContentProvider、LSPosed Hook 入口。
- `META-INF/xposed/`：Modern Xposed API 模块元数据、入口类和空的初始 scope。

Modern libxposed 模块的管理界面与 Hook 入口通常打包在**同一个 APK**；LSPosed Manager 负责选择作用域，不需要把 Hook 代码做成另一个独立 APK。

## 构建

1. 安装 Android Studio（建议 Meerkat 或更新版本）、Android SDK Platform 36、Build Tools 36.x 和 JDK 17。
2. 用 Android Studio 打开本目录。
3. 等待 Gradle 同步（需访问 Google Maven、Maven Central 获取 Android Gradle Plugin、Kotlin 插件和 `io.github.libxposed:api:102.0.0`）。
4. 选择 `Build > Build Bundle(s) / APK(s) > Build APK(s)`。
5. 安装 `app/build/outputs/apk/debug/app-debug.apk`。

本交付环境没有安装 Gradle，也没有 Android SDK，且无法联网下载依赖，因此这里交付的是完整源码工程，**没有声称已成功编译或实机验证**。

## 安装和启用

1. 安装生成的 APK。
2. 打开 Offline Device Mask，填写目标应用的完整包名（可用逗号分隔），设置展示字段并保存。
3. 在 LSPosed Manager 中启用 Offline Device Mask 模块，并把相同目标应用加入模块作用域。
4. 强制停止目标应用后重新打开。
5. 目标应用通过上述 Android API 读取到替代展示值时才会生效；直接读取系统属性、native API、缓存值或其他 API 的应用不受影响。

## 数据与权限

- 所有设置保存在模块自身的 SharedPreferences。
- Hook 进程通过只读 ContentProvider 获取设置。Provider 会校验 Binder 调用 UID 对应的包名是否在用户配置的目标包名列表中；非目标调用者会被拒绝。
- APK 不声明 INTERNET 权限；源码没有网络客户端。
- 不要求系统级 scope，不要把本模块勾选到 `system` 或 `android` 进程。

## 兼容性说明

该工程使用 Modern Xposed API 102，要求支持 API 102 的 LSPosed 版本。Android 16 使用 API 36。不同 ROM、Android 安全补丁和目标应用可能改变 API 调用路径。当前版本是开发预览，必须在备用设备/可恢复环境中测试。

## 后续建议

下一步应先在一款自有测试应用中验证 provider 访问、Hook 命中与日志，再扩展更多非敏感展示字段。不要将字段覆盖范围扩大到用于身份认证、设备风控或位置判定的唯一标识。
