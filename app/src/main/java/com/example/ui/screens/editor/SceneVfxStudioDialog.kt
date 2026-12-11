package com.example.ui.screens.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ProceduralRigRenderer
import com.example.engine.WorldCustomAssetCache
import com.example.engine.WorldDragTarget
import com.example.model.*
import com.example.ui.components.StudioProSlider
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Non-blocking Docked 2D World Builder & VFX Studio Panel.
 *
 * Docks directly below the live Preview Canvas (replacing the timeline while open) so the user
 * sees every biome, sky hour, custom PNG/SVG layer, and touch drag/swipe update in real time
 * with zero pop-up obstruction.
 */
@Composable
fun SceneVfxInlineDock(
    vfxConfig: SceneVfxConfig,
    activeDragTarget: WorldDragTarget?,
    onSelectDragTarget: (WorldDragTarget?) -> Unit,
    onUpdateVfx: ((SceneVfxConfig) -> SceneVfxConfig) -> Unit,
    onDone: () -> Unit,
    isPlaying: Boolean = false,
    onTogglePlayback: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedCustomLayerId by rememberSaveable { mutableStateOf<String?>(null) }
    var uploadPlane by remember { mutableStateOf(WorldCustomLayerPlane.MIDGROUND) }
    var uploadStatusMsg by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Zero-permission Android Photo Picker for PNG / transparent image layers
    val pngPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    WorldCustomAssetCache.importPngLayerFromUri(context, uri, uploadPlane)
                }
                res.onSuccess { newLayer ->
                    onUpdateVfx { cfg ->
                        cfg.copy(
                            worldConfig = cfg.worldConfig.copy(
                                customLayers = cfg.worldConfig.customLayers + newLayer
                            )
                        )
                    }
                    selectedCustomLayerId = newLayer.id
                    onSelectDragTarget(WorldDragTarget.CustomLayer(newLayer.id, newLayer.name))
                    uploadStatusMsg = "PNG added to ${uploadPlane.displayName} — swipe preview to move!"
                }.onFailure { err ->
                    uploadStatusMsg = err.message ?: "Could not import PNG image."
                }
            }
        }
    }

    // Zero-permission SAF OpenDocument picker for crisp SVG vector layers
    val svgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    WorldCustomAssetCache.importSvgLayerFromUri(context, uri, uploadPlane)
                }
                res.onSuccess { newLayer ->
                    onUpdateVfx { cfg ->
                        cfg.copy(
                            worldConfig = cfg.worldConfig.copy(
                                customLayers = cfg.worldConfig.customLayers + newLayer
                            )
                        )
                    }
                    selectedCustomLayerId = newLayer.id
                    onSelectDragTarget(WorldDragTarget.CustomLayer(newLayer.id, newLayer.name))
                    uploadStatusMsg = "SVG added to ${uploadPlane.displayName} — swipe preview to move!"
                }.onFailure { err ->
                    uploadStatusMsg = err.message ?: "Could not import SVG file."
                }
            }
        }
    }

    Surface(
        color = StudioPanel,
        shape = RectangleShape,
        modifier = modifier
            .fillMaxWidth()
            .testTag("scene_vfx_studio_dialog")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalDivider(color = StudioBorder, thickness = 1.dp)

            // Compact Dock Header with 4 Tabs + Live Play/Pause + Done CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioCharcoal)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioObsidian)
                        .horizontalScroll(rememberScrollState())
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    DockTabChip(
                        title = "World",
                        icon = Icons.Rounded.Landscape,
                        selected = activeTab == 0,
                        accent = ElectricCyan,
                        testTag = "vfx_tab_world",
                        onClick = { activeTab = 0 }
                    )
                    DockTabChip(
                        title = "Packs",
                        icon = Icons.Rounded.GridView,
                        selected = activeTab == 5,
                        accent = Color(0xFFF59E0B),
                        testTag = "vfx_tab_packs",
                        onClick = { activeTab = 5 }
                    )
                    DockTabChip(
                        title = "Animate",
                        icon = Icons.Rounded.Animation,
                        selected = activeTab == 1,
                        accent = EmeraldLayer,
                        testTag = "vfx_tab_animate",
                        onClick = {
                            activeTab = 1
                            onSelectDragTarget(null)
                        }
                    )
                    DockTabChip(
                        title = "Life",
                        icon = Icons.Rounded.Pets,
                        selected = activeTab == 4,
                        accent = Color(0xFF34D399),
                        testTag = "vfx_tab_life",
                        onClick = {
                            activeTab = 4
                            onSelectDragTarget(null)
                        }
                    )
                    DockTabChip(
                        title = "PNG/Drag",
                        icon = Icons.Rounded.TouchApp,
                        selected = activeTab == 2,
                        accent = AmberKeyframe,
                        testTag = "vfx_tab_layers",
                        onClick = { activeTab = 2 }
                    )
                    DockTabChip(
                        title = "VFX",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = activeTab == 3,
                        accent = VioletLayer,
                        testTag = "vfx_tab_effects",
                        onClick = {
                            activeTab = 3
                            onSelectDragTarget(null)
                        }
                    )
                }

                // Live Preview Play / Pause directly inside Dock so users watch background animation immediately!
                Surface(
                    color = if (isPlaying) CoralPlayhead.copy(alpha = 0.22f) else EmeraldLayer.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isPlaying) CoralPlayhead else EmeraldLayer),
                    modifier = Modifier
                        .size(width = 40.dp, height = 38.dp)
                        .clickable(onClick = onTogglePlayback)
                        .testTag("vfx_dock_play_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause Preview" else "Play Preview",
                            tint = if (isPlaying) CoralPlayhead else EmeraldLayer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        onSelectDragTarget(null)
                        onDone()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = StudioObsidian
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("vfx_done_btn")
                ) {
                    Text("Done", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Scrollable Dock Body (Live Preview stays 100% visible above!)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    0 -> World2DCustomizerTab(
                        worldConfig = vfxConfig.worldConfig,
                        onUpdateWorld = { transform ->
                            onUpdateVfx { cfg -> cfg.copy(worldConfig = transform(cfg.worldConfig)) }
                        }
                    )
                    1 -> WorldAnimateTab(
                        worldConfig = vfxConfig.worldConfig,
                        isPlaying = isPlaying,
                        onTogglePlayback = onTogglePlayback,
                        onUpdateWorld = { transform ->
                            onUpdateVfx { cfg -> cfg.copy(worldConfig = transform(cfg.worldConfig)) }
                        }
                    )
                    2 -> WorldDragAndUploadTab(
                        worldConfig = vfxConfig.worldConfig,
                        activeDragTarget = activeDragTarget,
                        selectedCustomLayerId = selectedCustomLayerId,
                        uploadPlane = uploadPlane,
                        uploadStatusMsg = uploadStatusMsg,
                        onSelectDragTarget = onSelectDragTarget,
                        onSelectCustomLayer = { layer ->
                            selectedCustomLayerId = layer?.id
                            if (layer != null) {
                                onSelectDragTarget(WorldDragTarget.CustomLayer(layer.id, layer.name))
                            }
                        },
                        onUploadPlaneChange = { uploadPlane = it },
                        onUploadPng = {
                            pngPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onUploadSvg = {
                            svgPicker.launch(arrayOf("image/svg+xml", "text/xml", "*/*"))
                        },
                        onUpdateWorld = { transform ->
                            onUpdateVfx { cfg -> cfg.copy(worldConfig = transform(cfg.worldConfig)) }
                        }
                    )
                    4 -> WorldAmbientLifeTab(
                        worldConfig = vfxConfig.worldConfig,
                        isPlaying = isPlaying,
                        onTogglePlayback = onTogglePlayback,
                        onUpdateWorld = { transform ->
                            onUpdateVfx { cfg -> cfg.copy(worldConfig = transform(cfg.worldConfig)) }
                        }
                    )
                    5 -> WorldStoryPacksTab(
                        vfxConfig = vfxConfig,
                        activeDragTarget = activeDragTarget,
                        onSelectDragTarget = onSelectDragTarget,
                        onOpenLayerTuner = { layer ->
                            selectedCustomLayerId = layer.id
                            onSelectDragTarget(WorldDragTarget.CustomLayer(layer.id, layer.name))
                            activeTab = 2
                        },
                        onUpdateVfx = onUpdateVfx
                    )
                    else -> VfxAndWeatherTab(
                        vfxConfig = vfxConfig,
                        onUpdateVfx = onUpdateVfx
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabChip(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.22f) else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
        modifier = modifier
            .heightIn(min = 38.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else StudioTextMuted,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) StudioTextPrimary else StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun World2DCustomizerTab(
    worldConfig: ProceduralWorld2DConfig,
    onUpdateWorld: ((ProceduralWorld2DConfig) -> ProceduralWorld2DConfig) -> Unit
) {
    // 1. 6 High-Art Biomes + Off
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "2.5D PARALLAX WORLD BIOME",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = StudioTextMuted
            )
            if (worldConfig.enabled && worldConfig.biome != World2DBiome.NONE) {
                Text(
                    text = "Seed #${worldConfig.seed}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ElectricCyan
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            World2DBiome.entries.forEach { biome ->
                val isSelected = (worldConfig.enabled && worldConfig.biome == biome) ||
                    (!worldConfig.enabled && biome == World2DBiome.NONE)
                val accent = Color(ProceduralRigRenderer.parseColorSafe(biome.accentHex, 0xFF38BDF8.toInt()))
                Surface(
                    color = if (isSelected) accent.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .widthIn(min = 82.dp)
                        .heightIn(min = 52.dp)
                        .clickable {
                            onUpdateWorld { prev ->
                                if (biome == World2DBiome.NONE) {
                                    prev.copy(enabled = false, biome = World2DBiome.NONE)
                                } else {
                                    prev.copy(
                                        enabled = true,
                                        biome = biome,
                                        timeOfDayHours = if (prev.biome == biome) prev.timeOfDayHours else biome.defaultTimeOfDay
                                    )
                                }
                            }
                        }
                        .testTag("world_biome_${biome.name.lowercase()}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = biomeIcon(biome),
                            contentDescription = biome.displayName,
                            tint = if (isSelected) accent else StudioTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = biome.displayName,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else StudioTextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (worldConfig.enabled && worldConfig.biome != World2DBiome.NONE) {
        // 2. Time of Day + 1-Tap Presets + Seed Reroll
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SKY & LIGHTING (${formatTimeOfDayLabel(worldConfig.timeOfDayHours)})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = AmberKeyframe
                )
                Surface(
                    color = ElectricCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clickable {
                            val nextSeed = ((worldConfig.seed * 73 + 19) % 997) + 1
                            onUpdateWorld { it.copy(seed = nextSeed) }
                        }
                        .testTag("world_seed_reroll_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Casino, contentDescription = "New Seed", tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Seed", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ElectricCyan)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Dawn" to 6.1f, "Noon" to 12.2f, "Golden" to 17.2f, "Night" to 21.8f).forEach { (label, hour) ->
                    val isNear = abs(worldConfig.timeOfDayHours - hour) < 0.7f
                    Surface(
                        color = if (isNear) AmberKeyframe.copy(alpha = 0.22f) else StudioCard,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (isNear) AmberKeyframe else StudioBorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clickable { onUpdateWorld { it.copy(timeOfDayHours = hour, sunOverrideX = null, sunOverrideY = null) } }
                            .testTag("world_time_${label.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isNear) FontWeight.Bold else FontWeight.Medium,
                                color = if (isNear) AmberKeyframe else StudioTextPrimary
                            )
                        }
                    }
                }
            }

            VfxSliderRow(
                label = "Sun / Moon Hour",
                valueText = formatClock24(worldConfig.timeOfDayHours),
                value = worldConfig.timeOfDayHours,
                range = 0f..23.9f,
                accent = AmberKeyframe,
                testTag = "world_time_slider",
                onValueChange = { h -> onUpdateWorld { it.copy(timeOfDayHours = h) } }
            )
            VfxSliderRow(
                label = "Horizon Height",
                valueText = "${(worldConfig.horizonYNorm * 100).roundToInt()}%",
                value = worldConfig.horizonYNorm,
                range = 0.44f..0.82f,
                accent = ElectricCyan,
                testTag = "world_horizon_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(horizonYNorm = v) } }
            )
            VfxSliderRow(
                label = "Midground Scale",
                valueText = String.format(Locale.US, "%.2fx", worldConfig.midScale),
                value = worldConfig.midScale,
                range = 0.65f..1.55f,
                accent = VioletLayer,
                testTag = "world_midscale_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(midScale = v) } }
            )
            VfxSliderRow(
                label = "Volumetric Clouds",
                valueText = "${(worldConfig.cloudDensity * 100).roundToInt()}%",
                value = worldConfig.cloudDensity,
                range = 0f..1f,
                accent = ElectricCyan,
                testTag = "world_clouds_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(cloudDensity = v) } }
            )
            VfxSliderRow(
                label = "God Rays / Light Shafts",
                valueText = "${(worldConfig.godRaysIntensity * 100).roundToInt()}%",
                value = worldConfig.godRaysIntensity,
                range = 0f..1f,
                accent = AmberKeyframe,
                testTag = "world_godrays_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(godRaysIntensity = v) } }
            )
            VfxSliderRow(
                label = "Atmospheric Depth Mist",
                valueText = "${(worldConfig.atmosphericHaze * 100).roundToInt()}%",
                value = worldConfig.atmosphericHaze,
                range = 0f..1f,
                accent = SkyLayer,
                testTag = "world_haze_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(atmosphericHaze = v) } }
            )
            VfxSliderRow(
                label = "Wind & Foliage Sway",
                valueText = "${(worldConfig.windStrength * 100).roundToInt()}%",
                value = worldConfig.windStrength,
                range = 0f..1f,
                accent = EmeraldLayer,
                testTag = "world_wind_slider",
                onValueChange = { v -> onUpdateWorld { it.copy(windStrength = v) } }
            )
        }

        // 3. Sky & Ground Color Tint Swatches
        TintSwatchRow(
            title = "SKY ATMOSPHERE TINT",
            selectedHex = worldConfig.skyTintHex,
            swatches = listOf(
                "" to "Auto",
                "#FF8A4C" to "Sunset",
                "#38BDF8" to "Azure",
                "#C084FC" to "Mystic",
                "#10B981" to "Emerald",
                "#F43F5E" to "Crimson"
            ),
            testTagPrefix = "world_skytint",
            onSelect = { hex -> onUpdateWorld { it.copy(skyTintHex = hex) } }
        )

        TintSwatchRow(
            title = "GROUND STAGE TINT",
            selectedHex = worldConfig.groundTintHex,
            swatches = listOf(
                "" to "Auto",
                "#C28F5E" to "Earth",
                "#2E7D4F" to "Lush",
                "#E0A458" to "Sand",
                "#475569" to "Stone",
                "#7C3AED" to "Fantasy"
            ),
            testTagPrefix = "world_groundtint",
            onSelect = { hex -> onUpdateWorld { it.copy(groundTintHex = hex) } }
        )

        // 4. Compact Depth & Living World Toggles
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorldToggleRow(
                title = "Foreground Sway Layer (1.35x)",
                subtitle = "Framing foliage passes in front of characters",
                checked = worldConfig.foregroundFoliageEnabled,
                testTag = "world_fg_toggle",
                onCheckedChange = { onUpdateWorld { w -> w.copy(foregroundFoliageEnabled = it) } }
            )
            WorldToggleRow(
                title = "Auto Sun Ground Shadows",
                subtitle = "Directional soft contact shadows beneath characters",
                checked = worldConfig.groundShadowEnabled,
                testTag = "world_shadow_toggle",
                onCheckedChange = { onUpdateWorld { w -> w.copy(groundShadowEnabled = it) } }
            )
            WorldToggleRow(
                title = "Living Birds & Night Fireflies",
                subtitle = "Ambient gliding silhouettes by day, fireflies at dusk/night",
                checked = worldConfig.ambientWildlife,
                testTag = "world_wildlife_toggle",
                onCheckedChange = { onUpdateWorld { w -> w.copy(ambientWildlife = it) } }
            )
        }
    }
}

@Composable
private fun WorldAnimateTab(
    worldConfig: ProceduralWorld2DConfig,
    isPlaying: Boolean,
    onTogglePlayback: () -> Unit,
    onUpdateWorld: ((ProceduralWorld2DConfig) -> ProceduralWorld2DConfig) -> Unit
) {
    val anim = worldConfig.animation

    // Live Playback Status / 1-Tap Play Strip
    Surface(
        color = if (isPlaying) EmeraldLayer.copy(alpha = 0.14f) else ElectricCyan.copy(alpha = 0.12f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (isPlaying) EmeraldLayer.copy(alpha = 0.55f) else ElectricCyan.copy(alpha = 0.50f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTogglePlayback)
            .testTag("world_anim_preview_strip")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.PauseCircleFilled else Icons.Rounded.PlayCircleFilled,
                    contentDescription = if (isPlaying) "Pause Preview" else "Play Preview",
                    tint = if (isPlaying) EmeraldLayer else ElectricCyan,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = if (isPlaying) "Live 60 FPS Animation Playing" else "Preview Paused on Current Frame",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary
                    )
                    Text(
                        text = if (isPlaying) "Tap to pause • Synced identically to MP4/GIF export" else "Tap here or ▶ above to watch background animate live",
                        fontSize = 10.sp,
                        color = StudioTextSecondary
                    )
                }
            }
        }
    }

    // 1. 6 1-Tap Background Animation Presets
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "1-TAP BACKGROUND ANIMATION PRESETS",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = EmeraldLayer
        )

        data class WorldAnimPresetItem(
            val id: String,
            val label: String,
            val icon: ImageVector,
            val accent: Color,
            val isActive: Boolean,
            val apply: (ProceduralWorld2DConfig) -> ProceduralWorld2DConfig
        )

        val ensureWorld: (ProceduralWorld2DConfig) -> ProceduralWorld2DConfig = { w ->
            if (!w.enabled || w.biome == World2DBiome.NONE) {
                w.copy(enabled = true, biome = World2DBiome.VILLAGE_COURTYARD)
            } else w
        }

        val presets = listOf(
            WorldAnimPresetItem(
                id = "living",
                label = "Living",
                icon = Icons.Rounded.Eco,
                accent = EmeraldLayer,
                isActive = anim.scrollMode == WorldScrollMode.NONE && !anim.timelapseEnabled && anim.driftZoomAmount < 0.02f && anim.motionSpeed > 0.2f,
                apply = { w ->
                    ensureWorld(w).copy(
                        animation = WorldAnimationConfig(
                            scrollMode = WorldScrollMode.NONE,
                            scrollSpeed = 0.35f,
                            motionSpeed = 1.25f,
                            timelapseEnabled = false,
                            driftZoomAmount = 0f,
                            driftPanX = 0f
                        )
                    )
                }
            ),
            WorldAnimPresetItem(
                id = "walk_left",
                label = "Walk Left",
                icon = Icons.Rounded.ArrowBack,
                accent = ElectricCyan,
                isActive = anim.scrollMode == WorldScrollMode.SCROLL_LEFT,
                apply = { w ->
                    ensureWorld(w).copy(
                        animation = w.animation.copy(
                            scrollMode = WorldScrollMode.SCROLL_LEFT,
                            scrollSpeed = 0.34f,
                            motionSpeed = 1.15f
                        )
                    )
                }
            ),
            WorldAnimPresetItem(
                id = "walk_right",
                label = "Walk Right",
                icon = Icons.Rounded.ArrowForward,
                accent = ElectricCyan,
                isActive = anim.scrollMode == WorldScrollMode.SCROLL_RIGHT,
                apply = { w ->
                    ensureWorld(w).copy(
                        animation = w.animation.copy(
                            scrollMode = WorldScrollMode.SCROLL_RIGHT,
                            scrollSpeed = 0.34f,
                            motionSpeed = 1.15f
                        )
                    )
                }
            ),
            WorldAnimPresetItem(
                id = "timelapse",
                label = "Day → Night",
                icon = Icons.Rounded.Brightness4,
                accent = AmberKeyframe,
                isActive = anim.timelapseEnabled,
                apply = { w ->
                    ensureWorld(w).copy(
                        timeOfDayHours = 6.2f,
                        sunOverrideX = null,
                        sunOverrideY = null,
                        animation = w.animation.copy(
                            timelapseEnabled = true,
                            timelapseEndHour = 21.8f,
                            motionSpeed = 1.25f
                        )
                    )
                }
            ),
            WorldAnimPresetItem(
                id = "drift_zoom",
                label = "Drift Zoom",
                icon = Icons.Rounded.ZoomIn,
                accent = VioletLayer,
                isActive = anim.driftZoomAmount >= 0.08f,
                apply = { w ->
                    ensureWorld(w).copy(
                        animation = w.animation.copy(
                            driftZoomAmount = 0.22f,
                            driftPanX = 0.04f,
                            motionSpeed = 1.1f
                        )
                    )
                }
            ),
            WorldAnimPresetItem(
                id = "storm",
                label = "Storm Wind",
                icon = Icons.Rounded.Air,
                accent = CoralPlayhead,
                isActive = anim.motionSpeed >= 1.9f && worldConfig.windStrength >= 0.8f,
                apply = { w ->
                    ensureWorld(w).copy(
                        windStrength = 0.95f,
                        cloudDensity = 0.85f,
                        animation = w.animation.copy(motionSpeed = 2.2f)
                    )
                }
            )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                Surface(
                    color = if (preset.isActive) preset.accent.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (preset.isActive) 1.5.dp else 1.dp,
                        color = if (preset.isActive) preset.accent else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .widthIn(min = 78.dp)
                        .heightIn(min = 50.dp)
                        .clickable {
                            onUpdateWorld(preset.apply)
                            if (!isPlaying) onTogglePlayback()
                        }
                        .testTag("world_anim_preset_${preset.id}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = preset.icon,
                            contentDescription = preset.label,
                            tint = if (preset.isActive) preset.accent else StudioTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = preset.label,
                            fontSize = 10.sp,
                            fontWeight = if (preset.isActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (preset.isActive) preset.accent else StudioTextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    // 2. Seamless Multi-Plane Parallax Scroll
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "SEAMLESS PARALLAX SCROLL (WALK / RUN LOOP)",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            color = StudioTextMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WorldScrollMode.entries.forEach { mode ->
                val isSelected = anim.scrollMode == mode
                Surface(
                    color = if (isSelected) ElectricCyan.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (isSelected) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clickable {
                            onUpdateWorld { w ->
                                w.copy(animation = w.animation.copy(scrollMode = mode))
                            }
                        }
                        .testTag("world_scroll_${mode.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                        Text(
                            text = mode.displayName,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) ElectricCyan else StudioTextPrimary
                        )
                    }
                }
            }
        }

        if (anim.scrollMode != WorldScrollMode.NONE) {
            VfxSliderRow(
                label = "Parallax Scroll Speed",
                valueText = String.format(Locale.US, "%.2fx", anim.scrollSpeed),
                value = anim.scrollSpeed,
                range = 0.05f..1.20f,
                accent = ElectricCyan,
                testTag = "world_scroll_speed_slider",
                onValueChange = { v ->
                    onUpdateWorld { w -> w.copy(animation = w.animation.copy(scrollSpeed = v)) }
                }
            )
        }

        VfxSliderRow(
            label = "Living Motion Speed (Clouds, Birds, Wind)",
            valueText = String.format(Locale.US, "%.2fx", anim.motionSpeed),
            value = anim.motionSpeed,
            range = 0f..2.5f,
            accent = EmeraldLayer,
            testTag = "world_motion_speed_slider",
            onValueChange = { v ->
                onUpdateWorld { w -> w.copy(animation = w.animation.copy(motionSpeed = v)) }
            }
        )
    }

    // 3. Day -> Night Sky Timelapse
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WorldToggleRow(
            title = "Day → Night Sky Timelapse",
            subtitle = "Smoothly animate sun, moon, stars & lighting across the scene",
            checked = anim.timelapseEnabled,
            testTag = "world_timelapse_toggle",
            onCheckedChange = { enabled ->
                onUpdateWorld { w ->
                    w.copy(
                        sunOverrideX = if (enabled) null else w.sunOverrideX,
                        sunOverrideY = if (enabled) null else w.sunOverrideY,
                        animation = w.animation.copy(timelapseEnabled = enabled)
                    )
                }
            }
        )
        if (anim.timelapseEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Dawn 6h" to 6.1f, "Noon 12h" to 12.2f, "Sunset 18h" to 17.8f, "Night 22h" to 22.0f).forEach { (lbl, h) ->
                    val near = abs(anim.timelapseEndHour - h) < 0.7f
                    Surface(
                        color = if (near) AmberKeyframe.copy(alpha = 0.22f) else StudioCard,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (near) AmberKeyframe else StudioBorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 34.dp)
                            .clickable {
                                onUpdateWorld { w -> w.copy(animation = w.animation.copy(timelapseEndHour = h)) }
                            }
                            .testTag("world_timelapse_end_${lbl.substringBefore(" ").lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = lbl,
                                fontSize = 10.sp,
                                fontWeight = if (near) FontWeight.Bold else FontWeight.Medium,
                                color = if (near) AmberKeyframe else StudioTextPrimary
                            )
                        }
                    }
                }
            }
            VfxSliderRow(
                label = "Timelapse End Sky Hour",
                valueText = formatClock24(anim.timelapseEndHour),
                value = anim.timelapseEndHour,
                range = 0f..23.9f,
                accent = AmberKeyframe,
                testTag = "world_timelapse_end_slider",
                onValueChange = { h ->
                    onUpdateWorld { w -> w.copy(animation = w.animation.copy(timelapseEndHour = h)) }
                }
            )
        }
    }

    // 4. Slow Cinematic Background Drift (Ken Burns Zoom & Pan)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "CINEMATIC BACKGROUND DRIFT (KEN BURNS)",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            color = StudioTextMuted
        )
        VfxSliderRow(
            label = "Slow Drift Zoom",
            valueText = "+${(anim.driftZoomAmount * 100).roundToInt()}%",
            value = anim.driftZoomAmount,
            range = 0f..0.38f,
            accent = VioletLayer,
            testTag = "world_drift_zoom_slider",
            onValueChange = { z ->
                onUpdateWorld { w -> w.copy(animation = w.animation.copy(driftZoomAmount = z)) }
            }
        )
        VfxSliderRow(
            label = "Slow Drift Pan X",
            valueText = "${if (anim.driftPanX >= 0f) "+" else ""}${(anim.driftPanX * 100).roundToInt()}%",
            value = anim.driftPanX,
            range = -0.25f..0.25f,
            accent = SkyLayer,
            testTag = "world_drift_pan_slider",
            onValueChange = { px ->
                onUpdateWorld { w -> w.copy(animation = w.animation.copy(driftPanX = px)) }
            }
        )
    }
}

@Composable
private fun WorldDragAndUploadTab(
    worldConfig: ProceduralWorld2DConfig,
    activeDragTarget: WorldDragTarget?,
    selectedCustomLayerId: String?,
    uploadPlane: WorldCustomLayerPlane,
    uploadStatusMsg: String?,
    onSelectDragTarget: (WorldDragTarget?) -> Unit,
    onSelectCustomLayer: (WorldCustomLayer?) -> Unit,
    onUploadPlaneChange: (WorldCustomLayerPlane) -> Unit,
    onUploadPng: () -> Unit,
    onUploadSvg: () -> Unit,
    onUpdateWorld: ((ProceduralWorld2DConfig) -> ProceduralWorld2DConfig) -> Unit
) {
    // 1. Direct Stage Drag / Swipe Selector
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SWIPE LIVE PREVIEW TO MOVE LAYER",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = AmberKeyframe
            )
            Text(
                text = "Reset Positions",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = ElectricCyan,
                modifier = Modifier
                    .clickable {
                        onUpdateWorld {
                            it.copy(
                                sunOverrideX = null,
                                sunOverrideY = null,
                                farOffsetX = 0f,
                                farOffsetY = 0f,
                                midOffsetX = 0f,
                                midOffsetY = 0f,
                                fgOffsetX = 0f,
                                fgOffsetY = 0f
                            )
                        }
                    }
                    .padding(4.dp)
                    .testTag("world_reset_offsets_btn")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val builtInTargets: List<Pair<String, WorldDragTarget?>> = listOf(
                "Off" to null,
                "Sun / Moon" to WorldDragTarget.SunMoon,
                "Far Horizon" to WorldDragTarget.FarHorizon,
                "Midground" to WorldDragTarget.Midground,
                "Foreground" to WorldDragTarget.Foreground
            )
            builtInTargets.forEach { (label, target) ->
                val isSelected = activeDragTarget == target
                Surface(
                    color = if (isSelected) AmberKeyframe.copy(alpha = 0.24f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isSelected) AmberKeyframe else StudioBorderSubtle),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clickable { onSelectDragTarget(target) }
                        .testTag("world_drag_target_${label.lowercase().replace(" ", "_").replace("/", "")}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (target == null) Icons.Rounded.PanToolAlt else Icons.Rounded.OpenWith,
                            contentDescription = null,
                            tint = if (isSelected) AmberKeyframe else StudioTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) AmberKeyframe else StudioTextPrimary
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = StudioBorderSubtle)

    // 2. Manual Upload PNG & SVG into any Parallax Plane
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "UPLOAD CUSTOM PNG / SVG PARALLAX LAYERS",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            color = StudioTextMuted
        )

        // Target plane selector for new upload
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WorldCustomLayerPlane.entries.forEach { plane ->
                val isSelected = uploadPlane == plane
                Surface(
                    color = if (isSelected) ElectricCyan.copy(alpha = 0.20f) else StudioCard,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (isSelected) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clickable { onUploadPlaneChange(plane) }
                        .testTag("world_upload_plane_${plane.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(
                            text = plane.displayName,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) ElectricCyan else StudioTextSecondary
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onUploadPng,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("world_upload_png_btn")
            ) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("+ Upload PNG", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onUploadSvg,
                border = BorderStroke(1.dp, VioletLayer),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("world_upload_svg_btn")
            ) {
                Icon(Icons.Rounded.Draw, contentDescription = null, tint = VioletLayer, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("+ Upload SVG", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = VioletLayer)
            }
        }

        if (!uploadStatusMsg.isNullOrBlank()) {
            Text(
                text = uploadStatusMsg,
                fontSize = 11.sp,
                color = EmeraldLayer,
                fontWeight = FontWeight.Medium
            )
        }
    }

    // 3. Uploaded Custom Layers List + Selected Layer Inspector
    if (worldConfig.customLayers.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                worldConfig.customLayers.forEach { layer ->
                    val isSel = layer.id == selectedCustomLayerId ||
                        (activeDragTarget as? WorldDragTarget.CustomLayer)?.layerId == layer.id
                    val accent = if (layer.kind == WorldCustomAssetKind.SVG) VioletLayer else ElectricCyan
                    Surface(
                        color = if (isSel) accent.copy(alpha = 0.22f) else StudioCard,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isSel) accent else StudioBorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clickable { onSelectCustomLayer(layer) }
                            .testTag("world_custom_layer_${layer.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (layer.kind == WorldCustomAssetKind.SVG) Icons.Rounded.Draw else Icons.Rounded.Image,
                                contentDescription = null,
                                tint = if (layer.visible) accent else StudioTextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${layer.name} (${layer.plane.displayName.substringBefore(" ")})",
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (layer.visible) StudioTextPrimary else StudioTextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val selectedLayer = worldConfig.customLayers.firstOrNull { it.id == selectedCustomLayerId }
                ?: worldConfig.customLayers.lastOrNull()
            if (selectedLayer != null) {
                fun updateSelected(transform: (WorldCustomLayer) -> WorldCustomLayer) {
                    onUpdateWorld { w ->
                        w.copy(customLayers = w.customLayers.map { if (it.id == selectedLayer.id) transform(it) else it })
                    }
                }

                Surface(
                    color = StudioCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedLayer.name} [${selectedLayer.kind.name}]",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { updateSelected { it.copy(flipHorizontal = !it.flipHorizontal) } },
                                    modifier = Modifier.size(34.dp).testTag("world_layer_flip_btn")
                                ) {
                                    Icon(Icons.Rounded.Flip, contentDescription = "Flip Horizontal", tint = if (selectedLayer.flipHorizontal) ElectricCyan else StudioTextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { updateSelected { it.copy(visible = !it.visible) } },
                                    modifier = Modifier.size(34.dp).testTag("world_layer_vis_btn")
                                ) {
                                    Icon(if (selectedLayer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = "Toggle Visibility", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        onUpdateWorld { w -> w.copy(customLayers = w.customLayers.filterNot { it.id == selectedLayer.id }) }
                                        onSelectCustomLayer(null)
                                        onSelectDragTarget(null)
                                    },
                                    modifier = Modifier.size(34.dp).testTag("world_layer_delete_btn")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Layer", tint = CoralPlayhead, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // Depth Plane Selector for this layer
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            WorldCustomLayerPlane.entries.forEach { p ->
                                val active = selectedLayer.plane == p
                                Surface(
                                    color = if (active) ElectricCyan.copy(alpha = 0.22f) else StudioPanel,
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(1.dp, if (active) ElectricCyan else StudioBorderSubtle),
                                    modifier = Modifier.clickable { updateSelected { it.copy(plane = p) } }
                                ) {
                                    Text(
                                        text = p.displayName,
                                        fontSize = 10.sp,
                                        color = if (active) ElectricCyan else StudioTextSecondary,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Per-Layer Motion Type Selector (Static / Scroll L / Scroll R / Float / Pulse / Spin)
                        Text(
                            text = "LAYER ANIMATION",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = EmeraldLayer
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            WorldLayerAnimType.entries.forEach { animType ->
                                val active = selectedLayer.animType == animType
                                Surface(
                                    color = if (active) EmeraldLayer.copy(alpha = 0.22f) else StudioPanel,
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(1.dp, if (active) EmeraldLayer else StudioBorderSubtle),
                                    modifier = Modifier
                                        .clickable { updateSelected { it.copy(animType = animType) } }
                                        .testTag("world_layer_anim_${animType.name.lowercase()}")
                                ) {
                                    Text(
                                        text = animType.displayName,
                                        fontSize = 10.sp,
                                        color = if (active) EmeraldLayer else StudioTextSecondary,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (selectedLayer.animType != WorldLayerAnimType.STATIC) {
                            VfxSliderRow(
                                label = "Layer Motion Speed",
                                valueText = String.format(Locale.US, "%.1fx", selectedLayer.animSpeed),
                                value = selectedLayer.animSpeed,
                                range = 0.2f..3.0f,
                                accent = EmeraldLayer,
                                testTag = "world_layer_anim_speed_slider",
                                onValueChange = { v -> updateSelected { it.copy(animSpeed = v) } }
                            )
                        }

                        VfxSliderRow(
                            label = "Layer Scale",
                            valueText = "${(selectedLayer.scale * 100).roundToInt()}%",
                            value = selectedLayer.scale,
                            range = 0.12f..2.6f,
                            accent = ElectricCyan,
                            testTag = "world_layer_scale_slider",
                            onValueChange = { v -> updateSelected { it.copy(scale = v) } }
                        )
                        VfxSliderRow(
                            label = "Opacity",
                            valueText = "${(selectedLayer.opacity * 100).roundToInt()}%",
                            value = selectedLayer.opacity,
                            range = 0.08f..1f,
                            accent = VioletLayer,
                            testTag = "world_layer_opacity_slider",
                            onValueChange = { v -> updateSelected { it.copy(opacity = v) } }
                        )
                        VfxSliderRow(
                            label = "Rotation",
                            valueText = "${selectedLayer.rotationDeg.roundToInt()}°",
                            value = selectedLayer.rotationDeg,
                            range = -180f..180f,
                            accent = AmberKeyframe,
                            testTag = "world_layer_rot_slider",
                            onValueChange = { v -> updateSelected { it.copy(rotationDeg = v) } }
                        )
                        VfxSliderRow(
                            label = "Breeze Wind Sway",
                            valueText = "${(selectedLayer.windSwayAmount * 100).roundToInt()}%",
                            value = selectedLayer.windSwayAmount,
                            range = 0f..1f,
                            accent = EmeraldLayer,
                            testTag = "world_layer_sway_slider",
                            onValueChange = { v -> updateSelected { it.copy(windSwayAmount = v) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TintSwatchRow(
    title: String,
    selectedHex: String,
    swatches: List<Pair<String, String>>,
    testTagPrefix: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = title,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = StudioTextMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            swatches.forEach { (hex, label) ->
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                val dotColor = if (hex.isBlank()) ElectricCyan else Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFF38BDF8.toInt()))
                Surface(
                    color = if (isSelected) dotColor.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (isSelected) dotColor else StudioBorderSubtle),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clickable { onSelect(hex) }
                        .testTag("${testTagPrefix}_${label.lowercase()}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) StudioTextPrimary else StudioTextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = StudioTextPrimary)
            Text(text = subtitle, fontSize = 10.sp, color = StudioTextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun VfxAndWeatherTab(
    vfxConfig: SceneVfxConfig,
    onUpdateVfx: ((SceneVfxConfig) -> SceneVfxConfig) -> Unit
) {
    // 1. Atmospheric Particle Systems
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ATMOSPHERIC PARTICLES",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = StudioTextMuted
            )
            if (vfxConfig.hasActiveVfx) {
                Text(
                    text = "Reset VFX",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = CoralPlayhead,
                    modifier = Modifier
                        .clickable {
                            onUpdateVfx {
                                it.copy(
                                    particleType = SceneParticleType.NONE,
                                    lightingMood = SceneLightingMood.NONE,
                                    vignetteIntensity = 0f,
                                    cameraShakeIntensity = 0f,
                                    weatherConfig = WeatherParticleConfig()
                                )
                            }
                        }
                        .padding(4.dp)
                        .testTag("vfx_reset_btn")
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SceneParticleType.entries.forEach { particle ->
                val isSelected = vfxConfig.particleType == particle
                val accent = Color(ProceduralRigRenderer.parseColorSafe(particle.accentHex, 0xFF38BDF8.toInt()))
                Surface(
                    color = if (isSelected) accent.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .widthIn(min = 72.dp)
                        .heightIn(min = 50.dp)
                        .clickable { onUpdateVfx { it.copy(particleType = particle) } }
                        .testTag("vfx_particle_${particle.name.lowercase()}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = particleIcon(particle),
                            contentDescription = particle.displayName,
                            tint = if (isSelected) accent else StudioTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = particle.displayName,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else StudioTextPrimary
                        )
                    }
                }
            }
        }

        if (vfxConfig.particleType != SceneParticleType.NONE) {
            VfxSliderRow(
                label = "Particle Density",
                valueText = "${(vfxConfig.particleIntensity * 100).toInt()}%",
                value = vfxConfig.particleIntensity,
                range = 0.1f..1.0f,
                accent = ElectricCyan,
                testTag = "vfx_particle_density_slider",
                onValueChange = { v -> onUpdateVfx { it.copy(particleIntensity = v) } }
            )
            VfxSliderRow(
                label = "Particle Speed",
                valueText = String.format(Locale.US, "%.1fx", vfxConfig.particleSpeed),
                value = vfxConfig.particleSpeed,
                range = 0.3f..2.5f,
                accent = ElectricCyan,
                testTag = "vfx_particle_speed_slider",
                onValueChange = { v -> onUpdateVfx { it.copy(particleSpeed = v) } }
            )
        }
    }

    HorizontalDivider(color = StudioBorderSubtle)

    // 2. Deterministic Pro Weather & Wind Engine
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val wc = vfxConfig.weatherConfig
        Text(
            text = "WEATHER & WIND ENGINE",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = StudioTextMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WeatherParticleStyle.entries.forEach { style ->
                val isSelected = (wc.enabled && wc.style == style) || (!wc.enabled && style == WeatherParticleStyle.NONE)
                val accent = Color(ProceduralRigRenderer.parseColorSafe(style.accentHex, 0xFF38BDF8.toInt()))
                Surface(
                    color = if (isSelected) accent.copy(alpha = 0.22f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .widthIn(min = 70.dp)
                        .heightIn(min = 42.dp)
                        .clickable {
                            onUpdateVfx {
                                it.copy(
                                    weatherConfig = it.weatherConfig.copy(
                                        enabled = style != WeatherParticleStyle.NONE,
                                        style = style
                                    )
                                )
                            }
                        }
                        .testTag("weather_style_${style.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                        Text(
                            text = style.displayName,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else StudioTextPrimary
                        )
                    }
                }
            }
        }

        if (wc.isActive) {
            VfxSliderRow("Weather Density", "${(wc.density * 100).toInt()}%", wc.density, 0.1f..1.0f, ElectricCyan, "weather_density_slider") { v ->
                onUpdateVfx { it.copy(weatherConfig = it.weatherConfig.copy(density = v)) }
            }
            VfxSliderRow("Wind Speed", String.format(Locale.US, "%.1fx", wc.windSpeed), wc.windSpeed, 0f..2.5f, ElectricCyan, "weather_wind_speed_slider") { v ->
                onUpdateVfx { it.copy(weatherConfig = it.weatherConfig.copy(windSpeed = v)) }
            }
            VfxSliderRow("Wind Angle", "${wc.windAngleDeg.toInt()}°", wc.windAngleDeg, -60f..60f, AmberKeyframe, "weather_wind_angle_slider") { v ->
                onUpdateVfx { it.copy(weatherConfig = it.weatherConfig.copy(windAngleDeg = v)) }
            }
            VfxSliderRow("Size Scale", String.format(Locale.US, "%.1fx", wc.sizeScale), wc.sizeScale, 0.4f..2.4f, VioletLayer, "weather_size_slider") { v ->
                onUpdateVfx { it.copy(weatherConfig = it.weatherConfig.copy(sizeScale = v)) }
            }
            VfxSliderRow("Opacity", "${(wc.opacity * 100).toInt()}%", wc.opacity, 0.1f..1.0f, VioletLayer, "weather_opacity_slider") { v ->
                onUpdateVfx { it.copy(weatherConfig = it.weatherConfig.copy(opacity = v)) }
            }
        }
    }

    HorizontalDivider(color = StudioBorderSubtle)

    // 3. Cinematic Color-Grading Moods
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "CINEMATIC LIGHTING MOOD",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = StudioTextMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SceneLightingMood.entries.forEach { mood ->
                val isSelected = vfxConfig.lightingMood == mood
                val swatch = Color(ProceduralRigRenderer.parseColorSafe(mood.swatchHex, 0xFF475569.toInt()))
                Surface(
                    color = if (isSelected) swatch.copy(alpha = 0.24f) else StudioCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) swatch else StudioBorderSubtle
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clickable { onUpdateVfx { it.copy(lightingMood = mood) } }
                        .testTag("vfx_mood_${mood.name.lowercase()}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(swatch)
                        )
                        Text(
                            text = mood.displayName,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) StudioTextPrimary else StudioTextSecondary
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = StudioBorderSubtle)

    // 4. Lens Vignette & Camera Shake
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VfxSliderRow(
            label = "Cinematic Vignette",
            valueText = "${(vfxConfig.vignetteIntensity * 100).toInt()}%",
            value = vfxConfig.vignetteIntensity,
            range = 0f..1f,
            accent = AmberKeyframe,
            testTag = "vfx_vignette_slider",
            onValueChange = { v -> onUpdateVfx { it.copy(vignetteIntensity = v) } }
        )
        VfxSliderRow(
            label = "Camera Shake",
            valueText = "${(vfxConfig.cameraShakeIntensity * 100).toInt()}%",
            value = vfxConfig.cameraShakeIntensity,
            range = 0f..1f,
            accent = CoralPlayhead,
            testTag = "vfx_camera_shake_slider",
            onValueChange = { v -> onUpdateVfx { it.copy(cameraShakeIntensity = v) } }
        )
    }
}

@Composable
private fun VfxSliderRow(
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

private fun formatClock24(hours: Float): String {
    val norm = ((hours % 24f) + 24f) % 24f
    val hh = norm.toInt().coerceIn(0, 23)
    val mm = ((norm - hh) * 60f).roundToInt().coerceIn(0, 59)
    return String.format(Locale.US, "%02d:%02d", hh, mm)
}

private fun formatTimeOfDayLabel(hours: Float): String {
    val norm = ((hours % 24f) + 24f) % 24f
    val phase = when {
        norm < 5.2f || norm >= 20.0f -> "Night"
        norm < 7.2f -> "Dawn"
        norm < 11.0f -> "Morning"
        norm < 15.8f -> "Daylight"
        norm < 18.4f -> "Golden Hour"
        else -> "Dusk"
    }
    return "${formatClock24(norm)} • $phase"
}

private fun biomeIcon(biome: World2DBiome): ImageVector = when (biome) {
    World2DBiome.NONE -> Icons.Rounded.Block
    World2DBiome.VILLAGE_COURTYARD -> Icons.Rounded.Cottage
    World2DBiome.FOREST_RIVER -> Icons.Rounded.Forest
    World2DBiome.MOUNTAIN_DAWN -> Icons.Rounded.Terrain
    World2DBiome.CITY_NIGHT -> Icons.Rounded.LocationCity
    World2DBiome.TEMPLE_FESTIVAL -> Icons.Rounded.TempleHindu
    World2DBiome.DESERT_DUNES -> Icons.Rounded.WbSunny
}

private fun particleIcon(type: SceneParticleType): ImageVector = when (type) {
    SceneParticleType.NONE -> Icons.Rounded.Block
    SceneParticleType.RAIN -> Icons.Rounded.WaterDrop
    SceneParticleType.SNOW -> Icons.Rounded.AcUnit
    SceneParticleType.FIREFLIES -> Icons.Rounded.Flare
    SceneParticleType.PETALS -> Icons.Rounded.LocalFlorist
    SceneParticleType.SPARKLES -> Icons.Rounded.AutoAwesome
    SceneParticleType.CONFETTI -> Icons.Rounded.Celebration
    SceneParticleType.EMBERS -> Icons.Rounded.LocalFireDepartment
}
