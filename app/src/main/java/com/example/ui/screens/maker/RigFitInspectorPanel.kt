package com.example.ui.screens.maker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
 * Non-blocking, zero-recomposition inline dock for Rig Fit, Concentric Ball-Joints,
 * Live Bone Pose Tester & 8-Layer Z-Order.
 * Mutates [liveRigState] directly on drag so dragging ANY slider never recomposes CharacterMakerScreen
 * or redraws AtlasWorkspaceCanvas — locked 60fps butter-smooth editing!
 */
@Composable
fun RigFitInlineDock(
    liveRigState: LiveRigPreviewState,
    schemaType: AtlasSchemaType,
    onCommitRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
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
                    val showJointGuides = liveRigState.showJointGuidesState.value
                    Surface(
                        onClick = { liveRigState.showJointGuidesState.value = !showJointGuides },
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
                            val reset = RigFitConfig()
                            liveRigState.applyRigFit(reset)
                            liveRigState.resetPoseTest()
                            onCommitRigFit(reset)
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
                        onClick = {
                            onCommitRigFit(liveRigState.snapshotRigFit())
                            onClose()
                        },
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
                liveRigState = liveRigState,
                schemaType = schemaType,
                onCommitRigFit = onCommitRigFit,
                onSelectSchema = onSelectSchema,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

/**
 * Legacy modal wrapper preserved for compatibility; CharacterMakerScreen uses [RigFitInlineDock].
 */
@Composable
fun RigFitInspectorDialog(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    onUpdateRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    onDismiss: () -> Unit
) {
    val dialogState = remember { LiveRigPreviewState(initialRigFit = rigFit) }
    LaunchedEffect(rigFit) { dialogState.applyRigFit(rigFit) }

    AlertDialog(
        onDismissRequest = {
            onUpdateRigFit(dialogState.snapshotRigFit())
            onDismiss()
        },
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
                    onClick = {
                        val reset = RigFitConfig()
                        dialogState.applyRigFit(reset)
                        onUpdateRigFit(reset)
                    },
                    modifier = Modifier.testTag("rig_fit_reset_btn")
                ) {
                    Text("Reset", color = CoralPlayhead, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        text = {
            RigFitInspectorBody(
                liveRigState = dialogState,
                schemaType = schemaType,
                onCommitRigFit = onUpdateRigFit,
                onSelectSchema = onSelectSchema,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onUpdateRigFit(dialogState.snapshotRigFit())
                    onDismiss()
                },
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
    liveRigState: LiveRigPreviewState,
    schemaType: AtlasSchemaType,
    onCommitRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Joints & Face, 1 = Pose Test, 2 = Layers (8)

    DisposableEffect(liveRigState, selectedTab) {
        liveRigState.isPoseTestTabActiveState.value = (selectedTab == 1)
        onDispose {
            liveRigState.isPoseTestTabActiveState.value = false
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact single-row Sub-Tabs + Schema Switcher (derivedStateOf isolates active dot)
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
            PoseTestTabPill(
                liveRigState = liveRigState,
                selected = selectedTab == 1,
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
            0 -> JointsAndFaceSubTab(
                liveRigState = liveRigState,
                onCommitRigFit = onCommitRigFit,
                modifier = Modifier
                    .weight(1f, fill = true)
                    .fillMaxWidth()
            )

            1 -> PoseTestSubTab(
                liveRigState = liveRigState,
                modifier = Modifier
                    .weight(1f, fill = true)
                    .fillMaxWidth()
            )

            else -> LayersOrderSubTab(
                liveRigState = liveRigState,
                onCommitRigFit = onCommitRigFit,
                modifier = Modifier
                    .weight(1f, fill = true)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PoseTestTabPill(
    liveRigState: LiveRigPreviewState,
    selected: Boolean,
    onClick: () -> Unit
) {
    // O(1) cached boolean read — NEVER re-evaluates on every bone slider move & NEVER changes pill width!
    val hasActive = liveRigState.hasActivePoseTestState.value
    Surface(
        onClick = onClick,
        color = if (selected) AmberKeyframe.copy(alpha = 0.22f) else StudioPanel,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            when {
                selected -> AmberKeyframe
                hasActive -> AmberKeyframe.copy(alpha = 0.65f)
                else -> StudioBorderSubtle
            }
        ),
        modifier = Modifier
            .height(26.dp)
            .testTag("rig_fit_tab_pose_test")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = "Pose Test",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected || hasActive) AmberKeyframe else StudioTextSecondary,
                fontWeight = if (selected || hasActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 5.dp, y = 2.dp)
                    .size(4.5.dp)
                    .graphicsLayer { alpha = if (hasActive) 1f else 0f }
                    .clip(CircleShape)
                    .background(AmberKeyframe)
            )
        }
    }
}

@Composable
private fun JointsAndFaceSubTab(
    liveRigState: LiveRigPreviewState,
    onCommitRigFit: (RigFitConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val commitNow = remember(liveRigState, onCommitRigFit) {
        { onCommitRigFit(liveRigState.snapshotRigFit()) }
    }
    val onScrubChanged = remember(liveRigState) {
        { active: Boolean -> liveRigState.isScrubbingState.value = active }
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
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
                        val next = preset.config.copy(layerOrder = liveRigState.layerOrderState.value)
                        liveRigState.applyRigFit(next)
                        onCommitRigFit(next)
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

        // Compact Concentric Seam Toggle Pills (isolated reader so dragging sliders below doesn't recompose these!)
        SeamTogglePillsRow(
            liveRigState = liveRigState,
            onCommitRigFit = onCommitRigFit
        )

        // Body & Socket Alignment Card
        PoseGroupCard(
            title = "TORSO & CONCENTRIC SOCKETS",
            dotColor = ElectricCyan
        ) {
            RigFitSlimSliderRow(
                label = "Joint Overlap",
                valueState = liveRigState.overlapState,
                minValue = -35f,
                maxValue = 35f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Neck Y",
                valueState = liveRigState.neckYState,
                minValue = -45f,
                maxValue = 45f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Shoulder X",
                valueState = liveRigState.shoulderXState,
                minValue = -35f,
                maxValue = 35f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Shoulder Y",
                valueState = liveRigState.shoulderYState,
                minValue = -35f,
                maxValue = 35f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Hip X",
                valueState = liveRigState.hipXState,
                minValue = -30f,
                maxValue = 30f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Hip Y",
                valueState = liveRigState.hipYState,
                minValue = -35f,
                maxValue = 35f,
                defaultValue = 0f,
                unit = "px",
                accent = ElectricCyan,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
        }

        // Face Alignment Card
        PoseGroupCard(
            title = "FACE ALIGNMENT",
            dotColor = PinkLayer
        ) {
            RigFitSlimSliderRow(
                label = "Eye Y",
                valueState = liveRigState.eyeYState,
                minValue = -45f,
                maxValue = 45f,
                defaultValue = 0f,
                unit = "px",
                accent = PinkLayer,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Eye Gap",
                valueState = liveRigState.eyeGapState,
                minValue = -25f,
                maxValue = 25f,
                defaultValue = 0f,
                unit = "px",
                accent = PinkLayer,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Mouth Y",
                valueState = liveRigState.mouthYState,
                minValue = -45f,
                maxValue = 45f,
                defaultValue = 0f,
                unit = "px",
                accent = PinkLayer,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
            RigFitSlimSliderRow(
                label = "Face Scale",
                valueState = liveRigState.faceScState,
                minValue = 40f,
                maxValue = 160f,
                defaultValue = 100f,
                unit = "%",
                accent = PinkLayer,
                onScrubbingChanged = onScrubChanged,
                onValueChangeFinished = commitNow
            )
        }
    }
}

@Composable
private fun SeamTogglePillsRow(
    liveRigState: LiveRigPreviewState,
    onCommitRigFit: (RigFitConfig) -> Unit
) {
    val tuckBehind = liveRigState.tuckBehindState.value
    val autoPatch = liveRigState.autoPatchState.value
    val armsOverTorso = liveRigState.armsOverTorsoState.value

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RigFitCompactTogglePill(
            label = "Tuck Behind",
            checked = tuckBehind,
            accent = ElectricCyan,
            testTag = "rig_fit_tuck_behind",
            onToggle = {
                liveRigState.tuckBehindState.value = !tuckBehind
                onCommitRigFit(liveRigState.snapshotRigFit())
            }
        )
        RigFitCompactTogglePill(
            label = "Auto-Patch",
            checked = autoPatch,
            accent = EmeraldLayer,
            testTag = "rig_fit_auto_patch",
            onToggle = {
                liveRigState.autoPatchState.value = !autoPatch
                onCommitRigFit(liveRigState.snapshotRigFit())
            }
        )
        RigFitCompactTogglePill(
            label = "Arms Over Torso",
            checked = armsOverTorso,
            accent = AmberKeyframe,
            testTag = "rig_fit_arms_over_torso",
            onToggle = {
                liveRigState.armsOverTorsoState.value = !armsOverTorso
                onCommitRigFit(liveRigState.snapshotRigFit())
            }
        )
    }
}

@Composable
private fun PoseTestSubTab(
    liveRigState: LiveRigPreviewState,
    modifier: Modifier = Modifier
) {
    val onScrubChanged = remember(liveRigState) {
        { active: Boolean ->
            liveRigState.isScrubbingState.value = active
            if (active) {
                liveRigState.markBoneEdited()
            } else {
                liveRigState.refreshActivePoseTestFlag()
            }
        }
    }
    val onBoneReset = remember(liveRigState) {
        { liveRigState.refreshActivePoseTestFlag() }
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PoseTestHeaderBar(liveRigState = liveRigState)

        // 1. HEAD & SPINE
        PoseGroupCard(title = "HEAD & SPINE", dotColor = EmeraldLayer, compact = true) {
            BonePoseSliderBlock(
                label = "Head",
                valueState = liveRigState.headNodState,
                minValue = -45f,
                maxValue = 45f,
                testTag = "pose_bone_head",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "Torso",
                valueState = liveRigState.torsoTiltState,
                minValue = -35f,
                maxValue = 35f,
                testTag = "pose_bone_torso",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
        }

        // 2. RIGHT ARM CHAIN (PARENT -> CHILD)
        PoseGroupCard(title = "RIGHT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer, compact = true) {
            BonePoseSliderBlock(
                label = "R_UpperArm",
                valueState = liveRigState.rightArmState,
                minValue = -165f,
                maxValue = 165f,
                testTag = "pose_bone_r_upper_arm",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "R_LowerArm",
                valueState = liveRigState.rightForearmState,
                minValue = -150f,
                maxValue = 150f,
                testTag = "pose_bone_r_lower_arm",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "R_Hand",
                valueState = liveRigState.rightHandDegState,
                minValue = -90f,
                maxValue = 90f,
                testTag = "pose_bone_r_hand",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
        }

        // 3. LEFT ARM CHAIN (PARENT -> CHILD)
        PoseGroupCard(title = "LEFT ARM CHAIN (PARENT → CHILD)", dotColor = EmeraldLayer, compact = true) {
            BonePoseSliderBlock(
                label = "L_UpperArm",
                valueState = liveRigState.leftArmState,
                minValue = -165f,
                maxValue = 165f,
                testTag = "pose_bone_l_upper_arm",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "L_LowerArm",
                valueState = liveRigState.leftForearmState,
                minValue = -150f,
                maxValue = 150f,
                testTag = "pose_bone_l_lower_arm",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "L_Hand",
                valueState = liveRigState.leftHandDegState,
                minValue = -90f,
                maxValue = 90f,
                testTag = "pose_bone_l_hand",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
        }

        // 4. RIGHT LEG CHAIN
        PoseGroupCard(title = "RIGHT LEG CHAIN", dotColor = EmeraldLayer, compact = true) {
            BonePoseSliderBlock(
                label = "R_UpperLeg",
                valueState = liveRigState.rightLegState,
                minValue = -120f,
                maxValue = 120f,
                testTag = "pose_bone_r_upper_leg",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "R_LowerLeg",
                valueState = liveRigState.rightKneeState,
                minValue = -135f,
                maxValue = 135f,
                testTag = "pose_bone_r_lower_leg",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
        }

        // 5. LEFT LEG CHAIN
        PoseGroupCard(title = "LEFT LEG CHAIN", dotColor = EmeraldLayer, compact = true) {
            BonePoseSliderBlock(
                label = "L_UpperLeg",
                valueState = liveRigState.leftLegState,
                minValue = -120f,
                maxValue = 120f,
                testTag = "pose_bone_l_upper_leg",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
            BonePoseSliderBlock(
                label = "L_LowerLeg",
                valueState = liveRigState.leftKneeState,
                minValue = -135f,
                maxValue = 135f,
                testTag = "pose_bone_l_lower_leg",
                onScrubbingChanged = onScrubChanged,
                onAfterReset = onBoneReset
            )
        }
    }
}

@Composable
private fun PoseTestHeaderBar(liveRigState: LiveRigPreviewState) {
    val hasActivePoseTest = liveRigState.hasActivePoseTestState.value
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
            onClick = { liveRigState.resetPoseTest() },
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
}

@Composable
private fun LayersOrderSubTab(
    liveRigState: LiveRigPreviewState,
    onCommitRigFit: (RigFitConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val customOrder = liveRigState.layerOrderState.value
    val currentLayers = customOrder?.takeIf { it.size == RigFitConfig.CANONICAL_LAYERS.size }
        ?: RigFitConfig.CANONICAL_LAYERS

    fun applyLayerOrder(nextOrder: List<String>?) {
        liveRigState.layerOrderState.value = nextOrder
        onCommitRigFit(liveRigState.snapshotRigFit())
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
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
                    customOrder == null
                } else {
                    customOrder == preset.order
                }
                Surface(
                    onClick = { applyLayerOrder(preset.order) },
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
                text = if (customOrder == null) "Mode: Auto 5-Angle Depth (tap arrows to customize)" else "Custom Z-Order: #1 Back → #8 Front",
                style = MaterialTheme.typography.labelSmall,
                color = if (customOrder == null) EmeraldLayer else VioletLayer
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
                                applyLayerOrder(reordered)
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
                                applyLayerOrder(
                                    ConcentricBallJointMath.reorderLayer(
                                        currentLayers, layerName, moveForward = false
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
                                applyLayerOrder(
                                    ConcentricBallJointMath.reorderLayer(
                                        currentLayers, layerName, moveForward = true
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
                                applyLayerOrder(reordered)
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

@Composable
internal fun PoseGroupCard(
    title: String,
    dotColor: Color,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = Color(0xFF111827),
        shape = RoundedCornerShape(if (compact) 9.dp else 10.dp),
        border = BorderStroke(1.dp, Color(0xFF222E42)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 5.dp else 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (compact) 9.5.sp else 10.sp,
                        letterSpacing = 0.6.sp
                    ),
                    color = Color(0xFF8B99B0),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .size(if (compact) 5.5.dp else 6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            content()
        }
    }
}

@Composable
internal fun BonePoseSliderBlock(
    label: String,
    valueState: MutableFloatState,
    minValue: Float,
    maxValue: Float,
    testTag: String,
    onScrubbingChanged: (Boolean) -> Unit,
    onAfterReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(78.dp)
        )
        StudioSlimSlider(
            valueState = valueState,
            minValue = minValue,
            maxValue = maxValue,
            defaultValue = 0f,
            accentColor = AmberKeyframe,
            sliderHeight = 30.dp,
            compactVisuals = true,
            onScrubbingChanged = onScrubbingChanged,
            onValueChangeFinished = onAfterReset,
            modifier = Modifier.weight(1f)
        )
        IsolatedValueBadge(
            valueState = valueState,
            defaultValue = 0f,
            unit = "°",
            accent = AmberKeyframe,
            fixedWidthDp = 46,
            testTag = "${testTag}_reset",
            onReset = {
                valueState.floatValue = 0f
                onAfterReset()
            }
        )
    }
}

@Composable
private fun RigFitSlimSliderRow(
    label: String,
    valueState: MutableFloatState,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    unit: String,
    accent: Color,
    onScrubbingChanged: (Boolean) -> Unit,
    onValueChangeFinished: () -> Unit
) {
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
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(82.dp)
        )
        StudioSlimSlider(
            valueState = valueState,
            minValue = minValue,
            maxValue = maxValue,
            defaultValue = defaultValue,
            accentColor = accent,
            onScrubbingChanged = onScrubbingChanged,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.weight(1f)
        )
        IsolatedValueBadge(
            valueState = valueState,
            defaultValue = defaultValue,
            unit = unit,
            accent = accent,
            fixedWidthDp = 48,
            onReset = {
                valueState.floatValue = defaultValue
                onValueChangeFinished()
            }
        )
    }
}

/**
 * Fixed-width isolated value pill badge:
 * - Outer pill has a strictly FIXED width so digit changes (`0°` -> `-18°` -> `165°`) NEVER re-measure parent Rows!
 * - Inner numeric [IsolatedIntText] is its own recomposition scope using tabular numerals (`tnum`),
 *   so dragging NEVER recomposes the outer Surface or allocates BorderStroke objects!
 */
@Composable
internal fun IsolatedValueBadge(
    valueState: FloatState,
    defaultValue: Float,
    unit: String,
    accent: Color,
    fixedWidthDp: Int,
    testTag: String? = null,
    onReset: () -> Unit
) {
    val defaultRounded = defaultValue.roundToInt()
    val isModified by remember(valueState, defaultRounded) {
        derivedStateOf { abs(valueState.floatValue.roundToInt() - defaultRounded) >= 1 }
    }
    Surface(
        color = Color(0xFF0A0F18),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(
            1.dp,
            if (isModified) accent.copy(alpha = 0.65f) else Color(0xFF1E293B)
        ),
        modifier = Modifier
            .width(fixedWidthDp.dp)
            .graphicsLayer()
            .clickable(onClick = onReset)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        IsolatedIntText(
            valueState = valueState,
            unit = unit,
            textColor = if (isModified || unit == "°") accent else StudioTextSecondary
        )
    }
}

@Composable
private fun IsolatedIntText(
    valueState: FloatState,
    unit: String,
    textColor: Color
) {
    val intVal by remember(valueState) { derivedStateOf { valueState.floatValue.roundToInt() } }
    Text(
        text = "$intVal$unit",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = textColor,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

/**
 * Hardware-isolated 120Hz zero-recomposition studio slider:
 * - Reads [valueState] strictly inside an isolated `graphicsLayer()` Canvas DrawScope ->
 *   ZERO recompositions and ZERO parent RenderNode dirtying!
 * - Instant Thumb-Grab Detection: touching on or near the thumb locks horizontal IMMEDIATELY on DOWN
 *   with zero touchSlop deadzone, zero thumb jump, and zero verticalScroll hijacking!
 * - Touching away from the thumb on the track still allows effortless vertical scrolling through bone cards,
 *   or instant tap-to-seek on clean taps!
 * - Fluid continuous float motion with ZERO magnetic zero-crossing hitch.
 */
@Composable
internal fun StudioSlimSlider(
    valueState: MutableFloatState,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    accentColor: Color,
    sliderHeight: Dp = 36.dp,
    compactVisuals: Boolean = false,
    onScrubbingChanged: ((Boolean) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val currentOnScrub by rememberUpdatedState(onScrubbingChanged)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val span = (maxValue - minValue).coerceAtLeast(0.001f)
    val padDp = if (compactVisuals) 8.dp else 9.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(sliderHeight)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(valueState, minValue, maxValue, compactVisuals) {
                val touchSlop = viewConfiguration.touchSlop
                val padPx = padDp.toPx()
                val thumbHitRadiusPx = 30.dp.toPx()

                fun xToSmoothValue(xPx: Float): Float {
                    val usable = (widthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
                    val f = ((xPx - padPx) / usable).coerceIn(0f, 1f)
                    val raw = minValue + f * span
                    return ((raw * 10f).roundToInt() * 0.1f).coerceIn(minValue, maxValue)
                }

                fun valueToX(v: Float): Float {
                    val usable = (widthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
                    val f = ((v - minValue) / span).coerceIn(0f, 1f)
                    return padPx + f * usable
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downX = down.position.x
                    val downY = down.position.y
                    val thumbXAtDown = valueToX(valueState.floatValue)
                    val touchedThumb = abs(downX - thumbXAtDown) <= thumbHitRadiusPx

                    var lockedHorizontal = touchedThumb
                    var grabOffsetPx = if (touchedThumb) (downX - thumbXAtDown) else 0f
                    var cancelledForVerticalScroll = false

                    if (touchedThumb) {
                        // Instant thumb lock: zero deadzone, zero jump, parent verticalScroll cannot steal it!
                        down.consume()
                        currentOnScrub?.invoke(true)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                if (!lockedHorizontal && !cancelledForVerticalScroll) {
                                    // Clean tap on track -> instant seek
                                    val tapVal = xToSmoothValue(downX)
                                    if (tapVal != valueState.floatValue) {
                                        valueState.floatValue = tapVal
                                    }
                                    currentOnFinished?.invoke()
                                } else if (lockedHorizontal) {
                                    currentOnFinished?.invoke()
                                }
                                break
                            }

                            val dx = change.position.x - downX
                            val dy = change.position.y - downY

                            if (!lockedHorizontal) {
                                if (abs(dy) > touchSlop * 0.7f && abs(dy) > abs(dx) * 1.15f) {
                                    cancelledForVerticalScroll = true
                                    break
                                }
                                if (abs(dx) >= touchSlop * 0.35f) {
                                    lockedHorizontal = true
                                    grabOffsetPx = 0f
                                    currentOnScrub?.invoke(true)
                                }
                            }

                            if (lockedHorizontal) {
                                change.consume()
                                val targetX = change.position.x - grabOffsetPx
                                val nextVal = xToSmoothValue(targetX)
                                if (nextVal != valueState.floatValue) {
                                    valueState.floatValue = nextVal
                                }
                            }
                        }
                    } finally {
                        if (lockedHorizontal) {
                            currentOnScrub?.invoke(false)
                        }
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
        ) {
            val clamped = valueState.floatValue.coerceIn(minValue, maxValue)
            val frac = ((clamped - minValue) / span).coerceIn(0f, 1f)
            val zeroFrac = ((defaultValue.coerceIn(minValue, maxValue) - minValue) / span).coerceIn(0f, 1f)

            val pad = padDp.toPx()
            val trackH = (if (compactVisuals) 3.5.dp else 4.dp).toPx()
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
                    color = accentColor.copy(alpha = 0.78f),
                    topLeft = Offset(segLeft, trackTop),
                    size = Size(segW, trackH),
                    cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
                )
            }

            // Subtle center/zero tick notch
            if (zeroFrac in 0.05f..0.95f) {
                drawCircle(
                    color = Color(0xFF475569),
                    radius = (if (compactVisuals) 1.8.dp else 2.dp).toPx(),
                    center = Offset(zeroX, centerY)
                )
            }

            // Soft thumb glow halo
            drawCircle(
                color = accentColor.copy(alpha = 0.24f),
                radius = (if (compactVisuals) 9.dp else 10.5.dp).toPx(),
                center = Offset(thumbX, centerY)
            )
            // Outer crisp dark border
            drawCircle(
                color = Color(0xFF0A0F18),
                radius = (if (compactVisuals) 6.8.dp else 7.8.dp).toPx(),
                center = Offset(thumbX, centerY)
            )
            // Vibrant thumb core
            drawCircle(
                color = accentColor,
                radius = (if (compactVisuals) 5.6.dp else 6.5.dp).toPx(),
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
