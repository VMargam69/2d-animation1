package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.engine.ProceduralWorld2DEngine.WorldSkyPalette
import com.example.engine.ProceduralWorld2DEngine.lerpColorRgb
import com.example.engine.ProceduralWorld2DEngine.withAlpha
import com.example.model.ProceduralWorld2DConfig
import com.example.model.World2DBiome
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Deterministic 2D World Ambient Life Renderer.
 *
 * Renders living ecosystem layers across the 6-layer 2.5D parallax world with zero frame-to-frame
 * mutable state so Live Preview, timeline scrubbing, and MP4 Export remain 100% bit-identical:
 * - Sky Layer: Flapping & gliding bird flocks with 2-segment folding wings
 * - Midground Layer: Grazing / walking / trotting deer & village cows
 * - Stage / Water Layer: Swimming fish with undulating tails + periodic parabolic splash leaps
 * - Foreground Layer: Colorful butterflies fluttering along smooth Lissajous figure-8 paths
 */
internal object AmbientLife2DRenderer {

    private val BUTTERFLY_COLORS = intArrayOf(
        0xFFFF9F1C.toInt(), // Monarch Saffron
        0xFF38BDF8.toInt(), // Sky Morpho Blue
        0xFFFACC15.toInt(), // Marigold Yellow
        0xFFFB7185.toInt(), // Lotus Coral Pink
        0xFFC084FC.toInt()  // Soft Lavender
    )

    private fun hash01(seed: Int, index: Int): Float {
        var x = (seed * 73856093) xor (index * 19349663) xor 0x27D4EB2D
        x = ((x ushr 16) xor x) * 0x45D9F3B
        x = (x ushr 16) xor x
        return ((x and 0xFFFFFF) / 16777216f)
    }

    /**
     * Layer 2 (Sky): Articulated flapping & gliding bird flocks (0..8 birds).
     */
    fun drawSkyBirdFlock(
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
        val life = config.ambientLife
        if (!life.enabled || !config.ambientWildlife) return
        val count = life.birdCount.coerceIn(0, 8)
        if (count == 0) return

        val day = palette.daylightFactor
        val silhouetteCol = lerpColorRgb(0xFF0E172A.toInt(), 0xFF1F2D45.toInt(), day)
        val wingHighlight = lerpColorRgb(0xFF334155.toInt(), palette.sunGlowColor, 0.30f * day)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        val spanW = w * 1.44f
        for (i in 0 until count) {
            val h1 = hash01(config.seed + 101, i)
            val h2 = hash01(config.seed + 211, i)
            val h3 = hash01(config.seed + 307, i)

            // Arrange first 3-5 birds in a natural loose V-formation, others soaring independently
            val speed = (w * (0.045f + h1 * 0.035f)) * (0.85f + config.windStrength * 0.35f)
            val direction = if (i % 4 == 3) -1f else 1f
            val baseX = (h2 * spanW + timeSec * speed * direction) % spanW
            val bx = (if (baseX < 0f) baseX + spanW else baseX) - w * 0.22f
            val laneY = horizonY * (0.16f + h3 * 0.44f)
            val glideWave = sin((timeSec * (1.1f + h1 * 0.6f) + i * 1.4f).toDouble()).toFloat() * h * 0.022f
            val by = laneY + glideWave

            val birdScale = (w * (0.011f + h2 * 0.008f)).coerceIn(8f, 22f)
            // Alternating active wingbeats and brief graceful glides
            val flapCycle = (timeSec * (4.2f + h1 * 1.6f) + i * 1.3f)
            val glideEnvelope = if (sin((timeSec * 0.7f + i * 2.1f).toDouble()) > 0.55) 0.22f else 1.0f
            val flapSin = sin(flapCycle.toDouble()).toFloat() * glideEnvelope
            val outerFold = max(0f, -flapSin) * 0.55f

            val innerSpan = birdScale * 0.75f
            val outerSpan = birdScale * 0.78f
            val innerLiftY = flapSin * birdScale * 0.58f
            val outerTipY = innerLiftY + (flapSin * birdScale * 0.42f) + outerFold * birdScale * 0.35f

            // 2-segment wings (left + right symmetric V-gull silhouette)
            paint.color = withAlpha(silhouetteCol, (0.62f + 0.28f * day).coerceIn(0.45f, 0.92f))
            paint.strokeWidth = max(1.8f, birdScale * 0.14f)

            path.reset()
            // Left outer tip -> left wrist -> body center -> right wrist -> right outer tip
            path.moveTo(bx - innerSpan - outerSpan * (1f - outerFold * 0.35f), by - outerTipY)
            path.quadTo(bx - innerSpan * 0.9f, by - innerLiftY - birdScale * 0.18f, bx - innerSpan * 0.15f, by)
            path.lineTo(bx + innerSpan * 0.15f, by)
            path.quadTo(bx + innerSpan * 0.9f, by - innerLiftY - birdScale * 0.18f, bx + innerSpan + outerSpan * (1f - outerFold * 0.35f), by - outerTipY)
            canvas.drawPath(path, paint)

            // Subtle warm rim gleam on wing ridge during golden hour / daylight
            if (day > 0.25f) {
                paint.color = withAlpha(wingHighlight, 0.38f * day)
                paint.strokeWidth = max(1.0f, birdScale * 0.07f)
                canvas.drawLine(bx - innerSpan * 0.8f, by - innerLiftY - 1f, bx + innerSpan * 0.8f, by - innerLiftY - 1f, paint)
            }
        }
    }

    /**
     * Layer 4 (Midground): Grazing & walking/trotting ambient wildlife (deer & village cows).
     */
    fun drawMidgroundWildlife(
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
        val life = config.ambientLife
        if (!life.enabled || !life.grazingAnimalsEnabled || !config.ambientWildlife) return
        if (config.biome == World2DBiome.CITY_NIGHT) return

        val day = palette.daylightFactor
        val isCowBiome = config.biome == World2DBiome.VILLAGE_COURTYARD || config.biome == World2DBiome.TEMPLE_FESTIVAL
        val animalCount = if (config.biome == World2DBiome.DESERT_DUNES) 1 else 2

        val baseCoat = if (isCowBiome) {
            lerpColorRgb(0xFF4B423D.toInt(), 0xFFD9CDBF.toInt(), day)
        } else {
            lerpColorRgb(0xFF3B2A20.toInt(), 0xFFA66B3F.toInt(), day)
        }
        val spotCol = if (isCowBiome) {
            lerpColorRgb(0xFF211C19.toInt(), 0xFF4A3B31.toInt(), day)
        } else {
            lerpColorRgb(0xFF6B4C35.toInt(), 0xFFEAD2B3.toInt(), day)
        }
        val shadeCol = lerpColorRgb(baseCoat, palette.hazeColor, 0.22f)

        for (i in 0 until animalCount) {
            val h1 = hash01(config.seed + 419, i)
            val h2 = hash01(config.seed + 523, i)
            val isWalking = (i == 0)
            val dir = if (i % 2 == 0) 1f else -1f

            // Slow peaceful stroll across the midground meadow, or grazing gently in place
            val xFrac = if (isWalking) {
                val span = 1.24f
                val raw = (h1 * span + timeSec * 0.022f * dir) % span
                (if (raw < 0f) raw + span else raw) - 0.12f
            } else {
                0.20f + h1 * 0.60f
            }
            val ax = xFrac * w
            val ay = horizonY + h * (0.045f + h2 * 0.035f)
            val scale = (h * (0.00058f + h2 * 0.00014f)).coerceIn(0.24f, 0.52f)

            val gait = if (isWalking) CreatureMotion2DEngine.QuadrupedGait.WALK else CreatureMotion2DEngine.QuadrupedGait.IDLE
            val qPose = CreatureMotion2DEngine.solveQuadrupedGait(
                gait = gait,
                phase = timeSec * 3.2f + i * 2.3f,
                timeSec = timeSec + i * 1.7f
            )

            canvas.save()
            canvas.translate(ax, ay + qPose.bodyBobY * scale * 0.45f)
            canvas.scale(dir * scale, scale)

            // Soft contact shadow on grass
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(0xFF0A120E.toInt(), 0.28f)
            canvas.drawOval(-44f, -4f, 44f, 10f, paint)

            val legY = -44f
            val legLen = 42f
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = if (isCowBiome) 9.5f else 6.5f

            fun drawMiniLeg(ox: Float, deg: Float, col: Int) {
                canvas.save()
                canvas.translate(ox, legY)
                canvas.rotate(deg)
                paint.color = col
                canvas.drawLine(0f, 0f, 0f, legLen, paint)
                canvas.restore()
            }

            // Far legs
            drawMiniLeg(-26f, qPose.rhUpperDeg, withAlpha(spotCol, 0.85f))
            drawMiniLeg(24f, qPose.rfUpperDeg, withAlpha(spotCol, 0.85f))

            // Body oval
            paint.style = Paint.Style.FILL
            paint.color = shadeCol
            canvas.drawOval(-42f, -72f, 42f, -34f, paint)
            // Patch / spots
            paint.color = withAlpha(spotCol, 0.72f)
            if (isCowBiome) {
                canvas.drawOval(-18f, -68f, 16f, -44f, paint)
            } else {
                canvas.drawCircle(-14f, -58f, 3.2f, paint)
                canvas.drawCircle(-2f, -62f, 2.8f, paint)
                canvas.drawCircle(10f, -56f, 3.2f, paint)
            }

            // Near legs
            paint.style = Paint.Style.STROKE
            drawMiniLeg(-22f, qPose.lhUpperDeg, shadeCol)
            drawMiniLeg(28f, qPose.lfUpperDeg, shadeCol)

            // Neck & head (grazing animal dips head periodically toward grass!)
            val grazeDip = if (!isWalking) {
                (0.5f + 0.5f * sin((timeSec * 0.85f + i * 2.0f).toDouble()).toFloat()) * 32f
            } else {
                0f
            }
            val headX = 48f
            val headY = (if (isCowBiome) -66f else -84f) + grazeDip
            paint.color = shadeCol
            paint.strokeWidth = if (isCowBiome) 15f else 11f
            canvas.drawLine(28f, -58f, headX, headY, paint)

            paint.style = Paint.Style.FILL
            canvas.drawOval(headX - 10f, headY - 10f, headX + 18f, headY + 9f, paint)
            // Horns (cow) or Antlers (deer)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.0f
            if (isCowBiome) {
                paint.color = withAlpha(0xFFEFE4CE.toInt(), 0.9f)
                canvas.drawLine(headX - 2f, headY - 8f, headX - 8f, headY - 22f, paint)
                canvas.drawLine(headX + 4f, headY - 8f, headX + 10f, headY - 20f, paint)
            } else {
                paint.color = withAlpha(0xFF6B4E37.toInt(), 0.92f)
                canvas.drawLine(headX - 2f, headY - 8f, headX - 10f, headY - 28f, paint)
                canvas.drawLine(headX - 6f, headY - 18f, headX - 18f, headY - 22f, paint)
                canvas.drawLine(headX + 4f, headY - 8f, headX + 10f, headY - 26f, paint)
            }

            canvas.restore()
        }
    }

    /**
     * Layer 5 (Stage Ground / River): Swimming river/pond fish with undulating tails + periodic leaps.
     */
    fun drawWaterFish(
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
        val life = config.ambientLife
        if (!life.enabled || !config.ambientWildlife) return
        val count = life.fishCount.coerceIn(0, 6)
        if (count == 0) return
        if (config.biome == World2DBiome.DESERT_DUNES || config.biome == World2DBiome.CITY_NIGHT) return

        val day = palette.daylightFactor
        val waterTop = horizonY + h * 0.14f
        val waterBandH = h * 0.22f
        val rippleCol = lerpColorRgb(0xFF7DD3FC.toInt(), 0xFFFFFFFF.toInt(), 0.60f * day)

        for (i in 0 until count) {
            val h1 = hash01(config.seed + 613, i)
            val h2 = hash01(config.seed + 719, i)
            val dir = if (i % 2 == 0) 1f else -1f
            val fishLen = (w * (0.018f + h2 * 0.010f)).coerceIn(14f, 34f)
            val fishH = fishLen * 0.44f

            // Restrict fish cleanly near the river / pond band
            val bandLeft = if (config.biome == World2DBiome.FOREST_RIVER) w * 0.14f else w * 0.18f
            val bandWidth = if (config.biome == World2DBiome.FOREST_RIVER) w * 0.72f else w * 0.64f
            val swimSpeed = bandWidth * (0.055f + h1 * 0.045f)
            val rawX = (h2 * bandWidth + timeSec * swimSpeed * dir) % bandWidth
            val fx = bandLeft + (if (rawX < 0f) rawX + bandWidth else rawX)
            val baseY = waterTop + waterBandH * (0.20f + h1 * 0.62f)

            // Periodic graceful splash jump every ~6.5 seconds per fish
            val jumpPeriod = 6.2f + h2 * 2.8f
            val jumpLocal = ((timeSec + i * 2.1f) % jumpPeriod)
            val isJumping = jumpLocal < 0.85f
            val jumpFrac = if (isJumping) (jumpLocal / 0.85f) else 0f
            val jumpHeight = if (isJumping) sin((jumpFrac * PI)).toFloat() * fishLen * 1.45f else 0f
            val fy = baseY - jumpHeight + sin((timeSec * 3.4f + i).toDouble()).toFloat() * 3.5f
            val pitchDeg = if (isJumping) {
                (0.5f - jumpFrac) * 68f * dir
            } else {
                sin((timeSec * 4.5f + i).toDouble()).toFloat() * 6f
            }

            // Concentric water ripple rings at jump entry/exit or gentle swim wake
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            if (isJumping && (jumpFrac < 0.28f || jumpFrac > 0.72f)) {
                val rProg = if (jumpFrac < 0.28f) jumpFrac / 0.28f else (jumpFrac - 0.72f) / 0.28f
                paint.color = withAlpha(rippleCol, (1f - rProg) * 0.72f)
                val rx = fishLen * (0.5f + rProg * 1.3f)
                canvas.drawOval(fx - rx, baseY - rx * 0.28f, fx + rx, baseY + rx * 0.28f, paint)
            } else if (!isJumping) {
                paint.color = withAlpha(rippleCol, 0.28f)
                canvas.drawOval(fx - fishLen * 0.65f, fy - fishH * 0.45f, fx + fishLen * 0.65f, fy + fishH * 0.45f, paint)
            }

            // Draw stylized shaded koi / river fish
            val bodyCol = when (i % 3) {
                0 -> lerpColorRgb(0xFF475569.toInt(), 0xFFFF8C42.toInt(), 0.45f + 0.55f * day)
                1 -> lerpColorRgb(0xFF334155.toInt(), 0xFF38BDF8.toInt(), 0.45f + 0.55f * day)
                else -> lerpColorRgb(0xFF475569.toInt(), 0xFFFACC15.toInt(), 0.45f + 0.55f * day)
            }
            val fishAlpha = if (isJumping) 0.94f else 0.62f
            val tailWag = sin((timeSec * 12.5f + i * 1.9f).toDouble()).toFloat() * fishH * 0.65f

            canvas.save()
            canvas.translate(fx, fy)
            canvas.rotate(pitchDeg)
            if (dir < 0f) canvas.scale(-1f, 1f)

            paint.style = Paint.Style.FILL
            paint.color = withAlpha(bodyCol, fishAlpha)
            // Body teardrop
            canvas.drawOval(-fishLen * 0.5f, -fishH * 0.5f, fishLen * 0.5f, fishH * 0.5f, paint)
            // Undulating tail fin
            path.reset()
            path.moveTo(-fishLen * 0.44f, 0f)
            path.lineTo(-fishLen * 0.88f, -fishH * 0.58f + tailWag)
            path.lineTo(-fishLen * 0.76f, tailWag * 0.5f)
            path.lineTo(-fishLen * 0.88f, fishH * 0.58f + tailWag)
            path.close()
            canvas.drawPath(path, paint)

            // Tiny bright eye
            paint.color = withAlpha(Color.WHITE, fishAlpha)
            canvas.drawCircle(fishLen * 0.26f, -fishH * 0.12f, max(1.4f, fishH * 0.16f), paint)
            canvas.restore()
        }
    }

    /**
     * Layer 6 (Foreground): Colorful butterflies dancing along figure-8 Lissajous curves (0..10).
     */
    fun drawMeadowButterflies(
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
        val life = config.ambientLife
        if (!life.enabled || !config.ambientWildlife) return
        val count = life.butterflyCount.coerceIn(0, 10)
        if (count == 0) return

        val day = palette.daylightFactor
        // Butterflies are brightest in day/golden hour, softly visible at dusk
        val visibility = (0.35f + 0.65f * day).coerceIn(0.35f, 1.0f)

        for (i in 0 until count) {
            val h1 = hash01(config.seed + 821, i)
            val h2 = hash01(config.seed + 929, i)
            val h3 = hash01(config.seed + 1031, i)

            // Smooth Lissajous figure-8 flower hovering trajectory
            val centerX = w * (0.08f + h1 * 0.84f)
            val centerY = horizonY + h * (0.14f + h2 * 0.30f)
            val ampX = w * (0.045f + h3 * 0.065f)
            val ampY = h * (0.025f + h1 * 0.045f)
            val freq = 0.55f + h2 * 0.45f
            val t = timeSec * freq + i * 1.7f
            val windDrift = sin((timeSec * 0.9f + i).toDouble()).toFloat() * config.windStrength * w * 0.02f

            val bx = centerX + sin(t.toDouble()).toFloat() * ampX + windDrift
            val by = centerY + sin((t * 2.0 + 0.4)).toFloat() * ampY
            val vx = cos(t.toDouble()).toFloat()
            val facing = if (vx >= 0f) 1f else -1f

            // Rapid 7-10 Hz wingbeat foreshortening
            val flapWidth = 0.20f + 0.80f * abs(sin((timeSec * (8.5f + h3 * 3.5f) + i * 2.3f).toDouble()).toFloat())
            val size = (w * (0.0085f + h1 * 0.0055f)).coerceIn(7f, 16f)
            val wingCol = BUTTERFLY_COLORS[i % BUTTERFLY_COLORS.size]
            val wingEdge = lerpColorRgb(wingCol, 0xFF1E1B4B.toInt(), 0.42f)

            canvas.save()
            canvas.translate(bx, by)
            canvas.rotate(sin((t * 2.0)).toFloat() * 14f * facing)
            canvas.scale(facing, 1f)

            paint.style = Paint.Style.FILL
            // Upper & lower wings (foreshortened horizontally as wings flap)
            val wSpan = size * flapWidth
            paint.color = withAlpha(wingCol, 0.90f * visibility)
            // Back wing (slightly darker)
            canvas.drawOval(-wSpan * 1.05f, -size * 0.95f, 0f, size * 0.15f, paint)
            canvas.drawOval(-wSpan * 0.78f, 0f, 0f, size * 0.78f, paint)
            // Front wing
            paint.color = withAlpha(lerpColorRgb(wingCol, Color.WHITE, 0.18f), 0.95f * visibility)
            canvas.drawOval(0f, -size * 0.92f, wSpan * 1.10f, size * 0.15f, paint)
            canvas.drawOval(0f, 0f, wSpan * 0.80f, size * 0.74f, paint)

            // Tiny wing accent spot & dark slender body
            paint.color = withAlpha(wingEdge, 0.85f * visibility)
            canvas.drawOval(-size * 0.14f, -size * 0.55f, size * 0.14f, size * 0.55f, paint)
            canvas.restore()
        }
    }
}
