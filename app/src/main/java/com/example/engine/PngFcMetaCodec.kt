package com.example.engine

import com.example.model.AtlasPartSlot
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType
import com.example.model.AtlasSlotBox
import com.example.model.RigFitConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Pure-Kotlin W3C PNG `tEXt` chunk codec for FrameCraft Studio `fcMeta` lossless metadata,
 * plus 2-Path PNG Atlas Import pixel helpers (`alpha > 4` + 1px anti-alias pad scan,
 * 4-corner solid-BG BFS flood removal, and modular-atlas vs full-body cutout detection).
 *
 * Uses IEEE 802.3 CRC32 (`0xEDB88320`) with ZERO `android.*` dependencies so every byte-level
 * chunk read/write and pixel import path is 100% Pure-JVM unit-testable.
 */
data class PngFcMeta(
    val v: Int = 1,
    val name: String = "CustomHero",
    val angle: String = "THREE_QUARTER_FRONT",
    val schema: String = AtlasSchemaType.STUDIO_V1_36.id,
    val geo: Map<String, Float> = emptyMap(),
    val rigFit: RigFitConfig = RigFitConfig(),
    val boxes: Map<String, AtlasSlotBox> = emptyMap()
)

enum class PngAtlasImportMode {
    FC_META_EXACT,
    MODULAR_AUTO_CLEAN,
    FULL_BODY_CUTOUT
}

data class PngPixelImportAnalysis(
    val mode: PngAtlasImportMode,
    val detectedSchema: AtlasSchemaType,
    val fcMeta: PngFcMeta?,
    val backgroundPixelsRemoved: Int,
    val activeSlotBoxes: Map<AtlasPartSlot, AtlasSlotBox>
)

object PngFcMetaCodec {

    private const val FC_META_KEY = "fcMeta"
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }
    private val metaAdapter by lazy {
        moshi.adapter(PngFcMeta::class.java)
    }

    /** Precomputed IEEE 802.3 CRC32 table (polynomial `0xEDB88320`). */
    private val crcTable: IntArray by lazy {
        IntArray(256) { i ->
            var c = i
            repeat(8) {
                c = if ((c and 1) != 0) {
                    (c ushr 1) xor 0xEDB88320.toInt()
                } else {
                    c ushr 1
                }
            }
            c
        }
    }

    /** Pure-Kotlin IEEE CRC32 over `[offset, offset + length)` using polynomial `0xEDB88320`. */
    fun computeCrc32(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Int {
        var crc = 0xFFFFFFFF.toInt()
        val end = (offset + length).coerceAtMost(bytes.size)
        for (i in offset.coerceAtLeast(0) until end) {
            val b = bytes[i].toInt() and 0xFF
            crc = (crc ushr 8) xor crcTable[(crc xor b) and 0xFF]
        }
        return crc xor 0xFFFFFFFF.toInt()
    }

    fun hasValidPngSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        for (i in 0 until 8) {
            if (bytes[i] != PNG_SIGNATURE[i]) return false
        }
        return true
    }

    /**
     * Injects a W3C-compliant PNG `tEXt` chunk (`fcMeta\0<urlEncodedJson>`) right before `IEND`.
     * Replaces any existing `fcMeta` chunk cleanly so repeated saves never bloat the PNG.
     */
    fun injectFcMetaIntoPngBytes(pngBytes: ByteArray, meta: PngFcMeta): ByteArray {
        if (!hasValidPngSignature(pngBytes)) return pngBytes

        val sanitizedMeta = meta.copy(rigFit = meta.rigFit.sanitized())
        val rawJson = metaAdapter.toJson(sanitizedMeta)
        val encodedJson = URLEncoder.encode(rawJson, "UTF-8").replace("+", "%20")
        val keyBytes = FC_META_KEY.toByteArray(Charsets.ISO_8859_1)
        val valBytes = encodedJson.toByteArray(Charsets.ISO_8859_1)

        val chunkData = ByteArray(keyBytes.size + 1 + valBytes.size)
        System.arraycopy(keyBytes, 0, chunkData, 0, keyBytes.size)
        chunkData[keyBytes.size] = 0
        System.arraycopy(valBytes, 0, chunkData, keyBytes.size + 1, valBytes.size)

        val out = ByteArrayOutputStream(pngBytes.size + chunkData.size + 16)
        out.write(PNG_SIGNATURE)

        var pos = 8
        var inserted = false
        while (pos + 12 <= pngBytes.size) {
            val len = readIntBE(pngBytes, pos)
            if (len < 0 || pos + 12L + len > pngBytes.size) {
                // Truncated/corrupt PNG: return original untouched
                return pngBytes
            }
            val type = String(pngBytes, pos + 4, 4, Charsets.ISO_8859_1)
            val totalChunkLen = 12 + len

            // Skip any previous fcMeta tEXt chunk to prevent duplication
            if (type == "tEXt" && isFcMetaChunk(pngBytes, pos + 8, len)) {
                pos += totalChunkLen
                continue
            }

            if (type == "IEND" && !inserted) {
                writeChunk(out, "tEXt", chunkData)
                inserted = true
            }
            out.write(pngBytes, pos, totalChunkLen)
            pos += totalChunkLen
        }

        if (!inserted) {
            writeChunk(out, "tEXt", chunkData)
        }
        return out.toByteArray()
    }

    /**
     * Extracts and decodes the `fcMeta` W3C PNG `tEXt` chunk if present and valid.
     * Validates chunk CRC32 so corrupted metadata never crashes import.
     */
    fun extractFcMetaFromPngBytes(pngBytes: ByteArray): PngFcMeta? {
        if (!hasValidPngSignature(pngBytes)) return null
        var pos = 8
        while (pos + 12 <= pngBytes.size) {
            val len = readIntBE(pngBytes, pos)
            if (len < 0 || pos + 12L + len > pngBytes.size) return null
            val type = String(pngBytes, pos + 4, 4, Charsets.ISO_8859_1)
            val dataOffset = pos + 8
            if (type == "tEXt" && isFcMetaChunk(pngBytes, dataOffset, len)) {
                val storedCrc = readIntBE(pngBytes, dataOffset + len)
                val computedCrc = computeCrc32(pngBytes, pos + 4, 4 + len)
                if (storedCrc != computedCrc) return null

                val nulIdx = FC_META_KEY.length
                val payloadLen = len - nulIdx - 1
                if (payloadLen <= 0) return null
                val encoded = String(pngBytes, dataOffset + nulIdx + 1, payloadLen, Charsets.ISO_8859_1)
                val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrElse { encoded }
                return runCatching {
                    metaAdapter.fromJson(decoded)?.let { parsed ->
                        parsed.copy(rigFit = parsed.rigFit.sanitized())
                    }
                }.getOrNull()
            }
            pos += 12 + len
        }
        return null
    }

    /**
     * Path 1 exact tight bounding box scanner (`alpha > 4` + 1px anti-alias pad clamped to ROI).
     */
    fun computeTightBoundsAlphaGt4(
        pixels: IntArray,
        width: Int,
        height: Int,
        roiX: Int = 0,
        roiY: Int = 0,
        roiW: Int = width,
        roiH: Int = height
    ): AtlasSlotBox? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val x0 = roiX.coerceIn(0, width - 1)
        val y0 = roiY.coerceIn(0, height - 1)
        val x1 = (roiX + roiW).coerceIn(x0 + 1, width)
        val y1 = (roiY + roiH).coerceIn(y0 + 1, height)

        var minX = x1
        var minY = y1
        var maxX = -1
        var maxY = -1

        for (y in y0 until y1) {
            val rowOff = y * width
            for (x in x0 until x1) {
                val alpha = (pixels[rowOff + x] ushr 24) and 0xFF
                if (alpha > 4) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null

        // Apply 1px anti-alias pad clamped strictly to ROI
        val padMinX = (minX - 1).coerceAtLeast(x0)
        val padMinY = (minY - 1).coerceAtLeast(y0)
        val padMaxX = (maxX + 1).coerceAtMost(x1 - 1)
        val padMaxY = (maxY + 1).coerceAtMost(y1 - 1)

        val scaleX = 2048f / width.toFloat()
        val scaleY = 2048f / height.toFloat()
        return AtlasSlotBox(
            x = padMinX * scaleX,
            y = padMinY * scaleY,
            w = (padMaxX - padMinX + 1) * scaleX,
            h = (padMaxY - padMinY + 1) * scaleY
        )
    }

    /**
     * Path 2 solid-background remover: samples the 4 corners; if at least 3 corners are opaque
     * and share a uniform background color, performs a 4-connected border BFS flood-fill clearing
     * matching background pixels to transparent (`0x00000000`) while preserving interior art.
     * Returns the count of removed pixels.
     */
    fun removeSolidCornerBackground(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int = 34
    ): Int {
        if (width < 4 || height < 4 || pixels.size < width * height) return 0
        val nativeRemoved = NativePixelTurbo.removeSolidCornerBackgroundArgb(pixels, width, height, tolerance)
        if (nativeRemoved >= 0) return nativeRemoved
        val corners = intArrayOf(
            pixels[0],
            pixels[width - 1],
            pixels[(height - 1) * width],
            pixels[(height - 1) * width + (width - 1)]
        )
        val opaqueCorners = corners.filter { ((it ushr 24) and 0xFF) >= 220 }
        if (opaqueCorners.size < 3) return 0

        val ref = opaqueCorners[0]
        val refR = (ref ushr 16) and 0xFF
        val refG = (ref ushr 8) and 0xFF
        val refB = ref and 0xFF

        // Ensure corners genuinely agree on a solid background color
        val agreeCount = opaqueCorners.count { px ->
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            abs(r - refR) + abs(g - refG) + abs(b - refB) <= tolerance * 2
        }
        if (agreeCount < 3) return 0

        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun matchesBg(idx: Int): Boolean {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (a <= 4) return false
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            return abs(r - refR) <= tolerance &&
                abs(g - refG) <= tolerance &&
                abs(b - refB) <= tolerance
        }

        fun enqueueIfBg(x: Int, y: Int) {
            val idx = y * width + x
            if (!visited[idx] && matchesBg(idx)) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until width) {
            enqueueIfBg(x, 0)
            enqueueIfBg(x, height - 1)
        }
        for (y in 0 until height) {
            enqueueIfBg(0, y)
            enqueueIfBg(width - 1, y)
        }

        var removed = 0
        while (head < tail) {
            val idx = queue[head++]
            pixels[idx] = 0
            removed++
            val x = idx % width
            val y = idx / width
            if (x > 0) enqueueIfBg(x - 1, y)
            if (x + 1 < width) enqueueIfBg(x + 1, y)
            if (y > 0) enqueueIfBg(x, y - 1)
            if (y + 1 < height) enqueueIfBg(x, y + 1)
        }
        return removed
    }

    /**
     * Heuristic classifier distinguishing a 4-band modular sprite atlas (parts separated into
     * multiple grid slots/bands with horizontal transparent dividers) from a single full-body
     * standing character cutout.
     */
    fun isModularAtlasSheet(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width < 32 || height < 32 || pixels.size < width * height) return false
        val aspect = width.toFloat() / height.toFloat()
        if (abs(aspect - 1f) > 0.15f) return false

        // Sample band divider rows (around 25%, 50%, 75% height) and check how many distinct
        // 36-slot or 30-slot boxes contain visible pixels.
        var populatedStudioSlots = 0
        val bandsOccupied = BooleanArray(4)
        for ((slot, box) in AtlasSchemaEngine.STUDIO_V1_BOXES) {
            val rx = ((box.x / 2048f) * width).toInt().coerceIn(0, width - 1)
            val ry = ((box.y / 2048f) * height).toInt().coerceIn(0, height - 1)
            val rw = ((box.w / 2048f) * width).toInt().coerceAtLeast(1)
            val rh = ((box.h / 2048f) * height).toInt().coerceAtLeast(1)
            if (regionHasAlphaGt4(pixels, width, height, rx, ry, rw, rh)) {
                populatedStudioSlots++
                val bandIdx = ((box.y / 512f).toInt()).coerceIn(0, 3)
                bandsOccupied[bandIdx] = true
            }
        }

        // Check transparent horizontal gutters around y=512 (25%) and y=1024 (50%) and y=1536 (75%)
        val gutterLines = intArrayOf((height * 0.25f).toInt(), (height * 0.50f).toInt(), (height * 0.75f).toInt())
        var cleanGutters = 0
        for (gy in gutterLines) {
            val rowOff = gy.coerceIn(0, height - 1) * width
            var opaqueCount = 0
            for (x in 0 until width step 2) {
                if (((pixels[rowOff + x] ushr 24) and 0xFF) > 16) opaqueCount++
            }
            if (opaqueCount < width / 40) cleanGutters++
        }
        return (populatedStudioSlots >= 4 && bandsOccupied.count { it } >= 2 && cleanGutters >= 1) ||
            (populatedStudioSlots >= 6 && cleanGutters >= 2)
    }

    /**
     * Full 2-Path PNG Atlas Import Analyzer:
     * - Path 1 (`fcMeta` present): restores exact `schema`, `rigFit`, and bit-exact slot boxes (`alpha > 4` + 1px pad).
     * - Path 2 (no `fcMeta`): performs 4-corner solid-BG removal, distinguishes modular atlas vs full-body cutout,
     *   and scans tight boxes for each populated slot cleanly.
     */
    fun analyzeImportedPng(
        pngBytes: ByteArray?,
        pixels: IntArray,
        width: Int,
        height: Int
    ): PngPixelImportAnalysis {
        val meta = pngBytes?.let { extractFcMetaFromPngBytes(it) }
        if (meta != null) {
            val schema = AtlasSchemaType.fromId(meta.schema)
            val slots = AtlasSchemaEngine.slotsForSchema(schema)
            val boxes = LinkedHashMap<AtlasPartSlot, AtlasSlotBox>()
            for (slot in slots) {
                val baseBox = AtlasSchemaEngine.boxForSlot(slot, schema, meta.boxes)
                val rx = ((baseBox.x / 2048f) * width).toInt()
                val ry = ((baseBox.y / 2048f) * height).toInt()
                val rw = ((baseBox.w / 2048f) * width).toInt().coerceAtLeast(1)
                val rh = ((baseBox.h / 2048f) * height).toInt().coerceAtLeast(1)
                val tight = computeTightBoundsAlphaGt4(pixels, width, height, rx, ry, rw, rh)
                if (tight != null) {
                    boxes[slot] = tight
                }
            }
            return PngPixelImportAnalysis(
                mode = PngAtlasImportMode.FC_META_EXACT,
                detectedSchema = schema,
                fcMeta = meta,
                backgroundPixelsRemoved = 0,
                activeSlotBoxes = boxes
            )
        }

        val removed = removeSolidCornerBackground(pixels, width, height)
        val isModular = isModularAtlasSheet(pixels, width, height)
        if (!isModular) {
            return PngPixelImportAnalysis(
                mode = PngAtlasImportMode.FULL_BODY_CUTOUT,
                detectedSchema = AtlasSchemaType.STUDIO_V1_36,
                fcMeta = null,
                backgroundPixelsRemoved = removed,
                activeSlotBoxes = emptyMap()
            )
        }

        val detectedBoxes = LinkedHashMap<AtlasPartSlot, AtlasSlotBox>()
        for (slot in AtlasSchemaEngine.slotsForSchema(AtlasSchemaType.STUDIO_V1_36)) {
            val baseBox = AtlasSchemaEngine.boxForSlot(slot, AtlasSchemaType.STUDIO_V1_36)
            val rx = ((baseBox.x / 2048f) * width).toInt()
            val ry = ((baseBox.y / 2048f) * height).toInt()
            val rw = ((baseBox.w / 2048f) * width).toInt().coerceAtLeast(1)
            val rh = ((baseBox.h / 2048f) * height).toInt().coerceAtLeast(1)
            val tight = computeTightBoundsAlphaGt4(pixels, width, height, rx, ry, rw, rh)
            if (tight != null) {
                detectedBoxes[slot] = tight
            }
        }
        return PngPixelImportAnalysis(
            mode = PngAtlasImportMode.MODULAR_AUTO_CLEAN,
            detectedSchema = AtlasSchemaType.STUDIO_V1_36,
            fcMeta = null,
            backgroundPixelsRemoved = removed,
            activeSlotBoxes = detectedBoxes
        )
    }

    private fun regionHasAlphaGt4(
        pixels: IntArray,
        width: Int,
        height: Int,
        rx: Int,
        ry: Int,
        rw: Int,
        rh: Int
    ): Boolean {
        val x0 = rx.coerceIn(0, width - 1)
        val y0 = ry.coerceIn(0, height - 1)
        val x1 = (rx + rw).coerceIn(x0 + 1, width)
        val y1 = (ry + rh).coerceIn(y0 + 1, height)
        val stepX = (rw / 12).coerceAtLeast(1)
        val stepY = (rh / 12).coerceAtLeast(1)
        var y = y0
        while (y < y1) {
            val rowOff = y * width
            var x = x0
            while (x < x1) {
                if (((pixels[rowOff + x] ushr 24) and 0xFF) > 4) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }

    private fun isFcMetaChunk(bytes: ByteArray, dataOffset: Int, len: Int): Boolean {
        if (len <= FC_META_KEY.length + 1) return false
        for (i in FC_META_KEY.indices) {
            if (bytes[dataOffset + i].toInt().toChar() != FC_META_KEY[i]) return false
        }
        return bytes[dataOffset + FC_META_KEY.length] == 0.toByte()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        writeIntBE(out, data.size)
        out.write(typeBytes)
        out.write(data)
        val crcInput = ByteArray(4 + data.size)
        System.arraycopy(typeBytes, 0, crcInput, 0, 4)
        System.arraycopy(data, 0, crcInput, 4, data.size)
        writeIntBE(out, computeCrc32(crcInput))
    }

    private fun readIntBE(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun writeIntBE(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }
}
