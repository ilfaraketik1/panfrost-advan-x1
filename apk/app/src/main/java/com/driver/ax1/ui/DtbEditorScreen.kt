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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import com.dtb.editor.fdt.cpu.ClusterConfig
import com.dtb.editor.fdt.cpu.CpuCoreDetail
import com.dtb.editor.fdt.diff.DiffType
import com.dtb.editor.fdt.diff.DtsDiffEngine
import com.dtb.editor.fdt.diff.TreeComparator
import com.dtb.editor.fdt.parser.DtsFormatter
import com.dtb.editor.fdt.parser.DtsParser
import com.dtb.editor.fdt.parser.DtsSyntaxAligner
import com.dtb.editor.viewmodel.AppTab
import com.dtb.editor.viewmodel.DtbViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

private data class DtbClusterPreset(val label: String, val sizes: List<Int>)

private fun getDtbPresetsForCores(totalCores: Int): List<DtbClusterPreset> = when (totalCores) {
    8 -> listOf(
        DtbClusterPreset("6+2 (Stock)", listOf(6, 2)),
        DtbClusterPreset("4+4 (Balanced)", listOf(4, 4)),
        DtbClusterPreset("4+2+2 (Tri-Cluster)", listOf(4, 2, 2)),
        DtbClusterPreset("3+3+2 (Tri Balanced)", listOf(3, 3, 2)),
        DtbClusterPreset("2+4+2 (Tri Efficiency)", listOf(2, 4, 2)),
        DtbClusterPreset("2+2+2+2 (Quad Shared)", listOf(2, 2, 2, 2)),
        DtbClusterPreset("4+2+1+1 (Quad Shared)", listOf(4, 2, 1, 1)),
        DtbClusterPreset("8 (Mono-Cluster Big)", listOf(8)),
        DtbClusterPreset("2+3+3 (Tri-Cluster)", listOf(2, 3, 3)),
        DtbClusterPreset("1+3+4 (Tri-Cluster)", listOf(1, 3, 4)),
        DtbClusterPreset("1+5+2 (Tri-Cluster)", listOf(1, 5, 2)),
        DtbClusterPreset("1+2+5 (Tri-Cluster)", listOf(1, 2, 5)),
        DtbClusterPreset("2+2+4 (Tri-Cluster)", listOf(2, 2, 4)),
        DtbClusterPreset("4+3+1 (Tri-Cluster)", listOf(4, 3, 1)),
    )
    6 -> listOf(
        DtbClusterPreset("4+2", listOf(4, 2)),
        DtbClusterPreset("2+2+2", listOf(2, 2, 2)),
        DtbClusterPreset("3+3", listOf(3, 3)),
    )
    4 -> listOf(
        DtbClusterPreset("2+2", listOf(2, 2)),
        DtbClusterPreset("4", listOf(4)),
        DtbClusterPreset("1+1+1+1", listOf(1, 1, 1, 1)),
    )
    else -> listOf(DtbClusterPreset("$totalCores (Single)", listOf(totalCores)))
}

private fun csramFreqRange(slotAddr: Long): String? {
    val hex = slotAddr.toString(16).lowercase(Locale.US)
    return when {
        hex.endsWith("bc10") -> "500–2000 MHz"
        hex.endsWith("be50") -> "450–1540 MHz"
        hex.endsWith("bd30") -> "725–2200 MHz"
        else -> null
    }
}

private fun csramSlotDropdownLabel(slotAddr: Long): String {
    val hex = "0x${slotAddr.toString(16).lowercase(Locale.US)}"
    val freq = csramFreqRange(slotAddr)
    return if (freq != null) "$freq ($hex)" else hex
}

private fun csramSlotButtonLabel(chosenSlot: Long?, resolvedSlot: Long?): String {
    val target = chosenSlot ?: resolvedSlot ?: return "Auto"
    val freq = csramFreqRange(target) ?: "0x${target.toString(16).lowercase(Locale.US)}"
    return if (chosenSlot != null) freq else "Auto · $freq"
}

private fun autoTuneCoreCapacities(
    cores: List<CpuCoreDetail>,
    clusters: List<ClusterConfig>,
): Map<Int, Long> {
    if (cores.isEmpty() || clusters.isEmpty()) return emptyMap()
    val maxOriginalCap = cores.mapNotNull { it.capacity }.maxOrNull() ?: 1024L
    val out = mutableMapOf<Int, Long>()
    val clusterCount = clusters.size
    clusters.forEachIndexed { cIdx, cluster ->
        val hasBigCore = cluster.cpuIndices.any { idx ->
            val arch = cores.firstOrNull { it.index == idx }?.microarch.orEmpty().lowercase(Locale.US)
            arch.contains("a76") || arch.contains("a77") || arch.contains("a78") || arch.contains("x")
        }
        val cap = when {
            hasBigCore -> maxOriginalCap
            clusterCount == 1 -> maxOriginalCap
            cIdx == clusterCount - 1 -> maxOriginalCap
            cIdx == 0 -> (maxOriginalCap * 0.42).toLong().coerceAtLeast(256L)
            else -> (maxOriginalCap * 0.68).toLong().coerceAtLeast(384L)
        }
        cluster.cpuIndices.forEach { cpuIdx ->
            out[cpuIdx] = cores.firstOrNull { it.index == cpuIdx }?.capacity?.takeIf { hasBigCore && it == maxOriginalCap } ?: cap
        }
    }
    return out
}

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

    // Full cluster assignment: map cpuIndex -> clusterIndex
    val coreAssignments = remember { mutableStateMapOf<Int, Int>() }
    var clusterCount by remember { mutableStateOf(2) }
    val selectedSlots = remember { mutableStateMapOf<Int, Long?>() }
    val customCapacities = remember { mutableStateMapOf<Int, String>() }
    var syncCpufreq by remember { mutableStateOf(true) }
    var showControllerInfo by remember { mutableStateOf(false) }
    var showCoreEditor by remember { mutableStateOf(true) }
    var showCapacityEditor by remember { mutableStateOf(false) }
    var showDiffPreview by remember { mutableStateOf(false) }
    var slotMenuCluster by remember { mutableStateOf<Int?>(null) }

    // DTS Editor & Diff state
    var dtsDraft by remember { mutableStateOf("") }
    var dtsSearchQuery by remember { mutableStateOf("") }
    var dtsReplaceText by remember { mutableStateOf("") }
    var showDiffTab by remember { mutableStateOf(false) }
    var dtsValidationMsg by remember { mutableStateOf<String?>(null) }

    // Root Flasher state
    var showRootFlashDialog by remember { mutableStateOf(false) }
    var rootPartition by remember { mutableStateOf("vendor_boot") }
    var rootActiveSuffix by remember { mutableStateOf("") }
    val flashLogs = remember { mutableStateListOf<String>() }
    var flashBusy by remember { mutableStateOf(false) }
    var showRebootPrompt by remember { mutableStateOf(false) }

    LaunchedEffect(isProcessing, flashBusy) {
        onBusyChanged(isProcessing || flashBusy)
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
        coreAssignments.clear()
        selectedSlots.clear()
        customCapacities.clear()
        if (open.cpuTopology.clusters.isNotEmpty()) {
            clusterCount = open.cpuTopology.clusters.size
            open.cpuTopology.clusters.forEachIndexed { cIdx, cluster ->
                cluster.cores.forEach { core ->
                    coreAssignments[core.coreIndex] = cIdx
                }
                selectedSlots[cIdx] = open.cpuTopology.assignedSlots[cIdx]
            }
        }
        open.cpuTopology.cores.forEach { core ->
            if (!coreAssignments.containsKey(core.index)) {
                coreAssignments[core.index] = 0
            }
            core.capacity?.let { customCapacities[core.index] = it.toString() }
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

    val cores = fileState?.cpuTopology?.cores.orEmpty()
    val totalCores = fileState?.cpuTopology?.totalCores?.takeIf { it > 0 } ?: 8

    val currentClusterConfigs = remember(coreAssignments.toMap(), clusterCount, selectedSlots.toMap(), totalCores) {
        (0 until clusterCount).map { cIdx ->
            val cpus = (0 until totalCores).filter { cpuIdx -> (coreAssignments[cpuIdx] ?: 0) == cIdx }
            ClusterConfig(
                clusterIndex = cIdx,
                cpuIndices = cpus,
                selectedDomainSlot = selectedSlots[cIdx],
            )
        }.filter { it.cpuIndices.isNotEmpty() }
    }

    val parsedCustomCapacities = remember(customCapacities.toMap()) {
        customCapacities.mapNotNull { (idx, txt) ->
            txt.toLongOrNull()?.takeIf { it > 0L }?.let { idx to it }
        }.toMap()
    }

    val previewResult = remember(fileState, currentClusterConfigs, syncCpufreq) {
        if (fileState != null && currentClusterConfigs.sumOf { it.cpuIndices.size } == totalCores) {
            viewModel.previewPlan(currentClusterConfigs, syncCpufreq)
        } else {
            null
        }
    }

    fun applyPreset(sizes: List<Int>) {
        coreAssignments.clear()
        selectedSlots.clear()
        var cursor = 0
        sizes.forEachIndexed { cIdx, count ->
            repeat(count) {
                if (cursor < totalCores) {
                    coreAssignments[cursor] = cIdx
                    cursor++
                }
            }
        }
        clusterCount = sizes.size

        // Pre-seed CSRAM slots for mono-cluster Big and 4-cluster shared-policy presets on 8-core MT6789
        val avail = fileState?.cpuTopology?.controllerInfo?.availableSlots.orEmpty()
        val key = sizes.joinToString("+")
        if (totalCores == 8 && avail.isNotEmpty()) {
            when (key) {
                "8" -> {
                    val matched = avail.firstOrNull { (it and 0xFFFFL) == 0xbd30L }
                    if (matched != null) selectedSlots[0] = matched
                }
                "2+2+2+2", "4+2+1+1" -> {
                    val defaults = listOf(0x11bc10L, 0x11be50L, 0x11bd30L, 0x11bd30L)
                    defaults.forEachIndexed { cIdx, addr ->
                        val matched = avail.firstOrNull { (it and 0xFFFFL) == (addr and 0xFFFFL) }
                        if (matched != null) selectedSlots[cIdx] = matched
                    }
                }
            }
        }
    }

    val dtsLines = remember(dtsDraft) { dtsDraft.lines() }
    val searchMatches = remember(dtsLines, dtsSearchQuery) {
        val q = dtsSearchQuery.trim()
        if (q.isEmpty()) emptyList()
        else dtsLines.mapIndexedNotNull { idx, line ->
            if (line.contains(q, ignoreCase = true)) (idx + 1) to line.trim() else null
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
            text = "Edit topologi cluster per-core, slot CSRAM domain cpufreq, kapasitas EAS, dan sumber DTS pada vendor_boot.img v3/v4 atau DTB MT6789.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Input card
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
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = entryLabel + if (open.isModified) " · belum disimpan" else "",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (open.isModified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${open.fileType.name} · ${open.cpuTopology.model} · $totalCores core · ${open.cpuTopology.clusters.size} cluster · ${open.originalBytes.size / 1024} KB",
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

        if (isProcessing || flashBusy) {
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

            // Inline M3 segmented switcher (CPU Cluster / DTS Source / Diff)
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
                        selected = !showDiffTab && activeTab == AppTab.CPU,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!showDiffTab && activeTab == AppTab.DTS && dtsDraft != open.currentDtsText) {
                                viewModel.commitLiveDtsText(dtsDraft)
                            }
                            showDiffTab = false
                            viewModel.selectTab(AppTab.CPU)
                        },
                    )
                    DtbSubTab(
                        label = "DTS Source",
                        selected = !showDiffTab && activeTab == AppTab.DTS,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showDiffTab = false
                            viewModel.selectTab(AppTab.DTS)
                        },
                    )
                    DtbSubTab(
                        label = "Diff",
                        selected = showDiffTab,
                        modifier = Modifier.weight(0.8f),
                        onClick = {
                            if (activeTab == AppTab.DTS && dtsDraft != open.currentDtsText) {
                                viewModel.commitLiveDtsText(dtsDraft)
                            }
                            showDiffTab = true
                        },
                    )
                }
            }

            if (showDiffTab) {
                val diffEngine = remember { DtsDiffEngine() }
                val lineDiffs = remember(open.originalDtsText, dtsDraft) {
                    diffEngine.compareDtsLines(open.originalDtsText, dtsDraft)
                        .filter { it.type != DiffType.UNCHANGED }
                }
                val astComparison = remember(open.originalDtsText, dtsDraft) {
                    runCatching {
                        val origAst = DtsParser().parse(open.originalDtsText).rootNode
                        val curAst = DtsParser().parse(dtsDraft).rootNode
                        Pair(
                            TreeComparator().compareTrees(origAst, curAst),
                            diffEngine.compareNodes(origAst, curAst),
                        )
                    }.getOrNull()
                }
                val treeReport = astComparison?.first
                val nodeSummary = astComparison?.second

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Perbandingan DTS (Asli vs Saat Ini)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (nodeSummary != null) {
                            Text(
                                text = "Node: +${nodeSummary.addedCount} ditambah · -${nodeSummary.removedCount} dihapus · ~${nodeSummary.modifiedCount} diubah",
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (treeReport != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = treeReport.summaryReport(),
                                    fontFamily = Ax1MonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        if (lineDiffs.isEmpty()) {
                            Text(
                                text = "Tidak ada perbedaan baris antara DTS asli dan saat ini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 320.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    lineDiffs.take(150).forEach { item ->
                                        val color = when (item.type) {
                                            DiffType.ADDED -> MaterialTheme.colorScheme.primary
                                            DiffType.REMOVED -> MaterialTheme.colorScheme.error
                                            DiffType.MODIFIED -> MaterialTheme.colorScheme.tertiary
                                            DiffType.UNCHANGED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Text(
                                            text = "L${item.lineNumber}: ${item.text}",
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = color,
                                        )
                                    }
                                    if (lineDiffs.size > 150) {
                                        Text(
                                            text = "… dan ${lineDiffs.size - 150} baris perbedaan lainnya.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeTab == AppTab.CPU) {
                // Presets + Cluster Configuration + Manual CSRAM Slot Selection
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Preset Topologi ($totalCores Core)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            TextButton(
                                onClick = {
                                    val tuned = autoTuneCoreCapacities(cores, currentClusterConfigs)
                                    tuned.forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
                                    logs.add("Auto-calculate kapasitas EAS diterapkan (${tuned.size} core).")
                                },
                                enabled = !isProcessing && cores.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto-Calculate", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        val currentSizes = (0 until clusterCount).map { cIdx ->
                            (0 until totalCores).count { (coreAssignments[it] ?: 0) == cIdx }
                        }.filter { it > 0 }
                        val presets = remember(totalCores) { getDtbPresetsForCores(totalCores) }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            presets.forEach { preset ->
                                FilterChip(
                                    selected = currentSizes == preset.sizes,
                                    onClick = { applyPreset(preset.sizes) },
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
                            Text(
                                text = "Cluster ($clusterCount aktif · ${currentSizes.joinToString("+")})",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        if (clusterCount > 1) {
                                            val lastCluster = clusterCount - 1
                                            for (cpuIdx in 0 until totalCores) {
                                                if ((coreAssignments[cpuIdx] ?: 0) == lastCluster) {
                                                    coreAssignments[cpuIdx] = lastCluster - 1
                                                }
                                            }
                                            selectedSlots.remove(lastCluster)
                                            clusterCount--
                                        }
                                    },
                                    enabled = clusterCount > 1 && !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Kurangi cluster")
                                }
                                IconButton(
                                    onClick = {
                                        if (clusterCount < totalCores) {
                                            clusterCount++
                                        }
                                    },
                                    enabled = clusterCount < totalCores && !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Tambah cluster")
                                }
                            }
                        }

                        val controller = open.cpuTopology.controllerInfo
                        val availableSlots = controller?.availableSlots.orEmpty()

                        // Per-cluster CSRAM slot cards with MHz frequency labels
                        (0 until clusterCount).forEach { cIdx ->
                            val memberCpus = (0 until totalCores).filter { (coreAssignments[it] ?: 0) == cIdx }
                            val memberArchs = memberCpus
                                .mapNotNull { idx -> cores.firstOrNull { it.index == idx }?.microarch?.substringAfter(",")?.trim()?.takeIf { it.isNotEmpty() } }
                                .distinct()
                                .joinToString("/")
                            val chosenSlot = selectedSlots[cIdx]
                            val resolvedSlot = chosenSlot ?: previewResult?.assignedSlots?.get(cIdx)
                            val isDuplicate = resolvedSlot != null && previewResult?.duplicateSlots?.contains(resolvedSlot) == true

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = if (isDuplicate) BorderStroke(1.dp, MaterialTheme.colorScheme.error) else null,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "Cluster $cIdx (${memberCpus.size} core" +
                                                (if (memberArchs.isNotEmpty()) " · $memberArchs" else "") + ")",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = if (memberCpus.isEmpty()) {
                                                "Kosong — tetapkan core di bawah"
                                            } else {
                                                val cpuList = "CPU: ${memberCpus.joinToString(", ")}"
                                                val addrHex = resolvedSlot?.let { " · 0x${it.toString(16).lowercase(Locale.US)}" }.orEmpty()
                                                cpuList + addrHex
                                            },
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (isDuplicate) {
                                            Text(
                                                text = "Slot duplikat! Pilih slot CSRAM berbeda.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        FilledTonalButton(
                                            onClick = { slotMenuCluster = cIdx },
                                            enabled = availableSlots.isNotEmpty() && !isProcessing,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            shape = MaterialTheme.shapes.small,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Speed,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = csramSlotButtonLabel(chosenSlot, resolvedSlot),
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDropDown,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = slotMenuCluster == cIdx,
                                            onDismissRequest = { slotMenuCluster = null },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Auto") },
                                                onClick = {
                                                    selectedSlots[cIdx] = null
                                                    slotMenuCluster = null
                                                },
                                            )
                                            availableSlots.forEach { addr ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = csramSlotDropdownLabel(addr),
                                                            fontFamily = Ax1MonoFamily,
                                                        )
                                                    },
                                                    onClick = {
                                                        selectedSlots[cIdx] = addr
                                                        slotMenuCluster = null
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Individual Per-Core Assignment
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCoreEditor = !showCoreEditor },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Penempatan Core Individual ($totalCores core)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = if (showCoreEditor) "Sembunyikan" else "Tampilkan",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (showCoreEditor) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                (0 until totalCores).forEach { cpuIdx ->
                                    val detail = cores.firstOrNull { it.index == cpuIdx }
                                    val assignedCluster = coreAssignments[cpuIdx] ?: 0
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = detail?.nodeName ?: "cpu@$cpuIdx",
                                                    fontFamily = Ax1MonoFamily,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = buildString {
                                                        if (detail != null) {
                                                            if (detail.microarch.isNotBlank()) append(detail.microarch)
                                                            else append("reg=0x${detail.regAddress.toString(16)}")
                                                            detail.capacity?.let { append(" · cap=$it") }
                                                            detail.originalPerfDomainIndex?.let { append(" · dom=$it") }
                                                        }
                                                    },
                                                    fontFamily = Ax1MonoFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                (0 until clusterCount).forEach { cIdx ->
                                                    FilterChip(
                                                        selected = assignedCluster == cIdx,
                                                        onClick = { coreAssignments[cpuIdx] = cIdx },
                                                        label = { Text("C$cIdx") },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Per-core EAS Capacity editor + Auto-Tune
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCapacityEditor = !showCapacityEditor },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Kapasitas EAS (capacity-dmips-mhz)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = if (showCapacityEditor) "Sembunyikan" else "Atur",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (showCapacityEditor) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            val tuned = autoTuneCoreCapacities(cores, currentClusterConfigs)
                                            tuned.forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
                                            logs.add("Auto-tune kapasitas EAS diterapkan (${tuned.size} core).")
                                        },
                                    ) {
                                        Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Auto-Tune")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            customCapacities.clear()
                                            cores.forEach { c ->
                                                c.capacity?.let { customCapacities[c.index] = it.toString() }
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Rounded.RestartAlt, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reset Stok")
                                    }
                                }

                                (0 until totalCores).chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { cpuIdx ->
                                            OutlinedTextField(
                                                value = customCapacities[cpuIdx].orEmpty(),
                                                onValueChange = { customCapacities[cpuIdx] = it.filter(Char::isDigit) },
                                                label = { Text("CPU $cpuIdx") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        // Sync cpufreq toggle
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

                        // Preview + Warnings + Errors + Diff Preview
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
                                            "Topologi: ${currentSizes.joinToString("+")}"
                                        },
                                        fontFamily = Ax1MonoFamily,
                                        style = MaterialTheme.typography.bodySmall,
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
                                    if (previewResult.plan.diffPreview.isNotBlank()) {
                                        Text(
                                            text = if (showDiffPreview) "Sembunyikan Diff Preview" else "Lihat Diff Preview",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.clickable { showDiffPreview = !showDiffPreview },
                                        )
                                        if (showDiffPreview) {
                                            Text(
                                                text = previewResult.plan.diffPreview,
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Performance Controller Diagnostics
                        if (controller != null || open.cpuTopology.diagnostics.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showControllerInfo = !showControllerInfo },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Diagnostik Controller & CSRAM",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (showControllerInfo) "Tutup" else "Lihat",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (showControllerInfo) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        if (controller != null) {
                                            Text(
                                                text = "Node: ${controller.fullPath} (phandle 0x${controller.phandle.toString(16)})",
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                            Text(
                                                text = "CSRAM: base=0x${(controller.csramBase ?: 0L).toString(16)} · size=0x${(controller.csramSize ?: 0L).toString(16)} · stride=0x${controller.stride.toString(16)}",
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "Slots: ${controller.existingSlots.size} ada / ${controller.availableSlots.size} tersedia · cpuhvfs=${controller.cpuhvfsFound} · sync=${open.cpuTopology.syncCpufreqSupported}",
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (controller.availableSlots.isNotEmpty()) {
                                                Text(
                                                    text = "Domain: " + controller.availableSlots.joinToString(" · ") { csramSlotDropdownLabel(it) },
                                                    fontFamily = Ax1MonoFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            controller.diagnostics.forEach { d ->
                                                Text(text = "• $d", fontFamily = Ax1MonoFamily, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        open.cpuTopology.diagnostics.forEach { d ->
                                            Text(text = "• $d", fontFamily = Ax1MonoFamily, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                viewModel.applyCustomPlan(
                                    clusterConfigs = currentClusterConfigs,
                                    syncCpufreq = syncCpufreq,
                                    customCapacities = parsedCustomCapacities,
                                )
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
                // Full-featured Native Material 3 DTS Source Editor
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
                                text = "Editor DTS (${dtsLines.size} baris)",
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
                                IconButton(
                                    onClick = {
                                        dtsDraft = DtsSyntaxAligner.align(dtsDraft)
                                        logs.add("Indentasi & spasi sintaks DTS dirapikan.")
                                    },
                                    enabled = !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.VerticalAlignCenter, contentDescription = "Align sintaks DTS")
                                }
                                IconButton(
                                    onClick = {
                                        runCatching {
                                            val parsed = DtsParser().parse(dtsDraft)
                                            if (parsed.errors.isNotEmpty()) {
                                                dtsValidationMsg = "ERROR (${parsed.errors.size}): ${parsed.errors.first()}"
                                                logs.add("ERROR format DTS: ${parsed.errors.first()}")
                                            } else {
                                                dtsDraft = DtsFormatter().format(parsed.rootNode, parsed.reservations)
                                                dtsValidationMsg = "Valid (${parsed.warnings.size} peringatan)"
                                                logs.add("DTS valid & berhasil diformat.")
                                            }
                                        }.onFailure { err ->
                                            dtsValidationMsg = "ERROR: ${err.message}"
                                            logs.add("ERROR format DTS: ${err.message}")
                                        }
                                    },
                                    enabled = !isProcessing,
                                ) {
                                    Icon(Icons.Rounded.FormatAlignLeft, contentDescription = "Format & Validasi DTS")
                                }
                            }
                        }

                        dtsValidationMsg?.let { msg ->
                            Text(
                                text = msg,
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.startsWith("ERROR")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }

                        // Find & Replace bar
                        OutlinedTextField(
                            value = dtsSearchQuery,
                            onValueChange = { dtsSearchQuery = it },
                            placeholder = { Text("Cari node / properti (mis. cpufreq, capacity)") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (dtsSearchQuery.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = dtsReplaceText,
                                    onValueChange = { dtsReplaceText = it },
                                    placeholder = { Text("Ganti dengan…") },
                                    leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val q = dtsSearchQuery
                                        if (q.isNotEmpty()) {
                                            val count = Regex(Regex.escape(q)).findAll(dtsDraft).count()
                                            dtsDraft = dtsDraft.replace(q, dtsReplaceText)
                                            logs.add("Mengganti $count kemunculan '$q'.")
                                        }
                                    },
                                    enabled = searchMatches.isNotEmpty() && !isProcessing,
                                ) {
                                    Text("Ganti Semua")
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "${searchMatches.size} kecocokan ditemukan",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    searchMatches.take(6).forEach { (lineNo, snippet) ->
                                        Text(
                                            text = "L$lineNo: $snippet",
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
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
                                .height(340.dp),
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    dtsDraft = open.originalDtsText
                                    logs.add("Draft DTS dikembalikan ke versi asli.")
                                },
                                enabled = !isProcessing,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Revert Asli")
                            }
                            FilledTonalButton(
                                onClick = {
                                    viewModel.commitLiveDtsText(dtsDraft)
                                    logs.add("Perubahan DTS disimpan ke buffer.")
                                },
                                enabled = !isProcessing,
                                modifier = Modifier.weight(1.2f),
                            ) {
                                Text("Simpan Buffer")
                            }
                        }
                    }
                }
            }

            // Primary Save + Root Flasher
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
                                rootActiveSuffix = slotInfo.activeSlotSuffix
                                rootPartition = slotInfo.defaultPartitionName
                                flashLogs.clear()
                                flashLogs.add("Slot aktif terdeteksi: ${slotInfo.defaultPartitionName}")
                                showRootFlashDialog = true
                            } else {
                                logs.add("INFO: Akses root tidak terdeteksi — simpan image lalu flash manual lewat fastboot.")
                            }
                        }
                    },
                    enabled = !isProcessing && !flashBusy,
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
                    enabled = !isProcessing && !flashBusy,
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
                                    text = "${entry.displayLabel} (${entry.sizeBytes / 1024} KB)",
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
            onDismissRequest = { if (!flashBusy) showRootFlashDialog = false },
            title = { Text("Flash vendor_boot via Root") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pastikan backup partisi stok sudah tersimpan dan vbmeta verity nonaktif.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("vendor_boot_a", "vendor_boot_b", "vendor_boot").forEach { name ->
                            FilterChip(
                                selected = rootPartition == name,
                                onClick = { rootPartition = name },
                                enabled = !flashBusy,
                                label = {
                                    Text(
                                        name + if (rootActiveSuffix.isNotEmpty() && name.endsWith(rootActiveSuffix)) " *" else "",
                                    )
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = rootPartition,
                        onValueChange = { rootPartition = it },
                        label = { Text("Target partisi") },
                        singleLine = true,
                        enabled = !flashBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 180.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            flashLogs.forEach { line ->
                                Text(
                                    text = line,
                                    fontFamily = Ax1MonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !flashBusy && rootPartition.isNotBlank(),
                    onClick = {
                        flashBusy = true
                        if (activeTab == AppTab.DTS && fileState != null && dtsDraft != fileState!!.currentDtsText) {
                            viewModel.commitLiveDtsText(dtsDraft)
                        }
                        viewModel.flashToPartitionWithLogs(
                            targetPartition = rootPartition.trim(),
                            context = context,
                            onLogLine = { line ->
                                flashLogs.add(line)
                                logs.add(line)
                            },
                            onFinished = { ok, msg ->
                                flashBusy = false
                                flashLogs.add(if (ok) "OK: $msg" else "FAILED: $msg")
                                logs.add(if (ok) "OK: $msg" else "FAILED: $msg")
                                if (ok) {
                                    showRootFlashDialog = false
                                    showRebootPrompt = true
                                }
                            },
                        )
                    },
                ) {
                    Text(if (flashBusy) "Flashing..." else "Flash")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !flashBusy,
                    onClick = { showRootFlashDialog = false },
                ) {
                    Text("Tutup")
                }
            },
        )
    }

    if (showRebootPrompt) {
        AlertDialog(
            onDismissRequest = { showRebootPrompt = false },
            title = { Text("Flash Berhasil — Reboot?") },
            text = { Text("Reboot perangkat sekarang untuk menerapkan perubahan DTB pada vendor_boot?") },
            confirmButton = {
                Button(
                    onClick = {
                        showRebootPrompt = false
                        scope.launch {
                            val res = viewModel.rebootDevice()
                            res.onFailure { err ->
                                logs.add("ERROR reboot: ${err.message}")
                            }
                        }
                    },
                ) {
                    Text("Reboot Sekarang")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootPrompt = false }) {
                    Text("Nanti")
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
            textAlign = TextAlign.Center,
        )
    }
}
