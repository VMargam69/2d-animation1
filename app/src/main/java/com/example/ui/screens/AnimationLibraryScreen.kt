package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.LocalAssetStorage
import com.example.engine.FullBodyAnimCategory
import com.example.engine.FullBodyAnimationCatalog
import com.example.engine.FullBodyAnimationDef
import com.example.model.*
import com.example.ui.components.CharacterPreviewCanvas
import com.example.ui.components.FullBodySilhouetteCanvas
import com.example.ui.components.StudioSilhouettePalette
import com.example.ui.theme.*
import java.util.Locale

private val SilhouetteCardSurface = StudioSilhouettePalette.CardSurface
private val SilhouetteCardBorder = StudioSilhouettePalette.CardBorder
private val OrientationTabActiveBg = Color(0xFFFFFFFF)
private val OrientationTabActiveFg = Color(0xFF0E1117)

private val OrientationTabOrder: List<CharacterOrientation> = listOf(
    CharacterOrientation.FRONT,
    CharacterOrientation.THREE_QUARTER_FRONT,
    CharacterOrientation.THREE_QUARTER_BACK,
    CharacterOrientation.BACK,
    CharacterOrientation.SIDE
)

private fun CharacterOrientation.tabLabel(): String = when (this) {
    CharacterOrientation.FRONT -> "FRONT"
    CharacterOrientation.THREE_QUARTER_FRONT -> "3/4 FRONT"
    CharacterOrientation.THREE_QUARTER_BACK -> "3/4 BACK"
    CharacterOrientation.BACK -> "BACK"
    CharacterOrientation.SIDE -> "SIDE"
}

@Composable
fun AnimationLibraryScreen(
    selectedCharacter: CharacterRigDefinition,
    presets: List<AnimationPreset>,
    assetStorage: LocalAssetStorage,
    onBack: () -> Unit,
    onChangeCharacter: () -> Unit = onBack,
    onApplyAnimation: (
        orientation: CharacterOrientation,
        preset: AnimationPresetType,
        durationFrames: Int,
        speedMultiplier: Float,
        loopAnimation: Boolean,
        fullBodyAnimationId: String?
    ) -> Unit
) {
    BackHandler { onBack() }

    var searchQuery by remember { mutableStateOf("") }
    var selectedOrientation by remember { mutableStateOf(CharacterOrientation.FRONT) }
    var selectedCategory by remember { mutableStateOf(FullBodyAnimCategory.ALL) }
    var durationFrames by remember { mutableIntStateOf(96) }
    var speedMultiplier by remember { mutableFloatStateOf(1.0f) }
    var loopAnimation by remember { mutableStateOf(true) }
    var showTimingControls by remember { mutableStateOf(false) }

    // ONE shared 24fps frame clock read ONLY inside Canvas draw scope -> zero grid recompositions!
    var sharedClockSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastTickNs = 0L
        var startNs = 0L
        val frameIntervalNs = 41_666_667L // ~24fps smooth battery-friendly silhouette playback
        while (true) {
            withFrameNanos { nowNs ->
                if (startNs == 0L) {
                    startNs = nowNs
                    lastTickNs = nowNs
                } else if (nowNs - lastTickNs >= frameIntervalNs) {
                    lastTickNs = nowNs
                    sharedClockSeconds = (nowNs - startNs) / 1_000_000_000f
                }
            }
        }
    }

    val bitmapVersion by assetStorage.bitmapVersion.collectAsStateWithLifecycle()
    val thumbnailVersion by assetStorage.thumbnailVersion.collectAsStateWithLifecycle()
    val isAtlasPro = selectedCharacter.spriteAtlasRig != null || selectedCharacter.skeletonRig?.rigMode == CustomRigMode.ATLAS_RIG_PRO
    val resolvedAtlasPath = remember(selectedCharacter.customImagePath, selectedCharacter.spriteAtlasRig, selectedOrientation) {
        selectedCharacter.spriteAtlasRig?.resolveAtlasPathFor(
            selectedOrientation,
            selectedCharacter.customImagePath
        ) ?: com.example.data.KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(
            selectedCharacter.customImagePath,
            selectedOrientation
        )
    }
    val atlasSlices = remember(resolvedAtlasPath, isAtlasPro, thumbnailVersion) {
        if (isAtlasPro) assetStorage.getCachedOrSliceAtlasThumbnail(resolvedAtlasPath) else null
    }
    val customBitmap = remember(selectedCharacter.customImagePath, isAtlasPro, bitmapVersion) {
        if (!isAtlasPro) assetStorage.getCachedOrRequestBitmap(selectedCharacter.customImagePath, null, maxDimension = 512) else null
    }

    val filteredAnimations = remember(searchQuery, selectedOrientation, selectedCategory) {
        FullBodyAnimationCatalog.filter(
            query = searchQuery,
            orientation = selectedOrientation,
            category = selectedCategory
        )
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = StudioCharcoal, border = BorderStroke(1.dp, StudioBorderSubtle)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("anim_lib_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = StudioTextPrimary
                        )
                    }

                    // Selected Character Live Avatar
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SilhouetteCardSurface)
                    ) {
                        CharacterPreviewCanvas(
                            rig = selectedCharacter,
                            orientation = selectedOrientation,
                            preset = AnimationPresetType.IDLE,
                            animate = true,
                            customBitmap = customBitmap,
                            atlasSlices = atlasSlices
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedCharacter.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${filteredAnimations.size} Animations • ${selectedOrientation.tabLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Change Character Button (matching studio workflow)
                    OutlinedButton(
                        onClick = onChangeCharacter,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SilhouetteCardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SilhouetteCardSurface,
                            contentColor = StudioTextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("anim_lib_change_character_btn")
                    ) {
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        bottomBar = {
            // Sleek Compact Timing Strip (expandable for Duration/Speed/Loop fine-tuning)
            Surface(
                color = StudioCharcoal,
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .clickable { showTimingControls = !showTimingControls }
                            .testTag("anim_timing_toggle_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "Clip timing settings",
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Tap any card to apply • ${durationFrames}F • ${String.format(Locale.US, "%.1fx", speedMultiplier)} • ${if (loopAnimation) "Loop" else "Once"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (showTimingControls) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "Toggle clip timing sliders",
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (showTimingControls) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Duration: ${durationFrames}F",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary
                                )
                                Slider(
                                    value = durationFrames.toFloat(),
                                    onValueChange = { durationFrames = it.toInt() },
                                    valueRange = 24f..240f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = ElectricCyan,
                                        activeTrackColor = ElectricCyan
                                    )
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Speed: ${String.format(Locale.US, "%.1fx", speedMultiplier)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary
                                )
                                Slider(
                                    value = speedMultiplier,
                                    onValueChange = { speedMultiplier = (it * 10f).toInt() / 10f },
                                    valueRange = 0.4f..2.5f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AmberKeyframe,
                                        activeTrackColor = AmberKeyframe
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Loop", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                Switch(
                                    checked = loopAnimation,
                                    onCheckedChange = { loopAnimation = it },
                                    modifier = Modifier.testTag("anim_loop_switch")
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(2.dp))

            // 1. Search Animations Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.animations_search_hint),
                        color = StudioTextMuted
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = StudioTextSecondary)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("clear_anim_search_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = StudioTextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SilhouetteCardSurface,
                    unfocusedContainerColor = SilhouetteCardSurface,
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = SilhouetteCardBorder,
                    focusedTextColor = StudioTextPrimary,
                    unfocusedTextColor = StudioTextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_animations_input")
            )

            // 2. 5 Orientation Filter Tabs (FRONT | 3/4 FRONT | 3/4 BACK | BACK | SIDE)
            Surface(
                color = SilhouetteCardSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SilhouetteCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                LazyRow(
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(OrientationTabOrder, key = { it.name }) { orient ->
                        val isSelected = orient == selectedOrientation
                        Surface(
                            color = if (isSelected) OrientationTabActiveBg else Color.Transparent,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { selectedOrientation = orient }
                                .testTag("orient_chip_${orient.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = orient.tabLabel(),
                                    color = if (isSelected) OrientationTabActiveFg else StudioTextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 3. Quick Category Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(FullBodyAnimCategory.entries, key = { it.name }) { category ->
                    val isSelected = category == selectedCategory
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedCategory = category },
                        label = {
                            Text(
                                text = category.displayName,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SilhouetteCardSurface,
                            labelColor = StudioTextSecondary,
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.16f),
                            selectedLabelColor = ElectricCyan
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = SilhouetteCardBorder,
                            selectedBorderColor = ElectricCyan.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier.testTag("anim_category_${category.name.lowercase()}")
                    )
                }
            }

            // 4. 2-Column Live-Animated White Silhouette Grid
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = when {
                    maxWidth >= 860.dp -> 4
                    maxWidth >= 560.dp -> 3
                    else -> 2
                }
                if (filteredAnimations.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SearchOff,
                                contentDescription = null,
                                tint = StudioTextMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No matching animations",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextSecondary
                            )
                            TextButton(
                                onClick = {
                                    searchQuery = ""
                                    selectedCategory = FullBodyAnimCategory.ALL
                                },
                                modifier = Modifier.testTag("reset_anim_filters_btn")
                            ) {
                                Text("Reset Filters", color = ElectricCyan)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("full_body_animation_grid")
                    ) {
                        items(filteredAnimations, key = { it.id }) { animDef ->
                            FullBodyAnimationSilhouetteCard(
                                definition = animDef,
                                orientation = selectedOrientation,
                                clockSecondsProvider = { sharedClockSeconds },
                                speedMultiplier = speedMultiplier,
                                onClick = {
                                    onApplyAnimation(
                                        selectedOrientation,
                                        animDef.fallbackPreset,
                                        durationFrames,
                                        speedMultiplier,
                                        loopAnimation,
                                        animDef.id
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullBodyAnimationSilhouetteCard(
    definition: FullBodyAnimationDef,
    orientation: CharacterOrientation,
    clockSecondsProvider: () -> Float,
    speedMultiplier: Float,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SilhouetteCardSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SilhouetteCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(184.dp)
            .testTag("anim_card_${definition.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Centered Live-Animated White Full-Body Silhouette Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                FullBodySilhouetteCanvas(
                    definition = definition,
                    orientation = orientation,
                    clockSecondsProvider = clockSecondsProvider,
                    speedMultiplier = speedMultiplier
                )
            }

            Spacer(Modifier.height(4.dp))

            // Clean Animation Title Below Silhouette
            Text(
                text = definition.name,
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                lineHeight = 14.5.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
