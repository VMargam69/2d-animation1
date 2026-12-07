package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.model.ClothPhysicsConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Deterministic 2D Verlet Secondary Physics Engine.
 *
 * Uses a fixed-timestep warm-up Jakobsen Verlet chain solver (no persistent frame-to-frame
 * mutable state), ensuring 100% scrubbing determinism, zero physics explosion on timeline
 * jumps, zero GC allocation during Canvas draws, and identical Live Preview / MP4 Export frames.
 *
 * Drives:
 * - Flowing long hair, braids, and ponytails
 * - Multi-segment scarves / gamcha / dupatta tails
 * - Billowing capes with dual-edge S-wave hem
 * - Kurta / Panjabi / Sari lower hem flutter
 * - Fluttering 2D World temple & village flags and hanging lanterns
 */
object VerletCloth2DEngine {

    const val MAX_CHAIN_NODES = 10

    data class VerletChainPoints(
        val nodeCount: Int,
        val xs: FloatArray,
        val ys: FloatArray
    )

    private class ThreadScratch {
        val xA = FloatArray(MAX_CHAIN_NODES)
        val yA = FloatArray(MAX_CHAIN_NODES)
        val oldXA = FloatArray(MAX_CHAIN_NODES)
        val oldYA = FloatArray(MAX_CHAIN_NODES)

        val xB = FloatArray(MAX_CHAIN_NODES)
        val yB = FloatArray(MAX_CHAIN_NODES)
        val oldXB = FloatArray(MAX_CHAIN_NODES)
        val oldYB = FloatArray(MAX_CHAIN_NODES)

        val leftEdgeX = FloatArray(MAX_CHAIN_NODES)
        val leftEdgeY = FloatArray(MAX_CHAIN_NODES)
        val rightEdgeX = FloatArray(MAX_CHAIN_NODES)
        val rightEdgeY = FloatArray(MAX_CHAIN_NODES)

        val path = Path()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }

    private val scratchTL = object : ThreadLocal<ThreadScratch>() {
        override fun initialValue(): ThreadScratch = ThreadScratch()
    }

    /**
     * Pure-JVM deterministic Verlet chain solver returning a snapshot copy (ideal for unit tests
     * and custom callers).
     */
    fun solveChain(
        anchorX: Float,
        anchorY: Float,
        nodeCount: Int = 6,
        segmentLen: Float = 14f,
        timeSec: Float = 0f,
        windStrength: Float = 0.5f,
        gravity: Float = 0.8f,
        stiffness: Float = 0.5f,
        flowMultiplier: Float = 1.0f,
        motionVx: Float = 0f,
        motionVy: Float = 0f,
        restAngleRad: Float = (PI / 2.0).toFloat(),
        seed: Int = 11,
        steps: Int = 20,
        constraintIterations: Int = 4
    ): VerletChainPoints {
        val n = nodeCount.coerceIn(2, MAX_CHAIN_NODES)
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val oldXs = FloatArray(n)
        val oldYs = FloatArray(n)
        solveChainInto(
            outX = xs,
            outY = ys,
            scratchOldX = oldXs,
            scratchOldY = oldYs,
            anchorX = anchorX,
            anchorY = anchorY,
            nodeCount = n,
            segmentLen = segmentLen,
            timeSec = timeSec,
            windStrength = windStrength,
            gravity = gravity,
            stiffness = stiffness,
            flowMultiplier = flowMultiplier,
            motionVx = motionVx,
            motionVy = motionVy,
            restAngleRad = restAngleRad,
            seed = seed,
            steps = steps,
            constraintIterations = constraintIterations
        )
        return VerletChainPoints(n, xs, ys)
    }

    /**
     * Zero-allocation Jakobsen 2D Verlet chain solver writing solved node coordinates directly
     * into [outX] and [outY].
     */
    fun solveChainInto(
        outX: FloatArray,
        outY: FloatArray,
        scratchOldX: FloatArray,
        scratchOldY: FloatArray,
        anchorX: Float,
        anchorY: Float,
        nodeCount: Int,
        segmentLen: Float,
        timeSec: Float,
        windStrength: Float,
        gravity: Float,
        stiffness: Float,
        flowMultiplier: Float,
        motionVx: Float = 0f,
        motionVy: Float = 0f,
        restAngleRad: Float = (PI / 2.0).toFloat(),
        seed: Int = 11,
        steps: Int = 20,
        constraintIterations: Int = 4
    ) {
        val n = nodeCount.coerceIn(2, minOf(MAX_CHAIN_NODES, outX.size, outY.size))
        val safeSeg = segmentLen.coerceAtLeast(1f)
        val safeTime = if (timeSec.isFinite()) timeSec else 0f
        val safeWind = windStrength.coerceIn(-2.0f, 2.0f)
        val safeGrav = gravity.coerceIn(0f, 2.5f)
        val safeStiff = stiffness.coerceIn(0.05f, 1.0f)
        val safeFlow = flowMultiplier.coerceIn(0f, 2.0f)
        val safeVx = motionVx.coerceIn(-400f, 400f)
        val safeVy = motionVy.coerceIn(-400f, 400f)

        val cosRest = cos(restAngleRad.toDouble()).toFloat()
        val sinRest = sin(restAngleRad.toDouble()).toFloat()

        // Initialize along rest direction so warm-up converges cleanly and deterministically
        for (i in 0 until n) {
            val px = anchorX + cosRest * safeSeg * i
            val py = anchorY + sinRest * safeSeg * i
            outX[i] = px
            outY[i] = py
            scratchOldX[i] = px
            scratchOldY[i] = py
        }

        if (safeFlow <= 0.001f) return

        val dt = 1f / 30f
        val dtSq = dt * dt
        val damping = (0.86f + (1f - safeStiff) * 0.08f).coerceIn(0.84f, 0.95f)
        val gravAccel = safeGrav * safeSeg * 32f
        val windScale = safeWind * safeFlow * safeSeg * 46f
        val inertiaScale = safeFlow * 1.45f
        val seedPhase = (seed and 0xFF) * 0.37f
        val tStart = safeTime - steps * dt

        for (step in 0 until steps) {
            val t = tStart + (step + 1) * dt
            // Base wind gust field (primary breeze + secondary harmonic + gentle flutter)
            val gust = 0.72f +
                0.38f * sin((t * 2.1f + seedPhase).toDouble()).toFloat() +
                0.22f * sin((t * 4.7f + seedPhase * 1.7f).toDouble()).toFloat()

            // Verlet integration for non-pinned nodes (1 .. n-1)
            for (i in 1 until n) {
                val frac = i.toFloat() / (n - 1).coerceAtLeast(1)
                val cx = outX[i]
                val cy = outY[i]
                val vx = (cx - scratchOldX[i]) * damping
                val vy = (cy - scratchOldY[i]) * damping

                // Traveling cloth wave along chain nodes
                val wavePhase = t * (4.4f + abs(safeWind) * 3.2f) - i * 0.85f + seedPhase
                val crossWave = sin(wavePhase.toDouble()).toFloat() *
                    (0.32f + 0.68f * frac) * safeFlow * safeSeg * (14f + abs(safeWind) * 26f)
                val microFlutter = cos((wavePhase * 1.9f + i * 0.5f).toDouble()).toFloat() *
                    frac * safeFlow * safeSeg * (5f + abs(safeWind) * 12f)

                // Wind force + opposing character velocity drag + gravity
                val windX = windScale * gust * (0.45f + 0.55f * frac) + microFlutter
                val windY = crossWave * 0.55f
                val dragX = -safeVx * inertiaScale * (0.35f + 0.65f * frac) * safeSeg * 0.32f
                val dragY = -safeVy * inertiaScale * (0.35f + 0.65f * frac) * safeSeg * 0.22f

                // Rest-angle angular spring bias (higher stiffness pulls gently toward rest pose)
                val targetX = anchorX + cosRest * safeSeg * i
                val targetY = anchorY + sinRest * safeSeg * i
                val springK = safeStiff * 14f * (1f - frac * 0.55f)
                val springX = (targetX - cx) * springK
                val springY = (targetY - cy) * springK

                val ax = windX + dragX + springX + (-sinRest * crossWave * 0.35f)
                val ay = gravAccel + windY + dragY + springY + (cosRest * crossWave * 0.25f)

                scratchOldX[i] = cx
                scratchOldY[i] = cy
                outX[i] = cx + vx + ax * dtSq
                outY[i] = cy + vy + ay * dtSq
            }

            // Iterative Jakobsen distance constraints
            for (iter in 0 until constraintIterations) {
                outX[0] = anchorX
                outY[0] = anchorY
                for (i in 0 until n - 1) {
                    val dx = outX[i + 1] - outX[i]
                    val dy = outY[i + 1] - outY[i]
                    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.0001f)
                    val diff = (dist - safeSeg) / dist
                    if (i == 0) {
                        outX[1] -= dx * diff
                        outY[1] -= dy * diff
                    } else {
                        val half = diff * 0.5f
                        outX[i] += dx * half
                        outY[i] += dy * half
                        outX[i + 1] -= dx * half
                        outY[i + 1] -= dy * half
                    }
                }
            }
        }
    }

    /**
     * Computes effective wind strength combining character cloth config and scene wind.
     */
    fun effectiveWind(
        cloth: ClothPhysicsConfig,
        sceneWindStrength: Float,
        facingDir: Float = 1f
    ): Float {
        if (!cloth.enabled) return 0f
        val base = max(cloth.windStrength, sceneWindStrength * 0.85f)
        // Slight directional bias opposite character facing for expressive silhouette trailing
        return base * facingDir
    }

    /**
     * Multi-harmonic cloth hem displacement (for Kurta / Panjabi / Sari lower edges).
     */
    fun computeHemWaveOffset(
        timeSec: Float,
        windStrength: Float,
        motionVx: Float,
        flowMultiplier: Float,
        seed: Int = 7
    ): Float {
        if (flowMultiplier <= 0.001f) return 0f
        val safeTime = if (timeSec.isFinite()) timeSec else 0f
        val w = windStrength.coerceIn(-2f, 2f)
        val phase = safeTime * (3.8f + abs(w) * 2.6f) + (seed and 0x3F) * 0.41f
        val wave = sin(phase.toDouble()).toFloat() * 0.65f +
            sin((phase * 1.9f + 1.1f).toDouble()).toFloat() * 0.35f
        val drag = (-motionVx * 0.035f).coerceIn(-1.4f, 1.4f)
        return (w * 0.85f + wave * (0.45f + abs(w) * 0.55f) + drag) * flowMultiplier
    }

    /**
     * Draws a smooth tapered cloth or hair ribbon using a solved Verlet chain.
     * Used for flowing long hair, braids, ponytails, and scarf / gamcha tails.
     */
    fun drawVerletRibbon(
        canvas: Canvas,
        anchorX: Float,
        anchorY: Float,
        nodeCount: Int,
        segmentLen: Float,
        startHalfW: Float,
        endHalfW: Float,
        fillColor: Int,
        shadowColor: Int,
        outlineColor: Int,
        outlineWidth: Float,
        alphaInt: Int,
        timeSec: Float,
        windStrength: Float,
        gravity: Float,
        stiffness: Float,
        flowMultiplier: Float,
        motionVx: Float = 0f,
        motionVy: Float = 0f,
        restAngleRad: Float = (PI / 2.0).toFloat(),
        seed: Int = 17,
        drawFoldStripe: Boolean = true
    ) {
        val sc = scratchTL.get() ?: return
        val n = nodeCount.coerceIn(3, MAX_CHAIN_NODES)
        solveChainInto(
            outX = sc.xA,
            outY = sc.yA,
            scratchOldX = sc.oldXA,
            scratchOldY = sc.oldYA,
            anchorX = anchorX,
            anchorY = anchorY,
            nodeCount = n,
            segmentLen = segmentLen,
            timeSec = timeSec,
            windStrength = windStrength,
            gravity = gravity,
            stiffness = stiffness,
            flowMultiplier = flowMultiplier,
            motionVx = motionVx,
            motionVy = motionVy,
            restAngleRad = restAngleRad,
            seed = seed
        )

        // Build left & right normal edges along the chain
        for (i in 0 until n) {
            val prev = (i - 1).coerceAtLeast(0)
            val next = (i + 1).coerceAtMost(n - 1)
            val tx = sc.xA[next] - sc.xA[prev]
            val ty = sc.yA[next] - sc.yA[prev]
            val len = hypot(tx.toDouble(), ty.toDouble()).toFloat().coerceAtLeast(0.001f)
            val nx = -ty / len
            val ny = tx / len
            val t = i.toFloat() / (n - 1).coerceAtLeast(1)
            val halfW = startHalfW + (endHalfW - startHalfW) * t
            sc.leftEdgeX[i] = sc.xA[i] + nx * halfW
            sc.leftEdgeY[i] = sc.yA[i] + ny * halfW
            sc.rightEdgeX[i] = sc.xA[i] - nx * halfW
            sc.rightEdgeY[i] = sc.yA[i] - ny * halfW
        }

        val path = sc.path
        path.reset()
        path.moveTo(sc.leftEdgeX[0], sc.leftEdgeY[0])
        for (i in 1 until n) {
            val mx = (sc.leftEdgeX[i - 1] + sc.leftEdgeX[i]) * 0.5f
            val my = (sc.leftEdgeY[i - 1] + sc.leftEdgeY[i]) * 0.5f
            path.quadTo(sc.leftEdgeX[i - 1], sc.leftEdgeY[i - 1], mx, my)
        }
        path.lineTo(sc.leftEdgeX[n - 1], sc.leftEdgeY[n - 1])
        // Smooth rounded tip
        path.quadTo(sc.xA[n - 1], sc.yA[n - 1], sc.rightEdgeX[n - 1], sc.rightEdgeY[n - 1])
        for (i in n - 2 downTo 0) {
            val mx = (sc.rightEdgeX[i + 1] + sc.rightEdgeX[i]) * 0.5f
            val my = (sc.rightEdgeY[i + 1] + sc.rightEdgeY[i]) * 0.5f
            path.quadTo(sc.rightEdgeX[i + 1], sc.rightEdgeY[i + 1], mx, my)
        }
        path.lineTo(sc.rightEdgeX[0], sc.rightEdgeY[0])
        path.close()

        val fillP = sc.fillPaint
        fillP.color = fillColor
        fillP.alpha = alphaInt
        canvas.drawPath(path, fillP)

        if (drawFoldStripe && n >= 4) {
            val strokeP = sc.strokePaint
            strokeP.color = shadowColor
            strokeP.alpha = (alphaInt * 0.35f).toInt().coerceIn(0, 255)
            strokeP.strokeWidth = max(1.2f, (startHalfW + endHalfW) * 0.22f)
            path.reset()
            path.moveTo(sc.xA[0], sc.yA[0])
            for (i in 1 until n) {
                path.lineTo(sc.xA[i], sc.yA[i])
            }
            canvas.drawPath(path, strokeP)

            // Restore ribbon outline path
            path.reset()
            path.moveTo(sc.leftEdgeX[0], sc.leftEdgeY[0])
            for (i in 1 until n) {
                path.lineTo(sc.leftEdgeX[i], sc.leftEdgeY[i])
            }
            path.lineTo(sc.rightEdgeX[n - 1], sc.rightEdgeY[n - 1])
            for (i in n - 2 downTo 0) {
                path.lineTo(sc.rightEdgeX[i], sc.rightEdgeY[i])
            }
            path.close()
        }

        if (outlineWidth > 0.1f) {
            val strokeP = sc.strokePaint
            strokeP.color = outlineColor
            strokeP.alpha = alphaInt
            strokeP.strokeWidth = outlineWidth
            canvas.drawPath(path, strokeP)
        }
    }

    /**
     * Draws a dual-chain billowing cape with curved S-wave hem and soft cloth fold shadow.
     */
    fun drawVerletCape(
        canvas: Canvas,
        leftAnchorX: Float,
        leftAnchorY: Float,
        rightAnchorX: Float,
        rightAnchorY: Float,
        capeLength: Float,
        flareExtra: Float,
        fillColor: Int,
        innerShadowColor: Int,
        outlineColor: Int,
        outlineWidth: Float,
        alphaInt: Int,
        timeSec: Float,
        windStrength: Float,
        gravity: Float,
        stiffness: Float,
        flowMultiplier: Float,
        motionVx: Float = 0f,
        motionVy: Float = 0f,
        seed: Int = 23
    ) {
        val sc = scratchTL.get() ?: return
        val n = 6
        val segLen = (capeLength / (n - 1)).coerceAtLeast(3f)

        // Left & right cape edges solved with slight angle flare + phase offset for natural billowing
        solveChainInto(
            outX = sc.xA,
            outY = sc.yA,
            scratchOldX = sc.oldXA,
            scratchOldY = sc.oldYA,
            anchorX = leftAnchorX,
            anchorY = leftAnchorY,
            nodeCount = n,
            segmentLen = segLen,
            timeSec = timeSec,
            windStrength = windStrength,
            gravity = gravity,
            stiffness = stiffness,
            flowMultiplier = flowMultiplier,
            motionVx = motionVx,
            motionVy = motionVy,
            restAngleRad = (PI / 2.0 + flareExtra).toFloat(),
            seed = seed
        )
        solveChainInto(
            outX = sc.xB,
            outY = sc.yB,
            scratchOldX = sc.oldXB,
            scratchOldY = sc.oldYB,
            anchorX = rightAnchorX,
            anchorY = rightAnchorY,
            nodeCount = n,
            segmentLen = segLen,
            timeSec = timeSec,
            windStrength = windStrength * 1.06f,
            gravity = gravity,
            stiffness = stiffness,
            flowMultiplier = flowMultiplier,
            motionVx = motionVx,
            motionVy = motionVy,
            restAngleRad = (PI / 2.0 - flareExtra).toFloat(),
            seed = seed + 9
        )

        val midBottomX = (sc.xA[n - 1] + sc.xB[n - 1]) * 0.5f
        val midBottomY = (sc.yA[n - 1] + sc.yB[n - 1]) * 0.5f +
            sin((timeSec * 4.5f + seed).toDouble()).toFloat() * segLen * 0.25f * flowMultiplier

        val path = sc.path
        path.reset()
        path.moveTo(sc.xA[0], sc.yA[0])
        for (i in 1 until n) {
            path.lineTo(sc.xA[i], sc.yA[i])
        }
        path.quadTo(midBottomX, midBottomY + segLen * 0.35f, sc.xB[n - 1], sc.yB[n - 1])
        for (i in n - 2 downTo 0) {
            path.lineTo(sc.xB[i], sc.yB[i])
        }
        path.close()

        val fillP = sc.fillPaint
        fillP.color = fillColor
        fillP.alpha = alphaInt
        canvas.drawPath(path, fillP)

        // Central soft vertical fold shadow
        val strokeP = sc.strokePaint
        strokeP.color = innerShadowColor
        strokeP.alpha = (alphaInt * 0.28f).toInt().coerceIn(0, 255)
        strokeP.strokeWidth = max(2f, abs(rightAnchorX - leftAnchorX) * 0.24f)
        val foldTopX = (leftAnchorX + rightAnchorX) * 0.5f
        val foldTopY = (leftAnchorY + rightAnchorY) * 0.5f + segLen * 0.35f
        canvas.drawLine(foldTopX, foldTopY, midBottomX, midBottomY, strokeP)

        // Outer silhouette stroke
        strokeP.color = outlineColor
        strokeP.alpha = alphaInt
        strokeP.strokeWidth = outlineWidth
        canvas.drawPath(path, strokeP)
    }

    /**
     * Draws a fluttering Verlet cloth flag attached to a pole in the 2D World (Temple/Village).
     */
    fun drawVerletFlag(
        canvas: Canvas,
        poleX: Float,
        poleTopY: Float,
        flagLen: Float,
        flagHeight: Float,
        timeSec: Float,
        windStrength: Float,
        primaryColor: Int,
        stripeColor: Int,
        swallowtail: Boolean = true,
        seed: Int = 31
    ) {
        val sc = scratchTL.get() ?: return
        val n = 6
        val segLen = (flagLen / (n - 1)).coerceAtLeast(2f)
        val effWind = (0.38f + abs(windStrength) * 1.15f) * if (windStrength < 0f) -1f else 1f
        val restRad = if (effWind >= 0f) 0.14f else (PI.toFloat() - 0.14f)

        // Top hoist edge
        solveChainInto(
            outX = sc.xA,
            outY = sc.yA,
            scratchOldX = sc.oldXA,
            scratchOldY = sc.oldYA,
            anchorX = poleX,
            anchorY = poleTopY,
            nodeCount = n,
            segmentLen = segLen,
            timeSec = timeSec,
            windStrength = effWind,
            gravity = 0.28f,
            stiffness = 0.28f,
            flowMultiplier = 1.05f,
            restAngleRad = restRad,
            seed = seed
        )
        // Bottom hoist edge
        solveChainInto(
            outX = sc.xB,
            outY = sc.yB,
            scratchOldX = sc.oldXB,
            scratchOldY = sc.oldYB,
            anchorX = poleX,
            anchorY = poleTopY + flagHeight,
            nodeCount = n,
            segmentLen = segLen * if (swallowtail) 0.96f else 1.0f,
            timeSec = timeSec,
            windStrength = effWind * 0.96f,
            gravity = 0.34f,
            stiffness = 0.24f,
            flowMultiplier = 1.12f,
            restAngleRad = restRad,
            seed = seed + 5
        )

        val path = sc.path
        path.reset()
        path.moveTo(sc.xA[0], sc.yA[0])
        for (i in 1 until n) {
            path.lineTo(sc.xA[i], sc.yA[i])
        }
        if (swallowtail) {
            // Festival temple dhwaja triangular / swallowtail cut
            val notchX = (sc.xA[n - 2] + sc.xB[n - 2]) * 0.5f
            val notchY = (sc.yA[n - 2] + sc.yB[n - 2]) * 0.5f
            path.lineTo(notchX, notchY)
        }
        for (i in n - 1 downTo 0) {
            path.lineTo(sc.xB[i], sc.yB[i])
        }
        path.close()

        val fillP = sc.fillPaint
        fillP.color = primaryColor
        fillP.alpha = 245
        canvas.drawPath(path, fillP)

        // Cloth fold highlight stripe along mid-chord
        val strokeP = sc.strokePaint
        strokeP.color = stripeColor
        strokeP.alpha = 185
        strokeP.strokeWidth = max(1.4f, flagHeight * 0.16f)
        path.reset()
        path.moveTo(poleX, poleTopY + flagHeight * 0.5f)
        for (i in 1 until n - 1) {
            path.lineTo((sc.xA[i] + sc.xB[i]) * 0.5f, (sc.yA[i] + sc.yB[i]) * 0.5f)
        }
        canvas.drawPath(path, strokeP)

        // Subtle dark border for readability against bright skies
        strokeP.color = Color.argb(90, 30, 18, 12)
        strokeP.strokeWidth = 1.2f
        path.reset()
        path.moveTo(sc.xA[0], sc.yA[0])
        for (i in 1 until n) path.lineTo(sc.xA[i], sc.yA[i])
        canvas.drawPath(path, strokeP)
    }

    /**
     * Draws a hanging lantern swaying on a 4-node Verlet chain (for village eaves / temple arches).
     */
    fun drawVerletHangingLantern(
        canvas: Canvas,
        anchorX: Float,
        anchorY: Float,
        cordLen: Float,
        lanternRadius: Float,
        timeSec: Float,
        windStrength: Float,
        glowAlpha: Float,
        seed: Int = 43
    ) {
        val sc = scratchTL.get() ?: return
        val n = 4
        val segLen = (cordLen / (n - 1)).coerceAtLeast(2f)
        solveChainInto(
            outX = sc.xA,
            outY = sc.yA,
            scratchOldX = sc.oldXA,
            scratchOldY = sc.oldYA,
            anchorX = anchorX,
            anchorY = anchorY,
            nodeCount = n,
            segmentLen = segLen,
            timeSec = timeSec,
            windStrength = windStrength * 0.72f,
            gravity = 1.15f,
            stiffness = 0.35f,
            flowMultiplier = 0.95f,
            restAngleRad = (PI / 2.0).toFloat(),
            seed = seed
        )

        val strokeP = sc.strokePaint
        strokeP.color = Color.rgb(42, 34, 30)
        strokeP.alpha = 220
        strokeP.strokeWidth = max(1.4f, lanternRadius * 0.18f)
        for (i in 0 until n - 1) {
            canvas.drawLine(sc.xA[i], sc.yA[i], sc.xA[i + 1], sc.yA[i + 1], strokeP)
        }

        val lx = sc.xA[n - 1]
        val ly = sc.yA[n - 1] + lanternRadius * 0.7f
        val fillP = sc.fillPaint
        if (glowAlpha > 0.05f) {
            fillP.color = Color.argb((glowAlpha * 95f).toInt().coerceIn(0, 140), 255, 198, 92)
            canvas.drawCircle(lx, ly, lanternRadius * 2.4f, fillP)
        }
        // Lantern body
        fillP.color = Color.rgb(255, 182, 72)
        fillP.alpha = 245
        canvas.drawOval(
            lx - lanternRadius * 0.78f,
            ly - lanternRadius,
            lx + lanternRadius * 0.78f,
            ly + lanternRadius,
            fillP
        )
        // Lantern top & bottom brass caps
        fillP.color = Color.rgb(66, 46, 30)
        canvas.drawRect(
            lx - lanternRadius * 0.55f,
            ly - lanternRadius * 1.15f,
            lx + lanternRadius * 0.55f,
            ly - lanternRadius * 0.8f,
            fillP
        )
        canvas.drawRect(
            lx - lanternRadius * 0.45f,
            ly + lanternRadius * 0.85f,
            lx + lanternRadius * 0.45f,
            ly + lanternRadius * 1.12f,
            fillP
        )
    }
}
