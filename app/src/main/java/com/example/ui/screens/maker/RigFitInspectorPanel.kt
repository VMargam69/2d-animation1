package com.example.ui.screens.maker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ConcentricBallJointMath
import com.example.model.AtlasSchemaType
import com.example.model.PoseKeyframeOffsets
import com.example.model.RigFitConfig
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.roundToInt

private data class RigFitPresetItem(
    val id: String,
    val label: String,
    val config: RigFitConfig
)

private val STUDIO_FIT_PRESETS = listOf(
    RigFitPresetItem("standard", "Standard", RigFitConfig()),
    RigFitPresetItem(
        "seamless",
        "Seamless Pro",
        RigFitConfig(overlap = 8f, tuckBehind = true, autoPatch = true, neckY = 2f)
    ),
    RigFitPresetItem(
        "anime",
        "Anime Hero",
        RigFitConfig(overlap = 5f, shoulderX = -2f, hipX = -1f, faceSc = 104f, autoPatch = true, tuckBehind = true)
    ),
    RigFitPresetItem(
        "chibi",
        "Chibi Cute",
        RigFitConfig(neckY = 6f, overlap = 12f, eyeY = 3f, faceSc = 118f, autoPatch = true, tuckBehind = true)
    )
)

private data class LayerPresetItem(
    val id: String,
    val label: String,
    val order: List<String>?
)

private val LAYER_ORDER_PRESETS = listOf(
    LayerPresetItem("auto", "Auto 5-Angle", null),
    LayerPresetItem(
        "arms_front",
        "Arms Front",
        listOf("L_Leg", "R_Leg", "Neck", "Torso", "BodyAcc", "Head", "L_Arm", "R_Arm")
    ),
    LayerPresetItem(
        "classic",
        "Classic Front",
        listOf("L_Leg", "R_Leg", "L_Arm", "R_Arm", "Neck", "Torso", "BodyAcc", "Head")
    ),
    LayerPresetItem(
        "back",
        "Back View",
        listOf("Head", "L_Leg", "R_Leg", "L_Arm", "R_Arm", "Neck", "Torso", "BodyAcc")
    )
)

private fun layerFriendlyName(layerId: String): String = when (layerId) {
    "L_Leg" -> "Left Leg"
    "R_Leg" -> "Right Leg"
    "L_Arm" -> "Left Arm"
    "R_Arm" -> "Right Arm"
    "Torso" -> "Torso / Body"
    "BodyAcc" -> "Jacket / Scarf"
    "Neck" -> "Neck"
    "Head" -> "Head & Hair"
    else -> layerId
}

private fun layerAccentColor(layerId: String): Color = when (layerId) {
    "Head" -> PinkLayer
    "Neck" -> Color(0xFF2DD4BF)
    "Torso" -> ElectricCyan
    "BodyAcc" -> OrangeLayer
    "L_Arm" -> Color(0xFF38BDF8)
    "R_Arm" -> AmberKeyframe
    "L_Leg" -> VioletLayer
    "R_Leg" -> EmeraldLayer
    else -> ElectricCyan
}

/**
 * Non-blocking inline dock for Rig Fit, Concentric Ball-Joints, Live Bone Pose Tester & 8-Layer Z-Order.
 * Sits cleanly below (portrait) or beside (tablet) the live-animating Preview so every slider,
 * bone rotation, preset, joint seam toggle, and layer reorder is immediately visible on the character.
 */
@Composable
fun RigFitInlineDock(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    showJointGuides: Boolean,
    onToggleJointGuides: (Boolean) -> Unit,
    onUpdateRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    poseTestOffsets: PoseKeyframeOffsets = PoseKeyframeOffsets(),
    leftHandTestDeg: Float = 0f,
    rightHandTestDeg: Float = 0f,
    onUpdatePoseTest: (PoseKeyframeOffsets, Float, Float) -> Unit = { _, _, _ -> },
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.55f)),
        modifier = modifier.testTag("rig_fit_inline_dock")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Compact Header Row: Title + Joint Guides toggle + Reset + Done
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
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = AmberKeyframe,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Rig Fit & Joints",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Live Joint Guides overlay toggle on Preview
                    Surface(
                        onClick = { onToggleJointGuides(!showJointGuides) },
                        color = if (showJointGuides) ElectricCyanDim else StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (showJointGuides) ElectricCyan else StudioBorderSubtle),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("rig_fit_joint_guides_toggle")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RadioButtonChecked,
                                contentDescription = "Toggle concentric joint guides",
                                tint = if (showJointGuides) ElectricCyan else StudioTextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Guides",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (showJointGuides) ElectricCyan else StudioTextSecondary,
                                fontWeight = if (showJointGuides) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            onUpdateRigFit(RigFitConfig())
                            onUpdatePoseTest(PoseKeyframeOffsets(), 0f, 0f)
                        },
                        color = CoralPlayhead.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CoralPlayhead.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("rig_fit_reset_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 7.dp)
                        ) {
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralPlayhead,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        onClick = onClose,
                        color = ElectricCyan,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("rig_fit_done_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 9.dp)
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

            RigFitInspectorBody(
                rigFit = rigFit,
                schemaType = schemaType,
                onUpdateRigFit = onUpdateRigFit,
                onSelectSchema = onSelectSchema,
                poseTestOffsets = poseTestOffsets,
                leftHandTestDeg = leftHandTestDeg,
                rightHandTestDeg = rightHandTestDeg,
                onUpdatePoseTest = onUpdatePoseTest,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

/**
 * Legacy modal wrapper preserved for compatibility; CharacterMakerScreen uses [RigFitInlineDock]
 * so users can watch Live Preview update without any dialog covering the character.
 */
@Composable
fun RigFitInspectorDialog(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    onUpdateRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rig Fit & Concentric Joints",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Ball-joint overlap, Auto-Patch seams & 8-layer Z-order",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }
                TextButton(
                    onClick = { onUpdateRigFit(RigFitConfig()) },
                    modifier = Modifier.testTag("rig_fit_reset_btn")
                ) {
                    Text("Reset", color = CoralPlayhead, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        text = {
            RigFitInspectorBody(
                rigFit = rigFit,
                schemaType = schemaType,
                onUpdateRigFit = onUpdateRigFit,
                onSelectSchema = onSelectSchema,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                modifier = Modifier.testTag("rig_fit_done_btn")
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun RigFitInspectorBody(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    onUpdateRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    poseTestOffsets: PoseKeyframeOffsets = PoseKeyframeOffsets(),
    leftHandTestDeg: Float = 0f,
    rightHandTestDeg: Float = 0f,
    onUpdatePoseTest: (PoseKeyframeOffsets, Float, Float) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val fit = rigFit.sanitized()
    val currentLayers = fit.layerOrder ?: RigFitConfig.CANONICAL_LAYERS
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Joints & Face, 1 = Pose Test, 2 = Layers (8)
    val hasActivePoseTest = poseTestOffsets.hasCustomOffsets || leftHandTestDeg != 0f || rightHandTestDeg != 0f

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact single-row Sub-Tabs + Schema Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactDockTabPill(
                label = "Joints & Face",
                selected = selectedTab == 0,
                accent = ElectricCyan,
                testTag = "rig_fit_tab_sliders",
                onClick = { selectedTab = 0 }
            )
            CompactDockTabPill(
                label = if (hasActivePoseTest) "Pose Test •" else "Pose Test",
                selected = selectedTab == 1,
                accent = AmberKeyframe,
                testTag = "rig_fit_tab_pose_test",
                onClick = { selectedTab = 1 }
            )
            CompactDockTabPill(
                label = "Layers (8)",
                selected = selectedTab == 2,
                accent = VioletLayer,
                testTag = "rig_fit_tab_layers",
                onClick = { selectedTab = 2 }
            )

            Spacer(Modifier.width(2.dp))

            AtlasSchemaType.entries.forEach { schema ->
                val active = schema == schemaType
                val shortName = if (schema == AtlasSchemaType.STUDIO_V1_36) "36-Slot" else "30-Slot"
                CompactDockTabPill(
                    label = shortName,
                    selected = active,
                    accent = EmeraldLayer,
                    testTag = "rig_schema_${schema.id}",
                    onClick = { onSelectSchema(schema) }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 1-Tap Presets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        STUDIO_FIT_PRESETS.forEach { preset ->
                            Surface(
                                onClick = {
                                    onUpdateRigFit(preset.config.copy(layerOrder = fit.layerOrder))
                                },
                                color = StudioPanel,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.48f)),
                                modifier = Modifier
                                    .height(26.dp)
                                    .testTag("rig_fit_preset_${preset.id}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldLayer,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Compact Concentric Seam Toggle Pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RigFitCompactTogglePill(
                            label = "Tuck Behind",
                            checked = fit.tuckBehind,
                            accent = ElectricCyan,
                            testTag = "rig_fit_tuck_behind",
                            onToggle = { onUpdateRigFit(fit.copy(tuckBehind = !fit.tuckBehind)) }
                        )
                        RigFitCompactTogglePill(
                            label = "Auto-Patch",
                            checked = fit.autoPatch,
                            accent = EmeraldLayer,
                            testTag = "rig_fit_auto_patch",
                            onToggle = { onUpdateRigFit(fit.copy(autoPatch = !fit.autoPatch)) }
                        )
                        RigFitCompactTogglePill(
                            label = "Arms Over Torso",
                            checked = fit.armsOverTorso,
                            accent = AmberKeyframe,
                            testTag = "rig_fit_arms_over_torso",
                            onToggle = { onUpdateRigFit(fit.copy(armsOverTorso = !fit.armsOverTorso)) }
                        )
                    }

                    // Body & Socket Alignment Card
                    PoseGroupCard(
                        title = "TORSO & CONCENTRIC SOCKETS",
                        dotColor = ElectricCyan
                    ) {
                        RigFitSlimSliderRow("Joint Overlap", fit.overlap, -30f..35f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(overlap = it))
                        }
                        RigFitSlimSliderRow("Neck Y", fit.neckY, -45f..45f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(neckY = it))
                        }
                        RigFitSlimSliderRow("Shoulder X", fit.shoulderX, -35f..35f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(shoulderX = it))
                        }
                        RigFitSlimSliderRow("Shoulder Y", fit.shoulderY, -35f..35f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(shoulderY = it))
                        }
                        RigFitSlimSliderRow("Hip X", fit.hipX, -30f..30f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(hipX = it))
                        }
                        RigFitSlimSliderRow("Hip Y", fit.hipY, -35f..35f, 0f, "px", ElectricCyan) {
                            onUpdateRigFit(fit.copy(hipY = it))
                        }
                    }

                    // Face Alignment Card
                    PoseGroupCard(
                        title = "FACE ALIGNMENT",
                        dotColor = PinkLayer
                    ) {
                        RigFitSlimSliderRow("Eye Y", fit.eyeY, -45f..45f, 0f, "px", PinkLayer) {
                            onUpdateRigFit(fit.copy(eyeY = it))
                        }
                        RigFitSlimSliderRow("Eye Gap", fit.eyeGap, -25f..25f, 0f, "px", PinkLayer) {
                            onUpdateRigFit(fit.copy(eyeGap = it))
                        }
                        RigFitSlimSliderRow("Mouth Y", fit.mouthY, -45f..45f, 0f, "px", PinkLayer) {
                            onUpdateRigFit(fit.copy(mouthY = it))
                        }
                        RigFitSlimSliderRow("Face Scale", fit.faceSc, 55f..165f, 100f, "%", PinkLayer) {
                            onUpdateRigFit(fit.copy(faceSc = it))
                        }
                    }
                }
            }

            1 -> {
                // Live Bone Pose Tester — matches studio dark cards with green dots, slim tracks, amber thumbs & 0° boxes
                Column(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Drag any bone • Tap ° badge to reset",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary
                        )
                        Surface(
                            onClick = { onUpdatePoseTest(PoseKeyframeOffsets(), 0f, 0f) },
                            color = if (hasActivePoseTest) AmberKeyframe.copy(alpha = 0.20f) else StudioPanel,
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(1.dp, if (hasActivePoseTest) AmberKeyframe else StudioBorderSubtle),
                            modifier = Modifier
                                .height(25.dp)
                                .testTag("pose_test_zero_all_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = "Zero all bone angles",
                                    tint = if (hasActivePoseTest) AmberKeyframe else StudioTextMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Zero All",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasActivePoseTest) AmberKeyframe else StudioTextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // 1. HEAD & SPINE
                    PoseGroupCard(title = "HEAD & SPINE", dotColor = EmeraldLayer) {
                        BonePoseSliderBlock(
                            label = "Head",
                            valueDeg = poseTestOffsets.headNodOffset,
                            range = -45f..45f,
                            testTag = "pose_bone_head"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(headNodOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "Torso",
                            valueDeg = poseTestOffsets.torsoTiltOffset,
                            range = -35f..35f,
                            testTag = "pose_bone_torso"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(torsoTiltOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                    }

                    // 2. RIGHT ARM CHAIN (PARENT -> CHILD)
                    PoseGroupCard(title = "RIGHT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer) {
                        BonePoseSliderBlock(
                            label = "R_UpperArm",
                            valueDeg = poseTestOffsets.rightArmOffset,
                            range = -165f..165f,
                            testTag = "pose_bone_r_upper_arm"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(rightArmOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "R_LowerArm",
                            valueDeg = poseTestOffsets.rightForearmOffset,
                            range = -150f..150f,
                            testTag = "pose_bone_r_lower_arm"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(rightForearmOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "R_Hand",
                            valueDeg = rightHandTestDeg,
                            range = -90f..90f,
                            testTag = "pose_bone_r_hand"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets, leftHandTestDeg, deg)
                        }
                    }

                    // 3. LEFT ARM CHAIN (PARENT -> CHILD)
                    PoseGroupCard(title = "LEFT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer) {
                        BonePoseSliderBlock(
                            label = "L_UpperArm",
                            valueDeg = poseTestOffsets.leftArmOffset,
                            range = -165f..165f,
                            testTag = "pose_bone_l_upper_arm"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(leftArmOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "L_LowerArm",
                            valueDeg = poseTestOffsets.leftForearmOffset,
                            range = -150f..150f,
                            testTag = "pose_bone_l_lower_arm"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(leftForearmOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "L_Hand",
                            valueDeg = leftHandTestDeg,
                            range = -90f..90f,
                            testTag = "pose_bone_l_hand"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets, deg, rightHandTestDeg)
                        }
                    }

                    // 4. RIGHT LEG CHAIN
                    PoseGroupCard(title = "RIGHT LEG CHAIN", dotColor = EmeraldLayer) {
                        BonePoseSliderBlock(
                            label = "R_UpperLeg",
                            valueDeg = poseTestOffsets.rightLegOffset,
                            range = -120f..120f,
                            testTag = "pose_bone_r_upper_leg"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(rightLegOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "R_LowerLeg",
                            valueDeg = poseTestOffsets.rightKneeOffset,
                            range = -135f..135f,
                            testTag = "pose_bone_r_lower_leg"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(rightKneeOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                    }

                    // 5. LEFT LEG CHAIN
                    PoseGroupCard(title = "LEFT LEG CHAIN", dotColor = EmeraldLayer) {
                        BonePoseSliderBlock(
                            label = "L_UpperLeg",
                            valueDeg = poseTestOffsets.leftLegOffset,
                            range = -120f..120f,
                            testTag = "pose_bone_l_upper_leg"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(leftLegOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                        BonePoseSliderBlock(
                            label = "L_LowerLeg",
                            valueDeg = poseTestOffsets.leftKneeOffset,
                            range = -135f..135f,
                            testTag = "pose_bone_l_lower_leg"
                        ) { deg ->
                            onUpdatePoseTest(poseTestOffsets.copy(leftKneeOffset = deg), leftHandTestDeg, rightHandTestDeg)
                        }
                    }
                }
            }

            else -> {
                // Improved 8-Layer Depth Stack with 1-tap presets, color-coded badges, and Top/Up/Down/Bottom controls
                Column(
                    modifier = Modifier
                        .weight(1f, fill = true)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // 1-Tap Layer Order Presets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LAYER_ORDER_PRESETS.forEach { preset ->
                            val isSelected = if (preset.order == null) {
                                fit.layerOrder == null
                            } else {
                                fit.layerOrder == preset.order
                            }
                            Surface(
                                onClick = { onUpdateRigFit(fit.copy(layerOrder = preset.order)) },
                                color = if (isSelected) ElectricCyanDim else StudioPanel,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (isSelected) ElectricCyan else StudioBorderSubtle),
                                modifier = Modifier
                                    .height(26.dp)
                                    .testTag(if (preset.id == "auto") "rig_fit_layer_auto_btn" else "rig_fit_layer_preset_${preset.id}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = preset.label,
                                        color = if (isSelected) ElectricCyan else StudioTextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (fit.layerOrder == null) "Mode: Auto 5-Angle Depth (tap arrows to customize)" else "Custom Z-Order: #1 Back → #8 Front",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (fit.layerOrder == null) EmeraldLayer else VioletLayer
                        )
                    }

                    currentLayers.forEachIndexed { idx, layerName ->
                        val accent = layerAccentColor(layerName)
                        val rankTag = when (idx) {
                            0 -> "BACK"
                            currentLayers.lastIndex -> "FRONT"
                            else -> "#${idx + 1}"
                        }
                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Surface(
                                    color = accent.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(5.dp)
                                ) {
                                    Text(
                                        text = rankTag,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = accent,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = layerFriendlyName(layerName),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioTextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val reordered = currentLayers.toMutableList().apply {
                                                removeAt(idx)
                                                add(0, layerName)
                                            }
                                            onUpdateRigFit(fit.copy(layerOrder = reordered))
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("layer_to_back_$layerName")
                                    ) {
                                        Icon(
                                            Icons.Rounded.VerticalAlignTop,
                                            contentDescription = "Send $layerName to back",
                                            tint = if (idx > 0) StudioTextSecondary else StudioTextMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            onUpdateRigFit(
                                                fit.copy(
                                                    layerOrder = ConcentricBallJointMath.reorderLayer(
                                                        currentLayers, layerName, moveForward = false
                                                    )
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("layer_back_$layerName")
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowUpward,
                                            contentDescription = "Move $layerName back",
                                            tint = if (idx > 0) ElectricCyan else StudioTextMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = idx < currentLayers.lastIndex,
                                        onClick = {
                                            onUpdateRigFit(
                                                fit.copy(
                                                    layerOrder = ConcentricBallJointMath.reorderLayer(
                                                        currentLayers, layerName, moveForward = true
                                                    )
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("layer_front_$layerName")
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowDownward,
                                            contentDescription = "Move $layerName front",
                                            tint = if (idx < currentLayers.lastIndex) EmeraldLayer else StudioTextMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = idx < currentLayers.lastIndex,
                                        onClick = {
                                            val reordered = currentLayers.toMutableList().apply {
                                                removeAt(idx)
                                                add(layerName)
                                            }
                                            onUpdateRigFit(fit.copy(layerOrder = reordered))
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("layer_to_front_$layerName")
                                    ) {
                                        Icon(
                                            Icons.Rounded.VerticalAlignBottom,
                                            contentDescription = "Bring $layerName to front",
                                            tint = if (idx < currentLayers.lastIndex) AmberKeyframe else StudioTextMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PoseGroupCard(
    title: String,
    dotColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = Color(0xFF111827),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF222E42)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp
                    ),
                    color = Color(0xFF8B99B0),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            content()
        }
    }
}

@Composable
private fun BonePoseSliderBlock(
    label: String,
    valueDeg: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    val isNonZero = abs(valueDeg) >= 0.5f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = StudioTextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Surface(
                color = Color(0xFF0A0F18),
                shape = RoundedCornerShape(5.dp),
                border = BorderStroke(
                    1.dp,
                    if (isNonZero) AmberKeyframe.copy(alpha = 0.65f) else Color(0xFF1E293B)
                ),
                modifier = Modifier
                    .clickable { onValueChange(0f) }
                    .testTag("${testTag}_reset")
            ) {
                Text(
                    text = "${valueDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberKeyframe,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .widthIn(min = 38.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        StudioSlimSlider(
            value = valueDeg,
            range = range,
            defaultValue = 0f,
            accentColor = AmberKeyframe,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RigFitSlimSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    unit: String,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    val isModified = abs(value - defaultValue) >= 0.5f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
            maxLines = 1,
            modifier = Modifier.width(74.dp)
        )
        StudioSlimSlider(
            value = value,
            range = range,
            defaultValue = defaultValue,
            accentColor = accent,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f)
        )
        Surface(
            color = Color(0xFF0A0F18),
            shape = RoundedCornerShape(5.dp),
            border = BorderStroke(
                1.dp,
                if (isModified) accent.copy(alpha = 0.65f) else Color(0xFF1E293B)
            ),
            modifier = Modifier.clickable { onValueChange(defaultValue) }
        ) {
            Text(
                text = "${value.roundToInt()}$unit",
                style = MaterialTheme.typography.labelSmall,
                color = if (isModified) accent else StudioTextSecondary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .width(42.dp)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Custom sleek zero-bloat studio slider:
 * - Thin 4.dp dark slate rail with subtle center-anchored active highlight
 * - Glowing circular 14.dp thumb (matching Screenshot 1 aesthetic)
 * - Instant tap-to-seek + buttery horizontal drag with zero M3 chunky track overhang
 */
@Composable
private fun StudioSlimSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val span = (range.endInclusive - range.start).coerceAtLeast(0.001f)
    val clamped = value.coerceIn(range.start, range.endInclusive)
    val frac = ((clamped - range.start) / span).coerceIn(0f, 1f)
    val zeroFrac = ((defaultValue.coerceIn(range.start, range.endInclusive) - range.start) / span).coerceIn(0f, 1f)

    var widthPx by remember { mutableIntStateOf(1) }
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(range)
    var dragValue by remember { mutableFloatStateOf(clamped) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(clamped, isDragging) {
        if (!isDragging) dragValue = clamped
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(range) {
                detectTapGestures { offset ->
                    val padPx = 8.dp.toPx()
                    val usable = (widthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
                    val f = ((offset.x - padPx) / usable).coerceIn(0f, 1f)
                    val next = currentRange.start + f * (currentRange.endInclusive - currentRange.start)
                    currentOnChange(next.roundToInt().toFloat().coerceIn(currentRange.start, currentRange.endInclusive))
                }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        dragValue = clamped
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val padPx = 8.dp.toPx()
                        val usable = (widthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
                        val deltaVal = (dragAmount / usable) * (currentRange.endInclusive - currentRange.start)
                        dragValue = (dragValue + deltaVal).coerceIn(currentRange.start, currentRange.endInclusive)
                        currentOnChange(dragValue.roundToInt().toFloat().coerceIn(currentRange.start, currentRange.endInclusive))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 8.dp.toPx()
            val trackH = 4.dp.toPx()
            val trackTop = (size.height - trackH) * 0.5f
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val thumbX = pad + frac * usableW
            val zeroX = pad + zeroFrac * usableW
            val centerY = size.height * 0.5f

            // Base dark track
            drawRoundRect(
                color = Color(0xFF1F2A3C),
                topLeft = Offset(pad, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            )

            // Active fill segment (between zero/default and current thumb)
            val segLeft = minOf(zeroX, thumbX)
            val segW = abs(thumbX - zeroX)
            if (segW > 1f) {
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.72f),
                    topLeft = Offset(segLeft, trackTop),
                    size = Size(segW, trackH),
                    cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
                )
            }

            // Subtle center/zero tick notch
            if (zeroFrac in 0.05f..0.95f) {
                drawCircle(
                    color = Color(0xFF475569),
                    radius = 2.dp.toPx(),
                    center = Offset(zeroX, centerY)
                )
            }

            // Soft thumb glow halo
            drawCircle(
                color = accentColor.copy(alpha = 0.22f),
                radius = 9.5.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            // Outer crisp dark border
            drawCircle(
                color = Color(0xFF0A0F18),
                radius = 7.2.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            // Vibrant thumb core
            drawCircle(
                color = accentColor,
                radius = 6.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
private fun CompactDockTabPill(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) accent.copy(alpha = 0.22f) else StudioPanel,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) accent else StudioBorderSubtle),
        modifier = Modifier
            .height(26.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) accent else StudioTextSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RigFitCompactTogglePill(
    label: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        color = if (checked) accent.copy(alpha = 0.20f) else StudioPanel,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (checked) accent else StudioBorderSubtle),
        modifier = Modifier
            .height(28.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = label,
                tint = if (checked) accent else StudioTextMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (checked) accent else StudioTextSecondary,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
