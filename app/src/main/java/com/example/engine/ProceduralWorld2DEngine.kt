package com.example.engine

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.model.ProceduralWorld2DConfig
import com.example.model.World2DBiome
import com.example.model.WorldCustomLayerPlane
import com.example.model.WorldScrollMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Interactive drag/swipe targets supported directly on the live preview stage
 * while the docked 2D World Builder panel is active.
 */
sealed class WorldDragTarget(val label: String) {
    data object SunMoon : WorldDragTarget("Sun / Moon")
    data object FarHorizon : WorldDragTarget("Far Horizon")
    data object Midground : WorldDragTarget("Midground Set")
    data object Foreground : WorldDragTarget("Foreground Foliage")
    data class CustomLayer(val layerId: String, val layerName: String) : WorldDragTarget(layerName)
}

/**
 * Studio-grade 6-layer Procedural 2D Parallax World Builder.
 *
 * Combines:
 *   L1 (0.05x): 0-24h Time-of-Day multi-stop Sky + Stars + Sun/Moon (draggable!) + Sky custom PNG/SVG
 *   L2 (0.15x): Wind-drifting volumetric Clouds + Cirrus + God Rays + Living Wildlife (Birds / Fireflies)
 *   L3 (0.25x): Detailed Far Horizon silhouettes + Atmospheric Depth Haze + Far custom PNG/SVG
 *   L4 (0.55x): High-Art Illustrated Midground Story Set (6 biomes) + Mid custom PNG/SVG
 *   L5 (1.00x): Textured Stage Ground Plane + Stage custom PNG/SVG + Sun-aware Character Ground Shadows
 *   L6 (1.35x): Wind-swaying Foreground Framing Foliage + Front custom PNG/SVG (rendered IN FRONT of characters)
 */
object ProceduralWorld2DEngine {

    const val DEPTH_SKY = 0.05f
    const val DEPTH_CLOUDS = 0.15f
    const val DEPTH_FAR_HORIZON = 0.25f
    const val DEPTH_MIDGROUND = 0.55f
    const val DEPTH_STAGE_GROUND = 1.00f
    const val DEPTH_FOREGROUND = 1.35f

    const val HORIZON_Y_NORM = 0.66f

    data class WorldSkyPalette(
        val zenithColor: Int,
        val midSkyColor: Int,
        val horizonColor: Int,
        val hazeColor: Int,
        val sunGlowColor: Int,
        val cloudLitColor: Int,
        val cloudShadeColor: Int,
        val ambientTintColor: Int,
        val ambientTintAlpha: Float,
        val daylightFactor: Float,
        val starAlpha: Float,
        val lampGlowFactor: Float
    )

    data class CelestialPosition(
        val normX: Float,
        val normY: Float,
        val isSun: Boolean,
        val elevation: Float
    )

    fun normalizeHours(hours: Float): Float {
        val m = hours % 24f
        return if (m < 0f) m + 24f else m
    }

    /**
     * Evaluates the active Sky Time-of-Day (0..24h) for [frame] out of [totalFrames].
     * When [ProceduralWorld2DConfig.animation].timelapseEnabled is true, smoothly interpolates
     * forward from [ProceduralWorld2DConfig.timeOfDayHours] to `timelapseEndHour` (wrapping across
     * midnight if `endHour < startHour`, e.g. Sunset 18h -> Dawn 6h).
     */
    fun evaluateAnimatedTimeOfDay(
        config: ProceduralWorld2DConfig,
        frame: Int,
        totalFrames: Int
    ): Float {
        val startH = normalizeHours(config.timeOfDayHours)
        if (!config.animation.timelapseEnabled) return startH
        val endH = normalizeHours(config.animation.timelapseEndHour)
        val denom = (totalFrames - 1).coerceAtLeast(1).toFloat()
        val progress = (frame.toFloat() / denom).coerceIn(0f, 1f)
        val forwardSpan = if (endH >= startH) {
            endH - startH
        } else {
            (24f - startH) + endH
        }
        return normalizeHours(startH + forwardSpan * progress)
    }

    /**
     * Computes deterministic horizontal seamless tile scroll offset in `(-1f, 0f]` (SCROLL_LEFT)
     * or `[0f, 1f)` (SCROLL_RIGHT), scaled by layer [depth] for true multi-plane parallax speed.
     */
    fun computeParallaxScrollOffsetNorm(
        config: ProceduralWorld2DConfig,
        depth: Float,
        timeSec: Float
    ): Float {
        val anim = config.animation
        if (anim.scrollMode == WorldScrollMode.NONE) return 0f
        val speed = anim.scrollSpeed.coerceIn(0f, 2f)
        if (speed <= 0.0001f || depth <= 0f) return 0f
        val raw = (timeSec * speed * depth) % 1f
        val positive = if (raw < 0f) raw + 1f else raw
        return when (anim.scrollMode) {
            WorldScrollMode.SCROLL_LEFT -> if (positive == 0f) 0f else -positive
            WorldScrollMode.SCROLL_RIGHT -> positive
            WorldScrollMode.NONE -> 0f
        }
    }

    /**
     * Applies optional slow Ken Burns background drift zoom & pan across [frame]..[totalFrames].
     */
    fun applyWorldDriftCamera(
        baseCamera: EvaluatedCamera,
        config: ProceduralWorld2DConfig,
        frame: Int,
        totalFrames: Int
    ): EvaluatedCamera {
        val driftZoom = config.animation.driftZoomAmount.coerceIn(0f, 0.50f)
        val driftPanX = config.animation.driftPanX.coerceIn(-0.40f, 0.40f)
        if (driftZoom < 0.0005f && abs(driftPanX) < 0.0005f) return baseCamera
        val denom = (totalFrames - 1).coerceAtLeast(1).toFloat()
        val progress = (frame.toFloat() / denom).coerceIn(0f, 1f)
        return baseCamera.copy(
            x = (baseCamera.x + driftPanX * progress).coerceIn(0.05f, 0.95f),
            zoom = (baseCamera.zoom + driftZoom * progress).coerceIn(0.35f, 4.0f)
        )
    }

    fun computeDaylightFactor(timeOfDayHours: Float): Float {
        val h = normalizeHours(timeOfDayHours)
        val raw = when {
            h < 4.5f -> 0f
            h < 7.5f -> smoothstep(4.5f, 7.5f, h)
            h <= 16.5f -> 1f
            h < 20.0f -> 1f - smoothstep(16.5f, 20.0f, h)
            else -> 0f
        }
        return raw.coerceIn(0f, 1f)
    }

    fun computeCelestialPosition(timeOfDayHours: Float): CelestialPosition {
        val h = normalizeHours(timeOfDayHours)
        val isSun = h in 5.5f..18.8f
        val progress = if (isSun) {
            ((h - 5.5f) / (18.8f - 5.5f)).coerceIn(0f, 1f)
        } else {
            val nightSpan = 24f - (18.8f - 5.5f)
            val nightElapsed = if (h > 18.8f) (h - 18.8f) else (h + (24f - 18.8f))
            (nightElapsed / nightSpan).coerceIn(0f, 1f)
        }
        val normX = 0.10f + progress * 0.80f
        val elevation = sin(progress * PI).toFloat().coerceIn(0f, 1f)
        val normY = (0.48f - elevation * 0.34f).coerceIn(0.11f, 0.52f)
        return CelestialPosition(normX = normX, normY = normY, isSun = isSun, elevation = elevation)
    }

    /**
     * Resolves Sun/Moon sky position, honoring manual drag/swipe override coordinates if set.
     */
    fun resolveCelestialPosition(config: ProceduralWorld2DConfig): CelestialPosition {
        val auto = computeCelestialPosition(config.timeOfDayHours)
        val ox = config.sunOverrideX
        val oy = config.sunOverrideY
        if (ox == null && oy == null) return auto
        val nx = (ox ?: auto.normX).coerceIn(0.04f, 0.96f)
        val ny = (oy ?: auto.normY).coerceIn(0.06f, 0.62f)
        val elev = (1f - ((ny - 0.06f) / 0.56f)).coerceIn(0f, 1f)
        return auto.copy(normX = nx, normY = ny, elevation = elev)
    }

    /**
     * Pure-Kotlin drag/swipe delta applier for direct touch manipulation on the live preview stage.
     */
    fun applyWorldDragDelta(
        config: ProceduralWorld2DConfig,
        target: WorldDragTarget,
        dxNorm: Float,
        dyNorm: Float
    ): ProceduralWorld2DConfig = when (target) {
        WorldDragTarget.SunMoon -> {
            val cur = resolveCelestialPosition(config)
            config.copy(
                sunOverrideX = (cur.normX + dxNorm).coerceIn(0.04f, 0.96f),
                sunOverrideY = (cur.normY + dyNorm).coerceIn(0.06f, 0.62f)
            )
        }
        WorldDragTarget.FarHorizon -> config.copy(
            farOffsetX = (config.farOffsetX + dxNorm).coerceIn(-0.85f, 0.85f),
            farOffsetY = (config.farOffsetY + dyNorm).coerceIn(-0.35f, 0.35f)
        )
        WorldDragTarget.Midground -> config.copy(
            midOffsetX = (config.midOffsetX + dxNorm).coerceIn(-0.85f, 0.85f),
            midOffsetY = (config.midOffsetY + dyNorm).coerceIn(-0.35f, 0.35f)
        )
        WorldDragTarget.Foreground -> config.copy(
            fgOffsetX = (config.fgOffsetX + dxNorm).coerceIn(-0.65f, 0.65f),
            fgOffsetY = (config.fgOffsetY + dyNorm).coerceIn(-0.35f, 0.35f)
        )
        is WorldDragTarget.CustomLayer -> config.copy(
            customLayers = config.customLayers.map { layer ->
                if (layer.id == target.layerId) {
                    layer.copy(
                        x = (layer.x + dxNorm).coerceIn(-0.6f, 1.6f),
                        y = (layer.y + dyNorm).coerceIn(-0.5f, 1.5f)
                    )
                } else layer
            }
        )
    }

    fun computeSkyPalette(
        timeOfDayHours: Float,
        biome: World2DBiome,
        skyTintHex: String = ""
    ): WorldSkyPalette {
        val h = normalizeHours(timeOfDayHours)
        val daylight = computeDaylightFactor(h)
        val starAlpha = (1f - smoothstep(0.05f, 0.38f, daylight)).coerceIn(0f, 1f)
        val lampGlow = (1f - smoothstep(0.18f, 0.62f, daylight)).coerceIn(0f, 1f)

        data class SkyStop(
            val hour: Float,
            val zenith: Int,
            val mid: Int,
            val horizon: Int,
            val sunGlow: Int,
            val cloudLit: Int,
            val cloudShade: Int
        )

        val stops = listOf(
            SkyStop(0.0f,  0xFF060A18.toInt(), 0xFF0F1936.toInt(), 0xFF1D2E59.toInt(), 0xFFDCEBFF.toInt(), 0xFF334770.toInt(), 0xFF141E38.toInt()),
            SkyStop(4.6f,  0xFF0B1126.toInt(), 0xFF19244A.toInt(), 0xFF383766.toInt(), 0xFFE8CADB.toInt(), 0xFF4F4D78.toInt(), 0xFF1C2340.toInt()),
            SkyStop(6.1f,  0xFF212E64.toInt(), 0xFFBF5F7B.toInt(), 0xFFFAAD6E.toInt(), 0xFFFFDF9B.toInt(), 0xFFFFDAA8.toInt(), 0xFF7D5070.toInt()),
            SkyStop(8.5f,  0xFF1D67C4.toInt(), 0xFF5CAEEB.toInt(), 0xFFCFEBF8.toInt(), 0xFFFFF6D1.toInt(), 0xFFFFFFFF.toInt(), 0xFF9AC2E4.toInt()),
            SkyStop(12.5f, 0xFF155BC4.toInt(), 0xFF4AA2ED.toInt(), 0xFFC2E7FA.toInt(), 0xFFFFFBE2.toInt(), 0xFFFFFFFF.toInt(), 0xFF8EBBE0.toInt()),
            SkyStop(15.6f, 0xFF2163BD.toInt(), 0xFF69ADE8.toInt(), 0xFFE8E4C5.toInt(), 0xFFFFEAB0.toInt(), 0xFFFFF7E2.toInt(), 0xFF9BB4CF.toInt()),
            SkyStop(17.3f, 0xFF263B7A.toInt(), 0xFFE06D43.toInt(), 0xFFFCC868.toInt(), 0xFFFFDC85.toInt(), 0xFFFFCF8A.toInt(), 0xFF80465E.toInt()),
            SkyStop(19.0f, 0xFF141A42.toInt(), 0xFF60326E.toInt(), 0xFFC95C56.toInt(), 0xFFFFA57A.toInt(), 0xFF995373.toInt(), 0xFF35244F.toInt()),
            SkyStop(21.0f, 0xFF090F22.toInt(), 0xFF132044.toInt(), 0xFF243663.toInt(), 0xFFDCEBFF.toInt(), 0xFF384D78.toInt(), 0xFF16213E.toInt()),
            SkyStop(24.0f, 0xFF060A18.toInt(), 0xFF0F1936.toInt(), 0xFF1D2E59.toInt(), 0xFFDCEBFF.toInt(), 0xFF334770.toInt(), 0xFF141E38.toInt())
        )

        var idx = 0
        while (idx < stops.lastIndex - 1 && h > stops[idx + 1].hour) idx++
        val a = stops[idx]
        val b = stops[idx + 1]
        val t = ((h - a.hour) / max(0.001f, b.hour - a.hour)).coerceIn(0f, 1f)

        var zenith = lerpColorRgb(a.zenith, b.zenith, t)
        var mid = lerpColorRgb(a.mid, b.mid, t)
        var horizon = lerpColorRgb(a.horizon, b.horizon, t)
        val sunGlow = lerpColorRgb(a.sunGlow, b.sunGlow, t)
        val cloudLit = lerpColorRgb(a.cloudLit, b.cloudLit, t)
        val cloudShade = lerpColorRgb(a.cloudShade, b.cloudShade, t)

        when (biome) {
            World2DBiome.DESERT_DUNES -> {
                horizon = lerpColorRgb(horizon, 0xFFF5BC78.toInt(), 0.24f * daylight + 0.08f)
                mid = lerpColorRgb(mid, 0xFFE39C5C.toInt(), 0.14f * daylight)
            }
            World2DBiome.FOREST_RIVER -> {
                horizon = lerpColorRgb(horizon, 0xFF9EE0CE.toInt(), 0.16f * daylight)
            }
            World2DBiome.CITY_NIGHT -> {
                zenith = lerpColorRgb(zenith, 0xFF0B1230.toInt(), 0.25f)
                horizon = lerpColorRgb(horizon, 0xFF3D5090.toInt(), 0.24f * (1f - daylight))
            }
            World2DBiome.TEMPLE_FESTIVAL -> {
                horizon = lerpColorRgb(horizon, 0xFFF7A45C.toInt(), 0.20f)
            }
            World2DBiome.MOUNTAIN_DAWN -> {
                mid = lerpColorRgb(mid, 0xFF8CB6E8.toInt(), 0.14f)
            }
            else -> Unit
        }

        // Optional user Sky Tint override
        val parsedSkyTint = parseHexColorOrNull(skyTintHex)
        if (parsedSkyTint != null) {
            zenith = lerpColorRgb(zenith, parsedSkyTint, 0.34f)
            mid = lerpColorRgb(mid, parsedSkyTint, 0.38f)
            horizon = lerpColorRgb(horizon, parsedSkyTint, 0.25f)
        }

        val hazeColor = lerpColorRgb(horizon, mid, 0.22f)
        val isGolden = (h in 5.4f..7.4f) || (h in 16.4f..19.1f)
        val ambientTint = when {
            daylight < 0.25f -> 0xFF152552.toInt()
            isGolden -> 0xFFFF964F.toInt()
            else -> 0xFFFFF4DC.toInt()
        }
        val ambientAlpha = when {
            daylight < 0.25f -> 0.12f * (1f - daylight * 3.2f).coerceIn(0f, 1f)
            isGolden -> 0.08f
            else -> 0.02f
        }

        return WorldSkyPalette(
            zenithColor = zenith,
            midSkyColor = mid,
            horizonColor = horizon,
            hazeColor = hazeColor,
            sunGlowColor = sunGlow,
            cloudLitColor = cloudLit,
            cloudShadeColor = cloudShade,
            ambientTintColor = ambientTint,
            ambientTintAlpha = ambientAlpha,
            daylightFactor = daylight,
            starAlpha = starAlpha,
            lampGlowFactor = lampGlow
        )
    }

    fun orderedLayerDepths(): List<Float> = listOf(
        DEPTH_SKY,
        DEPTH_CLOUDS,
        DEPTH_FAR_HORIZON,
        DEPTH_MIDGROUND,
        DEPTH_STAGE_GROUND,
        DEPTH_FOREGROUND
    )

    fun drawWorldBackdropLayers(
        canvas: Canvas,
        width: Float,
        height: Float,
        frame: Int,
        fps: Int,
        camera: EvaluatedCamera,
        config: ProceduralWorld2DConfig,
        isDirectorStage: Boolean = false,
        totalFrames: Int = 144
    ) {
        if (!config.isActive || width <= 1f || height <= 1f) return
        val hasBiome = config.enabled && config.biome != World2DBiome.NONE
        val effectiveHour = evaluateAnimatedTimeOfDay(config, frame, totalFrames)
        val effectiveConfig = if (effectiveHour != config.timeOfDayHours) {
            config.copy(timeOfDayHours = effectiveHour)
        } else {
            config
        }
        val palette = computeSkyPalette(effectiveConfig.timeOfDayHours, effectiveConfig.biome, effectiveConfig.skyTintHex)
        val celestial = resolveCelestialPosition(effectiveConfig)
        val horizonY = height * effectiveConfig.horizonYNorm.coerceIn(0.42f, 0.84f)
        val rawTimeSec = frame.toFloat() / fps.coerceAtLeast(1).toFloat()
        val motionSpeed = effectiveConfig.animation.motionSpeed.coerceIn(0f, 3f)
        val animTimeSec = rawTimeSec * motionSpeed
        val worldCam = applyWorldDriftCamera(camera, effectiveConfig, frame, totalFrames)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()

        val clipSave = if (isDirectorStage) {
            val sc = canvas.save()
            canvas.clipRect(0f, 0f, width, height)
            sc
        } else -1

        // LAYER 1 (0.05x): Multi-stop Sky, Stars, Draggable Sun/Moon + Custom SKY PNG/SVG
        withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_SKY, isDirectorStage) {
            if (hasBiome) {
                drawSkyAndCelestial(canvas, width, height, horizonY, animTimeSec, effectiveConfig.seed, palette, celestial, paint)
            }
            WorldCustomAssetCache.drawCustomLayersForPlane(canvas, width, height, rawTimeSec, effectiveConfig, WorldCustomLayerPlane.SKY, paint)
        }

        // LAYER 2 (0.15x): Volumetric Clouds, Cirrus, Additive God Rays & Ambient Birds
        if (hasBiome) {
            withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_CLOUDS, isDirectorStage) {
                if (effectiveConfig.godRaysIntensity > 0.02f) {
                    drawGodRays(canvas, width, height, animTimeSec, celestial, palette, effectiveConfig.godRaysIntensity, paint, path)
                }
                if (effectiveConfig.cloudDensity > 0.02f) {
                    drawVolumetricClouds(canvas, width, height, horizonY, animTimeSec, effectiveConfig, palette, paint)
                }
                if (effectiveConfig.ambientWildlife) {
                    if (effectiveConfig.ambientLife.enabled && effectiveConfig.ambientLife.birdCount > 0) {
                        AmbientLife2DRenderer.drawSkyBirdFlock(
                            canvas, width, height, horizonY, animTimeSec, effectiveConfig, palette, paint, path
                        )
                    } else if (!effectiveConfig.ambientLife.enabled && palette.daylightFactor > 0.25f) {
                        drawDistantGlidingBirds(canvas, width, height, horizonY, animTimeSec, effectiveConfig.seed, palette, paint, path)
                    }
                }
            }
        }

        // LAYER 3 (0.25x): Detailed Far Horizon Silhouettes + Atmospheric Haze + Custom FAR PNG/SVG
        val farScroll = computeParallaxScrollOffsetNorm(effectiveConfig, DEPTH_FAR_HORIZON, rawTimeSec)
        withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_FAR_HORIZON, isDirectorStage) {
            if (hasBiome) {
                drawHorizontallyScrolled(canvas, width, height, farScroll) {
                    World2DBiomeArtRenderer.drawFarHorizon(canvas, width, height, horizonY, effectiveConfig, palette, paint, path)
                }
            }
            WorldCustomAssetCache.drawCustomLayersForPlane(canvas, width, height, rawTimeSec, effectiveConfig, WorldCustomLayerPlane.FAR_HORIZON, paint)
        }

        // LAYER 4 (0.55x): Studio-Grade Biome Midground Story Set + Grazing Wildlife + Custom MID PNG/SVG
        val midScroll = computeParallaxScrollOffsetNorm(effectiveConfig, DEPTH_MIDGROUND, rawTimeSec)
        withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_MIDGROUND, isDirectorStage) {
            if (hasBiome) {
                drawHorizontallyScrolled(canvas, width, height, midScroll) {
                    World2DBiomeArtRenderer.drawMidgroundStorySet(canvas, width, height, horizonY, animTimeSec, effectiveConfig, palette, paint, path)
                    AmbientLife2DRenderer.drawMidgroundWildlife(canvas, width, height, horizonY, animTimeSec, effectiveConfig, palette, paint, path)
                }
            }
            WorldCustomAssetCache.drawCustomLayersForPlane(canvas, width, height, rawTimeSec, effectiveConfig, WorldCustomLayerPlane.MIDGROUND, paint)
        }

        // LAYER 5 (1.00x): Textured Stage Ground Plane + River/Pond Fish + Custom STAGE PNG/SVG
        val groundScroll = computeParallaxScrollOffsetNorm(effectiveConfig, DEPTH_STAGE_GROUND, rawTimeSec)
        withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_STAGE_GROUND, isDirectorStage) {
            if (hasBiome) {
                drawHorizontallyScrolled(canvas, width, height, groundScroll) {
                    World2DBiomeArtRenderer.drawRichStageGroundPlane(canvas, width, height, horizonY, effectiveConfig, palette, paint, path)
                    AmbientLife2DRenderer.drawWaterFish(canvas, width, height, horizonY, animTimeSec, effectiveConfig, palette, paint, path)
                }
            }
            WorldCustomAssetCache.drawCustomLayersForPlane(canvas, width, height, rawTimeSec, effectiveConfig, WorldCustomLayerPlane.STAGE, paint)
        }

        if (clipSave >= 0) {
            canvas.restoreToCount(clipSave)
        }
    }

    fun drawWorldCharacterShadow(
        canvas: Canvas,
        baseScale: Float,
        bodyBobY: Float,
        clipOpacity: Float,
        config: ProceduralWorld2DConfig,
        frame: Int = 0,
        totalFrames: Int = 144
    ) {
        if (!config.isActive || !config.groundShadowEnabled || clipOpacity <= 0.02f) return
        val effectiveHour = evaluateAnimatedTimeOfDay(config, frame, totalFrames)
        val effectiveConfig = if (effectiveHour != config.timeOfDayHours) {
            config.copy(timeOfDayHours = effectiveHour)
        } else {
            config
        }
        val celestial = resolveCelestialPosition(effectiveConfig)
        val daylight = computeDaylightFactor(effectiveConfig.timeOfDayHours)
        val liftFactor = (1f - ((-bodyBobY).coerceAtLeast(0f) / 110f)).coerceIn(0.45f, 1f)
        val sunOffsetX = (0.5f - celestial.normX) * 32f * baseScale * (0.4f + 0.6f * daylight)
        val footY = 128f * baseScale
        val rx = (56f * baseScale * liftFactor).coerceAtLeast(8f)
        val ry = (13.5f * baseScale * liftFactor).coerceAtLeast(3f)
        val alpha = ((0.18f + 0.22f * daylight) * liftFactor * clipOpacity).coerceIn(0.05f, 0.42f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sunOffsetX,
                footY,
                rx,
                intArrayOf(
                    withAlpha(0xFF0A1020.toInt(), alpha),
                    withAlpha(0xFF0A1020.toInt(), alpha * 0.45f),
                    0x000A1020
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.translate(sunOffsetX, footY)
        canvas.scale(1f, ry / rx)
        canvas.drawCircle(0f, 0f, rx, paint)
        canvas.restore()
    }

    fun drawWorldForegroundLayer(
        canvas: Canvas,
        width: Float,
        height: Float,
        frame: Int,
        fps: Int,
        camera: EvaluatedCamera,
        config: ProceduralWorld2DConfig,
        isDirectorStage: Boolean = false,
        totalFrames: Int = 144
    ) {
        if (!config.isActive || width <= 1f || height <= 1f) return
        val hasBiome = config.enabled && config.biome != World2DBiome.NONE
        val effectiveHour = evaluateAnimatedTimeOfDay(config, frame, totalFrames)
        val effectiveConfig = if (effectiveHour != config.timeOfDayHours) {
            config.copy(timeOfDayHours = effectiveHour)
        } else {
            config
        }
        val palette = computeSkyPalette(effectiveConfig.timeOfDayHours, effectiveConfig.biome, effectiveConfig.skyTintHex)
        val rawTimeSec = frame.toFloat() / fps.coerceAtLeast(1).toFloat()
        val animTimeSec = rawTimeSec * effectiveConfig.animation.motionSpeed.coerceIn(0f, 3f)
        val worldCam = applyWorldDriftCamera(camera, effectiveConfig, frame, totalFrames)
        val fgScroll = computeParallaxScrollOffsetNorm(effectiveConfig, DEPTH_FOREGROUND, rawTimeSec)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()

        val clipSave = if (isDirectorStage) {
            val sc = canvas.save()
            canvas.clipRect(0f, 0f, width, height)
            sc
        } else -1

        // LAYER 6 (1.35x): Wind-swaying Foreground Framing Foliage + Custom FOREGROUND PNG/SVG
        withParallaxLayer(canvas, width, height, camera, worldCam, DEPTH_FOREGROUND, isDirectorStage) {
            if (hasBiome && effectiveConfig.foregroundFoliageEnabled) {
                drawHorizontallyScrolled(canvas, width, height, fgScroll) {
                    drawForegroundFraming(canvas, width, height, animTimeSec, effectiveConfig, palette, paint, path)
                }
            }
            if (hasBiome && effectiveConfig.ambientWildlife) {
                val fgHorizonY = height * effectiveConfig.horizonYNorm.coerceIn(0.42f, 0.84f)
                AmbientLife2DRenderer.drawMeadowButterflies(
                    canvas, width, height, fgHorizonY, animTimeSec, effectiveConfig, palette, paint, path
                )
                if (palette.lampGlowFactor > 0.25f) {
                    drawAmbientNightFireflies(canvas, width, height, animTimeSec, effectiveConfig.seed, palette.lampGlowFactor, paint)
                }
            }
            WorldCustomAssetCache.drawCustomLayersForPlane(canvas, width, height, rawTimeSec, effectiveConfig, WorldCustomLayerPlane.FOREGROUND, paint)
        }

        if (hasBiome && palette.ambientTintAlpha > 0.01f) {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(palette.ambientTintColor, palette.ambientTintAlpha)
            canvas.drawRect(-width * 0.4f, -height * 0.4f, width * 1.4f, height * 1.4f, paint)
        }

        if (clipSave >= 0) {
            canvas.restoreToCount(clipSave)
        }
    }

    /**
     * Renders a horizontal parallax layer seamlessly across 2 adjacent clipped tiles (span = 1.5x viewport width)
     * whenever [scrollNorm] is non-zero, eliminating both blank edges and overlap artifacts.
     */
    private inline fun drawHorizontallyScrolled(
        canvas: Canvas,
        w: Float,
        h: Float,
        scrollNorm: Float,
        block: () -> Unit
    ) {
        if (abs(scrollNorm) <= 0.0001f) {
            block()
            return
        }
        val tileW = w * 1.50f
        val shiftPx = scrollNorm * tileW
        val tileLeft = -w * 0.25f
        val tileRight = w * 1.25f
        val tileTop = -h * 0.60f
        val tileBottom = h * 1.60f

        val sc1 = canvas.save()
        canvas.translate(shiftPx, 0f)
        canvas.clipRect(tileLeft, tileTop, tileRight, tileBottom)
        block()
        canvas.restoreToCount(sc1)

        val secondShift = if (shiftPx <= 0f) shiftPx + tileW else shiftPx - tileW
        val sc2 = canvas.save()
        canvas.translate(secondShift, 0f)
        canvas.clipRect(tileLeft, tileTop, tileRight, tileBottom)
        block()
        canvas.restoreToCount(sc2)
    }

    private inline fun withParallaxLayer(
        canvas: Canvas,
        w: Float,
        h: Float,
        stageCamera: EvaluatedCamera,
        worldCamera: EvaluatedCamera,
        depth: Float,
        isDirectorStage: Boolean,
        block: () -> Unit
    ) {
        val hasDrift = worldCamera != stageCamera
        if (isDirectorStage) {
            block()
            return
        }
        if (!hasDrift && (stageCamera.isIdentity || ParallaxCameraMath.isStagePlane(depth))) {
            block()
            return
        }
        val pCam = ParallaxCameraMath.computeLayerCamera(worldCamera, depth)
        val sc = canvas.save()
        if (!stageCamera.isIdentity) {
            canvas.translate(stageCamera.x * w, stageCamera.y * h)
            canvas.rotate(stageCamera.rotation)
            val invZoom = 1f / stageCamera.zoom.coerceAtLeast(0.05f)
            canvas.scale(invZoom, invZoom)
            canvas.translate(-w * 0.5f, -h * 0.5f)
        }
        canvas.translate(w * 0.5f, h * 0.5f)
        canvas.scale(pCam.zoom, pCam.zoom)
        canvas.rotate(-pCam.rotation)
        canvas.translate(-pCam.x * w, -pCam.y * h)
        block()
        canvas.restoreToCount(sc)
    }

    private fun drawSkyAndCelestial(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        seed: Int,
        palette: WorldSkyPalette,
        celestial: CelestialPosition,
        paint: Paint
    ) {
        val left = -w * 0.50f
        val right = w * 1.50f
        val top = -h * 0.45f
        val bottom = horizonY + h * 0.25f

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, -h * 0.12f, 0f, horizonY,
            intArrayOf(palette.zenithColor, palette.midSkyColor, palette.horizonColor),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(left, top, right, bottom, paint)
        paint.shader = null

        val cx = celestial.normX * w
        val cy = celestial.normY * h

        // Warm atmospheric Mie scatter around celestial X on the horizon
        val scatterR = max(w, h) * 0.65f
        paint.shader = RadialGradient(
            cx, horizonY * 0.92f, scatterR,
            intArrayOf(withAlpha(palette.sunGlowColor, if (celestial.isSun) 0.34f else 0.14f), 0x00FFFFFF),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(left, top, right, horizonY + h * 0.10f, paint)
        paint.shader = null

        // Twinkling starfield at dusk/night
        if (palette.starAlpha > 0.02f) {
            val rng = World2DBiomeArtRenderer.SeedRng(seed xor 0x13579B)
            for (i in 0 until 68) {
                val sx = rng.range(-w * 0.25f, w * 1.25f)
                val sy = rng.range(-h * 0.10f, horizonY * 0.80f)
                val baseR = rng.range(0.9f, 2.5f) * (min(w, h) / 720f).coerceAtLeast(0.75f)
                val phase = rng.range(0f, 6.28f)
                val speed = rng.range(1.2f, 3.2f)
                val twinkle = 0.55f + 0.45f * sin(timeSec * speed + phase)
                val alpha = (palette.starAlpha * twinkle * rng.range(0.55f, 1f)).coerceIn(0f, 1f)
                paint.color = withAlpha(0xFFF3F7FF.toInt(), alpha)
                canvas.drawCircle(sx, sy, baseR, paint)
                if (i % 7 == 0) {
                    paint.strokeWidth = max(0.8f, baseR * 0.45f)
                    paint.style = Paint.Style.STROKE
                    val ray = baseR * 3.2f
                    canvas.drawLine(sx - ray, sy, sx + ray, sy, paint)
                    canvas.drawLine(sx, sy - ray, sx, sy + ray, paint)
                    paint.style = Paint.Style.FILL
                }
            }
        }

        // Sun / Moon orb + soft radial atmospheric halo
        val minDim = min(w, h)
        val orbRadius = if (celestial.isSun) minDim * 0.056f else minDim * 0.045f
        val haloRadius = orbRadius * (if (celestial.isSun) 5.5f else 3.8f)

        paint.shader = RadialGradient(
            cx, cy, haloRadius,
            intArrayOf(
                withAlpha(palette.sunGlowColor, if (celestial.isSun) 0.62f else 0.38f),
                withAlpha(palette.sunGlowColor, if (celestial.isSun) 0.24f else 0.13f),
                withAlpha(palette.sunGlowColor, 0f)
            ),
            floatArrayOf(0f, 0.36f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, haloRadius, paint)
        paint.shader = null

        if (celestial.isSun) {
            paint.color = lerpColorRgb(palette.sunGlowColor, 0xFFFFFFFF.toInt(), 0.58f)
            canvas.drawCircle(cx, cy, orbRadius, paint)
        } else {
            paint.color = 0xFFF4F8FF.toInt()
            canvas.drawCircle(cx, cy, orbRadius, paint)
            paint.color = withAlpha(0xFF9EB4D8.toInt(), 0.26f)
            canvas.drawCircle(cx - orbRadius * 0.24f, cy - orbRadius * 0.14f, orbRadius * 0.25f, paint)
            canvas.drawCircle(cx + orbRadius * 0.22f, cy + orbRadius * 0.20f, orbRadius * 0.18f, paint)
            canvas.drawCircle(cx + orbRadius * 0.10f, cy - orbRadius * 0.32f, orbRadius * 0.12f, paint)
        }
    }

    private fun drawGodRays(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        celestial: CelestialPosition,
        palette: WorldSkyPalette,
        intensity: Float,
        paint: Paint,
        path: Path
    ) {
        val clamped = intensity.coerceIn(0f, 1f)
        val cx = celestial.normX * w
        val cy = celestial.normY * h
        val rayLen = max(w, h) * 1.18f
        val rayCount = 7
        val baseAlpha = clamped * (if (celestial.isSun) 0.21f else 0.12f)

        paint.style = Paint.Style.FILL
        for (i in 0 until rayCount) {
            val frac = (i.toFloat() / (rayCount - 1)) - 0.5f
            val baseAngleDeg = 90f + frac * 68f + sin(timeSec * 0.35f + i * 1.3f) * 2.2f
            val halfSpreadDeg = 3.8f + (i % 3) * 1.7f
            val a1 = Math.toRadians((baseAngleDeg - halfSpreadDeg).toDouble())
            val a2 = Math.toRadians((baseAngleDeg + halfSpreadDeg).toDouble())
            val shimmer = 0.72f + 0.28f * sin(timeSec * 0.65f + i * 1.9f)
            val aMid = Math.toRadians(baseAngleDeg.toDouble())
            val endX = cx + (cos(aMid) * rayLen).toFloat()
            val endY = cy + (sin(aMid) * rayLen).toFloat()

            paint.shader = LinearGradient(
                cx, cy, endX, endY,
                intArrayOf(
                    withAlpha(palette.sunGlowColor, baseAlpha * shimmer),
                    withAlpha(palette.sunGlowColor, baseAlpha * 0.35f * shimmer),
                    withAlpha(palette.sunGlowColor, 0f)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            path.reset()
            path.moveTo(cx, cy)
            path.lineTo(cx + (cos(a1) * rayLen).toFloat(), cy + (sin(a1) * rayLen).toFloat())
            path.lineTo(cx + (cos(a2) * rayLen).toFloat(), cy + (sin(a2) * rayLen).toFloat())
            path.close()
            canvas.drawPath(path, paint)
        }
        paint.shader = null
    }

    private fun drawVolumetricClouds(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        config: ProceduralWorld2DConfig,
        palette: WorldSkyPalette,
        paint: Paint
    ) {
        val density = config.cloudDensity.coerceIn(0f, 1f)
        val count = (3 + (density * 7f).toInt()).coerceIn(2, 10)
        val rng = World2DBiomeArtRenderer.SeedRng(config.seed xor 0x2468ACE)
        val spanW = w * 1.80f
        val driftBase = (8f + config.windStrength.coerceIn(0f, 1f) * 26f) * (w / 1280f)
        paint.style = Paint.Style.FILL

        // Soft wispy high-altitude cirrus bands
        for (c in 0 until 4) {
            val baseX = rng.range(0f, spanW)
            val cy = rng.range(h * 0.05f, horizonY * 0.36f)
            val cw = rng.range(w * 0.14f, w * 0.28f)
            val ch = h * rng.range(0.010f, 0.022f)
            val x = ((baseX + timeSec * driftBase * 0.45f) % spanW) - w * 0.40f
            paint.color = withAlpha(palette.cloudLitColor, 0.22f * density * (0.5f + 0.5f * palette.daylightFactor))
            canvas.drawOval(x - cw, cy - ch, x + cw, cy + ch, paint)
        }

        // Painted multi-tone cumulus clouds with sunlit crown & shaded belly
        for (i in 0 until count) {
            val baseX = rng.range(0f, spanW)
            val cy = rng.range(h * 0.09f, horizonY * 0.68f)
            val scale = rng.range(0.65f, 1.38f) * (min(w, h) / 720f)
            val speedMult = rng.range(0.65f, 1.35f)
            val x = ((baseX + timeSec * driftBase * speedMult) % spanW) - w * 0.40f
            val alpha = (0.55f + 0.36f * density) * (0.65f + 0.35f * palette.daylightFactor)

            paint.color = withAlpha(palette.cloudShadeColor, alpha * 0.82f)
            drawCloudCluster(canvas, x, cy + 8f * scale, scale * 1.02f, paint)

            paint.shader = LinearGradient(
                x, cy - 45f * scale, x, cy + 20f * scale,
                withAlpha(lerpColorRgb(palette.cloudLitColor, palette.sunGlowColor, 0.28f), alpha),
                withAlpha(palette.cloudShadeColor, alpha * 0.65f),
                Shader.TileMode.CLAMP
            )
            drawCloudCluster(canvas, x - 2f * scale, cy, scale * 0.96f, paint)
            paint.shader = null
        }
    }

    private fun drawCloudCluster(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        canvas.drawOval(cx - 92f * s, cy - 15f * s, cx + 92f * s, cy + 20f * s, paint)
        canvas.drawCircle(cx - 46f * s, cy - 6f * s, 26f * s, paint)
        canvas.drawCircle(cx - 10f * s, cy - 20f * s, 36f * s, paint)
        canvas.drawCircle(cx + 30f * s, cy - 12f * s, 30f * s, paint)
        canvas.drawCircle(cx + 64f * s, cy + 1f * s, 19f * s, paint)
    }

    private fun drawDistantGlidingBirds(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        seed: Int,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val rng = World2DBiomeArtRenderer.SeedRng(seed xor 0x55AA55)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(1.4f, min(w, h) / 480f)
        paint.color = withAlpha(lerpColorRgb(palette.zenithColor, 0xFF0A1020.toInt(), 0.65f), 0.58f)

        val spanW = w * 1.5f
        for (b in 0 until 5) {
            val baseX = rng.range(0f, spanW)
            val by = rng.range(h * 0.14f, horizonY * 0.62f) + sin(timeSec * 1.2f + b * 1.7f) * 6f
            val bx = ((baseX + timeSec * (24f + b * 6f)) % spanW) - w * 0.25f
            val wingSpan = rng.range(7f, 13f) * (min(w, h) / 720f)
            val flap = sin(timeSec * (5.2f + b * 0.7f) + b) * wingSpan * 0.45f

            path.reset()
            path.moveTo(bx - wingSpan, by - flap)
            path.quadTo(bx - wingSpan * 0.45f, by - wingSpan * 0.45f, bx, by)
            path.quadTo(bx + wingSpan * 0.45f, by - wingSpan * 0.45f, bx + wingSpan, by - flap)
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawAmbientNightFireflies(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        seed: Int,
        glowFactor: Float,
        paint: Paint
    ) {
        val rng = World2DBiomeArtRenderer.SeedRng(seed xor 0x33CC33)
        paint.style = Paint.Style.FILL
        for (i in 0 until 14) {
            val fx = w * rng.range(0.04f, 0.96f) + sin(timeSec * (0.7f + i * 0.1f) + i * 2.3f) * 26f
            val fy = h * rng.range(0.45f, 0.94f) + cos(timeSec * (0.9f + i * 0.08f) + i) * 18f
            val pulse = (0.35f + 0.65f * sin(timeSec * 2.8f + i * 1.9f)).coerceIn(0f, 1f)
            val r = (9f + (i % 3) * 4f) * (min(w, h) / 720f)
            paint.shader = RadialGradient(
                fx, fy, r,
                intArrayOf(withAlpha(0xFFE9FF70.toInt(), 0.55f * pulse * glowFactor), 0x00E9FF70),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(fx, fy, r, paint)
            paint.shader = null
            paint.color = withAlpha(0xFFFFFBE6.toInt(), 0.85f * pulse * glowFactor)
            canvas.drawCircle(fx, fy, max(1.6f, r * 0.18f), paint)
        }
    }

    private fun drawForegroundFraming(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        config: ProceduralWorld2DConfig,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val wind = config.windStrength.coerceIn(0f, 1f)
        val fgColor = when (config.biome) {
            World2DBiome.DESERT_DUNES -> lerpColorRgb(0xFF160F1C.toInt(), 0xFF543520.toInt(), day)
            World2DBiome.CITY_NIGHT -> lerpColorRgb(0xFF060A14.toInt(), 0xFF1A2234.toInt(), day)
            World2DBiome.TEMPLE_FESTIVAL -> lerpColorRgb(0xFF1A0F18.toInt(), 0xFF4B281E.toInt(), day)
            else -> lerpColorRgb(0xFF071212.toInt(), 0xFF13331F.toInt(), day)
        }
        val fgHighlight = lerpColorRgb(fgColor, palette.sunGlowColor, 0.22f)
        val rng = World2DBiomeArtRenderer.SeedRng(config.seed xor 0x777999)

        canvas.save()
        canvas.translate(config.fgOffsetX * w, config.fgOffsetY * h)
        paint.style = Paint.Style.FILL

        val bladeZones = listOf(-0.24f..0.15f, 0.85f..1.24f)
        for (zone in bladeZones) {
            for (i in 0 until 16) {
                val bx = w * rng.range(zone.start, zone.endInclusive)
                val bladeH = h * rng.range(0.07f, 0.175f)
                val bladeW = w * rng.range(0.008f, 0.018f)
                val phase = rng.range(0f, 6.28f)
                val bend = sin(timeSec * (1.7f + wind * 2.4f) + phase) * (8f + 22f * wind) +
                    (if (bx < w * 0.5f) 11f else -11f)

                paint.color = if (i % 3 == 0) fgHighlight else fgColor
                path.reset()
                path.moveTo(bx - bladeW * 0.5f, h * 1.07f)
                path.quadTo(bx + bend * 0.45f, h * 1.02f - bladeH * 0.55f, bx + bend, h * 1.02f - bladeH)
                path.quadTo(bx + bladeW * 0.6f + bend * 0.35f, h * 1.02f - bladeH * 0.48f, bx + bladeW * 0.5f, h * 1.07f)
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        if (config.biome == World2DBiome.VILLAGE_COURTYARD ||
            config.biome == World2DBiome.FOREST_RIVER ||
            config.biome == World2DBiome.TEMPLE_FESTIVAL
        ) {
            val swayTop = sin(timeSec * (1.3f + wind * 1.6f)) * (4f + 12f * wind)
            paint.color = withAlpha(fgColor, 0.85f)
            canvas.drawOval(-w * 0.08f + swayTop * 0.4f, -h * 0.06f, w * 0.14f + swayTop * 0.4f, h * 0.09f, paint)
            canvas.drawOval(w * 0.02f + swayTop * 0.6f, -h * 0.04f, w * 0.18f + swayTop * 0.6f, h * 0.06f, paint)
            canvas.drawOval(w * 0.86f + swayTop * 0.5f, -h * 0.06f, w * 1.08f + swayTop * 0.5f, h * 0.09f, paint)
            canvas.drawOval(w * 0.82f + swayTop * 0.7f, -h * 0.04f, w * 0.98f + swayTop * 0.7f, h * 0.06f, paint)
        }
        canvas.restore()
    }

    private fun parseHexColorOrNull(hex: String): Int? {
        val clean = hex.trim()
        if (!clean.startsWith("#") || (clean.length != 7 && clean.length != 9)) return null
        return runCatching {
            val raw = clean.substring(1).toLong(16)
            if (clean.length == 7) (0xFF000000L or raw).toInt() else raw.toInt()
        }.getOrNull()
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    internal fun lerpColorRgb(c1: Int, c2: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val a1 = (c1 ushr 24) and 0xFF
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF
        val a2 = (c2 ushr 24) and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF
        val a = (a1 + ((a2 - a1) * clamped).toInt()).coerceIn(0, 255)
        val r = (r1 + ((r2 - r1) * clamped).toInt()).coerceIn(0, 255)
        val g = (g1 + ((g2 - g1) * clamped).toInt()).coerceIn(0, 255)
        val b = (b1 + ((b2 - b1) * clamped).toInt()).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    internal fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
