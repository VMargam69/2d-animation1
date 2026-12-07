package com.example.engine

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.engine.ProceduralWorld2DEngine.WorldSkyPalette
import com.example.engine.ProceduralWorld2DEngine.lerpColorRgb
import com.example.engine.ProceduralWorld2DEngine.withAlpha
import com.example.model.ProceduralWorld2DConfig
import com.example.model.World2DBiome
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * High-Art 2D Storybook & Anime Illustration renderer for all 6 procedural biomes.
 *
 * Replaces simplistic primitives with multi-tone shaded architecture, rim-lit foliage canopies,
 * faceted sunlit/shadow mountain ridges, reflective animated rivers/roads, carved temple
 * architecture, wind-rippled desert dunes, and textured stage ground planes.
 */
internal object World2DBiomeArtRenderer {

    internal class SeedRng(seed: Int) {
        private var state: Long = (seed.toLong() xor 0x5DEECE66DL) and ((1L shl 48) - 1L)
        fun nextFloat(): Float {
            state = (state * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1L)
            return ((state ushr 24).toInt() and 0xFFFFFF) / 16777216f
        }
        fun range(minVal: Float, maxVal: Float): Float = minVal + (maxVal - minVal) * nextFloat()
    }

    // -------------------------------------------------------------------------
    // LAYER 3: DETAILED FAR HORIZON SILHOUETTES + ATMOSPHERIC DEPTH HAZE
    // -------------------------------------------------------------------------
    fun drawFarHorizon(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        config: ProceduralWorld2DConfig,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val rng = SeedRng(config.seed xor 0x3579BD)
        val day = palette.daylightFactor
        val haze = config.atmosphericHaze.coerceIn(0f, 1f)
        val left = -w * 0.50f
        val right = w * 1.50f

        canvas.save()
        canvas.translate(config.farOffsetX * w, config.farOffsetY * h)

        val farBase = when (config.biome) {
            World2DBiome.DESERT_DUNES -> lerpColorRgb(0xFF4A314C.toInt(), 0xFFD68D57.toInt(), day)
            World2DBiome.CITY_NIGHT -> lerpColorRgb(0xFF101936.toInt(), 0xFF4A6085.toInt(), day)
            World2DBiome.MOUNTAIN_DAWN -> lerpColorRgb(0xFF1A294B.toInt(), 0xFF5D7FA8.toInt(), day)
            World2DBiome.TEMPLE_FESTIVAL -> lerpColorRgb(0xFF281D3B.toInt(), 0xFF7B6B82.toInt(), day)
            else -> lerpColorRgb(0xFF172744.toInt(), 0xFF4F7C8C.toInt(), day)
        }
        val farTinted = lerpColorRgb(farBase, palette.hazeColor, 0.25f + 0.30f * haze)
        paint.style = Paint.Style.FILL

        when (config.biome) {
            World2DBiome.MOUNTAIN_DAWN -> {
                // 3 cascading alpine mountain ranges with faceted sunlit vs shadowed faces!
                val snowSun = lerpColorRgb(0xFFA2BADE.toInt(), lerpColorRgb(0xFFFFF7ED.toInt(), palette.sunGlowColor, 0.35f), day)
                val snowShade = lerpColorRgb(0xFF33476E.toInt(), 0xFF8FB0D6.toInt(), day)
                drawFacetedMountainRange(
                    canvas, left, right, horizonY, h * 0.36f, 9, rng,
                    litColor = lerpColorRgb(farTinted, palette.sunGlowColor, 0.16f),
                    shadeColor = lerpColorRgb(farTinted, 0xFF0E1730.toInt(), 0.30f),
                    snowLit = snowSun, snowShade = snowShade, paint = paint, path = path
                )
                val midCol = lerpColorRgb(0xFF14223B.toInt(), 0xFF3F6680.toInt(), day)
                drawFacetedMountainRange(
                    canvas, left, right, horizonY + h * 0.025f, h * 0.24f, 11, rng,
                    litColor = lerpColorRgb(midCol, palette.hazeColor, 0.20f * haze),
                    shadeColor = lerpColorRgb(midCol, 0xFF0A1224.toInt(), 0.35f),
                    snowLit = lerpColorRgb(snowSun, midCol, 0.35f), snowShade = null, paint = paint, path = path
                )
            }
            World2DBiome.CITY_NIGHT -> {
                // Layered metropolitan skyline haze with rooftop spires and subtle tower lights
                var bx = left
                while (bx < right) {
                    val bw = rng.range(w * 0.032f, w * 0.072f)
                    val bh = rng.range(h * 0.13f, h * 0.34f)
                    val top = horizonY - bh
                    paint.shader = LinearGradient(
                        bx, top, bx, horizonY,
                        lerpColorRgb(farTinted, 0xFF0A1026.toInt(), 0.25f),
                        lerpColorRgb(farTinted, palette.horizonColor, 0.28f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(bx, top, bx + bw + 1f, horizonY + h * 0.08f, paint)
                    paint.shader = null
                    // Stepped tower crown & red aviation beacon
                    if (rng.nextFloat() > 0.55f) {
                        val cw = bw * 0.55f
                        paint.color = farTinted
                        canvas.drawRect(bx + (bw - cw) * 0.5f, top - h * 0.024f, bx + (bw + cw) * 0.5f, top, paint)
                        val spX = bx + bw * 0.5f
                        canvas.drawRect(spX - 1.2f, top - h * 0.065f, spX + 1.2f, top - h * 0.022f, paint)
                        if (palette.lampGlowFactor > 0.2f) {
                            paint.color = withAlpha(0xFFFF4D6D.toInt(), 0.85f * palette.lampGlowFactor)
                            canvas.drawCircle(spX, top - h * 0.066f, 2.6f, paint)
                        }
                    }
                    bx += bw * 0.88f
                }
            }
            World2DBiome.DESERT_DUNES -> {
                drawSmoothDuneSilhouette(canvas, left, right, horizonY, h * 0.20f, 6, rng, farTinted, palette.sunGlowColor, paint, path)
                // Distant sandstone desert fortress silhouette with Chhatri domes
                val fx = w * 0.22f
                val fy = horizonY - h * 0.105f
                val fw = w * 0.13f
                val fh = h * 0.062f
                paint.color = lerpColorRgb(farTinted, 0xFF6B3E2B.toInt(), 0.38f)
                canvas.drawRect(fx, fy - fh * 0.55f, fx + fw, fy + fh * 0.6f, paint)
                for (d in 0..2) {
                    val dx = fx + fw * (0.18f + d * 0.32f)
                    canvas.drawCircle(dx, fy - fh * 0.62f, fh * 0.26f, paint)
                    canvas.drawRect(dx - fh * 0.18f, fy - fh * 0.62f, dx + fh * 0.18f, fy - fh * 0.25f, paint)
                }
            }
            else -> {
                // Rolling painterly countryside / forest hills with sunlit ridge rims
                drawSmoothHillRange(canvas, left, right, horizonY, h * 0.23f, 7, rng, farTinted, lerpColorRgb(farTinted, palette.sunGlowColor, 0.22f), paint, path)
                val secondCol = lerpColorRgb(0xFF142438.toInt(), 0xFF3E6F6C.toInt(), day)
                val secondTinted = lerpColorRgb(secondCol, palette.hazeColor, 0.18f * haze)
                drawSmoothHillRange(canvas, left, right, horizonY + h * 0.02f, h * 0.14f, 9, rng, secondTinted, lerpColorRgb(secondTinted, palette.sunGlowColor, 0.15f), paint, path)
            }
        }

        // Soft multi-stop atmospheric depth mist bridging Layer 3 into Layer 4
        if (haze > 0.02f) {
            paint.shader = LinearGradient(
                0f, horizonY - h * 0.15f, 0f, horizonY + h * 0.05f,
                intArrayOf(
                    withAlpha(palette.hazeColor, 0f),
                    withAlpha(palette.hazeColor, 0.50f * haze),
                    withAlpha(palette.hazeColor, 0.12f * haze)
                ),
                floatArrayOf(0f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(left, horizonY - h * 0.15f, right, horizonY + h * 0.05f, paint)
            paint.shader = null
        }

        canvas.restore()
    }

    private fun drawFacetedMountainRange(
        canvas: Canvas,
        left: Float,
        right: Float,
        baseY: Float,
        maxAmp: Float,
        peaks: Int,
        rng: SeedRng,
        litColor: Int,
        shadeColor: Int,
        snowLit: Int,
        snowShade: Int?,
        paint: Paint,
        path: Path
    ) {
        val step = (right - left) / peaks
        for (i in 0 until peaks) {
            val px = left + (i + 0.5f) * step + rng.range(-step * 0.18f, step * 0.18f)
            val peakH = maxAmp * rng.range(0.58f, 1.0f)
            val py = baseY - peakH
            val halfW = step * rng.range(0.75f, 1.15f)
            val ridgeShift = rng.range(-halfW * 0.14f, halfW * 0.18f)

            // Left (Sunlit) Facet
            path.reset()
            path.moveTo(px, py)
            path.lineTo(px - halfW, baseY + maxAmp * 0.25f)
            path.lineTo(px + ridgeShift, baseY + maxAmp * 0.25f)
            path.close()
            paint.color = litColor
            canvas.drawPath(path, paint)

            // Right (Shadowed) Facet
            path.reset()
            path.moveTo(px, py)
            path.lineTo(px + ridgeShift, baseY + maxAmp * 0.25f)
            path.lineTo(px + halfW, baseY + maxAmp * 0.25f)
            path.close()
            paint.color = shadeColor
            canvas.drawPath(path, paint)

            // Sunlit & Shadow Snow Cap
            val capH = peakH * 0.36f
            path.reset()
            path.moveTo(px, py)
            path.lineTo(px - halfW * 0.36f, py + capH)
            path.lineTo(px - halfW * 0.12f, py + capH * 0.78f)
            path.lineTo(px + ridgeShift * 0.35f, py + capH * 1.04f)
            path.close()
            paint.color = withAlpha(snowLit, 0.86f)
            canvas.drawPath(path, paint)

            if (snowShade != null) {
                path.reset()
                path.moveTo(px, py)
                path.lineTo(px + ridgeShift * 0.35f, py + capH * 1.04f)
                path.lineTo(px + halfW * 0.16f, py + capH * 0.80f)
                path.lineTo(px + halfW * 0.35f, py + capH * 0.94f)
                path.close()
                paint.color = withAlpha(snowShade, 0.78f)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawSmoothHillRange(
        canvas: Canvas,
        left: Float,
        right: Float,
        baseY: Float,
        maxAmp: Float,
        hills: Int,
        rng: SeedRng,
        fillColor: Int,
        rimColor: Int,
        paint: Paint,
        path: Path
    ) {
        val step = (right - left) / hills
        path.reset()
        path.moveTo(left, baseY + maxAmp * 0.45f)
        var px = left
        var py = baseY - maxAmp * rng.range(0.28f, 0.72f)
        path.lineTo(px, py)
        for (i in 1..hills) {
            val nx = left + i * step
            val ny = baseY - maxAmp * rng.range(0.24f, 0.96f)
            val cx = (px + nx) * 0.5f
            val cy = min(py, ny) - maxAmp * rng.range(0.08f, 0.24f)
            path.quadTo(cx, cy, nx, ny)
            px = nx
            py = ny
        }
        path.lineTo(right, baseY + maxAmp * 0.45f)
        path.close()
        paint.shader = LinearGradient(
            0f, baseY - maxAmp, 0f, baseY + maxAmp * 0.2f,
            rimColor, fillColor, Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null
    }

    private fun drawSmoothDuneSilhouette(
        canvas: Canvas,
        left: Float,
        right: Float,
        baseY: Float,
        maxAmp: Float,
        hills: Int,
        rng: SeedRng,
        fillColor: Int,
        sunColor: Int,
        paint: Paint,
        path: Path
    ) {
        drawSmoothHillRange(canvas, left, right, baseY, maxAmp, hills, rng, fillColor, lerpColorRgb(fillColor, sunColor, 0.30f), paint, path)
    }

    // -------------------------------------------------------------------------
    // LAYER 4: STUDIO-GRADE BIOME MIDGROUND STORY SETS
    // -------------------------------------------------------------------------
    fun drawMidgroundStorySet(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        config: ProceduralWorld2DConfig,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val rng = SeedRng(config.seed xor 0x654321)
        val sway = sin(timeSec * (1.25f + config.windStrength * 1.9f)) * (3.5f + 7.5f * config.windStrength)
        val sc = config.midScale.coerceIn(0.6f, 1.6f)

        canvas.save()
        canvas.translate(config.midOffsetX * w, config.midOffsetY * h)
        if (abs(sc - 1f) > 0.005f) {
            canvas.translate(w * 0.5f, horizonY)
            canvas.scale(sc, sc)
            canvas.translate(-w * 0.5f, -horizonY)
        }

        val effFlagWind = max(config.windStrength, config.ambientLife.flagWindStrength)
        when (config.biome) {
            World2DBiome.VILLAGE_COURTYARD -> drawRichVillageMidground(canvas, w, h, horizonY, timeSec, sway, effFlagWind, rng, palette, paint, path)
            World2DBiome.FOREST_RIVER -> drawRichForestRiverMidground(canvas, w, h, horizonY, timeSec, sway, rng, palette, paint, path)
            World2DBiome.MOUNTAIN_DAWN -> drawRichMountainDawnMidground(canvas, w, h, horizonY, timeSec, sway, rng, palette, paint, path)
            World2DBiome.CITY_NIGHT -> drawRichCityNightMidground(canvas, w, h, horizonY, timeSec, rng, palette, paint, path)
            World2DBiome.TEMPLE_FESTIVAL -> drawRichTempleFestivalMidground(canvas, w, h, horizonY, timeSec, sway, effFlagWind, rng, palette, paint, path)
            World2DBiome.DESERT_DUNES -> drawRichDesertDunesMidground(canvas, w, h, horizonY, sway, rng, palette, paint, path)
            World2DBiome.NONE -> Unit
        }

        canvas.restore()
    }

    private fun drawRichVillageMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        sway: Float,
        flagWind: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val foliageDeep = lerpColorRgb(0xFF0E2026.toInt(), 0xFF1D4D32.toInt(), day)
        val foliageMid = lerpColorRgb(0xFF183336.toInt(), 0xFF337340.toInt(), day)
        val foliageRim = lerpColorRgb(0xFF284B47.toInt(), lerpColorRgb(0xFF6BB254.toInt(), palette.sunGlowColor, 0.30f), day)
        val wallLit = lerpColorRgb(0xFF594348.toInt(), 0xFFE8CDA3.toInt(), day)
        val wallShade = lerpColorRgb(0xFF3A2B33.toInt(), 0xFFBE9B70.toInt(), day)
        val roofBase = lerpColorRgb(0xFF3B2424.toInt(), 0xFFA65B2E.toInt(), day)
        val roofLit = lerpColorRgb(0xFF613B33.toInt(), 0xFFD98B45.toInt(), day)

        // Distant lush hedge treeline across courtyard
        paint.style = Paint.Style.FILL
        var bx = -w * 0.35f
        while (bx < w * 1.35f) {
            val r = h * rng.range(0.032f, 0.058f)
            paint.color = foliageDeep
            canvas.drawCircle(bx, horizonY - r * 0.35f, r, paint)
            paint.color = foliageMid
            canvas.drawCircle(bx - r * 0.18f, horizonY - r * 0.55f, r * 0.72f, paint)
            bx += r * 1.15f
        }

        // Graceful arched coconut palms
        for (i in 0 until 6) {
            val px = w * (floatArrayOf(-0.14f, 0.05f, 0.34f, 0.69f, 0.94f, 1.14f)[i]) + rng.range(-w * 0.015f, w * 0.015f)
            val ph = h * rng.range(0.24f, 0.35f)
            val lean = (if (i % 2 == 0) 1f else -1f) * w * 0.028f + sway * 0.5f
            drawPaintedPalmTree(canvas, px, horizonY + h * 0.012f, ph, lean, foliageDeep, foliageRim, paint, path)
        }

        // Grand shaded Banyan tree with aerial roots & sunlit dappled crown
        val treeX = w * 0.81f
        val trunkDark = lerpColorRgb(0xFF24191D.toInt(), 0xFF4E3323.toInt(), day)
        val trunkLit = lerpColorRgb(0xFF38272B.toInt(), 0xFF785138.toInt(), day)
        paint.color = trunkDark
        path.reset()
        path.moveTo(treeX - w * 0.032f, horizonY + h * 0.018f)
        path.quadTo(treeX - w * 0.022f, horizonY - h * 0.07f, treeX - w * 0.038f, horizonY - h * 0.145f)
        path.lineTo(treeX + w * 0.038f, horizonY - h * 0.145f)
        path.quadTo(treeX + w * 0.022f, horizonY - h * 0.07f, treeX + w * 0.034f, horizonY + h * 0.018f)
        path.close()
        canvas.drawPath(path, paint)
        paint.color = trunkLit
        canvas.drawRect(treeX - w * 0.018f, horizonY - h * 0.135f, treeX - w * 0.004f, horizonY + h * 0.012f, paint)

        // Hanging Banyan aerial roots swaying softly
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.1f
        paint.color = trunkDark
        for (rIdx in -2..2) {
            val rx = treeX + rIdx * w * 0.024f
            path.reset()
            path.moveTo(rx, horizonY - h * 0.14f)
            path.quadTo(rx + sway * 0.35f, horizonY - h * 0.07f, rx + sway * 0.55f, horizonY - h * 0.005f)
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        drawLayeredCanopy(canvas, treeX + sway * 0.25f, horizonY - h * 0.185f, h * 0.115f, foliageDeep, foliageMid, foliageRim, paint)

        // Detailed illustrated Odisha/Indian Village Cottage (left) + background barn (center-right)
        drawDetailedVillageHut(
            canvas, w * 0.21f, horizonY + h * 0.016f, w * 0.23f, h * 0.185f,
            wallLit, wallShade, roofBase, roofLit, palette.lampGlowFactor, paint, path
        )
        drawDetailedVillageHut(
            canvas, w * 0.55f, horizonY + h * 0.006f, w * 0.155f, h * 0.13f,
            wallShade, lerpColorRgb(wallShade, 0xFF1E1418.toInt(), 0.25f), roofBase, roofLit, palette.lampGlowFactor, paint, path
        )

        // Warm earthen compound wall with subtle Jhoti/Alpana festive dot border
        val wallTop = horizonY - h * 0.022f
        paint.shader = LinearGradient(0f, wallTop, 0f, horizonY + h * 0.02f, wallLit, wallShade, Shader.TileMode.CLAMP)
        canvas.drawRect(-w * 0.40f, wallTop, w * 1.40f, horizonY + h * 0.018f, paint)
        paint.shader = null
        paint.color = withAlpha(0xFFFFF4E0.toInt(), 0.35f + 0.30f * day)
        var dx = -w * 0.30f
        while (dx < w * 1.30f) {
            canvas.drawCircle(dx, wallTop + h * 0.012f, 2.2f, paint)
            dx += w * 0.022f
        }

        // Clay pots (Matka) stacked beside cottage veranda
        val potColor = lerpColorRgb(0xFF4A2520.toInt(), 0xFFB85432.toInt(), day)
        val potRim = lerpColorRgb(0xFF6B362A.toInt(), 0xFFE38154.toInt(), day)
        drawClayPot(canvas, w * 0.34f, horizonY + h * 0.016f, h * 0.022f, potColor, potRim, paint)
        drawClayPot(canvas, w * 0.362f, horizonY + h * 0.018f, h * 0.016f, potColor, potRim, paint)

        // Hanging warm glowing courtyard lanterns + Verlet swaying veranda lanterns & bamboo pennant
        drawGlowingGarlandString(canvas, w * 0.32f, horizonY - h * 0.115f, w * 0.74f, horizonY - h * 0.13f, 8, palette.lampGlowFactor, timeSec, sway * 0.28f, paint, path)
        VerletCloth2DEngine.drawVerletHangingLantern(
            canvas = canvas,
            anchorX = w * 0.255f,
            anchorY = horizonY - h * 0.105f,
            cordLen = h * 0.032f,
            lanternRadius = (h * 0.011f).coerceIn(5f, 12f),
            timeSec = timeSec,
            windStrength = flagWind,
            glowAlpha = max(0.35f, palette.lampGlowFactor),
            seed = 107
        )
        VerletCloth2DEngine.drawVerletHangingLantern(
            canvas = canvas,
            anchorX = w * 0.765f,
            anchorY = horizonY - h * 0.120f,
            cordLen = h * 0.036f,
            lanternRadius = (h * 0.011f).coerceIn(5f, 12f),
            timeSec = timeSec,
            windStrength = flagWind,
            glowAlpha = max(0.35f, palette.lampGlowFactor),
            seed = 131
        )
        // Village bamboo courtyard flag pole + Verlet fluttering flag
        val poleX = w * 0.635f
        val poleTopY = horizonY - h * 0.205f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.6f
        paint.color = lerpColorRgb(0xFF4A3628.toInt(), 0xFF8C6B43.toInt(), day)
        canvas.drawLine(poleX, horizonY + h * 0.01f, poleX, poleTopY, paint)
        VerletCloth2DEngine.drawVerletFlag(
            canvas = canvas,
            poleX = poleX,
            poleTopY = poleTopY,
            flagLen = w * 0.068f,
            flagHeight = h * 0.032f,
            timeSec = timeSec,
            windStrength = flagWind,
            primaryColor = 0xFFFF7034.toInt(),
            stripeColor = 0xFFFFD166.toInt(),
            swallowtail = true,
            seed = 73
        )
    }

    private fun drawDetailedVillageHut(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        hutW: Float,
        hutH: Float,
        wallLit: Int,
        wallShade: Int,
        roofBase: Int,
        roofLit: Int,
        lampGlow: Float,
        paint: Paint,
        path: Path
    ) {
        val bodyH = hutH * 0.54f
        val roofH = hutH * 0.56f
        val leftX = cx - hutW * 0.43f
        val rightX = cx + hutW * 0.43f

        // Shaded mud-plaster wall with light gradient
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(leftX, baseY - bodyH, rightX, baseY, wallLit, wallShade, Shader.TileMode.CLAMP)
        canvas.drawRect(leftX, baseY - bodyH, rightX, baseY, paint)
        paint.shader = null

        // Terracotta plinth base + decorative cream stripe
        paint.color = lerpColorRgb(wallShade, 0xFF3E221A.toInt(), 0.42f)
        canvas.drawRect(cx - hutW * 0.48f, baseY - bodyH * 0.22f, cx + hutW * 0.48f, baseY, paint)
        paint.color = withAlpha(0xFFFFF3DB.toInt(), 0.48f)
        canvas.drawRect(cx - hutW * 0.45f, baseY - bodyH * 0.25f, cx + hutW * 0.45f, baseY - bodyH * 0.21f, paint)

        // Timber veranda pillars
        paint.color = lerpColorRgb(roofBase, 0xFF24140E.toInt(), 0.45f)
        val postW = max(3f, hutW * 0.024f)
        canvas.drawRect(leftX + hutW * 0.04f, baseY - bodyH, leftX + hutW * 0.04f + postW, baseY - bodyH * 0.20f, paint)
        canvas.drawRect(rightX - hutW * 0.04f - postW, baseY - bodyH, rightX - hutW * 0.04f, baseY - bodyH * 0.20f, paint)

        // Under-eave cast shadow on upper wall (adds instant 3D depth!)
        paint.color = withAlpha(0xFF1A0F14.toInt(), 0.34f)
        canvas.drawRect(leftX, baseY - bodyH, rightX, baseY - bodyH * 0.78f, paint)

        // Layered curved thatched Chala roof
        path.reset()
        path.moveTo(cx - hutW * 0.56f, baseY - bodyH + 6f)
        path.cubicTo(cx - hutW * 0.30f, baseY - bodyH - roofH * 0.65f, cx - hutW * 0.14f, baseY - bodyH - roofH * 0.98f, cx, baseY - bodyH - roofH)
        path.cubicTo(cx + hutW * 0.14f, baseY - bodyH - roofH * 0.98f, cx + hutW * 0.30f, baseY - bodyH - roofH * 0.65f, cx + hutW * 0.56f, baseY - bodyH + 6f)
        path.close()
        paint.shader = LinearGradient(cx - hutW * 0.35f, baseY - bodyH - roofH, cx + hutW * 0.45f, baseY - bodyH, roofLit, roofBase, Shader.TileMode.CLAMP)
        canvas.drawPath(path, paint)
        paint.shader = null

        // Painted straw thatch texture ribs across roof
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f
        paint.color = withAlpha(roofLit, 0.48f)
        for (s in -4..4) {
            val frac = s / 4.5f
            canvas.drawLine(
                cx + frac * hutW * 0.12f, baseY - bodyH - roofH * 0.90f,
                cx + frac * hutW * 0.48f, baseY - bodyH + 3f,
                paint
            )
        }
        paint.style = Paint.Style.FILL

        // Arched timber doorway
        val doorW = hutW * 0.17f
        val doorH = bodyH * 0.56f
        paint.color = lerpColorRgb(0xFF2E1A14.toInt(), 0xFF5B3420.toInt(), 1f - lampGlow * 0.35f)
        canvas.drawRoundRect(cx - doorW * 0.65f, baseY - bodyH * 0.22f - doorH, cx + doorW * 0.35f, baseY - bodyH * 0.22f, 6f, 6f, paint)

        // Glowing framed window with wooden mullions & warm halo
        val winX = cx + hutW * 0.22f
        val winY = baseY - bodyH * 0.54f
        val winS = hutW * 0.088f
        paint.color = lerpColorRgb(0xFF281814.toInt(), 0xFF54301D.toInt(), 0.7f)
        canvas.drawRect(winX - winS * 1.18f, winY - winS * 1.18f, winX + winS * 1.18f, winY + winS * 1.18f, paint)
        paint.color = lerpColorRgb(0xFF33475B.toInt(), 0xFFFFD166.toInt(), (0.35f + 0.65f * lampGlow).coerceIn(0f, 1f))
        canvas.drawRect(winX - winS, winY - winS, winX + winS, winY + winS, paint)
        paint.color = lerpColorRgb(0xFF281814.toInt(), 0xFF54301D.toInt(), 0.7f)
        canvas.drawRect(winX - 1.5f, winY - winS, winX + 1.5f, winY + winS, paint)
        canvas.drawRect(winX - winS, winY - 1.5f, winX + winS, winY + 1.5f, paint)
        if (lampGlow > 0.12f) {
            val r = winS * 4.8f
            paint.shader = RadialGradient(
                winX, winY, r,
                intArrayOf(withAlpha(0xFFFFB74D.toInt(), 0.48f * lampGlow), 0x00FFB74D),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(winX, winY, r, paint)
            paint.shader = null
        }
    }

    private fun drawClayPot(canvas: Canvas, cx: Float, baseY: Float, r: Float, bodyColor: Int, rimColor: Int, paint: Paint) {
        paint.style = Paint.Style.FILL
        paint.color = bodyColor
        canvas.drawOval(cx - r, baseY - r * 1.75f, cx + r, baseY, paint)
        paint.color = rimColor
        canvas.drawOval(cx - r * 0.55f, baseY - r * 2.0f, cx + r * 0.55f, baseY - r * 1.55f, paint)
        paint.color = withAlpha(0xFFFFE5B8.toInt(), 0.35f)
        canvas.drawCircle(cx - r * 0.32f, baseY - r * 1.05f, r * 0.24f, paint)
    }

    private fun drawRichForestRiverMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        sway: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val pineDeep = lerpColorRgb(0xFF0B1C24.toInt(), 0xFF184438.toInt(), day)
        val pineMid = lerpColorRgb(0xFF122C32.toInt(), 0xFF286548.toInt(), day)
        val pineRim = lerpColorRgb(0xFF1E4242.toInt(), lerpColorRgb(0xFF5DA656.toInt(), palette.sunGlowColor, 0.28f), day)
        val trunkCol = lerpColorRgb(0xFF1D151A.toInt(), 0xFF4A3327.toInt(), day)

        // Layered cedar/pine forest framing left & right river valley
        var x = -w * 0.38f
        while (x < w * 1.38f) {
            if (x !in (w * 0.34f)..(w * 0.66f)) {
                val th = h * rng.range(0.16f, 0.30f)
                val tw = th * rng.range(0.36f, 0.52f)
                drawDetailedConifer(canvas, x, horizonY + h * 0.025f, tw, th, sway * 0.32f, trunkCol, pineDeep, pineMid, pineRim, paint, path)
            }
            x += w * rng.range(0.038f, 0.062f)
        }

        // Broad-leaf storybook trees on both riverbanks
        for (txNorm in floatArrayOf(0.14f, 0.86f)) {
            val tx = w * txNorm
            paint.style = Paint.Style.FILL
            paint.color = trunkCol
            canvas.drawRect(tx - w * 0.012f, horizonY - h * 0.14f, tx + w * 0.012f, horizonY + h * 0.02f, paint)
            drawLayeredCanopy(canvas, tx + sway * 0.22f, horizonY - h * 0.16f, h * 0.095f, pineDeep, pineMid, pineRim, paint)
        }

        // Winding shimmering river reflecting sky & sunlit horizon
        val riverTop = lerpColorRgb(palette.horizonColor, 0xFF38BDF8.toInt(), 0.26f * day)
        val riverMid = lerpColorRgb(0xFF143554.toInt(), 0xFF247A9C.toInt(), day)
        val riverDeep = lerpColorRgb(0xFF0A1B33.toInt(), 0xFF145273.toInt(), day)
        path.reset()
        path.moveTo(w * 0.45f, horizonY - h * 0.01f)
        path.cubicTo(w * 0.40f, horizonY + h * 0.08f, w * 0.24f, horizonY + h * 0.15f, w * 0.16f, horizonY + h * 0.30f)
        path.lineTo(w * 0.84f, horizonY + h * 0.30f)
        path.cubicTo(w * 0.72f, horizonY + h * 0.15f, w * 0.58f, horizonY + h * 0.08f, w * 0.55f, horizonY - h * 0.01f)
        path.close()
        paint.shader = LinearGradient(
            0f, horizonY, 0f, horizonY + h * 0.28f,
            intArrayOf(riverTop, riverMid, riverDeep),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // Sunlit specular river reflections & flowing ripples
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 15) {
            val f = (i + 0.4f) / 15f
            val ry = horizonY + f * h * 0.24f
            val span = w * (0.045f + f * 0.21f)
            val drift = sin(timeSec * 2.2f + i * 1.35f) * w * 0.022f
            val rx = w * 0.50f + drift
            paint.strokeWidth = (1.3f + f * 2.6f) * (min(w, h) / 720f)
            paint.color = withAlpha(palette.sunGlowColor, 0.22f + 0.35f * (1f - abs(f - 0.35f)))
            canvas.drawLine(rx - span * 0.38f, ry, rx + span * 0.38f, ry, paint)
        }
        paint.style = Paint.Style.FILL

        // Mossy riverbank boulders & blooming water lilies
        val rockDark = lerpColorRgb(0xFF1A222E.toInt(), 0xFF4A5568.toInt(), day)
        val rockLit = lerpColorRgb(0xFF2D394A.toInt(), 0xFF7B8799.toInt(), day)
        for (rxNorm in floatArrayOf(0.28f, 0.33f, 0.69f, 0.75f)) {
            val rx = w * rxNorm
            val ry = horizonY + h * rng.range(0.01f, 0.045f)
            val rw = w * rng.range(0.024f, 0.042f)
            val rh = rw * 0.58f
            paint.color = rockDark
            canvas.drawOval(rx - rw, ry - rh, rx + rw, ry + rh * 0.6f, paint)
            paint.color = rockLit
            canvas.drawOval(rx - rw * 0.72f, ry - rh * 0.88f, rx + rw * 0.35f, ry + rh * 0.05f, paint)
        }
    }

    private fun drawRichMountainDawnMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        sway: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val pineDeep = lerpColorRgb(0xFF0E1B30.toInt(), 0xFF1A3F42.toInt(), day)
        val pineMid = lerpColorRgb(0xFF162A42.toInt(), 0xFF285C56.toInt(), day)
        val pineRim = lerpColorRgb(0xFF284260.toInt(), lerpColorRgb(0xFF69A886.toInt(), palette.sunGlowColor, 0.32f), day)
        val trunkCol = lerpColorRgb(0xFF1D1824.toInt(), 0xFF4A362C.toInt(), day)

        // Alpine valley conifers
        for (i in 0 until 15) {
            val px = -w * 0.25f + i * (w * 0.105f) + rng.range(-w * 0.02f, w * 0.02f)
            if (px in (w * 0.55f)..(w * 0.79f)) continue
            val th = h * rng.range(0.13f, 0.24f)
            drawDetailedConifer(canvas, px, horizonY + h * 0.02f, th * 0.40f, th, sway * 0.35f, trunkCol, pineDeep, pineMid, pineRim, paint, path)
        }

        // Cozy stone-and-timber Himalayan Chalet with animated rising chimney smoke
        val lx = w * 0.67f
        val lw = w * 0.17f
        val lh = h * 0.14f
        val chX = lx + lw * 0.24f
        val chTopY = horizonY - lh * 1.02f
        paint.style = Paint.Style.FILL
        paint.color = lerpColorRgb(0xFF332D3B.toInt(), 0xFF7A6D68.toInt(), day)
        canvas.drawRect(chX - lw * 0.05f, chTopY, chX + lw * 0.05f, horizonY - lh * 0.62f, paint)

        // Curling soft chimney smoke puffs
        for (s in 0 until 5) {
            val age = ((timeSec * 0.45f + s * 0.2f) % 1f)
            val sx = chX + age * (18f + sway * 1.6f) + sin(timeSec * 1.5f + s) * 4f
            val sy = chTopY - age * h * 0.11f
            val sr = (4f + age * 14f) * (min(w, h) / 720f)
            paint.color = withAlpha(palette.cloudLitColor, (1f - age) * 0.35f)
            canvas.drawCircle(sx, sy, sr, paint)
        }

        // Chalet walls, stone base, pitched snow-dusted roof & warm windows
        paint.color = lerpColorRgb(0xFF382728.toInt(), 0xFF946242.toInt(), day)
        canvas.drawRect(lx - lw * 0.42f, horizonY - lh * 0.58f, lx + lw * 0.42f, horizonY + h * 0.015f, paint)
        paint.color = lerpColorRgb(0xFF2B2836.toInt(), 0xFF6B6E75.toInt(), day)
        canvas.drawRect(lx - lw * 0.44f, horizonY - lh * 0.18f, lx + lw * 0.44f, horizonY + h * 0.015f, paint)
        path.reset()
        path.moveTo(lx - lw * 0.55f, horizonY - lh * 0.54f)
        path.lineTo(lx, horizonY - lh * 1.08f)
        path.lineTo(lx + lw * 0.55f, horizonY - lh * 0.54f)
        path.close()
        paint.color = lerpColorRgb(0xFF201D2E.toInt(), 0xFF473A4A.toInt(), day)
        canvas.drawPath(path, paint)
        // Snow edge along roof eaves
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.2f
        paint.color = withAlpha(0xFFF8FAFC.toInt(), 0.72f)
        path.reset()
        path.moveTo(lx - lw * 0.54f, horizonY - lh * 0.55f)
        path.lineTo(lx, horizonY - lh * 1.08f)
        path.lineTo(lx + lw * 0.54f, horizonY - lh * 0.55f)
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL

        val wy = horizonY - lh * 0.36f
        paint.color = 0xFFFFD166.toInt()
        canvas.drawRect(lx - lw * 0.18f, wy - lh * 0.10f, lx - lw * 0.04f, wy + lh * 0.09f, paint)
        canvas.drawRect(lx + lw * 0.06f, wy - lh * 0.10f, lx + lw * 0.20f, wy + lh * 0.09f, paint)

        // Fluttering colorful Himalayan prayer flags
        val flagColors = intArrayOf(0xFF3B82F6.toInt(), 0xFFF8FAFC.toInt(), 0xFFEF4444.toInt(), 0xFF22C55E.toInt(), 0xFFFACC15.toInt())
        val x1 = w * 0.12f
        val y1 = horizonY - h * 0.13f
        val x2 = w * 0.54f
        val y2 = horizonY - h * 0.095f
        paint.color = trunkCol
        canvas.drawRect(x1 - 3f, y1 - 8f, x1 + 3f, horizonY + h * 0.02f, paint)
        canvas.drawRect(x2 - 3f, y2 - 8f, x2 + 3f, horizonY + h * 0.02f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0x99CBD5E1.toInt()
        path.reset()
        path.moveTo(x1, y1)
        path.quadTo((x1 + x2) * 0.5f, max(y1, y2) + h * 0.045f, x2, y2)
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        val flagCount = 13
        for (f in 1 until flagCount) {
            val t = f.toFloat() / flagCount
            val fx = x1 + (x2 - x1) * t
            val sag = 4f * t * (1f - t) * h * 0.038f
            val fy = y1 + (y2 - y1) * t + sag
            val fw = (x2 - x1) / (flagCount * 1.38f)
            val fh = h * 0.026f
            val flutter = sway * (0.28f + 0.14f * sin(timeSec * 3.5f + f))
            paint.color = flagColors[f % flagColors.size]
            path.reset()
            path.moveTo(fx - fw * 0.5f, fy)
            path.lineTo(fx + fw * 0.5f, fy)
            path.lineTo(fx + fw * 0.5f + flutter, fy + fh)
            path.lineTo(fx - fw * 0.5f + flutter, fy + fh)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun drawRichCityNightMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val bldgDark = lerpColorRgb(0xFF0E162E.toInt(), 0xFF394B68.toInt(), day)
        val bldgMid = lerpColorRgb(0xFF172447.toInt(), 0xFF52688A.toInt(), day)
        val neonColors = intArrayOf(0xFF38BDF8.toInt(), 0xFFF472B6.toInt(), 0xFFF59E0B.toInt(), 0xFF34D399.toInt())
        val litChance = 0.28f + 0.54f * palette.lampGlowFactor

        paint.style = Paint.Style.FILL
        var bx = -w * 0.36f
        var idx = 0
        while (bx < w * 1.36f) {
            val bw = rng.range(w * 0.056f, w * 0.115f)
            val bh = rng.range(h * 0.15f, h * 0.35f)
            val top = horizonY - bh
            val sideW = bw * 0.18f

            // Main front facade + darker 3D side facet
            paint.color = if (idx % 2 == 0) bldgMid else bldgDark
            canvas.drawRect(bx, top, bx + bw - sideW, horizonY + h * 0.02f, paint)
            paint.color = lerpColorRgb(bldgDark, 0xFF050914.toInt(), 0.35f)
            canvas.drawRect(bx + bw - sideW, top + 3f, bx + bw, horizonY + h * 0.02f, paint)

            // Illuminated neon sign bar near rooftop
            if (palette.lampGlowFactor > 0.25f && idx % 3 == 0) {
                val nCol = neonColors[idx % neonColors.size]
                val ny = top + bh * 0.12f
                paint.color = withAlpha(nCol, 0.85f * palette.lampGlowFactor)
                canvas.drawRoundRect(bx + bw * 0.10f, ny, bx + bw * 0.68f, ny + h * 0.018f, 3f, 3f, paint)
            }

            // Crisp window grid with warm/cyan variety
            val cols = max(2, ((bw - sideW) / (w * 0.017f)).toInt())
            val rows = max(3, (bh / (h * 0.024f)).toInt())
            val padX = bw * 0.10f
            val padY = bh * 0.20f
            val cellW = (bw - sideW - padX * 2f) / cols
            val cellH = (bh - padY - h * 0.02f) / rows
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if (rng.nextFloat() < litChance) {
                        val wCol = if (rng.nextFloat() > 0.30f) 0xFFFFD87D.toInt() else 0xFF7DD3FC.toInt()
                        paint.color = withAlpha(wCol, 0.35f + 0.65f * palette.lampGlowFactor)
                        val wx = bx + padX + c * cellW + cellW * 0.16f
                        val wy = top + padY + r * cellH + cellH * 0.20f
                        canvas.drawRect(wx, wy, wx + cellW * 0.62f, wy + cellH * 0.50f, paint)
                    }
                }
            }
            bx += bw + w * rng.range(0.004f, 0.016f)
            idx++
        }

        // Gliding distant boulevard headlight/taillight streaks along the horizon
        if (palette.lampGlowFactor > 0.2f) {
            val carX1 = ((timeSec * w * 0.18f) % (w * 1.5f)) - w * 0.25f
            val carX2 = w * 1.25f - ((timeSec * w * 0.14f) % (w * 1.5f))
            paint.color = withAlpha(0xFFFFE082.toInt(), 0.72f * palette.lampGlowFactor)
            canvas.drawRoundRect(carX1, horizonY - h * 0.012f, carX1 + w * 0.042f, horizonY - h * 0.004f, 4f, 4f, paint)
            paint.color = withAlpha(0xFFFF4D6D.toInt(), 0.72f * palette.lampGlowFactor)
            canvas.drawRoundRect(carX2, horizonY - h * 0.010f, carX2 + w * 0.036f, horizonY - h * 0.003f, 4f, 4f, paint)
        }

        // Boulevard wrought-iron street lamps casting downward light cones
        val poleColor = lerpColorRgb(0xFF080D1B.toInt(), 0xFF232F46.toInt(), day)
        for (lxNorm in floatArrayOf(0.06f, 0.28f, 0.52f, 0.76f, 0.96f)) {
            val lx = w * lxNorm
            val topY = horizonY - h * 0.12f
            paint.color = poleColor
            canvas.drawRect(lx - 2.6f, topY, lx + 2.6f, horizonY + h * 0.018f, paint)
            canvas.drawRect(lx - 2f, topY, lx + 16f, topY + 3.6f, paint)
            if (palette.lampGlowFactor > 0.12f) {
                // Soft downward volumetric light cone
                paint.shader = LinearGradient(
                    lx + 13f, topY + 4f, lx + 13f, horizonY + h * 0.04f,
                    withAlpha(0xFFFFD580.toInt(), 0.32f * palette.lampGlowFactor),
                    0x00FFD580,
                    Shader.TileMode.CLAMP
                )
                path.reset()
                path.moveTo(lx + 9f, topY + 5f)
                path.lineTo(lx + 17f, topY + 5f)
                path.lineTo(lx + 52f, horizonY + h * 0.04f)
                path.lineTo(lx - 26f, horizonY + h * 0.04f)
                path.close()
                canvas.drawPath(path, paint)
                paint.shader = null
            }
            paint.color = 0xFFFFF6CC.toInt()
            canvas.drawCircle(lx + 13f, topY + 5f, 4.2f, paint)
        }
    }

    private fun drawRichTempleFestivalMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        timeSec: Float,
        sway: Float,
        flagWind: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val stoneMain = lerpColorRgb(0xFF54303E.toInt(), 0xFFD48653.toInt(), day)
        val stoneShade = lerpColorRgb(0xFF361D2B.toInt(), 0xFFA35B36.toInt(), day)
        val stoneLit = lerpColorRgb(0xFF7D4850.toInt(), 0xFFF2B679.toInt(), day)
        val palmDark = lerpColorRgb(0xFF102029.toInt(), 0xFF1F4E35.toInt(), day)
        val palmLit = lerpColorRgb(0xFF203C42.toInt(), 0xFF478A4F.toInt(), day)

        // Framing temple palms
        drawPaintedPalmTree(canvas, w * 0.09f, horizonY + h * 0.01f, h * 0.27f, w * 0.025f + sway * 0.45f, palmDark, palmLit, paint, path)
        drawPaintedPalmTree(canvas, w * 0.91f, horizonY + h * 0.01f, h * 0.29f, -w * 0.025f + sway * 0.45f, palmDark, palmLit, paint, path)

        // Sculpted curved Kalinga Rekha Deula temple spire with ribbed profile
        val tx = w * 0.50f
        val baseW = w * 0.26f
        val spireH = h * 0.37f
        paint.style = Paint.Style.FILL

        // Wide carved plinth + stepped courtyard entrance
        paint.color = stoneShade
        canvas.drawRect(tx - baseW * 0.74f, horizonY - h * 0.036f, tx + baseW * 0.74f, horizonY + h * 0.022f, paint)
        paint.color = stoneLit
        canvas.drawRect(tx - baseW * 0.74f, horizonY - h * 0.036f, tx + baseW * 0.74f, horizonY - h * 0.030f, paint)

        // Parabolic curved Shikhara body with sunlit-left to shaded-right lighting
        val crownY = horizonY - h * 0.036f - spireH * 0.80f
        path.reset()
        path.moveTo(tx - baseW * 0.48f, horizonY - h * 0.036f)
        path.cubicTo(tx - baseW * 0.46f, horizonY - spireH * 0.42f, tx - baseW * 0.28f, crownY + h * 0.06f, tx - baseW * 0.13f, crownY)
        path.lineTo(tx + baseW * 0.13f, crownY)
        path.cubicTo(tx + baseW * 0.28f, crownY + h * 0.06f, tx + baseW * 0.46f, horizonY - spireH * 0.42f, tx + baseW * 0.48f, horizonY - h * 0.036f)
        path.close()
        paint.shader = LinearGradient(tx - baseW * 0.45f, crownY, tx + baseW * 0.45f, horizonY, stoneLit, stoneShade, Shader.TileMode.CLAMP)
        canvas.drawPath(path, paint)
        paint.shader = null

        // Horizontal Bhumi-Amla carved tier moldings
        val tiers = 8
        for (t in 1..tiers) {
            val f = t.toFloat() / (tiers + 1)
            val ty = horizonY - h * 0.036f - f * (spireH * 0.78f)
            val halfW = baseW * (0.48f * (1f - f * f * 0.68f))
            paint.color = stoneShade
            canvas.drawRect(tx - halfW, ty, tx + halfW, ty + 2.6f, paint)
            paint.color = withAlpha(stoneLit, 0.75f)
            canvas.drawRect(tx - halfW * 0.94f, ty - 2f, tx + halfW * 0.94f, ty, paint)
        }

        // Fluted Amalaka disc & Golden Kalasha crown
        paint.color = stoneLit
        canvas.drawOval(tx - baseW * 0.16f, crownY - h * 0.025f, tx + baseW * 0.16f, crownY + h * 0.010f, paint)
        paint.color = 0xFFFFD166.toInt()
        canvas.drawCircle(tx, crownY - h * 0.036f, h * 0.016f, paint)

        // Fluttering saffron Pataka banner (Verlet cloth physics!) + swaying sanctum brass lanterns
        val flagTop = crownY - h * 0.105f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.8f
        paint.color = 0xFFFFD166.toInt()
        canvas.drawLine(tx, crownY - h * 0.036f, tx, flagTop, paint)
        VerletCloth2DEngine.drawVerletFlag(
            canvas = canvas,
            poleX = tx,
            poleTopY = flagTop,
            flagLen = w * 0.12f,
            flagHeight = h * 0.044f,
            timeSec = timeSec,
            windStrength = flagWind,
            primaryColor = 0xFFFF5E2B.toInt(),
            stripeColor = 0xFFFFD166.toInt(),
            swallowtail = true,
            seed = 89
        )
        VerletCloth2DEngine.drawVerletHangingLantern(
            canvas = canvas,
            anchorX = tx - baseW * 0.24f,
            anchorY = horizonY - h * 0.135f,
            cordLen = h * 0.034f,
            lanternRadius = (h * 0.011f).coerceIn(5f, 12f),
            timeSec = timeSec,
            windStrength = flagWind,
            glowAlpha = max(0.55f, palette.lampGlowFactor),
            seed = 149
        )
        VerletCloth2DEngine.drawVerletHangingLantern(
            canvas = canvas,
            anchorX = tx + baseW * 0.24f,
            anchorY = horizonY - h * 0.135f,
            cordLen = h * 0.034f,
            lanternRadius = (h * 0.011f).coerceIn(5f, 12f),
            timeSec = timeSec,
            windStrength = flagWind,
            glowAlpha = max(0.55f, palette.lampGlowFactor),
            seed = 163
        )

        // Glowing Sanctum Garbhagriha Archway
        paint.shader = RadialGradient(
            tx, horizonY - h * 0.065f, baseW * 0.36f,
            intArrayOf(withAlpha(0xFFFFD166.toInt(), 0.78f), withAlpha(0xFFFF8F00.toInt(), 0.25f), 0x00FF8F00),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(tx, horizonY - h * 0.065f, baseW * 0.36f, paint)
        paint.shader = null
        paint.color = 0xFFFFD97D.toInt()
        canvas.drawRoundRect(tx - baseW * 0.10f, horizonY - h * 0.105f, tx + baseW * 0.10f, horizonY - h * 0.036f, 14f, 14f, paint)

        // Drifting golden festival sky lanterns rising gently in the background
        for (l in 0 until 6) {
            val lSeedX = rng.range(0.08f, 0.92f)
            val rise = ((timeSec * 0.035f + l * 0.17f) % 1f)
            val lx = w * lSeedX + sin(timeSec * 0.9f + l * 2.1f) * 14f
            val ly = horizonY - h * 0.06f - rise * h * 0.44f
            val lr = (5f + (l % 3) * 2f) * (min(w, h) / 720f)
            paint.shader = RadialGradient(
                lx, ly, lr * 3.6f,
                intArrayOf(withAlpha(0xFFFFB74D.toInt(), 0.55f), 0x00FFB74D),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(lx, ly, lr * 3.6f, paint)
            paint.shader = null
            paint.color = 0xFFFFD166.toInt()
            canvas.drawOval(lx - lr * 0.75f, ly - lr, lx + lr * 0.75f, ly + lr, paint)
        }

        // Swaying marigold garlands & flickering Diya row
        drawGlowingGarlandString(canvas, w * 0.14f, horizonY - h * 0.115f, tx - baseW * 0.36f, horizonY - h * 0.125f, 7, max(0.65f, palette.lampGlowFactor), timeSec, sway * 0.25f, paint, path)
        drawGlowingGarlandString(canvas, tx + baseW * 0.36f, horizonY - h * 0.125f, w * 0.86f, horizonY - h * 0.115f, 7, max(0.65f, palette.lampGlowFactor), timeSec, sway * 0.25f, paint, path)

        for (d in 0 until 11) {
            val dx = tx - baseW * 0.65f + d * (baseW * 1.30f / 10f)
            val dy = horizonY - h * 0.036f
            val flicker = 0.85f + 0.15f * sin(timeSec * 9.0f + d * 2.2f)
            val r = h * 0.028f * flicker
            paint.shader = RadialGradient(
                dx, dy - 4f, r,
                intArrayOf(withAlpha(0xFFFFB74D.toInt(), 0.78f), 0x00FFB74D),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(dx, dy - 4f, r, paint)
            paint.shader = null
            paint.color = 0xFFFFF0A6.toInt()
            canvas.drawCircle(dx, dy - 4f, 3.3f * flicker, paint)
        }
    }

    private fun drawRichDesertDunesMidground(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        sway: Float,
        rng: SeedRng,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val litSand = lerpColorRgb(0xFF563B4D.toInt(), lerpColorRgb(0xFFEDA961.toInt(), palette.sunGlowColor, 0.22f), day)
        val midSand = lerpColorRgb(0xFF3E293E.toInt(), 0xFFD4894A.toInt(), day)
        val shadeSand = lerpColorRgb(0xFF241930.toInt(), 0xFF9C5934.toInt(), day)
        val left = -w * 0.45f
        val right = w * 1.45f

        // Sweeping wind-carved dunes with bright sunlit gradient & crisp leeward shadow face
        paint.style = Paint.Style.FILL
        path.reset()
        path.moveTo(left, horizonY + h * 0.10f)
        path.lineTo(left, horizonY - h * 0.04f)
        path.quadTo(w * 0.18f, horizonY - h * 0.16f, w * 0.46f, horizonY - h * 0.05f)
        path.quadTo(w * 0.76f, horizonY - h * 0.17f, w * 1.06f, horizonY - h * 0.04f)
        path.lineTo(right, horizonY - h * 0.09f)
        path.lineTo(right, horizonY + h * 0.10f)
        path.close()
        paint.shader = LinearGradient(0f, horizonY - h * 0.17f, 0f, horizonY + h * 0.06f, litSand, midSand, Shader.TileMode.CLAMP)
        canvas.drawPath(path, paint)
        paint.shader = null

        // Sculpted S-curve shadowed leeward slopes
        for (crestX in floatArrayOf(w * 0.18f, w * 0.76f)) {
            path.reset()
            path.moveTo(crestX, horizonY - h * 0.105f)
            path.cubicTo(crestX + w * 0.09f, horizonY - h * 0.06f, crestX + w * 0.15f, horizonY - h * 0.01f, crestX + w * 0.30f, horizonY + h * 0.05f)
            path.lineTo(crestX - w * 0.04f, horizonY + h * 0.05f)
            path.close()
            paint.color = shadeSand
            canvas.drawPath(path, paint)
        }

        // Oasis date palms + shimmering water reflection pool
        val palmDark = lerpColorRgb(0xFF151F29.toInt(), 0xFF265434.toInt(), day)
        val palmLit = lerpColorRgb(0xFF253A40.toInt(), 0xFF4F8E4B.toInt(), day)
        drawPaintedPalmTree(canvas, w * 0.76f, horizonY + h * 0.008f, h * 0.23f, w * 0.025f + sway * 0.45f, palmDark, palmLit, paint, path)
        drawPaintedPalmTree(canvas, w * 0.83f, horizonY + h * 0.012f, h * 0.18f, -w * 0.020f + sway * 0.45f, palmDark, palmLit, paint, path)

        paint.shader = LinearGradient(
            w * 0.65f, horizonY, w * 0.87f, horizonY + h * 0.032f,
            lerpColorRgb(palette.horizonColor, 0xFF38BDF8.toInt(), 0.35f * day),
            lerpColorRgb(0xFF12304C.toInt(), 0xFF1E7599.toInt(), day),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(w * 0.64f, horizonY - h * 0.008f, w * 0.88f, horizonY + h * 0.034f, paint)
        paint.shader = null
        rng.nextFloat()
    }

    // -------------------------------------------------------------------------
    // LAYER 5: TEXTURED STAGE GROUND PLANES
    // -------------------------------------------------------------------------
    fun drawRichStageGroundPlane(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizonY: Float,
        config: ProceduralWorld2DConfig,
        palette: WorldSkyPalette,
        paint: Paint,
        path: Path
    ) {
        val day = palette.daylightFactor
        val left = -w * 0.55f
        val right = w * 1.55f
        val bottom = h * 1.50f
        val customTint = config.groundTintHex.trim().takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) }
            ?.let { ProceduralRigRenderer.parseColorSafe(it, 0) }
            ?.takeIf { it != 0 }

        var (topGround, botGround, pathColor) = when (config.biome) {
            World2DBiome.VILLAGE_COURTYARD -> Triple(
                lerpColorRgb(0xFF281F26.toInt(), 0xFFB0895A.toInt(), day),
                lerpColorRgb(0xFF171219.toInt(), 0xFF7A5636.toInt(), day),
                lerpColorRgb(0xFF3A2E33.toInt(), 0xFFD9B786.toInt(), day)
            )
            World2DBiome.FOREST_RIVER -> Triple(
                lerpColorRgb(0xFF122624.toInt(), 0xFF428048.toInt(), day),
                lerpColorRgb(0xFF0A1818.toInt(), 0xFF234D30.toInt(), day),
                lerpColorRgb(0xFF1C3530.toInt(), 0xFF6BA65B.toInt(), day)
            )
            World2DBiome.MOUNTAIN_DAWN -> Triple(
                lerpColorRgb(0xFF1A263A.toInt(), 0xFF51805B.toInt(), day),
                lerpColorRgb(0xFF0F1828.toInt(), 0xFF2D523E.toInt(), day),
                lerpColorRgb(0xFF2C3B50.toInt(), 0xFF9E9480.toInt(), day)
            )
            World2DBiome.CITY_NIGHT -> Triple(
                lerpColorRgb(0xFF141B2E.toInt(), 0xFF434E66.toInt(), day),
                lerpColorRgb(0xFF090E1B.toInt(), 0xFF252D3F.toInt(), day),
                lerpColorRgb(0xFF243252.toInt(), 0xFF667691.toInt(), day)
            )
            World2DBiome.TEMPLE_FESTIVAL -> Triple(
                lerpColorRgb(0xFF33202D.toInt(), 0xFFC2875C.toInt(), day),
                lerpColorRgb(0xFF1D121C.toInt(), 0xFF825238.toInt(), day),
                lerpColorRgb(0xFF4D323F.toInt(), 0xFFE3AF80.toInt(), day)
            )
            World2DBiome.DESERT_DUNES -> Triple(
                lerpColorRgb(0xFF442F42.toInt(), 0xFFE3A662.toInt(), day),
                lerpColorRgb(0xFF241A2B.toInt(), 0xFFAD6D3C.toInt(), day),
                lerpColorRgb(0xFF5A3F52.toInt(), 0xFFF5C582.toInt(), day)
            )
            World2DBiome.NONE -> return
        }

        if (customTint != null) {
            topGround = lerpColorRgb(topGround, customTint, 0.42f)
            botGround = lerpColorRgb(botGround, customTint, 0.36f)
            pathColor = lerpColorRgb(pathColor, customTint, 0.30f)
        }

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, horizonY, 0f, h, topGround, botGround, Shader.TileMode.CLAMP)
        canvas.drawRect(left, horizonY, right, bottom, paint)
        paint.shader = null

        // Perspective stage path / textured ground storytelling detail
        when (config.biome) {
            World2DBiome.VILLAGE_COURTYARD, World2DBiome.TEMPLE_FESTIVAL -> {
                // Perspective stone/courtyard walkway leading toward horizon
                path.reset()
                path.moveTo(w * 0.42f, horizonY)
                path.lineTo(w * 0.58f, horizonY)
                path.lineTo(w * 0.78f, h * 1.15f)
                path.lineTo(w * 0.22f, h * 1.15f)
                path.close()
                paint.shader = LinearGradient(0f, horizonY, 0f, h, withAlpha(pathColor, 0.58f), withAlpha(pathColor, 0.22f), Shader.TileMode.CLAMP)
                canvas.drawPath(path, paint)
                paint.shader = null
            }
            World2DBiome.CITY_NIGHT -> {
                // Wet asphalt specular reflections beneath street lamps + dashed road line
                if (palette.lampGlowFactor > 0.15f) {
                    for (lxNorm in floatArrayOf(0.06f, 0.28f, 0.52f, 0.76f, 0.96f)) {
                        val lx = w * lxNorm + 12f
                        paint.shader = LinearGradient(
                            lx, horizonY, lx, h * 0.96f,
                            withAlpha(0xFFFFD580.toInt(), 0.26f * palette.lampGlowFactor),
                            0x00FFD580,
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawOval(lx - w * 0.045f, horizonY, lx + w * 0.045f, h * 0.94f, paint)
                    }
                    paint.shader = null
                }
                paint.color = withAlpha(0xFFE2E8F0.toInt(), 0.28f)
                var rx = -w * 0.30f
                val roadY = horizonY + (h - horizonY) * 0.52f
                while (rx < w * 1.30f) {
                    canvas.drawRoundRect(rx, roadY, rx + w * 0.07f, roadY + 4.5f, 2f, 2f, paint)
                    rx += w * 0.13f
                }
            }
            World2DBiome.DESERT_DUNES -> {
                // Subtle wind-swept sand ripple lines across foreground sand
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.2f
                paint.color = withAlpha(pathColor, 0.36f)
                for (r in 1..6) {
                    val ry = horizonY + r * ((h - horizonY) / 6.5f)
                    path.reset()
                    path.moveTo(left, ry)
                    path.quadTo(w * 0.25f, ry - 6f, w * 0.50f, ry + 4f)
                    path.quadTo(w * 0.75f, ry + 10f, right, ry - 4f)
                    canvas.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
            }
            else -> {
                // Soft sunlit clearing & scattered grass/wildflower flecks
                paint.shader = RadialGradient(
                    w * 0.50f, horizonY + (h - horizonY) * 0.42f, w * 0.55f,
                    intArrayOf(withAlpha(pathColor, 0.38f), withAlpha(pathColor, 0f)),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(left, horizonY, right, h * 1.08f, paint)
                paint.shader = null
            }
        }

        // Soft horizon blend rim
        paint.color = withAlpha(palette.hazeColor, 0.32f * config.atmosphericHaze.coerceIn(0f, 1f))
        canvas.drawRect(left, horizonY - 2f, right, horizonY + 5f, paint)
    }

    // -------------------------------------------------------------------------
    // SHARED ILLUSTRATED BOTANICAL & LANTERN HELPERS
    // -------------------------------------------------------------------------
    private fun drawLayeredCanopy(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        deepColor: Int,
        midColor: Int,
        rimColor: Int,
        paint: Paint
    ) {
        paint.style = Paint.Style.FILL
        paint.color = deepColor
        canvas.drawCircle(cx - r * 0.65f, cy + r * 0.18f, r * 0.72f, paint)
        canvas.drawCircle(cx + r * 0.68f, cy + r * 0.20f, r * 0.68f, paint)
        canvas.drawCircle(cx, cy - r * 0.08f, r * 0.92f, paint)

        paint.color = midColor
        canvas.drawCircle(cx - r * 0.50f, cy + r * 0.02f, r * 0.58f, paint)
        canvas.drawCircle(cx + r * 0.48f, cy + r * 0.05f, r * 0.54f, paint)
        canvas.drawCircle(cx - r * 0.06f, cy - r * 0.22f, r * 0.74f, paint)

        // Sunlit top rim clusters
        paint.color = rimColor
        canvas.drawCircle(cx - r * 0.34f, cy - r * 0.34f, r * 0.42f, paint)
        canvas.drawCircle(cx + r * 0.18f, cy - r * 0.44f, r * 0.38f, paint)
        canvas.drawCircle(cx + r * 0.54f, cy - r * 0.14f, r * 0.26f, paint)
    }

    private fun drawDetailedConifer(
        canvas: Canvas,
        baseX: Float,
        baseY: Float,
        width: Float,
        height: Float,
        swayX: Float,
        trunkColor: Int,
        deepColor: Int,
        midColor: Int,
        rimColor: Int,
        paint: Paint,
        path: Path
    ) {
        paint.style = Paint.Style.FILL
        paint.color = trunkColor
        canvas.drawRect(baseX - width * 0.07f, baseY - height * 0.32f, baseX + width * 0.07f, baseY, paint)

        val tiers = 4
        for (t in 0 until tiers) {
            val f = t.toFloat() / tiers
            val tw = width * (1f - f * 0.52f)
            val bot = baseY - height * (0.14f + f * 0.56f)
            val top = baseY - height * (0.44f + f * 0.54f)
            val tipX = baseX + swayX * (0.25f + f * 0.75f)

            // Shaded right half & deep body
            path.reset()
            path.moveTo(tipX, top)
            path.quadTo(baseX - tw * 0.32f, (top + bot) * 0.58f, baseX - tw * 0.52f, bot)
            path.quadTo(baseX, bot - height * 0.03f, baseX + tw * 0.52f, bot)
            path.quadTo(baseX + tw * 0.32f, (top + bot) * 0.58f, tipX, top)
            path.close()
            paint.color = if (t == 0) deepColor else midColor
            canvas.drawPath(path, paint)

            // Sunlit left bough rim
            path.reset()
            path.moveTo(tipX, top)
            path.quadTo(baseX - tw * 0.28f, (top + bot) * 0.55f, baseX - tw * 0.48f, bot)
            path.lineTo(baseX - tw * 0.05f, bot - height * 0.02f)
            path.close()
            paint.color = rimColor
            canvas.drawPath(path, paint)
        }
    }

    private fun drawPaintedPalmTree(
        canvas: Canvas,
        baseX: Float,
        baseY: Float,
        height: Float,
        leanX: Float,
        darkColor: Int,
        litColor: Int,
        paint: Paint,
        path: Path
    ) {
        val topX = baseX + leanX
        val topY = baseY - height
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(4.5f, height * 0.048f)
        paint.color = lerpColorRgb(darkColor, 0xFF4E3324.toInt(), 0.50f)
        path.reset()
        path.moveTo(baseX, baseY)
        path.quadTo(baseX + leanX * 0.32f, baseY - height * 0.56f, topX, topY)
        canvas.drawPath(path, paint)

        paint.style = Paint.Style.FILL
        val angles = floatArrayOf(-162f, -132f, -96f, -58f, -22f, 16f, 172f)
        val frondLen = height * 0.39f
        for (i in angles.indices) {
            val rad = Math.toRadians(angles[i].toDouble())
            val ex = topX + (cos(rad) * frondLen).toFloat()
            val ey = topY + (sin(rad) * frondLen * 0.56f).toFloat() + frondLen * 0.20f
            val mx = (topX + ex) * 0.5f
            val my = min(topY, ey) - frondLen * 0.18f
            paint.color = if (i % 2 == 0) litColor else darkColor
            path.reset()
            path.moveTo(topX, topY)
            path.quadTo(mx, my, ex, ey)
            path.quadTo(mx, my + frondLen * 0.19f, topX, topY)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun drawGlowingGarlandString(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        count: Int,
        glowFactor: Float,
        timeSec: Float,
        swayX: Float,
        paint: Paint,
        path: Path
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f
        paint.color = 0xAA3A2720.toInt()
        val sag = abs(x2 - x1) * 0.11f
        path.reset()
        path.moveTo(x1, y1)
        path.quadTo((x1 + x2) * 0.5f, max(y1, y2) + sag, x2, y2)
        canvas.drawPath(path, paint)

        paint.style = Paint.Style.FILL
        for (i in 1 until count) {
            val t = i.toFloat() / count
            val lx = x1 + (x2 - x1) * t + swayX
            val ly = y1 + (y2 - y1) * t + 4f * t * (1f - t) * sag * 0.52f
            val pulse = 0.88f + 0.12f * sin(timeSec * 3.8f + i * 1.4f)
            if (glowFactor > 0.12f) {
                val r = 26f * pulse
                paint.shader = RadialGradient(
                    lx, ly + 5f, r,
                    intArrayOf(withAlpha(0xFFFFB74D.toInt(), 0.58f * glowFactor), 0x00FFB74D),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(lx, ly + 5f, r, paint)
                paint.shader = null
            }
            paint.color = if (i % 2 == 0) 0xFFFF8F00.toInt() else 0xFFFFD54F.toInt()
            canvas.drawCircle(lx, ly + 5f, 5.0f, paint)
            paint.color = 0xFFFFF8E1.toInt()
            canvas.drawCircle(lx, ly + 4f, 2.1f, paint)
        }
    }
}
