package com.example.ui.screens.maker

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.KaitoCyberRunnerSvgCatalog
import com.example.data.LocalAssetStorage
import com.example.model.*
import com.example.ui.components.CharacterPreviewCanvas
import com.example.ui.theme.*

/**
 * Custom Character Setup Screen — Beginner-Friendly 5-Angle Studio:
 * - Interactive 5-Angle Starter Studio (`FRONT`, `3/4 FRONT`, `SIDE`, `3/4 BACK`, `BACK`) with live animated preview.
 * - Live interactive Kaito CyberRunner 5-Angle HD SVG Demo showcase card (zero squished badges).
 * - 1-tap offline `.zip` / `.svg` / `.fcchar.json` character pack importer.
 */
@Composable
fun CharacterSetupScreen(
    assetStorage: LocalAssetStorage? = null,
    onCreateWithPose: (AtlasPoseTemplate) -> Unit,
    onImportCharacterPack: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
    onOpenKaitoDemo: (AtlasPoseTemplate) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var importMessage by remember { mutableStateOf<String?>(null) }
    var selectedPose by remember { mutableStateOf(AtlasPoseTemplate.THREE_QUARTER_FRONT) }
    var kaitoPreviewPose by remember { mutableStateOf(AtlasPoseTemplate.FRONT) }

    val packImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportCharacterPack(uri) { msg -> importMessage = msg }
        }
    }

    val previewRig = remember {
        CharacterRigDefinition(
            id = "setup_template_preview",
            name = "Template Rig",
            category = CharacterCategory.DESI,
            skinColorHex = "#E8B78E",
            primaryColorHex = "#38BDF8",
            secondaryColorHex = "#1E293B",
            accentColorHex = "#F59E0B",
            hairColorHex = "#1E1B18",
            costumeStyle = HumanCostumeStyle.CASUAL_JACKET,
            hairStyle = HumanHairStyle.SIDE_PART
        )
    }

    // Real 5-angle Kaito CyberRunner HD SVG preview rig & live slices from LocalAssetStorage
    val thumbnailVersion = if (assetStorage != null) {
        assetStorage.thumbnailVersion.collectAsStateWithLifecycle().value
    } else 0
    val kaitoPreviewRig = remember(kaitoPreviewPose) {
        val orient = kaitoPreviewPose.defaultOrientation
        val cfg = KaitoCyberRunnerSvgCatalog.buildRigConfig(orient)
        CharacterRigDefinition(
            id = KaitoCyberRunnerSvgCatalog.CHARACTER_ID,
            name = KaitoCyberRunnerSvgCatalog.DISPLAY_NAME,
            category = CharacterCategory.LATEST,
            supportedOrientations = CharacterOrientation.entries,
            customImagePath = KaitoCyberRunnerSvgCatalog.assetUriForOrientation(orient),
            skeletonRig = SkeletonRigConfig(enabled = true, rigMode = CustomRigMode.ATLAS_RIG_PRO),
            spriteAtlasRig = cfg
        )
    }
    val kaitoAtlasPath = remember(kaitoPreviewPose) {
        KaitoCyberRunnerSvgCatalog.assetUriForOrientation(kaitoPreviewPose.defaultOrientation)
    }
    val kaitoSlices = remember(kaitoAtlasPath, thumbnailVersion, assetStorage) {
        assetStorage?.getCachedOrSliceAtlasThumbnail(kaitoAtlasPath)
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
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("char_setup_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = StudioTextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.character_setup_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioTextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "5-Angle System • 36-Slot SVG & PNG",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            packImportLauncher.launch(
                                arrayOf("application/zip", "application/json", "image/svg+xml", "text/plain", "*/*")
                            )
                        },
                        border = BorderStroke(1.dp, EmeraldLayer),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = StudioBadgeEmeraldBg.copy(alpha = 0.7f),
                            contentColor = EmeraldLayer
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("setup_import_pack_btn")
                    ) {
                        Icon(Icons.Rounded.FolderZip, null, tint = EmeraldLayer, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Import",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldLayer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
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
        ) {
            val isWide = maxWidth >= 740.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                importMessage?.let { msg ->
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
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { importMessage = null },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Dismiss", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        FiveAngleStudioStarterCard(
                            selectedPose = selectedPose,
                            previewRig = previewRig,
                            onSelectPose = { selectedPose = it },
                            onCreate = { onCreateWithPose(selectedPose) },
                            modifier = Modifier.weight(1.15f)
                        )
                        KaitoFiveAngleShowcaseCard(
                            selectedPose = kaitoPreviewPose,
                            kaitoRig = kaitoPreviewRig,
                            kaitoSlices = kaitoSlices,
                            onSelectPose = { kaitoPreviewPose = it },
                            onOpenDemo = { onOpenKaitoDemo(kaitoPreviewPose) },
                            modifier = Modifier.weight(0.85f)
                        )
                    }
                } else {
                    // Phone Portrait: Primary 5-Angle Interactive Studio Card first, then Kaito Live SVG Showcase
                    FiveAngleStudioStarterCard(
                        selectedPose = selectedPose,
                        previewRig = previewRig,
                        onSelectPose = { selectedPose = it },
                        onCreate = { onCreateWithPose(selectedPose) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    KaitoFiveAngleShowcaseCard(
                        selectedPose = kaitoPreviewPose,
                        kaitoRig = kaitoPreviewRig,
                        kaitoSlices = kaitoSlices,
                        onSelectPose = { kaitoPreviewPose = it },
                        onOpenDemo = { onOpenKaitoDemo(kaitoPreviewPose) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Offline Studio Capabilities Strip (Beginner-friendly guide)
                OfflineWorkflowCapabilitiesCard(
                    onImportPack = {
                        packImportLauncher.launch(
                            arrayOf("application/zip", "application/json", "image/svg+xml", "text/plain", "*/*")
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun FiveAngleStudioStarterCard(
    selectedPose: AtlasPoseTemplate,
    previewRig: CharacterRigDefinition,
    onSelectPose: (AtlasPoseTemplate) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = poseAccentColor(selectedPose)
    val previewPreset = when (selectedPose) {
        AtlasPoseTemplate.FRONT -> AnimationPresetType.TALKING
        AtlasPoseTemplate.THREE_QUARTER_FRONT -> AnimationPresetType.WAVING
        AtlasPoseTemplate.SIDE -> AnimationPresetType.WALK
        AtlasPoseTemplate.THREE_QUARTER_BACK -> AnimationPresetType.WALK
        AtlasPoseTemplate.BACK -> AnimationPresetType.IDLE
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = StudioHeroNavy,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.testTag("pose_template_card_${selectedPose.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row: Clean title + non-wrapping 5-angle pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Start New Character",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Pick your starting angle — switch all 5 anytime in studio",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        maxLines = 2
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = StudioActivePillBlue.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = "5 ANGLES",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Interactive 5-Angle Selector Bar (48.dp touch target height, zero text wrap!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AtlasPoseTemplate.entries.forEach { pose ->
                    val isSelected = pose == selectedPose
                    val pillAccent = poseAccentColor(pose)
                    Surface(
                        onClick = { onSelectPose(pose) },
                        color = if (isSelected) pillAccent.copy(alpha = 0.18f) else StudioPanel,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) pillAccent else StudioBorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("setup_angle_tab_${pose.id}")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) pillAccent else StudioTextMuted.copy(alpha = 0.4f))
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = pose.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) StudioTextPrimary else StudioTextSecondary,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Live Animated 5-Angle Preview Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF162135), StudioStageInset)
                        )
                    )
            ) {
                CharacterPreviewCanvas(
                    rig = previewRig,
                    orientation = selectedPose.defaultOrientation,
                    preset = previewPreset,
                    animate = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 6.dp)
                )

                Surface(
                    color = StudioObsidian.copy(alpha = 0.84f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = selectedPose.badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = StudioObsidian.copy(alpha = 0.80f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "36 Slots • 5-Angle IK",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Active Angle Details
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = selectedPose.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = selectedPose.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }

            // Warm Signature Studio CTA Button (52.dp height)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(StudioFlameStart, StudioFlameEnd)))
                    .clickable(onClick = onCreate)
                    .testTag("create_pose_${selectedPose.id}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = StudioObsidian,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Create ${selectedPose.displayName} Character",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioObsidian,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun KaitoFiveAngleShowcaseCard(
    selectedPose: AtlasPoseTemplate,
    kaitoRig: CharacterRigDefinition,
    kaitoSlices: Map<AtlasPartSlot, android.graphics.Bitmap>?,
    onSelectPose: (AtlasPoseTemplate) -> Unit,
    onOpenDemo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = StudioCard,
        border = BorderStroke(1.2.dp, EmeraldLayer.copy(alpha = 0.6f)),
        modifier = modifier.testTag("setup_kaito_showcase_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live animated Kaito HD SVG mini-stage
                Box(
                    modifier = Modifier
                        .width(116.dp)
                        .height(166.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF152536), StudioHeroDeep)
                            )
                        )
                ) {
                    CharacterPreviewCanvas(
                        rig = kaitoRig,
                        orientation = selectedPose.defaultOrientation,
                        preset = if (selectedPose == AtlasPoseTemplate.SIDE) {
                            AnimationPresetType.WALK
                        } else {
                            AnimationPresetType.IDLE
                        },
                        animate = true,
                        atlasSlices = kaitoSlices,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 4.dp)
                    )
                    Surface(
                        color = StudioObsidian.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = selectedPose.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldLayer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                // Right column — clean stacked hierarchy (NEVER squishes badges vertically!)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = StudioBadgeEmeraldBg,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.55f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = EmeraldLayer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "5-ANGLE HD SVG DEMO",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldLayer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Text(
                        text = "Kaito CyberRunner",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "Ready-to-edit 36-slot anime vector rig. Spin all 5 angles live, recolor outfits & test animations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )

                    // Interactive 5-angle mini-pills to spin Kaito right inside Setup!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        AtlasPoseTemplate.entries.forEach { pose ->
                            val active = pose == selectedPose
                            Surface(
                                onClick = { onSelectPose(pose) },
                                color = if (active) StudioBadgeEmeraldBg else StudioPanel,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) EmeraldLayer else StudioBorderSubtle
                                ),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("setup_kaito_angle_${pose.id}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 9.dp)
                                ) {
                                    Text(
                                        text = pose.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) EmeraldLayer else StudioTextSecondary,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onOpenDemo,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldLayer,
                    contentColor = StudioObsidian
                ),
                shape = RoundedCornerShape(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("setup_open_kaito_demo_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Open Kaito Demo (${selectedPose.displayName})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OfflineWorkflowCapabilitiesCard(
    onImportPack: () -> Unit
) {
    Surface(
        color = StudioPanel,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "100% Offline Studio Tools Included",
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CapabilityPill(
                    icon = Icons.Rounded.ContentCut,
                    label = "PNG Slicer",
                    accent = ElectricCyan,
                    modifier = Modifier.weight(1f)
                )
                CapabilityPill(
                    icon = Icons.Rounded.Brush,
                    label = "36-Slot SVG",
                    accent = EmeraldLayer,
                    modifier = Modifier.weight(1f)
                )
                CapabilityPill(
                    icon = Icons.Rounded.Palette,
                    label = "Recolor Pro",
                    accent = AmberKeyframe,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedButton(
                onClick = onImportPack,
                border = BorderStroke(1.dp, StudioBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = StudioCard,
                    contentColor = StudioTextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("setup_import_footer_btn")
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Import .ZIP Pack, .SVG Atlas, or .fcchar.json",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CapabilityPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun poseAccentColor(pose: AtlasPoseTemplate): Color = when (pose) {
    AtlasPoseTemplate.FRONT -> EmeraldLayer
    AtlasPoseTemplate.THREE_QUARTER_FRONT -> ElectricCyan
    AtlasPoseTemplate.SIDE -> AmberKeyframe
    AtlasPoseTemplate.THREE_QUARTER_BACK -> VioletLayer
    AtlasPoseTemplate.BACK -> OrangeLayer
}
