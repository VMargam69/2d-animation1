package com.example.ui

import com.example.ui.components.StudioProSliderMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioProSliderMathTest {

    @Test
    fun valueToFraction_clampsAndHandlesDegenerateOrNonFiniteInputs() {
        assertEquals(0.5f, StudioProSliderMath.valueToFraction(0f, -180f..180f), 0.0001f)
        assertEquals(0f, StudioProSliderMath.valueToFraction(-999f, -180f..180f), 0.0001f)
        assertEquals(1f, StudioProSliderMath.valueToFraction(999f, -180f..180f), 0.0001f)
        assertEquals(0f, StudioProSliderMath.valueToFraction(Float.NaN, 0f..100f), 0.0001f)
        assertEquals(0f, StudioProSliderMath.valueToFraction(Float.POSITIVE_INFINITY, 0f..100f), 0.0001f)
        assertEquals(0f, StudioProSliderMath.valueToFraction(5f, 5f..5f), 0.0001f)
    }

    @Test
    fun isBipolarRange_detectsOnlyZeroCrossingRanges() {
        assertTrue(StudioProSliderMath.isBipolarRange(-180f..180f))
        assertTrue(StudioProSliderMath.isBipolarRange(-0.45f..0.45f))
        assertFalse(StudioProSliderMath.isBipolarRange(0f..1f))
        assertFalse(StudioProSliderMath.isBipolarRange(10f..100f))
        assertFalse(StudioProSliderMath.isBipolarRange(-100f..-10f))
    }

    @Test
    fun resolveDefaultValue_respectsExplicitAndSemanticInference() {
        // Explicit override (including clamping)
        assertEquals(144f, StudioProSliderMath.resolveDefaultValue(24f..480f, explicitDefault = 144f), 0.0001f)
        assertEquals(480f, StudioProSliderMath.resolveDefaultValue(24f..480f, explicitDefault = 999f), 0.0001f)

        // Bipolar always defaults to 0f unless explicit
        assertEquals(0f, StudioProSliderMath.resolveDefaultValue(-160f..160f, labelHint = "Right Arm Shoulder"), 0.0001f)

        // Semantic 1.0 defaults
        assertEquals(1f, StudioProSliderMath.resolveDefaultValue(0.2f..3.0f, labelHint = "Camera Zoom"), 0.0001f)
        assertEquals(1f, StudioProSliderMath.resolveDefaultValue(0.25f..3.0f, labelHint = "Playback Speed"), 0.0001f)
        assertEquals(1f, StudioProSliderMath.resolveDefaultValue(0f..1f, labelHint = "Opacity"), 0.0001f)
        assertEquals(1f, StudioProSliderMath.resolveDefaultValue(0.1f..2.5f, labelHint = "Character Scale"), 0.0001f)

        // Semantic 0.5 defaults
        assertEquals(0.5f, StudioProSliderMath.resolveDefaultValue(0f..1f, labelHint = "Position X"), 0.0001f)
        assertEquals(0.5f, StudioProSliderMath.resolveDefaultValue(0f..1f, labelHint = "Wind Strength"), 0.0001f)
        assertEquals(0.5f, StudioProSliderMath.resolveDefaultValue(0f..1f, labelHint = "Cloth Stiffness"), 0.0001f)

        // Fallback to range start
        assertEquals(24f, StudioProSliderMath.resolveDefaultValue(24f..240f, labelHint = "Duration"), 0.0001f)
    }

    @Test
    fun fractionToValue_appliesMagneticDefaultSnapAndDiscreteSteps() {
        // Inside magnetic snap radius (0.022f) of 0f (fraction = 0.5f)
        val snapped = StudioProSliderMath.fractionToValue(
            fraction = 0.512f,
            range = -180f..180f,
            defaultValue = 0f,
            magneticSnapRadius = 0.022f
        )
        assertEquals(0f, snapped, 0.0001f)

        // Outside magnetic snap radius moves freely
        val free = StudioProSliderMath.fractionToValue(
            fraction = 0.75f,
            range = -180f..180f,
            defaultValue = 0f,
            magneticSnapRadius = 0.022f
        )
        assertEquals(90f, free, 0.0001f)

        // Discrete steps (steps = 3 -> 4 intervals: 0, 25, 50, 75, 100)
        assertEquals(25f, StudioProSliderMath.fractionToValue(0.22f, 0f..100f, steps = 3), 0.0001f)
        assertEquals(50f, StudioProSliderMath.fractionToValue(0.52f, 0f..100f, steps = 3), 0.0001f)
        assertEquals(100f, StudioProSliderMath.fractionToValue(0.96f, 0f..100f, steps = 3), 0.0001f)
    }

    @Test
    fun computeActiveTrackRange_handlesUnipolarAndBipolarExpansion() {
        // Unipolar always starts from 0f
        assertEquals(0f to 0.72f, StudioProSliderMath.computeActiveTrackRange(0.72f, 0.5f, bipolar = false))

        // Bipolar expands rightward from defaultFraction when above default
        assertEquals(0.5f to 0.85f, StudioProSliderMath.computeActiveTrackRange(0.85f, 0.5f, bipolar = true))

        // Bipolar expands leftward from defaultFraction when below default
        assertEquals(0.2f to 0.5f, StudioProSliderMath.computeActiveTrackRange(0.2f, 0.5f, bipolar = true))
    }

    @Test
    fun isAtDefault_checksToleranceAccurately() {
        assertTrue(StudioProSliderMath.isAtDefault(0f, 0f, -180f..180f))
        assertTrue(StudioProSliderMath.isAtDefault(1.005f, 1.0f, 0f..2f))
        assertFalse(StudioProSliderMath.isAtDefault(15f, 0f, -180f..180f))
        assertFalse(StudioProSliderMath.isAtDefault(1.5f, 1.0f, 0f..2f))
    }
}
