package com.example.engine

import com.example.model.AtlasSchemaType
import com.example.model.PoseKeyframeOffsets
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CharacterRecolorEngineTest {

    @Test
    fun skinHueConeRecolorPreservesBlackHairWhiteEyesAndBlueOutfit() {
        val baseSkin = (0xFF shl 24) or 0xE8B48A // Wheat skin
        val shadedSkin = (0xFF shl 24) or 0xC68E62 // Shaded jawline skin
        val blackHair = (0xFF shl 24) or 0x161412 // Dark ink / black hair (lum < 105)
        val whiteEye = (0xFF shl 24) or 0xFFFFFF // Pure white sclera / pajama
        val blueShirt = (0xFF shl 24) or 0x1E40AF // Unrelated garment hue (~226 deg)
        val transparent = 0x00E8B48A

        val pixels = intArrayOf(baseSkin, shadedSkin, blackHair, whiteEye, blueShirt, transparent)
        val deepTargetRgb = CharacterRecolorCore.parseHexRgb(SkinTonePreset.DEEP.hex)!!

        val out = CharacterRecolorCore.recolorRasterSkinPixels(
            sourcePixels = pixels,
            targetSkinRgb = deepTargetRgb,
            baseSkinRgb = 0xE8B48A
        )

        // Skin pixels MUST darken significantly toward Deep preset while preserving shadow ordering
        val newBaseL = CharacterRecolorCore.rgbToHsl(out[0] and 0xFFFFFF).l
        val newShadedL = CharacterRecolorCore.rgbToHsl(out[1] and 0xFFFFFF).l
        assertTrue("Expected base skin darkened to < 0.36L, got $newBaseL", newBaseL < 0.36f)
        assertTrue("Expected shaded skin to stay darker than base skin ($newShadedL < $newBaseL)", newShadedL < newBaseL)

        // Black hair, white eyes, blue shirt, and transparent pixels MUST be 100% untouched
        assertEquals("Black hair / ink outline must be untouched", blackHair, out[2])
        assertEquals("White eye / pajama must be untouched", whiteEye, out[3])
        assertEquals("Blue outfit outside 25° skin hue cone must be untouched", blueShirt, out[4])
        assertEquals("Transparent pixel must stay untouched", transparent, out[5])
    }

    @Test
    fun proportionalPowerCurveDarkeningMatchesSpecFormula() {
        val baseL = 0.72f
        val targetL = 0.25f
        val pixelL = 0.54f
        val computed = CharacterRecolorCore.computeProportionalPowerLightness(pixelL, baseL, targetL)
        val expected = (targetL * Math.pow((pixelL / baseL).toDouble(), 1.05).toFloat()).coerceIn(0.05f, 0.96f)
        assertEquals(expected, computed, 0.0005f)
    }

    @Test
    fun svgSkinRecolorUpdatesSkinFillsWithoutCorruptingOutlinesOrShirt() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" data-schema="studio_v1">
              <g id="slot_head">
                <circle cx="200" cy="200" r="100" fill="#E8B48A" stroke="#18181B" stroke-width="6"/>
                <ellipse cx="170" cy="190" rx="14" ry="16" fill="#FFFFFF"/>
              </g>
              <g id="slot_torso">
                <rect x="620" y="60" width="240" height="320" fill="#1E40AF" stroke="#18181B"/>
              </g>
            </svg>
        """.trimIndent()

        val recolored = CharacterRecolorCore.recolorSvgSkin(svg, SkinTonePreset.BROWN.hex, "#E8B48A")
        assertFalse("Original wheat skin hex should be replaced", recolored.contains("#E8B48A", ignoreCase = true))
        assertTrue("Black outline #18181B must be preserved", recolored.contains("#18181B"))
        assertTrue("White sclera #FFFFFF must be preserved", recolored.contains("#FFFFFF"))
        assertTrue("Blue torso #1E40AF must be preserved", recolored.contains("#1E40AF"))
    }

    @Test
    fun garmentRecolorDyesTargetZoneWhileProtectingOutlinesAndSkin() {
        val shirtPixel = (0xFF shl 24) or 0xE65100 // Orange kurta
        val outlinePixel = (0xFF shl 24) or 0x1A1A1A // Dark ink outline
        val forearmSkin = (0xFF shl 24) or 0xE8B48A // Exposed skin

        val out = CharacterRecolorCore.recolorGarmentPixels(
            sourcePixels = intArrayOf(shirtPixel, outlinePixel, forearmSkin),
            targetGarmentRgb = 0x15803D, // Emerald green
            protectSkin = true,
            baseSkinRgb = 0xE8B48A
        )

        val shirtHsl = CharacterRecolorCore.rgbToHsl(out[0] and 0xFFFFFF)
        val greenHsl = CharacterRecolorCore.rgbToHsl(0x15803D)
        assertTrue(
            "Expected garment hue near green (${greenHsl.h}°), got ${shirtHsl.h}°",
            CharacterRecolorCore.hueDifferenceDeg(shirtHsl.h, greenHsl.h) < 12f
        )
        assertEquals("Dark ink outline must stay protected", outlinePixel, out[1])
        assertEquals("Skin pixel inside garment slot must stay protected", forearmSkin, out[2])

        // Also test SVG garment recolor targeting SHIRT only (leaving PANTS untouched)
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" data-schema="studio_v1">
              <g id="slot_torso"><rect x="600" y="50" width="200" height="300" fill="#E65100" stroke="#18181B"/></g>
              <g id="slot_leg_upper"><rect x="850" y="1100" width="120" height="300" fill="#1E40AF"/></g>
            </svg>
        """.trimIndent()
        val dyedSvg = CharacterRecolorCore.recolorSvgGarment(svg, OutfitGarmentZone.SHIRT, "#15803D", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Torso orange should be dyed", dyedSvg.contains("#E65100", ignoreCase = true))
        assertTrue("Pants blue must remain untouched when dyeing SHIRT", dyedSvg.contains("#1E40AF", ignoreCase = true))
    }

    @Test
    fun directStagePoseDragSolverComputesPivotAnglesClampsLimitsAndFormatsHud() {
        // Rotating 90 degrees clockwise around pivot (100, 100): from (200, 100) -> (100, 200)
        val delta90 = DirectStagePoseDragSolver.computePivotAngleDeltaDeg(
            pivotX = 100f, pivotY = 100f,
            startX = 200f, startY = 100f,
            currentX = 100f, currentY = 200f
        )
        assertEquals(90f, delta90, 0.25f)

        // Wrap across -180/+180 boundary should yield small signed delta (-20°), never +340°
        val wrapDelta = DirectStagePoseDragSolver.computePivotAngleDeltaDeg(
            pivotX = 0f, pivotY = 0f,
            startX = -100f, startY = -17.63f, // ~-170°
            currentX = -100f, currentY = 17.63f // ~+170° -> shortest delta is -20°
        )
        assertTrue("Expected small wrapped delta (~-20°), got $wrapDelta", abs(wrapDelta + 20f) < 2.5f)

        // Apply +42° to R_UpperArm -> exact HUD label "R_UpperArm: 42°"
        val res = DirectStagePoseDragSolver.applyBoneAngleDelta(
            bone = StagePoseBone.R_UPPER_ARM,
            baseOffsets = PoseKeyframeOffsets(),
            deltaDeg = 42f,
            flipHorizontal = false,
            enforceLimits = true
        )
        assertEquals(42f, res.updatedOffsets.rightArmOffset, 0.01f)
        assertEquals("R_UpperArm: 42°", res.hudLabel)

        // Head must clamp strictly to [-45°, +45°] when joint limits enabled
        val clampedHead = DirectStagePoseDragSolver.applyBoneAngleDelta(
            bone = StagePoseBone.HEAD,
            baseOffsets = PoseKeyframeOffsets(),
            deltaDeg = 120f,
            enforceLimits = true
        )
        assertEquals(45f, clampedHead.updatedOffsets.headNodOffset, 0.01f)
        assertEquals("Head: 45°", clampedHead.hudLabel)
    }
}
