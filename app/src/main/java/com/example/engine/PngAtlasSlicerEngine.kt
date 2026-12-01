package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.example.model.*
import kotlin.math.*

/**
 * Pure-Kotlin pixel buffer representing a cropped transparent part or view slice.
 * ZERO `android.*` dependencies so all slicing, BG removal, BFS island grab, 9-pin bone cutting,
 * and 5-view splitting algorithms run 100% deterministically in Pure-JVM unit tests.
 */
data class PixelBuffer(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
    val srcX: Int = 0,
    val srcY: Int = 0,
    val srcW: Int = width,
    val srcH: Int = height
) {
    val isValid: Boolean get() = width > 0 && height > 0 && pixels.size >= width * height

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PixelBuffer) return false
        return width == other.width && height == other.height &&
            srcX == other.srcX && srcY == other.srcY &&
            srcW == other.srcW && srcH == other.srcH &&
            pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var r = pixels.contentHashCode()
        r = 31 * r + width
        r = 31 * r + height
        return r
    }
}

data class BgRemovalResult(
    val borderPixelsRemoved: Int,
    val innerPocketPixelsRemoved: Int,
    val skippedInnerPocketsForDarkBg: Boolean,
    val detectedBgLuminanceSum: Int
)

enum class SlicerSlotTab(val title: String, val slots: List<AtlasPartSlot>) {
    BODY(
        title = "Body (15)",
        slots = listOf(
            AtlasPartSlot.HEAD,
            AtlasPartSlot.NECK,
            AtlasPartSlot.CHEST_BODY,
            AtlasPartSlot.HAIR_FRONT,
            AtlasPartSlot.HAIR_BACK,
            AtlasPartSlot.R_UPPER_ARM,
            AtlasPartSlot.L_UPPER_ARM,
            AtlasPartSlot.R_LOWER_ARM,
            AtlasPartSlot.L_LOWER_ARM,
            AtlasPartSlot.R_UPPER_LEG,
            AtlasPartSlot.L_UPPER_LEG,
            AtlasPartSlot.R_LOWER_LEG,
            AtlasPartSlot.L_LOWER_LEG,
            AtlasPartSlot.R_FOOT,
            AtlasPartSlot.L_FOOT
        )
    ),
    FACE(
        title = "Face (12)",
        slots = listOf(
            AtlasPartSlot.EYE_WHITE,
            AtlasPartSlot.EYEBALL,
            AtlasPartSlot.EYELID,
            AtlasPartSlot.BROW_IDLE,
            AtlasPartSlot.BROW_HAPPY,
            AtlasPartSlot.BROW_ANGRY,
            AtlasPartSlot.BROW_SCARED,
            AtlasPartSlot.LIP_IDLE,
            AtlasPartSlot.LIP_HAPPY,
            AtlasPartSlot.LIP_ANGRY,
            AtlasPartSlot.LIP_SCARED,
            AtlasPartSlot.LIP_SHOCKED
        )
    ),
    HANDS_PLUS(
        title = "Hands+ (9)",
        slots = listOf(
            AtlasPartSlot.HAND_OPEN,
            AtlasPartSlot.L_HAND_OPEN,
            AtlasPartSlot.HAND_FIST,
            AtlasPartSlot.HAND_POINT,
            AtlasPartSlot.PROP_HAND_L,
            AtlasPartSlot.PROP_HAND_R,
            AtlasPartSlot.EAR,
            AtlasPartSlot.ACCESSORY,
            AtlasPartSlot.ACCESSORY_BODY
        )
    );

    companion object {
        val allOrderedSlots: List<AtlasPartSlot> by lazy { entries.flatMap { it.slots } }
    }
}

data class PinPoint(val x: Float, val y: Float)

/**
 * 9-Pin Auto-Cut skeleton in normalized `[0..1]` image coordinates.
 * Elbow and knee joints are automatically derived as midpoints along shoulder->hand and hip->foot.
 */
data class NinePinSkeleton(
    val headTop: PinPoint = PinPoint(0.50f, 0.08f),
    val neck: PinPoint = PinPoint(0.50f, 0.27f),
    val pelvis: PinPoint = PinPoint(0.50f, 0.56f),
    val rShoulder: PinPoint = PinPoint(0.36f, 0.32f),
    val rHand: PinPoint = PinPoint(0.24f, 0.60f),
    val lShoulder: PinPoint = PinPoint(0.64f, 0.32f),
    val lHand: PinPoint = PinPoint(0.76f, 0.60f),
    val rFoot: PinPoint = PinPoint(0.41f, 0.94f),
    val lFoot: PinPoint = PinPoint(0.59f, 0.94f)
) {
    fun asIndexedList(): List<Pair<String, PinPoint>> = listOf(
        "Head" to headTop,
        "Neck" to neck,
        "Pelvis" to pelvis,
        "R_Shld" to rShoulder,
        "R_Hand" to rHand,
        "L_Shld" to lShoulder,
        "L_Hand" to lHand,
        "R_Foot" to rFoot,
        "L_Foot" to lFoot
    )

    fun withPinUpdated(index: Int, pt: PinPoint): NinePinSkeleton {
        val clamped = PinPoint(pt.x.coerceIn(0.02f, 0.98f), pt.y.coerceIn(0.02f, 0.98f))
        return when (index) {
            0 -> copy(headTop = clamped)
            1 -> copy(neck = clamped)
            2 -> copy(pelvis = clamped)
            3 -> copy(rShoulder = clamped)
            4 -> copy(rHand = clamped)
            5 -> copy(lShoulder = clamped)
            6 -> copy(lHand = clamped)
            7 -> copy(rFoot = clamped)
            8 -> copy(lFoot = clamped)
            else -> this
        }
    }
}

data class ViewSpan(
    val orientation: CharacterOrientation,
    val startX: Int,
    val endX: Int
) {
    val width: Int get() = (endX - startX).coerceAtLeast(1)
}

data class AngleSlicerBank(
    val orientation: CharacterOrientation,
    val sourceBuffer: PixelBuffer? = null,
    val pickedParts: Map<AtlasPartSlot, PixelBuffer> = emptyMap(),
    val pins: NinePinSkeleton = NinePinSkeleton()
)

/**
 * Pure-Kotlin Smart PNG Slicer Core (ZERO Android runtime calls — 100% Pure-JVM testable).
 */
object PngAtlasSlicerCore {

    val TURNAROUND_ANGLES: List<CharacterOrientation> = listOf(
        CharacterOrientation.FRONT,
        CharacterOrientation.THREE_QUARTER_FRONT,
        CharacterOrientation.SIDE,
        CharacterOrientation.THREE_QUARTER_BACK,
        CharacterOrientation.BACK
    )

    /**
     * 4-Corner BFS Solid Background Removal WITH strict **Black-BG Safety Guard**:
     * - Pass 1 clears outer border-connected background matching the dominant 4-corner color.
     * - Pass 2 clears enclosed interior background pockets (e.g. white space between torso & arms
     *   or between legs) ONLY when `refR + refG + refB >= 75`. When the sheet has a dark/black
     *   background (`refR + refG + refB < 75`), Pass 2 is strictly SKIPPED so black hair, pupils,
     *   dark outfits, and ink outlines are NEVER eaten!
     */
    fun removeBackgroundWithBlackGuard(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int = 36,
        removeInnerPockets: Boolean = true
    ): BgRemovalResult {
        if (width < 4 || height < 4 || pixels.size < width * height) {
            return BgRemovalResult(0, 0, false, 0)
        }
        val corners = intArrayOf(
            pixels[0],
            pixels[width - 1],
            pixels[(height - 1) * width],
            pixels[(height - 1) * width + (width - 1)]
        )
        val opaqueCorners = corners.filter { ((it ushr 24) and 0xFF) >= 210 }
        if (opaqueCorners.size < 3) {
            return BgRemovalResult(0, 0, false, 0)
        }

        // Compute average corner RGB across agreeing corners
        val ref0 = opaqueCorners[0]
        val r0 = (ref0 ushr 16) and 0xFF
        val g0 = (ref0 ushr 8) and 0xFF
        val b0 = ref0 and 0xFF
        val agreeing = opaqueCorners.filter { px ->
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            abs(r - r0) + abs(g - g0) + abs(b - b0) <= tolerance * 2
        }
        if (agreeing.size < 3) {
            return BgRemovalResult(0, 0, false, 0)
        }

        val refR = agreeing.sumOf { (it ushr 16) and 0xFF } / agreeing.size
        val refG = agreeing.sumOf { (it ushr 8) and 0xFF } / agreeing.size
        val refB = agreeing.sumOf { it and 0xFF } / agreeing.size
        val lumSum = refR + refG + refB

        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun matchesBg(idx: Int, tol: Int): Boolean {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (a <= 4) return false
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            return abs(r - refR) <= tol && abs(g - refG) <= tol && abs(b - refB) <= tol
        }

        fun enqueue(x: Int, y: Int) {
            val idx = y * width + x
            if (!visited[idx] && matchesBg(idx, tolerance)) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        // Pass 1: Border-connected BFS flood clear
        for (x in 0 until width) {
            enqueue(x, 0)
            enqueue(x, height - 1)
        }
        for (y in 0 until height) {
            enqueue(0, y)
            enqueue(width - 1, y)
        }

        var borderRemoved = 0
        while (head < tail) {
            val idx = queue[head++]
            pixels[idx] = 0
            borderRemoved++
            val x = idx % width
            val y = idx / width
            if (x > 0) enqueue(x - 1, y)
            if (x + 1 < width) enqueue(x + 1, y)
            if (y > 0) enqueue(x, y - 1)
            if (y + 1 < height) enqueue(x, y + 1)
        }

        // Pass 2: BLACK-BG SAFETY GUARD (enclosed inner pockets ONLY if refR + refG + refB >= 75)
        if (!removeInnerPockets || lumSum < 75) {
            return BgRemovalResult(
                borderPixelsRemoved = borderRemoved,
                innerPocketPixelsRemoved = 0,
                skippedInnerPocketsForDarkBg = removeInnerPockets && lumSum < 75,
                detectedBgLuminanceSum = lumSum
            )
        }

        val strictTol = (tolerance * 0.70f).roundToInt().coerceIn(12, 30)
        var innerRemoved = 0
        val pocketVisited = BooleanArray(total)
        val pocketBuf = IntArray(total)
        val maxPocketArea = (total * 0.16f).toInt().coerceAtLeast(16)
        val minPocketArea = 6

        for (i in 0 until total) {
            if (pocketVisited[i] || !matchesBg(i, strictTol)) continue
            var pHead = 0
            var pTail = 0
            pocketVisited[i] = true
            pocketBuf[pTail++] = i
            while (pHead < pTail) {
                val cur = pocketBuf[pHead++]
                val cx = cur % width
                val cy = cur / width
                if (cx > 0) {
                    val n = cur - 1
                    if (!pocketVisited[n] && matchesBg(n, strictTol)) {
                        pocketVisited[n] = true
                        pocketBuf[pTail++] = n
                    }
                }
                if (cx + 1 < width) {
                    val n = cur + 1
                    if (!pocketVisited[n] && matchesBg(n, strictTol)) {
                        pocketVisited[n] = true
                        pocketBuf[pTail++] = n
                    }
                }
                if (cy > 0) {
                    val n = cur - width
                    if (!pocketVisited[n] && matchesBg(n, strictTol)) {
                        pocketVisited[n] = true
                        pocketBuf[pTail++] = n
                    }
                }
                if (cy + 1 < height) {
                    val n = cur + width
                    if (!pocketVisited[n] && matchesBg(n, strictTol)) {
                        pocketVisited[n] = true
                        pocketBuf[pTail++] = n
                    }
                }
            }
            if (pTail in minPocketArea..maxPocketArea) {
                for (k in 0 until pTail) {
                    pixels[pocketBuf[k]] = 0
                }
                innerRemoved += pTail
            }
        }

        return BgRemovalResult(
            borderPixelsRemoved = borderRemoved,
            innerPocketPixelsRemoved = innerRemoved,
            skippedInnerPocketsForDarkBg = false,
            detectedBgLuminanceSum = lumSum
        )
    }

    /**
     * 1-Tap Connected-Component BFS Island Grab (`tapRadius <= 10px`, `alpha > 40`, tight auto-crop).
     * Isolates ONLY the tapped pixel island so nearby body parts do not bleed into the cropped slot.
     */
    fun grabIslandAtPoint(
        src: PixelBuffer,
        tapX: Int,
        tapY: Int,
        maxTapRadiusPx: Int = 10,
        alphaThreshold: Int = 40
    ): PixelBuffer? {
        if (!src.isValid) return null
        val w = src.width
        val h = src.height
        val cx = tapX.coerceIn(0, w - 1)
        val cy = tapY.coerceIn(0, h - 1)

        // Find nearest opaque seed pixel within maxTapRadiusPx (<= 10px)
        var seedX = -1
        var seedY = -1
        var bestDistSq = Int.MAX_VALUE
        val r = maxTapRadiusPx.coerceIn(0, 10)
        for (dy in -r..r) {
            val y = cy + dy
            if (y !in 0 until h) continue
            val rowOff = y * w
            for (dx in -r..r) {
                val x = cx + dx
                if (x !in 0 until w) continue
                val distSq = dx * dx + dy * dy
                if (distSq > r * r || distSq >= bestDistSq) continue
                val a = (src.pixels[rowOff + x] ushr 24) and 0xFF
                if (a > alphaThreshold) {
                    bestDistSq = distSq
                    seedX = x
                    seedY = y
                }
            }
        }
        if (seedX < 0) return null

        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var qHead = 0
        var qTail = 0
        val seedIdx = seedY * w + seedX
        visited[seedIdx] = true
        queue[qTail++] = seedIdx

        var minX = seedX
        var maxX = seedX
        var minY = seedY
        var maxY = seedY

        while (qHead < qTail) {
            val idx = queue[qHead++]
            val x = idx % w
            val y = idx / w
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                    visited[n] = true
                    queue[qTail++] = n
                }
            }
            if (x + 1 < w) {
                val n = idx + 1
                if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                    visited[n] = true
                    queue[qTail++] = n
                }
            }
            if (y > 0) {
                val n = idx - w
                if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                    visited[n] = true
                    queue[qTail++] = n
                }
            }
            if (y + 1 < h) {
                val n = idx + w
                if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                    visited[n] = true
                    queue[qTail++] = n
                }
            }
        }

        // 1px anti-alias halo expansion for crisp edges
        val padMinX = (minX - 1).coerceAtLeast(0)
        val padMinY = (minY - 1).coerceAtLeast(0)
        val padMaxX = (maxX + 1).coerceAtMost(w - 1)
        val padMaxY = (maxY + 1).coerceAtMost(h - 1)
        val outW = padMaxX - padMinX + 1
        val outH = padMaxY - padMinY + 1
        val outPixels = IntArray(outW * outH)

        for (y in padMinY..padMaxY) {
            val dstRow = (y - padMinY) * outW
            val srcRow = y * w
            for (x in padMinX..padMaxX) {
                val idx = srcRow + x
                val include = visited[idx] || (
                    ((src.pixels[idx] ushr 24) and 0xFF) > 4 && (
                        (x > 0 && visited[idx - 1]) ||
                            (x + 1 < w && visited[idx + 1]) ||
                            (y > 0 && visited[idx - w]) ||
                            (y + 1 < h && visited[idx + w])
                        )
                    )
                if (include) {
                    outPixels[dstRow + (x - padMinX)] = src.pixels[idx]
                }
            }
        }

        return PixelBuffer(
            pixels = outPixels,
            width = outW,
            height = outH,
            srcX = padMinX,
            srcY = padMinY,
            srcW = outW,
            srcH = outH
        )
    }

    /**
     * Custom Drag-Box Crop (`>= 12px` in both width and height) with tight `alpha > 4` + 1px auto-trim.
     */
    fun cropBoxAutoTrim(
        src: PixelBuffer,
        boxX0: Int,
        boxY0: Int,
        boxX1: Int,
        boxY1: Int,
        minDragPx: Int = 12
    ): PixelBuffer? {
        if (!src.isValid) return null
        val x0 = min(boxX0, boxX1).coerceIn(0, src.width - 1)
        val y0 = min(boxY0, boxY1).coerceIn(0, src.height - 1)
        val x1 = max(boxX0, boxX1).coerceIn(x0, src.width)
        val y1 = max(boxY0, boxY1).coerceIn(y0, src.height)
        if ((x1 - x0) < minDragPx || (y1 - y0) < minDragPx) return null

        var minX = x1
        var minY = y1
        var maxX = -1
        var maxY = -1
        for (y in y0 until y1) {
            val rowOff = y * src.width
            for (x in x0 until x1) {
                if (((src.pixels[rowOff + x] ushr 24) and 0xFF) > 4) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null

        val padMinX = (minX - 1).coerceAtLeast(x0)
        val padMinY = (minY - 1).coerceAtLeast(y0)
        val padMaxX = (maxX + 1).coerceAtMost(x1 - 1)
        val padMaxY = (maxY + 1).coerceAtMost(y1 - 1)
        val outW = padMaxX - padMinX + 1
        val outH = padMaxY - padMinY + 1
        val outPixels = IntArray(outW * outH)
        for (y in 0 until outH) {
            System.arraycopy(src.pixels, (padMinY + y) * src.width + padMinX, outPixels, y * outW, outW)
        }
        return PixelBuffer(outPixels, outW, outH, padMinX, padMinY, outW, outH)
    }

    /**
     * Symmetry-Aware 15-Part Dual-Side `autoDetectPickParts` for modular part sheets:
     * Finds all connected opaque islands (`alpha > 40`, area >= 24px), sorts them by vertical body
     * zone (top = Head/Hair/Neck, middle = Torso & R/L Arms, bottom = R/L Legs & Feet) and horizontal
     * symmetry (`cx < midX` -> Right character side, `cx >= midX` -> Left character side).
     */
    fun autoDetectPickParts(src: PixelBuffer, alphaThreshold: Int = 40): Map<AtlasPartSlot, PixelBuffer> {
        if (!src.isValid) return emptyMap()
        val islands = extractAllIslands(src, alphaThreshold, minAreaPx = 24)
        if (islands.isEmpty()) return emptyMap()

        val result = LinkedHashMap<AtlasPartSlot, PixelBuffer>()
        val midX = src.width * 0.5f

        // Compute global vertical bounds across all islands for relative height bands
        val topY = islands.minOf { it.srcY }.toFloat()
        val botY = islands.maxOf { it.srcY + it.srcH }.toFloat()
        val spanY = (botY - topY).coerceAtLeast(1f)

        val remaining = islands.toMutableList()
        fun claim(slot: AtlasPartSlot, predicate: (PixelBuffer) -> Boolean, score: (PixelBuffer) -> Float) {
            if (slot in result) return
            val best = remaining.filter(predicate).maxByOrNull(score) ?: return
            result[slot] = best
            remaining.remove(best)
        }

        // 1. Head: upper band (normY < 0.38), closest to center X and large area
        claim(
            AtlasPartSlot.HEAD,
            predicate = { ((it.srcY + it.srcH * 0.5f) - topY) / spanY < 0.40f },
            score = { (it.width * it.height).toFloat() - abs((it.srcX + it.width * 0.5f) - midX) * 6f }
        )

        // 2. Torso / Chest: mid-upper band (0.28..0.68), centered and widest/largest
        claim(
            AtlasPartSlot.CHEST_BODY,
            predicate = {
                val ny = ((it.srcY + it.srcH * 0.5f) - topY) / spanY
                ny in 0.25f..0.72f
            },
            score = { (it.width * it.height).toFloat() - abs((it.srcX + it.width * 0.5f) - midX) * 8f }
        )

        // 3. Neck: small centered piece between head & torso
        val headBuf = result[AtlasPartSlot.HEAD]
        val torsoBuf = result[AtlasPartSlot.CHEST_BODY]
        if (headBuf != null && torsoBuf != null) {
            claim(
                AtlasPartSlot.NECK,
                predicate = {
                    val cy = it.srcY + it.srcH * 0.5f
                    val cx = it.srcX + it.srcW * 0.5f
                    cy >= headBuf.srcY + headBuf.srcH * 0.6f &&
                        cy <= torsoBuf.srcY + torsoBuf.srcH * 0.45f &&
                        abs(cx - midX) < src.width * 0.16f &&
                        it.width * it.height < torsoBuf.width * torsoBuf.height * 0.55f
                },
                score = { -abs((it.srcX + it.width * 0.5f) - midX) }
            )
        }

        // 4. Dual-Side Arms (middle vertical zone 0.22..0.72, left of midX = R_Arm, right of midX = L_Arm)
        val armBand = remaining.filter {
            val ny = ((it.srcY + it.srcH * 0.5f) - topY) / spanY
            ny in 0.20f..0.74f && abs((it.srcX + it.srcW * 0.5f) - midX) > src.width * 0.12f
        }
        val rightArms = armBand.filter { (it.srcX + it.srcW * 0.5f) < midX }.sortedBy { it.srcY }
        val leftArms = armBand.filter { (it.srcX + it.srcW * 0.5f) >= midX }.sortedBy { it.srcY }

        rightArms.getOrNull(0)?.let { result[AtlasPartSlot.R_UPPER_ARM] = it; remaining.remove(it) }
        rightArms.getOrNull(1)?.let { result[AtlasPartSlot.R_LOWER_ARM] = it; remaining.remove(it) }
        rightArms.getOrNull(2)?.let { result[AtlasPartSlot.HAND_OPEN] = it; remaining.remove(it) }

        leftArms.getOrNull(0)?.let { result[AtlasPartSlot.L_UPPER_ARM] = it; remaining.remove(it) }
        leftArms.getOrNull(1)?.let { result[AtlasPartSlot.L_LOWER_ARM] = it; remaining.remove(it) }
        leftArms.getOrNull(2)?.let { result[AtlasPartSlot.L_HAND_OPEN] = it; remaining.remove(it) }

        // 5. Dual-Side Legs & Feet (lower vertical zone ny >= 0.52)
        val legBand = remaining.filter {
            val ny = ((it.srcY + it.srcH * 0.5f) - topY) / spanY
            ny >= 0.48f
        }
        val rightLegs = legBand.filter { (it.srcX + it.srcW * 0.5f) < midX }.sortedBy { it.srcY }
        val leftLegs = legBand.filter { (it.srcX + it.srcW * 0.5f) >= midX }.sortedBy { it.srcY }

        rightLegs.getOrNull(0)?.let { result[AtlasPartSlot.R_UPPER_LEG] = it; remaining.remove(it) }
        rightLegs.getOrNull(1)?.let { result[AtlasPartSlot.R_LOWER_LEG] = it; remaining.remove(it) }
        rightLegs.getOrNull(2)?.let { result[AtlasPartSlot.R_FOOT] = it; remaining.remove(it) }

        leftLegs.getOrNull(0)?.let { result[AtlasPartSlot.L_UPPER_LEG] = it; remaining.remove(it) }
        leftLegs.getOrNull(1)?.let { result[AtlasPartSlot.L_LOWER_LEG] = it; remaining.remove(it) }
        leftLegs.getOrNull(2)?.let { result[AtlasPartSlot.L_FOOT] = it; remaining.remove(it) }

        // 6. Hair Front / Back from any remaining upper-zone islands
        claim(
            AtlasPartSlot.HAIR_FRONT,
            predicate = { ((it.srcY + it.srcH * 0.5f) - topY) / spanY < 0.35f },
            score = { (it.width * it.height).toFloat() }
        )
        claim(
            AtlasPartSlot.HAIR_BACK,
            predicate = { ((it.srcY + it.srcH * 0.5f) - topY) / spanY < 0.45f },
            score = { (it.width * it.height).toFloat() }
        )

        return result
    }

    /**
     * 9-Pin Auto-Cut Rotated Bone Cropper:
     * Cuts a full-body character cutout into 11 core skeletal parts (`HEAD`, `NECK`, `CHEST_BODY`,
     * `R/L_UPPER_ARM`, `R/L_LOWER_ARM`, `R/L_UPPER_LEG`, `R/L_LOWER_LEG`) aligned upright along
     * each bone segment using inverse-rotated capsule sampling with smooth joint overlap.
     */
    fun autoCutFromNinePins(src: PixelBuffer, pins: NinePinSkeleton): Map<AtlasPartSlot, PixelBuffer> {
        if (!src.isValid) return emptyMap()
        val w = src.width.toFloat()
        val h = src.height.toFloat()

        fun px(p: PinPoint) = PinPoint(p.x * w, p.y * h)

        val headTop = px(pins.headTop)
        val neck = px(pins.neck)
        val pelvis = px(pins.pelvis)
        val rShld = px(pins.rShoulder)
        val rHand = px(pins.rHand)
        val lShld = px(pins.lShoulder)
        val lHand = px(pins.lHand)
        val rFoot = px(pins.rFoot)
        val lFoot = px(pins.lFoot)

        val rElbow = PinPoint((rShld.x + rHand.x) * 0.5f, (rShld.y + rHand.y) * 0.5f)
        val lElbow = PinPoint((lShld.x + lHand.x) * 0.5f, (lShld.y + lHand.y) * 0.5f)

        val hipSpread = max(w * 0.06f, abs(lShld.x - rShld.x) * 0.32f)
        val rHip = PinPoint(pelvis.x - hipSpread, pelvis.y)
        val lHip = PinPoint(pelvis.x + hipSpread, pelvis.y)
        val rKnee = PinPoint((rHip.x + rFoot.x) * 0.5f, (rHip.y + rFoot.y) * 0.5f)
        val lKnee = PinPoint((lHip.x + lFoot.x) * 0.5f, (lHip.y + lFoot.y) * 0.5f)

        val shoulderWidth = abs(lShld.x - rShld.x).coerceAtLeast(w * 0.16f)
        val armHalfW = (shoulderWidth * 0.28f).coerceAtLeast(8f)
        val legHalfW = (shoulderWidth * 0.34f).coerceAtLeast(10f)
        val headHalfW = (shoulderWidth * 0.62f).coerceAtLeast(16f)
        val torsoHalfW = (shoulderWidth * 0.56f).coerceAtLeast(16f)
        val neckHalfW = (shoulderWidth * 0.22f).coerceAtLeast(6f)

        val out = LinkedHashMap<AtlasPartSlot, PixelBuffer>()
        fun addBone(slot: AtlasPartSlot, a: PinPoint, b: PinPoint, halfW: Float, padRatio: Float = 0.14f) {
            val cut = cropRotatedCapsuleSegment(src, a, b, halfW, padRatio)
            if (cut != null) out[slot] = cut
        }

        addBone(AtlasPartSlot.HEAD, headTop, neck, headHalfW, padRatio = 0.10f)
        val neckTop = PinPoint(neck.x, neck.y - abs(neck.y - headTop.y) * 0.12f)
        val neckBot = PinPoint(neck.x, neck.y + abs(pelvis.y - neck.y) * 0.18f)
        addBone(AtlasPartSlot.NECK, neckTop, neckBot, neckHalfW, padRatio = 0.12f)
        addBone(AtlasPartSlot.CHEST_BODY, neck, pelvis, torsoHalfW, padRatio = 0.08f)

        addBone(AtlasPartSlot.R_UPPER_ARM, rShld, rElbow, armHalfW)
        addBone(AtlasPartSlot.R_LOWER_ARM, rElbow, rHand, armHalfW * 0.92f)
        addBone(AtlasPartSlot.L_UPPER_ARM, lShld, lElbow, armHalfW)
        addBone(AtlasPartSlot.L_LOWER_ARM, lElbow, lHand, armHalfW * 0.92f)

        addBone(AtlasPartSlot.R_UPPER_LEG, rHip, rKnee, legHalfW)
        addBone(AtlasPartSlot.R_LOWER_LEG, rKnee, rFoot, legHalfW * 0.92f)
        addBone(AtlasPartSlot.L_UPPER_LEG, lHip, lKnee, legHalfW)
        addBone(AtlasPartSlot.L_LOWER_LEG, lKnee, lFoot, legHalfW * 0.92f)

        return out
    }

    /**
     * 5-View Vertical Column Alpha-Gap Sheet Splitter:
     * Scans opaque pixel counts per vertical column (`alpha > 20`), splits contiguous character
     * silhouettes separated by transparent vertical gutters, and assigns them cleanly to
     * `FRONT`, `3/4 FRONT`, `SIDE`, `3/4 BACK`, `BACK` turnaround banks!
     */
    fun splitFiveViewSheet(
        src: PixelBuffer,
        alphaThreshold: Int = 20,
        minColumnPixels: Int = 2
    ): Map<CharacterOrientation, PixelBuffer> {
        val spans = detectVerticalViewSpans(src, alphaThreshold, minColumnPixels)
        if (spans.isEmpty()) return emptyMap()
        val result = LinkedHashMap<CharacterOrientation, PixelBuffer>()
        for (span in spans) {
            val cropped = cropBoxAutoTrim(src, span.startX, 0, span.endX, src.height, minDragPx = 4)
            if (cropped != null) {
                result[span.orientation] = cropped
            }
        }
        return result
    }

    fun detectVerticalViewSpans(
        src: PixelBuffer,
        alphaThreshold: Int = 20,
        minColumnPixels: Int = 2
    ): List<ViewSpan> {
        if (!src.isValid) return emptyList()
        val w = src.width
        val h = src.height
        val colOpaque = BooleanArray(w)
        for (x in 0 until w) {
            var count = 0
            for (y in 0 until h) {
                if (((src.pixels[y * w + x] ushr 24) and 0xFF) > alphaThreshold) {
                    count++
                    if (count >= minColumnPixels) {
                        colOpaque[x] = true
                        break
                    }
                }
            }
        }

        // Merge tiny 1..3px accidental gaps inside a single character pose
        val minGap = (w * 0.008f).roundToInt().coerceIn(2, 12)
        val rawRanges = mutableListOf<IntRange>()
        var x = 0
        while (x < w) {
            while (x < w && !colOpaque[x]) x++
            if (x >= w) break
            val start = x
            var end = x
            while (x < w) {
                if (colOpaque[x]) {
                    end = x
                    x++
                } else {
                    var gapEnd = x
                    while (gapEnd < w && !colOpaque[gapEnd]) gapEnd++
                    if (gapEnd < w && (gapEnd - x) <= minGap) {
                        x = gapEnd
                    } else {
                        break
                    }
                }
            }
            val spanW = end - start + 1
            if (spanW >= (w * 0.04f).roundToInt().coerceAtLeast(4)) {
                rawRanges += start..(end + 1).coerceAtMost(w)
            }
            x = end + 1
        }

        if (rawRanges.isEmpty()) return emptyList()

        // If > 5 segments detected, merge smallest adjacent gap pairs until <= 5
        val merged = rawRanges.toMutableList()
        while (merged.size > 5) {
            var bestMergeIdx = 0
            var smallestGap = Int.MAX_VALUE
            for (i in 0 until merged.size - 1) {
                val gap = merged[i + 1].first - merged[i].last
                if (gap < smallestGap) {
                    smallestGap = gap
                    bestMergeIdx = i
                }
            }
            val combined = merged[bestMergeIdx].first..merged[bestMergeIdx + 1].last
            merged[bestMergeIdx] = combined
            merged.removeAt(bestMergeIdx + 1)
        }

        val targetAngles = when (merged.size) {
            1 -> listOf(CharacterOrientation.FRONT)
            2 -> listOf(CharacterOrientation.FRONT, CharacterOrientation.SIDE)
            3 -> listOf(CharacterOrientation.FRONT, CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.SIDE)
            4 -> listOf(
                CharacterOrientation.FRONT,
                CharacterOrientation.THREE_QUARTER_FRONT,
                CharacterOrientation.SIDE,
                CharacterOrientation.BACK
            )
            else -> TURNAROUND_ANGLES
        }

        return merged.mapIndexed { idx, range ->
            ViewSpan(
                orientation = targetAngles[idx.coerceIn(0, targetAngles.lastIndex)],
                startX = range.first,
                endX = range.last
            )
        }
    }

    private fun extractAllIslands(
        src: PixelBuffer,
        alphaThreshold: Int,
        minAreaPx: Int
    ): List<PixelBuffer> {
        val w = src.width
        val h = src.height
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val islands = mutableListOf<PixelBuffer>()

        for (startIdx in 0 until total) {
            if (visited[startIdx] || ((src.pixels[startIdx] ushr 24) and 0xFF) <= alphaThreshold) continue
            var qHead = 0
            var qTail = 0
            visited[startIdx] = true
            queue[qTail++] = startIdx

            var minX = startIdx % w
            var maxX = minX
            var minY = startIdx / w
            var maxY = minY

            while (qHead < qTail) {
                val idx = queue[qHead++]
                val x = idx % w
                val y = idx / w
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                if (x > 0) {
                    val n = idx - 1
                    if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                        visited[n] = true
                        queue[qTail++] = n
                    }
                }
                if (x + 1 < w) {
                    val n = idx + 1
                    if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                        visited[n] = true
                        queue[qTail++] = n
                    }
                }
                if (y > 0) {
                    val n = idx - w
                    if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                        visited[n] = true
                        queue[qTail++] = n
                    }
                }
                if (y + 1 < h) {
                    val n = idx + w
                    if (!visited[n] && ((src.pixels[n] ushr 24) and 0xFF) > alphaThreshold) {
                        visited[n] = true
                        queue[qTail++] = n
                    }
                }
            }

            if (qTail < minAreaPx) continue
            val outW = maxX - minX + 1
            val outH = maxY - minY + 1
            val outPixels = IntArray(outW * outH)
            for (k in 0 until qTail) {
                val idx = queue[k]
                val x = idx % w
                val y = idx / w
                outPixels[(y - minY) * outW + (x - minX)] = src.pixels[idx]
            }
            islands += PixelBuffer(outPixels, outW, outH, minX, minY, outW, outH)
        }
        return islands
    }

    private fun cropRotatedCapsuleSegment(
        src: PixelBuffer,
        a: PinPoint,
        b: PinPoint,
        halfWidth: Float,
        padRatio: Float
    ): PixelBuffer? {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val boneLen = hypot(dx, dy).coerceAtLeast(4f)
        val pad = boneLen * padRatio
        val totalLen = boneLen + pad * 2f

        // Unit vector along bone (a -> b) and perpendicular right vector
        val ux = dx / boneLen
        val uy = dy / boneLen
        val px = -uy
        val py = ux

        val outW = (halfWidth * 2f).roundToInt().coerceIn(8, 512)
        val outH = totalLen.roundToInt().coerceIn(8, 768)
        val outPixels = IntArray(outW * outH)

        var anyOpaque = false
        for (oy in 0 until outH) {
            val along = oy - pad
            // Capsule end-cap width rounding so shoulder/elbow/knee joints have soft ball caps
            val endDist = when {
                along < 0f -> -along
                along > boneLen -> along - boneLen
                else -> 0f
            }
            val capScale = if (pad > 0.5f && endDist > 0f) {
                val t = (endDist / pad).coerceIn(0f, 1f)
                sqrt((1f - t * t).coerceAtLeast(0f))
            } else 1f
            val rowHalfW = halfWidth * capScale.coerceAtLeast(0.15f)

            for (ox in 0 until outW) {
                val perp = ox - halfWidth
                if (abs(perp) > rowHalfW) continue
                val sx = (a.x + ux * along + px * perp).roundToInt()
                val sy = (a.y + uy * along + py * perp).roundToInt()
                if (sx !in 0 until src.width || sy !in 0 until src.height) continue
                val pixel = src.pixels[sy * src.width + sx]
                if (((pixel ushr 24) and 0xFF) > 4) {
                    outPixels[oy * outW + ox] = pixel
                    anyOpaque = true
                }
            }
        }
        if (!anyOpaque) return null
        return cropBoxAutoTrim(PixelBuffer(outPixels, outW, outH), 0, 0, outW, outH, minDragPx = 2)
            ?: PixelBuffer(outPixels, outW, outH)
    }
}

/**
 * Android Bitmap bridge for [PngAtlasSlicerCore].
 * Call ONLY on `Dispatchers.IO` or `Dispatchers.Default` — NEVER inside Compose DrawScope!
 */
object PngAtlasSlicerAndroid {

    fun bitmapToPixelBuffer(bitmap: Bitmap): PixelBuffer {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return PixelBuffer(pixels, w, h)
    }

    fun pixelBufferToBitmap(buffer: PixelBuffer): Bitmap {
        val bmp = Bitmap.createBitmap(buffer.width.coerceAtLeast(1), buffer.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bmp.setPixels(buffer.pixels, 0, buffer.width, 0, 0, buffer.width, buffer.height)
        return bmp
    }

    /**
     * Packs picked/cut parts into a crisp 2048×2048 transparent `studio_v1` 36-slot Atlas Bitmap
     * AND builds the matching exact [PngFcMeta] for lossless export & Live Rig loading.
     */
    fun packPartsToStudioAtlasBitmap(
        parts: Map<AtlasPartSlot, PixelBuffer>,
        characterName: String,
        orientation: CharacterOrientation,
        rigFit: RigFitConfig = RigFitConfig()
    ): Pair<Bitmap, PngFcMeta> {
        val size = 2048
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val boxesMeta = LinkedHashMap<String, AtlasSlotBox>()

        for ((slot, buf) in parts) {
            if (!buf.isValid) continue
            val slotBox = AtlasSchemaEngine.boxForSlot(slot, AtlasSchemaType.STUDIO_V1_36)
            val padW = slotBox.w * 0.90f
            val padH = slotBox.h * 0.90f
            val scale = min(padW / buf.width.toFloat(), padH / buf.height.toFloat())
            val dw = buf.width * scale
            val dh = buf.height * scale
            val dx = slotBox.x + (slotBox.w - dw) * 0.5f
            val dy = slotBox.y + (slotBox.h - dh) * 0.5f

            val partBmp = pixelBufferToBitmap(buf)
            canvas.drawBitmap(
                partBmp,
                Rect(0, 0, partBmp.width, partBmp.height),
                RectF(dx, dy, dx + dw, dy + dh),
                paint
            )
            partBmp.recycle()

            boxesMeta[slot.id] = AtlasSlotBox(dx, dy, dw, dh)
        }

        val meta = PngFcMeta(
            v = 1,
            name = characterName.ifBlank { "SlicedHero" },
            angle = orientation.name,
            schema = AtlasSchemaType.STUDIO_V1_36.id,
            rigFit = rigFit.sanitized(),
            boxes = boxesMeta
        )
        return out to meta
    }
}
