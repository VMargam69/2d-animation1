package com.example.ui.screens.maker

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LocalAssetStorage
import com.example.engine.*
import com.example.model.*
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class SlicerWorkMode { PICK_PARTS, NINE_PIN_CUT }
private enum class SlicerCanvasBg(val label: String) { CHECKER("Checker"), DARK("Dark"), LIGHT("Light") }

/**
 * Full-Screen Smart PNG Slicer Studio:
 * - 5-Angle Turnaround Banks (`FRONT`, `3/4 FRONT`, `SIDE`, `3/4 BACK`, `BACK`)
 * - Default `1-Tap Pick Parts` mode (Body 15 | Face 12 | Hands+ 9 = 36 studio_v1 slots)
 *   with BFS Island Tap-Grab (<= 10px), Custom Drag-Box (>= 12px), Auto-Next, Auto-Detect
 * - Secondary `9-Pin Auto-Cut` mode (draggable 9-pin skeleton -> rotated bone cropper)
 * - `Auto-BG` (4-corner BFS with Black-BG Safety Guard) & `Split 5-View Sheet`
 * - Slim View HUD docked cleanly BELOW the canvas (Fit / Zoom / Pan / BG Toggle)
 * - ZERO per-frame Paint/Rect allocations inside Canvas draw loops.
 */
@Composable
fun PngAtlasSlicerScreen(
    characterName: String,
    initialRigFit: RigFitConfig,
    assetStorage: LocalAssetStorage,
    onLoadedIntoRig: (atlasFilePath: String, meta: PngFcMeta, poseTemplate: AtlasPoseTemplate) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()

    var activeOrientation by remember { mutableStateOf(CharacterOrientation.THREE_QUARTER_FRONT) }
    var banks by remember {
        mutableStateOf(
            PngAtlasSlicerCore.TURNAROUND_ANGLES.associateWith { AngleSlicerBank(it) }
        )
    }
    var displayBitmaps by remember { mutableStateOf<Map<CharacterOrientation, Bitmap>>(emptyMap()) }

    var workMode by remember { mutableStateOf(SlicerWorkMode.PICK_PARTS) }
    var activeTab by remember { mutableStateOf(SlicerSlotTab.BODY) }
    var activeSlot by remember { mutableStateOf(AtlasPartSlot.HEAD) }
    var autoNext by remember { mutableStateOf(true) }
    var panMode by remember { mutableStateOf(false) }
    var canvasBg by remember { mutableStateOf(SlicerCanvasBg.CHECKER) }

    var canvasZoom by remember { mutableFloatStateOf(1f) }
    var canvasPan by remember { mutableStateOf(Offset.Zero) }
    var dragStartImg by remember { mutableStateOf<Offset?>(null) }
    var dragCurrImg by remember { mutableStateOf<Offset?>(null) }
    var draggingPinIndex by remember { mutableIntStateOf(-1) }

    var isBusy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Import a PNG sprite sheet, cutout, or 5-view turnaround to start.") }

    val currentBank = banks[activeOrientation] ?: AngleSlicerBank(activeOrientation)
    val currentBitmap = displayBitmaps[activeOrientation]

    fun updateBank(orientation: CharacterOrientation, transform: (AngleSlicerBank) -> AngleSlicerBank) {
        val old = banks[orientation] ?: AngleSlicerBank(orientation)
        banks = banks + (orientation to transform(old))
    }

    fun advanceToNextSlot(justPicked: AtlasPartSlot, pickedMap: Map<AtlasPartSlot, PixelBuffer>) {
        if (!autoNext) return
        val tabSlots = activeTab.slots
        val idx = tabSlots.indexOf(justPicked)
        if (idx >= 0) {
            for (offset in 1..tabSlots.size) {
                val cand = tabSlots[(idx + offset) % tabSlots.size]
                if (cand !in pickedMap) {
                    activeSlot = cand
                    return
                }
            }
        }
        val all = SlicerSlotTab.allOrderedSlots
        val nextAny = all.firstOrNull { it !in pickedMap }
        if (nextAny != null) {
            activeSlot = nextAny
            SlicerSlotTab.entries.firstOrNull { nextAny in it.slots }?.let { activeTab = it }
        }
    }

    // Zero-permission SAF OpenDocument PNG/WebP picker
    val pngPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            try {
                val imported = assetStorage.importUriToOfflineStorage(uri, preferredType = null)
                if (imported == null) {
                    statusText = "Could not import selected PNG."
                    return@launch
                }
                val loaded = withContext(Dispatchers.IO) {
                    val bmp = assetStorage.loadBitmapFromFile(imported.filePath, maxDimension = 2048)
                        ?: return@withContext null
                    val buf = PngAtlasSlicerAndroid.bitmapToPixelBuffer(bmp)
                    bmp to buf
                }
                if (loaded == null) {
                    statusText = "Failed to decode PNG bitmap."
                    return@launch
                }
                val (bmp, buf) = loaded
                displayBitmaps = displayBitmaps + (activeOrientation to bmp)
                updateBank(activeOrientation) { it.copy(sourceBuffer = buf) }
                canvasZoom = 1f
                canvasPan = Offset.Zero
                statusText = "Loaded ${buf.width}×${buf.height} into ${activeOrientation.displayName}. Tap any part to grab or run Auto-BG / Split 5-View."
            } finally {
                isBusy = false
            }
        }
    }

    fun runAutoBgRemoval() {
        val src = currentBank.sourceBuffer ?: return
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val (newBuf, res, newBmp) = withContext(Dispatchers.Default) {
                    val copyPixels = src.pixels.copyOf()
                    val r = PngAtlasSlicerCore.removeBackgroundWithBlackGuard(copyPixels, src.width, src.height)
                    val nb = src.copy(pixels = copyPixels)
                    val bmp = PngAtlasSlicerAndroid.pixelBufferToBitmap(nb)
                    Triple(nb, r, bmp)
                }
                displayBitmaps = displayBitmaps + (activeOrientation to newBmp)
                updateBank(activeOrientation) { it.copy(sourceBuffer = newBuf) }
                statusText = if (res.skippedInnerPocketsForDarkBg) {
                    "Auto-BG cleared ${res.borderPixelsRemoved} outer px (Black-BG Safety Guard protected dark hair/outlines)."
                } else {
                    "Auto-BG cleared ${res.borderPixelsRemoved} outer + ${res.innerPocketPixelsRemoved} inner pocket px."
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun runSplitFiveViewSheet() {
        val src = currentBank.sourceBuffer ?: return
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val splitResult = withContext(Dispatchers.Default) {
                    val views = PngAtlasSlicerCore.splitFiveViewSheet(src)
                    val bmps = views.mapValues { (_, buf) -> PngAtlasSlicerAndroid.pixelBufferToBitmap(buf) }
                    views to bmps
                }
                val (views, bmps) = splitResult
                if (views.isEmpty()) {
                    statusText = "No separate vertical views detected — run Auto-BG first if the sheet has a solid background."
                    return@launch
                }
                val nextBanks = banks.toMutableMap()
                for ((ori, viewBuf) in views) {
                    val old = nextBanks[ori] ?: AngleSlicerBank(ori)
                    nextBanks[ori] = old.copy(sourceBuffer = viewBuf)
                }
                banks = nextBanks
                displayBitmaps = displayBitmaps + bmps
                activeOrientation = views.keys.first()
                canvasZoom = 1f
                canvasPan = Offset.Zero
                statusText = "Split turnaround sheet into ${views.size} angle banks (${views.keys.joinToString { it.displayName }})."
            } finally {
                isBusy = false
            }
        }
    }

    fun runAutoDetectPickParts() {
        val src = currentBank.sourceBuffer ?: return
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val detected = withContext(Dispatchers.Default) {
                    PngAtlasSlicerCore.autoDetectPickParts(src)
                }
                if (detected.isEmpty()) {
                    statusText = "No separated islands detected — try Auto-BG or switch to 9-Pin Auto-Cut for full-body cutouts."
                } else {
                    updateBank(activeOrientation) { it.copy(pickedParts = it.pickedParts + detected) }
                    statusText = "Auto-detected ${detected.size} dual-side parts for ${activeOrientation.displayName}."
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun runNinePinAutoCut() {
        val src = currentBank.sourceBuffer ?: return
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val cut = withContext(Dispatchers.Default) {
                    PngAtlasSlicerCore.autoCutFromNinePins(src, currentBank.pins)
                }
                if (cut.isEmpty()) {
                    statusText = "9-Pin cut found no opaque pixels under pins — adjust pins onto the character silhouette."
                } else {
                    updateBank(activeOrientation) { it.copy(pickedParts = it.pickedParts + cut) }
                    statusText = "9-Pin Auto-Cut extracted ${cut.size} skeletal parts into ${activeOrientation.displayName} bank."
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun runLoadIntoLiveRig() {
        val parts = currentBank.pickedParts
        if (parts.isEmpty()) {
            statusText = "Pick at least 1 body part (or run Auto-Detect / 9-Pin Cut) before loading into Live Rig."
            return
        }
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                val packed = withContext(Dispatchers.IO) {
                    val (atlasBmp, meta) = PngAtlasSlicerAndroid.packPartsToStudioAtlasBitmap(
                        parts = parts,
                        characterName = characterName.ifBlank { "SlicedHero" },
                        orientation = activeOrientation,
                        rigFit = initialRigFit
                    )
                    val saved = assetStorage.exportTransparentAtlasPng(
                        bitmap = atlasBmp,
                        textureName = meta.name,
                        saveToGallery = false,
                        fcMeta = meta
                    )
                    atlasBmp.recycle()
                    saved?.let { it.internalPath to meta }
                }
                if (packed == null) {
                    statusText = "Failed to export packed 2048×2048 studio_v1 atlas."
                    return@launch
                }
                val poseTemplate = when (activeOrientation) {
                    CharacterOrientation.FRONT -> AtlasPoseTemplate.FRONT
                    CharacterOrientation.BACK, CharacterOrientation.THREE_QUARTER_BACK, CharacterOrientation.SIDE -> AtlasPoseTemplate.BACK_SIDE
                    else -> AtlasPoseTemplate.THREE_QUARTER_FRONT
                }
                onLoadedIntoRig(packed.first, packed.second, poseTemplate)
            } finally {
                isBusy = false
            }
        }
    }

    // Pre-allocated scratch Paint/Rect objects (ZERO per-frame Canvas allocations!)
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val checkerDark = remember { Paint().apply { color = 0xFF141A24.toInt() } }
    val checkerLight = remember { Paint().apply { color = 0xFF1E2736.toInt() } }
    val pickedBoxPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            color = 0xCC10B981.toInt()
        }
    }
    val activeBoxPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xFF38BDF8.toInt()
        }
    }
    val dragFillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x3338BDF8
        }
    }
    val boneLinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            color = 0xCCF59E0B.toInt()
        }
    }
    val pinFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF38BDF8.toInt() } }
    val pinStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = 0xFF0A0D12.toInt()
        }
    }
    val pinLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 24f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
    }
    val scratchSrcRect = remember { Rect() }
    val scratchDstRectF = remember { RectF() }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = StudioCharcoal, border = BorderStroke(1.dp, StudioBorderSubtle)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("slicer_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = StudioTextPrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PNG Slicer Studio",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${currentBank.pickedParts.size}/36 parts • ${activeOrientation.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                        }
                        Button(
                            onClick = { runLoadIntoLiveRig() },
                            enabled = !isBusy && currentBank.pickedParts.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldLayer,
                                contentColor = StudioObsidian
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("slicer_load_live_rig_btn")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Load into Live Rig", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Action Row: Import PNG, Auto-BG, Split 5-View, Mode Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { pngPicker.launch(arrayOf("image/png", "image/webp", "image/jpeg")) },
                            enabled = !isBusy,
                            border = BorderStroke(1.dp, ElectricCyan),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("slicer_import_png_btn")
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import PNG", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                        OutlinedButton(
                            onClick = { runAutoBgRemoval() },
                            enabled = !isBusy && currentBank.sourceBuffer != null,
                            border = BorderStroke(1.dp, AmberKeyframe),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("slicer_auto_bg_btn")
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, null, tint = AmberKeyframe, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Auto-BG", style = MaterialTheme.typography.labelSmall, color = AmberKeyframe)
                        }
                        OutlinedButton(
                            onClick = { runSplitFiveViewSheet() },
                            enabled = !isBusy && currentBank.sourceBuffer != null,
                            border = BorderStroke(1.dp, Color(0xFFA78BFA)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("slicer_split_5view_btn")
                        ) {
                            Icon(Icons.Rounded.ViewColumn, null, tint = Color(0xFFA78BFA), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Split 5-View", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA78BFA))
                        }
                        FilterChip(
                            selected = workMode == SlicerWorkMode.PICK_PARTS,
                            onClick = { workMode = SlicerWorkMode.PICK_PARTS },
                            label = { Text("1-Tap Pick", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("slicer_mode_pick")
                        )
                        FilterChip(
                            selected = workMode == SlicerWorkMode.NINE_PIN_CUT,
                            onClick = { workMode = SlicerWorkMode.NINE_PIN_CUT },
                            label = { Text("9-Pin Cut", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("slicer_mode_9pin")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // 5-Angle Turnaround Bank Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PngAtlasSlicerCore.TURNAROUND_ANGLES.forEach { ori ->
                    val bank = banks[ori]
                    val count = bank?.pickedParts?.size ?: 0
                    val hasImg = bank?.sourceBuffer != null
                    val active = ori == activeOrientation
                    FilterChip(
                        selected = active,
                        onClick = {
                            activeOrientation = ori
                            canvasZoom = 1f
                            canvasPan = Offset.Zero
                        },
                        label = {
                            Text(
                                text = "${ori.displayName}${if (count > 0) " ($count)" else if (hasImg) " •" else ""}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("slicer_bank_${ori.name.lowercase()}")
                    )
                }
            }

            // Status / Progress strip
            if (isBusy) {
                LinearProgressIndicator(color = ElectricCyan, trackColor = StudioPanel, modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Mode Controls: Pick Parts Tabs/Chips OR 9-Pin Cut Action Bar
            if (workMode == SlicerWorkMode.PICK_PARTS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SlicerSlotTab.entries.forEach { tab ->
                        FilterChip(
                            selected = tab == activeTab,
                            onClick = {
                                activeTab = tab
                                if (activeSlot !in tab.slots) {
                                    activeSlot = tab.slots.first()
                                }
                            },
                            label = { Text(tab.title, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("slicer_tab_${tab.name.lowercase()}")
                        )
                    }
                    FilterChip(
                        selected = autoNext,
                        onClick = { autoNext = !autoNext },
                        label = { Text("Auto-Next", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("slicer_toggle_autonext")
                    )
                    TextButton(
                        onClick = { runAutoDetectPickParts() },
                        enabled = !isBusy && currentBank.sourceBuffer != null,
                        modifier = Modifier.testTag("slicer_auto_detect_btn")
                    ) {
                        Text("Auto-Detect", color = EmeraldLayer, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = {
                            updateBank(activeOrientation) { it.copy(pickedParts = it.pickedParts - activeSlot) }
                            statusText = "Cleared ${activeSlot.label}."
                        },
                        enabled = activeSlot in currentBank.pickedParts,
                        modifier = Modifier.testTag("slicer_clear_slot_btn")
                    ) {
                        Text("Clear Slot", color = CoralPlayhead, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = {
                            updateBank(activeOrientation) { it.copy(pickedParts = emptyMap()) }
                            statusText = "Cleared all picked parts in ${activeOrientation.displayName}."
                        },
                        enabled = currentBank.pickedParts.isNotEmpty(),
                        modifier = Modifier.testTag("slicer_clear_all_btn")
                    ) {
                        Text("Clear All", color = CoralPlayhead, style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Active Category Slot Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    activeTab.slots.forEach { slot ->
                        val picked = slot in currentBank.pickedParts
                        val selected = slot == activeSlot
                        FilterChip(
                            selected = selected,
                            onClick = { activeSlot = slot },
                            leadingIcon = if (picked) {
                                { Icon(Icons.Rounded.Check, null, tint = EmeraldLayer, modifier = Modifier.size(14.dp)) }
                            } else null,
                            label = { Text(slot.shortCode, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = if (picked) EmeraldLayer.copy(alpha = 0.14f) else StudioPanel,
                                selectedContainerColor = ElectricCyanDim,
                                selectedLabelColor = ElectricCyan
                            ),
                            modifier = Modifier.testTag("slicer_slot_${slot.id}")
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Drag the 9 pins onto joints, then cut:",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { updateBank(activeOrientation) { it.copy(pins = NinePinSkeleton()) } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Reset Pins", style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = { runNinePinAutoCut() },
                        enabled = !isBusy && currentBank.sourceBuffer != null,
                        colors = ButtonDefaults.buttonColors(containerColor = AmberKeyframe, contentColor = StudioObsidian),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("slicer_run_9pin_cut_btn")
                    ) {
                        Text("Run 9-Pin Cut", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Main Interactive Slicer Canvas
            val curPanMode by rememberUpdatedState(panMode)
            val curWorkMode by rememberUpdatedState(workMode)
            val curBankState by rememberUpdatedState(currentBank)
            val curSlotState by rememberUpdatedState(activeSlot)
            val curOrientation by rememberUpdatedState(activeOrientation)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when (canvasBg) {
                            SlicerCanvasBg.DARK -> Color(0xFF0A0D12)
                            SlicerCanvasBg.LIGHT -> Color(0xFFE2E8F0)
                            SlicerCanvasBg.CHECKER -> Color(0xFF141A24)
                        }
                    )
                    .testTag("slicer_canvas_container")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(panMode, workMode) {
                            if (panMode) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    canvasZoom = (canvasZoom * zoom).coerceIn(0.6f, 5.0f)
                                    val limit = max(size.width, size.height) * canvasZoom * 0.7f
                                    canvasPan = Offset(
                                        (canvasPan.x + pan.x).coerceIn(-limit, limit),
                                        (canvasPan.y + pan.y).coerceIn(-limit, limit)
                                    )
                                }
                            } else if (workMode == SlicerWorkMode.PICK_PARTS) {
                                detectTapGestures { tap ->
                                    val src = curBankState.sourceBuffer ?: return@detectTapGestures
                                    val imgPt = screenToImage(tap, size.width.toFloat(), size.height.toFloat(), src.width, src.height, canvasZoom, canvasPan)
                                        ?: return@detectTapGestures
                                    val slot = curSlotState
                                    val ori = curOrientation
                                    scope.launch {
                                        val grabbed = withContext(Dispatchers.Default) {
                                            PngAtlasSlicerCore.grabIslandAtPoint(
                                                src = src,
                                                tapX = imgPt.x.roundToInt(),
                                                tapY = imgPt.y.roundToInt(),
                                                maxTapRadiusPx = 10,
                                                alphaThreshold = 40
                                            )
                                        }
                                        if (grabbed != null) {
                                            val updatedMap = (banks[ori]?.pickedParts ?: emptyMap()) + (slot to grabbed)
                                            updateBank(ori) { it.copy(pickedParts = updatedMap) }
                                            statusText = "Grabbed ${slot.label} (${grabbed.width}×${grabbed.height}px)."
                                            advanceToNextSlot(slot, updatedMap)
                                        } else {
                                            statusText = "No opaque island within 10px — tap directly on a part or drag a box."
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(panMode, workMode) {
                            if (!panMode) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val src = curBankState.sourceBuffer ?: return@detectDragGestures
                                        val imgPt = screenToImage(start, size.width.toFloat(), size.height.toFloat(), src.width, src.height, canvasZoom, canvasPan)
                                            ?: return@detectDragGestures
                                        if (curWorkMode == SlicerWorkMode.NINE_PIN_CUT) {
                                            val pins = curBankState.pins.asIndexedList()
                                            var bestIdx = -1
                                            var bestDist = 42f
                                            pins.forEachIndexed { idx, (_, p) ->
                                                val d = hypot(imgPt.x - p.x * src.width, imgPt.y - p.y * src.height)
                                                val normD = d * (min(size.width.toFloat() / src.width, size.height.toFloat() / src.height) * canvasZoom)
                                                if (normD < bestDist) {
                                                    bestDist = normD
                                                    bestIdx = idx
                                                }
                                            }
                                            draggingPinIndex = bestIdx
                                        } else {
                                            dragStartImg = imgPt
                                            dragCurrImg = imgPt
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val src = curBankState.sourceBuffer ?: return@detectDragGestures
                                        val imgPt = screenToImage(change.position, size.width.toFloat(), size.height.toFloat(), src.width, src.height, canvasZoom, canvasPan)
                                            ?: return@detectDragGestures
                                        if (curWorkMode == SlicerWorkMode.NINE_PIN_CUT) {
                                            if (draggingPinIndex >= 0) {
                                                val nx = (imgPt.x / src.width.toFloat()).coerceIn(0.02f, 0.98f)
                                                val ny = (imgPt.y / src.height.toFloat()).coerceIn(0.02f, 0.98f)
                                                val ori = curOrientation
                                                updateBank(ori) { it.copy(pins = it.pins.withPinUpdated(draggingPinIndex, PinPoint(nx, ny))) }
                                            }
                                        } else {
                                            dragCurrImg = imgPt
                                        }
                                    },
                                    onDragEnd = {
                                        if (curWorkMode == SlicerWorkMode.NINE_PIN_CUT) {
                                            draggingPinIndex = -1
                                            return@detectDragGestures
                                        }
                                        val src = curBankState.sourceBuffer
                                        val a = dragStartImg
                                        val b = dragCurrImg
                                        dragStartImg = null
                                        dragCurrImg = null
                                        if (src != null && a != null && b != null) {
                                            val slot = curSlotState
                                            val ori = curOrientation
                                            scope.launch {
                                                val cropped = withContext(Dispatchers.Default) {
                                                    PngAtlasSlicerCore.cropBoxAutoTrim(
                                                        src = src,
                                                        boxX0 = a.x.roundToInt(),
                                                        boxY0 = a.y.roundToInt(),
                                                        boxX1 = b.x.roundToInt(),
                                                        boxY1 = b.y.roundToInt(),
                                                        minDragPx = 12
                                                    )
                                                }
                                                if (cropped != null) {
                                                    val updatedMap = (banks[ori]?.pickedParts ?: emptyMap()) + (slot to cropped)
                                                    updateBank(ori) { it.copy(pickedParts = updatedMap) }
                                                    statusText = "Box-cropped ${slot.label} (${cropped.width}×${cropped.height}px)."
                                                    advanceToNextSlot(slot, updatedMap)
                                                } else {
                                                    statusText = "Drag box too small (< 12px) or empty."
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        dragStartImg = null
                                        dragCurrImg = null
                                        draggingPinIndex = -1
                                    }
                                )
                            }
                        }
                ) {
                    drawIntoCanvas { composeCanvas ->
                        val nc = composeCanvas.nativeCanvas
                        if (canvasBg == SlicerCanvasBg.CHECKER) {
                            drawSlicerChecker(nc, size.width, size.height, checkerDark, checkerLight)
                        }
                        val bmp = currentBitmap
                        if (bmp != null && !bmp.isRecycled) {
                            val baseScale = min(size.width / bmp.width.toFloat(), size.height / bmp.height.toFloat()) * 0.94f
                            val drawScale = baseScale * canvasZoom
                            val drawW = bmp.width * drawScale
                            val drawH = bmp.height * drawScale
                            val left = (size.width - drawW) * 0.5f + canvasPan.x
                            val top = (size.height - drawH) * 0.5f + canvasPan.y

                            scratchSrcRect.set(0, 0, bmp.width, bmp.height)
                            scratchDstRectF.set(left, top, left + drawW, top + drawH)
                            nc.drawBitmap(bmp, scratchSrcRect, scratchDstRectF, bitmapPaint)

                            // Draw already-picked boxes
                            for ((slot, partBuf) in currentBank.pickedParts) {
                                val bx0 = left + partBuf.srcX * drawScale
                                val by0 = top + partBuf.srcY * drawScale
                                val bx1 = bx0 + partBuf.srcW * drawScale
                                val by1 = by0 + partBuf.srcH * drawScale
                                nc.drawRect(bx0, by0, bx1, by1, if (slot == activeSlot) activeBoxPaint else pickedBoxPaint)
                            }

                            // Draw live custom drag marquee
                            val ds = dragStartImg
                            val dc = dragCurrImg
                            if (ds != null && dc != null && workMode == SlicerWorkMode.PICK_PARTS) {
                                val rx0 = left + min(ds.x, dc.x) * drawScale
                                val ry0 = top + min(ds.y, dc.y) * drawScale
                                val rx1 = left + max(ds.x, dc.x) * drawScale
                                val ry1 = top + max(ds.y, dc.y) * drawScale
                                nc.drawRect(rx0, ry0, rx1, ry1, dragFillPaint)
                                nc.drawRect(rx0, ry0, rx1, ry1, activeBoxPaint)
                            }

                            // Draw 9-Pin Auto-Cut skeleton overlay
                            if (workMode == SlicerWorkMode.NINE_PIN_CUT) {
                                val pins = currentBank.pins
                                fun sx(p: PinPoint) = left + p.x * drawW
                                fun sy(p: PinPoint) = top + p.y * drawH

                                // Spine & limbs
                                nc.drawLine(sx(pins.headTop), sy(pins.headTop), sx(pins.neck), sy(pins.neck), boneLinePaint)
                                nc.drawLine(sx(pins.neck), sy(pins.neck), sx(pins.pelvis), sy(pins.pelvis), boneLinePaint)
                                nc.drawLine(sx(pins.neck), sy(pins.neck), sx(pins.rShoulder), sy(pins.rShoulder), boneLinePaint)
                                nc.drawLine(sx(pins.rShoulder), sy(pins.rShoulder), sx(pins.rHand), sy(pins.rHand), boneLinePaint)
                                nc.drawLine(sx(pins.neck), sy(pins.neck), sx(pins.lShoulder), sy(pins.lShoulder), boneLinePaint)
                                nc.drawLine(sx(pins.lShoulder), sy(pins.lShoulder), sx(pins.lHand), sy(pins.lHand), boneLinePaint)
                                nc.drawLine(sx(pins.pelvis), sy(pins.pelvis), sx(pins.rFoot), sy(pins.rFoot), boneLinePaint)
                                nc.drawLine(sx(pins.pelvis), sy(pins.pelvis), sx(pins.lFoot), sy(pins.lFoot), boneLinePaint)

                                pinLabelPaint.textSize = 22f
                                pins.asIndexedList().forEach { (label, p) ->
                                    val px = sx(p)
                                    val py = sy(p)
                                    nc.drawCircle(px, py, 14f, pinFillPaint)
                                    nc.drawCircle(px, py, 14f, pinStrokePaint)
                                    nc.drawText(label, px, py - 20f, pinLabelPaint)
                                }
                            }
                        }
                    }
                }

                // Top-Right Active Slot Badge (always clear, never obstructing center art)
                Surface(
                    color = StudioObsidian.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (workMode == SlicerWorkMode.PICK_PARTS) {
                            "Picking: ${activeSlot.label}"
                        } else {
                            "9-Pin Auto-Cut"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (currentBitmap == null) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCut, null, tint = ElectricCyan, modifier = Modifier.size(40.dp))
                        Text("Import a PNG sprite sheet or character cutout", color = StudioTextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Button(
                            onClick = { pngPicker.launch(arrayOf("image/png", "image/webp", "image/jpeg")) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian)
                        ) {
                            Text("Choose PNG", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Slim View HUD Docked Cleanly BELOW the Canvas (Fit / Zoom / Pan / BG Toggle)
            Surface(
                color = StudioCharcoal,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                canvasZoom = 1f
                                canvasPan = Offset.Zero
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("slicer_hud_fit")
                        ) {
                            Text("Fit", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                        IconButton(
                            onClick = { canvasZoom = (canvasZoom * 0.8f).coerceIn(0.6f, 5f) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomOut, "Zoom out", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "${(canvasZoom * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary
                        )
                        IconButton(
                            onClick = { canvasZoom = (canvasZoom * 1.25f).coerceIn(0.6f, 5f) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomIn, "Zoom in", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = panMode,
                            onClick = { panMode = !panMode },
                            leadingIcon = {
                                Icon(
                                    if (panMode) Icons.Rounded.PanTool else Icons.Rounded.TouchApp,
                                    null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = { Text(if (panMode) "Pan" else "Pick", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("slicer_hud_pan_toggle")
                        )
                        OutlinedButton(
                            onClick = {
                                val next = SlicerCanvasBg.entries[(canvasBg.ordinal + 1) % SlicerCanvasBg.entries.size]
                                canvasBg = next
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("slicer_hud_bg_toggle")
                        ) {
                            Text("BG: ${canvasBg.label}", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                        }
                    }
                }
            }
        }
    }
}

private fun screenToImage(
    pt: Offset,
    canvasW: Float,
    canvasH: Float,
    imgW: Int,
    imgH: Int,
    zoom: Float,
    pan: Offset
): Offset? {
    if (imgW <= 0 || imgH <= 0 || canvasW <= 0f || canvasH <= 0f) return null
    val baseScale = min(canvasW / imgW.toFloat(), canvasH / imgH.toFloat()) * 0.94f
    val drawScale = (baseScale * zoom).coerceAtLeast(0.01f)
    val drawW = imgW * drawScale
    val drawH = imgH * drawScale
    val left = (canvasW - drawW) * 0.5f + pan.x
    val top = (canvasH - drawH) * 0.5f + pan.y
    val ix = (pt.x - left) / drawScale
    val iy = (pt.y - top) / drawScale
    if (ix < -12f || iy < -12f || ix > imgW + 12f || iy > imgH + 12f) return null
    return Offset(ix.coerceIn(0f, (imgW - 1).toFloat()), iy.coerceIn(0f, (imgH - 1).toFloat()))
}

private fun drawSlicerChecker(
    canvas: android.graphics.Canvas,
    width: Float,
    height: Float,
    dark: Paint,
    light: Paint
) {
    val tile = 22f
    var row = 0
    var y = 0f
    while (y < height) {
        var col = 0
        var x = 0f
        while (x < width) {
            canvas.drawRect(x, y, min(x + tile, width), min(y + tile, height), if ((row + col) % 2 == 0) dark else light)
            x += tile
            col++
        }
        y += tile
        row++
    }
}
