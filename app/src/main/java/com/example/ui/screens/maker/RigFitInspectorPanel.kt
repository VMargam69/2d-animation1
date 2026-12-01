package com.example.ui.screens.maker

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ConcentricBallJointMath
import com.example.model.AtlasSchemaType
import com.example.model.RigFitConfig
import com.example.ui.theme.*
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

/**
 * Non-blocking inline dock for Rig Fit & Concentric Ball-Joints.
 * Sits cleanly below (portrait) or beside (tablet) the live-animating Preview so every slider,
 * preset, joint seam toggle, and layer reorder is immediately visible on the character.
 */
@Composable
fun RigFitInlineDock(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    showJointGuides: Boolean,
    onToggleJointGuides: (Boolean) -> Unit,
    onUpdateRigFit: (RigFitConfig) -> Unit,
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
                        onClick = { onUpdateRigFit(RigFitConfig()) },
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
    modifier: Modifier = Modifier
) {
    val fit = rigFit.sanitized()
    val currentLayers = fit.layerOrder ?: RigFitConfig.CANONICAL_LAYERS
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Joint Fit, 1 = 8-Layer Order

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact single-row Tabs + Schema Switcher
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
                label = "Layers (8)",
                selected = selectedTab == 1,
                accent = VioletLayer,
                testTag = "rig_fit_tab_layers",
                onClick = { selectedTab = 1 }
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

        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1-Tap Presets + Joint Seam Pills in compact horizontal rows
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

                // Compact Concentric Seam Toggle Pills (no tall 48dp switches!)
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
                Surface(
                    color = StudioPanel,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Torso & Concentric Sockets",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberKeyframe,
                            fontWeight = FontWeight.Bold
                        )
                        RigFitSliderRow("Joint Overlap", fit.overlap, -30f..35f, "px") { onUpdateRigFit(fit.copy(overlap = it)) }
                        RigFitSliderRow("Neck Y", fit.neckY, -45f..45f, "px") { onUpdateRigFit(fit.copy(neckY = it)) }
                        RigFitSliderRow("Shoulder X", fit.shoulderX, -35f..35f, "px") { onUpdateRigFit(fit.copy(shoulderX = it)) }
                        RigFitSliderRow("Shoulder Y", fit.shoulderY, -35f..35f, "px") { onUpdateRigFit(fit.copy(shoulderY = it)) }
                        RigFitSliderRow("Hip X", fit.hipX, -30f..30f, "px") { onUpdateRigFit(fit.copy(hipX = it)) }
                        RigFitSliderRow("Hip Y", fit.hipY, -35f..35f, "px") { onUpdateRigFit(fit.copy(hipY = it)) }
                    }
                }

                // Face Alignment Card
                Surface(
                    color = StudioPanel,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Face Alignment",
                            style = MaterialTheme.typography.labelSmall,
                            color = PinkLayer,
                            fontWeight = FontWeight.Bold
                        )
                        RigFitSliderRow("Eye Y", fit.eyeY, -45f..45f, "px") { onUpdateRigFit(fit.copy(eyeY = it)) }
                        RigFitSliderRow("Eye Gap", fit.eyeGap, -25f..25f, "px") { onUpdateRigFit(fit.copy(eyeGap = it)) }
                        RigFitSliderRow("Mouth Y", fit.mouthY, -45f..45f, "px") { onUpdateRigFit(fit.copy(mouthY = it)) }
                        RigFitSliderRow("Face Scale", fit.faceSc, 55f..165f, "%") { onUpdateRigFit(fit.copy(faceSc = it)) }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f, fill = true)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Back -> Front Z-Order",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary
                    )
                    Surface(
                        onClick = { onUpdateRigFit(fit.copy(layerOrder = null)) },
                        color = ElectricCyanDim,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .height(25.dp)
                            .testTag("rig_fit_layer_auto_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Text("Auto 5-Angle", color = ElectricCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                currentLayers.forEachIndexed { idx, layerName ->
                    Surface(
                        color = StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, StudioBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. $layerName",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                        .size(30.dp)
                                        .testTag("layer_back_$layerName")
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, "Move $layerName back", tint = ElectricCyan, modifier = Modifier.size(15.dp))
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
                                        .size(30.dp)
                                        .testTag("layer_front_$layerName")
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, "Move $layerName front", tint = EmeraldLayer, modifier = Modifier.size(15.dp))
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

@Composable
private fun RigFitSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
            maxLines = 1,
            modifier = Modifier.width(76.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = ElectricCyan
            ),
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
        )
        Text(
            text = "${value.roundToInt()}$unit",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricCyan,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.width(38.dp)
        )
    }
}
