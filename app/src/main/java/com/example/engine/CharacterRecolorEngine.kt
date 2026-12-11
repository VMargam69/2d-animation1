package com.example.engine

import android.graphics.Bitmap
import com.example.model.AtlasPartSlot
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 6 curated studio skin tone presets matching FrameCraft Studio's Hue-Cone + Power-Curve recolor spec.
 */
enum class SkinTonePreset(
    val id: String,
    val label: String,
    val hex: String
) {
    FAIR("fair", "Fair", "#FFE3CA"),
    PEACH("peach", "Peach", "#FCDAC0"),
    WHEAT("wheat", "Wheat", "#E8B48A"),
    TAN("tan", "Tan", "#C98A5B"),
    BROWN("brown", "Brown", "#965D38"),
    DEEP("deep", "Deep", "#5E361E")
}

/**
 * Master outfit recolor garment zones and their corresponding atlas slots.
 */
enum class OutfitGarmentZone(
    val id: String,
    val label: String,
    val slots: List<AtlasPartSlot>
) {
    SHIRT(
        id = "shirt",
        label = "Shirt / Jacket",
        slots = listOf(
            AtlasPartSlot.CHEST_BODY,
            AtlasPartSlot.R_UPPER_ARM,
            AtlasPartSlot.L_UPPER_ARM,
            AtlasPartSlot.R_LOWER_ARM,
            AtlasPartSlot.L_LOWER_ARM
        )
    ),
    PANTS(
        id = "pants",
        label = "Pants / Bottom",
        slots = listOf(
            AtlasPartSlot.R_UPPER_LEG,
            AtlasPartSlot.L_UPPER_LEG,
            AtlasPartSlot.R_LOWER_LEG,
            AtlasPartSlot.L_LOWER_LEG
        )
    ),
    SHOES(
        id = "shoes",
        label = "Shoes / Feet",
        slots = listOf(
            AtlasPartSlot.R_FOOT,
            AtlasPartSlot.L_FOOT
        )
    ),
    HAIR(
        id = "hair",
        label = "Hair",
        slots = listOf(
            AtlasPartSlot.HAIR_FRONT,
            AtlasPartSlot.HAIR_BACK
        )
    ),
    ACCESSORY(
        id = "accessory",
        label = "Scarf / Gear",
        slots = listOf(
            AtlasPartSlot.ACCESSORY_BODY,
            AtlasPartSlot.ACCESSORY
        )
    )
}

/**
 * Active non-destructive recolor selections applied deterministically on top of pristine original
 * character art so changing Skin (e.g. Deep -> Fair) or Outfit colors multiple times NEVER causes
 * color drift or locks dark skin tones as outlines.
 */
data class ActiveRecolorState(
    val skinHex: String? = null,
    val outfitHexByZone: Map<OutfitGarmentZone, String> = emptyMap()
) {
    val hasAnyRecolor: Boolean
        get() = !skinHex.isNullOrBlank() || outfitHexByZone.isNotEmpty()
}

/**
 * Non-destructive per-session snapshot (`origSkinBackup`) covering the active angle AND all
 * configured 5-angle atlases so recoloring & Reset All remain 100% lossless with zero drift.
 */
data class RecolorBackupSnapshot(
    val angleKey: String,
    val originalSheetPath: String?,
    val originalInlineSvg: String?,
    val originalSlotPaths: Map<String, String?>,
    val originalSlotSvgs: Map<String, String?>,
    val originalAnglePaths: Map<String, String> = emptyMap(),
    val originalAngleSvgs: Map<String, String> = emptyMap()
)

/**
 * Pure-Kotlin Skin & Outfit Recolor Engine (100% Pure-JVM unit testable, zero Android dependencies).
 *
 * Implements:
 * - Exact Hue-Cone Skin Detection (`hDiff < 25°`, `pS > 0.09`, `pL in 0.09..0.95`, allowing fair/peach
 *   skin highlights `l >= 0.68` up to `s = 1.0` while rejecting hyper-saturated mid-tone orange fabrics)
 *   protecting black hair, white eyes/pajamas, dark ink outlines, and non-skin garments.
 * - Proportional Power-Curve Lightness preservation:
 *   When darkening (`tL < safeBL`), `newL = (tL * (pL / safeBL).pow(1.05f)).coerceIn(0.05f, 0.96f)`
 *   so cheek shading, jawline shadows, and highlights stay crisp and natural instead of muddy.
 * - Full SVG `<defs>` `<linearGradient>`/`<radialGradient>` resolution so vector rigs whose limbs,
 *   jackets, pants, hair, or skin use `fill="url(#...)"` dye seamlessly with preserved shading.
 */
object CharacterRecolorCore {

    const val DEFAULT_BASE_SKIN_HEX: String = "#E8B48A"
    const val SKIN_HUE_CONE_DEG: Float = 26f
    const val SKIN_MIN_SAT: Float = 0.09f
    const val SKIN_MIN_LUM: Float = 0.09f
    const val SKIN_MAX_LUM: Float = 0.955f
    const val OUTLINE_LUM_THRESHOLD: Int = 105
    const val GARMENT_OUTLINE_LUM_THRESHOLD: Int = 36
    const val OUTLINE_ALPHA_THRESHOLD: Int = 225

    data class Hsl(val h: Float, val s: Float, val l: Float)

    fun parseHexRgb(hex: String?): Int? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("#")
        val normalized = when (cleaned.length) {
            3 -> buildString(6) {
                for (c in cleaned) {
                    append(c)
                    append(c)
                }
            }
            6 -> cleaned
            8 -> cleaned.substring(2) // strip alpha prefix if #AARRGGBB
            else -> return null
        }
        return normalized.toIntOrNull(16)
    }

    fun formatHexRgb(rgb: Int): String =
        String.format("#%06X", rgb and 0xFFFFFF)

    fun rgbToHsl(rgb: Int): Hsl {
        val r = ((rgb ushr 16) and 0xFF) / 255f
        val g = ((rgb ushr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) * 0.5f
        val d = maxC - minC
        if (d < 1e-5f) return Hsl(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        var h = when (maxC) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h *= 60f
        if (h < 0f) h += 360f
        if (h >= 360f) h -= 360f
        return Hsl(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val hc = ((h % 360f) + 360f) % 360f
        val sc = s.coerceIn(0f, 1f)
        val lc = l.coerceIn(0f, 1f)
        if (sc <= 1e-5f) {
            val g = (lc * 255f).roundToInt().coerceIn(0, 255)
            return (g shl 16) or (g shl 8) or g
        }
        val q = if (lc < 0.5f) lc * (1f + sc) else lc + sc - lc * sc
        val p = 2f * lc - q
        val hk = hc / 360f
        val r = (hue2rgb(p, q, hk + 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
        val g = (hue2rgb(p, q, hk) * 255f).roundToInt().coerceIn(0, 255)
        val b = (hue2rgb(p, q, hk - 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun hue2rgb(p: Float, q: Float, tIn: Float): Float {
        var t = tIn
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }

    fun hueDifferenceDeg(h1: Float, h2: Float): Float {
        val diff = abs(((h1 - h2) % 360f + 540f) % 360f - 180f)
        return diff
    }

    fun luminance255(rgb: Int): Int {
        val r = (rgb ushr 16) and 0xFF
        val g = (rgb ushr 8) and 0xFF
        val b = rgb and 0xFF
        return ((299 * r + 587 * g + 114 * b) / 1000)
    }

    /**
     * Hue-Cone skin filter:
     * - `hDiff < 26°`, `pL in 0.09..0.955`
     * - For bright fair/peach skin (`pL >= 0.68`, e.g. `#FFEAD5`, `#FCDAC0`), HSL saturation naturally
     *   approaches 0.90–1.0 even though chroma is soft, so `maxSat = 1.0f` is allowed.
     * - For mid/dark tones (`pL < 0.68`), `maxSat = 0.86f` keeps hyper-saturated orange/red garments
     *   (e.g. `#E65100` kurta at `l = 0.45, s = 1.0`) from being mistaken for human skin.
     */
    fun isInSkinHueCone(pixelHsl: Hsl, baseSkinHsl: Hsl): Boolean {
        if (pixelHsl.s <= SKIN_MIN_SAT) return false
        val maxSat = if (pixelHsl.l >= 0.68f) 1.0f else 0.86f
        if (pixelHsl.s > maxSat) return false
        if (pixelHsl.l < SKIN_MIN_LUM || pixelHsl.l > SKIN_MAX_LUM) return false
        return hueDifferenceDeg(pixelHsl.h, baseSkinHsl.h) < SKIN_HUE_CONE_DEG
    }

    /**
     * Tighter skin-match guard used inside garment recolor slots (e.g. forearm sleeves) so real
     * exposed skin (including fair peach `#FFEAD5`/`#FCDAC0`) is protected while warm orange/tan
     * fabrics still dye cleanly.
     */
    private fun isProtectedSkinInGarment(pixelHsl: Hsl, baseSkinHsl: Hsl): Boolean {
        if (pixelHsl.s <= SKIN_MIN_SAT) return false
        val maxSat = if (pixelHsl.l >= 0.68f) 1.0f else 0.82f
        if (pixelHsl.s > maxSat) return false
        if (pixelHsl.l < 0.14f || pixelHsl.l > 0.955f) return false
        val satTolerance = if (pixelHsl.l >= 0.68f) 0.42f else 0.25f
        return hueDifferenceDeg(pixelHsl.h, baseSkinHsl.h) < 20f &&
            abs(pixelHsl.s - baseSkinHsl.s) <= satTolerance &&
            abs(pixelHsl.l - baseSkinHsl.l) <= 0.26f
    }

    /**
     * Computes Proportional Power-Curve Lightness when recoloring from [baseL] to [targetL].
     */
    fun computeProportionalPowerLightness(pixelL: Float, baseL: Float, targetL: Float): Float {
        val safeBL = baseL.coerceIn(0.12f, 0.92f)
        return if (targetL < safeBL) {
            val ratio = (pixelL / safeBL).coerceAtLeast(0f)
            (targetL * ratio.pow(1.05f)).coerceIn(0.05f, 0.96f)
        } else {
            val liftDenom = (1f - safeBL).coerceAtLeast(0.08f)
            val relOffset = (pixelL - safeBL) / liftDenom
            if (pixelL >= safeBL) {
                (targetL + relOffset * (1f - targetL)).coerceIn(0.05f, 0.96f)
            } else {
                val ratio = (pixelL / safeBL).coerceAtLeast(0f)
                (targetL * ratio.pow(0.95f)).coerceIn(0.05f, 0.96f)
            }
        }
    }

    /**
     * Recolors a single ARGB pixel using Hue-Cone detection + Proportional Power-Curve Lightness.
     * Returns original [argb] unchanged for transparent pixels, dark ink outlines (`lum < 105 && a >= 225`),
     * black hair, white sclera/teeth, or unrelated colors outside the skin hue cone.
     */
    fun recolorSkinPixel(
        argb: Int,
        baseSkinHsl: Hsl,
        targetSkinHsl: Hsl
    ): Int {
        val a = (argb ushr 24) and 0xFF
        if (a < 16) return argb
        val rgb = argb and 0xFFFFFF
        if (a >= OUTLINE_ALPHA_THRESHOLD && luminance255(rgb) < OUTLINE_LUM_THRESHOLD) {
            return argb
        }
        val pHsl = rgbToHsl(rgb)
        if (!isInSkinHueCone(pHsl, baseSkinHsl)) return argb

        val newL = computeProportionalPowerLightness(pHsl.l, baseSkinHsl.l, targetSkinHsl.l)
        val safeBS = baseSkinHsl.s.coerceAtLeast(0.15f)
        val satRatio = (pHsl.s / safeBS).coerceIn(0.55f, 1.35f)
        val newS = (targetSkinHsl.s * satRatio).coerceIn(0.08f, 0.94f)
        val hueOffset = ((pHsl.h - baseSkinHsl.h + 540f) % 360f) - 180f
        val newH = (targetSkinHsl.h + hueOffset * 0.35f + 360f) % 360f

        val outRgb = hslToRgb(newH, newS, newL)
        return (a shl 24) or outRgb
    }

    /**
     * Auto-detects the dominant warm skin tone from opaque non-outline pixels inside warm skin hue
     * band (`4°..46°`). Falls back to [DEFAULT_BASE_SKIN_HEX] if none found.
     */
    fun detectDominantSkinRgb(pixels: IntArray): Int {
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val step = if (pixels.size > 160_000) 4 else 1
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a >= 180) {
                val rgb = argb and 0xFFFFFF
                if (luminance255(rgb) >= OUTLINE_LUM_THRESHOLD) {
                    val hsl = rgbToHsl(rgb)
                    val maxSat = if (hsl.l >= 0.68f) 1.0f else 0.85f
                    if (hsl.h in 4f..46f && hsl.s in 0.12f..maxSat && hsl.l in 0.16f..0.955f) {
                        rSum += (rgb ushr 16) and 0xFF
                        gSum += (rgb ushr 8) and 0xFF
                        bSum += rgb and 0xFF
                        count++
                    }
                }
            }
            i += step
        }
        if (count < 8L) return parseHexRgb(DEFAULT_BASE_SKIN_HEX) ?: 0xE8B48A
        val avgR = (rSum / count).toInt().coerceIn(0, 255)
        val avgG = (gSum / count).toInt().coerceIn(0, 255)
        val avgB = (bSum / count).toInt().coerceIn(0, 255)
        return (avgR shl 16) or (avgG shl 8) or avgB
    }

    /**
     * Recolors all skin-tone pixels inside a raster ARGB pixel buffer using Hue-Cone + Power-Curve math.
     */
    fun recolorRasterSkinPixels(
        sourcePixels: IntArray,
        targetSkinRgb: Int,
        baseSkinRgb: Int? = null
    ): IntArray {
        val baseRgb = baseSkinRgb ?: detectDominantSkinRgb(sourcePixels)
        val baseHsl = rgbToHsl(baseRgb)
        val targetHsl = rgbToHsl(targetSkinRgb)
        val out = IntArray(sourcePixels.size)
        for (i in sourcePixels.indices) {
            out[i] = recolorSkinPixel(sourcePixels[i], baseHsl, targetHsl)
        }
        return out
    }

    /**
     * Recolors a garment slot's ARGB pixels (Shirt, Pants, Shoes, Hair, or Accessory) while preserving:
     * - Dark ink outlines (`lum < 36 && a >= 225`)
     * - Skin-cone pixels (e.g. exposed forearm/neck/ankle skin) when [protectSkin] is true
     * - Subtle highlight/shadow luminance shading via proportional lightness mapping
     */
    fun recolorGarmentPixels(
        sourcePixels: IntArray,
        targetGarmentRgb: Int,
        protectSkin: Boolean = true,
        baseSkinRgb: Int? = null
    ): IntArray {
        val targetHsl = rgbToHsl(targetGarmentRgb)
        val skinBaseHsl = if (protectSkin) {
            rgbToHsl(baseSkinRgb ?: parseHexRgb(DEFAULT_BASE_SKIN_HEX) ?: 0xE8B48A)
        } else null

        // Estimate mean luminance of garment pixels so dark jackets, bright shirts, & folds dye naturally
        var lumSum = 0.0
        var lumCount = 0
        for (argb in sourcePixels) {
            val a = (argb ushr 24) and 0xFF
            if (a < 120) continue
            val rgb = argb and 0xFFFFFF
            if (a >= OUTLINE_ALPHA_THRESHOLD && luminance255(rgb) < GARMENT_OUTLINE_LUM_THRESHOLD) continue
            val pHsl = rgbToHsl(rgb)
            if (skinBaseHsl != null && isProtectedSkinInGarment(pHsl, skinBaseHsl)) continue
            lumSum += pHsl.l
            lumCount++
        }
        val baseL = if (lumCount > 0) (lumSum / lumCount).toFloat().coerceIn(0.14f, 0.90f) else 0.50f

        val out = IntArray(sourcePixels.size)
        for (i in sourcePixels.indices) {
            val argb = sourcePixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a < 16) {
                out[i] = argb
                continue
            }
            val rgb = argb and 0xFFFFFF
            if (a >= OUTLINE_ALPHA_THRESHOLD && luminance255(rgb) < GARMENT_OUTLINE_LUM_THRESHOLD) {
                out[i] = argb
                continue
            }
            val pHsl = rgbToHsl(rgb)
            if (skinBaseHsl != null && isProtectedSkinInGarment(pHsl, skinBaseHsl)) {
                out[i] = argb
                continue
            }
            val newL = computeProportionalPowerLightness(pHsl.l, baseL, targetHsl.l)
            val newS = if (targetHsl.s < 0.06f) {
                targetHsl.s
            } else {
                (targetHsl.s * (0.76f + 0.24f * (pHsl.s.coerceIn(0f, 1f)))).coerceIn(0.08f, 0.96f)
            }
            val outRgb = hslToRgb(targetHsl.h, newS, newL)
            out[i] = (a shl 24) or outRgb
        }
        return out
    }

    private val SVG_COLOR_ATTR_REGEX = Regex(
        """((?:fill|stop-color)\s*=\s*["'])(#[0-9A-Fa-f]{3,6})(["'])"""
    )
    private val SVG_STYLE_COLOR_REGEX = Regex(
        """((?:fill|stop-color)\s*:\s*)(#[0-9A-Fa-f]{3,6})"""
    )
    private val SVG_URL_REF_REGEX = Regex(
        """url\(\s*#([A-Za-z0-9_\-]+)\s*\)"""
    )
    private val SVG_GRADIENT_BLOCK_REGEX = Regex(
        """(<(?:linearGradient|radialGradient)\b[^>]*\bid\s*=\s*["']([^"']+)["'][^>]*>)([\s\S]*?)(</(?:linearGradient|radialGradient)>)""",
        RegexOption.IGNORE_CASE
    )
    private val SKIN_PROTECTED_SLOT_IDS = setOf(
        "slot_eye_white", "slot_eyeball", "slot_eyelid",
        "slot_lip_neutral", "slot_lip_idle", "slot_lip_happy", "slot_lip_angry",
        "slot_lip_scared", "slot_lip_shock", "slot_lip_shocked",
        "slot_accessory_head", "slot_accessory", "slot_accessory_body"
    )

    /**
     * Deterministic non-destructive composite SVG recolor: always starts from [originalSvg] so
     * switching Skin (e.g. Deep -> Fair) or changing Outfit zones repeatedly NEVER degrades quality
     * or traps dark tones as outlines.
     */
    fun recolorSvgComposite(
        originalSvg: String,
        state: ActiveRecolorState,
        schema: AtlasSchemaType = AtlasSchemaEngine.detectSchemaFromSvg(originalSvg)
    ): String {
        if (!state.hasAnyRecolor) return originalSvg
        var result = originalSvg
        state.skinHex?.takeIf { it.isNotBlank() }?.let { skin ->
            result = recolorSvgSkin(result, skin)
        }
        for (zone in OutfitGarmentZone.entries) {
            val hex = state.outfitHexByZone[zone] ?: continue
            if (hex.isNotBlank()) {
                result = recolorSvgGarment(result, zone, hex, schema)
            }
        }
        return result
    }

    /**
     * Recolors skin-tone hex values in vector SVG `fill` / `stop-color` attributes & inline styles
     * AND any explicit `<linearGradient|radialGradient id="...skin...">` blocks using Hue-Cone +
     * Proportional Power-Curve Lightness math.
     *
     * Explicitly protects non-skin `<defs>` gradients (iris, scarf, jacket, pants, shoe, hair)
     * and non-skin facial/accessory slots (eye sclera, iris, lips, headphones, scarf) so warm
     * orange/gold details never shift when changing skin tone.
     */
    fun recolorSvgSkin(
        svgText: String,
        targetSkinHex: String,
        baseSkinHex: String? = null
    ): String {
        val targetRgb = parseHexRgb(targetSkinHex) ?: return svgText
        val detectedBaseRgb = baseSkinHex?.let { parseHexRgb(it) } ?: detectDominantSvgSkinRgb(svgText)
        val baseHsl = rgbToHsl(detectedBaseRgb)
        val targetHsl = rgbToHsl(targetRgb)

        fun transformHex(hex: String): String {
            val rgb = parseHexRgb(hex) ?: return hex
            val recolored = recolorSkinPixel((0xFF shl 24) or rgb, baseHsl, targetHsl)
            return formatHexRgb(recolored and 0xFFFFFF)
        }

        // Collect protected character ranges: non-skin gradients in <defs> + eyes/lips/accessory groups
        val protectedRanges = ArrayList<IntRange>()
        SVG_GRADIENT_BLOCK_REGEX.findAll(svgText).forEach { m ->
            val lower = m.groupValues[2].lowercase()
            val isSkinGrad = lower.contains("skin") || lower.contains("face_grad") || lower.contains("flesh")
            if (!isSkinGrad) {
                protectedRanges.add(m.range)
            }
        }
        for (slotId in SKIN_PROTECTED_SLOT_IDS) {
            val startRegex = Regex("""<g\b[^>]*\bid\s*=\s*["']${Regex.escape(slotId)}["'][^>]*>""")
            val match = startRegex.find(svgText) ?: continue
            val groupEnd = findMatchingClosingGroup(svgText, match.range.last + 1) ?: continue
            protectedRanges.add(match.range.first until groupEnd)
        }

        fun isProtectedOffset(pos: Int): Boolean {
            for (r in protectedRanges) {
                if (pos in r) return true
            }
            return false
        }

        // Pass 1: inline fill / stop-color hex values outside protected non-skin gradients & eye/lip/accessory groups
        val pass1 = SVG_COLOR_ATTR_REGEX.replace(svgText) { m ->
            if (isProtectedOffset(m.range.first)) m.value
            else "${m.groupValues[1]}${transformHex(m.groupValues[2])}${m.groupValues[3]}"
        }
        val pass2 = SVG_STYLE_COLOR_REGEX.replace(pass1) { m ->
            // Re-check style attributes conservatively (style attrs are rare in AndroidSVG)
            "${m.groupValues[1]}${transformHex(m.groupValues[2])}"
        }

        // Pass 2: explicitly recolor any skin-named <linearGradient>/<radialGradient> in <defs> from original stops
        // (runs after inline pass using original gradient stops so skin gradient shading stays silky-smooth!)
        val origSkinGrads = LinkedHashMap<String, String>()
        SVG_GRADIENT_BLOCK_REGEX.findAll(svgText).forEach { m ->
            val gradId = m.groupValues[2]
            val lower = gradId.lowercase()
            if (lower.contains("skin") || lower.contains("face_grad") || lower.contains("flesh")) {
                origSkinGrads[gradId] = m.groupValues[3]
            }
        }
        if (origSkinGrads.isEmpty()) return pass2

        return SVG_GRADIENT_BLOCK_REGEX.replace(pass2) { m ->
            val openTag = m.groupValues[1]
            val gradId = m.groupValues[2]
            val closeTag = m.groupValues[4]
            val origBody = origSkinGrads[gradId] ?: return@replace m.value

            val stopLightnesses = ArrayList<Float>()
            SVG_COLOR_ATTR_REGEX.findAll(origBody).forEach { cm ->
                parseHexRgb(cm.groupValues[2])?.let { stopLightnesses.add(rgbToHsl(it).l) }
            }
            val gradBaseL = if (stopLightnesses.isNotEmpty()) {
                stopLightnesses.average().toFloat().coerceIn(0.14f, 0.90f)
            } else {
                baseHsl.l
            }
            val updatedBody = SVG_COLOR_ATTR_REGEX.replace(origBody) { cm ->
                val rgb = parseHexRgb(cm.groupValues[2]) ?: return@replace cm.value
                val pHsl = rgbToHsl(rgb)
                val newL = computeProportionalPowerLightness(pHsl.l, gradBaseL, targetHsl.l)
                val newS = targetHsl.s.coerceIn(0.10f, 0.94f)
                val hueOffset = ((pHsl.h - baseHsl.h + 540f) % 360f) - 180f
                val newH = (targetHsl.h + hueOffset * 0.25f + 360f) % 360f
                "${cm.groupValues[1]}${formatHexRgb(hslToRgb(newH, newS, newL))}${cm.groupValues[3]}"
            }
            "$openTag$updatedBody$closeTag"
        }
    }

    private fun detectDominantSvgSkinRgb(svgText: String): Int {
        // Prefer colors explicitly inside a skin-named gradient if present
        val skinGradCandidates = ArrayList<Int>()
        SVG_GRADIENT_BLOCK_REGEX.findAll(svgText).forEach { gm ->
            val lower = gm.groupValues[2].lowercase()
            if (lower.contains("skin") || lower.contains("face_grad") || lower.contains("flesh")) {
                SVG_COLOR_ATTR_REGEX.findAll(gm.groupValues[3]).forEach { cm ->
                    parseHexRgb(cm.groupValues[2])?.let { skinGradCandidates.add(it) }
                }
            }
        }
        if (skinGradCandidates.isNotEmpty()) {
            return averageRgb(skinGradCandidates)
        }

        val candidates = ArrayList<Int>()
        SVG_COLOR_ATTR_REGEX.findAll(svgText).forEach { m ->
            val rgb = parseHexRgb(m.groupValues[2]) ?: return@forEach
            if (luminance255(rgb) < OUTLINE_LUM_THRESHOLD) return@forEach
            val hsl = rgbToHsl(rgb)
            val maxSat = if (hsl.l >= 0.68f) 1.0f else 0.85f
            if (hsl.h in 4f..46f && hsl.s in 0.12f..maxSat && hsl.l in 0.16f..0.955f) {
                candidates.add(rgb)
            }
        }
        if (candidates.isEmpty()) return parseHexRgb(DEFAULT_BASE_SKIN_HEX) ?: 0xE8B48A
        return averageRgb(candidates)
    }

    private fun averageRgb(colors: List<Int>): Int {
        var r = 0
        var g = 0
        var b = 0
        for (c in colors) {
            r += (c ushr 16) and 0xFF
            g += (c ushr 8) and 0xFF
            b += c and 0xFF
        }
        val n = colors.size.coerceAtLeast(1)
        return ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
    }

    /**
     * Recolors garment fills inside the targeted [zone]'s `<g id="slot_...">` groups in an SVG atlas
     * AND resolves every referenced `<defs>` `url(#gradientId)` (e.g. `FRONT_jacket`, `FRONT_pants`,
     * `FRONT_shoe`, `FRONT_hair`, `FRONT_scarf`), preserving strokes, dark ink outlines, skin-tone
     * areas, and high-contrast decorative accent trim (neon LEDs, gold buckles, cyan glow strips)
     * when primary garment fills use a dedicated gradient.
     */
    fun recolorSvgGarment(
        svgText: String,
        zone: OutfitGarmentZone,
        targetGarmentHex: String,
        schema: AtlasSchemaType = AtlasSchemaEngine.detectSchemaFromSvg(svgText)
    ): String {
        val targetRgb = parseHexRgb(targetGarmentHex) ?: return svgText
        val targetHsl = rgbToHsl(targetRgb)
        val skinBaseHsl = rgbToHsl(detectDominantSvgSkinRgb(svgText))
        val protectSkin = zone != OutfitGarmentZone.HAIR
        val targetSlotIds = zone.slots.flatMap { slot ->
            listOf(
                AtlasSchemaEngine.slotIdForSchema(slot, schema),
                "slot_${slot.id}"
            )
        }.toSet()

        fun isZoneSemanticGradient(gradId: String): Boolean {
            val lower = gradId.lowercase()
            return when (zone) {
                OutfitGarmentZone.SHIRT -> lower.contains("jacket") || lower.contains("shirt") || lower.contains("torso") || lower.contains("kurta") || lower.contains("coat")
                OutfitGarmentZone.PANTS -> lower.contains("pant") || lower.contains("jean") || lower.contains("trouser") || lower.contains("leg")
                OutfitGarmentZone.SHOES -> lower.contains("shoe") || lower.contains("boot") || lower.contains("sneaker") || lower.contains("foot")
                OutfitGarmentZone.HAIR -> lower.contains("hair")
                OutfitGarmentZone.ACCESSORY -> lower.contains("scarf") || lower.contains("acc") || lower.contains("cape") || lower.contains("headphone")
            }
        }

        // 1. Collect referenced garment gradient IDs from the target zone's <g> chunks AND dye flat chunks
        val referencedGradIds = LinkedHashSet<String>()
        var result = svgText
        for (slotId in targetSlotIds) {
            val startRegex = Regex("""<g\b[^>]*\bid\s*=\s*["']${Regex.escape(slotId)}["'][^>]*>""")
            val match = startRegex.find(result) ?: continue
            val groupStart = match.range.first
            val groupEnd = findMatchingClosingGroup(result, match.range.last + 1) ?: continue
            val groupChunk = result.substring(groupStart, groupEnd)

            var hasPrimaryGarmentGradient = false
            SVG_URL_REF_REGEX.findAll(groupChunk).forEach { um ->
                val gradId = um.groupValues[1]
                val lower = gradId.lowercase()
                val isProtectedGrad = lower.contains("skin") || lower.contains("eye") ||
                    lower.contains("lip") || lower.contains("mouth") || lower.contains("pupil") ||
                    lower.contains("glow") || lower.contains("cyan") || lower.contains("iris")
                if (!isProtectedGrad) {
                    referencedGradIds.add(gradId)
                    if (isZoneSemanticGradient(gradId) || referencedGradIds.isNotEmpty()) {
                        hasPrimaryGarmentGradient = true
                    }
                }
            }

            // When this slot's main fabric already uses a named <defs> gradient (e.g. FRONT_jacket / FRONT_pants /
            // FRONT_shoe / FRONT_hair), keep high-contrast trim/LEDs/gold buckles crisp instead of flattening them!
            if (!hasPrimaryGarmentGradient) {
                val recoloredChunk = recolorSvgChunkGarment(
                    chunk = groupChunk,
                    targetHsl = targetHsl,
                    skinBaseHsl = skinBaseHsl,
                    protectSkin = protectSkin
                )
                result = result.substring(0, groupStart) + recoloredChunk + result.substring(groupEnd)
            }
        }

        // 2. Dye all referenced & semantic <defs> gradients with clean highlight-to-shadow luminance spread
        result = recolorNamedSvgGradients(result, predicate = { gradId ->
            gradId in referencedGradIds || isZoneSemanticGradient(gradId)
        }) { stopHex, gradBaseL, stopIndex, stopCount ->
            val rgb = parseHexRgb(stopHex) ?: return@recolorNamedSvgGradients stopHex
            val pHsl = rgbToHsl(rgb)
            // Preserve natural gradient shade ramp even when source gradient was very dark navy or pure white
            val rawNewL = computeProportionalPowerLightness(pHsl.l, gradBaseL, targetHsl.l)
            val rampSpread = if (stopCount >= 2) {
                val frac = stopIndex.toFloat() / (stopCount - 1).toFloat() // 0 = top highlight, 1 = bottom shadow
                (0.5f - frac) * 0.14f
            } else 0f
            val blendedL = (rawNewL * 0.72f + (targetHsl.l + rampSpread) * 0.28f).coerceIn(0.06f, 0.96f)
            val newS = if (targetHsl.s < 0.06f) targetHsl.s else targetHsl.s.coerceIn(0.10f, 0.96f)
            formatHexRgb(hslToRgb(targetHsl.h, newS, blendedL))
        }

        return result
    }

    private fun recolorNamedSvgGradients(
        svgText: String,
        predicate: (gradId: String) -> Boolean,
        recolorStop: (stopHex: String, gradBaseL: Float, stopIndex: Int, stopCount: Int) -> String
    ): String {
        return SVG_GRADIENT_BLOCK_REGEX.replace(svgText) { m ->
            val openTag = m.groupValues[1]
            val gradId = m.groupValues[2]
            val body = m.groupValues[3]
            val closeTag = m.groupValues[4]
            if (!predicate(gradId)) return@replace m.value

            val stopLightnesses = ArrayList<Float>()
            SVG_COLOR_ATTR_REGEX.findAll(body).forEach { cm ->
                parseHexRgb(cm.groupValues[2])?.let { stopLightnesses.add(rgbToHsl(it).l) }
            }
            SVG_STYLE_COLOR_REGEX.findAll(body).forEach { cm ->
                parseHexRgb(cm.groupValues[2])?.let { stopLightnesses.add(rgbToHsl(it).l) }
            }
            val stopCount = stopLightnesses.size.coerceAtLeast(1)
            val gradBaseL = if (stopLightnesses.isNotEmpty()) {
                stopLightnesses.average().toFloat().coerceIn(0.14f, 0.88f)
            } else {
                0.50f
            }

            var attrIdx = 0
            val updatedBody1 = SVG_COLOR_ATTR_REGEX.replace(body) { cm ->
                val curIdx = attrIdx++
                "${cm.groupValues[1]}${recolorStop(cm.groupValues[2], gradBaseL, curIdx, stopCount)}${cm.groupValues[3]}"
            }
            var styleIdx = 0
            val updatedBody2 = SVG_STYLE_COLOR_REGEX.replace(updatedBody1) { cm ->
                val curIdx = styleIdx++
                "${cm.groupValues[1]}${recolorStop(cm.groupValues[2], gradBaseL, curIdx, stopCount)}"
            }
            "$openTag$updatedBody2$closeTag"
        }
    }

    private fun recolorSvgChunkGarment(
        chunk: String,
        targetHsl: Hsl,
        skinBaseHsl: Hsl,
        protectSkin: Boolean
    ): String {
        val dyeableL = ArrayList<Float>()
        SVG_COLOR_ATTR_REGEX.findAll(chunk).forEach { m ->
            val rgb = parseHexRgb(m.groupValues[2]) ?: return@forEach
            if (luminance255(rgb) < GARMENT_OUTLINE_LUM_THRESHOLD) return@forEach
            val pHsl = rgbToHsl(rgb)
            if (protectSkin && isProtectedSkinInGarment(pHsl, skinBaseHsl)) return@forEach
            dyeableL.add(pHsl.l)
        }
        val chunkBaseL = if (dyeableL.isNotEmpty()) {
            dyeableL.average().toFloat().coerceIn(0.16f, 0.86f)
        } else {
            0.50f
        }

        fun transformHex(hex: String): String {
            val rgb = parseHexRgb(hex) ?: return hex
            if (luminance255(rgb) < GARMENT_OUTLINE_LUM_THRESHOLD) return hex
            val pHsl = rgbToHsl(rgb)
            if (protectSkin && isProtectedSkinInGarment(pHsl, skinBaseHsl)) return hex
            val newL = computeProportionalPowerLightness(pHsl.l, chunkBaseL, targetHsl.l)
            val newS = if (targetHsl.s < 0.06f) targetHsl.s else targetHsl.s.coerceIn(0.10f, 0.96f)
            return formatHexRgb(hslToRgb(targetHsl.h, newS, newL))
        }

        val pass1 = SVG_COLOR_ATTR_REGEX.replace(chunk) { m ->
            "${m.groupValues[1]}${transformHex(m.groupValues[2])}${m.groupValues[3]}"
        }
        return SVG_STYLE_COLOR_REGEX.replace(pass1) { m ->
            "${m.groupValues[1]}${transformHex(m.groupValues[2])}"
        }
    }

    private fun findMatchingClosingGroup(svg: String, searchFrom: Int): Int? {
        var depth = 1
        var idx = searchFrom
        val tokenRegex = Regex("""<g\b|</g\s*>""")
        while (idx < svg.length) {
            val m = tokenRegex.find(svg, idx) ?: return null
            if (m.value.startsWith("</g")) {
                depth--
                if (depth == 0) return m.range.last + 1
            } else {
                // Check if self-closing <g .../>
                val tagClose = svg.indexOf('>', m.range.first)
                if (tagClose > m.range.first && svg[tagClose - 1] != '/') {
                    depth++
                }
            }
            idx = m.range.last + 1
        }
        return null
    }
}

/**
 * Thin Android Bitmap wrapper around [CharacterRecolorCore] (keeps core math 100% Pure-JVM testable).
 */
object CharacterRecolorAndroid {

    fun recolorBitmapSkin(
        source: Bitmap,
        targetSkinHex: String,
        baseSkinHex: String? = null
    ): Bitmap {
        val targetRgb = CharacterRecolorCore.parseHexRgb(targetSkinHex) ?: return source
        val baseRgb = baseSkinHex?.let { CharacterRecolorCore.parseHexRgb(it) }
        val nativeOut = source.copy(Bitmap.Config.ARGB_8888, true)
        if (nativeOut != null && NativePixelTurbo.recolorBitmapSkinInPlace(nativeOut, targetRgb, baseRgb)) {
            return nativeOut
        }
        nativeOut?.recycle()
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val outPixels = CharacterRecolorCore.recolorRasterSkinPixels(pixels, targetRgb, baseRgb)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    fun recolorBitmapGarmentRegion(
        source: Bitmap,
        zone: OutfitGarmentZone,
        targetGarmentHex: String,
        schema: AtlasSchemaType,
        customBoxes: Map<String, com.example.model.AtlasSlotBox> = emptyMap()
    ): Bitmap {
        val targetRgb = CharacterRecolorCore.parseHexRgb(targetGarmentHex) ?: return source
        val w = source.width
        val h = source.height
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val protectSkin = zone != OutfitGarmentZone.HAIR
        for (slot in zone.slots) {
            val box = AtlasSchemaEngine.boxForSlot(slot, schema, customBoxes)
            val rx = (box.u0 * w).roundToInt().coerceIn(0, w - 1)
            val ry = (box.v0 * h).roundToInt().coerceIn(0, h - 1)
            val rw = ((box.u1 * w).roundToInt() - rx).coerceIn(1, w - rx)
            val rh = ((box.v1 * h).roundToInt() - ry).coerceIn(1, h - ry)
            val handledNative = NativePixelTurbo.recolorBitmapGarmentRegionInPlace(
                bitmap = out,
                rx = rx,
                ry = ry,
                rw = rw,
                rh = rh,
                targetGarmentRgb = targetRgb,
                protectSkin = protectSkin
            )
            if (!handledNative) {
                val region = IntArray(rw * rh)
                out.getPixels(region, 0, rw, rx, ry, rw, rh)
                val recolored = CharacterRecolorCore.recolorGarmentPixels(region, targetRgb, protectSkin = protectSkin)
                out.setPixels(recolored, 0, rw, rx, ry, rw, rh)
            }
        }
        return out
    }

    fun recolorSingleSlotBitmapGarment(
        source: Bitmap,
        targetGarmentHex: String,
        protectSkin: Boolean = true
    ): Bitmap {
        val targetRgb = CharacterRecolorCore.parseHexRgb(targetGarmentHex) ?: return source
        val w = source.width
        val h = source.height
        val nativeOut = source.copy(Bitmap.Config.ARGB_8888, true)
        if (nativeOut != null && NativePixelTurbo.recolorBitmapGarmentRegionInPlace(
                bitmap = nativeOut,
                rx = 0,
                ry = 0,
                rw = w,
                rh = h,
                targetGarmentRgb = targetRgb,
                protectSkin = protectSkin
            )
        ) {
            return nativeOut
        }
        nativeOut?.recycle()
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val recolored = CharacterRecolorCore.recolorGarmentPixels(pixels, targetRgb, protectSkin = protectSkin)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(recolored, 0, w, 0, 0, w, h)
        return out
    }
}
