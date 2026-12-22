package com.devicespoof.module.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.MirageController
import com.devicespoof.module.MirageUiState
import com.devicespoof.module.Profiles
import com.devicespoof.module.T
import com.devicespoof.module.ui.components.AppIcon
import com.devicespoof.module.ui.components.MirageBottomSheet
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageCard
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.components.SheetActionRow
import com.devicespoof.module.ui.theme.MirageCardShape
import com.devicespoof.module.ui.theme.MirageDialogShape
import com.devicespoof.module.ui.theme.MirageMonoStyle
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageThemeTokens

@Composable
fun SandboxScreen(
    pkg: String,
    state: MirageUiState,
    controller: MirageController,
    onBack: () -> Unit,
    onEnsureInit: () -> Unit,
    onSwitchOrLaunch: (id: String, name: String, openApp: Boolean) -> Unit,
    onPinShortcut: (id: String, name: String) -> Unit,
    onAddProfile: (String) -> Unit,
    onRenameProfile: (id: String, name: String) -> Unit,
    onSaveIds: (id: String, values: Map<String, String>) -> Unit = { _, _ -> },
    onDeleteProfile: (id: String, name: String, wipeData: Boolean) -> Unit,
    onRemoveFromMirage: (label: String, wipeData: Boolean) -> Unit,
    onDismissSwitchError: () -> Unit
) {
    val context = LocalContext.current
    val sem = MirageThemeTokens.colors
    val label = state.appLabels[pkg] ?: controller.appLabel(pkg)

    LaunchedEffect(pkg) { onEnsureInit() }

    val ap = remember(pkg, state.sandboxRefreshTick) { Profiles.get(context, pkg) }
    val profiles = ap?.list ?: emptyList()

    var menuProfile by remember { mutableStateOf<Profiles.Profile?>(null) }
    var renameProfile by remember { mutableStateOf<Profiles.Profile?>(null) }
    var deleteProfile by remember { mutableStateOf<Profiles.Profile?>(null) }
    var idsProfile by remember { mutableStateOf<Profiles.Profile?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }
    var showRemoveMirage by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(sem.canvas)
    ) {
        MirageTopAppBar(title = label, onBack = onBack)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Card with 64dp AppIcon (R3)
                item(key = "header") {
                    MirageCard(padding = 20.dp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            AppIcon(packageName = pkg, size = 64.dp, contentDescription = label)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pkg,
                                    style = MirageMonoStyle.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = T(
                                        "每个配置 = 独立账号：自己的数据 + 自己的设备身份",
                                        "Each profile = its own account: own data + own device ID"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Sandbox Profile Cards
                items(profiles, key = { it.id }) { p ->
                    val isLive = ap?.active == p.id
                    val fields = remember(pkg, p.id, state.sandboxRefreshTick) {
                        Profiles.fieldsOf(context, pkg, p.id)
                    }
                    val lastOpened = remember(pkg, p.id, state.sandboxRefreshTick) {
                        controller.getLastOpened(pkg, p.id)
                    }
                    val androidId = fields?.get("android_id")?.takeLast(6)?.let { "ID …$it" }
                    val gps = if (!fields?.get("gps_lat").isNullOrEmpty() && !fields?.get("gps_lon").isNullOrEmpty()) {
                        "${fields?.get("gps_lat")?.take(7)}, ${fields?.get("gps_lon")?.take(7)}"
                    } else null
                    val agoText = controller.formatAgo(lastOpened).takeIf { it.isNotEmpty() }?.let {
                        T("上次打开 $it", "opened $it")
                    }
                    val summaryLine = listOfNotNull(androidId, gps, agoText)
                        .joinToString(" · ")
                        .ifEmpty { T("已配置 ${fields?.size ?: 0} 项", "${fields?.size ?: 0} fields") }

                    MirageCard(highlighted = isLive, padding = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isLive) {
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
                                // 6.0.0 (G): full name, small, under the profile name
                                Text(
                                    text = controller.fullName(pkg, p.id),
                                    style = MirageMonoStyle.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = summaryLine,
                                    style = MirageMonoStyle.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // Overflow menu on EVERY profile including Main
                            IconButton(onClick = { menuProfile = p }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = T("更多操作", "More actions"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MirageButton(
                                label = T("启动", "Launch"),
                                icon = Icons.Rounded.PlayArrow,
                                variant = MirageButtonVariant.Filled,
                                small = true,
                                onClick = { onSwitchOrLaunch(p.id, p.name, true) },
                                modifier = Modifier.weight(1f)
                            )
                            if (!isLive) {
                                MirageButton(
                                    label = T("切换", "Switch"),
                                    icon = Icons.Rounded.SwapHoriz,
                                    variant = MirageButtonVariant.Tonal,
                                    small = true,
                                    onClick = { onSwitchOrLaunch(p.id, p.name, false) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            MirageButton(
                                label = T("桌面", "Home"),
                                icon = Icons.Rounded.Home,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                onClick = { onPinShortcut(p.id, p.name) }
                            )
                        }
                        // 30a/30b: this profile's own IDs, and a visible delete for every profile but Main
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MirageButton(
                                label = T("编辑 ID", "Edit IDs"),
                                icon = Icons.Rounded.Edit,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                onClick = { idsProfile = p },
                                modifier = Modifier.weight(1f)
                            )
                            if (p.id != "p0") {
                                MirageButton(
                                    label = T("删除", "Delete"),
                                    icon = Icons.Rounded.Delete,
                                    variant = MirageButtonVariant.Danger,
                                    small = true,
                                    onClick = { deleteProfile = p }
                                )
                            }
                        }
                    }
                }

                // New profile card button (R2: icon + plain "New profile" + muted subtitle, NO double "+")
                item(key = "new_profile_btn") {
                    Surface(
                        shape = MirageCardShape,
                        color = sem.surfaceHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sandbox_new_profile")
                            .semantics { contentDescription = "New profile" }
                            .clip(MirageCardShape)
                            .clickable { showNewDialog = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = T("新建配置", "New profile"),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = T("新账号 + 新身份", "new account + new ID"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Destructive Footer Button
                item(key = "remove_footer") {
                    Spacer(Modifier.height(6.dp))
                    MirageButton(
                        label = T("从 Mirage 移除这个应用", "Remove from Mirage"),
                        icon = Icons.Rounded.Delete,
                        variant = MirageButtonVariant.Danger,
                        onClick = { showRemoveMirage = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item(key = "spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // 30b: per-profile ID editor (own data only; empty override = from the phone profile)
    idsProfile?.let { p ->
        val cur = remember(p.id, state.sandboxRefreshTick) { Profiles.fieldsOf(context, pkg, p.id) ?: emptyMap() }
        val edits = remember(p.id) {
            androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
                for (k in Profiles.EDITOR_KEYS) put(k, cur[k].orEmpty())
            }
        }
        val brand = controller.savedDefaultFields()["brand"]
        var showMap by remember(p.id) { mutableStateOf(false) }
        if (showMap) {
            // 6.0.0 (H): the same map as the phone profile, for this app profile's GPS
            Surface(color = MirageThemeTokens.colors.canvas, modifier = Modifier.fillMaxSize()) {
                MapPickerScreen(
                    places = state.places,
                    initialLat = edits["gps_lat"]?.toDoubleOrNull() ?: 0.0,
                    initialLon = edits["gps_lon"]?.toDoubleOrNull() ?: 0.0,
                    onConfirm = { la, lo ->
                        edits["gps_lat"] = String.format(java.util.Locale.US, "%.6f", la)
                        edits["gps_lon"] = String.format(java.util.Locale.US, "%.6f", lo)
                        showMap = false
                    },
                    onBack = { showMap = false }
                )
            }
        }
        MirageBottomSheet(title = T("${p.name} · ID", "${p.name} · IDs"), onDismiss = { idsProfile = null }) {
            androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 520.dp)) {
                item(key = "map_button") {
                    MirageButton(
                        label = T("打开地图选点", "Pick on map"),
                        icon = Icons.Rounded.Place,
                        variant = MirageButtonVariant.Tonal,
                        onClick = { showMap = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                items(Profiles.EDITOR_KEYS) { k ->
                    val own = k.startsWith(Profiles.OWN)
                    val base = k.removePrefix(Profiles.OWN)
                    val label = when (base) {
                        "android_id" -> "Android ID"
                        "gps_lat" -> T("GPS 纬度", "GPS latitude")
                        "gps_lon" -> T("GPS 经度", "GPS longitude")
                        "imei" -> "IMEI"
                        "imei2" -> "IMEI 2"
                        "serial" -> T("序列号", "Serial")
                        "wifi_mac" -> "Wi-Fi MAC"
                        "bt_mac" -> "Bluetooth MAC"
                        else -> base
                    }
                    val gen: (() -> String)? = when (base) {
                        "android_id" -> { { com.devicespoof.module.Rand.androidId() } }
                        "imei", "imei2" -> { { com.devicespoof.module.Gen.imeiFor(brand) } }
                        "serial" -> { { com.devicespoof.module.Gen.serialFor(brand) } }
                        "wifi_mac", "bt_mac" -> { { com.devicespoof.module.Rand.mac() } }
                        else -> null
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = edits[k].orEmpty(),
                            onValueChange = { edits[k] = it },
                            singleLine = true,
                            label = { Text(label, fontSize = 11.sp) },
                            placeholder = { if (own) Text(T("跟随手机配置", "from phone profile"), fontSize = 12.sp) },
                            textStyle = MirageMonoStyle.copy(fontSize = 13.sp),
                            modifier = Modifier.weight(1f)
                        )
                        if (gen != null) {
                            IconButton(onClick = { edits[k] = gen() }) {
                                Icon(Icons.Rounded.Casino, contentDescription = T("随机生成", "Generate"))
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    MirageButton(
                        label = T("保存", "Save"),
                        icon = Icons.Rounded.CheckCircle,
                        variant = MirageButtonVariant.Filled,
                        onClick = {
                            idsProfile = null
                            onSaveIds(p.id, HashMap(edits))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Overflow sheet for EVERY profile (including disabled Delete on Main)
    menuProfile?.let { p ->
        val isMain = p.id == "p0"
        val isLive = ap?.active == p.id
        MirageBottomSheet(
            title = p.name,
            onDismiss = { menuProfile = null }
        ) {
            SheetActionRow(
                icon = Icons.Rounded.Edit,
                label = T("重命名", "Rename"),
                onClick = {
                    menuProfile = null
                    renameProfile = p
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Home,
                label = T("添加到桌面", "Pin to Home"),
                onClick = {
                    menuProfile = null
                    onPinShortcut(p.id, p.name)
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Delete,
                label = T("删除", "Delete"),
                hint = when {
                    isMain -> T("主账号无法删除", "Main cannot be deleted")
                    isLive -> T("会先切回主账号再删除", "Switches to Main first, then deletes")
                    else -> null
                },
                danger = true,
                disabled = isMain,
                onClick = {
                    menuProfile = null
                    deleteProfile = p
                }
            )
        }
    }

    // New Sandbox Profile Dialog
    if (showNewDialog) {
        val suggested = "${label.lowercase().replace(' ', '-')}-${profiles.size + 1}"
        var text by remember { mutableStateOf(suggested) }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            shape = MirageDialogShape,
            title = { Text(T("新配置名称", "New profile name")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(40) },
                    singleLine = true,
                    placeholder = { Text(suggested) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onAddProfile(text.ifBlank { suggested })
                    showNewDialog = false
                }) { Text(T("创建", "Create")) }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Rename Dialog
    renameProfile?.let { p ->
        var text by remember(p.id) { mutableStateOf(p.name) }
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
                    onRenameProfile(p.id, text)
                    renameProfile = null
                }) { Text(T("保存", "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { renameProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Delete Sandbox Profile Dialog (checkbox ON by default!)
    deleteProfile?.let { p ->
        var wipe by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            shape = MirageDialogShape,
            title = { Text(T("删除「${p.name}」？", "Delete «${p.name}»?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        T(
                            "如果该配置正在使用，会先切回主账号。",
                            "If this profile is live, Mirage switches back to Main first."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipe, onCheckedChange = { wipe = it })
                        Text(
                            T("同时删除其数据（登录、文件）", "Also delete its data (logins, files)"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProfile(p.id, p.name, wipe)
                    deleteProfile = null
                }) { Text(T("删除", "Delete"), color = sem.bad) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfile = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Remove App from Mirage Dialog
    if (showRemoveMirage) {
        var wipe by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showRemoveMirage = false },
            shape = MirageDialogShape,
            title = { Text(T("从 Mirage 移除 $label？", "Remove $label from Mirage?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T("应用的真实主账号数据保留。", "The app keeps its real Main data."))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipe, onCheckedChange = { wipe = it })
                        Text(
                            T("同时删除所有沙盒配置数据", "Also delete all sandbox profile data"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFromMirage(label, wipe)
                    showRemoveMirage = false
                }) { Text(T("移除", "Remove"), color = sem.bad) }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveMirage = false }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // 3-step switching progress sheet
    if (state.sandboxSwitch.visible) {
        val sw = state.sandboxSwitch
        MirageBottomSheet(
            title = if (sw.error != null) T("切换失败", "Switch failed")
            else T("正在切换到 ${sw.targetName}", "Switching to ${sw.targetName}"),
            onDismiss = { if (sw.error != null) onDismissSwitchError() }
        ) {
            if (sw.error != null) {
                Text(sw.error, color = sem.bad, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                MirageButton(
                    label = T("关闭", "Close"),
                    onClick = onDismissSwitchError,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val steps = listOf(
                    T("停止 ${sw.appLabel}", "Stopping ${sw.appLabel}"),
                    T("切换应用数据目录", "Swapping app data"),
                    T("更新设备身份", "Updating device identity")
                )
                steps.forEachIndexed { idx, txt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (sw.step > idx) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = sem.ok, modifier = Modifier.size(20.dp))
                        } else if (sw.step == idx) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(sem.surfaceHighest)
                            )
                        }
                        Text(txt, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
