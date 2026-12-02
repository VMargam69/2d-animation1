package com.example.ui.screens.maker

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ProceduralRigRenderer
import com.example.engine.Pseudo3DRigEngine
import com.example.engine.SpriteAtlasEngine
import com.example.engine.SpriteAtlasRigRenderer
import com.example.model.*
import com.example.ui.theme.*
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive Center Atlas Editor Canvas:
 * - Drag OFF: Pinch-zoom and pan the atlas workspace smoothly; tap a slot to select, tap outside to deselect.
 * - Drag ON: Drag, pinch-scale, and rotate the currently selected body part live; tap outside to deselect.
 * - Respects BG (reference character sheet), Chart (color-coded slot grid + pivot dots), and IMG (imported sheet).
 * - ZERO bitmap decoding inside DrawScope: all bitmaps are passed in pre-cached from Dispatchers.IO.
 */
@Composable
fun AtlasWorkspaceCanvas(
    config: SpriteAtlasRigConfig,
    partBitmapsBySlot: Map<AtlasPartSlot, Bitmap>,
    importedSheetBitmap: Bitmap?,
    selectedSlot: AtlasPartSlot?,
    isDragPartMode: Boolean,
    showBgGuide: Boolean,
    showChartGrid: Boolean,
    showImportedSheet: Boolean,
    onSelectSlot: (AtlasPartSlot?) -> Unit,
    onTransformSelectedSlot: (dxNorm: Float, dyNorm: Float, scaleFactor: Float, rotationDeltaDeg: Float) -> Unit,
    focusSlotTrigger: Pair<AtlasPartSlot, Int>? = null,
    onEditSelectedSlotPro: ((AtlasPartSlot) -> Unit)? = null,
    onMirrorSelectedSlot: ((AtlasPartSlot) -> Unit)? = null,
    onClearSelectedSlot: ((AtlasPartSlot) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var canvasZoom by remember { mutableFloatStateOf(1.0f) }
    var canvasPan by remember { mutableStateOf(Offset.Zero) }
    var lastCanvasWidthPx by remember { mutableFloatStateOf(0f) }
    var lastCanvasHeightPx by remember { mutableFloatStateOf(0f) }

    val currentDragMode by rememberUpdatedState(isDragPartMode)
    val currentSelectedSlot by rememberUpdatedState(selectedSlot)
    val currentConfig by rememberUpdatedState(config)
    val currentOnSelect by rememberUpdatedState(onSelectSlot)
    val currentOnTransform by rememberUpdatedState(onTransformSelectedSlot)

    val hasFloatingActions = selectedSlot != null &&
        (onEditSelectedSlotPro != null || onMirrorSelectedSlot != null || onClearSelectedSlot != null)
    val floatingTopInsetPx = with(LocalDensity.current) { if (hasFloatingActions) 30.dp.toPx() else 0f }
    val currentTopInsetPx by rememberUpdatedState(floatingTopInsetPx)

    val schema = config.resolvedSchema
    val activeSlots = remember(schema) { AtlasSchemaEngine.slotsForSchema(schema) }

    // Smoothly spotlight & zoom onto a slot requested from 8-Category Slot Audit
    LaunchedEffect(focusSlotTrigger) {
        val target = focusSlotTrigger?.first ?: return@LaunchedEffect
        val availH = (lastCanvasHeightPx - currentTopInsetPx).coerceAtLeast(1f)
        val minSide = min(lastCanvasWidthPx, availH)
        if (minSide > 20f) {
            val box = AtlasSchemaEngine.boxForSlot(target, config.resolvedSchema, config.slotBoxes)
            val cxU = (box.u0 + box.u1) * 0.5f
            val cyV = (box.v0 + box.v1) * 0.5f
            val targetZoom = (0.48f / maxOf(box.widthU, box.heightV).coerceAtLeast(0.12f)).coerceIn(1.6f, 3.4f)
            val sheetSize = minSide * 0.96f * targetZoom
            canvasZoom = targetZoom
            canvasPan = Offset(
                x = (0.5f - cxU) * sheetSize,
                y = (0.5f - cyV) * sheetSize
            )
        }
    }

    // Pre-allocated scratch Paint/Rect objects (ZERO allocations inside Canvas draw loops)
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val selPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
        }
    }
    val lockBgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCF59E0B.toInt() } }
    val lockTxtPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0A0D12.toInt()
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
    }
    val outerBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0x5538BDF8
        }
    }
    val checkerDarkPaint = remember { Paint().apply { color = 0xFF141A24.toInt() } }
    val checkerLightPaint = remember { Paint().apply { color = 0xFF1C2432.toInt() } }
    val scratchSrcRect = remember { Rect() }
    val scratchDstRectF = remember { RectF() }

    val loadedSlots = remember(activeSlots, partBitmapsBySlot, importedSheetBitmap, showImportedSheet, config.placements) {
        activeSlots.filter { slot ->
            val p = config.placementFor(slot)
            p.visible && (partBitmapsBySlot[slot] != null || (showImportedSheet && importedSheetBitmap != null))
        }.toSet()
    }
    val selectedIsLocked = selectedSlot?.let { config.isSlotLocked(it) } == true

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E131D))
            .testTag("atlas_editor_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val insetY = currentTopInsetPx
                        val availH = (size.height.toFloat() - insetY).coerceAtLeast(1f)
                        val minSide = min(size.width.toFloat(), availH)
                        val sheetSize = minSide * 0.96f * canvasZoom
                        val left = (size.width - sheetSize) * 0.5f + canvasPan.x
                        val top = insetY + (availH - sheetSize) * 0.5f + canvasPan.y
                        val u = (tap.x - left) / sheetSize
                        val v = (tap.y - top) / sheetSize
                        if (u in 0f..1f && v in 0f..1f) {
                            val activeSchema = currentConfig.resolvedSchema
                            val hit = if (activeSchema == AtlasSchemaType.STUDIO_V1_36) {
                                AtlasSchemaEngine.hitTestStudioV1(u * 2048f, v * 2048f)
                            } else {
                                AtlasPartSlot.hitTest(u, v)
                            }
                            currentOnSelect(hit)
                        } else {
                            currentOnSelect(null)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, rotation ->
                        val insetY = currentTopInsetPx
                        val availH = (size.height.toFloat() - insetY).coerceAtLeast(1f)
                        val minSide = min(size.width.toFloat(), availH).coerceAtLeast(1f)
                        val sheetSize = minSide * 0.96f * canvasZoom
                        val activeSlot = currentSelectedSlot
                        if (currentDragMode && activeSlot != null) {
                            if (!currentConfig.isSlotLocked(activeSlot)) {
                                val box = AtlasSchemaEngine.boxForSlot(activeSlot, currentConfig.resolvedSchema, currentConfig.slotBoxes)
                                val slotW = (box.widthU * sheetSize).coerceAtLeast(12f)
                                val slotH = (box.heightV * sheetSize).coerceAtLeast(12f)
                                currentOnTransform(
                                    pan.x / slotW,
                                    pan.y / slotH,
                                    zoom,
                                    rotation
                                )
                            }
                        } else {
                            canvasZoom = (canvasZoom * zoom).coerceIn(0.65f, 4.5f)
                            val maxPan = minSide * canvasZoom * 0.75f
                            canvasPan = Offset(
                                x = (canvasPan.x + pan.x).coerceIn(-maxPan, maxPan),
                                y = (canvasPan.y + pan.y).coerceIn(-maxPan, maxPan)
                            )
                        }
                    }
                }
        ) {
            if (lastCanvasWidthPx != size.width || lastCanvasHeightPx != size.height) {
                lastCanvasWidthPx = size.width
                lastCanvasHeightPx = size.height
            }
            val availH = (size.height - floatingTopInsetPx).coerceAtLeast(1f)
            val minSide = min(size.width, availH)
            val sheetSize = minSide * 0.96f * canvasZoom
            val left = (size.width - sheetSize) * 0.5f + canvasPan.x
            val top = floatingTopInsetPx + (availH - sheetSize) * 0.5f + canvasPan.y

            drawIntoCanvas { composeCanvas ->
                    val nc = composeCanvas.nativeCanvas
                    nc.save()
                    nc.translate(left, top)
                    nc.clipRect(0f, 0f, sheetSize, sheetSize)

                    // 1. Transparency checkerboard backdrop (zero per-frame allocations)
                    drawCheckerboard(nc, sheetSize, sheetSize, checkerDarkPaint, checkerLightPaint)

                    // 2. BG Reference character sheet guide (never included in ExportTex)
                    if (showBgGuide) {
                        SpriteAtlasEngine.drawReferenceGuideSheet(nc, sheetSize, sheetSize, config.poseTemplate, schema)
                    }

                    // 3. IMG Full imported sprite sheet preview (drawn per-slot respecting visibility & placement)
                    if (showImportedSheet && importedSheetBitmap != null && !importedSheetBitmap.isRecycled) {
                        for (slot in activeSlots) {
                            val placement = config.placementFor(slot)
                            if (!placement.visible) continue
                            if (partBitmapsBySlot[slot] != null) continue
                            val box = AtlasSchemaEngine.boxForSlot(slot, schema, config.slotBoxes)
                            val sl = box.u0 * sheetSize
                            val st = box.v0 * sheetSize
                            val sw = box.widthU * sheetSize
                            val sh = box.heightV * sheetSize
                            scratchSrcRect.set(
                                (box.u0 * importedSheetBitmap.width).roundToInt().coerceIn(0, importedSheetBitmap.width - 1),
                                (box.v0 * importedSheetBitmap.height).roundToInt().coerceIn(0, importedSheetBitmap.height - 1),
                                (box.u1 * importedSheetBitmap.width).roundToInt().coerceIn(1, importedSheetBitmap.width),
                                (box.v1 * importedSheetBitmap.height).roundToInt().coerceIn(1, importedSheetBitmap.height)
                            )
                            if (scratchSrcRect.width() > 0 && scratchSrcRect.height() > 0) {
                                nc.save()
                                nc.clipRect(sl, st, sl + sw, st + sh)
                                nc.translate(sl + sw * 0.5f + placement.offsetX * sw, st + sh * 0.5f + placement.offsetY * sh)
                                nc.rotate(placement.rotationDeg)
                                val sc = placement.scale.coerceIn(0.2f, 3.0f)
                                nc.scale(sc, sc)
                                scratchDstRectF.set(-sw * 0.5f, -sh * 0.5f, sw * 0.5f, sh * 0.5f)
                                nc.drawBitmap(importedSheetBitmap, scratchSrcRect, scratchDstRectF, bitmapPaint)
                                nc.restore()
                            }
                        }
                    }

                    // 4. Individual imported body part PNGs / SVGs
                    for (slot in activeSlots) {
                        val placement = config.placementFor(slot)
                        if (!placement.visible) continue
                        val bmp = partBitmapsBySlot[slot] ?: continue
                        if (bmp.isRecycled) continue
                        val box = AtlasSchemaEngine.boxForSlot(slot, schema, config.slotBoxes)
                        SpriteAtlasEngine.drawPlacedPartInSlot(
                            canvas = nc,
                            bitmap = bmp,
                            slotLeft = box.u0 * sheetSize,
                            slotTop = box.v0 * sheetSize,
                            slotW = box.widthU * sheetSize,
                            slotH = box.heightV * sheetSize,
                            placement = placement,
                            paint = bitmapPaint
                        )
                    }

                    // 5. Chart overlay (color-coded slots + joint/pivot dots)
                    if (showChartGrid) {
                        SpriteAtlasEngine.drawAtlasChartOverlay(
                            canvas = nc,
                            width = sheetSize,
                            height = sheetSize,
                            selectedSlot = selectedSlot,
                            loadedSlots = loadedSlots,
                            schema = schema,
                            customBoxes = config.slotBoxes
                        )
                    } else if (selectedSlot != null) {
                        val box = AtlasSchemaEngine.boxForSlot(selectedSlot, schema, config.slotBoxes)
                        selPaint.color = if (selectedIsLocked) 0xFFF59E0B.toInt() else android.graphics.Color.WHITE
                        nc.drawRect(
                            box.u0 * sheetSize,
                            box.v0 * sheetSize,
                            box.u1 * sheetSize,
                            box.v1 * sheetSize,
                            selPaint
                        )
                    }

                    // 5B. Lock badges on locked slots (UI only, never exported)
                    lockTxtPaint.textSize = (sheetSize * 0.015f).coerceIn(10f, 18f)
                    for (slot in activeSlots) {
                        if (config.isSlotLocked(slot)) {
                            val box = AtlasSchemaEngine.boxForSlot(slot, schema, config.slotBoxes)
                            val rx = box.u1 * sheetSize - 11f
                            val ry = box.v0 * sheetSize + 11f
                            nc.drawCircle(rx, ry, 8.5f, lockBgPaint)
                            nc.drawText("L", rx, ry + lockTxtPaint.textSize * 0.36f, lockTxtPaint)
                        }
                    }

                    // Outer sheet frame border (UI only, never exported)
                    nc.drawRect(0f, 0f, sheetSize, sheetSize, outerBorderPaint)
                    nc.restore()
                }
            }

        // Card-free floating contextual slot pills (NO background card or box border behind them!)
        if (selectedSlot != null && hasFloatingActions) {
            val mirrorTarget = AtlasSchemaEngine.ATLAS_MIRROR_PAIRS[selectedSlot]
            val slotDotColor = Color(ProceduralRigRenderer.parseColorSafe(selectedSlot.guideColorHex, 0xFF38BDF8.toInt()))
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("atlas_floating_slot_actions"),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(slotDotColor)
                    )
                    Text(
                        text = selectedSlot.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (onEditSelectedSlotPro != null) {
                    Surface(
                        onClick = { onEditSelectedSlotPro(selectedSlot) },
                        color = Color(0xCC241222),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, PinkLayer.copy(alpha = 0.72f)),
                        modifier = Modifier.testTag("atlas_float_edit_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Rounded.Brush, null, tint = PinkLayer, modifier = Modifier.size(11.dp))
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelSmall,
                                color = PinkLayer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (onMirrorSelectedSlot != null && mirrorTarget != null) {
                    Surface(
                        onClick = { onMirrorSelectedSlot(selectedSlot) },
                        color = Color(0xCC261D0D),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.72f)),
                        modifier = Modifier.testTag("atlas_float_mirror_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Rounded.Flip, null, tint = AmberKeyframe, modifier = Modifier.size(11.dp))
                            Text(
                                text = "Mirror",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberKeyframe,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (onClearSelectedSlot != null) {
                    Surface(
                        onClick = { onClearSelectedSlot(selectedSlot) },
                        color = Color(0xCC271215),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, CoralPlayhead.copy(alpha = 0.72f)),
                        modifier = Modifier.testTag("atlas_float_clear_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Rounded.Close, null, tint = CoralPlayhead, modifier = Modifier.size(11.dp))
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralPlayhead,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Compact bottom HUD chip showing current mode & zoom + reset button
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = StudioObsidian.copy(alpha = 0.84f),
                shape = RoundedCornerShape(7.dp)
            ) {
                Text(
                    text = when {
                        isDragPartMode && selectedSlot != null && selectedIsLocked ->
                            "Locked: ${selectedSlot.label}"
                        isDragPartMode && selectedSlot != null ->
                            "Part: ${selectedSlot.label} • Drag/Pinch"
                        isDragPartMode ->
                            "Part Edit • Tap slot"
                        else ->
                            "${(canvasZoom * 100).toInt()}%"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        selectedIsLocked && isDragPartMode -> CoralPlayhead
                        isDragPartMode -> AmberKeyframe
                        else -> ElectricCyan
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            if (canvasZoom != 1f || canvasPan != Offset.Zero) {
                SmallFloatingActionButton(
                    onClick = {
                        canvasZoom = 1f
                        canvasPan = Offset.Zero
                    },
                    containerColor = StudioPanel,
                    contentColor = StudioTextPrimary,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, "Reset atlas view", modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/**
 * Live Rig Preview Canvas:
 * - Renders the assembled, animated sprite-atlas character in real time with Advance 2.5D enabled by default.
 * - Uses a continuous 60fps monotonic `withFrameNanos` clock (zero breathing/sway loop pops & instant animation switching).
 * - Responsive head-to-toe scaling (`min(w / 128, h / 212)`) so the character is always crisp and generously sized.
 * - Supports Play/Pause, Expand/Split Focus, Drag/Pinch zoom, and optional concentric ball-joint guide rings.
 */
@Composable
fun LiveRigPreviewPanel(
    poseTemplate: AtlasPoseTemplate,
    testAnimation: MakerTestAnimation,
    liveSlices: Map<AtlasPartSlot, Bitmap>,
    orientation: CharacterOrientation = poseTemplate.defaultOrientation,
    skipFaceOverlays: Boolean = false,
    rigFit: RigFitConfig = RigFitConfig(),
    pseudo3D: Pseudo3DConfig = remember { Pseudo3DConfig.fromPreset(Pseudo3DPreset.LIVE2D_STUDIO) },
    showJointDebugOverlay: Boolean = false,
    poseTestOffsets: PoseKeyframeOffsets = PoseKeyframeOffsets(),
    leftHandTestDeg: Float = 0f,
    rightHandTestDeg: Float = 0f,
    isFullFocus: Boolean = false,
    onToggleFullFocus: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var previewOffset by remember { mutableStateOf(Offset.Zero) }
    var previewZoom by remember { mutableFloatStateOf(1.0f) }
    var isPlaying by remember { mutableStateOf(true) }
    val elapsedSecState = remember { mutableFloatStateOf(0f) }
    val hasPoseTest = poseTestOffsets.hasCustomOffsets || leftHandTestDeg != 0f || rightHandTestDeg != 0f

    val currentPlaying by rememberUpdatedState(isPlaying)
    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L && currentPlaying) {
                    val dtSec = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSecState.floatValue += dtSec
                }
                lastFrameNs = frameNs
            }
        }
    }

    val cycleSec = remember(testAnimation) {
        (testAnimation.preset.defaultDurationFrames / 24f).coerceIn(0.75f, 2.2f)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF101827))
            .testTag("live_rig_preview_panel")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        previewZoom = (previewZoom * zoom).coerceIn(0.55f, 3.6f)
                        val limitX = size.width * 0.75f
                        val limitY = size.height * 0.75f
                        previewOffset = Offset(
                            x = (previewOffset.x + pan.x).coerceIn(-limitX, limitX),
                            y = (previewOffset.y + pan.y).coerceIn(-limitY, limitY)
                        )
                    }
                }
        ) {
            // Read monotonic animation clock strictly inside DrawScope -> ZERO Compose recompositions/sec!
            val timeSec = elapsedSecState.floatValue
            val phase = ((timeSec / cycleSec) % 1f + 1f) % 1f
            val isRun = testAnimation.preset == AnimationPresetType.RUNNING ||
                testAnimation.preset == AnimationPresetType.JOGGING
            val effectivePseudo3D = if (pseudo3D.isActive) {
                Pseudo3DRigEngine.synthesizeAutoPseudo3D(
                    baseConfig = pseudo3D,
                    presetType = testAnimation.preset,
                    fullBodyAnimationId = null,
                    orientation = orientation,
                    phase = phase,
                    timeSec = timeSec
                )
            } else {
                pseudo3D
            }

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                // Optimal head-to-toe character framing (~95 wide x ~198 tall in rig units)
                val rigScale = min(size.width / 128f, size.height / 212f).coerceAtLeast(0.35f) * previewZoom
                val basePose = ProceduralRigRenderer.computePose(
                    preset = testAnimation.preset,
                    phase = phase,
                    orientation = orientation
                )
                val posed = basePose.withOffsets(poseTestOffsets, testAnimation.expression, swayDeg = 0f)

                nc.save()
                nc.translate(size.width * 0.5f + previewOffset.x, size.height * 0.54f + previewOffset.y)
                nc.translate(0f, posed.bodyBobY * rigScale)
                nc.rotate(posed.bodyTiltDeg)
                nc.scale(posed.squashX, posed.squashY)

                SpriteAtlasRigRenderer.drawSpriteAtlasRig(
                    canvas = nc,
                    slices = liveSlices,
                    poseTemplate = poseTemplate,
                    pose = posed,
                    rigScale = rigScale,
                    alpha = 1f,
                    handPose = testAnimation.handPose,
                    blinkOverride = testAnimation.blinkOverride,
                    mouthSlotOverride = testAnimation.mouthSlotOverride,
                    drawGhostFallbackWhenEmpty = true,
                    skipFaceOverlays = skipFaceOverlays,
                    orientation = orientation,
                    pseudo3D = effectivePseudo3D,
                    phase = phase,
                    isRun = isRun,
                    timeSec = timeSec,
                    rigFit = rigFit,
                    showJointDebugOverlay = showJointDebugOverlay,
                    leftHandDeg = leftHandTestDeg,
                    rightHandDeg = rightHandTestDeg,
                    bypassFrontBackArmClamp = hasPoseTest
                )
                nc.restore()
            }
        }

        // Top compact HUD: Play/Pause + Angle/Anim badge + Optional Expand/Split button
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badgeAccent = when {
                hasPoseTest -> AmberKeyframe
                isPlaying -> EmeraldLayer
                else -> AmberKeyframe
            }
            Surface(
                onClick = { isPlaying = !isPlaying },
                color = StudioObsidian.copy(alpha = 0.84f),
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(1.dp, badgeAccent.copy(alpha = 0.48f)),
                modifier = Modifier.testTag("live_preview_play_pause_btn")
            ) {
                Text(
                    text = if (hasPoseTest) {
                        "${if (isPlaying) "▶" else "⏸"} Pose Test • ${orientation.shortLabel}"
                    } else {
                        "${if (isPlaying) "▶" else "⏸"} 2.5D • ${orientation.shortLabel} • ${testAnimation.displayName}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeAccent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            if (onToggleFullFocus != null) {
                Surface(
                    onClick = onToggleFullFocus,
                    color = StudioObsidian.copy(alpha = 0.84f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("live_preview_expand_btn")
                ) {
                    Text(
                        text = if (isFullFocus) "Split" else "Full",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Reset zoom/pan chip when zoomed
        if (previewOffset != Offset.Zero || previewZoom != 1f) {
            SmallFloatingActionButton(
                onClick = {
                    previewOffset = Offset.Zero
                    previewZoom = 1f
                },
                containerColor = StudioPanel,
                contentColor = StudioTextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .size(26.dp)
            ) {
                Icon(Icons.Rounded.CenterFocusStrong, "Reset preview position", modifier = Modifier.size(14.dp))
            }
        }
    }
}

private fun drawCheckerboard(
    canvas: android.graphics.Canvas,
    width: Float,
    height: Float,
    dark: Paint,
    light: Paint
) {
    val tile = (min(width, height) / 24f).coerceIn(10f, 32f)
    var row = 0
    var y = 0f
    while (y < height) {
        var col = 0
        var x = 0f
        while (x < width) {
            val paint = if ((row + col) % 2 == 0) dark else light
            canvas.drawRect(x, y, min(x + tile, width), min(y + tile, height), paint)
            x += tile
            col++
        }
        y += tile
        row++
    }
}
