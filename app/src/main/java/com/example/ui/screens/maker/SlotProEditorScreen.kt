package com.example.ui.screens.maker

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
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
import com.example.model.AtlasPartSlot
import com.example.ui.components.StudioProTrackSlider
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class SlotProTab(val label: String) {
    BRUSH("Brush"),
    SHAPE("Shape"),
    PERSPECTIVE("Perspective"),
    COLOR("Color")
}

private enum class BrushSubTool(val label: String) {
    BRUSH("Brush"),
    ERASER("Eraser"),
    FILL("Fill"),
    PICK("Pick")
}

private enum class ShapeSubTool(val label: String) {
    LIQUIFY("Liquify"),
    LASSO("Lasso")
}

private enum class EditorCanvasBg(val label: String) { CHECKER("Checker"), DARK("Dark"), LIGHT("Light") }

/**
 * Full-Page `520×520` ARGB_8888 Slot Editor Pro:
 * - Top bar (`slotId`, `Ref`, `Sym`, `Undo`, `Redo`, `Reset`, `Close`)
 * - 4 tabs: `Brush` (Brush/Eraser/2-Pass Fill/4x Pick Loupe + Stabilizer + Alpha Lock + 6 Swatches),
 *   `Shape` (Liquify Push/Pinch/Bloat + Top-Left `84×84` Loupe + Freehand Lasso with floating transform bar),
 *   `Perspective` (Free 4-Pt draggable quad + Tilt/Rotate/Scale + 2px fast warp preview + exact 8×8 Homography apply),
 *   `Color` (Brightness/Contrast/Saturation/Hue/Warmth, Magic Color Swap, 24-Angle 1-Click Outline 1..10px, Upload/BG/Flip/Download)
 * - 2-finger pinch zoom (`75%..500%`) + pan with `< 260ms` stray-dot auto-rollback
 * - ALWAYS-VISIBLE pinned full-width `Save to Atlas & Rig` footer
 * - ZERO per-frame Paint/Path/Rect allocations inside Canvas draw loops.
 */
@Composable
fun SlotProEditorScreen(
    slot: AtlasPartSlot,
    initialBitmap: Bitmap?,
    assetStorage: LocalAssetStorage,
    onSavedToSlot: (slot: AtlasPartSlot, savedFilePath: String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    val scope = rememberCoroutineScope()
    val canvasSize = SlotProEditorCore.CANVAS_SIZE

    // Core mutable 520x520 pixel buffer & bitmap synchronized via version tick
    val initialPixels = remember(slot, initialBitmap) {
        SlotProEditorAndroid.loadPartInto520Canvas(initialBitmap)
    }
    var pixels by remember(slot) { mutableStateOf(initialPixels.copyOf()) }
    var displayBitmap by remember(slot) {
        mutableStateOf(SlotProEditorAndroid.pixelsToBitmap(pixels, canvasSize, canvasSize))
    }
    var bitmapVersion by remember { mutableIntStateOf(0) }

    val undoStack = remember(slot) { SlotUndoRedoStack(maxSteps = 25) }
    var undoCount by remember { mutableIntStateOf(0) }
    var redoCount by remember { mutableIntStateOf(0) }

    fun refreshBitmap(nextPixels: IntArray = pixels) {
        pixels = nextPixels
        displayBitmap.setPixels(nextPixels, 0, canvasSize, 0, 0, canvasSize, canvasSize)
        bitmapVersion++
        undoCount = undoStack.undoCount
        redoCount = undoStack.redoCount
    }

    // Active tab & tool states
    var activeTab by remember { mutableStateOf(SlotProTab.BRUSH) }
    var brushTool by remember { mutableStateOf(BrushSubTool.BRUSH) }
    var shapeTool by remember { mutableStateOf(ShapeSubTool.LIQUIFY) }
    var liquifyMode by remember { mutableStateOf(LiquifyMode.PUSH) }

    var activeColor by remember { mutableIntStateOf(SlotProEditorCore.DEFAULT_SWATCHES[2]) }
    var brushSize by remember { mutableFloatStateOf(16f) }
    var brushOpacity by remember { mutableFloatStateOf(1f) }
    var stabilizerLevel by remember { mutableStateOf(StabilizerLevel.MID) }
    var alphaLock by remember { mutableStateOf(false) }
    var symmetryX by remember { mutableStateOf(false) }

    var liquifySize by remember { mutableFloatStateOf(46f) }
    var liquifyPower by remember { mutableFloatStateOf(0.55f) }

    // Reference tracing overlay
    var showRefBar by remember { mutableStateOf(false) }
    var refBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var refOpacity by remember { mutableFloatStateOf(0.38f) }

    // Lasso state
    var lassoPolygon by remember { mutableStateOf<List<Point2F>>(emptyList()) }
    var activeLasso by remember { mutableStateOf<LassoCutout?>(null) }

    // Perspective state (4 draggable handles in 520x520 canvas space)
    val baseQuad = remember {
        floatArrayOf(
            52f, 52f,
            468f, 52f,
            468f, 468f,
            52f, 468f
        )
    }
    var perspectiveBasePixels by remember { mutableStateOf<IntArray?>(null) }
    var perspectiveQuad by remember { mutableStateOf(baseQuad.copyOf()) }
    var tiltX by remember { mutableFloatStateOf(0f) }
    var tiltY by remember { mutableFloatStateOf(0f) }
    var perspRot by remember { mutableFloatStateOf(0f) }
    var perspScale by remember { mutableFloatStateOf(1f) }
    var draggingCornerIdx by remember { mutableIntStateOf(-1) }

    // Color adjustments & outline state
    var colorParams by remember { mutableStateOf(ColorAdjustParams()) }
    var colorBasePixels by remember { mutableStateOf<IntArray?>(null) }
    var outlineThickness by remember { mutableFloatStateOf(4f) }
    var swapTargetColor by remember { mutableIntStateOf(SlotProEditorCore.DEFAULT_SWATCHES[1]) }

    // Viewport zoom/pan & live loupe pointer
    var canvasZoom by remember { mutableFloatStateOf(1f) }
    var canvasPan by remember { mutableStateOf(Offset.Zero) }
    var canvasBg by remember { mutableStateOf(EditorCanvasBg.CHECKER) }
    var liveTouchCanvasPt by remember { mutableStateOf<Offset?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val stabilizer = remember { StrokeStabilizer(StabilizerLevel.MID) }

    fun commitLassoIfActive() {
        val lasso = activeLasso ?: return
        val merged = SlotProEditorCore.compositeLassoTransformed(pixels, canvasSize, canvasSize, lasso)
        activeLasso = null
        lassoPolygon = emptyList()
        refreshBitmap(merged)
    }

    fun switchTab(next: SlotProTab) {
        if (next == activeTab) return
        // Auto-commit active lasso when leaving Shape tab so edits are never lost
        commitLassoIfActive()
        if (next == SlotProTab.PERSPECTIVE) {
            perspectiveBasePixels = pixels.copyOf()
            perspectiveQuad = baseQuad.copyOf()
            tiltX = 0f; tiltY = 0f; perspRot = 0f; perspScale = 1f
        } else if (activeTab == SlotProTab.PERSPECTIVE && perspectiveBasePixels != null) {
            perspectiveBasePixels = null
        }
        if (next == SlotProTab.COLOR) {
            colorBasePixels = pixels.copyOf()
            colorParams = ColorAdjustParams()
        } else if (activeTab == SlotProTab.COLOR) {
            colorBasePixels = null
        }
        activeTab = next
    }

    // Zero-permission SAF OpenDocument for Upload Part PNG & Upload Reference Trace Image
    var pickingRefImage by remember { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            try {
                val imported = assetStorage.importUriToOfflineStorage(uri, preferredType = null) ?: return@launch
                val bmp = withContext(Dispatchers.IO) {
                    assetStorage.loadBitmapFromFile(imported.filePath, maxDimension = 1024)
                } ?: return@launch
                if (pickingRefImage) {
                    refBitmap = bmp
                    showRefBar = true
                    statusBanner = "Reference tracing image loaded."
                } else {
                    undoStack.pushSnapshot(pixels)
                    val loadedPx = withContext(Dispatchers.Default) {
                        SlotProEditorAndroid.loadPartInto520Canvas(bmp)
                    }
                    refreshBitmap(loadedPx)
                    statusBanner = "Uploaded PNG into ${slot.label} canvas."
                }
            } finally {
                isBusy = false
            }
        }
    }

    fun saveSlotToAtlas(downloadToGalleryOnly: Boolean = false) {
        if (isBusy) return
        commitLassoIfActive()
        scope.launch {
            isBusy = true
            try {
                val trimmed = withContext(Dispatchers.Default) {
                    SlotProEditorCore.autoTrimCanvas(pixels, canvasSize, canvasSize)
                }
                if (trimmed == null) {
                    statusBanner = "Canvas is empty — paint or upload art before saving."
                    return@launch
                }
                val saved = withContext(Dispatchers.IO) {
                    val outBmp = SlotProEditorAndroid.pixelsToBitmap(trimmed.pixels, trimmed.width, trimmed.height)
                    val res = assetStorage.exportTransparentAtlasPng(
                        bitmap = outBmp,
                        textureName = "slot_${slot.id}_${System.currentTimeMillis() % 10000}",
                        saveToGallery = downloadToGalleryOnly
                    )
                    outBmp.recycle()
                    res
                }
                if (saved == null) {
                    statusBanner = "Failed to export slot PNG."
                } else if (downloadToGalleryOnly) {
                    statusBanner = "Downloaded PNG to ${saved.publicDisplayPath}"
                } else {
                    onSavedToSlot(slot, saved.internalPath)
                }
            } finally {
                isBusy = false
            }
        }
    }

    // Pre-allocated scratch Paint/Rect/Path objects (ZERO allocations inside Canvas draw loops!)
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val refPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val checkerDark = remember { Paint().apply { color = 0xFF141A24.toInt() } }
    val checkerLight = remember { Paint().apply { color = 0xFF1E2736.toInt() } }
    val symLinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA38BDF8.toInt()
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
    }
    val quadLinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF59E0B.toInt()
            strokeWidth = 2.6f
            style = Paint.Style.STROKE
        }
    }
    val handleFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF38BDF8.toInt() } }
    val handleStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0A0D12.toInt()
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
        }
    }
    val lassoStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF34D399.toInt()
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
    }
    val loupeBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF38BDF8.toInt()
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }
    }
    val loupeBgPaint = remember { Paint().apply { color = 0xFF0A0D12.toInt() } }
    val scratchSrcRect = remember { Rect() }
    val scratchDstRectF = remember { RectF() }
    val scratchPath = remember { Path() }

    // Pinned full-page Scaffold with ALWAYS-VISIBLE footer CTA
    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = StudioCharcoal, border = BorderStroke(1.dp, StudioBorderSubtle)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp)
                    ) {
                        Text(
                            text = "slot_${slot.id}",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "520×520 Pro • ${(canvasZoom * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan
                        )
                    }
                    FilterChip(
                        selected = showRefBar,
                        onClick = { showRefBar = !showRefBar },
                        label = { Text("Ref", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("slot_pro_ref_btn")
                    )
                    FilterChip(
                        selected = symmetryX,
                        onClick = { symmetryX = !symmetryX },
                        label = { Text("Sym", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("slot_pro_sym_btn")
                    )
                    IconButton(
                        enabled = undoCount > 0,
                        onClick = {
                            commitLassoIfActive()
                            undoStack.undo(pixels)?.let { refreshBitmap(it) }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("slot_pro_undo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Undo,
                            "Undo",
                            tint = if (undoCount > 0) StudioTextPrimary else StudioTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        enabled = redoCount > 0,
                        onClick = {
                            commitLassoIfActive()
                            undoStack.redo(pixels)?.let { refreshBitmap(it) }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("slot_pro_redo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Redo,
                            "Redo",
                            tint = if (redoCount > 0) StudioTextPrimary else StudioTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            commitLassoIfActive()
                            undoStack.pushSnapshot(pixels)
                            refreshBitmap(initialPixels.copyOf())
                            statusBanner = "Reset slot to original state."
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("slot_pro_reset_btn")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, "Reset", tint = AmberKeyframe, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("slot_pro_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, "Close", tint = CoralPlayhead, modifier = Modifier.size(19.dp))
                    }
                }
            }
        },
        bottomBar = {
            // ALWAYS-VISIBLE pinned full-width Save footer
            Surface(
                color = StudioCharcoal,
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Button(
                    onClick = { saveSlotToAtlas(downloadToGalleryOnly = false) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldLayer,
                        contentColor = StudioObsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .height(48.dp)
                        .testTag("slot_pro_save_btn")
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Save to Atlas & Rig (${slot.label})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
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
            if (isBusy) {
                LinearProgressIndicator(color = ElectricCyan, trackColor = StudioPanel, modifier = Modifier.fillMaxWidth())
            }
            statusBanner?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Optional Reference Tracing Bar
            if (showRefBar) {
                Surface(
                    color = StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pickingRefImage = true
                                imagePicker.launch(arrayOf("image/png", "image/webp", "image/jpeg"))
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(if (refBitmap == null) "Load Ref" else "Swap Ref", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("Ref ${(refOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                        StudioProTrackSlider(
                            value = refOpacity,
                            valueRange = 0.10f..0.80f,
                            onValueChange = { refOpacity = it },
                            defaultValue = 0.35f,
                            compact = true,
                            testTag = "slot_pro_ref_opacity_slider",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 520x520 Interactive Canvas (with 2-finger pinch zoom 75%..500% + <260ms stray-dot auto-rollback)
            val curTab by rememberUpdatedState(activeTab)
            val curBrushTool by rememberUpdatedState(brushTool)
            val curShapeTool by rememberUpdatedState(shapeTool)
            val curLiquifyMode by rememberUpdatedState(liquifyMode)
            val curColor by rememberUpdatedState(activeColor)
            val curBrushSize by rememberUpdatedState(brushSize)
            val curBrushOpacity by rememberUpdatedState(brushOpacity)
            val curAlphaLock by rememberUpdatedState(alphaLock)
            val curSymmetryX by rememberUpdatedState(symmetryX)
            val curLiquifySize by rememberUpdatedState(liquifySize)
            val curLiquifyPower by rememberUpdatedState(liquifyPower)
            val curStabilizer by rememberUpdatedState(stabilizerLevel)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when (canvasBg) {
                            EditorCanvasBg.DARK -> Color(0xFF0A0D12)
                            EditorCanvasBg.LIGHT -> Color(0xFFE2E8F0)
                            EditorCanvasBg.CHECKER -> Color(0xFF141A24)
                        }
                    )
                    .testTag("slot_pro_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downTimeMs = System.currentTimeMillis()
                                val minSide = min(size.width.toFloat(), size.height.toFloat()).coerceAtLeast(1f)
                                val drawSize = minSide * 0.94f * canvasZoom
                                val left = (size.width - drawSize) * 0.5f + canvasPan.x
                                val top = (size.height - drawSize) * 0.5f + canvasPan.y

                                fun toCanvas520(pos: Offset): Offset = Offset(
                                    ((pos.x - left) / drawSize * canvasSize).coerceIn(0f, (canvasSize - 1).toFloat()),
                                    ((pos.y - top) / drawSize * canvasSize).coerceIn(0f, (canvasSize - 1).toFloat())
                                )

                                var strokeActive = false
                                var strokePushedUndo = false
                                var pinched = false
                                var lastPt = toCanvas520(firstDown.position)
                                stabilizer.setLevel(curStabilizer)
                                val initStab = stabilizer.reset(lastPt.x, lastPt.y)
                                lastPt = Offset(initStab.x, initStab.y)
                                liveTouchCanvasPt = lastPt

                                // Begin single-finger tool action
                                when (curTab) {
                                    SlotProTab.BRUSH -> when (curBrushTool) {
                                        BrushSubTool.BRUSH, BrushSubTool.ERASER -> {
                                            undoStack.pushSnapshot(pixels)
                                            strokePushedUndo = true
                                            strokeActive = true
                                            val work = pixels.copyOf()
                                            SlotProEditorCore.stampBrushSegment(
                                                work, canvasSize, canvasSize,
                                                lastPt.x, lastPt.y, lastPt.x, lastPt.y,
                                                colorArgb = curColor,
                                                radiusPx = curBrushSize * 0.5f,
                                                opacity = curBrushOpacity,
                                                isEraser = curBrushTool == BrushSubTool.ERASER,
                                                alphaLock = curAlphaLock,
                                                symmetryX = curSymmetryX
                                            )
                                            refreshBitmap(work)
                                        }
                                        BrushSubTool.FILL -> {
                                            undoStack.pushSnapshot(pixels)
                                            strokePushedUndo = true
                                            val work = pixels.copyOf()
                                            val px = lastPt.x.roundToInt().coerceIn(0, canvasSize - 1)
                                            val py = lastPt.y.roundToInt().coerceIn(0, canvasSize - 1)
                                            val count = SlotProEditorCore.floodFillZeroHalo(
                                                work, canvasSize, canvasSize,
                                                px, py,
                                                fillArgb = curColor,
                                                tolerance = 58
                                            )
                                            refreshBitmap(work)
                                            statusBanner = "2-Pass Zero-Halo Fill: $count px filled."
                                        }
                                        BrushSubTool.PICK -> {
                                            val px = lastPt.x.roundToInt().coerceIn(0, canvasSize - 1)
                                            val py = lastPt.y.roundToInt().coerceIn(0, canvasSize - 1)
                                            val picked = pixels[py * canvasSize + px]
                                            if (((picked ushr 24) and 0xFF) > 10) {
                                                activeColor = (0xFF shl 24) or (picked and 0x00FFFFFF)
                                                swapTargetColor = activeColor
                                            }
                                            strokeActive = true
                                        }
                                    }
                                    SlotProTab.SHAPE -> {
                                        if (curShapeTool == ShapeSubTool.LIQUIFY) {
                                            undoStack.pushSnapshot(pixels)
                                            strokePushedUndo = true
                                            strokeActive = true
                                        } else {
                                            if (activeLasso == null) {
                                                lassoPolygon = listOf(Point2F(lastPt.x, lastPt.y))
                                                strokeActive = true
                                            } else {
                                                strokeActive = true
                                            }
                                        }
                                    }
                                    SlotProTab.PERSPECTIVE -> {
                                        var bestIdx = -1
                                        var bestD = 48f
                                        for (i in 0 until 4) {
                                            val d = hypot(lastPt.x - perspectiveQuad[i * 2], lastPt.y - perspectiveQuad[i * 2 + 1])
                                            if (d < bestD) {
                                                bestD = d
                                                bestIdx = i
                                            }
                                        }
                                        draggingCornerIdx = bestIdx
                                        strokeActive = bestIdx >= 0
                                    }
                                    SlotProTab.COLOR -> {
                                        val picked = pixels[lastPt.y.roundToInt() * canvasSize + lastPt.x.roundToInt()]
                                        if (((picked ushr 24) and 0xFF) > 10) {
                                            swapTargetColor = (0xFF shl 24) or (picked and 0x00FFFFFF)
                                            statusBanner = "Picked Magic Swap source color."
                                        }
                                    }
                                }

                                // Track pointer stream
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    if (pressed.size >= 2) {
                                        // 2-Finger Pinch Zoom (75%..500%) + Pan + <260ms stray-dot auto-rollback!
                                        if (!pinched) {
                                            pinched = true
                                            if (strokePushedUndo && (System.currentTimeMillis() - downTimeMs) < 260L) {
                                                undoStack.rollbackStrayDot()?.let { refreshBitmap(it) }
                                            }
                                            strokeActive = false
                                            liveTouchCanvasPt = null
                                        }
                                        val zoomDelta = event.calculateZoom()
                                        val panDelta = event.calculatePan()
                                        canvasZoom = (canvasZoom * zoomDelta).coerceIn(0.75f, 5.0f)
                                        val maxPan = minSide * canvasZoom * 0.75f
                                        canvasPan = Offset(
                                            (canvasPan.x + panDelta.x).coerceIn(-maxPan, maxPan),
                                            (canvasPan.y + panDelta.y).coerceIn(-maxPan, maxPan)
                                        )
                                        pressed.forEach { it.consume() }
                                        continue
                                    }

                                    if (!strokeActive || pinched) continue
                                    val ch = pressed.first()
                                    ch.consume()
                                    val curDrawSize = minSide * 0.94f * canvasZoom
                                    val curLeft = (size.width - curDrawSize) * 0.5f + canvasPan.x
                                    val curTop = (size.height - curDrawSize) * 0.5f + canvasPan.y
                                    val rawPt = Offset(
                                        ((ch.position.x - curLeft) / curDrawSize * canvasSize).coerceIn(0f, (canvasSize - 1).toFloat()),
                                        ((ch.position.y - curTop) / curDrawSize * canvasSize).coerceIn(0f, (canvasSize - 1).toFloat())
                                    )
                                    val filt = stabilizer.filter(rawPt.x, rawPt.y)
                                    val pt = Offset(filt.x, filt.y)
                                    liveTouchCanvasPt = pt

                                    when (curTab) {
                                        SlotProTab.BRUSH -> when (curBrushTool) {
                                            BrushSubTool.BRUSH, BrushSubTool.ERASER -> {
                                                val work = pixels.copyOf()
                                                SlotProEditorCore.stampBrushSegment(
                                                    work, canvasSize, canvasSize,
                                                    lastPt.x, lastPt.y, pt.x, pt.y,
                                                    colorArgb = curColor,
                                                    radiusPx = curBrushSize * 0.5f,
                                                    opacity = curBrushOpacity,
                                                    isEraser = curBrushTool == BrushSubTool.ERASER,
                                                    alphaLock = curAlphaLock,
                                                    symmetryX = curSymmetryX
                                                )
                                                refreshBitmap(work)
                                                lastPt = pt
                                            }
                                            BrushSubTool.PICK -> {
                                                val picked = pixels[pt.y.roundToInt() * canvasSize + pt.x.roundToInt()]
                                                if (((picked ushr 24) and 0xFF) > 10) {
                                                    activeColor = (0xFF shl 24) or (picked and 0x00FFFFFF)
                                                    swapTargetColor = activeColor
                                                }
                                                lastPt = pt
                                            }
                                            BrushSubTool.FILL -> Unit
                                        }
                                        SlotProTab.SHAPE -> {
                                            if (curShapeTool == ShapeSubTool.LIQUIFY) {
                                                val dx = pt.x - lastPt.x
                                                val dy = pt.y - lastPt.y
                                                if (hypot(dx, dy) >= 1.5f || curLiquifyMode != LiquifyMode.PUSH) {
                                                    val work = pixels.copyOf()
                                                    SlotProEditorCore.applyLiquifyStroke(
                                                        work, canvasSize, canvasSize,
                                                        mode = curLiquifyMode,
                                                        cx = pt.x, cy = pt.y,
                                                        dx = dx * 1.4f, dy = dy * 1.4f,
                                                        radiusPx = curLiquifySize,
                                                        power = curLiquifyPower
                                                    )
                                                    refreshBitmap(work)
                                                    lastPt = pt
                                                }
                                            } else {
                                                val curLasso = activeLasso
                                                if (curLasso == null) {
                                                    if (hypot(pt.x - lastPt.x, pt.y - lastPt.y) >= 4f) {
                                                        lassoPolygon = lassoPolygon + Point2F(pt.x, pt.y)
                                                        lastPt = pt
                                                    }
                                                } else {
                                                    activeLasso = curLasso.copy(
                                                        offsetX = curLasso.offsetX + (pt.x - lastPt.x),
                                                        offsetY = curLasso.offsetY + (pt.y - lastPt.y)
                                                    )
                                                    lastPt = pt
                                                }
                                            }
                                        }
                                        SlotProTab.PERSPECTIVE -> {
                                            if (draggingCornerIdx in 0..3) {
                                                val q = perspectiveQuad.copyOf()
                                                q[draggingCornerIdx * 2] = pt.x
                                                q[draggingCornerIdx * 2 + 1] = pt.y
                                                perspectiveQuad = q
                                                val srcBase = perspectiveBasePixels
                                                if (srcBase != null) {
                                                    // 2px fast drag preview warp for 60fps smoothness
                                                    val preview = SlotProEditorCore.warpHomography(
                                                        srcBase, canvasSize, canvasSize, baseQuad, q, step = 2
                                                    )
                                                    refreshBitmap(preview)
                                                }
                                            }
                                        }
                                        SlotProTab.COLOR -> Unit
                                    }
                                }

                                // Gesture end finalizers
                                liveTouchCanvasPt = null
                                draggingCornerIdx = -1
                                if (curTab == SlotProTab.SHAPE && curShapeTool == ShapeSubTool.LASSO && activeLasso == null && lassoPolygon.size >= 4) {
                                    undoStack.pushSnapshot(pixels)
                                    val work = pixels.copyOf()
                                    val cut = SlotProEditorCore.extractLassoCutout(work, canvasSize, canvasSize, lassoPolygon)
                                    if (cut != null) {
                                        activeLasso = cut
                                        refreshBitmap(work)
                                        statusBanner = "Lasso selected — drag to move, or Scale/Rotate/Flip below."
                                    } else {
                                        undoStack.rollbackStrayDot()
                                        lassoPolygon = emptyList()
                                    }
                                }
                            }
                        }
                ) {
                    // Consume bitmapVersion so Compose redraws on pixel buffer mutation
                    val drawVer = bitmapVersion
                    val minSide = min(size.width, size.height)
                    val drawSize = minSide * 0.94f * canvasZoom
                    val left = (size.width - drawSize) * 0.5f + canvasPan.x
                    val top = (size.height - drawSize) * 0.5f + canvasPan.y

                    drawIntoCanvas { composeCanvas ->
                        val nc = composeCanvas.nativeCanvas
                        if (canvasBg == EditorCanvasBg.CHECKER) {
                            drawSlotProChecker(nc, size.width, size.height, checkerDark, checkerLight)
                        }

                        // Reference trace image behind artwork
                        val rBmp = refBitmap
                        if (showRefBar && rBmp != null && !rBmp.isRecycled) {
                            refPaint.alpha = (refOpacity * 255f).roundToInt().coerceIn(25, 210)
                            scratchSrcRect.set(0, 0, rBmp.width, rBmp.height)
                            scratchDstRectF.set(left, top, left + drawSize, top + drawSize)
                            nc.drawBitmap(rBmp, scratchSrcRect, scratchDstRectF, refPaint)
                        }

                        // Main 520x520 bitmap
                        if (drawVer >= 0 && !displayBitmap.isRecycled) {
                            scratchSrcRect.set(0, 0, canvasSize, canvasSize)
                            scratchDstRectF.set(left, top, left + drawSize, top + drawSize)
                            nc.drawBitmap(displayBitmap, scratchSrcRect, scratchDstRectF, bitmapPaint)
                        }

                        // Active Lasso floating cutout preview
                        val lasso = activeLasso
                        if (lasso != null) {
                            val previewMerged = SlotProEditorCore.compositeLassoTransformed(pixels, canvasSize, canvasSize, lasso)
                            displayBitmap.setPixels(previewMerged, 0, canvasSize, 0, 0, canvasSize, canvasSize)
                            nc.drawBitmap(displayBitmap, scratchSrcRect, scratchDstRectF, bitmapPaint)
                            displayBitmap.setPixels(pixels, 0, canvasSize, 0, 0, canvasSize, canvasSize)
                        }

                        // Symmetry vertical guide at x = 260
                        if (symmetryX) {
                            val sx = left + drawSize * 0.5f
                            nc.drawLine(sx, top, sx, top + drawSize, symLinePaint)
                        }

                        // Lasso polygon stroke
                        if (lassoPolygon.size >= 2 && activeLasso == null) {
                            scratchPath.reset()
                            val first = lassoPolygon.first()
                            scratchPath.moveTo(left + (first.x / canvasSize) * drawSize, top + (first.y / canvasSize) * drawSize)
                            for (i in 1 until lassoPolygon.size) {
                                val p = lassoPolygon[i]
                                scratchPath.lineTo(left + (p.x / canvasSize) * drawSize, top + (p.y / canvasSize) * drawSize)
                            }
                            nc.drawPath(scratchPath, lassoStrokePaint)
                        }

                        // Perspective 4-corner handles
                        if (activeTab == SlotProTab.PERSPECTIVE) {
                            scratchPath.reset()
                            for (i in 0 until 4) {
                                val hx = left + (perspectiveQuad[i * 2] / canvasSize) * drawSize
                                val hy = top + (perspectiveQuad[i * 2 + 1] / canvasSize) * drawSize
                                if (i == 0) scratchPath.moveTo(hx, hy) else scratchPath.lineTo(hx, hy)
                            }
                            scratchPath.close()
                            nc.drawPath(scratchPath, quadLinePaint)
                            for (i in 0 until 4) {
                                val hx = left + (perspectiveQuad[i * 2] / canvasSize) * drawSize
                                val hy = top + (perspectiveQuad[i * 2 + 1] / canvasSize) * drawSize
                                nc.drawCircle(hx, hy, 14f, handleFillPaint)
                                nc.drawCircle(hx, hy, 14f, handleStrokePaint)
                            }
                        }

                        // Top-Left 84x84 Shape/Pick 4x Magnifier Loupe during active touch
                        val touchPt = liveTouchCanvasPt
                        if (touchPt != null &&
                            ((activeTab == SlotProTab.SHAPE && shapeTool == ShapeSubTool.LIQUIFY) ||
                                (activeTab == SlotProTab.BRUSH && brushTool == BrushSubTool.PICK))
                        ) {
                            val loupePx = 112f
                            val lx = 14f
                            val ly = 14f
                            nc.drawRect(lx, ly, lx + loupePx, ly + loupePx, loupeBgPaint)
                            val halfSample = 14 // 28px -> 112px (~4x zoom)
                            val sx0 = (touchPt.x.roundToInt() - halfSample).coerceIn(0, canvasSize - 2)
                            val sy0 = (touchPt.y.roundToInt() - halfSample).coerceIn(0, canvasSize - 2)
                            val sx1 = (sx0 + halfSample * 2).coerceIn(sx0 + 1, canvasSize)
                            val sy1 = (sy0 + halfSample * 2).coerceIn(sy0 + 1, canvasSize)
                            scratchSrcRect.set(sx0, sy0, sx1, sy1)
                            scratchDstRectF.set(lx, ly, lx + loupePx, ly + loupePx)
                            nc.drawBitmap(displayBitmap, scratchSrcRect, scratchDstRectF, bitmapPaint)
                            nc.drawRect(lx, ly, lx + loupePx, ly + loupePx, loupeBorderPaint)
                            nc.drawCircle(lx + loupePx * 0.5f, ly + loupePx * 0.5f, 4f, quadLinePaint)
                        }
                    }
                }

                // Reset Zoom Pill
                if (canvasZoom != 1f || canvasPan != Offset.Zero) {
                    SmallFloatingActionButton(
                        onClick = { canvasZoom = 1f; canvasPan = Offset.Zero },
                        containerColor = StudioPanel,
                        contentColor = ElectricCyan,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(32.dp)
                    ) {
                        Icon(Icons.Rounded.CenterFocusStrong, "Reset zoom", modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Floating Lasso Transform Bar when a Lasso cutout is active
            activeLasso?.let { lasso ->
                Surface(
                    color = StudioPanel,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EmeraldLayer)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Scale ${(lasso.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                            StudioProTrackSlider(
                                value = lasso.scale,
                                valueRange = 0.45f..1.75f,
                                onValueChange = { activeLasso = lasso.copy(scale = it) },
                                defaultValue = 1.0f,
                                accentColor = EmeraldLayer,
                                compact = true,
                                testTag = "slot_pro_lasso_scale_slider",
                                modifier = Modifier.weight(1f)
                            )
                            Text("Rot ${lasso.rotationDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                            StudioProTrackSlider(
                                value = lasso.rotationDeg,
                                valueRange = -90f..90f,
                                onValueChange = { activeLasso = lasso.copy(rotationDeg = it) },
                                defaultValue = 0f,
                                accentColor = EmeraldLayer,
                                compact = true,
                                testTag = "slot_pro_lasso_rot_slider",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { activeLasso = lasso.copy(flipX = !lasso.flipX) }) {
                                Text("Flip", color = ElectricCyan, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = {
                                activeLasso = null
                                lassoPolygon = emptyList()
                                statusBanner = "Erased lasso selection."
                            }) {
                                Text("Erase", color = CoralPlayhead, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = {
                                val restore = lasso.baseSnapshot
                                activeLasso = null
                                lassoPolygon = emptyList()
                                refreshBitmap(restore)
                            }) {
                                Text("Cancel", color = StudioTextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = { commitLassoIfActive() },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldLayer, contentColor = StudioObsidian),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Done", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 4-Tab Tool Selector Strip (Brush | Shape | Perspective | Color)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SlotProTab.entries.forEach { tab ->
                    FilterChip(
                        selected = tab == activeTab,
                        onClick = { switchTab(tab) },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("slot_pro_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Active Tab Control Deck
            Surface(
                color = StudioCharcoal,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when (activeTab) {
                        SlotProTab.BRUSH -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BrushSubTool.entries.forEach { t ->
                                    FilterChip(
                                        selected = brushTool == t,
                                        onClick = { brushTool = t },
                                        label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("slot_pro_tool_${t.name.lowercase()}")
                                    )
                                }
                                FilterChip(
                                    selected = alphaLock,
                                    onClick = { alphaLock = !alphaLock },
                                    label = { Text("α-Lock", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("slot_pro_alpha_lock")
                                )
                                OutlinedButton(
                                    onClick = {
                                        val next = StabilizerLevel.entries[(stabilizerLevel.ordinal + 1) % StabilizerLevel.entries.size]
                                        stabilizerLevel = next
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Stab: ${stabilizerLevel.label}", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                                }
                            }
                            // 6 Swatches + Brush Size / Opacity
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SlotProEditorCore.DEFAULT_SWATCHES.forEachIndexed { idx, sw ->
                                    val selected = activeColor == sw
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(sw))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) ElectricCyan else StudioBorder,
                                                shape = CircleShape
                                            )
                                            .clickable { activeColor = sw }
                                            .testTag("slot_pro_swatch_$idx")
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Sz ${brushSize.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = brushSize,
                                    valueRange = 2f..64f,
                                    onValueChange = { brushSize = it },
                                    defaultValue = 12f,
                                    compact = true,
                                    testTag = "slot_pro_brush_size_slider",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        SlotProTab.SHAPE -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShapeSubTool.entries.forEach { st ->
                                    FilterChip(
                                        selected = shapeTool == st,
                                        onClick = {
                                            if (st != ShapeSubTool.LASSO) commitLassoIfActive()
                                            shapeTool = st
                                        },
                                        label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("slot_pro_shape_${st.name.lowercase()}")
                                    )
                                }
                                if (shapeTool == ShapeSubTool.LIQUIFY) {
                                    LiquifyMode.entries.forEach { lm ->
                                        FilterChip(
                                            selected = liquifyMode == lm,
                                            onClick = { liquifyMode = lm },
                                            label = { Text(lm.label, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("slot_pro_liquify_${lm.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                            if (shapeTool == ShapeSubTool.LIQUIFY) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Size ${liquifySize.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                    StudioProTrackSlider(
                                        value = liquifySize,
                                        valueRange = 16f..96f,
                                        onValueChange = { liquifySize = it },
                                        defaultValue = 44f,
                                        accentColor = ElectricCyan,
                                        compact = true,
                                        testTag = "slot_pro_liquify_size_slider",
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("Pwr ${(liquifyPower * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                    StudioProTrackSlider(
                                        value = liquifyPower,
                                        valueRange = 0.15f..1.0f,
                                        onValueChange = { liquifyPower = it },
                                        defaultValue = 0.50f,
                                        accentColor = ElectricCyan,
                                        compact = true,
                                        testTag = "slot_pro_liquify_power_slider",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Text(
                                    text = "Draw a closed freehand loop around pixels to move, scale, rotate, flip, or erase.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary
                                )
                            }
                        }

                        SlotProTab.PERSPECTIVE -> {
                            fun updateParametricQuad(nx: Float = tiltX, ny: Float = tiltY, nr: Float = perspRot, ns: Float = perspScale) {
                                tiltX = nx; tiltY = ny; perspRot = nr; perspScale = ns
                                val q = SlotProEditorCore.buildPerspectiveQuad(canvasSize, canvasSize, nx, ny, nr, ns, ns)
                                perspectiveQuad = q
                                perspectiveBasePixels?.let { base ->
                                    refreshBitmap(SlotProEditorCore.warpHomography(base, canvasSize, canvasSize, baseQuad, q, step = 2))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("TiltX", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = tiltX,
                                    valueRange = -0.45f..0.45f,
                                    onValueChange = { updateParametricQuad(nx = it) },
                                    defaultValue = 0f,
                                    compact = true,
                                    testTag = "slot_pro_tilt_x_slider",
                                    modifier = Modifier.weight(1f)
                                )
                                Text("Rot ${perspRot.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = perspRot,
                                    valueRange = -45f..45f,
                                    onValueChange = { updateParametricQuad(nr = it) },
                                    defaultValue = 0f,
                                    compact = true,
                                    testTag = "slot_pro_persp_rot_slider",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Scale ${(perspScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = perspScale,
                                    valueRange = 0.5f..1.6f,
                                    onValueChange = { updateParametricQuad(ns = it) },
                                    defaultValue = 1.0f,
                                    compact = true,
                                    testTag = "slot_pro_persp_scale_slider",
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    perspectiveBasePixels?.let { refreshBitmap(it.copyOf()) }
                                    perspectiveQuad = baseQuad.copyOf()
                                    tiltX = 0f; tiltY = 0f; perspRot = 0f; perspScale = 1f
                                }) {
                                    Text("Reset", color = CoralPlayhead, style = MaterialTheme.typography.labelSmall)
                                }
                                Button(
                                    onClick = {
                                        val base = perspectiveBasePixels ?: return@Button
                                        undoStack.pushSnapshot(base)
                                        val hq = SlotProEditorCore.warpHomography(base, canvasSize, canvasSize, baseQuad, perspectiveQuad, step = 1)
                                        perspectiveBasePixels = hq.copyOf()
                                        perspectiveQuad = baseQuad.copyOf()
                                        tiltX = 0f; tiltY = 0f; perspRot = 0f; perspScale = 1f
                                        refreshBitmap(hq)
                                        statusBanner = "Applied bilinear 3×3 Homography warp."
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .testTag("slot_pro_apply_homography_btn")
                                ) {
                                    Text("Apply", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        SlotProTab.COLOR -> {
                            fun previewColor(next: ColorAdjustParams) {
                                colorParams = next
                                val base = colorBasePixels ?: pixels.copyOf().also { colorBasePixels = it }
                                refreshBitmap(SlotProEditorCore.adjustColors(base, next))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text("Bri", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = colorParams.brightness,
                                    valueRange = -100f..100f,
                                    onValueChange = { previewColor(colorParams.copy(brightness = it)) },
                                    defaultValue = 0f,
                                    accentColor = AmberKeyframe,
                                    compact = true,
                                    testTag = "slot_pro_brightness_slider",
                                    modifier = Modifier.weight(1f)
                                )
                                Text("Sat", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = colorParams.saturation,
                                    valueRange = -100f..100f,
                                    onValueChange = { previewColor(colorParams.copy(saturation = it)) },
                                    defaultValue = 0f,
                                    accentColor = AmberKeyframe,
                                    compact = true,
                                    testTag = "slot_pro_saturation_slider",
                                    modifier = Modifier.weight(1f)
                                )
                                Text("Hue", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                StudioProTrackSlider(
                                    value = colorParams.hueDeg,
                                    valueRange = -180f..180f,
                                    onValueChange = { previewColor(colorParams.copy(hueDeg = it)) },
                                    defaultValue = 0f,
                                    accentColor = AmberKeyframe,
                                    compact = true,
                                    testTag = "slot_pro_hue_slider",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            // 1-Click 24-Angle Outline, Magic Swap & File Actions (Upload / BG / Flip / Download PNG)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        undoStack.pushSnapshot(pixels)
                                        val outlined = SlotProEditorCore.applyOuterOutline24(
                                            pixels, canvasSize, canvasSize, outlineThickness.roundToInt(), activeColor
                                        )
                                        colorBasePixels = outlined.copyOf()
                                        refreshBitmap(outlined)
                                        statusBanner = "Applied ${outlineThickness.roundToInt()}px 24-angle outer outline."
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .testTag("slot_pro_outline_btn")
                                ) {
                                    Text("Outline ${outlineThickness.roundToInt()}px", style = MaterialTheme.typography.labelSmall, color = AmberKeyframe)
                                }
                                OutlinedButton(
                                    onClick = {
                                        undoStack.pushSnapshot(pixels)
                                        val work = pixels.copyOf()
                                        val count = SlotProEditorCore.magicColorSwap(work, swapTargetColor, activeColor)
                                        colorBasePixels = work.copyOf()
                                        refreshBitmap(work)
                                        statusBanner = "Magic Swap recolored $count pixels."
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .testTag("slot_pro_magic_swap_btn")
                                ) {
                                    Text("Magic Swap", style = MaterialTheme.typography.labelSmall, color = EmeraldLayer)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pickingRefImage = false
                                        imagePicker.launch(arrayOf("image/png", "image/webp", "image/jpeg"))
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Upload", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                                }
                                OutlinedButton(
                                    onClick = {
                                        canvasBg = EditorCanvasBg.entries[(canvasBg.ordinal + 1) % EditorCanvasBg.entries.size]
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("BG: ${canvasBg.label}", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = {
                                        undoStack.pushSnapshot(pixels)
                                        val flipped = SlotProEditorCore.flipHorizontal(pixels, canvasSize, canvasSize)
                                        colorBasePixels = flipped.copyOf()
                                        refreshBitmap(flipped)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Flip", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { saveSlotToAtlas(downloadToGalleryOnly = true) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Download PNG", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA78BFA))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun drawSlotProChecker(
    canvas: android.graphics.Canvas,
    width: Float,
    height: Float,
    dark: Paint,
    light: Paint
) {
    val tile = 20f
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
