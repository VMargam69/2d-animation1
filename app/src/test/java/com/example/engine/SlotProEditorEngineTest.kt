package com.example.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/**
 * Stage 3 Pure-JVM Verification Suite for Slot Editor Pro (`520×520`):
 * - 2-Pass Zero-Halo Flood Fill (fills interior + anti-aliased fringe while strictly preserving dark ink outlines)
 * - Exact 8×8 Gaussian-Elimination 3×3 Homography (`solveHomography`) corner accuracy & bilinear pixel warp
 * - Bilinear Liquify (`Push`, `Pinch`, `Bloat`) pixel displacement
 * - EMA Stroke Stabilizer (`Off=1.0`, `Mid=0.36`, `High=0.18`) & Symmetry X-mirroring + Alpha Lock
 * - 24-Angle 1-Click Outer Outline (`1..10px`)
 * - Magic Color Swap & Brightness/Contrast/Saturation/Hue/Warmth Adjustments
 * - Freehand Lasso (`pointInPolygon`, cut, transform & composite)
 * - 25-Step Undo/Redo Ring Buffer & `< 260ms` stray-dot rollback
 */
class SlotProEditorEngineTest {

    @Test
    fun floodFillZeroHalo_fillsInteriorAndChokesFringeWhilePreservingDarkOutline() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h)
        val darkInk = 0xFF141418.toInt()       // lum ~20 < 105, a=255 >= 225 -> MUST be protected
        val aaHalo = 0x99E8E8E8.toInt()        // light semi-transparent anti-alias halo -> MUST be choked
        val fillColor = 0xFFFF8800.toInt()

        // Draw dark ink square border [8..31, 8..31]
        for (x in 8..31) {
            pixels[8 * w + x] = darkInk
            pixels[31 * w + x] = darkInk
        }
        for (y in 8..31) {
            pixels[y * w + 8] = darkInk
            pixels[y * w + 31] = darkInk
        }
        // Place light AA halo ring just inside the ink border at [9..30, 9..30]
        for (x in 9..30) {
            pixels[9 * w + x] = aaHalo
            pixels[30 * w + x] = aaHalo
        }
        for (y in 9..30) {
            pixels[y * w + 9] = aaHalo
            pixels[y * w + 30] = aaHalo
        }

        val changed = SlotProEditorCore.floodFillZeroHalo(pixels, w, h, 20, 20, fillColor)
        assertTrue(changed > 350)
        // Interior filled
        assertEquals(fillColor, pixels[20 * w + 20])
        // AA halo ring absorbed cleanly (zero white halo!)
        assertEquals(fillColor, pixels[9 * w + 15])
        // Dark ink outline strictly preserved
        assertEquals(darkInk, pixels[8 * w + 15])
        assertEquals(darkInk, pixels[31 * w + 15])
        // Outside remains transparent
        assertEquals(0, pixels[2 * w + 2])
    }

    @Test
    fun solveHomography_mapsAllFourCornersToSubPixelPrecisionAndWarpsImage() {
        val src = floatArrayOf(
            0f, 0f,
            100f, 0f,
            100f, 100f,
            0f, 100f
        )
        val dst = floatArrayOf(
            18f, 12f,
            88f, 22f,
            96f, 94f,
            6f, 84f
        )
        val h = SlotProEditorCore.solveHomography(src, dst)
        assertNotNull("Valid perspective quad must solve cleanly", h)

        for (i in 0 until 4) {
            val mapped = SlotProEditorCore.applyHomographyPoint(h!!, src[i * 2], src[i * 2 + 1])
            assertEquals("Corner $i X", dst[i * 2], mapped.x, 1e-3f)
            assertEquals("Corner $i Y", dst[i * 2 + 1], mapped.y, 1e-3f)
        }

        // Warp a solid square and verify center maps non-empty
        val size = 100
        val img = IntArray(size * size) { 0xFF38BDF8.toInt() }
        val warped = SlotProEditorCore.warpHomography(img, size, size, src, dst, step = 1)
        assertEquals(0xFF38BDF8.toInt(), warped[50 * size + 50])
        // Outside the warped trapezoid top-left corner [2,2] must be transparent
        assertEquals(0, warped[2 * size + 2])
    }

    @Test
    fun liquifyPushPinchBloat_displacesPixelsSmoothly() {
        val w = 64
        val h = 64
        val pixels = IntArray(w * h)
        // Draw vertical red stripe along x=30..34
        for (y in 10..54) {
            for (x in 30..34) {
                pixels[y * w + x] = 0xFFE63946.toInt()
            }
        }
        // Push right at center (32, 32) by dx = +12
        SlotProEditorCore.applyLiquifyStroke(
            pixels, w, h, LiquifyMode.PUSH,
            cx = 32f, cy = 32f, dx = 12f, dy = 0f, radiusPx = 22f, power = 0.9f
        )
        // Pixels to the right of the original stripe (e.g. x=40, y=32) should now carry red color!
        assertTrue("Push liquify must displace color rightward", ((pixels[32 * w + 40] ushr 24) and 0xFF) > 120)

        // Bloat & Pinch should run cleanly without crashing or producing invalid pixels
        SlotProEditorCore.applyLiquifyStroke(pixels, w, h, LiquifyMode.BLOAT, 32f, 32f, 0f, 0f, 20f, 0.6f)
        SlotProEditorCore.applyLiquifyStroke(pixels, w, h, LiquifyMode.PINCH, 32f, 32f, 0f, 0f, 20f, 0.6f)
        assertTrue(pixels.any { ((it ushr 24) and 0xFF) > 0 })
    }

    @Test
    fun stabilizerSymmetryAndAlphaLock_behaveExactToSpec() {
        val off = StrokeStabilizer(StabilizerLevel.OFF)
        off.reset(0f, 0f)
        assertEquals(100f, off.filter(100f, 0f).x, 1e-3f)

        val mid = StrokeStabilizer(StabilizerLevel.MID)
        mid.reset(0f, 0f)
        assertEquals(36f, mid.filter(100f, 0f).x, 1e-3f)

        val high = StrokeStabilizer(StabilizerLevel.HIGH)
        high.reset(0f, 0f)
        assertEquals(18f, high.filter(100f, 0f).x, 1e-3f)

        // Symmetry X mirrors stroke around width / 2
        val w = 100
        val h = 100
        val pixels = IntArray(w * h)
        SlotProEditorCore.stampBrushSegment(
            pixels, w, h, 20f, 50f, 20f, 50f,
            colorArgb = 0xFF10B981.toInt(), radiusPx = 4f, symmetryX = true
        )
        assertTrue(((pixels[50 * w + 20] ushr 24) and 0xFF) > 200)
        assertTrue("Symmetry must paint mirrored X=79", ((pixels[50 * w + 79] ushr 24) and 0xFF) > 200)

        // Alpha Lock paints ONLY existing opaque pixels, leaves transparent pixels untouched
        SlotProEditorCore.stampBrushSegment(
            pixels, w, h, 10f, 10f, 20f, 50f,
            colorArgb = 0xFFFF0000.toInt(), radiusPx = 5f, alphaLock = true
        )
        assertEquals("Transparent pixel must stay transparent under Alpha Lock", 0, pixels[10 * w + 10])
        assertTrue("Opaque pixel must be recolored red under Alpha Lock", ((pixels[50 * w + 20] ushr 16) and 0xFF) > 200)
    }

    @Test
    fun outerOutline24_andMagicColorSwap_andColorAdjustments_workAccurately() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h)
        val blue = 0xFF2266CC.toInt()
        for (y in 15..25) {
            for (x in 15..25) {
                pixels[y * w + x] = blue
            }
        }
        val outlined = SlotProEditorCore.applyOuterOutline24(pixels, w, h, thicknessPx = 3, outlineArgb = 0xFF101010.toInt())
        // Interior remains original blue
        assertEquals(blue, outlined[20 * w + 20])
        // 2px outside the box gets dark outline
        assertEquals(0xFF101010.toInt(), outlined[13 * w + 20])
        // Far outside remains transparent
        assertEquals(0, outlined[2 * w + 2])

        // Magic Color Swap turns blue into emerald green while leaving dark outline untouched
        val swapped = outlined.copyOf()
        val count = SlotProEditorCore.magicColorSwap(swapped, targetArgb = blue, replacementArgb = 0xFF10B981.toInt())
        assertEquals(121, count)
        val center = swapped[20 * w + 20]
        assertTrue("Green channel should now dominate", ((center ushr 8) and 0xFF) > ((center ushr 16) and 0xFF))
        assertEquals("Outline must not be swapped", 0xFF101010.toInt(), swapped[13 * w + 20])

        // Brightness adjustment increases RGB cleanly without losing alpha
        val brighter = SlotProEditorCore.adjustColors(pixels, ColorAdjustParams(brightness = 40f))
        assertTrue(((brighter[20 * w + 20] ushr 16) and 0xFF) > ((blue ushr 16) and 0xFF))
        assertEquals(0, brighter[2 * w + 2])
    }

    @Test
    fun freehandLassoAnd25StepUndoRedoStack_workCleanly() {
        val w = 50
        val h = 50
        val pixels = IntArray(w * h)
        for (y in 10..20) {
            for (x in 10..20) {
                pixels[y * w + x] = 0xFFF59E0B.toInt()
            }
        }
        val poly = listOf(Point2F(8f, 8f), Point2F(22f, 8f), Point2F(22f, 22f), Point2F(8f, 22f))
        val lasso = SlotProEditorCore.extractLassoCutout(pixels, w, h, poly)
        assertNotNull(lasso)
        assertEquals("Original region should be cleared on cut", 0, pixels[15 * w + 15])

        val moved = lasso!!.copy(offsetX = 15f, offsetY = 10f)
        val composited = SlotProEditorCore.compositeLassoTransformed(pixels, w, h, moved)
        assertTrue("Cutout should appear at shifted location (30, 25)", ((composited[25 * w + 30] ushr 24) and 0xFF) > 200)

        // 25-Step Undo/Redo Ring Buffer caps at 25
        val stack = SlotUndoRedoStack(maxSteps = 25)
        for (i in 1..30) {
            stack.pushSnapshot(intArrayOf(i))
        }
        assertEquals(25, stack.undoCount)
        val undone = stack.undo(intArrayOf(99))
        assertEquals(30, undone!![0])
        assertEquals(1, stack.redoCount)
        val redone = stack.redo(undone)
        assertEquals(99, redone!![0])

        // Stray-dot rollback pops without pushing to redo
        val beforeRedo = stack.redoCount
        val rolled = stack.rollbackStrayDot()
        assertNotNull(rolled)
        assertEquals(beforeRedo, stack.redoCount)
    }
}
