package com.example.ui.screens.maker

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LocalAssetStorage
import com.example.engine.AndroidSvgComplianceValidator
import com.example.engine.AssembledSvgConverter
import com.example.engine.CharacterRecolorAndroid
import com.example.engine.CharacterRecolorCore
import com.example.engine.OutfitGarmentZone
import com.example.engine.PngFcMeta
import com.example.engine.PngFcMetaCodec
import com.example.engine.ProceduralRigRenderer
import com.example.engine.RecolorBackupSnapshot
import com.example.engine.SlotProEditorCore
import com.example.engine.SpriteAtlasEngine
import com.example.engine.SvgAtlasRenderer
import com.example.model.*
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Complete Offline-First Pixel-Perfect Custom Character Maker & Sprite-Sheet Studio:
 * - 2-Mode Toggle: Workspace Mode (Drag OFF: pan/pinch-zoom) vs Part Edit Mode (Drag ON: move/scale/rotate + Lock Part).
 * - Supports BOTH transparent PNG and vector SVG per part or as a full 2048x2048 / 4096x4096 atlas.
 * - Live Pose/Expression tester (Idle, Walk, Run, Eye Close, Talk 1-10, Hand Poses, MTH1-MTH4).
 * - Clean ExportTex (auto-hides BG, Chart, borders, and Preview) + Import/Export Code (.fcchar.json / .svg).
 */
@Composable
fun CharacterMakerScreen(
    initialPose: AtlasPoseTemplate,
    existingCharacter: CharacterRigDefinition?,
    assetStorage: LocalAssetStorage,
    onSaveCharacter: (CharacterRigDefinition) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()

    var config by remember(existingCharacter?.id, initialPose) {
        val isBundledKaito = existingCharacter?.id == com.example.data.KaitoCyberRunnerSvgCatalog.CHARACTER_ID
        val existingAtlas = existingCharacter?.spriteAtlasRig
        mutableStateOf(
            when {
                isBundledKaito -> com.example.data.KaitoCyberRunnerSvgCatalog.buildRigConfig(initialPose.defaultOrientation)
                existingAtlas != null -> existingAtlas.copy(poseTemplate = initialPose)
                else -> SpriteAtlasRigConfig(
                    poseTemplate = initialPose,
                    resolutionPx = 2048,
                    textureName = existingCharacter?.name?.ifBlank { "CustomHero" } ?: "CustomHero",
                    importedFullSheetPath = existingCharacter?.customImagePath
                )
            }
        )
    }

    var selectedResolution by remember(config.resolutionPx) {
        mutableStateOf(AtlasResolution.fromPx(config.resolutionPx))
    }
    var testAnimation by remember { mutableStateOf(MakerTestAnimation.IDLE) }
    var testAnimMenuExpanded by remember { mutableStateOf(false) }

    // Left workspace toggles
    var isDragPartMode by remember { mutableStateOf(false) }
    var showBgGuide by remember { mutableStateOf(true) }
    var showChartGrid by remember { mutableStateOf(true) }
    var showImportedSheet by remember { mutableStateOf(true) }

    // Right panel toggles
    var previewEnabled by remember { mutableStateOf(true) }
    var bodyPartsExpanded by remember { mutableStateOf(true) }
    var showCodeDialog by remember { mutableStateOf(false) }
    var showRigFitDialog by remember { mutableStateOf(false) }
    var showPngSlicer by remember { mutableStateOf(false) }
    var showRecolorDialog by remember { mutableStateOf(false) }
    var showAuditDialog by remember { mutableStateOf(false) }
    var editingProSlot by remember { mutableStateOf<AtlasPartSlot?>(null) }

    var selectedSlot by remember { mutableStateOf<AtlasPartSlot?>(AtlasPartSlot.HEAD) }
    var pendingImportSlot by remember { mutableStateOf<AtlasPartSlot?>(null) }
    var recolorBackup by remember { mutableStateOf<RecolorBackupSnapshot?>(null) }
    var focusSlotTrigger by remember { mutableStateOf<Pair<AtlasPartSlot, Int>?>(null) }

    var statusBanner by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    // Decoded bitmaps (strictly populated on Dispatchers.IO — never decoded inside DrawScope)
    var importedSheetBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var importedSheetSlices by remember { mutableStateOf<Map<AtlasPartSlot, Bitmap>>(emptyMap()) }
    var individualPartBitmaps by remember { mutableStateOf<Map<AtlasPartSlot, Bitmap>>(emptyMap()) }

    var activeAngle by remember(existingCharacter?.id, initialPose) {
        mutableStateOf(initialPose.defaultOrientation)
    }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val isKaitoDemoLoaded = remember(config.importedFullSheetPath, config.textureName, config.angleAtlasPaths) {
        com.example.data.KaitoCyberRunnerSvgCatalog.isKaitoAssetPath(config.importedFullSheetPath) ||
            config.angleAtlasPaths.values.any { com.example.data.KaitoCyberRunnerSvgCatalog.isKaitoAssetPath(it) } ||
            config.textureName.equals(com.example.data.KaitoCyberRunnerSvgCatalog.TEXTURE_NAME, ignoreCase = true)
    }

    // Auto-hydrate inlineAtlasSvg for bundled/local SVG characters so Recolor & SVG Audit work out of the box
    LaunchedEffect(config.importedFullSheetPath) {
        val path = config.importedFullSheetPath
        if (!path.isNullOrBlank() && SvgAtlasRenderer.isSvgPath(path) && config.inlineAtlasSvg.isNullOrBlank()) {
            val loadedSvg = withContext(Dispatchers.IO) {
                assetStorage.readSvgTextFromPath(path)
            }
            if (!loadedSvg.isNullOrBlank()) {
                val detected = AtlasSchemaEngine.detectSchemaFromSvg(loadedSvg)
                config = config.copy(
                    inlineAtlasSvg = loadedSvg,
                    renderMode = "SVG",
                    schemaType = detected.id
                )
            }
        }
    }

    // Async load imported full sprite sheet + slice cache on Dispatchers.IO (schema & fcMeta box aware)
    LaunchedEffect(config.importedFullSheetPath, selectedResolution, config.schemaType, config.slotBoxes) {
        val path = config.importedFullSheetPath
        val activeSchema = config.resolvedSchema
        val customBoxes = config.slotBoxes
        if (path.isNullOrBlank()) {
            importedSheetBitmap = null
            importedSheetSlices = emptyMap()
        } else {
            val targetPx = selectedResolution.px.coerceIn(2048, 4096)
            val loaded = withContext(Dispatchers.IO) {
                val bmp = assetStorage.loadBitmapFromFile(path, maxDimension = targetPx)
                val slices = bmp?.let {
                    SpriteAtlasEngine.sliceAtlasIntoParts(
                        atlasBitmap = it,
                        schema = activeSchema,
                        customBoxes = customBoxes
                    )
                } ?: emptyMap()
                bmp to slices
            }
            importedSheetBitmap = loaded.first
            importedSheetSlices = loaded.second
        }
    }

    // Async load individual part bitmaps on Dispatchers.IO whenever part paths change
    val partPathsSignature = remember(config.placements) {
        config.placements.entries.sortedBy { it.key }.joinToString("|") { "${it.key}:${it.value.partImagePath}" }
    }
    LaunchedEffect(partPathsSignature) {
        val placementsCopy = config.placements
        val decodedMap = withContext(Dispatchers.IO) {
            val out = LinkedHashMap<AtlasPartSlot, Bitmap>()
            for (slot in AtlasPartSlot.entries) {
                val path = placementsCopy[slot.id]?.partImagePath ?: continue
                val bmp = assetStorage.loadBitmapFromFile(path, maxDimension = 768)
                if (bmp != null && !bmp.isRecycled) {
                    out[slot] = bmp
                }
            }
            out
        }
        individualPartBitmaps = decodedMap
    }

    // Assemble O(1) live rig preview slices respecting every part's visibility checkbox
    val livePreviewSlices = remember(individualPartBitmaps, importedSheetSlices, showImportedSheet, config.placements) {
        val merged = LinkedHashMap<AtlasPartSlot, Bitmap>()
        for (slot in AtlasPartSlot.entries) {
            if (!config.isSlotVisible(slot)) continue
            val individual = individualPartBitmaps[slot]
            if (individual != null && !individual.isRecycled) {
                merged[slot] = individual
            } else if (showImportedSheet) {
                val fromSheet = importedSheetSlices[slot]
                if (fromSheet != null && !fromSheet.isRecycled) {
                    merged[slot] = fromSheet
                }
            }
        }
        merged
    }

    // Zero-permission SAF OpenDocument picker supporting BOTH transparent PNG/WebP and vector SVG parts
    val partAssetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetSlot = pendingImportSlot ?: return@rememberLauncherForActivityResult
        pendingImportSlot = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            val imported = assetStorage.importUriToOfflineStorage(uri, preferredType = null)
            if (imported != null) {
                val isSvg = SvgAtlasRenderer.isSvgPath(imported.filePath) ||
                    imported.mimeType.contains("svg", ignoreCase = true)
                val inlineSvg = if (isSvg) {
                    withContext(Dispatchers.IO) { assetStorage.readSvgTextFromPath(imported.filePath) }
                } else null
                val cur = config.placementFor(targetSlot)
                config = config.copy(
                    renderMode = if (isSvg) "SVG" else config.renderMode,
                    placements = config.placements + (targetSlot.id to cur.copy(
                        partImagePath = imported.filePath,
                        svgInline = inlineSvg,
                        visible = true,
                        locked = false,
                        offsetX = 0f,
                        offsetY = 0f,
                        scale = 1f,
                        rotationDeg = 0f
                    ))
                )
                selectedSlot = targetSlot
                statusBanner = "Imported ${targetSlot.label} (${if (isSvg) "HD SVG" else "PNG"})"
            } else {
                statusBanner = "Could not import PNG/SVG for ${targetSlot.label}"
            }
            isBusy = false
        }
    }

    // Zero-permission SAF OpenDocument picker for ImportTex (full 2048/4096 PNG/WebP or crisp SVG atlas)
    val fullSheetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            val imported = assetStorage.importUriToOfflineStorage(uri, preferredType = null)
            if (imported != null) {
                val isSvg = SvgAtlasRenderer.isSvgPath(imported.filePath) ||
                    imported.mimeType.contains("svg", ignoreCase = true)
                val cleanedImportedName = imported.displayName
                    .replace(Regex("[_\\-]+"), " ")
                    .trim()
                val shouldAdoptImportedName = config.textureName.isBlank() ||
                    config.textureName.equals("CustomHero", ignoreCase = true) ||
                    (existingCharacter != null && !existingCharacter.isCustom &&
                        config.textureName.equals(existingCharacter.name, ignoreCase = true))
                val resolvedName = if (shouldAdoptImportedName && cleanedImportedName.isNotBlank()) {
                    cleanedImportedName
                } else {
                    config.textureName.ifBlank { cleanedImportedName.ifBlank { "CustomHero" } }
                }
                if (isSvg) {
                    val rawInlineSvg = withContext(Dispatchers.IO) {
                        assetStorage.readSvgTextFromPath(imported.filePath)
                    }
                    // Auto-detect raw assembled data-pivot SVG and pack into 36-slot studio_v1 vector atlas
                    val conversion = if (!rawInlineSvg.isNullOrBlank() && AssembledSvgConverter.isRawAssembledPivotSvg(rawInlineSvg)) {
                        AssembledSvgConverter.convertAssembledSvgToStudioAtlas(rawInlineSvg, resolvedName)
                            .takeIf { it.converted }
                    } else null
                    val finalSvgText = conversion?.atlasSvg ?: rawInlineSvg
                    val finalPath = if (conversion != null) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val targetFile = File(imported.filePath)
                                targetFile.writeText(conversion.atlasSvg, Charsets.UTF_8)
                                targetFile.absolutePath
                            }.getOrElse { imported.filePath }
                        }
                    } else imported.filePath
                    val detectedSchema = if (conversion != null) {
                        AtlasSchemaType.STUDIO_V1_36
                    } else {
                        AtlasSchemaEngine.detectSchemaFromSvg(finalSvgText)
                    }
                    showImportedSheet = true
                    config = config.withAngleAtlas(
                        orientation = activeAngle,
                        path = finalPath,
                        inlineSvg = finalSvgText
                    ).copy(
                        renderMode = "SVG",
                        schemaType = detectedSchema.id,
                        slotBoxes = emptyMap(),
                        textureName = resolvedName
                    )
                    statusBanner = if (conversion != null) {
                        "Auto-converted assembled pivot SVG -> 36-slot Studio Pro Atlas (${conversion.packedSlots.size} slots)"
                    } else {
                        "Imported HD SVG atlas \"$resolvedName\" (${detectedSchema.displayName})"
                    }
                } else {
                    val (w, h) = assetStorage.inspectImageDimensions(imported.filePath)
                    val validation = SpriteAtlasEngine.validateAtlasDimensions(w, h)
                    val extractedMeta = withContext(Dispatchers.IO) {
                        runCatching {
                            val bytes = File(imported.filePath).readBytes()
                            PngFcMetaCodec.extractFcMetaFromPngBytes(bytes)
                        }.getOrNull()
                    }
                    selectedResolution = validation.recommendedResolution
                    showImportedSheet = true
                    if (extractedMeta != null) {
                        val restoredSchema = AtlasSchemaType.fromId(extractedMeta.schema)
                        config = config.withAngleAtlas(
                            orientation = activeAngle,
                            path = imported.filePath,
                            inlineSvg = null
                        ).copy(
                            renderMode = "PNG",
                            resolutionPx = validation.recommendedResolution.px,
                            textureName = extractedMeta.name.ifBlank { resolvedName },
                            schemaType = restoredSchema.id,
                            rigFit = extractedMeta.rigFit.sanitized(),
                            slotBoxes = extractedMeta.boxes
                        )
                        statusBanner = "Restored lossless fcMeta PNG (${restoredSchema.displayName}, ${extractedMeta.boxes.size} exact boxes + Rig Fit)"
                    } else {
                        config = config.withAngleAtlas(
                            orientation = activeAngle,
                            path = imported.filePath,
                            inlineSvg = null
                        ).copy(
                            renderMode = "PNG",
                            resolutionPx = validation.recommendedResolution.px,
                            textureName = resolvedName,
                            slotBoxes = emptyMap()
                        )
                        statusBanner = validation.message
                    }
                }
            } else {
                statusBanner = "Could not import PNG/SVG sprite sheet"
            }
            isBusy = false
        }
    }

    fun runExportAtlas(saveToLibraryAfter: Boolean) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val resPx = selectedResolution.px
                val cleanConfig = config.copy(
                    resolutionPx = resPx,
                    textureName = config.textureName.trim().ifBlank { "CustomHero" },
                    rigFit = config.rigFit.sanitized()
                )
                val result = withContext(Dispatchers.IO) {
                    val fullSheetForExport = if (showImportedSheet && !cleanConfig.importedFullSheetPath.isNullOrBlank()) {
                        assetStorage.loadBitmapFromFile(cleanConfig.importedFullSheetPath, maxDimension = resPx)
                    } else null
                    val exportParts = LinkedHashMap<AtlasPartSlot, Bitmap>()
                    for (slot in AtlasSchemaEngine.slotsForSchema(cleanConfig.resolvedSchema)) {
                        val p = cleanConfig.placementFor(slot)
                        if (!p.visible || p.partImagePath.isNullOrBlank()) continue
                        val bmp = assetStorage.loadBitmapFromFile(p.partImagePath, maxDimension = 1536)
                        if (bmp != null && !bmp.isRecycled) {
                            exportParts[slot] = bmp
                        }
                    }
                    // Clean transparent PNG — Preview, BG, Chart, and borders are automatically excluded
                    val atlasBitmap = SpriteAtlasEngine.composeCleanAtlasBitmap(
                        config = cleanConfig,
                        resolutionPx = resPx,
                        importedSheetBitmap = fullSheetForExport,
                        partBitmapsBySlot = exportParts
                    )
                    val activeBoxes = LinkedHashMap<String, AtlasSlotBox>()
                    for (slot in AtlasSchemaEngine.slotsForSchema(cleanConfig.resolvedSchema)) {
                        activeBoxes[slot.id] = AtlasSchemaEngine.boxForSlot(slot, cleanConfig.resolvedSchema, cleanConfig.slotBoxes)
                    }
                    val fcMeta = PngFcMeta(
                        v = 1,
                        name = cleanConfig.textureName,
                        angle = cleanConfig.poseTemplate.defaultOrientation.name,
                        schema = cleanConfig.resolvedSchema.id,
                        rigFit = cleanConfig.rigFit,
                        boxes = activeBoxes
                    )
                    val exported = assetStorage.exportTransparentAtlasPng(
                        bitmap = atlasBitmap,
                        textureName = cleanConfig.textureName,
                        saveToGallery = !saveToLibraryAfter,
                        fcMeta = fcMeta
                    )
                    atlasBitmap.recycle()
                    exported
                }

                if (result == null) {
                    statusBanner = "Export failed — check available device storage."
                    return@launch
                }

                if (saveToLibraryAfter) {
                    val editingBundled = existingCharacter != null && !existingCharacter.isCustom
                    val baseId = if (existingCharacter != null && existingCharacter.isCustom) {
                        existingCharacter.id
                    } else {
                        "custom_${UUID.randomUUID().toString().take(12)}"
                    }
                    val finalCharName = if (editingBundled &&
                        cleanConfig.textureName.equals(existingCharacter.name, ignoreCase = true)
                    ) {
                        "${cleanConfig.textureName} Custom"
                    } else {
                        cleanConfig.textureName
                    }
                    val mergedAnglePaths = LinkedHashMap(cleanConfig.angleAtlasPaths).apply {
                        put(activeAngle.name, result.internalPath)
                    }
                    val updatedAtlasCfg = cleanConfig.copy(
                        poseTemplate = AtlasPoseTemplate.fromOrientation(activeAngle),
                        textureName = finalCharName,
                        importedFullSheetPath = result.internalPath,
                        angleAtlasPaths = mergedAnglePaths
                    )
                    val baseChar = if (editingBundled || existingCharacter == null) {
                        CharacterRigDefinition(
                            id = baseId,
                            name = finalCharName,
                            category = CharacterCategory.LATEST,
                            isCustom = true,
                            isLatest = true
                        )
                    } else {
                        existingCharacter
                    }
                    val draftChar = baseChar.copy(
                            id = baseId,
                            name = finalCharName,
                            isCustom = true,
                            isLatest = true,
                            customImagePath = result.internalPath,
                            supportedOrientations = CharacterOrientation.entries,
                            skeletonRig = (existingCharacter?.skeletonRig ?: SkeletonRigConfig()).copy(
                                enabled = true,
                                rigMode = CustomRigMode.ATLAS_RIG_PRO
                            ),
                            spriteAtlasRig = updatedAtlasCfg
                        )
                    val jsonPath = assetStorage.saveAtlasRigMetadataJson(draftChar)
                    val finalChar = draftChar.copy(
                        spriteAtlasRig = updatedAtlasCfg.copy(metadataJsonPath = jsonPath)
                    )
                    onSaveCharacter(finalChar)
                    statusBanner = "Saved \"${finalChar.name}\" (${resPx}px atlas + JSON rig)"
                } else {
                    statusBanner = "ExportTex saved clean transparent ${resPx}×${resPx} PNG to ${result.publicDisplayPath}"
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun ensureRecolorBackup(): RecolorBackupSnapshot {
        val existing = recolorBackup
        if (existing != null && existing.angleKey == activeAngle.name) return existing
        val resolvedOrigSvg = config.inlineAtlasSvg
            ?: config.angleInlineSvgs[activeAngle.name]
            ?: config.importedFullSheetPath?.takeIf { SvgAtlasRenderer.isSvgPath(it) }?.let {
                assetStorage.readSvgTextFromPath(it)
            }
        val snap = RecolorBackupSnapshot(
            angleKey = activeAngle.name,
            originalSheetPath = config.importedFullSheetPath,
            originalInlineSvg = resolvedOrigSvg,
            originalSlotPaths = config.placements.mapValues { it.value.partImagePath },
            originalSlotSvgs = config.placements.mapValues { it.value.svgInline }
        )
        recolorBackup = snap
        return snap
    }

    fun applySkinRecolor(targetHex: String) {
        if (isBusy) return
        val backup = ensureRecolorBackup()
        scope.launch {
            isBusy = true
            try {
                // Prefer lossless SVG vector recolor (also loads bundled Kaito/imported .svg text on demand!)
                val curOrOrigSvg = withContext(Dispatchers.IO) {
                    config.inlineAtlasSvg
                        ?: backup.originalInlineSvg
                        ?: config.importedFullSheetPath?.takeIf { SvgAtlasRenderer.isSvgPath(it) }?.let {
                            assetStorage.readSvgTextFromPath(it)
                        }
                }
                if (!curOrOrigSvg.isNullOrBlank()) {
                    // Apply skin change on top of current SVG (keeping any prior outfit dyes!) using original base skin
                    val recoloredSvg = withContext(Dispatchers.IO) {
                        CharacterRecolorCore.recolorSvgSkin(curOrOrigSvg, targetHex)
                    }
                    val savedPath = assetStorage.exportCleanAtlasSvg(recoloredSvg, "${config.textureName}_skin")
                    if (savedPath != null) {
                        config = config.withAngleAtlas(
                            orientation = activeAngle,
                            path = savedPath,
                            inlineSvg = recoloredSvg
                        ).copy(renderMode = "SVG")
                        showImportedSheet = true
                        statusBanner = "Skin tone updated to $targetHex (hair & outlines preserved)!"
                    } else {
                        statusBanner = "Could not save recolored SVG — check storage."
                    }
                } else {
                    val updated = withContext(Dispatchers.IO) {
                        var newSheetPath = config.importedFullSheetPath
                        val srcPath = backup.originalSheetPath ?: config.importedFullSheetPath
                        if (!srcPath.isNullOrBlank()) {
                            val srcSheet = assetStorage.loadBitmapFromFile(srcPath, maxDimension = selectedResolution.px)
                            if (srcSheet != null && !srcSheet.isRecycled) {
                                val recolored = CharacterRecolorAndroid.recolorBitmapSkin(srcSheet, targetHex)
                                val saved = assetStorage.exportTransparentAtlasPng(recolored, "${config.textureName}_skin", saveToGallery = false)
                                recolored.recycle()
                                if (saved != null) newSheetPath = saved.internalPath
                            }
                        }
                        val nextPlacements = LinkedHashMap(config.placements)
                        for ((slotId, origPath) in backup.originalSlotPaths) {
                            if (origPath.isNullOrBlank()) continue
                            val curP = nextPlacements[slotId] ?: continue
                            val srcBmp = assetStorage.loadBitmapFromFile(origPath, maxDimension = 768) ?: continue
                            val recolored = CharacterRecolorAndroid.recolorBitmapSkin(srcBmp, targetHex)
                            val saved = assetStorage.exportTransparentAtlasPng(recolored, "${config.textureName}_${slotId}_skin", saveToGallery = false)
                            recolored.recycle()
                            if (saved != null) {
                                nextPlacements[slotId] = curP.copy(partImagePath = saved.internalPath)
                            }
                        }
                        newSheetPath to nextPlacements
                    }
                    config = config.withAngleAtlas(
                        orientation = activeAngle,
                        path = updated.first ?: config.importedFullSheetPath.orEmpty(),
                        inlineSvg = null
                    ).copy(placements = updated.second)
                    showImportedSheet = true
                    statusBanner = "Skin tone updated to $targetHex (black hair & outlines preserved)!"
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun applyOutfitRecolor(zone: OutfitGarmentZone, targetHex: String) {
        if (isBusy) return
        ensureRecolorBackup()
        scope.launch {
            isBusy = true
            try {
                val curSvg = withContext(Dispatchers.IO) {
                    config.inlineAtlasSvg
                        ?: config.importedFullSheetPath?.takeIf { SvgAtlasRenderer.isSvgPath(it) }?.let {
                            assetStorage.readSvgTextFromPath(it)
                        }
                }
                if (!curSvg.isNullOrBlank()) {
                    val recoloredSvg = withContext(Dispatchers.IO) {
                        CharacterRecolorCore.recolorSvgGarment(curSvg, zone, targetHex, config.resolvedSchema)
                    }
                    val savedPath = assetStorage.exportCleanAtlasSvg(recoloredSvg, "${config.textureName}_${zone.id}")
                    if (savedPath != null) {
                        config = config.withAngleAtlas(
                            orientation = activeAngle,
                            path = savedPath,
                            inlineSvg = recoloredSvg
                        ).copy(renderMode = "SVG")
                        showImportedSheet = true
                        statusBanner = "Dyed ${zone.label} -> $targetHex in HD SVG!"
                    } else {
                        statusBanner = "Could not save dyed SVG — check storage."
                    }
                } else {
                    val updated = withContext(Dispatchers.IO) {
                        var newSheetPath = config.importedFullSheetPath
                        if (!newSheetPath.isNullOrBlank()) {
                            val srcSheet = assetStorage.loadBitmapFromFile(newSheetPath, maxDimension = selectedResolution.px)
                            if (srcSheet != null && !srcSheet.isRecycled) {
                                val recolored = CharacterRecolorAndroid.recolorBitmapGarmentRegion(
                                    source = srcSheet,
                                    zone = zone,
                                    targetGarmentHex = targetHex,
                                    schema = config.resolvedSchema,
                                    customBoxes = config.slotBoxes
                                )
                                val saved = assetStorage.exportTransparentAtlasPng(recolored, "${config.textureName}_${zone.id}", saveToGallery = false)
                                recolored.recycle()
                                if (saved != null) newSheetPath = saved.internalPath
                            }
                        }
                        val nextPlacements = LinkedHashMap(config.placements)
                        val protectSkin = zone != OutfitGarmentZone.HAIR
                        for (slot in zone.slots) {
                            val curP = nextPlacements[slot.id] ?: continue
                            val path = curP.partImagePath ?: continue
                            val srcBmp = assetStorage.loadBitmapFromFile(path, maxDimension = 768) ?: continue
                            val recolored = CharacterRecolorAndroid.recolorSingleSlotBitmapGarment(srcBmp, targetHex, protectSkin = protectSkin)
                            val saved = assetStorage.exportTransparentAtlasPng(recolored, "${config.textureName}_${slot.id}_${zone.id}", saveToGallery = false)
                            recolored.recycle()
                            if (saved != null) {
                                nextPlacements[slot.id] = curP.copy(partImagePath = saved.internalPath)
                            }
                        }
                        newSheetPath to nextPlacements
                    }
                    config = config.withAngleAtlas(
                        orientation = activeAngle,
                        path = updated.first ?: config.importedFullSheetPath.orEmpty(),
                        inlineSvg = null
                    ).copy(placements = updated.second)
                    showImportedSheet = true
                    statusBanner = "Dyed ${zone.label} -> $targetHex (outlines & skin protected)!"
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun resetAllRecolors() {
        val snap = recolorBackup ?: return
        val restoredPlacements = LinkedHashMap(config.placements)
        for ((slotId, origPath) in snap.originalSlotPaths) {
            val curP = restoredPlacements[slotId] ?: continue
            restoredPlacements[slotId] = curP.copy(
                partImagePath = origPath,
                svgInline = snap.originalSlotSvgs[slotId]
            )
        }
        val origPath = snap.originalSheetPath
        config = if (!origPath.isNullOrBlank()) {
            config.withAngleAtlas(
                orientation = activeAngle,
                path = origPath,
                inlineSvg = snap.originalInlineSvg
            ).copy(placements = restoredPlacements)
        } else {
            config.copy(
                importedFullSheetPath = snap.originalSheetPath,
                inlineAtlasSvg = snap.originalInlineSvg,
                placements = restoredPlacements
            )
        }
        recolorBackup = null
        statusBanner = "Reset All restored original character colors!"
    }

    fun mirrorSlotToOpposite(sourceSlot: AtlasPartSlot) {
        val targetSlot = AtlasSchemaEngine.ATLAS_MIRROR_PAIRS[sourceSlot] ?: return
        val srcBitmap = individualPartBitmaps[sourceSlot]
            ?: if (showImportedSheet) importedSheetSlices[sourceSlot] else null
        if (srcBitmap == null || srcBitmap.isRecycled) {
            statusBanner = "No artwork in ${sourceSlot.label} to mirror."
            return
        }
        scope.launch {
            isBusy = true
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val w = srcBitmap.width
                    val h = srcBitmap.height
                    val px = IntArray(w * h)
                    srcBitmap.getPixels(px, 0, w, 0, 0, w, h)
                    val flipped = SlotProEditorCore.flipHorizontal(px, w, h)
                    val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    outBmp.setPixels(flipped, 0, w, 0, 0, w, h)
                    val saved = assetStorage.exportTransparentAtlasPng(
                        bitmap = outBmp,
                        textureName = "${config.textureName}_mirror_${targetSlot.id}",
                        saveToGallery = false
                    )
                    outBmp.recycle()
                    saved?.internalPath
                }
                if (savedPath != null) {
                    val cur = config.placementFor(targetSlot)
                    config = config.copy(
                        placements = config.placements + (targetSlot.id to cur.copy(
                            partImagePath = savedPath,
                            svgInline = null,
                            visible = true,
                            locked = false,
                            offsetX = 0f,
                            offsetY = 0f,
                            scale = 1f,
                            rotationDeg = 0f
                        ))
                    )
                    selectedSlot = targetSlot
                    statusBanner = "Mirrored ${sourceSlot.label} -> ${targetSlot.label}!"
                }
            } finally {
                isBusy = false
            }
        }
    }

    editingProSlot?.let { targetSlot ->
        val seedBitmap = individualPartBitmaps[targetSlot]
            ?: if (showImportedSheet) importedSheetSlices[targetSlot] else null
        SlotProEditorScreen(
            slot = targetSlot,
            initialBitmap = seedBitmap,
            assetStorage = assetStorage,
            onSavedToSlot = { savedSlot, savedPath ->
                val cur = config.placementFor(savedSlot)
                config = config.copy(
                    placements = config.placements + (savedSlot.id to cur.copy(
                        partImagePath = savedPath,
                        svgInline = null,
                        visible = true,
                        locked = false,
                        offsetX = 0f,
                        offsetY = 0f,
                        scale = 1f,
                        rotationDeg = 0f
                    ))
                )
                selectedSlot = savedSlot
                editingProSlot = null
                statusBanner = "Saved 520×520 Pro edit directly into ${savedSlot.label}!"
            },
            onClose = { editingProSlot = null }
        )
        return
    }

    if (showPngSlicer) {
        PngAtlasSlicerScreen(
            characterName = config.textureName,
            initialRigFit = config.rigFit,
            assetStorage = assetStorage,
            onLoadedIntoRig = { atlasPath, meta, poseTemplate ->
                val targetOrient = poseTemplate.defaultOrientation
                activeAngle = targetOrient
                config = config.withAngleAtlas(
                    orientation = targetOrient,
                    path = atlasPath,
                    inlineSvg = null
                ).copy(
                    poseTemplate = poseTemplate,
                    resolutionPx = 2048,
                    textureName = meta.name.ifBlank { config.textureName },
                    renderMode = "PNG",
                    schemaType = AtlasSchemaType.STUDIO_V1_36.id,
                    rigFit = meta.rigFit.sanitized(),
                    slotBoxes = meta.boxes
                )
                selectedResolution = AtlasResolution.RES_2048
                showImportedSheet = true
                showPngSlicer = false
                statusBanner = "Loaded ${meta.boxes.size} sliced parts for ${targetOrient.displayName} into 36-slot Studio Pro Rig!"
            },
            onBack = { showPngSlicer = false }
        )
        return
    }

    fun loadKaitoDemoAngle(orientation: CharacterOrientation) {
        activeAngle = orientation
        recolorBackup = null
        showImportedSheet = true
        selectedResolution = AtlasResolution.RES_2048
        config = com.example.data.KaitoCyberRunnerSvgCatalog.buildRigConfig(orientation)
        statusBanner = "Loaded Kaito CyberRunner (${orientation.displayName} • 36-slot HD SVG)"
    }

    fun switchWorkspaceAngle(nextOrientation: CharacterOrientation) {
        if (nextOrientation == activeAngle && config.poseTemplate == AtlasPoseTemplate.fromOrientation(nextOrientation)) return
        // Snapshot current angle atlas before switching
        val updatedPaths = LinkedHashMap(config.angleAtlasPaths)
        val updatedSvgs = LinkedHashMap(config.angleInlineSvgs)
        config.importedFullSheetPath?.takeIf { it.isNotBlank() }?.let {
            updatedPaths[activeAngle.name] = it
        }
        config.inlineAtlasSvg?.takeIf { it.isNotBlank() }?.let {
            updatedSvgs[activeAngle.name] = it
        }

        val targetPose = AtlasPoseTemplate.fromOrientation(nextOrientation)
        val targetPath = updatedPaths[nextOrientation.name]
            ?: if (isKaitoDemoLoaded) {
                com.example.data.KaitoCyberRunnerSvgCatalog.assetUriForOrientation(nextOrientation)
            } else {
                null
            }
        val targetSvg = updatedSvgs[nextOrientation.name]
            ?: if (targetPath != null && com.example.data.KaitoCyberRunnerSvgCatalog.isKaitoAssetPath(targetPath)) {
                com.example.data.KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(nextOrientation)
            } else {
                null
            }

        activeAngle = nextOrientation
        recolorBackup = null
        if (!targetPath.isNullOrBlank()) {
            updatedPaths[nextOrientation.name] = targetPath
            if (!targetSvg.isNullOrBlank()) updatedSvgs[nextOrientation.name] = targetSvg
            config = config.copy(
                poseTemplate = targetPose,
                importedFullSheetPath = targetPath,
                inlineAtlasSvg = targetSvg,
                angleAtlasPaths = updatedPaths,
                angleInlineSvgs = updatedSvgs
            )
            statusBanner = "Switched to ${nextOrientation.displayName} angle atlas"
        } else {
            // Keep current sheet visible so user can preview or import a dedicated sheet for this angle
            config = config.copy(
                poseTemplate = targetPose,
                angleAtlasPaths = updatedPaths,
                angleInlineSvgs = updatedSvgs
            )
            statusBanner = "Angle set to ${nextOrientation.displayName} — previewing live (tap Import or Slicer to assign dedicated art)"
        }
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MakerTopControlBar(
                textureName = config.textureName,
                onTextureNameChange = { name -> config = config.copy(textureName = name) },
                resolution = selectedResolution,
                onSelectResolution = { res ->
                    selectedResolution = res
                    config = config.copy(resolutionPx = res.px)
                },
                isKaitoDemoLoaded = isKaitoDemoLoaded,
                isSvgMode = config.isSvgMode,
                activeAngle = activeAngle,
                configuredAngles = config.angleAtlasPaths.filterValues { it.isNotBlank() }.keys,
                onSelectAngle = { orient -> switchWorkspaceAngle(orient) },
                onLoadKaitoDemo = { loadKaitoDemoAngle(activeAngle) },
                moreMenuExpanded = moreMenuExpanded,
                onToggleMoreMenu = { moreMenuExpanded = it },
                isBusy = isBusy,
                onExportTex = { runExportAtlas(saveToLibraryAfter = false) },
                onOpenCodeDialog = { showCodeDialog = true },
                onSaveRig = { runExportAtlas(saveToLibraryAfter = true) },
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Optional status banner (import validation / export feedback)
            statusBanner?.let { banner ->
                Surface(
                    color = ElectricCyanDim,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { statusBanner = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, "Dismiss status", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    color = ElectricCyan,
                    trackColor = StudioPanel,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(6.dp)
            ) {
                val isWide = maxWidth >= 740.dp
                val selectedIsLocked = selectedSlot?.let { config.isSlotLocked(it) } == true
                val toggleFaceBakedAction = {
                    val next = !config.faceBakedInHead
                    config = config.copy(faceBakedInHead = next)
                    statusBanner = if (next) {
                        "Face Baked in Head ON — separate eye/brow/mouth overlays hidden"
                    } else {
                        "Face Baked in Head OFF — separate eye/brow/mouth slots active"
                    }
                }
                val toggleLockPartAction = {
                    selectedSlot?.let { slot ->
                        val cur = config.placementFor(slot)
                        config = config.copy(
                            placements = config.placements + (slot.id to cur.copy(locked = !cur.locked))
                        )
                    }
                    Unit
                }
                val resetPartAction = {
                    selectedSlot?.let { slot ->
                        val cur = config.placementFor(slot)
                        if (!cur.locked) {
                            config = config.copy(
                                placements = config.placements + (slot.id to cur.copy(
                                    offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f
                                ))
                            )
                        }
                    }
                    Unit
                }

                if (isWide) {
                    // Wide / Tablet / Landscape Layout: Full-width Stage + Bottom Horizontal Toolbars & Side Inspector
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (previewEnabled) {
                                LiveRigPreviewPanel(
                                    poseTemplate = config.poseTemplate,
                                    testAnimation = testAnimation,
                                    liveSlices = livePreviewSlices,
                                    orientation = activeAngle,
                                    skipFaceOverlays = config.faceBakedInHead,
                                    rigFit = config.rigFit,
                                    modifier = Modifier
                                        .width(230.dp)
                                        .fillMaxHeight()
                                )
                            }

                            AtlasWorkspaceCanvas(
                                config = config,
                                partBitmapsBySlot = individualPartBitmaps,
                                importedSheetBitmap = importedSheetBitmap,
                                selectedSlot = selectedSlot,
                                isDragPartMode = isDragPartMode,
                                showBgGuide = showBgGuide,
                                showChartGrid = showChartGrid,
                                showImportedSheet = showImportedSheet,
                                onSelectSlot = { selectedSlot = it },
                                onTransformSelectedSlot = { dx, dy, scaleFactor, rotDelta ->
                                    val slot = selectedSlot ?: return@AtlasWorkspaceCanvas
                                    val cur = config.placementFor(slot)
                                    if (cur.locked) return@AtlasWorkspaceCanvas
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(
                                            offsetX = (cur.offsetX + dx).coerceIn(-0.6f, 0.6f),
                                            offsetY = (cur.offsetY + dy).coerceIn(-0.6f, 0.6f),
                                            scale = (cur.scale * scaleFactor).coerceIn(0.25f, 2.8f),
                                            rotationDeg = cur.rotationDeg + rotDelta
                                        ))
                                    )
                                },
                                focusSlotTrigger = focusSlotTrigger,
                                onEditSelectedSlotPro = { slot ->
                                    selectedSlot = slot
                                    editingProSlot = slot
                                },
                                onMirrorSelectedSlot = { slot -> mirrorSlotToOpposite(slot) },
                                onClearSelectedSlot = { slot ->
                                    val cur = config.placementFor(slot)
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(
                                            partImagePath = null, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f
                                        ))
                                    )
                                    statusBanner = "Cleared custom part in ${slot.label}"
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )

                            RightPartsInspectorPanel(
                                config = config,
                                selectedSlot = selectedSlot,
                                previewEnabled = previewEnabled,
                                bodyPartsExpanded = bodyPartsExpanded,
                                loadedSheetSlots = if (showImportedSheet) importedSheetSlices.keys else emptySet(),
                                onTogglePreview = { previewEnabled = it },
                                onToggleBodyParts = { bodyPartsExpanded = it },
                                onSelectSlot = { selectedSlot = it },
                                onToggleSlotVisible = { slot, visible ->
                                    val cur = config.placementFor(slot)
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(visible = visible))
                                    )
                                },
                                onToggleSlotLocked = { slot ->
                                    val cur = config.placementFor(slot)
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(locked = !cur.locked))
                                    )
                                },
                                onImportSlotPng = { slot ->
                                    pendingImportSlot = slot
                                    partAssetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                                },
                                onEditSlotPro = { slot ->
                                    selectedSlot = slot
                                    editingProSlot = slot
                                },
                                onClearSlotPng = { slot ->
                                    val cur = config.placementFor(slot)
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(
                                            partImagePath = null, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f
                                        ))
                                    )
                                },
                                modifier = Modifier
                                    .width(if (bodyPartsExpanded) 256.dp else 148.dp)
                                    .fillMaxHeight()
                            )
                        }

                        HorizontalViewToggleBar(
                            isDragPartMode = isDragPartMode,
                            showBgGuide = showBgGuide,
                            showChartGrid = showChartGrid,
                            showImportedSheet = showImportedSheet,
                            faceBakedInHead = config.faceBakedInHead,
                            selectedSlotLocked = selectedIsLocked,
                            hasSelectedSlot = selectedSlot != null,
                            canResetSelectedPart = isDragPartMode && selectedSlot != null && !selectedIsLocked,
                            onToggleDrag = { isDragPartMode = !isDragPartMode },
                            onToggleBg = { showBgGuide = !showBgGuide },
                            onToggleChart = { showChartGrid = !showChartGrid },
                            onToggleImg = { showImportedSheet = !showImportedSheet },
                            onToggleFaceBaked = toggleFaceBakedAction,
                            onToggleLockSelectedPart = toggleLockPartAction,
                            onResetSelectedPart = resetPartAction
                        )

                        QuickStudioToolsBar(
                            resolution = selectedResolution,
                            onSelectResolution = { res ->
                                selectedResolution = res
                                config = config.copy(resolutionPx = res.px)
                            },
                            testAnimation = testAnimation,
                            testAnimMenuExpanded = testAnimMenuExpanded,
                            onToggleTestAnimMenu = { testAnimMenuExpanded = it },
                            onSelectTestAnim = { anim ->
                                testAnimation = anim
                                testAnimMenuExpanded = false
                            },
                            isKaitoDemoLoaded = isKaitoDemoLoaded,
                            onLoadKaitoDemo = { loadKaitoDemoAngle(activeAngle) },
                            isBusy = isBusy,
                            onImportTex = {
                                fullSheetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                            },
                            onExportTex = { runExportAtlas(saveToLibraryAfter = false) },
                            onOpenSlotEditorPro = { editingProSlot = selectedSlot ?: AtlasPartSlot.HEAD },
                            onOpenPngSlicer = { showPngSlicer = true },
                            onOpenRigFit = { showRigFitDialog = true },
                            onOpenRecolor = { showRecolorDialog = true },
                            onOpenAudit = { showAuditDialog = true },
                            onOpenCodeDialog = { showCodeDialog = true }
                        )
                    }
                } else {
                    // Compact Portrait Phone Layout:
                    // 1) Full-Width Live Preview + Atlas Canvas (maximum canvas breathing room!)
                    // 2) Horizontal Compact View Toggles (Pan, BG, Chart, IMG, Face, Lock, Reset)
                    // 3) Horizontal Quick Studio Tools (Idle, Import, PNG Slicer, Edit Slot, Recolor, Rig Fit, Audit, Export, Code)
                    // 4) Preview & Body Parts Dock at bottom
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(if (bodyPartsExpanded) 0.52f else 0.84f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (previewEnabled) {
                                LiveRigPreviewPanel(
                                    poseTemplate = config.poseTemplate,
                                    testAnimation = testAnimation,
                                    liveSlices = livePreviewSlices,
                                    orientation = activeAngle,
                                    skipFaceOverlays = config.faceBakedInHead,
                                    rigFit = config.rigFit,
                                    modifier = Modifier
                                        .weight(0.45f)
                                        .fillMaxHeight()
                                )
                            }

                            AtlasWorkspaceCanvas(
                                config = config,
                                partBitmapsBySlot = individualPartBitmaps,
                                importedSheetBitmap = importedSheetBitmap,
                                selectedSlot = selectedSlot,
                                isDragPartMode = isDragPartMode,
                                showBgGuide = showBgGuide,
                                showChartGrid = showChartGrid,
                                showImportedSheet = showImportedSheet,
                                onSelectSlot = { selectedSlot = it },
                                onTransformSelectedSlot = { dx, dy, scaleFactor, rotDelta ->
                                    val slot = selectedSlot ?: return@AtlasWorkspaceCanvas
                                    val cur = config.placementFor(slot)
                                    if (cur.locked) return@AtlasWorkspaceCanvas
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(
                                            offsetX = (cur.offsetX + dx).coerceIn(-0.6f, 0.6f),
                                            offsetY = (cur.offsetY + dy).coerceIn(-0.6f, 0.6f),
                                            scale = (cur.scale * scaleFactor).coerceIn(0.25f, 2.8f),
                                            rotationDeg = cur.rotationDeg + rotDelta
                                        ))
                                    )
                                },
                                focusSlotTrigger = focusSlotTrigger,
                                onEditSelectedSlotPro = { slot ->
                                    selectedSlot = slot
                                    editingProSlot = slot
                                },
                                onMirrorSelectedSlot = { slot -> mirrorSlotToOpposite(slot) },
                                onClearSelectedSlot = { slot ->
                                    val cur = config.placementFor(slot)
                                    config = config.copy(
                                        placements = config.placements + (slot.id to cur.copy(
                                            partImagePath = null, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f
                                        ))
                                    )
                                    statusBanner = "Cleared custom part in ${slot.label}"
                                },
                                modifier = Modifier
                                    .weight(if (previewEnabled) 0.55f else 1f)
                                    .fillMaxHeight()
                            )
                        }

                        // Compact Horizontal View Toggles (Pan, BG, Chart, IMG, Face, Lock, Reset) directly above Preview & Body Parts
                        HorizontalViewToggleBar(
                            isDragPartMode = isDragPartMode,
                            showBgGuide = showBgGuide,
                            showChartGrid = showChartGrid,
                            showImportedSheet = showImportedSheet,
                            faceBakedInHead = config.faceBakedInHead,
                            selectedSlotLocked = selectedIsLocked,
                            hasSelectedSlot = selectedSlot != null,
                            canResetSelectedPart = isDragPartMode && selectedSlot != null && !selectedIsLocked,
                            onToggleDrag = { isDragPartMode = !isDragPartMode },
                            onToggleBg = { showBgGuide = !showBgGuide },
                            onToggleChart = { showChartGrid = !showChartGrid },
                            onToggleImg = { showImportedSheet = !showImportedSheet },
                            onToggleFaceBaked = toggleFaceBakedAction,
                            onToggleLockSelectedPart = toggleLockPartAction,
                            onResetSelectedPart = resetPartAction
                        )

                        // Quick Studio Tools (Idle, Import, PNG Slicer, Edit Slot, Recolor, Rig Fit, Audit, Export, Code) directly above Preview & Body Parts
                        QuickStudioToolsBar(
                            resolution = selectedResolution,
                            onSelectResolution = { res ->
                                selectedResolution = res
                                config = config.copy(resolutionPx = res.px)
                            },
                            testAnimation = testAnimation,
                            testAnimMenuExpanded = testAnimMenuExpanded,
                            onToggleTestAnimMenu = { testAnimMenuExpanded = it },
                            onSelectTestAnim = { anim ->
                                testAnimation = anim
                                testAnimMenuExpanded = false
                            },
                            isKaitoDemoLoaded = isKaitoDemoLoaded,
                            onLoadKaitoDemo = { loadKaitoDemoAngle(activeAngle) },
                            isBusy = isBusy,
                            onImportTex = {
                                fullSheetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                            },
                            onExportTex = { runExportAtlas(saveToLibraryAfter = false) },
                            onOpenSlotEditorPro = { editingProSlot = selectedSlot ?: AtlasPartSlot.HEAD },
                            onOpenPngSlicer = { showPngSlicer = true },
                            onOpenRigFit = { showRigFitDialog = true },
                            onOpenRecolor = { showRecolorDialog = true },
                            onOpenAudit = { showAuditDialog = true },
                            onOpenCodeDialog = { showCodeDialog = true }
                        )

                        RightPartsInspectorPanel(
                            config = config,
                            selectedSlot = selectedSlot,
                            previewEnabled = previewEnabled,
                            bodyPartsExpanded = bodyPartsExpanded,
                            loadedSheetSlots = if (showImportedSheet) importedSheetSlices.keys else emptySet(),
                            onTogglePreview = { previewEnabled = it },
                            onToggleBodyParts = { bodyPartsExpanded = it },
                            onSelectSlot = { selectedSlot = it },
                            onToggleSlotVisible = { slot, visible ->
                                val cur = config.placementFor(slot)
                                config = config.copy(
                                    placements = config.placements + (slot.id to cur.copy(visible = visible))
                                )
                            },
                            onToggleSlotLocked = { slot ->
                                val cur = config.placementFor(slot)
                                config = config.copy(
                                    placements = config.placements + (slot.id to cur.copy(locked = !cur.locked))
                                )
                            },
                            onImportSlotPng = { slot ->
                                pendingImportSlot = slot
                                partAssetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                            },
                            onEditSlotPro = { slot ->
                                selectedSlot = slot
                                editingProSlot = slot
                            },
                            onClearSlotPng = { slot ->
                                val cur = config.placementFor(slot)
                                config = config.copy(
                                    placements = config.placements + (slot.id to cur.copy(
                                        partImagePath = null, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f
                                    ))
                                )
                            },
                            modifier = Modifier
                                .then(
                                    if (bodyPartsExpanded) Modifier.weight(0.48f) else Modifier.wrapContentHeight()
                                )
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showRigFitDialog) {
        RigFitInspectorDialog(
            rigFit = config.rigFit,
            schemaType = config.resolvedSchema,
            onUpdateRigFit = { nextFit ->
                config = config.copy(rigFit = nextFit.sanitized())
            },
            onSelectSchema = { nextSchema ->
                config = config.copy(schemaType = nextSchema.id)
                statusBanner = "Switched atlas schema to ${nextSchema.displayName}"
            },
            onDismiss = { showRigFitDialog = false }
        )
    }

    if (showCodeDialog) {
        CharacterCodeDialog(
            config = config,
            assetStorage = assetStorage,
            onApplyImportedConfig = { importedCfg, msg ->
                config = importedCfg
                selectedResolution = AtlasResolution.fromPx(importedCfg.resolutionPx)
                showImportedSheet = true
                statusBanner = msg
            },
            onDismiss = { showCodeDialog = false }
        )
    }

    if (showRecolorDialog) {
        CharacterRecolorDialog(
            hasBackup = recolorBackup != null,
            isBusy = isBusy,
            onApplySkinHex = { hex -> applySkinRecolor(hex) },
            onApplyOutfitHex = { zone, hex -> applyOutfitRecolor(zone, hex) },
            onResetAll = { resetAllRecolors() },
            onDismiss = { showRecolorDialog = false }
        )
    }

    if (showAuditDialog) {
        val svgReport = remember(config.inlineAtlasSvg) {
            config.inlineAtlasSvg?.takeIf { it.isNotBlank() }?.let {
                AndroidSvgComplianceValidator.validate(it)
            }
        }
        val auditLoadedSlots = remember(individualPartBitmaps, importedSheetSlices, showImportedSheet) {
            val loaded = LinkedHashSet<AtlasPartSlot>()
            loaded.addAll(individualPartBitmaps.keys)
            if (showImportedSheet) loaded.addAll(importedSheetSlices.keys)
            loaded
        }
        SlotAuditAndSvgComplianceDialog(
            schema = config.resolvedSchema,
            loadedSlots = auditLoadedSlots,
            svgComplianceReport = svgReport,
            onSpotlightSlot = { slot ->
                selectedSlot = slot
                focusSlotTrigger = slot to ((focusSlotTrigger?.second ?: 0) + 1)
            },
            onEditSlotPro = { slot ->
                selectedSlot = slot
                editingProSlot = slot
            },
            onDismiss = { showAuditDialog = false }
        )
    }
}

@Composable
private fun MakerTopControlBar(
    textureName: String,
    onTextureNameChange: (String) -> Unit,
    resolution: AtlasResolution,
    onSelectResolution: (AtlasResolution) -> Unit,
    isKaitoDemoLoaded: Boolean,
    isSvgMode: Boolean,
    activeAngle: CharacterOrientation,
    configuredAngles: Set<String>,
    onSelectAngle: (CharacterOrientation) -> Unit,
    onLoadKaitoDemo: () -> Unit,
    moreMenuExpanded: Boolean,
    onToggleMoreMenu: (Boolean) -> Unit,
    isBusy: Boolean,
    onExportTex: () -> Unit,
    onOpenCodeDialog: () -> Unit,
    onSaveRig: () -> Unit,
    onBack: () -> Unit
) {
    Surface(color = StudioCharcoal, border = BorderStroke(1.dp, StudioBorderSubtle)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Back + Clean Character Name + Save Rig + More Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("maker_back_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.nav_back),
                        tint = StudioTextPrimary
                    )
                }

                OutlinedTextField(
                    value = textureName,
                    onValueChange = onTextureNameChange,
                    placeholder = { Text("Character Name", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioPanel,
                        unfocusedContainerColor = StudioPanel,
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = StudioBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("maker_texture_name_input")
                )

                Button(
                    onClick = onSaveRig,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldLayer,
                        contentColor = StudioObsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("maker_save_character_btn")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Rig", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                }

                Box {
                    IconButton(
                        onClick = { onToggleMoreMenu(true) },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("maker_more_menu_btn")
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "More studio tools",
                            tint = StudioTextPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { onToggleMoreMenu(false) },
                        containerColor = StudioPanel
                    ) {
                        DropdownMenuItem(
                            text = { Text("Load Kaito 5-Angle Demo", color = EmeraldLayer, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = EmeraldLayer) },
                            onClick = { onToggleMoreMenu(false); onLoadKaitoDemo() }
                        )
                        DropdownMenuItem(
                            text = { Text("Export Clean Atlas PNG", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Download, null, tint = ElectricCyan) },
                            onClick = { onToggleMoreMenu(false); onExportTex() }
                        )
                        DropdownMenuItem(
                            text = { Text("Character Code (.fcchar.json / SVG)", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Code, null, tint = EmeraldLayer) },
                            onClick = { onToggleMoreMenu(false); onOpenCodeDialog() }
                        )
                        HorizontalDivider(color = StudioBorderSubtle)
                        AtlasResolution.entries.forEach { res ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Atlas Size: ${res.label}${if (res == resolution) " ✓" else ""}",
                                        color = if (res == resolution) ElectricCyan else StudioTextSecondary
                                    )
                                },
                                onClick = { onToggleMoreMenu(false); onSelectResolution(res) }
                            )
                        }
                    }
                }
            }

            // Row 2: Canonical 5-Angle Workspace Switcher (F | 3/4 F | Side | 3/4 B | Back)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (isSvgMode) StudioBadgeEmeraldBg else StudioActivePillBlue.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSvgMode) EmeraldLayer.copy(alpha = 0.55f) else ElectricCyan.copy(alpha = 0.5f)
                    )
                ) {
                    Text(
                        text = if (isSvgMode) "5-Angle SVG" else "5-Angle Rig",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSvgMode) EmeraldLayer else ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                AtlasPoseTemplate.entries.forEach { poseTemplate ->
                    val orient = poseTemplate.defaultOrientation
                    val active = orient == activeAngle
                    val hasDedicatedAtlas = isKaitoDemoLoaded || orient.name in configuredAngles
                    Surface(
                        onClick = { onSelectAngle(orient) },
                        color = if (active) StudioActivePillBlue else StudioPanel,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                active -> ElectricCyan
                                hasDedicatedAtlas -> EmeraldLayer.copy(alpha = 0.45f)
                                else -> StudioBorderSubtle
                            }
                        ),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("maker_angle_${orient.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            if (hasDedicatedAtlas) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) ElectricCyan else EmeraldLayer)
                                )
                            }
                            Text(
                                text = poseTemplate.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) StudioTextPrimary else StudioTextSecondary,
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
}

/**
 * Compact Horizontal View Toggles Bar (Pan/Part, BG, Chart, IMG, Face/Baked, Lock, Reset)
 * positioned directly above Preview & Body Parts so the Live Preview + Atlas Workspace get full screen width.
 */
@Composable
private fun HorizontalViewToggleBar(
    isDragPartMode: Boolean,
    showBgGuide: Boolean,
    showChartGrid: Boolean,
    showImportedSheet: Boolean,
    faceBakedInHead: Boolean,
    selectedSlotLocked: Boolean,
    hasSelectedSlot: Boolean,
    canResetSelectedPart: Boolean,
    onToggleDrag: () -> Unit,
    onToggleBg: () -> Unit,
    onToggleChart: () -> Unit,
    onToggleImg: () -> Unit,
    onToggleFaceBaked: () -> Unit,
    onToggleLockSelectedPart: () -> Unit,
    onResetSelectedPart: () -> Unit
) {
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactHorizontalToggleChip(
                label = if (isDragPartMode) "Part" else "Pan",
                icon = if (isDragPartMode) Icons.Rounded.OpenWith else Icons.Rounded.PanTool,
                active = isDragPartMode,
                accentColor = AmberKeyframe,
                testTag = "maker_toggle_drag",
                onClick = onToggleDrag
            )
            CompactHorizontalToggleChip(
                label = "BG",
                icon = Icons.Rounded.AccessibilityNew,
                active = showBgGuide,
                accentColor = ElectricCyan,
                testTag = "maker_toggle_bg",
                onClick = onToggleBg
            )
            CompactHorizontalToggleChip(
                label = "Chart",
                icon = Icons.Rounded.GridOn,
                active = showChartGrid,
                accentColor = EmeraldLayer,
                testTag = "maker_toggle_chart",
                onClick = onToggleChart
            )
            CompactHorizontalToggleChip(
                label = "IMG",
                icon = Icons.Rounded.Image,
                active = showImportedSheet,
                accentColor = VioletLayer,
                testTag = "maker_toggle_img",
                onClick = onToggleImg
            )
            CompactHorizontalToggleChip(
                label = if (faceBakedInHead) "Baked" else "Face",
                icon = if (faceBakedInHead) Icons.Rounded.FaceRetouchingOff else Icons.Rounded.Face,
                active = faceBakedInHead,
                accentColor = PinkLayer,
                testTag = "maker_toggle_face_baked",
                onClick = onToggleFaceBaked
            )
            if (hasSelectedSlot) {
                CompactHorizontalToggleChip(
                    label = if (selectedSlotLocked) "Locked" else "Lock",
                    icon = if (selectedSlotLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    active = selectedSlotLocked,
                    accentColor = CoralPlayhead,
                    testTag = "maker_toggle_lock_part",
                    onClick = onToggleLockSelectedPart
                )
            }
            if (canResetSelectedPart) {
                CompactHorizontalToggleChip(
                    label = "Reset",
                    icon = Icons.Rounded.RestartAlt,
                    active = false,
                    accentColor = CoralPlayhead,
                    testTag = "maker_reset_part_btn",
                    onClick = onResetSelectedPart
                )
            }
        }
    }
}

@Composable
private fun CompactHorizontalToggleChip(
    label: String,
    icon: ImageVector,
    active: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) accentColor.copy(alpha = 0.20f) else StudioPanel,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (active) accentColor else StudioBorderSubtle),
        modifier = Modifier
            .height(32.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accentColor else StudioTextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) accentColor else StudioTextSecondary,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Horizontal Quick Studio Tools Strip (Idle anim, Import, PNG Slicer, Edit Slot, Recolor, Rig Fit, Audit, Export, Code, 2K/4K)
 * positioned directly above Preview & Body Parts for one-handed thumb access.
 */
@Composable
private fun QuickStudioToolsBar(
    resolution: AtlasResolution,
    onSelectResolution: (AtlasResolution) -> Unit,
    testAnimation: MakerTestAnimation,
    testAnimMenuExpanded: Boolean,
    onToggleTestAnimMenu: (Boolean) -> Unit,
    onSelectTestAnim: (MakerTestAnimation) -> Unit,
    isKaitoDemoLoaded: Boolean,
    onLoadKaitoDemo: () -> Unit,
    isBusy: Boolean,
    onImportTex: () -> Unit,
    onExportTex: () -> Unit,
    onOpenSlotEditorPro: () -> Unit,
    onOpenPngSlicer: () -> Unit,
    onOpenRigFit: () -> Unit,
    onOpenRecolor: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenCodeDialog: () -> Unit
) {
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Test Animation Dropdown (Idle, Walk, Hand Poses, MTH1-MTH4)
            Box {
                OutlinedButton(
                    onClick = { onToggleTestAnimMenu(true) },
                    border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.8f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = StudioBadgeAmberBg.copy(alpha = 0.7f),
                        contentColor = AmberKeyframe
                    ),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(33.dp)
                        .testTag("maker_test_anim_dropdown")
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = AmberKeyframe, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(testAnimation.displayName, style = MaterialTheme.typography.labelSmall, color = AmberKeyframe, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.ArrowDropDown, null, tint = AmberKeyframe, modifier = Modifier.size(14.dp))
                }
                DropdownMenu(
                    expanded = testAnimMenuExpanded,
                    onDismissRequest = { onToggleTestAnimMenu(false) },
                    containerColor = StudioPanel
                ) {
                    MakerTestAnimation.entries.forEach { anim ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    anim.displayName,
                                    color = if (anim == testAnimation) ElectricCyan else StudioTextPrimary,
                                    fontWeight = if (anim == testAnimation) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = { onSelectTestAnim(anim) },
                            modifier = Modifier.testTag("maker_test_anim_${anim.name.lowercase()}")
                        )
                    }
                }
            }

            if (!isKaitoDemoLoaded) {
                QuickStudioToolChip(
                    label = "Kaito Demo",
                    icon = Icons.Rounded.AutoAwesome,
                    accent = EmeraldLayer,
                    enabled = !isBusy,
                    testTag = "maker_load_kaito_demo_btn",
                    onClick = onLoadKaitoDemo
                )
            }

            QuickStudioToolChip(
                label = "Import",
                icon = Icons.Rounded.UploadFile,
                accent = ElectricCyan,
                enabled = !isBusy,
                testTag = "maker_import_tex_btn",
                onClick = onImportTex
            )
            QuickStudioToolChip(
                label = "PNG Slicer",
                icon = Icons.Rounded.ContentCut,
                accent = VioletLayer,
                enabled = !isBusy,
                testTag = "maker_png_slicer_btn",
                onClick = onOpenPngSlicer
            )
            QuickStudioToolChip(
                label = "Edit Slot",
                icon = Icons.Rounded.Brush,
                accent = PinkLayer,
                enabled = !isBusy,
                testTag = "maker_slot_editor_pro_btn",
                onClick = onOpenSlotEditorPro
            )
            QuickStudioToolChip(
                label = "Recolor",
                icon = Icons.Rounded.Palette,
                accent = OrangeLayer,
                enabled = !isBusy,
                testTag = "maker_recolor_btn",
                onClick = onOpenRecolor
            )
            QuickStudioToolChip(
                label = "Rig Fit",
                icon = Icons.Rounded.Tune,
                accent = AmberKeyframe,
                enabled = !isBusy,
                testTag = "maker_rig_fit_btn",
                onClick = onOpenRigFit
            )
            QuickStudioToolChip(
                label = "Audit",
                icon = Icons.Rounded.Verified,
                accent = EmeraldLayer,
                enabled = !isBusy,
                testTag = "maker_audit_btn",
                onClick = onOpenAudit
            )

            Button(
                onClick = onExportTex,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = StudioObsidian
                ),
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(33.dp)
                    .testTag("maker_export_tex_btn")
            ) {
                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("Export", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }

            QuickStudioToolChip(
                label = "Code",
                icon = Icons.Rounded.Code,
                accent = EmeraldLayer,
                enabled = !isBusy,
                testTag = "maker_code_dialog_btn",
                onClick = onOpenCodeDialog
            )

            AtlasResolution.entries.forEach { res ->
                val active = res == resolution
                Surface(
                    onClick = { onSelectResolution(res) },
                    color = if (active) ElectricCyanDim else StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (active) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .height(33.dp)
                        .testTag("maker_res_${res.px}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = res.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) ElectricCyan else StudioTextSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickStudioToolChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.85f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = accent.copy(alpha = 0.10f),
            contentColor = accent
        ),
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier
            .height(33.dp)
            .testTag(testTag)
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun RightPartsInspectorPanel(
    config: SpriteAtlasRigConfig,
    selectedSlot: AtlasPartSlot?,
    previewEnabled: Boolean,
    bodyPartsExpanded: Boolean,
    loadedSheetSlots: Set<AtlasPartSlot>,
    onTogglePreview: (Boolean) -> Unit,
    onToggleBodyParts: (Boolean) -> Unit,
    onSelectSlot: (AtlasPartSlot) -> Unit,
    onToggleSlotVisible: (AtlasPartSlot, Boolean) -> Unit,
    onToggleSlotLocked: (AtlasPartSlot) -> Unit,
    onImportSlotPng: (AtlasPartSlot) -> Unit,
    onEditSlotPro: (AtlasPartSlot) -> Unit,
    onClearSlotPng: (AtlasPartSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Preview & Body Parts toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Switch(
                        checked = previewEnabled,
                        onCheckedChange = onTogglePreview,
                        modifier = Modifier.testTag("maker_toggle_preview")
                    )
                    Text("Preview", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Body Parts", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    Switch(
                        checked = bodyPartsExpanded,
                        onCheckedChange = onToggleBodyParts,
                        modifier = Modifier.testTag("maker_toggle_body_parts")
                    )
                }
            }

            if (bodyPartsExpanded) {
                HorizontalDivider(color = StudioBorderSubtle)
                val activeSlots = remember(config.schemaType) {
                    AtlasSchemaEngine.slotsForSchema(config.resolvedSchema)
                }
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("maker_body_parts_list"),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(activeSlots, key = { it.id }) { slot ->
                        val placement = config.placementFor(slot)
                        val hasCustomPart = !placement.partImagePath.isNullOrBlank()
                        val isSvgPart = SvgAtlasRenderer.isSvgPath(placement.partImagePath)
                        val hasSheetSlice = slot in loadedSheetSlots
                        val isSelected = slot == selectedSlot
                        val slotColor = Color(ProceduralRigRenderer.parseColorSafe(slot.guideColorHex, 0xFF38BDF8.toInt()))

                        Surface(
                            color = if (isSelected) ElectricCyanDim else StudioPanel,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) ElectricCyan else StudioBorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSlot(slot) }
                                .testTag("maker_part_row_${slot.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Checkbox(
                                    checked = placement.visible,
                                    onCheckedChange = { checked -> onToggleSlotVisible(slot, checked) },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("maker_part_vis_${slot.id}")
                                )

                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(slotColor)
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = slot.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            hasCustomPart && isSvgPart -> "SVG Loaded"
                                            hasCustomPart -> "PNG Loaded"
                                            hasSheetSlice -> "From Sheet"
                                            else -> slot.category.displayName
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            hasCustomPart -> EmeraldLayer
                                            hasSheetSlice -> ElectricCyan
                                            else -> StudioTextMuted
                                        },
                                        maxLines = 1
                                    )
                                }

                                IconButton(
                                    onClick = { onToggleSlotLocked(slot) },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("maker_part_lock_${slot.id}")
                                ) {
                                    Icon(
                                        imageVector = if (placement.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        contentDescription = if (placement.locked) "Unlock ${slot.label}" else "Lock ${slot.label}",
                                        tint = if (placement.locked) AmberKeyframe else StudioTextMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                if (hasCustomPart) {
                                    IconButton(
                                        onClick = { onClearSlotPng(slot) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Clear,
                                            contentDescription = "Clear ${slot.label}",
                                            tint = CoralPlayhead,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onEditSlotPro(slot) },
                                    modifier = Modifier
                                        .size(30.dp)
                                        .testTag("maker_part_edit_pro_${slot.id}")
                                ) {
                                    Icon(
                                        Icons.Rounded.Brush,
                                        contentDescription = "Edit ${slot.label} in Slot Editor Pro",
                                        tint = Color(0xFFF472B6),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                FilledTonalButton(
                                    onClick = { onImportSlotPng(slot) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (hasCustomPart) EmeraldLayer.copy(alpha = 0.2f) else StudioCard,
                                        contentColor = if (hasCustomPart) EmeraldLayer else ElectricCyan
                                    ),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("maker_part_import_${slot.id}")
                                ) {
                                    Icon(Icons.Rounded.AddPhotoAlternate, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (hasCustomPart) "Swap" else "PNG/SVG", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
