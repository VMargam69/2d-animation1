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
        }
        val pivotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pivotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
        }
        val rect = RectF()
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
     * Draws the procedural BG reference character guide sheet inside each slot so artists can align
     * heads, facial parts, limbs, and hands accurately inside the Atlas Editor.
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
        stroke.strokeWidth = (min(width, height) * 0.0028f).coerceAtLeast(1.4f)
        stroke.color = 0x5594A3B8

        val skinGuide = 0x35F2C6A0
        val suitGuide = 0x3538BDF8
        val hairGuide = 0x35A78BFA
        val accentGuide = 0x38F472B6
        val legGuide = 0x3564748B
        val xBias = when (pose) {
            AtlasPoseTemplate.FRONT -> 0f
            AtlasPoseTemplate.THREE_QUARTER_FRONT -> 0.08f
            AtlasPoseTemplate.SIDE -> 0.14f
            AtlasPoseTemplate.THREE_QUARTER_BACK -> -0.08f
            AtlasPoseTemplate.BACK -> 0f
        }
        val isBackPose = pose == AtlasPoseTemplate.BACK || pose == AtlasPoseTemplate.THREE_QUARTER_BACK

        for (slot in AtlasSchemaEngine.slotsForSchema(schema)) {
            val box = AtlasSchemaEngine.boxForSlot(slot, schema)
            val l = box.u0 * width
            val t = box.v0 * height
            val r = box.u1 * width
            val b = box.v1 * height
            val sw = r - l
            val sh = b - t
            val cx = l + sw * 0.5f
            val cy = t + sh * 0.5f

            when (slot) {
                AtlasPartSlot.HEAD -> {
                    fill.color = if (isBackPose) hairGuide else skinGuide
                    val rad = min(sw, sh) * 0.34f
                    rect.set(cx - rad * 0.88f, cy - rad, cx + rad * 0.88f, cy + rad)
                    canvas.drawOval(rect, fill)
                    canvas.drawOval(rect, stroke)
                    if (!isBackPose) {
                        canvas.drawLine(cx + sw * xBias, cy - rad * 0.9f, cx + sw * xBias, cy + rad * 0.9f, stroke)
                    }
                }
                AtlasPartSlot.NECK -> {
                    fill.color = skinGuide
                    rect.set(cx - sw * 0.28f, t + sh * 0.14f, cx + sw * 0.28f, b - sh * 0.14f)
                    canvas.drawRoundRect(rect, sw * 0.18f, sw * 0.18f, fill)
                    canvas.drawRoundRect(rect, sw * 0.18f, sw * 0.18f, stroke)
                }
                AtlasPartSlot.EAR -> {
                    fill.color = skinGuide
                    val rad = min(sw, sh) * 0.30f
                    rect.set(cx - rad * 0.72f, cy - rad, cx + rad * 0.72f, cy + rad)
                    canvas.drawOval(rect, fill)
                    canvas.drawOval(rect, stroke)
                }
                AtlasPartSlot.HAIR_FRONT -> {
                    fill.color = hairGuide
                    val rad = min(sw, sh) * 0.36f
                    rect.set(cx - rad, cy - rad, cx + rad, cy + rad * 0.45f)
                    canvas.drawArc(rect, 180f, 180f, true, fill)
                    canvas.drawArc(rect, 180f, 180f, false, stroke)
                }
                AtlasPartSlot.HAIR_BACK -> {
                    fill.color = hairGuide
                    val rad = min(sw, sh) * 0.37f
                    rect.set(cx - rad, cy - rad * 0.85f, cx + rad, cy + rad * 0.95f)
                    canvas.drawRoundRect(rect, rad * 0.6f, rad * 0.6f, fill)
                    canvas.drawRoundRect(rect, rad * 0.6f, rad * 0.6f, stroke)
                }
                AtlasPartSlot.CHEST_BODY -> {
                    fill.color = suitGuide
                    val bodyW = if (pose == AtlasPoseTemplate.SIDE) sw * 0.42f else sw * 0.58f
                    rect.set(cx - bodyW * 0.5f, t + sh * 0.16f, cx + bodyW * 0.5f, b - sh * 0.14f)
                    canvas.drawRoundRect(rect, sw * 0.12f, sw * 0.12f, fill)
                    canvas.drawRoundRect(rect, sw * 0.12f, sw * 0.12f, stroke)
                }
                AtlasPartSlot.EYE_WHITE -> {
                    fill.color = 0x35FFFFFF
                    rect.set(cx - sw * 0.32f, cy - sh * 0.24f, cx + sw * 0.32f, cy + sh * 0.24f)
                    canvas.drawOval(rect, fill)
                    canvas.drawOval(rect, stroke)
                }
                AtlasPartSlot.EYEBALL -> {
                    fill.color = 0x5522D3EE
                    val rad = min(sw, sh) * 0.25f
                    canvas.drawCircle(cx, cy, rad, fill)
                    canvas.drawCircle(cx, cy, rad, stroke)
                }
                AtlasPartSlot.EYELID -> {
                    rect.set(cx - sw * 0.32f, cy - sh * 0.22f, cx + sw * 0.32f, cy + sh * 0.22f)
                    canvas.drawArc(rect, 190f, 160f, false, stroke)
                }
                AtlasPartSlot.BROW_IDLE, AtlasPartSlot.BROW_HAPPY, AtlasPartSlot.BROW_ANGRY, AtlasPartSlot.BROW_SCARED -> {
                    val slope = when (slot) {
                        AtlasPartSlot.BROW_ANGRY -> sh * 0.12f
                        AtlasPartSlot.BROW_SCARED -> -sh * 0.12f
                        else -> 0f
                    }
                    canvas.drawLine(cx - sw * 0.32f, cy - slope, cx + sw * 0.32f, cy + slope, stroke)
                }
                AtlasPartSlot.LIP_IDLE, AtlasPartSlot.LIP_HAPPY, AtlasPartSlot.LIP_SCARED, AtlasPartSlot.LIP_ANGRY, AtlasPartSlot.LIP_SHOCKED -> {
                    fill.color = accentGuide
                    val mh = if (slot == AtlasPartSlot.LIP_SHOCKED || slot == AtlasPartSlot.LIP_HAPPY) sh * 0.26f else sh * 0.14f
                    rect.set(cx - sw * 0.28f, cy - mh, cx + sw * 0.28f, cy + mh)
                    canvas.drawOval(rect, fill)
                    canvas.drawOval(rect, stroke)
                }
                AtlasPartSlot.ACCESSORY, AtlasPartSlot.ACCESSORY_BODY -> {
                    fill.color = 0x35FACC15
                    rect.set(cx - sw * 0.34f, cy - sh * 0.26f, cx + sw * 0.34f, cy + sh * 0.26f)
                    canvas.drawRoundRect(rect, 10f, 10f, fill)
                    canvas.drawRoundRect(rect, 10f, 10f, stroke)
                }
                AtlasPartSlot.L_UPPER_ARM, AtlasPartSlot.L_LOWER_ARM,
                AtlasPartSlot.R_UPPER_ARM, AtlasPartSlot.R_LOWER_ARM -> {
                    fill.color = if (slot.name.contains("UPPER")) suitGuide else skinGuide
                    rect.set(cx - sw * 0.28f, t + sh * 0.10f, cx + sw * 0.28f, b - sh * 0.10f)
                    canvas.drawRoundRect(rect, sw * 0.25f, sw * 0.25f, fill)
                    canvas.drawRoundRect(rect, sw * 0.25f, sw * 0.25f, stroke)
                }
                AtlasPartSlot.L_UPPER_LEG, AtlasPartSlot.L_LOWER_LEG,
                AtlasPartSlot.R_UPPER_LEG, AtlasPartSlot.R_LOWER_LEG -> {
                    fill.color = legGuide
                    rect.set(cx - sw * 0.30f, t + sh * 0.10f, cx + sw * 0.30f, b - sh * 0.10f)
                    canvas.drawRoundRect(rect, sw * 0.24f, sw * 0.24f, fill)
                    canvas.drawRoundRect(rect, sw * 0.24f, sw * 0.24f, stroke)
                }
                AtlasPartSlot.R_FOOT, AtlasPartSlot.L_FOOT -> {
                    fill.color = accentGuide
                    rect.set(cx - sw * 0.36f, cy - sh * 0.20f, cx + sw * 0.36f, cy + sh * 0.22f)
                    canvas.drawRoundRect(rect, sh * 0.16f, sh * 0.16f, fill)
                    canvas.drawRoundRect(rect, sh * 0.16f, sh * 0.16f, stroke)
                }
                AtlasPartSlot.HAND_OPEN, AtlasPartSlot.L_HAND_OPEN, AtlasPartSlot.HAND_FIST, AtlasPartSlot.HAND_POINT,
                AtlasPartSlot.PROP_HAND_L, AtlasPartSlot.PROP_HAND_R -> {
                    fill.color = skinGuide
                    val rHand = min(sw, sh) * 0.30f
                    canvas.drawCircle(cx, cy + rHand * 0.1f, rHand, fill)
                    canvas.drawCircle(cx, cy + rHand * 0.1f, rHand, stroke)
                }
            }
        }
    }

    /**
     * Draws color-coded slot boxes, short slot codes, and joint/pivot alignment dots when Chart is ON.
     * Zero per-frame Paint, Typeface, or RectF allocations.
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
        val textPaint = scratch.text
        val pivotPaint = scratch.pivotFill
        val pivotRing = scratch.pivotRing
        val rect = scratch.rect

        textPaint.textSize = (minDim * 0.017f).coerceIn(9f, 22f)
        pivotRing.strokeWidth = (minDim * 0.0022f).coerceAtLeast(1.2f)
        val dotR = (minDim * 0.0055f).coerceIn(3f, 7f)
        val cross = dotR * 1.9f
        val selBorderW = (minDim * 0.0045f).coerceAtLeast(2.4f)
        val normBorderW = (minDim * 0.0020f).coerceAtLeast(1.1f)

        for (slot in AtlasSchemaEngine.slotsForSchema(schema)) {
            val isSelected = slot == selectedSlot
            val isLoaded = slot in loadedSlots
            val color = ProceduralRigRenderer.parseColorSafe(slot.guideColorHex, 0xFF38BDF8.toInt())
            val box = AtlasSchemaEngine.boxForSlot(slot, schema, customBoxes)
            rect.set(box.u0 * width, box.v0 * height, box.u1 * width, box.v1 * height)

            val rC = Color.red(color)
            val gC = Color.green(color)
            val bC = Color.blue(color)
            fillPaint.color = Color.argb(if (isSelected) 48 else if (isLoaded) 18 else 24, rC, gC, bC)
            canvas.drawRect(rect, fillPaint)

            borderPaint.color = if (isSelected) Color.WHITE else Color.argb(215, rC, gC, bC)
            borderPaint.strokeWidth = if (isSelected) selBorderW else normBorderW
            canvas.drawRect(rect, borderPaint)

            textPaint.color = if (isSelected) Color.WHITE else color
            canvas.drawText(slot.shortCode, rect.left + 4f, rect.top + textPaint.textSize + 2f, textPaint)

            val px = rect.left + rect.width() * slot.pivotU
            val py = rect.top + rect.height() * slot.pivotV
            pivotPaint.color = if (isSelected) 0xFFFACC15.toInt() else color
            canvas.drawLine(px - cross, py, px + cross, py, pivotRing)
            canvas.drawLine(px, py - cross, px, py + cross, pivotRing)
            canvas.drawCircle(px, py, dotR, pivotPaint)
            canvas.drawCircle(px, py, dotR, pivotRing)
        }
    }

}
