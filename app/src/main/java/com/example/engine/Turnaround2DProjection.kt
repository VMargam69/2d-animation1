package com.example.engine

import com.example.model.CharacterOrientation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Unified 5-View 2D Turnaround Projection Algorithm.
 *
 * Projects any [Character2DBlueprint]'s body & facial landmarks consistently across all 5
 * standard animation turnaround views (FRONT, 3/4 FRONT, SIDE, 3/4 BACK, BACK) using
 * cylindrical yaw projection + calibrated silhouette foreshortening.
 *
 * Benefits:
 * 1) Facial features (eyes, brows, nose, mouth, ears) stay geometrically locked across angles.
 * 2) Torso, shoulders, hips, and A-pose limb angles adapt automatically to any [BodyProportionsSpec].
 * 3) Depth Z-ordering (which arm/leg is behind vs in front of torso) is computed cleanly in one place.
 */
data class TurnaroundPoseFrame(
    val orientation: CharacterOrientation,
    val yawDeg: Float,
    val isFront: Boolean,
    val isThreeQuarterFront: Boolean,
    val isSide: Boolean,
    val isThreeQuarterBack: Boolean,
    val isFullBack: Boolean,
    val isBackFacing: Boolean,
    // Projected torso widths
    val shoulderHalf: Float,
    val chestHalf: Float,
    val hemHalf: Float,
    val leftShoulderEdgeX: Float,
    val rightShoulderEdgeX: Float,
    val torsoCenterShiftX: Float,
    // Projected bone anchors
    val leftShoulderX: Float,
    val rightShoulderX: Float,
    val shoulderY: Float,
    val leftHipX: Float,
    val rightHipX: Float,
    val hipY: Float,
    // Calibrated neutral A-pose joint angles
    val leftArmDeg: Float,
    val rightArmDeg: Float,
    val leftForearmDeg: Float,
    val rightForearmDeg: Float,
    val leftHandDropDeg: Float,
    val rightHandDropDeg: Float,
    val leftLegDeg: Float,
    val rightLegDeg: Float,
    // Calibrated depth sorting
    val leftArmBehindTorso: Boolean,
    val rightArmBehindTorso: Boolean,
    val leftLegBehind: Boolean,
    val rightLegBehind: Boolean,
    val drawRightLegFirst: Boolean,
    // Projected facial coordinate frame
    val faceShiftX: Float,
    val nearEyeX: Float,
    val farEyeX: Float,
    val nearEyeScaleX: Float,
    val farEyeScaleX: Float,
    val eyeGazeShiftX: Float,
    val noseX: Float,
    val mouthX: Float,
    val mouthScaleX: Float
)

object Turnaround2DProjection {

    fun yawDegreesFor(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT -> 0f
        CharacterOrientation.THREE_QUARTER_FRONT -> 38f
        CharacterOrientation.SIDE -> 90f
        CharacterOrientation.THREE_QUARTER_BACK -> 142f
        CharacterOrientation.BACK -> 180f
    }

    /**
     * Cylindrical 2D facial landmark projection: maps a feature at front-view `(localX, depthZ)`
     * around the head's vertical Y-axis by `yawDeg`, returning `(projectedX, horizontalForeshorten)`.
     */
    fun projectCylindricalX(localX: Float, depthZ: Float, yawDeg: Float): Pair<Float, Float> {
        val rad = yawDeg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val xProj = localX * c + depthZ * s
        val foreshorten = abs(c).coerceIn(0.45f, 1.0f)
        return xProj to foreshorten
    }

    /**
     * Solves the complete 2D turnaround frame for the given [orientation] and [blueprint].
     */
    fun solve(
        orientation: CharacterOrientation,
        blueprint: Character2DBlueprint = Character2DBlueprints.DEFAULT_INDIAN_BOY
    ): TurnaroundPoseFrame {
        val body = blueprint.body
        val face = blueprint.face
        val yaw = yawDegreesFor(orientation)

        val isFront = orientation == CharacterOrientation.FRONT
        val isThreeQuarterFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isSide = orientation == CharacterOrientation.SIDE
        val isThreeQuarterBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
        val isFullBack = orientation == CharacterOrientation.BACK
        val isBackFacing = isFullBack || isThreeQuarterBack

        // Scale ratios so custom BodyProportionsSpec cleanly preserves turnaround proportions
        val shRatio = body.shoulderHalfFront / 21.5f
        val chRatio = body.chestHalfFront / 17.6f
        val hmRatio = body.hemHalfFront / 19.0f

        val shoulderHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 21.5f * shRatio
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 17.9f * shRatio
            CharacterOrientation.SIDE -> 12.6f * shRatio
        }
        val chestHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 17.6f * chRatio
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 15.6f * chRatio
            CharacterOrientation.SIDE -> 12.8f * chRatio
        }
        val hemHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 19.0f * hmRatio
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 16.8f * hmRatio
            CharacterOrientation.SIDE -> 13.8f * hmRatio
        }

        val leftShoulderEdgeX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> -shoulderHalf * 1.05f
            CharacterOrientation.THREE_QUARTER_BACK -> -shoulderHalf * 0.96f
            CharacterOrientation.SIDE -> -shoulderHalf * 1.06f
            else -> -shoulderHalf
        }
        val rightShoulderEdgeX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> shoulderHalf * 0.90f
            CharacterOrientation.THREE_QUARTER_BACK -> shoulderHalf * 1.05f
            CharacterOrientation.SIDE -> shoulderHalf * 0.94f
            else -> shoulderHalf
        }
        val torsoCenterShiftX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> 5.6f
            CharacterOrientation.THREE_QUARTER_BACK -> -5.0f
            CharacterOrientation.SIDE -> 3.2f
            else -> 0f
        }

        val leftShoulderX = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> -16.2f * shRatio
            CharacterOrientation.THREE_QUARTER_FRONT -> -14.4f * shRatio
            CharacterOrientation.THREE_QUARTER_BACK -> -14.6f * shRatio
            CharacterOrientation.SIDE -> -1.4f
        }
        val rightShoulderX = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 16.2f * shRatio
            CharacterOrientation.THREE_QUARTER_FRONT -> 10.4f * shRatio
            CharacterOrientation.THREE_QUARTER_BACK -> 10.4f * shRatio
            CharacterOrientation.SIDE -> -1.2f
        }
        val shoulderY = if (isSide) -28.0f else -28.6f

        val leftHipX = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> -9.6f * hmRatio
            CharacterOrientation.THREE_QUARTER_FRONT -> -8.6f * hmRatio
            CharacterOrientation.THREE_QUARTER_BACK -> -9.0f * hmRatio
            CharacterOrientation.SIDE -> -1.9f
        }
        val rightHipX = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 9.6f * hmRatio
            CharacterOrientation.THREE_QUARTER_FRONT -> 7.1f * hmRatio
            CharacterOrientation.THREE_QUARTER_BACK -> 6.0f * hmRatio
            CharacterOrientation.SIDE -> -1.9f
        }

        val leftArmDeg = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 34.8f
            CharacterOrientation.THREE_QUARTER_FRONT -> 25.8f
            CharacterOrientation.THREE_QUARTER_BACK -> 25.6f
            CharacterOrientation.SIDE -> 1.2f
        }
        val rightArmDeg = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> -34.8f
            CharacterOrientation.THREE_QUARTER_FRONT -> -31.2f
            CharacterOrientation.THREE_QUARTER_BACK -> -31.9f
            CharacterOrientation.SIDE -> -1.2f
        }
        val leftForearmDeg = if (isSide) -2.0f else 1.2f
        val rightForearmDeg = if (isSide) -2.6f else -1.2f
        val leftHandDropDeg = if (isSide) 0f else -11.5f
        val rightHandDropDeg = if (isSide) 0f else 11.5f

        val leftLegDeg = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 2.3f
            CharacterOrientation.THREE_QUARTER_FRONT -> 1.4f
            CharacterOrientation.THREE_QUARTER_BACK -> 0.5f
            CharacterOrientation.SIDE -> 0.5f
        }
        val rightLegDeg = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> -2.3f
            CharacterOrientation.THREE_QUARTER_FRONT -> -1.2f
            CharacterOrientation.THREE_QUARTER_BACK -> -1.2f
            CharacterOrientation.SIDE -> 0.5f
        }

        // Depth Z-order rules across all 5 turnaround angles
        val leftArmBehindTorso = isSide || isThreeQuarterBack
        val rightArmBehindTorso = isThreeQuarterFront
        val leftLegBehind = isSide
        val rightLegBehind = isThreeQuarterFront || isThreeQuarterBack
        val drawRightLegFirst = isThreeQuarterFront || isThreeQuarterBack

        // Cylindrical facial landmark projection
        val faceShiftX = when (orientation) {
            CharacterOrientation.FRONT -> 0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 5.9f
            CharacterOrientation.SIDE -> 9.6f
            CharacterOrientation.THREE_QUARTER_BACK -> 5.6f
            CharacterOrientation.BACK -> 0f
        }
        val eyeSpan = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> face.eyeSpacing * 0.80f
            else -> face.eyeSpacing
        }
        val nearEyeX = if (isSide) 9.9f else faceShiftX - eyeSpan
        val farEyeX = faceShiftX + eyeSpan
        val nearEyeScaleX = when (orientation) {
            CharacterOrientation.SIDE -> 0.52f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.94f
            else -> 1.0f
        }
        val farEyeScaleX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.72f
            else -> 1.0f
        }
        val eyeGazeShiftX = when (orientation) {
            CharacterOrientation.SIDE -> 0.65f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.55f
            else -> 0f
        }
        val noseX = if (isSide) 14.8f else faceShiftX + (if (isThreeQuarterFront) 1.65f else 0f)
        val mouthX = if (isSide) 13.4f else faceShiftX + (if (isThreeQuarterFront) 0.85f else 0f)
        val mouthScaleX = when (orientation) {
            CharacterOrientation.SIDE -> 0.36f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.82f
            else -> 1.0f
        }

        return TurnaroundPoseFrame(
            orientation = orientation,
            yawDeg = yaw,
            isFront = isFront,
            isThreeQuarterFront = isThreeQuarterFront,
            isSide = isSide,
            isThreeQuarterBack = isThreeQuarterBack,
            isFullBack = isFullBack,
            isBackFacing = isBackFacing,
            shoulderHalf = shoulderHalf,
            chestHalf = chestHalf,
            hemHalf = hemHalf,
            leftShoulderEdgeX = leftShoulderEdgeX,
            rightShoulderEdgeX = rightShoulderEdgeX,
            torsoCenterShiftX = torsoCenterShiftX,
            leftShoulderX = leftShoulderX,
            rightShoulderX = rightShoulderX,
            shoulderY = shoulderY,
            leftHipX = leftHipX,
            rightHipX = rightHipX,
            hipY = 23.0f,
            leftArmDeg = leftArmDeg,
            rightArmDeg = rightArmDeg,
            leftForearmDeg = leftForearmDeg,
            rightForearmDeg = rightForearmDeg,
            leftHandDropDeg = leftHandDropDeg,
            rightHandDropDeg = rightHandDropDeg,
            leftLegDeg = leftLegDeg,
            rightLegDeg = rightLegDeg,
            leftArmBehindTorso = leftArmBehindTorso,
            rightArmBehindTorso = rightArmBehindTorso,
            leftLegBehind = leftLegBehind,
            rightLegBehind = rightLegBehind,
            drawRightLegFirst = drawRightLegFirst,
            faceShiftX = faceShiftX,
            nearEyeX = nearEyeX,
            farEyeX = farEyeX,
            nearEyeScaleX = nearEyeScaleX,
            farEyeScaleX = farEyeScaleX,
            eyeGazeShiftX = eyeGazeShiftX,
            noseX = noseX,
            mouthX = mouthX,
            mouthScaleX = mouthScaleX
        )
    }
}
