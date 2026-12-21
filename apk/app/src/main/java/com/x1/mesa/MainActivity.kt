package com.x1.mesa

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.x1.mesa.core.PatchResult
import com.x1.mesa.core.Patcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF0E0E10),
    secondary = Color(0xFFE6E6EA),
    onSecondary = Color(0xFF0E0E10),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF17171A),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1C1C20),
    onSurfaceVariant = Color(0xFF8A8A91),
    outline = Color(0xFF2A2A2F),
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF111114),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF1D1D1F),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111114),
    surface = Color(0xFFF6F6F7),
    onSurface = Color(0xFF111114),
    surfaceVariant = Color(0xFFEAEAEE),
    onSurfaceVariant = Color(0xFF6B6B73),
    outline = Color(0xFFDCDCE0),
)

private val EROFS_COMPRESSORS = listOf("lz4", "lz4hc", "lzma", "deflate", "zstd")
private const val DEFAULT_OUTPUT_FILENAME = "vendor_advan_x1_mesa.img"
private const val PAYLOAD_REPO_URL = "https://github.com/ilfaraketik1/mesa-advan-x1"
private const val PATCHER_REPO_URL = "https://github.com/ilfaraketik1/panfrost-advan-x1"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var darkTheme by remember { mutableStateOf<Boolean?>(null) }
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = darkTheme ?: systemDark
            MaterialTheme(colorScheme = if (effectiveDark) DarkPalette else LightPalette) {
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
                            isDark = effectiveDark,
                            onToggleTheme = { darkTheme = !effectiveDark },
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
    isDark: Boolean,
    onToggleTheme: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    var inputUri by remember { mutableStateOf<Uri?>(null) }
    var outputUri by remember { mutableStateOf<Uri?>(null) }
    var inputName by remember { mutableStateOf("") }
    var outputName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val logLines = remember { mutableStateListOf<String>() }

    var loaderMode by remember { mutableStateOf(Patcher.LoaderMode.SIDE_BY_SIDE) }
    var advancedOpen by remember { mutableStateOf(false) }
    var compressionAlgo by remember { mutableStateOf("lz4hc") }
    var compressionLevel by remember { mutableFloatStateOf(9f) }
    var utcInput by remember { mutableStateOf("") }
    var compressionMenuOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }

    val pickInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        tryPersistPermission(context, data, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        inputUri = uri
        inputName = displayName(context, uri)
        logLines.add("Input dipilih: $inputName")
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
            putExtra(Intent.EXTRA_TITLE, DEFAULT_OUTPUT_FILENAME)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = context.getString(R.string.title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { settingsOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Pengaturan",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Text(
            text = context.getString(R.string.subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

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
                    label = "Input vendor.img (stok Advan X1)",
                    value = inputName,
                    placeholder = "Ketuk untuk memilih vendor.img",
                    buttonText = "Browse",
                    enabled = !busy,
                    onClick = { openInputFilePicker() },
                )
                FileRow(
                    label = "Output vendor.img",
                    value = outputName,
                    placeholder = "Otomatis ke Download/$DEFAULT_OUTPUT_FILENAME",
                    buttonText = "Save as",
                    enabled = !busy,
                    onClick = { openOutputFilePicker() },
                )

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
            }
        }

        TextButton(
            onClick = { advancedOpen = !advancedOpen },
            enabled = !busy,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = (if (advancedOpen) "▾ " else "▸ ") + "Opsi repack EROFS lanjutan",
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        AnimatedVisibility(visible = advancedOpen) {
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
                    ExposedDropdownMenuBox(
                        expanded = compressionMenuOpen,
                        onExpandedChange = { compressionMenuOpen = !compressionMenuOpen },
                    ) {
                        OutlinedTextField(
                            value = compressionAlgo,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kompresi EROFS") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = compressionMenuOpen)
                            },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth(),
                        )
                        DropdownMenu(
                            expanded = compressionMenuOpen,
                            onDismissRequest = { compressionMenuOpen = false },
                        ) {
                            EROFS_COMPRESSORS.forEach { algo ->
                                DropdownMenuItem(
                                    text = { Text(algo) },
                                    onClick = {
                                        compressionAlgo = algo
                                        compressionMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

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
                            valueRange = 0f..9f,
                            steps = 8,
                        )
                        Text(
                            text = "0 = default mkfs.erofs, 9 = kompresi maksimal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                val pack = Patcher.PackOptions(
                    erofsCompression = compressionAlgo,
                    erofsLevel = compressionLevel.toInt().let { if (it == 0) null else it },
                    timestamp = ts,
                    loaderMode = loaderMode,
                )
                busy = true
                logLines.clear()
                activity.lifecycleScope.launch {
                    val targetOutput = outputUri ?: withContext(Dispatchers.IO) {
                        createDefaultDownloadOutput(context, DEFAULT_OUTPUT_FILENAME)
                    }
                    if (targetOutput == null) {
                        busy = false
                        logLines.add("FAILED: Tidak bisa membuat file output di folder Download.")
                        return@launch
                    }
                    val savedLabel = if (outputUri != null) {
                        outputName.ifBlank { DEFAULT_OUTPUT_FILENAME }
                    } else {
                        "Download/$DEFAULT_OUTPUT_FILENAME"
                    }

                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            Patcher(context).run(inUri, targetOutput, pack) { line ->
                                logLines.add(line)
                            }
                        }
                    }
                    busy = false
                    result.onSuccess { meta: PatchResult ->
                        logLines.add("")
                        logLines.add(
                            "SELESAI — ${meta.outputSize} byte disimpan ke $savedLabel " +
                                "(${meta.overlaidCount} lib64, ${meta.seLinuxEntriesAdded} SELinux, " +
                                "mode ${meta.loaderMode})."
                        )
                        logLines.add(
                            "Flash via fastboot dengan bootloader unlocked dan vbmeta verity nonaktif."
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
                text = if (busy) context.getString(R.string.patching)
                else context.getString(R.string.patch),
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
                .weight(1f),
        )

        CreditsRow()
    }

    if (settingsOpen) {
        SettingsDialog(
            isDark = isDark,
            onSelectTheme = { dark ->
                if (dark != isDark) onToggleTheme()
            },
            onDismiss = { settingsOpen = false },
        )
    }

    LaunchedEffect(Unit) {
        Patcher(context).preparePayloadAsync()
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

@Composable
private fun CreditsRow() {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(
            onClick = { uriHandler.openUri(PAYLOAD_REPO_URL) },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = "Payload: mesa-advan-x1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = { uriHandler.openUri(PATCHER_REPO_URL) },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_github),
                contentDescription = "GitHub",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.height(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "ilfaraketik1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsDialog(
    isDark: Boolean,
    onSelectTheme: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "Tema",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = isDark,
                        onClick = { onSelectTheme(true) },
                        label = { Text("Dark") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                    FilterChip(
                        selected = !isDark,
                        onClick = { onSelectTheme(false) },
                        label = { Text("Light") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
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
                            text = "Partisi /vendor Advan X1 bertipe EROFS read-only (0 KB kosong). " +
                                "APK ini hanya mem-patch file vendor.img yang Anda pilih — tidak " +
                                "melakukan flashing otomatis. Selalu simpan backup vendor.img dan " +
                                "vbmeta.img stok sebelum flashing dengan fastboot.",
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
private fun LogPanel(
    logLines: SnapshotStateList<String>,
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
                text = "Log proses patch akan muncul di sini.",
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
