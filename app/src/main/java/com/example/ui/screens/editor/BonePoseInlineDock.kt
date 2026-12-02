package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.IkRigSolver
import com.example.engine.StageGesturePreview
import com.example.model.PoseKeyframeOffsets
import com.example.ui.screens.maker.BonePoseSliderBlock
import com.example.ui.screens.maker.PoseGroupCard
import com.example.ui.theme.*
import kotlin.math.abs

/**
 * Hardware-isolated, per-bone MutableFloatState holder for Editor "Bone Pose" mode.
 *
 * Mirrors the zero-recomposition architecture of Character Maker's LiveRigPreviewState:
 * - Dragging any of the 12 bone sliders mutates ONLY its own MutableFloatState.
 * - [EditorCanvas] reads [readActivePreview] strictly inside its Canvas DrawScope,
 *   invalidating only the draw phase (0 recompositions of EditorScreen / EditorCanvasPane / sibling sliders!).
 * - [hasAnyCustomOffsetState] latches on finger-down and reconciles on finger-lift/reset
 *   so crossing 0° never triggers layout churn or arm-clamp snapping.
 */
@Stable
class EditorBonePoseState {
    val isActiveState = mutableStateOf(false)
    val targetClipIdState = mutableStateOf<String?>(null)
    val isScrubbingState = mutableStateOf(false)
    val hasPendingChangesState = mutableStateOf(false)
    val hasAnyCustomOffsetState = mutableStateOf(false)

    val headNodState = mutableFloatStateOf(0f)
    val torsoTiltState = mutableFloatStateOf(0f)
    val rightArmState = mutableFloatStateOf(0f)
    val rightForearmState = mutableFloatStateOf(0f)
    val rightHandState = mutableFloatStateOf(0f)
    val leftArmState = mutableFloatStateOf(0f)
    val leftForearmState = mutableFloatStateOf(0f)
    val leftHandState = mutableFloatStateOf(0f)
    val rightLegState = mutableFloatStateOf(0f)
    val rightKneeState = mutableFloatStateOf(0f)
    val leftLegState = mutableFloatStateOf(0f)
    val leftKneeState = mutableFloatStateOf(0f)

    fun syncFromOffsets(clipId: String?, offsets: PoseKeyframeOffsets) {
        targetClipIdState.value = clipId
        applyOffsets(offsets, markPending = false)
    }

    fun applyOffsets(offsets: PoseKeyframeOffsets, markPending: Boolean = false) {
        headNodState.floatValue = offsets.headNodOffset
        torsoTiltState.floatValue = offsets.torsoTiltOffset
        rightArmState.floatValue = offsets.rightArmOffset
        rightForearmState.floatValue = offsets.rightForearmOffset
        rightHandState.floatValue = offsets.rightHandOffset
        leftArmState.floatValue = offsets.leftArmOffset
        leftForearmState.floatValue = offsets.leftForearmOffset
        leftHandState.floatValue = offsets.leftHandOffset
        rightLegState.floatValue = offsets.rightLegOffset
        rightKneeState.floatValue = offsets.rightKneeOffset
        leftLegState.floatValue = offsets.leftLegOffset
        leftKneeState.floatValue = offsets.leftKneeOffset
        hasPendingChangesState.value = markPending
        refreshAnyCustomOffsetFlag()
    }

    fun markBoneEdited() {
        if (!hasAnyCustomOffsetState.value) {
            hasAnyCustomOffsetState.value = true
        }
    }

    fun refreshAnyCustomOffsetFlag() {
        hasAnyCustomOffsetState.value =
            abs(headNodState.floatValue) > 0.05f ||
            abs(torsoTiltState.floatValue) > 0.05f ||
            abs(rightArmState.floatValue) > 0.05f ||
            abs(rightForearmState.floatValue) > 0.05f ||
            abs(rightHandState.floatValue) > 0.05f ||
            abs(leftArmState.floatValue) > 0.05f ||
            abs(leftForearmState.floatValue) > 0.05f ||
            abs(leftHandState.floatValue) > 0.05f ||
            abs(rightLegState.floatValue) > 0.05f ||
            abs(rightKneeState.floatValue) > 0.05f ||
            abs(leftLegState.floatValue) > 0.05f ||
            abs(leftKneeState.floatValue) > 0.05f
    }

    fun snapshotOffsets(): PoseKeyframeOffsets = PoseKeyframeOffsets(
        headNodOffset = headNodState.floatValue,
        torsoTiltOffset = torsoTiltState.floatValue,
        leftArmOffset = leftArmState.floatValue,
        leftForearmOffset = leftForearmState.floatValue,
        leftHandOffset = leftHandState.floatValue,
        rightArmOffset = rightArmState.floatValue,
        rightForearmOffset = rightForearmState.floatValue,
        rightHandOffset = rightHandState.floatValue,
        leftLegOffset = leftLegState.floatValue,
        leftKneeOffset = leftKneeState.floatValue,
        rightLegOffset = rightLegState.floatValue,
        rightKneeOffset = rightKneeState.floatValue
    )

    /**
     * Read ONLY inside [EditorCanvas]'s Canvas DrawScope for zero-recomposition live preview.
     */
    fun readActivePreview(): StageGesturePreview? {
        if (!isActiveState.value) return null
        val clipId = targetClipIdState.value ?: return null
        return StageGesturePreview(
            ikClipId = clipId,
            ikPoseOffsets = snapshotOffsets()
        )
    }
}

/**
 * Non-blocking inline FK Bone Pose dock for [EditorScreen].
 *
 * Uses the exact same compact 12-bone single-row slider algorithm as Character Maker's Pose Test,
 * enhanced with animation workflow controls:
 * - Frame Stepper (`◀ F1 ▶`) so animators can pose keyframe-to-keyframe without closing the dock
 * - Auto-Key toggle (Option A: ON by default — releasing any slider auto-saves a keyframe with Undo)
 * - Manual `+ Key` button (Option B: always available to stamp hold poses or commit when Auto-Key is OFF)
 * - `Mirror` (L <-> R symmetric swap) and `Zero All`
 */
@Composable
fun BonePoseInlineDock(
    characterName: String,
    currentFrame: Int,
    maxFrames: Int,
    hasKeyframeAtCurrentFrame: Boolean,
    autoKeyEnabled: Boolean,
    boneState: EditorBonePoseState,
    onToggleAutoKey: () -> Unit,
    onStepFrame: (delta: Int) -> Unit,
    onCommitPose: (PoseKeyframeOffsets) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestAutoKey by rememberUpdatedState(autoKeyEnabled)
    val latestOnCommit by rememberUpdatedState(onCommitPose)

    val commitOrMarkPending = remember(boneState) {
        {
            boneState.refreshAnyCustomOffsetFlag()
            if (latestAutoKey) {
                boneState.hasPendingChangesState.value = false
                latestOnCommit(boneState.snapshotOffsets())
            } else {
                boneState.hasPendingChangesState.value = true
            }
        }
    }

    val onScrubChanged = remember(boneState) {
        { active: Boolean ->
            boneState.isScrubbingState.value = active
            if (active) {
                boneState.markBoneEdited()
            } else {
                boneState.refreshAnyCustomOffsetFlag()
            }
        }
    }

    val hasPending = boneState.hasPendingChangesState.value
    val hasActivePose = boneState.hasAnyCustomOffsetState.value

    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.45f)),
        modifier = modifier.testTag("editor_bone_pose_dock")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Row 1: Title + Character + Frame Stepper (◀ F1 ▶) + Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = AmberKeyframe,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Bone Pose",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "• $characterName",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Compact Frame Stepper: ◀ F1 ▶
                    Surface(
                        color = StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (hasKeyframeAtCurrentFrame) AmberKeyframe.copy(alpha = 0.7f) else StudioBorderSubtle
                        ),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clickable(enabled = currentFrame > 0) { onStepFrame(-1) }
                                    .testTag("bone_pose_prev_frame_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = "Previous frame",
                                    tint = if (currentFrame > 0) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = "F${currentFrame + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (hasKeyframeAtCurrentFrame) AmberKeyframe else ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clickable(enabled = currentFrame < (maxFrames - 1).coerceAtLeast(0)) { onStepFrame(1) }
                                    .testTag("bone_pose_next_frame_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Next frame",
                                    tint = if (currentFrame < (maxFrames - 1).coerceAtLeast(0)) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.4f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Done button (commits pending changes if any, then closes dock)
                    Surface(
                        onClick = {
                            if (boneState.hasPendingChangesState.value) {
                                boneState.hasPendingChangesState.value = false
                                latestOnCommit(boneState.snapshotOffsets())
                            }
                            onDone()
                        },
                        color = ElectricCyan,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("bone_pose_done_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioObsidian,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Row 2: Option A + Option B Keyframe Controls (Auto-Key toggle, + Key stamp, Mirror, Zero All)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Option A: Auto-Key Toggle Pill (ON by default)
                Surface(
                    onClick = onToggleAutoKey,
                    color = if (autoKeyEnabled) EmeraldLayer.copy(alpha = 0.18f) else StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (autoKeyEnabled) EmeraldLayer else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .height(27.dp)
                        .testTag("bone_pose_auto_key_toggle")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (autoKeyEnabled) Icons.Rounded.AutoMode else Icons.Rounded.MotionPhotosOff,
                            contentDescription = "Toggle Auto-Key on slider release",
                            tint = if (autoKeyEnabled) EmeraldLayer else StudioTextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (autoKeyEnabled) "Auto-Key ON" else "Auto-Key OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (autoKeyEnabled) EmeraldLayer else StudioTextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // Option B: Explicit "+ Key" Stamp Button (always available for manual stamp & hold frames)
                Surface(
                    onClick = {
                        boneState.hasPendingChangesState.value = false
                        latestOnCommit(boneState.snapshotOffsets())
                    },
                    color = when {
                        hasPending -> AmberKeyframe
                        else -> AmberKeyframe.copy(alpha = 0.20f)
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AmberKeyframe),
                    modifier = Modifier
                        .height(27.dp)
                        .testTag("bone_pose_stamp_key_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Stamp Bone Pose Keyframe",
                            tint = if (hasPending) StudioObsidian else AmberKeyframe,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (hasPending) "+ Key*" else "+ Key",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasPending) StudioObsidian else AmberKeyframe,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                // Mirror Left <-> Right limbs
                Surface(
                    onClick = {
                        val mirrored = IkRigSolver.mirrorPoseOffsets(boneState.snapshotOffsets())
                        boneState.applyOffsets(mirrored, markPending = !latestAutoKey)
                        if (latestAutoKey) {
                            latestOnCommit(mirrored)
                        }
                    },
                    color = StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier
                        .height(27.dp)
                        .testTag("bone_pose_mirror_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flip,
                            contentDescription = "Mirror left and right pose",
                            tint = ElectricCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Mirror",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                // Zero All 12 bones
                Surface(
                    onClick = {
                        val zero = PoseKeyframeOffsets()
                        boneState.applyOffsets(zero, markPending = !latestAutoKey)
                        if (latestAutoKey) {
                            latestOnCommit(zero)
                        }
                    },
                    color = if (hasActivePose) CoralPlayhead.copy(alpha = 0.14f) else StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (hasActivePose) CoralPlayhead.copy(alpha = 0.65f) else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .height(27.dp)
                        .testTag("bone_pose_zero_all_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset all bone angles to zero",
                            tint = if (hasActivePose) CoralPlayhead else StudioTextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Zero All",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasActivePose) CoralPlayhead else StudioTextSecondary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Compact 5-Card 12-Bone FK Slider List (identical zero-recomposition algorithm as Pose Test!)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // 1. HEAD & SPINE
                PoseGroupCard(title = "HEAD & SPINE", dotColor = EmeraldLayer, compact = true) {
                    BonePoseSliderBlock(
                        label = "Head",
                        valueState = boneState.headNodState,
                        minValue = -45f,
                        maxValue = 45f,
                        testTag = "editor_bone_head",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "Torso",
                        valueState = boneState.torsoTiltState,
                        minValue = -35f,
                        maxValue = 35f,
                        testTag = "editor_bone_torso",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                }

                // 2. RIGHT ARM CHAIN (PARENT -> CHILD)
                PoseGroupCard(title = "RIGHT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer, compact = true) {
                    BonePoseSliderBlock(
                        label = "R_UpperArm",
                        valueState = boneState.rightArmState,
                        minValue = -165f,
                        maxValue = 165f,
                        testTag = "editor_bone_r_upper_arm",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "R_LowerArm",
                        valueState = boneState.rightForearmState,
                        minValue = -150f,
                        maxValue = 150f,
                        testTag = "editor_bone_r_lower_arm",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "R_Hand",
                        valueState = boneState.rightHandState,
                        minValue = -90f,
                        maxValue = 90f,
                        testTag = "editor_bone_r_hand",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                }

                // 3. LEFT ARM CHAIN (PARENT -> CHILD)
                PoseGroupCard(title = "LEFT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer, compact = true) {
                    BonePoseSliderBlock(
                        label = "L_UpperArm",
                        valueState = boneState.leftArmState,
                        minValue = -165f,
                        maxValue = 165f,
                        testTag = "editor_bone_l_upper_arm",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "L_LowerArm",
                        valueState = boneState.leftForearmState,
                        minValue = -150f,
                        maxValue = 150f,
                        testTag = "editor_bone_l_lower_arm",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "L_Hand",
                        valueState = boneState.leftHandState,
                        minValue = -90f,
                        maxValue = 90f,
                        testTag = "editor_bone_l_hand",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                }

                // 4. RIGHT LEG CHAIN
                PoseGroupCard(title = "RIGHT LEG CHAIN", dotColor = EmeraldLayer, compact = true) {
                    BonePoseSliderBlock(
                        label = "R_UpperLeg",
                        valueState = boneState.rightLegState,
                        minValue = -120f,
                        maxValue = 120f,
                        testTag = "editor_bone_r_upper_leg",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "R_LowerLeg",
                        valueState = boneState.rightKneeState,
                        minValue = -135f,
                        maxValue = 135f,
                        testTag = "editor_bone_r_lower_leg",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                }

                // 5. LEFT LEG CHAIN
                PoseGroupCard(title = "LEFT LEG CHAIN", dotColor = EmeraldLayer, compact = true) {
                    BonePoseSliderBlock(
                        label = "L_UpperLeg",
                        valueState = boneState.leftLegState,
                        minValue = -120f,
                        maxValue = 120f,
                        testTag = "editor_bone_l_upper_leg",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                    BonePoseSliderBlock(
                        label = "L_LowerLeg",
                        valueState = boneState.leftKneeState,
                        minValue = -135f,
                        maxValue = 135f,
                        testTag = "editor_bone_l_lower_leg",
                        onScrubbingChanged = onScrubChanged,
                        onAfterReset = commitOrMarkPending
                    )
                }
            }
        }
    }
}
