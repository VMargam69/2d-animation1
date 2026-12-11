package com.example.engine

import com.example.model.SceneParticleType
import com.example.model.SceneVfxConfig
import com.example.model.WeatherParticleStyle
import com.example.model.WorldCustomAssetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldStoryPackCatalogTest {

    @Test
    fun catalog_has66UniqueRealisticWorldPresets_and6LiveParticleTriggers() {
        val presets = WorldStoryPackCatalog.presets
        assertTrue("Expected >= 60 presets, got ${presets.size}", presets.size >= 60)
        assertEquals(66, presets.size)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)

        // Every category must be populated
        for (cat in WorldStoryPackCategory.entries) {
            assertTrue(
                "Category $cat must have presets",
                WorldStoryPackCatalog.presetsIn(cat).isNotEmpty()
            )
        }

        // All 6 quick live particle presets exist with unique IDs
        assertEquals(6, WorldStoryPackCatalog.liveParticlePresets.size)
        assertEquals(6, WorldStoryPackCatalog.liveParticlePresets.map { it.id }.toSet().size)
    }

    @Test
    fun all72SvgVectors_areAndroidSvg14Compliant_safe_andNonEmpty() {
        val allIds = WorldStoryPackCatalog.presets.map { it.id } +
            WorldStoryPackCatalog.liveParticlePresets.map { it.svgId }

        assertEquals(72, allIds.size)
        for (id in allIds) {
            val xml = WorldStoryPackCatalog.getSvgXml(id)
            assertNotNull("Missing SVG XML for preset '$id'", xml)
            val safeXml = xml!!
            assertTrue("SVG '$id' failed safety check", SvgAtlasRenderer.isSafeSvgContent(safeXml))
            assertTrue("SVG '$id' must declare viewBox", safeXml.contains("viewBox=\"0 0 256 256\""))
            assertFalse("SVG '$id' must not use unsupported <filter>", safeXml.contains("<filter", ignoreCase = true))
            assertFalse("SVG '$id' must not use rgba() unsupported by AndroidSVG 1.4", safeXml.contains("rgba(", ignoreCase = true))
        }
    }

    @Test
    fun createWorldLayer_staggersPositions_andSearchFiltersAccurately() {
        val house = WorldStoryPackCatalog.byId("village_house")!!
        val l1 = WorldStoryPackCatalog.createWorldLayer(house, 0)
        val l2 = WorldStoryPackCatalog.createWorldLayer(house, 1)
        assertEquals(WorldCustomAssetKind.SVG, l1.kind)
        assertTrue("Spawned layer must embed valid SVG", !l1.inlineSvgXml.isNullOrBlank())
        assertTrue("Repeated spawns must stagger horizontally", l1.x != l2.x)

        val autoMatches = WorldStoryPackCatalog.search("rickshaw", null)
        assertTrue(autoMatches.any { it.id == "auto_rickshaw" })

        val cowMatches = WorldStoryPackCatalog.search("cow", WorldStoryPackCategory.ANIMALS)
        assertTrue(cowMatches.any { it.id == "desi_cow" })
    }

    @Test
    fun liveParticlePresets_toggleVfxStateCleanlyOnAndOff() {
        val rain = WorldStoryPackCatalog.liveParticlePresets.first { it.id == "p_rain" }
        var cfg = SceneVfxConfig()
        assertFalse(rain.isActiveIn(cfg))
        cfg = rain.toggleIn(cfg)
        assertTrue(rain.isActiveIn(cfg))
        assertEquals(SceneParticleType.RAIN, cfg.particleType)
        cfg = rain.toggleIn(cfg)
        assertFalse(rain.isActiveIn(cfg))
        assertEquals(SceneParticleType.NONE, cfg.particleType)

        val leaves = WorldStoryPackCatalog.liveParticlePresets.first { it.id == "p_leaves" }
        cfg = leaves.toggleIn(cfg)
        assertTrue(leaves.isActiveIn(cfg))
        assertEquals(WeatherParticleStyle.FALLING_LEAVES, cfg.weatherConfig.style)
        cfg = leaves.toggleIn(cfg)
        assertFalse(leaves.isActiveIn(cfg))
    }
}
