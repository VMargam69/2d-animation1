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

    @Test
    fun kaitoFairPeachSkinAndDefsGradientRecolorPreservesInkAndEyes() {
        val kaitoSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" data-schema="studio_v1">
              <defs>
                <linearGradient id="FRONT_skin" x1="0" y1="0" x2="1" y2="1">
                  <stop offset="0%" stop-color="#FFEAD5"/>
                  <stop offset="65%" stop-color="#FCDAC0"/>
                  <stop offset="100%" stop-color="#F9CFAF"/>
                </linearGradient>
                <linearGradient id="FRONT_jacket" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#334155"/>
                  <stop offset="100%" stop-color="#1E293B"/>
                </linearGradient>
              </defs>
              <g id="slot_head">
                <path d="M100 100 L200 100" fill="url(#FRONT_skin)" stroke="#0F172A" stroke-width="6"/>
                <ellipse cx="140" cy="140" rx="10" ry="12" fill="#FFFFFF"/>
              </g>
              <g id="slot_torso">
                <rect x="600" y="50" width="220" height="320" fill="url(#FRONT_jacket)" stroke="#0F172A"/>
              </g>
            </svg>
        """.trimIndent()

        val recolored = CharacterRecolorCore.recolorSvgSkin(kaitoSvg, SkinTonePreset.DEEP.hex)
        assertFalse("Fair peach skin highlight #FFEAD5 must be recolored", recolored.contains("#FFEAD5", ignoreCase = true))
        assertFalse("Fair peach skin midtone #FCDAC0 must be recolored", recolored.contains("#FCDAC0", ignoreCase = true))
        assertFalse("Fair peach skin shadow #F9CFAF must be recolored", recolored.contains("#F9CFAF", ignoreCase = true))
        assertTrue("Dark ink outline #0F172A must be preserved", recolored.contains("#0F172A", ignoreCase = true))
        assertTrue("Pure white eye sclera #FFFFFF must be preserved", recolored.contains("#FFFFFF", ignoreCase = true))
        assertTrue("Jacket dark navy #334155 must stay untouched during skin recolor", recolored.contains("#334155", ignoreCase = true))
    }

    @Test
    fun kaitoSvgDefsGarmentRecolorDyesDarkJacketPantsShoesHairAndAccessoryIndependently() {
        val kaitoSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" data-schema="studio_v1">
              <defs>
                <linearGradient id="FRONT_skin"><stop offset="0%" stop-color="#FFEAD5"/><stop offset="100%" stop-color="#F9CFAF"/></linearGradient>
                <linearGradient id="FRONT_jacket"><stop offset="0%" stop-color="#334155"/><stop offset="100%" stop-color="#1E293B"/></linearGradient>
                <linearGradient id="FRONT_pants"><stop offset="0%" stop-color="#273449"/><stop offset="100%" stop-color="#1A2232"/></linearGradient>
                <linearGradient id="FRONT_shoe"><stop offset="0%" stop-color="#38BDF8"/><stop offset="100%" stop-color="#0284C7"/></linearGradient>
                <linearGradient id="FRONT_hair"><stop offset="0%" stop-color="#1E293B"/><stop offset="100%" stop-color="#0F172A"/></linearGradient>
                <linearGradient id="FRONT_scarf"><stop offset="0%" stop-color="#F59E0B"/><stop offset="100%" stop-color="#D97706"/></linearGradient>
              </defs>
              <g id="slot_head"><circle cx="200" cy="200" r="90" fill="url(#FRONT_skin)" stroke="#0F172A"/></g>
              <g id="slot_hair_front"><path d="M0 0" fill="url(#FRONT_hair)" stroke="#0F172A"/></g>
              <g id="slot_torso"><rect x="600" y="60" width="200" height="300" fill="url(#FRONT_jacket)" stroke="#0F172A"/></g>
              <g id="slot_leg_upper"><rect x="850" y="1100" width="120" height="280" fill="url(#FRONT_pants)" stroke="#0F172A"/></g>
              <g id="slot_foot_r"><rect x="1200" y="1400" width="140" height="90" fill="url(#FRONT_shoe)" stroke="#0F172A"/></g>
              <g id="slot_accessory_body"><rect x="640" y="90" width="140" height="50" fill="url(#FRONT_scarf)" stroke="#0F172A"/></g>
            </svg>
        """.trimIndent()

        // 1. Dye SHIRT crimson red -> dark navy jacket stops must change, skin/pants/scarf stay intact
        val dyedShirt = CharacterRecolorCore.recolorSvgGarment(kaitoSvg, OutfitGarmentZone.SHIRT, "#DC2626", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Dark navy jacket stop #334155 must be dyed", dyedShirt.contains("#334155", ignoreCase = true))
        assertTrue("Skin gradient must stay untouched", dyedShirt.contains("#FFEAD5", ignoreCase = true))
        assertTrue("Pants gradient must stay untouched when dyeing SHIRT", dyedShirt.contains("#273449", ignoreCase = true))
        assertTrue("Scarf gradient must stay untouched when dyeing SHIRT", dyedShirt.contains("#F59E0B", ignoreCase = true))

        // 2. Dye PANTS royal blue -> pants stops change, jacket untouched
        val dyedPants = CharacterRecolorCore.recolorSvgGarment(kaitoSvg, OutfitGarmentZone.PANTS, "#2563EB", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Pants stop #273449 must be dyed", dyedPants.contains("#273449", ignoreCase = true))
        assertTrue("Jacket stop #334155 must remain untouched when dyeing PANTS", dyedPants.contains("#334155", ignoreCase = true))

        // 3. Dye SHOES emerald green
        val dyedShoes = CharacterRecolorCore.recolorSvgGarment(kaitoSvg, OutfitGarmentZone.SHOES, "#16A34A", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Shoe stop #38BDF8 must be dyed", dyedShoes.contains("#38BDF8", ignoreCase = true))

        // 4. Dye HAIR amethyst purple
        val dyedHair = CharacterRecolorCore.recolorSvgGarment(kaitoSvg, OutfitGarmentZone.HAIR, "#7C3AED", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Hair stop #1E293B inside FRONT_hair must be dyed", dyedHair.contains("<linearGradient id=\"FRONT_hair\"><stop offset=\"0%\" stop-color=\"#1E293B\"", ignoreCase = true))
        assertTrue("Skin gradient must remain untouched when dyeing HAIR", dyedHair.contains("#FFEAD5", ignoreCase = true))

        // 5. Dye ACCESSORY teal
        val dyedAcc = CharacterRecolorCore.recolorSvgGarment(kaitoSvg, OutfitGarmentZone.ACCESSORY, "#0D9488", AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Scarf stop #F59E0B must be dyed", dyedAcc.contains("#F59E0B", ignoreCase = true))
        assertTrue("Jacket stop #334155 must remain untouched when dyeing ACCESSORY", dyedAcc.contains("#334155", ignoreCase = true))
    }

    @Test
    fun advancePseudo3DSynthesizesLivelyMotionAcrossAllAnimationsAndFiveAngles() {
        val baseConfig = com.example.model.Pseudo3DConfig.fromPreset(com.example.model.Pseudo3DPreset.LIVE2D_STUDIO)
        val presets = listOf(
            com.example.model.AnimationPresetType.WALK,
            com.example.model.AnimationPresetType.RUNNING,
            com.example.model.AnimationPresetType.JUMPING,
            com.example.model.AnimationPresetType.DANCING,
            com.example.model.AnimationPresetType.FIGHTING,
            com.example.model.AnimationPresetType.TALKING,
            com.example.model.AnimationPresetType.WAVING,
            com.example.model.AnimationPresetType.IDLE
        )
        val angles = com.example.model.CharacterOrientation.entries

        for (preset in presets) {
            for (angle in angles) {
                val synthesized = Pseudo3DRigEngine.synthesizeAutoPseudo3D(
                    baseConfig = baseConfig,
                    presetType = preset,
                    fullBodyAnimationId = null,
                    orientation = angle,
                    phase = 0.25f,
                    timeSec = 0f // Verify phase-derived time fallback works even when preview omits timeSec
                )
                assertTrue("2.5D must remain enabled for $preset @ $angle", synthesized.enabled)
                assertFalse("autoAngleSwap must stay disabled to prevent mid-walk flip-flopping for $preset", synthesized.autoAngleSwap)
                val totalMotion = abs(synthesized.headYawDeg) + abs(synthesized.headPitchDeg) + abs(synthesized.bodyTurnDeg)
                assertTrue("Expected lively non-zero Advance 2.5D motion for $preset @ $angle, got $totalMotion", totalMotion > 0.5f)

                val resolved = Pseudo3DRigEngine.resolveTurnaroundOrientation(
                    baseOrientation = angle,
                    currentOrientation = angle,
                    state = synthesized,
                    hasExplicitTurnKeyframeOrInput = false
                )
                assertEquals("Resolved angle must preserve user-selected angle $angle", angle, resolved)

                val headTx = Pseudo3DRigEngine.computeSlotTransform(
                    slotId = "slot_head",
                    angle = angle,
                    state = synthesized,
                    timeSec = 0.5f
                )
                assertEquals("Zero head skewY shear guardrail", 0f, headTx.skewY, 0.0001f)
                assertTrue("Head scaleX must stay finite & healthy", headTx.scaleX in 0.65f..1.25f)
            }
        }
    }

    @Test
    fun compositeSvgRecolorDeepToFairNeverTrapsHandsAndProtectsTrimAndScarf() {
        val kaitoSvg = com.example.data.KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(
            com.example.model.CharacterOrientation.FRONT
        )

        // Step 1: Apply Deep skin + Crimson shirt
        val deepState = ActiveRecolorState(
            skinHex = SkinTonePreset.DEEP.hex,
            outfitHexByZone = mapOf(OutfitGarmentZone.SHIRT to "#B91C1C")
        )
        val deepSvg = CharacterRecolorCore.recolorSvgComposite(kaitoSvg, deepState, AtlasSchemaType.STUDIO_V1_36)
        assertFalse("Deep skin must replace original hand fill #FCDAC0", deepSvg.contains("fill=\"#FCDAC0\"", ignoreCase = true))
        assertTrue("Gold cuff trim #F59E0B must stay preserved when dyeing jacket gradient", deepSvg.contains("#F59E0B", ignoreCase = true))
        assertTrue("Cyan tech glow #38BDF8 must stay preserved when dyeing jacket gradient", deepSvg.contains("#38BDF8", ignoreCase = true))

        // Step 2: Switch back to Fair skin from pristine original SVG -> hands must become bright Fair, NOT trapped dark!
        val fairState = deepState.copy(skinHex = SkinTonePreset.FAIR.hex)
        val fairSvg = CharacterRecolorCore.recolorSvgComposite(kaitoSvg, fairState, AtlasSchemaType.STUDIO_V1_36)
        assertNotEquals("Switching Deep -> Fair must change hand/skin SVG output", deepSvg, fairSvg)
        assertTrue("Scarf gradient FRONT_scarf must stay intact during skin recolor", fairSvg.contains("id=\"FRONT_scarf\""))
        assertTrue("Eye iris gradient FRONT_iris must stay intact during skin recolor", fairSvg.contains("id=\"FRONT_iris\""))
    }

    @Test
    fun rigFitArmsOverTorsoWorksEvenWithAdvance25DEnabled() {
        val defaultFit = com.example.model.RigFitConfig(armsOverTorso = false)
        val armsFrontFit = com.example.model.RigFitConfig(armsOverTorso = true)

        val defaultOrder = ConcentricBallJointMath.resolveLayerOrder(
            rigFit = defaultFit,
            orientation = com.example.model.CharacterOrientation.THREE_QUARTER_FRONT,
            pseudo3DEnabled = true
        )
        val armsFrontOrder = ConcentricBallJointMath.resolveLayerOrder(
            rigFit = armsFrontFit,
            orientation = com.example.model.CharacterOrientation.THREE_QUARTER_FRONT,
            pseudo3DEnabled = true
        )

        val torsoIdxDefault = defaultOrder.indexOf(Pseudo3DPartLayer.TORSO)
        val torsoIdxFront = armsFrontOrder.indexOf(Pseudo3DPartLayer.TORSO)
        val armLIdxFront = armsFrontOrder.indexOf(Pseudo3DPartLayer.L_ARM)
        val armRIdxFront = armsFrontOrder.indexOf(Pseudo3DPartLayer.R_ARM)

        assertTrue("Default 3/4 Front order places far arm behind torso", defaultOrder.indexOf(Pseudo3DPartLayer.L_ARM) < torsoIdxDefault)
        assertTrue("Arms Over Torso must place BOTH arms after torso even with Advance 2.5D ON", armLIdxFront > torsoIdxFront && armRIdxFront > torsoIdxFront)
    }
}

