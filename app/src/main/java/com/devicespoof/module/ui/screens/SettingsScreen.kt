package com.devicespoof.module.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.MirageController
import com.devicespoof.module.MirageUiState
import com.devicespoof.module.Profiles
import com.devicespoof.module.RootProps
import com.devicespoof.module.SpoofSchema
import com.devicespoof.module.Status
import com.devicespoof.module.T
import com.devicespoof.module.ui.components.AppIcon
import com.devicespoof.module.ui.components.MirageBottomSheet
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageCard
import com.devicespoof.module.ui.components.MirageSwitch
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.components.SheetActionRow
import com.devicespoof.module.ui.theme.MirageDialogShape
import com.devicespoof.module.ui.theme.MirageMonoStyle
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageThemeTokens
import org.json.JSONObject

@Composable
fun SettingsScreen(
    state: MirageUiState,
    controller: MirageController,
    onBack: () -> Unit,
    onStartPolling: () -> Unit,
    onStopPolling: () -> Unit,
    onRecheck: () -> Unit,
    onToggleSystemWide: (Boolean) -> Unit,
    onToggleAutoScope: (Boolean) -> Unit,
    onOpenExcludes: () -> Unit,
    onToggleMonitorPause: () -> Unit,
    onClearMonitor: () -> Unit,
    onSetMonitorFilter: (String?) -> Unit,
    onSetMonitorQuery: (String) -> Unit,
    onExport: (String?) -> Unit,
    onRequestImport: () -> Unit,
    onImportPick: (String, String?) -> Unit,
    onDismissImportList: () -> Unit,
    onDismissImportResult: () -> Unit,
    onToggleTheme: () -> Unit,
    onSetLanguage: (String) -> Unit,
    onOpenHelp: () -> Unit,
    onSetTimeLock: (Boolean, String) -> Unit = { _, _ -> },
    onSetLanguageLock: (Boolean, String) -> Unit = { _, _ -> }
) {
    val sem = MirageThemeTokens.colors
    var lockPicker by remember { mutableStateOf<String?>(null) } // "tz" | "loc"
    val context = androidx.compose.ui.platform.LocalContext.current

    DisposableEffect(Unit) {
        onStartPolling()
        onDispose { onStopPolling() }
    }

    var monitorOpen by remember { mutableStateOf(true) }
    var beatDetail by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var unlockPick by remember { mutableStateOf<String?>(null) }
    var showLangSheet by remember { mutableStateOf(false) }
    var showNoticeDialog by remember { mutableStateOf(false) }

    val beats = state.lastStatus?.optJSONObject("beats") ?: JSONObject()
    val sysPk = remember { setOf("android", "com.android.phone", "com.android.systemui", "com.android.settings") }
    val appBeats = remember(state.lastStatus, state.statusTick) {
        val list = ArrayList<Pair<String, JSONObject>>()
        val it = beats.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k !in sysPk) beats.optJSONObject(k)?.let { b -> list.add(k to b) }
        }
        list.sortByDescending { it.second.optLong("rx") }
        list
    }
    val ownBlobs = remember(state.statusTick, state.currentTargets) { controller.appBlobs() }

    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = T("设置", "Settings"), onBack = onBack)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Mode Switches Card
                item(key = "mode_card") {
                    MirageCard(padding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(T("全局模式", "System-wide"), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (state.systemWide) T("所有应用，无需勾选", "Every app, no ticks needed")
                                    else T("仅勾选的应用", "Only the apps you tick"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MirageSwitch(
                                checked = state.systemWide,
                                onCheckedChange = onToggleSystemWide,
                                description = T("全局模式", "System-wide")
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = sem.outlineSubtle.copy(alpha = 0.6f))
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(T("全部应用加入作用域", "All apps in scope"), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    text = if (state.autoScopeOn) T("已开 · ${state.excludeCount} 个保持真实", "On · ${state.excludeCount} left real")
                                    else T("关 · 只用 LSPosed 里勾选的", "Off · LSPosed ticks only"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MirageSwitch(
                                checked = state.autoScopeOn,
                                onCheckedChange = onToggleAutoScope,
                                description = T("全部应用加入作用域", "All apps in scope")
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        MirageButton(
                            label = T("保持真实的应用", "Apps left real"),
                            variant = MirageButtonVariant.Tonal,
                            small = true,
                            onClick = onOpenExcludes,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Live Status Board
                item(key = "status_board") {
                    MirageCard(padding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                T("实时状态", "Live status"),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("重新检查", "Recheck"),
                                icon = Icons.Rounded.Refresh,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                onClick = onRecheck
                            )
                        }

                        BoardSection(T("系统", "SYSTEM"))
                        BoardRow(
                            state = when (state.rootState) { true -> 1; false -> 2; else -> 0 },
                            title = "Root",
                            detail = when (state.rootState) {
                                true -> T("已授权", "Granted")
                                false -> T("未授权：在 APatch 里给 Mirage 授权", "Not granted: allow Mirage in APatch")
                                else -> T("检查中…", "Checking…")
                            }
                        )
                        BoardRow(
                            state = if (state.lspConnected) 1 else 2,
                            title = "LSPosed",
                            detail = if (state.lspConnected) state.lspSummary.ifEmpty { T("已连接", "Connected") }
                            else T("未连接：在 LSPosed 启用 Mirage 后重开", "Not connected: enable Mirage in LSPosed, reopen")
                        )
                        BoardRow(
                            state = if ((state.lspScopeSize ?: 0) > 0) 1 else if (!state.lspConnected) 0 else 2,
                            title = T("作用域", "Scope"),
                            detail = state.lspScopeSize?.let {
                                T("$it 个应用/进程", "$it apps / processes") +
                                    (if (state.autoScopeOn) T(" · 全部应用", " · all apps") else "")
                            } ?: "–"
                        )
                        val sysBeat = beats.optJSONObject("android")
                        if (sysBeat != null) {
                            val (s, d) = beatDigest(sysBeat, controller)
                            BoardRow(s, T("系统框架钩子", "System framework hooks"), d) {
                                beatDetail = T("系统框架", "System framework") to sysBeat
                            }
                        } else {
                            BoardRow(2, T("系统框架钩子", "System framework hooks"), T("未运行：作用域勾选系统框架并重启", "Not running: scope System Framework and reboot"))
                        }
                        listOf(
                            "com.android.phone" to T("电话进程", "Phone process"),
                            "com.android.systemui" to T("系统界面", "System UI"),
                            "com.android.settings" to T("设置", "Settings")
                        ).forEach { (pk, nm) ->
                            val b = beats.optJSONObject(pk)
                            if (b != null) {
                                val (s, d) = beatDigest(b, controller)
                                BoardRow(s, nm, d) { beatDetail = nm to b }
                            } else {
                                BoardRow(0, nm, T("尚未上报（勾选作用域后启动或重启）", "No report yet (scope it, then open or reboot)"))
                            }
                        }
                        if (state.systemWide) {
                            val needProps = RootProps.propsFor(controller.savedDefaultFields()).isNotEmpty()
                            if (needProps || state.propsState == true) {
                                BoardRow(
                                    state = when (state.propsState) { true -> 1; false -> 2; else -> 0 },
                                    title = T("机型属性模块", "Model props module"),
                                    detail = when (state.propsState) {
                                        true -> "mirage_props " + T("已加载", "loaded")
                                        false -> T("未安装：保存一次", "Not installed: save once")
                                        else -> "…"
                                    }
                                )
                            }
                            val want = state.fields["model"]?.takeIf { it.on }?.value.orEmpty()
                            if (want.isNotEmpty()) {
                                val ok = Build.MODEL == want
                                BoardRow(
                                    state = if (ok) 1 else 2,
                                    title = T("机型生效", "Model live"),
                                    detail = "Build.MODEL = ${Build.MODEL}" + if (ok) "" else T("（应为 $want）", " (want $want)")
                                )
                            }
                        }

                        BoardSection(T("应用（${appBeats.size}）", "APPS (${appBeats.size})"))
                        if (appBeats.isEmpty()) {
                            BoardRow(
                                0,
                                T("还没有应用上报", "No app has reported yet"),
                                T("打开一个作用域内的应用，它启动时会出现在这里", "Open an app in scope; it shows up here when it starts")
                            )
                        } else {
                            appBeats.take(40).forEach { (pk, b) ->
                                val (s, d) = beatDigest(b, controller)
                                val label = state.appLabels[pk] ?: controller.appLabel(pk)
                                val prof = when (b.optString("prof")) {
                                    "own" -> T("单独配置", "own profile")
                                    "system-wide" -> T("全局", "system-wide")
                                    else -> T("默认", "default")
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { beatDetail = label to b }
                                        .padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(modifier = Modifier.size(40.dp)) {
                                        AppIcon(packageName = pk, size = 40.dp, contentDescription = label)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .offset(x = 2.dp, y = 2.dp)
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when (s) { 1 -> sem.ok; 2 -> sem.bad; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                                                )
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "$prof · $d",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        BoardSection(T("配置", "PROFILES"))
                        val defOn = SpoofSchema.fields.count {
                            val st = state.fields[it.key]
                            st != null && st.on && st.value.trim().isNotEmpty()
                        }
                        BoardRow(if (defOn > 0) 1 else 0, T("默认配置", "Default profile"), T("$defOn 项开启", "$defOn fields on"))
                        ownBlobs.forEach { (pk, blob) ->
                            val n = try { JSONObject(blob).optJSONObject("fields")?.length() ?: 0 } catch (_: Throwable) { 0 }
                            val b = beats.optJSONObject(pk)
                            val live = b != null && b.optString("prof") == "own"
                            BoardRow(
                                if (live) 1 else 0,
                                state.appLabels[pk] ?: controller.appLabel(pk),
                                T("$n 项", "$n fields") + " · " + (if (live) T("已生效 ", "live ") + controller.formatAgo(b!!.optLong("rx")) else T("等待应用启动", "waiting to start"))
                            )
                        }
                    }
                }

                // 27e: Phone locks — Language and Time fixed for the whole phone, over every profile
                item(key = "locks_card") {
                    MirageCard(padding = 16.dp) {
                        Text(T("手机锁定", "Phone locks"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        listOf(
                            Triple("loc", T("语言", "Language"), state.lockLocOn to state.lockLoc),
                            Triple("tz", T("时间", "Time"), state.lockTzOn to state.lockTz)
                        ).forEach { (kind, label, st) ->
                            val (on, value) = st
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { lockPicker = kind }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                                    Text(
                                        text = value.ifEmpty { T("点按选择", "Tap to pick") },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MirageSwitch(
                                    checked = on,
                                    onCheckedChange = { c ->
                                        if (c && value.isEmpty()) lockPicker = kind
                                        else if (kind == "tz") onSetTimeLock(c, value) else onSetLanguageLock(c, value)
                                    },
                                    description = label
                                )
                            }
                        }
                        if (state.dataGuard) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                T("数据保护已开：移动数据走真实网络", "Data guard on: mobile data uses the real network"),
                                style = MaterialTheme.typography.bodySmall,
                                color = sem.warn
                            )
                        }
                    }
                }

                // Collapsible Live Monitor
                item(key = "live_monitor") {
                    MirageCard(padding = 16.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { monitorOpen = !monitorOpen },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(T("实时监控", "Live monitor"), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    T("应用读取了什么，Mirage 给了什么", "What each app read, and what Mirage gave it"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                if (monitorOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = monitorOpen) {
                            Column(
                                modifier = Modifier.padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MirageButton(
                                        label = if (state.monitorPaused) T("继续", "Resume") else T("暂停", "Pause"),
                                        icon = if (state.monitorPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                        variant = MirageButtonVariant.Tonal,
                                        small = true,
                                        onClick = onToggleMonitorPause
                                    )
                                    MirageButton(
                                        label = T("清空", "Clear"),
                                        icon = Icons.Rounded.Delete,
                                        variant = MirageButtonVariant.Tonal,
                                        small = true,
                                        onClick = onClearMonitor
                                    )
                                }
                                OutlinedTextField(
                                    value = state.monitorQuery,
                                    onValueChange = onSetMonitorQuery,
                                    singleLine = true,
                                    shape = MiragePillShape,
                                    leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                                    placeholder = { Text(T("筛选应用或字段", "Filter app or field"), fontSize = 13.sp) },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Chips
                                val totalReads = state.monitorCounts.values.sum()
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = state.monitorFilterPkg == null,
                                        onClick = { onSetMonitorFilter(null) },
                                        label = { Text("${T("全部", "All")} $totalReads") }
                                    )
                                    state.monitorCounts.entries.sortedByDescending { it.value }.take(12).forEach { (pk, n) ->
                                        val lbl = state.appLabels[pk] ?: pk.substringAfterLast('.')
                                        FilterChip(
                                            selected = state.monitorFilterPkg == pk,
                                            onClick = { onSetMonitorFilter(pk) },
                                            label = { Text("$lbl $n") }
                                        )
                                    }
                                }

                                // Grouped events
                                val q = state.monitorQuery.trim().lowercase()
                                val grouped = state.monitorEvents
                                    .filter { ev ->
                                        (state.monitorFilterPkg == null || ev.pkg == state.monitorFilterPkg) &&
                                            (q.isEmpty() || ev.pkg.lowercase().contains(q) || ev.key.lowercase().contains(q) || ev.value.lowercase().contains(q))
                                    }
                                    .groupBy { it.pkg }

                                if (grouped.isEmpty()) {
                                    Text(
                                        text = if (state.lastStatus == null) T("系统框架钩子未运行，监控需要它", "The monitor needs the System framework hooks running")
                                        else T("打开一个作用域内的应用，它读取的内容会实时出现在这里", "Open an app in scope; what it reads shows up here live"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                } else {
                                    grouped.entries.take(10).forEach { (pk, events) ->
                                        val lbl = state.appLabels[pk] ?: pk
                                        val total = events.sumOf { it.count }
                                        val leaked = events.any { it.key.startsWith("!") }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp, bottom = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AppIcon(packageName = pk, size = 24.dp, contentDescription = lbl)
                                            Text(
                                                lbl,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                T("$total 次", "$total reads"),
                                                style = MirageMonoStyle.copy(fontSize = 11.sp),
                                                color = if (leaked) sem.bad else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        events.take(15).forEach { ev ->
                                            val isLeak = ev.key.startsWith("!")
                                            val cleanKey = ev.key.removePrefix("!")
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 32.dp, top = 2.dp, bottom = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = controller.fieldLabel(cleanKey) +
                                                            (if (isLeak) T(" · 真实值泄露", " · leaked") else "") +
                                                            (if (ev.count > 1) " ×${ev.count}" else ""),
                                                        fontSize = 12.sp,
                                                        color = if (isLeak) sem.bad else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${ev.where} → ${ev.value}",
                                                        style = MirageMonoStyle.copy(fontSize = 10.sp),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = controller.formatClock(ev.time),
                                                    style = MirageMonoStyle.copy(fontSize = 10.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Backup & About
                item(key = "about") {
                    MirageCard(padding = 16.dp) {
                        Text(T("备份与关于", "Backup & About"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Mirage ${controller.versionName()} · app.mirage.zh",
                            style = MirageMonoStyle.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MirageButton(
                                label = T("导出", "Export"),
                                icon = Icons.Rounded.Upload,
                                onClick = { showExportDialog = true },
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("导入", "Import"),
                                icon = Icons.Rounded.Download,
                                onClick = onRequestImport,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MirageButton(
                                label = T("语言", "Language"),
                                icon = Icons.Rounded.Language,
                                onClick = { showLangSheet = true },
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = if (state.darkTheme) T("浅色模式", "Light") else T("深色模式", "Dark"),
                                icon = if (state.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                onClick = onToggleTheme,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MirageButton(
                                label = T("使用说明", "How it works"),
                                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                                variant = MirageButtonVariant.Text,
                                onClick = onOpenHelp,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = "NOTICE",
                                variant = MirageButtonVariant.Text,
                                onClick = { showNoticeDialog = true },
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // Beat detail dialog
    beatDetail?.let { (title, b) ->
        val g = b.optJSONObject("g") ?: JSONObject()
        val sb = StringBuilder()
        sb.append(T("配置：", "Profile: ")).append(b.optString("prof")).append("\n")
        sb.append(T("字段：", "Fields: ")).append(b.optInt("n")).append("\n\n")
        for (k in Status.GROUPS) {
            val v = g.optString(k, "")
            if (v.isEmpty()) continue
            sb.append(when (v) { "ok" -> "✓ "; "off" -> "– "; else -> "✗ " }).append(controller.groupName(k)).append("\n")
        }
        val e = b.optJSONArray("e")
        if (e != null && e.length() > 0) {
            sb.append("\n").append(T("失败的钩子：", "Failed hooks:")).append("\n")
            for (i in 0 until e.length()) sb.append("• ").append(e.optString(i)).append("\n")
        }
        AlertDialog(
            onDismissRequest = { beatDetail = null },
            shape = MirageDialogShape,
            title = { Text(title) },
            text = { Text(sb.toString().trim(), style = MirageMonoStyle.copy(fontSize = 12.sp)) },
            confirmButton = { TextButton(onClick = { beatDetail = null }) { Text("OK") } }
        )
    }

    // Export password dialog
    if (showExportDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            shape = MirageDialogShape,
            title = { Text(T("导出到 Download/Mirage", "Export to Download/Mirage")) },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    placeholder = { Text(T("密码（留空 = 不加密）", "Password (empty = not locked)")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    onExport(pw.ifEmpty { null })
                }) { Text(T("导出", "Export")) }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text(T("取消", "Cancel")) } }
        )
    }

    // Import picker list
    state.importDialogFiles?.let { files ->
        MirageBottomSheet(
            title = T("从 Download/Mirage 导入", "Import from Download/Mirage"),
            onDismiss = onDismissImportList
        ) {
            files.forEach { file ->
                val locked = file.endsWith(".mirage")
                SheetActionRow(
                    icon = Icons.Rounded.Download,
                    label = file,
                    hint = if (locked) T("已加密，需要密码", "Password protected") else T("未加密备份", "Plain backup"),
                    onClick = {
                        if (locked) {
                            onDismissImportList()
                            unlockPick = file
                        } else {
                            onImportPick(file, null)
                        }
                    }
                )
            }
        }
    }

    // Unlock encrypted backup dialog
    unlockPick?.let { file ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { unlockPick = null },
            shape = MirageDialogShape,
            title = { Text(T("解锁 $file", "Unlock $file")) },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    placeholder = { Text(T("密码", "Password")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = file
                    unlockPick = null
                    onImportPick(target, pw)
                }) { Text(T("解锁并导入", "Unlock")) }
            },
            dismissButton = { TextButton(onClick = { unlockPick = null }) { Text(T("取消", "Cancel")) } }
        )
    }

    // Import result dialog
    state.importResultMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = onDismissImportResult,
            shape = MirageDialogShape,
            title = { Text(T("导入完成", "Import done")) },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = onDismissImportResult) { Text("OK") } }
        )
    }

    // 27e lock pickers: one row per country (its language or its time zone)
    lockPicker?.let { kind ->
        MirageBottomSheet(
            title = if (kind == "tz") T("锁定时间", "Lock time") else T("锁定语言", "Lock language"),
            onDismiss = { lockPicker = null }
        ) {
            val rows = remember(kind) {
                com.devicespoof.module.Presets.countries
                    .map { c -> c.label to (if (kind == "tz") c.timezone else c.locale) }
                    .filter { it.second.isNotEmpty() }
                    .distinctBy { it.second }
                    .sortedBy { it.first }
            }
            androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 520.dp)) {
                items(rows.size) { i ->
                    val (lbl, v) = rows[i]
                    val cur = if (kind == "tz") state.lockTz else state.lockLoc
                    SheetActionRow(
                        icon = if (cur == v) Icons.Rounded.CheckCircle else Icons.Rounded.Language,
                        label = "$lbl · $v",
                        onClick = {
                            lockPicker = null
                            if (kind == "tz") onSetTimeLock(true, v) else onSetLanguageLock(true, v)
                        }
                    )
                }
            }
        }
    }

    // Language sheet
    if (showLangSheet) {
        MirageBottomSheet(title = T("语言", "Language"), onDismiss = { showLangSheet = false }) {
            listOf("auto" to T("跟随系统", "Auto"), "en" to "English", "zh" to "中文").forEach { (code, lbl) ->
                SheetActionRow(
                    icon = if (state.languageMode == code) Icons.Rounded.CheckCircle else Icons.Rounded.Language,
                    label = lbl,
                    onClick = { showLangSheet = false; onSetLanguage(code) }
                )
            }
        }
    }

    if (showNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showNoticeDialog = false },
            shape = MirageDialogShape,
            title = { Text("NOTICE") },
            text = {
                Text(
                    "Mirage UI design system tokens adapted from Google's Now in Android (Apache License 2.0).\n\n" +
                        "Manufacturer brand logos: Simple Icons (CC0-1.0) and MIT wordmarks.\n" +
                        "App icons are loaded exclusively at runtime from Android PackageManager.\n" +
                        "Map picker uses bundled Leaflet + OpenStreetMap tiles.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { TextButton(onClick = { showNoticeDialog = false }) { Text("OK") } }
        )
    }
}

@Composable
private fun BoardSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun BoardRow(
    state: Int,
    title: String,
    detail: String,
    onClick: (() -> Unit)? = null
) {
    val sem = MirageThemeTokens.colors
    val (icon, tint) = when (state) {
        1 -> Icons.Rounded.CheckCircle to sem.ok
        2 -> Icons.Rounded.Cancel to sem.bad
        else -> Icons.Rounded.RemoveCircleOutline to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onClick != null) {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun beatDigest(b: JSONObject, controller: MirageController): Pair<Int, String> {
    val g = b.optJSONObject("g") ?: JSONObject()
    var ok = 0
    var bad = 0
    val parts = ArrayList<String>()
    for (k in Status.GROUPS) {
        val v = g.optString(k, "")
        if (v.isEmpty()) continue
        when (v) {
            "ok" -> ok++
            "off" -> {}
            else -> bad++
        }
        parts.add(controller.groupName(k) + when (v) { "ok" -> " ✓"; "off" -> ""; else -> " ✗" })
    }
    val st = if (bad > 0) 2 else if (ok > 0) 1 else 0
    return st to (parts.joinToString(" · ") + " · " + controller.formatAgo(b.optLong("rx", b.optLong("t"))))
}
