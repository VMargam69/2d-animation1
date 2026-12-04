package com.example.ui.screens.maker

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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
 * Isolated, per-slider zero-recomposition live rig preview state holder.
 * Every bone angle and Rig Fit parameter has its own [MutableFloatState] so dragging ONE slider
 * NEVER invalidates sibling sliders, cards, badges, CharacterMakerScreen, or AtlasWorkspaceCanvas!
 */
@Stable
class LiveRigPreviewState(
    initialRigFit: RigFitConfig = RigFitConfig(),
    initialShowJointGuides: Boolean = false
) {
    val showJointGuidesState = mutableStateOf(initialShowJointGuides)
    val isScrubbingState = mutableStateOf(false)
    val isPoseTestTabActiveState = mutableStateOf(false)
    val hasActivePoseTestState = mutableStateOf(false)

    // Individual Rig Fit primitive states (zero RigFitConfig.copy() churn during slider drags)
    val overlapState = mutableFloatStateOf(initialRigFit.overlap)
    val neckYState = mutableFloatStateOf(initialRigFit.neckY)
    val shoulderXState = mutableFloatStateOf(initialRigFit.shoulderX)
    val shoulderYState = mutableFloatStateOf(initialRigFit.shoulderY)
    val hipXState = mutableFloatStateOf(initialRigFit.hipX)
    val hipYState = mutableFloatStateOf(initialRigFit.hipY)
    val eyeYState = mutableFloatStateOf(initialRigFit.eyeY)
    val eyeGapState = mutableFloatStateOf(initialRigFit.eyeGap)
    val mouthYState = mutableFloatStateOf(initialRigFit.mouthY)
    val faceScState = mutableFloatStateOf(initialRigFit.faceSc)
    val tuckBehindState = mutableStateOf(initialRigFit.tuckBehind)
    val autoPatchState = mutableStateOf(initialRigFit.autoPatch)
    val armsOverTorsoState = mutableStateOf(initialRigFit.armsOverTorso)
    val layerOrderState = mutableStateOf(initialRigFit.layerOrder)

    // Individual Pose Test bone primitive states (zero PoseKeyframeOffsets.copy() churn or sibling redraws!)
    val headNodState = mutableFloatStateOf(0f)
    val torsoTiltState = mutableFloatStateOf(0f)
    val rightArmState = mutableFloatStateOf(0f)
    val rightForearmState = mutableFloatStateOf(0f)
    val rightHandDegState = mutableFloatStateOf(0f)
    val leftArmState = mutableFloatStateOf(0f)
    val leftForearmState = mutableFloatStateOf(0f)
    val leftHandDegState = mutableFloatStateOf(0f)
    val rightLegState = mutableFloatStateOf(0f)
    val rightKneeState = mutableFloatStateOf(0f)
    val leftLegState = mutableFloatStateOf(0f)
    val leftKneeState = mutableFloatStateOf(0f)

    fun snapshotRigFitFast(): RigFitConfig = RigFitConfig(
        neckY = neckYState.floatValue,
        overlap = overlapState.floatValue,
        shoulderX = shoulderXState.floatValue,
        shoulderY = shoulderYState.floatValue,
        hipX = hipXState.floatValue,
        hipY = hipYState.floatValue,
        eyeY = eyeYState.floatValue,
        eyeGap = eyeGapState.floatValue,
        mouthY = mouthYState.floatValue,
        faceSc = faceScState.floatValue,
        tuckBehind = tuckBehindState.value,
        autoPatch = autoPatchState.value,
        armsOverTorso = armsOverTorsoState.value,
        layerOrder = layerOrderState.value
    )

    fun snapshotRigFit(): RigFitConfig = snapshotRigFitFast().sanitized()

    fun applyRigFit(fit: RigFitConfig) {
        val clean = fit.sanitized()
        if (overlapState.floatValue != clean.overlap) overlapState.floatValue = clean.overlap
        if (neckYState.floatValue != clean.neckY) neckYState.floatValue = clean.neckY
        if (shoulderXState.floatValue != clean.shoulderX) shoulderXState.floatValue = clean.shoulderX
        if (shoulderYState.floatValue != clean.shoulderY) shoulderYState.floatValue = clean.shoulderY
        if (hipXState.floatValue != clean.hipX) hipXState.floatValue = clean.hipX
        if (hipYState.floatValue != clean.hipY) hipYState.floatValue = clean.hipY
        if (eyeYState.floatValue != clean.eyeY) eyeYState.floatValue = clean.eyeY
        if (eyeGapState.floatValue != clean.eyeGap) eyeGapState.floatValue = clean.eyeGap
        if (mouthYState.floatValue != clean.mouthY) mouthYState.floatValue = clean.mouthY
        if (faceScState.floatValue != clean.faceSc) faceScState.floatValue = clean.faceSc
        if (tuckBehindState.value != clean.tuckBehind) tuckBehindState.value = clean.tuckBehind
        if (autoPatchState.value != clean.autoPatch) autoPatchState.value = clean.autoPatch
        if (armsOverTorsoState.value != clean.armsOverTorso) armsOverTorsoState.value = clean.armsOverTorso
        if (layerOrderState.value != clean.layerOrder) layerOrderState.value = clean.layerOrder
    }

    fun snapshotPoseOffsets(): PoseKeyframeOffsets = PoseKeyframeOffsets(
        headNodOffset = headNodState.floatValue,
        torsoTiltOffset = torsoTiltState.floatValue,
        rightArmOffset = rightArmState.floatValue,
        rightForearmOffset = rightForearmState.floatValue,
        leftArmOffset = leftArmState.floatValue,
        leftForearmOffset = leftForearmState.floatValue,
        rightLegOffset = rightLegState.floatValue,
        rightKneeOffset = rightKneeState.floatValue,
        leftLegOffset = leftLegState.floatValue,
        leftKneeOffset = leftKneeState.floatValue
    )

    private fun computeAnyBoneNonZero(): Boolean =
        kotlin.math.abs(headNodState.floatValue) > 0.01f ||
            kotlin.math.abs(torsoTiltState.floatValue) > 0.01f ||
            kotlin.math.abs(rightArmState.floatValue) > 0.01f ||
            kotlin.math.abs(rightForearmState.floatValue) > 0.01f ||
            kotlin.math.abs(rightHandDegState.floatValue) > 0.01f ||
            kotlin.math.abs(leftArmState.floatValue) > 0.01f ||
            kotlin.math.abs(leftForearmState.floatValue) > 0.01f ||
            kotlin.math.abs(leftHandDegState.floatValue) > 0.01f ||
            kotlin.math.abs(rightLegState.floatValue) > 0.01f ||
            kotlin.math.abs(rightKneeState.floatValue) > 0.01f ||
            kotlin.math.abs(leftLegState.floatValue) > 0.01f ||
            kotlin.math.abs(leftKneeState.floatValue) > 0.01f

    val hasActivePoseTest: Boolean
        get() = hasActivePoseTestState.value

    /** O(1) flag latch on bone grab so sweeping across 0° NEVER flips UI/HUD/layout mid-drag. */
    fun markBoneEdited() {
        if (!hasActivePoseTestState.value) {
            hasActivePoseTestState.value = true
        }
    }

    /** Reconciles the badge flag cleanly ONLY after finger lift or single-bone reset. */
    fun refreshActivePoseTestFlag() {
        val active = computeAnyBoneNonZero()
        if (hasActivePoseTestState.value != active) {
            hasActivePoseTestState.value = active
        }
    }

    fun resetPoseTest() {
        headNodState.floatValue = 0f
        torsoTiltState.floatValue = 0f
        rightArmState.floatValue = 0f
        rightForearmState.floatValue = 0f
        rightHandDegState.floatValue = 0f
        leftArmState.floatValue = 0f
        leftForearmState.floatValue = 0f
        leftHandDegState.floatValue = 0f
        rightLegState.floatValue = 0f
        rightKneeState.floatValue = 0f
        leftLegState.floatValue = 0f
        leftKneeState.floatValue = 0f
        if (hasActivePoseTestState.value) {
            hasActivePoseTestState.value = false
        }
    }
}

/**
 * Interactive Center Atlas Editor Canvas:
 * - Drag OFF: Pinch-zoom and pan the atlas workspace smoothly; tap a slot to select, tap outside to deselect.
 * - Drag ON: Drag, pinch-scale, and rotate the currently selected body part live; tap outside to deselect.
 * - Uses 1-draw-call BitmapShader checkerboard + cached offscreen sheet composite for 120fps pan/zoom.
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
    isFullFocus: Boolean = false,
    onToggleFullFocus: (() -> Unit)? = null,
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

    // Re-center atlas pan smoothly when toggling between Split and Full Atlas layout
    LaunchedEffect(isFullFocus) {
        canvasPan = Offset.Zero
    }

    // Pre-allocated 1-draw-call BitmapShader checkerboard (replaces 576 drawRect calls!)
    val checkerResources = remember {
        val tilePx = 32
        val tileBmp = Bitmap.createBitmap(tilePx * 2, tilePx * 2, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(tileBmp)
        val dark = Paint().apply { color = 0xFF141A24.toInt() }
        val light = Paint().apply { color = 0xFF1C2432.toInt() }
        c.drawRect(0f, 0f, tilePx.toFloat(), tilePx.toFloat(), dark)
        c.drawRect(tilePx.toFloat(), tilePx.toFloat(), (tilePx * 2).toFloat(), (tilePx * 2).toFloat(), dark)
        c.drawRect(tilePx.toFloat(), 0f, (tilePx * 2).toFloat(), tilePx.toFloat(), light)
        c.drawRect(0f, tilePx.toFloat(), tilePx.toFloat(), (tilePx * 2).toFloat(), light)
        val paint = Paint().apply {
            shader = BitmapShader(tileBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        tileBmp to paint
    }
    val checkerPaint = checkerResources.second

    // Reusable 1024x1024 offscreen sheet composite bitmap for razor-sharp readable slot labels & 120fps GPU blit
    val cachedSheetBitmap = remember {
        Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
    }
    val cachedSheetCanvas = remember(cachedSheetBitmap) { AndroidCanvas(cachedSheetBitmap) }

    DisposableEffect(Unit) {
        onDispose {
            if (!checkerResources.first.isRecycled) checkerResources.first.recycle()
            if (!cachedSheetBitmap.isRecycled) cachedSheetBitmap.recycle()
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
    val scratchSrcRect = remember { Rect() }
    val scratchDstRectF = remember { RectF() }

    val loadedSlots = remember(activeSlots, partBitmapsBySlot, importedSheetBitmap, showImportedSheet, config.placements) {
        activeSlots.filter { slot ->
            val p = config.placementFor(slot)
            p.visible && (partBitmapsBySlot[slot] != null || (showImportedSheet && importedSheetBitmap != null))
        }.toSet()
    }
    val selectedIsLocked = selectedSlot?.let { config.isSlotLocked(it) } == true

    fun renderSheetInto(nc: AndroidCanvas, sheetSize: Float) {
        nc.save()
        nc.clipRect(0f, 0f, sheetSize, sheetSize)

        // 1. 1-draw-call BitmapShader checkerboard backdrop (zero per-frame allocations)
        nc.drawRect(0f, 0f, sheetSize, sheetSize, checkerPaint)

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
                    if (placement.rotationDeg != 0f) nc.rotate(placement.rotationDeg)
                    val sc = placement.scale.coerceIn(0.2f, 3.0f)
                    if (sc != 1f) nc.scale(sc, sc)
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

    // Re-bake the 768x768 offscreen composite ONLY when sheet contents or overlays actually change (never on pan/zoom!)
    val sheetCompositeVersion = remember(
        importedSheetBitmap,
        partBitmapsBySlot,
        config.placements,
        config.slotBoxes,
        config.poseTemplate,
        schema,
        selectedSlot,
        selectedIsLocked,
        showBgGuide,
        showChartGrid,
        showImportedSheet
    ) {
        if (!cachedSheetBitmap.isRecycled) {
            cachedSheetBitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            renderSheetInto(cachedSheetCanvas, cachedSheetBitmap.width.toFloat())
        }
        System.nanoTime()
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E131D))
            .testTag("atlas_editor_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { tap ->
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
                        },
                        onDoubleTap = { tap ->
                            if (canvasZoom > 1.35f) {
                                canvasZoom = 1f
                                canvasPan = Offset.Zero
                            } else {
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
                                    if (hit != null) {
                                        currentOnSelect(hit)
                                        val box = AtlasSchemaEngine.boxForSlot(hit, activeSchema, currentConfig.slotBoxes)
                                        val cxU = (box.u0 + box.u1) * 0.5f
                                        val cyV = (box.v0 + box.v1) * 0.5f
                                        val targetZoom = (0.52f / maxOf(box.widthU, box.heightV).coerceAtLeast(0.14f)).coerceIn(1.8f, 3.4f)
                                        val zoomedSize = minSide * 0.96f * targetZoom
                                        canvasZoom = targetZoom
                                        canvasPan = Offset(
                                            x = (0.5f - cxU) * zoomedSize,
                                            y = (0.5f - cyV) * zoomedSize
                                        )
                                    }
                                }
                            }
                        }
                    )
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
            if (sheetCompositeVersion == 0L) return@Canvas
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
                if (canvasZoom <= 1.35f && !cachedSheetBitmap.isRecycled) {
                    // Single ultra-fast 1024x1024 GPU blit for crisp 120fps pan/zoom
                    scratchDstRectF.set(left, top, left + sheetSize, top + sheetSize)
                    nc.drawBitmap(cachedSheetBitmap, null, scratchDstRectF, bitmapPaint)
                } else {
                    // Zoomed in (>135%): live vector-crisp rendering with razor-sharp slot headers
                    nc.save()
                    nc.translate(left, top)
                    renderSheetInto(nc, sheetSize)
                    nc.restore()
                }
            }
        }

        // Sleek floating contextual slot inspector strip (shows full clear body part name + quick focus/edit actions)
        if (selectedSlot != null && hasFloatingActions) {
            val mirrorTarget = AtlasSchemaEngine.ATLAS_MIRROR_PAIRS[selectedSlot]
            val slotDotColor = Color(ProceduralRigRenderer.parseColorSafe(selectedSlot.guideColorHex, 0xFF38BDF8.toInt()))
            val isSlotLoaded = selectedSlot in loadedSlots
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
                Surface(
                    color = StudioObsidian.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, slotDotColor.copy(alpha = 0.65f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
                        Text(
                            text = if (isSlotLoaded) "• Art" else "• Guide",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSlotLoaded) EmeraldLayer else StudioTextMuted,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Quick Focus/Zoom button to spotlight this slot up close
                Surface(
                    onClick = {
                        val availH = (lastCanvasHeightPx - currentTopInsetPx).coerceAtLeast(1f)
                        val minSide = min(lastCanvasWidthPx, availH)
                        if (minSide > 20f) {
                            val box = AtlasSchemaEngine.boxForSlot(selectedSlot, config.resolvedSchema, config.slotBoxes)
                            val cxU = (box.u0 + box.u1) * 0.5f
                            val cyV = (box.v0 + box.v1) * 0.5f
                            val targetZoom = (0.52f / maxOf(box.widthU, box.heightV).coerceAtLeast(0.14f)).coerceIn(1.8f, 3.4f)
                            val zoomedSize = minSide * 0.96f * targetZoom
                            canvasZoom = targetZoom
                            canvasPan = Offset(
                                x = (0.5f - cxU) * zoomedSize,
                                y = (0.5f - cyV) * zoomedSize
                            )
                        }
                    },
                    color = Color(0xCC0D2131),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
                    modifier = Modifier.testTag("atlas_float_focus_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Rounded.ZoomIn, null, tint = ElectricCyan, modifier = Modifier.size(11.dp))
                        Text(
                            text = "Zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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

        // Compact bottom studio HUD: Zoom stepper + mode status on left, Full/Split expand on right
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = StudioObsidian.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle.copy(alpha = 0.75f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        if (!isDragPartMode) {
                            Surface(
                                onClick = {
                                    canvasZoom = (canvasZoom / 1.3f).coerceIn(0.65f, 4.5f)
                                    if (canvasZoom <= 1.02f) canvasPan = Offset.Zero
                                },
                                color = Color.Transparent,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(20.dp)
                                    .testTag("atlas_zoom_out_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Remove, "Zoom out atlas", tint = StudioTextSecondary, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Text(
                            text = when {
                                isDragPartMode && selectedSlot != null && selectedIsLocked ->
                                    "Locked: ${selectedSlot.label}"
                                isDragPartMode && selectedSlot != null ->
                                    "Edit: ${selectedSlot.label}"
                                isDragPartMode ->
                                    "Tap slot to edit"
                                else ->
                                    "${(canvasZoom * 100).toInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                selectedIsLocked && isDragPartMode -> CoralPlayhead
                                isDragPartMode -> AmberKeyframe
                                else -> ElectricCyan
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 3.dp)
                        )
                        if (!isDragPartMode) {
                            Surface(
                                onClick = {
                                    canvasZoom = (canvasZoom * 1.35f).coerceIn(0.65f, 4.5f)
                                },
                                color = Color.Transparent,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(20.dp)
                                    .testTag("atlas_zoom_in_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Add, "Zoom in atlas", tint = ElectricCyan, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }

                if (canvasZoom != 1f || canvasPan != Offset.Zero) {
                    SmallFloatingActionButton(
                        onClick = {
                            canvasZoom = 1f
                            canvasPan = Offset.Zero
                        },
                        containerColor = StudioPanel,
                        contentColor = StudioTextPrimary,
                        modifier = Modifier
                            .size(24.dp)
                            .testTag("atlas_reset_view_btn")
                    ) {
                        Icon(Icons.Rounded.CenterFocusStrong, "Reset atlas view", modifier = Modifier.size(13.dp))
                    }
                }
            }

            if (onToggleFullFocus != null) {
                Surface(
                    onClick = onToggleFullFocus,
                    color = StudioObsidian.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("atlas_expand_btn")
                ) {
                    Text(
                        text = if (isFullFocus) "Split" else "Full Atlas",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Live Rig Preview Canvas:
 * - Renders the assembled, animated sprite-atlas character in real time with Advance 2.5D enabled by default.
 * - Reads animation clock, Rig Fit sliders, and Pose Test bone angles STRICTLY inside DrawScope
 *   so dragging any slider causes ZERO Compose recompositions — locked 60fps butter-smooth response!
 * - Responsive head-to-toe scaling (`min(w / 128, h / 212)`) + Play/Pause, Expand/Split, Drag/Pinch zoom.
 */
@Composable
fun LiveRigPreviewPanel(
    poseTemplate: AtlasPoseTemplate,
    testAnimation: MakerTestAnimation,
    liveSlices: Map<AtlasPartSlot, Bitmap>,
    orientation: CharacterOrientation = poseTemplate.defaultOrientation,
    skipFaceOverlays: Boolean = false,
    liveRigState: LiveRigPreviewState? = null,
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

    val currentTestAnim by rememberUpdatedState(testAnimation)
    // Suspends cleanly with 0 Choreographer wakeups when paused; yields 100% frame budget during slider scrub!
    LaunchedEffect(isPlaying, liveRigState) {
        if (!isPlaying) return@LaunchedEffect
        var lastFrameNs = 0L
        var accumDtNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    if (liveRigState?.isScrubbingState?.value == true) {
                        accumDtNs = 0L
                    } else {
                        val deltaNs = (frameNs - lastFrameNs).coerceIn(0L, 50_000_000L)
                        // Smart frame pacing: 30fps on subtle Idle, full 60fps on active locomotion/actions
                        val minStepNs = if (currentTestAnim == MakerTestAnimation.IDLE) 33_000_000L else 15_000_000L
                        accumDtNs += deltaNs
                        if (accumDtNs >= minStepNs) {
                            elapsedSecState.floatValue += accumDtNs / 1_000_000_000f
                            accumDtNs = 0L
                        }
                    }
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
                .graphicsLayer()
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
            // Read clock + Rig Fit + Pose Test strictly inside DrawScope -> ZERO Compose recompositions!
            val timeSec = elapsedSecState.floatValue
            val phase = ((timeSec / cycleSec) % 1f + 1f) % 1f
            val activeRigFit = liveRigState?.snapshotRigFitFast() ?: rigFit
            val activeShowGuides = liveRigState?.showJointGuidesState?.value ?: showJointDebugOverlay
            val activePoseOffsets = liveRigState?.snapshotPoseOffsets() ?: poseTestOffsets
            val activeLeftHandDeg = liveRigState?.leftHandDegState?.floatValue ?: leftHandTestDeg
            val activeRightHandDeg = liveRigState?.rightHandDegState?.floatValue ?: rightHandTestDeg
            val hasPoseTest = liveRigState?.let {
                it.hasActivePoseTestState.value || it.isPoseTestTabActiveState.value
            } ?: (
                activePoseOffsets.hasCustomOffsets ||
                    activeLeftHandDeg != 0f ||
                    activeRightHandDeg != 0f
                )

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

            // Subtle blueprint studio stage floor line & center axis (zero alloc)
            val floorY = size.height * 0.54f + previewOffset.y + 88f * (min(size.width / 128f, size.height / 212f).coerceAtLeast(0.35f) * previewZoom)
            val centerX = size.width * 0.5f + previewOffset.x
            drawLine(
                color = Color(0x2638BDF8),
                start = Offset(size.width * 0.12f, floorY),
                end = Offset(size.width * 0.88f, floorY),
                strokeWidth = 1.2f
            )
            drawLine(
                color = Color(0x1894A3B8),
                start = Offset(centerX, size.height * 0.12f),
                end = Offset(centerX, floorY + 8f),
                strokeWidth = 1f
            )

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                // Optimal head-to-toe character framing (~95 wide x ~198 tall in rig units)
                val rigScale = min(size.width / 128f, size.height / 212f).coerceAtLeast(0.35f) * previewZoom
                val basePose = ProceduralRigRenderer.computePose(
                    preset = testAnimation.preset,
                    phase = phase,
                    orientation = orientation
                )
                val posed = basePose.withOffsets(activePoseOffsets, testAnimation.expression, swayDeg = 0f)

                nc.save()
                nc.translate(centerX, size.height * 0.54f + previewOffset.y)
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
                    rigFit = activeRigFit,
                    showJointDebugOverlay = activeShowGuides,
                    leftHandDeg = activeLeftHandDeg,
                    rightHandDeg = activeRightHandDeg,
                    bypassFrontBackArmClamp = if (liveSlices.isEmpty()) {
                        liveRigState?.hasActivePoseTestState?.value
                            ?: (activePoseOffsets.hasCustomOffsets || activeLeftHandDeg != 0f || activeRightHandDeg != 0f)
                    } else {
                        hasPoseTest
                    }
                )
                nc.restore()
            }
        }

        // Isolated top HUD badge (derivedStateOf prevents recomposing LiveRigPreviewPanel during bone drags)
        LivePreviewTopHud(
            isPlaying = isPlaying,
            orientation = orientation,
            testAnimation = testAnimation,
            liveRigState = liveRigState,
            fallbackHasPoseTest = poseTestOffsets.hasCustomOffsets || leftHandTestDeg != 0f || rightHandTestDeg != 0f,
            isFullFocus = isFullFocus,
            onTogglePlay = { isPlaying = !isPlaying },
            onToggleFullFocus = onToggleFullFocus,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(5.dp)
        )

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

@Composable
private fun LivePreviewTopHud(
    isPlaying: Boolean,
    orientation: CharacterOrientation,
    testAnimation: MakerTestAnimation,
    liveRigState: LiveRigPreviewState?,
    fallbackHasPoseTest: Boolean,
    isFullFocus: Boolean,
    onTogglePlay: () -> Unit,
    onToggleFullFocus: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val hasPoseTest = liveRigState?.let {
        it.hasActivePoseTestState.value || it.isPoseTestTabActiveState.value
    } ?: fallbackHasPoseTest
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeAccent = when {
            hasPoseTest -> AmberKeyframe
            isPlaying -> EmeraldLayer
            else -> AmberKeyframe
        }
        Surface(
            onClick = onTogglePlay,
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
}
