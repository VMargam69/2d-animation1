package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.KaitoCyberRunnerSvgCatalog
import com.example.data.LocalAssetStorage
import com.example.engine.SvgAtlasRenderer
import com.example.model.*
import com.example.ui.components.CharacterPreviewCanvas
import com.example.ui.theme.*
import java.util.UUID

@Composable
fun CharacterLibraryScreen(
    characters: List<CharacterRigDefinition>,
    assetStorage: LocalAssetStorage,
    onSelectCharacter: (CharacterRigDefinition) -> Unit,
    onTogglePin: (CharacterRigDefinition) -> Unit,
    onSaveCharacter: (CharacterRigDefinition) -> Unit,
    onDeleteCharacter: (CharacterRigDefinition) -> Unit,
    onImportSpriteUri: (Uri, (String) -> Unit) -> Unit,
    onOpenCharacterMakerSetup: () -> Unit,
    onEditAtlasCharacter: (CharacterRigDefinition) -> Unit,
    onImportCharacterPack: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
    isReplaceMode: Boolean = false,
    projectCount: Int? = null,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val bitmapVersion by assetStorage.bitmapVersion.collectAsStateWithLifecycle()
    val thumbnailVersion by assetStorage.thumbnailVersion.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CharacterCategory.ALL) }
    var editingCharacter by remember { mutableStateOf<CharacterRigDefinition?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var importBanner by remember { mutableStateOf<String?>(null) }

    val packImporterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportCharacterPack(uri) { msg -> importBanner = msg }
        }
    }

    val filteredCharacters = remember(characters, searchQuery, selectedCategory) {
        characters.filter { char ->
            val matchesQuery = searchQuery.isBlank() ||
                char.name.contains(searchQuery, ignoreCase = true) ||
                char.category.displayName.contains(searchQuery, ignoreCase = true) ||
                char.bodyType.displayName.contains(searchQuery, ignoreCase = true)

            val matchesCategory = when (selectedCategory) {
                CharacterCategory.ALL -> true
                CharacterCategory.PINNED -> char.isPinned
                CharacterCategory.LATEST -> char.isLatest || char.isCustom
                else -> char.category == selectedCategory
            }
            matchesQuery && matchesCategory
        }
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(
                color = StudioCharcoal,
                border = BorderStroke(1.dp, StudioBorderSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (isReplaceMode) Icons.Rounded.SwapHoriz else Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = if (isReplaceMode) "Replace Character" else stringResource(R.string.characters_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedButton(
                        onClick = {
                            packImporterLauncher.launch(
                                arrayOf("application/zip", "application/json", "image/svg+xml", "text/plain", "*/*")
                            )
                        },
                        border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.85f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = StudioBadgeEmeraldBg.copy(alpha = 0.7f),
                            contentColor = EmeraldLayer
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("import_character_pack_btn")
                    ) {
                        Icon(
                            Icons.Rounded.FolderZip,
                            contentDescription = null,
                            tint = EmeraldLayer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Import",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldLayer,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = {
                            isCreatingNew = true
                            editingCharacter = CharacterRigDefinition(
                                id = UUID.randomUUID().toString(),
                                name = "Custom Character",
                                category = CharacterCategory.DESI,
                                isCustom = true,
                                isLatest = true
                            )
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("quick_procedural_char_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Quick procedural or single-PNG rig",
                            tint = AmberKeyframe,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("close_character_library_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.nav_close),
                            tint = StudioTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp)
        ) {
            val columns = when {
                maxWidth >= 840.dp -> 4
                maxWidth >= 580.dp -> 3
                else -> 2
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                importBanner?.let { msg ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "import_banner") {
                        Surface(
                            color = ElectricCyanDim,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { importBanner = null },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        "Dismiss import status",
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // FrameCraft Studio 2D Hero Banner Card (matching clean visual design mockup)
                item(span = { GridItemSpan(maxLineSpan) }, key = "hero_banner") {
                    CharacterMakerHeroBanner(
                        badgeCountText = if (projectCount != null && projectCount > 0) {
                            "$projectCount PROJECTS"
                        } else {
                            "${characters.size} RIGS"
                        },
                        onCreateCharacter = onOpenCharacterMakerSetup
                    )
                }

                // Clean Rounded Search Bar
                item(span = { GridItemSpan(maxLineSpan) }, key = "search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                stringResource(R.string.characters_search_hint),
                                color = StudioTextMuted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = StudioTextSecondary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        Icons.Rounded.Clear,
                                        contentDescription = "Clear search",
                                        tint = StudioTextSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = StudioPanel,
                            unfocusedContainerColor = StudioPanel,
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = StudioBorder,
                            focusedTextColor = StudioTextPrimary,
                            unfocusedTextColor = StudioTextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_characters_input")
                    )
                }

                // Horizontally Scrollable Sleek Category Filter Pills
                item(span = { GridItemSpan(maxLineSpan) }, key = "category_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(CharacterCategory.entries, key = { it.name }) { cat ->
                            val selected = cat == selectedCategory
                            Surface(
                                onClick = { selectedCategory = cat },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) StudioActivePillBlue else StudioPanel,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ElectricCyan else StudioBorderSubtle
                                ),
                                modifier = Modifier
                                    .height(38.dp)
                                    .testTag("char_cat_${cat.name.lowercase()}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                ) {
                                    if (cat == CharacterCategory.PINNED) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = null,
                                            tint = if (selected) ElectricCyan else AmberKeyframe,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = cat.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) StudioTextPrimary else StudioTextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredCharacters.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.PersonSearch,
                                    contentDescription = null,
                                    tint = StudioTextMuted,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    "No matching characters",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioTextSecondary
                                )
                                Text(
                                    "Try another category or create a custom local character.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextMuted
                                )
                            }
                        }
                    }
                } else {
                    items(filteredCharacters, key = { it.id }) { character ->
                        CharacterCard(
                            character = character,
                            assetStorage = assetStorage,
                            bitmapVersion = bitmapVersion,
                            thumbnailVersion = thumbnailVersion,
                            onSelect = { onSelectCharacter(character) },
                            onEdit = { onEditAtlasCharacter(character) },
                            onTogglePin = { onTogglePin(character) }
                        )
                    }
                }
            }
        }
    }

    editingCharacter?.let { target ->
        CustomCharacterStudioDialog(
            initialCharacter = target,
            isNew = isCreatingNew,
            assetStorage = assetStorage,
            onImportSpriteUri = onImportSpriteUri,
            onDismiss = { editingCharacter = null },
            onSave = { updated ->
                onSaveCharacter(updated)
                editingCharacter = null
            },
            onDelete = if (target.isCustom && !isCreatingNew) {
                {
                    onDeleteCharacter(target)
                    editingCharacter = null
                }
            } else null
        )
    }
}

@Composable
private fun CharacterMakerHeroBanner(
    badgeCountText: String,
    onCreateCharacter: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = StudioHeroNavy,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 166.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(StudioHeroNavy, StudioHeroDeep, Color(0xFF10192D))
                    )
                )
        ) {
            // Right-side glowing isometric 2D rig illustration smoothly blended into dark slate
            Image(
                painter = painterResource(R.drawable.banner_character_studio_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.54f)
                    .height(178.dp)
            )
            // Seamless horizontal fade mask so text on left stays crisp and legible
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to StudioHeroNavy,
                            0.46f to StudioHeroNavy.copy(alpha = 0.94f),
                            0.66f to StudioHeroNavy.copy(alpha = 0.40f),
                            1.0f to Color.Transparent
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = StudioBadgeAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioFlameStart.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = "STUDIO 2D",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioFlameStart,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = StudioBadgeEmeraldBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badgeCountText,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldLayer,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "FrameCraft",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = StudioTextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "2D Custom Character Maker",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(2.dp))

                // Vibrant Warm-Orange Pill CTA Button
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(StudioFlameStart, StudioFlameEnd)
                            )
                        )
                        .clickable(onClick = onCreateCharacter)
                        .testTag("create_character_button")
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = StudioObsidian,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Create Character",
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioObsidian,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CharacterCard(
    character: CharacterRigDefinition,
    assetStorage: LocalAssetStorage,
    bitmapVersion: Int,
    thumbnailVersion: Int,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit
) {
    val isAtlasPro = character.spriteAtlasRig != null || character.skeletonRig?.rigMode == CustomRigMode.ATLAS_RIG_PRO
    val isHdSvg = character.spriteAtlasRig?.isSvgMode == true ||
        SvgAtlasRenderer.isSvgPath(character.customImagePath)
    val hasMultiAngle = KaitoCyberRunnerSvgCatalog.isKaitoAssetPath(character.customImagePath) ||
        character.spriteAtlasRig?.hasMultiAngleAtlases == true

    var previewOrientation by remember(character.id) {
        mutableStateOf(
            character.spriteAtlasRig?.poseTemplate?.defaultOrientation ?: CharacterOrientation.FRONT
        )
    }

    val resolvedAtlasPath = remember(character.customImagePath, character.spriteAtlasRig, previewOrientation) {
        character.spriteAtlasRig?.resolveAtlasPathFor(previewOrientation, character.customImagePath)
            ?: KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(character.customImagePath, previewOrientation)
    }
    val atlasSlices = remember(resolvedAtlasPath, isAtlasPro, thumbnailVersion) {
        if (isAtlasPro) assetStorage.getCachedOrSliceAtlasThumbnail(resolvedAtlasPath) else null
    }
    val customBitmap = remember(character.customImagePath, isAtlasPro, bitmapVersion) {
        if (!isAtlasPro) assetStorage.getCachedOrRequestBitmap(character.customImagePath, null, maxDimension = 512) else null
    }
    val hasSkeleton = character.skeletonRig?.enabled == true && character.customImagePath != null

    val badgeLabel = when {
        hasMultiAngle && isHdSvg -> "5-Angle SVG"
        hasMultiAngle -> "5-Angle Rig"
        isHdSvg -> "HD SVG"
        isAtlasPro -> "Atlas Pro"
        hasSkeleton -> "PNG Rig"
        else -> character.category.displayName
    }
    val badgeColor = when {
        isHdSvg -> EmeraldLayer
        isAtlasPro || hasSkeleton -> ElectricCyan
        else -> AmberKeyframe
    }

    val cardBorderColor = when {
        isHdSvg -> EmeraldLayer.copy(alpha = 0.58f)
        character.isPinned -> AmberKeyframe.copy(alpha = 0.72f)
        character.category == CharacterCategory.DESI ||
            character.category == CharacterCategory.ANIMALS ||
            character.category == CharacterCategory.VEHICLES -> AmberKeyframe.copy(alpha = 0.34f)
        else -> StudioBorderSubtle
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioCard,
        border = BorderStroke(1.2.dp, cardBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("character_card_${character.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Dedicated top strip ABOVE thumbnail so badges & buttons never cover the character's head
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(0.9.dp, badgeColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(StudioPanel)
                            .clickable(onClick = onTogglePin)
                            .testTag("pin_char_${character.id}")
                    ) {
                        Icon(
                            imageVector = if (character.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin character",
                            tint = if (character.isPinned) AmberKeyframe else StudioTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(StudioPanel)
                            .clickable(onClick = onEdit)
                            .testTag("edit_char_${character.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit character",
                            tint = StudioTextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Clean inset dark character stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(StudioPanel, StudioStageInset)
                        )
                    )
            ) {
                CharacterPreviewCanvas(
                    rig = character,
                    orientation = previewOrientation,
                    preset = AnimationPresetType.IDLE,
                    animate = false,
                    customBitmap = customBitmap,
                    atlasSlices = atlasSlices,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 4.dp)
                )
            }

            Text(
                text = character.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Interactive 5-angle pills — tap any pill to preview that orientation live on the card
            val displayOrientations = remember(character.supportedOrientations, isAtlasPro) {
                if (isAtlasPro || character.supportedOrientations.size >= 5) {
                    CharacterOrientation.entries
                } else {
                    character.supportedOrientations
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(displayOrientations) { orient ->
                    val isSelectedAngle = orient == previewOrientation
                    Surface(
                        onClick = { previewOrientation = orient },
                        color = if (isSelectedAngle) {
                            if (isHdSvg) StudioBadgeEmeraldBg else StudioActivePillBlue
                        } else {
                            StudioPanel
                        },
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSelectedAngle) {
                                if (isHdSvg) EmeraldLayer else ElectricCyan
                            } else {
                                StudioBorderSubtle
                            }
                        )
                    ) {
                        Text(
                            text = orient.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelectedAngle) StudioTextPrimary else StudioTextSecondary,
                            fontWeight = if (isSelectedAngle) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
