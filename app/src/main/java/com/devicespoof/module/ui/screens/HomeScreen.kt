package com.devicespoof.module.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.MirageUiState
import com.devicespoof.module.ProfileSummary
import com.devicespoof.module.T
import com.devicespoof.module.flagEmoji
import com.devicespoof.module.ui.components.AppIcon
import com.devicespoof.module.ui.components.BrandLogoTile
import com.devicespoof.module.ui.components.MirageBottomSheet
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageCard
import com.devicespoof.module.ui.components.MirageLogo
import com.devicespoof.module.ui.components.MirageSwitch
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.components.SheetActionRow
import com.devicespoof.module.ui.components.displayDeviceTitle
import com.devicespoof.module.ui.components.pluralApps
import com.devicespoof.module.ui.theme.MirageCardShape
import com.devicespoof.module.ui.theme.MirageDialogShape
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageThemeTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: MirageUiState,
    onToggleMaster: (Boolean) -> Unit,
    onOpenProfile: (String) -> Unit,
    onActivateProfile: (String) -> Unit,
    onDeactivateProfile: () -> Unit,
    onCreateProfile: (String) -> Boolean,
    onRenameProfile: (String, String) -> Unit,
    onDuplicateProfile: (String, String) -> Unit,
    onDeleteProfile: (String, Boolean, String?) -> Unit,
    onResetProfile: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onSetLanguage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    // 6.0.0 (D): pull-to-refresh re-links scope, config and slots; no extra button
    onRelink: () -> Unit = {},
    // KM edition: re-read /proc/mirage_km for the kernel card
    onCheckKernel: () -> Unit = {},
    // 6.0.0 (A): Phone locks moved up here, from Settings
    onSetTimeLock: (Boolean, String) -> Unit = { _, _ -> },
    onSetLanguageLock: (Boolean, String) -> Unit = { _, _ -> }
) {
    val sem = MirageThemeTokens.colors
    var showLangSheet by remember { mutableStateOf(false) }
    var lockPicker by remember { mutableStateOf<String?>(null) } // "tz" | "loc"
    var showNewDialog by remember { mutableStateOf(false) }
    var menuProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var renameProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var duplicateProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var deleteProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var resetProfile by remember { mutableStateOf<ProfileSummary?>(null) }

    val heroTitle = when {
        !state.lspConnected -> T("未连接 LSPosed", "LSPosed off")
        !state.masterOn -> T("Mirage 已关闭", "Mirage Off")
        state.lastStatus == null -> T("需要重启", "Reboot needed")
        else -> T("Mirage 运行中", "Mirage Active")
    }
    val heroAccent = when {
        !state.lspConnected -> sem.bad
        !state.masterOn -> MaterialTheme.colorScheme.onSurfaceVariant
        state.lastStatus == null -> sem.warn
        else -> sem.ok
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(sem.canvas)
    ) {
        MirageTopAppBar(
            title = "Mirage",
            leading = { MirageLogo(size = 32.dp) },
            actions = {
                IconButton(onClick = { showLangSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = T("语言", "Language"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (state.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = T("切换主题", "Toggle theme"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .testTag("settings_button")
                        .semantics { contentDescription = "Settings" }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            // 6.0.0 (D): the single repair action - pull down on Home
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = state.relinkBusy,
                onRefresh = onRelink,
                modifier = Modifier.fillMaxSize()
            ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Hero Status Card
                item(key = "hero") {
                    // 6.0.0 (D): the hero card flashes green after a successful re-link, red with the reason after a failure
                    val flashOk = state.relinkMessage != null && state.relinkOk == true
                    val flashBad = state.relinkMessage != null && state.relinkOk == false
                    val heroContainer = when {
                        flashOk -> sem.okContainer
                        flashBad -> sem.badContainer
                        !state.masterOn -> null
                        !state.lspConnected -> sem.badContainer
                        state.lastStatus == null -> sem.warnContainer
                        else -> sem.okContainer
                    }
                    val heroOn = when {
                        flashOk -> sem.onOkContainer
                        flashBad -> sem.onBadContainer
                        !state.masterOn -> MaterialTheme.colorScheme.onSurface
                        !state.lspConnected -> sem.onBadContainer
                        state.lastStatus == null -> sem.onWarnContainer
                        else -> sem.onOkContainer
                    }
                    MirageCard(padding = 20.dp, containerColor = heroContainer) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(heroAccent)
                                    )
                                    Text(
                                        text = heroTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = heroOn
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (state.masterOn) {
                                        T("当前：${state.activePhoneName}", "Live: ${state.activePhoneName}")
                                    } else {
                                        T("所有设置均已保留", "All settings kept safe")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = heroOn.copy(alpha = 0.75f)
                                )
                            }
                            MirageSwitch(
                                checked = state.masterOn,
                                onCheckedChange = onToggleMaster,
                                description = T("Mirage 总开关", "Mirage master switch")
                            )
                        }

                        Spacer(Modifier.height(14.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusChip(
                                ok = state.lspConnected,
                                label = if (state.lspConnected) T("LSPosed 正常", "LSPosed ok")
                                else T("LSPosed 未连接", "LSPosed missing")
                            )
                            StatusChip(
                                ok = state.rootState == true,
                                label = when (state.rootState) {
                                    true -> T("Root 正常", "Root ok")
                                    false -> T("Root 缺失", "Root missing")
                                    else -> T("Root 检查中", "Root checking")
                                }
                            )
                            StatusChip(
                                ok = state.systemWide,
                                neutral = !state.systemWide,
                                label = if (state.systemWide) T("全局模式开", "System-wide on")
                                else T("全局模式关", "System-wide off")
                            )
                        }

                        // 6.0.0 (A): Phone locks (Language + Time) now lives in this top card
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = T("手机锁定", "Phone locks"),
                            style = MaterialTheme.typography.titleSmall,
                            color = heroOn
                        )
                        listOf(
                            Triple("loc", T("语言", "Language"), state.lockLocOn to state.lockLoc),
                            Triple("tz", T("时间", "Time"), state.lockTzOn to state.lockTz)
                        ).forEach { (kind, label, st) ->
                            val (on, value) = st
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { lockPicker = kind }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (on) heroOn else heroOn.copy(alpha = 0.55f)
                                    )
                                    Text(
                                        text = value.ifEmpty { T("点按选择", "Tap to pick") },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = heroOn.copy(alpha = 0.7f)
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

                        if (state.relinkMessage != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.relinkMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = heroOn
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        MirageButton(
                            label = T("使用说明", "How it works"),
                            onClick = onOpenHelp,
                            variant = MirageButtonVariant.Text,
                            icon = Icons.AutoMirrored.Rounded.HelpOutline,
                            small = true,
                            modifier = Modifier.offset(x = (-10).dp)
                        )
                    }
                }

                // Profiles Header Row (R2: icon + plain "New", no double "+")
                item(key = "profiles_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = T("配置 · ${state.profiles.size}", "Profiles · ${state.profiles.size}"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        MirageButton(
                            label = T("新建", "New"),
                            onClick = { showNewDialog = true },
                            variant = MirageButtonVariant.Tonal,
                            icon = Icons.Rounded.Add,
                            small = true
                        )
                    }
                }

                // Profile Cards
                items(
                    items = state.profiles,
                    key = { it.name }
                ) { profile ->
                    val canSwipeDelete = !profile.isLive && state.profiles.size > 1 && profile.name != state.activePhoneName
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart && canSwipeDelete) {
                                onDeleteProfile(profile.name, false, null)
                                true
                            } else false
                        }
                    )
                    LaunchedEffect(state.profiles) {
                        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                        }
                    }

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = canSwipeDelete,
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(MirageCardShape)
                                    .background(sem.badContainer)
                                    .padding(end = 24.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = T("删除", "Delete"),
                                    tint = sem.onBadContainer
                                )
                            }
                        }
                    ) {
                        ProfileCardItem(
                            profile = profile,
                            onClick = { onOpenProfile(profile.name) },
                            onLongPress = { menuProfile = profile },
                            onMenuClick = { menuProfile = profile },
                            onSetLive = { on -> if (on) onActivateProfile(profile.name) else onDeactivateProfile() }
                        )
                    }
                }

                // KM edition: the kernel card. The mirage_km LKM owns utsname; LSPosed owns properties.
                item(key = "kernel") {
                    val k = state.kernel
                    val dim = if (k.present) 1f else 0.55f
                    MirageCard(padding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = T("内核伪装", "Kernel spoof"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        !k.present -> T("未加载 mirage_km 模块", "mirage_km module not loaded")
                                        k.enabled -> T("内核层正在提供伪装", "The kernel layer is serving the fake")
                                        else -> T("模块已加载，尚未开启", "Module loaded, not switched on")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusChip(
                                ok = k.present && k.enabled,
                                neutral = !k.present,
                                label = when {
                                    !k.present -> T("仅 LSPosed", "LSPosed only")
                                    k.enabled -> T("已开启", "On")
                                    else -> T("已加载", "Loaded")
                                }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        KernelOwnerRow(
                            title = T("内核负责", "Kernel owns"),
                            body = T(
                                "uname、/proc/version、主机名、内核版本",
                                "uname, /proc/version, hostname, kernel release"
                            ),
                            dim = dim
                        )
                        Spacer(Modifier.height(6.dp))
                        KernelOwnerRow(
                            title = T("LSPosed 负责", "LSPosed owns"),
                            body = T(
                                "机型、序列号、指纹、IMEI、MAC、GPS 等其余伪装",
                                "model, serial, fingerprint, IMEI, MAC, GPS and the rest"
                            ),
                            dim = 1f
                        )
                        if (k.present && k.osrelease.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "uname -r → ${k.osrelease}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!k.present) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = T(
                                    "提示：装好 mirage_km 模块并执行 ctl.sh load 后，内核层会显示同一台设备；其余伪装现在照常工作。",
                                    "Hint: install the mirage_km module and run ctl.sh load, and the kernel layer shows the same device. Everything else works now."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        MirageButton(
                            label = T("检查模块", "Check module"),
                            onClick = onCheckKernel,
                            variant = MirageButtonVariant.Text,
                            icon = Icons.Rounded.RestartAlt,
                            small = true,
                            modifier = Modifier.offset(x = (-10).dp)
                        )
                    }
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
            }
            }
        }
    }

    // 6.0.0 (A): language / time lock pickers, moved here with the card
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

    // Language Sheet
    if (showLangSheet) {
        MirageBottomSheet(
            title = T("语言", "Language"),
            onDismiss = { showLangSheet = false }
        ) {
            listOf(
                "auto" to T("跟随系统", "Auto"),
                "en" to "English",
                "zh" to "中文"
            ).forEach { (code, label) ->
                val selected = state.languageMode == code
                SheetActionRow(
                    icon = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Language,
                    label = label,
                    hint = if (selected) T("当前", "Selected") else null,
                    onClick = {
                        showLangSheet = false
                        onSetLanguage(code)
                    }
                )
            }
        }
    }

    // New Profile Dialog
    if (showNewDialog) {
        val defaultName = "profile-${state.profiles.size + 1}"
        var text by remember { mutableStateOf(defaultName) }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            shape = MirageDialogShape,
            title = { Text(T("新配置名称", "New profile name")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(40) },
                    singleLine = true,
                    placeholder = { Text(defaultName) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (onCreateProfile(text)) showNewDialog = false
                }) {
                    Text(T("创建", "Create"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text(T("取消", "Cancel"))
                }
            }
        )
    }

    // Profile Overflow / Long-Press Sheet
    menuProfile?.let { prof ->
        val isLast = state.profiles.size <= 1
        MirageBottomSheet(
            title = prof.name,
            onDismiss = { menuProfile = null }
        ) {
            if (!prof.isLive) {
                SheetActionRow(
                    icon = Icons.Rounded.PlayArrow,
                    label = T("启用", "Make live"),
                    onClick = {
                        menuProfile = null
                        onActivateProfile(prof.name)
                    }
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.Edit,
                label = T("重命名", "Rename"),
                onClick = {
                    menuProfile = null
                    renameProfile = prof
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.ContentCopy,
                label = T("复制", "Duplicate"),
                onClick = {
                    menuProfile = null
                    duplicateProfile = prof
                }
            )
            if (isLast) {
                SheetActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    label = T("重置", "Reset"),
                    hint = T("唯一的配置无法删除，可随机重置", "Only profile; resets with a fresh random identity"),
                    danger = true,
                    onClick = {
                        menuProfile = null
                        resetProfile = prof
                    }
                )
            } else {
                SheetActionRow(
                    icon = Icons.Rounded.Delete,
                    label = T("删除", "Delete"),
                    danger = true,
                    onClick = {
                        menuProfile = null
                        deleteProfile = prof
                    }
                )
            }
        }
    }

    // Rename Dialog
    renameProfile?.let { prof ->
        var text by remember(prof.name) { mutableStateOf(prof.name) }
        AlertDialog(
            onDismissRequest = { renameProfile = null },
            shape = MirageDialogShape,
            title = { Text(T("重命名", "Rename")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(40) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameProfile(prof.name, text)
                    renameProfile = null
                }) { Text(T("保存", "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { renameProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Duplicate Dialog
    duplicateProfile?.let { prof ->
        var text by remember(prof.name) { mutableStateOf("${prof.name}-copy") }
        AlertDialog(
            onDismissRequest = { duplicateProfile = null },
            shape = MirageDialogShape,
            title = { Text(T("复制配置", "Duplicate profile")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(40) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDuplicateProfile(prof.name, text)
                    duplicateProfile = null
                }) { Text(T("复制", "Duplicate")) }
            },
            dismissButton = {
                TextButton(onClick = { duplicateProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Reset Last Profile Dialog
    resetProfile?.let { prof ->
        AlertDialog(
            onDismissRequest = { resetProfile = null },
            shape = MirageDialogShape,
            title = { Text(T("重置 ${prof.name}？", "Reset ${prof.name}?")) },
            text = {
                Text(
                    T(
                        "将生成一个全新的随机身份并清空当前应用列表。",
                        "Generates a fresh random identity and clears its app list."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onResetProfile(prof.name)
                    resetProfile = null
                }) { Text(T("重置", "Reset"), color = sem.bad) }
            },
            dismissButton = {
                TextButton(onClick = { resetProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Rich Delete Confirm Dialog (sandbox checkbox OFF by default, handoff picker for live)
    deleteProfile?.let { prof ->
        val others = state.profiles.filter { it.name != prof.name }
        val deletingActive = prof.name == state.activePhoneName
        var wipeData by remember { mutableStateOf(false) }
        var handoff by remember { mutableStateOf<String?>(others.firstOrNull()?.name) }
        val titleText = displayDeviceTitle(prof.brand, prof.model).ifEmpty { T("未设置机型", "No model") }

        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            shape = MirageDialogShape,
            title = { Text(T("删除 ${prof.name}？", "Delete ${prof.name}?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$titleText · ${pluralApps(prof.targetPackages.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = wipeData, onCheckedChange = { wipeData = it })
                        Text(
                            text = T("同时删除其应用的沙盒数据", "Also delete its apps' sandboxed data"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (deletingActive) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = T("切换启用配置：", "Make another profile live:"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        others.take(4).forEach { o ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = handoff == o.name,
                                    onClick = { handoff = o.name }
                                )
                                Text(o.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = handoff == null,
                                onClick = { handoff = null }
                            )
                            Text(T("关闭 Mirage", "Turn Mirage off"), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProfile(prof.name, wipeData, if (deletingActive) handoff else null)
                    deleteProfile = null
                }) { Text(T("删除", "Delete"), color = sem.bad) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileCardItem(
    profile: ProfileSummary,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onMenuClick: () -> Unit,
    onSetLive: (Boolean) -> Unit
) {
    val sem = MirageThemeTokens.colors
    val deviceTitle = displayDeviceTitle(profile.brand, profile.model).ifEmpty {
        T("未设置机型", "No model set")
    }
    val flag = if (profile.countryIso.length == 2) flagEmoji(profile.countryIso) + " " else ""
    val metaParts = listOfNotNull(
        (flag + profile.carrier).trim().ifEmpty { null },
        profile.timezone.ifEmpty { null }
    ).joinToString(" · ")

    MirageCard(
        highlighted = profile.isLive,
        padding = 16.dp,
        modifier = Modifier
            .testTag("profile_card")
            .semantics { contentDescription = profile.name }
            .clip(MirageCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BrandLogoTile(brand = profile.brand, size = 44.dp)
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (profile.isLive) {
                        Text(
                            text = T("使用中", "live"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = sem.onOkContainer,
                            modifier = Modifier
                                .clip(MiragePillShape)
                                .background(sem.okContainer)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = deviceTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // 27h: menu first, switch on the far right edge, in line with the master switch above
            IconButton(onClick = onMenuClick) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = T("更多操作", "More actions"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            MirageSwitch(
                checked = profile.isLive,
                onCheckedChange = onSetLive,
                description = T("启用此配置", "Make this profile live")
            )
        }

        // Overlapping 24dp AppIcon row (R1)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val shown = profile.targetPackages.take(5)
            val extra = (profile.targetPackages.size - 5).coerceAtLeast(0)
            if (shown.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ringColor = if (profile.isLive) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface
                    shown.forEachIndexed { idx, pkg ->
                        Box(
                            modifier = Modifier
                                .offset(x = (-6 * idx).dp)
                                .size(28.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(ringColor)
                                .padding(2.dp)
                        ) {
                            AppIcon(packageName = pkg, size = 24.dp)
                        }
                    }
                    if (extra > 0) {
                        Text(
                            text = "+$extra",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.offset(x = (-6 * shown.size + 8).dp)
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Text(
                text = pluralApps(profile.targetPackages.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun KernelOwnerRow(title: String, body: String, dim: Float) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim)
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim)
        )
    }
}

@Composable
private fun StatusChip(
    ok: Boolean,
    label: String,
    neutral: Boolean = false
) {
    val sem = MirageThemeTokens.colors
    val bg = when {
        neutral -> sem.surfaceHigh
        ok -> sem.okContainer
        else -> sem.warnContainer
    }
    val fg = when {
        neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        ok -> sem.onOkContainer
        else -> sem.onWarnContainer
    }
    Row(
        modifier = Modifier
            .clip(MiragePillShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = if (ok || neutral) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}
