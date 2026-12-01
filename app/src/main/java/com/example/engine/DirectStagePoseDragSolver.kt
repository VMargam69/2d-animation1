package com.example.engine

import com.example.model.CharacterRigDefinition
import com.example.model.IkHandleId
import com.example.model.PoseKeyframeOffsets
import com.example.model.TimelineClip
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Draggable skeletal bones for Direct On-Stage `Drag Pose` mode.
 */
enum class StagePoseBone(
    val displayName: String,
    val minDeg: Float,
    val maxDeg: Float
) {
    HEAD("Head", -45f, 45f),
    R_UPPER_ARM("R_UpperArm", -165f, 165f),
    L_UPPER_ARM("L_UpperArm", -165f, 165f),
    R_LOWER_ARM("R_LowerArm", -150f, 150f),
    L_LOWER_ARM("L_LowerArm", -150f, 150f),
    R_HAND("R_Hand", -150f, 150f),
    L_HAND("L_Hand", -150f, 150f),
    R_UPPER_LEG("R_UpperLeg", -115f, 115f),
    L_UPPER_LEG("L_UpperLeg", -115f, 115f),
    R_LOWER_LEG("R_LowerLeg", -135f, 135f),
    L_LOWER_LEG("L_LowerLeg", -135f, 135f)
}

data class StagePoseDragTarget(
    val bone: StagePoseBone,
    val pivotNx: Float,
    val pivotNy: Float
)

data class StagePoseDragResult(
    val bone: StagePoseBone,
    val updatedOffsets: PoseKeyframeOffsets,
    val angleDeg: Float,
    val hudLabel: String
)

/**
 * Pure-Kotlin Direct On-Stage `Drag Pose` Solver.
 *
 * Computes screen-space pivot `atan2` angle deltas when dragging directly on a limb or head,
 * clamps angles to anatomical joint limits, updates [PoseKeyframeOffsets], and formats the live
 * HUD readout pill (e.g. `"R_UpperArm: 42°"`).
 */
object DirectStagePoseDragSolver {

    /**
     * Computes wrapped signed angle delta in degrees (`-180..+180`) between two pointer positions
     * relative to a screen-space joint pivot `(pivotX, pivotY)`.
     */
    fun computePivotAngleDeltaDeg(
        pivotX: Float,
        pivotY: Float,
        startX: Float,
        startY: Float,
        currentX: Float,
        currentY: Float
    ): Float {
        val dStartX = startX - pivotX
        val dStartY = startY - pivotY
        val dCurrX = currentX - pivotX
        val dCurrY = currentY - pivotY
        if (hypot(dStartX, dStartY) < 1e-4f || hypot(dCurrX, dCurrY) < 1e-4f) return 0f
        val a0 = atan2(dStartY.toDouble(), dStartX.toDouble())
        val a1 = atan2(dCurrY.toDouble(), dCurrX.toDouble())
        var deltaDeg = ((a1 - a0) * 180.0 / PI).toFloat()
        while (deltaDeg > 180f) deltaDeg -= 360f
        while (deltaDeg < -180f) deltaDeg += 360f
        return deltaDeg
    }

    /**
     * Applies a screen-space rotation delta around a bone's pivot into [PoseKeyframeOffsets],
     * clamping to the bone's anatomical limits when [enforceLimits] is true.
     */
    fun applyBoneAngleDelta(
        bone: StagePoseBone,
        baseOffsets: PoseKeyframeOffsets,
        deltaDeg: Float,
        flipHorizontal: Boolean = false,
        enforceLimits: Boolean = true
    ): StagePoseDragResult {
        val signedDelta = if (flipHorizontal) -deltaDeg else deltaDeg
        fun clampAngle(v: Float): Float =
            if (enforceLimits) v.coerceIn(bone.minDeg, bone.maxDeg) else v.coerceIn(-180f, 180f)

        val updated: PoseKeyframeOffsets
        val finalAngle: Float
        when (bone) {
            StagePoseBone.HEAD -> {
                finalAngle = clampAngle(baseOffsets.headNodOffset + signedDelta)
                updated = baseOffsets.copy(headNodOffset = finalAngle)
            }
            StagePoseBone.R_UPPER_ARM -> {
                finalAngle = clampAngle(baseOffsets.rightArmOffset + signedDelta)
                updated = baseOffsets.copy(rightArmOffset = finalAngle)
            }
            StagePoseBone.L_UPPER_ARM -> {
                finalAngle = clampAngle(baseOffsets.leftArmOffset + signedDelta)
                updated = baseOffsets.copy(leftArmOffset = finalAngle)
            }
            StagePoseBone.R_LOWER_ARM, StagePoseBone.R_HAND -> {
                finalAngle = clampAngle(baseOffsets.rightForearmOffset + signedDelta)
                updated = baseOffsets.copy(rightForearmOffset = finalAngle)
            }
            StagePoseBone.L_LOWER_ARM, StagePoseBone.L_HAND -> {
                finalAngle = clampAngle(baseOffsets.leftForearmOffset + signedDelta)
                updated = baseOffsets.copy(leftForearmOffset = finalAngle)
            }
            StagePoseBone.R_UPPER_LEG -> {
                finalAngle = clampAngle(baseOffsets.rightLegOffset + signedDelta)
                updated = baseOffsets.copy(rightLegOffset = finalAngle)
            }
            StagePoseBone.L_UPPER_LEG -> {
                finalAngle = clampAngle(baseOffsets.leftLegOffset + signedDelta)
                updated = baseOffsets.copy(leftLegOffset = finalAngle)
            }
            StagePoseBone.R_LOWER_LEG -> {
                finalAngle = clampAngle(baseOffsets.rightKneeOffset + signedDelta)
                updated = baseOffsets.copy(rightKneeOffset = finalAngle)
            }
            StagePoseBone.L_LOWER_LEG -> {
                finalAngle = clampAngle(baseOffsets.leftKneeOffset + signedDelta)
                updated = baseOffsets.copy(leftKneeOffset = finalAngle)
            }
        }
        return StagePoseDragResult(
            bone = bone,
            updatedOffsets = updated,
            angleDeg = finalAngle,
            hudLabel = formatHudLabel(bone, finalAngle)
        )
    }

    fun formatHudLabel(bone: StagePoseBone, angleDeg: Float): String =
        "${bone.displayName}: ${angleDeg.roundToInt()}°"

    /**
     * Hit-tests the closest bone segment or joint handle on a stage character and returns the
     * selected [StagePoseBone] together with its exact normalized joint pivot (`pivotNx`, `pivotNy`).
     */
    fun hitTestPoseBone(
        clip: TimelineClip,
        rig: CharacterRigDefinition,
        frame: Int,
        worldNx: Float,
        worldNy: Float,
        stageWidth: Float,
        stageHeight: Float,
        hitRadiusNorm: Float = 0.09f
    ): StagePoseDragTarget? {
        val eval = KeyframeEvaluator.evaluate(clip, frame)
        val localFrame = (frame - clip.startFrame).coerceAtLeast(0)
        val cycleFrames = ProceduralRigRenderer.cycleDurationFrames(clip.animationPresetType, clip.fullBodyAnimationId)
        val rawPhase = (localFrame * clip.speedMultiplier) / cycleFrames
        val phase = if (clip.loopAnimation) rawPhase % 1f else rawPhase.coerceIn(0f, 0.999f)
        val basePose = ProceduralRigRenderer.computePoseForClip(clip.animationPresetType, clip.fullBodyAnimationId, phase, clip.orientation)
        val posed = basePose.withOffsets(eval.poseOffsets, eval.expressionOverride ?: clip.facialExpression)
        val (handles, anchors) = IkRigSolver.computeStageIkHandlesWithAnchors(
            clip = clip,
            rig = rig,
            transform = eval,
            pose = posed,
            stageWidth = stageWidth,
            stageHeight = stageHeight
        )
        val byId = handles.associateBy { it.id }

        data class BoneSegment(
            val bone: StagePoseBone,
            val ax: Float, val ay: Float,
            val bx: Float, val by: Float
        )

        val segments = ArrayList<BoneSegment>(11)
        byId[IkHandleId.HEAD]?.let { h ->
            segments.add(BoneSegment(StagePoseBone.HEAD, anchors.neckNx, anchors.neckNy, h.nx, h.ny))
        }
        val rEl = byId[IkHandleId.RIGHT_ELBOW]
        val rHd = byId[IkHandleId.RIGHT_HAND]
        val lEl = byId[IkHandleId.LEFT_ELBOW]
        val lHd = byId[IkHandleId.LEFT_HAND]
        val rKn = byId[IkHandleId.RIGHT_KNEE]
        val rFt = byId[IkHandleId.RIGHT_FOOT]
        val lKn = byId[IkHandleId.LEFT_KNEE]
        val lFt = byId[IkHandleId.LEFT_FOOT]

        if (rEl != null) {
            segments.add(BoneSegment(StagePoseBone.R_UPPER_ARM, anchors.rightShoulderNx, anchors.rightShoulderNy, rEl.nx, rEl.ny))
            if (rHd != null) {
                segments.add(BoneSegment(StagePoseBone.R_LOWER_ARM, rEl.nx, rEl.ny, rHd.nx, rHd.ny))
                segments.add(BoneSegment(StagePoseBone.R_HAND, rHd.nx, rHd.ny, rHd.nx, rHd.ny))
            }
        }
        if (lEl != null) {
            segments.add(BoneSegment(StagePoseBone.L_UPPER_ARM, anchors.leftShoulderNx, anchors.leftShoulderNy, lEl.nx, lEl.ny))
            if (lHd != null) {
                segments.add(BoneSegment(StagePoseBone.L_LOWER_ARM, lEl.nx, lEl.ny, lHd.nx, lHd.ny))
                segments.add(BoneSegment(StagePoseBone.L_HAND, lHd.nx, lHd.ny, lHd.nx, lHd.ny))
            }
        }
        if (rKn != null) {
            segments.add(BoneSegment(StagePoseBone.R_UPPER_LEG, anchors.rightHipNx, anchors.rightHipNy, rKn.nx, rKn.ny))
            if (rFt != null) {
                segments.add(BoneSegment(StagePoseBone.R_LOWER_LEG, rKn.nx, rKn.ny, rFt.nx, rFt.ny))
            }
        }
        if (lKn != null) {
            segments.add(BoneSegment(StagePoseBone.L_UPPER_LEG, anchors.leftHipNx, anchors.leftHipNy, lKn.nx, lKn.ny))
            if (lFt != null) {
                segments.add(BoneSegment(StagePoseBone.L_LOWER_LEG, lKn.nx, lKn.ny, lFt.nx, lFt.ny))
            }
        }

        var bestTarget: StagePoseDragTarget? = null
        var bestDist = hitRadiusNorm
        for (seg in segments) {
            val d = pointToSegmentDistance(worldNx, worldNy, seg.ax, seg.ay, seg.bx, seg.by)
            // Slightly prefer hand tip only when directly grabbing the tip
            val effectiveDist = if (seg.bone == StagePoseBone.R_HAND || seg.bone == StagePoseBone.L_HAND) d + 0.008f else d
            if (effectiveDist < bestDist) {
                bestDist = effectiveDist
                val pivotX = if (seg.bone == StagePoseBone.R_HAND && rEl != null) rEl.nx
                else if (seg.bone == StagePoseBone.L_HAND && lEl != null) lEl.nx
                else seg.ax
                val pivotY = if (seg.bone == StagePoseBone.R_HAND && rEl != null) rEl.ny
                else if (seg.bone == StagePoseBone.L_HAND && lEl != null) lEl.ny
                else seg.ay
                bestTarget = StagePoseDragTarget(seg.bone, pivotX, pivotY)
            }
        }
        return bestTarget
    }

    private fun pointToSegmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        val projX = ax + abx * t
        val projY = ay + aby * t
        return hypot(px - projX, py - projY)
    }
}
