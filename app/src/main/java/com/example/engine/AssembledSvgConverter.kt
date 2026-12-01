package com.example.engine

import com.example.model.AtlasPartSlot
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType
import com.example.model.AtlasSlotBox
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin Assembled `data-pivot` SVG Auto-Converter.
 *
 * Detects raw assembled character SVGs (which contain `Head` + `Chest`/`Torso` groups and optional
 * `data-pivot="x,y"` attributes, without pre-packed `id="slot_*"` groups) and converts them into
 * a crisp, pure-vector 2048×2048 36-Slot `studio_v1` Atlas SVG with embedded `data-rig-geo`.
 *
 * STRICT INVARIANT (Do-Not-Undo):
 * Transforms are ALWAYS placed on an inner `<g transform="...">` inside `<g id="slot_...">` —
 * NEVER directly on `<g id="slot_...">` itself so downstream slot bounds and rig transforms
 * remain 100% pure and predictable.
 */
data class AssembledSvgPart(
    val sourceId: String,
    val targetSlot: AtlasPartSlot,
    val innerMarkup: String,
    val pivotX: Float?,
    val pivotY: Float?,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = (maxX - minX).coerceAtLeast(1f)
    val height: Float get() = (maxY - minY).coerceAtLeast(1f)
}

data class AssembledSvgConversionResult(
    val converted: Boolean,
    val atlasSvg: String,
    val schema: AtlasSchemaType,
    val rigGeo: Map<String, Float>,
    val packedSlots: List<AtlasPartSlot>,
    val message: String
)

object AssembledSvgConverter {

    private val groupIdToSlot: Map<String, AtlasPartSlot> = linkedMapOf(
        "head" to AtlasPartSlot.HEAD,
        "neck" to AtlasPartSlot.NECK,
        "chest" to AtlasPartSlot.CHEST_BODY,
        "torso" to AtlasPartSlot.CHEST_BODY,
        "body" to AtlasPartSlot.CHEST_BODY,
        "hairfront" to AtlasPartSlot.HAIR_FRONT,
        "hair_front" to AtlasPartSlot.HAIR_FRONT,
        "hairback" to AtlasPartSlot.HAIR_BACK,
        "hair_back" to AtlasPartSlot.HAIR_BACK,
        "ear" to AtlasPartSlot.EAR,
        "accessoryhead" to AtlasPartSlot.ACCESSORY,
        "accessory_head" to AtlasPartSlot.ACCESSORY,
        "headacc" to AtlasPartSlot.ACCESSORY,
        "accessorybody" to AtlasPartSlot.ACCESSORY_BODY,
        "accessory_body" to AtlasPartSlot.ACCESSORY_BODY,
        "bodyacc" to AtlasPartSlot.ACCESSORY_BODY,
        "scarf" to AtlasPartSlot.ACCESSORY_BODY,
        "gamcha" to AtlasPartSlot.ACCESSORY_BODY,
        "eyewhite" to AtlasPartSlot.EYE_WHITE,
        "eye_white" to AtlasPartSlot.EYE_WHITE,
        "eyeball" to AtlasPartSlot.EYEBALL,
        "pupil" to AtlasPartSlot.EYEBALL,
        "eyelid" to AtlasPartSlot.EYELID,
        "browneutral" to AtlasPartSlot.BROW_IDLE,
        "brow_neutral" to AtlasPartSlot.BROW_IDLE,
        "brow" to AtlasPartSlot.BROW_IDLE,
        "lipneutral" to AtlasPartSlot.LIP_IDLE,
        "lip_neutral" to AtlasPartSlot.LIP_IDLE,
        "mouth" to AtlasPartSlot.LIP_IDLE,
        "r_upperarm" to AtlasPartSlot.R_UPPER_ARM,
        "r_upper_arm" to AtlasPartSlot.R_UPPER_ARM,
        "rightupperarm" to AtlasPartSlot.R_UPPER_ARM,
        "arm_upper" to AtlasPartSlot.R_UPPER_ARM,
        "upperarm_r" to AtlasPartSlot.R_UPPER_ARM,
        "l_upperarm" to AtlasPartSlot.L_UPPER_ARM,
        "l_upper_arm" to AtlasPartSlot.L_UPPER_ARM,
        "leftupperarm" to AtlasPartSlot.L_UPPER_ARM,
        "l_arm_upper" to AtlasPartSlot.L_UPPER_ARM,
        "upperarm_l" to AtlasPartSlot.L_UPPER_ARM,
        "r_lowerarm" to AtlasPartSlot.R_LOWER_ARM,
        "r_lower_arm" to AtlasPartSlot.R_LOWER_ARM,
        "rightlowerarm" to AtlasPartSlot.R_LOWER_ARM,
        "arm_lower" to AtlasPartSlot.R_LOWER_ARM,
        "forearm_r" to AtlasPartSlot.R_LOWER_ARM,
        "l_lowerarm" to AtlasPartSlot.L_LOWER_ARM,
        "l_lower_arm" to AtlasPartSlot.L_LOWER_ARM,
        "leftlowerarm" to AtlasPartSlot.L_LOWER_ARM,
        "l_arm_lower" to AtlasPartSlot.L_LOWER_ARM,
        "forearm_l" to AtlasPartSlot.L_LOWER_ARM,
        "r_upperleg" to AtlasPartSlot.R_UPPER_LEG,
        "r_upper_leg" to AtlasPartSlot.R_UPPER_LEG,
        "rightupperleg" to AtlasPartSlot.R_UPPER_LEG,
        "leg_upper" to AtlasPartSlot.R_UPPER_LEG,
        "thigh_r" to AtlasPartSlot.R_UPPER_LEG,
        "l_upperleg" to AtlasPartSlot.L_UPPER_LEG,
        "l_upper_leg" to AtlasPartSlot.L_UPPER_LEG,
        "leftupperleg" to AtlasPartSlot.L_UPPER_LEG,
        "l_leg_upper" to AtlasPartSlot.L_UPPER_LEG,
        "thigh_l" to AtlasPartSlot.L_UPPER_LEG,
        "r_lowerleg" to AtlasPartSlot.R_LOWER_LEG,
        "r_lower_leg" to AtlasPartSlot.R_LOWER_LEG,
        "rightlowerleg" to AtlasPartSlot.R_LOWER_LEG,
        "leg_lower" to AtlasPartSlot.R_LOWER_LEG,
        "calf_r" to AtlasPartSlot.R_LOWER_LEG,
        "l_lowerleg" to AtlasPartSlot.L_LOWER_LEG,
        "l_lower_leg" to AtlasPartSlot.L_LOWER_LEG,
        "leftlowerleg" to AtlasPartSlot.L_LOWER_LEG,
        "l_leg_lower" to AtlasPartSlot.L_LOWER_LEG,
        "calf_l" to AtlasPartSlot.L_LOWER_LEG,
        "r_foot" to AtlasPartSlot.R_FOOT,
        "rightfoot" to AtlasPartSlot.R_FOOT,
        "foot_r" to AtlasPartSlot.R_FOOT,
        "foot" to AtlasPartSlot.R_FOOT,
        "l_foot" to AtlasPartSlot.L_FOOT,
        "leftfoot" to AtlasPartSlot.L_FOOT,
        "foot_l" to AtlasPartSlot.L_FOOT,
        "r_hand" to AtlasPartSlot.HAND_OPEN,
        "righthand" to AtlasPartSlot.HAND_OPEN,
        "hand_r" to AtlasPartSlot.HAND_OPEN,
        "hand" to AtlasPartSlot.HAND_OPEN,
        "l_hand" to AtlasPartSlot.L_HAND_OPEN,
        "lefthand" to AtlasPartSlot.L_HAND_OPEN,
        "hand_l" to AtlasPartSlot.L_HAND_OPEN
    )

    private val slotIdRegex = Regex("""\bid\s*=\s*["']slot_[^"']+["']""", RegexOption.IGNORE_CASE)
    private val headGroupRegex = Regex("""<g\b[^>]*\bid\s*=\s*["']head["']""", RegexOption.IGNORE_CASE)
    private val torsoGroupRegex = Regex("""<g\b[^>]*\bid\s*=\s*["'](chest|torso)["']""", RegexOption.IGNORE_CASE)

    /**
     * Returns true iff [svg] is a raw assembled character SVG containing `Head` and (`Chest` or `Torso`)
     * groups WITHOUT any pre-existing `slot_*` atlas groups.
     */
    fun isRawAssembledPivotSvg(svg: String?): Boolean {
        if (svg.isNullOrBlank()) return false
        if (slotIdRegex.containsMatchIn(svg)) return false
        return headGroupRegex.containsMatchIn(svg) && torsoGroupRegex.containsMatchIn(svg)
    }

    /**
     * Converts a raw assembled `data-pivot` SVG into a crisp 2048×2048 36-Slot `studio_v1`
     * vector atlas SVG with exact `data-rig-geo`, preserving `<defs>` and putting transforms
     * strictly on an inner `<g transform="...">` inside `<g id="slot_...">`.
     */
    fun convertAssembledSvgToStudioAtlas(
        svg: String,
        name: String = "ConvertedHero"
    ): AssembledSvgConversionResult {
        if (!isRawAssembledPivotSvg(svg)) {
            val detected = AtlasSchemaEngine.detectSchemaFromSvg(svg)
            return AssembledSvgConversionResult(
                converted = false,
                atlasSvg = svg,
                schema = detected,
                rigGeo = emptyMap(),
                packedSlots = emptyList(),
                message = "SVG is already a slotted atlas (${detected.displayName})."
            )
        }

        val defsBlock = extractDefsBlock(svg)
        val extractedParts = extractNamedGroups(svg)
        if (extractedParts.isEmpty()) {
            return AssembledSvgConversionResult(
                converted = false,
                atlasSvg = svg,
                schema = AtlasSchemaType.OFFICIAL_FC_30,
                rigGeo = emptyMap(),
                packedSlots = emptyList(),
                message = "No recognizable character groups found in assembled SVG."
            )
        }

        // Deduplicate by targetSlot (first match wins)
        val bySlot = LinkedHashMap<AtlasPartSlot, AssembledSvgPart>()
        for (part in extractedParts) {
            if (part.targetSlot !in bySlot) {
                bySlot[part.targetSlot] = part
            }
        }

        // Compute exact data-rig-geo proportions from source coordinates & data-pivot positions
        val rigGeo = computeRigGeo(bySlot)
        val rigGeoJson = buildString {
            append('{')
            rigGeo.entries.forEachIndexed { i, (k, v) ->
                if (i > 0) append(',')
                append('"').append(k).append("\":").append(String.format(Locale.US, "%.2f", v))
            }
            append('}')
        }
        val escapedGeoAttr = rigGeoJson.replace("\"", "&quot;")
        val cleanName = name.replace("\"", "").replace("<", "").replace(">", "").ifBlank { "ConvertedHero" }

        val sb = StringBuilder(svg.length + 4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" " +
                "viewBox=\"0 0 2048 2048\" width=\"2048\" height=\"2048\" " +
                "data-schema=\"studio_v1\" data-name=\"$cleanName\" data-rig-geo=\"$escapedGeoAttr\">\n"
        )
        if (defsBlock.isNotBlank()) {
            sb.append("  ").append(defsBlock).append("\n")
        }

        for ((slot, part) in bySlot) {
            val slotId = AtlasSchemaEngine.slotIdForSchema(slot, AtlasSchemaType.STUDIO_V1_36)
            val box: AtlasSlotBox = AtlasSchemaEngine.boxForSlot(slot, AtlasSchemaType.STUDIO_V1_36)
            val padW = box.w * 0.90f
            val padH = box.h * 0.90f
            val scale = min(padW / part.width, padH / part.height).coerceIn(0.05f, 30f)
            val cxSrc = (part.minX + part.maxX) * 0.5f
            val cySrc = (part.minY + part.maxY) * 0.5f
            val cxDst = box.x + box.w * 0.5f
            val cyDst = box.y + box.h * 0.5f

            // STRICT INVARIANT: <g id="slot_..."> NEVER carries transform; inner <g> holds transform!
            sb.append("  <g id=\"").append(slotId).append("\">\n")
            sb.append(
                String.format(
                    Locale.US,
                    "    <g transform=\"translate(%.2f, %.2f) scale(%.4f) translate(%.2f, %.2f)\">\n",
                    cxDst, cyDst, scale, -cxSrc, -cySrc
                )
            )
            sb.append("      ").append(part.innerMarkup.trim()).append("\n")
            sb.append("    </g>\n")
            sb.append("  </g>\n")
        }

        sb.append("</svg>\n")
        return AssembledSvgConversionResult(
            converted = true,
            atlasSvg = sb.toString(),
            schema = AtlasSchemaType.STUDIO_V1_36,
            rigGeo = rigGeo,
            packedSlots = bySlot.keys.toList(),
            message = "Auto-converted assembled SVG into 36-Slot studio_v1 Atlas (${bySlot.size} vector parts packed)."
        )
    }

    private fun extractDefsBlock(svg: String): String {
        val m = Regex("""<defs\b[^>]*>[\s\S]*?</defs>""", RegexOption.IGNORE_CASE).find(svg)
        return m?.value?.trim().orEmpty()
    }

    /**
     * Scans `<g ... id="...">...</g>` elements cleanly with balanced nested `<g>` tag counting.
     */
    private fun extractNamedGroups(svg: String): List<AssembledSvgPart> {
        val results = mutableListOf<AssembledSvgPart>()
        val openG = Regex("""<g\b([^>]*)>""", RegexOption.IGNORE_CASE)
        val idAttr = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val pivotAttr = Regex("""\bdata-pivot\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        var searchIdx = 0
        while (searchIdx < svg.length) {
            val match = openG.find(svg, searchIdx) ?: break
            val attrs = match.groupValues[1]
            val idMatch = idAttr.find(attrs)
            if (idMatch == null) {
                searchIdx = match.range.last + 1
                continue
            }
            val rawId = idMatch.groupValues[1].trim()
            val normalizedId = rawId.lowercase().replace("-", "_")
            val targetSlot = groupIdToSlot[normalizedId] ?: groupIdToSlot[normalizedId.replace("_", "")]
            if (targetSlot == null) {
                searchIdx = match.range.last + 1
                continue
            }

            // Find matching closing </g> using nested depth counter
            val innerStart = match.range.last + 1
            val closeStart = findMatchingGroupClose(svg, innerStart)
            if (closeStart < 0) {
                searchIdx = innerStart
                continue
            }
            val innerMarkup = svg.substring(innerStart, closeStart)
            val pivotVals = pivotAttr.find(attrs)?.groupValues?.get(1)
                ?.split(Regex("[\\s,]+"))
                ?.mapNotNull { it.toFloatOrNull() }
            val pivotX = pivotVals?.getOrNull(0)
            val pivotY = pivotVals?.getOrNull(1)

            val bounds = estimateSvgMarkupBounds(innerMarkup, pivotX, pivotY)
            results += AssembledSvgPart(
                sourceId = rawId,
                targetSlot = targetSlot,
                innerMarkup = innerMarkup,
                pivotX = pivotX,
                pivotY = pivotY,
                minX = bounds[0],
                minY = bounds[1],
                maxX = bounds[2],
                maxY = bounds[3]
            )
            // Advance past this matched group's closing tag to avoid duplicating nested children
            searchIdx = closeStart + 4
        }
        return results
    }

    private fun findMatchingGroupClose(svg: String, startIndex: Int): Int {
        var depth = 1
        var i = startIndex
        val len = svg.length
        while (i < len) {
            val nextLt = svg.indexOf('<', i)
            if (nextLt < 0) return -1
            if (svg.regionMatches(nextLt, "</g>", 0, 4, ignoreCase = true) ||
                svg.regionMatches(nextLt, "</g ", 0, 4, ignoreCase = true)
            ) {
                depth--
                if (depth == 0) return nextLt
                i = nextLt + 4
            } else if ((svg.regionMatches(nextLt, "<g>", 0, 3, ignoreCase = true) ||
                    svg.regionMatches(nextLt, "<g ", 0, 3, ignoreCase = true))
            ) {
                val tagEnd = svg.indexOf('>', nextLt)
                if (tagEnd < 0) return -1
                val selfClosing = svg[tagEnd - 1] == '/'
                if (!selfClosing) depth++
                i = tagEnd + 1
            } else {
                i = nextLt + 1
            }
        }
        return -1
    }

    /**
     * Estimates bounding box `[minX, minY, maxX, maxY]` from SVG primitives (`rect`, `circle`,
     * `ellipse`, `line`, `polygon`, `polyline`, and `path d="..."` absolute coordinates).
     */
    internal fun estimateSvgMarkupBounds(
        markup: String,
        fallbackPivotX: Float? = null,
        fallbackPivotY: Float? = null
    ): FloatArray {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        fun include(x: Float, y: Float) {
            if (!x.isFinite() || !y.isFinite()) return
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        // <rect x="..." y="..." width="..." height="...">
        Regex("""<rect\b([^>]+)>""", RegexOption.IGNORE_CASE).findAll(markup).forEach { m ->
            val a = m.groupValues[1]
            val x = attrFloat(a, "x") ?: 0f
            val y = attrFloat(a, "y") ?: 0f
            val w = attrFloat(a, "width") ?: 0f
            val h = attrFloat(a, "height") ?: 0f
            if (w > 0f && h > 0f) {
                include(x, y)
                include(x + w, y + h)
            }
        }

        // <circle cx="..." cy="..." r="...">
        Regex("""<circle\b([^>]+)>""", RegexOption.IGNORE_CASE).findAll(markup).forEach { m ->
            val a = m.groupValues[1]
            val cx = attrFloat(a, "cx") ?: 0f
            val cy = attrFloat(a, "cy") ?: 0f
            val r = attrFloat(a, "r") ?: 0f
            if (r > 0f) {
                include(cx - r, cy - r)
                include(cx + r, cy + r)
            }
        }

        // <ellipse cx="..." cy="..." rx="..." ry="...">
        Regex("""<ellipse\b([^>]+)>""", RegexOption.IGNORE_CASE).findAll(markup).forEach { m ->
            val a = m.groupValues[1]
            val cx = attrFloat(a, "cx") ?: 0f
            val cy = attrFloat(a, "cy") ?: 0f
            val rx = attrFloat(a, "rx") ?: 0f
            val ry = attrFloat(a, "ry") ?: 0f
            if (rx > 0f && ry > 0f) {
                include(cx - rx, cy - ry)
                include(cx + rx, cy + ry)
            }
        }

        // <polygon/polyline points="...">
        Regex("""points\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).findAll(markup).forEach { m ->
            val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(m.groupValues[1]).mapNotNull { it.value.toFloatOrNull() }.toList()
            var i = 0
            while (i + 1 < nums.size) {
                include(nums[i], nums[i + 1])
                i += 2
            }
        }

        // <path d="..."> coordinate sampling (supports M/L/C/Q/S/T/H/V + relative lowercase)
        Regex("""\bd\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).findAll(markup).forEach { m ->
            samplePathBounds(m.groupValues[1], ::include)
        }

        if (!minX.isFinite() || !maxX.isFinite() || maxX <= minX || maxY <= minY) {
            val px = fallbackPivotX ?: 100f
            val py = fallbackPivotY ?: 100f
            return floatArrayOf(px - 40f, py - 40f, px + 40f, py + 40f)
        }
        // Small stroke margin
        return floatArrayOf(minX - 4f, minY - 4f, maxX + 4f, maxY + 4f)
    }

    private fun samplePathBounds(d: String, include: (Float, Float) -> Unit) {
        val tokens = Regex("""[MmLlHhVvCcSsQqTtZz]|-?\d*\.?\d+(?:[eE][+-]?\d+)?""").findAll(d).map { it.value }.toList()
        var cmd = ' '
        var curX = 0f
        var curY = 0f
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
                continue
            }
            when (cmd) {
                'M', 'L', 'T' -> {
                    val x = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val y = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    curX = x; curY = y
                    include(curX, curY)
                    i += 2
                    if (cmd == 'M') cmd = 'L'
                }
                'm', 'l', 't' -> {
                    val dx = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val dy = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    curX += dx; curY += dy
                    include(curX, curY)
                    i += 2
                    if (cmd == 'm') cmd = 'l'
                }
                'H' -> {
                    val x = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    curX = x
                    include(curX, curY)
                    i++
                }
                'h' -> {
                    val dx = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    curX += dx
                    include(curX, curY)
                    i++
                }
                'V' -> {
                    val y = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    curY = y
                    include(curX, curY)
                    i++
                }
                'v' -> {
                    val dy = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    curY += dy
                    include(curX, curY)
                    i++
                }
                'Q', 'S' -> {
                    val x1 = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val y1 = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    val x2 = tokens.getOrNull(i + 2)?.toFloatOrNull() ?: break
                    val y2 = tokens.getOrNull(i + 3)?.toFloatOrNull() ?: break
                    include(x1, y1); include(x2, y2)
                    curX = x2; curY = y2
                    i += 4
                }
                'q', 's' -> {
                    val dx1 = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val dy1 = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    val dx2 = tokens.getOrNull(i + 2)?.toFloatOrNull() ?: break
                    val dy2 = tokens.getOrNull(i + 3)?.toFloatOrNull() ?: break
                    include(curX + dx1, curY + dy1)
                    curX += dx2; curY += dy2
                    include(curX, curY)
                    i += 4
                }
                'C' -> {
                    val x1 = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val y1 = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    val x2 = tokens.getOrNull(i + 2)?.toFloatOrNull() ?: break
                    val y2 = tokens.getOrNull(i + 3)?.toFloatOrNull() ?: break
                    val x3 = tokens.getOrNull(i + 4)?.toFloatOrNull() ?: break
                    val y3 = tokens.getOrNull(i + 5)?.toFloatOrNull() ?: break
                    include(x1, y1); include(x2, y2); include(x3, y3)
                    curX = x3; curY = y3
                    i += 6
                }
                'c' -> {
                    val dx1 = tokens.getOrNull(i)?.toFloatOrNull() ?: break
                    val dy1 = tokens.getOrNull(i + 1)?.toFloatOrNull() ?: break
                    val dx2 = tokens.getOrNull(i + 2)?.toFloatOrNull() ?: break
                    val dy2 = tokens.getOrNull(i + 3)?.toFloatOrNull() ?: break
                    val dx3 = tokens.getOrNull(i + 4)?.toFloatOrNull() ?: break
                    val dy3 = tokens.getOrNull(i + 5)?.toFloatOrNull() ?: break
                    include(curX + dx1, curY + dy1)
                    include(curX + dx2, curY + dy2)
                    curX += dx3; curY += dy3
                    include(curX, curY)
                    i += 6
                }
                else -> i++
            }
        }
    }

    private fun attrFloat(attrs: String, name: String): Float? {
        val m = Regex("""\b$name\s*=\s*["']\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(attrs)
        return m?.groupValues?.get(1)?.toFloatOrNull()
    }

    private fun computeRigGeo(parts: Map<AtlasPartSlot, AssembledSvgPart>): Map<String, Float> {
        val geo = LinkedHashMap<String, Float>()
        val torso = parts[AtlasPartSlot.CHEST_BODY]
        val head = parts[AtlasPartSlot.HEAD]
        val rUpperArm = parts[AtlasPartSlot.R_UPPER_ARM]
        val lUpperArm = parts[AtlasPartSlot.L_UPPER_ARM]
        val rLowerArm = parts[AtlasPartSlot.R_LOWER_ARM]
        val rUpperLeg = parts[AtlasPartSlot.R_UPPER_LEG]
        val lUpperLeg = parts[AtlasPartSlot.L_UPPER_LEG]
        val rLowerLeg = parts[AtlasPartSlot.R_LOWER_LEG]

        if (head != null) {
            geo["headW"] = head.width
            geo["headH"] = head.height
        }
        if (torso != null) {
            geo["torsoW"] = torso.width
            geo["torsoH"] = torso.height
        }
        val armU = rUpperArm ?: lUpperArm
        if (armU != null) {
            geo["upperArmLen"] = ConcentricBallJointMath.computeBallSpan(armU.width, armU.height)
        }
        if (rLowerArm != null) {
            geo["lowerArmLen"] = ConcentricBallJointMath.computeBallSpan(rLowerArm.width, rLowerArm.height)
        }
        val legU = rUpperLeg ?: lUpperLeg
        if (legU != null) {
            geo["upperLegLen"] = ConcentricBallJointMath.computeBallSpan(legU.width, legU.height)
        }
        if (rLowerLeg != null) {
            geo["lowerLegLen"] = ConcentricBallJointMath.computeBallSpan(rLowerLeg.width, rLowerLeg.height)
        }
        if (rUpperArm?.pivotX != null && lUpperArm?.pivotX != null) {
            geo["shoulderSpread"] = max(8f, kotlin.math.abs(rUpperArm.pivotX - lUpperArm.pivotX) * 0.5f)
        }
        if (rUpperLeg?.pivotX != null && lUpperLeg?.pivotX != null) {
            geo["hipSpread"] = max(6f, kotlin.math.abs(rUpperLeg.pivotX - lUpperLeg.pivotX) * 0.5f)
        }
        return geo
    }
}
