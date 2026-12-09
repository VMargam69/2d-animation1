package com.example.engine

import com.example.model.CharacterOrientation
import com.example.model.HumanBuildType

/**
 * Directional shoe rendering mode per character yaw angle so feet never all point sideways
 * in Front or Back views.
 */
enum class ShoeAngleView {
    FRONT_OUTWARD_LEFT,
    FRONT_OUTWARD_RIGHT,
    PROFILE_RIGHT,
    REAR_HEEL
}

/**
 * Head contour geometry mode for the 5-angle turnaround system.
 */
enum class HeadAngleProfileMode {
    FRONT,
    THREE_QUARTER_FRONT,
    SIDE_PROFILE,
    THREE_QUARTER_BACK,
    BACK
}

/**
 * Unified single-source-of-truth biomechanical & depth-sorting profile for the 5-Angle Character System
 * (`FRONT` 0°, `THREE_QUARTER_FRONT` 45°, `SIDE` 90°, `THREE_QUARTER_BACK` 135°, `BACK` 180°).
 *
 * Consumed by [HumanRigDrawer], [IkRigSolver], and [SpriteAtlasRigRenderer] so character rendering,
 * Z-order depth shading, facial foreshortening, and 2-bone IK handles stay 100% geometrically locked
 * across all 5 turnaround angles.
 */
data class CharacterAngleProfile(
    val orientation: CharacterOrientation,
    val yawDeg: Float,
    val leftShoulderX: Float,
    val rightShoulderX: Float,
    val leftHipX: Float,
    val rightHipX: Float,
    val waistHalfWidth: Float,
    val chestForwardShift: Float,
    val faceShiftX: Float,
    val headHalfWidth: Float,
    val headProfileMode: HeadAngleProfileMode,
    val showsFace: Boolean,
    val showsBackHairFull: Boolean,
    val leftArmBehindTorso: Boolean,
    val rightArmBehindTorso: Boolean,
    val leftArmDepthShade: Float,
    val rightArmDepthShade: Float,
    val leftLegDepthShade: Float,
    val rightLegDepthShade: Float,
    val showLeftEar: Boolean,
    val showRightEar: Boolean,
    val leftEarX: Float,
    val rightEarX: Float,
    val leftEyeScaleX: Float,
    val rightEyeScaleX: Float,
    val noseProtrusionX: Float,
    val leftShoeView: ShoeAngleView,
    val rightShoeView: ShoeAngleView,
    val ikRightElbowSign: Float,
    val ikRightKneeSign: Float
)

/**
 * Dynamic per-frame arm Z-order relative to the torso, combining the base 5-angle turnaround profile
 * with live arm/forearm swing so forward-swinging walk & gesture arms never clip behind the kurta/torso.
 */
data class ResolvedArmLayering(
    val leftArmBehindTorso: Boolean,
    val rightArmBehindTorso: Boolean
)

object CharacterAngleSystem {

    /**
     * Ordered 5-angle turnaround sequence (0° -> 45° -> 90° -> 135° -> 180°).
     */
    val turnaroundAngles: List<CharacterOrientation> = listOf(
        CharacterOrientation.FRONT,
        CharacterOrientation.THREE_QUARTER_FRONT,
        CharacterOrientation.SIDE,
        CharacterOrientation.THREE_QUARTER_BACK,
        CharacterOrientation.BACK
    )

    fun shortLabel(orientation: CharacterOrientation): String = when (orientation) {
        CharacterOrientation.FRONT -> "Front"
        CharacterOrientation.THREE_QUARTER_FRONT -> "3/4 F"
        CharacterOrientation.SIDE -> "Side"
        CharacterOrientation.THREE_QUARTER_BACK -> "3/4 B"
        CharacterOrientation.BACK -> "Back"
    }

    private val standardProfiles: Array<CharacterAngleProfile> by lazy {
        Array(CharacterOrientation.entries.size) { idx ->
            buildProfile(CharacterOrientation.entries[idx], HumanBuildType.STANDARD)
        }
    }

    /**
     * Computes exact unscaled (unit `s = 1f`) biomechanical coordinates for [orientation] and [buildType].
     * Multiply horizontal coordinates by `rigScale` when drawing or computing stage IK anchors.
     */
    fun profileFor(
        orientation: CharacterOrientation,
        buildType: HumanBuildType = HumanBuildType.STANDARD
    ): CharacterAngleProfile {
        if (buildType == HumanBuildType.STANDARD) {
            return standardProfiles[orientation.ordinal]
        }
        return buildProfile(orientation, buildType)
    }

    private fun buildProfile(
        orientation: CharacterOrientation,
        buildType: HumanBuildType
    ): CharacterAngleProfile {
        val sh = buildType.shoulderScale
        val to = buildType.torsoScale
        return when (orientation) {
            CharacterOrientation.FRONT -> CharacterAngleProfile(
                orientation = orientation,
                yawDeg = 0f,
                leftShoulderX = -25.5f * sh,
                rightShoulderX = 25.5f * sh,
                leftHipX = -11.5f * to,
                rightHipX = 11.5f * to,
                waistHalfWidth = 17.5f * to,
                chestForwardShift = 0f,
                faceShiftX = 0f,
                headHalfWidth = 20.5f,
                headProfileMode = HeadAngleProfileMode.FRONT,
                showsFace = true,
                showsBackHairFull = false,
                leftArmBehindTorso = false,
                rightArmBehindTorso = false,
                leftArmDepthShade = 1.0f,
                rightArmDepthShade = 1.0f,
                leftLegDepthShade = 1.0f,
                rightLegDepthShade = 1.0f,
                showLeftEar = true,
                showRightEar = true,
                leftEarX = -19.5f,
                rightEarX = 19.5f,
                leftEyeScaleX = 1.0f,
                rightEyeScaleX = 1.0f,
                noseProtrusionX = 1.2f,
                leftShoeView = ShoeAngleView.FRONT_OUTWARD_LEFT,
                rightShoeView = ShoeAngleView.FRONT_OUTWARD_RIGHT,
                ikRightElbowSign = 1f,
                ikRightKneeSign = -1f
            )

            CharacterOrientation.THREE_QUARTER_FRONT -> CharacterAngleProfile(
                orientation = orientation,
                yawDeg = 45f,
                leftShoulderX = -20.2f * sh,
                rightShoulderX = 21.8f * sh,
                leftHipX = -8.5f * to,
                rightHipX = 11.5f * to,
                waistHalfWidth = 15.5f * to,
                chestForwardShift = 3.2f * to,
                faceShiftX = 7.2f,
                headHalfWidth = 19.8f,
                headProfileMode = HeadAngleProfileMode.THREE_QUARTER_FRONT,
                showsFace = true,
                showsBackHairFull = false,
                leftArmBehindTorso = true,
                rightArmBehindTorso = false,
                leftArmDepthShade = 0.86f,
                rightArmDepthShade = 1.0f,
                leftLegDepthShade = 0.86f,
                rightLegDepthShade = 1.0f,
                showLeftEar = true,
                showRightEar = false,
                leftEarX = -18.8f,
                rightEarX = 18.0f,
                leftEyeScaleX = 1.04f,
                rightEyeScaleX = 0.82f,
                noseProtrusionX = 3.2f,
                leftShoeView = ShoeAngleView.PROFILE_RIGHT,
                rightShoeView = ShoeAngleView.PROFILE_RIGHT,
                ikRightElbowSign = -1f,
                ikRightKneeSign = 1f
            )

            CharacterOrientation.SIDE -> CharacterAngleProfile(
                orientation = orientation,
                yawDeg = 90f,
                leftShoulderX = -9.6f * sh,
                rightShoulderX = -1.2f * sh,
                leftHipX = -3.0f * to,
                rightHipX = 2.6f * to,
                waistHalfWidth = 11.2f * to,
                chestForwardShift = 4.6f * to,
                faceShiftX = 11.5f,
                headHalfWidth = 18.6f,
                headProfileMode = HeadAngleProfileMode.SIDE_PROFILE,
                showsFace = true,
                showsBackHairFull = false,
                leftArmBehindTorso = true,
                rightArmBehindTorso = false,
                leftArmDepthShade = 0.84f,
                rightArmDepthShade = 1.0f,
                leftLegDepthShade = 0.86f,
                rightLegDepthShade = 1.0f,
                showLeftEar = true,
                showRightEar = false,
                leftEarX = -4.2f,
                rightEarX = 0f,
                leftEyeScaleX = 0.92f,
                rightEyeScaleX = 0.92f,
                noseProtrusionX = 5.4f,
                leftShoeView = ShoeAngleView.PROFILE_RIGHT,
                rightShoeView = ShoeAngleView.PROFILE_RIGHT,
                ikRightElbowSign = -1f,
                ikRightKneeSign = 1f
            )

            CharacterOrientation.THREE_QUARTER_BACK -> CharacterAngleProfile(
                orientation = orientation,
                yawDeg = 135f,
                leftShoulderX = -22.5f * sh,
                rightShoulderX = 21.0f * sh,
                leftHipX = -11.0f * to,
                rightHipX = 8.5f * to,
                waistHalfWidth = 15.5f * to,
                chestForwardShift = -2.8f * to,
                faceShiftX = -6.8f,
                headHalfWidth = 19.8f,
                headProfileMode = HeadAngleProfileMode.THREE_QUARTER_BACK,
                showsFace = false,
                showsBackHairFull = true,
                leftArmBehindTorso = false,
                rightArmBehindTorso = true,
                leftArmDepthShade = 1.0f,
                rightArmDepthShade = 0.86f,
                leftLegDepthShade = 1.0f,
                rightLegDepthShade = 0.86f,
                showLeftEar = true,
                showRightEar = false,
                leftEarX = -17.5f,
                rightEarX = 17.5f,
                leftEyeScaleX = 0f,
                rightEyeScaleX = 0f,
                noseProtrusionX = 0f,
                leftShoeView = ShoeAngleView.REAR_HEEL,
                rightShoeView = ShoeAngleView.REAR_HEEL,
                ikRightElbowSign = 1f,
                ikRightKneeSign = -1f
            )

            CharacterOrientation.BACK -> CharacterAngleProfile(
                orientation = orientation,
                yawDeg = 180f,
                leftShoulderX = -25.5f * sh,
                rightShoulderX = 25.5f * sh,
                leftHipX = -11.5f * to,
                rightHipX = 11.5f * to,
                waistHalfWidth = 17.5f * to,
                chestForwardShift = 0f,
                faceShiftX = 0f,
                headHalfWidth = 20.5f,
                headProfileMode = HeadAngleProfileMode.BACK,
                showsFace = false,
                showsBackHairFull = true,
                leftArmBehindTorso = false,
                rightArmBehindTorso = false,
                leftArmDepthShade = 1.0f,
                rightArmDepthShade = 1.0f,
                leftLegDepthShade = 1.0f,
                rightLegDepthShade = 1.0f,
                showLeftEar = true,
                showRightEar = true,
                leftEarX = -19.5f,
                rightEarX = 19.5f,
                leftEyeScaleX = 0f,
                rightEyeScaleX = 0f,
                noseProtrusionX = 0f,
                leftShoeView = ShoeAngleView.REAR_HEEL,
                rightShoeView = ShoeAngleView.REAR_HEEL,
                ikRightElbowSign = 1f,
                ikRightKneeSign = -1f
            )
        }
    }

    /**
     * Resolves dynamic arm Z-order relative to the torso for the current pose frame:
     * - `FRONT` & `BACK`: both arms always render cleanly in front of the shoulder silhouette with deltoid joint caps.
     * - `THREE_QUARTER_FRONT` & `SIDE` (facing +X): near (right) arm stays in front; far (left) arm sits at the outer
     *   shoulder edge behind the torso when neutral/trailing, and dynamically clears in front of the torso whenever
     *   swinging forward (`-(leftArmDeg + leftForearmDeg * 0.35f) >= 16f`) during walk or gesture cycles.
     * - `THREE_QUARTER_BACK` (facing -X): near (left) arm stays in front; far (right) arm clears in front when swinging
     *   strongly toward -X (`(rightArmDeg + rightForearmDeg * 0.35f) >= 22f`).
     */
    fun resolveArmLayering(
        profile: CharacterAngleProfile,
        leftArmDeg: Float,
        rightArmDeg: Float,
        leftForearmDeg: Float = 0f,
        rightForearmDeg: Float = 0f
    ): ResolvedArmLayering {
        return when (profile.orientation) {
            CharacterOrientation.FRONT,
            CharacterOrientation.BACK -> ResolvedArmLayering(
                leftArmBehindTorso = false,
                rightArmBehindTorso = false
            )
            CharacterOrientation.THREE_QUARTER_FRONT,
            CharacterOrientation.SIDE -> {
                val leftForwardSwing = -(leftArmDeg + leftForearmDeg * 0.35f)
                ResolvedArmLayering(
                    leftArmBehindTorso = leftForwardSwing < 16f,
                    rightArmBehindTorso = false
                )
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                val rightForwardSwing = rightArmDeg + rightForearmDeg * 0.35f
                ResolvedArmLayering(
                    leftArmBehindTorso = false,
                    rightArmBehindTorso = rightForwardSwing < 22f
                )
            }
        }
    }

    /** Orientation-aware upper-arm and forearm angles for natural walking/jogging/running cycles. */
    data class LocomotionArmAngles(
        val leftArmDeg: Float,
        val rightArmDeg: Float,
        val leftForearmDeg: Float,
        val rightForearmDeg: Float
    )

    /** Subtle anatomical shoulder follow-through offset (in scaled canvas pixels) driven by arm swing. */
    data class ShoulderFollowThrough(
        val offsetX: Float,
        val offsetY: Float
    )

    /**
     * Computes anatomically accurate, orientation-aware locomotion arm & forearm angles.
     *
     * Canvas rotation convention (arm hanging down `(0, +L)` at `0°`):
     * - Negative degrees (`θ < 0`) rotate counter-clockwise toward `+X` (forward in `3/4 FRONT` & `SIDE`).
     * - Positive degrees (`θ > 0`) rotate clockwise toward `-X` (backward in `3/4 FRONT` & `SIDE`,
     *   outward-left in `FRONT`, and forward in `3/4 BACK`).
     *
     * Therefore:
     * - `FRONT` & `BACK`: Arms sway gently vertically/outward along the outer sides of the torso
     *   (left upper arm `+4°..+10°`, right upper arm `-10°..-4°`; soft forearm bend `4.5°..10.5°`
     *   opposing the outward splay so wrists stay strictly outside the torso and NEVER cross the chest).
     * - `3/4 FRONT` & `SIDE`: Smooth opposite-phase pendulum swing (`leftArm` forward when `rightLeg` forward);
     *   BOTH left and right elbows flex forward toward `+X` (`-forwardFlexDeg..-backFlexDeg`), smoothly
     *   increasing flexion on the forward swing and relaxing on the back swing.
     * - `3/4 BACK`: Mirrored sagittal pendulum facing `-X` (both elbows flex forward toward `-X`, `+deg`).
     */
    fun computeLocomotionArmPose(
        orientation: CharacterOrientation,
        rad: Float,
        armAmpSagittal: Float,
        backFlexDeg: Float,
        forwardFlexDeg: Float,
        frontMinOutwardDeg: Float = 4.0f,
        frontMaxOutwardDeg: Float = 10.0f,
        frontBackFlexDeg: Float = 4.5f,
        frontForwardFlexDeg: Float = 10.5f
    ): LocomotionArmAngles {
        val stride = kotlin.math.sin(rad)
        // 0.32 rad (~18°) elbow follow-through lag behind shoulder swing so forearm peaks smoothly on forward reach
        val laggedStride = kotlin.math.sin(rad - 0.32f)
        val leftForward01 = (0.5f - 0.5f * laggedStride).coerceIn(0f, 1f)
        val rightForward01 = (0.5f + 0.5f * laggedStride).coerceIn(0f, 1f)

        return when (orientation) {
            CharacterOrientation.FRONT,
            CharacterOrientation.BACK -> {
                val leftOut = frontMinOutwardDeg + (frontMaxOutwardDeg - frontMinOutwardDeg) * leftForward01
                val rightOut = frontMinOutwardDeg + (frontMaxOutwardDeg - frontMinOutwardDeg) * rightForward01
                val leftFlex = frontBackFlexDeg + (frontForwardFlexDeg - frontBackFlexDeg) * leftForward01
                val rightFlex = frontBackFlexDeg + (frontForwardFlexDeg - frontBackFlexDeg) * rightForward01
                LocomotionArmAngles(
                    leftArmDeg = leftOut,
                    rightArmDeg = -rightOut,
                    leftForearmDeg = -leftFlex,
                    rightForearmDeg = rightFlex
                )
            }
            CharacterOrientation.THREE_QUARTER_FRONT,
            CharacterOrientation.SIDE -> {
                val leftFlex = backFlexDeg + (forwardFlexDeg - backFlexDeg) * leftForward01
                val rightFlex = backFlexDeg + (forwardFlexDeg - backFlexDeg) * rightForward01
                LocomotionArmAngles(
                    leftArmDeg = stride * armAmpSagittal,
                    rightArmDeg = -stride * armAmpSagittal,
                    leftForearmDeg = -leftFlex,
                    rightForearmDeg = -rightFlex
                )
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                val leftFlex = backFlexDeg + (forwardFlexDeg - backFlexDeg) * leftForward01
                val rightFlex = backFlexDeg + (forwardFlexDeg - backFlexDeg) * rightForward01
                LocomotionArmAngles(
                    leftArmDeg = -stride * armAmpSagittal,
                    rightArmDeg = stride * armAmpSagittal,
                    leftForearmDeg = leftFlex,
                    rightForearmDeg = rightFlex
                )
            }
        }
    }

    /**
     * Orientation-aware leg kinematics for walking, jogging, running, sprinting, sneaking, and prop-walks.
     *
     * Provides both planar joint angles (`leftLegDeg`, `rightLegDeg`, `leftKneeDeg`, `rightKneeDeg`) and
     * 2D perspective foreshortening channels (`*ThighScaleY`, `*ShinScaleY`, `*HipLiftY`, `*DepthBias`)
     * so `FRONT` and `BACK` locomotion renders natural vertical knee-lift & foot-step depth instead of
     * sideways broken knees or wide X-scissor swings.
     */
    data class LocomotionLegPose(
        val leftLegDeg: Float,
        val rightLegDeg: Float,
        val leftKneeDeg: Float,
        val rightKneeDeg: Float,
        val leftThighScaleY: Float = 1f,
        val rightThighScaleY: Float = 1f,
        val leftShinScaleY: Float = 1f,
        val rightShinScaleY: Float = 1f,
        val leftHipLiftY: Float = 0f,
        val rightHipLiftY: Float = 0f,
        val leftDepthBias: Float = 0f,
        val rightDepthBias: Float = 0f
    )

    /**
     * Computes anatomically accurate, orientation-aware locomotion leg & knee kinematics across all 5 views:
     * - `SIDE` (90°, facing +X): full sagittal thigh stride (`-stride * strideAmp`) + backward knee flexion (`+deg`).
     * - `THREE_QUARTER_FRONT` (45°, facing +X): 0.78x diagonal thigh stride + 0.94x backward knee flexion (`+deg`).
     * - `THREE_QUARTER_BACK` (135°, facing -X): mirrored sagittal thigh stride (`+stride * strideAmp * 0.78`)
     *   and backward knee flexion toward +X (`-deg`) so knees NEVER hyperextend forward like a flamingo.
     * - `FRONT` (0°) & `BACK` (180°): zero sideways knee breaking and zero X-scissor leg crossing!
     *   Instead drives authentic 2D perspective foreshortening (thigh/shin Y-compression during knee lift,
     *   pelvic hip lift, subtle anatomical outward tracking, and alternating Z-depth bias).
     */
    fun computeLocomotionLegPose(
        orientation: CharacterOrientation,
        rad: Float,
        strideAmp: Float,
        kneeLift: Float,
        crouchOffsetY: Float = 0f
    ): LocomotionLegPose {
        val stride = kotlin.math.sin(rad)
        val swL = kotlin.math.max(0f, kotlin.math.cos(rad))
        val swR = kotlin.math.max(0f, -kotlin.math.cos(rad))
        val toeOffL = kotlin.math.max(0f, -kotlin.math.sin(rad - 0.55f)) * 8.5f
        val toeOffR = kotlin.math.max(0f, kotlin.math.sin(rad - 0.55f)) * 8.5f
        val rawKneeL = swL * kneeLift + toeOffL + 3f
        val rawKneeR = swR * kneeLift + toeOffR + 3f

        return when (orientation) {
            CharacterOrientation.SIDE -> LocomotionLegPose(
                leftLegDeg = -stride * strideAmp,
                rightLegDeg = stride * strideAmp,
                leftKneeDeg = rawKneeL,
                rightKneeDeg = rawKneeR
            )

            CharacterOrientation.THREE_QUARTER_FRONT -> LocomotionLegPose(
                leftLegDeg = -stride * strideAmp * 0.78f,
                rightLegDeg = stride * strideAmp * 0.78f,
                leftKneeDeg = rawKneeL * 0.94f,
                rightKneeDeg = rawKneeR * 0.94f
            )

            CharacterOrientation.THREE_QUARTER_BACK -> LocomotionLegPose(
                leftLegDeg = stride * strideAmp * 0.78f,
                rightLegDeg = -stride * strideAmp * 0.78f,
                leftKneeDeg = -rawKneeL * 0.94f,
                rightKneeDeg = -rawKneeR * 0.94f
            )

            CharacterOrientation.FRONT,
            CharacterOrientation.BACK -> {
                val strideFactor = (strideAmp / 32f).coerceIn(0.45f, 1.55f)
                val kneeFactor = (kneeLift / 34f).coerceIn(0.45f, 1.55f)
                val crouchCompress = (crouchOffsetY.coerceAtLeast(0f) / 18f).coerceIn(0f, 0.22f)

                val stanceOut = (2.6f + 0.95f * strideFactor + crouchCompress * 5f).coerceIn(2.4f, 5.8f)
                val forwardL = kotlin.math.max(0f, stride)
                val backL = kotlin.math.max(0f, -stride)
                val forwardR = kotlin.math.max(0f, -stride)
                val backR = kotlin.math.max(0f, stride)
                val toeNormL = toeOffL / 8.5f
                val toeNormR = toeOffR / 8.5f

                // Keep left leg cleanly >= +1.5° (left side) and right leg <= -1.5° (right side) — zero X-scissor!
                val leftLegDeg = (stanceOut + swL * 1.4f - backL * 1.0f).coerceIn(1.5f, 7.5f)
                val rightLegDeg = (-stanceOut - swR * 1.4f + backR * 1.0f).coerceIn(-7.5f, -1.5f)

                // Tiny symmetrical knee-tracking compensation (<= 3.5°) so shins stay vertical, NEVER bent sideways!
                val leftKneeDeg = -(swL * 2.2f + crouchCompress * 4.5f).coerceIn(0f, 3.8f)
                val rightKneeDeg = (swR * 2.2f + crouchCompress * 4.5f).coerceIn(0f, 3.8f)

                // 2D perspective foreshortening: lifting knee points toward camera -> thigh & shin compress vertically
                val leftThighScaleY = (1.0f - crouchCompress * 0.65f - swL * 0.24f * kneeFactor - backL * 0.08f * strideFactor + forwardL * 0.03f)
                    .coerceIn(0.58f, 1.05f)
                val rightThighScaleY = (1.0f - crouchCompress * 0.65f - swR * 0.24f * kneeFactor - backR * 0.08f * strideFactor + forwardR * 0.03f)
                    .coerceIn(0.58f, 1.05f)
                val leftShinScaleY = (1.0f - crouchCompress * 0.30f - swL * 0.14f * kneeFactor - toeNormL * 0.10f * strideFactor)
                    .coerceIn(0.68f, 1.04f)
                val rightShinScaleY = (1.0f - crouchCompress * 0.30f - swR * 0.14f * kneeFactor - toeNormR * 0.10f * strideFactor)
                    .coerceIn(0.68f, 1.04f)

                // Subtle pelvic lift raises the passing foot cleanly off the ground plane
                val leftHipLiftY = -(swL * 4.8f * kneeFactor + toeNormL * 2.2f * strideFactor).coerceIn(0f, 11f)
                val rightHipLiftY = -(swR * 4.8f * kneeFactor + toeNormR * 2.2f * strideFactor).coerceIn(0f, 11f)

                // Z-depth bias (+ closer to viewer / drawn on top, - farther / subtly shaded behind)
                val depthSign = if (orientation == CharacterOrientation.FRONT) 1f else -1f
                val leftDepthBias = depthSign * (stride * 0.72f + swL * 0.28f)
                val rightDepthBias = depthSign * (-stride * 0.72f + swR * 0.28f)

                LocomotionLegPose(
                    leftLegDeg = leftLegDeg,
                    rightLegDeg = rightLegDeg,
                    leftKneeDeg = leftKneeDeg,
                    rightKneeDeg = rightKneeDeg,
                    leftThighScaleY = leftThighScaleY,
                    rightThighScaleY = rightThighScaleY,
                    leftShinScaleY = leftShinScaleY,
                    rightShinScaleY = rightShinScaleY,
                    leftHipLiftY = leftHipLiftY,
                    rightHipLiftY = rightHipLiftY,
                    leftDepthBias = leftDepthBias,
                    rightDepthBias = rightDepthBias
                )
            }
        }
    }

    /**
     * Subtle shoulder follow-through translation when the upper arm swings forward/backward,
     * keeping the shoulder joint organically anchored to the torso without detaching.
     */
    fun computeShoulderFollowThrough(
        orientation: CharacterOrientation,
        upperArmDeg: Float,
        rigScale: Float
    ): ShoulderFollowThrough {
        val rad = Math.toRadians(upperArmDeg.coerceIn(-90f, 90f).toDouble())
        val sinA = kotlin.math.sin(rad).toFloat()
        val absSin = kotlin.math.abs(sinA)
        return when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT,
            CharacterOrientation.SIDE -> ShoulderFollowThrough(
                offsetX = (-sinA * 2.2f * rigScale).coerceIn(-2.8f * rigScale, 2.8f * rigScale),
                offsetY = -absSin * 1.0f * rigScale
            )
            CharacterOrientation.THREE_QUARTER_BACK -> ShoulderFollowThrough(
                offsetX = (-sinA * 1.8f * rigScale).coerceIn(-2.4f * rigScale, 2.4f * rigScale),
                offsetY = -absSin * 0.9f * rigScale
            )
            CharacterOrientation.FRONT,
            CharacterOrientation.BACK -> ShoulderFollowThrough(
                offsetX = 0f,
                offsetY = -absSin * 0.7f * rigScale
            )
        }
    }

    /**
     * Resolves anatomically correct thumb orientation for left/right hands across all 5 turnaround angles:
     * - `FRONT` & `BACK`: thumbs point medially (inward toward body center).
     * - `THREE_QUARTER_FRONT` & `SIDE`: both thumbs face forward (`+X`).
     * - `THREE_QUARTER_BACK`: both thumbs face forward (`-X`).
     */
    fun resolveHandMirrorThumb(orientation: CharacterOrientation, isLeftArm: Boolean): Boolean = when (orientation) {
        CharacterOrientation.FRONT,
        CharacterOrientation.BACK -> isLeftArm
        CharacterOrientation.THREE_QUARTER_FRONT,
        CharacterOrientation.SIDE -> true
        CharacterOrientation.THREE_QUARTER_BACK -> false
    }
}
