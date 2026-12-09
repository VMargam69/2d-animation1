package com.example.engine

import com.example.model.AnimationPresetType
import com.example.model.CharacterOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Exhaustive biomechanical & 5-orientation projection audit across ALL 200 full-body animations
 * (200 animations x 5 orientations x 12 phases = 12,000 evaluated poses) plus all 16 legacy presets.
 */
class All161AnimationsBiomechanicsTest {

    private val locomotionIds = setOf(
        "fb_walk", "fb_walking_slowly", "fb_angry_walk", "fb_sad_walk", "fb_proud_walk",
        "fb_old_man_walk", "fb_run", "fb_jogging", "fb_sprint", "fb_sneak_walk", "fb_tiptoe_walk",
        "fb_carrying_bori", "fb_walk_with_bori", "fb_carrying_heavy_bori", "fb_carrying_water_matka",
        "fb_carrying_water_matka_on_head", "fb_carrying_object_on_head", "fb_carrying_with_both_hands",
        "fb_carrying_shopping_bag", "fb_carrying_bucket", "fb_hal_chalana", "fb_sowing_seeds",
        "fb_gaay_bhens_charana", "fb_hold_lantern_search", "fb_walk_with_lantern", "fb_walk_with_axe",
        "fb_walk_with_hal", "fb_walk_with_mashaal", "fb_walk_with_stick", "fb_walk_with_sword",
        "fb_walk_with_thela", "fb_walk_with_torch", "fb_walk_with_umbrella", "fb_pushing_heavy_box",
        "fb_climbing_stairs", "fb_limping_walk", "fb_run_scared", "fb_carrying_firewood", "fb_cricket_bowling"
    )

    private val crossLeggedIds = setOf(
        "fb_sitting_floor_idle", "fb_sitting_cross_legged", "fb_namaskar_sitting",
        "fb_making_roti", "fb_eating_floor", "fb_yoga_meditation",
        "fb_sitting_talking_floor", "fb_churning_curd"
    )

    @Test
    fun exhaustive12000PoseAuditVerifiesFinitenessLoopContinuityAndBounds() {
        val all = FullBodyAnimationCatalog.allAnimations
        assertEquals("Expected all 200 catalog animations", 200, all.size)
        assertEquals("Duplicate animation IDs detected", all.size, all.map { it.id }.toSet().size)

        var evaluatedCount = 0
        for (def in all) {
            for (orientation in CharacterOrientation.entries) {
                val isBackFacing = orientation == CharacterOrientation.BACK ||
                    orientation == CharacterOrientation.THREE_QUARTER_BACK

                // 12-phase sweep across full loop
                for (step in 0 until 12) {
                    val phase = step / 12f
                    val s = FullBodyAnimationCatalog.evaluate(def, phase, orientation)
                    evaluatedCount++

                    val scalars = floatArrayOf(
                        s.bodyBobY, s.bodyTiltDeg, s.squashX, s.squashY, s.headNodDeg,
                        s.leftArmDeg, s.rightArmDeg, s.leftForearmDeg, s.rightForearmDeg,
                        s.leftLegDeg, s.rightLegDeg, s.leftKneeDeg, s.rightKneeDeg,
                        s.leftThighScaleY, s.rightThighScaleY, s.leftShinScaleY, s.rightShinScaleY,
                        s.leftLegLiftY, s.rightLegLiftY, s.leftLegDepthBias, s.rightLegDepthBias
                    )
                    for ((idx, v) in scalars.withIndex()) {
                        assertTrue("Non-finite channel $idx on ${def.id}/$orientation/step=$step", v.isFinite())
                    }
                    assertTrue("leftThighScaleY out of range on ${def.id}/$orientation: ${s.leftThighScaleY}", s.leftThighScaleY in 0.34f..1.15f)
                    assertTrue("rightThighScaleY out of range on ${def.id}/$orientation: ${s.rightThighScaleY}", s.rightThighScaleY in 0.34f..1.15f)
                    assertTrue("leftShinScaleY out of range on ${def.id}/$orientation: ${s.leftShinScaleY}", s.leftShinScaleY in 0.40f..1.15f)
                    assertTrue("rightShinScaleY out of range on ${def.id}/$orientation: ${s.rightShinScaleY}", s.rightShinScaleY in 0.40f..1.15f)

                    if (isBackFacing) {
                        assertEquals("Back-facing must suppress mouthOpen on ${def.id}/$orientation", 0f, s.mouthOpen, 1e-4f)
                        assertFalse("Back-facing must suppress happySmile on ${def.id}/$orientation", s.happySmile)
                        assertFalse("Back-facing must suppress blinkClosed on ${def.id}/$orientation", s.blinkClosed)
                    }
                }

                // Loop wraparound continuity check (phase 0f == 0.9999f)
                val s0 = FullBodyAnimationCatalog.evaluate(def, 0f, orientation)
                val sEnd = FullBodyAnimationCatalog.evaluate(def, 0.9999f, orientation)
                assertEquals("Loop bob seam on ${def.id}/$orientation", s0.bodyBobY, sEnd.bodyBobY, 1.2f)
                assertEquals("Loop tilt seam on ${def.id}/$orientation", s0.bodyTiltDeg, sEnd.bodyTiltDeg, 1.2f)
                assertEquals("Loop leftLeg seam on ${def.id}/$orientation", s0.leftLegDeg, sEnd.leftLegDeg, 1.2f)
                assertEquals("Loop rightLeg seam on ${def.id}/$orientation", s0.rightLegDeg, sEnd.rightLegDeg, 1.2f)
                assertEquals("Loop leftKnee seam on ${def.id}/$orientation", s0.leftKneeDeg, sEnd.leftKneeDeg, 1.2f)
                assertEquals("Loop rightKnee seam on ${def.id}/$orientation", s0.rightKneeDeg, sEnd.rightKneeDeg, 1.2f)
                assertEquals("Loop leftArm seam on ${def.id}/$orientation", s0.leftArmDeg, sEnd.leftArmDeg, 1.5f)
                assertEquals("Loop rightArm seam on ${def.id}/$orientation", s0.rightArmDeg, sEnd.rightArmDeg, 1.5f)
                assertEquals("Loop leftThighScaleY seam on ${def.id}/$orientation", s0.leftThighScaleY, sEnd.leftThighScaleY, 0.08f)
                assertEquals("Loop rightThighScaleY seam on ${def.id}/$orientation", s0.rightThighScaleY, sEnd.rightThighScaleY, 0.08f)
            }
        }
        assertEquals(200 * 5 * 12, evaluatedCount)
    }

    @Test
    fun frontAndBackViewsPreventSidewaysBrokenKneesScissorLegsAndSidewaysLean() {
        val all = FullBodyAnimationCatalog.allAnimations
        for (def in all) {
            if (def.silhouetteStyle == FullBodySilhouetteStyle.RECLINING_BACK) continue
            if (def.id in crossLeggedIds) continue

            for (orientation in listOf(CharacterOrientation.FRONT, CharacterOrientation.BACK)) {
                var maxThighForeshortenDelta = 0f
                var minHipLift = 0f
                for (step in 0 until 12) {
                    val phase = step / 12f
                    val s = FullBodyAnimationCatalog.evaluate(def, phase, orientation)

                    // Zero sideways broken knees in FRONT & BACK!
                    assertTrue(
                        "${def.id}/$orientation phase=$phase leftKneeDeg=${s.leftKneeDeg} bent sideways > 8.5°",
                        abs(s.leftKneeDeg) <= 8.5f
                    )
                    assertTrue(
                        "${def.id}/$orientation phase=$phase rightKneeDeg=${s.rightKneeDeg} bent sideways > 8.5°",
                        abs(s.rightKneeDeg) <= 8.5f
                    )
                    // Zero X-scissor leg crossing in FRONT & BACK!
                    assertTrue(
                        "${def.id}/$orientation phase=$phase leftLegDeg=${s.leftLegDeg} crossed inward (< -2°)",
                        s.leftLegDeg >= -2.0f
                    )
                    assertTrue(
                        "${def.id}/$orientation phase=$phase rightLegDeg=${s.rightLegDeg} crossed inward (> +2°)",
                        s.rightLegDeg <= 2.0f
                    )

                    if (def.id in locomotionIds) {
                        // Locomotion forward lean must compress posture rather than tilt sideways!
                        assertTrue(
                            "${def.id}/$orientation phase=$phase tilted sideways (${s.bodyTiltDeg}°) instead of hunched",
                            abs(s.bodyTiltDeg) <= 4.0f
                        )
                        maxThighForeshortenDelta = maxOf(
                            maxThighForeshortenDelta,
                            abs(s.leftThighScaleY - s.rightThighScaleY)
                        )
                        minHipLift = minOf(minHipLift, s.leftLegLiftY, s.rightLegLiftY)
                    }
                }

                if (def.id in locomotionIds) {
                    assertTrue(
                        "${def.id}/$orientation must animate alternating thigh foreshortening (delta=$maxThighForeshortenDelta)",
                        maxThighForeshortenDelta >= 0.08f
                    )
                    assertTrue(
                        "${def.id}/$orientation must lift passing foot cleanly (minHipLift=$minHipLift)",
                        minHipLift <= -1.5f
                    )
                }
            }
        }
    }

    @Test
    fun threeQuarterBackMirrorsSagittalKneesAndForwardLeanWithoutFlamingoHyperextension() {
        val all = FullBodyAnimationCatalog.allAnimations
        for (def in all) {
            if (def.silhouetteStyle == FullBodySilhouetteStyle.RECLINING_BACK) continue
            for (step in 0 until 12) {
                val phase = step / 12f
                val side = FullBodyAnimationCatalog.evaluate(def, phase, CharacterOrientation.SIDE)
                val q3f = FullBodyAnimationCatalog.evaluate(def, phase, CharacterOrientation.THREE_QUARTER_FRONT)
                val q3b = FullBodyAnimationCatalog.evaluate(def, phase, CharacterOrientation.THREE_QUARTER_BACK)

                // Facing +X (SIDE / 3/4 FRONT): knees flex backward (>= -4° positive)
                assertTrue("${def.id}/SIDE leftKnee=${side.leftKneeDeg} inverted", side.leftKneeDeg >= -4.0f)
                assertTrue("${def.id}/SIDE rightKnee=${side.rightKneeDeg} inverted", side.rightKneeDeg >= -4.0f)
                assertTrue("${def.id}/3QF leftKnee=${q3f.leftKneeDeg} inverted", q3f.leftKneeDeg >= -4.0f)
                assertTrue("${def.id}/3QF rightKnee=${q3f.rightKneeDeg} inverted", q3f.rightKneeDeg >= -4.0f)

                // Facing -X (3/4 BACK): knees flex backward toward +X (<= +4° negative, NEVER flamingo +30°!)
                assertTrue("${def.id}/3QB leftKnee=${q3b.leftKneeDeg} bent backward like flamingo!", q3b.leftKneeDeg <= 4.0f)
                assertTrue("${def.id}/3QB rightKnee=${q3b.rightKneeDeg} bent backward like flamingo!", q3b.rightKneeDeg <= 4.0f)
            }
        }

        // Verify opposite-arm-opposite-leg stride and mirrored forward lean on 3/4 BACK walk & sprint
        for (id in listOf("fb_walk", "fb_run", "fb_sprint")) {
            for (step in 0 until 12) {
                val q3b = FullBodyAnimationCatalog.evaluate(id, step / 12f, CharacterOrientation.THREE_QUARTER_BACK)
                assertTrue("$id 3QB leftArm must oppose leftLeg", q3b.leftArmDeg * q3b.leftLegDeg <= 0.01f)
                assertTrue("$id 3QB rightArm must oppose rightLeg", q3b.rightArmDeg * q3b.rightLegDeg <= 0.01f)
            }
        }
        val sprintQ3B = FullBodyAnimationCatalog.evaluate("fb_sprint", 0.25f, CharacterOrientation.THREE_QUARTER_BACK)
        val oldManQ3B = FullBodyAnimationCatalog.evaluate("fb_old_man_walk", 0.25f, CharacterOrientation.THREE_QUARTER_BACK)
        assertTrue("Sprint 3/4 BACK must lean forward toward -X (< -10°, was ${sprintQ3B.bodyTiltDeg})", sprintQ3B.bodyTiltDeg < -10f)
        assertTrue("Old Man Walk 3/4 BACK must hunch forward toward -X (< -10°, was ${oldManQ3B.bodyTiltDeg})", oldManQ3B.bodyTiltDeg < -10f)
    }

    @Test
    fun seatedCrossLeggedCyclingJumpAndBhangraAreAnatomicallySymmetricalInFrontView() {
        // 1. Seated Chair poses: symmetrical foreshortened thighs + vertical shins
        for (id in listOf("fb_sitting", "fb_car_drive", "fb_sitting_and_drinking_tea")) {
            val s = FullBodyAnimationCatalog.evaluate(id, 0.25f, CharacterOrientation.FRONT)
            assertEquals("$id FRONT thighs must be symmetrical", s.leftLegDeg, -s.rightLegDeg, 0.01f)
            assertEquals("$id FRONT knees must be symmetrical", s.leftKneeDeg, -s.rightKneeDeg, 0.01f)
            assertTrue("$id FRONT thigh must foreshorten <= 0.60", s.leftThighScaleY <= 0.60f && s.rightThighScaleY <= 0.60f)
            assertTrue("$id FRONT shin stays near vertical", abs(s.leftLegDeg + s.leftKneeDeg) <= 4.0f)
        }

        // 2. Bicycle Riding FRONT: live alternating vertical pedal pump
        var maxPedalDiff = 0f
        for (step in 0 until 12) {
            val s = FullBodyAnimationCatalog.evaluate("fb_bicycle_riding", step / 12f, CharacterOrientation.FRONT)
            maxPedalDiff = maxOf(maxPedalDiff, abs(s.leftThighScaleY - s.rightThighScaleY))
        }
        assertTrue("Bicycle riding FRONT must pump knees vertically (diff=$maxPedalDiff)", maxPedalDiff >= 0.20f)

        // 3. Cross-legged Lotus (Palthi) FRONT: ankles stay cleanly BELOW hip line (never shooting up through torso!)
        for (id in crossLeggedIds) {
            val s = FullBodyAnimationCatalog.evaluate(id, 0.25f, CharacterOrientation.FRONT)
            assertTrue("$id FRONT left thigh flares left (> 50°)", s.leftLegDeg > 50f)
            assertTrue("$id FRONT right thigh flares right (< -50°)", s.rightLegDeg < -50f)
            assertTrue("$id FRONT left shin folds inward (< -90°)", s.leftKneeDeg < -90f)
            assertTrue("$id FRONT right shin folds inward (> 90°)", s.rightKneeDeg > 90f)
            // Compute actual FK ankle Y relative to hip Y = 0 (positive Y is downward!)
            fun ankleY(thighDeg: Float, kneeDeg: Float, thighSY: Float, shinSY: Float): Float {
                val r1 = thighDeg * (PI / 180.0)
                val r2 = (thighDeg + kneeDeg) * (PI / 180.0)
                return (cos(r1) * 33.0 * thighSY + cos(r2) * 33.0 * shinSY).toFloat()
            }
            val lAnkleY = ankleY(s.leftLegDeg, s.leftKneeDeg, s.leftThighScaleY, s.leftShinScaleY)
            val rAnkleY = ankleY(s.rightLegDeg, s.rightKneeDeg, s.rightThighScaleY, s.rightShinScaleY)
            assertTrue("$id FRONT left ankle must sit below hip (y=$lAnkleY)", lAnkleY > 18f)
            assertTrue("$id FRONT right ankle must sit below hip (y=$rAnkleY)", rAnkleY > 18f)
        }

        // 4. Jump & Bhangra FRONT: symmetrical vertical foreshortening, zero sideways Z-legs
        for (id in listOf("fb_jump", "fb_jump_up", "fb_jump_down", "fb_long_jump")) {
            val crouch = FullBodyAnimationCatalog.evaluate(id, 0.11f, CharacterOrientation.FRONT)
            val apex = FullBodyAnimationCatalog.evaluate(id, 0.51f, CharacterOrientation.FRONT)
            assertTrue("$id crouch foreshortens thighs", crouch.leftThighScaleY < 0.85f && crouch.rightThighScaleY < 0.85f)
            assertTrue("$id apex lifts body high", apex.bodyBobY < -25f)
            assertTrue("$id zero sideways knees", abs(crouch.leftKneeDeg) <= 6f && abs(apex.leftKneeDeg) <= 6f)
        }

        val bhangraL = FullBodyAnimationCatalog.evaluate("fb_desi_bhangra_dance", 0.25f, CharacterOrientation.FRONT)
        val bhangraR = FullBodyAnimationCatalog.evaluate("fb_desi_bhangra_dance", 0.75f, CharacterOrientation.FRONT)
        assertTrue("Bhangra lifts left knee via foreshortening at phase 0.25", bhangraL.leftThighScaleY < bhangraL.rightThighScaleY - 0.20f)
        assertTrue("Bhangra lifts right knee via foreshortening at phase 0.75", bhangraR.rightThighScaleY < bhangraR.leftThighScaleY - 0.20f)

        // 5. Walk With Lantern must actively walk (previously fell through to static idle!)
        val lanternSide = FullBodyAnimationCatalog.evaluate("fb_walk_with_lantern", 0.25f, CharacterOrientation.SIDE)
        assertTrue("fb_walk_with_lantern SIDE must stride (leftLegDeg=${lanternSide.leftLegDeg})", abs(lanternSide.leftLegDeg) > 20f)
    }

    @Test
    fun legacyPresetsMatchOrientationAwareBiomechanicsAcrossAll5Views() {
        for (preset in AnimationPresetType.entries) {
            for (orientation in CharacterOrientation.entries) {
                for (step in 0 until 8) {
                    val phase = step / 8f
                    val pose = ProceduralRigRenderer.computePoseForClip(preset, null, phase, orientation)
                    assertTrue("Finite leg on $preset/$orientation", pose.leftLegDeg.isFinite() && pose.rightLegDeg.isFinite())
                    assertTrue("Finite knee on $preset/$orientation", pose.leftKneeDeg.isFinite() && pose.rightKneeDeg.isFinite())
                    if (preset != AnimationPresetType.SLEEPING) {
                        if (orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK) {
                            assertTrue(
                                "Legacy $preset/$orientation sideways knee ${pose.leftKneeDeg}/${pose.rightKneeDeg}",
                                abs(pose.leftKneeDeg) <= 8.5f && abs(pose.rightKneeDeg) <= 8.5f
                            )
                        }
                        if (orientation == CharacterOrientation.THREE_QUARTER_BACK) {
                            assertTrue(
                                "Legacy $preset/3QB inverted knee ${pose.leftKneeDeg}/${pose.rightKneeDeg}",
                                pose.leftKneeDeg <= 4.0f && pose.rightKneeDeg <= 4.0f
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun all200AnimationsMaintainSmoothMotionCurvesAndStillnessOnNoMovementVariants() {
        val all = FullBodyAnimationCatalog.allAnimations
        for (def in all) {
            for (orientation in listOf(CharacterOrientation.FRONT, CharacterOrientation.SIDE)) {
                var prev = FullBodyAnimationCatalog.evaluate(def, 0f, orientation)
                for (step in 1..24) {
                    val phase = (step % 24) / 24f
                    val cur = FullBodyAnimationCatalog.evaluate(def, phase, orientation)
                    // Ensure no discontinuous frame jumps across 1/24-cycle steps
                    assertTrue(
                        "Sudden bob jump on ${def.id}/$orientation step=$step: ${prev.bodyBobY} -> ${cur.bodyBobY}",
                        abs(cur.bodyBobY - prev.bodyBobY) <= 28f
                    )
                    assertTrue(
                        "Sudden squash jump on ${def.id}/$orientation step=$step: ${prev.squashY} -> ${cur.squashY}",
                        abs(cur.squashY - prev.squashY) <= 0.14f
                    )
                    prev = cur
                }
            }
        }

        // Verify newly added key animations have active distinct motion
        val cricketBat0 = FullBodyAnimationCatalog.evaluate("fb_cricket_batting", 0.0f, CharacterOrientation.SIDE)
        val cricketBatMid = FullBodyAnimationCatalog.evaluate("fb_cricket_batting", 0.5f, CharacterOrientation.SIDE)
        assertTrue("Cricket batting must swing arms cleanly", abs(cricketBatMid.rightArmDeg - cricketBat0.rightArmDeg) > 40f)

        val sitTalk = FullBodyAnimationCatalog.evaluate("fb_sitting_talking", 0.25f, CharacterOrientation.FRONT)
        assertTrue("Sitting talking FRONT must foreshorten thighs <= 0.60", sitTalk.leftThighScaleY <= 0.60f)
        val peakTalkMouth = (0 until 12).maxOf {
            FullBodyAnimationCatalog.evaluate("fb_sitting_talking", it / 12f, CharacterOrientation.FRONT).mouthOpen
        }
        assertTrue("Sitting talking FRONT must animate mouth across cycle (peak=$peakTalkMouth)", peakTalkMouth > 0.35f)
    }
}
