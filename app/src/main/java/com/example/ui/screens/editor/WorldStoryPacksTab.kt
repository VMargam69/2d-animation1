package com.example.ui.screens.editor

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.WorldDragTarget
import com.example.engine.WorldParticleQuickPreset
import com.example.engine.WorldStoryPackCatalog
import com.example.engine.WorldStoryPackCategory
import com.example.engine.WorldStoryPackPreset
import com.example.model.SceneVfxConfig
import com.example.model.WorldCustomLayer
import com.example.model.WorldCustomLayerPlane
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Visual Thumbnail-Grid World Story Packs Browser inside the VFX Inline Dock.
 *
 * Features:
 * - 6 Visual Thumbnail Quick-Particle / Weather triggers (Rain, Petals, Fireflies, Snow, Leaves, Sparks)
 * - 66 Realistic 2D Multi-Gradient Vector Story Presets across 5 categories (Village, Vehicles, Animals, Temple/FX, Sacred & Nature)
 * - Cached async 128px live thumbnails (60 FPS smooth scroll, zero stutter)
 * - One-tap spawn onto smart parallax plane + immediate drag-on-canvas selection
 */
@Composable
internal fun WorldStoryPacksTab(
    vfxConfig: SceneVfxConfig,
    activeDragTarget: WorldDragTarget?,
    onSelectDragTarget: (WorldDragTarget?) -> Unit,
    onOpenLayerTuner: (WorldCustomLayer) -> Unit,
    onUpdateVfx: ((SceneVfxConfig) -> SceneVfxConfig) -> Unit
) {
    var selectedCategoryName by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val selectedCategory = remember(selectedCategoryName) {
        WorldStoryPackCategory.entries.firstOrNull { it.name == selectedCategoryName }
    }
    val filteredPresets = remember(searchQuery, selectedCategory) {
        WorldStoryPackCatalog.search(searchQuery, selectedCategory)
    }
    val customLayers = vfxConfig.worldConfig.customLayers
    val countByName = remember(customLayers) {
        customLayers.groupingBy { it.name }.eachCount()
    }

    // 1. Live Quick Particles & Weather Visual Thumbnail Strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "LIVE PARTICLES & WEATHER",
            color = StudioTextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Text(
            text = "Tap to toggle",
            color = StudioTextMuted,
            fontSize = 9.5.sp
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        WorldStoryPackCatalog.liveParticlePresets.forEach { preset ->
            val isActive = preset.isActiveIn(vfxConfig)
            ParticleThumbnailCard(
                preset = preset,
                isActive = isActive,
                onClick = { onUpdateVfx { cfg -> preset.toggleIn(cfg) } }
            )
        }
    }

    // 2. Spawned Props on Stage Quick-Drag Strip (appears once user spawns any pack prop)
    if (customLayers.isNotEmpty()) {
        Surface(
            color = StudioObsidian,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, StudioBorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ON STAGE (${customLayers.size}) — Tap to Drag",
                        color = EmeraldLayer,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "Swipe preview to move",
                        color = StudioTextMuted,
                        fontSize = 9.sp
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    customLayers.forEach { layer ->
                        val isDraggingThis = (activeDragTarget as? WorldDragTarget.CustomLayer)?.layerId == layer.id
                        Surface(
                            color = if (isDraggingThis) ElectricCyan.copy(alpha = 0.22f) else StudioPanel,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isDraggingThis) ElectricCyan else StudioBorderSubtle
                            ),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clickable {
                                    onSelectDragTarget(WorldDragTarget.CustomLayer(layer.id, layer.name))
                                }
                                .testTag("world_pack_active_chip_${layer.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = layer.name,
                                    color = if (isDraggingThis) ElectricCyan else StudioTextPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Tune ${layer.name}",
                                    tint = StudioTextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onOpenLayerTuner(layer) }
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove ${layer.name}",
                                    tint = CoralPlayhead,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            if (isDraggingThis) onSelectDragTarget(null)
                                            onUpdateVfx { cfg ->
                                                cfg.copy(
                                                    worldConfig = cfg.worldConfig.copy(
                                                        customLayers = cfg.worldConfig.customLayers.filterNot { it.id == layer.id }
                                                    )
                                                )
                                            }
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 3. Header + Search Box
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "INDIAN STORY & WORLD PACKS (${WorldStoryPackCatalog.presets.size})",
            color = StudioTextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Text(
            text = "${filteredPresets.size} shown",
            color = StudioTextMuted,
            fontSize = 9.5.sp
        )
    }

    Surface(
        color = StudioObsidian,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search world packs",
                tint = StudioTextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search house, auto, cow, mandir, tree, diya...",
                        color = StudioTextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(color = StudioTextPrimary, fontSize = 11.5.sp),
                    cursorBrush = SolidColor(ElectricCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("world_packs_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "Clear search",
                    tint = StudioTextSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { searchQuery = "" }
                )
            }
        }
    }

    // 4. Category Filter Pills
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PackCategoryChip(
            label = "All (${WorldStoryPackCatalog.presets.size})",
            selected = selectedCategory == null,
            accent = ElectricCyan,
            testTag = "world_pack_cat_all",
            onClick = { selectedCategoryName = "ALL" }
        )
        WorldStoryPackCategory.entries.forEach { cat ->
            val catCount = WorldStoryPackCatalog.presetsIn(cat).size
            PackCategoryChip(
                label = "${cat.shortLabel} ($catCount)",
                selected = selectedCategory == cat,
                accent = parseHexColorSafe(cat.accentHex, ElectricCyan),
                testTag = "world_pack_cat_${cat.name.lowercase()}",
                onClick = { selectedCategoryName = cat.name }
            )
        }
    }

    // 5. 3-Column Visual Thumbnail Grid (chunked rows inside parent verticalScroll -> zero nested scroll crashes!)
    if (filteredPresets.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No world pack presets matched \"$searchQuery\".",
                color = StudioTextMuted,
                fontSize = 11.5.sp
            )
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filteredPresets.chunked(3).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val activeCount = countByName[preset.name] ?: 0
                        WorldPackThumbnailCard(
                            preset = preset,
                            activeCount = activeCount,
                            modifier = Modifier.weight(1f),
                            onSpawn = {
                                val newLayer = WorldStoryPackCatalog.createWorldLayer(
                                    preset = preset,
                                    existingLayerCount = customLayers.size
                                )
                                onUpdateVfx { cfg ->
                                    cfg.copy(
                                        worldConfig = cfg.worldConfig.copy(
                                            customLayers = cfg.worldConfig.customLayers + newLayer
                                        )
                                    )
                                }
                                onSelectDragTarget(WorldDragTarget.CustomLayer(newLayer.id, newLayer.name))
                            }
                        )
                    }
                    repeat(3 - rowPresets.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ParticleThumbnailCard(
    preset: WorldParticleQuickPreset,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val accent = remember(preset.accentHex) { parseHexColorSafe(preset.accentHex, ElectricCyan) }
    val thumbBitmap by rememberSvgThumbnailBitmap(preset.svgId, 96)

    Surface(
        color = if (isActive) accent.copy(alpha = 0.22f) else StudioObsidian,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) accent else StudioBorderSubtle),
        modifier = Modifier
            .width(74.dp)
            .clickable(onClick = onClick)
            .testTag("world_pack_particle_${preset.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.20f), StudioCharcoal)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap!!.asImageBitmap(),
                        contentDescription = preset.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                    )
                }
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }
            Text(
                text = preset.name,
                color = if (isActive) accent else StudioTextPrimary,
                fontSize = 9.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorldPackThumbnailCard(
    preset: WorldStoryPackPreset,
    activeCount: Int,
    modifier: Modifier = Modifier,
    onSpawn: () -> Unit
) {
    val accent = remember(preset.category.accentHex) {
        parseHexColorSafe(preset.category.accentHex, ElectricCyan)
    }
    val thumbBitmap by rememberSvgThumbnailBitmap(preset.id, 128)
    val isInScene = activeCount > 0

    Surface(
        color = if (isInScene) accent.copy(alpha = 0.14f) else StudioObsidian,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isInScene) 1.4.dp else 1.dp,
            color = if (isInScene) accent.copy(alpha = 0.85f) else StudioBorderSubtle
        ),
        modifier = modifier
            .heightIn(min = 104.dp)
            .clickable(onClick = onSpawn)
            .testTag("world_pack_card_${preset.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1E293B),
                                Color(0xFF0F172A)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap!!.asImageBitmap(),
                        contentDescription = preset.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Landscape,
                        contentDescription = preset.name,
                        tint = accent.copy(alpha = 0.45f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Plane Tag Badge (Top-Left)
                Surface(
                    color = StudioObsidian.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                ) {
                    Text(
                        text = shortPlaneLabel(preset.defaultPlane),
                        color = StudioTextSecondary,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                // Spawned Count Badge (Top-Right)
                if (isInScene) {
                    Surface(
                        color = EmeraldLayer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                    ) {
                        Text(
                            text = "×$activeCount",
                            color = StudioObsidian,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Text(
                text = preset.name,
                color = if (isInScene) StudioTextPrimary else StudioTextPrimary.copy(alpha = 0.92f),
                fontSize = 10.sp,
                fontWeight = if (isInScene) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PackCategoryChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.22f) else StudioObsidian,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) accent else StudioBorderSubtle),
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) accent else StudioTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun rememberSvgThumbnailBitmap(svgId: String, sizePx: Int): State<Bitmap?> {
    return produceState<Bitmap?>(initialValue = null, key1 = svgId, key2 = sizePx) {
        value = withContext(Dispatchers.Default) {
            WorldStoryPackCatalog.getOrRenderThumbnailBitmap(svgId, sizePx)
        }
    }
}

private fun shortPlaneLabel(plane: WorldCustomLayerPlane): String = when (plane) {
    WorldCustomLayerPlane.SKY -> "SKY"
    WorldCustomLayerPlane.FAR_HORIZON -> "FAR"
    WorldCustomLayerPlane.MIDGROUND -> "MID"
    WorldCustomLayerPlane.STAGE -> "STAGE"
    WorldCustomLayerPlane.FOREGROUND -> "FRONT"
}

private fun parseHexColorSafe(hex: String, fallback: Color): Color =
    runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(fallback)
