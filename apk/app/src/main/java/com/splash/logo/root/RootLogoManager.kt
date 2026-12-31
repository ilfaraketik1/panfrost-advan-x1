package com.splash.logo.root

import android.content.Context
import com.splash.logo.codec.MtkLogoCodec
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class LogoSlot(val suffix: String, val label: String) {
  SLOT_A("_a", "Slot A (logo_a)"),
  SLOT_B("_b", "Slot B (logo_b)"),
  SINGLE("", "Single (logo)"),
}

data class PartitionTarget(
  val slot: LogoSlot,
  val blockPath: String,
  val sizeBytes: Long,
  val isActiveSlot: Boolean,
)

data class BackupRecord(
  val filePath: String,
  val slotLabel: String,
  val partitionPath: String,
  val sha256: String,
  val byteSize: Int,
  val timestampMillis: Long,
)

data class RootEnvironment(
  val isRooted: Boolean,
  val activeSlotSuffix: String,
  val partitions: List<PartitionTarget>,
  val latestBackup: BackupRecord?,
  val statusMessage: String,
)

data class FlashVerificationResult(
  val partitionPath: String,
  val bytesWritten: Int,
  val expectedSha256: String,
  val actualSha256: String,
  val verified: Boolean,
  val backupRecord: BackupRecord?,
)

class RootLogoManager(private val context: Context) {

  private val prefs by lazy {
    context.getSharedPreferences("the_logo_root_prefs", Context.MODE_PRIVATE)
  }

  private val backupDir: File
    get() = File(context.filesDir, "backups").apply { mkdirs() }

  suspend fun probeEnvironment(): RootEnvironment = withContext(Dispatchers.IO) {
    val latestBackup = loadLatestBackupRecord()
    val idResult = runSuCommand("id", timeoutSec = 4L)
    val isRooted = idResult.exitCode == 0 && idResult.stdout.contains("uid=0")
    if (!isRooted) {
      return@withContext RootEnvironment(
        isRooted = false,
        activeSlotSuffix = "",
        partitions = emptyList(),
        latestBackup = latestBackup,
        statusMessage = "Root (su) not detected on this device.",
      )
    }

    val activeSlot =
      runSuCommand("getprop ro.boot.slot_suffix", timeoutSec = 3L)
        .stdout
        .trim()
        .takeIf { it == "_a" || it == "_b" } ?: ""

    val partitions = discoverPartitions(activeSlot)
    val msg =
      if (partitions.isEmpty()) {
        "Root granted, but no logo block partition was found."
      } else {
        val activeTxt = if (activeSlot.isNotEmpty()) "Active slot $activeSlot" else "Non-A/B"
        "Root granted ($activeTxt · ${partitions.size} partition(s))."
      }

    RootEnvironment(
      isRooted = true,
      activeSlotSuffix = activeSlot,
      partitions = partitions,
      latestBackup = latestBackup,
      statusMessage = msg,
    )
  }

  suspend fun readPartition(target: PartitionTarget): ByteArray = withContext(Dispatchers.IO) {
    val quotedPath = shellQuote(target.blockPath)
    readSuStream("cat $quotedPath", expectedMaxBytes = 128 * 1024 * 1024)
  }

  suspend fun flashWithAutoBackupAndVerify(
    target: PartitionTarget,
    newLogoBytes: ByteArray,
    expectedSha256: String,
    createBackup: Boolean = true,
  ): FlashVerificationResult = withContext(Dispatchers.IO) {
    if (target.sizeBytes > 0L && newLogoBytes.size.toLong() > target.sizeBytes) {
      throw IllegalStateException(
        "Image (${newLogoBytes.size} B) exceeds partition ${target.blockPath} (${target.sizeBytes} B)."
      )
    }

    var backupRecord: BackupRecord? = null
    if (createBackup) {
      val currentBytes = readPartition(target)
      if (currentBytes.size < MtkLogoCodec.MIN_FILE_SIZE) {
        throw IllegalStateException(
          "Automatic pre-flash backup failed: read only ${currentBytes.size} bytes from ${target.blockPath}."
        )
      }
      val backupSha = MtkLogoCodec.sha256Hex(currentBytes)
      val ts = System.currentTimeMillis()
      val safeSlot = target.slot.name.lowercase()
      val backupFile = File(backupDir, "logo_backup_${safeSlot}_$ts.img")
      backupFile.writeBytes(currentBytes)

      backupRecord =
        BackupRecord(
          filePath = backupFile.absolutePath,
          slotLabel = target.slot.label,
          partitionPath = target.blockPath,
          sha256 = backupSha,
          byteSize = currentBytes.size,
          timestampMillis = ts,
        )
      saveLatestBackupRecord(backupRecord)
    }

    // Write via dd
    writePartitionWithDd(target.blockPath, newLogoBytes)

    // Verify SHA-256 of written length on partition
    val readBack = readExactPrefixFromPartition(target.blockPath, newLogoBytes.size)
    val actualSha = MtkLogoCodec.sha256Hex(readBack)

    FlashVerificationResult(
      partitionPath = target.blockPath,
      bytesWritten = newLogoBytes.size,
      expectedSha256 = expectedSha256,
      actualSha256 = actualSha,
      verified = actualSha.equals(expectedSha256, ignoreCase = true),
      backupRecord = backupRecord,
    )
  }

  suspend fun flashBothSlotsAndVerify(
    slotA: PartitionTarget,
    slotB: PartitionTarget,
    newLogoBytes: ByteArray,
    expectedSha256: String,
  ): FlashVerificationResult = withContext(Dispatchers.IO) {
    for (slot in listOf(slotA, slotB)) {
      if (slot.sizeBytes > 0L && newLogoBytes.size.toLong() > slot.sizeBytes) {
        throw IllegalStateException(
          "Image (${newLogoBytes.size} B) exceeds partition ${slot.blockPath} (${slot.sizeBytes} B)."
        )
      }
    }

    writePartitionWithDd(slotA.blockPath, newLogoBytes)
    val shaA = MtkLogoCodec.sha256Hex(readExactPrefixFromPartition(slotA.blockPath, newLogoBytes.size))

    writePartitionWithDd(slotB.blockPath, newLogoBytes)
    val shaB = MtkLogoCodec.sha256Hex(readExactPrefixFromPartition(slotB.blockPath, newLogoBytes.size))

    val okA = shaA.equals(expectedSha256, ignoreCase = true)
    val okB = shaB.equals(expectedSha256, ignoreCase = true)
    FlashVerificationResult(
      partitionPath = "${slotA.blockPath} & ${slotB.blockPath}",
      bytesWritten = newLogoBytes.size,
      expectedSha256 = expectedSha256,
      actualSha256 = if (okA && okB) shaA else "A:${shaA.take(8)} B:${shaB.take(8)}",
      verified = okA && okB,
      backupRecord = null,
    )
  }

  suspend fun restoreLatestBackup(): FlashVerificationResult = withContext(Dispatchers.IO) {
    val backup =
      loadLatestBackupRecord()
        ?: throw IllegalStateException("No backup record found to restore.")
    val file = File(backup.filePath)
    if (!file.exists()) {
      throw IllegalStateException("Backup file is missing at ${backup.filePath}.")
    }
    val backupBytes = file.readBytes()
    val fileSha = MtkLogoCodec.sha256Hex(backupBytes)
    if (!fileSha.equals(backup.sha256, ignoreCase = true)) {
      throw IllegalStateException("Backup file checksum mismatch; aborting restore for safety.")
    }

    writePartitionWithDd(backup.partitionPath, backupBytes)
    val readBack = readExactPrefixFromPartition(backup.partitionPath, backupBytes.size)
    val actualSha = MtkLogoCodec.sha256Hex(readBack)

    FlashVerificationResult(
      partitionPath = backup.partitionPath,
      bytesWritten = backupBytes.size,
      expectedSha256 = backup.sha256,
      actualSha256 = actualSha,
      verified = actualSha.equals(backup.sha256, ignoreCase = true),
      backupRecord = backup,
    )
  }

  suspend fun backupPartition(target: PartitionTarget): BackupRecord = withContext(Dispatchers.IO) {
    val currentBytes = readPartition(target)
    if (currentBytes.size < MtkLogoCodec.MIN_FILE_SIZE) {
      throw IllegalStateException(
        "Backup failed: read only ${currentBytes.size} bytes from ${target.blockPath}."
      )
    }
    val backupSha = MtkLogoCodec.sha256Hex(currentBytes)
    val ts = System.currentTimeMillis()
    val safeSlot = target.slot.name.lowercase()
    val backupFile = File(backupDir, "logo_backup_${safeSlot}_$ts.img")
    backupFile.writeBytes(currentBytes)

    val record =
      BackupRecord(
        filePath = backupFile.absolutePath,
        slotLabel = target.slot.label,
        partitionPath = target.blockPath,
        sha256 = backupSha,
        byteSize = currentBytes.size,
        timestampMillis = ts,
      )
    saveLatestBackupRecord(record)
    record
  }

  suspend fun readSavedBackupBytes(record: BackupRecord): ByteArray = withContext(Dispatchers.IO) {
    val file = File(record.filePath)
    if (!file.exists()) {
      throw IllegalStateException("Saved backup file was not found.")
    }
    file.readBytes()
  }

  suspend fun rebootDevice() = withContext(Dispatchers.IO) {
    val res =
      runSuCommand(
        "svc power reboot || setprop sys.powerctl reboot || reboot",
        timeoutSec = 8L,
      )
    if (res.exitCode != 0) {
      val detail = res.stderr.ifBlank { res.stdout }.ifBlank { "exit code ${res.exitCode}" }
      throw IllegalStateException("Reboot failed: $detail")
    }
  }

  private fun discoverPartitions(activeSlot: String): List<PartitionTarget> {
    val found = mutableListOf<PartitionTarget>()
    val candidates =
      listOf(
        LogoSlot.SLOT_A to "/dev/block/by-name/logo_a",
        LogoSlot.SLOT_B to "/dev/block/by-name/logo_b",
        LogoSlot.SINGLE to "/dev/block/by-name/logo",
      )

    for ((slot, primaryPath) in candidates) {
      val resolved = resolveExistingBlockPath(primaryPath, "logo${slot.suffix}")
      if (resolved != null) {
        val size = queryPartitionSize(resolved)
        val isActive =
          when {
            activeSlot.isNotEmpty() -> slot.suffix == activeSlot
            else -> slot == LogoSlot.SINGLE
          }
        found.add(PartitionTarget(slot, resolved, size, isActive))
      }
    }
    return found
  }

  private fun resolveExistingBlockPath(primaryPath: String, name: String): String? {
    val direct = runSuCommand("test -e ${shellQuote(primaryPath)} && echo OK", timeoutSec = 3L)
    if (direct.exitCode == 0 && direct.stdout.contains("OK")) {
      return primaryPath
    }
    val search =
      runSuCommand(
        "find /dev/block/platform /dev/block/bootdevice -name ${shellQuote(name)} 2>/dev/null | head -n 1",
        timeoutSec = 4L,
      )
    val candidate = search.stdout.trim()
    return candidate.takeIf { it.startsWith("/dev/block/") }
  }

  private fun queryPartitionSize(path: String): Long {
    val quoted = shellQuote(path)
    val res = runSuCommand("blockdev --getsize64 $quoted", timeoutSec = 3L)
    return res.stdout.trim().toLongOrNull() ?: 0L
  }

  private fun writePartitionWithDd(partitionPath: String, payload: ByteArray) {
    val stageFile = File(context.cacheDir, "flash_stage_new_logo.img")
    try {
      stageFile.writeBytes(payload)
      stageFile.setReadable(true, false)
      val qStage = shellQuote(stageFile.absolutePath)
      val qPart = shellQuote(partitionPath)

      val primary = runSuCommand("dd if=$qStage of=$qPart bs=4096 conv=fsync && sync", timeoutSec = 45L)
      if (primary.exitCode != 0) {
        val fallback = runSuCommand("dd if=$qStage of=$qPart bs=4096 && sync", timeoutSec = 45L)
        if (fallback.exitCode != 0) {
          throw IllegalStateException(
            "dd flash failed (exit ${fallback.exitCode}): ${fallback.stderr.ifBlank { fallback.stdout }}"
          )
        }
      }
    } finally {
      stageFile.delete()
    }
  }

  private fun readExactPrefixFromPartition(partitionPath: String, exactLength: Int): ByteArray {
    val quoted = shellQuote(partitionPath)
    val process = ProcessBuilder("su", "-c", "cat $quoted").start()
    try {
      val result = ByteArray(exactLength)
      var totalRead = 0
      val input = process.inputStream
      while (totalRead < exactLength) {
        val read = input.read(result, totalRead, exactLength - totalRead)
        if (read == -1) break
        totalRead += read
      }
      if (totalRead != exactLength) {
        throw IllegalStateException(
          "Verification read mismatch: expected $exactLength bytes, got $totalRead bytes."
        )
      }
      return result
    } finally {
      process.destroy()
    }
  }

  private fun readSuStream(command: String, expectedMaxBytes: Int): ByteArray {
    val process = ProcessBuilder("su", "-c", command).start()
    try {
      val out = ByteArrayOutputStream()
      val buf = ByteArray(16384)
      val input = process.inputStream
      var total = 0
      while (true) {
        val n = input.read(buf)
        if (n == -1) break
        total += n
        if (total > expectedMaxBytes) {
          throw IllegalStateException("Partition read exceeded $expectedMaxBytes byte safety limit.")
        }
        out.write(buf, 0, n)
      }
      val finished = process.waitFor(30L, TimeUnit.SECONDS)
      val exit = if (finished) process.exitValue() else -1
      if (exit != 0 && out.size() == 0) {
        val err = process.errorStream.bufferedReader().readText()
        throw IllegalStateException("su command failed ($exit): $err")
      }
      return out.toByteArray()
    } finally {
      process.destroy()
    }
  }

  private data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String)

  private fun runSuCommand(command: String, timeoutSec: Long): ShellResult {
    return try {
      val process = ProcessBuilder("su", "-c", command).start()
      val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
      if (!finished) {
        process.destroyForcibly()
        ShellResult(-1, "", "Command timed out")
      } else {
        val stdout = process.inputStream.bufferedReader().readText()
        val stderr = process.errorStream.bufferedReader().readText()
        ShellResult(process.exitValue(), stdout, stderr)
      }
    } catch (e: Exception) {
      ShellResult(-1, "", e.message ?: "su execution failed")
    }
  }

  private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

  private fun saveLatestBackupRecord(record: BackupRecord) {
    prefs
      .edit()
      .putString("backup_file_path", record.filePath)
      .putString("backup_slot_label", record.slotLabel)
      .putString("backup_partition_path", record.partitionPath)
      .putString("backup_sha256", record.sha256)
      .putInt("backup_byte_size", record.byteSize)
      .putLong("backup_timestamp", record.timestampMillis)
      .apply()
  }

  private fun loadLatestBackupRecord(): BackupRecord? {
    val path = prefs.getString("backup_file_path", null) ?: return null
    if (!File(path).exists()) return null
    val sha = prefs.getString("backup_sha256", null) ?: return null
    val part = prefs.getString("backup_partition_path", null) ?: return null
    val slot = prefs.getString("backup_slot_label", "logo") ?: "logo"
    val size = prefs.getInt("backup_byte_size", 0)
    val ts = prefs.getLong("backup_timestamp", 0L)
    return BackupRecord(path, slot, part, sha, size, ts)
  }
}
