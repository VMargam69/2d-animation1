package com.example.engine

import android.graphics.*
import com.example.model.*
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

data class AtlasValidationResult(
    val isValid: Boolean,
    val isExactStandardSize: Boolean,
    val width: Int,
    val height: Int,
    val recommendedResolution: AtlasResolution,
    val message: String
)

/**
 * Pure offline Sprite Atlas validator, normalized (0..1) slicer, clean transparent PNG compositor,
 * and Atlas Editor guide-sheet / chart overlay drawer.
 *
 * IMPORTANT: All bitmap slicing and compositing functions MUST be called on Dispatchers.IO or
 * Dispatchers.Default — never inside Compose DrawScope.
 */
object SpriteAtlasEngine {

    private class OverlayScratch {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            isSubpixelText = true
        }
        val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pivotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pivotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
        }
        val rect = RectF()
        val pillRect = RectF()
        val path = Path()
    }

    private val overlayScratchLocal = ThreadLocal.withInitial { OverlayScratch() }

    fun validateAtlasDimensions(width: Int, height: Int): AtlasValidationResult {
        if (width <= 0 || height <= 0) {
            return AtlasValidationResult(
                isValid = false,
                isExactStandardSize = false,
                width = width,
                height = height,
                recommendedResolution = AtlasResolution.RES_2048,
                message = "Invalid image dimensions (${width}×${height})."
            )
        }
        val aspect = width.toFloat() / height.toFloat()
        val isSquare = abs(aspect - 1f) <= 0.04f
        val exact2k = width == 2048 && height == 2048
        val exact4k = width == 4096 && height == 4096
        val recommended = if (width >= 3072 || height >= 3072) AtlasResolution.RES_4096 else AtlasResolution.RES_2048

        return when {
            exact2k -> AtlasValidationResult(
                isValid = true,
                isExactStandardSize = true,
                width = width,
                height = height,
                recommendedResolution = AtlasResolution.RES_2048,
                message = "Valid 2048×2048 sprite atlas."
            )
            exact4k -> AtlasValidationResult(
                isValid = true,
                isExactStandardSize = true,
                width = width,
                height = height,
                recommendedResolution = AtlasResolution.RES_4096,
                message = "Valid 4096×4096 UHD sprite atlas."
            )
            isSquare && width >= 512 -> AtlasValidationResult(
                isValid = true,
                isExactStandardSize = false,
                width = width,
                height = height,
                recommendedResolution = recommended,
                message = "Loaded ${width}×${height} square sheet (normalized 0..1 slicing active; recommended 2048×2048 or 4096×4096)."
            )
            else -> AtlasValidationResult(
                isValid = false,
                isExactStandardSize = false,
                width = width,
                height = height,
                recommendedResolution = recommended,
                message = "Non-standard ${width}×${height} sheet — expected square 2048×2048 or 4096×4096 PNG. Scaled to fit atlas slots."
            )
        }
    }

    /**
     * Slices a loaded sprite-sheet bitmap into per-slot bitmaps using either the classic 30-slot
     * `official_fc` schema, the 36-slot dual-side `studio_v1` schema, or exact `fcMeta` slot boxes.
     * Completely transparent empty slots are omitted so downstream rendering stays O(1) & memory-light.
     * Call ONLY on Dispatchers.IO / Default.
     */
    fun sliceAtlasIntoParts(
        atlasBitmap: Bitmap,
        slots: List<AtlasPartSlot>? = null,
        schema: AtlasSchemaType = AtlasSchemaType.OFFICIAL_FC_30,
        customBoxes: Map<String, AtlasSlotBox> = emptyMap()
    ): Map<AtlasPartSlot, Bitmap> {
        if (atlasBitmap.isRecycled || atlasBitmap.width < 16 || atlasBitmap.height < 16) {
            return emptyMap()
        }
        val activeSlots = slots ?: AtlasSchemaEngine.slotsForSchema(schema)
        val w = atlasBitmap.width
        val h = atlasBitmap.height
        val result = LinkedHashMap<AtlasPartSlot, Bitmap>(activeSlots.size)
        var rowBuf = IntArray(0)
        for (slot in activeSlots) {
            val box = AtlasSchemaEngine.boxForSlot(slot, schema, customBoxes)
            val sx = (box.u0 * w).roundToInt().coerceIn(0, w - 1)
            val sy = (box.v0 * h).roundToInt().coerceIn(0, h - 1)
            val ex = (box.u1 * w).roundToInt().coerceIn(sx + 1, w)
            val ey = (box.v1 * h).roundToInt().coerceIn(sy + 1, h)
            val sw = (ex - sx).coerceAtLeast(1)
            val sh = (ey - sy).coerceAtLeast(1)
            val need = sw * sh
            if (rowBuf.size < need) {
                rowBuf = IntArray(need)
            }
            atlasBitmap.getPixels(rowBuf, 0, sw, sx, sy, sw, sh)
            var minX = sw
            var minY = sh
            var maxX = -1
            var maxY = -1
            var idx = 0
            for (py in 0 until sh) {
                for (px in 0 until sw) {
                    if ((rowBuf[idx++] ushr 24) > 10) {
                        if (px < minX) minX = px
                        if (px > maxX) maxX = px
                        if (py < minY) minY = py
                        if (py > maxY) maxY = py
                    }
                }
            }
            if (maxX < minX || maxY < minY) continue
            // Keep a tiny 2px anti-aliasing bleed pad clamped cleanly inside the slot rect
            val pad = (min(sw, sh) / 64).coerceIn(1, 3)
            val tx0 = (sx + (minX - pad).coerceAtLeast(0)).coerceIn(0, w - 1)
            val ty0 = (sy + (minY - pad).coerceAtLeast(0)).coerceIn(0, h - 1)
            val tx1 = (sx + (maxX + 1 + pad).coerceAtMost(sw)).coerceIn(tx0 + 1, w)
            val ty1 = (sy + (maxY + 1 + pad).coerceAtMost(sh)).coerceIn(ty0 + 1, h)
            val cropped = runCatching {
                Bitmap.createBitmap(atlasBitmap, tx0, ty0, (tx1 - tx0).coerceAtLeast(1), (ty1 - ty0).coerceAtLeast(1))
            }.getOrNull() ?: continue
            result[slot] = cropped
        }
        return result
    }

    /**
     * Composes a clean, transparent ARGB_8888 PNG sprite atlas (2048×2048 or 4096×4096) with
     * ZERO preview borders, ZERO chart grid lines, ZERO pivot dots, and ZERO reference background.
     * Supports both `official_fc` (30-slot) and `studio_v1` (36-slot dual-side) schemas.
     * Call ONLY on Dispatchers.IO / Default.
     */
    fun composeCleanAtlasBitmap(
        config: SpriteAtlasRigConfig,
        resolutionPx: Int,
        importedSheetBitmap: Bitmap?,
        partBitmapsBySlot: Map<AtlasPartSlot, Bitmap>
    ): Bitmap {
        val targetSize = if (resolutionPx >= 4096) 4096 else 2048
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val sizeF = targetSize.toFloat()
        val schema = config.resolvedSchema
        val activeSlots = AtlasSchemaEngine.slotsForSchema(schema)

        for (slot in activeSlots) {
            val placement = config.placementFor(slot)
            if (!placement.visible) continue

            val box = AtlasSchemaEngine.boxForSlot(slot, schema, config.slotBoxes)
            val slotLeft = box.u0 * sizeF
            val slotTop = box.v0 * sizeF
            val slotRight = box.u1 * sizeF
            val slotBottom = box.v1 * sizeF
            val slotW = slotRight - slotLeft
            val slotH = slotBottom - slotTop

            val individualBmp = partBitmapsBySlot[slot]?.takeIf { !it.isRecycled }
            if (individualBmp != null) {
                drawPlacedPartInSlot(
                    canvas = canvas,
                    bitmap = individualBmp,
                    slotLeft = slotLeft,
                    slotTop = slotTop,
                    slotW = slotW,
                    slotH = slotH,
                    placement = placement,
                    paint = paint
                )
            } else if (importedSheetBitmap != null && !importedSheetBitmap.isRecycled) {
                val srcRect = Rect(
                    (box.u0 * importedSheetBitmap.width).roundToInt().coerceIn(0, importedSheetBitmap.width - 1),
                    (box.v0 * importedSheetBitmap.height).roundToInt().coerceIn(0, importedSheetBitmap.height - 1),
                    (box.u1 * importedSheetBitmap.width).roundToInt().coerceIn(1, importedSheetBitmap.width),
                    (box.v1 * importedSheetBitmap.height).roundToInt().coerceIn(1, importedSheetBitmap.height)
                )
                if (srcRect.width() > 0 && srcRect.height() > 0) {
                    canvas.save()
                    canvas.clipRect(slotLeft, slotTop, slotRight, slotBottom)
                    val cx = slotLeft + slotW * 0.5f + placement.offsetX * slotW
                    val cy = slotTop + slotH * 0.5f + placement.offsetY * slotH
                    canvas.translate(cx, cy)
                    canvas.rotate(placement.rotationDeg)
                    val s = placement.scale.coerceIn(0.2f, 3.0f)
                    canvas.scale(s, s)
                    val dst = RectF(-slotW * 0.5f, -slotH * 0.5f, slotW * 0.5f, slotH * 0.5f)
                    canvas.drawBitmap(importedSheetBitmap, srcRect, dst, paint)
                    canvas.restore()
                }
            }
        }
        return out
    }

    /**
     * Draws a single part bitmap inside its assigned slot with aspect-fit + user drag/scale/rotation,
     * clipped cleanly so adjacent slots can never bleed into each other.
     */
    fun drawPlacedPartInSlot(
        canvas: Canvas,
        bitmap: Bitmap,
        slotLeft: Float,
        slotTop: Float,
        slotW: Float,
        slotH: Float,
        placement: AtlasPartPlacement,
        paint: Paint
    ) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        canvas.save()
        canvas.clipRect(slotLeft, slotTop, slotLeft + slotW, slotTop + slotH)
        val cx = slotLeft + slotW * 0.5f + placement.offsetX * slotW
        val cy = slotTop + slotH * 0.5f + placement.offsetY * slotH
        canvas.translate(cx, cy)
        canvas.rotate(placement.rotationDeg)
        val userScale = placement.scale.coerceIn(0.2f, 3.0f)
        canvas.scale(userScale, userScale)

        val padW = slotW * 0.90f
        val padH = slotH * 0.90f
        val fit = min(padW / bitmap.width.toFloat(), padH / bitmap.height.toFloat())
        val dw = bitmap.width * fit
        val dh = bitmap.height * fit
        canvas.drawBitmap(bitmap, null, RectF(-dw * 0.5f, -dh * 0.5f, dw * 0.5f, dh * 0.5f), paint)
        canvas.restore()
    }

    /**
     * Human-readable compact atlas slot names for crisp on-sheet display.
     * Narrow limb slots use a newline split so text remains large and legible even in split-screen mode.
     */
    fun atlasDisplayName(slot: AtlasPartSlot): String = when (slot) {
        AtlasPartSlot.HEAD -> "Head"
        AtlasPartSlot.HAIR_FRONT -> "Hair Front"
        AtlasPartSlot.HAIR_BACK -> "Hair Back"
        AtlasPartSlot.CHEST_BODY -> "Torso / Body"
        AtlasPartSlot.EYE_WHITE -> "Eye White"
        AtlasPartSlot.EYEBALL -> "Pupil"
        AtlasPartSlot.EYELID -> "Eyelid"
        AtlasPartSlot.BROW_IDLE -> "Brow Idle"
        AtlasPartSlot.BROW_HAPPY -> "Brow Happy"
        AtlasPartSlot.BROW_ANGRY -> "Brow Angry"
        AtlasPartSlot.BROW_SCARED -> "Brow Fear"
        AtlasPartSlot.LIP_IDLE -> "Mouth Idle"
        AtlasPartSlot.LIP_HAPPY -> "Smile"
        AtlasPartSlot.LIP_SCARED -> "Mouth Fear"
        AtlasPartSlot.LIP_ANGRY -> "Mouth Angry"
        AtlasPartSlot.LIP_SHOCKED -> "Mouth O"
        AtlasPartSlot.ACCESSORY -> "Accessory"
        AtlasPartSlot.L_UPPER_ARM -> "L Upper\nArm"
        AtlasPartSlot.L_LOWER_ARM -> "L Lower\nArm"
        AtlasPartSlot.R_UPPER_ARM -> "R Upper\nArm"
        AtlasPartSlot.R_LOWER_ARM -> "R Lower\nArm"
        AtlasPartSlot.L_UPPER_LEG -> "L Upper\nLeg"
        AtlasPartSlot.L_LOWER_LEG -> "L Lower\nLeg"
        AtlasPartSlot.R_UPPER_LEG -> "R Upper\nLeg"
        AtlasPartSlot.R_LOWER_LEG -> "R Lower\nLeg"
        AtlasPartSlot.HAND_OPEN -> "Open Hand"
        AtlasPartSlot.HAND_FIST -> "Fist Hand"
        AtlasPartSlot.HAND_POINT -> "Point Hand"
        AtlasPartSlot.PROP_HAND_L -> "L Prop Hand"
        AtlasPartSlot.PROP_HAND_R -> "R Prop Hand"
        AtlasPartSlot.NECK -> "Neck"
        AtlasPartSlot.EAR -> "Ear"
        AtlasPartSlot.ACCESSORY_BODY -> "Body Acc"
        AtlasPartSlot.R_FOOT -> "R Shoe"
        AtlasPartSlot.L_FOOT -> "L Shoe"
        AtlasPartSlot.L_HAND_OPEN -> "L Open Hand"
    }

    /**
     * Draws sculpted anatomical BG reference silhouettes inside each slot so artists can align
     * heads, hair, facial expressions, tapered limbs, hands, and shoes accurately inside the Atlas Editor.
     */
    fun drawReferenceGuideSheet(
        canvas: Canvas,
        width: Float,
        height: Float,
        pose: AtlasPoseTemplate,
        schema: AtlasSchemaType = AtlasSchemaType.OFFICIAL_FC_30
    ) {
        val scratch = overlayScratchLocal.get()!!
        val fill = scratch.fill
        val stroke = scratch.stroke
        val rect = scratch.rect
        val p = scratch.path
        val minDim = min(width, height).coerceAtLeast(1f)
        val baseStrokeW = (minDim * 0.0024f).coerceAtLeast(1.3f)
        stroke.strokeWidth = baseStrokeW

        val skinFill = 0x56DFAA84
        val skinStroke = 0xCCE5B28C.toInt()
        val suitFill = 0x60D9B25B
        val suitStroke = 0xCCF0CC72.toInt()
        val hairFill = 0x721B2131
        val hairStroke = 0xCC94A3B8.toInt()
        val accentFill = 0x5AB86B56
        val accentStroke = 0xCCD8907C.toInt()
        val legFill = 0x62456487
        val legStroke = 0xCC85A8CE.toInt()
        val handFill = 0x56DFAA84
        val handStroke = 0xCCE5B28C.toInt()
        val shoeFill = 0x66665145
        val shoeStroke = 0xCCA89588.toInt()

        val xBias = when (pose) {
            AtlasPoseTemplate.FRONT -> 0f
            AtlasPoseTemplate.THREE_QUARTER_FRONT -> 0.09f
            AtlasPoseTemplate.SIDE -> 0.16f
            AtlasPoseTemplate.THREE_QUARTER_BACK -> -0.09f
            AtlasPoseTemplate.BACK -> 0f
        }
        val isBackPose = pose == AtlasPoseTemplate.BACK || pose == AtlasPoseTemplate.THREE_QUARTER_BACK
        val isSidePose = pose == AtlasPoseTemplate.SIDE

        for (slot in AtlasSchemaEngine.slotsForSchema(schema)) {
            val box = AtlasSchemaEngine.boxForSlot(slot, schema)
            val l = box.u0 * width
            val t = box.v0 * height
            val r = box.u1 * width
            val b = box.v1 * height
            val sw = r - l
            val sh = b - t
            // Reserve top header band so slot label never overlaps silhouette
            val headerReserve = (sh * 0.16f).coerceIn(minDim * 0.018f, minDim * 0.036f)
            val artTop = t + headerReserve
            val artH = (sh - headerReserve).coerceAtLeast(8f)
            val cx = l + sw * 0.5f
            val cy = artTop + artH * 0.52f

            stroke.strokeWidth = baseStrokeW
            when (slot) {
                AtlasPartSlot.HEAD -> {
                    val rad = min(sw, artH) * 0.38f
                    p.reset()
                    if (isSidePose) {
                        p.moveTo(cx - rad * 0.78f, cy - rad * 0.15f)
                        p.cubicTo(cx - rad * 0.85f, cy - rad * 1.05f, cx + rad * 0.82f, cy - rad * 1.05f, cx + rad * 0.84f, cy - rad * 0.15f)
                        p.lineTo(cx + rad * 1.02f, cy + rad * 0.12f) // nose
                        p.lineTo(cx + rad * 0.84f, cy + rad * 0.25f)
                        p.quadTo(cx + rad * 0.82f, cy + rad * 0.84f, cx + rad * 0.42f, cy + rad * 0.96f)
                        p.quadTo(cx - rad * 0.40f, cy + rad * 0.98f, cx - rad * 0.72f, cy + rad * 0.44f)
                        p.close()
                    } else {
                        p.moveTo(cx - rad * 0.88f, cy - rad * 0.16f)
                        p.cubicTo(cx - rad * 0.92f, cy - rad * 1.05f, cx + rad * 0.92f, cy - rad * 1.05f, cx + rad * 0.88f, cy - rad * 0.16f)
                        p.cubicTo(cx + rad * 0.84f, cy + rad * 0.44f, cx + rad * 0.56f, cy + rad * 0.86f, cx + sw * xBias * 0.25f, cy + rad * 0.98f)
                        p.cubicTo(cx - rad * 0.56f, cy + rad * 0.86f, cx - rad * 0.84f, cy + rad * 0.44f, cx - rad * 0.88f, cy - rad * 0.16f)
                        p.close()
                    }
                    fill.color = if (isBackPose) hairFill else skinFill
                    stroke.color = if (isBackPose) hairStroke else skinStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    if (!isSidePose) {
                        // Ears
                        rect.set(cx - rad * 1.04f, cy - rad * 0.18f, cx - rad * 0.80f, cy + rad * 0.30f)
                        canvas.drawOval(rect, fill)
                        canvas.drawOval(rect, stroke)
                        rect.set(cx + rad * 0.80f, cy - rad * 0.18f, cx + rad * 1.04f, cy + rad * 0.30f)
                        canvas.drawOval(rect, fill)
                        canvas.drawOval(rect, stroke)
                    }
                    if (!isBackPose) {
                        stroke.color = 0x5ACBD5E1
                        stroke.strokeWidth = baseStrokeW * 0.75f
                        val fx = cx + sw * xBias
                        canvas.drawLine(fx, cy - rad * 0.86f, fx, cy + rad * 0.88f, stroke)
                        canvas.drawLine(cx - rad * 0.76f, cy + rad * 0.04f, cx + rad * 0.76f, cy + rad * 0.04f, stroke)
                    }
                }
                AtlasPartSlot.NECK -> {
                    p.reset()
                    p.moveTo(cx - sw * 0.22f, artTop + artH * 0.10f)
                    p.lineTo(cx + sw * 0.22f, artTop + artH * 0.10f)
                    p.quadTo(cx + sw * 0.28f, cy + artH * 0.12f, cx + sw * 0.36f, b - artH * 0.12f)
                    p.quadTo(cx, b - artH * 0.02f, cx - sw * 0.36f, b - artH * 0.12f)
                    p.quadTo(cx - sw * 0.28f, cy + artH * 0.12f, cx - sw * 0.22f, artTop + artH * 0.10f)
                    p.close()
                    fill.color = skinFill
                    stroke.color = skinStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.EAR -> {
                    val rad = min(sw, artH) * 0.34f
                    rect.set(cx - rad * 0.72f, cy - rad, cx + rad * 0.72f, cy + rad)
                    fill.color = skinFill
                    stroke.color = skinStroke
                    canvas.drawOval(rect, fill)
                    canvas.drawOval(rect, stroke)
                    rect.set(cx - rad * 0.38f, cy - rad * 0.55f, cx + rad * 0.32f, cy + rad * 0.45f)
                    canvas.drawArc(rect, 110f, 200f, false, stroke)
                }
                AtlasPartSlot.HAIR_FRONT -> {
                    val rad = min(sw, artH) * 0.39f
                    p.reset()
                    p.moveTo(cx - rad * 0.96f, cy + rad * 0.24f)
                    p.cubicTo(cx - rad * 1.04f, cy - rad * 0.96f, cx + rad * 1.04f, cy - rad * 0.96f, cx + rad * 0.96f, cy + rad * 0.24f)
                    // Natural asymmetric side-part sweep matching calibrated 2D reference hair
                    p.cubicTo(cx + rad * 0.72f, cy - rad * 0.16f, cx + rad * 0.22f, cy - rad * 0.30f, cx - rad * 0.22f, cy - rad * 0.14f)
                    p.cubicTo(cx - rad * 0.44f, cy - rad * 0.04f, cx - rad * 0.74f, cy - rad * 0.08f, cx - rad * 0.96f, cy + rad * 0.24f)
                    p.close()
                    fill.color = hairFill
                    stroke.color = hairStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.HAIR_BACK -> {
                    val rad = min(sw, artH) * 0.40f
                    p.reset()
                    p.moveTo(cx - rad * 0.90f, cy - rad * 0.18f)
                    p.cubicTo(cx - rad * 1.02f, cy - rad * 1.02f, cx + rad * 1.02f, cy - rad * 1.02f, cx + rad * 0.90f, cy - rad * 0.18f)
                    p.cubicTo(cx + rad * 1.05f, cy + rad * 0.38f, cx + rad * 0.92f, cy + rad * 0.86f, cx + rad * 0.64f, cy + rad * 0.94f)
                    p.lineTo(cx + rad * 0.38f, cy + rad * 0.72f)
                    p.quadTo(cx, cy + rad * 0.96f, cx - rad * 0.38f, cy + rad * 0.72f)
                    p.lineTo(cx - rad * 0.64f, cy + rad * 0.94f)
                    p.cubicTo(cx - rad * 0.92f, cy + rad * 0.86f, cx - rad * 1.05f, cy + rad * 0.38f, cx - rad * 0.90f, cy - rad * 0.18f)
                    p.close()
                    fill.color = hairFill
                    stroke.color = hairStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.CHEST_BODY -> {
                    val halfShoulder = if (isSidePose) sw * 0.21f else sw * 0.33f
                    val halfWaist = if (isSidePose) sw * 0.18f else sw * 0.26f
                    val halfHem = if (isSidePose) sw * 0.21f else sw * 0.30f
                    val topY = artTop + artH * 0.09f
                    val waistY = artTop + artH * 0.58f
                    val botY = b - artH * 0.08f
                    p.reset()
                    p.moveTo(cx - sw * 0.11f, topY)
                    p.quadTo(cx, topY + artH * 0.07f, cx + sw * 0.11f, topY)
                    p.quadTo(cx + halfShoulder * 0.92f, topY + artH * 0.06f, cx + halfShoulder, topY + artH * 0.20f)
                    p.lineTo(cx + halfWaist, waistY)
                    p.lineTo(cx + halfHem, botY - artH * 0.04f)
                    p.quadTo(cx, botY + artH * 0.02f, cx - halfHem, botY - artH * 0.04f)
                    p.lineTo(cx - halfWaist, waistY)
                    p.lineTo(cx - halfShoulder, topY + artH * 0.20f)
                    p.quadTo(cx - halfShoulder * 0.92f, topY + artH * 0.06f, cx - sw * 0.11f, topY)
                    p.close()
                    fill.color = suitFill
                    stroke.color = suitStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    // Mandarin collar V-notch, subtle kurta placket & side hem slits
                    stroke.color = 0x80F4D788.toInt()
                    stroke.strokeWidth = baseStrokeW * 0.85f
                    if (!isBackPose) {
                        val placketX = cx + sw * xBias * 0.55f
                        canvas.drawLine(placketX, topY + artH * 0.07f, placketX, topY + artH * 0.44f, stroke)
                    }
                    // Side kurta slits near hem
                    canvas.drawLine(cx - halfHem * 0.94f, botY - artH * 0.20f, cx - halfHem * 0.96f, botY - artH * 0.04f, stroke)
                    canvas.drawLine(cx + halfHem * 0.94f, botY - artH * 0.20f, cx + halfHem * 0.96f, botY - artH * 0.04f, stroke)
                }
                AtlasPartSlot.EYE_WHITE -> {
                    val rx = sw * 0.34f
                    val ry = artH * 0.24f
                    p.reset()
                    p.moveTo(cx - rx, cy)
                    p.quadTo(cx, cy - ry * 1.40f, cx + rx, cy)
                    p.quadTo(cx, cy + ry * 1.10f, cx - rx, cy)
                    p.close()
                    fill.color = 0x66F8FAFC
                    stroke.color = 0xCCCBD5E1.toInt()
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.EYEBALL -> {
                    val rad = min(sw, artH) * 0.30f
                    fill.color = 0x8C5C4033.toInt()
                    stroke.color = 0xCCA1816E.toInt()
                    canvas.drawCircle(cx, cy, rad, fill)
                    canvas.drawCircle(cx, cy, rad, stroke)
                    fill.color = 0xD8141720.toInt()
                    canvas.drawCircle(cx, cy, rad * 0.50f, fill)
                    fill.color = 0xE6FFFFFF.toInt()
                    canvas.drawCircle(cx - rad * 0.28f, cy - rad * 0.28f, rad * 0.20f, fill)
                }
                AtlasPartSlot.EYELID -> {
                    val rx = sw * 0.34f
                    val ry = artH * 0.26f
                    stroke.color = 0xCCE2E8F0.toInt()
                    stroke.strokeWidth = baseStrokeW * 1.55f
                    rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
                    canvas.drawArc(rect, 195f, 150f, false, stroke)
                    stroke.color = skinStroke
                    stroke.strokeWidth = baseStrokeW * 0.8f
                    rect.set(cx - rx * 0.8f, cy - ry * 1.35f, cx + rx * 0.8f, cy + ry * 0.65f)
                    canvas.drawArc(rect, 205f, 130f, false, stroke)
                }
                AtlasPartSlot.BROW_IDLE, AtlasPartSlot.BROW_HAPPY, AtlasPartSlot.BROW_ANGRY, AtlasPartSlot.BROW_SCARED -> {
                    val rx = sw * 0.33f
                    val ry = artH * 0.22f
                    stroke.color = ProceduralRigRenderer.parseColorSafe(slot.guideColorHex, 0xFFFBBF24.toInt())
                    stroke.strokeWidth = baseStrokeW * 1.7f
                    p.reset()
                    when (slot) {
                        AtlasPartSlot.BROW_HAPPY -> {
                            p.moveTo(cx - rx, cy + ry * 0.4f)
                            p.quadTo(cx, cy - ry * 1.1f, cx + rx, cy + ry * 0.4f)
                        }
                        AtlasPartSlot.BROW_ANGRY -> {
                            p.moveTo(cx - rx, cy - ry * 0.6f)
                            p.lineTo(cx + rx, cy + ry * 0.8f)
                        }
                        AtlasPartSlot.BROW_SCARED -> {
                            p.moveTo(cx - rx, cy + ry * 0.7f)
                            p.quadTo(cx, cy - ry * 0.3f, cx + rx, cy - ry * 0.7f)
                        }
                        else -> {
                            p.moveTo(cx - rx, cy + ry * 0.1f)
                            p.quadTo(cx, cy - ry * 0.45f, cx + rx, cy + ry * 0.1f)
                        }
                    }
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.LIP_IDLE, AtlasPartSlot.LIP_HAPPY, AtlasPartSlot.LIP_SCARED,
                AtlasPartSlot.LIP_ANGRY, AtlasPartSlot.LIP_SHOCKED -> {
                    val rx = sw * 0.30f
                    val ry = artH * 0.28f
                    fill.color = accentFill
                    stroke.color = accentStroke
                    stroke.strokeWidth = baseStrokeW * 1.25f
                    p.reset()
                    when (slot) {
                        AtlasPartSlot.LIP_HAPPY -> {
                            // Wide laughing D-smile
                            p.moveTo(cx - rx, cy - ry * 0.35f)
                            p.quadTo(cx, cy - ry * 0.10f, cx + rx, cy - ry * 0.35f)
                            p.quadTo(cx, cy + ry * 1.45f, cx - rx, cy - ry * 0.35f)
                            p.close()
                            canvas.drawPath(p, fill)
                            canvas.drawPath(p, stroke)
                        }
                        AtlasPartSlot.LIP_SHOCKED -> {
                            rect.set(cx - rx * 0.56f, cy - ry * 0.95f, cx + rx * 0.56f, cy + ry * 0.95f)
                            canvas.drawOval(rect, fill)
                            canvas.drawOval(rect, stroke)
                        }
                        AtlasPartSlot.LIP_ANGRY -> {
                            p.moveTo(cx - rx * 0.9f, cy + ry * 0.45f)
                            p.quadTo(cx, cy - ry * 0.95f, cx + rx * 0.9f, cy + ry * 0.45f)
                            p.quadTo(cx, cy + ry * 0.15f, cx - rx * 0.9f, cy + ry * 0.45f)
                            p.close()
                            canvas.drawPath(p, fill)
                            canvas.drawPath(p, stroke)
                        }
                        AtlasPartSlot.LIP_SCARED -> {
                            p.moveTo(cx - rx * 0.85f, cy + ry * 0.3f)
                            p.cubicTo(cx - rx * 0.3f, cy - ry * 0.6f, cx + rx * 0.3f, cy + ry * 0.6f, cx + rx * 0.85f, cy - ry * 0.1f)
                            canvas.drawPath(p, stroke)
                        }
                        else -> {
                            p.moveTo(cx - rx * 0.82f, cy - ry * 0.15f)
                            p.quadTo(cx, cy + ry * 0.85f, cx + rx * 0.82f, cy - ry * 0.15f)
                            canvas.drawPath(p, stroke)
                        }
                    }
                }
                AtlasPartSlot.ACCESSORY -> {
                    // Stylized glasses silhouette
                    val lensW = sw * 0.24f
                    val lensH = artH * 0.30f
                    fill.color = 0x3EFACC15
                    stroke.color = 0xB8FDE047.toInt()
                    rect.set(cx - lensW * 1.45f, cy - lensH, cx - lensW * 0.22f, cy + lensH)
                    canvas.drawRoundRect(rect, lensH * 0.45f, lensH * 0.45f, fill)
                    canvas.drawRoundRect(rect, lensH * 0.45f, lensH * 0.45f, stroke)
                    rect.set(cx + lensW * 0.22f, cy - lensH, cx + lensW * 1.45f, cy + lensH)
                    canvas.drawRoundRect(rect, lensH * 0.45f, lensH * 0.45f, fill)
                    canvas.drawRoundRect(rect, lensH * 0.45f, lensH * 0.45f, stroke)
                    canvas.drawLine(cx - lensW * 0.22f, cy, cx + lensW * 0.22f, cy, stroke)
                }
                AtlasPartSlot.ACCESSORY_BODY -> {
                    // Flowing scarf / collar silhouette
                    p.reset()
                    p.moveTo(cx - sw * 0.34f, cy - artH * 0.22f)
                    p.quadTo(cx, cy + artH * 0.08f, cx + sw * 0.34f, cy - artH * 0.22f)
                    p.lineTo(cx + sw * 0.30f, cy + artH * 0.28f)
                    p.quadTo(cx, cy + artH * 0.42f, cx - sw * 0.30f, cy + artH * 0.28f)
                    p.close()
                    fill.color = 0x3EFBBF24
                    stroke.color = 0xB8FCD34D.toInt()
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.L_UPPER_ARM, AtlasPartSlot.L_LOWER_ARM,
                AtlasPartSlot.R_UPPER_ARM, AtlasPartSlot.R_LOWER_ARM -> {
                    val isUpper = slot.name.contains("UPPER")
                    val topHalf = sw * (if (isUpper) 0.28f else 0.23f)
                    val botHalf = sw * (if (isUpper) 0.20f else 0.16f)
                    val topY = artTop + artH * 0.12f
                    val botY = b - artH * 0.10f
                    p.reset()
                    p.moveTo(cx - topHalf, topY + topHalf * 0.5f)
                    p.cubicTo(cx - topHalf, topY - topHalf * 0.45f, cx + topHalf, topY - topHalf * 0.45f, cx + topHalf, topY + topHalf * 0.5f)
                    p.lineTo(cx + botHalf, botY - botHalf * 0.4f)
                    p.cubicTo(cx + botHalf, botY + botHalf * 0.55f, cx - botHalf, botY + botHalf * 0.55f, cx - botHalf, botY - botHalf * 0.4f)
                    p.close()
                    fill.color = skinFill
                    stroke.color = skinStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    if (isUpper) {
                        val cuffY = topY + (botY - topY) * 0.62f
                        val cuffHalf = topHalf * 0.88f
                        p.reset()
                        p.moveTo(cx - topHalf * 1.06f, topY + topHalf * 0.45f)
                        p.cubicTo(cx - topHalf * 1.02f, topY - topHalf * 0.38f, cx + topHalf * 1.02f, topY - topHalf * 0.38f, cx + topHalf * 1.06f, topY + topHalf * 0.45f)
                        p.lineTo(cx + cuffHalf * 1.08f, cuffY)
                        p.quadTo(cx, cuffY + artH * 0.04f, cx - cuffHalf * 1.08f, cuffY)
                        p.close()
                        fill.color = suitFill
                        stroke.color = suitStroke
                        canvas.drawPath(p, fill)
                        canvas.drawPath(p, stroke)
                    }
                }
                AtlasPartSlot.L_UPPER_LEG, AtlasPartSlot.L_LOWER_LEG,
                AtlasPartSlot.R_UPPER_LEG, AtlasPartSlot.R_LOWER_LEG -> {
                    val isUpper = slot.name.contains("UPPER")
                    val topHalf = sw * (if (isUpper) 0.31f else 0.26f)
                    val botHalf = sw * (if (isUpper) 0.23f else 0.18f)
                    val topY = artTop + artH * 0.10f
                    val botY = b - artH * 0.10f
                    p.reset()
                    p.moveTo(cx - topHalf, topY + topHalf * 0.45f)
                    p.cubicTo(cx - topHalf, topY - topHalf * 0.4f, cx + topHalf, topY - topHalf * 0.4f, cx + topHalf, topY + topHalf * 0.45f)
                    p.cubicTo(cx + topHalf * 1.04f, cy, cx + botHalf * 1.08f, botY - artH * 0.22f, cx + botHalf, botY - botHalf * 0.4f)
                    p.cubicTo(cx + botHalf, botY + botHalf * 0.55f, cx - botHalf, botY + botHalf * 0.55f, cx - botHalf, botY - botHalf * 0.4f)
                    p.cubicTo(cx - botHalf * 1.08f, botY - artH * 0.22f, cx - topHalf * 1.04f, cy, cx - topHalf, topY + topHalf * 0.45f)
                    p.close()
                    fill.color = legFill
                    stroke.color = legStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.R_FOOT, AtlasPartSlot.L_FOOT -> {
                    val rw = sw * 0.37f
                    val rh = artH * 0.22f
                    p.reset()
                    p.moveTo(cx - rw * 0.68f, cy - rh)
                    p.lineTo(cx + rw * 0.08f, cy - rh)
                    p.cubicTo(cx + rw * 0.44f, cy - rh * 0.15f, cx + rw * 0.94f, cy + rh * 0.10f, cx + rw, cy + rh * 0.62f)
                    p.quadTo(cx + rw * 0.96f, cy + rh, cx + rw * 0.62f, cy + rh)
                    p.lineTo(cx - rw * 0.72f, cy + rh)
                    p.quadTo(cx - rw * 0.92f, cy + rh * 0.88f, cx - rw * 0.88f, cy + rh * 0.12f)
                    p.close()
                    fill.color = shoeFill
                    stroke.color = shoeStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    stroke.color = 0xCCE2E8F0.toInt()
                    canvas.drawLine(cx - rw * 0.72f, cy + rh * 0.78f, cx + rw * 0.84f, cy + rh * 0.78f, stroke)
                }
                AtlasPartSlot.HAND_OPEN, AtlasPartSlot.L_HAND_OPEN -> {
                    val rH = min(sw, artH) * 0.37f
                    p.reset()
                    p.moveTo(cx - rH * 0.40f, cy - rH * 0.82f)
                    p.lineTo(cx + rH * 0.40f, cy - rH * 0.82f)
                    // Angled thumb
                    p.lineTo(cx + rH * 0.76f, cy - rH * 0.38f)
                    p.lineTo(cx + rH * 0.96f, cy + rH * 0.06f)
                    p.quadTo(cx + rH * 0.84f, cy + rH * 0.22f, cx + rH * 0.64f, cy + rH * 0.10f)
                    p.lineTo(cx + rH * 0.46f, cy - rH * 0.14f)
                    // 4 articulated fingers (index, middle, ring, pinky)
                    p.lineTo(cx + rH * 0.50f, cy + rH * 0.78f)
                    p.quadTo(cx + rH * 0.36f, cy + rH * 0.90f, cx + rH * 0.24f, cy + rH * 0.74f)
                    p.lineTo(cx + rH * 0.20f, cy + rH * 0.18f)
                    p.lineTo(cx + rH * 0.14f, cy + rH * 0.94f)
                    p.quadTo(cx, cy + rH * 1.04f, cx - rH * 0.12f, cy + rH * 0.92f)
                    p.lineTo(cx - rH * 0.12f, cy + rH * 0.18f)
                    p.lineTo(cx - rH * 0.22f, cy + rH * 0.82f)
                    p.quadTo(cx - rH * 0.36f, cy + rH * 0.92f, cx - rH * 0.46f, cy + rH * 0.76f)
                    p.lineTo(cx - rH * 0.42f, cy + rH * 0.18f)
                    p.lineTo(cx - rH * 0.56f, cy + rH * 0.60f)
                    p.quadTo(cx - rH * 0.72f, cy + rH * 0.64f, cx - rH * 0.74f, cy + rH * 0.46f)
                    p.lineTo(cx - rH * 0.60f, cy - rH * 0.22f)
                    p.close()
                    fill.color = handFill
                    stroke.color = handStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.HAND_FIST -> {
                    val rH = min(sw, artH) * 0.34f
                    p.reset()
                    p.moveTo(cx - rH * 0.62f, cy - rH * 0.65f)
                    p.lineTo(cx + rH * 0.65f, cy - rH * 0.65f)
                    p.quadTo(cx + rH * 0.96f, cy - rH * 0.05f, cx + rH * 0.74f, cy + rH * 0.68f)
                    p.quadTo(cx, cy + rH * 0.96f, cx - rH * 0.72f, cy + rH * 0.68f)
                    p.quadTo(cx - rH * 0.94f, cy + rH * 0.05f, cx - rH * 0.62f, cy - rH * 0.65f)
                    p.close()
                    fill.color = handFill
                    stroke.color = handStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    // Knuckle fold line
                    canvas.drawLine(cx - rH * 0.48f, cy + rH * 0.20f, cx + rH * 0.52f, cy + rH * 0.20f, stroke)
                }
                AtlasPartSlot.HAND_POINT -> {
                    val rH = min(sw, artH) * 0.36f
                    p.reset()
                    p.moveTo(cx - rH * 0.50f, cy - rH * 0.75f)
                    p.lineTo(cx + rH * 0.52f, cy - rH * 0.75f)
                    p.lineTo(cx + rH * 0.78f, cy - rH * 0.08f)
                    p.lineTo(cx + rH * 0.30f, cy + rH * 0.14f)
                    p.lineTo(cx + rH * 0.24f, cy + rH * 0.96f)
                    p.quadTo(cx, cy + rH * 1.08f, cx - rH * 0.20f, cy + rH * 0.92f)
                    p.lineTo(cx - rH * 0.22f, cy + rH * 0.22f)
                    p.quadTo(cx - rH * 0.84f, cy + rH * 0.16f, cx - rH * 0.78f, cy - rH * 0.24f)
                    p.close()
                    fill.color = handFill
                    stroke.color = handStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                }
                AtlasPartSlot.PROP_HAND_L, AtlasPartSlot.PROP_HAND_R -> {
                    val rH = min(sw, artH) * 0.35f
                    p.reset()
                    p.moveTo(cx - rH * 0.58f, cy - rH * 0.72f)
                    p.lineTo(cx + rH * 0.58f, cy - rH * 0.72f)
                    p.quadTo(cx + rH * 0.95f, cy, cx + rH * 0.62f, cy + rH * 0.72f)
                    p.quadTo(cx, cy + rH * 0.92f, cx - rH * 0.62f, cy + rH * 0.72f)
                    p.quadTo(cx - rH * 0.95f, cy, cx - rH * 0.58f, cy - rH * 0.72f)
                    p.close()
                    fill.color = handFill
                    stroke.color = handStroke
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, stroke)
                    // Prop grip socket ring
                    canvas.drawCircle(cx, cy + rH * 0.10f, rH * 0.32f, stroke)
                }
            }
        }
    }

    /**
     * Draws color-coded slot boxes, high-contrast auto-fitted readable body part name headers,
     * selected-slot focus brackets, and joint/pivot alignment crosshairs when Chart is ON.
     * Zero per-frame Paint, Typeface, Path, or RectF allocations.
     */
    fun drawAtlasChartOverlay(
        canvas: Canvas,
        width: Float,
        height: Float,
        selectedSlot: AtlasPartSlot?,
        loadedSlots: Set<AtlasPartSlot> = emptySet(),
        schema: AtlasSchemaType = AtlasSchemaType.OFFICIAL_FC_30,
        customBoxes: Map<String, AtlasSlotBox> = emptyMap()
    ) {
        val minDim = min(width, height).coerceAtLeast(1f)
        val scratch = overlayScratchLocal.get()!!
        val borderPaint = scratch.stroke
        val fillPaint = scratch.fill
        val badgePaint = scratch.badgeFill
        val textPaint = scratch.text
        val pivotPaint = scratch.pivotFill
        val pivotRing = scratch.pivotRing
        val rect = scratch.rect
        val pillRect = scratch.pillRect

        pivotRing.strokeWidth = (minDim * 0.0020f).coerceAtLeast(1.1f)
        val dotR = (minDim * 0.0052f).coerceIn(3.0f, 6.8f)
        val cross = dotR * 1.85f
        val selBorderW = (minDim * 0.0044f).coerceAtLeast(2.6f)
        val normBorderW = (minDim * 0.0018f).coerceAtLeast(1.0f)
        val cornerR = (minDim * 0.0055f).coerceIn(3f, 8f)
        val hasSelection = selectedSlot != null

        for (slot in AtlasSchemaEngine.slotsForSchema(schema)) {
            val isSelected = slot == selectedSlot
            val isLoaded = slot in loadedSlots
            val color = ProceduralRigRenderer.parseColorSafe(slot.guideColorHex, 0xFF38BDF8.toInt())
            val box = AtlasSchemaEngine.boxForSlot(slot, schema, customBoxes)
            rect.set(box.u0 * width, box.v0 * height, box.u1 * width, box.v1 * height)
            val sw = rect.width()
            val sh = rect.height()

            val rC = Color.red(color)
            val gC = Color.green(color)
            val bC = Color.blue(color)

            // Subtle slot tint (dims unselected slightly so the active slot pops cleanly)
            val fillAlpha = when {
                isSelected -> 46
                isLoaded -> 16
                hasSelection -> 14
                else -> 22
            }
            fillPaint.color = Color.argb(fillAlpha, rC, gC, bC)
            canvas.drawRoundRect(rect, cornerR, cornerR, fillPaint)

            // Slot border
            borderPaint.color = when {
                isSelected -> 0xFF38BDF8.toInt()
                hasSelection -> Color.argb(145, rC, gC, bC)
                else -> Color.argb(200, rC, gC, bC)
            }
            borderPaint.strokeWidth = if (isSelected) selBorderW else normBorderW
            canvas.drawRoundRect(rect, cornerR, cornerR, borderPaint)

            // High-Contrast Top Label Header Strip (auto-sized & 2-line aware for narrow limb slots!)
            val displayLabel = atlasDisplayName(slot)
            val lines = if (displayLabel.contains('\n')) displayLabel.split('\n') else listOf(displayLabel)
            val padX = (sw * 0.06f).coerceIn(3.5f, 8f)
            val availTextW = (sw - padX * 2f - 4f).coerceAtLeast(12f)
            val baseSize = (minDim * (if (lines.size > 1) 0.0185f else 0.0205f)).coerceIn(11f, 26f)
            var fittedSize = baseSize
            textPaint.textSize = fittedSize
            var maxLineW = 0f
            for (line in lines) {
                val lw = textPaint.measureText(line)
                if (lw > maxLineW) maxLineW = lw
            }
            if (maxLineW > availTextW && maxLineW > 0.1f) {
                fittedSize = (fittedSize * (availTextW / maxLineW)).coerceIn(8.5f, baseSize)
                textPaint.textSize = fittedSize
            }
            val lineStep = fittedSize * 1.12f
            val headerH = (lines.size * lineStep + fittedSize * 0.42f).coerceAtMost(sh * 0.42f)

            pillRect.set(rect.left + 1f, rect.top + 1f, rect.right - 1f, rect.top + headerH)
            badgePaint.color = if (isSelected) 0xF238BDF8.toInt() else 0xDC0A101B.toInt()
            canvas.drawRoundRect(pillRect, cornerR * 0.8f, cornerR * 0.8f, badgePaint)

            // Crisp left category color bar inside header strip (when not selected)
            if (!isSelected) {
                badgePaint.color = color
                canvas.drawRect(rect.left + 1.5f, rect.top + 2.5f, rect.left + 4.5f, rect.top + headerH - 2f, badgePaint)
            }

            // Crisp bold label text (dark obsidian on glowing cyan when selected; bright white on dark pill normally!)
            textPaint.color = if (isSelected) 0xFF07101C.toInt() else 0xFFF8FAFC.toInt()
            val textX = rect.left + (if (isSelected) padX else padX + 2.5f)
            var baselineY = rect.top + fittedSize * 1.02f
            for (line in lines) {
                canvas.drawText(line, textX, baselineY, textPaint)
                baselineY += lineStep
            }

            // Pivot alignment crosshair (clamped cleanly below header strip so it never collides with text)
            val px = rect.left + sw * slot.pivotU
            val rawPy = rect.top + sh * slot.pivotV
            val py = rawPy.coerceAtLeast(rect.top + headerH + dotR + 3f).coerceAtMost(rect.bottom - dotR - 2f)
            pivotPaint.color = if (isSelected) 0xFFFACC15.toInt() else color
            canvas.drawLine(px - cross, py, px + cross, py, pivotRing)
            canvas.drawLine(px, py - cross, px, py + cross, pivotRing)
            canvas.drawCircle(px, py, dotR, pivotPaint)
            canvas.drawCircle(px, py, dotR, pivotRing)

            // Corner focus brackets on selected slot
            if (isSelected) {
                val brLen = (min(sw, sh) * 0.16f).coerceIn(8f, 22f)
                borderPaint.color = Color.WHITE
                borderPaint.strokeWidth = (selBorderW * 1.05f).coerceAtLeast(2.8f)
                // Bottom-left & bottom-right corners (top already highlighted by glowing cyan header)
                canvas.drawLine(rect.left, rect.bottom - brLen, rect.left, rect.bottom, borderPaint)
                canvas.drawLine(rect.left, rect.bottom, rect.left + brLen, rect.bottom, borderPaint)
                canvas.drawLine(rect.right - brLen, rect.bottom, rect.right, rect.bottom, borderPaint)
                canvas.drawLine(rect.right, rect.bottom - brLen, rect.right, rect.bottom, borderPaint)
            }
        }
    }

}
