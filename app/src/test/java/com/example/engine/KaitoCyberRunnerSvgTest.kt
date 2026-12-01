package com.example.engine

import com.example.data.KaitoCyberRunnerSvgCatalog
import com.example.model.AtlasPoseTemplate
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType
import com.example.model.CharacterOrientation
import com.example.model.SpriteAtlasRigConfig
import org.junit.Assert.*
import org.junit.Test

class KaitoCyberRunnerSvgTest {

    @Test
    fun allFiveAnglesPassAndroidSvgCompliance100Percent() {
        for (orientation in CharacterOrientation.entries) {
            val svg = KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(orientation)
            val report = AndroidSvgComplianceValidator.validate(svg)
            assertTrue(
                "Expected Kaito $orientation SVG to pass AndroidSVG 1.4 compliance, issues: ${report.issues}",
                report.passed
            )
            assertEquals("Expected 100% score for $orientation", 100, report.scorePercent)
            assertEquals("Expected STUDIO_V1_36 schema for $orientation", AtlasSchemaType.STUDIO_V1_36, report.detectedSchema)
            assertTrue(
                "Expected all 34+ named studio_v1 slot groups in $orientation, found ${report.slotCount}",
                report.slotCount >= 34
            )
            assertFalse("Zero CSS rgba() allowed in $orientation", svg.contains("rgba(", ignoreCase = true))
        }
    }

    @Test
    fun resolveAngleAtlasPathSwitchesAllFiveDirectionsOnlyForKaito() {
        val baseKaito = KaitoCyberRunnerSvgCatalog.assetUriForOrientation(CharacterOrientation.FRONT)
        assertEquals(
            "asset://characters/hd_kaito_cyberrunner/atlas.svg",
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(baseKaito, CharacterOrientation.FRONT)
        )
        assertEquals(
            "asset://characters/hd_kaito_cyberrunner/atlas_34_front.svg",
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(baseKaito, CharacterOrientation.THREE_QUARTER_FRONT)
        )
        assertEquals(
            "asset://characters/hd_kaito_cyberrunner/atlas_side.svg",
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(baseKaito, CharacterOrientation.SIDE)
        )
        assertEquals(
            "asset://characters/hd_kaito_cyberrunner/atlas_34_back.svg",
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(baseKaito, CharacterOrientation.THREE_QUARTER_BACK)
        )
        assertEquals(
            "asset://characters/hd_kaito_cyberrunner/atlas_back.svg",
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(baseKaito, CharacterOrientation.BACK)
        )

        val arjunPath = "asset://characters/hd_arjun_hero/atlas.svg"
        assertEquals(
            arjunPath,
            KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(arjunPath, CharacterOrientation.SIDE)
        )
    }

    @Test
    fun directionalAnglesProduceDistinctArtworkAndValidRigConfig() {
        val front = KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(CharacterOrientation.FRONT)
        val side = KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(CharacterOrientation.SIDE)
        val back = KaitoCyberRunnerSvgCatalog.generateAngleAtlasSvg(CharacterOrientation.BACK)
        assertNotEquals(front, side)
        assertNotEquals(front, back)
        assertNotEquals(side, back)

        val rigConfig = KaitoCyberRunnerSvgCatalog.buildRigConfig(CharacterOrientation.THREE_QUARTER_FRONT)
        assertEquals(AtlasSchemaType.STUDIO_V1_36, rigConfig.resolvedSchema)
        assertTrue(rigConfig.isSvgMode)
        assertEquals(2048, rigConfig.resolutionPx)
        assertFalse(rigConfig.inlineAtlasSvg.isNullOrBlank())
        assertEquals(5, rigConfig.angleAtlasPaths.size)
        assertTrue(rigConfig.hasMultiAngleAtlases)
    }

    @Test
    fun fiveAnglePoseTemplatesMapAllOrientationsAndLegacyBackSide() {
        assertEquals(5, AtlasPoseTemplate.entries.size)
        for (orient in CharacterOrientation.entries) {
            val pose = AtlasPoseTemplate.fromOrientation(orient)
            assertEquals(orient, pose.defaultOrientation)
            assertEquals(pose, AtlasPoseTemplate.fromId(pose.id))
        }
        // Backward compatibility with legacy 3-angle saved projects/JSON
        assertEquals(AtlasPoseTemplate.SIDE, AtlasPoseTemplate.fromId("back_side"))
    }

    @Test
    fun svgNormalizerRewritesRgbaAndBareHrefForAndroidSvg14() {
        val raw = """
            <svg viewBox="0 0 100 100">
              <defs>
                <linearGradient id="g1"><stop offset="0%" stop-color="rgba(56, 189, 248, 0.5)"/></linearGradient>
              </defs>
              <rect x="0" y="0" width="50" height="50" fill="rgba(255, 16, 32, 0.75)" stroke="rgba(0,0,0,0.4)"/>
              <use href="#g1"/>
            </svg>
        """.trimIndent()
        val normalized = SvgAtlasRenderer.normalizeSvgForAndroidSvg(raw)
        assertFalse("Should strip all rgba()", normalized.contains("rgba(", ignoreCase = true))
        assertTrue("Should inject xmlns", normalized.contains("xmlns=\"http://www.w3.org/2000/svg\""))
        assertTrue("Should inject xmlns:xlink", normalized.contains("xmlns:xlink=\"http://www.w3.org/1999/xlink\""))
        assertTrue("Should mirror bare href to xlink:href", normalized.contains("xlink:href=\"#g1\""))
        assertTrue("Should convert fill rgba to hex", normalized.contains("fill=\"#FF1020\""))
        assertTrue("Should emit fill-opacity", normalized.contains("fill-opacity=\"0.75\""))
        assertTrue("Should emit stop-opacity", normalized.contains("stop-opacity=\"0.5\""))
    }

    @Test
    fun studioV1BoxesHaveZeroPairwiseOverlap() {
        val boxes = AtlasSchemaEngine.STUDIO_V1_BOXES.entries.toList()
        assertEquals(36, boxes.size)
        for (i in boxes.indices) {
            val (slotA, boxA) = boxes[i]
            assertTrue("Box $slotA must stay inside 2048px canvas", boxA.x >= 0f && boxA.y >= 0f && boxA.x + boxA.w <= 2048f && boxA.y + boxA.h <= 2048f)
            for (j in i + 1 until boxes.size) {
                val (slotB, boxB) = boxes[j]
                val overlapsX = boxA.x < (boxB.x + boxB.w) && (boxA.x + boxA.w) > boxB.x
                val overlapsY = boxA.y < (boxB.y + boxB.h) && (boxA.y + boxA.h) > boxB.y
                assertFalse(
                    "STUDIO_V1_BOXES overlap between $slotA ($boxA) and $slotB ($boxB)",
                    overlapsX && overlapsY
                )
            }
        }
    }

    @Test
    fun universalMultiAngleConfigResolvesAndDiscoversAllFiveAngles() {
        val customCfg = SpriteAtlasRigConfig(
            poseTemplate = AtlasPoseTemplate.FRONT,
            importedFullSheetPath = "/data/front.svg"
        ).withAngleAtlas(CharacterOrientation.FRONT, "/data/front.svg")
            .withAngleAtlas(CharacterOrientation.SIDE, "/data/side.svg")
            .withAngleAtlas(CharacterOrientation.BACK, "/data/back.svg")

        assertTrue(customCfg.hasMultiAngleAtlases)
        assertEquals("/data/front.svg", customCfg.resolveAtlasPathFor(CharacterOrientation.FRONT))
        assertEquals("/data/side.svg", customCfg.resolveAtlasPathFor(CharacterOrientation.SIDE))
        assertEquals("/data/back.svg", customCfg.resolveAtlasPathFor(CharacterOrientation.BACK))
        // Fallback to active sheet when an optional angle isn't assigned yet
        assertEquals("/data/back.svg", customCfg.resolveAtlasPathFor(CharacterOrientation.THREE_QUARTER_FRONT))

        val discovered = CharacterPackImporter.discoverMultiAngleAtlasPaths(
            fileNames = listOf("atlas.svg", "atlas_34_front.svg", "atlas_side.svg", "atlas_34_back.svg", "atlas_back.svg"),
            pathResolver = { "/pack/$it" }
        )
        assertEquals(5, discovered.size)
        assertEquals("/pack/atlas.svg", discovered[CharacterOrientation.FRONT.name])
        assertEquals("/pack/atlas_34_front.svg", discovered[CharacterOrientation.THREE_QUARTER_FRONT.name])
        assertEquals("/pack/atlas_side.svg", discovered[CharacterOrientation.SIDE.name])
        assertEquals("/pack/atlas_34_back.svg", discovered[CharacterOrientation.THREE_QUARTER_BACK.name])
        assertEquals("/pack/atlas_back.svg", discovered[CharacterOrientation.BACK.name])
    }
}

