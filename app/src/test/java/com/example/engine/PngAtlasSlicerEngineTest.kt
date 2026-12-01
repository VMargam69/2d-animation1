package com.example.engine

import com.example.model.AtlasPartSlot
import com.example.model.CharacterOrientation
import org.junit.Assert.*
import org.junit.Test

/**
 * Stage 2 Pure-JVM Verification Suite for Smart PNG Slicer Studio:
 * - 4-corner BFS background removal & Black-BG Safety Guard (`refR + refG + refB < 75`)
 * - Connected-component BFS island grab (`tapRadius <= 10px`, `alpha > 40`, isolated crop)
 * - Drag-box crop (`>= 12px` minimum + tight auto-trim)
 * - Symmetry-aware 15-part dual-side `autoDetectPickParts`
 * - 9-Pin Auto-Cut rotated bone cropper (11 skeletal parts)
 * - 5-View vertical column alpha-gap sheet splitter -> 5 turnaround banks
 * - 36-slot tab partition integrity (Body 15 + Face 12 + Hands+ 9 = 36)
 */
class PngAtlasSlicerEngineTest {

    @Test
    fun slotTabs_coverExact36StudioV1SlotsWithZeroDuplicates() {
        assertEquals(15, SlicerSlotTab.BODY.slots.size)
        assertEquals(12, SlicerSlotTab.FACE.slots.size)
        assertEquals(9, SlicerSlotTab.HANDS_PLUS.slots.size)
        val all = SlicerSlotTab.allOrderedSlots
        assertEquals(36, all.size)
        assertEquals(36, all.toSet().size)
    }

    @Test
    fun blackBgSafetyGuard_protectsEnclosedBlackHairAndPupilsWhileWhiteBgClearsInnerPockets() {
        val w = 64
        val h = 64

        // Case 1: Black background (0xFF0A0A0A, sum = 30 < 75) with an enclosed black pupil inside a colored ring
        val blackBgPixels = IntArray(w * h) { 0xFF0A0A0A.toInt() }
        // Draw colored ring [16..48, 16..48]
        fillRect(blackBgPixels, w, 16, 16, 48, 48, 0xFFF2C6A0.toInt())
        // Put enclosed black pupil/hair island [26..38, 26..38] matching BG color
        fillRect(blackBgPixels, w, 26, 26, 38, 38, 0xFF0A0A0A.toInt())

        val blackRes = PngAtlasSlicerCore.removeBackgroundWithBlackGuard(blackBgPixels, w, h)
        assertTrue("Outer black BG must be cleared", blackRes.borderPixelsRemoved > 2000)
        assertTrue("Black-BG safety guard MUST skip enclosed inner pockets", blackRes.skippedInnerPocketsForDarkBg)
        assertEquals(0, blackRes.innerPocketPixelsRemoved)
        // Outer corner is transparent, enclosed black pupil MUST remain opaque!
        assertEquals(0, (blackBgPixels[0] ushr 24) and 0xFF)
        assertEquals(255, (blackBgPixels[32 * w + 32] ushr 24) and 0xFF)

        // Case 2: White background (0xFFFFFFFF, sum = 765 >= 75) with an enclosed white arm-torso pocket
        val whiteBgPixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        fillRect(whiteBgPixels, w, 16, 16, 48, 48, 0xFF2277CC.toInt())
        fillRect(whiteBgPixels, w, 26, 26, 38, 38, 0xFFFFFFFF.toInt())

        val whiteRes = PngAtlasSlicerCore.removeBackgroundWithBlackGuard(whiteBgPixels, w, h)
        assertFalse(whiteRes.skippedInnerPocketsForDarkBg)
        assertTrue("Light/white BG MUST clear enclosed inner pocket", whiteRes.innerPocketPixelsRemoved >= 100)
        assertEquals(0, (whiteBgPixels[32 * w + 32] ushr 24) and 0xFF)
        assertEquals(255, (whiteBgPixels[18 * w + 18] ushr 24) and 0xFF)
    }

    @Test
    fun bfsIslandGrab_isolatesTappedIslandWithin10PxAndIgnoresNeighbors() {
        val w = 100
        val h = 100
        val pixels = IntArray(w * h)
        // Island A (red) at [10..29, 10..29]
        fillRect(pixels, w, 10, 10, 30, 30, 0xFFE63946.toInt())
        // Island B (blue) at [60..79, 60..79]
        fillRect(pixels, w, 60, 60, 80, 80, 0xFF2563EB.toInt())

        val src = PixelBuffer(pixels, w, h)
        // Tap 5px outside Island A edge (within 10px radius)
        val grabbedA = PngAtlasSlicerCore.grabIslandAtPoint(src, tapX = 35, tapY = 20)
        assertNotNull("Should snap to Island A within 10px radius", grabbedA)
        assertTrue(grabbedA!!.width in 20..22)
        assertTrue(grabbedA.height in 20..22)
        assertTrue("Grabbed island must stay in Island A bounds", grabbedA.srcX <= 10 && grabbedA.srcX + grabbedA.width <= 32)

        // Tap far in empty space (> 10px from both islands) returns null
        assertNull(PngAtlasSlicerCore.grabIslandAtPoint(src, tapX = 48, tapY = 48))
    }

    @Test
    fun dragBoxCrop_enforcesMinimum12PxAndAutoTrimsTransparentPadding() {
        val w = 80
        val h = 80
        val pixels = IntArray(w * h)
        fillRect(pixels, w, 25, 25, 45, 50, 0xFF10B981.toInt())
        val src = PixelBuffer(pixels, w, h)

        // Tiny drag (< 12px) rejected
        assertNull(PngAtlasSlicerCore.cropBoxAutoTrim(src, 25, 25, 34, 34))

        // Generous drag [10..70, 10..70] trims tightly to [24..46, 24..51] (with 1px AA pad)
        val cropped = PngAtlasSlicerCore.cropBoxAutoTrim(src, 10, 10, 70, 70)
        assertNotNull(cropped)
        assertEquals(22, cropped!!.width)
        assertEquals(27, cropped.height)
    }

    @Test
    fun autoDetectPickParts_assignsHeadTorsoAndDualSideLimbsAccurately() {
        val w = 200
        val h = 240
        val pixels = IntArray(w * h)
        // Head (top center)
        fillRect(pixels, w, 80, 10, 120, 50, 0xFFF2C6A0.toInt())
        // Torso (mid center)
        fillRect(pixels, w, 75, 65, 125, 130, 0xFFFF9933.toInt())
        // R_UpperArm & R_LowerArm (left side of sheet, x < 100)
        fillRect(pixels, w, 35, 70, 55, 105, 0xFFFF9933.toInt())
        fillRect(pixels, w, 35, 112, 55, 145, 0xFFF2C6A0.toInt())
        // L_UpperArm & L_LowerArm (right side of sheet, x >= 100)
        fillRect(pixels, w, 145, 70, 165, 105, 0xFFFF9933.toInt())
        fillRect(pixels, w, 145, 112, 165, 145, 0xFFF2C6A0.toInt())
        // R_UpperLeg & R_LowerLeg (bottom-left)
        fillRect(pixels, w, 70, 145, 92, 185, 0xFFEEEEEE.toInt())
        fillRect(pixels, w, 70, 192, 92, 230, 0xFFDDDDDD.toInt())
        // L_UpperLeg & L_LowerLeg (bottom-right)
        fillRect(pixels, w, 108, 145, 130, 185, 0xFFEEEEEE.toInt())
        fillRect(pixels, w, 108, 192, 130, 230, 0xFFDDDDDD.toInt())

        val detected = PngAtlasSlicerCore.autoDetectPickParts(PixelBuffer(pixels, w, h))
        assertTrue(AtlasPartSlot.HEAD in detected)
        assertTrue(AtlasPartSlot.CHEST_BODY in detected)
        assertTrue(AtlasPartSlot.R_UPPER_ARM in detected)
        assertTrue(AtlasPartSlot.L_UPPER_ARM in detected)
        assertTrue(AtlasPartSlot.R_UPPER_LEG in detected)
        assertTrue(AtlasPartSlot.L_UPPER_LEG in detected)
        // Verify dual-side separation (R is left of center, L is right of center)
        assertTrue(detected[AtlasPartSlot.R_UPPER_ARM]!!.srcX < detected[AtlasPartSlot.L_UPPER_ARM]!!.srcX)
        assertTrue(detected[AtlasPartSlot.R_UPPER_LEG]!!.srcX < detected[AtlasPartSlot.L_UPPER_LEG]!!.srcX)
    }

    @Test
    fun ninePinAutoCut_extractsCoreSkeletalPartsFromFullBodyCutout() {
        val w = 160
        val h = 240
        val pixels = IntArray(w * h)
        // Paint a full standing human silhouette covering head, neck, torso, arms, and legs
        fillRect(pixels, w, 62, 16, 98, 62, 0xFFF2C6A0.toInt())   // Head
        fillRect(pixels, w, 72, 60, 88, 76, 0xFFE5B58E.toInt())   // Neck
        fillRect(pixels, w, 56, 74, 104, 140, 0xFFFF9933.toInt()) // Torso
        fillRect(pixels, w, 30, 78, 56, 150, 0xFFFF8822.toInt())  // R Arm
        fillRect(pixels, w, 104, 78, 130, 150, 0xFFFF8822.toInt())// L Arm
        fillRect(pixels, w, 56, 138, 78, 228, 0xFFF8FAFC.toInt()) // R Leg
        fillRect(pixels, w, 82, 138, 104, 228, 0xFFF8FAFC.toInt())// L Leg

        val parts = PngAtlasSlicerCore.autoCutFromNinePins(PixelBuffer(pixels, w, h), NinePinSkeleton())
        assertTrue("Expected at least 9 cut parts, got ${parts.size}", parts.size >= 9)
        assertTrue(AtlasPartSlot.HEAD in parts)
        assertTrue(AtlasPartSlot.CHEST_BODY in parts)
        assertTrue(AtlasPartSlot.R_UPPER_ARM in parts)
        assertTrue(AtlasPartSlot.L_UPPER_ARM in parts)
        assertTrue(AtlasPartSlot.R_UPPER_LEG in parts)
        assertTrue(AtlasPartSlot.L_UPPER_LEG in parts)
    }

    @Test
    fun fiveViewSheetSplitter_splitsFiveHorizontalPosesIntoAllFiveTurnaroundBanks() {
        val w = 500
        val h = 120
        val pixels = IntArray(w * h)
        // 5 distinct character columns separated by 20px transparent vertical gutters
        val xStarts = intArrayOf(10, 110, 210, 310, 410)
        val colors = intArrayOf(0xFFE63946.toInt(), 0xFF2A9D8F.toInt(), 0xFF2563EB.toInt(), 0xFFF4A261.toInt(), 0xFF9B5DE5.toInt())
        for (i in 0 until 5) {
            fillRect(pixels, w, xStarts[i], 15, xStarts[i] + 75, 108, colors[i])
        }

        val banks = PngAtlasSlicerCore.splitFiveViewSheet(PixelBuffer(pixels, w, h))
        assertEquals(5, banks.size)
        assertEquals(
            setOf(
                CharacterOrientation.FRONT,
                CharacterOrientation.THREE_QUARTER_FRONT,
                CharacterOrientation.SIDE,
                CharacterOrientation.THREE_QUARTER_BACK,
                CharacterOrientation.BACK
            ),
            banks.keys
        )
        for ((_, buf) in banks) {
            assertTrue("Each split character view should be ~75px wide", buf.width in 73..79)
            assertTrue("Each split character view should be ~93px tall", buf.height in 91..97)
        }
    }

    private fun fillRect(pixels: IntArray, width: Int, x0: Int, y0: Int, x1: Int, y1: Int, argb: Int) {
        for (y in y0 until y1) {
            val row = y * width
            for (x in x0 until x1) {
                pixels[row + x] = argb
            }
        }
    }
}
