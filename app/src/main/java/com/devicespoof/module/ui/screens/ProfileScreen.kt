package com.devicespoof.module.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.FieldDef
import com.devicespoof.module.FieldState
import com.devicespoof.module.MirageController
import com.devicespoof.module.MirageUiState
import com.devicespoof.module.Profiles
import com.devicespoof.module.SpoofSchema
import com.devicespoof.module.T
import com.devicespoof.module.flagEmoji
import com.devicespoof.module.ui.components.AppIcon
import com.devicespoof.module.ui.components.BrandLogoTile
import com.devicespoof.module.ui.components.MirageBottomSheet
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageCard
import com.devicespoof.module.ui.components.MirageSwitch
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.components.SheetActionRow
import com.devicespoof.module.ui.components.displayDeviceTitle
import com.devicespoof.module.ui.components.pluralFieldsFaked
import com.devicespoof.module.ui.theme.MirageAppIconShape
import com.devicespoof.module.ui.theme.MirageDialogShape
import com.devicespoof.module.ui.theme.MirageMonoStyle
import com.devicespoof.module.ui.theme.MirageThemeTokens

@Composable
fun ProfileScreen(
    profileName: String,
    state: MirageUiState,
    controller: MirageController,
    onBack: () -> Unit,
    onToggleLive: (Boolean) -> Unit,
    onMakeLive: () -> Unit,
    onRenameProfile: (String, String) -> Unit,
    onDuplicateProfile: (String, String) -> Unit,
    onExport: () -> Unit,
    onDeleteProfile: (String, Boolean, String?) -> Unit,
    onOpenModelPicker: () -> Unit,
    onRandomAll: () -> Unit,
    onOpenCountryPicker: (Int) -> Unit,
    onAllOff: () -> Unit,
    onOpenTargetsPicker: () -> Unit,
    onOpenSandbox: (String, String) -> Unit,
    onRemoveFromProfile: (String, String) -> Unit,
    onRemoveFromMirage: (String, String, Boolean) -> Unit,
    onToggleGroup: (String) -> Unit,
    onUpdateField: (String, Boolean, String) -> Unit,
    onGenerateField: (String) -> Unit,
    onGenerateCells: (Int) -> Unit,
    onCopyField: (String, String) -> Unit,
    onOpenLocalePicker: () -> Unit,
    onOpenMapPicker: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    val context = LocalContext.current
    val isLive = state.viewingPhoneName == null && state.masterOn && profileName == state.activePhoneName
    var showOverflow by remember { mutableStateOf(false) }
    var showImei by remember { mutableStateOf(false) }
    var contextApp by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmRemoveMirage by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editLongField by remember { mutableStateOf<FieldDef?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var showDuplicate by remember { mutableStateOf(false) }

    val brand = state.fields["brand"]?.value.orEmpty()
    val model = state.fields["model"]?.value.orEmpty()
    val fp = state.fields["fingerprint"]?.value.orEmpty()
    val carrier = state.fields["sim_operator_name"]?.value.orEmpty()
    val iso = state.fields["sim_country"]?.value.orEmpty()
    val imei = state.fields["imei"]?.value.orEmpty()
    val fakedCount = state.fields.values.count { it.on && it.value.trim().isNotEmpty() }
    val osVersion = remember(brand, fp) {
        val isApple = brand.equals("Apple", ignoreCase = true)
        val rel = Regex(":([0-9.]+)/").find(fp)?.groupValues?.getOrNull(1).orEmpty()
        if (rel.isNotEmpty()) (if (isApple) "iOS $rel" else "Android $rel") else ""
    }

    val appPackages = remember(state.currentTargets) {
        state.currentTargets.filter { it != context.packageName }.sorted()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(sem.canvas)
    ) {
        MirageTopAppBar(
            title = profileName,
            onBack = onBack,
            actions = {
                MirageSwitch(
                    checked = isLive,
                    onCheckedChange = onToggleLive,
                    description = "Live: $profileName",
                    compact = true
                )
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = T("更多", "More"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(
                            text = { Text(T("重命名", "Rename")) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = { showOverflow = false; showRename = true }
                        )
                        DropdownMenuItem(
                            text = { Text(T("复制", "Duplicate")) },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = { showOverflow = false; showDuplicate = true }
                        )
                        DropdownMenuItem(
                            text = { Text(T("导出备份", "Export backup")) },
                            leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            onClick = { showOverflow = false; onExport() }
                        )
                        if (state.profiles.size > 1) {
                            DropdownMenuItem(
                                text = { Text(T("删除", "Delete"), color = sem.bad) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = sem.bad) },
                                onClick = {
                                    showOverflow = false
                                    val fallback = state.profiles.firstOrNull { it.name != profileName }?.name
                                    onDeleteProfile(profileName, false, fallback)
                                    onBack()
                                }
                            )
                        }
                    }
                }
            }
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Non-live warning banner
                if (!isLive) {
                    item(key = "non_live_banner") {
                        MirageCard(containerColor = sem.warnContainer, padding = 16.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = T(
                                        "此配置未启用。这里的修改只保存到它自己。",
                                        "This profile isn't live. Changes here save to it only."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sem.onWarnContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                MirageButton(
                                    label = T("启用", "Make live"),
                                    onClick = onMakeLive,
                                    variant = MirageButtonVariant.Filled,
                                    small = true
                                )
                            }
                        }
                    }
                }

                // Identity Header Card (R1: integrated Apps strip inside this card)
                item(key = "identity_header") {
                    MirageCard(padding = 20.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            BrandLogoTile(brand = brand, size = 52.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayDeviceTitle(brand, model).ifEmpty {
                                        T("未设置机型", "No model set")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    osVersion.ifEmpty { null },
                                    if (carrier.isNotEmpty()) {
                                        (if (iso.length == 2) flagEmoji(iso) + " " else "") + carrier
                                    } else null,
                                    pluralFieldsFaked(fakedCount)
                                ).joinToString(" · ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                                if (imei.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    val masked = if (showImei) imei else "•••••••••••" + imei.takeLast(4)
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showImei = !showImei }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "IMEI $masked",
                                            style = MirageMonoStyle.copy(fontSize = 12.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Icon(
                                            imageVector = if (showImei) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = T("显示/隐藏 IMEI", "Show or hide IMEI"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // 4 Quick Action Buttons
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MirageButton(
                                label = T("机型", "Model"),
                                icon = Icons.Rounded.Smartphone,
                                onClick = onOpenModelPicker,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("随机", "Random"),
                                icon = Icons.Rounded.Casino,
                                onClick = onRandomAll,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("国家", "Country"),
                                icon = Icons.Rounded.Public,
                                onClick = { onOpenCountryPicker(0) },
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("全关", "All off"),
                                icon = Icons.Rounded.PowerSettingsNew,
                                onClick = onAllOff,
                                variant = MirageButtonVariant.Tonal,
                                small = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // R1 Divider + Integrated Apps Header & Strip
                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider(color = sem.outlineSubtle.copy(alpha = 0.7f))
                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = T(
                                    "此配置中的应用 · ${appPackages.size}",
                                    "Apps in this profile · ${appPackages.size}"
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MirageButton(
                                label = T("选择", "Choose"),
                                onClick = onOpenTargetsPicker,
                                variant = MirageButtonVariant.Text,
                                small = true
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        if (appPackages.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DashedAddAppTile(onClick = onOpenTargetsPicker)
                                Text(
                                    text = T(
                                        "还没有应用 — 添加的应用将在此配置下拥有独立数据和身份",
                                        "No apps yet - apps you add get their own data and IDs in this profile"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(end = 4.dp)
                            ) {
                                items(appPackages, key = { it }) { pkg ->
                                    val label = state.appLabels[pkg] ?: controller.appLabel(pkg)
                                    val ap = remember(pkg, state.sandboxRefreshTick) {
                                        Profiles.get(context, pkg)
                                    }
                                    val activeProfName = ap?.list?.firstOrNull { it.id == ap.active }?.name
                                    val showSub = activeProfName != null &&
                                        activeProfName != "Main" && activeProfName != "主账号"
                                    val appLive = isLive && ap != null

                                    ProfileAppStripTile(
                                        pkg = pkg,
                                        label = label,
                                        subProfileName = if (showSub) activeProfName else null,
                                        showLiveDot = appLive,
                                        onClick = { onOpenSandbox(pkg, label) },
                                        onLongClick = { contextApp = pkg to label }
                                    )
                                }
                                item(key = "add_tile") {
                                    DashedAddAppTile(onClick = onOpenTargetsPicker)
                                }
                            }
                        }
                    }
                }

                // 9 Collapsible Field Group Cards
                items(SpoofSchema.groups, key = { it }) { group ->
                    val open = group in state.openGroups
                    val summary = controller.groupSummary(group, state.fields)
                    val groupFields = SpoofSchema.fields.filter { it.group == group }
                    CollapsibleFieldGroupCard(
                        group = group,
                        title = SpoofSchema.groupTitle(group),
                        summary = summary,
                        open = open,
                        fields = groupFields,
                        fieldStates = state.fields,
                        gpsError = state.gpsError && group == SpoofSchema.G_SYS,
                        hasGenerator = { controller.hasGenerator(it) },
                        lockedKeys = state.lockedKeys,
                        onToggle = { onToggleGroup(group) },
                        onAction = when (group) {
                            SpoofSchema.G_SIM -> T("选择国家 / 运营商", "Choose country / carrier") to { onOpenCountryPicker(1) }
                            SpoofSchema.G_SIM2 -> T("选择国家 / 运营商", "Choose country / carrier") to { onOpenCountryPicker(2) }
                            SpoofSchema.G_CELL -> T("按 SIM 1 运营商生成", "Generate for SIM 1 carrier") to { onGenerateCells(1) }
                            SpoofSchema.G_CELL2 -> T("按 SIM 2 运营商生成", "Generate for SIM 2 carrier") to { onGenerateCells(2) }
                            else -> null
                        },
                        onUpdateField = onUpdateField,
                        onGenerateField = onGenerateField,
                        onCopyField = onCopyField,
                        onOpenLocalePicker = onOpenLocalePicker,
                        onOpenMapPicker = onOpenMapPicker,
                        onEditLongValue = { editLongField = it }
                    )
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(28.dp)) }
            }
        }
    }

    // Long-press app tile bottom sheet (R1)
    contextApp?.let { (pkg, label) ->
        MirageBottomSheet(
            title = label,
            onDismiss = { contextApp = null }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIcon(packageName = pkg, size = 40.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        pkg,
                        style = MirageMonoStyle.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            SheetActionRow(
                icon = Icons.Rounded.Layers,
                label = T("打开沙盒", "Open sandbox"),
                onClick = {
                    contextApp = null
                    onOpenSandbox(pkg, label)
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Cancel,
                label = T("从此配置移除", "Remove from this profile"),
                hint = T("仅取消关联，保留沙盒数据", "Unlinks from this profile; keeps sandbox data"),
                onClick = {
                    contextApp = null
                    onRemoveFromProfile(pkg, label)
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.Delete,
                label = T("从 Mirage 移除", "Remove from Mirage"),
                danger = true,
                onClick = {
                    contextApp = null
                    confirmRemoveMirage = pkg to label
                }
            )
        }
    }

    // Confirm Remove from Mirage dialog
    confirmRemoveMirage?.let { (pkg, label) ->
        var wipe by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { confirmRemoveMirage = null },
            shape = MirageDialogShape,
            title = { Text(T("从 Mirage 移除 $label？", "Remove $label from Mirage?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T("应用的真实主账号数据保留。", "The app keeps its real Main data."))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipe, onCheckedChange = { wipe = it })
                        Text(T("同时删除配置数据", "Also delete profile data"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFromMirage(pkg, label, wipe)
                    confirmRemoveMirage = null
                }) { Text(T("移除", "Remove"), color = sem.bad) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveMirage = null }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    // Long value editor sheet (> 36 chars)
    editLongField?.let { def ->
        val cur = state.fields[def.key] ?: FieldState()
        var text by remember(def.key) { mutableStateOf(cur.value) }
        MirageBottomSheet(
            title = def.label,
            onDismiss = { editLongField = null }
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 3,
                maxLines = 6,
                textStyle = MirageMonoStyle.copy(fontSize = 13.sp),
                placeholder = { Text(def.hint) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                MirageButton(
                    label = T("取消", "Cancel"),
                    variant = MirageButtonVariant.Text,
                    onClick = { editLongField = null }
                )
                Spacer(Modifier.width(8.dp))
                MirageButton(
                    label = T("应用", "Apply"),
                    variant = MirageButtonVariant.Filled,
                    onClick = {
                        onUpdateField(def.key, text.isNotBlank() || cur.on, text)
                        editLongField = null
                    }
                )
            }
        }
    }

    if (showRename) {
        var text by remember(profileName) { mutableStateOf(profileName) }
        AlertDialog(
            onDismissRequest = { showRename = false },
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
                    onRenameProfile(profileName, text)
                    showRename = false
                    onBack()
                }) { Text(T("保存", "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text(T("取消", "Cancel")) }
            }
        )
    }

    if (showDuplicate) {
        var text by remember(profileName) { mutableStateOf("$profileName-copy") }
        AlertDialog(
            onDismissRequest = { showDuplicate = false },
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
                    onDuplicateProfile(profileName, text)
                    showDuplicate = false
                }) { Text(T("复制", "Duplicate")) }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicate = false }) { Text(T("取消", "Cancel")) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileAppStripTile(
    pkg: String,
    label: String,
    subProfileName: String?,
    showLiveDot: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    Column(
        modifier = Modifier
            .width(62.dp)
            .testTag("app_tile")
            .semantics { contentDescription = "App: $label" }
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(52.dp)) {
            AppIcon(packageName = pkg, size = 52.dp, contentDescription = label)
            if (showLiveDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(sem.ok)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (!subProfileName.isNullOrEmpty()) {
            Text(
                text = subProfileName,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DashedAddAppTile(onClick: () -> Unit) {
    val outlineColor = MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(MirageAppIconShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = outlineColor,
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                )
            )
        }
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = T("添加应用", "Add app"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun CollapsibleFieldGroupCard(
    group: String,
    title: String,
    summary: String,
    open: Boolean,
    fields: List<FieldDef>,
    fieldStates: Map<String, FieldState>,
    gpsError: Boolean,
    hasGenerator: (String) -> Boolean,
    lockedKeys: Set<String> = emptySet(),
    onToggle: () -> Unit,
    onAction: Pair<String, () -> Unit>?,
    onUpdateField: (String, Boolean, String) -> Unit,
    onGenerateField: (String) -> Unit,
    onCopyField: (String, String) -> Unit,
    onOpenLocalePicker: () -> Unit,
    onOpenMapPicker: () -> Unit,
    onEditLongValue: (FieldDef) -> Unit
) {
    val sem = MirageThemeTokens.colors
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron_rot")

    MirageCard(padding = 0.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!open) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotation)
            )
        }

        AnimatedVisibility(visible = open) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (gpsError) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(sem.badContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = T(
                                "GPS 坐标无效：纬度 -90~90，经度 -180~180",
                                "Invalid GPS: latitude -90 to 90, longitude -180 to 180"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onBadContainer
                        )
                    }
                }
                if (onAction != null) {
                    MirageButton(
                        label = onAction.first,
                        onClick = onAction.second,
                        variant = MirageButtonVariant.Tonal,
                        small = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                fields.forEach { def ->
                    val st = fieldStates[def.key] ?: FieldState()
                    val isLong = st.value.length > 36
                    // 27e: Language / Time locked in Settings: read-only here, same value on every profile
                    val locked = def.key in lockedKeys
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MirageSwitch(
                            checked = st.on,
                            onCheckedChange = { onUpdateField(def.key, it, st.value) },
                            description = def.label,
                            enabled = !locked,
                            compact = true
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (locked) def.label + T(" · 已在设置中锁定", " · locked in Settings") else def.label,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            OutlinedTextField(
                                value = st.value,
                                onValueChange = { onUpdateField(def.key, st.on || it.isNotEmpty(), it) },
                                enabled = !locked,
                                singleLine = true,
                                placeholder = { Text(def.hint, fontSize = 12.sp) },
                                textStyle = MirageMonoStyle.copy(
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (isLong) {
                            IconButton(onClick = { onEditLongValue(def) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = T("编辑", "Edit"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (hasGenerator(def.key) && !locked) {
                            IconButton(onClick = { onGenerateField(def.key) }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Casino,
                                    contentDescription = T("随机生成", "Generate"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (def.key == "locale" && !locked) {
                            IconButton(onClick = onOpenLocalePicker, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = T("选择语言地区", "Pick locale"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (def.key == "gps_lat") {
                            IconButton(onClick = onOpenMapPicker, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = T("地图选点", "Map picker"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onCopyField(def.key, st.value) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = T("复制", "Copy"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
