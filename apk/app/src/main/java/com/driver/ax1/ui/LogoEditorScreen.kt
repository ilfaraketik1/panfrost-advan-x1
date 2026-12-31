package com.driver.ax1.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Verified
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.LogoEntryMeta
import com.splash.logo.codec.PixelFormat
import com.splash.logo.ui.GalleryFilter
import com.splash.logo.ui.LogoEditorViewModel
import com.splash.logo.ui.PendingReplaceTarget
import com.splash.logo.ui.UiEvent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Ax1LogoEditorScreen(
    onBusyChanged: (Boolean) -> Unit = {},
    viewModel: LogoEditorViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs = remember { mutableStateListOf<String>() }
    val scrollState = rememberScrollState()
    val logListState = rememberLazyListState()
    var showRootPanel by remember { mutableStateOf(false) }

    LaunchedEffect(state.isBusy) {
        onBusyChanged(state.isBusy)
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
    val filteredEntries = remember(state.editableEntries, state.selectedFilter) {
        when (state.selectedFilter) {
            GalleryFilter.ALL -> state.editableEntries
            GalleryFilter.MODIFIED -> state.editableEntries.filter { it.isModified }
            GalleryFilter.UNRESOLVED -> state.editableEntries.filter { it.spec == null }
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
            text = "Edit, ganti gambar, ekspor PNG, dan rebuild logo.img MediaTek (magic 0x58881688) langsung di perangkat.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Input & build controls card (unified AX1 DRIVER M3 style)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${state.editableEntries.size} gambar · ${state.modifiedCount} diubah · ${container.originalFileSize / 1024} KB",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = Ax1MonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

                    // Fit mode selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Mode Skala Gambar",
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
                            text = "Pangkas padding akhir ke kelipatan 512 byte (hemat ukuran)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Optional root partition actions
                val rootEnv = state.rootEnv
                if (rootEnv != null && rootEnv.isRooted && rootEnv.partitions.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRootPanel = !showRootPanel }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Akses Partisi Root (${rootEnv.partitions.size} partisi)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (showRootPanel) "Sembunyikan" else "Tampilkan",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (showRootPanel) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rootEnv.partitions.forEachIndexed { idx, part ->
                                    FilterChip(
                                        selected = state.selectedPartitionIndex == idx,
                                        onClick = { viewModel.selectPartition(idx) },
                                        label = {
                                            Text(part.slot.label + if (part.isActiveSlot) " *" else "")
                                        },
                                    )
                                }
                            }
                            val selectedPart = rootEnv.partitions.getOrNull(state.selectedPartitionIndex)
                            if (selectedPart != null) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = { viewModel.loadFromPartition(selectedPart) },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Baca dari Partisi")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.backupPartition(selectedPart) },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Backup")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.prepareFlashFile(listOf(selectedPart))
                                            pickFlashFileLauncher.launch(arrayOf("*/*"))
                                        },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Flash File")
                                    }
                                    if (rootEnv.latestBackup != null) {
                                        TextButton(
                                            onClick = { viewModel.restoreBackup() },
                                            enabled = !state.isBusy,
                                        ) {
                                            Text("Restore Backup")
                                        }
                                        TextButton(
                                            onClick = { viewModel.exportLatestBackup() },
                                            enabled = !state.isBusy,
                                        ) {
                                            Text("Ekspor Backup")
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.refreshRootEnvironment() },
                                        enabled = !state.isBusy,
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Segarkan root")
                                    }
                                }
                            }
                        }
                    }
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
            // Filter bar
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GalleryFilter.entries.forEach { filter ->
                    val label = when (filter) {
                        GalleryFilter.ALL -> "Semua (${state.editableEntries.size})"
                        GalleryFilter.MODIFIED -> "Diubah (${state.modifiedCount})"
                        GalleryFilter.UNRESOLVED -> "Perlu Ukuran (${state.unresolvedCount})"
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
            }

            // Image entries list (single-elevation M3 cards)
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
                            onReplace = {
                                viewModel.preparePhotoReplace(PendingReplaceTarget.Single(entry.index))
                                pickGalleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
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

    // Inspector modal styled with AX1 DRIVER Material 3
    val inspected = state.inspectedEntry
    if (inspected != null) {
        LogoInspectorDialog(
            entry = inspected,
            preview = state.inspectedFullBitmap ?: state.thumbnails[inspected.index],
            candidates = state.inspectedCandidates,
            onDismiss = { viewModel.closeInspector() },
            onSavePng = { viewModel.saveExtractedImage() },
            onReplaceGallery = {
                viewModel.preparePhotoReplace(PendingReplaceTarget.Single(inspected.index))
                pickGalleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onReplaceFiles = {
                viewModel.preparePhotoReplace(PendingReplaceTarget.Single(inspected.index))
                val openDocIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val pickIntent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
                    type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    val chooser = Intent.createChooser(openDocIntent, "Pilih Gambar").apply {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(pickIntent))
                    }
                    imageChooserLauncher.launch(chooser)
                } catch (_: ActivityNotFoundException) {
                    openImageDocLauncher.launch(arrayOf("image/*"))
                }
            },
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
    thumbnail: android.graphics.Bitmap?,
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
                        "Ukuran belum terdeteksi (${entry.rawByteSize} B)"
                    },
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Zlib: ${entry.compressedBytes.size} B · Raw: ${entry.rawByteSize} B",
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
    preview: android.graphics.Bitmap?,
    candidates: List<com.splash.logo.codec.ImageSpec>,
    onDismiss: () -> Unit,
    onSavePng: () -> Unit,
    onReplaceGallery: () -> Unit,
    onReplaceFiles: () -> Unit,
    onApplySpec: (Int, Int, PixelFormat, Boolean) -> Unit,
    onRevert: () -> Unit,
) {
    var widthText by remember(entry.index, entry.spec) { mutableStateOf(entry.spec?.width?.toString().orEmpty()) }
    var heightText by remember(entry.index, entry.spec) { mutableStateOf(entry.spec?.height?.toString().orEmpty()) }
    var selectedFormat by remember(entry.index, entry.spec) {
        mutableStateOf(entry.spec?.pixelFormat ?: PixelFormat.BGRA)
    }
    var applyMatching by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Inspeksi Logo #${entry.index}")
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
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "Preview #${entry.index}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "Preview belum tersedia — atur dimensi manual.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = "SHA-256: ${entry.rawSha256.take(16)}… · Raw ${entry.rawByteSize} B · Zlib ${entry.compressedBytes.size} B",
                    fontFamily = Ax1MonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onReplaceGallery,
                        enabled = entry.spec != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Galeri")
                    }
                    OutlinedButton(
                        onClick = onReplaceFiles,
                        enabled = entry.spec != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("File")
                    }
                }

                if (entry.spec != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSavePng, modifier = Modifier.weight(1f)) {
                            Text("Ekspor PNG")
                        }
                        if (entry.isModified) {
                            OutlinedButton(onClick = onRevert, modifier = Modifier.weight(1f)) {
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
                        candidates.take(4).forEach { cand ->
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
}
