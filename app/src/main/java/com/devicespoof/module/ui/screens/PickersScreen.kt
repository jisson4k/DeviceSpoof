package com.devicespoof.module.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.AppEntry
import com.devicespoof.module.CountryProfile
import com.devicespoof.module.L10n
import com.devicespoof.module.ModelPreset
import com.devicespoof.module.Presets
import com.devicespoof.module.T
import com.devicespoof.module.flagEmoji
import com.devicespoof.module.ui.components.AppIcon
import com.devicespoof.module.ui.components.BrandLogoTile
import com.devicespoof.module.ui.components.MirageButton
import com.devicespoof.module.ui.components.MirageButtonVariant
import com.devicespoof.module.ui.components.MirageTopAppBar
import com.devicespoof.module.ui.components.displayDeviceTitle
import com.devicespoof.module.ui.theme.MirageMonoStyle
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageThemeTokens

@Composable
private fun SearchPillField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = MiragePillShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, T("清空", "Clear"))
                }
            }
        },
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun ModelPickerScreen(
    groups: List<Presets.ModelGroup>,
    currentModel: String,
    currentDevice: String,
    onPick: (ModelPreset) -> Unit,
    onBack: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    val allLabel = T("全部", "All")
    var query by remember { mutableStateOf("") }
    var selectedChip by remember { mutableStateOf(allLabel) }

    val chips = remember(groups) { listOf(allLabel) + groups.map { T(it.name, it.en) } }
    val filtered = remember(groups, query, selectedChip) {
        val q = query.trim().lowercase()
        val out = ArrayList<Pair<Presets.ModelGroup, ModelPreset>>()
        for (g in groups) {
            val chipName = T(g.name, g.en)
            if (selectedChip != allLabel && chipName != selectedChip) continue
            for (m in g.models) {
                if (q.isEmpty()) {
                    out.add(g to m)
                } else {
                    val hay = listOf(m.name, m.model, m.device, m.product, m.brand, m.manufacturer, g.name, g.en, m.socModel, m.gpu)
                        .joinToString(" ").lowercase()
                    if (q.split(Regex("\\s+")).all { hay.contains(it) }) out.add(g to m)
                }
            }
        }
        out
    }

    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = T("选择机型", "Pick model"), onBack = onBack)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SearchPillField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = T("搜索品牌 / 机型 / 型号 / 芯片", "Search brand, model, code or chip")
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        chips.forEach { chip ->
                            FilterChip(
                                selected = selectedChip == chip,
                                onClick = { selectedChip = chip },
                                label = { Text(chip, maxLines = 1) }
                            )
                        }
                    }
                    Text(
                        text = T("${filtered.size} 个结果", "${filtered.size} shown"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { "${it.first.id}_${it.second.model}_${it.second.device}" }) { (g, m) ->
                        val selected = m.model == currentModel && m.device == currentDevice
                        val os = if (m.release.isEmpty()) "" else (if (m.isApple) " · iOS " else " · Android ") + m.release
                        val hw = listOf(m.socModel, m.ramGb.takeIf { it.isNotEmpty() }?.let { "${it} GB" }.orEmpty())
                            .filter { it.isNotEmpty() }.joinToString(" · ")
                        val sub = listOf(m.model.takeIf { it != m.name } ?: m.device, hw)
                            .filter { it.isNotEmpty() }.joinToString(" · ") + os

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("picker_row")
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onPick(m) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BrandLogoTile(brand = m.brand, groupName = g.en, size = 42.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayDeviceTitle(m.brand, m.name),
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CountryCarrierPickerScreen(
    slot: Int,
    currentIso: String,
    currentOp: String,
    onPick: (CountryProfile, Pair<String, String>) -> Unit,
    onBack: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    var query by remember { mutableStateOf("") }
    var expandedIso by remember { mutableStateOf<String?>(null) }

    val countries = remember(query) {
        val q = query.trim().lowercase()
        Presets.countries.sortedBy { it.name.lowercase() }.filter { c ->
            if (q.isEmpty()) true
            else {
                val ops = c.operators.joinToString(" ") { "${it.second} ${it.first}" }
                val hay = "${c.label} ${L10n.countryEn(c.iso)} ${c.iso} ${c.timezone} $ops".lowercase()
                q.split(Regex("\\s+")).all { hay.contains(it) }
            }
        }
    }
    val title = if (slot == 0) T("选择国家", "Choose country")
    else T("SIM $slot：国家 / 运营商", "SIM $slot: country & carrier")

    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = title, onBack = onBack)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SearchPillField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = T("搜索国家 / 运营商 / 代码", "Search country, carrier or code")
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(countries, key = { it.iso }) { c ->
                        val ops = c.operators
                        val expanded = expandedIso == c.iso
                        val isCur = c.iso.equals(currentIso, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("picker_row")
                                        .clickable {
                                            if (ops.size == 1) onPick(c, ops[0])
                                            else expandedIso = if (expanded) null else c.iso
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(flagEmoji(c.iso), fontSize = 24.sp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            c.name,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "+${c.callingCode} · " + if (ops.size == 1) ops[0].second
                                            else T("${ops.size} 个运营商", "${ops.size} carriers"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (ops.size > 1) {
                                        Icon(
                                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else if (isCur) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                AnimatedVisibility(visible = expanded && ops.size > 1) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                                        HorizontalDivider(color = sem.outlineSubtle.copy(alpha = 0.6f))
                                        ops.forEach { op ->
                                            val opSel = isCur && op.first == currentOp
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onPick(c, op) }
                                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(op.second, style = MaterialTheme.typography.bodyMedium)
                                                    Text(
                                                        op.first,
                                                        style = MirageMonoStyle.copy(fontSize = 11.sp),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (opSel) {
                                                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LocalePickerScreen(
    currentLocale: String,
    onPick: (String) -> Unit,
    onBack: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    var query by remember { mutableStateOf("") }
    val countries = remember(query) {
        val q = query.trim().lowercase()
        Presets.countries.sortedBy { it.name.lowercase() }.filter { c ->
            if (q.isEmpty()) true
            else "${c.locale} ${c.label} ${L10n.countryEn(c.iso)} ${c.iso} ${c.timezone}".lowercase().contains(q)
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = T("语言地区", "Language & region"), onBack = onBack)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SearchPillField(query, { query = it }, T("搜索", "Search"))
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(countries, key = { it.iso }) { c ->
                        val sel = c.locale == currentLocale
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("picker_row")
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onPick(c.locale) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(flagEmoji(c.iso), fontSize = 24.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                                    Text(
                                        "${c.locale} · ${c.timezone}",
                                        style = MirageMonoStyle.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (sel) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MultiAppsPickerScreen(
    title: String,
    isExcludeMode: Boolean,
    apps: List<AppEntry>,
    initialPicked: Set<String>,
    onLoad: () -> Unit,
    onDone: (Set<String>) -> Unit,
    onBack: () -> Unit
) {
    val sem = MirageThemeTokens.colors
    LaunchedEffect(Unit) { onLoad() }

    val allChip = T("全部", "All")
    val pickedChip = if (isExcludeMode) T("保持真实", "Left real") else T("已选", "Picked")
    val thirdChip = if (isExcludeMode) T("用户应用", "User") else T("单独配置", "Own profile")
    val fourthChip = if (isExcludeMode) T("系统应用", "System") else null
    val chips = listOfNotNull(allChip, pickedChip, thirdChip, fourthChip)

    var query by remember { mutableStateOf("") }
    var selectedChip by remember { mutableStateOf(if (isExcludeMode) pickedChip else allChip) }
    var picked by remember(initialPicked) { mutableStateOf(LinkedHashSet(initialPicked)) }

    val filtered = remember(apps, query, selectedChip, picked) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            val chipOk = when (selectedChip) {
                pickedChip -> app.pkg in picked
                thirdChip -> if (isExcludeMode) !app.isSystem else app.hasOwnProfile
                fourthChip -> app.isSystem
                else -> true
            }
            val queryOk = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.pkg.lowercase().contains(q)
            chipOk && queryOk
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(sem.canvas)) {
        MirageTopAppBar(title = title, onBack = onBack)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SearchPillField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = T("搜索应用名或包名", "Search app or package")
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        chips.forEach { chip ->
                            FilterChip(
                                selected = selectedChip == chip,
                                onClick = { selectedChip = chip },
                                label = { Text(chip, maxLines = 1) }
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.pkg }) { app ->
                        val checked = app.pkg in picked
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("picker_row")
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    val next = LinkedHashSet(picked)
                                    if (checked) next.remove(app.pkg) else next.add(app.pkg)
                                    picked = next
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppIcon(packageName = app.pkg, size = 40.dp, contentDescription = app.label)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        app.label,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (!isExcludeMode && app.hasOwnProfile) "${app.pkg} · ${T("单独配置", "own profile")}" else app.pkg,
                                        style = MirageMonoStyle.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        val next = LinkedHashSet(picked)
                                        if (c) next.add(app.pkg) else next.remove(app.pkg)
                                        picked = next
                                    }
                                )
                            }
                        }
                    }
                }

                // Sticky bottom bar: Clear, Select shown, Done · N
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MirageButton(
                            label = T("清空", "Clear"),
                            variant = MirageButtonVariant.Text,
                            small = true,
                            onClick = { picked = LinkedHashSet() }
                        )
                        MirageButton(
                            label = T("全选当前", "Select shown"),
                            variant = MirageButtonVariant.Tonal,
                            small = true,
                            onClick = {
                                val next = LinkedHashSet(picked)
                                filtered.forEach { next.add(it.pkg) }
                                picked = next
                            }
                        )
                        Spacer(Modifier.weight(1f))
                        MirageButton(
                            label = T("完成 · ${picked.size}", "Done · ${picked.size}"),
                            variant = MirageButtonVariant.Filled,
                            small = true,
                            onClick = { onDone(picked) },
                            modifier = Modifier.testTag("picker_done")
                        )
                    }
                }
            }
        }
    }
}
