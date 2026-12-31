package com.driver.ax1.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ZoomIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.ImageSpec
import com.splash.logo.codec.LogoEntryMeta
import com.splash.logo.codec.PixelFormat
import com.splash.logo.root.RootLogoManager
import com.splash.logo.ui.GalleryFilter
import com.splash.logo.ui.LogoEditorViewModel
import com.splash.logo.ui.PendingReplaceTarget
import com.splash.logo.ui.UiEvent
import kotlinx.coroutines.launch
import java.util.Locale

private fun formatLogoBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Ax1LogoEditorScreen(
    onBusyChanged: (Boolean) -> Unit = {},
    viewModel: LogoEditorViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootManager = remember(context) { RootLogoManager(context.applicationContext) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs = remember { mutableStateListOf<String>() }
    val scrollState = rememberScrollState()
    val logListState = rememberLazyListState()
    var showRootPanel by remember { mutableStateOf(false) }
    var replaceSourceTarget by remember { mutableStateOf<Int?>(null) }
    var flashAllSlots by remember { mutableStateOf(false) }
    var showSmallAssetsInfo by remember { mutableStateOf(false) }
    var showHiddenSmall by remember { mutableStateOf(false) }
    var entryQuery by remember { mutableStateOf("") }
    var directFlashBusy by remember { mutableStateOf(false) }

    LaunchedEffect(state.isBusy, directFlashBusy) {
        onBusyChanged(state.isBusy || directFlashBusy)
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.scrollToItem(logs.size - 1)
        }
    }

    val openLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            logs.add("Membuka logo.img…")
            viewModel.openFromUri(uri)
        }
    }

    val saveLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.saveBuiltToUri(uri)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.saveExportedBackupToUri(uri)
        }
    }

    val saveExtractedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        if (uri != null) {
            viewModel.saveExtractedImageToUri(uri)
        }
    }

    val pickGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        viewModel.onPhotoSelected(uri)
    }

    val openImageDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        viewModel.onPhotoSelected(uri)
    }

    val pickFlashFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        viewModel.onFlashFileSelected(uri)
    }

    val imageChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val dataIntent = result.data
        val uri = if (result.resultCode == Activity.RESULT_OK) {
            dataIntent?.data ?: dataIntent?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        } else {
            null
        }
        viewModel.onPhotoSelected(uri)
    }

    fun launchSystemChooserFor(entryIndex: Int) {
        viewModel.preparePhotoReplace(PendingReplaceTarget.Single(entryIndex))
        val openDocIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val pickIntent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(openDocIntent, "Pilih Gambar").apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(pickIntent, getContentIntent))
        }
        try {
            imageChooserLauncher.launch(chooser)
        } catch (_: ActivityNotFoundException) {
            openImageDocLauncher.launch(arrayOf("image/*"))
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowSnackbar -> {
                    val prefix = if (event.isError) "ERROR: " else "OK: "
                    logs.add("$prefix${event.message}")
                }
                is UiEvent.LaunchCreateDocument -> saveLogoLauncher.launch(event.suggestedName)
                is UiEvent.LaunchExportBackup -> exportBackupLauncher.launch(event.suggestedName)
                is UiEvent.LaunchSaveExtractedImage -> saveExtractedLauncher.launch(event.suggestedName)
            }
        }
    }

    val container = state.container
    val baseEntries = remember(container, state.editableEntries, showHiddenSmall) {
        if (showHiddenSmall && container != null) container.entries else state.editableEntries
    }
    val filteredEntries = remember(baseEntries, state.selectedFilter, entryQuery) {
        val byFilter = when (state.selectedFilter) {
            GalleryFilter.ALL -> baseEntries
            GalleryFilter.MODIFIED -> baseEntries.filter { it.isModified }
            GalleryFilter.UNRESOLVED -> baseEntries.filter { it.spec == null }
        }
        val q = entryQuery.trim().removePrefix("#")
        if (q.isEmpty()) byFilter
        else byFilter.filter { entry ->
            entry.index.toString().contains(q) ||
                (entry.spec?.let { "${it.width}x${it.height} ${it.pixelFormat.shortLabel}".contains(q, ignoreCase = true) } == true)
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
            text = "Inspect, ganti gambar, zoom full-res, ekspor PNG, backup/flash partisi root, dan rebuild logo.img MediaTek (magic 0x58881688).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Input, budget, fit mode & root partition controls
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
                        text = "Input logo.img (MTK)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = container?.sourceLabel.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            placeholder = { Text("Pilih file logo.img") },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !state.isBusy) {
                                    openLogoLauncher.launch(arrayOf("*/*"))
                                },
                        )
                        FilledTonalButton(
                            onClick = { openLogoLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isBusy,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text("Browse")
                        }
                    }
                }

                if (container != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    val limitBytes = state.effectiveBuildLimitBytes ?: container.originalFileSize.toLong()
                    val usedBytes = container.currentPayloadEnd
                    val ratio = if (limitBytes > 0L) (usedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    val overBudget = usedBytes > limitBytes

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${state.editableEntries.size} gambar layar · ${state.modifiedCount} diubah · ${state.unresolvedCount} perlu ukuran",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Payload: ${formatLogoBytes(usedBytes)} / ${formatLogoBytes(limitBytes)}" +
                                    (if (container.isLikelyTrimmed) " · trimmed" else "") +
                                    (if (state.hiddenSmallAssetCount > 0) " · ${state.hiddenSmallAssetCount} aset kecil disembunyikan" else ""),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = Ax1MonoFamily,
                                color = if (overBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.exitEditor()
                                logs.add("Container ditutup.")
                            },
                            enabled = !state.isBusy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Tutup")
                        }
                    }

                    LinearProgressIndicator(
                        progress = { ratio },
                        color = if (overBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "tot=0x${container.originalTot.toString(16)} · delta=0x${container.hdrDelta.toString(16)} · file=${formatLogoBytes(container.originalFileSize.toLong())}",
                            fontFamily = Ax1MonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.hiddenSmallAssetCount > 0) {
                            Text(
                                text = "Info aset",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { showSmallAssetsInfo = true },
                            )
                        }
                    }

                    // Fit mode selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Mode Skala Gambar (saat Ganti)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FitMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.fitMode == mode,
                                    onClick = { viewModel.setFitMode(mode) },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isBusy) {
                                viewModel.setTrimTo512(!state.trimTo512)
                            },
                    ) {
                        Checkbox(
                            checked = state.trimTo512,
                            enabled = !state.isBusy,
                            onCheckedChange = { viewModel.setTrimTo512(it) },
                        )
                        Text(
                            text = "Pangkas padding akhir ke kelipatan 512 byte (disarankan)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Root partition manager (full features: load, backup, export backup, restore, flash single/multi)
                val rootEnv = state.rootEnv
                if (rootEnv != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRootPanel = !showRootPanel }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (rootEnv.isRooted) {
                                    "Partisi Root (${rootEnv.partitions.size} terdeteksi)"
                                } else {
                                    "Partisi Root (non-root)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = rootEnv.statusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (showRootPanel) "Sembunyikan" else "Kelola",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (showRootPanel) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (rootEnv.isRooted && rootEnv.partitions.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rootEnv.partitions.forEachIndexed { idx, part ->
                                        FilterChip(
                                            selected = state.selectedPartitionIndex == idx,
                                            onClick = { viewModel.selectPartition(idx) },
                                            label = {
                                                Text(
                                                    part.slot.label +
                                                        (if (part.isActiveSlot) " (aktif)" else "") +
                                                        " · ${formatLogoBytes(part.sizeBytes)}",
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            ),
                                        )
                                    }
                                }

                                val selectedPart = rootEnv.partitions.getOrNull(state.selectedPartitionIndex)
                                if (selectedPart != null) {
                                    Text(
                                        text = "Block: ${selectedPart.blockPath}",
                                        fontFamily = Ax1MonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (rootEnv.partitions.size > 1) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable { flashAllSlots = !flashAllSlots },
                                        ) {
                                            Checkbox(
                                                checked = flashAllSlots,
                                                onCheckedChange = { flashAllSlots = it },
                                            )
                                            Text(
                                                text = "Flash ke semua slot (${rootEnv.partitions.joinToString(" + ") { it.slot.label }})",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = { viewModel.loadFromPartition(selectedPart) },
                                            enabled = !state.isBusy,
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Baca Partisi")
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.backupPartition(selectedPart) },
                                            enabled = !state.isBusy,
                                        ) {
                                            Icon(Icons.Rounded.Backup, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Backup")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val targets = if (flashAllSlots && rootEnv.partitions.size > 1) {
                                                    rootEnv.partitions
                                                } else {
                                                    listOf(selectedPart)
                                                }
                                                viewModel.prepareFlashFile(targets)
                                                pickFlashFileLauncher.launch(arrayOf("*/*"))
                                            },
                                            enabled = !state.isBusy && !directFlashBusy,
                                        ) {
                                            Icon(Icons.Rounded.FlashOn, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (flashAllSlots && rootEnv.partitions.size > 1) "Flash File (Semua)" else "Flash File")
                                        }
                                        val verifiedBuild = state.lastBuildOutput
                                        if (verifiedBuild != null) {
                                            FilledTonalButton(
                                                onClick = {
                                                    directFlashBusy = true
                                                    logs.add("Menulis hasil build (${formatLogoBytes(verifiedBuild.bytes.size.toLong())}) ke partisi root…")
                                                    scope.launch {
                                                        runCatching {
                                                            if (flashAllSlots && rootEnv.partitions.size > 1) {
                                                                rootManager.flashBothSlotsAndVerify(
                                                                    slotA = rootEnv.partitions[0],
                                                                    slotB = rootEnv.partitions[1],
                                                                    newLogoBytes = verifiedBuild.bytes,
                                                                    expectedSha256 = verifiedBuild.sha256,
                                                                )
                                                            } else {
                                                                rootManager.flashWithAutoBackupAndVerify(
                                                                    target = selectedPart,
                                                                    newLogoBytes = verifiedBuild.bytes,
                                                                    expectedSha256 = verifiedBuild.sha256,
                                                                    createBackup = true,
                                                                )
                                                            }
                                                        }.onSuccess { res ->
                                                            logs.add(
                                                                if (res.verified) {
                                                                    "OK: Flash terverifikasi di ${res.partitionPath} (SHA-256 ${res.actualSha256.take(12)}…)"
                                                                } else {
                                                                    "ERROR: SHA-256 tidak cocok (exp ${res.expectedSha256.take(12)} vs act ${res.actualSha256.take(12)})"
                                                                },
                                                            )
                                                            viewModel.refreshRootEnvironment()
                                                            if (res.verified) {
                                                                viewModel.requestRebootDialog("Flash logo.img berhasil diverifikasi. Reboot perangkat sekarang?")
                                                            }
                                                        }.onFailure { err ->
                                                            logs.add("ERROR flash build: ${err.message}")
                                                        }
                                                        directFlashBusy = false
                                                    }
                                                },
                                                enabled = !state.isBusy && !directFlashBusy,
                                            ) {
                                                Icon(Icons.Rounded.FlashOn, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (directFlashBusy) "Flashing…" else "Flash Hasil Build")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.requestRebootDialog("Reboot perangkat sekarang?") },
                                            enabled = !state.isBusy && !directFlashBusy,
                                        ) {
                                            Icon(Icons.Rounded.RestartAlt, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Reboot")
                                        }
                                    }
                                }

                                val backup = rootEnv.latestBackup
                                if (backup != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = "Backup terakhir: ${backup.slotLabel} (${formatLogoBytes(backup.byteSize.toLong())})",
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                            Text(
                                                text = "SHA-256: ${backup.sha256.take(24)}…",
                                                fontFamily = Ax1MonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = { viewModel.restoreBackup() },
                                                    enabled = !state.isBusy,
                                                ) {
                                                    Text("Restore via dd")
                                                }
                                                OutlinedButton(
                                                    onClick = { viewModel.exportLatestBackup() },
                                                    enabled = !state.isBusy,
                                                ) {
                                                    Text("Ekspor Backup")
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Akses root tidak aktif. Gunakan mode file (Browse / Build & Simpan) lalu flash manual lewat fastboot flash logo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            OutlinedButton(
                                onClick = { viewModel.refreshRootEnvironment() },
                                enabled = !state.isBusy,
                            ) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Segarkan Status Root")
                            }
                        }
                    }
                }
            }
        }

        // Last build verification summary card
        val buildOut = state.lastBuildOutput
        if (buildOut != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Build Terverifikasi (${buildOut.verifiedImageCount} gambar · ${formatLogoBytes(buildOut.bytes.size.toLong())})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = "SHA-256: ${buildOut.sha256.take(32)}… · tot=0x${buildOut.totNew.toString(16)} · off4=0x${buildOut.newOffset4.toString(16)}" +
                            (if (buildOut.trimmedTo512) " · trim512" else ""),
                        fontFamily = Ax1MonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        // Last flash verification summary card
        val flashRes = state.lastFlashResult
        if (flashRes != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (flashRes.verified) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (flashRes.verified) {
                            "Flash Terverifikasi — ${flashRes.partitionPath}"
                        } else {
                            "Verifikasi Flash Gagal — ${flashRes.partitionPath}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (flashRes.verified) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                    Text(
                        text = "${formatLogoBytes(flashRes.bytesWritten.toLong())} · exp ${flashRes.expectedSha256.take(12)} · act ${flashRes.actualSha256.take(12)}",
                        fontFamily = Ax1MonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (flashRes.verified) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                }
            }
        }

        if (state.buildErrorMessage != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.buildErrorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.dismissBuildError() }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Tutup error",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        if (state.isBusy) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.busyMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (container != null) {
            // Gallery filter chips + hidden assets toggle + revert all
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GalleryFilter.entries.forEach { filter ->
                    val label = when (filter) {
                        GalleryFilter.ALL -> "Semua (${baseEntries.size})"
                        GalleryFilter.MODIFIED -> "Diubah (${baseEntries.count { it.isModified }})"
                        GalleryFilter.UNRESOLVED -> "Perlu Ukuran (${baseEntries.count { it.spec == null }})"
                    }
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { viewModel.selectFilter(filter) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
                if (state.hiddenSmallAssetCount > 0) {
                    FilterChip(
                        selected = showHiddenSmall,
                        onClick = { showHiddenSmall = !showHiddenSmall },
                        label = { Text("Aset Kecil (${state.hiddenSmallAssetCount})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
                if (state.modifiedCount > 0) {
                    TextButton(
                        onClick = {
                            state.container?.entries?.filter { it.isModified }?.forEach { modified ->
                                viewModel.revertEntry(modified.index)
                            }
                            logs.add("Semua perubahan logo dikembalikan ke asli.")
                        },
                        enabled = !state.isBusy,
                    ) {
                        Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Revert Semua")
                    }
                }
            }

            if (baseEntries.size > 6) {
                OutlinedTextField(
                    value = entryQuery,
                    onValueChange = { entryQuery = it },
                    placeholder = { Text("Cari indeks (#0), resolusi (1080x2400), atau format (BGRA)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Image entries list
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (filteredEntries.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Tidak ada gambar pada filter ini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    filteredEntries.forEach { entry ->
                        LogoEntryCard(
                            entry = entry,
                            thumbnail = state.thumbnails[entry.index],
                            enabled = !state.isBusy,
                            onInspect = { viewModel.openInspector(entry.index) },
                            onReplace = { replaceSourceTarget = entry.index },
                            onRevert = { viewModel.revertEntry(entry.index) },
                        )
                    }
                }
            }

            // Primary action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = { viewModel.buildOnlyVerify() },
                    enabled = !state.isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp),
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Verifikasi")
                }
                Button(
                    onClick = { viewModel.buildAndExport() },
                    enabled = !state.isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 50.dp),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Build & Simpan", fontWeight = FontWeight.SemiBold)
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
                    text = "Log proses Boot Logo akan muncul di sini.",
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
            text = "Engine codec dari Anomali1304/The_Logo · Kredit: @Anomali1304 (Iya, ada apa?)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // Source picker dialog (Gallery / Files / System Chooser)
    val pendingTarget = replaceSourceTarget
    if (pendingTarget != null) {
        AlertDialog(
            onDismissRequest = { replaceSourceTarget = null },
            title = { Text("Pilih Sumber Gambar (#$pendingTarget)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Mode skala aktif: ${state.fitMode.label}. Gambar otomatis di-encode ke format piksel asli entri.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = {
                            replaceSourceTarget = null
                            viewModel.preparePhotoReplace(PendingReplaceTarget.Single(pendingTarget))
                            pickGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Galeri (Photo Picker)")
                    }
                    OutlinedButton(
                        onClick = {
                            replaceSourceTarget = null
                            viewModel.preparePhotoReplace(PendingReplaceTarget.Single(pendingTarget))
                            openImageDocLauncher.launch(arrayOf("image/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("File Manager (Dokumen)")
                    }
                    OutlinedButton(
                        onClick = {
                            replaceSourceTarget = null
                            launchSystemChooserFor(pendingTarget)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Image, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pemilih Aplikasi Sistem")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { replaceSourceTarget = null }) { Text("Batal") }
            },
        )
    }

    if (showSmallAssetsInfo && container != null) {
        AlertDialog(
            onDismissRequest = { showSmallAssetsInfo = false },
            title = { Text("Aset Kecil Disembunyikan") },
            text = {
                Text(
                    text = "Terdapat ${state.hiddenSmallAssetCount} aset kecil (ikon angka/baterai/indikator) yang disembunyikan dari daftar editor layar agar tidak terubah secara tidak sengaja. Seluruh aset tersebut tetap dipertahankan utuh saat rebuild.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showSmallAssetsInfo = false }) { Text("Mengerti") }
            },
        )
    }

    // Full-featured Inspector modal with pinch-to-zoom, pan, double-tap reset, PNG export, revert, manual spec
    val inspected = state.inspectedEntry
    if (inspected != null) {
        val navList = filteredEntries.ifEmpty { baseEntries }
        val navPos = navList.indexOfFirst { it.index == inspected.index }
        val prevIdx = if (navPos > 0) navList[navPos - 1].index else null
        val nextIdx = if (navPos >= 0 && navPos < navList.lastIndex) navList[navPos + 1].index else null
        LogoInspectorDialog(
            entry = inspected,
            preview = state.inspectedFullBitmap ?: state.thumbnails[inspected.index],
            candidates = state.inspectedCandidates,
            hasPrev = prevIdx != null,
            hasNext = nextIdx != null,
            onPrev = { prevIdx?.let { viewModel.openInspector(it) } },
            onNext = { nextIdx?.let { viewModel.openInspector(it) } },
            onDismiss = { viewModel.closeInspector() },
            onLoadFullRes = { viewModel.ensureFullResolutionPreview() },
            onSavePng = { viewModel.saveExtractedImage() },
            onReplaceGallery = {
                viewModel.preparePhotoReplace(PendingReplaceTarget.Single(inspected.index))
                pickGalleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onReplaceFiles = {
                viewModel.preparePhotoReplace(PendingReplaceTarget.Single(inspected.index))
                openImageDocLauncher.launch(arrayOf("image/*"))
            },
            onReplaceChooser = { launchSystemChooserFor(inspected.index) },
            onApplySpec = { w, h, fmt, applyAll ->
                viewModel.applyManualSpec(inspected.index, w, h, fmt, applyAll)
            },
            onRevert = {
                viewModel.revertEntry(inspected.index)
                viewModel.closeInspector()
            },
        )
    }

    if (state.showRebootDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissRebootDialog() },
            title = { Text("Reboot Perangkat?") },
            text = { Text(state.rebootDialogMessage ?: "Reboot sekarang untuk menerapkan logo baru?") },
            confirmButton = {
                Button(onClick = { viewModel.confirmReboot() }) {
                    Text("Reboot")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRebootDialog() }) {
                    Text("Nanti")
                }
            },
        )
    }
}

@Composable
private fun LogoEntryCard(
    entry: LogoEntryMeta,
    thumbnail: Bitmap?,
    enabled: Boolean,
    onInspect: () -> Unit,
    onReplace: () -> Unit,
    onRevert: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = 1.dp,
            color = if (entry.isModified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onInspect),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Logo #${entry.index}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "#${entry.index}" +
                        (if (entry.isBootLogo) " · Boot Logo" else "") +
                        (if (entry.isModified) " · Diubah" else ""),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (entry.isModified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val spec = entry.spec
                Text(
                    text = if (spec != null) {
                        "${spec.width}×${spec.height} · ${spec.pixelFormat.shortLabel}"
                    } else {
                        "Ukuran belum terdeteksi (${formatLogoBytes(entry.rawByteSize.toLong())})"
                    },
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Zlib: ${formatLogoBytes(entry.compressedBytes.size.toLong())} · off=0x${entry.originalOffsetRel512.toString(16)}",
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalButton(
                    onClick = onReplace,
                    enabled = enabled && entry.spec != null,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Ganti", style = MaterialTheme.typography.labelMedium)
                }
                if (entry.isModified) {
                    IconButton(onClick = onRevert, enabled = enabled, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Restore,
                            contentDescription = "Kembalikan asli",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogoInspectorDialog(
    entry: LogoEntryMeta,
    preview: Bitmap?,
    candidates: List<ImageSpec>,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    onLoadFullRes: () -> Unit,
    onSavePng: () -> Unit,
    onReplaceGallery: () -> Unit,
    onReplaceFiles: () -> Unit,
    onReplaceChooser: () -> Unit,
    onApplySpec: (Int, Int, PixelFormat, Boolean) -> Unit,
    onRevert: () -> Unit,
) {
    var widthText by remember(entry.index, entry.spec) { mutableStateOf(entry.spec?.width?.toString().orEmpty()) }
    var heightText by remember(entry.index, entry.spec) { mutableStateOf(entry.spec?.height?.toString().orEmpty()) }
    var selectedFormat by remember(entry.index, entry.spec) {
        mutableStateOf(entry.spec?.pixelFormat ?: PixelFormat.BGRA)
    }
    var applyMatching by remember { mutableStateOf(false) }
    var scale by remember(entry.index) { mutableFloatStateOf(1f) }
    var offset by remember(entry.index) { mutableStateOf(Offset.Zero) }
    var showFullscreenZoom by remember(entry.index) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Logo #${entry.index}")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrev, enabled = hasPrev) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "Sebelumnya")
                    }
                    IconButton(onClick = onNext, enabled = hasNext) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Berikutnya")
                    }
                    if (entry.spec != null) {
                        IconButton(
                            onClick = {
                                onLoadFullRes()
                                scale = if (scale > 1.05f) 1f else 2f
                                if (scale == 1f) offset = Offset.Zero
                            },
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom full resolution")
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .pointerInput(entry.index) {
                            detectTapGestures(
                                onTap = {
                                    onLoadFullRes()
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                },
                                onDoubleTap = {
                                    onLoadFullRes()
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 3f
                                    }
                                },
                            )
                        }
                        .pointerInput(entry.index) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                if (nextScale > 1.05f) {
                                    onLoadFullRes()
                                    offset += pan
                                } else {
                                    offset = Offset.Zero
                                }
                                scale = nextScale
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "Preview #${entry.index}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                },
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1f×", scale),
                                fontFamily = Ax1MonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .clickable {
                                    onLoadFullRes()
                                    showFullscreenZoom = true
                                },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Buka zoom layar penuh",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(16.dp),
                            )
                        }
                    } else {
                        Text(
                            text = "Preview belum tersedia — atur dimensi manual.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = "Tap / double-tap / pinch untuk zoom · Zoom: ${String.format(Locale.US, "%.1f×", scale)}\n" +
                        "SHA-256: ${entry.rawSha256.take(24)}…\n" +
                        "Raw: ${entry.rawByteSize} B · Zlib: ${entry.compressedBytes.size} B (asli ${entry.originalCompressedSize} B)",
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalButton(
                        onClick = onReplaceGallery,
                        enabled = entry.spec != null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Galeri")
                    }
                    OutlinedButton(
                        onClick = onReplaceFiles,
                        enabled = entry.spec != null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("File")
                    }
                    OutlinedButton(
                        onClick = onReplaceChooser,
                        enabled = entry.spec != null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Chooser")
                    }
                }

                if (entry.spec != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSavePng, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ekspor PNG")
                        }
                        if (entry.isModified) {
                            OutlinedButton(onClick = onRevert, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Revert")
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Dimensi & Format Piksel",
                    style = MaterialTheme.typography.labelLarge,
                )

                if (candidates.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        candidates.take(6).forEach { cand ->
                            FilterChip(
                                selected = widthText == cand.width.toString() &&
                                    heightText == cand.height.toString() &&
                                    selectedFormat == cand.pixelFormat,
                                onClick = {
                                    widthText = cand.width.toString()
                                    heightText = cand.height.toString()
                                    selectedFormat = cand.pixelFormat
                                },
                                label = { Text("${cand.width}×${cand.height} ${cand.pixelFormat.shortLabel}") },
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter(Char::isDigit) },
                        label = { Text("Lebar") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter(Char::isDigit) },
                        label = { Text("Tinggi") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PixelFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt.shortLabel) },
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { applyMatching = !applyMatching },
                ) {
                    Checkbox(checked = applyMatching, onCheckedChange = { applyMatching = it })
                    Text(
                        text = "Terapkan ke semua entri berukuran sama",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Button(
                    onClick = {
                        val w = widthText.toIntOrNull()
                        val h = heightText.toIntOrNull()
                        if (w != null && h != null) {
                            onApplySpec(w, h, selectedFormat, applyMatching)
                        }
                    },
                    enabled = widthText.toIntOrNull() != null && heightText.toIntOrNull() != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Terapkan Spesifikasi")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        },
    )

    if (showFullscreenZoom && preview != null) {
        LogoFullscreenZoomDialog(
            title = "Logo #${entry.index}" + (entry.spec?.let { " · ${it.width}×${it.height}" }.orEmpty()),
            bitmap = preview,
            onDismiss = { showFullscreenZoom = false },
        )
    }
}

@Composable
private fun LogoFullscreenZoomDialog(
    title: String,
    bitmap: Bitmap,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap) {
                        detectTapGestures(
                            onTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            },
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 3.5f
                                }
                            },
                        )
                    }
                    .pointerInput(bitmap) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 6f)
                            if (nextScale > 1.05f) {
                                offset += pan
                            } else {
                                offset = Offset.Zero
                            }
                            scale = nextScale
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = "$title · ${String.format(Locale.US, "%.1f×", scale)}",
                        fontFamily = Ax1MonoFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup zoom",
                        tint = Color.White,
                    )
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            val next = (scale - 0.5f).coerceAtLeast(1f)
                            scale = next
                            if (next <= 1.05f) offset = Offset.Zero
                        },
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Perkecil", tint = Color.White)
                    }
                    TextButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                    ) {
                        Text("Reset", color = Color.White)
                    }
                    IconButton(
                        onClick = {
                            scale = (scale + 0.5f).coerceAtMost(6f)
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Perbesar", tint = Color.White)
                    }
                }
            }
        }
    }
}

