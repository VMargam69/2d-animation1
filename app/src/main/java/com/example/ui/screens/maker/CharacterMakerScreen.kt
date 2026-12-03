package com.example.ui.screens.maker

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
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
import com.example.engine.ActiveRecolorState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs

private enum class MakerBottomDockMode {
    BODY_PARTS,
    RIG_FIT,
    RECOLOR
}

/**
 * Complete Offline-First Pixel-Perfect Custom Character Maker & Sprite-Sheet Studio:
 * - 2-Mode Toggle: Workspace Mode (Drag OFF: pan/pinch-zoom) vs Part Edit Mode (Drag ON: move/scale/rotate + Lock Part).
 * - Supports BOTH transparent PNG and vector SVG per part or as a full 2048x2048 / 4096x4096 atlas.
 * - Live Pose/Expression tester (Idle, Walk, Run, Eye Close, Talk 1-10, Hand Poses, MTH1-MTH4).
 * - Non-blocking inline Rig Fit & Concentric Joints dock + Skin & Outfit Recolor dock below visible Live Preview.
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

    // Inspector & Inline Dock state (Rig Fit & Recolor stay inline so Live Preview is NEVER covered!)
    var previewEnabled by remember { mutableStateOf(true) }
    var previewFullFocus by remember { mutableStateOf(false) }
    var atlasFullFocus by remember { mutableStateOf(false) }
    var bodyPartsExpanded by remember { mutableStateOf(true) }
    var bottomDockMode by remember { mutableStateOf(MakerBottomDockMode.BODY_PARTS) }
    val liveRigState = remember { LiveRigPreviewState(initialRigFit = config.rigFit) }
    LaunchedEffect(config.rigFit) {
        liveRigState.applyRigFit(config.rigFit)
    }
    var showCodeDialog by remember { mutableStateOf(false) }
    var showPngSlicer by remember { mutableStateOf(false) }
    var showAuditDialog by remember { mutableStateOf(false) }
    var editingProSlot by remember { mutableStateOf<AtlasPartSlot?>(null) }

    var selectedSlot by remember { mutableStateOf<AtlasPartSlot?>(AtlasPartSlot.HEAD) }
    var pendingImportSlot by remember { mutableStateOf<AtlasPartSlot?>(null) }
    var recolorBackup by remember { mutableStateOf<RecolorBackupSnapshot?>(null) }
    var activeRecolorState by remember { mutableStateOf(ActiveRecolorState()) }
    var recolorAllAngles by remember { mutableStateOf(true) }
    var focusSlotTrigger by remember { mutableStateOf<Pair<AtlasPartSlot, Int>?>(null) }

    var statusBanner by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    // Auto-dismiss transient feedback banners so they never permanently steal vertical workspace space
    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(2600L)
            statusBanner = null
        }
    }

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

    // Fast in-memory LRU preview cache (6 entries = instant 5-angle switching with zero lag!)
    // Export still renders SVG at full 2048px/4096px Ultra-HD via runExportAtlas & loadOrSliceAtlasForExport.
    val previewAtlasCache = remember {
        object : LinkedHashMap<String, Pair<Bitmap, Map<AtlasPartSlot, Bitmap>>>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Pair<Bitmap, Map<AtlasPartSlot, Bitmap>>>?
            ): Boolean = size > 6
        }
    }

    // Async load imported full sprite sheet + slice cache on Dispatchers.IO (fast 1024px SVG preview, 1280px PNG preview)
    LaunchedEffect(config.importedFullSheetPath, config.schemaType, config.slotBoxes) {
        val path = config.importedFullSheetPath
        val activeSchema = config.resolvedSchema
        val customBoxes = config.slotBoxes
        if (path.isNullOrBlank()) {
            importedSheetBitmap = null
            importedSheetSlices = emptyMap()
        } else {
            val cacheKey = "$path|${activeSchema.id}|${customBoxes.hashCode()}"
            val cached = previewAtlasCache[cacheKey]
            if (cached != null && !cached.first.isRecycled) {
                importedSheetBitmap = cached.first
                importedSheetSlices = cached.second
            } else {
                val previewMaxPx = if (SvgAtlasRenderer.isSvgPath(path)) {
                    LocalAssetStorage.PREVIEW_ATLAS_MAX_DIM
                } else {
                    1280
                }
                val loaded = withContext(Dispatchers.IO) {
                    val bmp = assetStorage.loadBitmapFromFile(path, maxDimension = previewMaxPx)
                    val slices = bmp?.let {
                        SpriteAtlasEngine.sliceAtlasIntoParts(
                            atlasBitmap = it,
                            schema = activeSchema,
                            customBoxes = customBoxes
                        )
                    } ?: emptyMap()
                    bmp to slices
                }
                val loadedBmp = loaded.first
                if (loadedBmp != null && !loadedBmp.isRecycled) {
                    previewAtlasCache[cacheKey] = loadedBmp to loaded.second
                }
                importedSheetBitmap = loadedBmp
                importedSheetSlices = loaded.second
            }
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

    // Assemble live rig preview slices respecting visibility AND live Part-Mode transforms (offset/scale/rotate)
    val basePreviewSlices = remember(individualPartBitmaps, importedSheetSlices, showImportedSheet, config.placements) {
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

    val livePreviewSlices by produceState<Map<AtlasPartSlot, Bitmap>>(
        initialValue = basePreviewSlices,
        key1 = basePreviewSlices,
        key2 = config.placements
    ) {
        val hasAnyNonIdentity = basePreviewSlices.keys.any { slot ->
            val p = config.placementFor(slot)
            abs(p.offsetX) > 0.001f || abs(p.offsetY) > 0.001f ||
                abs(p.scale - 1f) > 0.001f || abs(p.rotationDeg) > 0.05f
        }
        if (!hasAnyNonIdentity) {
            value = basePreviewSlices
        } else {
            val placementsSnapshot = config.placements
            value = withContext(Dispatchers.IO) {
                val out = LinkedHashMap<AtlasPartSlot, Bitmap>(basePreviewSlices.size)
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
                for ((slot, srcBmp) in basePreviewSlices) {
                    if (srcBmp.isRecycled) continue
                    val p = placementsSnapshot[slot.id]
                    val needsTx = p != null && (
                        abs(p.offsetX) > 0.001f || abs(p.offsetY) > 0.001f ||
                            abs(p.scale - 1f) > 0.001f || abs(p.rotationDeg) > 0.05f
                        )
                    if (!needsTx) {
                        out[slot] = srcBmp
                    } else {
                        val w = srcBmp.width.coerceAtLeast(1)
                        val h = srcBmp.height.coerceAtLeast(1)
                        val txBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val c = AndroidCanvas(txBmp)
                        c.save()
                        c.translate(w * 0.5f + p.offsetX * w, h * 0.5f + p.offsetY * h)
                        if (abs(p.rotationDeg) > 0.05f) c.rotate(p.rotationDeg)
                        if (abs(p.scale - 1f) > 0.001f) c.scale(p.scale, p.scale)
                        c.drawBitmap(srcBmp, -w * 0.5f, -h * 0.5f, paint)
                        c.restore()
                        out[slot] = txBmp
                    }
                }
                out
            }
        }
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
                    recolorBackup = null
                    activeRecolorState = ActiveRecolorState()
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
                    recolorBackup = null
                    activeRecolorState = ActiveRecolorState()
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
                    rigFit = liveRigState.snapshotRigFit()
                )
                val hasRasterPartOverrides = cleanConfig.placements.values.any {
                    !it.partImagePath.isNullOrBlank() && !SvgAtlasRenderer.isSvgPath(it.partImagePath)
                }
                val hasCustomSlotTransforms = cleanConfig.placements.values.any {
                    !it.visible || !it.partImagePath.isNullOrBlank() ||
                        abs(it.offsetX) > 0.001f || abs(it.offsetY) > 0.001f ||
                        abs(it.scale - 1f) > 0.001f || abs(it.rotationDeg) > 0.05f
                }
                val canPreserveLosslessSvgOnSave = saveToLibraryAfter &&
                    cleanConfig.isSvgMode &&
                    !hasRasterPartOverrides &&
                    !hasCustomSlotTransforms &&
                    (!cleanConfig.importedFullSheetPath.isNullOrBlank() && SvgAtlasRenderer.isSvgPath(cleanConfig.importedFullSheetPath) ||
                        !cleanConfig.inlineAtlasSvg.isNullOrBlank())

                if (canPreserveLosslessSvgOnSave) {
                    val resolvedSvgPath = withContext(Dispatchers.IO) {
                        val existingPath = cleanConfig.importedFullSheetPath
                        if (!existingPath.isNullOrBlank() && SvgAtlasRenderer.isSvgPath(existingPath)) {
                            existingPath
                        } else {
                            cleanConfig.inlineAtlasSvg?.let { svgText ->
                                assetStorage.exportCleanAtlasSvg(svgText, "${cleanConfig.textureName}_${activeAngle.name.lowercase()}")
                            }
                        }
                    }
                    if (!resolvedSvgPath.isNullOrBlank()) {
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
                            put(activeAngle.name, resolvedSvgPath)
                        }
                        val updatedAtlasCfg = cleanConfig.copy(
                            poseTemplate = AtlasPoseTemplate.fromOrientation(activeAngle),
                            textureName = finalCharName,
                            renderMode = "SVG",
                            importedFullSheetPath = resolvedSvgPath,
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
                            customImagePath = resolvedSvgPath,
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
                        statusBanner = "Saved \"${finalChar.name}\" (Ultra-HD 4K Vector SVG + JSON rig)"
                        return@launch
                    }
                }

                val result = withContext(Dispatchers.IO) {
                    val exportTargetPx = if (SvgAtlasRenderer.isSvgPath(cleanConfig.importedFullSheetPath)) {
                        maxOf(resPx, LocalAssetStorage.EXPORT_SVG_ATLAS_MAX_DIM)
                    } else {
                        resPx
                    }
                    val fullSheetForExport = if (showImportedSheet && !cleanConfig.importedFullSheetPath.isNullOrBlank()) {
                        assetStorage.loadBitmapFromFile(cleanConfig.importedFullSheetPath, maxDimension = exportTargetPx)
                    } else null
                    val exportParts = LinkedHashMap<AtlasPartSlot, Bitmap>()
                    for (slot in AtlasSchemaEngine.slotsForSchema(cleanConfig.resolvedSchema)) {
                        val p = cleanConfig.placementFor(slot)
                        if (!p.visible || p.partImagePath.isNullOrBlank()) continue
                        val partMaxDim = if (SvgAtlasRenderer.isSvgPath(p.partImagePath)) 2048 else 1536
                        val bmp = assetStorage.loadBitmapFromFile(p.partImagePath, maxDimension = partMaxDim)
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

    suspend fun ensureRecolorBackupAsync(): RecolorBackupSnapshot {
        val existing = recolorBackup
        if (existing != null && (existing.angleKey == activeAngle.name || existing.originalAnglePaths.containsKey(activeAngle.name))) {
            return existing
        }
        val snap = withContext(Dispatchers.IO) {
            val origAnglePaths = LinkedHashMap<String, String>()
            val origAngleSvgs = LinkedHashMap<String, String>()

            // Capture all configured angle paths & inline SVGs
            config.angleAtlasPaths.forEach { (k, path) ->
                if (path.isNotBlank()) origAnglePaths[k] = path
            }
            config.angleInlineSvgs.forEach { (k, svg) ->
                if (svg.isNotBlank()) origAngleSvgs[k] = svg
            }

            // Ensure Kaito demo captures all 5 angle SVGs so 5-Angle Sync Recolor works instantaneously
            if (isKaitoDemoLoaded) {
                for (orient in CharacterOrientation.entries) {
                    val key = orient.name
                    if (!origAnglePaths.containsKey(key)) {
                        origAnglePaths[key] = com.example.data.KaitoCyberRunnerSvgCatalog.assetUriForOrientation(orient)
                    }
                    if (!origAngleSvgs.containsKey(key)) {
                        origAngleSvgs[key] = com.example.data.KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(orient)
                    }
                }
            }

            // Hydrate SVG text for any SVG angle paths missing inline text
            for ((key, path) in origAnglePaths) {
                if (!origAngleSvgs.containsKey(key) && SvgAtlasRenderer.isSvgPath(path)) {
                    assetStorage.readSvgTextFromPath(path)?.takeIf { it.isNotBlank() }?.let {
                        origAngleSvgs[key] = it
                    }
                }
            }

            // Ensure current active angle is present
            val curPath = config.importedFullSheetPath
            if (!curPath.isNullOrBlank()) {
                origAnglePaths.putIfAbsent(activeAngle.name, curPath)
            }
            val resolvedCurSvg = config.inlineAtlasSvg
                ?: origAngleSvgs[activeAngle.name]
                ?: curPath?.takeIf { SvgAtlasRenderer.isSvgPath(it) }?.let {
                    assetStorage.readSvgTextFromPath(it)
                }
            if (!resolvedCurSvg.isNullOrBlank()) {
                origAngleSvgs.putIfAbsent(activeAngle.name, resolvedCurSvg)
            }

            RecolorBackupSnapshot(
                angleKey = activeAngle.name,
                originalSheetPath = curPath,
                originalInlineSvg = resolvedCurSvg,
                originalSlotPaths = config.placements.mapValues { it.value.partImagePath },
                originalSlotSvgs = config.placements.mapValues { it.value.svgInline },
                originalAnglePaths = origAnglePaths,
                originalAngleSvgs = origAngleSvgs
            )
        }
        recolorBackup = snap
        return snap
    }

    /**
     * Deterministic, non-destructive composite recolor:
     * ALWAYS starts from the pristine original backup SVG / Bitmap and applies activeRecolorState
     * (skin + all active garment zones) in one clean pass — eliminating color drift & trapped outlines!
     */
    fun applyCompositeRecolor(nextState: ActiveRecolorState, summaryLabel: String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val backup = ensureRecolorBackupAsync()
                activeRecolorState = nextState

                val activeKey = activeAngle.name
                val schema = config.resolvedSchema
                val curOrigSvg = backup.originalAngleSvgs[activeKey] ?: backup.originalInlineSvg

                if (!curOrigSvg.isNullOrBlank()) {
                    val result = withContext(Dispatchers.IO) {
                        val nextAnglePaths = LinkedHashMap(config.angleAtlasPaths)
                        val nextAngleSvgs = LinkedHashMap(config.angleInlineSvgs)

                        val targetAngleKeys = if (recolorAllAngles && backup.originalAngleSvgs.isNotEmpty()) {
                            backup.originalAngleSvgs.keys.toList()
                        } else {
                            listOf(activeKey)
                        }

                        var activeSavedPath: String? = null
                        var activeFinalSvg: String? = null
                        var syncedCount = 0

                        for (angleKey in targetAngleKeys) {
                            val origAngleSvg = backup.originalAngleSvgs[angleKey] ?: continue
                            val finalSvg = if (nextState.skinHex == null && nextState.outfitHexByZone.isEmpty()) {
                                origAngleSvg
                            } else {
                                CharacterRecolorCore.recolorSvgComposite(origAngleSvg, nextState, schema)
                            }
                            val savedPath = assetStorage.exportCleanAtlasSvg(
                                finalSvg,
                                "${config.textureName}_recolor_${angleKey.lowercase()}"
                            )
                            if (savedPath != null) {
                                nextAnglePaths[angleKey] = savedPath
                                nextAngleSvgs[angleKey] = finalSvg
                                syncedCount++
                                if (angleKey == activeKey) {
                                    activeSavedPath = savedPath
                                    activeFinalSvg = finalSvg
                                }
                            }
                        }

                        Triple(activeSavedPath, activeFinalSvg, Triple(nextAnglePaths, nextAngleSvgs, syncedCount))
                    }

                    val activePath = result.first
                    val activeSvg = result.second
                    val (nextPaths, nextSvgs, syncedCount) = result.third
                    if (activePath != null && activeSvg != null) {
                        config = config.copy(
                            importedFullSheetPath = activePath,
                            inlineAtlasSvg = activeSvg,
                            angleAtlasPaths = nextPaths,
                            angleInlineSvgs = nextSvgs,
                            renderMode = "SVG"
                        )
                        showImportedSheet = true
                        statusBanner = if (syncedCount > 1) {
                            "$summaryLabel (synced all $syncedCount angles)"
                        } else {
                            "$summaryLabel (HD SVG)"
                        }
                    } else {
                        statusBanner = "Could not save recolored SVG — check storage."
                    }
                } else {
                    // Non-destructive raster PNG composite pass from pristine original backup
                    val updated = withContext(Dispatchers.IO) {
                        var newSheetPath = backup.originalSheetPath ?: config.importedFullSheetPath
                        val srcPath = backup.originalSheetPath ?: config.importedFullSheetPath
                        if (!srcPath.isNullOrBlank()) {
                            val loadedBmp = assetStorage.loadBitmapFromFile(srcPath, maxDimension = selectedResolution.px)
                            if (loadedBmp != null && !loadedBmp.isRecycled) {
                                var workBmp: Bitmap = loadedBmp
                                var ownsWork = false
                                nextState.skinHex?.let { skinHex ->
                                    val nextBmp = CharacterRecolorAndroid.recolorBitmapSkin(workBmp, skinHex)
                                    if (ownsWork) workBmp.recycle()
                                    workBmp = nextBmp
                                    ownsWork = true
                                }
                                for ((zone, garmentHex) in nextState.outfitHexByZone) {
                                    val nextBmp = CharacterRecolorAndroid.recolorBitmapGarmentRegion(
                                        source = workBmp,
                                        zone = zone,
                                        targetGarmentHex = garmentHex,
                                        schema = schema,
                                        customBoxes = config.slotBoxes
                                    )
                                    if (ownsWork) workBmp.recycle()
                                    workBmp = nextBmp
                                    ownsWork = true
                                }
                                if (ownsWork) {
                                    val saved = assetStorage.exportTransparentAtlasPng(
                                        workBmp,
                                        "${config.textureName}_recolor",
                                        saveToGallery = false
                                    )
                                    workBmp.recycle()
                                    if (saved != null) newSheetPath = saved.internalPath
                                }
                            }
                        }

                        val nextPlacements = LinkedHashMap(config.placements)
                        for ((slotId, origPath) in backup.originalSlotPaths) {
                            if (origPath.isNullOrBlank()) continue
                            val curP = nextPlacements[slotId] ?: continue
                            val slotEnum = AtlasPartSlot.fromId(slotId)
                            var workSlot = assetStorage.loadBitmapFromFile(origPath, maxDimension = 768) ?: continue
                            var ownsSlot = false
                            nextState.skinHex?.let { skinHex ->
                                val nextBmp = CharacterRecolorAndroid.recolorBitmapSkin(workSlot, skinHex)
                                if (ownsSlot) workSlot.recycle()
                                workSlot = nextBmp
                                ownsSlot = true
                            }
                            if (slotEnum != null) {
                                for ((zone, garmentHex) in nextState.outfitHexByZone) {
                                    if (slotEnum in zone.slots) {
                                        val nextBmp = CharacterRecolorAndroid.recolorSingleSlotBitmapGarment(
                                            source = workSlot,
                                            targetGarmentHex = garmentHex,
                                            protectSkin = zone != OutfitGarmentZone.HAIR
                                        )
                                        if (ownsSlot) workSlot.recycle()
                                        workSlot = nextBmp
                                        ownsSlot = true
                                    }
                                }
                            }
                            if (ownsSlot) {
                                val saved = assetStorage.exportTransparentAtlasPng(
                                    workSlot,
                                    "${config.textureName}_${slotId}_recolor",
                                    saveToGallery = false
                                )
                                workSlot.recycle()
                                if (saved != null) {
                                    nextPlacements[slotId] = curP.copy(partImagePath = saved.internalPath)
                                }
                            } else {
                                nextPlacements[slotId] = curP.copy(partImagePath = origPath)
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
                    statusBanner = "$summaryLabel (outlines & eyes protected)"
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun applySkinRecolor(targetHex: String) {
        val nextState = activeRecolorState.copy(skinHex = targetHex)
        applyCompositeRecolor(nextState, "Skin tone -> $targetHex")
    }

    fun applyOutfitRecolor(zone: OutfitGarmentZone, targetHex: String) {
        val nextZones = LinkedHashMap(activeRecolorState.outfitHexByZone).apply {
            put(zone, targetHex)
        }
        val nextState = activeRecolorState.copy(outfitHexByZone = nextZones)
        applyCompositeRecolor(nextState, "Dyed ${zone.label} -> $targetHex")
    }

    fun clearOutfitZoneRecolor(zone: OutfitGarmentZone) {
        val nextZones = LinkedHashMap(activeRecolorState.outfitHexByZone).apply {
            remove(zone)
        }
        val nextState = activeRecolorState.copy(outfitHexByZone = nextZones)
        applyCompositeRecolor(nextState, "Restored ${zone.label} original color")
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
        val restoredAnglePaths = LinkedHashMap(config.angleAtlasPaths).apply {
            putAll(snap.originalAnglePaths)
        }
        val restoredAngleSvgs = LinkedHashMap(config.angleInlineSvgs).apply {
            putAll(snap.originalAngleSvgs)
        }
        val activeOrigPath = snap.originalAnglePaths[activeAngle.name] ?: snap.originalSheetPath
        val activeOrigSvg = snap.originalAngleSvgs[activeAngle.name] ?: snap.originalInlineSvg
        config = config.copy(
            importedFullSheetPath = activeOrigPath,
            inlineAtlasSvg = activeOrigSvg,
            angleAtlasPaths = restoredAnglePaths,
            angleInlineSvgs = restoredAngleSvgs,
            placements = restoredPlacements
        )
        recolorBackup = null
        activeRecolorState = ActiveRecolorState()
        statusBanner = "Restored original colors!"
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
            initialRigFit = liveRigState.snapshotRigFit(),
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
                recolorBackup = null
                activeRecolorState = ActiveRecolorState()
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
        activeRecolorState = ActiveRecolorState()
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
        // Preserve multi-angle recolor backup & state when all angles were backed up
        val keepBackup = recolorBackup?.originalAnglePaths?.containsKey(nextOrientation.name) == true
        if (!keepBackup) {
            recolorBackup = null
            activeRecolorState = ActiveRecolorState()
        }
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
            statusBanner = "Switched to ${nextOrientation.displayName} angle"
        } else {
            config = config.copy(
                poseTemplate = targetPose,
                angleAtlasPaths = updatedPaths,
                angleInlineSvgs = updatedSvgs
            )
            statusBanner = "Angle: ${nextOrientation.displayName} — tap Import or Slicer to assign dedicated art"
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
            // Auto-dismissing ultra-slim status banner
            statusBanner?.let { banner ->
                Surface(
                    color = ElectricCyanDim,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { statusBanner = null },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(Icons.Rounded.Close, "Dismiss status", tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    color = ElectricCyan,
                    trackColor = StudioPanel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp, vertical = 4.dp)
            ) {
                val isWide = maxWidth >= 740.dp
                val selectedIsLocked = selectedSlot?.let { config.isSlotLocked(it) } == true
                val toggleFaceBakedAction = {
                    val next = !config.faceBakedInHead
                    config = config.copy(faceBakedInHead = next)
                    statusBanner = if (next) {
                        "Face Baked in Head ON"
                    } else {
                        "Separate eye/brow/mouth slots active"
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
                val toggleRigFitDockAction = {
                    if (bottomDockMode == MakerBottomDockMode.RIG_FIT) {
                        bottomDockMode = MakerBottomDockMode.BODY_PARTS
                        liveRigState.showJointGuidesState.value = false
                        liveRigState.resetPoseTest()
                        val latestFit = liveRigState.snapshotRigFit()
                        if (config.rigFit != latestFit) {
                            config = config.copy(rigFit = latestFit)
                        }
                    } else {
                        bottomDockMode = MakerBottomDockMode.RIG_FIT
                        previewEnabled = true
                        bodyPartsExpanded = true
                        liveRigState.showJointGuidesState.value = true
                    }
                }
                val toggleRecolorDockAction = {
                    if (bottomDockMode == MakerBottomDockMode.RECOLOR) {
                        bottomDockMode = MakerBottomDockMode.BODY_PARTS
                    } else {
                        bottomDockMode = MakerBottomDockMode.RECOLOR
                        previewEnabled = true
                        bodyPartsExpanded = true
                        liveRigState.showJointGuidesState.value = false
                        liveRigState.resetPoseTest()
                    }
                }

                if (isWide) {
                    // Wide / Tablet / Landscape Layout: Full-width Stage + Inline Side Dock (Rig Fit / Recolor / Body Parts)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (previewEnabled && !atlasFullFocus) {
                                LiveRigPreviewPanel(
                                    poseTemplate = config.poseTemplate,
                                    testAnimation = testAnimation,
                                    liveSlices = livePreviewSlices,
                                    orientation = activeAngle,
                                    skipFaceOverlays = config.faceBakedInHead,
                                    liveRigState = liveRigState,
                                    isFullFocus = previewFullFocus,
                                    onToggleFullFocus = {
                                        previewFullFocus = !previewFullFocus
                                        if (previewFullFocus) atlasFullFocus = false
                                    },
                                    modifier = Modifier
                                        .then(if (previewFullFocus) Modifier.weight(1f) else Modifier.width(248.dp))
                                        .fillMaxHeight()
                                )
                            }

                            if (!previewEnabled || !previewFullFocus) {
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
                                    isFullFocus = atlasFullFocus,
                                    onToggleFullFocus = if (previewEnabled) {
                                        {
                                            atlasFullFocus = !atlasFullFocus
                                            if (atlasFullFocus) previewFullFocus = false
                                        }
                                    } else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }

                            when (bottomDockMode) {
                                MakerBottomDockMode.RIG_FIT -> {
                                    RigFitInlineDock(
                                        liveRigState = liveRigState,
                                        schemaType = config.resolvedSchema,
                                        onCommitRigFit = { nextFit ->
                                            val clean = nextFit.sanitized()
                                            if (config.rigFit != clean) {
                                                config = config.copy(rigFit = clean)
                                            }
                                        },
                                        onSelectSchema = { nextSchema ->
                                            config = config.copy(schemaType = nextSchema.id)
                                            statusBanner = "Schema: ${nextSchema.displayName}"
                                        },
                                        onClose = {
                                            bottomDockMode = MakerBottomDockMode.BODY_PARTS
                                            liveRigState.showJointGuidesState.value = false
                                            liveRigState.resetPoseTest()
                                            val latestFit = liveRigState.snapshotRigFit()
                                            if (config.rigFit != latestFit) {
                                                config = config.copy(rigFit = latestFit)
                                            }
                                        },
                                        modifier = Modifier
                                            .width(292.dp)
                                            .fillMaxHeight()
                                    )
                                }
                                MakerBottomDockMode.RECOLOR -> {
                                    CharacterRecolorInlineDock(
                                        activeRecolorState = activeRecolorState,
                                        recolorAllAngles = recolorAllAngles,
                                        hasBackup = recolorBackup != null,
                                        isBusy = isBusy,
                                        onToggleRecolorAllAngles = { recolorAllAngles = it },
                                        onApplySkinHex = { hex -> applySkinRecolor(hex) },
                                        onApplyOutfitHex = { zone, hex -> applyOutfitRecolor(zone, hex) },
                                        onClearOutfitZone = { zone -> clearOutfitZoneRecolor(zone) },
                                        onResetAll = { resetAllRecolors() },
                                        onClose = { bottomDockMode = MakerBottomDockMode.BODY_PARTS },
                                        modifier = Modifier
                                            .width(292.dp)
                                            .fillMaxHeight()
                                    )
                                }
                                MakerBottomDockMode.BODY_PARTS -> {
                                    RightPartsInspectorPanel(
                                        config = config,
                                        selectedSlot = selectedSlot,
                                        previewEnabled = previewEnabled,
                                        previewFullFocus = previewFullFocus,
                                        bodyPartsExpanded = bodyPartsExpanded,
                                        loadedSheetSlots = if (showImportedSheet) importedSheetSlices.keys else emptySet(),
                                        onTogglePreview = {
                                            previewEnabled = it
                                            if (!it) previewFullFocus = false
                                        },
                                        onTogglePreviewFullFocus = {
                                            previewEnabled = true
                                            previewFullFocus = !previewFullFocus
                                        },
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
                            }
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
                            isRigFitActive = bottomDockMode == MakerBottomDockMode.RIG_FIT,
                            isRecolorActive = bottomDockMode == MakerBottomDockMode.RECOLOR,
                            isBusy = isBusy,
                            onImportTex = {
                                fullSheetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                            },
                            onExportTex = { runExportAtlas(saveToLibraryAfter = false) },
                            onOpenSlotEditorPro = { editingProSlot = selectedSlot ?: AtlasPartSlot.HEAD },
                            onOpenPngSlicer = { showPngSlicer = true },
                            onOpenRigFit = toggleRigFitDockAction,
                            onOpenRecolor = toggleRecolorDockAction,
                            onOpenAudit = { showAuditDialog = true },
                            onOpenCodeDialog = { showCodeDialog = true }
                        )
                    }
                } else {
                    // Compact Portrait Phone Layout:
                    // 1) Generous Live Preview + Atlas Canvas (never covered by popups!)
                    // 2) Compact Horizontal View Toggles (Pan, BG, Chart, IMG, Face, Lock, Reset)
                    // 3) Compact Quick Studio Tools (Idle, Import, PNG Slicer, Edit Slot, Recolor, Rig Fit, Audit, Export, Code)
                    // 4) Non-Blocking Inline Dock at bottom (Body Parts OR Live Rig Fit OR Live Skin/Outfit Recolor!)
                    val dockIsExpanded = bottomDockMode != MakerBottomDockMode.BODY_PARTS || bodyPartsExpanded
                    val stageWeight = when {
                        !dockIsExpanded -> 1f
                        bottomDockMode == MakerBottomDockMode.RIG_FIT || bottomDockMode == MakerBottomDockMode.RECOLOR -> 0.54f
                        else -> 0.56f
                    }
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(stageWeight)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (previewEnabled && !atlasFullFocus) {
                                LiveRigPreviewPanel(
                                    poseTemplate = config.poseTemplate,
                                    testAnimation = testAnimation,
                                    liveSlices = livePreviewSlices,
                                    orientation = activeAngle,
                                    skipFaceOverlays = config.faceBakedInHead,
                                    liveRigState = liveRigState,
                                    isFullFocus = previewFullFocus,
                                    onToggleFullFocus = {
                                        previewFullFocus = !previewFullFocus
                                        if (previewFullFocus) atlasFullFocus = false
                                    },
                                    modifier = Modifier
                                        .weight(if (previewFullFocus) 1f else 0.44f)
                                        .fillMaxHeight()
                                )
                            }

                            if (!previewEnabled || !previewFullFocus) {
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
                                    isFullFocus = atlasFullFocus,
                                    onToggleFullFocus = if (previewEnabled) {
                                        {
                                            atlasFullFocus = !atlasFullFocus
                                            if (atlasFullFocus) previewFullFocus = false
                                        }
                                    } else null,
                                    modifier = Modifier
                                        .weight(if (previewEnabled && !atlasFullFocus) 0.56f else 1f)
                                        .fillMaxHeight()
                                )
                            }
                        }

                        // Compact Horizontal View Toggles (Pan, BG, Chart, IMG, Face, Lock, Reset)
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

                        // Compact Quick Studio Tools Strip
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
                            isRigFitActive = bottomDockMode == MakerBottomDockMode.RIG_FIT,
                            isRecolorActive = bottomDockMode == MakerBottomDockMode.RECOLOR,
                            isBusy = isBusy,
                            onImportTex = {
                                fullSheetPicker.launch(arrayOf("image/png", "image/webp", "image/svg+xml"))
                            },
                            onExportTex = { runExportAtlas(saveToLibraryAfter = false) },
                            onOpenSlotEditorPro = { editingProSlot = selectedSlot ?: AtlasPartSlot.HEAD },
                            onOpenPngSlicer = { showPngSlicer = true },
                            onOpenRigFit = toggleRigFitDockAction,
                            onOpenRecolor = toggleRecolorDockAction,
                            onOpenAudit = { showAuditDialog = true },
                            onOpenCodeDialog = { showCodeDialog = true }
                        )

                        // Bottom Inline Dock: Rig Fit, Recolor, or Body Parts — never hides Live Preview!
                        when (bottomDockMode) {
                            MakerBottomDockMode.RIG_FIT -> {
                                RigFitInlineDock(
                                    liveRigState = liveRigState,
                                    schemaType = config.resolvedSchema,
                                    onCommitRigFit = { nextFit ->
                                        val clean = nextFit.sanitized()
                                        if (config.rigFit != clean) {
                                            config = config.copy(rigFit = clean)
                                        }
                                    },
                                    onSelectSchema = { nextSchema ->
                                        config = config.copy(schemaType = nextSchema.id)
                                        statusBanner = "Schema: ${nextSchema.displayName}"
                                    },
                                    onClose = {
                                        bottomDockMode = MakerBottomDockMode.BODY_PARTS
                                        liveRigState.showJointGuidesState.value = false
                                        liveRigState.resetPoseTest()
                                        val latestFit = liveRigState.snapshotRigFit()
                                        if (config.rigFit != latestFit) {
                                            config = config.copy(rigFit = latestFit)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(0.46f)
                                        .fillMaxWidth()
                                )
                            }
                            MakerBottomDockMode.RECOLOR -> {
                                CharacterRecolorInlineDock(
                                    activeRecolorState = activeRecolorState,
                                    recolorAllAngles = recolorAllAngles,
                                    hasBackup = recolorBackup != null,
                                    isBusy = isBusy,
                                    onToggleRecolorAllAngles = { recolorAllAngles = it },
                                    onApplySkinHex = { hex -> applySkinRecolor(hex) },
                                    onApplyOutfitHex = { zone, hex -> applyOutfitRecolor(zone, hex) },
                                    onClearOutfitZone = { zone -> clearOutfitZoneRecolor(zone) },
                                    onResetAll = { resetAllRecolors() },
                                    onClose = { bottomDockMode = MakerBottomDockMode.BODY_PARTS },
                                    modifier = Modifier
                                        .weight(0.46f)
                                        .fillMaxWidth()
                                )
                            }
                            MakerBottomDockMode.BODY_PARTS -> {
                                RightPartsInspectorPanel(
                                    config = config,
                                    selectedSlot = selectedSlot,
                                    previewEnabled = previewEnabled,
                                    previewFullFocus = previewFullFocus,
                                    bodyPartsExpanded = bodyPartsExpanded,
                                    loadedSheetSlots = if (showImportedSheet) importedSheetSlices.keys else emptySet(),
                                    onTogglePreview = {
                                        previewEnabled = it
                                        if (!it) previewFullFocus = false
                                    },
                                    onTogglePreviewFullFocus = {
                                        previewEnabled = true
                                        previewFullFocus = !previewFullFocus
                                    },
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
                                            if (bodyPartsExpanded) Modifier.weight(0.44f) else Modifier.wrapContentHeight()
                                        )
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCodeDialog) {
        CharacterCodeDialog(
            config = config,
            assetStorage = assetStorage,
            onApplyImportedConfig = { importedCfg, msg ->
                config = importedCfg
                selectedResolution = AtlasResolution.fromPx(importedCfg.resolutionPx)
                showImportedSheet = true
                recolorBackup = null
                activeRecolorState = ActiveRecolorState()
                statusBanner = msg
            },
            onDismiss = { showCodeDialog = false }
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
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Row 1: Compact Back + Character Name + Save Rig + More Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("maker_back_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.nav_back),
                        tint = StudioTextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                OutlinedTextField(
                    value = textureName,
                    onValueChange = onTextureNameChange,
                    placeholder = { Text("Character Name", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioPanel,
                        unfocusedContainerColor = StudioPanel,
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = StudioBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("maker_texture_name_input")
                )

                Button(
                    onClick = onSaveRig,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldLayer,
                        contentColor = StudioObsidian
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("maker_save_character_btn")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Rig", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                }

                Box {
                    IconButton(
                        onClick = { onToggleMoreMenu(true) },
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("maker_more_menu_btn")
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "More studio tools",
                            tint = StudioTextPrimary,
                            modifier = Modifier.size(20.dp)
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

            // Row 2: Compact Canonical 5-Angle Switcher (Front | 3/4 F | Side | 3/4 B | Back)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    color = if (isSvgMode) StudioBadgeEmeraldBg else StudioActivePillBlue.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSvgMode) EmeraldLayer.copy(alpha = 0.55f) else ElectricCyan.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.height(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                        Text(
                            text = if (isSvgMode) "5-Angle SVG" else "5-Angle",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSvgMode) EmeraldLayer else ElectricCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                AtlasPoseTemplate.entries.forEach { poseTemplate ->
                    val orient = poseTemplate.defaultOrientation
                    val active = orient == activeAngle
                    val hasDedicatedAtlas = isKaitoDemoLoaded || orient.name in configuredAngles
                    Surface(
                        onClick = { onSelectAngle(orient) },
                        color = if (active) StudioActivePillBlue else StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                active -> ElectricCyan
                                hasDedicatedAtlas -> EmeraldLayer.copy(alpha = 0.45f)
                                else -> StudioBorderSubtle
                            }
                        ),
                        modifier = Modifier
                            .height(26.dp)
                            .testTag("maker_angle_${orient.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            if (hasDedicatedAtlas) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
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
                .padding(horizontal = 5.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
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
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, if (active) accentColor else StudioBorderSubtle),
        modifier = Modifier
            .height(27.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accentColor else StudioTextSecondary,
                modifier = Modifier.size(13.dp)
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
 * Compact Horizontal Quick Studio Tools Strip (Idle anim, Import, PNG Slicer, Edit Slot, Recolor, Rig Fit, Audit, Export, Code, 2K/4K)
 * directly above the bottom dock with active-state highlight for Recolor & Rig Fit inline docks.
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
    isRigFitActive: Boolean,
    isRecolorActive: Boolean,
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
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Test Animation Dropdown
            Box {
                OutlinedButton(
                    onClick = { onToggleTestAnimMenu(true) },
                    border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.8f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = StudioBadgeAmberBg.copy(alpha = 0.7f),
                        contentColor = AmberKeyframe
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("maker_test_anim_dropdown")
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = AmberKeyframe, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(testAnimation.displayName, style = MaterialTheme.typography.labelSmall, color = AmberKeyframe, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.ArrowDropDown, null, tint = AmberKeyframe, modifier = Modifier.size(13.dp))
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
                    active = false,
                    enabled = !isBusy,
                    testTag = "maker_load_kaito_demo_btn",
                    onClick = onLoadKaitoDemo
                )
            }

            QuickStudioToolChip(
                label = "Import",
                icon = Icons.Rounded.UploadFile,
                accent = ElectricCyan,
                active = false,
                enabled = !isBusy,
                testTag = "maker_import_tex_btn",
                onClick = onImportTex
            )
            QuickStudioToolChip(
                label = "PNG Slicer",
                icon = Icons.Rounded.ContentCut,
                accent = VioletLayer,
                active = false,
                enabled = !isBusy,
                testTag = "maker_png_slicer_btn",
                onClick = onOpenPngSlicer
            )
            QuickStudioToolChip(
                label = "Edit Slot",
                icon = Icons.Rounded.Brush,
                accent = PinkLayer,
                active = false,
                enabled = !isBusy,
                testTag = "maker_slot_editor_pro_btn",
                onClick = onOpenSlotEditorPro
            )
            QuickStudioToolChip(
                label = "Recolor",
                icon = Icons.Rounded.Palette,
                accent = OrangeLayer,
                active = isRecolorActive,
                enabled = !isBusy,
                testTag = "maker_recolor_btn",
                onClick = onOpenRecolor
            )
            QuickStudioToolChip(
                label = "Rig Fit",
                icon = Icons.Rounded.Tune,
                accent = AmberKeyframe,
                active = isRigFitActive,
                enabled = !isBusy,
                testTag = "maker_rig_fit_btn",
                onClick = onOpenRigFit
            )
            QuickStudioToolChip(
                label = "Audit",
                icon = Icons.Rounded.Verified,
                accent = EmeraldLayer,
                active = false,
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
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .height(28.dp)
                    .testTag("maker_export_tex_btn")
            ) {
                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text("Export", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }

            QuickStudioToolChip(
                label = "Code",
                icon = Icons.Rounded.Code,
                accent = EmeraldLayer,
                active = false,
                enabled = !isBusy,
                testTag = "maker_code_dialog_btn",
                onClick = onOpenCodeDialog
            )

            AtlasResolution.entries.forEach { res ->
                val active = res == resolution
                Surface(
                    onClick = { onSelectResolution(res) },
                    color = if (active) ElectricCyanDim else StudioPanel,
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, if (active) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("maker_res_${res.px}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 7.dp)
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
    active: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = { if (enabled) onClick() },
        color = if (active) accent else accent.copy(alpha = 0.11f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(if (active) 1.5.dp else 1.dp, accent.copy(alpha = if (active) 1f else 0.8f)),
        modifier = Modifier
            .height(28.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) StudioObsidian else accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) StudioObsidian else accent,
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RightPartsInspectorPanel(
    config: SpriteAtlasRigConfig,
    selectedSlot: AtlasPartSlot?,
    previewEnabled: Boolean,
    previewFullFocus: Boolean,
    bodyPartsExpanded: Boolean,
    loadedSheetSlots: Set<AtlasPartSlot>,
    onTogglePreview: (Boolean) -> Unit,
    onTogglePreviewFullFocus: () -> Unit,
    onToggleBodyParts: (Boolean) -> Unit,
    onSelectSlot: (AtlasPartSlot) -> Unit,
    onToggleSlotVisible: (AtlasPartSlot, Boolean) -> Unit,
    onToggleSlotLocked: (AtlasPartSlot) -> Unit,
    onImportSlotPng: (AtlasPartSlot) -> Unit,
    onEditSlotPro: (AtlasPartSlot) -> Unit,
    onClearSlotPng: (AtlasPartSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSlots = remember(config.schemaType) {
        AtlasSchemaEngine.slotsForSchema(config.resolvedSchema)
    }
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .then(if (bodyPartsExpanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Ultra-compact pill toggles for Preview, Full Preview, and Body Parts (saves ~24dp over Material Switch)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        onClick = { onTogglePreview(!previewEnabled) },
                        color = if (previewEnabled) ElectricCyanDim else StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (previewEnabled) ElectricCyan else StudioBorderSubtle),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("maker_toggle_preview")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = if (previewEnabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle live preview",
                                tint = if (previewEnabled) ElectricCyan else StudioTextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (previewEnabled) ElectricCyan else StudioTextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (previewEnabled) {
                        Surface(
                            onClick = onTogglePreviewFullFocus,
                            color = if (previewFullFocus) EmeraldLayer.copy(alpha = 0.20f) else StudioPanel,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (previewFullFocus) EmeraldLayer else StudioBorderSubtle),
                            modifier = Modifier
                                .height(27.dp)
                                .testTag("maker_toggle_preview_full")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 7.dp)
                            ) {
                                Icon(
                                    imageVector = if (previewFullFocus) Icons.Rounded.Splitscreen else Icons.Rounded.Fullscreen,
                                    contentDescription = "Toggle full preview",
                                    tint = if (previewFullFocus) EmeraldLayer else StudioTextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (previewFullFocus) "Split" else "Full",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (previewFullFocus) EmeraldLayer else StudioTextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Surface(
                    onClick = { onToggleBodyParts(!bodyPartsExpanded) },
                    color = if (bodyPartsExpanded) ElectricCyanDim else StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (bodyPartsExpanded) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .height(27.dp)
                        .testTag("maker_toggle_body_parts")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "Body Parts (${activeSlots.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (bodyPartsExpanded) ElectricCyan else StudioTextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (bodyPartsExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "Toggle body parts list",
                            tint = if (bodyPartsExpanded) ElectricCyan else StudioTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            if (bodyPartsExpanded) {
                HorizontalDivider(color = StudioBorderSubtle)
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
