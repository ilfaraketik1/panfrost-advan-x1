package com.driver.ax1.core

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin port of the Advan X1 ICNL9922 (BOE678) vendor_boot v4 refresh-rate patcher.
 * Supports 3-slot, 4-slot (extra low-Hz Slot 0), and 5-slot (Slot 0 + Slot 4) switching,
 * LZ4 legacy block recompression with round-trip verification, bootconfig preservation,
 * and AVB footer + vbmeta offset relocation.
 */
object RefreshPatcher {
    const val KO_NAME = "panel-fhdp-icnl9922-dsi-vdo-boe678-120hz.ko"
    const val KO_LEN = 237904
    const val MIN_REFRESH_HZ = 5
    const val MAX_REFRESH_HZ = 165

    private const val PAGE = 4096
    private const val BLOCK_SIZE = 8 shl 20
    private val LZ4_LEGACY_MAGIC = byteArrayOf(0x02, 0x21, 0x4c, 0x18)

    private val MODE_OFFSETS = intArrayOf(0x30698, 0x30710, 0x30788)
    private val EXT_OFFSETS = intArrayOf(0x3570, 0x12408, 0x211c0)
    private val CMP_OFFSETS = intArrayOf(0x1940, 0x1950, 0x1960)
    private val STOCK_CLOCK = intArrayOf(336920, 337053, 336122)
    private const val STOCK_RATE = 852

    private val VT4_OFFSETS = intArrayOf(12864, 12872, 12880)
    private val V5_30_OFFSETS = intArrayOf(12768, 12776, 12784)
    private val V5_144_OFFSETS = intArrayOf(12812, 12820, 12828)

    private val VT4_SKIP_OFFSETS: Set<Int> = VT4_OFFSETS
        .flatMap { o -> listOf(o, o + 1, o + 2, o + 3) }
        .toSet()

    private val V5_SKIP_OFFSETS: Set<Int> = (V5_30_OFFSETS.toList() + V5_144_OFFSETS.toList())
        .flatMap { o -> listOf(o, o + 1, o + 2, o + 3) }
        .toSet()

    private class DiffChunk(val offset: Int, val threeHex: String, val targetHex: String)

    // Binary patch diff to switch Advan X1 ICNL9922 panel module between 3-slot and 4-slot modes.
    private val ADV_SLOT4_DIFF: List<DiffChunk> = listOf(
        DiffChunk(6504, "20", "0f"),
        DiffChunk(6506, "8052", "0014"),
        DiffChunk(12692, "200040f9f30301aa", "f30301aa600240f9"),
        DiffChunk(12712, "2005", "8007"),
        DiffChunk(12728, "e00313aae1", "88fa0039e0"),
        DiffChunk(12734, "14", "13"),
        DiffChunk(12736, "88fa0039", "e10314aa"),
        DiffChunk(12760, "2004", "0006"),
        DiffChunk(12772, "15", "08"),
        DiffChunk(12776, "e00313aae1", "88fa0039e0"),
        DiffChunk(12782, "14", "13"),
        DiffChunk(12784, "95fa0039", "e10314aa"),
        DiffChunk(12808, "2003", "8004"),
        DiffChunk(
            12820,
            "e00313aae10314aa95fa003900000094a80880d2a813c0f260",
            "0808805288fa0039e00313aae10314aa00000094600240f901",
        ),
        DiffChunk(12846, "80526862", "00902100"),
        DiffChunk(
            12851,
            "f9f44f42a9f50b40f9fd7bc3a85e8e5ff8bf2303d5c0035fd6680240f9000000900000",
            "9100000094000300b4f40300aa88ee84528822007908ef84528826007908f38452882a",
        ),
        DiffChunk(12887, "9108", "7900"),
        DiffChunk(12891, "14680240f90000", "940808805288fa"),
        DiffChunk(
            12899,
            "900000009104000014680240f90000009000000091130d40f90000",
            "39e00313aae10314aa00000094a80880d2a813c0f2800080526862",
        ),
        DiffChunk(
            12927,
            "9401000090e403002a210000910287805283338152e0",
            "f9f44f42a9f50b40f9fd7bc3a85e8e5ff8bf2303d5c0",
        ),
        DiffChunk(12950, "13aa0000009460018012e5ffff17", "5fd660018012f9ffff171f2003d5"),
        DiffChunk(223096, "20", "24"),
        DiffChunk(223120, "50", "2c"),
        DiffChunk(223144, "54", "30"),
        DiffChunk(223168, "60", "34"),
        DiffChunk(223176, "13", "1b"),
        DiffChunk(223180, "c5", "f2"),
        DiffChunk(223184, "f007", "0000"),
        DiffChunk(223192, "64", "58"),
        DiffChunk(223200, "15", "1b"),
        DiffChunk(223204, "c5", "f5"),
        DiffChunk(223208, "f007", "0000"),
        DiffChunk(223216, "70", "6c"),
        DiffChunk(223224, "13", "1b"),
        DiffChunk(223228, "c5", "f6"),
        DiffChunk(223232, "6808", "0000"),
        DiffChunk(223248, "1501", "0000"),
        DiffChunk(223252, "c5", "00"),
        DiffChunk(223256, "6808", "0000"),
        DiffChunk(223272, "1b01", "0000"),
        DiffChunk(223276, "f4", "00"),
        DiffChunk(223296, "1301", "0000"),
        DiffChunk(223300, "c5", "00"),
        DiffChunk(223304, "b2", "00"),
        DiffChunk(223320, "1501", "0000"),
        DiffChunk(223324, "c5", "00"),
        DiffChunk(223328, "b2", "00"),
        DiffChunk(223344, "1b01", "0000"),
        DiffChunk(223348, "f3", "00"),
    )

    // Binary patch diff to switch Advan X1 ICNL9922 panel module between 3-slot and 5-slot.
    private val ADV_SLOT5_DIFF: List<DiffChunk> = listOf(
        DiffChunk(6500, "c0", "ca"),
        DiffChunk(6504, "20", "0f"),
        DiffChunk(6506, "8052", "0014"),
        DiffChunk(12692, "200040f9f30301aa01", "f30301aa0100009021"),
        DiffChunk(12703, "9021", "912f"),
        DiffChunk(12707, "91000000942005", "940809805288fa"),
        DiffChunk(12715, "b4f403", "390100"),
        DiffChunk(12719, "aa00", "9021"),
        DiffChunk(12723, "9408098052e00313aae10314aa88fa", "912a0000940808805288fa00390100"),
        DiffChunk(12739, "3900", "9021"),
        DiffChunk(12743, "94600240f9010000902100", "91250000940808805288fa"),
        DiffChunk(12755, "9100", "3901"),
        DiffChunk(12759, "942004", "902100"),
        DiffChunk(12763, "b4f403", "912000"),
        DiffChunk(
            12767,
            "aa0000009415088052e00313aae10314aa95fa00390000",
            "940875825288220079887582528826007988798252882a",
        ),
        DiffChunk(12791, "94600240f90100", "790808805288fa"),
        DiffChunk(12799, "9021", "3901"),
        DiffChunk(12803, "9100", "9021"),
        DiffChunk(12807, "942003", "911500"),
        DiffChunk(12811, "b4f40300aa0000", "94883781528822"),
        DiffChunk(12819, "94e00313aae10314aa95fa00390000", "790838815288260079083c8152882a"),
        DiffChunk(12835, "94a8", "7908"),
        DiffChunk(12839, "d2a813c0f26000", "5288fa0039a808"),
        DiffChunk(12847, "52686200f9f44f42a9f50b40", "d2a813c0f2a0008052686200"),
        DiffChunk(12860, "fd7bc3a85e8e5ff8bf2303d5c003", "f44f42a9f50b40f9fd7bc3a85e8e"),
        DiffChunk(
            12875,
            "d6680240f9000000900000009108000014680240f900000090",
            "f8bf2303d5c0035fd660018012f9ffff17f5031eaa600240f9",
        ),
        DiffChunk(12903, "9104000014680240f9", "9460ffffb4f40300aa"),
        DiffChunk(12915, "9000000091130d40f9", "94e00313aae10314aa"),
        DiffChunk(
            12928,
            "01000090e403002a210000910287805283338152e00313aa0000009460018012e5ffff17",
            "a0025fd61f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5",
        ),
        DiffChunk(222760, "9c", "98"),
        DiffChunk(222784, "a0", "9c"),
        DiffChunk(222808, "a4", "ac"),
        DiffChunk(222816, "1b", "13"),
        DiffChunk(222820, "f2", "c5"),
        DiffChunk(222824, "0000", "f007"),
        DiffChunk(222840, "1b", "15"),
        DiffChunk(222844, "f5", "c5"),
        DiffChunk(222848, "0000", "f007"),
        DiffChunk(222856, "c4", "c0"),
        DiffChunk(222864, "1b", "13"),
        DiffChunk(222868, "f6", "c5"),
        DiffChunk(222872, "0000", "6808"),
        DiffChunk(222880, "cc", "c4"),
        DiffChunk(222888, "13", "15"),
        DiffChunk(222896, "f007", "6808"),
        DiffChunk(222904, "d0", "d4"),
        DiffChunk(222912, "15", "13"),
        DiffChunk(222920, "f0", "78"),
        DiffChunk(222928, "d4", "d8"),
        DiffChunk(222936, "1b", "15"),
        DiffChunk(222940, "f2", "c5"),
        DiffChunk(222944, "0000", "7807"),
        DiffChunk(222952, "e021", "0022"),
        DiffChunk(222960, "1b", "13"),
        DiffChunk(222964, "f5", "c5"),
        DiffChunk(222968, "0000", "6808"),
        DiffChunk(222976, "f421", "0422"),
        DiffChunk(222984, "1b", "15"),
        DiffChunk(222988, "f6", "c5"),
        DiffChunk(222992, "0000", "6808"),
        DiffChunk(223000, "fc21", "6422"),
        DiffChunk(223008, "13", "1b"),
        DiffChunk(223012, "c5", "f2"),
        DiffChunk(223016, "6808", "0000"),
        DiffChunk(223024, "00", "70"),
        DiffChunk(223032, "15", "1b"),
        DiffChunk(223036, "c5", "f5"),
        DiffChunk(223040, "6808", "0000"),
        DiffChunk(223048, "04", "7c"),
        DiffChunk(223060, "f2", "f6"),
        DiffChunk(223080, "1b01", "0000"),
        DiffChunk(223084, "f5", "00"),
        DiffChunk(223104, "1b01", "0000"),
        DiffChunk(223108, "f6", "00"),
        DiffChunk(223128, "1301", "0000"),
        DiffChunk(223132, "c5", "00"),
        DiffChunk(223136, "7807", "0000"),
        DiffChunk(223152, "1501", "0000"),
        DiffChunk(223156, "c5", "00"),
        DiffChunk(223160, "7807", "0000"),
        DiffChunk(223176, "1301", "0000"),
        DiffChunk(223180, "c5", "00"),
        DiffChunk(223184, "f007", "0000"),
        DiffChunk(223200, "1501", "0000"),
        DiffChunk(223204, "c5", "00"),
        DiffChunk(223208, "f007", "0000"),
        DiffChunk(223224, "1301", "0000"),
        DiffChunk(223228, "c5", "00"),
        DiffChunk(223232, "6808", "0000"),
        DiffChunk(223248, "1501", "0000"),
        DiffChunk(223252, "c5", "00"),
        DiffChunk(223256, "6808", "0000"),
        DiffChunk(223272, "1b01", "0000"),
        DiffChunk(223276, "f4", "00"),
        DiffChunk(223296, "1301", "0000"),
        DiffChunk(223300, "c5", "00"),
        DiffChunk(223304, "b2", "00"),
        DiffChunk(223320, "1501", "0000"),
        DiffChunk(223324, "c5", "00"),
        DiffChunk(223328, "b2", "00"),
        DiffChunk(223344, "1b01", "0000"),
        DiffChunk(223348, "f3", "00"),
    )

    data class SlotTiming(
        val hz: Int,
        val clock: Long,
        val ht: Int,
        val vd: Int,
        val vss: Int,
        val vse: Int,
        val vt: Int,
    )

    data class PatchedSlotInfo(
        val slotLabel: String,
        val hz: Int,
        val vfp: Int,
        val clock: Long,
        val dr: Long,
    )

    data class RamdiskEntry(val size: Int, val off: Int)

    class VendorBootContext(
        val img: ByteArray,
        val rsz: Int,
        val dtbsz: Int,
        val tsz: Int,
        val en: Int,
        val es: Int,
        val bsz: Int,
        val tOff: Int,
        val ents: List<RamdiskEntry>,
        val ei: Int,
        val blocks: List<Pair<Int, Int>>,
        val big: ByteArray,
        val lens: IntArray,
        val koOff: Int,
        val ko: ByteArray,
        val cur: IntArray,
        val isFourSlot: Boolean,
        val isFiveSlot: Boolean,
        val slotMode: Int,
        val curFourHz: Int,
        val curFiveHz: Int,
        val hasAvbFooter: Boolean,
    ) {
        fun orderedCurrentHz(): List<Int> = when (slotMode) {
            5 -> listOf(curFourHz, cur[0], cur[1], cur[2], curFiveHz)
            4 -> listOf(curFourHz, cur[0], cur[1], cur[2])
            else -> listOf(cur[0], cur[1], cur[2])
        }
    }

    class Result(
        val out: ByteArray,
        val info: List<PatchedSlotInfo>,
        val factor: Double,
        val slotMode: Int,
        val orderedHz: List<Int>,
        val bootHz: Int,
        val bootSlotLabel: String,
        val hasAvbFooter: Boolean,
    )

    private fun alignPage(x: Int): Int = ((x + PAGE - 1) / PAGE) * PAGE

    private fun readU32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xffL) or
            ((b[o + 1].toLong() and 0xffL) shl 8) or
            ((b[o + 2].toLong() and 0xffL) shl 16) or
            ((b[o + 3].toLong() and 0xffL) shl 24)

    private fun readU32BE(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xffL) shl 24) or
            ((b[o + 1].toLong() and 0xffL) shl 16) or
            ((b[o + 2].toLong() and 0xffL) shl 8) or
            (b[o + 3].toLong() and 0xffL)

    private fun readU16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    private fun writeU32(b: ByteArray, o: Int, v: Long) {
        b[o] = (v and 0xffL).toByte()
        b[o + 1] = ((v ushr 8) and 0xffL).toByte()
        b[o + 2] = ((v ushr 16) and 0xffL).toByte()
        b[o + 3] = ((v ushr 24) and 0xffL).toByte()
    }

    private fun writeU32BE(b: ByteArray, o: Int, v: Long) {
        b[o] = ((v ushr 24) and 0xffL).toByte()
        b[o + 1] = ((v ushr 16) and 0xffL).toByte()
        b[o + 2] = ((v ushr 8) and 0xffL).toByte()
        b[o + 3] = (v and 0xffL).toByte()
    }

    private fun writeU16(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xff).toByte()
        b[o + 1] = ((v ushr 8) and 0xff).toByte()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun extBase(slot: Int): Int = EXT_OFFSETS[slot] - 0x68

    private fun isLz4Legacy(b: ByteArray, o: Int): Boolean {
        if (o + 4 > b.size) return false
        for (i in 0 until 4) {
            if (b[o + i] != LZ4_LEGACY_MAGIC[i]) return false
        }
        return true
    }

    private fun lz4Decode(src: ByteArray, start: Int, end: Int, out: ByteArray, outOffset: Int): Int {
        var i = start
        var o = outOffset
        while (i < end) {
            val token = src[i++].toInt() and 0xff
            var litLen = token ushr 4
            if (litLen == 15) {
                var b: Int
                do {
                    b = src[i++].toInt() and 0xff
                    litLen += b
                } while (b == 255)
            }
            System.arraycopy(src, i, out, o, litLen)
            i += litLen
            o += litLen
            if (i >= end) break
            val matchOff = (src[i].toInt() and 0xff) or ((src[i + 1].toInt() and 0xff) shl 8)
            i += 2
            var matchLen = token and 0x0f
            if (matchLen == 15) {
                var b: Int
                do {
                    b = src[i++].toInt() and 0xff
                    matchLen += b
                } while (b == 255)
            }
            matchLen += 4
            var p = o - matchOff
            for (k in 0 until matchLen) {
                out[o++] = out[p++]
            }
        }
        return o
    }

    private fun lz4Encode(src: ByteArray, srcLen: Int): ByteArray {
        val out = ByteArray(srcLen + (srcLen / 255) + 64)
        var op = 0
        var anchor = 0
        var i = 0
        val ht = IntArray(1 shl 16) { -1 }

        fun emit(litStart: Int, litEnd: Int, off: Int, matchLen: Int) {
            val ll = litEnd - litStart
            var token = min(ll, 15) shl 4
            if (matchLen != 0) token = token or min(matchLen - 4, 15)
            out[op++] = token.toByte()
            if (ll >= 15) {
                var rem = ll - 15
                while (rem >= 255) {
                    out[op++] = 255.toByte()
                    rem -= 255
                }
                out[op++] = rem.toByte()
            }
            System.arraycopy(src, litStart, out, op, ll)
            op += ll
            if (matchLen != 0) {
                out[op++] = (off and 0xff).toByte()
                out[op++] = ((off ushr 8) and 0xff).toByte()
                if (matchLen - 4 >= 15) {
                    var rem = matchLen - 19
                    while (rem >= 255) {
                        out[op++] = 255.toByte()
                        rem -= 255
                    }
                    out[op++] = rem.toByte()
                }
            }
        }

        while (i < srcLen - 12) {
            val v = readU32(src, i).toInt()
            // 0x9e3779b1 == 2654435761L.toInt() == -1640531535
            val h = (v * -1640531535) ushr 16
            val r = ht[h]
            ht[h] = i
            if (r >= 0 && i - r <= 65535 && readU32(src, r).toInt() == v) {
                var m = 4
                val maxLen = srcLen - 5 - i
                while (m < maxLen && src[r + m] == src[i + m]) m++
                emit(anchor, i, i - r, m)
                i += m
                anchor = i
            } else {
                i++
            }
        }
        emit(anchor, srcLen, 0, 0)
        return out.copyOf(op)
    }

    private fun isFiveSlotModule(ko: ByteArray): Boolean {
        for (chunk in ADV_SLOT5_DIFF) {
            val bytes = hexToBytes(chunk.targetHex)
            for (k in bytes.indices) {
                val pos = chunk.offset + k
                if (pos in V5_SKIP_OFFSETS) continue
                if (ko[pos] != bytes[k]) return false
            }
        }
        return true
    }

    private fun fromFiveSlot(ko: ByteArray) {
        if (isFiveSlotModule(ko)) {
            for (chunk in ADV_SLOT5_DIFF) {
                val bytes = hexToBytes(chunk.threeHex)
                System.arraycopy(bytes, 0, ko, chunk.offset, bytes.size)
            }
        }
    }

    private fun isFourSlotModule(ko: ByteArray): Boolean {
        if (isFiveSlotModule(ko)) return false
        var matchesThree = true
        var matchesFour = true
        for (chunk in ADV_SLOT4_DIFF) {
            val threeBytes = hexToBytes(chunk.threeHex)
            val fourBytes = hexToBytes(chunk.targetHex)
            for (k in threeBytes.indices) {
                val pos = chunk.offset + k
                if (pos in VT4_SKIP_OFFSETS) continue
                if (ko[pos] != threeBytes[k]) matchesThree = false
                if (ko[pos] != fourBytes[k]) matchesFour = false
            }
        }
        if (matchesFour) return true
        if (matchesThree) return false
        throw IllegalStateException("Modul panel tidak dikenal (kode tidak cocok dengan 3-slot, 4-slot, atau 5-slot).")
    }

    private fun toFourSlot(ko: ByteArray) {
        fromFiveSlot(ko)
        if (!isFourSlotModule(ko)) {
            for (chunk in ADV_SLOT4_DIFF) {
                val bytes = hexToBytes(chunk.targetHex)
                System.arraycopy(bytes, 0, ko, chunk.offset, bytes.size)
            }
        }
    }

    private fun toThreeSlot(ko: ByteArray) {
        fromFiveSlot(ko)
        if (isFourSlotModule(ko)) {
            for (chunk in ADV_SLOT4_DIFF) {
                val bytes = hexToBytes(chunk.threeHex)
                System.arraycopy(bytes, 0, ko, chunk.offset, bytes.size)
            }
        }
    }

    private fun readFourthSlotHz(ko: ByteArray): Int {
        if (!isFourSlotModule(ko)) return 30
        val vt = ((readU32(ko, VT4_OFFSETS[2]) ushr 5) and 0xffffL).toInt()
        return ((readU32(ko, MODE_OFFSETS[0]).toDouble() * 1000.0) / (1108.0 * vt)).roundToInt()
    }

    private fun readFifthSlotHz(ko: ByteArray, offsets: IntArray, refSlot: Int): Int {
        val vt = ((readU32(ko, offsets[2]) ushr 5) and 0xffffL).toInt()
        return ((readU32(ko, MODE_OFFSETS[refSlot]).toDouble() * 1000.0) / (1108.0 * vt)).roundToInt()
    }

    private fun readSlot(ko: ByteArray, s: Int): SlotTiming {
        val m = MODE_OFFSETS[s]
        val clock = readU32(ko, m)
        val hd = readU16(ko, m + 4)
        val ht = readU16(ko, m + 10)
        val vd = readU16(ko, m + 14)
        val vss = readU16(ko, m + 16)
        val vse = readU16(ko, m + 18)
        val vt = readU16(ko, m + 20)
        if (hd != 1080 || ht != 1108 || vd != 2460) {
            throw IllegalStateException("Modul panel tidak dikenal (timing mode tidak cocok).")
        }
        val w = readU32(ko, CMP_OFFSETS[s])
        if ((w and (0xfffL shl 10).inv()) != 0x7100001fL) {
            throw IllegalStateException("Modul panel tidak dikenal (kode pembanding berbeda).")
        }
        val hz = ((clock.toDouble() * 1000.0) / (ht.toDouble() * vt.toDouble())).roundToInt()
        val cmpHz = ((w ushr 10) and 0xfffL).toInt()
        if (hz != cmpHz) {
            throw IllegalStateException("Slot ${s + 1} tidak konsisten.")
        }
        val q = extBase(s)
        val pll = readU32(ko, q + 4)
        val dr = readU32(ko, q + 8)
        val dyn = readU32(ko, q + 92)
        if (readU32(ko, EXT_OFFSETS[s]) != (vss - vd).toLong() || dr != dyn || abs(pll * 2L - dr) > 1L) {
            throw IllegalStateException("Slot ${s + 1}: ext_params tidak cocok.")
        }
        return SlotTiming(hz, clock, ht, vd, vss, vse, vt)
    }

    private fun setSlot(ko: ByteArray, s: Int, hz: Int, f: Double, c: SlotTiming): PatchedSlotInfo {
        val vbp = c.vt - c.vse
        val vsa = c.vse - c.vss
        val q = extBase(s)
        val vmin = c.vd + vsa + vbp + 32

        var clock = (STOCK_CLOCK[s].toDouble() * f).roundToInt().toLong()
        var vt = ((clock.toDouble() * 1000.0) / (c.ht.toDouble() * hz.toDouble())).roundToInt()
        if (vt < vmin) {
            vt = vmin
            clock = ((c.ht.toDouble() * vt.toDouble() * hz.toDouble()) / 1000.0).roundToInt().toLong()
        }
        if (vt > 65535) {
            vt = 65535
            clock = ((c.ht.toDouble() * vt.toDouble() * hz.toDouble()) / 1000.0).roundToInt().toLong()
        }

        val dr = (STOCK_RATE.toDouble() * f).roundToInt().toLong()
        val vse = vt - vbp
        val vss = vse - vsa
        val vfp = vss - c.vd

        writeU32(ko, MODE_OFFSETS[s], clock)
        writeU16(ko, MODE_OFFSETS[s] + 16, vss)
        writeU16(ko, MODE_OFFSETS[s] + 18, vse)
        writeU16(ko, MODE_OFFSETS[s] + 20, vt)
        writeU32(ko, EXT_OFFSETS[s], vfp.toLong())
        writeU32(ko, q + 4, (dr.toDouble() / 2.0).roundToInt().toLong())
        writeU32(ko, q + 8, dr)
        writeU32(ko, q + 92, dr)
        writeU32(ko, CMP_OFFSETS[s], 0x7100001fL or (hz.toLong() shl 10))
        return PatchedSlotInfo("Slot ${s + 1}", hz, vfp, clock, dr)
    }

    fun analyze(img: ByteArray): VendorBootContext {
        if (img.size < PAGE || String(img, 0, 8, Charsets.US_ASCII) != "VNDRBOOT") {
            throw IllegalStateException("Bukan image vendor_boot (magic VNDRBOOT tidak ditemukan).")
        }
        val ver = readU32(img, 8).toInt()
        if (ver != 4) {
            throw IllegalStateException("Hanya header vendor_boot v4 yang didukung (terdeteksi v$ver).")
        }

        val rsz = readU32(img, 24).toInt()
        val dtbsz = readU32(img, 2100).toInt()
        val tsz = readU32(img, 2112).toInt()
        val en = readU32(img, 2116).toInt()
        val es = readU32(img, 2120).toInt()
        val bsz = readU32(img, 2124).toInt()
        val tOff = PAGE + alignPage(rsz) + alignPage(dtbsz)

        val ents = ArrayList<RamdiskEntry>(en)
        for (i in 0 until en) {
            val o = tOff + i * es
            ents.add(RamdiskEntry(readU32(img, o).toInt(), readU32(img, o + 4).toInt()))
        }

        val hasAvbFooter = img.size >= 64 &&
            String(img, img.size - 64, 4, Charsets.US_ASCII) == "AVBf"

        for (ei in 0 until en) {
            val e = ents[ei]
            val fo = PAGE + e.off
            if (!isLz4Legacy(img, fo)) continue

            val blocks = ArrayList<Pair<Int, Int>>()
            var p = fo + 4
            while (p + 4 <= fo + e.size) {
                val sz = readU32(img, p).toInt()
                blocks.add(Pair(p + 4, sz))
                p += 4 + sz
            }

            val big = ByteArray(blocks.size * BLOCK_SIZE)
            val lens = IntArray(blocks.size)
            for (i in blocks.indices) {
                val (s, sz) = blocks[i]
                lens[i] = lz4Decode(img, s, s + sz, big, i * BLOCK_SIZE) - i * BLOCK_SIZE
            }

            var pos = 0
            var koOff = -1
            while (pos + 110 < big.size && String(big, pos, 6, Charsets.US_ASCII) == "070701") {
                fun field(k: Int): Int =
                    String(big, pos + 6 + 8 * k, 8, Charsets.US_ASCII).toInt(16)
                val fsz = field(6)
                val nsz = field(11)
                val nameLen = if (nsz > 0) nsz - 1 else 0
                val name = String(big, pos + 110, nameLen, Charsets.UTF_8)
                val p2 = (pos + 110 + nsz + 3) and 3.inv()
                if (name.endsWith(KO_NAME)) {
                    koOff = p2
                    if (fsz != KO_LEN) {
                        throw IllegalStateException("Ukuran modul $KO_NAME berbeda ($fsz vs $KO_LEN byte).")
                    }
                    break
                }
                if (name == "TRAILER!!!") break
                pos = (p2 + fsz + 3) and 3.inv()
            }

            if (koOff < 0) continue
            val ko = big.copyOfRange(koOff, koOff + KO_LEN)
            val cur = intArrayOf(
                readSlot(ko, 0).hz,
                readSlot(ko, 1).hz,
                readSlot(ko, 2).hz,
            )
            val isFive = isFiveSlotModule(ko)
            val isFour = isFourSlotModule(ko)
            val slotMode = when {
                isFive -> 5
                isFour -> 4
                else -> 3
            }
            val curFourHz = if (isFive) readFifthSlotHz(ko, V5_30_OFFSETS, 0) else readFourthSlotHz(ko)
            val curFiveHz = if (isFive) readFifthSlotHz(ko, V5_144_OFFSETS, 2) else 144

            return VendorBootContext(
                img = img,
                rsz = rsz,
                dtbsz = dtbsz,
                tsz = tsz,
                en = en,
                es = es,
                bsz = bsz,
                tOff = tOff,
                ents = ents,
                ei = ei,
                blocks = blocks,
                big = big,
                lens = lens,
                koOff = koOff,
                ko = ko,
                cur = cur,
                isFourSlot = isFour,
                isFiveSlot = isFive,
                slotMode = slotMode,
                curFourHz = curFourHz,
                curFiveHz = curFiveHz,
                hasAvbFooter = hasAvbFooter,
            )
        }

        throw IllegalStateException("Modul panel $KO_NAME tidak ditemukan di vendor_boot Advan X1 ini.")
    }

    /**
     * Patch Advan X1 ICNL9922 vendor_boot.
     * - 3-slot: hz = [slot1, slot2, slot3]
     * - 4-slot: hz = [slot1, slot2, slot3, slot0]
     * - 5-slot: hz = [slot1, slot2, slot3, slot0, slot4]
     * - bootSlot: internal index inside `hz` placed into physical Slot 1 (boot animation),
     *   or null for auto (closest active Hz >= 30 to 60 Hz, fallback highest active Hz).
     */
    fun patch(
        ctx: VendorBootContext,
        hz: IntArray,
        bootSlot: Int? = null,
        log: (String) -> Unit,
    ): Result {
        if (hz.size !in listOf(3, 4, 5)) {
            throw IllegalArgumentException("Jumlah slot harus 3, 4, atau 5.")
        }
        if (hz.toSet().size != hz.size) {
            throw IllegalArgumentException("Semua angka refresh rate harus berbeda satu sama lain.")
        }
        if (hz.any { it < MIN_REFRESH_HZ || it > MAX_REFRESH_HZ }) {
            throw IllegalArgumentException(
                "Refresh rate harus bilangan bulat antara $MIN_REFRESH_HZ sampai $MAX_REFRESH_HZ Hz.",
            )
        }

        val isFive = hz.size == 5
        val isFour = hz.size == 4
        val slotMode = hz.size

        fun slotName(idx: Int): String = when (idx) {
            3 -> "Slot 0"
            4 -> "Slot 4"
            else -> "Slot ${idx + 1}"
        }

        val bootInternalIdx = if (bootSlot == null) {
            var chosen = 0
            var bestDist = Int.MAX_VALUE
            for (i in hz.indices) {
                val h = hz[i]
                if (h >= 30) {
                    val d = abs(h - 60)
                    if (d < bestDist) {
                        bestDist = d
                        chosen = i
                    }
                }
            }
            if (bestDist == Int.MAX_VALUE) {
                for (i in 1 until hz.size) {
                    if (hz[i] > hz[chosen]) chosen = i
                }
            }
            chosen
        } else {
            if (bootSlot !in hz.indices) {
                throw IllegalArgumentException("Slot mode boot harus salah satu slot yang aktif.")
            }
            bootSlot
        }

        val bootHz = hz[bootInternalIdx]
        val bootSlotLabel = slotName(bootInternalIdx)
        val hwHz = hz.copyOf()
        if (bootInternalIdx != 0) {
            val tmp = hwHz[0]
            hwHz[0] = hwHz[bootInternalIdx]
            hwHz[bootInternalIdx] = tmp
            log("Mode boot (animasi boot): $bootHz Hz ($bootSlotLabel ditukar ke Slot 1 fisik panel)")
        } else {
            log("Mode boot (animasi boot): $bootHz Hz ($bootSlotLabel → Slot 1 fisik panel)")
        }

        val img = ctx.img
        val big = ctx.big.copyOf()
        val ko = ctx.ko.copyOf()
        var factor = 1.0
        val baseInfo: List<PatchedSlotInfo>
        var slot0Info: PatchedSlotInfo? = null
        var slot4Info: PatchedSlotInfo? = null

        if (isFive) {
            fromFiveSlot(ko)
            if (isFourSlotModule(ko)) {
                for (chunk in ADV_SLOT4_DIFF) {
                    val bytes = hexToBytes(chunk.threeHex)
                    System.arraycopy(bytes, 0, ko, chunk.offset, bytes.size)
                }
            }
            for (chunk in ADV_SLOT5_DIFF) {
                val bytes = hexToBytes(chunk.targetHex)
                System.arraycopy(bytes, 0, ko, chunk.offset, bytes.size)
            }

            val cs = Array(3) { readSlot(ko, it) }
            val refs = intArrayOf(0, 1, 2, 0, 2)
            for (i in hwHz.indices) {
                val s = refs[i]
                val c = cs[s]
                val need = (c.ht.toDouble() * (c.vd + (c.vt - c.vse) + (c.vse - c.vss) + 32) * hwHz[i]) /
                    (STOCK_CLOCK[s].toDouble() * 1000.0)
                if (need > 1.0005 && need > factor) factor = need
            }

            baseInfo = List(3) { x -> setSlot(ko, x, hwHz[x], factor, cs[x]) }

            fun writeExtra(offsets: IntArray, idx: Int, label: String): PatchedSlotInfo {
                val s = refs[idx]
                val c = cs[s]
                val h = hwHz[idx]
                val clock = readU32(ko, MODE_OFFSETS[s])
                val vbp = c.vt - c.vse
                val vsa = c.vse - c.vss
                val vt = ((clock.toDouble() * 1000.0) / (c.ht.toDouble() * h.toDouble())).roundToInt()
                val vse = vt - vbp
                val vss = vse - vsa
                if (vss - c.vd < 32 || vt > 65535) {
                    throw IllegalStateException("$label: $h Hz di luar batas timing (VFP ${vss - c.vd}, vtotal $vt).")
                }
                val vals = intArrayOf(vss, vse, vt)
                for (k in vals.indices) {
                    writeU32(ko, offsets[k], 0x52800008L or (vals[k].toLong() shl 5))
                }
                return PatchedSlotInfo(label, h, vss - c.vd, clock, readU32(ko, extBase(s) + 8))
            }

            slot0Info = writeExtra(V5_30_OFFSETS, 3, "Slot 0")
            slot4Info = writeExtra(V5_144_OFFSETS, 4, "Slot 4")
        } else {
            if (isFour) toFourSlot(ko) else toThreeSlot(ko)
            val cs = Array(3) { readSlot(ko, it) }
            for (i in hwHz.indices) {
                val s = if (i == 3) 0 else i
                val c = cs[s]
                val need = (c.ht.toDouble() * (c.vd + (c.vt - c.vse) + (c.vse - c.vss) + 32) * hwHz[i]) /
                    (STOCK_CLOCK[s].toDouble() * 1000.0)
                if (need > 1.0005 && need > factor) factor = need
            }

            baseInfo = List(3) { x -> setSlot(ko, x, hwHz[x], factor, cs[x]) }

            if (isFour) {
                val m = cs[0]
                val h = hwHz[3]
                val first = baseInfo[0]
                val vbp = m.vt - m.vse
                val vsa = m.vse - m.vss
                val vt = ((first.clock.toDouble() * 1000.0) / (m.ht.toDouble() * h.toDouble())).roundToInt()
                val vse = vt - vbp
                val vss = vse - vsa
                if (vss - m.vd < 32 || vt > 65535) {
                    throw IllegalStateException("Slot 0: $h Hz di luar batas timing (VFP ${vss - m.vd}, vtotal $vt).")
                }
                val vals = intArrayOf(vss, vse, vt)
                for (k in vals.indices) {
                    writeU32(ko, VT4_OFFSETS[k], 0x52800008L or (vals[k].toLong() shl 5))
                }
                slot0Info = PatchedSlotInfo("Slot 0", h, vss - m.vd, first.clock, first.dr)
            }
        }

        var firstDiff = -1
        var lastDiff = -1
        for (i in 0 until KO_LEN) {
            if (ko[i] != ctx.ko[i]) {
                if (firstDiff < 0) firstDiff = i
                lastDiff = i
            }
        }
        if (firstDiff < 0) {
            throw IllegalStateException("Tidak ada perubahan pada modul panel (mode dan nilai Hz sama dengan input).")
        }

        System.arraycopy(ko, 0, big, ctx.koOff, KO_LEN)
        val t0 = (ctx.koOff + firstDiff) / BLOCK_SIZE
        val t1 = (ctx.koOff + lastDiff) / BLOCK_SIZE
        val parts = ArrayList<ByteArray>(ctx.blocks.size)

        for (i in ctx.blocks.indices) {
            val (s, sz) = ctx.blocks[i]
            if (i in t0..t1) {
                val rawLen = ctx.lens[i]
                val raw = big.copyOfRange(i * BLOCK_SIZE, i * BLOCK_SIZE + rawLen)
                val compressed = lz4Encode(raw, rawLen)
                val check = ByteArray(BLOCK_SIZE)
                val decodedLen = lz4Decode(compressed, 0, compressed.size, check, 0)
                if (decodedLen != rawLen) {
                    throw IllegalStateException("Verifikasi kompresi LZ4 gagal pada blok $i (panjang beda).")
                }
                for (k in 0 until rawLen) {
                    if (check[k] != raw[k]) {
                        throw IllegalStateException("Verifikasi kompresi LZ4 gagal pada blok $i (offset $k).")
                    }
                }
                log("Blok $i: $sz → ${compressed.size} byte (LZ4 verified)")
                parts.add(compressed)
            } else {
                parts.add(img.copyOfRange(s, s + sz))
            }
        }

        val fragLen = 4 + parts.sumOf { 4 + it.size }
        val frag = ByteArray(fragLen)
        System.arraycopy(LZ4_LEGACY_MAGIC, 0, frag, 0, 4)
        var off = 4
        for (part in parts) {
            writeU32(frag, off, part.size.toLong())
            System.arraycopy(part, 0, frag, off + 4, part.size)
            off += 4 + part.size
        }

        val ei = ctx.ei
        val entry = ctx.ents[ei]
        val delta = frag.size - entry.size
        val newRsz = ctx.rsz + delta
        val pf = PAGE + entry.off
        val out = ByteArray(img.size)

        System.arraycopy(img, 0, out, 0, PAGE)
        writeU32(out, 24, newRsz.toLong())
        System.arraycopy(img, PAGE, out, PAGE, pf - PAGE)
        System.arraycopy(frag, 0, out, pf, frag.size)

        val after = entry.off + entry.size
        val tailLen = ctx.rsz - after
        if (tailLen > 0) {
            System.arraycopy(img, PAGE + after, out, PAGE + after + delta, tailLen)
        }

        val dtbOld = PAGE + alignPage(ctx.rsz)
        val dtbNew = PAGE + alignPage(newRsz)
        if (ctx.dtbsz > 0) {
            System.arraycopy(img, dtbOld, out, dtbNew, ctx.dtbsz)
        }

        val tableOld = ctx.tOff
        val tableNew = dtbNew + alignPage(ctx.dtbsz)
        val tab = img.copyOfRange(tableOld, tableOld + ctx.tsz)
        for (i in 0 until ctx.en) {
            val q = i * ctx.es
            if (i == ei) {
                writeU32(tab, q, frag.size.toLong())
            } else if (ctx.ents[i].off >= after) {
                writeU32(tab, q + 4, (ctx.ents[i].off + delta).toLong())
            }
        }
        System.arraycopy(tab, 0, out, tableNew, ctx.tsz)

        if (ctx.bsz > 0) {
            val bootCfgOld = tableOld + alignPage(ctx.tsz)
            System.arraycopy(img, bootCfgOld, out, tableNew + alignPage(ctx.tsz), ctx.bsz)
        }

        val end = tableNew + alignPage(ctx.tsz) + (if (ctx.bsz > 0) alignPage(ctx.bsz) else 0)
        val maxEnd = img.size - (if (ctx.hasAvbFooter) PAGE else 0)
        if (end > maxEnd) {
            throw IllegalStateException("Ukuran image hasil melebihi kapasitas partisi vendor_boot.")
        }

        if (ctx.hasAvbFooter) {
            val ft = img.size - 64
            val vbmetaOff = readU32BE(img, ft + 24).toInt()
            val vbmetaSize = readU32BE(img, ft + 32).toInt()
            if (vbmetaOff + vbmetaSize > img.size || end + vbmetaSize > img.size - PAGE) {
                throw IllegalStateException("Image hasil tidak muat untuk menyalin blok AVB vbmeta.")
            }
            System.arraycopy(img, img.size - PAGE, out, img.size - PAGE, PAGE)
            System.arraycopy(img, vbmetaOff, out, end, vbmetaSize)
            writeU32BE(out, ft + 16, end.toLong())
            writeU32BE(out, ft + 24, end.toLong())
        }

        log(
            "Ukuran image tetap ${out.size} byte (footer AVB ${
                if (ctx.hasAvbFooter) "dipertahankan & vbmeta diselaraskan" else "tidak ada"
            })",
        )

        val orderedInfo = when {
            isFive && slot0Info != null && slot4Info != null -> listOf(
                slot0Info,
                baseInfo[0].copy(slotLabel = "Slot 1 (boot)"),
                baseInfo[1].copy(slotLabel = "Slot 2"),
                baseInfo[2].copy(slotLabel = "Slot 3"),
                slot4Info,
            )
            isFour && slot0Info != null -> listOf(
                slot0Info,
                baseInfo[0].copy(slotLabel = "Slot 1 (boot)"),
                baseInfo[1].copy(slotLabel = "Slot 2"),
                baseInfo[2].copy(slotLabel = "Slot 3"),
            )
            else -> listOf(
                baseInfo[0].copy(slotLabel = "Slot 1 (boot)"),
                baseInfo[1],
                baseInfo[2],
            )
        }
        val orderedHz = when {
            isFive -> listOf(hwHz[3], hwHz[0], hwHz[1], hwHz[2], hwHz[4])
            isFour -> listOf(hwHz[3], hwHz[0], hwHz[1], hwHz[2])
            else -> listOf(hwHz[0], hwHz[1], hwHz[2])
        }

        return Result(
            out = out,
            info = orderedInfo,
            factor = factor,
            slotMode = slotMode,
            orderedHz = orderedHz,
            bootHz = bootHz,
            bootSlotLabel = bootSlotLabel,
            hasAvbFooter = ctx.hasAvbFooter,
        )
    }
}
