package com.devicespoof.module.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.devicespoof.module.MirageViewModel
import com.devicespoof.module.T
import com.devicespoof.module.ui.components.AppIconCache
import com.devicespoof.module.ui.components.MirageSnackbarHost
import com.devicespoof.module.ui.screens.CountryCarrierPickerScreen
import com.devicespoof.module.ui.screens.HomeScreen
import com.devicespoof.module.ui.screens.LocalePickerScreen
import com.devicespoof.module.ui.screens.MapPickerScreen
import com.devicespoof.module.ui.screens.ModelPickerScreen
import com.devicespoof.module.ui.screens.MultiAppsPickerScreen
import com.devicespoof.module.ui.screens.ProfileScreen
import com.devicespoof.module.ui.screens.SandboxScreen
import com.devicespoof.module.ui.screens.SettingsScreen
import com.devicespoof.module.ui.theme.MirageDialogShape
import com.devicespoof.module.ui.theme.MirageThemeTokens

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MirageApp(
    viewModel: MirageViewModel,
    onRecreateActivity: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val navController = rememberNavController()
    val context = LocalContext.current
    val sem = MirageThemeTokens.colors

    // Listen for ACTION_PACKAGE_REPLACED / PACKAGE_REMOVED to evict cached app icons immediately
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val pkg = intent?.data?.schemeSpecificPart ?: return
                AppIconCache.invalidate(pkg)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Throwable) {}
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
    ) {
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize()
        ) {
            composable("home") {
                HomeScreen(
                    state = state,
                    onToggleMaster = { viewModel.toggleMaster(it) },
                    onOpenProfile = { name ->
                        viewModel.openProfile(name)
                        navController.navigate("profile/${Uri.encode(name)}")
                    },
                    onActivateProfile = { viewModel.activateProfile(it) },
                    onDeactivateProfile = { viewModel.deactivateCurrentProfile() },
                    onCreateProfile = { viewModel.createNewProfile(it) },
                    onRenameProfile = { oldN, newN -> viewModel.renameProfile(oldN, newN) },
                    onDuplicateProfile = { n, c -> viewModel.duplicateProfile(n, c) },
                    onDeleteProfile = { n, wipe, handoff -> viewModel.deleteProfile(n, wipe, handoff) },
                    onResetProfile = { viewModel.resetLastProfile(it) },
                    onToggleTheme = { viewModel.toggleTheme() },
                    onSetLanguage = { viewModel.setLanguage(it, onRecreateActivity) },
                    onOpenSettings = { navController.navigate("settings") },
                    onOpenHelp = { viewModel.setHelpVisible(true) },
                    onRelink = { viewModel.relink() },
                    onCheckKernel = { viewModel.refreshKernel() },
                    onSetTimeLock = { on, v -> viewModel.setTimeLock(on, v) },
                    onSetLanguageLock = { on, v -> viewModel.setLanguageLock(on, v) }
                )
            }

            composable(
                route = "profile/{name}",
                arguments = listOf(navArgument("name") { type = NavType.StringType })
            ) { entry ->
                val name = Uri.decode(entry.arguments?.getString("name").orEmpty())
                ProfileScreen(
                    profileName = name,
                    state = state,
                    controller = viewModel.controller,
                    onBack = {
                        viewModel.leaveProfile()
                        navController.popBackStack()
                    },
                    onToggleLive = { on ->
                        if (on) viewModel.activateProfile(name)
                        else if (name == state.activePhoneName) viewModel.deactivateCurrentProfile()
                    },
                    onMakeLive = { viewModel.activateProfile(name) },
                    onRenameProfile = { oldN, newN -> viewModel.renameProfile(oldN, newN) },
                    onDuplicateProfile = { n, c -> viewModel.duplicateProfile(n, c) },
                    onExport = { viewModel.exportBackup(null) },
                    onDeleteProfile = { n, wipe, handoff -> viewModel.deleteProfile(n, wipe, handoff) },
                    onOpenModelPicker = { navController.navigate("pick_model") },
                    onRandomAll = { viewModel.randomAll() },
                    onOpenCountryPicker = { slot -> navController.navigate("pick_country/$slot") },
                    onAllOff = { viewModel.allFieldsOff() },
                    onOpenTargetsPicker = { navController.navigate("pick_targets") },
                    onOpenSandbox = { pkg, _ ->
                        if (state.viewingPhoneName != null) {
                            viewModel.showSnackbar(T("先启用此配置", "Make this profile live first"))
                        } else {
                            navController.navigate("sandbox/${Uri.encode(pkg)}")
                        }
                    },
                    onRemoveFromProfile = { pkg, lbl -> viewModel.removeFromCurrentProfile(pkg, lbl) },
                    onRemoveFromMirage = { pkg, lbl, wipe -> viewModel.removeAppFromMirage(pkg, lbl, wipe) },
                    onToggleGroup = { viewModel.toggleGroup(it) },
                    onUpdateField = { k, on, v -> viewModel.updateField(k, on, v) },
                    onGenerateField = { viewModel.generateField(it) },
                    onGenerateCells = { viewModel.generateCells(it) },
                    onCopyField = { k, v -> viewModel.copyField(k, v) },
                    onOpenLocalePicker = { navController.navigate("pick_locale") },
                    onOpenMapPicker = { navController.navigate("pick_map") }
                )
            }

            composable(
                route = "sandbox/{pkg}",
                arguments = listOf(navArgument("pkg") { type = NavType.StringType })
            ) { entry ->
                val pkg = Uri.decode(entry.arguments?.getString("pkg").orEmpty())
                val appLabel = state.appLabels[pkg] ?: viewModel.controller.appLabel(pkg)
                SandboxScreen(
                    pkg = pkg,
                    state = state,
                    controller = viewModel.controller,
                    onBack = { navController.popBackStack() },
                    onEnsureInit = { viewModel.ensureSandboxInit(pkg) },
                    onSwitchOrLaunch = { id, name, openApp ->
                        viewModel.switchSandboxProfile(pkg, appLabel, id, name, openApp)
                    },
                    onPinShortcut = { id, name -> viewModel.pinShortcut(pkg, id, name) },
                    onAddProfile = { name -> viewModel.addSandboxProfile(pkg, name) },
                    onRenameProfile = { id, name -> viewModel.renameSandboxProfile(pkg, id, name) },
                    onSaveIds = { id, values -> viewModel.saveSandboxIds(pkg, id, values) },
                    onDeleteProfile = { id, name, wipe -> viewModel.deleteSandboxProfile(pkg, appLabel, id, name, wipe) },
                    // 6.0.0 (E): with parked profiles, ask whether they stay on disk or are deleted
                    onRemoveFromMirage = { lbl, _ -> viewModel.askRemoveApp(pkg, lbl) },
                    onDismissSwitchError = { viewModel.dismissSandboxSwitchError() }
                )
            }

            composable("settings") {
                SettingsScreen(
                    state = state,
                    controller = viewModel.controller,
                    onBack = { navController.popBackStack() },
                    onStartPolling = { viewModel.startBoardPolling() },
                    onStopPolling = { viewModel.stopBoardPolling() },
                    onRecheck = { viewModel.recheckRoot() },
                    onToggleSystemWide = { viewModel.toggleSystemWide(it) },
                    onSetTimeLock = { on, v -> viewModel.setTimeLock(on, v) },
                    onSetLanguageLock = { on, v -> viewModel.setLanguageLock(on, v) },
                    onToggleAutoScope = { viewModel.toggleAutoScope(it) },
                    onOpenExcludes = { navController.navigate("pick_exclude") },
                    onSetMonitorActive = { viewModel.setMonitorActive(it) },
                    onToggleMonitorPause = { viewModel.toggleMonitorPause() },
                    onClearMonitor = { viewModel.clearMonitor() },
                    onSetMonitorFilter = { viewModel.setMonitorFilter(it) },
                    onSetMonitorQuery = { viewModel.setMonitorQuery(it) },
                    onExport = { pw -> viewModel.exportBackup(pw) },
                    onRequestImport = { viewModel.requestImportList() },
                    onImportPick = { file, pw -> viewModel.importBackup(file, pw) },
                    onDismissImportList = { viewModel.dismissImportList() },
                    onDismissImportResult = { viewModel.dismissImportResult() },
                    onToggleTheme = { viewModel.toggleTheme() },
                    onSetLanguage = { viewModel.setLanguage(it, onRecreateActivity) },
                    onOpenHelp = { viewModel.setHelpVisible(true) }
                )
            }

            composable("pick_model") {
                ModelPickerScreen(
                    groups = state.modelGroups,
                    currentModel = state.fields["model"]?.value.orEmpty(),
                    currentDevice = state.fields["device"]?.value.orEmpty(),
                    onPick = { preset ->
                        viewModel.applyModel(preset)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "pick_country/{slot}",
                arguments = listOf(navArgument("slot") { type = NavType.IntType })
            ) { entry ->
                val slot = entry.arguments?.getInt("slot") ?: 0
                val curIso = state.fields[if (slot == 2) "sim2_country" else "sim_country"]?.value.orEmpty()
                val curOp = state.fields[if (slot == 2) "sim2_operator" else "sim_operator"]?.value.orEmpty()
                CountryCarrierPickerScreen(
                    slot = slot,
                    currentIso = curIso,
                    currentOp = curOp,
                    onPick = { country, op ->
                        viewModel.applyCountry(slot, country, op)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("pick_locale") {
                LocalePickerScreen(
                    currentLocale = state.fields["locale"]?.value.orEmpty(),
                    onPick = { tag ->
                        viewModel.applyLocale(tag)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("pick_targets") {
                MultiAppsPickerScreen(
                    title = T("生效应用", "Target apps"),
                    isExcludeMode = false,
                    apps = state.installedLauncherApps,
                    initialPicked = state.currentTargets,
                    onLoad = { viewModel.loadLauncherApps() },
                    onDone = { picked ->
                        viewModel.applyTargetApps(picked)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("pick_exclude") {
                MultiAppsPickerScreen(
                    title = T("保持真实的应用", "Leave these real"),
                    isExcludeMode = true,
                    apps = state.allInstalledApps,
                    initialPicked = state.excludePackages,
                    onLoad = { viewModel.loadAllInstalledApps() },
                    onDone = { picked ->
                        viewModel.applyExcludeApps(picked)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable("pick_map") {
                val curLat = state.fields["gps_lat"]?.value?.trim()?.toDoubleOrNull()
                val curLon = state.fields["gps_lon"]?.value?.trim()?.toDoubleOrNull()
                val valid = curLat != null && curLat in -90.0..90.0 && curLon != null && curLon in -180.0..180.0
                val fallback = viewModel.controller.currentCountry(state.fields)
                val initLat = if (valid) curLat!! else fallback?.lat?.takeIf { it != 0.0 } ?: 39.9042
                val initLon = if (valid) curLon!! else fallback?.lon?.takeIf { it != 0.0 } ?: 116.4074
                MapPickerScreen(
                    places = state.places,
                    initialLat = initLat,
                    initialLon = initLon,
                    onConfirm = { la, lo ->
                        viewModel.applyGps(la, lo)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        // Global Snackbar host (with Undo support)
        MirageSnackbarHost(
            snackbar = state.snackbar,
            onDismiss = { viewModel.dismissSnackbar() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    // Soft Restart countdown dialog (triggered by RootProps model change)
    if (state.softRestartVisible) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelSoftRestart() },
            shape = MirageDialogShape,
            title = { Text(T("应用新机型", "Applying new model")) },
            text = {
                Text(
                    T(
                        "${state.softRestartSecondsLeft} 秒后软重启（约 10 秒，信号会短暂重连）",
                        "Soft restart in ${state.softRestartSecondsLeft} s (about 10 s, signal reconnects briefly)"
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.executeSoftRestart() }) {
                    Text(T("立即", "Now"), color = sem.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelSoftRestart() }) {
                    Text(T("稍后", "Later"))
                }
            }
        )
    }

    // 6.0.0 (E): an app with parked profiles asks: keep them on disk, or delete them too
    if (state.removePromptPkg != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissRemovePrompt() },
            shape = MirageDialogShape,
            title = { Text(T("保留已停用的配置？", "Keep the parked profiles?")) },
            text = {
                Text(
                    T(
                        "「${state.removePromptLabel}」还有其它配置。保留：数据留在手机上，以后重新添加可以找回。删除：所有配置的数据一并清除。",
                        "\"${state.removePromptLabel}\" has other profiles. Keep: the data stays on the phone. Delete: every profile's data is removed too."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmRemoveApp(true) }) { Text(T("保留", "Keep")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.confirmRemoveApp(false) }) {
                        Text(T("全部删除", "Delete all"), color = sem.bad)
                    }
                    TextButton(onClick = { viewModel.dismissRemovePrompt() }) { Text(T("取消", "Cancel")) }
                }
            }
        )
    }

    // Help ("How it works") dialog
    if (state.helpVisible) {
        AlertDialog(
            onDismissRequest = { viewModel.setHelpVisible(false) },
            shape = MirageDialogShape,
            title = { Text(T("使用说明", "How it works")) },
            text = {
                Text(
                    T(
                        "1. LSPosed 启用 Mirage。\n2. 全局模式：作用域勾选 系统框架、电话服务、设置、系统界面，授予 Mirage Root，首次重启一次。之后开关和保存即时生效；更换机型会自动软重启约 10 秒。\n3. 单应用模式：关闭全局开关，在 LSPosed 勾选目标应用。\n4. 选机型 / 国家，点保存。\n5. 单独配置：点「配置」给某个应用单独的值。\n\n运营商网络与基带始终看到真实值。关闭全局并保存即恢复。",
                        "1. Enable Mirage in LSPosed.\n2. System-wide: scope System Framework, Phone, Settings and System UI, grant Mirage root, reboot once. After that the switch and every Save apply live; a model change does a 10-second soft restart.\n3. Per app: switch off system-wide and tick apps in LSPosed.\n4. Pick a model and country, then Save.\n5. Own profile: tap Profile to give one app its own values.\n\nYour carrier and the modem always see the real values. Switch off and Save to go back."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.setHelpVisible(false) }) { Text("OK") }
            }
        )
    }
}
