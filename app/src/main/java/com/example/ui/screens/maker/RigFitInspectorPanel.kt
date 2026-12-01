package com.example.ui.screens.maker

import androidx.compose.foundation.BorderStroke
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

/**
 * Live Rig Fit, Concentric Ball-Joint, Joint Seam Auto-Patch & 8-Layer Order Inspector Dialog.
 * Every slider and toggle updates the character's [RigFitConfig] in real time and persists into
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
                        text = "Live ball-joint overlap, Auto-Patch seams & 8-layer Z-order",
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
                    .heightIn(max = 460.dp),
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
                            label = { Text(schema.displayName, style = MaterialTheme.typography.labelSmall) },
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
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Joint Seam Toggles
                        Surface(
                            color = StudioCharcoal,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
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

                        RigFitSliderRow("Neck Y", fit.neckY, -45f..45f, "px") { onUpdateRigFit(fit.copy(neckY = it)) }
                        RigFitSliderRow("Joint Overlap", fit.overlap, -30f..35f, "px") { onUpdateRigFit(fit.copy(overlap = it)) }
                        RigFitSliderRow("Shoulder X", fit.shoulderX, -35f..35f, "px") { onUpdateRigFit(fit.copy(shoulderX = it)) }
                        RigFitSliderRow("Shoulder Y", fit.shoulderY, -35f..35f, "px") { onUpdateRigFit(fit.copy(shoulderY = it)) }
                        RigFitSliderRow("Hip X", fit.hipX, -30f..30f, "px") { onUpdateRigFit(fit.copy(hipX = it)) }
                        RigFitSliderRow("Hip Y", fit.hipY, -35f..35f, "px") { onUpdateRigFit(fit.copy(hipY = it)) }
                        HorizontalDivider(color = StudioBorderSubtle)
                        RigFitSliderRow("Eye Y", fit.eyeY, -45f..45f, "px") { onUpdateRigFit(fit.copy(eyeY = it)) }
                        RigFitSliderRow("Eye Gap", fit.eyeGap, -25f..25f, "px") { onUpdateRigFit(fit.copy(eyeGap = it)) }
                        RigFitSliderRow("Mouth Y", fit.mouthY, -45f..45f, "px") { onUpdateRigFit(fit.copy(mouthY = it)) }
                        RigFitSliderRow("Face Scale", fit.faceSc, 55f..165f, "%") { onUpdateRigFit(fit.copy(faceSc = it)) }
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
