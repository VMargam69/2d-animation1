package com.example.engine

import com.example.model.AtlasSchemaType
import org.junit.Assert.*
import org.junit.Test

class AndroidSvgComplianceTest {

    @Test
    fun compliantStudioV1SvgPasses100Percent() {
        val validSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 2048 2048" data-schema="studio_v1">
              <g id="slot_head">
                <g transform="translate(40,40)">
                  <circle cx="160" cy="200" r="120" fill="#E8B48A" fill-opacity="1.0" stroke="#18181B" stroke-width="5"/>
                </g>
              </g>
              <g id="slot_torso">
                <image x="580" y="30" width="380" height="450" href="data:image/png;base64,iVBORw0KGgo=" xlink:href="data:image/png;base64,iVBORw0KGgo="/>
              </g>
              <g id="slot_l_hand_open">
                <circle cx="480" cy="1750" r="40" fill="#E8B48A"/>
              </g>
            </svg>
        """.trimIndent()

        val report = AndroidSvgComplianceValidator.validate(validSvg)
        assertTrue("Expected compliant SVG to pass, issues=${report.issues}", report.passed)
        assertEquals(100, report.scorePercent)
        assertEquals(AtlasSchemaType.STUDIO_V1_36, report.detectedSchema)
        assertEquals(3, report.slotCount)
        assertEquals("0 0 2048 2048", report.viewBox)
    }

    @Test
    fun validatorCatchesForbiddenTagsCssRgbaMissingDualHrefAndOuterSlotTransform() {
        val badSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 1000">
              <script>alert(1)</script>
              <filter id="blur"/>
              <g id="slot_head" transform="translate(10,10)">
                <rect x="0" y="0" width="100" height="100" fill="rgba(255,0,0,0.5)"/>
                <image x="0" y="0" width="50" height="50" href="data:image/png;base64,AAAA"/>
              </g>
            </svg>
        """.trimIndent()

        val report = AndroidSvgComplianceValidator.validate(badSvg)
        assertFalse("Non-compliant SVG must fail validation", report.passed)
        val ruleIds = report.issues.filter { it.severity == SvgComplianceSeverity.ERROR }.map { it.ruleId }.toSet()
        assertTrue("Must catch forbidden tags", "forbidden_tags" in ruleIds)
        assertTrue("Must catch CSS rgba()", "no_css_rgba" in ruleIds)
        assertTrue("Must catch missing dual href + xlink:href", "dual_image_href" in ruleIds)
        assertTrue("Must catch transform on outer slot <g>", "slot_group_transform" in ruleIds)
    }

    @Test
    fun validatorCatchesUnbalancedGroupsAndMissingViewBox() {
        val malformed = "<svg><g id=\"slot_head\"><circle cx=\"50\" cy=\"50\" r=\"20\"/></svg>"
        val report = AndroidSvgComplianceValidator.validate(malformed)
        assertFalse(report.passed)
        val ruleIds = report.issues.filter { it.severity == SvgComplianceSeverity.ERROR }.map { it.ruleId }.toSet()
        assertTrue("Must catch unbalanced <g> tags", "xml_groups_balanced" in ruleIds)
        assertTrue("Must catch missing viewBox", "viewbox_missing" in ruleIds)
    }
}
