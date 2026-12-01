package com.example.engine

import com.example.data.BuiltInCatalog
import com.example.model.*
import com.example.viewmodel.ProjectMutator
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/**
 * Pure-JVM unit tests for the Live2D-style 2.5D Pseudo-3D Character Animation Engine
 * verifying all 8 Anti-Bug Guardrails, 5-angle biomechanics, determinism, clamping,
 * universal keyframe interpolation, Director Script integration, and Moshi JSON compatibility.
 */
class Pseudo3DRigEngineTest {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    // 1. Guardrail #8: Disabled / Clean State Reset
    @Test
    fun disabledStateReturnsStrictIdentityAndNeutralLimbs() {
        val off = Pseudo3DConfig(
            enabled = false,
            headYawDeg = 35f,
            headPitchDeg = -20f,
            bodyTurnDeg = 25f,
            rimLightIntensity = 0.9f
        )
        val slots = listOf(
            "slot_head", "slot_hair_front", "slot_hair_back",
            "slot_eyeball", "slot_lip_idle", "slot_chest_body"
        )
        for (angle in CharacterOrientation.entries) {
            for (slot in slots) {
                val tf = Pseudo3DRigEngine.computeSlotTransform(slot, angle, off, timeSec = 1.25f)
                assertEquals("dx must be 0 when off ($slot, $angle)", 0f, tf.dx, 1e-6f)
                assertEquals("dy must be 0 when off ($slot, $angle)", 0f, tf.dy, 1e-6f)
                assertEquals("scaleX must be 1 when off ($slot, $angle)", 1f, tf.scaleX, 1e-6f)
                assertEquals("scaleY must be 1 when off ($slot, $angle)", 1f, tf.scaleY, 1e-6f)
                assertEquals("brightness must be 1 when off ($slot, $angle)", 1f, tf.brightness, 1e-6f)
                assertEquals("skewY must be 0 when off ($slot, $angle)", 0f, tf.skewY, 1e-6f)
            }
            val limbFx = Pseudo3DRigEngine.computeLimbDepthFX(
                angle = angle,
                phase = 0.25f,
                isRun = true,
                state = off,
                torsoRotDeg = 12f,
                restArmDeg = 20f
            )
            assertEquals(1f, limbFx.leftArm.scaleX, 1e-6f)
            assertEquals(1f, limbFx.leftArm.brightness, 1e-6f)
            assertEquals(1f, limbFx.rightArm.scaleX, 1e-6f)
            assertEquals(1f, limbFx.rightArm.brightness, 1e-6f)
            assertEquals(1f, limbFx.leftLeg.scaleX, 1e-6f)
            assertEquals(1f, limbFx.leftLeg.scaleY, 1e-6f)
            assertEquals(1f, limbFx.rightLeg.brightness, 1e-6f)
            assertEquals(0f, limbFx.rootSkewY, 1e-6f)
            assertEquals(0f, limbFx.headSkewY, 1e-6f)
            assertFalse(limbFx.frontBackArmFxApplied)
        }
        val breath = Pseudo3DRigEngine.computeBreathingWave(1.5f, 1f, enabled = false)
        assertEquals(Pseudo3DBreathingWave.NEUTRAL, breath)
        // When 2.5D is OFF, planted neutral inputs stay strictly NEUTRAL and light offset is ignored
        val shadowNeutral = Pseudo3DRigEngine.computeGroundShadowParams(0f, 0f, 45f, 0.8f, enabled = false)
        assertEquals(Pseudo3DGroundShadowParams.NEUTRAL, shadowNeutral)
        val shadowStride = Pseudo3DRigEngine.computeGroundShadowParams(0.4f, 0.5f, 45f, 0.8f, enabled = false)
        assertEquals("Disabled 2.5D ignores rimLight Y offset", 0f, shadowStride.offsetYRatio, 1e-6f)
        assertEquals("Tracks hip shift at 0.85x", 0.4f * 0.85f, shadowStride.offsetXRatio, 1e-5f)
        assertTrue("Live stride shadow still breathes on vertical lift", shadowStride.scaleX < 1f)
    }

    // 2. Parallax directionality & Guardrail #1 (Zero skewY, Counter-Stabilized Head)
    @Test
    fun headYawShiftsFrontFeaturesPositiveAndBackHairNegativeWithZeroSkewY() {
        val posYaw = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(
            headYawDeg = 28f,
            secondarySwayAmount = 0f // isolate pure yaw parallax
        )
        val negYaw = posYaw.copy(headYawDeg = -28f)

        val frontHairPos = Pseudo3DRigEngine.computeSlotTransform("slot_hair_front", CharacterOrientation.FRONT, posYaw, 0f)
        val eyeballPos = Pseudo3DRigEngine.computeSlotTransform("slot_eyeball", CharacterOrientation.FRONT, posYaw, 0f)
        val lipPos = Pseudo3DRigEngine.computeSlotTransform("slot_lip_idle", CharacterOrientation.FRONT, posYaw, 0f)
        val backHairPos = Pseudo3DRigEngine.computeSlotTransform("slot_hair_back", CharacterOrientation.FRONT, posYaw, 0f)
        val headPos = Pseudo3DRigEngine.computeSlotTransform("slot_head", CharacterOrientation.FRONT, posYaw, 0f)

        assertTrue("front hair must shift +X on +yaw", frontHairPos.dx > 0f)
        assertTrue("eyeball must shift +X on +yaw", eyeballPos.dx > 0f)
        assertTrue("lip must shift +X on +yaw", lipPos.dx > 0f)
        assertTrue("back hair must shift -X on +yaw", backHairPos.dx < 0f)

        // Reverse yaw reverses directions cleanly
        val frontHairNeg = Pseudo3DRigEngine.computeSlotTransform("slot_hair_front", CharacterOrientation.FRONT, negYaw, 0f)
        val backHairNeg = Pseudo3DRigEngine.computeSlotTransform("slot_hair_back", CharacterOrientation.FRONT, negYaw, 0f)
        assertTrue("front hair must shift -X on -yaw", frontHairNeg.dx < 0f)
        assertTrue("back hair must shift +X on -yaw", backHairNeg.dx > 0f)

        // Guardrail #1: Zero skewY everywhere + head counter-stabilization (-0.85x torsoRot)
        assertEquals(0f, headPos.skewY, 1e-6f)
        assertEquals(0f, frontHairPos.skewY, 1e-6f)
        assertEquals(0f, eyeballPos.skewY, 1e-6f)
        assertEquals(0f, backHairPos.skewY, 1e-6f)

        for (angle in CharacterOrientation.entries) {
            val fx = Pseudo3DRigEngine.computeLimbDepthFX(
                angle = angle,
                phase = 0.3f,
                isRun = false,
                state = posYaw,
                torsoRotDeg = 10f
            )
            assertEquals("rootSkewY must strictly be 0", 0f, fx.rootSkewY, 1e-6f)
            assertEquals("headSkewY must strictly be 0", 0f, fx.headSkewY, 1e-6f)
            assertEquals("headCounterRot must be -0.85 * torsoRot", -8.5f, fx.headCounterRotDeg, 1e-4f)
        }
    }

    // 3. Guardrail #3: Uniform Leg/Shoe Perspective Scaling (Never Opposing +sx / -sy)
    @Test
    fun frontAndBackLegsUseUniformPerspectiveScaleAndGentleLiftCompression() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(
            depthParallaxStrength = 1.0f
        )
        // At phase = 0.25 -> w = PI/2 -> sin(w) = +1.0 (depthR = +1, depthL = -1), cos(w) = 0 (zero lift)
        val walkFx = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = CharacterOrientation.FRONT,
            phase = 0.25f,
            isRun = false,
            state = cfg
        )
        assertEquals("Walk forward leg scaleX = 1.085", 1.085f, walkFx.rightLeg.scaleX, 1e-3f)
        assertEquals("Walk forward leg scaleY = 1.085 when lift=0", 1.085f, walkFx.rightLeg.scaleY, 1e-3f)
        assertEquals("Walk back leg scaleX = 0.915", 0.915f, walkFx.leftLeg.scaleX, 1e-3f)
        assertEquals("Walk back leg scaleY = 0.915 when lift=0", 0.915f, walkFx.leftLeg.scaleY, 1e-3f)

        // Run peak depth at phase = 0.25 -> 1.10 / 0.90
        val runFx = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = CharacterOrientation.FRONT,
            phase = 0.25f,
            isRun = true,
            state = cfg
        )
        assertEquals(1.10f, runFx.rightLeg.scaleX, 1e-3f)
        assertEquals(1.10f, runFx.rightLeg.scaleY, 1e-3f)

        // At peak swing-forward lift (phase = 0.5 -> cos(w) = -1 -> swR = 1, sin(w) = 0 -> sc = 1)
        val walkLiftFx = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = CharacterOrientation.FRONT,
            phase = 0.5f,
            isRun = false,
            state = cfg
        )
        assertEquals("Walk peak lift sy = sc * (1 - 0.09)", 0.91f, walkLiftFx.rightLeg.scaleY, 1e-3f)
        val runLiftFx = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = CharacterOrientation.FRONT,
            phase = 0.5f,
            isRun = true,
            state = cfg
        )
        assertEquals("Run peak lift sy = sc * (1 - 0.13)", 0.87f, runLiftFx.rightLeg.scaleY, 1e-3f)

        // Across entire stride cycle, scaleY must never exceed scaleX (only gentle lift compression)
        for (i in 0 until 24) {
            val p = i / 24f
            val fx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, p, isRun = true, state = cfg)
            assertTrue(fx.rightLeg.scaleY <= fx.rightLeg.scaleX + 1e-5f)
            assertTrue(fx.leftLeg.scaleY <= fx.leftLeg.scaleX + 1e-5f)
            // Aspect ratio stays well within natural bounds (never squished/fat)
            assertTrue(fx.rightLeg.scaleY / fx.rightLeg.scaleX >= 0.85f)
            assertTrue(fx.leftLeg.scaleY / fx.leftLeg.scaleX >= 0.85f)
        }
    }

    // 4. Guardrail #4: Restrained FRONT/BACK Arms & 3/4 Rest-Arm Compensation
    @Test
    fun frontBackArmsAreRestrainedAndScopedStrictlyWhileThreeQuarterCompensatesRestPose() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(
            depthParallaxStrength = 1.0f,
            depthShadingStrength = 1.0f
        )

        for (angle in listOf(CharacterOrientation.FRONT, CharacterOrientation.BACK)) {
            for (i in 0 until 16) {
                val fx = Pseudo3DRigEngine.computeLimbDepthFX(angle, phase = i / 16f, isRun = true, state = cfg)
                assertTrue("FRONT/BACK arm FX flag must be true", fx.frontBackArmFxApplied)
                assertTrue("upperArmR within ±5.5°", abs(fx.rightArm.upperArmAngleDeg) <= 5.51f)
                assertTrue("lowerArmR within ±8°", abs(fx.rightArm.lowerArmAngleDeg) <= 8.01f)
                assertTrue("upperArmL within ±5.5°", abs(fx.leftArm.upperArmAngleDeg) <= 5.51f)
                assertTrue("lowerArmL within ±8°", abs(fx.leftArm.lowerArmAngleDeg) <= 8.01f)
                assertTrue("arm scale in 0.925..1.075", fx.rightArm.scaleX in 0.925f..1.075f)
                assertTrue("arm brightness in 0.86..1.00 (clean neutral)", fx.rightArm.brightness in 0.86f..1.00f)
            }
        }

        // Non-FRONT/BACK views MUST NOT apply FRONT/BACK arm FX
        for (angle in listOf(
            CharacterOrientation.SIDE,
            CharacterOrientation.THREE_QUARTER_FRONT,
            CharacterOrientation.THREE_QUARTER_BACK
        )) {
            val fx = Pseudo3DRigEngine.computeLimbDepthFX(
                angle = angle,
                phase = 0.25f,
                isRun = false,
                state = cfg,
                restArmDeg = 20f
            )
            assertFalse("FRONT/BACK arm FX must NOT leak into $angle", fx.frontBackArmFxApplied)
            if (angle == CharacterOrientation.THREE_QUARTER_FRONT || angle == CharacterOrientation.THREE_QUARTER_BACK) {
                assertEquals("3/4 rest-arm compensation = -restArmDeg * 0.85", -17f, fx.armRestCompensationDeg, 1e-4f)
            }
        }
    }

    // 5. Guardrails #2 & #6: Exact 5-Angle Z-Order & Clean Neutral Near/Far Shading (3/4 BACK = LEFT-near!)
    @Test
    fun fiveAngleZOrderAndNearFarShadingMatchExactBiomechanics() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(
            depthParallaxStrength = 1.0f,
            depthShadingStrength = 1.0f
        )

        // SIDE: Right near (1.03 / 1.00), Left far (0.94 / 0.86), R_ARM on top
        val sideFx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.SIDE, 0.25f, false, cfg)
        assertEquals(1.03f, sideFx.rightArm.scaleX, 1e-4f)
        assertEquals(1.00f, sideFx.rightArm.brightness, 1e-4f)
        assertEquals(0.94f, sideFx.leftArm.scaleX, 1e-4f)
        assertEquals(0.86f, sideFx.leftArm.brightness, 1e-4f)
        assertTrue(sideFx.layerOrder.indexOf(Pseudo3DPartLayer.L_ARM) < sideFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))
        assertTrue(sideFx.layerOrder.indexOf(Pseudo3DPartLayer.R_ARM) > sideFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))

        // 3/4 FRONT: Right near (1.03 / 1.00), Left far (0.94 / 0.86)
        val tqfFx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.THREE_QUARTER_FRONT, 0.25f, false, cfg)
        assertEquals(1.03f, tqfFx.rightArm.scaleX, 1e-4f)
        assertEquals(1.00f, tqfFx.rightArm.brightness, 1e-4f)
        assertEquals(0.94f, tqfFx.leftArm.scaleX, 1e-4f)
        assertEquals(0.86f, tqfFx.leftArm.brightness, 1e-4f)
        assertTrue(tqfFx.layerOrder.indexOf(Pseudo3DPartLayer.L_ARM) < tqfFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))
        assertTrue(tqfFx.layerOrder.indexOf(Pseudo3DPartLayer.R_ARM) > tqfFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))

        // 3/4 BACK: LEFT is camera-near (1.03 / 1.00), RIGHT is camera-far (0.94 / 0.86)!
        val tqbFx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.THREE_QUARTER_BACK, 0.25f, false, cfg)
        assertEquals("3/4 BACK left arm must be near 1.03", 1.03f, tqbFx.leftArm.scaleX, 1e-4f)
        assertEquals("3/4 BACK left arm brightness must be neutral 1.00", 1.00f, tqbFx.leftArm.brightness, 1e-4f)
        assertEquals("3/4 BACK right arm must be far 0.94", 0.94f, tqbFx.rightArm.scaleX, 1e-4f)
        assertEquals("3/4 BACK right arm brightness must be subtle far 0.86", 0.86f, tqbFx.rightArm.brightness, 1e-4f)
        assertTrue("3/4 BACK R_ARM behind torso", tqbFx.layerOrder.indexOf(Pseudo3DPartLayer.R_ARM) < tqbFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))
        assertTrue("3/4 BACK L_ARM in front of torso", tqbFx.layerOrder.indexOf(Pseudo3DPartLayer.L_ARM) > tqbFx.layerOrder.indexOf(Pseudo3DPartLayer.TORSO))

        // Guardrail #2: FRONT & BACK layer order stays 100% invariant across entire stride (no mid-stride arm Z-popping)
        val frontOrder0 = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, 0.0f, false, cfg).layerOrder
        val frontOrderQ = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, 0.25f, false, cfg).layerOrder
        val frontOrder3Q = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, 0.75f, false, cfg).layerOrder
        assertEquals(frontOrder0, frontOrderQ)
        assertEquals(frontOrder0, frontOrder3Q)
        assertTrue("FRONT L_ARM behind TORSO", frontOrder0.indexOf(Pseudo3DPartLayer.L_ARM) < frontOrder0.indexOf(Pseudo3DPartLayer.TORSO))
        assertTrue("FRONT R_ARM behind TORSO", frontOrder0.indexOf(Pseudo3DPartLayer.R_ARM) < frontOrder0.indexOf(Pseudo3DPartLayer.TORSO))
    }

    // 6. Guardrail #5 & #7: Swing-Forward Knee Phase & Foot Facing Direction Integrity
    @Test
    fun swingForwardKneePhaseAndFootFacingSignsAreConsistentAcrossFiveAngles() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO)
        // Phase = 0.5 -> w = PI -> -cos(w) = +1 (right leg swinging forward), +cos(w) = -1 (left leg stance -> 0)
        val sideSwing = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.SIDE, phase = 0.5f, isRun = false, state = cfg)
        assertTrue("SIDE right knee bends forward (+)", sideSwing.rightLeg.kneeBendDeg > 20f)
        assertEquals("SIDE left leg stance knee bend = 0", 0f, sideSwing.leftLeg.kneeBendDeg, 1e-4f)
        assertEquals(1f, sideSwing.facingDir, 1e-5f)

        // 3/4 BACK reverses facingDir = -1f so knee bends anatomically backward relative to facing direction
        val backSwing = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.THREE_QUARTER_BACK, phase = 0.5f, isRun = false, state = cfg)
        assertEquals(-1f, backSwing.facingDir, 1e-5f)
        assertTrue("3/4 BACK right knee reverses sign (-)", backSwing.rightLeg.kneeBendDeg < -20f)

        // Guardrail #7: Foot facing signs across all 5 angles
        assertEquals(1f to 1f, Pseudo3DRigEngine.resolveFootFacingSigns(CharacterOrientation.SIDE))
        assertEquals(1f to 1f, Pseudo3DRigEngine.resolveFootFacingSigns(CharacterOrientation.THREE_QUARTER_FRONT))
        assertEquals(-1f to -1f, Pseudo3DRigEngine.resolveFootFacingSigns(CharacterOrientation.THREE_QUARTER_BACK))
        assertEquals(-1f to 1f, Pseudo3DRigEngine.resolveFootFacingSigns(CharacterOrientation.FRONT))
        assertEquals(-1f to 1f, Pseudo3DRigEngine.resolveFootFacingSigns(CharacterOrientation.BACK))
    }

    // 7. Extreme & NaN/Infinity Clamping Safety
    @Test
    fun extremeAndNonFiniteInputsClampSafelyWithPositiveScale() {
        val extreme = Pseudo3DConfig(
            enabled = true,
            preset = Pseudo3DPreset.CINEMATIC_25D,
            headYawDeg = 180f,
            headPitchDeg = -90f,
            bodyTurnDeg = Float.NaN,
            bodyLeanDeg = Float.POSITIVE_INFINITY,
            depthParallaxStrength = 5f,
            breathingAmount = -3f,
            secondarySwayAmount = Float.NEGATIVE_INFINITY,
            depthShadingStrength = 10f,
            rimLightIntensity = 99f,
            rimLightAngleDeg = -750f
        )
        val sanitized = Pseudo3DRigEngine.sanitize(extreme)
        assertEquals(45f, sanitized.headYawDeg, 1e-4f)
        assertEquals(-30f, sanitized.headPitchDeg, 1e-4f)
        assertEquals(0f, sanitized.bodyTurnDeg, 1e-4f)
        assertEquals(0f, sanitized.bodyLeanDeg, 1e-4f)
        assertEquals(1f, sanitized.depthParallaxStrength, 1e-4f)
        assertEquals(0f, sanitized.breathingAmount, 1e-4f)
        assertTrue(sanitized.rimLightAngleDeg in 0f..360f)

        val tf = Pseudo3DRigEngine.computeSlotTransform("slot_head", CharacterOrientation.FRONT, extreme, timeSec = Float.NaN)
        assertTrue("scaleX must remain > 0", tf.scaleX > 0f && tf.scaleX.isFinite())
        assertTrue("scaleY must remain > 0", tf.scaleY > 0f && tf.scaleY.isFinite())
        assertTrue("dx must be finite", tf.dx.isFinite())
        assertTrue("dy must be finite", tf.dy.isFinite())
    }

    // 8. Determinism Guarantee (Live Scrubbing == MP4 Export Frame-for-Frame)
    @Test
    fun mathIsBitIdenticalForSameInputs() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.CINEMATIC_25D).copy(headYawDeg = 17.5f, headPitchDeg = -8.2f)
        val a = Pseudo3DRigEngine.computeSlotTransform("slot_hair_back", CharacterOrientation.THREE_QUARTER_FRONT, cfg, 2.375f)
        val b = Pseudo3DRigEngine.computeSlotTransform("slot_hair_back", CharacterOrientation.THREE_QUARTER_FRONT, cfg, 2.375f)
        assertEquals(a, b)

        val fxA = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, 0.625f, true, cfg, 4.5f)
        val fxB = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.FRONT, 0.625f, true, cfg, 4.5f)
        assertEquals(fxA, fxB)
    }

    // 9. 5-Angle Turnaround ±10° Anti-Flicker Hysteresis & Default Angle Lock
    @Test
    fun turnaroundOrientationAppliesTenDegreeHysteresis() {
        // Default autoAngleSwap MUST be false on config and all presets (prevent mid-walk flip-flopping)
        assertFalse(Pseudo3DConfig().autoAngleSwap)
        assertFalse(Pseudo3DConfig.fromPreset(Pseudo3DPreset.SUBTLE_25D).autoAngleSwap)
        assertFalse(Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).autoAngleSwap)
        assertFalse(Pseudo3DConfig.fromPreset(Pseudo3DPreset.CINEMATIC_25D).autoAngleSwap)

        // Boundary between FRONT and THREE_QUARTER_FRONT is 22.5° (±10° -> 32.5° up, 12.5° down)
        assertEquals(
            CharacterOrientation.FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientationFromAngle(CharacterOrientation.FRONT, 31.0f, true)
        )
        assertEquals(
            CharacterOrientation.THREE_QUARTER_FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientationFromAngle(CharacterOrientation.FRONT, 33.5f, true)
        )
        // Once in THREE_QUARTER_FRONT, hovering at 14° stays in THREE_QUARTER_FRONT (zero flicker!)
        assertEquals(
            CharacterOrientation.THREE_QUARTER_FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientationFromAngle(CharacterOrientation.THREE_QUARTER_FRONT, 14.0f, true)
        )
        assertEquals(
            CharacterOrientation.FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientationFromAngle(CharacterOrientation.THREE_QUARTER_FRONT, 12.0f, true)
        )
        // Disabled autoAngleSwap never changes orientation
        assertEquals(
            CharacterOrientation.FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientationFromAngle(CharacterOrientation.FRONT, 175.0f, false)
        )
    }

    // 10. Ground Shadow & 3x3 Baked-Face Head Mesh Warp (Zero Allocation)
    @Test
    fun groundShadowAndHeadMeshWarpBehavePredictably() {
        val planted = Pseudo3DRigEngine.computeGroundShadowParams(0.2f, verticalLiftNorm = 0f, rimLightAngleDeg = 35f, rimLightIntensity = 0.5f, enabled = true)
        val jumped = Pseudo3DRigEngine.computeGroundShadowParams(0.2f, verticalLiftNorm = 0.8f, rimLightAngleDeg = 35f, rimLightIntensity = 0.5f, enabled = true)
        assertTrue("Shadow shrinks on vertical lift", jumped.scaleX < planted.scaleX)
        assertTrue("Shadow softens on vertical lift", jumped.alphaMultiplier < planted.alphaMultiplier)

        val verts = FloatArray(32)
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(headYawDeg = 30f, headPitchDeg = 10f)
        Pseudo3DRigEngine.fillHeadMeshVertices(100f, 100f, cfg, verts)
        assertTrue("All 32 mesh floats must be finite", verts.all { it.isFinite() })
        // Top-left (iy=0, ix=0 -> idx 1) and top-right (iy=0, ix=3 -> idx 7) stay level (zero skewY)
        assertEquals("Top corners stay level (zero skewY)", verts[1], verts[7], 1e-4f)
        // Interior center vertex shifts in +X when headYawDeg > 0
        val centerIdx = (1 * 4 + 1) * 2
        assertTrue("Interior mesh vertex shifts +X on +yaw", verts[centerIdx] > 100f / 3f)
    }

    // 11. Universal Keyframe Engine + ProjectMutator Upsert/Remove
    @Test
    fun universalKeyframeTracksInterpolatePseudo3DAndProjectMutatorTogglesCleanly() {
        val baseScene = AnimationScene(durationFrames = 60)
        val clip = TimelineClip(
            id = "clip_hero",
            layerId = "layer_1",
            name = "Hero",
            characterId = "char_1",
            pseudo3D = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO)
        )
        var scene = ProjectMutator.upsertUniversalFloatKeyframe(
            scene = baseScene.copy(clips = listOf(clip)),
            targetId = clip.id,
            propertyPath = "pseudo3d.headYawDeg",
            frame = 0,
            value = -30f,
            curveType = UniversalCurveType.LINEAR
        )
        scene = ProjectMutator.upsertUniversalFloatKeyframe(
            scene = scene,
            targetId = clip.id,
            propertyPath = "pseudo3d.headYawDeg",
            frame = 20,
            value = 30f,
            curveType = UniversalCurveType.LINEAR
        )

        val snapMid = UniversalKeyframeEngine.evaluateAllTracks(scene.universalKeyframeTracks, 10)
        val resolved = UniversalKeyframeEngine.resolveCharacterOverrides(
            snapshot = snapMid,
            clip = clip,
            baseTransform = EvaluatedTransform(0.5f, 0.7f, 0f, 1f, 1f, 1f),
            baseMultiTrack = SimultaneousCharacterBlend(
                blendedPoseOffsets = PoseKeyframeOffsets(),
                effectiveExpression = FacialExpression.AUTO,
                effectiveFacialPresetId = null,
                previousFacialPresetId = null,
                framesSinceFacialKey = 0,
                effectiveMouthOverride = MouthShapeOverride.AUTO,
                effectiveEyeOverride = EyeShapeOverride.AUTO,
                effectiveEyebrowOverride = EyebrowShapeOverride.AUTO,
                effectiveHandPose = HandPoseType.OPEN,
                activeArmGesture = ArmGestureTrackPreset.NONE,
                effectiveBlink = null,
                lipSyncActive = false
            )
        )
        assertTrue(resolved.pseudo3DHasKeyframedYaw)
        assertEquals(0f, resolved.pseudo3D.headYawDeg, 0.5f)

        // Removing keyframe at frame 20 leaves only frame 0
        val afterRemove = ProjectMutator.removeUniversalKeyframeAtFrame(scene, clip.id, "pseudo3d.headYawDeg", 20)
        assertEquals(1, afterRemove.universalKeyframeTracks.first().keyframes.size)
    }

    // 12. Moshi JSON Round-Trip & Legacy Backward Compatibility
    @Test
    fun moshiRoundTripAndLegacyClipJsonWithoutPseudo3DDefaultToDisabled() {
        val adapter = moshi.adapter(TimelineClip::class.java)
        val original = TimelineClip(
            id = "clip_25d",
            layerId = "layer_char",
            name = "Hero 2.5D",
            characterId = "char_arjun",
            pseudo3D = Pseudo3DConfig.fromPreset(Pseudo3DPreset.CINEMATIC_25D).copy(headYawDeg = 22f)
        )
        val json = adapter.toJson(original)
        val restored = adapter.fromJson(json)
        assertNotNull(restored)
        assertEquals(original.pseudo3D, restored!!.pseudo3D)

        // Legacy saved clip JSON without any "pseudo3D" field MUST default to enabled = false (OFF)
        val legacyJson = """{"id":"legacy_1","layerId":"layer_1","name":"Legacy Hero","startFrame":0,"durationFrames":72,"characterId":"char_arjun"}"""
        val legacyClip = adapter.fromJson(legacyJson)
        assertNotNull(legacyClip)
        assertFalse("Legacy clip must default pseudo3D.enabled = false", legacyClip!!.pseudo3D.enabled)
        assertEquals(Pseudo3DPreset.OFF, legacyClip.pseudo3D.preset)
    }

    // 13. Director Script (.fcscript.json) & Blueprint (.fcblueprint.json) Integration
    @Test
    fun directorScriptCompilesPseudo3DAndBlueprintExposesPresets() {
        val project = BuiltInCatalog.sceneTemplates.first().buildProject("2.5D Script Test")
        val chars = BuiltInCatalog.builtInCharacters
        val heroId = chars.first().id

        val blueprintJson = AIBlueprintExporter.exportToJson(
            project = project,
            characters = chars,
            mediaAssets = emptyList()
        )
        assertTrue("Blueprint exposes LIVE2D_STUDIO preset", blueprintJson.contains("LIVE2D_STUDIO"))
        assertTrue("Blueprint exposes pseudo3d.headYawDeg channel", blueprintJson.contains("pseudo3d.headYawDeg"))

        val scriptJson = """
            {
              "format": "framecraft.director_script",
              "schemaVersion": 3,
              "fps": 24,
              "scenes": [
                {
                  "name": "2.5D Test Scene",
                  "durationSec": 2.0,
                  "clips": [
                    {
                      "id": "clip_hero_25d",
                      "characterId": "$heroId",
                      "startSec": 0.0,
                      "durationSec": 2.0,
                      "animationPreset": "WALK",
                      "pseudo3d": {
                        "preset": "CINEMATIC_25D",
                        "headYawDeg": 18.0,
                        "rimLightIntensity": 0.65
                      }
                    }
                  ],
                  "keyframeTracks": [
                    {
                      "targetId": "clip_hero_25d",
                      "propertyPath": "pseudo3d.headYawDeg",
                      "keyframes": [
                        { "tSec": 0.0, "value": -20.0, "curve": "EASE_IN_OUT" },
                        { "tSec": 2.0, "value": 20.0, "curve": "EASE_IN_OUT" }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = DirectorScriptReceiver.compileIntoProject(
            context = null,
            scriptJson = scriptJson,
            currentProject = project,
            existingCharacters = chars,
            existingMediaAssets = emptyList(),
            importMode = DirectorScriptImportMode.REPLACE_TIMELINE
        )
        assertTrue("Director script compilation must succeed", result.isSuccess)
        val compiledScene = result.getOrThrow().project.activeScene
        val heroClip = compiledScene.clips.first { it.id == "clip_hero_25d" }
        assertTrue(heroClip.pseudo3D.enabled)
        assertEquals(Pseudo3DPreset.CINEMATIC_25D, heroClip.pseudo3D.preset)
        assertEquals(18f, heroClip.pseudo3D.headYawDeg, 1e-4f)
        assertEquals(0.65f, heroClip.pseudo3D.rimLightIntensity, 1e-4f)
        assertEquals(
            UniversalPropertyDomain.CHARACTER,
            compiledScene.universalKeyframeTracks.first { it.propertyPath == "pseudo3d.headYawDeg" }.domain
        )
    }

    // 14. Village Sunset Walk Fix #1: Auto-drive walk oscillations NEVER flip viewing angle
    @Test
    fun walkAutoDriveOscillationsNeverFlipViewingAngleAndRespectDeliberateTurnThreshold() {
        val baseCfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO)
        val autoSwapEnabledCfg = baseCfg.copy(autoAngleSwap = true)

        // Simulate 48 walk frames in THREE_QUARTER_FRONT with autoDriveFromAnimation = true
        for (frame in 0 until 48) {
            val phase = (frame % 24) / 24f
            val timeSec = frame / 24f
            val autoDriven = Pseudo3DRigEngine.synthesizeAutoPseudo3D(
                baseConfig = autoSwapEnabledCfg,
                presetType = AnimationPresetType.WALK,
                fullBodyAnimationId = "fb_walk",
                orientation = CharacterOrientation.THREE_QUARTER_FRONT,
                phase = phase,
                timeSec = timeSec
            )
            // Even if someone mistakenly passed autoDriven into turnaround resolver, small walk turn <= 38° stays locked!
            val resolved = Pseudo3DRigEngine.resolveTurnaroundOrientation(
                baseOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                currentOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                state = autoDriven,
                hasExplicitTurnKeyframeOrInput = true
            )
            assertEquals(
                "Walk oscillation at frame $frame must NEVER flip 3/4 FRONT to SIDE",
                CharacterOrientation.THREE_QUARTER_FRONT,
                resolved
            )
        }

        // Small explicit turn (30°) must remain locked because it is <= 38° deliberate threshold
        val smallTurn = autoSwapEnabledCfg.copy(bodyTurnDeg = 28f, headYawDeg = 10f)
        assertEquals(
            CharacterOrientation.THREE_QUARTER_FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientation(
                baseOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                currentOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                state = smallTurn,
                hasExplicitTurnKeyframeOrInput = true
            )
        )

        // Deliberate wide turnaround (> 38°, e.g., bodyTurn=35° + headYaw=20° -> delta=48°, 45+48=93° >= 77.5°) switches to SIDE
        val deliberateTurn = autoSwapEnabledCfg.copy(bodyTurnDeg = 35f, headYawDeg = 20f)
        assertEquals(
            CharacterOrientation.SIDE,
            Pseudo3DRigEngine.resolveTurnaroundOrientation(
                baseOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                currentOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                state = deliberateTurn,
                hasExplicitTurnKeyframeOrInput = true
            )
        )

        // With autoAngleSwap = false (default), even a wide turn stays locked to base orientation
        assertEquals(
            CharacterOrientation.THREE_QUARTER_FRONT,
            Pseudo3DRigEngine.resolveTurnaroundOrientation(
                baseOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                currentOrientation = CharacterOrientation.THREE_QUARTER_FRONT,
                state = deliberateTurn.copy(autoAngleSwap = false),
                hasExplicitTurnKeyframeOrInput = true
            )
        )
    }

    // 15. Clean Neutral Far-Limb Depth Shading & Tasteful Edge-Only Rim Light Defaults
    @Test
    fun farLimbDepthDarkeningAndNearLimbContrastAreCleanAndNeutralAcrossSideAndThreeQuarterAngles() {
        val cfg = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO)
        assertEquals("LIVE2D_STUDIO rimLightIntensity is tasteful 0.25f", 0.25f, cfg.rimLightIntensity, 1e-4f)

        // SIDE: far left limb gently darkened (~0.86f..0.89f), near right limb strictly neutral 1.0f
        val sideFx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.SIDE, 0.25f, false, cfg)
        assertEquals("SIDE near arm stays 1.0f", 1.0f, sideFx.rightArm.brightness, 1e-4f)
        assertEquals("SIDE near leg stays 1.0f", 1.0f, sideFx.rightLeg.brightness, 1e-4f)
        assertTrue("SIDE far arm subtly darkened (0.86..0.90)", sideFx.leftArm.brightness in 0.86f..0.90f)
        assertTrue("SIDE far leg subtly darkened (0.86..0.90)", sideFx.leftLeg.brightness in 0.86f..0.90f)
        assertTrue("SIDE far arm scaled down < near arm", sideFx.leftArm.scaleX < sideFx.rightArm.scaleX)

        // 3/4 FRONT: far left limb subtle 0.86f, near right limb strictly 1.0f
        val tqfProfile = CharacterAngleSystem.profileFor(CharacterOrientation.THREE_QUARTER_FRONT)
        assertEquals(0.86f, tqfProfile.leftArmDepthShade, 1e-4f)
        assertEquals(0.86f, tqfProfile.leftLegDepthShade, 1e-4f)
        assertEquals(1.0f, tqfProfile.rightArmDepthShade, 1e-4f)

        // 3/4 BACK: far right limb subtly darkened, near left limb strictly 1.0f
        val tqbFx = Pseudo3DRigEngine.computeLimbDepthFX(CharacterOrientation.THREE_QUARTER_BACK, 0.25f, false, cfg)
        assertEquals("3/4 BACK near left arm stays 1.0f", 1.0f, tqbFx.leftArm.brightness, 1e-4f)
        assertTrue("3/4 BACK far right arm subtly darkened (0.86..0.90)", tqbFx.rightArm.brightness in 0.86f..0.90f)
    }

    // 16. Village Sunset Walk Fix #4: Live Ground Shadow Breathes with Stride & Tracks Hip Shift
    @Test
    fun liveGroundShadowBreathesWithStrideLiftAndTracksHipShift() {
        val planted = Pseudo3DRigEngine.computeGroundShadowParams(
            hipShiftXNorm = 0.0f,
            verticalLiftNorm = 0.0f,
            rimLightAngleDeg = 35f,
            rimLightIntensity = 0.48f,
            enabled = true
        )
        val lifted = Pseudo3DRigEngine.computeGroundShadowParams(
            hipShiftXNorm = 0.0f,
            verticalLiftNorm = 0.85f,
            rimLightAngleDeg = 35f,
            rimLightIntensity = 0.48f,
            enabled = true
        )
        val shifted = Pseudo3DRigEngine.computeGroundShadowParams(
            hipShiftXNorm = 0.20f,
            verticalLiftNorm = 0.0f,
            rimLightAngleDeg = 35f,
            rimLightIntensity = 0.48f,
            enabled = true
        )

        // Mid-stride lift shrinks shadow radius ~10-16% and softens alpha deterministically
        val shrinkRatio = lifted.scaleX / planted.scaleX
        assertTrue("Shadow shrinks ~10-16% on stride lift (was $shrinkRatio)", shrinkRatio in 0.82f..0.92f)
        assertTrue("Shadow softens on stride lift", lifted.alphaMultiplier < planted.alphaMultiplier)
        // Tracks hipShiftX at exactly 0.85x
        assertEquals(0.20f * 0.85f, shifted.offsetXRatio - planted.offsetXRatio, 1e-4f)
    }

    // 17. Village Sunset Walk Fix #3: Grounded Walk Leg Hip Spread & Swing-Forward Knee Flexion
    @Test
    fun walkLegBiomechanicsEnforceGroundedHipSpreadAndSwingForwardKneeFlexion() {
        var maxSideHip = 0f
        var max3QHip = 0f
        var maxKneeSwing = 0f
        var minKneeStance = 999f
        var minArmElbow = 999f
        var maxArmElbow = 0f

        for (i in 0 until 24) {
            val phase = i / 24f
            val sidePose = FullBodyAnimationCatalog.evaluate("fb_walk", phase, CharacterOrientation.SIDE)
            val q3Pose = FullBodyAnimationCatalog.evaluate("fb_walk", phase, CharacterOrientation.THREE_QUARTER_FRONT)
            maxSideHip = maxOf(maxSideHip, abs(sidePose.leftLegDeg), abs(sidePose.rightLegDeg))
            max3QHip = maxOf(max3QHip, abs(q3Pose.leftLegDeg), abs(q3Pose.rightLegDeg))
            maxKneeSwing = maxOf(maxKneeSwing, abs(sidePose.leftKneeDeg), abs(sidePose.rightKneeDeg))
            minKneeStance = minOf(minKneeStance, abs(sidePose.leftKneeDeg), abs(sidePose.rightKneeDeg))
            val elbowAbs = abs(sidePose.rightForearmDeg)
            minArmElbow = minOf(minArmElbow, elbowAbs)
            maxArmElbow = maxOf(maxArmElbow, elbowAbs)
        }

        // Grounded hip spread (zero stiff wide /\ splay): SIDE ±20°–26°, 3/4 ±16°–20°
        assertTrue("SIDE walk hip peak in 20°..26° (was $maxSideHip)", maxSideHip in 20f..26f)
        assertTrue("3/4 walk hip peak in 16°..20° (was $max3QHip)", max3QHip in 16f..20f)
        // Natural swing-forward knee flexion peak + grounded stance knee extension
        assertTrue("Walk knee swing flexion peaks in 24°..44° (was $maxKneeSwing)", maxKneeSwing in 24f..44f)
        assertTrue("Planted stance knee extends cleanly <= 10° (was $minKneeStance)", minKneeStance <= 10f)
        // Natural arm elbow bend (~9°-26°)
        assertTrue("Walk forearm elbow bend stays in 8°..27° (min=$minArmElbow, max=$maxArmElbow)", minArmElbow >= 8f && maxArmElbow <= 27f)
    }

    // 18. Surgical Visual Repair: Zero Full-Body Wash, Edge-Only Rim Light Bounds, & Original Color Preservation
    @Test
    fun edgeOnlyRimLightPreservesOriginalColorsAndSkipsWhenZero() {
        // Exact tasteful preset rimLightIntensity values
        assertEquals(0.00f, Pseudo3DConfig.fromPreset(Pseudo3DPreset.OFF).rimLightIntensity, 1e-4f)
        assertEquals(0.15f, Pseudo3DConfig.fromPreset(Pseudo3DPreset.SUBTLE_25D).rimLightIntensity, 1e-4f)
        assertEquals(0.25f, Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).rimLightIntensity, 1e-4f)
        assertEquals(0.40f, Pseudo3DConfig.fromPreset(Pseudo3DPreset.CINEMATIC_25D).rimLightIntensity, 1e-4f)

        // rimLightIntensity = 0f or OFF skips rim pass completely
        val zeroRim = Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(rimLightIntensity = 0f)
        assertFalse("rimLightIntensity = 0f skips rim pass completely", Pseudo3DRigEngine.computeRimLightParams(zeroRim, 1f).active)
        assertFalse("OFF preset skips rim pass completely", Pseudo3DRigEngine.computeRimLightParams(Pseudo3DConfig.fromPreset(Pseudo3DPreset.OFF), 1f).active)

        // Active presets stay strictly within thin 3..5px scaled rim width, <= 0.30*intensity highlight, <= 0.10*intensity far-20% cel shadow
        for (preset in listOf(Pseudo3DPreset.SUBTLE_25D, Pseudo3DPreset.LIVE2D_STUDIO, Pseudo3DPreset.CINEMATIC_25D)) {
            val cfg = Pseudo3DConfig.fromPreset(preset)
            val params = Pseudo3DRigEngine.computeRimLightParams(cfg, baseScale = 1.0f)
            assertTrue("Rim params active for $preset", params.active)
            assertTrue("Rim stroke width in 3..5 px (was ${params.rimStrokePx})", params.rimStrokePx in 3.0f..5.0f)
            assertTrue("Rim highlight alpha <= 0.30 * intensity", params.rimHighlightAlpha <= 0.30f * cfg.rimLightIntensity + 1e-5f)
            assertTrue("Cel shadow alpha <= 0.10 * intensity", params.celShadowMaxAlpha <= 0.10f * cfg.rimLightIntensity + 1e-5f)
            assertEquals("Cel shadow confined strictly to far 20% edge (0.80..1.00)", 0.80f, params.celShadowEdgeStart, 1e-5f)
        }

        // All head, hair, facial, neck, and torso slots preserve exact brightness == 1.0f when 2.5D is ON
        val studio = Pseudo3DConfig.fromPreset(Pseudo3DPreset.CINEMATIC_25D).copy(headYawDeg = 25f, bodyTurnDeg = 18f)
        val neutralSlots = listOf(
            "slot_head", "slot_hair_front", "slot_hair_back", "slot_eyeball",
            "slot_lip_idle", "slot_ear_left", "slot_ear_right", "slot_neck", "slot_chest_body"
        )
        for (slot in neutralSlots) {
            val tf = Pseudo3DRigEngine.computeSlotTransform(slot, CharacterOrientation.THREE_QUARTER_FRONT, studio, 1.0f)
            assertEquals("Original art color preserved (brightness == 1.0) for $slot", 1.0f, tf.brightness, 1e-5f)
        }
    }
}
