package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AmbientLifeConfig
import com.example.model.ProceduralWorld2DConfig
import com.example.model.World2DBiome
import com.example.ui.components.StudioProSlider
import com.example.ui.theme.*
import kotlin.math.roundToInt

/**
 * Non-blocking Dock Tab for 2D World Ambient Life (flapping birds, meadow butterflies,
 * swimming/leaping fish, grazing deer/cows) & Verlet Flag/Lantern Wind physics.
 */
@Composable
internal fun WorldAmbientLifeTab(
    worldConfig: ProceduralWorld2DConfig,
    isPlaying: Boolean,
    onTogglePlayback: () -> Unit,
    onUpdateWorld: ((ProceduralWorld2DConfig) -> ProceduralWorld2DConfig) -> Unit
) {
    val life = worldConfig.ambientLife
    val worldOff = !worldConfig.enabled || worldConfig.biome == World2DBiome.NONE

    if (worldOff) {
        Surface(
            color = AmberKeyframe.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "2D World is currently Off",
                        color = StudioTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Turn on a 2D World biome to see flying birds, butterflies, fish, and fluttering flags.",
                        color = StudioTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onUpdateWorld {
                            it.copy(
                                enabled = true,
                                biome = World2DBiome.VILLAGE_COURTYARD,
                                ambientWildlife = true,
                                ambientLife = it.ambientLife.copy(enabled = true)
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = StudioObsidian
                    ),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .testTag("ambient_life_enable_world_btn")
                ) {
                    Text("Enable", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Quick Ecosystem Presets
    Text(
        "AMBIENT LIFE PRESETS",
        color = StudioTextSecondary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LifePresetChip(
            label = "Village",
            accent = ElectricCyan,
            testTag = "life_preset_village",
            modifier = Modifier.weight(1f)
        ) {
            onUpdateWorld {
                it.copy(
                    ambientWildlife = true,
                    ambientLife = AmbientLifeConfig(
                        enabled = true,
                        birdCount = 5,
                        butterflyCount = 6,
                        fishCount = 2,
                        grazingAnimalsEnabled = true,
                        flagWindStrength = 0.65f
                    )
                )
            }
        }
        LifePresetChip(
            label = "Wildlife",
            accent = EmeraldLayer,
            testTag = "life_preset_wildlife",
            modifier = Modifier.weight(1f)
        ) {
            onUpdateWorld {
                it.copy(
                    ambientWildlife = true,
                    ambientLife = AmbientLifeConfig(
                        enabled = true,
                        birdCount = 6,
                        butterflyCount = 8,
                        fishCount = 5,
                        grazingAnimalsEnabled = true,
                        flagWindStrength = 0.50f
                    )
                )
            }
        }
        LifePresetChip(
            label = "Breeze",
            accent = AmberKeyframe,
            testTag = "life_preset_festival",
            modifier = Modifier.weight(1f)
        ) {
            onUpdateWorld {
                it.copy(
                    ambientWildlife = true,
                    windStrength = 0.85f,
                    ambientLife = AmbientLifeConfig(
                        enabled = true,
                        birdCount = 3,
                        butterflyCount = 4,
                        fishCount = 1,
                        grazingAnimalsEnabled = false,
                        flagWindStrength = 1.25f
                    )
                )
            }
        }
        LifePresetChip(
            label = "Calm Off",
            accent = CoralPlayhead,
            testTag = "life_preset_off",
            modifier = Modifier.weight(1f)
        ) {
            onUpdateWorld {
                it.copy(
                    ambientWildlife = false,
                    ambientLife = AmbientLifeConfig(
                        enabled = false,
                        birdCount = 0,
                        butterflyCount = 0,
                        fishCount = 0,
                        grazingAnimalsEnabled = false,
                        flagWindStrength = 0.25f
                    )
                )
            }
        }
    }

    // Master Ambient Life Toggle + Preview Play CTA
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Living Ecosystem",
                        color = StudioTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Preview & MP4 Export 100% synced",
                        color = StudioTextSecondary,
                        fontSize = 10.sp
                    )
                }
                Switch(
                    checked = life.enabled && worldConfig.ambientWildlife,
                    onCheckedChange = { on ->
                        onUpdateWorld {
                            it.copy(
                                ambientWildlife = on,
                                ambientLife = it.ambientLife.copy(enabled = on)
                            )
                        }
                    },
                    modifier = Modifier.testTag("ambient_life_enabled_switch")
                )
            }

            // Sky Birds slider (0..8)
            LifeSliderRow(
                label = "Sky Flapping Birds",
                valueText = "${life.birdCount}",
                value = life.birdCount.toFloat(),
                range = 0f..8f,
                accent = ElectricCyan,
                testTag = "ambient_life_birds_slider"
            ) { v ->
                onUpdateWorld {
                    it.copy(
                        ambientWildlife = true,
                        ambientLife = it.ambientLife.copy(enabled = true, birdCount = v.roundToInt().coerceIn(0, 8))
                    )
                }
            }

            // Meadow Butterflies slider (0..10)
            LifeSliderRow(
                label = "Meadow Butterflies",
                valueText = "${life.butterflyCount}",
                value = life.butterflyCount.toFloat(),
                range = 0f..10f,
                accent = AmberKeyframe,
                testTag = "ambient_life_butterflies_slider"
            ) { v ->
                onUpdateWorld {
                    it.copy(
                        ambientWildlife = true,
                        ambientLife = it.ambientLife.copy(enabled = true, butterflyCount = v.roundToInt().coerceIn(0, 10))
                    )
                }
            }

            // Water Fish slider (0..6)
            LifeSliderRow(
                label = "River / Pond Fish",
                valueText = "${life.fishCount}",
                value = life.fishCount.toFloat(),
                range = 0f..6f,
                accent = EmeraldLayer,
                testTag = "ambient_life_fish_slider"
            ) { v ->
                onUpdateWorld {
                    it.copy(
                        ambientWildlife = true,
                        ambientLife = it.ambientLife.copy(enabled = true, fishCount = v.roundToInt().coerceIn(0, 6))
                    )
                }
            }

            // Flag & Lantern Verlet Wind slider (0..1.5)
            LifeSliderRow(
                label = "Flag & Lantern Wind",
                valueText = "${(life.flagWindStrength * 100).roundToInt()}%",
                value = life.flagWindStrength,
                range = 0f..1.5f,
                accent = VioletLayer,
                testTag = "ambient_life_flag_wind_slider"
            ) { v ->
                onUpdateWorld {
                    it.copy(
                        ambientLife = it.ambientLife.copy(flagWindStrength = v.coerceIn(0f, 1.5f))
                    )
                }
            }

            HorizontalDivider(color = StudioBorder.copy(alpha = 0.55f))

            // Grazing Midground Deer / Cows toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Grazing Deer & Village Cows",
                        color = StudioTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Automatic midground walk & grazing cycle",
                        color = StudioTextSecondary,
                        fontSize = 10.sp
                    )
                }
                Switch(
                    checked = life.grazingAnimalsEnabled,
                    onCheckedChange = { on ->
                        onUpdateWorld {
                            it.copy(
                                ambientWildlife = if (on) true else it.ambientWildlife,
                                ambientLife = it.ambientLife.copy(
                                    enabled = if (on) true else it.ambientLife.enabled,
                                    grazingAnimalsEnabled = on
                                )
                            )
                        }
                    },
                    modifier = Modifier.testTag("ambient_life_animals_switch")
                )
            }
        }
    }

    if (!isPlaying) {
        OutlinedButton(
            onClick = onTogglePlayback,
            border = BorderStroke(1.dp, EmeraldLayer),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .testTag("ambient_life_play_preview_btn")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Preview", tint = EmeraldLayer, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Play Live Preview to Watch Ambient Life", color = EmeraldLayer, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LifePresetChip(
    label: String,
    accent: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                label,
                color = StudioTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LifeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    StudioProSlider(
        label = label,
        value = value,
        valueRange = range,
        valueText = valueText,
        onValueChange = onValueChange,
        accentColor = accent,
        compact = true,
        testTag = testTag
    )
}
