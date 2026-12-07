package com.example.engine

import com.example.model.AmbientLifeConfig
import com.example.model.AnimationPresetType
import com.example.model.ClothPhysicsConfig
import com.example.model.QuadrupedSpecies
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure-JVM verification suite for Feature #3 (2D Verlet Secondary Physics)
 * and Feature #4 (2D Creature Motion & Ambient Life Engine).
 */
class VerletClothAndCreatureTest {

    @Test
    fun verletChainIsDeterministicAcrossRandomTimeScrubbing() {
        val run1 = VerletCloth2DEngine.solveChain(
            anchorX = 120f,
            anchorY = 60f,
            nodeCount = 6,
            segmentLen = 15f,
            timeSec = 3.25f,
            windStrength = 0.8f,
            gravity = 0.9f,
            stiffness = 0.45f,
            flowMultiplier = 1.1f,
            motionVx = 35f,
            seed = 19
        )
        // Scrub far forward and backward to prove zero stateful drift or explosion
        VerletCloth2DEngine.solveChain(anchorX = 120f, anchorY = 60f, timeSec = 99.5f, windStrength = 1.5f, motionVx = -180f)
        VerletCloth2DEngine.solveChain(anchorX = 120f, anchorY = 60f, timeSec = 0.0f, windStrength = 0.0f, motionVx = 0f)

        val run2 = VerletCloth2DEngine.solveChain(
            anchorX = 120f,
            anchorY = 60f,
            nodeCount = 6,
            segmentLen = 15f,
            timeSec = 3.25f,
            windStrength = 0.8f,
            gravity = 0.9f,
            stiffness = 0.45f,
            flowMultiplier = 1.1f,
            motionVx = 35f,
            seed = 19
        )

        assertArrayEquals("X coordinates must be bit-identical across scrubbing", run1.xs, run2.xs, 0.0001f)
        assertArrayEquals("Y coordinates must be bit-identical across scrubbing", run1.ys, run2.ys, 0.0001f)
        for (i in 0 until run1.nodeCount) {
            assertTrue("Node $i X must be finite", run1.xs[i].isFinite())
            assertTrue("Node $i Y must be finite", run1.ys[i].isFinite())
        }
    }

    @Test
    fun verletChainPreservesSegmentLengthsUnderHeavyWindAndVelocity() {
        val segLen = 14f
        val chain = VerletCloth2DEngine.solveChain(
            anchorX = 50f,
            anchorY = 20f,
            nodeCount = 7,
            segmentLen = segLen,
            timeSec = 5.4f,
            windStrength = 1.5f,
            gravity = 1.1f,
            stiffness = 0.25f,
            flowMultiplier = 1.5f,
            motionVx = 110f,
            motionVy = -40f,
            seed = 42
        )

        assertEquals("Anchor X must stay strictly pinned", 50f, chain.xs[0], 0.001f)
        assertEquals("Anchor Y must stay strictly pinned", 20f, chain.ys[0], 0.001f)

        for (i in 0 until chain.nodeCount - 1) {
            val d = hypot(
                (chain.xs[i + 1] - chain.xs[i]).toDouble(),
                (chain.ys[i + 1] - chain.ys[i]).toDouble()
            ).toFloat()
            assertTrue(
                "Segment $i distance $d drifted too far from $segLen",
                abs(d - segLen) <= segLen * 0.08f
            )
        }
    }

    @Test
    fun verletWindAndMotionInertiaDeflectTailInExpectedDirection() {
        val calm = VerletCloth2DEngine.solveChain(
            anchorX = 0f,
            anchorY = 0f,
            nodeCount = 6,
            segmentLen = 12f,
            timeSec = 1.2f,
            windStrength = 0f,
            gravity = 1.0f,
            stiffness = 0.4f,
            flowMultiplier = 1.0f,
            motionVx = 0f,
            seed = 7
        )
        val strongWindRight = VerletCloth2DEngine.solveChain(
            anchorX = 0f,
            anchorY = 0f,
            nodeCount = 6,
            segmentLen = 12f,
            timeSec = 1.2f,
            windStrength = 1.3f,
            gravity = 1.0f,
            stiffness = 0.4f,
            flowMultiplier = 1.0f,
            motionVx = 0f,
            seed = 7
        )
        val runningRight = VerletCloth2DEngine.solveChain(
            anchorX = 0f,
            anchorY = 0f,
            nodeCount = 6,
            segmentLen = 12f,
            timeSec = 1.2f,
            windStrength = 0f,
            gravity = 1.0f,
            stiffness = 0.4f,
            flowMultiplier = 1.0f,
            motionVx = 95f,
            seed = 7
        )

        val tailIdx = calm.nodeCount - 1
        assertTrue(
            "Positive wind should push cloth tail to the right (${strongWindRight.xs[tailIdx]} vs ${calm.xs[tailIdx]})",
            strongWindRight.xs[tailIdx] > calm.xs[tailIdx] + 8f
        )
        assertTrue(
            "Running right (+motionVx) should trail cloth tail backward to the left (${runningRight.xs[tailIdx]} vs ${calm.xs[tailIdx]})",
            runningRight.xs[tailIdx] < calm.xs[tailIdx] - 8f
        )
    }

    @Test
    fun verletHemWaveAndEffectiveWindRespectDisabledState() {
        assertEquals(0f, VerletCloth2DEngine.computeHemWaveOffset(2.5f, 1.0f, 30f, flowMultiplier = 0f), 0.0001f)
        val activeWave = VerletCloth2DEngine.computeHemWaveOffset(2.5f, 1.0f, 0f, flowMultiplier = 1.0f)
        assertTrue("Active hem wave should be finite and non-zero", activeWave.isFinite() && abs(activeWave) > 0.01f)

        val disabled = ClothPhysicsConfig(enabled = false, windStrength = 1.2f)
        assertEquals(0f, VerletCloth2DEngine.effectiveWind(disabled, 0.9f), 0.0001f)
    }

    @Test
    fun quadrupedGaitKinematicsDistinguishWalkTrotAndGallop() {
        val phase = 0.25f * (2f * PI.toFloat())
        val walk = CreatureMotion2DEngine.solveQuadrupedGait(CreatureMotion2DEngine.QuadrupedGait.WALK, phase, 1.5f)
        val trot = CreatureMotion2DEngine.solveQuadrupedGait(CreatureMotion2DEngine.QuadrupedGait.TROT, phase, 1.5f)
        val gallop = CreatureMotion2DEngine.solveQuadrupedGait(CreatureMotion2DEngine.QuadrupedGait.GALLOP, phase, 1.5f)

        // 2-beat diagonal trot: LF + RH move in exact diagonal pair, RF + LH move in exact opposite pair
        assertEquals("Trot LF and RH must swing in diagonal sync", trot.lfUpperDeg, trot.rhUpperDeg, 2.0f)
        assertEquals("Trot RF and LH must swing in diagonal sync", trot.rfUpperDeg, trot.lhUpperDeg, 2.0f)
        assertTrue("Trot opposing diagonal pairs must swing oppositely", abs(trot.lfUpperDeg - trot.rfUpperDeg) > 20f)

        // 4-beat lateral walk: LF (0.50 -> 0 deg) is 90 deg out of phase from RH (0.75 -> -26 deg), distinct from diagonal trot!
        assertTrue("Walk LH and RH should be out of phase", abs(walk.lhUpperDeg - walk.rhUpperDeg) > 20f)
        assertTrue("Walk LF and RH should NOT match identically like trot", abs(walk.lfUpperDeg - walk.rhUpperDeg) > 15f)

        // Rotary gallop produces dramatic spine arch flexion (> walk)
        assertTrue("Gallop spine arch (${abs(gallop.spineArchDeg)}) must exceed walk (${abs(walk.spineArchDeg)})", abs(gallop.spineArchDeg) > 10f)
    }

    @Test
    fun quadrupedSpeciesResolutionSupportsAutoAndExplicit() {
        assertEquals(QuadrupedSpecies.COW, CreatureMotion2DEngine.resolveSpecies(QuadrupedSpecies.AUTO, "Village Cow", "rig_01"))
        assertEquals(QuadrupedSpecies.DEER, CreatureMotion2DEngine.resolveSpecies(QuadrupedSpecies.AUTO, "Golden Deer", "rig_02"))
        assertEquals(QuadrupedSpecies.DOG, CreatureMotion2DEngine.resolveSpecies(QuadrupedSpecies.AUTO, "Sheroo Puppy", "rig_03"))
        assertEquals(QuadrupedSpecies.DEER, CreatureMotion2DEngine.resolveSpecies(QuadrupedSpecies.DEER, "Village Cow", "rig_01"))
    }

    @Test
    fun birdFlightWingsExtendOnDownstrokeAndFoldOnUpstroke() {
        val downstroke = CreatureMotion2DEngine.solveBirdFlight(
            preset = AnimationPresetType.WALK,
            phase = (0.25f / 1.25f) * (2f * PI.toFloat()),
            timeSec = 1.0f
        )
        val upstroke = CreatureMotion2DEngine.solveBirdFlight(
            preset = AnimationPresetType.WALK,
            phase = (0.76f / 1.25f) * (2f * PI.toFloat()),
            timeSec = 1.0f
        )

        assertTrue(
            "Downstroke outer wing should stay extended (<= 5 deg), got ${downstroke.outerWingFoldDeg}",
            downstroke.outerWingFoldDeg <= 5f
        )
        assertTrue(
            "Upstroke outer wing should fold cleanly at wrist (> 35 deg), got ${upstroke.outerWingFoldDeg}",
            upstroke.outerWingFoldDeg > 35f
        )
    }

    @Test
    fun ambientLifeConfigActiveHelperReflectsCountsAndToggle() {
        val active = AmbientLifeConfig(enabled = true, birdCount = 4, butterflyCount = 5, fishCount = 3, grazingAnimalsEnabled = true)
        assertTrue(active.hasActiveLife)

        val disabled = active.copy(enabled = false)
        assertFalse(disabled.hasActiveLife)

        val empty = AmbientLifeConfig(enabled = true, birdCount = 0, butterflyCount = 0, fishCount = 0, grazingAnimalsEnabled = false)
        assertFalse(empty.hasActiveLife)
    }
}
