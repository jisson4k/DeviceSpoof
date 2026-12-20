# Changelog

## 0.5.2
- 增加应用列表使用说明：列表没有目标 App 时，提示检查 LSPosed 模块/作用域、启动目标 App，并在必要时触发相关信息读取接口后刷新。
- 明确列表为 Hook 触发登记记录，不是实时 Scope 同步。


## 0.5.1
- Per-package independent configuration snapshots.
- Three application states: unconfigured, configured/enabled, configured/paused.
- Hook-load registration list (not a live LSPosed scope mirror).
- Preserve configuration when an app is no longer in scope.
- Template snapshots no longer auto-link to app configurations.
- MCC/MNC pair fields and operator-code hooks.
- Paired carrier randomizer and Wi-Fi SSID randomizer.

## 0.4.0
- LSPosed scope is the activation/target selection mechanism.
- Local templates and optional per-app assignment.
- Carrier name, country ISO, Wi-Fi SSID hooks and diagnostics.


## 0.5.3
- 新增每应用独立 Android ID 配置，支持手动输入与随机生成。
- Hook `Settings.Secure.getString()`，仅在读取 `ANDROID_ID` 时替换返回值。
- Android ID 留空时保持系统原始结果；输入值校验为 16 位十六进制。
- 更新管理器功能说明与版本号。
