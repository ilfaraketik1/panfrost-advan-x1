package com.driver.ax1.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dtb.editor.fdt.cpu.ClusterConfig
import com.dtb.editor.fdt.cpu.CpuCoreDetail
import com.dtb.editor.fdt.diff.DiffSummary
import com.dtb.editor.fdt.diff.DiffType
import com.dtb.editor.fdt.diff.DtsDiffEngine
import com.dtb.editor.fdt.diff.LineDiffItem
import com.dtb.editor.fdt.diff.TreeComparator
import com.dtb.editor.fdt.diff.TreeComparisonResult
import com.dtb.editor.fdt.parser.DtsFormatter
import com.dtb.editor.fdt.parser.DtsParser
import com.dtb.editor.fdt.parser.DtsSyntaxAligner
import com.dtb.editor.viewmodel.AppTab
import com.dtb.editor.viewmodel.DtbViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToLong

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
    assignedSlots: Map<Int, Long> = emptyMap(),
): Map<Int, Long> {
    if (cores.isEmpty() || clusters.isEmpty()) return emptyMap()
    val maxSystemDmips = 2200.0 * 7.37
    val out = mutableMapOf<Int, Long>()
    val cpuToCluster = mutableMapOf<Int, ClusterConfig>()
    clusters.forEach { cl ->
        cl.cpuIndices.forEach { idx -> cpuToCluster[idx] = cl }
    }
    cores.forEach { core ->
        val isBig = core.microarch.contains("a76", ignoreCase = true) ||
            core.microarch.contains("a77", ignoreCase = true) ||
            core.microarch.contains("a78", ignoreCase = true) ||
            core.nodeName.contains("600") ||
            core.nodeName.contains("700") ||
            core.regAddress >= 0x600L
        val cl = cpuToCluster[core.index]
        val slot = cl?.selectedDomainSlot ?: cl?.let { assignedSlots[it.clusterIndex] }
        val slotHex = slot?.toString(16)?.lowercase(Locale.US).orEmpty()
        val maxFreqMhz = when {
            slotHex.endsWith("bc10") -> 2000.0
            slotHex.endsWith("bd30") -> 2200.0
            slotHex.endsWith("be50") -> 1540.0
            isBig -> 2200.0
            else -> 2000.0
        }
        val dmipsPerMhz = if (isBig) 7.37 else 3.36
        val rawCap = ((maxFreqMhz * dmipsPerMhz) / maxSystemDmips) * 1024.0
        val finalCap = if (!isBig && slotHex.endsWith("bc10")) {
            383L
        } else {
            rawCap.roundToLong().coerceIn(100L, 1024L)
        }
        out[core.index] = finalCap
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

    // DTS Editor & Diff state (virtualized + async to eliminate UI lag)
    var dtsDraft by remember { mutableStateOf("") }
    var dtsSearchQuery by remember { mutableStateOf("") }
    var dtsReplaceText by remember { mutableStateOf("") }
    var showDiffTab by remember { mutableStateOf(false) }
    var dtsValidationMsg by remember { mutableStateOf<String?>(null) }
    var dtsBusy by remember { mutableStateOf(false) }
    val dtsListState = rememberLazyListState()
    var searchMatches by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var editingBlockRange by remember { mutableStateOf<IntRange?>(null) }
    var editingBlockText by remember { mutableStateOf("") }
    var diffBusy by remember { mutableStateOf(false) }
    var lineDiffs by remember { mutableStateOf<List<LineDiffItem>>(emptyList()) }
    var treeReport by remember { mutableStateOf<TreeComparisonResult?>(null) }
    var nodeSummary by remember { mutableStateOf<DiffSummary?>(null) }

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
                val realOrigSlot = cluster.cores
                    .mapNotNull { c -> open.cpuTopology.cores.firstOrNull { it.index == c.coreIndex }?.originalSlotAddress }
                    .firstOrNull()
                selectedSlots[cIdx] = realOrigSlot ?: open.cpuTopology.assignedSlots[cIdx]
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
        val nextConfigs = (0 until sizes.size).map { cIdx ->
            val cpus = (0 until totalCores).filter { cpuIdx -> (coreAssignments[cpuIdx] ?: 0) == cIdx }
            ClusterConfig(
                clusterIndex = cIdx,
                cpuIndices = cpus,
                selectedDomainSlot = selectedSlots[cIdx],
            )
        }.filter { it.cpuIndices.isNotEmpty() }
        val nextPreview = if (fileState != null && nextConfigs.sumOf { it.cpuIndices.size } == totalCores) {
            viewModel.previewPlan(nextConfigs, syncCpufreq)
        } else {
            null
        }
        val tuned = autoTuneCoreCapacities(cores, nextConfigs, nextPreview?.assignedSlots.orEmpty())
        tuned.forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
    }

    val dtsLines = remember(dtsDraft) { dtsDraft.lines() }
    LaunchedEffect(dtsLines, dtsSearchQuery) {
        val q = dtsSearchQuery.trim()
        if (q.isEmpty()) {
            searchMatches = emptyList()
            activeMatchIdx = 0
            return@LaunchedEffect
        }
        delay(120)
        val found = withContext(Dispatchers.Default) {
            dtsLines.mapIndexedNotNull { idx, line ->
                if (line.contains(q, ignoreCase = true)) (idx + 1) to line.trim() else null
            }
        }
        searchMatches = found
        activeMatchIdx = 0
    }

    LaunchedEffect(showDiffTab, fileState?.originalDtsText, dtsDraft) {
        val orig = fileState?.originalDtsText ?: return@LaunchedEffect
        if (!showDiffTab) return@LaunchedEffect
        diffBusy = true
        val cur = dtsDraft
        val computed = withContext(Dispatchers.Default) {
            val engine = DtsDiffEngine()
            val lines = engine.compareDtsLines(orig, cur).filter { it.type != DiffType.UNCHANGED }
            val ast = runCatching {
                val origAst = DtsParser().parse(orig).rootNode
                val curAst = DtsParser().parse(cur).rootNode
                Pair(
                    TreeComparator().compareTrees(origAst, curAst),
                    engine.compareNodes(origAst, curAst),
                )
            }.getOrNull()
            Triple(lines, ast?.first, ast?.second)
        }
        lineDiffs = computed.first
        treeReport = computed.second
        nodeSummary = computed.third
        diffBusy = false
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
                        if (diffBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Menghitung perbedaan AST & baris DTS…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (nodeSummary != null) {
                                Text(
                                    text = "Node: +${nodeSummary!!.addedCount} ditambah · -${nodeSummary!!.removedCount} dihapus · ~${nodeSummary!!.modifiedCount} diubah",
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
                                        text = treeReport!!.summaryReport(),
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
                                        .height(320.dp),
                                ) {
                                    LazyColumn(
                                        contentPadding = PaddingValues(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        items(lineDiffs.take(500)) { item ->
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
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (lineDiffs.size > 500) {
                                            item {
                                                Text(
                                                    text = "… dan ${lineDiffs.size - 500} baris perbedaan lainnya.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeTab == AppTab.CPU) {
                val controller = open.cpuTopology.controllerInfo
                val currentSizes = (0 until clusterCount).map { cIdx ->
                    (0 until totalCores).count { (coreAssignments[it] ?: 0) == cIdx }
                }.filter { it > 0 }

                // MT6789 Summary + Sync Cpufreq Hardware Domains Card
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "MediaTek ${open.cpuTopology.model}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text(
                                    text = "${currentSizes.size} Cluster (${currentSizes.joinToString(" + ")})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        if (controller != null) {
                            Text(
                                text = "Controller: ${controller.nodeName} · ${controller.availableSlots.size} Performance Domains",
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (open.cpuTopology.syncCpufreqSupported || controller != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isProcessing) { syncCpufreq = !syncCpufreq },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "Sync Cpufreq Hardware Domains",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = if (syncCpufreq) {
                                            "Full Cpufreq Hardware Sync (sinkronkan reg & slot domain)"
                                        } else {
                                            "Cpu-Map Only Mode (hanya topologi cluster)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (syncCpufreq) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = syncCpufreq,
                                    enabled = !isProcessing,
                                    onCheckedChange = { syncCpufreq = it },
                                )
                            }
                        }
                    }
                }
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
                                    val tuned = autoTuneCoreCapacities(cores, currentClusterConfigs, previewResult?.assignedSlots.orEmpty())
                                    tuned.forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
                                    logs.add("Auto-Calculate kapasitas EAS diterapkan (${tuned.size} core).")
                                },
                                enabled = !isProcessing && cores.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto-Calculate", style = MaterialTheme.typography.labelMedium)
                            }
                        }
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
                                            val movedCpus = mutableListOf<Int>()
                                            for (cpuIdx in 0 until totalCores) {
                                                if ((coreAssignments[cpuIdx] ?: 0) == lastCluster) {
                                                    coreAssignments[cpuIdx] = lastCluster - 1
                                                    movedCpus.add(cpuIdx)
                                                }
                                            }
                                            selectedSlots.remove(lastCluster)
                                            clusterCount--
                                            if (movedCpus.isNotEmpty()) {
                                                val updated = (0 until clusterCount).map { cIdx ->
                                                    val cpus = (0 until totalCores).filter { (coreAssignments[it] ?: 0) == cIdx }
                                                    ClusterConfig(cIdx, cpus, selectedSlots[cIdx])
                                                }.filter { it.cpuIndices.isNotEmpty() }
                                                val nextPrev = viewModel.previewPlan(updated, syncCpufreq)
                                                val tuned = autoTuneCoreCapacities(cores, updated, nextPrev?.assignedSlots.orEmpty())
                                                movedCpus.forEach { cpuIdx ->
                                                    tuned[cpuIdx]?.let { customCapacities[cpuIdx] = it.toString() }
                                                }
                                            }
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
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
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
                                                        val updated = currentClusterConfigs.map {
                                                            if (it.clusterIndex == cIdx) it.copy(selectedDomainSlot = null) else it
                                                        }
                                                        val nextPrev = viewModel.previewPlan(updated, syncCpufreq)
                                                        autoTuneCoreCapacities(cores, updated, nextPrev?.assignedSlots.orEmpty())
                                                            .forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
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
                                                            val updated = currentClusterConfigs.map {
                                                                if (it.clusterIndex == cIdx) it.copy(selectedDomainSlot = addr) else it
                                                            }
                                                            val nextPrev = viewModel.previewPlan(updated, syncCpufreq)
                                                            autoTuneCoreCapacities(cores, updated, nextPrev?.assignedSlots.orEmpty())
                                                                .forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Inline per-core capacity steppers inside cluster card
                                    if (memberCpus.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            memberCpus.forEach { cpuIdx ->
                                                val detail = cores.firstOrNull { it.index == cpuIdx }
                                                val capVal = customCapacities[cpuIdx]?.toLongOrNull() ?: detail?.capacity ?: 383L
                                                val archLabel = detail?.microarch?.substringAfter(",")?.trim().orEmpty()
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = detail?.nodeName ?: "cpu@$cpuIdx",
                                                                fontFamily = Ax1MonoFamily,
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = FontWeight.SemiBold,
                                                            )
                                                            if (archLabel.isNotEmpty()) {
                                                                Text(
                                                                    text = archLabel,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                        }
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                        ) {
                                                            IconButton(
                                                                onClick = {
                                                                    customCapacities[cpuIdx] = (capVal - 1L).coerceAtLeast(100L).toString()
                                                                },
                                                                enabled = !isProcessing && capVal > 100L,
                                                                modifier = Modifier.size(30.dp),
                                                            ) {
                                                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Kurangi cap", modifier = Modifier.size(18.dp))
                                                            }
                                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                                Text(
                                                                    text = capVal.toString(),
                                                                    fontFamily = Ax1MonoFamily,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.Bold,
                                                                )
                                                                Text(
                                                                    text = "cap",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    customCapacities[cpuIdx] = (capVal + 1L).coerceAtMost(1024L).toString()
                                                                },
                                                                enabled = !isProcessing && capVal < 1024L,
                                                                modifier = Modifier.size(30.dp),
                                                            ) {
                                                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Tambah cap", modifier = Modifier.size(18.dp))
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
                                    val liveCap = customCapacities[cpuIdx]?.toLongOrNull() ?: detail?.capacity
                                    val liveSlot = selectedSlots[assignedCluster] ?: previewResult?.assignedSlots?.get(assignedCluster)
                                    val capModified = detail?.capacity != null && liveCap != null && liveCap != detail.capacity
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
                                                        }
                                                        if (liveCap != null) {
                                                            if (isNotEmpty()) append(" · ")
                                                            append("cap=$liveCap")
                                                        }
                                                        val freqLabel = liveSlot?.let { csramFreqRange(it) }
                                                        if (freqLabel != null) {
                                                            append(" · $freqLabel")
                                                        } else if (liveSlot != null) {
                                                            append(" · 0x${liveSlot.toString(16).lowercase(Locale.US)}")
                                                        } else if (detail?.originalPerfDomainIndex != null) {
                                                            append(" · dom=${detail.originalPerfDomainIndex}")
                                                        }
                                                    },
                                                    fontFamily = Ax1MonoFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (capModified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                (0 until clusterCount).forEach { cIdx ->
                                                    FilterChip(
                                                        selected = assignedCluster == cIdx,
                                                        onClick = {
                                                            coreAssignments[cpuIdx] = cIdx
                                                            val updated = (0 until clusterCount).map { clIdx ->
                                                                val cpus = (0 until totalCores).filter { idx ->
                                                                    (if (idx == cpuIdx) cIdx else (coreAssignments[idx] ?: 0)) == clIdx
                                                                }
                                                                ClusterConfig(clIdx, cpus, selectedSlots[clIdx])
                                                            }.filter { it.cpuIndices.isNotEmpty() }
                                                            val nextPrev = viewModel.previewPlan(updated, syncCpufreq)
                                                            val tuned = autoTuneCoreCapacities(cores, updated, nextPrev?.assignedSlots.orEmpty())
                                                            tuned[cpuIdx]?.let { customCapacities[cpuIdx] = it.toString() }
                                                        },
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
                                            val tuned = autoTuneCoreCapacities(cores, currentClusterConfigs, previewResult?.assignedSlots.orEmpty())
                                            tuned.forEach { (idx, cap) -> customCapacities[idx] = cap.toString() }
                                            logs.add("Auto-Calculate kapasitas EAS diterapkan (${tuned.size} core).")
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

                        // (Sync Cpufreq Hardware Domains switch moved to top MT6789 summary card)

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
                // Zero-lag Virtualized Material 3 DTS Source Viewer + Block Editor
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
                            Column {
                                Text(
                                    text = "Editor DTS (${dtsLines.size} baris)",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = "Tap baris untuk edit blok · render virtual bebas lag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        viewModel.undo()
                                        dtsDraft = fileState?.fullDtsText().orEmpty()
                                    },
                                    enabled = !isProcessing && !dtsBusy,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.redo()
                                        dtsDraft = fileState?.fullDtsText().orEmpty()
                                    },
                                    enabled = !isProcessing && !dtsBusy,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                                }
                                IconButton(
                                    onClick = {
                                        dtsBusy = true
                                        val src = dtsDraft
                                        scope.launch {
                                            val aligned = withContext(Dispatchers.Default) {
                                                DtsSyntaxAligner.align(src)
                                            }
                                            dtsDraft = aligned
                                            dtsBusy = false
                                            logs.add("Indentasi & spasi sintaks DTS dirapikan.")
                                        }
                                    },
                                    enabled = !isProcessing && !dtsBusy,
                                ) {
                                    Icon(Icons.Rounded.VerticalAlignCenter, contentDescription = "Align sintaks DTS")
                                }
                                IconButton(
                                    onClick = {
                                        dtsBusy = true
                                        val src = dtsDraft
                                        scope.launch {
                                            val result = withContext(Dispatchers.Default) {
                                                runCatching {
                                                    val parsed = DtsParser().parse(src)
                                                    if (parsed.errors.isNotEmpty()) {
                                                        Pair<String?, String>(null, "ERROR (${parsed.errors.size}): ${parsed.errors.first()}")
                                                    } else {
                                                        val formatted = DtsFormatter().format(parsed.rootNode, parsed.reservations)
                                                        Pair(formatted, "Valid (${parsed.warnings.size} peringatan)")
                                                    }
                                                }
                                            }
                                            result.onSuccess { (formatted, msg) ->
                                                if (formatted != null) dtsDraft = formatted
                                                dtsValidationMsg = msg
                                                logs.add(msg)
                                            }.onFailure { err ->
                                                dtsValidationMsg = "ERROR: ${err.message}"
                                                logs.add("ERROR format DTS: ${err.message}")
                                            }
                                            dtsBusy = false
                                        }
                                    },
                                    enabled = !isProcessing && !dtsBusy,
                                ) {
                                    Icon(Icons.Rounded.FormatAlignLeft, contentDescription = "Format & Validasi DTS")
                                }
                            }
                        }

                        if (dtsBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        dtsValidationMsg?.let { msg ->
                            Text(
                                text = msg,
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.startsWith("ERROR")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }

                        // Find & Replace bar (debounced off main thread)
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
                                        val rep = dtsReplaceText
                                        if (q.isNotEmpty()) {
                                            dtsBusy = true
                                            val src = dtsDraft
                                            scope.launch {
                                                val (next, count) = withContext(Dispatchers.Default) {
                                                    val c = Regex(Regex.escape(q)).findAll(src).count()
                                                    src.replace(q, rep) to c
                                                }
                                                dtsDraft = next
                                                dtsBusy = false
                                                logs.add("Mengganti $count kemunculan '$q'.")
                                            }
                                        }
                                    },
                                    enabled = searchMatches.isNotEmpty() && !isProcessing && !dtsBusy,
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
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (searchMatches.isEmpty()) {
                                                "0 kecocokan"
                                            } else {
                                                "${activeMatchIdx + 1} / ${searchMatches.size} kecocokan"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (searchMatches.isNotEmpty()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = {
                                                        val prev = (activeMatchIdx - 1 + searchMatches.size) % searchMatches.size
                                                        activeMatchIdx = prev
                                                        val targetLine = (searchMatches[prev].first - 1).coerceAtLeast(0)
                                                        scope.launch { dtsListState.animateScrollToItem(targetLine) }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                ) { Text("Prev") }
                                                TextButton(
                                                    onClick = {
                                                        val next = (activeMatchIdx + 1) % searchMatches.size
                                                        activeMatchIdx = next
                                                        val targetLine = (searchMatches[next].first - 1).coerceAtLeast(0)
                                                        scope.launch { dtsListState.animateScrollToItem(targetLine) }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                ) { Text("Next") }
                                            }
                                        }
                                    }
                                    searchMatches.take(5).forEach { (lineNo, snippet) ->
                                        Text(
                                            text = "L$lineNo: $snippet",
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    scope.launch { dtsListState.animateScrollToItem((lineNo - 1).coerceAtLeast(0)) }
                                                },
                                        )
                                    }
                                }
                            }
                        }

                        // Virtualized DTS viewer (renders only visible lines -> 60fps even for 30,000+ lines)
                        val qTrim = dtsSearchQuery.trim()
                        val highlightedLine = searchMatches.getOrNull(activeMatchIdx)?.first
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(380.dp),
                        ) {
                            LazyColumn(
                                state = dtsListState,
                                contentPadding = PaddingValues(vertical = 6.dp),
                            ) {
                                itemsIndexed(dtsLines) { idx, line ->
                                    val lineNo = idx + 1
                                    val isHit = qTrim.isNotEmpty() && line.contains(qTrim, ignoreCase = true)
                                    val isActiveHit = highlightedLine == lineNo
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                when {
                                                    isActiveHit -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                    isHit -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                                                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                                                },
                                            )
                                            .clickable(enabled = !isProcessing && !dtsBusy) {
                                                val start = (idx - 5).coerceAtLeast(0)
                                                val end = (idx + 14).coerceAtMost(dtsLines.lastIndex)
                                                editingBlockRange = start..end
                                                editingBlockText = dtsLines.subList(start, end + 1).joinToString("\n")
                                            }
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = lineNo.toString(),
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier
                                                .width(42.dp)
                                                .padding(end = 8.dp),
                                        )
                                        Text(
                                            text = line,
                                            fontFamily = Ax1MonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isActiveHit) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    dtsDraft = open.originalDtsText
                                    logs.add("Draft DTS dikembalikan ke versi asli.")
                                },
                                enabled = !isProcessing && !dtsBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Revert Asli")
                            }
                            FilledTonalButton(
                                onClick = {
                                    viewModel.commitLiveDtsText(dtsDraft)
                                    logs.add("Perubahan DTS disimpan ke buffer.")
                                },
                                enabled = !isProcessing && !dtsBusy,
                                modifier = Modifier.weight(1.2f),
                            ) {
                                Text("Simpan Buffer")
                            }
                        }
                    }
                }
            }

            // Lightweight Block Editor Dialog (edits only ~20 lines -> zero lag!)
            val activeRange = editingBlockRange
            if (activeRange != null) {
                AlertDialog(
                    onDismissRequest = { editingBlockRange = null },
                    title = {
                        Text("Edit Baris ${activeRange.first + 1}–${activeRange.last + 1}")
                    },
                    text = {
                        OutlinedTextField(
                            value = editingBlockText,
                            onValueChange = { editingBlockText = it },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = Ax1MonoFamily),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 340.dp),
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val nextLines = dtsLines.toMutableList()
                                val replacement = editingBlockText.lines()
                                val safeEnd = activeRange.last.coerceAtMost(nextLines.lastIndex)
                                if (activeRange.first <= safeEnd) {
                                    nextLines.subList(activeRange.first, safeEnd + 1).clear()
                                    nextLines.addAll(activeRange.first, replacement)
                                    dtsDraft = nextLines.joinToString("\n")
                                    logs.add("Blok baris ${activeRange.first + 1}–${activeRange.last + 1} diperbarui.")
                                }
                                editingBlockRange = null
                            },
                        ) {
                            Text("Terapkan Blok")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingBlockRange = null }) {
                            Text("Batal")
                        }
                    },
                )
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
