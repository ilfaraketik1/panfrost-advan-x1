package com.driver.ax1

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.driver.ax1.core.Ext4CompressionMode
import com.driver.ax1.core.PatchResult
import com.driver.ax1.core.Patcher
import com.driver.ax1.core.R54Patcher
import com.driver.ax1.core.RefreshPatcher
import com.driver.ax1.core.VendorPartitionDetector
import com.driver.ax1.core.VendorPartitionInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import com.driver.ax1.ui.Ax1DtbEditorScreen
import com.driver.ax1.ui.Ax1LogoEditorScreen
import com.driver.ax1.ui.Ax1MaterialPalette
import com.driver.ax1.ui.Ax1MaterialTheme
import com.driver.ax1.ui.Ax1MonoFamily
import com.driver.ax1.ui.Ax1ThemeMode
import com.driver.ax1.ui.Ax1ThemePreferences
import com.driver.ax1.ui.Ax1ThemePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class DriverPage { MESA, R54, OC_PANEL, LOGO, DTB }

private data class OcPreset(val label: String, val hz: IntArray)

private val OC_PRESETS_3 = listOf(
    OcPreset("60/90/120 (Stok)", intArrayOf(60, 90, 120)),
    OcPreset("60/120/144", intArrayOf(60, 120, 144)),
    OcPreset("90/120/144", intArrayOf(90, 120, 144)),
    OcPreset("60/120/165", intArrayOf(60, 120, 165)),
)

private val OC_PRESETS_4 = listOf(
    OcPreset("30/60/90/120", intArrayOf(60, 90, 120, 30)),
    OcPreset("30/60/120/144", intArrayOf(60, 120, 144, 30)),
    OcPreset("45/60/90/120", intArrayOf(60, 90, 120, 45)),
)

private val OC_PRESETS_5 = listOf(
    OcPreset("30/60/90/120/144", intArrayOf(60, 90, 120, 30, 144)),
    OcPreset("30/60/90/120/165", intArrayOf(60, 90, 120, 30, 165)),
    OcPreset("45/60/90/120/144", intArrayOf(60, 90, 120, 45, 144)),
)

private val EROFS_COMPRESSORS = listOf("none", "lz4", "lz4hc", "lzma", "deflate", "zstd")
private const val DEFAULT_MESA_OUTPUT = "vendor_advan_x1_mesa.img"
private const val DEFAULT_R54_OUTPUT = "vendor_advan_x1_r56p0.img"
private const val MESA_PAYLOAD_REPO_URL = "https://github.com/ilfaraketik1/mesa-advan-x1"
private const val R54_PAYLOAD_REPO_URL = "https://github.com/ilfaraketik1/r56p0-payload"
private const val PATCHER_REPO_URL = "https://github.com/ilfaraketik1/panfrost-advan-x1"
private const val THE_LOGO_REPO_URL = "https://github.com/Anomali1304/The_Logo"
private const val DTB_EDITOR_REPO_URL = "https://github.com/Anomali1304/DTB_Editor"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            var themePrefs by remember { mutableStateOf(Ax1ThemePrefs.load(context)) }
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themePrefs.mode) {
                Ax1ThemeMode.SYSTEM -> systemDark
                Ax1ThemeMode.DARK -> true
                Ax1ThemeMode.LIGHT -> false
            }
            Ax1MaterialTheme(
                palette = themePrefs.palette,
                darkTheme = effectiveDark,
                dynamicColor = themePrefs.dynamicColor,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        PatcherScreen(
                            themePrefs = themePrefs,
                            isDark = effectiveDark,
                            onUpdateThemePrefs = { updated ->
                                themePrefs = updated
                                Ax1ThemePrefs.save(context, updated)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PatcherScreen(
    themePrefs: Ax1ThemePreferences,
    isDark: Boolean,
    onUpdateThemePrefs: (Ax1ThemePreferences) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var activePage by remember { mutableStateOf(DriverPage.MESA) }
    var inputUri by remember { mutableStateOf<Uri?>(null) }
    var outputUri by remember { mutableStateOf<Uri?>(null) }
    var inputName by remember { mutableStateOf("") }
    var outputName by remember { mutableStateOf("") }
    var detectedPartition by remember { mutableStateOf<VendorPartitionInfo?>(null) }
    var detectingPartition by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val logLines = remember { mutableStateListOf<String>() }

    // Mesa options
    var loaderMode by remember { mutableStateOf(Patcher.LoaderMode.SIDE_BY_SIDE) }

    // R56p0 options
    var applyEglYuvProps by remember { mutableStateOf(true) }
    var applySelinuxRules by remember { mutableStateOf(true) }
    var verifyChecksums by remember { mutableStateOf(true) }
    var enforceStockMaliProps by remember { mutableStateOf(false) }
    var gpuSpoof by remember { mutableStateOf(R54Patcher.GpuSpoof.DEFAULT) }

    // OC Panel (vendor_boot) state
    var ocInputUri by remember { mutableStateOf<Uri?>(null) }
    var ocOutputUri by remember { mutableStateOf<Uri?>(null) }
    var ocInputName by remember { mutableStateOf("") }
    var ocOutputName by remember { mutableStateOf("") }
    var ocCtx by remember { mutableStateOf<RefreshPatcher.VendorBootContext?>(null) }
    var ocSlotMode by remember { mutableIntStateOf(3) }
    // Internal order matches RefreshPatcher.patch: [slot1, slot2, slot3, slot0, slot4]
    val ocSlots = remember { mutableStateListOf("60", "90", "120", "30", "144") }
    var ocBootMode by remember { mutableStateOf<Int?>(null) }
    var ocBootMenuOpen by remember { mutableStateOf(false) }
    val ocLogLines = remember { mutableStateListOf<String>() }

    // Shared EROFS / ext4 options
    var advancedOpen by remember { mutableStateOf(false) }
    var compressionAlgo by remember { mutableStateOf("lz4") }
    var compressionLevel by remember { mutableFloatStateOf(0f) }
    var legacyCompress by remember { mutableStateOf(true) }
    var ext4Mode by remember { mutableStateOf(Ext4CompressionMode.COMPACT) }
    var ext4MenuOpen by remember { mutableStateOf(false) }
    var utcInput by remember { mutableStateOf("") }
    var compressionMenuOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }

    val defaultOutputFilename = when (activePage) {
        DriverPage.MESA -> DEFAULT_MESA_OUTPUT
        DriverPage.R54 -> DEFAULT_R54_OUTPUT
        DriverPage.OC_PANEL -> buildOcOutputFilename(ocSlotMode, ocSlots, ocCtx)
        DriverPage.LOGO, DriverPage.DTB -> DEFAULT_MESA_OUTPUT
    }

    val pickInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        tryPersistPermission(context, data, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        inputUri = uri
        inputName = displayName(context, uri)
        detectedPartition = null
        detectingPartition = true
        logLines.add("Input dipilih: $inputName")
        activity.lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                VendorPartitionDetector.detectFromUri(context, uri)
            }
            if (inputUri == uri) {
                detectedPartition = info
                detectingPartition = false
                logLines.add("Partisi terdeteksi: ${info.summary()}")
                if (info.fs == "erofs" && info.hasCompression == false) {
                    logLines.add("INFO: stok EROFS tanpa kompresi — saat repack akan mengikuti stok ('none').")
                }
            }
        }
    }

    val pickOutputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        tryPersistPermission(context, data, uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        outputUri = uri
        outputName = displayName(context, uri)
        logLines.add("Output dipilih: $outputName")
    }

    val pickOcInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        tryPersistPermission(context, data, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val name = displayName(context, uri)
        ocInputUri = uri
        ocInputName = name
        ocCtx = null
        ocOutputUri = null
        ocLogLines.clear()
        ocLogLines.add("Membaca $name secara lokal di HP...")
        busy = true
        activity.lifecycleScope.launch {
            val analyzed = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Gagal membuka file vendor_boot.img.")
                    RefreshPatcher.analyze(bytes)
                }
            }
            busy = false
            analyzed.onSuccess { parsed ->
                ocCtx = parsed
                ocSlotMode = parsed.slotMode
                ocSlots[0] = parsed.cur[0].toString()
                ocSlots[1] = parsed.cur[1].toString()
                ocSlots[2] = parsed.cur[2].toString()
                ocSlots[3] = parsed.curFourHz.toString()
                ocSlots[4] = parsed.curFiveHz.toString()
                ocBootMode = null
                ocOutputName = buildOcOutputFilename(parsed.slotMode, ocSlots, parsed)
                ocLogLines.add("OK: header vendor_boot v4 Advan X1 terdeteksi (${parsed.img.size} byte)")
                ocLogLines.add(
                    "Modul panel: ${RefreshPatcher.KO_NAME} (kernel ${parsed.kernelLabel}, " +
                        "${parsed.koLen} byte, ${parsed.slotMode} slot)",
                )
                ocLogLines.add(
                    "Mode saat ini: ${parsed.orderedCurrentHz().joinToString(" / ")} Hz · " +
                        "Rentang Hz: ${parsed.profile.minHz}–${parsed.profile.maxHz} Hz · " +
                        "Footer AVB: ${if (parsed.hasAvbFooter) "ada" else "tidak ada"}",
                )
            }.onFailure { err ->
                ocLogLines.add("FAILED: ${err.message ?: "Gagal membaca vendor_boot.img."}")
            }
        }
    }

    val pickOcOutputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        tryPersistPermission(context, data, uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        ocOutputUri = uri
        ocOutputName = displayName(context, uri)
        ocLogLines.add("Output dipilih: $ocOutputName")
    }

    fun openInputFilePicker() {
        val openDoc = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            pickInputLauncher.launch(openDoc)
            return
        } catch (_: ActivityNotFoundException) {
            logLines.add("DocumentsUI tidak ditemukan, mencoba pemilih file alternatif...")
        } catch (e: Exception) {
            logLines.add("Gagal membuka ACTION_OPEN_DOCUMENT: ${e.message}")
        }

        val getContent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            pickInputLauncher.launch(Intent.createChooser(getContent, "Pilih vendor.img"))
        } catch (e: Exception) {
            logLines.add("ERROR: Tidak ada File Manager yang tersedia (${e.message}).")
        }
    }

    fun openOutputFilePicker() {
        val createDoc = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, defaultOutputFilename)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            pickOutputLauncher.launch(createDoc)
        } catch (_: ActivityNotFoundException) {
            outputUri = null
            outputName = ""
            logLines.add("DocumentsUI tidak tersedia — hasil akan otomatis disimpan ke folder Download.")
        } catch (e: Exception) {
            outputUri = null
            outputName = ""
            logLines.add("Gagal membuka Save As (${e.message}) — hasil otomatis ke folder Download.")
        }
    }

    fun openOcInputFilePicker() {
        val openDoc = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            pickOcInputLauncher.launch(openDoc)
            return
        } catch (_: ActivityNotFoundException) {
            ocLogLines.add("DocumentsUI tidak ditemukan, mencoba pemilih file alternatif...")
        } catch (e: Exception) {
            ocLogLines.add("Gagal membuka ACTION_OPEN_DOCUMENT: ${e.message}")
        }

        val getContent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            pickOcInputLauncher.launch(Intent.createChooser(getContent, "Pilih vendor_boot.img"))
        } catch (e: Exception) {
            ocLogLines.add("ERROR: Tidak ada File Manager yang tersedia (${e.message}).")
        }
    }

    fun openOcOutputFilePicker() {
        val suggested = buildOcOutputFilename(ocSlotMode, ocSlots, ocCtx)
        val createDoc = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, suggested)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            pickOcOutputLauncher.launch(createDoc)
        } catch (_: ActivityNotFoundException) {
            ocOutputUri = null
            ocOutputName = suggested
            ocLogLines.add("DocumentsUI tidak tersedia — hasil otomatis ke folder Download.")
        } catch (e: Exception) {
            ocOutputUri = null
            ocOutputName = suggested
            ocLogLines.add("Gagal membuka Save As (${e.message}) — hasil otomatis ke folder Download.")
        }
    }

    val scrollState = rememberScrollState()
    val tabScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = context.getString(R.string.title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "com.mine.AX1",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { settingsOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Pengaturan",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            // Page Switcher (5 integrated Material 3 tools)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(tabScrollState)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TabButton(
                        label = "Mesa Panfrost",
                        selected = activePage == DriverPage.MESA,
                        enabled = !busy,
                        onClick = { activePage = DriverPage.MESA },
                    )
                    TabButton(
                        label = "Mali r56p0",
                        selected = activePage == DriverPage.R54,
                        enabled = !busy,
                        onClick = { activePage = DriverPage.R54 },
                    )
                    TabButton(
                        label = "OC Panel",
                        selected = activePage == DriverPage.OC_PANEL,
                        enabled = !busy,
                        onClick = { activePage = DriverPage.OC_PANEL },
                    )
                    TabButton(
                        label = "Boot Logo",
                        selected = activePage == DriverPage.LOGO,
                        enabled = !busy,
                        onClick = { activePage = DriverPage.LOGO },
                    )
                    TabButton(
                        label = "DTB Editor",
                        selected = activePage == DriverPage.DTB,
                        enabled = !busy,
                        onClick = { activePage = DriverPage.DTB },
                    )
                }
            }
        }

        when (activePage) {
            DriverPage.LOGO -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Ax1LogoEditorScreen(onBusyChanged = { busy = it })
                }
            }
            DriverPage.DTB -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Ax1DtbEditorScreen(onBusyChanged = { busy = it })
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = context.getString(
                            when (activePage) {
                                DriverPage.MESA -> R.string.subtitle
                                DriverPage.R54 -> R.string.subtitle_r54
                                DriverPage.OC_PANEL -> R.string.subtitle_oc
                                else -> R.string.subtitle
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (activePage == DriverPage.OC_PANEL) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FileRow(
                        label = "Input vendor_boot.img (Advan X1 v4)",
                        value = ocInputName,
                        placeholder = "Ketuk untuk memilih vendor_boot.img",
                        buttonText = "Browse",
                        enabled = !busy,
                        onClick = { openOcInputFilePicker() },
                    )

                    val parsed = ocCtx
                    if (parsed != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Jumlah Slot Mode",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(
                                onClick = {
                                    ocSlotMode = parsed.slotMode
                                    ocSlots[0] = parsed.cur[0].toString()
                                    ocSlots[1] = parsed.cur[1].toString()
                                    ocSlots[2] = parsed.cur[2].toString()
                                    ocSlots[3] = parsed.curFourHz.toString()
                                    ocSlots[4] = parsed.curFiveHz.toString()
                                    ocBootMode = null
                                    ocOutputName = buildOcOutputFilename(parsed.slotMode, ocSlots, parsed)
                                    ocOutputUri = null
                                },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "Reset asli (${parsed.slotMode} slot)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            listOf(
                                3 to "3 Slot",
                                4 to "4 Slot",
                                5 to "5 Slot",
                            ).forEach { (modeVal, label) ->
                                TabButton(
                                    label = label,
                                    selected = ocSlotMode == modeVal,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        ocSlotMode = modeVal
                                        val selectedBoot = ocBootMode
                                        if (selectedBoot != null && selectedBoot >= modeVal) {
                                            ocBootMode = null
                                        }
                                        ocOutputName = buildOcOutputFilename(modeVal, ocSlots, parsed)
                                        ocOutputUri = null
                                    },
                                )
                            }
                        }

                        val slotEntries = when (ocSlotMode) {
                            5 -> listOf(
                                Triple(3, "Slot 0", "Tambahan (awal ${parsed.curFourHz} Hz)"),
                                Triple(0, "Slot 1", "Asli ${parsed.cur[0]} Hz (boot)"),
                                Triple(1, "Slot 2", "Asli ${parsed.cur[1]} Hz"),
                                Triple(2, "Slot 3", "Asli ${parsed.cur[2]} Hz"),
                                Triple(4, "Slot 4", "Tambahan (awal ${parsed.curFiveHz} Hz)"),
                            )
                            4 -> listOf(
                                Triple(3, "Slot 0", "Tambahan (awal ${parsed.curFourHz} Hz)"),
                                Triple(0, "Slot 1", "Asli ${parsed.cur[0]} Hz (boot)"),
                                Triple(1, "Slot 2", "Asli ${parsed.cur[1]} Hz"),
                                Triple(2, "Slot 3", "Asli ${parsed.cur[2]} Hz"),
                            )
                            else -> listOf(
                                Triple(0, "Slot 1", "Asli ${parsed.cur[0]} Hz (boot)"),
                                Triple(1, "Slot 2", "Asli ${parsed.cur[1]} Hz"),
                                Triple(2, "Slot 3", "Asli ${parsed.cur[2]} Hz"),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            slotEntries.forEach { (idx, title, subtitle) ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = subtitle,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedTextField(
                                                value = ocSlots[idx],
                                                onValueChange = { raw ->
                                                    var clean = raw.filter { it.isDigit() }.take(3)
                                                    val num = clean.toIntOrNull()
                                                    val maxHz = RefreshPatcher.maxHzFor(parsed)
                                                    if (num != null && num > maxHz) {
                                                        clean = maxHz.toString()
                                                    }
                                                    ocSlots[idx] = clean
                                                    ocOutputName = buildOcOutputFilename(ocSlotMode, ocSlots, parsed)
                                                    ocOutputUri = null
                                                },
                                                singleLine = true,
                                                enabled = !busy,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    textAlign = TextAlign.Center,
                                                ),
                                                modifier = Modifier.width(78.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Hz",
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val presets = when (ocSlotMode) {
                            5 -> OC_PRESETS_5
                            4 -> OC_PRESETS_4
                            else -> OC_PRESETS_3
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            presets.forEach { preset ->
                                FilterChip(
                                    selected = false,
                                    enabled = !busy,
                                    onClick = {
                                        for (i in preset.hz.indices) {
                                            ocSlots[i] = preset.hz[i].toString()
                                        }
                                        ocOutputName = buildOcOutputFilename(ocSlotMode, ocSlots, parsed)
                                        ocOutputUri = null
                                    },
                                    label = {
                                        Text(
                                            text = preset.label,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }

                        val selectedBootLabel = if (ocBootMode == null) {
                            "Otomatis (≥30 Hz, paling dekat 60)"
                        } else {
                            val match = slotEntries.firstOrNull { it.first == ocBootMode }
                            if (match != null) {
                                "${match.second} (${ocSlots[match.first].ifBlank { "—" }} Hz)"
                            } else {
                                "Otomatis (≥30 Hz, paling dekat 60)"
                            }
                        }

                        ExposedDropdownMenuBox(
                            expanded = ocBootMenuOpen,
                            onExpandedChange = { if (!busy) ocBootMenuOpen = !ocBootMenuOpen },
                        ) {
                            OutlinedTextField(
                                value = selectedBootLabel,
                                onValueChange = {},
                                readOnly = true,
                                enabled = !busy,
                                singleLine = true,
                                label = { Text("Mode boot (animasi boot)") },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = ocBootMenuOpen)
                                },
                                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !busy)
                                    .fillMaxWidth(),
                            )
                            DropdownMenu(
                                expanded = ocBootMenuOpen,
                                onDismissRequest = { ocBootMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Otomatis (≥30 Hz, paling dekat 60)") },
                                    onClick = {
                                        ocBootMode = null
                                        ocBootMenuOpen = false
                                    },
                                )
                                slotEntries.forEach { (idx, title, _) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("$title (${ocSlots[idx].ifBlank { "—" }} Hz)")
                                        },
                                        onClick = {
                                            ocBootMode = idx
                                            ocBootMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        val minHz = RefreshPatcher.minHzFor(parsed)
                        val maxHz = RefreshPatcher.maxHzFor(parsed)
                        val extra618Note = if (parsed.isKernel618 && ocSlotMode == 5) {
                            "Untuk kernel 6.18 mode 5 slot: Slot 3 fisik harus lebih tinggi dari Slot 1 & Slot 2 fisik, " +
                                "dan Slot 4 tambahan (tertinggi) harus di atas Slot 3 fisik. "
                        } else {
                            ""
                        }
                        Text(
                            text = "Semua angka harus berbeda ($minHz–$maxHz Hz · kernel ${parsed.kernelLabel}). " +
                                "Mode boot dipilih terpisah di atas, jadi Slot 1 boleh diset ke Hz rendah tanpa membuat " +
                                "animasi boot patah-patah. $extra618Note" +
                                "Di atas ±120 Hz, clock, PLL, dan data rate DSI dinaikkan (overclock). " +
                                "Simpan backup vendor_boot.img asli.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        FileRow(
                            label = "Output vendor_boot.img",
                            value = ocOutputName,
                            placeholder = "Otomatis ke Download/${buildOcOutputFilename(ocSlotMode, ocSlots, parsed)}",
                            buttonText = "Save as",
                            enabled = !busy,
                            onClick = { openOcOutputFilePicker() },
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val parsed = ocCtx
                    if (parsed == null) {
                        ocLogLines.add("Pilih file input vendor_boot.img terlebih dahulu.")
                        return@Button
                    }
                    val minHz = RefreshPatcher.minHzFor(parsed)
                    val maxHz = RefreshPatcher.maxHzFor(parsed)
                    val hz = IntArray(ocSlotMode) { i -> ocSlots[i].toIntOrNull() ?: 0 }
                    if (hz.any { it < minHz || it > maxHz }) {
                        ocLogLines.add(
                            "FAILED: Semua slot kernel ${parsed.kernelLabel} harus bilangan bulat antara $minHz–$maxHz Hz.",
                        )
                        return@Button
                    }
                    if (hz.toSet().size != hz.size) {
                        ocLogLines.add("FAILED: Semua angka refresh rate harus berbeda satu sama lain.")
                        return@Button
                    }

                    val targetName = ocOutputName.trim()
                        .ifBlank { buildOcOutputFilename(ocSlotMode, ocSlots, parsed) }
                        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val orderedDisplay = when (ocSlotMode) {
                        5 -> listOf(hz[3], hz[0], hz[1], hz[2], hz[4])
                        4 -> listOf(hz[3], hz[0], hz[1], hz[2])
                        else -> listOf(hz[0], hz[1], hz[2])
                    }
                    busy = true
                    ocLogLines.clear()
                    ocLogLines.add("target: Advan X1 panel ICNL9922 (BOE678) · kernel ${parsed.kernelLabel} · $ocSlotMode slot")
                    ocLogLines.add(
                        "mode asli: ${parsed.orderedCurrentHz().joinToString(" / ")} Hz (${parsed.slotMode} slot) " +
                            "-> target: ${orderedDisplay.joinToString(" / ")} Hz ($ocSlotMode slot)",
                    )

                    activity.lifecycleScope.launch {
                        val targetOutput = ocOutputUri ?: withContext(Dispatchers.IO) {
                            createDefaultDownloadOutput(context, targetName)
                        }
                        if (targetOutput == null) {
                            busy = false
                            ocLogLines.add("FAILED: Tidak bisa membuat file output di folder Download.")
                            return@launch
                        }
                        val savedLabel = if (ocOutputUri != null) targetName else "Download/$targetName"

                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val res = RefreshPatcher.patch(parsed, hz, ocBootMode) { line ->
                                    activity.runOnUiThread { ocLogLines.add(line) }
                                }
                                context.contentResolver.openOutputStream(targetOutput, "wt")?.use { out ->
                                    out.write(res.out)
                                    out.flush()
                                } ?: throw IllegalStateException("Gagal menulis file output.")
                                res
                            }
                        }

                        busy = false
                        result.onSuccess { res ->
                            ocLogLines.add("")
                            ocLogLines.add("SELESAI — Mode baru (kernel ${res.kernelLabel}): ${res.orderedHz.joinToString(" / ")} Hz")
                            for (v in res.info) {
                                val warn = if (v.vfp > 4095) " (peringatan: VFP > 4095)" else ""
                                ocLogLines.add("  ${v.slotLabel}: ${v.hz} Hz | VFP ${v.vfp} | clock mode ${v.clock} kHz$warn")
                            }
                            val dr = res.info.first().dr
                            val drNote = if (res.factor > 1.0) " → dinaikkan di semua slot" else " (bawaan stok)"
                            ocLogLines.add("  Data rate DSI: $dr Mbps (PLL ${Math.round(dr / 2.0)})$drNote")
                            ocLogLines.add("  Mode boot aktif: ${res.bootHz} Hz (${res.bootSlotLabel} → Slot 1 fisik)")
                            ocLogLines.add("Disimpan ke: $savedLabel (${res.out.size} byte)")
                            ocLogLines.add("Flash via fastboot: fastboot flash vendor_boot $targetName")
                        }.onFailure { err ->
                            ocLogLines.add("")
                            ocLogLines.add("FAILED: ${err.message ?: "Patch vendor_boot gagal."}")
                        }
                    }
                },
                enabled = !busy && ocCtx != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.surface,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Text(
                    text = if (busy) {
                        context.getString(R.string.patching)
                    } else {
                        context.getString(R.string.patch_oc)
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Box(modifier = Modifier.height(6.dp)) {
                if (busy) {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            LogPanel(
                logLines = ocLogLines,
                placeholder = "Log proses OC panel (vendor_boot) akan muncul di sini.",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
            )
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FileRow(
                        label = if (activePage == DriverPage.MESA) {
                            "Input vendor.img (stok Advan X1)"
                        } else {
                            "Input vendor.img (stok Advan X1 r38p1)"
                        },
                        value = inputName,
                        placeholder = "Ketuk untuk memilih vendor.img",
                        buttonText = "Browse",
                        enabled = !busy,
                        onClick = { openInputFilePicker() },
                    )
                    if (detectingPartition || detectedPartition != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                val info = detectedPartition
                                val badgeText = if (detectingPartition) "CEK..." else (info?.shortBadge() ?: "—")
                                val detailText = if (detectingPartition) {
                                    "Memeriksa tipe partisi vendor.img..."
                                } else {
                                    info?.summary() ?: ""
                                }
                                val isSupported = info?.isSupported == true
                                Surface(
                                    color = if (detectingPartition || isSupported) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (detectingPartition || isSupported) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    FileRow(
                        label = "Output vendor.img",
                        value = outputName,
                        placeholder = "Otomatis ke Download/$defaultOutputFilename",
                        buttonText = "Save as",
                        enabled = !busy,
                        onClick = { openOutputFilePicker() },
                    )

                    if (activePage == DriverPage.MESA) {
                        Text(
                            text = "Mode loader grafis (vendor/build.prop)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Patcher.LoaderMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = loaderMode == mode,
                                    enabled = !busy,
                                    onClick = { loaderMode = mode },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                )
                            }
                        }
                        Text(
                            text = loaderMode.desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "HWUI otomatis memakai SkiaGL (ro.hwui.use_vulkan=false, debug.hwui.renderer=skiagl) agar tidak crash.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "Opsi patch r56p0 vc31",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OptionCheckbox(
                            label = "Tambahkan platform, 12 YUV bucket & GPU profiler (34 prop)",
                            checked = applyEglYuvProps,
                            enabled = !busy,
                            onCheckedChange = { applyEglYuvProps = it },
                        )
                        OptionCheckbox(
                            label = "Tambahkan aturan SELinux file_contexts.add & label exact-path",
                            checked = applySelinuxRules,
                            enabled = !busy,
                            onCheckedChange = { applySelinuxRules = it },
                        )
                        OptionCheckbox(
                            label = "Verifikasi SHA-256 seluruh 26 file payload",
                            checked = verifyChecksums,
                            enabled = !busy,
                            onCheckedChange = { verifyChecksums = it },
                        )
                        OptionCheckbox(
                            label = "Pastikan properti loader stok Mali (meow / mali)",
                            checked = enforceStockMaliProps,
                            enabled = !busy,
                            onCheckedChange = { enforceStockMaliProps = it },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "Mode Spoof GPU (libGLES_mali.so r56p0)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            R54Patcher.GpuSpoof.entries.forEach { mode ->
                                FilterChip(
                                    selected = gpuSpoof == mode,
                                    enabled = !busy,
                                    onClick = { gpuSpoof = mode },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                )
                            }
                        }
                        Text(
                            text = gpuSpoof.desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Hanya mengubah string nama GPU dan metadata header ELF di libGLES_mali.so r56p0-19eac0 (terverifikasi SHA-256).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            val partitionFs = detectedPartition?.fs
            val advancedLabel = when (partitionFs) {
                "erofs" -> "Opsi repack image lanjutan (EROFS)"
                "ext4" -> "Opsi repack image lanjutan (ext4)"
                else -> "Opsi repack image lanjutan"
            }

            TextButton(
                onClick = { advancedOpen = !advancedOpen },
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = (if (advancedOpen) "▾ " else "▸ ") + advancedLabel,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            AnimatedVisibility(visible = advancedOpen) {
                val showExt4Options = partitionFs == "ext4"
                val showErofsOptions = partitionFs == "erofs" ||
                    (partitionFs == "ext4" && ext4Mode == Ext4CompressionMode.TO_EROFS)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (partitionFs == null || (partitionFs != "erofs" && partitionFs != "ext4")) {
                            Text(
                                text = when {
                                    detectingPartition -> "Sedang mengecek tipe partisi vendor.img..."
                                    partitionFs == "sparse" -> "Partisi bertipe Android sparse. Konversi ke raw EROFS/ext4 terlebih dahulu agar opsi kompresi sesuai."
                                    partitionFs == "unknown" -> "Tipe partisi tidak dikenal. Hanya EROFS raw dan ext4 raw yang didukung."
                                    partitionFs == "error" -> detectedPartition?.errorMessage ?: "Gagal membaca header partisi vendor.img."
                                    else -> "Pilih file input vendor.img terlebih dahulu agar opsi kompresi otomatis menyesuaikan tipe partisi (EROFS / ext4)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (showExt4Options) {
                            ExposedDropdownMenuBox(
                                expanded = ext4MenuOpen,
                                onExpandedChange = { if (!busy) ext4MenuOpen = !ext4MenuOpen },
                            ) {
                                OutlinedTextField(
                                    value = ext4Mode.label,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = !busy,
                                    label = { Text("Kompresi / Mode output ext4") },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = ext4MenuOpen)
                                    },
                                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !busy)
                                        .fillMaxWidth(),
                                )
                                DropdownMenu(
                                    expanded = ext4MenuOpen,
                                    onDismissRequest = { ext4MenuOpen = false },
                                ) {
                                    Ext4CompressionMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text(mode.label) },
                                            onClick = {
                                                ext4Mode = mode
                                                ext4MenuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                            Text(
                                text = ext4Mode.desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (ext4Mode == Ext4CompressionMode.TO_EROFS) {
                                Text(
                                    text = "Konversi ext4 → EROFS akan memakai pilihan Kompresi EROFS di bawah. Pastikan kernel & fstab mendukung EROFS.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }

                        if (showErofsOptions) {
                            ExposedDropdownMenuBox(
                                expanded = compressionMenuOpen,
                                onExpandedChange = { if (!busy) compressionMenuOpen = !compressionMenuOpen },
                            ) {
                                OutlinedTextField(
                                    value = compressionAlgo,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = !busy,
                                    label = { Text("Kompresi EROFS") },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = compressionMenuOpen)
                                    },
                                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !busy)
                                        .fillMaxWidth(),
                                )
                                DropdownMenu(
                                    expanded = compressionMenuOpen,
                                    onDismissRequest = { compressionMenuOpen = false },
                                ) {
                                    EROFS_COMPRESSORS.forEach { algo ->
                                        DropdownMenuItem(
                                            text = { Text(if (algo == "none") "none (tanpa kompresi)" else algo) },
                                            onClick = {
                                                compressionAlgo = algo
                                                if (algo == "none" || algo == "lz4") {
                                                    compressionLevel = 0f
                                                } else if (algo == "lz4hc" && compressionLevel == 0f) {
                                                    compressionLevel = 9f
                                                }
                                                compressionMenuOpen = false
                                            },
                                        )
                                    }
                                }
                            }

                            val levelEnabled = compressionAlgo != "none" && compressionAlgo != "lz4"
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Level",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = compressionLevel.toInt().toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                Slider(
                                    value = compressionLevel,
                                    onValueChange = { compressionLevel = it },
                                    enabled = !busy && levelEnabled,
                                    valueRange = 0f..9f,
                                    steps = 8,
                                )
                                Text(
                                    text = when (compressionAlgo) {
                                        "none" -> "Tanpa kompresi — ukuran image lebih besar"
                                        "lz4" -> "lz4 tidak memakai level; aman untuk kernel 5.10"
                                        else -> "0 = default mkfs.erofs, 9 = kompresi maksimal"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            OptionCheckbox(
                                label = "Mode kompatibel kernel 5.10 (-Elegacy-compress)",
                                checked = compressionAlgo != "none" && legacyCompress,
                                enabled = !busy && compressionAlgo != "none",
                                onCheckedChange = { legacyCompress = it },
                            )
                        }

                        if (showExt4Options || showErofsOptions) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = utcInput,
                                onValueChange = { utcInput = it.filter { c -> c.isDigit() } },
                                label = { Text("Fixed UTC timestamp") },
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    utcInput = (System.currentTimeMillis() / 1000).toString()
                                },
                            ) { Text("Now") }
                        }
                        if (showExt4Options) {
                            Text(
                                text = "ext4 tidak memiliki kompresi blok bawaan seperti lz4/zstd; mode 'compact' otomatis menjalankan tune2fs -m 0, e2fsck -f, dan resize2fs -M agar ukuran raw minimum.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (showErofsOptions) {
                            Text(
                                text = "Opsi di atas menyesuaikan partisi EROFS. Jika stok EROFS tanpa kompresi, mkfs.erofs otomatis memakai 'none'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val inUri = inputUri
                    if (inUri == null) {
                        logLines.add("Pilih file input vendor.img terlebih dahulu.")
                        return@Button
                    }
                    val ts = utcInput.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
                    val lvl = if (compressionAlgo == "none" || compressionAlgo == "lz4") {
                        null
                    } else {
                        compressionLevel.toInt().let { if (it == 0) null else it }
                    }
                    val targetName = defaultOutputFilename
                    busy = true
                    logLines.clear()
                    activity.lifecycleScope.launch {
                        val targetOutput = outputUri ?: withContext(Dispatchers.IO) {
                            createDefaultDownloadOutput(context, targetName)
                        }
                        if (targetOutput == null) {
                            busy = false
                            logLines.add("FAILED: Tidak bisa membuat file output di folder Download.")
                            return@launch
                        }
                        val savedLabel = if (outputUri != null) {
                            outputName.ifBlank { targetName }
                        } else {
                            "Download/$targetName"
                        }

                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                if (activePage == DriverPage.MESA) {
                                    val pack = Patcher.PackOptions(
                                        erofsCompression = compressionAlgo,
                                        erofsLevel = lvl,
                                        legacyCompress = legacyCompress,
                                        timestamp = ts,
                                        loaderMode = loaderMode,
                                        forceHwuiSkiagl = true,
                                        ext4Mode = ext4Mode,
                                    )
                                    Patcher(context).run(inUri, targetOutput, pack) { line ->
                                        activity.runOnUiThread { logLines.add(line) }
                                    }
                                } else {
                                    val opts = R54Patcher.Options(
                                        erofsCompression = compressionAlgo,
                                        erofsLevel = lvl,
                                        legacyCompress = legacyCompress,
                                        timestamp = ts,
                                        applySelinuxRules = applySelinuxRules,
                                        applyEglYuvProps = applyEglYuvProps,
                                        verifyChecksums = verifyChecksums,
                                        enforceStockMaliProps = enforceStockMaliProps,
                                        gpuSpoof = gpuSpoof,
                                        ext4Mode = ext4Mode,
                                    )
                                    R54Patcher(context).run(inUri, targetOutput, opts) { line ->
                                        activity.runOnUiThread { logLines.add(line) }
                                    }
                                }
                            }
                        }
                        busy = false
                        result.onSuccess { meta: PatchResult ->
                            val actualFileName = outputName.ifBlank { targetName }
                            val diffBytes = meta.outputSize - meta.inputSize
                            val diffPct = if (meta.inputSize > 0L) (diffBytes * 100L / meta.inputSize) else 0L
                            val diffLabel = when {
                                diffBytes < 0L -> "hemat ${-diffPct}%"
                                diffBytes > 0L -> "+$diffPct%"
                                else -> "0%"
                            }
                            logLines.add("")
                            logLines.add(
                                "SELESAI [${meta.outputFormat.uppercase()}] — ${meta.outputSize} byte ($diffLabel vs input) disimpan ke $savedLabel " +
                                    "(${meta.overlaidCount} lib64, ${meta.seLinuxEntriesAdded} SELinux, " +
                                    "mode ${meta.loaderMode}).",
                            )
                            logLines.add(
                                "Flash via fastboot: fastboot flash vendor $actualFileName",
                            )
                            if (meta.outputFormat == "ext4-sparse") {
                                logLines.add(
                                    "Catatan: output berformat Android sparse (khusus fastboot flash vendor).",
                                )
                            } else if (meta.outputFormat == "ext4→erofs") {
                                logLines.add(
                                    "Catatan: output dikonversi ke EROFS — pastikan kernel & fstab mendukung EROFS.",
                                )
                            } else {
                                logLines.add(
                                    "Via recovery: pilih vendor hasil patch ($actualFileName) lalu centang bagian vendor img.",
                                )
                            }
                            logLines.add(
                                "Catatan: pastikan bootloader unlocked dan vbmeta verity nonaktif.",
                            )
                        }.onFailure { e ->
                            logLines.add("")
                            logLines.add("FAILED: ${e.message}")
                        }
                    }
                },
                enabled = !busy && inputUri != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.surface,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Text(
                    text = if (busy) {
                        context.getString(R.string.patching)
                    } else {
                        context.getString(if (activePage == DriverPage.MESA) R.string.patch else R.string.patch_r54)
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Box(modifier = Modifier.height(6.dp)) {
                if (busy) {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            LogPanel(
                logLines = logLines,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
            )
        }
            }
        }
        }
    }

    if (settingsOpen) {
        SettingsDialog(
            themePrefs = themePrefs,
            isDark = isDark,
            onUpdateThemePrefs = onUpdateThemePrefs,
            onDismiss = { settingsOpen = false },
        )
    }

    LaunchedEffect(Unit) {
        Patcher(context).preparePayloadAsync()
        R54Patcher(context).preparePayloadAsync()
    }
}

@Composable
private fun TabButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
        ) {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun OptionCheckbox(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.padding(end = 2.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FileRow(
    label: String,
    value: String,
    placeholder: String,
    buttonText: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    placeholder = { Text(placeholder) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(enabled = enabled, onClick = onClick),
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(buttonText)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(
    themePrefs: Ax1ThemePreferences,
    isDark: Boolean,
    onUpdateThemePrefs: (Ax1ThemePreferences) -> Unit,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Mode Tampilan",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Ax1ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themePrefs.mode == mode,
                            onClick = { onUpdateThemePrefs(themePrefs.copy(mode = mode)) },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Material You (Dynamic Color)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = "Ikuti warna wallpaper sistem",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = themePrefs.dynamicColor,
                            onCheckedChange = { enabled ->
                                onUpdateThemePrefs(themePrefs.copy(dynamicColor = enabled))
                            },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tema Material 3",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Ax1MaterialPalette.entries.forEach { palette ->
                            val selected = !themePrefs.dynamicColor && themePrefs.palette == palette
                            val swatch = if (isDark) palette.swatchDark else palette.swatchLight
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.clickable {
                                    onUpdateThemePrefs(
                                        themePrefs.copy(palette = palette, dynamicColor = false),
                                    )
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(swatch),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = if (isDark) Color(0xFF0E0E10) else Color.White,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = palette.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Peringatan Advan X1",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Partisi /vendor Advan X1 stok bertipe EROFS read-only (0 KB kosong). " +
                                "APK my X1 (com.mine.AX1) mendukung patch file vendor.img berformat EROFS raw maupun ext4 raw — " +
                                "tidak melakukan flashing otomatis. Selalu simpan backup vendor.img dan " +
                                "vbmeta.img stok sebelum flashing dengan fastboot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Tautan & Kredit",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        SettingsLinkRow(
                            label = "Pembuat",
                            linkText = "ilfaraketik1",
                            onClick = { uriHandler.openUri(PATCHER_REPO_URL) },
                        )
                        SettingsLinkRow(
                            label = "Payload Mesa",
                            linkText = "mesa-advan-x1",
                            onClick = { uriHandler.openUri(MESA_PAYLOAD_REPO_URL) },
                        )
                        SettingsLinkRow(
                            label = "Payload r56p0",
                            linkText = "r56p0-payload",
                            onClick = { uriHandler.openUri(R54_PAYLOAD_REPO_URL) },
                        )
                        SettingsLinkRow(
                            label = "Boot Logo Editor",
                            linkText = "Anomali1304/The_Logo",
                            onClick = { uriHandler.openUri(THE_LOGO_REPO_URL) },
                        )
                        SettingsLinkRow(
                            label = "DTB Editor",
                            linkText = "Anomali1304/DTB_Editor",
                            onClick = { uriHandler.openUri(DTB_EDITOR_REPO_URL) },
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 2.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Special Thanks",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Terima kasih atas kontribusi dan bantuannya untuk Advan X1.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        CreditPersonRow(handle = "@jesterface12", name = "jester")
                        CreditPersonRow(handle = "@ImNotFatherDwag", name = "Langit")
                        CreditPersonRow(handle = "@Anomali1304", name = "Iya, ada apa?")
                        Text(
                            text = "Tool Boot Logo & DTB Cluster: @Anomali1304 (Iya, ada apa?)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        },
    )
}

@Composable
private fun SettingsLinkRow(
    label: String,
    linkText: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = linkText,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CreditPersonRow(
    handle: String,
    name: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = handle,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun LogPanel(
    logLines: SnapshotStateList<String>,
    placeholder: String = "Log proses patch akan muncul di sini.",
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(logLines.size) {
        if (logLines.isNotEmpty()) {
            listState.scrollToItem(logLines.size - 1)
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier,
    ) {
        if (logLines.isEmpty()) {
            Text(
                text = placeholder,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
            ) {
                items(logLines) { line ->
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun tryPersistPermission(context: Context, intent: Intent, uri: Uri, flag: Int) {
    if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, flag)
        } catch (_: SecurityException) {
        }
    }
}

private fun createDefaultDownloadOutput(context: Context, filename: String): Uri? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            dir.mkdirs()
            Uri.fromFile(File(dir, filename))
        }
    } catch (_: Exception) {
        null
    }
}

private fun displayName(context: Context, uri: Uri): String {
    return try {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val nameIdx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (it.moveToFirst() && nameIdx >= 0) it.getString(nameIdx) else uri.toString()
        } ?: uri.toString()
    } catch (_: Exception) {
        uri.toString()
    }
}

private fun buildOcOutputFilename(
    mode: Int,
    slots: List<String>,
    ctx: RefreshPatcher.VendorBootContext? = null,
): String {
    val minHz = RefreshPatcher.minHzFor(ctx)
    val maxHz = RefreshPatcher.maxHzFor(ctx)
    val prefix = if (ctx?.isKernel618 == true) "vendor_boot_advanx1_6_18" else "vendor_boot_advanx1"
    val ordered = when (mode) {
        5 -> listOf(slots[3], slots[0], slots[1], slots[2], slots[4])
        4 -> listOf(slots[3], slots[0], slots[1], slots[2])
        else -> listOf(slots[0], slots[1], slots[2])
    }
    val nums = ordered.map { it.toIntOrNull() }
    return if (nums.all { it != null && it in minHz..maxHz }) {
        "${prefix}_${nums.joinToString("-")}hz.img"
    } else {
        "${prefix}_oc.img"
    }
}
