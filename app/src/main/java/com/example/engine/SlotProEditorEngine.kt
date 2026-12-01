package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.*

enum class StabilizerLevel(val label: String, val alpha: Float) {
    OFF("Off", 1.0f),
    MID("Mid", 0.36f),
    HIGH("High", 0.18f)
}

enum class LiquifyMode(val label: String) {
    PUSH("Push"),
    PINCH("Pinch"),
    BLOAT("Bloat")
}

data class Point2F(val x: Float, val y: Float)

data class ColorAdjustParams(
    val brightness: Float = 0f, // -100..100
    val contrast: Float = 0f,   // -100..100
    val saturation: Float = 0f, // -100..100
    val hueDeg: Float = 0f,     // -180..180
    val warmth: Float = 0f      // -100..100
) {
    val isIdentity: Boolean
        get() = abs(brightness) < 0.5f && abs(contrast) < 0.5f &&
            abs(saturation) < 0.5f && abs(hueDeg) < 0.5f && abs(warmth) < 0.5f
}

/**
 * EMA Stroke Stabilizer (`Off=1.0`, `Mid=0.36`, `High=0.18`).
 */
class StrokeStabilizer(private var level: StabilizerLevel = StabilizerLevel.MID) {
    private var initialized = false
    private var curX = 0f
    private var curY = 0f

    fun setLevel(next: StabilizerLevel) {
        level = next
    }

    fun reset(x: Float, y: Float): Point2F {
        initialized = true
        curX = x
        curY = y
        return Point2F(curX, curY)
    }

    fun filter(rawX: Float, rawY: Float): Point2F {
        if (!initialized) return reset(rawX, rawY)
        val a = level.alpha.coerceIn(0.05f, 1.0f)
        curX += (rawX - curX) * a
        curY += (rawY - curY) * a
        return Point2F(curX, curY)
    }
}

/**
 * Bounded 25-Step Undo/Redo Ring Buffer for `520×520` ARGB pixel snapshots.
 */
class SlotUndoRedoStack(val maxSteps: Int = 25) {
    private val undoStack = ArrayDeque<IntArray>()
    private val redoStack = ArrayDeque<IntArray>()

    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushSnapshot(pixels: IntArray) {
        if (undoStack.size >= maxSteps) {
            undoStack.removeFirst()
        }
        undoStack.addLast(pixels.copyOf())
        redoStack.clear()
    }

    fun undo(currentPixels: IntArray): IntArray? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        if (redoStack.size >= maxSteps) {
            redoStack.removeFirst()
        }
        redoStack.addLast(currentPixels.copyOf())
        return prev
    }

    fun redo(currentPixels: IntArray): IntArray? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        if (undoStack.size >= maxSteps) {
            undoStack.removeFirst()
        }
        undoStack.addLast(currentPixels.copyOf())
        return next
    }

    /** Rolls back the most recent snapshot WITHOUT polluting the redo stack (used for < 260ms stray pinch dots). */
    fun rollbackStrayDot(): IntArray? {
        if (undoStack.isEmpty()) return null
        return undoStack.removeLast()
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

data class LassoCutout(
    val cutout: PixelBuffer,
    val baseSnapshot: IntArray,
    val originX: Int,
    val originY: Int,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,        // 0.45..1.75
    val rotationDeg: Float = 0f,  // -90..90
    val flipX: Boolean = false
)

/**
 * Pure-Kotlin `520×520` Slot Editor Pro Core Engine (ZERO `android.*` runtime calls — 100% Pure-JVM testable).
 */
object SlotProEditorCore {

    const val CANVAS_SIZE = 520

    val DEFAULT_SWATCHES: List<Int> = listOf(
        0xFF0F172A.toInt(), // Deep Ink
        0xFFF2C6A0.toInt(), // Warm Skin
        0xFFFF9933.toInt(), // Saffron Orange
        0xFF38BDF8.toInt(), // Studio Cyan
        0xFF10B981.toInt(), // Emerald
        0xFFF8FAFC.toInt()  // Clean White
    )

    /**
     * Stamps an anti-aliased brush/eraser stroke along `(x0, y0) -> (x1, y1)` with optional
     * Alpha Lock (`SRC_ATOP`) and X-Axis Symmetry around `width / 2f` (`x = 260`).
     */
    fun stampBrushSegment(
        pixels: IntArray,
        width: Int,
        height: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        colorArgb: Int,
        radiusPx: Float,
        opacity: Float = 1f,
        isEraser: Boolean = false,
        alphaLock: Boolean = false,
        symmetryX: Boolean = false
    ) {
        val r = radiusPx.coerceIn(1f, 64f)
        val op = opacity.coerceIn(0.05f, 1f)
        val dist = hypot(x1 - x0, y1 - y0)
        val step = max(0.8f, r * 0.25f)
        val steps = max(1, ceil(dist / step).toInt())

        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val cx = x0 + (x1 - x0) * t
            val cy = y0 + (y1 - y0) * t
            stampDisc(pixels, width, height, cx, cy, colorArgb, r, op, isEraser, alphaLock)
            if (symmetryX) {
                val mirrorX = (width - 1).toFloat() - cx
                stampDisc(pixels, width, height, mirrorX, cy, colorArgb, r, op, isEraser, alphaLock)
            }
        }
    }

    private fun stampDisc(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Float,
        cy: Float,
        colorArgb: Int,
        radius: Float,
        opacity: Float,
        isEraser: Boolean,
        alphaLock: Boolean
    ) {
        val minX = floor(cx - radius - 1f).toInt().coerceIn(0, width - 1)
        val maxX = ceil(cx + radius + 1f).toInt().coerceIn(0, width - 1)
        val minY = floor(cy - radius - 1f).toInt().coerceIn(0, height - 1)
        val maxY = ceil(cy + radius + 1f).toInt().coerceIn(0, height - 1)

        val srcR = (colorArgb ushr 16) and 0xFF
        val srcG = (colorArgb ushr 8) and 0xFF
        val srcB = colorArgb and 0xFF
        val feather = max(1.0f, radius * 0.16f)

        for (y in minY..maxY) {
            val dy = y - cy
            val rowOff = y * width
            for (x in minX..maxX) {
                val dx = x - cx
                val d = hypot(dx, dy)
                if (d > radius + 0.5f) continue
                val edgeAlpha = if (d <= radius - feather) {
                    1f
                } else {
                    ((radius + 0.5f - d) / (feather + 0.5f)).coerceIn(0f, 1f)
                }
                val effA = (edgeAlpha * opacity).coerceIn(0f, 1f)
                if (effA <= 0.002f) continue

                val idx = rowOff + x
                val dst = pixels[idx]
                val dstA = (dst ushr 24) and 0xFF
                if (isEraser) {
                    if (dstA == 0) continue
                    val nextA = (dstA * (1f - effA)).roundToInt().coerceIn(0, 255)
                    pixels[idx] = if (nextA == 0) 0 else (nextA shl 24) or (dst and 0x00FFFFFF)
                } else {
                    if (alphaLock && dstA == 0) continue
                    val dstR = (dst ushr 16) and 0xFF
                    val dstG = (dst ushr 8) and 0xFF
                    val dstB = dst and 0xFF
                    if (alphaLock) {
                        val outR = (srcR * effA + dstR * (1f - effA)).roundToInt().coerceIn(0, 255)
                        val outG = (srcG * effA + dstG * (1f - effA)).roundToInt().coerceIn(0, 255)
                        val outB = (srcB * effA + dstB * (1f - effA)).roundToInt().coerceIn(0, 255)
                        pixels[idx] = (dstA shl 24) or (outR shl 16) or (outG shl 8) or outB
                    } else {
                        val dAf = dstA / 255f
                        val outAf = effA + dAf * (1f - effA)
                        if (outAf <= 0.001f) {
                            pixels[idx] = 0
                        } else {
                            val outR = ((srcR * effA + dstR * dAf * (1f - effA)) / outAf).roundToInt().coerceIn(0, 255)
                            val outG = ((srcG * effA + dstG * dAf * (1f - effA)) / outAf).roundToInt().coerceIn(0, 255)
                            val outB = ((srcB * effA + dstB * dAf * (1f - effA)) / outAf).roundToInt().coerceIn(0, 255)
                            val outA = (outAf * 255f).roundToInt().coerceIn(0, 255)
                            pixels[idx] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                        }
                    }
                }
            }
        }
    }

    /**
     * **2-Pass Zero-Halo Flood Fill**:
     * - Pass 1: 4-connected BFS fill starting at `(startX, startY)` with color distance tolerance `58`.
     * - Pass 2: 2-pixel fringe choke around the filled boundary absorbing anti-aliased transition
     *   halos while STRICTLY preserving dark ink outlines (`lum < 105 && alpha >= 225`).
     * Returns count of modified pixels.
     */
    fun floodFillZeroHalo(
        pixels: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
        fillArgb: Int,
        tolerance: Int = 58
    ): Int {
        if (startX !in 0 until width || startY !in 0 until height) return 0
        val total = width * height
        if (pixels.size < total) return 0

        val seedIdx = startY * width + startX
        val seedPx = pixels[seedIdx]
        val seedA = (seedPx ushr 24) and 0xFF
        val seedR = (seedPx ushr 16) and 0xFF
        val seedG = (seedPx ushr 8) and 0xFF
        val seedB = seedPx and 0xFF

        val fillOpaque = (0xFF shl 24) or (fillArgb and 0x00FFFFFF)
        if (seedA >= 250 && abs(seedR - ((fillOpaque ushr 16) and 0xFF)) <= 2 &&
            abs(seedG - ((fillOpaque ushr 8) and 0xFF)) <= 2 &&
            abs(seedB - (fillOpaque and 0xFF)) <= 2
        ) {
            return 0
        }

        val filled = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun matchesSeed(idx: Int): Boolean {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (seedA <= 16) {
                return a <= tolerance
            }
            if (a <= 16) return false
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val dist = abs(r - seedR) + abs(g - seedG) + abs(b - seedB)
            return dist <= tolerance * 2 && abs(a - seedA) <= tolerance + 30
        }

        filled[seedIdx] = true
        queue[tail++] = seedIdx
        var modified = 0

        // Pass 1: BFS fill
        while (head < tail) {
            val idx = queue[head++]
            pixels[idx] = fillOpaque
            modified++
            val x = idx % width
            val y = idx / width
            if (x > 0 && !filled[idx - 1] && matchesSeed(idx - 1)) {
                filled[idx - 1] = true
                queue[tail++] = idx - 1
            }
            if (x + 1 < width && !filled[idx + 1] && matchesSeed(idx + 1)) {
                filled[idx + 1] = true
                queue[tail++] = idx + 1
            }
            if (y > 0 && !filled[idx - width] && matchesSeed(idx - width)) {
                filled[idx - width] = true
                queue[tail++] = idx - width
            }
            if (y + 1 < height && !filled[idx + width] && matchesSeed(idx + width)) {
                filled[idx + width] = true
                queue[tail++] = idx + width
            }
        }

        // Pass 2: 2-px fringe choke preserving dark ink outlines (`lum < 105 && a >= 225`)
        var currentFrontier = filled
        repeat(2) {
            val nextAdded = BooleanArray(total)
            for (y in 0 until height) {
                val rowOff = y * width
                for (x in 0 until width) {
                    val idx = rowOff + x
                    if (currentFrontier[idx]) continue
                    val touchesFill =
                        (x > 0 && currentFrontier[idx - 1]) ||
                            (x + 1 < width && currentFrontier[idx + 1]) ||
                            (y > 0 && currentFrontier[idx - width]) ||
                            (y + 1 < height && currentFrontier[idx + width])
                    if (!touchesFill) continue

                    val px = pixels[idx]
                    val a = (px ushr 24) and 0xFF
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b)

                    // STRICT OUTLINE GUARD: Never eat crisp dark outlines!
                    val isDarkOutline = lum < 105f && a >= 225
                    if (!isDarkOutline) {
                        pixels[idx] = fillOpaque
                        nextAdded[idx] = true
                        modified++
                    }
                }
            }
            val merged = BooleanArray(total) { currentFrontier[it] || nextAdded[it] }
            currentFrontier = merged
        }
        return modified
    }

    /**
     * **Exact 8×8 Gaussian-Elimination 3×3 Homography Solver**:
     * Solves `H` mapping 4 source points `src = [x0,y0, x1,y1, x2,y2, x3,y3]` to
     * 4 destination points `dst = [u0,v0, u1,v1, u2,v2, u3,v3]` with partial pivoting.
     * Returns 9-element row-major matrix `[h0, h1, h2, h3, h4, h5, h6, h7, 1f]` or null if singular.
     */
    fun solveHomography(src: FloatArray, dst: FloatArray): FloatArray? {
        if (src.size < 8 || dst.size < 8) return null
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = src[i * 2].toDouble()
            val y = src[i * 2 + 1].toDouble()
            val u = dst[i * 2].toDouble()
            val v = dst[i * 2 + 1].toDouble()

            val r0 = i * 2
            a[r0][0] = x; a[r0][1] = y; a[r0][2] = 1.0
            a[r0][3] = 0.0; a[r0][4] = 0.0; a[r0][5] = 0.0
            a[r0][6] = -u * x; a[r0][7] = -u * y; a[r0][8] = u

            val r1 = i * 2 + 1
            a[r1][0] = 0.0; a[r1][1] = 0.0; a[r1][2] = 0.0
            a[r1][3] = x; a[r1][4] = y; a[r1][5] = 1.0
            a[r1][6] = -v * x; a[r1][7] = -v * y; a[r1][8] = v
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivotRow = col
            var maxAbs = abs(a[col][col])
            for (r in col + 1 until 8) {
                val cand = abs(a[r][col])
                if (cand > maxAbs) {
                    maxAbs = cand
                    pivotRow = r
                }
            }
            if (maxAbs < 1e-10) return null
            if (pivotRow != col) {
                val tmp = a[col]
                a[col] = a[pivotRow]
                a[pivotRow] = tmp
            }
            val pivot = a[col][col]
            for (c in col..8) a[col][c] /= pivot
            for (r in 0 until 8) {
                if (r == col) continue
                val factor = a[r][col]
                if (abs(factor) < 1e-14) continue
                for (c in col..8) {
                    a[r][c] -= factor * a[col][c]
                }
            }
        }

        return floatArrayOf(
            a[0][8].toFloat(), a[1][8].toFloat(), a[2][8].toFloat(),
            a[3][8].toFloat(), a[4][8].toFloat(), a[5][8].toFloat(),
            a[6][8].toFloat(), a[7][8].toFloat(), 1.0f
        )
    }

    fun applyHomographyPoint(h: FloatArray, x: Float, y: Float): Point2F {
        val w = (h[6] * x + h[7] * y + h[8]).let { if (abs(it) < 1e-6f) 1e-6f else it }
        return Point2F(
            (h[0] * x + h[1] * y + h[2]) / w,
            (h[3] * x + h[4] * y + h[5]) / w
        )
    }

    /**
     * Generates destination 4-point quad from `Tilt`, `Rotate`, and `Scale` controls around canvas center.
     */
    fun buildPerspectiveQuad(
        width: Int = CANVAS_SIZE,
        height: Int = CANVAS_SIZE,
        tiltX: Float = 0f,     // -0.45..0.45
        tiltY: Float = 0f,     // -0.45..0.45
        rotateDeg: Float = 0f, // -180..180
        scaleX: Float = 1f,    // 0.4..1.8
        scaleY: Float = 1f     // 0.4..1.8
    ): FloatArray {
        val cx = width * 0.5f
        val cy = height * 0.5f
        val hw = width * 0.40f * scaleX.coerceIn(0.35f, 1.8f)
        val hh = height * 0.40f * scaleY.coerceIn(0.35f, 1.8f)
        val tx = tiltX.coerceIn(-0.45f, 0.45f)
        val ty = tiltY.coerceIn(-0.45f, 0.45f)

        // Base corners: TL, TR, BR, BL with perspective pinch
        val topScale = (1f - ty).coerceIn(0.45f, 1.55f)
        val botScale = (1f + ty).coerceIn(0.45f, 1.55f)
        val leftScale = (1f - tx).coerceIn(0.45f, 1.55f)
        val rightScale = (1f + tx).coerceIn(0.45f, 1.55f)

        val local = floatArrayOf(
            -hw * topScale, -hh * leftScale,
            hw * topScale, -hh * rightScale,
            hw * botScale, hh * rightScale,
            -hw * botScale, hh * leftScale
        )
        val rad = Math.toRadians(rotateDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val out = FloatArray(8)
        for (i in 0 until 4) {
            val lx = local[i * 2]
            val ly = local[i * 2 + 1]
            out[i * 2] = cx + lx * cosA - ly * sinA
            out[i * 2 + 1] = cy + lx * sinA + ly * cosA
        }
        return out
    }

    /**
     * Warps [srcPixels] via exact 3×3 Homography (`srcQuad -> dstQuad`).
     * Set `step = 1` for full bilinear quality on commit, or `step = 2` for silky 60fps drag preview!
     */
    fun warpHomography(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        srcQuad: FloatArray,
        dstQuad: FloatArray,
        step: Int = 1
    ): IntArray {
        // Solve inverse mapping dst -> src for crisp hole-free backward sampling
        val invH = solveHomography(dstQuad, srcQuad) ?: return srcPixels.copyOf()
        val out = IntArray(width * height)
        val s = step.coerceIn(1, 4)

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val w = invH[6] * x + invH[7] * y + invH[8]
                if (abs(w) > 1e-6f) {
                    val sx = (invH[0] * x + invH[1] * y + invH[2]) / w
                    val sy = (invH[3] * x + invH[4] * y + invH[5]) / w
                    val sample = if (s == 1) {
                        sampleBilinear(srcPixels, width, height, sx, sy)
                    } else {
                        sampleNearest(srcPixels, width, height, sx, sy)
                    }
                    if (sample != 0) {
                        val yEnd = min(y + s, height)
                        val xEnd = min(x + s, width)
                        for (by in y until yEnd) {
                            val rowOff = by * width
                            for (bx in x until xEnd) {
                                out[rowOff + bx] = sample
                            }
                        }
                    }
                }
                x += s
            }
            y += s
        }
        return out
    }

    /**
     * Bilinear Liquify (`Push`, `Pinch`, `Bloat`) with `radius` (`16..96`) and `power` (`0.15..1.0`).
     */
    fun applyLiquifyStroke(
        pixels: IntArray,
        width: Int,
        height: Int,
        mode: LiquifyMode,
        cx: Float,
        cy: Float,
        dx: Float,
        dy: Float,
        radiusPx: Float = 44f,
        power: Float = 0.55f
    ) {
        val r = radiusPx.coerceIn(16f, 96f)
        val p = power.coerceIn(0.15f, 1.0f)
        val minX = floor(cx - r).toInt().coerceIn(0, width - 1)
        val maxX = ceil(cx + r).toInt().coerceIn(0, width - 1)
        val minY = floor(cy - r).toInt().coerceIn(0, height - 1)
        val maxY = ceil(cy + r).toInt().coerceIn(0, height - 1)
        val patchW = maxX - minX + 1
        val patchH = maxY - minY + 1
        if (patchW <= 0 || patchH <= 0) return

        val snapshot = pixels.copyOf()
        val rSq = r * r

        for (y in minY..maxY) {
            val vy = y - cy
            val rowOff = y * width
            for (x in minX..maxX) {
                val vx = x - cx
                val dSq = vx * vx + vy * vy
                if (dSq >= rSq) continue
                val falloff = (1f - dSq / rSq)
                val smooth = falloff * falloff
                val sx: Float
                val sy: Float
                when (mode) {
                    LiquifyMode.PUSH -> {
                        sx = x - dx * smooth * p
                        sy = y - dy * smooth * p
                    }
                    LiquifyMode.PINCH -> {
                        val factor = 1f + smooth * p * 0.48f
                        sx = cx + vx * factor
                        sy = cy + vy * factor
                    }
                    LiquifyMode.BLOAT -> {
                        val factor = (1f - smooth * p * 0.42f).coerceAtLeast(0.15f)
                        sx = cx + vx * factor
                        sy = cy + vy * factor
                    }
                }
                pixels[rowOff + x] = sampleBilinear(snapshot, width, height, sx, sy)
            }
        }
    }

    /**
     * Magic Color Swap: replaces pixels within [tolerance] of [targetRgb] with [replacementRgb]
     * while preserving local luminance shading and original alpha.
     */
    fun magicColorSwap(
        pixels: IntArray,
        targetArgb: Int,
        replacementArgb: Int,
        tolerance: Int = 52
    ): Int {
        val tr = (targetArgb ushr 16) and 0xFF
        val tg = (targetArgb ushr 8) and 0xFF
        val tb = targetArgb and 0xFF
        val rr = (replacementArgb ushr 16) and 0xFF
        val rg = (replacementArgb ushr 8) and 0xFF
        val rb = replacementArgb and 0xFF
        val targetLum = (0.299f * tr + 0.587f * tg + 0.114f * tb).coerceAtLeast(12f)
        val tolSum = tolerance.coerceIn(8, 160) * 2
        var changed = 0

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a <= 4) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val dist = abs(r - tr) + abs(g - tg) + abs(b - tb)
            if (dist <= tolSum) {
                val pxLum = 0.299f * r + 0.587f * g + 0.114f * b
                val shade = (pxLum / targetLum).coerceIn(0.45f, 1.45f)
                val nr = (rr * shade).roundToInt().coerceIn(0, 255)
                val ng = (rg * shade).roundToInt().coerceIn(0, 255)
                val nb = (rb * shade).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                changed++
            }
        }
        return changed
    }

    /**
     * Applies `Brightness / Contrast / Saturation / Hue / Warmth` adjustments non-destructively to a copy.
     */
    fun adjustColors(srcPixels: IntArray, params: ColorAdjustParams): IntArray {
        if (params.isIdentity) return srcPixels.copyOf()
        val out = IntArray(srcPixels.size)
        val bShift = params.brightness.coerceIn(-100f, 100f) * 1.4f
        val cFactor = ((params.contrast.coerceIn(-100f, 100f) + 100f) / 100f).pow(1.4f)
        val satFactor = (1f + params.saturation.coerceIn(-100f, 100f) / 100f).coerceIn(0f, 2.2f)
        val hueShift = params.hueDeg.coerceIn(-180f, 180f)
        val warm = params.warmth.coerceIn(-100f, 100f) * 0.55f

        val hsl = FloatArray(3)
        val rgb = IntArray(3)

        for (i in srcPixels.indices) {
            val px = srcPixels[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) {
                out[i] = 0
                continue
            }
            var r = ((px ushr 16) and 0xFF).toFloat()
            var g = ((px ushr 8) and 0xFF).toFloat()
            var b = (px and 0xFF).toFloat()

            // Brightness & Contrast
            r = ((r - 128f) * cFactor + 128f + bShift + warm).coerceIn(0f, 255f)
            g = ((g - 128f) * cFactor + 128f + bShift + warm * 0.25f).coerceIn(0f, 255f)
            b = ((b - 128f) * cFactor + 128f + bShift - warm).coerceIn(0f, 255f)

            // Hue & Saturation
            if (abs(hueShift) > 0.5f || abs(satFactor - 1f) > 0.01f) {
                rgbToHsl(r.roundToInt(), g.roundToInt(), b.roundToInt(), hsl)
                hsl[0] = (hsl[0] + hueShift + 360f) % 360f
                hsl[1] = (hsl[1] * satFactor).coerceIn(0f, 1f)
                hslToRgb(hsl[0], hsl[1], hsl[2], rgb)
                out[i] = (a shl 24) or (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
            } else {
                out[i] = (a shl 24) or (r.roundToInt() shl 16) or (g.roundToInt() shl 8) or b.roundToInt()
            }
        }
        return out
    }

    /**
     * **24-Angle 1-Click Outer Outline (`1..10px`)**:
     * Expands silhouettes cleanly across 24 evenly-spaced radial angles (every 15°) so outer
     * cartoon ink lines are uniformly smooth without modifying any original interior pixel.
     */
    fun applyOuterOutline24(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        thicknessPx: Int,
        outlineArgb: Int = 0xFF141218.toInt()
    ): IntArray {
        val t = thicknessPx.coerceIn(1, 10)
        val out = srcPixels.copyOf()
        val solidOutline = (0xFF shl 24) or (outlineArgb and 0x00FFFFFF)
        val offsets = ArrayList<Pair<Int, Int>>(24 * t)
        val seen = HashSet<Int>()

        for (r in 1..t) {
            for (k in 0 until 24) {
                val angle = (k * Math.PI * 2.0) / 24.0
                val ox = (cos(angle) * r).roundToInt()
                val oy = (sin(angle) * r).roundToInt()
                if (ox == 0 && oy == 0) continue
                val key = ((ox + 32) shl 8) or (oy + 32)
                if (seen.add(key)) {
                    offsets += ox to oy
                }
            }
        }

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val idx = rowOff + x
                val a = (srcPixels[idx] ushr 24) and 0xFF
                if (a >= 96) continue // Preserve existing opaque interior untouched
                var nearOpaque = false
                for (i in offsets.indices) {
                    val (ox, oy) = offsets[i]
                    val nx = x + ox
                    val ny = y + oy
                    if (nx in 0 until width && ny in 0 until height) {
                        if (((srcPixels[ny * width + nx] ushr 24) and 0xFF) >= 96) {
                            nearOpaque = true
                            break
                        }
                    }
                }
                if (nearOpaque) {
                    out[idx] = solidOutline
                }
            }
        }
        return out
    }

    fun flipHorizontal(pixels: IntArray, width: Int, height: Int): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                out[row + (width - 1 - x)] = pixels[row + x]
            }
        }
        return out
    }

    /** Ray-casting point-in-polygon test for Freehand Lasso selection. */
    fun pointInPolygon(x: Float, y: Float, polygon: List<Point2F>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].x
            val yi = polygon[i].y
            val xj = polygon[j].x
            val yj = polygon[j].y
            val intersect = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Cuts pixels inside [polygon] out of [pixels] (mutating [pixels] by clearing the cutout region)
     * and returns a [LassoCutout] holding both the floating cutout and the original base snapshot.
     */
    fun extractLassoCutout(
        pixels: IntArray,
        width: Int,
        height: Int,
        polygon: List<Point2F>
    ): LassoCutout? {
        if (polygon.size < 3) return null
        val minX = floor(polygon.minOf { it.x }).toInt().coerceIn(0, width - 1)
        val maxX = ceil(polygon.maxOf { it.x }).toInt().coerceIn(0, width - 1)
        val minY = floor(polygon.minOf { it.y }).toInt().coerceIn(0, height - 1)
        val maxY = ceil(polygon.maxOf { it.y }).toInt().coerceIn(0, height - 1)
        val cw = maxX - minX + 1
        val ch = maxY - minY + 1
        if (cw < 4 || ch < 4) return null

        val snapshot = pixels.copyOf()
        val cutPixels = IntArray(cw * ch)
        var anyOpaque = false
        for (y in minY..maxY) {
            val rowOff = y * width
            val dstRow = (y - minY) * cw
            for (x in minX..maxX) {
                if (pointInPolygon(x + 0.5f, y + 0.5f, polygon)) {
                    val px = pixels[rowOff + x]
                    if (((px ushr 24) and 0xFF) > 4) {
                        cutPixels[dstRow + (x - minX)] = px
                        pixels[rowOff + x] = 0
                        anyOpaque = true
                    }
                }
            }
        }
        if (!anyOpaque) return null
        return LassoCutout(
            cutout = PixelBuffer(cutPixels, cw, ch, minX, minY, cw, ch),
            baseSnapshot = snapshot,
            originX = minX,
            originY = minY
        )
    }

    /**
     * Composites a transformed [LassoCutout] cleanly onto [baseWithoutCutout] using inverse
     * affine bilinear sampling (Scale `0.45..1.75`, Rotate `-90..90`, FlipX, Move).
     */
    fun compositeLassoTransformed(
        baseWithoutCutout: IntArray,
        width: Int,
        height: Int,
        lasso: LassoCutout
    ): IntArray {
        val out = baseWithoutCutout.copyOf()
        val cut = lasso.cutout
        val cx = lasso.originX + cut.width * 0.5f + lasso.offsetX
        val cy = lasso.originY + cut.height * 0.5f + lasso.offsetY
        val sc = lasso.scale.coerceIn(0.45f, 1.75f)
        val rad = Math.toRadians(-lasso.rotationDeg.coerceIn(-90f, 90f).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val halfDiag = hypot(cut.width * 0.5f, cut.height * 0.5f) * sc + 2f

        val minX = floor(cx - halfDiag).toInt().coerceIn(0, width - 1)
        val maxX = ceil(cx + halfDiag).toInt().coerceIn(0, width - 1)
        val minY = floor(cy - halfDiag).toInt().coerceIn(0, height - 1)
        val maxY = ceil(cy + halfDiag).toInt().coerceIn(0, height - 1)

        for (y in minY..maxY) {
            val dy = y - cy
            val rowOff = y * width
            for (x in minX..maxX) {
                val dx = x - cx
                val rx = (dx * cosA - dy * sinA) / sc
                val ry = (dx * sinA + dy * cosA) / sc
                val localX = (if (lasso.flipX) -rx else rx) + cut.width * 0.5f
                val localY = ry + cut.height * 0.5f
                if (localX < 0f || localX >= cut.width || localY < 0f || localY >= cut.height) continue
                val src = sampleBilinear(cut.pixels, cut.width, cut.height, localX, localY)
                val sa = (src ushr 24) and 0xFF
                if (sa == 0) continue
                out[rowOff + x] = alphaOver(src, out[rowOff + x])
            }
        }
        return out
    }

    /** Trims `520×520` canvas tightly (`alpha > 4` + 1px AA pad) for clean packing back into Atlas & Rig. */
    fun autoTrimCanvas(pixels: IntArray, width: Int = CANVAS_SIZE, height: Int = CANVAS_SIZE): PixelBuffer? =
        PngAtlasSlicerCore.cropBoxAutoTrim(PixelBuffer(pixels, width, height), 0, 0, width, height, minDragPx = 2)

    private fun sampleNearest(pixels: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val ix = x.roundToInt()
        val iy = y.roundToInt()
        if (ix !in 0 until w || iy !in 0 until h) return 0
        return pixels[iy * w + ix]
    }

    private fun sampleBilinear(pixels: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        if (x < -0.5f || y < -0.5f || x > w - 0.5f || y > h - 0.5f) return 0
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0

        fun pxAt(px: Int, py: Int): Int =
            if (px in 0 until w && py in 0 until h) pixels[py * w + px] else 0

        val c00 = pxAt(x0, y0)
        val c10 = pxAt(x0 + 1, y0)
        val c01 = pxAt(x0, y0 + 1)
        val c11 = pxAt(x0 + 1, y0 + 1)

        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy

        val a00 = (c00 ushr 24) and 0xFF
        val a10 = (c10 ushr 24) and 0xFF
        val a01 = (c01 ushr 24) and 0xFF
        val a11 = (c11 ushr 24) and 0xFF
        val a = (a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11).roundToInt().coerceIn(0, 255)
        if (a == 0) return 0

        // Premultiplied RGB interpolation prevents dark fringes around transparent edges
        val denom = (a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11).coerceAtLeast(1f)
        val r = ((((c00 ushr 16) and 0xFF) * a00 * w00 + ((c10 ushr 16) and 0xFF) * a10 * w10 +
            ((c01 ushr 16) and 0xFF) * a01 * w01 + ((c11 ushr 16) and 0xFF) * a11 * w11) / denom)
            .roundToInt().coerceIn(0, 255)
        val g = ((((c00 ushr 8) and 0xFF) * a00 * w00 + ((c10 ushr 8) and 0xFF) * a10 * w10 +
            ((c01 ushr 8) and 0xFF) * a01 * w01 + ((c11 ushr 8) and 0xFF) * a11 * w11) / denom)
            .roundToInt().coerceIn(0, 255)
        val b = (((c00 and 0xFF) * a00 * w00 + (c10 and 0xFF) * a10 * w10 +
            (c01 and 0xFF) * a01 * w01 + (c11 and 0xFF) * a11 * w11) / denom)
            .roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun alphaOver(src: Int, dst: Int): Int {
        val sa = ((src ushr 24) and 0xFF) / 255f
        val da = ((dst ushr 24) and 0xFF) / 255f
        val outA = sa + da * (1f - sa)
        if (outA <= 0.001f) return 0
        val sr = (src ushr 16) and 0xFF; val sg = (src ushr 8) and 0xFF; val sb = src and 0xFF
        val dr = (dst ushr 16) and 0xFF; val dg = (dst ushr 8) and 0xFF; val db = dst and 0xFF
        val or = ((sr * sa + dr * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
        val og = ((sg * sa + dg * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
        val ob = ((sb * sa + db * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
        return ((outA * 255f).roundToInt().coerceIn(0, 255) shl 24) or (or shl 16) or (og shl 8) or ob
    }

    internal fun rgbToHsl(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val d = maxC - minC
        val l = (maxC + minC) * 0.5f
        val s = if (d < 1e-5f) 0f else d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
        val h = when {
            d < 1e-5f -> 0f
            maxC == rf -> 60f * (((gf - bf) / d) % 6f)
            maxC == gf -> 60f * (((bf - rf) / d) + 2f)
            else -> 60f * (((rf - gf) / d) + 4f)
        }
        out[0] = (h + 360f) % 360f
        out[1] = s.coerceIn(0f, 1f)
        out[2] = l.coerceIn(0f, 1f)
    }

    internal fun hslToRgb(h: Float, s: Float, l: Float, out: IntArray) {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        out[0] = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        out[1] = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        out[2] = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
    }
}

/**
 * Android Bitmap bridge for `520×520` Slot Editor Pro.
 * Call ONLY on `Dispatchers.IO` or `Dispatchers.Default`.
 */
object SlotProEditorAndroid {

    /** Fits an arbitrary part bitmap cleanly centered into a `520×520` transparent ARGB_8888 canvas. */
    fun loadPartInto520Canvas(source: Bitmap?): IntArray {
        val size = SlotProEditorCore.CANVAS_SIZE
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return IntArray(size * size)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pad = size * 0.84f
        val sc = min(pad / source.width.toFloat(), pad / source.height.toFloat())
        val dw = source.width * sc
        val dh = source.height * sc
        val left = (size - dw) * 0.5f
        val top = (size - dh) * 0.5f
        canvas.drawBitmap(source, Rect(0, 0, source.width, source.height), RectF(left, top, left + dw, top + dh), paint)
        val pixels = IntArray(size * size)
        bmp.getPixels(pixels, 0, size, 0, 0, size, size)
        bmp.recycle()
        return pixels
    }

    fun pixelsToBitmap(pixels: IntArray, width: Int = SlotProEditorCore.CANVAS_SIZE, height: Int = SlotProEditorCore.CANVAS_SIZE): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }
}
