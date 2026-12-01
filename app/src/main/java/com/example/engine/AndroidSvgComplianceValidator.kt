package com.example.engine

import com.example.model.AtlasPartSlot
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType

enum class SvgComplianceSeverity {
    PASS,
    WARNING,
    ERROR
}

data class SvgComplianceIssue(
    val ruleId: String,
    val title: String,
    val detail: String,
    val severity: SvgComplianceSeverity
)

data class SvgComplianceReport(
    val passed: Boolean,
    val scorePercent: Int,
    val issues: List<SvgComplianceIssue>,
    val slotCount: Int,
    val detectedSchema: AtlasSchemaType,
    val viewBox: String?
)

/**
 * Pure-Kotlin AndroidSVG 1.4 Compliance Validator.
 *
 * Audits SVG character atlases offline for:
 * 1. Well-formed `<svg>...</svg>` structure and balanced `<g>` groups.
 * 2. Valid `viewBox` (`0 0 2048 2048` canonical atlas coordinates).
 * 3. Zero forbidden tags (`<script>`, `<foreignObject>`, `<filter>`).
 * 4. Zero CSS `rgba(...)` in `fill`/`stroke`/`stop-color` (must use hex + `fill-opacity`/`stroke-opacity`).
 * 5. Dual `href` AND `xlink:href` on Base64 PNG `<image>` elements (AndroidSVG 1.4 compatibility).
 * 6. Do-Not-Undo Invariant: zero `transform=` attribute directly on `<g id="slot_...">` wrappers.
 * 7. Recognized slot count & dual-schema auto-detection (`studio_v1` 36-slot vs `official_fc` 30-slot).
 */
object AndroidSvgComplianceValidator {

    private val VIEWBOX_REGEX = Regex("""viewBox\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val FORBIDDEN_SCRIPT_REGEX = Regex("""<\s*script\b""", RegexOption.IGNORE_CASE)
    private val FORBIDDEN_FOREIGN_REGEX = Regex("""<\s*foreignObject\b""", RegexOption.IGNORE_CASE)
    private val FORBIDDEN_FILTER_REGEX = Regex("""<\s*filter\b""", RegexOption.IGNORE_CASE)
    private val CSS_RGBA_REGEX = Regex("""(?:fill|stroke|stop-color)\s*(?:=\s*["']|:\s*)rgba\s*\(""", RegexOption.IGNORE_CASE)
    private val IMAGE_TAG_REGEX = Regex("""<image\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SLOT_GROUP_TAG_REGEX = Regex("""<g\b[^>]*\bid\s*=\s*["'](slot_[^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val GROUP_OPEN_REGEX = Regex("""<g\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val GROUP_CLOSE_REGEX = Regex("""</g\s*>""", RegexOption.IGNORE_CASE)

    fun validate(svgText: String?): SvgComplianceReport {
        val issues = ArrayList<SvgComplianceIssue>()
        if (svgText.isNullOrBlank()) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "xml_empty",
                    title = "Missing SVG Document",
                    detail = "No SVG content is loaded for this character.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
            return SvgComplianceReport(
                passed = false,
                scorePercent = 0,
                issues = issues,
                slotCount = 0,
                detectedSchema = AtlasSchemaType.OFFICIAL_FC_30,
                viewBox = null
            )
        }

        val trimmed = svgText.trim()
        val detectedSchema = AtlasSchemaEngine.detectSchemaFromSvg(trimmed)

        // Rule 1: XML root & balanced <g> tags
        val hasSvgOpen = Regex("""<\s*svg\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val hasSvgClose = Regex("""</\s*svg\s*>""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val openGCount = GROUP_OPEN_REGEX.findAll(trimmed).count { !it.value.trimEnd().endsWith("/>") }
        val closeGCount = GROUP_CLOSE_REGEX.findAll(trimmed).count()
        if (!hasSvgOpen || !hasSvgClose) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "xml_root",
                    title = "Malformed <svg> Root",
                    detail = "Document must start with <svg ...> and close with </svg>.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else if (openGCount != closeGCount) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "xml_groups_balanced",
                    title = "Unbalanced <g> Tags",
                    detail = "Found $openGCount opening <g> tags and $closeGCount closing </g> tags.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "xml_well_formed",
                    title = "Well-Formed SVG XML",
                    detail = "Root <svg> and all $openGCount <g> groups are cleanly balanced.",
                    severity = SvgComplianceSeverity.PASS
                )
            )
        }

        // Rule 2: viewBox="0 0 2048 2048"
        val viewBoxVal = VIEWBOX_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        val vbParts = viewBoxVal?.split(Regex("""[\s,]+"""))?.mapNotNull { it.toFloatOrNull() }
        if (vbParts == null || vbParts.size != 4 || vbParts[2] <= 0f || vbParts[3] <= 0f) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "viewbox_missing",
                    title = "Missing or Invalid viewBox",
                    detail = "Atlas SVG should declare viewBox=\"0 0 2048 2048\" for crisp scaling.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else if (vbParts[0] == 0f && vbParts[1] == 0f && vbParts[2] == 2048f && vbParts[3] == 2048f) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "viewbox_2048",
                    title = "Canonical 2048×2048 viewBox",
                    detail = "viewBox=\"$viewBoxVal\" matches native FrameCraft atlas precision.",
                    severity = SvgComplianceSeverity.PASS
                )
            )
        } else {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "viewbox_nonstandard",
                    title = "Non-Standard viewBox ($viewBoxVal)",
                    detail = "Canonical atlas viewBox is \"0 0 2048 2048\"; non-2048 sheets will be rescaled.",
                    severity = SvgComplianceSeverity.WARNING
                )
            )
        }

        // Rule 3: Forbidden tags (<script>, <foreignObject>, <filter>)
        val forbiddenHits = ArrayList<String>()
        if (FORBIDDEN_SCRIPT_REGEX.containsMatchIn(trimmed)) forbiddenHits.add("<script>")
        if (FORBIDDEN_FOREIGN_REGEX.containsMatchIn(trimmed)) forbiddenHits.add("<foreignObject>")
        if (FORBIDDEN_FILTER_REGEX.containsMatchIn(trimmed)) forbiddenHits.add("<filter>")
        if (forbiddenHits.isNotEmpty()) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "forbidden_tags",
                    title = "Unsupported AndroidSVG Tags",
                    detail = "Remove ${forbiddenHits.joinToString(", ")} — unsupported or unsafe in AndroidSVG 1.4.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "no_forbidden_tags",
                    title = "Zero Forbidden Tags",
                    detail = "No <script>, <foreignObject>, or <filter> elements detected.",
                    severity = SvgComplianceSeverity.PASS
                )
            )
        }

        // Rule 4: Zero CSS rgba() in fill/stroke/stop-color
        val rgbaMatches = CSS_RGBA_REGEX.findAll(trimmed).count()
        if (rgbaMatches > 0) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "no_css_rgba",
                    title = "CSS rgba() Detected ($rgbaMatches)",
                    detail = "AndroidSVG 1.4 ignores CSS rgba() in fill/stroke/stop-color; use #RRGGBB + fill-opacity.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "hex_opacity_clean",
                    title = "Hex Colors Only (No CSS rgba())",
                    detail = "All color attributes are AndroidSVG 1.4 hex-compatible.",
                    severity = SvgComplianceSeverity.PASS
                )
            )
        }

        // Rule 5: Dual href AND xlink:href on Base64 PNG <image> elements
        val imageTags = IMAGE_TAG_REGEX.findAll(trimmed).map { it.value }.toList()
        if (imageTags.isNotEmpty()) {
            var missingDual = 0
            for (tag in imageTags) {
                val hasBase64 = tag.contains("data:image/", ignoreCase = true)
                if (!hasBase64) continue
                val hasHref = Regex("""(?<!xlink:)\bhref\s*=""").containsMatchIn(tag)
                val hasXlinkHref = Regex("""\bxlink:href\s*=""").containsMatchIn(tag)
                if (!hasHref || !hasXlinkHref) missingDual++
            }
            if (missingDual > 0) {
                issues.add(
                    SvgComplianceIssue(
                        ruleId = "dual_image_href",
                        title = "Missing Dual href + xlink:href ($missingDual image(s))",
                        detail = "Embedded Base64 <image> tags must specify BOTH href=\"...\" and xlink:href=\"...\" for AndroidSVG 1.4.",
                        severity = SvgComplianceSeverity.ERROR
                    )
                )
            } else {
                issues.add(
                    SvgComplianceIssue(
                        ruleId = "dual_image_href_ok",
                        title = "Dual href + xlink:href Verified",
                        detail = "All ${imageTags.size} embedded <image> element(s) carry dual AndroidSVG attributes.",
                        severity = SvgComplianceSeverity.PASS
                    )
                )
            }
        }

        // Rule 6: Do-Not-Undo invariant (zero transform= directly on <g id="slot_...">) + slot audit
        val recognizedSlots = LinkedHashSet<AtlasPartSlot>()
        val slotTransformViolations = ArrayList<String>()
        for (match in SLOT_GROUP_TAG_REGEX.findAll(trimmed)) {
            val tag = match.value
            val slotId = match.groupValues[1]
            AtlasSchemaEngine.resolveSlotFromAnyId(slotId)?.let { recognizedSlots.add(it) }
            if (Regex("""\btransform\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(tag)) {
                slotTransformViolations.add(slotId)
            }
        }
        if (slotTransformViolations.isNotEmpty()) {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "slot_group_transform",
                    title = "Transform on Outer Slot <g> (${slotTransformViolations.size})",
                    detail = "Move transform to an inner <g> wrapper inside ${slotTransformViolations.take(4).joinToString(", ")} to preserve bounding box alignment.",
                    severity = SvgComplianceSeverity.ERROR
                )
            )
        } else {
            issues.add(
                SvgComplianceIssue(
                    ruleId = "slot_group_clean",
                    title = "Clean Outer Slot Wrappers",
                    detail = "Zero outer <g id=\"slot_...\"> transform violations (${recognizedSlots.size} slots recognized).",
                    severity = SvgComplianceSeverity.PASS
                )
            )
        }

        val errorCount = issues.count { it.severity == SvgComplianceSeverity.ERROR }
        val warningCount = issues.count { it.severity == SvgComplianceSeverity.WARNING }
        val score = (100 - errorCount * 20 - warningCount * 8).coerceIn(0, 100)

        return SvgComplianceReport(
            passed = errorCount == 0,
            scorePercent = score,
            issues = issues,
            slotCount = recognizedSlots.size,
            detectedSchema = detectedSchema,
            viewBox = viewBoxVal
        )
    }
}
