package com.example.engine

import com.example.model.ProceduralWorld2DConfig
import com.example.model.World2DBiome
import com.example.model.WorldAnimationConfig
import com.example.model.WorldCustomAssetKind
import com.example.model.WorldCustomLayer
import com.example.model.WorldCustomLayerPlane
import com.example.model.WorldLayerAnimType
import com.example.model.WorldScrollMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification suite for ProceduralWorld2DEngine:
 * - 0-24h daylight curve, star alpha, lamp glow & custom sky tint
 * - Sun & Moon arc geometry + manual drag/swipe override
 * - 6-layer strictly increasing parallax depth ordering
 * - Direct touch drag/swipe delta clamping across built-in planes & custom PNG/SVG layers
 */
class ProceduralWorld2DEngineTest {

    @Test
    fun verifyDaylightAndNightSkyTransitions() {
        val midnight = ProceduralWorld2DEngine.computeSkyPalette(0.5f, World2DBiome.CITY_NIGHT)
        val dawn = ProceduralWorld2DEngine.computeSkyPalette(6.1f, World2DBiome.MOUNTAIN_DAWN)
        val noon = ProceduralWorld2DEngine.computeSkyPalette(12.5f, World2DBiome.FOREST_RIVER)
        val golden = ProceduralWorld2DEngine.computeSkyPalette(17.3f, World2DBiome.VILLAGE_COURTYARD)
        val tinted = ProceduralWorld2DEngine.computeSkyPalette(12.5f, World2DBiome.FOREST_RIVER, skyTintHex = "#C084FC")

        assertEquals(0f, midnight.daylightFactor, 0.01f)
        assertTrue("Stars must be bright at midnight", midnight.starAlpha > 0.9f)
        assertTrue("Lamps must glow brightly at midnight", midnight.lampGlowFactor > 0.9f)

        assertEquals(1f, noon.daylightFactor, 0.01f)
        assertEquals("Stars must be invisible at noon", 0f, noon.starAlpha, 0.01f)
        assertEquals("Lamps should be dimmed at noon", 0f, noon.lampGlowFactor, 0.01f)

        assertTrue("Dawn should be mid-transition daylight", dawn.daylightFactor in 0.25f..0.75f)
        assertNotEquals("Golden hour sky must differ distinctly from noon sky", noon.horizonColor, golden.horizonColor)
        assertNotEquals("Custom sky tint hex must shift sky mid color", noon.midSkyColor, tinted.midSkyColor)
    }

    @Test
    fun verifySunAndMoonArcGeometry() {
        val sunrise = ProceduralWorld2DEngine.computeCelestialPosition(6.0f)
        val noon = ProceduralWorld2DEngine.computeCelestialPosition(12.2f)
        val sunset = ProceduralWorld2DEngine.computeCelestialPosition(18.3f)
        val midnight = ProceduralWorld2DEngine.computeCelestialPosition(0.2f)

        assertTrue(sunrise.isSun)
        assertTrue(noon.isSun)
        assertTrue(sunset.isSun)
        assertFalse("Moon must appear at midnight", midnight.isSun)

        assertTrue("Sun travels left-to-right across the sky", sunrise.normX < noon.normX && noon.normX < sunset.normX)
        assertTrue("Sun is highest (smaller normY) at noon than sunrise/sunset", noon.normY < sunrise.normY && noon.normY < sunset.normY)
        assertTrue("Midnight moon elevation should be above horizon", midnight.elevation > 0.5f)
    }

    @Test
    fun verifySixLayerParallaxDepthSeparationAndCameraPan() {
        val depths = ProceduralWorld2DEngine.orderedLayerDepths()
        assertEquals("World builder must define exactly 6 depth planes", 6, depths.size)
        for (i in 0 until depths.lastIndex) {
            assertTrue("Depths must strictly increase from Sky to Foreground", depths[i] < depths[i + 1])
        }
        assertEquals(1.0f, depths[4], 0.001f)
        assertTrue("Foreground foliage must exceed 1.0x stage depth", depths[5] > 1.25f)

        val panRightCam = EvaluatedCamera(x = 0.70f, y = 0.50f, zoom = 1.4f, rotation = 0f)
        val skyCam = ParallaxCameraMath.computeLayerCamera(panRightCam, depths[0])
        val midCam = ParallaxCameraMath.computeLayerCamera(panRightCam, depths[3])
        val stageCam = ParallaxCameraMath.computeLayerCamera(panRightCam, depths[4])
        val fgCam = ParallaxCameraMath.computeLayerCamera(panRightCam, depths[5])

        assertTrue(
            "Panning right must displace Foreground > Stage > Midground > Sky",
            fgCam.x > stageCam.x && stageCam.x > midCam.x && midCam.x > skyCam.x
        )
        assertTrue(
            "Zooming in must scale Foreground > Stage > Midground > Sky",
            fgCam.zoom > stageCam.zoom && stageCam.zoom > midCam.zoom && midCam.zoom > skyCam.zoom
        )
    }

    @Test
    fun verifyDirectWorldDragSwipeAndCustomPngSvgLayers() {
        val customSvg = WorldCustomLayer(
            id = "custom_1",
            name = "MyTemple",
            kind = WorldCustomAssetKind.SVG,
            inlineSvgXml = "<svg viewBox='0 0 100 100'><circle cx='50' cy='50' r='40' fill='#F59E0B'/></svg>",
            plane = WorldCustomLayerPlane.FOREGROUND,
            x = 0.50f,
            y = 0.60f
        )
        val cfgOnlyCustom = ProceduralWorld2DConfig(
            enabled = false,
            biome = World2DBiome.NONE,
            customLayers = listOf(customSvg)
        )
        assertTrue("World must stay active when a visible custom PNG/SVG layer exists", cfgOnlyCustom.isActive)

        // Drag custom SVG layer
        val draggedCustom = ProceduralWorld2DEngine.applyWorldDragDelta(
            cfgOnlyCustom,
            WorldDragTarget.CustomLayer("custom_1", "MyTemple"),
            dxNorm = 0.15f,
            dyNorm = -0.10f
        )
        assertEquals(0.65f, draggedCustom.customLayers.first().x, 0.001f)
        assertEquals(0.50f, draggedCustom.customLayers.first().y, 0.001f)

        // Drag Sun/Moon & verify resolveCelestialPosition honors override
        val draggedSun = ProceduralWorld2DEngine.applyWorldDragDelta(
            ProceduralWorld2DConfig(enabled = true, biome = World2DBiome.VILLAGE_COURTYARD, timeOfDayHours = 12.0f),
            WorldDragTarget.SunMoon,
            dxNorm = 0.20f,
            dyNorm = 0.08f
        )
        val resolvedSun = ProceduralWorld2DEngine.resolveCelestialPosition(draggedSun)
        assertTrue("Sun X should shift right after drag", resolvedSun.normX > 0.60f)

        // Drag Midground & Far Horizon & verify clamping bounds
        val draggedMid = ProceduralWorld2DEngine.applyWorldDragDelta(draggedSun, WorldDragTarget.Midground, 2.0f, -1.0f)
        assertEquals(0.85f, draggedMid.midOffsetX, 0.001f)
        assertEquals(-0.35f, draggedMid.midOffsetY, 0.001f)
    }

    @Test
    fun verifyConfigDefaultsAndAllBiomesValid() {
        val defaultCfg = ProceduralWorld2DConfig()
        assertFalse("Default world config must be off for backward compatibility", defaultCfg.isActive)
        assertEquals(7, World2DBiome.entries.size)

        for (biome in World2DBiome.entries) {
            val active = defaultCfg.copy(enabled = true, biome = biome)
            if (biome == World2DBiome.NONE) {
                assertFalse(active.isActive)
            } else {
                assertTrue(active.isActive)
                val pal = ProceduralWorld2DEngine.computeSkyPalette(biome.defaultTimeOfDay, biome)
                assertTrue(pal.daylightFactor in 0f..1f)
            }
        }
    }

    @Test
    fun verifyWorldAnimationTimelapseScrollAndDrift() {
        // 1. Day -> Night Timelapse interpolation & midnight wrap-around
        val dayToNight = ProceduralWorld2DConfig(
            enabled = true,
            biome = World2DBiome.VILLAGE_COURTYARD,
            timeOfDayHours = 6.0f,
            animation = WorldAnimationConfig(timelapseEnabled = true, timelapseEndHour = 22.0f)
        )
        assertEquals(6.0f, ProceduralWorld2DEngine.evaluateAnimatedTimeOfDay(dayToNight, 0, 101), 0.01f)
        assertEquals(14.0f, ProceduralWorld2DEngine.evaluateAnimatedTimeOfDay(dayToNight, 50, 101), 0.01f)
        assertEquals(22.0f, ProceduralWorld2DEngine.evaluateAnimatedTimeOfDay(dayToNight, 100, 101), 0.01f)

        // Wrap forward across midnight: 18h -> 6h -> midpoint should be 0h (midnight), not 12h (noon)!
        val sunsetToDawn = dayToNight.copy(
            timeOfDayHours = 18.0f,
            animation = WorldAnimationConfig(timelapseEnabled = true, timelapseEndHour = 6.0f)
        )
        assertEquals(0.0f, ProceduralWorld2DEngine.evaluateAnimatedTimeOfDay(sunsetToDawn, 50, 101), 0.05f)

        // 2. Seamless Multi-Depth Parallax Scroll speed separation
        val scrollLeft = dayToNight.copy(
            animation = WorldAnimationConfig(scrollMode = WorldScrollMode.SCROLL_LEFT, scrollSpeed = 0.40f)
        )
        val farOff = ProceduralWorld2DEngine.computeParallaxScrollOffsetNorm(scrollLeft, ProceduralWorld2DEngine.DEPTH_FAR_HORIZON, 1.0f)
        val midOff = ProceduralWorld2DEngine.computeParallaxScrollOffsetNorm(scrollLeft, ProceduralWorld2DEngine.DEPTH_MIDGROUND, 1.0f)
        val groundOff = ProceduralWorld2DEngine.computeParallaxScrollOffsetNorm(scrollLeft, ProceduralWorld2DEngine.DEPTH_STAGE_GROUND, 1.0f)
        assertTrue("SCROLL_LEFT offsets must be negative", farOff < 0f && midOff < 0f && groundOff < 0f)
        assertTrue("Faster parallax scroll on closer planes", kotlin.math.abs(groundOff) > kotlin.math.abs(midOff) && kotlin.math.abs(midOff) > kotlin.math.abs(farOff))

        val scrollRight = scrollLeft.copy(animation = scrollLeft.animation.copy(scrollMode = WorldScrollMode.SCROLL_RIGHT))
        val rightOff = ProceduralWorld2DEngine.computeParallaxScrollOffsetNorm(scrollRight, ProceduralWorld2DEngine.DEPTH_MIDGROUND, 1.0f)
        assertTrue("SCROLL_RIGHT offset must be positive in [0, 1)", rightOff in 0.01f..0.99f)

        // 3. Slow Ken Burns Drift Camera
        val driftCfg = dayToNight.copy(
            animation = WorldAnimationConfig(driftZoomAmount = 0.24f, driftPanX = 0.10f)
        )
        val baseCam = EvaluatedCamera(x = 0.50f, y = 0.50f, zoom = 1.0f, rotation = 0f)
        val camStart = ProceduralWorld2DEngine.applyWorldDriftCamera(baseCam, driftCfg, 0, 101)
        val camEnd = ProceduralWorld2DEngine.applyWorldDriftCamera(baseCam, driftCfg, 100, 101)
        assertEquals(1.00f, camStart.zoom, 0.001f)
        assertEquals(1.24f, camEnd.zoom, 0.001f)
        assertEquals(0.60f, camEnd.x, 0.001f)

        // 4. Custom PNG/SVG layer motion enum coverage
        assertEquals(6, WorldLayerAnimType.entries.size)
        val floatingLayer = WorldCustomLayer(
            name = "Cloud",
            animType = WorldLayerAnimType.FLOAT_BOB,
            animSpeed = 1.5f
        )
        assertEquals(WorldLayerAnimType.FLOAT_BOB, floatingLayer.animType)
    }
}
