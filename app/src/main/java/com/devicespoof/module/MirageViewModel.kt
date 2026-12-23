package com.devicespoof.module

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SnackbarMessage(
    val id: Long,
    val message: String,
    val actionLabel: String? = null,
    val durationMs: Long = 2800L,
    val onAction: (() -> Unit)? = null
)

data class SandboxSwitchState(
    val visible: Boolean = false,
    val appLabel: String = "",
    val targetName: String = "",
    val step: Int = 0, // 0=stopping, 1=swapping, 2=updating id, 3=done
    val error: String? = null
)

data class MirageUiState(
    val darkTheme: Boolean = true,
    val languageMode: String = "auto",
    val masterOn: Boolean = true,
    val systemWide: Boolean = false,
    val autoScopeOn: Boolean = false,
    val excludeCount: Int = 0,
    val lspConnected: Boolean = false,
    // Settings locks (todo 27e)
    val lockTzOn: Boolean = false,
    val lockTz: String = "",
    val lockLocOn: Boolean = false,
    val lockLoc: String = "",
    val lockedKeys: Set<String> = emptySet(),
    val dataGuard: Boolean = false,
    val lspSummary: String = "",
    val lspScopeSize: Int? = null,
    val rootState: Boolean? = null,
    val propsState: Boolean? = null,
    // mirage_km kernel layer: present = /proc/mirage_km answered; enabled = it serves the fake utsname
    val kernel: KmBridge.KernelStatus = KmBridge.KernelStatus(),
    val lastStatus: JSONObject? = null,
    val statusTick: Long = 0L,

    val activePhoneName: String = "",
    val profiles: List<ProfileSummary> = emptyList(),
    val viewingPhoneName: String? = null,
    val editingAppPkg: String? = null,
    val fields: Map<String, FieldState> = emptyMap(),
    val currentTargets: Set<String> = emptySet(),
    val openGroups: Set<String> = emptySet(),
    val gpsError: Boolean = false,

    val appLabels: Map<String, String> = emptyMap(),
    val sandboxRefreshTick: Int = 0,

    // Monitor
    /** 6.1.0: the live monitor only runs while its own screen is open; it is off by default. */
    val monitorActive: Boolean = false,
    val monitorPaused: Boolean = false,
    val monitorFilterPkg: String? = null,
    val monitorQuery: String = "",
    val monitorEvents: List<MonitorEventRow> = emptyList(),
    val monitorCounts: Map<String, Int> = emptyMap(),

    // Pickers cache
    val modelGroups: List<Presets.ModelGroup> = emptyList(),
    val places: List<Place> = emptyList(),
    val installedLauncherApps: List<AppEntry> = emptyList(),
    val allInstalledApps: List<AppEntry> = emptyList(),
    val excludePackages: Set<String> = emptySet(),

    // Global overlays
    val snackbar: SnackbarMessage? = null,
    val softRestartVisible: Boolean = false,
    val softRestartSecondsLeft: Int = 3,
    val helpVisible: Boolean = false,
    val importDialogFiles: List<String>? = null,
    val importResultMessage: String? = null,
    val sandboxSwitch: SandboxSwitchState = SandboxSwitchState(),

    // 6.0.0 (D): pull-to-refresh repair on Home; the hero card flashes green or red, then settles
    val relinkBusy: Boolean = false,
    val relinkOk: Boolean? = null,
    val relinkMessage: String? = null,
    val relinkAt: Long = 0L,

    // 6.0.0 (E): app removal asks whether parked profiles stay or are deleted
    val removePromptPkg: String? = null,
    val removePromptLabel: String = ""
)

class MirageViewModel(application: Application) : AndroidViewModel(application) {

    val controller = MirageController(application.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(MirageUiState())
    val state: StateFlow<MirageUiState> = _state.asStateFlow()

    private var snackSeq = 0L
    private var snackJob: Job? = null
    private var boardJob: Job? = null
    private var restartJob: Job? = null
    private var monSince = 0L
    private val monDeque = ArrayDeque<MonitorEventRow>()
    private val monCountMap = LinkedHashMap<String, Int>()
    private var pendingDelete: PendingProfileDelete? = null

    init {
        refreshAllSnapshot()
        // 6.0.0 (G): one-time short-code migration for existing profiles and apps
        viewModelScope.launch(Dispatchers.IO) { controller.migrateCodes() }
        // 27c: LSPosed's service binds a moment after a cold start / soft restart; follow it live
        // instead of showing "LSPosed off" until the next resume.
        viewModelScope.launch {
            RemotePrefs.connected.collect { c ->
                if (c != _state.value.lspConnected) refreshAllSnapshot()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val labels = controller.appLabelMap()
            val groups = Presets.groups(getApplication())
            val places = Presets.places(getApplication())
            val status = Status.read(getApplication<Application>().contentResolver)
            val rootRes = controller.checkRootBlocking()
            _state.update {
                it.copy(
                    appLabels = labels,
                    modelGroups = groups,
                    places = places,
                    lastStatus = status,
                    rootState = rootRes.first,
                    propsState = rootRes.second,
                    statusTick = System.currentTimeMillis()
                )
            }
        }
    }

    fun refreshAllSnapshot() {
        val svc = RemotePrefs.service
        val lspSummary = if (svc != null) {
            try {
                "${svc.frameworkName} ${svc.frameworkVersion} · API ${svc.apiVersion}"
            } catch (_: Throwable) {
                T("已连接", "Connected")
            }
        } else ""
        val scopeSize = try { svc?.scope?.size } catch (_: Throwable) { null }
        val app = getApplication<Application>()
        val fields = Locks.applyToEditor(app, controller.loadEditorFields())
        _state.update {
            it.copy(
                lockTzOn = Locks.tzOn(app),
                lockTz = Locks.tzValue(app),
                lockLocOn = Locks.locOn(app),
                lockLoc = Locks.locValue(app),
                lockedKeys = Locks.lockedKeys(app),
                dataGuard = Locks.guard(app),
                darkTheme = controller.isDarkTheme(),
                languageMode = controller.languageMode(),
                masterOn = controller.isMasterOn(),
                systemWide = controller.isSystemWide(),
                autoScopeOn = controller.isAutoScopeOn(),
                excludeCount = controller.excludeCount(),
                lspConnected = svc != null,
                lspSummary = lspSummary,
                lspScopeSize = scopeSize,
                activePhoneName = controller.activePhoneName(),
                profiles = controller.listPhoneProfiles(),
                viewingPhoneName = controller.viewingPhone,
                editingAppPkg = controller.editingApp,
                fields = fields,
                currentTargets = HashSet(controller.targets),
                openGroups = controller.getOpenGroups(),
                excludePackages = HashSet(AutoScope.excludes(getApplication())),
                gpsError = !controller.validateGps(
                    fields["gps_lat"]?.value.orEmpty(),
                    fields["gps_lon"]?.value.orEmpty()
                )
            )
        }
    }

    fun onResume() {
        refreshAllSnapshot()
        pollChipOnce()
        refreshKernel()
    }

    /** Reads /proc/mirage_km through root, off the main thread. Never blocks or throws. */
    fun refreshKernel() {
        viewModelScope.launch(Dispatchers.IO) {
            val k = KmBridge.read()
            withContext(Dispatchers.Main) { _state.update { it.copy(kernel = k) } }
        }
    }

    fun onPause() {
        stopBoardPolling()
        setMonitorActive(false)
        if (controller.viewingPhone != null || controller.editingApp != null || _state.value.fields.isNotEmpty()) {
            saveQuiet()
        }
    }

    // ------------------------------------------------------------------ Settings locks (todo 27e)

    fun setTimeLock(on: Boolean, tz: String) {
        val app = getApplication<Application>()
        if (on && !SysTime.valid(tz.trim())) { showSnackbar(T("请先选择时区", "Pick a time zone first")); return }
        Locks.setTz(app, on, tz)
        applyLocks(T("时间已锁定：$tz", "Time locked: $tz"), T("时间锁已关闭", "Time lock off"), on)
    }

    fun setLanguageLock(on: Boolean, tag: String) {
        val app = getApplication<Application>()
        if (on && !Locks.validTag(tag.trim())) { showSnackbar(T("请先选择语言", "Pick a language first")); return }
        Locks.setLocale(app, on, tag)
        applyLocks(T("语言已锁定：$tag", "Language locked: $tag"), T("语言锁已关闭", "Language lock off"), on)
    }

    private fun applyLocks(onMsg: String, offMsg: String, on: Boolean) {
        val app = getApplication<Application>()
        refreshAllSnapshot()
        viewModelScope.launch(Dispatchers.IO) {
            controller.publishSaved()
            val profileTz = if (controller.isSystemWide() && controller.isMasterOn()) controller.savedDefaultFields()["timezone"] else null
            val lockTz = Locks.tz(app)
            val tzErr = try { SysTime.sync(app, lockTz != null || profileTz != null, lockTz ?: profileTz) } catch (t: Throwable) { t.toString() }
            val locErr = try { SysLocale.sync(app, Locks.locale(app)) } catch (t: Throwable) { t.toString() }
            val err = listOfNotNull(tzErr?.let { "time: $it" }, locErr?.let { "language: $it" }).joinToString(", ")
            withContext(Dispatchers.Main) {
                showSnackbar(if (err.isEmpty()) (if (on) onMsg else offMsg) else T("未完全生效（$err）", "Not fully applied ($err)"))
            }
        }
    }

    // ------------------------------------------------------------------ data guard (todo 27f)

    private var guardJob: Job? = null

    /**
     * After a carrier/tower change in system-wide mode: give mobile data 45 s. If the cellular network is up
     * but Android's internet check fails, keep fake towers for apps only and let the data plumbing read the
     * real network. Cleared again on the next carrier change so the full phone-wide fake is retried.
     */
    private fun startDataGuard() {
        val app = getApplication<Application>()
        if (Locks.guard(app)) { Locks.setGuard(app, false); controller.publishSaved() }
        guardJob?.cancel()
        guardJob = viewModelScope.launch(Dispatchers.IO) {
            delay(45_000L)
            if (!cellularUnvalidated()) return@launch
            Locks.setGuard(app, true)
            controller.publishSaved()
            withContext(Dispatchers.Main) {
                _state.update { it.copy(dataGuard = true) }
                showSnackbar(T("移动数据被假基站阻断：数据通道已改用真实网络，应用仍看到假基站",
                    "Mobile data failed with the fake towers: data now uses the real network, apps still see the fakes"))
            }
        }
    }

    private fun cellularUnvalidated(): Boolean = try {
        val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
        var cell = false
        var validated = false
        @Suppress("DEPRECATION")
        for (n in cm.allNetworks) {
            val c = cm.getNetworkCapabilities(n) ?: continue
            if (c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) validated = true
            if (c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) &&
                c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) cell = true
        }
        cell && !validated
    } catch (_: Throwable) {
        false
    }

    // ------------------------------------------------------------------ snackbar

    fun showSnackbar(
        message: String,
        actionLabel: String? = null,
        durationMs: Long = if (actionLabel != null) 5000L else 2800L,
        onAction: (() -> Unit)? = null
    ) {
        val id = ++snackSeq
        snackJob?.cancel()
        _state.update {
            it.copy(snackbar = SnackbarMessage(id, message, actionLabel, durationMs, onAction))
        }
        snackJob = viewModelScope.launch {
            delay(durationMs)
            _state.update { st ->
                if (st.snackbar?.id == id) st.copy(snackbar = null) else st
            }
        }
    }

    fun dismissSnackbar() {
        snackJob?.cancel()
        _state.update { it.copy(snackbar = null) }
    }

    // ------------------------------------------------------------------ theme / lang / help

    fun toggleTheme() {
        val next = !controller.isDarkTheme()
        controller.setDarkTheme(next)
        _state.update { it.copy(darkTheme = next) }
    }

    fun setLanguage(mode: String, onRecreate: () -> Unit) {
        if (mode == controller.languageMode()) return
        saveQuiet()
        controller.setLanguageMode(mode)
        _state.update { it.copy(languageMode = mode) }
        onRecreate()
    }

    fun setHelpVisible(show: Boolean) {
        _state.update { it.copy(helpVisible = show) }
    }

    // ------------------------------------------------------------------ master / settings switches

    fun toggleMaster(on: Boolean) {
        controller.setMasterOn(on)
        val msg = if (on) T("Mirage 已开启", "Mirage on")
        else T("Mirage 已关闭：设置都保留，重开应用后生效", "Mirage off: settings kept, reopen apps to see real values")
        commitSaveAndShow(msg)
        refreshAllSnapshot()
    }

    fun toggleSystemWide(on: Boolean) {
        controller.setSystemWide(on)
        _state.update { it.copy(systemWide = on) }
        commitSaveAndShow(null)
    }

    fun toggleAutoScope(on: Boolean) {
        controller.setAutoScopeOn(on)
        _state.update { it.copy(autoScopeOn = on) }
        runAutoScope()
    }

    fun runAutoScope() {
        val t = HashSet(controller.targets)
        viewModelScope.launch(Dispatchers.IO) {
            val r = try {
                AutoScope.sync(getApplication(), t)
            } catch (e: Throwable) {
                AutoScope.Result(false, 0, 0, e.message ?: "error")
            }
            withContext(Dispatchers.Main) {
                val msg = when {
                    !r.ok && r.error == "root" -> T("需要 root 权限（APatch 里给 Mirage 授权）", "Needs root: grant Mirage in APatch")
                    !r.ok -> T("作用域未更新：${r.error}", "Scope not updated: ${r.error}")
                    controller.isAutoScopeOn() -> T(
                        "已加入 ${r.added} 个应用 · 应用下次启动生效，重启一次全部生效",
                        "${r.added} apps added · each applies on its next start, a reboot covers all"
                    )
                    else -> T("已移除 Mirage 加入的 ${r.removed} 个应用", "Removed the ${r.removed} apps Mirage added")
                }
                showSnackbar(msg)
                _state.update { it.copy(excludeCount = controller.excludeCount()) }
            }
        }
    }

    // ------------------------------------------------------------------ profiles (phone)

    fun openProfile(name: String) {
        saveQuiet()
        val live = controller.activePhoneName()
        controller.editingApp = null
        if (name == live) {
            controller.viewingPhone = null
        } else {
            controller.viewingPhone = name
            controller.liveTargets.clear()
            controller.liveTargets.addAll(controller.targets)
            val f = controller.phoneRoot().optJSONObject("list")?.optJSONObject(name) ?: JSONObject()
            controller.targets.clear()
            f.optJSONArray("_targets")?.let { a ->
                for (i in 0 until a.length()) controller.targets.add(a.getString(i))
            }
        }
        refreshAllSnapshot()
    }

    fun leaveProfile() {
        saveQuiet()
        if (controller.editingApp != null) {
            controller.editingApp = null
        }
        if (controller.viewingPhone != null) {
            controller.targets.clear()
            controller.targets.addAll(controller.liveTargets)
            controller.viewingPhone = null
        }
        refreshAllSnapshot()
    }

    fun createNewProfile(rawName: String): Boolean {
        saveQuiet()
        val active = controller.activePhoneName()
        val count = (controller.phoneRoot().optJSONObject("list")?.length() ?: 0) + 1
        val n = rawName.trim().take(40).ifEmpty { "profile-$count" }
        if (controller.phoneRoot().optJSONObject("list")?.has(n) == true) {
            showSnackbar(T("名称已存在", "That name exists"))
            return false
        }
        controller.storePhone(controller.phoneRoot(), active)
        controller.targets.clear()
        val rand = controller.randomAll(_state.value.fields)
        val nextFields = rand ?: _state.value.fields
        controller.editingApp = null
        controller.viewingPhone = null
        controller.setMasterOn(true)
        controller.setSystemWide(true)
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), nextFields), masterOn = true, systemWide = true) }
        controller.saveAll(nextFields)
        controller.storePhone(controller.phoneRoot(), n, fresh = true)
        commitSaveAndShow(T("已创建并启用 $n", "Created $n, now live"))
        refreshAllSnapshot()
        bindPhoneAppsAsync(n)
        return true
    }

    fun activateProfile(name: String) {
        controller.setMasterOn(true)
        controller.setSystemWide(true)
        val active = controller.activePhoneName()
        if (name != active) {
            val (add, drop) = controller.usePhone(name, _state.value.fields)
            if (add.isNotEmpty() || drop.isNotEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    for (p in add) AutoScope.ensure(getApplication(), p)
                    for (p in drop) AutoScope.release(getApplication(), p)
                }
            }
            refreshAllSnapshot()
            commitSaveAndShow(T("已切换到 $name", "Switched to $name"))
            bindPhoneAppsAsync(name)
        } else {
            refreshAllSnapshot()
            commitSaveAndShow(T("$name 已启用", "$name is live"))
        }
    }

    fun deactivateCurrentProfile() {
        controller.setMasterOn(false)
        refreshAllSnapshot()
        commitSaveAndShow(T("Mirage 已关闭：设置都保留", "Mirage off: settings kept"))
    }

    fun renameProfile(oldName: String, newName: String) {
        if (!controller.renamePhone(oldName, newName)) {
            showSnackbar(T("名称已存在或无效", "Name exists or invalid"))
            return
        }
        refreshAllSnapshot()
        showSnackbar(T("已重命名为 ${newName.trim()}", "Renamed to ${newName.trim()}"))
    }

    fun duplicateProfile(name: String, copyName: String) {
        if (!controller.duplicatePhone(name, copyName)) {
            showSnackbar(T("名称已存在或无效", "Name exists or invalid"))
            return
        }
        refreshAllSnapshot()
        showSnackbar(T("已复制为 ${copyName.trim()}", "Duplicated as ${copyName.trim()}"))
    }

    /**
     * Deletes a phone profile. Supports Undo (when wipeData is false) and live-profile handoff.
     */
    fun deleteProfile(
        name: String,
        wipeData: Boolean,
        handoffProfile: String?, // null = turn Mirage off if deleting live
        allowUndo: Boolean = !wipeData
    ) {
        val pending = controller.prepareDeletePhone(name) ?: return
        val wasActive = pending.previousActive == name
        val wipePairs = if (wipeData) controller.profileAppsToWipe(name) else emptyList()

        if (wasActive) {
            if (!handoffProfile.isNullOrEmpty() && handoffProfile != name) {
                val (add, drop) = controller.usePhone(handoffProfile, _state.value.fields)
                controller.setMasterOn(true)
                if (add.isNotEmpty() || drop.isNotEmpty()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        for (p in add) AutoScope.ensure(getApplication(), p)
                        for (p in drop) AutoScope.release(getApplication(), p)
                    }
                }
                bindPhoneAppsAsync(handoffProfile)
            } else {
                controller.setMasterOn(false)
            }
        }
        controller.removePhoneRecord(name)
        if (controller.viewingPhone == name) {
            controller.viewingPhone = null
            controller.targets.clear()
            controller.targets.addAll(controller.liveTargets)
        }
        if (wipePairs.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                for ((pkg, id) in wipePairs) {
                    RootProps.runSu(Profiles.deleteScript(pkg, id))
                    controller.commitSandboxDelete(pkg, id)
                }
                refreshLabelsAndBoard()
            }
        }
        refreshAllSnapshot()
        if (allowUndo) {
            pendingDelete = pending
            showSnackbar(
                message = T("已删除 $name", "Deleted $name"),
                actionLabel = T("撤销", "Undo"),
                durationMs = 5000L
            ) {
                pendingDelete?.let { p ->
                    controller.restorePhoneRecord(p)
                    pendingDelete = null
                    refreshAllSnapshot()
                    commitSaveAndShow(T("已恢复 ${p.name}", "Restored ${p.name}"))
                }
            }
        } else {
            pendingDelete = null
            showSnackbar(T("已删除 $name", "Deleted $name"))
        }
    }

    fun resetLastProfile(name: String) {
        val rand = controller.randomAll(_state.value.fields) ?: return
        controller.targets.clear()
        _state.update { it.copy(fields = rand, currentTargets = emptySet()) }
        controller.saveAll(rand)
        controller.storePhone(controller.phoneRoot(), name, fresh = true)
        refreshAllSnapshot()
        commitSaveAndShow(T("已重置 $name", "Reset $name"))
    }

    private fun bindPhoneAppsAsync(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val errs = controller.bindPhoneAppsBlocking(name)
            withContext(Dispatchers.Main) {
                if (errs.isNotEmpty()) {
                    showSnackbar(
                        T("部分应用数据未切换：", "Some apps' data didn't switch: ") +
                            errs.joinToString("; ").take(120)
                    )
                }
                refreshAllSnapshot()
            }
        }
    }

    // ------------------------------------------------------------------ fields editing

    fun updateField(key: String, on: Boolean, value: String) {
        val next = LinkedHashMap(_state.value.fields)
        next[key] = FieldState(on, value)
        val gpsOk = controller.validateGps(
            next["gps_lat"]?.value.orEmpty(),
            next["gps_lon"]?.value.orEmpty()
        )
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next), gpsError = !gpsOk) }
    }

    fun toggleGroup(group: String) {
        val open = controller.toggleOpenGroup(group)
        _state.update { it.copy(openGroups = open) }
    }

    fun generateField(key: String) {
        val next = controller.generateField(key, _state.value.fields) ?: return
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next)) }
    }

    fun generateCells(slot: Int) {
        val next = controller.fillCells(_state.value.fields, slot)
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next)) }
        val op = next[if (slot == 2) "sim2_operator_name" else "sim_operator_name"]?.value?.trim().orEmpty()
        showSnackbar(T("已生成基站：${op.ifEmpty { "SIM $slot" }}", "Towers ready: ${op.ifEmpty { "SIM $slot" }}"))
    }

    fun applyModel(preset: ModelPreset) {
        val next = controller.applyModel(_state.value.fields, preset)
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next)) }
        showSnackbar(T("已选择 ${preset.name}", "${preset.name} ready · saved"))
        saveQuiet()
    }

    fun applyCountry(slot: Int, country: CountryProfile, op: Pair<String, String>) {
        val next = when (slot) {
            0 -> controller.applyCountry(_state.value.fields, country, op)
            1 -> controller.fillMobile(_state.value.fields, country, op)
            else -> controller.fillSim(_state.value.fields, 2, country, op)
        }
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next), gpsError = false) }
        saveQuiet()
        showSnackbar(T("已设为 ${country.name} · ${op.second}", "${country.name} · ${op.second} applied"))
    }

    fun applyLocale(tag: String) {
        val (next, c) = controller.applyLocale(_state.value.fields, tag)
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next)) }
        saveQuiet()
        if (c != null) {
            showSnackbar(
                T("已选择 ${c.locale}，时区设为 ${c.timezone}", "Picked ${c.locale}; time zone set to ${c.timezone}")
            )
        }
    }

    fun applyGps(lat: Double, lon: Double) {
        val next = LinkedHashMap(_state.value.fields)
        next["gps_lat"] = FieldState(true, controller.fmtCoord(lat))
        next["gps_lon"] = FieldState(true, controller.fmtCoord(lon))
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next), gpsError = false) }
        saveQuiet()
        showSnackbar(
            T(
                "已填入 GPS（${controller.fmtCoord(lat)}, ${controller.fmtCoord(lon)}）",
                "GPS set to (${controller.fmtCoord(lat)}, ${controller.fmtCoord(lon)})"
            )
        )
    }

    fun randomAll() {
        val next = controller.randomAll(_state.value.fields)
        if (next == null) {
            showSnackbar(T("机型库为空，无法随机机型", "Model library is empty; can't randomize"))
            return
        }
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next), gpsError = false) }
        commitSaveAndShow(T("已随机全部并保存", "Randomized and saved"))
    }

    fun allFieldsOff() {
        val next = LinkedHashMap<String, FieldState>()
        for ((k, st) in _state.value.fields) next[k] = st.copy(on = false)
        _state.update { it.copy(fields = Locks.applyToEditor(getApplication(), next)) }
        saveQuiet()
        showSnackbar(T("已全部关闭", "All off"))
    }

    fun copyField(key: String, value: String) {
        if (value.isEmpty()) return
        controller.copyToClipboard(key, value)
        showSnackbar(T("已复制", "Copied"))
    }

    fun saveQuiet(): Boolean {
        val out = controller.saveAll(_state.value.fields)
        if (!out.ok) {
            _state.update { it.copy(gpsError = true) }
            return false
        }
        handleSaveSideEffects(out)
        return true
    }

    private fun commitSaveAndShow(tip: String?) {
        val out = controller.saveAll(_state.value.fields)
        if (!out.ok) {
            _state.update { it.copy(gpsError = true) }
            out.errorMsg?.let { showSnackbar(it) }
            return
        }
        handleSaveSideEffects(out)
        if (tip != null) {
            val msg = if (out.remoteOk) tip
            else T(
                "$tip（未连接到 LSPosed，重新打开本应用后会自动补同步）",
                "$tip (not connected to LSPosed; it syncs next time you open the app)"
            )
            showSnackbar(msg)
        }
    }

    private fun handleSaveSideEffects(out: MirageController.SaveOutcome) {
        if (!out.isPhoneEdit) return
        val app = getApplication<Application>()
        val lockTz = Locks.tz(app)
        val tzOn = lockTz != null || (out.systemWide && out.masterOn)
        val tz = lockTz ?: out.defaultFieldMap["timezone"]
        if (out.carrierChanged && out.systemWide && out.masterOn) startDataGuard()
        viewModelScope.launch(Dispatchers.IO) {
            // Kernel layer is system-wide, so it follows RootProps exactly: same map when system-wide + on, else `off`.
            // Absent module, no root or a refused write leaves LSPosed spoofing as it is.
            val kernel = KmBridge.sync(if (out.systemWide && out.masterOn) out.defaultFieldMap else null)
            withContext(Dispatchers.Main) { _state.update { it.copy(kernel = kernel) } }
            val tzErr = try {
                SysTime.sync(getApplication(), tzOn, tz)
            } catch (t: Throwable) {
                t.toString()
            }
            if (tzErr != null && tzErr != "root") {
                withContext(Dispatchers.Main) {
                    showSnackbar(T("时区未能设置：$tzErr", "Time zone not set: $tzErr"))
                }
            }
            if (out.propsChanged) {
                val res = RootProps.sync(
                    if (out.systemWide && out.masterOn) out.defaultFieldMap else null,
                    controller.versionName()
                )
                withContext(Dispatchers.Main) {
                    if (!res.rooted) {
                        showSnackbar(T("未获得 Root：机型只在作用域应用里改变", "No root access: the model changes only in scoped apps"))
                    } else if (!res.ok) {
                        showSnackbar(T("Root 写入失败，请重试", "Root write failed; tap Save again"))
                    } else {
                        controller.markRootPropsSig(out.propsSig)
                        startSoftRestartCountdown()
                    }
                }
            } else if (out.carrierChanged) {
                RootProps.restartSystemUi()
            }
        }
    }

    private fun startSoftRestartCountdown() {
        restartJob?.cancel()
        _state.update { it.copy(softRestartVisible = true, softRestartSecondsLeft = 3) }
        restartJob = viewModelScope.launch {
            for (s in 3 downTo 1) {
                _state.update { it.copy(softRestartSecondsLeft = s) }
                delay(1000L)
            }
            executeSoftRestart()
        }
    }

    fun executeSoftRestart() {
        restartJob?.cancel()
        _state.update { it.copy(softRestartVisible = false) }
        viewModelScope.launch(Dispatchers.IO) {
            RootProps.softRestart()
        }
    }

    fun cancelSoftRestart() {
        restartJob?.cancel()
        _state.update { it.copy(softRestartVisible = false) }
        showSnackbar(T("新机型将在下次重启时生效", "The new model applies at the next restart"))
    }

    // ------------------------------------------------------------------ targets & excludes pickers

    fun loadLauncherApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = controller.installedLauncherApps()
            val labels = apps.associate { it.pkg to it.label }
            _state.update { it.copy(installedLauncherApps = apps, appLabels = it.appLabels + labels) }
        }
    }

    fun loadAllInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = controller.allInstalledAppsForExclude()
            val labels = apps.associate { it.pkg to it.label }
            _state.update {
                it.copy(
                    allInstalledApps = apps,
                    appLabels = it.appLabels + labels,
                    excludePackages = HashSet(AutoScope.excludes(getApplication()))
                )
            }
        }
    }

    fun applyTargetApps(picked: Set<String>) {
        val before = HashSet(controller.targets)
        controller.targets.clear()
        controller.targets.addAll(picked)
        val add = picked - before
        val drop = before - picked - Profiles.apps(getApplication())
        if (add.isNotEmpty() || drop.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                var err = ""
                for (p in add) AutoScope.ensure(getApplication(), p).let { if (!it.ok) err = it.error }
                for (p in drop) AutoScope.release(getApplication(), p).let { if (!it.ok) err = it.error }
                if (err.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showSnackbar(
                            if (err == "root") T("作用域未更新：需要 root", "Scope not updated: needs root")
                            else T("作用域未更新：$err", "Scope not updated: $err")
                        )
                    }
                }
            }
        }
        if (controller.editingApp == null && controller.viewingPhone == null) {
            controller.saveAll(_state.value.fields)
            val live = controller.activePhoneName()
            controller.storePhone(controller.phoneRoot(), live)
            bindPhoneAppsAsync(live)
        } else {
            controller.saveAll(_state.value.fields)
        }
        refreshAllSnapshot()
        showSnackbar(T("已选择 ${picked.size} 个应用", "${picked.size} apps in this profile"))
    }

    fun applyExcludeApps(picked: Set<String>) {
        controller.prefs.edit().putStringSet(AutoScope.EXCLUDE_KEY, HashSet(picked)).apply()
        _state.update { it.copy(excludePackages = HashSet(picked), excludeCount = controller.excludeCount()) }
        if (controller.isAutoScopeOn()) runAutoScope()
    }

    fun removeFromCurrentProfile(pkg: String, label: String) {
        controller.removeFromCurrentProfile(pkg)
        refreshAllSnapshot()
        showSnackbar(T("已从此配置移除 $label", "Removed $label from this profile"))
    }

    /** 6.0.0 (D): the one repair action. Pull down on Home to call this. */
    fun relink() {
        if (_state.value.relinkBusy) return
        _state.update { it.copy(relinkBusy = true, relinkMessage = null, relinkOk = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val out = try { controller.relinkBlocking() } catch (t: Throwable) { Relink.Out(false, t.toString()) }
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        relinkBusy = false,
                        relinkOk = out.ok,
                        relinkMessage = if (out.ok) T("已全部重新连接", "All re-linked") else out.message,
                        relinkAt = System.currentTimeMillis()
                    )
                }
                refreshAllSnapshot()
                mainHandler.postDelayed({ _state.update { it.copy(relinkMessage = null) } }, 2400L)
            }
        }
    }

    /** Hide the flash on the hero card early (the user tapped it). */
    fun dismissRelinkMessage() {
        _state.update { it.copy(relinkMessage = null, relinkOk = null) }
    }

    /** 6.0.0 (E): ask before an app with parked profiles is removed from Mirage. */
    fun askRemoveApp(pkg: String, label: String) {
        val ap = Profiles.get(getApplication(), pkg)
        if (ap == null || ap.list.size <= 1) {
            removeAppFromMirage(pkg, label, wipeData = false)
            return
        }
        _state.update { it.copy(removePromptPkg = pkg, removePromptLabel = label) }
    }

    fun dismissRemovePrompt() {
        _state.update { it.copy(removePromptPkg = null, removePromptLabel = "") }
    }

    /** keepParked = true leaves the profile data on disk, false deletes every parked profile. */
    fun confirmRemoveApp(keepParked: Boolean) {
        val pkg = _state.value.removePromptPkg ?: return
        val label = _state.value.removePromptLabel.ifEmpty { pkg }
        _state.update { it.copy(removePromptPkg = null, removePromptLabel = "") }
        removeAppFromMirage(pkg, label, wipeData = !keepParked)
    }

    fun removeAppFromMirage(pkg: String, label: String, wipeData: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val err = controller.removeAppBlocking(pkg, wipeData)
            withContext(Dispatchers.Main) {
                if (err != null) {
                    showSnackbar(T("移除失败：$err", "Remove failed: $err"))
                    return@withContext
                }
                controller.finalizeRemoveApp(pkg)
                refreshAllSnapshot()
                showSnackbar(T("已移除 $label", "Removed $label"))
                onDone()
            }
        }
    }

    // ------------------------------------------------------------------ sandbox

    fun ensureSandboxInit(pkg: String) {
        if (!Profiles.safe(pkg)) return
        controller.profilesInit(pkg)
        _state.update { it.copy(sandboxRefreshTick = it.sandboxRefreshTick + 1) }
    }

    fun switchSandboxProfile(pkg: String, label: String, id: String, name: String, openApp: Boolean) {
        _state.update {
            it.copy(sandboxSwitch = SandboxSwitchState(visible = true, appLabel = label, targetName = name, step = 0))
        }
        viewModelScope.launch(Dispatchers.IO) {
            delay(180L)
            _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(step = 1)) }
            val err = controller.switchSandboxBlocking(pkg, id)
            if (err != null) {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(error = err)) }
                }
                return@launch
            }
            _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(step = 2)) }
            withContext(Dispatchers.Main) {
                controller.commitSandboxSwitch(pkg, id)
                if (!controller.isAutoScopeOn()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try { AutoScope.ensure(getApplication(), pkg) } catch (_: Throwable) {}
                    }
                }
                _state.update {
                    it.copy(
                        sandboxSwitch = it.sandboxSwitch.copy(step = 3),
                        sandboxRefreshTick = it.sandboxRefreshTick + 1
                    )
                }
                delay(320L)
                _state.update { it.copy(sandboxSwitch = SandboxSwitchState()) }
                refreshAllSnapshot()
                if (openApp) {
                    mainHandler.postDelayed({ controller.launchApp(pkg) }, 350L)
                } else {
                    showSnackbar(T("已切换到 $name", "Switched to $name"))
                }
            }
        }
    }

    fun dismissSandboxSwitchError() {
        _state.update { it.copy(sandboxSwitch = SandboxSwitchState()) }
    }

    fun addSandboxProfile(pkg: String, name: String) {
        val p = controller.addSandboxProfile(pkg, name) ?: return
        _state.update { it.copy(sandboxRefreshTick = it.sandboxRefreshTick + 1) }
        showSnackbar(T("已添加「${p.name}」", "Added ${p.name}: starts as a fresh install"))
    }

    fun renameSandboxProfile(pkg: String, id: String, name: String) {
        controller.renameSandboxProfile(pkg, id, name)
        _state.update { it.copy(sandboxRefreshTick = it.sandboxRefreshTick + 1) }
        refreshAllSnapshot()
    }

    /** 30b: saves one app profile's own IDs; when it is the live one, re-layers, publishes and restarts only that app. */
    fun saveSandboxIds(pkg: String, id: String, values: Map<String, String>) {
        val app = getApplication<Application>()
        val aid = values["android_id"]?.trim().orEmpty()
        if (aid.isNotEmpty() && !Regex("^[0-9a-fA-F]{16}$").matches(aid)) {
            showSnackbar(T("Android ID 需为 16 位十六进制", "Android ID must be 16 hex characters")); return
        }
        for (k in listOf("gps_lat", "gps_lon")) {
            val v = values[k]?.trim().orEmpty()
            if (v.isNotEmpty() && v.toDoubleOrNull() == null) { showSnackbar(T("GPS 无效", "Invalid GPS")); return }
        }
        val cur = LinkedHashMap(Profiles.fieldsOf(app, pkg, id) ?: emptyMap())
        for ((k, v) in values) if (v.isBlank()) cur.remove(k) else cur[k] = v.trim()
        Profiles.putFields(app, pkg, id, cur)
        val live = Profiles.get(app, pkg)?.active == id
        viewModelScope.launch(Dispatchers.IO) {
            if (live) {
                Profiles.activate(app, pkg, id)
                controller.publishSavedBlocking()
                if (Profiles.safe(pkg)) RootProps.runSu("am force-stop '$pkg'\necho MIRAGE_OK\n")
            }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(sandboxRefreshTick = it.sandboxRefreshTick + 1) }
                showSnackbar(if (live) T("已保存，应用已重启", "Saved; the app restarts with the new IDs")
                else T("已保存，下次启动生效", "Saved; used next time this profile opens"))
            }
        }
    }

    fun deleteSandboxProfile(pkg: String, label: String, id: String, name: String, wipeData: Boolean) {
        val ap = Profiles.get(getApplication(), pkg) ?: return
        val wasActive = ap.active == id
        if (wasActive) {
            val mainName = ap.list.firstOrNull { it.id == "p0" }?.name ?: T("主账号", "Main")
            _state.update {
                it.copy(sandboxSwitch = SandboxSwitchState(visible = true, appLabel = label, targetName = mainName, step = 0))
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (wasActive) {
                delay(180L)
                _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(step = 1)) }
                val swErr = controller.switchSandboxBlocking(pkg, "p0")
                if (swErr != null) {
                    withContext(Dispatchers.Main) {
                        _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(error = swErr)) }
                    }
                    return@launch
                }
                _state.update { it.copy(sandboxSwitch = it.sandboxSwitch.copy(step = 2)) }
                controller.commitSandboxSwitch(pkg, "p0")
            }
            val ok = controller.deleteSandboxBlocking(pkg, id, wipeData)
            withContext(Dispatchers.Main) {
                if (ok) {
                    controller.commitSandboxDelete(pkg, id)
                    showSnackbar(T("已删除「$name」", "Deleted $name"))
                } else {
                    showSnackbar(T("需要 root 权限", "Needs root"))
                }
                _state.update {
                    it.copy(
                        sandboxSwitch = SandboxSwitchState(),
                        sandboxRefreshTick = it.sandboxRefreshTick + 1
                    )
                }
                refreshAllSnapshot()
            }
        }
    }

    fun pinShortcut(pkg: String, id: String, name: String) {
        val ok = controller.pinShortcut(pkg, id, name)
        showSnackbar(
            if (ok) T("已请求添加到桌面", "Adding to home screen")
            else T("桌面不支持快捷方式", "Launcher doesn't support shortcuts")
        )
    }

    // ------------------------------------------------------------------ live status board & monitor

    fun startBoardPolling() {
        if (boardJob?.isActive == true) return
        recheckRoot()
        boardJob = viewModelScope.launch {
            while (true) {
                pollBoardOnce()
                if (_state.value.monitorActive) pollMonitorOnce()
                // 6.1.0: a slower board, and the monitor is polled only while its screen is open
                delay(5000L)
            }
        }
    }

    fun stopBoardPolling() {
        boardJob?.cancel()
        boardJob = null
    }

    fun recheckRoot() {
        _state.update { it.copy(rootState = null, propsState = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = controller.checkRootBlocking()
            val svc = RemotePrefs.service
            val scopeSize = try { svc?.scope?.size } catch (_: Throwable) { null }
            val lspSummary = if (svc != null) {
                try { "${svc.frameworkName} ${svc.frameworkVersion} · API ${svc.apiVersion}" }
                catch (_: Throwable) { T("已连接", "Connected") }
            } else ""
            _state.update {
                it.copy(
                    rootState = res.first,
                    propsState = res.second,
                    lspConnected = svc != null,
                    lspSummary = lspSummary,
                    lspScopeSize = scopeSize
                )
            }
            pollBoardOnce()
        }
    }

    private fun refreshLabelsAndBoard() {
        viewModelScope.launch(Dispatchers.IO) {
            val labels = controller.appLabelMap()
            _state.update { it.copy(appLabels = labels) }
        }
    }

    private fun pollChipOnce() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = Status.read(getApplication<Application>().contentResolver)
            val svc = RemotePrefs.service
            _state.update {
                it.copy(lastStatus = s, lspConnected = svc != null, statusTick = System.currentTimeMillis())
            }
        }
    }

    private fun pollBoardOnce() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = Status.read(getApplication<Application>().contentResolver)
            _state.update { it.copy(lastStatus = s, statusTick = System.currentTimeMillis()) }
        }
    }

    private fun pollMonitorOnce() {
        if (!_state.value.monitorActive || _state.value.monitorPaused) return
        val since = monSince
        viewModelScope.launch(Dispatchers.IO) {
            val r = Status.readEvents(getApplication<Application>().contentResolver, since) ?: return@launch
            val ev = r.optJSONArray("ev") ?: return@launch
            if (ev.length() == 0 && since != 0L) return@launch
            val rows = ArrayList<MonitorEventRow>(ev.length())
            for (i in 0 until ev.length()) {
                val e = ev.optJSONArray(i) ?: continue
                val p = e.optString(2)
                rows.add(
                    MonitorEventRow(
                        time = e.optLong(1),
                        pkg = p.substringBefore('#'),
                        profileId = p.substringAfter('#', ""),
                        where = e.optString(3),
                        key = e.optString(4),
                        value = e.optString(5),
                        count = e.optInt(6)
                    )
                )
            }
            val nextSeq = r.optLong("seq", since)
            withContext(Dispatchers.Main) {
                for (row in rows) {
                    monDeque.addFirst(row)
                    monCountMap[row.pkg] = (monCountMap[row.pkg] ?: 0) + row.count
                    while (monDeque.size > 600) monDeque.removeLast()
                }
                monSince = nextSeq
                _state.update {
                    it.copy(
                        monitorEvents = monDeque.toList(),
                        monitorCounts = LinkedHashMap(monCountMap)
                    )
                }
            }
        }
    }

    /**
     * Opens or closes the live monitor. While it is on, the hooks in every scoped app keep a small
     * read counter and send a batch every 30 s; while it is off they do nothing at all.
     */
    fun setMonitorActive(on: Boolean) {
        if (_state.value.monitorActive == on) return
        val app = getApplication<Application>()
        if (Locks.monitorOn(app) == on) {
            _state.update { it.copy(monitorActive = on) }
            return
        }
        Locks.setMonitor(app, on)
        _state.update { it.copy(monitorActive = on) }
        viewModelScope.launch(Dispatchers.IO) {
            controller.publishSaved()
        }
        if (!on) clearMonitor()
    }

    fun toggleMonitorPause() {
        _state.update { it.copy(monitorPaused = !it.monitorPaused) }
    }

    fun clearMonitor() {
        monDeque.clear()
        monCountMap.clear()
        _state.update { it.copy(monitorEvents = emptyList(), monitorCounts = emptyMap()) }
    }

    fun setMonitorFilter(pkg: String?) {
        _state.update { it.copy(monitorFilterPkg = pkg) }
    }

    fun setMonitorQuery(q: String) {
        _state.update { it.copy(monitorQuery = q) }
    }

    // ------------------------------------------------------------------ export / import

    fun exportBackup(password: String?) {
        saveQuiet()
        showSnackbar(T("正在导出到 Download/Mirage…", "Exporting to Download/Mirage…"))
        val pw = password?.takeIf { it.isNotEmpty() }?.toCharArray()
        viewModelScope.launch(Dispatchers.IO) {
            val (out, locked) = controller.exportBlocking(pw)
            withContext(Dispatchers.Main) {
                val name = out?.substringAfterLast('/')?.let { if (locked) "$it.mirage" else it }
                showSnackbar(
                    if (name != null) T("已导出：Download/Mirage/$name", "Exported: Download/Mirage/$name")
                    else T("导出失败：需要 root", "Export failed: needs root")
                )
            }
        }
    }

    fun requestImportList() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = controller.listBackupsBlocking()
            withContext(Dispatchers.Main) {
                if (list.isEmpty()) {
                    showSnackbar(T("Download/Mirage 里没有导出", "No exports in Download/Mirage"))
                } else {
                    _state.update { it.copy(importDialogFiles = list) }
                }
            }
        }
    }

    fun dismissImportList() {
        _state.update { it.copy(importDialogFiles = null) }
    }

    fun importBackup(pick: String, password: String?) {
        _state.update { it.copy(importDialogFiles = null) }
        showSnackbar(T("导入中…", "Importing…"))
        val pw = password?.takeIf { it.isNotEmpty() }?.toCharArray()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = controller.importBlocking(pick, pw)
            withContext(Dispatchers.Main) {
                if (outcome.badPassword) {
                    showSnackbar(T("密码错误或文件损坏", "Wrong password or damaged file"))
                    return@withContext
                }
                val r = outcome.result
                if (r == null) {
                    showSnackbar(T("导入失败：需要 root", "Import failed: needs root"))
                    return@withContext
                }
                controller.targets.clear()
                controller.targets.addAll(
                    controller.prefs.getStringSet(SpoofSchema.TARGETS_KEY, emptySet()) ?: emptySet()
                )
                controller.editingApp = null
                controller.viewingPhone = null
                controller.publishSaved()
                refreshAllSnapshot()
                var msg = T("已导入 ${r.profiles} 个配置", "Imported ${r.profiles} profiles")
                if (r.skipped.isNotEmpty()) {
                    msg += T("；未安装，跳过：", "; not installed, skipped: ") + r.skipped.joinToString()
                }
                if (r.older.isNotEmpty()) {
                    msg += T("；本机版本更旧，先更新：", "; older app version here, update first: ") + r.older.joinToString()
                }
                if (r.damaged.isNotEmpty()) {
                    msg += T("；校验失败，未恢复：", "; checksum failed, not restored: ") + r.damaged.joinToString()
                }
                // 6.0.0 (F): Keystore keys never leave the phone's security chip
                msg += "\n" + T("提示：", "Note: ") + r.keystoreNote
                _state.update { it.copy(importResultMessage = msg) }
            }
        }
    }

    fun dismissImportResult() {
        _state.update { it.copy(importResultMessage = null) }
    }
}
