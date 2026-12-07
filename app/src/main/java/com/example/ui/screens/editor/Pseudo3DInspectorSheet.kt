package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.UniversalKeyframeEngine
import com.example.model.Pseudo3DConfig
import com.example.model.Pseudo3DPreset
import com.example.model.TimelineClip
import com.example.model.UniversalKeyframeTrack
import com.example.ui.components.StudioProSlider
import com.example.ui.components.StudioProSliderMath
import com.example.ui.components.StudioProTrackSlider
import com.example.ui.theme.*
import kotlin.math.roundToInt

private const val PATH_PSEUDO3D_YAW = "pseudo3d.headYawDeg"
private const val PATH_PSEUDO3D_PITCH = "pseudo3d.headPitchDeg"
private const val PATH_PSEUDO3D_BODY_TURN = "pseudo3d.bodyTurnDeg"

/**
 * CapCut-style 2.5D Live2D Character Depth Inspector.
 * Supports 1-tap studio presets, 8 depth/rig sliders, amber timeline keyframe diamonds for
 * Head Turn (Yaw), Head Tilt (Pitch), and Body Turn, plus Auto-Drive & 5-Angle Auto-Turn toggles.
 */
@Composable
fun Pseudo3DInspectorDialog(
    clip: TimelineClip,
    universalTracks: List<UniversalKeyframeTrack>,
    currentFrame: Int,
    onConfigChange: (Pseudo3DConfig) -> Unit,
    onToggleKeyframe: (propertyPath: String, currentValue: Float) -> Unit,
    onUpsertKeyframeCoalesced: (propertyPath: String, newValue: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val cfg = clip.pseudo3D

    // Evaluate live interpolated values at currentFrame so scrubbed keyframed poses appear accurately
    val snapshot = remember(universalTracks, currentFrame) {
        UniversalKeyframeEngine.evaluateAllTracks(universalTracks, currentFrame)
    }

    val liveYaw = snapshot.get(clip.id, PATH_PSEUDO3D_YAW)?.floatValue ?: cfg.headYawDeg
    val livePitch = snapshot.get(clip.id, PATH_PSEUDO3D_PITCH)?.floatValue ?: cfg.headPitchDeg
    val liveBodyTurn = snapshot.get(clip.id, PATH_PSEUDO3D_BODY_TURN)?.floatValue ?: cfg.bodyTurnDeg

    fun hasKeyAtCurrentFrame(path: String): Boolean = universalTracks.any { track ->
        track.targetId.equals(clip.id, ignoreCase = true) &&
            track.propertyPath.equals(path, ignoreCase = true) &&
            track.keyframes.any { it.frame == currentFrame }
    }

    val hasYawKey = hasKeyAtCurrentFrame(PATH_PSEUDO3D_YAW)
    val hasPitchKey = hasKeyAtCurrentFrame(PATH_PSEUDO3D_PITCH)
    val hasBodyTurnKey = hasKeyAtCurrentFrame(PATH_PSEUDO3D_BODY_TURN)

    fun activeBase(current: Pseudo3DConfig): Pseudo3DConfig =
        if (current.enabled) {
            current
        } else {
            Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO).copy(
                headYawDeg = current.headYawDeg,
                headPitchDeg = current.headPitchDeg,
                bodyTurnDeg = current.bodyTurnDeg,
                bodyLeanDeg = current.bodyLeanDeg
            )
        }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = StudioCharcoal,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag("pseudo3d_inspector_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ElectricCyan.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewInAr,
                            contentDescription = "2.5D Live2D Depth",
                            tint = ElectricCyan,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "2.5D Live2D Depth",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary
                        )
                        Text(
                            text = "5-angle parallax, depth shading & cel rim light (F${currentFrame + 1})",
                            fontSize = 11.sp,
                            color = StudioTextSecondary
                        )
                    }
                    TextButton(
                        onClick = { onConfigChange(Pseudo3DConfig()) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pseudo3d_reset_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset 2.5D",
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", color = StudioTextSecondary, fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle)

                // Preset Chips Row
                Text(
                    text = "Studio Presets",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = StudioTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Pseudo3DPreset.entries) { preset ->
                        val selected = if (preset == Pseudo3DPreset.OFF) {
                            !cfg.enabled
                        } else {
                            cfg.enabled && cfg.preset == preset
                        }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = if (preset == Pseudo3DPreset.OFF) {
                                    Pseudo3DConfig()
                                } else {
                                    Pseudo3DConfig.fromPreset(preset).copy(
                                        headYawDeg = cfg.headYawDeg,
                                        headPitchDeg = cfg.headPitchDeg,
                                        bodyTurnDeg = cfg.bodyTurnDeg,
                                        bodyLeanDeg = cfg.bodyLeanDeg,
                                        autoDriveFromAnimation = cfg.autoDriveFromAnimation,
                                        autoAngleSwap = cfg.autoAngleSwap
                                    )
                                }
                                onConfigChange(next)
                            },
                            label = {
                                Text(
                                    text = preset.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioPanel,
                                labelColor = StudioTextSecondary,
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ElectricCyan
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = StudioBorder,
                                selectedBorderColor = ElectricCyan
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pseudo3d_preset_${preset.name.lowercase()}")
                        )
                    }
                }

                // Keyframeable Rig Angles Section
                Surface(
                    color = StudioCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Head & Body Angle (Tap Diamond to Keyframe)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberKeyframe
                        )

                        Pseudo3DKeyframeSliderRow(
                            label = "Head Turn (Yaw)",
                            valueText = "${liveYaw.roundToInt()}°",
                            value = liveYaw,
                            valueRange = -45f..45f,
                            isKeyframed = hasYawKey,
                            sliderTestTag = "pseudo3d_yaw_slider",
                            keyframeBtnTestTag = "pseudo3d_keyframe_yaw_btn",
                            keyframeContentDescription = "Toggle Head Turn keyframe",
                            onToggleKeyframe = {
                                if (!cfg.enabled) {
                                    onConfigChange(activeBase(cfg).copy(headYawDeg = liveYaw))
                                }
                                onToggleKeyframe(PATH_PSEUDO3D_YAW, liveYaw)
                            },
                            onValueChange = { v ->
                                val next = activeBase(cfg).copy(headYawDeg = v)
                                onConfigChange(next)
                                if (hasYawKey) {
                                    onUpsertKeyframeCoalesced(PATH_PSEUDO3D_YAW, v)
                                }
                            }
                        )

                        Pseudo3DKeyframeSliderRow(
                            label = "Head Tilt (Pitch)",
                            valueText = "${livePitch.roundToInt()}°",
                            value = livePitch,
                            valueRange = -30f..30f,
                            isKeyframed = hasPitchKey,
                            sliderTestTag = "pseudo3d_pitch_slider",
                            keyframeBtnTestTag = "pseudo3d_keyframe_pitch_btn",
                            keyframeContentDescription = "Toggle Head Tilt keyframe",
                            onToggleKeyframe = {
                                if (!cfg.enabled) {
                                    onConfigChange(activeBase(cfg).copy(headPitchDeg = livePitch))
                                }
                                onToggleKeyframe(PATH_PSEUDO3D_PITCH, livePitch)
                            },
                            onValueChange = { v ->
                                val next = activeBase(cfg).copy(headPitchDeg = v)
                                onConfigChange(next)
                                if (hasPitchKey) {
                                    onUpsertKeyframeCoalesced(PATH_PSEUDO3D_PITCH, v)
                                }
                            }
                        )

                        Pseudo3DKeyframeSliderRow(
                            label = "Body Turn",
                            valueText = "${liveBodyTurn.roundToInt()}°",
                            value = liveBodyTurn,
                            valueRange = -35f..35f,
                            isKeyframed = hasBodyTurnKey,
                            sliderTestTag = "pseudo3d_body_turn_slider",
                            keyframeBtnTestTag = "pseudo3d_keyframe_body_turn_btn",
                            keyframeContentDescription = "Toggle Body Turn keyframe",
                            onToggleKeyframe = {
                                if (!cfg.enabled) {
                                    onConfigChange(activeBase(cfg).copy(bodyTurnDeg = liveBodyTurn))
                                }
                                onToggleKeyframe(PATH_PSEUDO3D_BODY_TURN, liveBodyTurn)
                            },
                            onValueChange = { v ->
                                val next = activeBase(cfg).copy(bodyTurnDeg = v)
                                onConfigChange(next)
                                if (hasBodyTurnKey) {
                                    onUpsertKeyframeCoalesced(PATH_PSEUDO3D_BODY_TURN, v)
                                }
                            }
                        )
                    }
                }

                // Secondary Motion & Lighting Section
                Surface(
                    color = StudioCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Depth, Life & Cel Rim Lighting",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ElectricCyan
                        )

                        Pseudo3DCompactSlider(
                            label = "Breathing",
                            valueText = "${(cfg.breathingAmount * 100f).roundToInt()}%",
                            value = cfg.breathingAmount,
                            valueRange = 0f..1f,
                            testTag = "pseudo3d_breathing_slider",
                            onValueChange = { v ->
                                onConfigChange(activeBase(cfg).copy(breathingAmount = v))
                            }
                        )

                        Pseudo3DCompactSlider(
                            label = "Hair Sway",
                            valueText = "${(cfg.secondarySwayAmount * 100f).roundToInt()}%",
                            value = cfg.secondarySwayAmount,
                            valueRange = 0f..1f,
                            testTag = "pseudo3d_hair_sway_slider",
                            onValueChange = { v ->
                                onConfigChange(activeBase(cfg).copy(secondarySwayAmount = v))
                            }
                        )

                        Pseudo3DCompactSlider(
                            label = "Depth Shadow",
                            valueText = "${(cfg.depthShadingStrength * 100f).roundToInt()}%",
                            value = cfg.depthShadingStrength,
                            valueRange = 0f..1f,
                            testTag = "pseudo3d_depth_shadow_slider",
                            onValueChange = { v ->
                                onConfigChange(activeBase(cfg).copy(depthShadingStrength = v))
                            }
                        )

                        Pseudo3DCompactSlider(
                            label = "3D Rim Light",
                            valueText = "${(cfg.rimLightIntensity * 100f).roundToInt()}%",
                            value = cfg.rimLightIntensity,
                            valueRange = 0f..1f,
                            accent = AmberKeyframe,
                            testTag = "pseudo3d_rim_light_slider",
                            onValueChange = { v ->
                                onConfigChange(activeBase(cfg).copy(rimLightIntensity = v))
                            }
                        )

                        Pseudo3DCompactSlider(
                            label = "Light Angle",
                            valueText = "${cfg.rimLightAngleDeg.roundToInt()}°",
                            value = cfg.rimLightAngleDeg,
                            valueRange = 0f..360f,
                            accent = AmberKeyframe,
                            testTag = "pseudo3d_light_angle_slider",
                            onValueChange = { v ->
                                onConfigChange(activeBase(cfg).copy(rimLightAngleDeg = v))
                            }
                        )
                    }
                }

                // Automation Switches
                Surface(
                    color = StudioCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Drive with Animation",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = StudioTextPrimary
                                )
                                Text(
                                    text = "Micro-yaw & breathing react to walk, run & talk",
                                    fontSize = 10.sp,
                                    color = StudioTextSecondary
                                )
                            }
                            Switch(
                                checked = cfg.autoDriveFromAnimation,
                                onCheckedChange = { checked ->
                                    onConfigChange(cfg.copy(autoDriveFromAnimation = checked))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = StudioObsidian,
                                    checkedTrackColor = ElectricCyan
                                ),
                                modifier = Modifier.testTag("pseudo3d_auto_drive_switch")
                            )
                        }

                        HorizontalDivider(color = StudioBorderSubtle)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "5-Angle Auto-Turn",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = StudioTextPrimary
                                )
                                Text(
                                    text = "Smoothly steps orientation on deep body turns",
                                    fontSize = 10.sp,
                                    color = StudioTextSecondary
                                )
                            }
                            Switch(
                                checked = cfg.autoAngleSwap,
                                onCheckedChange = { checked ->
                                    onConfigChange(cfg.copy(autoAngleSwap = checked))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = StudioObsidian,
                                    checkedTrackColor = ElectricCyan
                                ),
                                modifier = Modifier.testTag("pseudo3d_auto_angle_swap_switch")
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = StudioObsidian
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pseudo3d_done_btn")
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pseudo3DKeyframeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    isKeyframed: Boolean,
    sliderTestTag: String,
    keyframeBtnTestTag: String,
    keyframeContentDescription: String,
    onToggleKeyframe: () -> Unit,
    onValueChange: (Float) -> Unit
) {
    val accent = if (isKeyframed) AmberKeyframe else ElectricCyan
    val defVal = remember(valueRange, label) {
        StudioProSliderMath.resolveDefaultValue(valueRange, labelHint = label)
    }
    val atDefault = StudioProSliderMath.isAtDefault(value, defVal, valueRange)
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = StudioTextPrimary,
                modifier = Modifier.weight(1f)
            )
            Surface(
                color = if (!atDefault) accent.copy(alpha = 0.16f) else StudioObsidian.copy(alpha = 0.8f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (!atDefault) accent.copy(alpha = 0.6f) else StudioBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !atDefault) { onValueChange(defVal) }
                    .testTag("${sliderTestTag}_reset_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = valueText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (!atDefault) accent else StudioTextPrimary
                    )
                    if (!atDefault) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset $label",
                            tint = accent,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
            IconButton(
                onClick = onToggleKeyframe,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(keyframeBtnTestTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Diamond,
                    contentDescription = keyframeContentDescription,
                    tint = if (isKeyframed) AmberKeyframe else StudioTextSecondary.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        StudioProTrackSlider(
            value = value,
            valueRange = valueRange,
            onValueChange = onValueChange,
            defaultValue = defVal,
            accentColor = accent,
            compact = true,
            testTag = sliderTestTag
        )
    }
}

@Composable
private fun Pseudo3DCompactSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color = ElectricCyan,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    StudioProSlider(
        label = label,
        value = value,
        valueRange = valueRange,
        valueText = valueText,
        onValueChange = onValueChange,
        accentColor = accent,
        compact = true,
        testTag = testTag
    )
}
