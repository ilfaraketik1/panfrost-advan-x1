package com.driver.ax1.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dtb.editor.fdt.cpu.ClusterConfig
import com.dtb.editor.viewmodel.AppTab
import com.dtb.editor.viewmodel.DtbViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private data class DtbClusterPreset(val label: String, val sizes: List<Int>)

private val DTB_PRESETS = listOf(
    DtbClusterPreset("6+2 (Stok)", listOf(6, 2)),
    DtbClusterPreset("4+4", listOf(4, 4)),
    DtbClusterPreset("4+2+2", listOf(4, 2, 2)),
    DtbClusterPreset("1+2+5", listOf(1, 2, 5)),
    DtbClusterPreset("2+2+2+2", listOf(2, 2, 2, 2)),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Ax1DtbEditorScreen(
    onBusyChanged: (Boolean) -> Unit = {},
    viewModel: DtbViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileState by viewModel.openFileState.collectAsState()
    val pendingMulti by viewModel.pendingMultiDtb.collectAsState()
    val activeTab by viewModel.activeTab.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()

    val logs = remember { mutableStateListOf<String>() }
    val scrollState = rememberScrollState()
    val logListState = rememberLazyListState()

    // Local editable cluster configuration synced from open file
    val clusterSizes = remember { mutableStateListOf(6, 2) }
    var syncCpufreq by remember { mutableStateOf(true) }
    var dtsDraft by remember { mutableStateOf("") }
    var rootPartition by remember { mutableStateOf("vendor_boot") }
    var showRootFlashDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isProcessing) {
        onBusyChanged(isProcessing)
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collectLatest { msg ->
            logs.add(msg)
        }
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.scrollToItem(logs.size - 1)
        }
    }

    LaunchedEffect(fileState?.fileName, fileState?.dtsRevision) {
        val open = fileState ?: return@LaunchedEffect
        dtsDraft = open.fullDtsText()
        if (open.cpuTopology.clusters.isNotEmpty()) {
            clusterSizes.clear()
            open.cpuTopology.clusters.forEach { clusterSizes.add(it.cores.size) }
        }
        syncCpufreq = open.cpuTopology.syncCpufreqEnabled
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            logs.add("Membuka file DTB / vendor_boot…")
            viewModel.openUri(uri, context)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        if (uri != null) {
            if (activeTab == AppTab.DTS && fileState != null && dtsDraft != fileState!!.currentDtsText) {
                viewModel.commitLiveDtsText(dtsDraft)
            }
            viewModel.saveToUri(uri, context)
        }
    }

    val totalCores = fileState?.cpuTopology?.totalCores?.takeIf { it > 0 } ?: 8
    val currentClusterConfigs = remember(clusterSizes.toList(), totalCores) {
        var cursor = 0
        clusterSizes.mapIndexed { idx, count ->
            val cpus = (0 until count).mapNotNull {
                if (cursor < totalCores) cursor++ else null
            }
            ClusterConfig(clusterIndex = idx, cpuIndices = cpus)
        }.filter { it.cpuIndices.isNotEmpty() }
    }

    val previewResult = remember(fileState, currentClusterConfigs, syncCpufreq) {
        if (fileState != null && currentClusterConfigs.sumOf { it.cpuIndices.size } == totalCores) {
            viewModel.previewPlan(currentClusterConfigs, syncCpufreq)
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Edit topologi cluster CPU, slot CSRAM, cpufreq, dan sumber DTS pada vendor_boot.img v3/v4 atau file DTB MT6789.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Input card (unified AX1 DRIVER M3 style)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Input vendor_boot.img / .dtb",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = fileState?.fileName.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            placeholder = { Text("Pilih vendor_boot.img atau .dtb") },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !isProcessing) {
                                    openLauncher.launch(arrayOf("*/*"))
                                },
                        )
                        FilledTonalButton(
                            onClick = { openLauncher.launch(arrayOf("*/*")) },
                            enabled = !isProcessing,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text("Browse")
                        }
                    }
                }

                val open = fileState
                if (open != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val entry = open.dtbEntries.getOrNull(open.selectedEntryIndex)
                    val entryLabel = entry?.model ?: entry?.compatible ?: "Entri ${open.selectedEntryIndex}"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entryLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${open.cpuTopology.model} · $totalCores core · ${open.cpuTopology.clusters.size} cluster" +
                                    if (open.hasAvbFooter) " · AVB footer akan dilepas" else "",
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.closeFile()
                                logs.add("File DTB ditutup.")
                            },
                            enabled = !isProcessing,
                        ) {
                            Text("Tutup")
                        }
                    }
                }
            }
        }

        if (isProcessing) {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val open = fileState
        if (open != null) {
            val isMt6789 = open.cpuTopology.model.equals("MT6789", ignoreCase = true)

            if (open.hasAvbFooter) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Footer AVB akan dilepas saat disimpan. Pastikan verity/verification vbmeta sudah nonaktif di perangkat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (!isMt6789) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Model terdeteksi: ${open.cpuTopology.model}. Editor topologi cluster dirancang khusus untuk MT6789.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // Inline segmented mode switcher (no nested TopAppBar / NavigationBar!)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DtbSubTab(
                        label = "CPU Cluster",
                        selected = activeTab == AppTab.CPU,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (activeTab == AppTab.DTS && dtsDraft != open.currentDtsText) {
                                viewModel.commitLiveDtsText(dtsDraft)
                            }
                            viewModel.selectTab(AppTab.CPU)
                        },
                    )
                    DtbSubTab(
                        label = "DTS Source",
                        selected = activeTab == AppTab.DTS,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.selectTab(AppTab.DTS) },
                    )
                }
            }

            if (activeTab == AppTab.CPU) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Preset Topologi MT6789",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DTB_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = clusterSizes.toList() == preset.sizes,
                                    onClick = {
                                        clusterSizes.clear()
                                        clusterSizes.addAll(preset.sizes)
                                    },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val assignedSum = clusterSizes.sum()
                            Text(
                                text = "Konfigurasi Cluster ($assignedSum / $totalCores core)",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (assignedSum == totalCores) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        if (clusterSizes.size > 1) {
                                            val last = clusterSizes.removeAt(clusterSizes.lastIndex)
                                            clusterSizes[clusterSizes.lastIndex] = clusterSizes.last() + last
                                        }
                                    },
                                    enabled = clusterSizes.size > 1 && !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Kurangi cluster")
                                }
                                IconButton(
                                    onClick = {
                                        val maxIdx = clusterSizes.indices.maxByOrNull { clusterSizes[it] } ?: 0
                                        if (clusterSizes[maxIdx] > 1) {
                                            clusterSizes[maxIdx] = clusterSizes[maxIdx] - 1
                                            clusterSizes.add(1)
                                        }
                                    },
                                    enabled = clusterSizes.size < 8 && clusterSizes.any { it > 1 } && !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Tambah cluster")
                                }
                            }
                        }

                        clusterSizes.forEachIndexed { idx, count ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    val slotHex = previewResult?.assignedSlots?.get(idx)?.let {
                                        "0x${it.toString(16)}"
                                    } ?: "otomatis"
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Cluster $idx",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "CSRAM slot: $slotHex",
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                if (count > 1) clusterSizes[idx] = count - 1
                                            },
                                            enabled = count > 1 && !isProcessing,
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "Kurangi core")
                                        }
                                        Text(
                                            text = "$count",
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                        IconButton(
                                            onClick = {
                                                if (clusterSizes.sum() < totalCores) clusterSizes[idx] = count + 1
                                            },
                                            enabled = clusterSizes.sum() < totalCores && !isProcessing,
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Tambah core")
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isProcessing) { syncCpufreq = !syncCpufreq },
                        ) {
                            Checkbox(
                                checked = syncCpufreq,
                                enabled = !isProcessing,
                                onCheckedChange = { syncCpufreq = it },
                            )
                            Text(
                                text = "Sinkronkan domain cpufreq & slot CSRAM otomatis",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        if (previewResult != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = previewResult.summary.ifBlank {
                                            "Topologi: ${clusterSizes.joinToString("+")}"
                                        },
                                        fontFamily = Ax1MonoFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    previewResult.errors.forEach { err ->
                                        Text(
                                            text = "ERROR: $err",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    previewResult.warnings.forEach { warn ->
                                        Text(
                                            text = "PERINGATAN: $warn",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                viewModel.applyCustomPlan(currentClusterConfigs, syncCpufreq)
                            },
                            enabled = !isProcessing && isMt6789 && previewResult?.isValid == true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Terapkan Rencana Cluster ke DTS")
                        }
                    }
                }
            } else {
                // Native Material 3 DTS Source Editor
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Editor DTS (${dtsDraft.lines().size} baris)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        viewModel.undo()
                                        dtsDraft = fileState?.fullDtsText().orEmpty()
                                    },
                                    enabled = !isProcessing,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.redo()
                                        dtsDraft = fileState?.fullDtsText().orEmpty()
                                    },
                                    enabled = !isProcessing,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                                }
                            }
                        }

                        OutlinedTextField(
                            value = dtsDraft,
                            onValueChange = { dtsDraft = it },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = Ax1MonoFamily),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                        )

                        FilledTonalButton(
                            onClick = {
                                viewModel.commitLiveDtsText(dtsDraft)
                                logs.add("Perubahan DTS diterapkan ke buffer.")
                            },
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Simpan Buffer DTS")
                        }
                    }
                }
            }

            // Primary Save + optional root flash
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val rooted = viewModel.checkRootAccess()
                            if (rooted) {
                                val slotInfo = viewModel.detectSlotInfo()
                                rootPartition = slotInfo.defaultPartitionName
                                showRootFlashDialog = true
                            } else {
                                logs.add("INFO: Akses root tidak terdeteksi — simpan file lalu flash manual via fastboot.")
                            }
                        }
                    },
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp),
                ) {
                    Icon(Icons.Rounded.FlashOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Flash Root")
                }

                Button(
                    onClick = { saveLauncher.launch(viewModel.getSuggestedFileName()) },
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 50.dp),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simpan Image", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Unified AX1 DRIVER Log Panel
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
        ) {
            if (logs.isEmpty()) {
                Text(
                    text = "Log proses DTB Editor akan muncul di sini.",
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            } else {
                LazyColumn(
                    state = logListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(logs) { line ->
                        Text(
                            text = line,
                            fontFamily = Ax1MonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        Text(
            text = "Engine FDT/DTB dari Anomali1304/DTB_Editor · Kredit: @Anomali1304 (Iya, ada apa?)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (pendingMulti != null) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelMultiDtbSelection() },
            title = { Text("Pilih Entri DTB") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Ditemukan beberapa entri DTB di dalam file. Pilih salah satu:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    pendingMulti!!.dtbEntries.forEach { entry ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectDtbEntry(entry.index) },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = entry.displayLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "Buka",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.cancelMultiDtbSelection() }) {
                    Text("Batal")
                }
            },
        )
    }

    if (showRootFlashDialog) {
        AlertDialog(
            onDismissRequest = { showRootFlashDialog = false },
            title = { Text("Flash vendor_boot via Root") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pastikan backup partisi stok sudah tersimpan dan vbmeta verity nonaktif.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = rootPartition,
                        onValueChange = { rootPartition = it },
                        label = { Text("Target partisi") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRootFlashDialog = false
                        viewModel.flashToPartitionWithLogs(
                            targetPartition = rootPartition.trim(),
                            context = context,
                            onLogLine = { line -> logs.add(line) },
                            onFinished = { ok, msg ->
                                logs.add(if (ok) "OK: $msg" else "FAILED: $msg")
                            },
                        )
                    },
                ) {
                    Text("Flash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRootFlashDialog = false }) {
                    Text("Batal")
                }
            },
        )
    }
}

@Composable
private fun DtbSubTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
