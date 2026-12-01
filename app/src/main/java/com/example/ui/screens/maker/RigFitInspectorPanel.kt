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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
 * Live Rig Fit, Concentric Ball-Joint, Joint Seam Auto-Patch & 8-Layer Order Inspector Dialog.
 * Every slider, 1-tap preset, and toggle updates [RigFitConfig] in real time and persists into
 * `.fcchar.json`, project JSON, and exported PNG `fcMeta` chunks.
 */
@Composable
fun RigFitInspectorDialog(
    rigFit: RigFitConfig,
    schemaType: AtlasSchemaType,
    onUpdateRigFit: (RigFitConfig) -> Unit,
    onSelectSchema: (AtlasSchemaType) -> Unit,
    onDismiss: () -> Unit
) {
    val fit = rigFit.sanitized()
    val currentLayers = fit.layerOrder ?: RigFitConfig.CANONICAL_LAYERS
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Joint Fit, 1 = 8-Layer Order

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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Schema Selector (30-Slot Official FC vs 36-Slot Dual-Side Studio Pro)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AtlasSchemaType.entries.forEach { schema ->
                        val active = schema == schemaType
                        FilterChip(
                            selected = active,
                            onClick = { onSelectSchema(schema) },
                            label = { Text(schema.displayName, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rig_schema_${schema.id}")
                        )
                    }
                }

                // Tab Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("Joint Fit & Face") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rig_fit_tab_sliders")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Layer Order (8)") },
                        leadingIcon = { Icon(Icons.Rounded.Layers, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rig_fit_tab_layers")
                    )
                }

                if (selectedTab == 0) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 1-Tap Studio Fit Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            STUDIO_FIT_PRESETS.forEach { preset ->
                                Surface(
                                    onClick = {
                                        onUpdateRigFit(preset.config.copy(layerOrder = fit.layerOrder))
                                    },
                                    color = StudioCharcoal,
                                    shape = RoundedCornerShape(9.dp),
                                    border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("rig_fit_preset_${preset.id}")
                                ) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldLayer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        // Joint Seam Toggles Card
                        Surface(
                            color = StudioCharcoal,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Concentric Joint Seam Lock",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                RigFitSwitchRow(
                                    label = "Tuck Behind (Lower behind Upper)",
                                    checked = fit.tuckBehind,
                                    testTag = "rig_fit_tuck_behind",
                                    onCheckedChange = { onUpdateRigFit(fit.copy(tuckBehind = it)) }
                                )
                                RigFitSwitchRow(
                                    label = "Auto-Patch Joint Seams",
                                    checked = fit.autoPatch,
                                    testTag = "rig_fit_auto_patch",
                                    onCheckedChange = { onUpdateRigFit(fit.copy(autoPatch = it)) }
                                )
                                RigFitSwitchRow(
                                    label = "Arms Over Torso",
                                    checked = fit.armsOverTorso,
                                    testTag = "rig_fit_arms_over_torso",
                                    onCheckedChange = { onUpdateRigFit(fit.copy(armsOverTorso = it)) }
                                )
                            }
                        }

                        // Body & Socket Alignment Card
                        Surface(
                            color = StudioCharcoal,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Torso & Limb Sockets",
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
                            color = StudioCharcoal,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Back -> Front Draw Order",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextSecondary
                            )
                            TextButton(
                                onClick = { onUpdateRigFit(fit.copy(layerOrder = null)) },
                                modifier = Modifier.testTag("rig_fit_layer_auto_btn")
                            ) {
                                Text("Use Auto 5-Angle", color = ElectricCyan, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        currentLayers.forEachIndexed { idx, layerName ->
                            Surface(
                                color = StudioCharcoal,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, StudioBorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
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
                                                .size(34.dp)
                                                .testTag("layer_back_$layerName")
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, "Move $layerName back", tint = ElectricCyan, modifier = Modifier.size(16.dp))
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
                                                .size(34.dp)
                                                .testTag("layer_front_$layerName")
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, "Move $layerName front", tint = EmeraldLayer, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
private fun RigFitSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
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
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            Text(
                text = "${value.roundToInt()}$unit",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = ElectricCyan
            ),
            modifier = Modifier.height(30.dp)
        )
    }
}
