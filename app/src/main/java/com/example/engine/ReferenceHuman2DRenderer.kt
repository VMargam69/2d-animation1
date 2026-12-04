package com.example.engine

import com.example.model.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin 2D vector canvas abstraction shared between:
 *  1) Production Android runtime (`AndroidRef2DCanvas` in [SpriteAtlasRigRenderer])
 *  2) JVM pixel-accuracy visual test harness (`AwtRef2DCanvas` via `java.awt.Graphics2D`)
 *
 * Guarantees 100% identical geometry, shading gradients, proportions, and colors between
 * automated pixel-verification tests and live Android rendering.
 */
interface Ref2DPath {
    fun reset()
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun quadTo(cx: Float, cy: Float, x: Float, y: Float)
    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float)
    fun close()
}

interface Ref2DCanvas {
    val primaryPath: Ref2DPath
    val detailPath: Ref2DPath

    fun save()
    fun restore()
    fun translate(dx: Float, dy: Float)
    fun rotate(deg: Float)
    fun scale(sx: Float, sy: Float)
    fun clipPath(path: Ref2DPath)

    fun fillPathSolid(path: Ref2DPath, argb: Int)
    fun fillPathLinear(
        path: Ref2DPath,
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        colors: IntArray,
        stops: FloatArray
    )
    fun fillPathRadial(
        path: Ref2DPath,
        cx: Float, cy: Float, radius: Float,
        colors: IntArray,
        stops: FloatArray
    )
    fun strokePath(path: Ref2DPath, argb: Int, width: Float)

    fun fillRectSolid(l: Float, t: Float, r: Float, b: Float, argb: Int)
    fun fillRectLinear(
        l: Float, t: Float, r: Float, b: Float,
        x0: Float, y0: Float, x1: Float, y1: Float,
        colors: IntArray,
        stops: FloatArray
    )

    fun fillOvalSolid(l: Float, t: Float, r: Float, b: Float, argb: Int)
    fun fillOvalRadial(
        l: Float, t: Float, r: Float, b: Float,
        cx: Float, cy: Float, radius: Float,
        colors: IntArray,
        stops: FloatArray
    )
    fun strokeOval(l: Float, t: Float, r: Float, b: Float, argb: Int, width: Float)

    fun fillCircleSolid(cx: Float, cy: Float, radius: Float, argb: Int)
    fun fillCircleRadial(
        cx: Float, cy: Float, radius: Float,
        fx: Float, fy: Float, gradRadius: Float,
        colors: IntArray,
        stops: FloatArray
    )
    fun strokeArc(l: Float, t: Float, r: Float, b: Float, startDeg: Float, sweepDeg: Float, argb: Int, width: Float)
    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, argb: Int, width: Float)
}

/**
 * Reusable Parametric 2D Character Turnaround Renderer.
 *
 * Driven by [Character2DBlueprint] + [Turnaround2DProjection] so any future 2D character
 * can be authored purely through data (face structure, hair style, outfit, body proportions,
 * and palette) while inheriting studio-grade 2D illustrated shading, seamless limb joints,
 * expressive facial anatomy, and locked 5-view turnaround alignment.
 */
object ReferenceHuman2DRenderer {

    enum class LimbKind { UPPER_ARM, FOREARM, THIGH, CALF }

    var activeBlueprint: Character2DBlueprint = Character2DBlueprints.DEFAULT_INDIAN_BOY

    fun guideLeftShoulderX(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).leftShoulderX

    fun guideRightShoulderX(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).rightShoulderX

    fun guideShoulderY(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).shoulderY

    fun guideLeftHipX(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).leftHipX

    fun guideRightHipX(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).rightHipX

    fun guideLeftLegDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).leftLegDeg

    fun guideRightLegDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).rightLegDeg

    fun guideLeftArmDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).leftArmDeg

    fun guideRightArmDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).rightArmDeg

    fun guideLeftForearmDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).leftForearmDeg

    fun guideRightForearmDeg(orientation: CharacterOrientation, blueprint: Character2DBlueprint = activeBlueprint): Float =
        Turnaround2DProjection.solve(orientation, blueprint).rightForearmDeg

    fun guideHandDropDeg(orientation: CharacterOrientation, isLeft: Boolean, blueprint: Character2DBlueprint = activeBlueprint): Float {
        val frame = Turnaround2DProjection.solve(orientation, blueprint)
        return if (isLeft) frame.leftHandDropDeg else frame.rightHandDropDeg
    }

    const val GUIDE_UPPER_ARM_LEN = 26.4f
    const val GUIDE_LOWER_ARM_LEN = 24.2f
    const val UPPER_ARM_TOP_W = 10.8f
    const val UPPER_ARM_BOT_W = 7.6f
    const val FOREARM_TOP_W = 7.6f
    const val FOREARM_BOT_W = 5.4f
    const val THIGH_TOP_W = 15.4f
    const val THIGH_BOT_W = 12.8f
    const val CALF_TOP_W = 12.8f
    const val CALF_BOT_W = 11.2f

    /**
     * Renders the complete 2D character from any [Character2DBlueprint] using the exact same
     * bone anchor hierarchy and Z-order as [SpriteAtlasRigRenderer.drawSpriteAtlasRig].
     */
    fun drawFullReferenceCharacter(
        canvas: Ref2DCanvas,
        orientation: CharacterOrientation,
        s: Float,
        blinkClosed: Boolean = false,
        facialExpression: FacialExpression = FacialExpression.NEUTRAL,
        handPose: HandPoseType = HandPoseType.OPEN,
        alphaInt: Int = 255,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val frame = Turnaround2DProjection.solve(orientation, blueprint)
        val body = blueprint.body
        val upperArmLen = body.upperArmLen * s
        val lowerArmLen = body.lowerArmLen * s
        val thighLen = body.thighLen * s
        val calfLen = body.calfLen * s

        fun drawArm(isLeft: Boolean) {
            val ox = (if (isLeft) frame.leftShoulderX else frame.rightShoulderX) * s
            val oy = frame.shoulderY * s
            val uDeg = if (isLeft) frame.leftArmDeg else frame.rightArmDeg
            val lDeg = if (isLeft) frame.leftForearmDeg else frame.rightForearmDeg
            val isBackLimb = if (isLeft) frame.leftArmBehindTorso else frame.rightArmBehindTorso
            val sideSign = if (isLeft) -1f else 1f
            val handDrop = if (isLeft) frame.leftHandDropDeg else frame.rightHandDropDeg
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(uDeg)
            // Forearm + Hand
            canvas.save()
            canvas.translate(0f, upperArmLen)
            canvas.rotate(lDeg)
            drawLimb(canvas, body.forearmTopW * s, body.forearmBotW * s, lowerArmLen, LimbKind.FOREARM, sideSign, isBackLimb, alphaInt, s, blueprint)
            canvas.translate(0f, lowerArmLen)
            canvas.rotate(handDrop)
            drawHand(canvas, s, handPose, mirrorX = !isLeft, isBackLimb = isBackLimb, alphaInt = alphaInt, blueprint = blueprint)
            canvas.restore()
            // Upper arm + seamless short kurta sleeve on top of elbow transition
            drawLimb(canvas, body.upperArmTopW * s, body.upperArmBotW * s, upperArmLen, LimbKind.UPPER_ARM, sideSign, isBackLimb, alphaInt, s, blueprint)
            canvas.restore()
        }

        fun drawLeg(isLeft: Boolean) {
            val ox = (if (isLeft) frame.leftHipX else frame.rightHipX) * s
            val oy = frame.hipY * s
            val legDeg = if (isLeft) frame.leftLegDeg else frame.rightLegDeg
            val isBackLimb = if (isLeft) frame.leftLegBehind else frame.rightLegBehind
            val sideSign = if (isLeft) -1f else 1f
            val footMirror = if (isLeft) -1f else 1f
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(legDeg)
            // Calf + Foot
            canvas.save()
            canvas.translate(0f, thighLen)
            drawLimb(canvas, body.calfTopW * s, body.calfBotW * s, calfLen * 0.92f, LimbKind.CALF, sideSign, isBackLimb, alphaInt, s, blueprint)
            canvas.translate(0f, calfLen * 0.90f)
            canvas.rotate(-legDeg)
            drawFoot(canvas, s, orientation, footMirror, isBackLimb, alphaInt, blueprint)
            canvas.restore()
            // Thigh
            drawLimb(canvas, body.thighTopW * s, body.thighBotW * s, thighLen, LimbKind.THIGH, sideSign, isBackLimb, alphaInt, s, blueprint)
            canvas.restore()
        }

        // Exact Turnaround Z-Order
        if (frame.leftArmBehindTorso) drawArm(isLeft = true)
        if (frame.rightArmBehindTorso) drawArm(isLeft = false)
        if (frame.drawRightLegFirst) {
            drawLeg(isLeft = false)
            drawLeg(isLeft = true)
        } else {
            drawLeg(isLeft = true)
            drawLeg(isLeft = false)
        }
        canvas.save()
        canvas.translate(0f, -32f * s)
        drawNeck(canvas, s, orientation, alphaInt, blueprint)
        canvas.restore()
        drawTorso(canvas, s, orientation, alphaInt, blueprint)
        if (!frame.leftArmBehindTorso) drawArm(isLeft = true)
        if (!frame.rightArmBehindTorso) drawArm(isLeft = false)
        canvas.save()
        canvas.translate(0f, -36f * s)
        drawHead(canvas, s, orientation, blinkClosed, facialExpression, alphaInt, blueprint)
        canvas.restore()
    }

    private fun scaleAlpha(argb: Long, alphaInt: Int): Int {
        val c = argb.toInt()
        val a = (((c ushr 24) and 0xFF) * alphaInt / 255).coerceIn(0, 255)
        return (a shl 24) or (c and 0x00FFFFFF)
    }

    private fun withAlpha(argb: Long, alphaByte: Int, alphaInt: Int): Int {
        val c = argb.toInt()
        val a = ((alphaByte * alphaInt) / 255).coerceIn(0, 255)
        return (a shl 24) or (c and 0x00FFFFFF)
    }

    private fun darken(argb: Long, factor: Float): Long {
        val c = argb.toInt()
        val a = (c ushr 24) and 0xFF
        val r = (((c ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((c ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * factor).toInt().coerceIn(0, 255)
        return ((a.toLong() and 0xFFL) shl 24) or ((r.toLong() and 0xFFL) shl 16) or ((g.toLong() and 0xFFL) shl 8) or (b.toLong() and 0xFFL)
    }

    private fun tint(argb: Long, isBackLimb: Boolean, alphaInt: Int): Int {
        return scaleAlpha(if (isBackLimb) darken(argb, 0.89f) else argb, alphaInt)
    }

    // -------------------------------------------------------------------------
    // 1. NECK
    // -------------------------------------------------------------------------
    fun drawNeck(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        alphaInt: Int,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        val frame = Turnaround2DProjection.solve(orientation, blueprint)
        val halfTop = 5.4f * s
        val halfBot = if (frame.isSide) 6.9f * s else 7.5f * s
        val p = canvas.primaryPath
        p.reset()
        p.moveTo(-halfTop, -11.5f * s)
        p.lineTo(halfTop, -11.5f * s)
        p.cubicTo(halfTop * 1.05f, -5.5f * s, halfBot * 0.90f, -1.0f * s, halfBot, 2.5f * s)
        p.quadTo(0f, 5.2f * s, -halfBot, 2.5f * s)
        p.cubicTo(-halfBot * 0.90f, -1.0f * s, -halfTop * 1.05f, -5.5f * s, -halfTop, -11.5f * s)
        p.close()

        val cL = scaleAlpha(if (frame.isBackFacing) pal.skinShadow else pal.skinMid, alphaInt)
        val cM = scaleAlpha(if (frame.isBackFacing) pal.skinMid else pal.skinLight, alphaInt)
        val cR = scaleAlpha(pal.skinShadow, alphaInt)
        canvas.fillPathLinear(
            p,
            -halfBot, -4f * s, halfBot, -4f * s,
            intArrayOf(cL, cM, cR),
            floatArrayOf(0f, 0.45f, 1f)
        )

        // Soft chin/skull cast shadow at top of neck
        canvas.save()
        canvas.clipPath(p)
        canvas.fillOvalRadial(
            -halfTop * 1.7f, -15.8f * s, halfTop * 1.7f, -2.5f * s,
            0f, -10.8f * s, halfTop * 1.7f,
            intArrayOf(scaleAlpha(0xAA68371E, alphaInt), scaleAlpha(0x0068371E, alphaInt)),
            floatArrayOf(0f, 1f)
        )
        canvas.restore()

        canvas.strokePath(p, scaleAlpha(pal.skinEdge, alphaInt), (0.72f * s).coerceAtLeast(0.58f))
    }

    // -------------------------------------------------------------------------
    // 2. TORSO — Parametric Top Garment (Indian Kurta / T-Shirt / Shirt)
    // -------------------------------------------------------------------------
    fun drawTorso(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        alphaInt: Int,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        val outfit = blueprint.outfit
        val frame = Turnaround2DProjection.solve(orientation, blueprint)

        val shoulderHalf = frame.shoulderHalf * s
        val chestHalf = frame.chestHalf * s
        val hemHalf = frame.hemHalf * s
        val leftShX = frame.leftShoulderEdgeX * s
        val rightShX = frame.rightShoulderEdgeX * s
        val centerShift = frame.torsoCenterShiftX * s

        val collarTopY = -37.2f * s
        val shoulderTopY = -34.9f * s
        val armpitY = -12.0f * s
        val hemY = outfit.tunicHemY * s

        // Main Garment Silhouette with smooth fuller trapezius shoulders eliminating upper-shoulder red gap
        val tp = canvas.primaryPath
        tp.reset()
        tp.moveTo(-7.2f * s, shoulderTopY - 1.2f * s)
        tp.quadTo(centerShift * 0.35f, shoulderTopY + 1.5f * s, 7.2f * s, shoulderTopY - 1.2f * s)
        tp.cubicTo(
            rightShX * 0.62f, shoulderTopY - 1.4f * s,
            rightShX * 0.98f, shoulderTopY + 0.4f * s,
            rightShX, shoulderTopY + 5.8f * s
        )
        tp.cubicTo(
            rightShX * 0.92f, armpitY + 1.5f * s,
            chestHalf * 1.01f, armpitY + 7.5f * s,
            chestHalf, armpitY + 13.5f * s
        )
        tp.cubicTo(
            chestHalf * 1.00f, 11.0f * s,
            hemHalf * 1.01f, 22.0f * s,
            hemHalf, hemY - 1.0f * s
        )
        tp.quadTo(0f, hemY + 2.0f * s, -hemHalf, hemY - 1.0f * s)
        tp.cubicTo(
            -hemHalf * 1.01f, 22.0f * s,
            -chestHalf * 1.00f, 11.0f * s,
            -chestHalf, armpitY + 13.5f * s
        )
        tp.cubicTo(
            -chestHalf * 1.01f, armpitY + 7.5f * s,
            leftShX * 0.92f, armpitY + 1.5f * s,
            leftShX, shoulderTopY + 5.8f * s
        )
        tp.cubicTo(
            leftShX * 0.98f, shoulderTopY + 0.4f * s,
            leftShX * 0.62f, shoulderTopY - 1.4f * s,
            -7.2f * s, shoulderTopY - 1.2f * s
        )
        tp.close()

        // Soft matte woven horizontal shading
        val gradColors = if (frame.isBackFacing) {
            intArrayOf(
                scaleAlpha(pal.topShadow, alphaInt),
                scaleAlpha(pal.topMid, alphaInt),
                scaleAlpha(pal.topLight, alphaInt),
                scaleAlpha(pal.topMid, alphaInt),
                scaleAlpha(pal.topShadow, alphaInt)
            )
        } else {
            intArrayOf(
                scaleAlpha(pal.topShadow, alphaInt),
                scaleAlpha(pal.topLight, alphaInt),
                scaleAlpha(pal.topMid, alphaInt),
                scaleAlpha(pal.topShadow, alphaInt)
            )
        }
        val gradStops = if (frame.isBackFacing) {
            floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f)
        } else {
            floatArrayOf(0f, 0.36f, 0.74f, 1f)
        }
        canvas.fillPathLinear(tp, -hemHalf, 0f, hemHalf, 0f, gradColors, gradStops)

        canvas.save()
        canvas.clipPath(tp)
        // Natural top-to-bottom studio diffuse lighting
        canvas.fillRectLinear(
            -shoulderHalf * 1.2f, shoulderTopY - 2f * s, shoulderHalf * 1.2f, hemY + 4f * s,
            0f, shoulderTopY, 0f, hemY,
            intArrayOf(
                scaleAlpha(0x24FFF4C8, alphaInt),
                scaleAlpha(0x00DAB35C, alphaInt),
                scaleAlpha(0x1E785318, alphaInt)
            ),
            floatArrayOf(0f, 0.55f, 1f)
        )

        // Subtle vertical cotton drape shading
        canvas.fillOvalRadial(
            -chestHalf * 0.72f, -6f * s, -chestHalf * 0.14f, hemY,
            -chestHalf * 0.42f, 10f * s, chestHalf * 0.54f,
            intArrayOf(scaleAlpha(0x168A601E, alphaInt), scaleAlpha(0x008A601E, alphaInt)),
            floatArrayOf(0f, 1f)
        )
        canvas.fillOvalRadial(
            chestHalf * 0.14f, -6f * s, chestHalf * 0.74f, hemY,
            chestHalf * 0.44f, 10f * s, chestHalf * 0.54f,
            intArrayOf(scaleAlpha(0x188A601E, alphaInt), scaleAlpha(0x008A601E, alphaInt)),
            floatArrayOf(0f, 1f)
        )

        // Bottom stitched hem line
        canvas.drawLine(
            -hemHalf, hemY - 2.3f * s, hemHalf, hemY - 2.3f * s,
            scaleAlpha(0x529C7228, alphaInt), (0.72f * s).coerceAtLeast(0.6f)
        )

        // Signature Kurta Side Slits
        if (outfit.hasSideSlits) {
            val slitTopY = hemY - 12.2f * s
            if (frame.isSide) {
                val sx = -0.2f * s
                canvas.drawLine(sx, slitTopY, sx, hemY + 1.5f * s, scaleAlpha(0xC25C3E16, alphaInt), (1.35f * s).coerceAtLeast(1.05f))
                canvas.drawLine(sx, shoulderTopY + 11f * s, sx, slitTopY, scaleAlpha(0x369A7025, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
            } else {
                val slitInset = if (frame.isThreeQuarterFront || frame.isThreeQuarterBack) 1.5f * s else 1.1f * s
                val sp = canvas.detailPath
                sp.reset()
                sp.moveTo(-hemHalf + slitInset, slitTopY)
                sp.lineTo(-hemHalf + slitInset + 1.3f * s, hemY + 1.2f * s)
                sp.lineTo(-hemHalf - 0.5f * s, hemY + 1.2f * s)
                sp.close()
                canvas.fillPathSolid(sp, scaleAlpha(0xB232445C, alphaInt))

                sp.reset()
                sp.moveTo(hemHalf - slitInset, slitTopY)
                sp.lineTo(hemHalf - slitInset - 1.3f * s, hemY + 1.2f * s)
                sp.lineTo(hemHalf + 0.5f * s, hemY + 1.2f * s)
                sp.close()
                canvas.fillPathSolid(sp, scaleAlpha(0xB232445C, alphaInt))
            }
        }

        // Delicate Traditional Embroidered Placket & Pearl Buttons (FRONT & 3/4 FRONT)
        if (outfit.hasPlacketEmbroidery && !frame.isBackFacing && !frame.isSide) {
            val px = centerShift
            val placketW = if (frame.isThreeQuarterFront) 1.65f * s else 1.95f * s
            val placketTopY = shoulderTopY + 1.6f * s
            val placketBotY = -5.5f * s

            canvas.fillRectLinear(
                px - placketW, placketTopY, px + placketW, placketBotY,
                px - placketW, 0f, px + placketW, 0f,
                intArrayOf(scaleAlpha(pal.topShadow, alphaInt), scaleAlpha(pal.topLight, alphaInt), scaleAlpha(pal.topShadow, alphaInt)),
                floatArrayOf(0f, 0.5f, 1f)
            )
            val bp = canvas.detailPath
            bp.reset()
            bp.moveTo(px - placketW, placketTopY)
            bp.lineTo(px - placketW, placketBotY)
            bp.quadTo(px, placketBotY + 2.0f * s, px + placketW, placketBotY)
            bp.lineTo(px + placketW, placketTopY)
            canvas.strokePath(bp, scaleAlpha(pal.topEmbroidery, alphaInt), (0.65f * s).coerceAtLeast(0.52f))

            val embColor = scaleAlpha(pal.topEmbroidery, alphaInt)
            val embW = (0.60f * s).coerceAtLeast(0.48f)
            val embSpread = if (frame.isThreeQuarterFront) 3.6f * s else 4.2f * s
            for (side in floatArrayOf(-1f, 1f)) {
                val ex0 = px + side * (placketW + 0.65f * s)
                val exOut = px + side * embSpread
                val ep = canvas.detailPath
                ep.reset()
                ep.moveTo(ex0, placketTopY + 1.8f * s)
                ep.cubicTo(exOut, placketTopY + 5.0f * s, ex0, placketTopY + 9.0f * s, exOut, placketTopY + 12.6f * s)
                ep.cubicTo(ex0, placketTopY + 16.0f * s, exOut * 0.95f + px * 0.05f, placketTopY + 19.6f * s, ex0, placketBotY + 0.6f * s)
                canvas.strokePath(ep, embColor, embW)

                for (step in 0..3) {
                    val dy = placketTopY + 4.2f * s + step * 5.2f * s
                    canvas.fillCircleSolid(px + side * (embSpread - 0.6f * s), dy, (0.48f * s).coerceAtLeast(0.40f), embColor)
                }
            }
            val mp = canvas.detailPath
            mp.reset()
            mp.moveTo(px - embSpread * 0.76f, placketBotY + 0.3f * s)
            mp.quadTo(px, placketBotY + 5.6f * s, px + embSpread * 0.76f, placketBotY + 0.3f * s)
            canvas.strokePath(mp, embColor, embW)
            canvas.fillCircleSolid(px, placketBotY + 3.8f * s, (0.60f * s).coerceAtLeast(0.46f), embColor)

            for (i in 0 until outfit.buttonCount) {
                val by = placketTopY + 4.8f * s + i * 6.0f * s
                canvas.fillCircleSolid(px + 0.22f * s, by + 0.25f * s, (0.82f * s).coerceAtLeast(0.65f), scaleAlpha(0x70875E1D, alphaInt))
                canvas.fillCircleSolid(px, by, (0.74f * s).coerceAtLeast(0.60f), scaleAlpha(pal.topButton, alphaInt))
            }
        }
        canvas.restore()

        canvas.strokePath(tp, scaleAlpha(pal.topEdge, alphaInt), (0.80f * s).coerceAtLeast(0.65f))

        // Mandarin / Band Standing Collar hugging the base of the neck cleanly
        if (outfit.hasMandarinCollar) {
            val colHalfW = if (frame.isSide) 6.5f * s else 7.4f * s
            val cp = canvas.detailPath
            cp.reset()
            cp.moveTo(-colHalfW, collarTopY)
            cp.quadTo(centerShift * 0.3f, collarTopY + (if (frame.isBackFacing) -0.6f else 2.2f) * s, colHalfW, collarTopY)
            cp.lineTo(colHalfW * 1.10f, shoulderTopY + 1.8f * s)
            cp.quadTo(centerShift * 0.3f, shoulderTopY + (if (frame.isBackFacing) 1.4f else 4.2f) * s, -colHalfW * 1.10f, shoulderTopY + 1.8f * s)
            cp.close()

            canvas.fillPathLinear(
                cp, -colHalfW, collarTopY, colHalfW, collarTopY,
                intArrayOf(scaleAlpha(pal.topShadow, alphaInt), scaleAlpha(pal.topLight, alphaInt), scaleAlpha(pal.topShadow, alphaInt)),
                floatArrayOf(0f, 0.48f, 1f)
            )
            canvas.strokePath(cp, scaleAlpha(pal.topEdge, alphaInt), (0.76f * s).coerceAtLeast(0.62f))

            if (!frame.isBackFacing && !frame.isSide) {
                val notchP = canvas.detailPath
                notchP.reset()
                notchP.moveTo(centerShift - 1.15f * s, collarTopY + 0.9f * s)
                notchP.lineTo(centerShift, shoulderTopY + 3.0f * s)
                notchP.lineTo(centerShift + 1.15f * s, collarTopY + 0.9f * s)
                notchP.close()
                canvas.fillPathSolid(notchP, scaleAlpha(pal.skinShadow, alphaInt))
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. SEAMLESS ANATOMICAL LIMBS (Zero Elbow / Knee / Wrist Cut Seams!)
    // -------------------------------------------------------------------------
    fun drawLimb(
        canvas: Ref2DCanvas,
        topW: Float,
        botW: Float,
        length: Float,
        kind: LimbKind,
        sideSign: Float,
        isBackLimb: Boolean,
        alphaInt: Int,
        s: Float,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        val outfit = blueprint.outfit
        val topHalf = topW * 0.5f
        val botHalf = botW * 0.5f
        val capTop = topHalf * 0.72f
        val capBot = botHalf * 0.65f
        val outerSign = if (sideSign >= 0f) 1f else -1f
        val p = canvas.primaryPath
        p.reset()

        val ctrl = when (kind) {
            LimbKind.UPPER_ARM -> {
                val outerMid = topHalf * 1.04f
                val innerMid = topHalf * 0.94f
                if (outerSign > 0f) {
                    floatArrayOf(outerMid, length * 0.25f, botHalf * 1.04f, length * 0.74f, -innerMid, length * 0.28f, -botHalf * 1.02f, length * 0.74f)
                } else {
                    floatArrayOf(innerMid, length * 0.28f, botHalf * 1.02f, length * 0.74f, -outerMid, length * 0.25f, -botHalf * 1.04f, length * 0.74f)
                }
            }
            LimbKind.FOREARM -> {
                val outerBulge = topHalf * 1.04f
                val innerBulge = topHalf * 0.98f
                if (outerSign > 0f) {
                    floatArrayOf(outerBulge, length * 0.24f, botHalf * 1.04f, length * 0.72f, -innerBulge, length * 0.28f, -botHalf * 1.02f, length * 0.74f)
                } else {
                    floatArrayOf(innerBulge, length * 0.28f, botHalf * 1.02f, length * 0.74f, -outerBulge, length * 0.24f, -botHalf * 1.04f, length * 0.72f)
                }
            }
            LimbKind.THIGH -> {
                val outer = topHalf * 1.01f
                val inner = topHalf * 0.99f
                if (outerSign > 0f) {
                    floatArrayOf(outer, length * 0.30f, botHalf * 1.02f, length * 0.75f, -inner, length * 0.30f, -botHalf * 1.01f, length * 0.75f)
                } else {
                    floatArrayOf(inner, length * 0.30f, botHalf * 1.01f, length * 0.75f, -outer, length * 0.30f, -botHalf * 1.02f, length * 0.75f)
                }
            }
            LimbKind.CALF -> {
                val outer = topHalf * 1.02f
                val inner = topHalf * 1.00f
                if (outerSign > 0f) {
                    floatArrayOf(outer, length * 0.32f, botHalf * 1.02f, length * 0.76f, -inner, length * 0.32f, -botHalf * 1.01f, length * 0.76f)
                } else {
                    floatArrayOf(inner, length * 0.32f, botHalf * 1.01f, length * 0.76f, -outer, length * 0.32f, -botHalf * 1.02f, length * 0.76f)
                }
            }
        }

        val effectiveCapTop = if (kind == LimbKind.UPPER_ARM) capTop * 0.45f else capTop
        p.moveTo(-topHalf, 0f)
        p.cubicTo(-topHalf, -effectiveCapTop, topHalf, -effectiveCapTop, topHalf, 0f)
        p.cubicTo(ctrl[0], ctrl[1], ctrl[2], ctrl[3], botHalf, length)
        p.cubicTo(botHalf, length + capBot, -botHalf, length + capBot, -botHalf, length)
        p.cubicTo(ctrl[6], ctrl[7], ctrl[4], ctrl[5], -topHalf, 0f)
        p.close()

        fun strokeSideEdgesOnly(edgeArgb: Int, width: Float) {
            val ep = canvas.detailPath
            ep.reset()
            ep.moveTo(topHalf, 0f)
            ep.cubicTo(ctrl[0], ctrl[1], ctrl[2], ctrl[3], botHalf, length)
            canvas.strokePath(ep, edgeArgb, width)

            ep.reset()
            ep.moveTo(-topHalf, 0f)
            ep.cubicTo(ctrl[4], ctrl[5], ctrl[6], ctrl[7], -botHalf, length)
            canvas.strokePath(ep, edgeArgb, width)
        }

        val isArm = kind == LimbKind.UPPER_ARM || kind == LimbKind.FOREARM
        if (isArm) {
            // Identical cross-limb skin ramp on UPPER_ARM & FOREARM -> invisible seamless elbow transition!
            val lightOuter = if (outerSign > 0f) -topHalf else topHalf
            val shadowInner = -lightOuter
            canvas.fillPathLinear(
                p, lightOuter, 0f, shadowInner, 0f,
                intArrayOf(
                    tint(pal.skinShadow, isBackLimb, alphaInt),
                    tint(pal.skinLight, isBackLimb, alphaInt),
                    tint(pal.skinMid, isBackLimb, alphaInt),
                    tint(pal.skinShadow, isBackLimb, alphaInt)
                ),
                floatArrayOf(0f, 0.34f, 0.70f, 1f)
            )
            strokeSideEdgesOnly(tint(pal.skinEdge, isBackLimb, alphaInt), (0.68f * s).coerceAtLeast(0.55f))

            if (kind == LimbKind.UPPER_ARM) {
                val sleeveEndY = length * outfit.sleeveLengthRatio
                val sleeveTopHalf = topHalf * 1.08f
                val sleeveBotHalf = (topHalf * 0.45f + botHalf * 0.55f) * 1.24f
                val sp = canvas.detailPath
                sp.reset()
                sp.moveTo(-sleeveTopHalf, 0f)
                sp.cubicTo(-sleeveTopHalf * 0.94f, -capTop * 1.06f, sleeveTopHalf * 0.94f, -capTop * 1.06f, sleeveTopHalf, 0f)
                sp.lineTo(sleeveBotHalf, sleeveEndY)
                sp.quadTo(0f, sleeveEndY + 2.1f * s, -sleeveBotHalf, sleeveEndY)
                sp.close()

                // Soft under-sleeve dark opening shadow cast onto upper arm skin
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectLinear(
                    -sleeveBotHalf, sleeveEndY - 0.5f * s, sleeveBotHalf, sleeveEndY + 4.2f * s,
                    0f, sleeveEndY, 0f, sleeveEndY + 4.0f * s,
                    intArrayOf(scaleAlpha(0x70582E18, alphaInt), scaleAlpha(0x00582E18, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.restore()

                val sLight = if (outerSign > 0f) -sleeveBotHalf else sleeveBotHalf
                canvas.fillPathLinear(
                    sp, sLight, 0f, -sLight, 0f,
                    intArrayOf(
                        tint(pal.topMid, isBackLimb, alphaInt),
                        tint(pal.topLight, isBackLimb, alphaInt),
                        tint(pal.topMid, isBackLimb, alphaInt),
                        tint(pal.topShadow, isBackLimb, alphaInt)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f)
                )

                canvas.drawLine(
                    -sleeveBotHalf * 0.94f, sleeveEndY - 1.5f * s,
                    sleeveBotHalf * 0.94f, sleeveEndY - 1.5f * s,
                    tint(0x4A8C6320, isBackLimb, alphaInt), (0.64f * s).coerceAtLeast(0.50f)
                )
                // Only stroke the lower sleeve cuff & lower sides (starts below shoulder at 46% -> ZERO shoulder seam line!)
                val cuffEdge = canvas.detailPath
                cuffEdge.reset()
                cuffEdge.moveTo(sleeveTopHalf * 1.04f, sleeveEndY * 0.48f)
                cuffEdge.lineTo(sleeveBotHalf, sleeveEndY)
                cuffEdge.quadTo(0f, sleeveEndY + 2.1f * s, -sleeveBotHalf, sleeveEndY)
                cuffEdge.lineTo(-sleeveTopHalf * 1.04f, sleeveEndY * 0.48f)
                canvas.strokePath(cuffEdge, tint(pal.topEdge, isBackLimb, alphaInt), (0.64f * s).coerceAtLeast(0.52f))
            }
        } else {
            // Soft Matte Medium-Blue Denim Jeans with classic subtle front vertical wash!
            val lightX0 = if (outerSign > 0f) -topHalf else topHalf
            val lightX1 = -lightX0
            canvas.fillPathLinear(
                p, lightX0, 0f, lightX1, 0f,
                intArrayOf(
                    tint(pal.bottomShadow, isBackLimb, alphaInt),
                    tint(pal.bottomLight, isBackLimb, alphaInt),
                    tint(pal.bottomMid, isBackLimb, alphaInt),
                    tint(pal.bottomDeep, isBackLimb, alphaInt)
                ),
                floatArrayOf(0f, 0.38f, 0.72f, 1f)
            )

            canvas.save()
            canvas.clipPath(p)
            // Classic soft center-leg denim wash highlight
            canvas.fillOvalRadial(
                -topHalf * 0.48f, length * 0.08f, topHalf * 0.42f, length * 0.92f,
                -topHalf * 0.04f, length * 0.48f, length * 0.46f,
                intArrayOf(withAlpha(pal.bottomWash, 0x36, alphaInt), withAlpha(pal.bottomWash, 0x00, alphaInt)),
                floatArrayOf(0f, 1f)
            )
            // Subtle outer denim stitch seam line
            val seamX = outerSign * (topHalf * 0.72f)
            canvas.drawLine(
                seamX, 0f, outerSign * (botHalf * 0.74f), length,
                tint(pal.bottomSeam, isBackLimb, alphaInt), (0.72f * s).coerceAtLeast(0.58f)
            )

            if (kind == LimbKind.CALF) {
                val cuffY = length * 0.92f
                canvas.drawLine(
                    -botHalf * 1.15f, cuffY, botHalf * 1.15f, cuffY,
                    tint(0x8885A5C8, isBackLimb, alphaInt), (0.80f * s).coerceAtLeast(0.65f)
                )
                canvas.drawLine(
                    -botHalf * 1.15f, cuffY + 1.1f * s, botHalf * 1.15f, cuffY + 1.1f * s,
                    tint(0x781A2838, isBackLimb, alphaInt), (0.80f * s).coerceAtLeast(0.65f)
                )
            }
            canvas.restore()

            strokeSideEdgesOnly(tint(pal.bottomEdge, isBackLimb, alphaInt), (0.76f * s).coerceAtLeast(0.62f))
        }
    }

    // -------------------------------------------------------------------------
    // 4. SEAMLESS NATURAL 5-FINGER HUMAN HAND (Zero Wrist Seam Cut-Line!)
    // -------------------------------------------------------------------------
    fun drawHand(
        canvas: Ref2DCanvas,
        s: Float,
        handPose: HandPoseType,
        mirrorX: Boolean,
        isBackLimb: Boolean,
        alphaInt: Int,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        canvas.save()
        if (mirrorX) canvas.scale(-1f, 1f)
        val p = canvas.primaryPath
        p.reset()
        when (handPose) {
            HandPoseType.FIST -> {
                p.moveTo(-2.5f * s, -1.6f * s)
                p.lineTo(2.5f * s, -1.6f * s)
                p.lineTo(4.0f * s, 2.0f * s)
                p.quadTo(4.3f * s, 5.8f * s, 2.3f * s, 6.8f * s)
                p.lineTo(-2.5f * s, 6.6f * s)
                p.quadTo(-4.0f * s, 5.6f * s, -3.6f * s, 2.0f * s)
                p.close()
            }
            HandPoseType.POINT -> {
                p.moveTo(-2.4f * s, -1.6f * s)
                p.lineTo(2.4f * s, -1.6f * s)
                p.lineTo(4.2f * s, 2.6f * s)
                p.lineTo(2.1f * s, 4.0f * s)
                p.lineTo(1.7f * s, 10.6f * s)
                p.quadTo(0.9f * s, 11.7f * s, 0.2f * s, 10.4f * s)
                p.lineTo(0.0f * s, 5.6f * s)
                p.lineTo(-3.0f * s, 5.4f * s)
                p.quadTo(-4.0f * s, 3.8f * s, -2.4f * s, -1.6f * s)
                p.close()
            }
            else -> {
                // Smooth tapered wrist -> natural gently curved 5-finger relaxed hand
                p.moveTo(-2.45f * s, -1.8f * s)
                p.lineTo(2.45f * s, -1.8f * s)
                p.lineTo(3.85f * s, 1.4f * s)
                p.lineTo(5.25f * s, 4.1f * s)
                p.quadTo(4.75f * s, 5.1f * s, 3.75f * s, 4.4f * s)
                p.lineTo(2.55f * s, 3.1f * s)
                // Index
                p.lineTo(2.85f * s, 9.1f * s)
                p.quadTo(2.15f * s, 9.9f * s, 1.45f * s, 8.9f * s)
                p.lineTo(1.15f * s, 5.1f * s)
                // Middle
                p.lineTo(0.75f * s, 10.0f * s)
                p.quadTo(0.12f * s, 10.7f * s, -0.52f * s, 9.8f * s)
                p.lineTo(-0.52f * s, 5.2f * s)
                // Ring
                p.lineTo(-1.05f * s, 9.3f * s)
                p.quadTo(-1.70f * s, 9.9f * s, -2.20f * s, 8.9f * s)
                p.lineTo(-2.00f * s, 5.0f * s)
                // Pinky
                p.lineTo(-2.85f * s, 7.9f * s)
                p.quadTo(-3.45f * s, 8.3f * s, -3.68f * s, 7.3f * s)
                p.lineTo(-3.15f * s, 2.7f * s)
                p.close()
            }
        }
        canvas.fillPathLinear(
            p, -3.6f * s, 0f, 4.6f * s, 5.5f * s,
            intArrayOf(
                tint(pal.skinShadow, isBackLimb, alphaInt),
                tint(pal.skinLight, isBackLimb, alphaInt),
                tint(pal.skinMid, isBackLimb, alphaInt),
                tint(pal.skinShadow, isBackLimb, alphaInt)
            ),
            floatArrayOf(0f, 0.34f, 0.72f, 1f)
        )
        // Subtle open contour stroke starting BELOW wrist (-0.2*s) so there is ZERO horizontal wrist cut line!
        val ep = canvas.detailPath
        ep.reset()
        if (handPose != HandPoseType.FIST && handPose != HandPoseType.POINT) {
            ep.moveTo(2.55f * s, -0.2f * s)
            ep.lineTo(3.85f * s, 1.4f * s)
            ep.lineTo(5.25f * s, 4.1f * s)
            ep.quadTo(4.75f * s, 5.1f * s, 3.75f * s, 4.4f * s)
            ep.lineTo(2.55f * s, 3.1f * s)
            ep.lineTo(2.85f * s, 9.1f * s)
            ep.quadTo(2.15f * s, 9.9f * s, 1.45f * s, 8.9f * s)
            ep.lineTo(1.15f * s, 5.1f * s)
            ep.lineTo(0.75f * s, 10.0f * s)
            ep.quadTo(0.12f * s, 10.7f * s, -0.52f * s, 9.8f * s)
            ep.lineTo(-0.52f * s, 5.2f * s)
            ep.lineTo(-1.05f * s, 9.3f * s)
            ep.quadTo(-1.70f * s, 9.9f * s, -2.20f * s, 8.9f * s)
            ep.lineTo(-2.00f * s, 5.0f * s)
            ep.lineTo(-2.85f * s, 7.9f * s)
            ep.quadTo(-3.45f * s, 8.3f * s, -3.68f * s, 7.3f * s)
            ep.lineTo(-3.15f * s, 2.7f * s)
            ep.lineTo(-2.55f * s, -0.2f * s)
            canvas.strokePath(ep, tint(pal.skinEdge, isBackLimb, alphaInt), (0.64f * s).coerceAtLeast(0.52f))
        } else {
            canvas.strokePath(p, tint(pal.skinEdge, isBackLimb, alphaInt), (0.66f * s).coerceAtLeast(0.54f))
        }
        canvas.restore()
    }

    // -------------------------------------------------------------------------
    // 5. ORIENTATION-AWARE TAUPE-BROWN SNEAKERS WITH WHITE SOLES & LACES
    // -------------------------------------------------------------------------
    fun drawFoot(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        footMirrorX: Float,
        isBackLimb: Boolean,
        alphaInt: Int,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        canvas.save()
        val p = canvas.primaryPath
        p.reset()

        when (orientation) {
            CharacterOrientation.FRONT -> {
                val sideSign = if (footMirrorX < 0f) -1f else 1f
                if (sideSign < 0f) canvas.scale(-1f, 1f)
                p.moveTo(-4.4f * s, -1.6f * s)
                p.lineTo(4.4f * s, -1.6f * s)
                p.cubicTo(5.6f * s, 1.5f * s, 6.6f * s, 4.4f * s, 6.4f * s, 7.8f * s)
                p.quadTo(5.8f * s, 9.8f * s, 0.4f * s, 9.8f * s)
                p.quadTo(-5.2f * s, 9.8f * s, -5.6f * s, 7.8f * s)
                p.cubicTo(-5.8f * s, 4.4f * s, -5.2f * s, 1.5f * s, -4.4f * s, -1.6f * s)
                p.close()

                canvas.fillPathLinear(
                    p, -5.6f * s, 0f, 6.4f * s, 4f * s,
                    intArrayOf(tint(pal.shoeDark, isBackLimb, alphaInt), tint(pal.shoeLight, isBackLimb, alphaInt), tint(pal.shoeMid, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.45f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(-7.0f * s, 7.4f * s, 7.0f * s, 9.2f * s, tint(pal.shoeSole, isBackLimb, alphaInt))
                canvas.fillRectSolid(-7.0f * s, 9.1f * s, 7.0f * s, 10.6f * s, tint(pal.shoeTread, isBackLimb, alphaInt))
                canvas.restore()

                val laceC = tint(0xCCD4CEC6L, isBackLimb, alphaInt)
                val laceW = (0.68f * s).coerceAtLeast(0.55f)
                canvas.drawLine(-2.2f * s, 1.0f * s, 2.2f * s, 1.0f * s, laceC, laceW)
                canvas.drawLine(-2.4f * s, 2.4f * s, 2.4f * s, 2.4f * s, laceC, laceW)
                canvas.drawLine(-2.1f * s, 3.8f * s, 2.1f * s, 3.8f * s, laceC, laceW)
                canvas.strokePath(p, scaleAlpha(0x52362820, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
            }
            CharacterOrientation.BACK -> {
                p.moveTo(-4.6f * s, -1.6f * s)
                p.lineTo(4.6f * s, -1.6f * s)
                p.cubicTo(5.4f * s, 1.8f * s, 5.6f * s, 4.8f * s, 5.4f * s, 7.9f * s)
                p.quadTo(4.8f * s, 9.6f * s, 0f, 9.6f * s)
                p.quadTo(-4.8f * s, 9.6f * s, -5.4f * s, 7.9f * s)
                p.cubicTo(-5.6f * s, 4.8f * s, -5.4f * s, 1.8f * s, -4.6f * s, -1.6f * s)
                p.close()

                canvas.fillPathLinear(
                    p, -5.4f * s, 0f, 5.4f * s, 0f,
                    intArrayOf(tint(pal.shoeDark, isBackLimb, alphaInt), tint(pal.shoeMid, isBackLimb, alphaInt), tint(pal.shoeDark, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.5f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(-6.4f * s, 7.3f * s, 6.4f * s, 9.1f * s, tint(pal.shoeSole, isBackLimb, alphaInt))
                canvas.fillRectSolid(-6.4f * s, 9.0f * s, 6.4f * s, 10.4f * s, tint(pal.shoeTread, isBackLimb, alphaInt))
                canvas.restore()
                canvas.drawLine(0f, -1.0f * s, 0f, 7.2f * s, scaleAlpha(0x482E221B, alphaInt), (0.75f * s).coerceAtLeast(0.6f))
                canvas.strokePath(p, scaleAlpha(0x52362820, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
            }
            else -> {
                val toeReach = when (orientation) {
                    CharacterOrientation.SIDE -> 17.4f * s
                    CharacterOrientation.THREE_QUARTER_FRONT -> 15.6f * s
                    else -> 15.0f * s
                }
                val heelBack = if (orientation == CharacterOrientation.SIDE) -6.6f * s else -5.4f * s
                p.moveTo(-4.4f * s, -1.6f * s)
                p.lineTo(3.4f * s, -1.6f * s)
                p.cubicTo(6.4f * s, 1.4f * s, toeReach * 0.84f, 3.0f * s, toeReach, 5.8f * s)
                p.quadTo(toeReach + 0.6f * s, 9.1f * s, toeReach - 2.2f * s, 9.4f * s)
                p.lineTo(heelBack + 1.0f * s, 9.4f * s)
                p.quadTo(heelBack - 0.6f * s, 8.9f * s, heelBack, 4.2f * s)
                p.close()

                canvas.fillPathLinear(
                    p, heelBack, -1f * s, toeReach, 8f * s,
                    intArrayOf(tint(pal.shoeDark, isBackLimb, alphaInt), tint(pal.shoeLight, isBackLimb, alphaInt), tint(pal.shoeMid, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.52f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(heelBack - 1.5f * s, 7.2f * s, toeReach + 2f * s, 8.9f * s, tint(pal.shoeSole, isBackLimb, alphaInt))
                canvas.fillRectSolid(heelBack - 1.5f * s, 8.8f * s, toeReach + 2f * s, 10.4f * s, tint(pal.shoeTread, isBackLimb, alphaInt))
                canvas.restore()

                val laceC = tint(pal.shoeLace, isBackLimb, alphaInt)
                val laceW = (0.85f * s).coerceAtLeast(0.7f)
                canvas.drawLine(3.6f * s, 1.1f * s, 5.9f * s, 0.4f * s, laceC, laceW)
                canvas.drawLine(5.1f * s, 2.5f * s, 7.5f * s, 1.8f * s, laceC, laceW)
                canvas.drawLine(6.6f * s, 3.9f * s, 8.8f * s, 3.2f * s, laceC, laceW)
                canvas.strokePath(p, scaleAlpha(0x52362820, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
            }
        }
        canvas.restore()
    }

    // -------------------------------------------------------------------------
    // 6. HEAD, EXPRESSIVE FACIAL STRUCTURE & LAYERED SCULPTED 2D HAIR
    // -------------------------------------------------------------------------
    fun drawHead(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        blinkClosed: Boolean,
        facialExpression: FacialExpression,
        alphaInt: Int,
        blueprint: Character2DBlueprint = activeBlueprint
    ) {
        val pal = blueprint.palette
        val face = blueprint.face
        val hair = blueprint.hair
        val frame = Turnaround2DProjection.solve(orientation, blueprint)

        canvas.save()
        canvas.translate(0f, face.headDropY * s)

        val faceShift = frame.faceShiftX * s

        // 1. Base / Back Hair Volume (tapered organic V-nape on BACK / 3/4 BACK / SIDE!)
        val p = canvas.primaryPath
        p.reset()
        when (orientation) {
            CharacterOrientation.SIDE -> {
                p.moveTo(-19.8f * s, -29.5f * s)
                p.cubicTo(-22.8f * s, -48.5f * s, 10.5f * s, -54.8f * s, 16.5f * s, -36.5f * s)
                p.cubicTo(15.0f * s, -24.0f * s, 1.5f * s, -17.5f * s, -5.8f * s, -11.8f * s)
                p.cubicTo(-13.2f * s, -13.5f * s, -19.8f * s, -20.5f * s, -19.8f * s, -29.5f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                p.moveTo(-21.6f * s, -31.0f * s)
                p.cubicTo(-23.6f * s, -51.5f * s, 15.2f * s, -53.8f * s, 16.4f * s, -32.2f * s)
                p.cubicTo(15.6f * s, -20.0f * s, 7.2f * s, -11.5f * s, -5.8f * s, -10.5f * s)
                p.cubicTo(-15.5f * s, -12.5f * s, -21.2f * s, -21.0f * s, -21.6f * s, -31.0f * s)
                p.close()
            }
            CharacterOrientation.BACK -> {
                p.moveTo(-19.0f * s, -31.0f * s)
                p.cubicTo(-20.8f * s, -52.5f * s, 20.8f * s, -52.5f * s, 19.0f * s, -31.0f * s)
                p.cubicTo(17.8f * s, -20.5f * s, 12.2f * s, -12.8f * s, 6.4f * s, -10.2f * s)
                p.quadTo(0f, hair.napeBottomY * s, -6.4f * s, -10.2f * s)
                p.cubicTo(-12.2f * s, -12.8f * s, -17.8f * s, -20.5f * s, -19.0f * s, -31.0f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_FRONT -> {
                p.moveTo(-21.2f * s, -29.5f * s)
                p.cubicTo(-22.8f * s, -51.5f * s, 18.0f * s, -52.2f * s, 17.2f * s, -29.5f * s)
                p.cubicTo(16.8f * s, -22.0f * s, 13.5f * s, -16.8f * s, 9.8f * s, -15.2f * s)
                p.quadTo(0f, -13.5f * s, -11.5f * s, -15.2f * s)
                p.cubicTo(-16.2f * s, -16.8f * s, -20.5f * s, -21.8f * s, -21.2f * s, -29.5f * s)
                p.close()
            }
            else -> {
                p.moveTo(-18.6f * s, -29.5f * s)
                p.cubicTo(-20.2f * s, -51.5f * s, 20.2f * s, -51.5f * s, 18.6f * s, -29.5f * s)
                p.cubicTo(18.0f * s, -22.0f * s, 14.2f * s, -16.8f * s, 10.4f * s, -15.2f * s)
                p.quadTo(0f, -13.5f * s, -10.4f * s, -15.2f * s)
                p.cubicTo(-14.2f * s, -16.8f * s, -18.0f * s, -22.0f * s, -18.6f * s, -29.5f * s)
                p.close()
            }
        }
        canvas.fillPathRadial(
            p, -2f * s, -42f * s, 28f * s,
            intArrayOf(scaleAlpha(pal.hairHighlight, alphaInt), scaleAlpha(pal.hairMid, alphaInt), scaleAlpha(pal.hairDark, alphaInt)),
            floatArrayOf(0f, 0.52f, 1f)
        )

        // 2. Sculpted Natural Ears (closer-tucked silhouette matching sleeker heart-tapered jaw!)
        fun drawSingleEar(ecx: Float, ecy: Float, rx: Float, ry: Float, flipConch: Float) {
            val ep = canvas.detailPath
            ep.reset()
            ep.moveTo(ecx, ecy - ry)
            ep.cubicTo(ecx + rx * 1.15f, ecy - ry * 0.92f, ecx + rx * 1.10f, ecy + ry * 0.30f, ecx + rx * 0.42f, ecy + ry * 0.94f)
            ep.quadTo(ecx, ecy + ry * 1.06f, ecx - rx * 0.48f, ecy + ry * 0.88f)
            ep.cubicTo(ecx - rx * 1.05f, ecy + ry * 0.30f, ecx - rx * 1.08f, ecy - ry * 0.92f, ecx, ecy - ry)
            ep.close()

            canvas.fillPathRadial(
                ep, ecx - flipConch * rx * 0.12f, ecy - ry * 0.25f, max(rx, ry) * 1.25f,
                intArrayOf(scaleAlpha(pal.skinLight, alphaInt), scaleAlpha(pal.skinMid, alphaInt), scaleAlpha(pal.skinShadow, alphaInt)),
                floatArrayOf(0f, 0.58f, 1f)
            )
            canvas.fillOvalRadial(
                ecx - rx * 0.55f + flipConch * rx * 0.14f, ecy - ry * 0.48f,
                ecx + rx * 0.55f + flipConch * rx * 0.14f, ecy + ry * 0.44f,
                ecx + flipConch * rx * 0.14f, ecy - ry * 0.04f, ry * 0.52f,
                intArrayOf(scaleAlpha(0x6E784028, alphaInt), scaleAlpha(0x00784028, alphaInt)),
                floatArrayOf(0f, 1f)
            )
            canvas.strokeArc(
                ecx - rx * 0.58f, ecy - ry * 0.62f, ecx + rx * 0.58f, ecy + ry * 0.48f,
                if (flipConch > 0f) 115f else -65f, 130f,
                scaleAlpha(0x4C6D3922, alphaInt), (0.60f * s).coerceAtLeast(0.48f)
            )
            canvas.strokePath(ep, scaleAlpha(pal.skinEdge, alphaInt), (0.64f * s).coerceAtLeast(0.52f))
        }

        val earY = face.earY * s
        val earRx = face.earRx * s
        val earRy = face.earRy * s
        if (frame.isFront || frame.isFullBack) {
            drawSingleEar(-17.4f * s, earY, earRx, earRy, 1f)
            drawSingleEar(17.4f * s, earY, earRx, earRy, -1f)
        } else if (frame.isThreeQuarterFront) {
            drawSingleEar(-16.9f * s, earY, earRx * 1.15f, earRy * 1.04f, 1f)
            drawSingleEar(14.7f * s, earY - 0.3f * s, earRx * 0.52f, earRy * 0.80f, -1f)
        }

        // 3. Sleek Tapered Heart-Youthful Head Contour (Eliminates lower-cheek bloat!)
        if (!frame.isFullBack) {
            p.reset()
            val cw = face.cheekWidth * s
            val chinY = face.chinY * s
            when (orientation) {
                CharacterOrientation.SIDE -> {
                    // Refined SIDE profile: clean forehead -> subtle brow dip -> neat small button nose -> smooth lips -> tucked chin
                    p.moveTo(-12.0f * s, -28.0f * s)
                    p.cubicTo(-12.6f * s, -45.5f * s, 12.2f * s, -45.8f * s, 13.8f * s, -30.8f * s)
                    p.cubicTo(14.0f * s, -27.2f * s, 13.7f * s, -25.2f * s, 14.2f * s, -23.0f * s)
                    // Neat small youthful sloped button nose (not bulbous!)
                    p.cubicTo(15.6f * s, -21.2f * s, 17.7f * s, -19.8f * s, 17.4f * s, -18.4f * s)
                    p.cubicTo(16.9f * s, -17.3f * s, 15.4f * s, -17.0f * s, 14.9f * s, -16.0f * s)
                    // Smooth philtrum + softly projecting warm lips
                    p.cubicTo(14.9f * s, -14.7f * s, 15.9f * s, -13.7f * s, 14.9f * s, -12.6f * s)
                    p.cubicTo(15.4f * s, -11.6f * s, 14.9f * s, -10.5f * s, 13.9f * s, -9.8f * s)
                    // Clean tucked youthful chin
                    p.cubicTo(13.6f * s, -7.6f * s, 11.4f * s, -6.5f * s, 7.8f * s, -6.5f * s)
                    p.cubicTo(1.6f * s, -6.6f * s, -4.4f * s, -9.2f * s, -8.0f * s, -14.0f * s)
                    p.cubicTo(-11.0f * s, -18.2f * s, -11.8f * s, -22.8f * s, -12.0f * s, -28.0f * s)
                    p.close()
                }
                CharacterOrientation.THREE_QUARTER_BACK -> {
                    p.moveTo(-4.0f * s, -32.0f * s)
                    p.cubicTo(5.8f * s, -41.5f * s, 14.2f * s, -37.5f * s, 14.0f * s, -24.8f * s)
                    p.cubicTo(15.0f * s, -21.5f * s, 15.2f * s, -19.0f * s, 13.8f * s, -17.5f * s)
                    p.cubicTo(13.4f * s, -10.8f * s, 9.4f * s, -6.4f * s, 1.8f * s, -6.0f * s)
                    p.quadTo(-5.8f * s, -7.2f * s, -8.8f * s, -13.8f * s)
                    p.close()
                }
                CharacterOrientation.THREE_QUARTER_FRONT -> {
                    // Tighter heart-tapered 3/4 cheek & chin silhouette (eliminates far-cheek & chin-left blue halo!)
                    p.moveTo(-15.1f * s, -27.2f * s)
                    p.cubicTo(-15.6f * s, -46.2f * s, 14.3f * s, -46.2f * s, 14.3f * s, -28.5f * s)
                    p.cubicTo(14.3f * s, -24.8f * s, 15.0f * s, -20.8f * s, 14.3f * s, -16.4f * s)
                    p.cubicTo(13.4f * s, -11.4f * s, 10.6f * s, -7.4f * s, 6.4f * s, -5.4f * s)
                    p.cubicTo(2.6f * s, -4.3f * s, -1.6f * s, -5.2f * s, -5.9f * s, -7.8f * s)
                    p.cubicTo(-11.4f * s, -11.2f * s, -14.6f * s, -18.4f * s, -15.1f * s, -27.2f * s)
                    p.close()
                }
                else -> {
                    // Sleeker tapered heart-shaped youthful FRONT jaw (eliminates lower-cheek blue halo!)
                    p.moveTo(-cw, -27.5f * s)
                    p.cubicTo(-cw * 1.03f, -46.2f * s, cw * 1.03f, -46.2f * s, cw, -27.5f * s)
                    p.cubicTo(cw * 0.94f, -19.2f * s, cw * 0.70f, -11.4f * s, 6.8f * s, -6.9f * s)
                    p.cubicTo(3.8f * s, -5.2f * s, 1.6f * s, chinY, 0f, chinY)
                    p.cubicTo(-1.6f * s, chinY, -3.8f * s, -5.2f * s, -6.8f * s, -6.9f * s)
                    p.cubicTo(-cw * 0.70f, -11.4f * s, -cw * 0.94f, -19.2f * s, -cw, -27.5f * s)
                    p.close()
                }
            }

            // Soft 3-stop studio facial lighting (warm central light -> smooth cheek falloff -> jaw shadow)
            val gradCx = if (frame.isSide) 7.4f * s else faceShift * 0.65f - 1.0f * s
            val gradCy = -25.8f * s
            canvas.fillPathRadial(
                p, gradCx, gradCy, 25.5f * s,
                intArrayOf(
                    scaleAlpha(pal.skinHighlight, alphaInt),
                    scaleAlpha(pal.skinLight, alphaInt),
                    scaleAlpha(pal.skinMid, alphaInt),
                    scaleAlpha(pal.skinShadow, alphaInt)
                ),
                floatArrayOf(0f, 0.34f, 0.70f, 1f)
            )

            if (!frame.isThreeQuarterBack) {
                canvas.save()
                canvas.clipPath(p)

                // Soft facial plane modeling (cheekbone warmth, lower jaw bounce, hairline cast shadow)
                if (!frame.isSide) {
                    val blushY = -17.2f * s
                    val blushSpan = if (frame.isThreeQuarterFront) 7.4f * s else 9.0f * s
                    // Soft rosy-warm cheek apples
                    canvas.fillOvalRadial(
                        faceShift - blushSpan - 5.2f * s, blushY - 3.6f * s,
                        faceShift - blushSpan + 5.2f * s, blushY + 3.6f * s,
                        faceShift - blushSpan, blushY, 5.2f * s,
                        intArrayOf(scaleAlpha(pal.skinBlush, alphaInt), scaleAlpha(0x00C97056, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    canvas.fillOvalRadial(
                        faceShift + blushSpan - 5.2f * s, blushY - 3.6f * s,
                        faceShift + blushSpan + 5.2f * s, blushY + 3.6f * s,
                        faceShift + blushSpan, blushY, 5.2f * s,
                        intArrayOf(scaleAlpha(pal.skinBlush, alphaInt), scaleAlpha(0x00C97056, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    // Subtle luminous center forehead & chin highlight planes (sculpted 2D feel!)
                    canvas.fillOvalRadial(
                        faceShift - 6.5f * s, -34.5f * s, faceShift + 6.5f * s, -27.5f * s,
                        faceShift, -31.2f * s, 6.5f * s,
                        intArrayOf(scaleAlpha(0x32FFE6CC, alphaInt), scaleAlpha(0x00FFE6CC, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    canvas.fillOvalRadial(
                        faceShift - 4.0f * s, -9.8f * s, faceShift + 4.0f * s, -5.2f * s,
                        faceShift, -7.6f * s, 4.0f * s,
                        intArrayOf(scaleAlpha(0x38FFE4C8, alphaInt), scaleAlpha(0x00FFE4C8, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                } else {
                    // Subtle warm cheek & temple highlight on SIDE profile
                    canvas.fillOvalRadial(
                        4.2f * s, -20.5f * s, 13.0f * s, -13.0f * s,
                        8.8f * s, -17.0f * s, 4.8f * s,
                        intArrayOf(scaleAlpha(pal.skinBlush, alphaInt), scaleAlpha(0x00C97056, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                }

                // Soft hairline ambient cast shadow across upper forehead
                canvas.fillRectLinear(
                    -19f * s, -39f * s, 19f * s, -29.2f * s,
                    0f, -38f * s, 0f, -29.8f * s,
                    intArrayOf(scaleAlpha(0x46764128, alphaInt), scaleAlpha(0x00764128, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                // Soft lower-chin rim shadow grounding chin against neck
                canvas.fillRectLinear(
                    -16f * s, -8.5f * s, 16f * s, -3.2f * s,
                    0f, -8.0f * s, 0f, -3.5f * s,
                    intArrayOf(scaleAlpha(0x00754026, alphaInt), scaleAlpha(0x36754026, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.restore()
            }
            canvas.strokePath(p, scaleAlpha(pal.skinEdge, alphaInt), (0.68f * s).coerceAtLeast(0.55f))
        }

        // 4. Expressive Sculpted Facial Features (Large Warm Chestnut Eyes, Filled Tapered Brows, Soft Nose & Warm Smile)
        if (!frame.isBackFacing) {
            val eyeY = face.eyeY * s
            val browY = face.browY * s
            val noseY = face.noseY * s
            val mouthY = face.mouthY * s
            val lx = frame.nearEyeX * s
            val rx = frame.farEyeX * s

            fun drawExpressiveEye(ex: Float, rxEye: Float, ryEye: Float, gazeOffset: Float, outerDir: Float) {
                // Soft warm orbital socket shadow around eye so eyes feel naturally set in the face!
                canvas.fillOvalRadial(
                    ex - rxEye * 1.45f, eyeY - ryEye * 1.55f,
                    ex + rxEye * 1.45f, eyeY + ryEye * 1.45f,
                    ex, eyeY - ryEye * 0.08f, rxEye * 1.45f,
                    intArrayOf(scaleAlpha(0x28854B30, alphaInt), scaleAlpha(0x00854B30, alphaInt)),
                    floatArrayOf(0f, 1f)
                )

                if (blinkClosed) {
                    canvas.strokeArc(
                        ex - rxEye, eyeY - ryEye * 0.50f, ex + rxEye, eyeY + ryEye * 1.15f,
                        12f, 156f, scaleAlpha(pal.lashColor, alphaInt), (1.42f * s).coerceAtLeast(1.05f)
                    )
                    return
                }

                // Calm friendly almond eye aperture (higher upper arch, gentler flatter lower lid)
                val ep = canvas.detailPath
                ep.reset()
                ep.moveTo(ex - rxEye, eyeY + ryEye * 0.22f)
                ep.cubicTo(
                    ex - rxEye * 0.62f, eyeY - ryEye * 1.24f,
                    ex + rxEye * 0.62f, eyeY - ryEye * 1.24f,
                    ex + rxEye, eyeY + ryEye * 0.16f
                )
                ep.cubicTo(
                    ex + rxEye * 0.62f, eyeY + ryEye * 1.08f,
                    ex - rxEye * 0.62f, eyeY + ryEye * 1.08f,
                    ex - rxEye, eyeY + ryEye * 0.22f
                )
                ep.close()

                // Clean warm shaded sclera so the amber-chestnut iris pops warmly!
                canvas.fillPathRadial(
                    ep, ex, eyeY + ryEye * 0.10f, rxEye * 1.22f,
                    intArrayOf(scaleAlpha(pal.scleraLight, alphaInt), scaleAlpha(pal.scleraShade, alphaInt)),
                    floatArrayOf(0.54f, 1f)
                )

                canvas.save()
                canvas.clipPath(ep)

                // Soft upper eyelid cast shadow across top of sclera
                canvas.fillRectLinear(
                    ex - rxEye * 1.1f, eyeY - ryEye * 1.3f, ex + rxEye * 1.1f, eyeY + ryEye * 0.02f,
                    ex, eyeY - ryEye * 1.2f, ex, eyeY - ryEye * 0.04f,
                    intArrayOf(scaleAlpha(0x4E6E5A50, alphaInt), scaleAlpha(0x006E5A50, alphaInt)),
                    floatArrayOf(0f, 1f)
                )

                // Luminous warm amber-chestnut iris sized so clean sclera triangles show on both corners!
                val irisX = ex + gazeOffset
                val irisY = eyeY + ryEye * 0.04f
                val irisR = min(rxEye * 0.70f, ryEye * face.irisRadiusRatio)
                canvas.fillCircleRadial(
                    irisX, irisY, irisR,
                    irisX, irisY + irisR * 0.24f, irisR * 1.06f,
                    intArrayOf(
                        scaleAlpha(pal.irisGlow, alphaInt),
                        scaleAlpha(pal.irisMid, alphaInt),
                        scaleAlpha(pal.irisLimbal, alphaInt)
                    ),
                    floatArrayOf(0f, 0.64f, 1f)
                )
                // Soft upper iris shadow under eyelashes
                canvas.fillOvalRadial(
                    irisX - irisR, irisY - irisR * 1.1f, irisX + irisR, irisY + irisR * 0.10f,
                    irisX, irisY - irisR * 0.68f, irisR * 0.92f,
                    intArrayOf(scaleAlpha(0x5E1A0D08, alphaInt), scaleAlpha(0x001A0D08, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                // Deep pupil
                canvas.fillCircleSolid(irisX, irisY - irisR * 0.02f, irisR * face.pupilRadiusRatio, scaleAlpha(pal.pupilColor, alphaInt))
                // Crisp warm dual studio specular catchlights
                canvas.fillCircleSolid(
                    irisX - irisR * 0.30f, irisY - irisR * 0.28f,
                    (irisR * 0.24f).coerceAtLeast(0.60f),
                    scaleAlpha(0xF2FFFFFF, alphaInt)
                )
                canvas.fillCircleSolid(
                    irisX + irisR * 0.26f, irisY + irisR * 0.25f,
                    (irisR * 0.10f).coerceAtLeast(0.32f),
                    scaleAlpha(0x6CFFE8D4, alphaInt)
                )
                canvas.restore()

                // Sleek, refined warm-brown tapered upper lash line (not heavy cartoon black!)
                val lashP = canvas.detailPath
                lashP.reset()
                val innerX = ex - outerDir * rxEye * 1.00f
                val outerX = ex + outerDir * rxEye * 1.05f
                val thickOuter = 0.96f * s
                val thickMid = 0.78f * s
                lashP.moveTo(innerX, eyeY + ryEye * 0.22f)
                lashP.cubicTo(
                    ex - outerDir * rxEye * 0.58f, eyeY - ryEye * 1.32f - thickMid * 0.45f,
                    ex + outerDir * rxEye * 0.58f, eyeY - ryEye * 1.32f - thickOuter * 0.52f,
                    outerX, eyeY + ryEye * 0.08f
                )
                lashP.cubicTo(
                    ex + outerDir * rxEye * 0.58f, eyeY - ryEye * 1.12f,
                    ex - outerDir * rxEye * 0.58f, eyeY - ryEye * 1.12f,
                    innerX, eyeY + ryEye * 0.22f
                )
                lashP.close()
                canvas.fillPathSolid(lashP, scaleAlpha(pal.lashColor, alphaInt))

                // Whisper-soft lower-lid rim & delicate upper eyelid crease fold
                canvas.strokeArc(
                    ex - rxEye * 0.86f, eyeY - ryEye * 0.70f, ex + rxEye * 0.86f, eyeY + ryEye * 1.04f,
                    22f, 136f, scaleAlpha(0x3678442C, alphaInt), (0.58f * s).coerceAtLeast(0.46f)
                )
                canvas.strokeArc(
                    ex - rxEye * 0.84f, eyeY - ryEye * 1.88f, ex + rxEye * 0.84f, eyeY + ryEye * 0.22f,
                    204f, 132f, scaleAlpha(0x527A452C, alphaInt), (0.60f * s).coerceAtLeast(0.48f)
                )
            }

            if (frame.isSide) {
                drawExpressiveEye(lx, face.eyeRx * frame.nearEyeScaleX * s, face.eyeRy * 0.94f * s, frame.eyeGazeShiftX * s, -1f)
            } else {
                drawExpressiveEye(lx, face.eyeRx * frame.nearEyeScaleX * s, face.eyeRy * s, frame.eyeGazeShiftX * s, -1f)
                drawExpressiveEye(rx, face.eyeRx * frame.farEyeScaleX * s, face.eyeRy * s, frame.eyeGazeShiftX * 1.12f * s, 1f)
            }

            // Filled Organic Tapered Eyebrows (thicker medial inner bridge tapering cleanly to outer temple!)
            val browTilt = when (facialExpression) {
                FacialExpression.ANGRY -> 1.55f * s
                FacialExpression.SAD -> -1.25f * s
                else -> 0f
            }
            fun drawTaperedBrow(bx: Float, innerW: Float, outerW: Float, outerDir: Float) {
                val hMedial = face.browThickness * 0.62f * s
                val hPeak = face.browThickness * 0.56f * s
                val arch = face.browArchHeight * s
                val innerX = bx - outerDir * innerW
                val outerX = bx + outerDir * outerW
                val peakX = bx + outerDir * (outerW * 0.16f)
                val bp = canvas.detailPath
                bp.reset()
                bp.moveTo(innerX, browY + 0.35f * s + browTilt * 0.65f - hMedial)
                bp.quadTo(peakX, browY - arch - hPeak, outerX, browY + 0.70f * s - browTilt * 0.35f)
                bp.quadTo(peakX, browY - arch + hPeak * 0.85f, innerX, browY + 0.35f * s + browTilt * 0.65f + hMedial)
                bp.close()
                canvas.fillPathSolid(bp, scaleAlpha(pal.browColor, alphaInt))
            }

            if (frame.isSide) {
                drawTaperedBrow(lx + 0.4f * s, 2.8f * s, 3.2f * s, -1f)
            } else {
                val farW = frame.farEyeScaleX
                drawTaperedBrow(lx, 3.85f * s, 4.75f * s, -1f)
                drawTaperedBrow(rx, 3.85f * s * farW, 4.75f * s * farW, 1f)
            }

            // Sculpted 2D Illustrated Button Nose (soft bridge shadow + luminous tip glow + delicate nostril dimples)
            val nx = frame.noseX * s
            if (!frame.isSide) {
                val nw = face.noseWidth * s
                // Subtle lateral nasal bridge plane shadow on right side of nose
                canvas.fillOvalRadial(
                    nx - nw * 0.25f, eyeY + 1.0f * s, nx + nw * 1.15f, noseY + 0.8f * s,
                    nx + nw * 0.45f, (eyeY + noseY) * 0.52f, nw * 1.35f,
                    intArrayOf(scaleAlpha(0x3082492E, alphaInt), scaleAlpha(0x0082492E, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                // Soft warm nasal bridge & rounded tip highlight
                canvas.fillOvalRadial(
                    nx - nw * 0.92f, noseY - 3.6f * s, nx + nw * 0.88f, noseY + 0.9f * s,
                    nx - nw * 0.08f, noseY - 1.1f * s, nw * 1.05f,
                    intArrayOf(scaleAlpha(0x74FFE7D0, alphaInt), scaleAlpha(0x00FFE7D0, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                // Soft warm shadow underneath rounded nose tip
                canvas.fillOvalRadial(
                    nx - nw * 1.22f, noseY - 0.1f * s, nx + nw * 1.22f, noseY + 2.3f * s,
                    nx, noseY + 1.0f * s, nw * 1.25f,
                    intArrayOf(scaleAlpha(0x5A854B30, alphaInt), scaleAlpha(0x00854B30, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                // Subtle delicate nostril wing shadows (soft, zero harsh cartoon U-wire!)
                canvas.fillOvalSolid(
                    nx - nw * 0.84f, noseY + 0.15f * s, nx - nw * 0.30f, noseY + 0.95f * s,
                    scaleAlpha(0x52753E26, alphaInt)
                )
                canvas.fillOvalSolid(
                    nx + nw * 0.30f, noseY + 0.15f * s, nx + nw * 0.84f, noseY + 0.95f * s,
                    scaleAlpha(0x52753E26, alphaInt)
                )
                val np = canvas.detailPath
                np.reset()
                np.moveTo(nx - nw * 0.95f, noseY + 0.15f * s)
                np.quadTo(nx, noseY + 1.32f * s, nx + nw * 0.95f, noseY + 0.15f * s)
                canvas.strokePath(np, scaleAlpha(0x3E7A4228, alphaInt), (0.72f * s).coerceAtLeast(0.56f))
            } else {
                // Side-profile soft nose tip highlight & delicate nostril crease
                canvas.fillOvalRadial(
                    13.2f * s, noseY - 2.0f * s, 17.2f * s, noseY + 0.4f * s,
                    15.4f * s, noseY - 0.9f * s, 2.0f * s,
                    intArrayOf(scaleAlpha(0x5EFFE6CE, alphaInt), scaleAlpha(0x00FFE6CE, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.strokeArc(
                    12.6f * s, noseY - 0.6f * s, 15.2f * s, noseY + 1.2f * s,
                    15f, 150f, scaleAlpha(0x647A442A, alphaInt), (0.72f * s).coerceAtLeast(0.56f)
                )
            }

            // Gentle Warm Youthful Smile (delicate crease + soft corner dimples + lower-lip fullness highlight!)
            val mx = frame.mouthX * s
            val lipLineC = scaleAlpha(pal.lipLine, alphaInt)
            when (facialExpression) {
                FacialExpression.SHOCKED, FacialExpression.TALKING -> {
                    canvas.fillOvalSolid(mx - 2.5f * s, mouthY - 1.5f * s, mx + 2.5f * s, mouthY + 2.0f * s, scaleAlpha(0xD27A3730, alphaInt))
                    canvas.strokeOval(mx - 2.5f * s, mouthY - 1.5f * s, mx + 2.5f * s, mouthY + 2.0f * s, lipLineC, (0.95f * s).coerceAtLeast(0.75f))
                }
                FacialExpression.HAPPY -> {
                    canvas.strokeArc(mx - 4.8f * s, mouthY - 2.4f * s, mx + 4.8f * s, mouthY + 2.2f * s, 14f, 152f, lipLineC, (1.18f * s).coerceAtLeast(0.92f))
                }
                FacialExpression.ANGRY, FacialExpression.SAD -> {
                    canvas.strokeArc(mx - 3.8f * s, mouthY - 0.4f * s, mx + 3.8f * s, mouthY + 2.6f * s, 200f, 140f, lipLineC, (1.12f * s).coerceAtLeast(0.88f))
                }
                else -> {
                    val mHalf = face.mouthHalfWidth * frame.mouthScaleX * s
                    // Soft warm lip tone wash
                    canvas.fillOvalRadial(
                        mx - mHalf * 0.92f, mouthY - 1.0f * s, mx + mHalf * 0.92f, mouthY + 2.0f * s,
                        mx, mouthY + 0.45f * s, mHalf,
                        intArrayOf(scaleAlpha(pal.lipFill, alphaInt), scaleAlpha(0x00B86B56, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    // Soft lower-lip pillow highlight
                    canvas.fillOvalRadial(
                        mx - mHalf * 0.62f, mouthY + 0.55f * s, mx + mHalf * 0.62f, mouthY + 2.15f * s,
                        mx, mouthY + 1.35f * s, mHalf * 0.65f,
                        intArrayOf(scaleAlpha(pal.lipLowerGlow, alphaInt), scaleAlpha(0x00F0C2A0, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    // Delicate gentle smile crease
                    val mp = canvas.detailPath
                    mp.reset()
                    mp.moveTo(mx - mHalf, mouthY - 0.25f * s)
                    mp.quadTo(mx, mouthY + face.smileDepth * s, mx + mHalf, mouthY - 0.25f * s)
                    canvas.strokePath(mp, lipLineC, (0.96f * s).coerceAtLeast(0.78f))
                    // Tiny soft mouth-corner dimple shadows (gives genuine youthful smile charm!)
                    if (!frame.isSide) {
                        canvas.fillCircleSolid(mx - mHalf, mouthY - 0.25f * s, (0.58f * s).coerceAtLeast(0.45f), scaleAlpha(0x5A7E442E, alphaInt))
                        canvas.fillCircleSolid(mx + mHalf, mouthY - 0.25f * s, (0.58f * s).coerceAtLeast(0.45f), scaleAlpha(0x5A7E442E, alphaInt))
                    }
                    // Soft subtle under-lip chin shadow
                    canvas.fillOvalRadial(
                        mx - mHalf * 0.55f, mouthY + 1.85f * s, mx + mHalf * 0.55f, mouthY + 3.05f * s,
                        mx, mouthY + 2.45f * s, mHalf * 0.58f,
                        intArrayOf(scaleAlpha(0x4A7E482E, alphaInt), scaleAlpha(0x007E482E, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                }
            }
        }

        // 5. Rich Sculpted Multi-Lock Midnight-Navy Hair Crown (Feathered Bangs + Organic Downward Waves + Tapered V-Nape!)
        p.reset()
        when (orientation) {
            CharacterOrientation.FRONT -> {
                // Sculpted asymmetric side-part crown + smooth diagonal sweeping bangs (matching Row 1 FRONT!)
                p.moveTo(-17.4f * s, -22.8f * s)
                p.lineTo(-18.8f * s, -29.0f * s)
                p.cubicTo(-20.4f * s, -38.4f * s, -17.8f * s, -46.4f * s, -11.4f * s, -48.6f * s)
                p.cubicTo(-9.6f * s, -49.6f * s, -8.4f * s, -51.4f * s, -4.8f * s, -52.8f * s)
                p.cubicTo(1.4f * s, -54.4f * s, 11.2f * s, -52.8f * s, 16.6f * s, -45.8f * s)
                p.cubicTo(20.0f * s, -40.8f * s, 19.8f * s, -32.2f * s, 18.8f * s, -29.0f * s)
                p.lineTo(17.4f * s, -22.8f * s)
                p.lineTo(15.8f * s, -25.6f * s)
                // Smooth sweeping diagonal bangs with subtle natural feathering (zero cartoon zig-zags!)
                p.cubicTo(14.8f * s, -30.0f * s, 12.2f * s, -32.6f * s, 9.2f * s, -32.8f * s)
                p.quadTo(6.6f * s, -33.2f * s, 4.8f * s, -34.2f * s)
                p.quadTo(2.4f * s, -34.0f * s, -0.4f * s, -35.6f * s)
                p.quadTo(-3.4f * s, -35.8f * s, -6.2f * s, -37.2f * s)
                p.quadTo(-8.4f * s, -38.2f * s, -10.2f * s, -38.2f * s)
                p.cubicTo(-13.4f * s, -35.2f * s, -15.2f * s, -30.2f * s, -15.8f * s, -25.6f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_FRONT -> {
                // Full rounded back-left volume + sculpted top wave + smooth diagonal sweeping bangs!
                p.moveTo(-20.4f * s, -24.2f * s)
                p.cubicTo(-23.2f * s, -38.8f * s, -18.0f * s, -48.8f * s, -9.2f * s, -49.8f * s)
                p.cubicTo(-3.4f * s, -53.8f * s, 10.6f * s, -53.0f * s, 15.8f * s, -44.6f * s)
                p.cubicTo(18.2f * s, -39.8f * s, 17.6f * s, -33.0f * s, 16.0f * s, -28.4f * s)
                // Smooth diagonal bangs gliding cleanly across 3/4 forehead
                p.cubicTo(14.0f * s, -31.8f * s, 11.4f * s, -33.4f * s, 8.2f * s, -33.8f * s)
                p.quadTo(5.6f * s, -34.2f * s, 3.6f * s, -35.2f * s)
                p.quadTo(0.8f * s, -35.4f * s, -2.6f * s, -36.8f * s)
                p.cubicTo(-6.8f * s, -35.6f * s, -10.2f * s, -32.2f * s, -12.4f * s, -26.8f * s)
                p.lineTo(-13.2f * s, -22.2f * s)
                p.lineTo(-15.4f * s, -24.4f * s)
                p.quadTo(-17.8f * s, -25.2f * s, -20.4f * s, -24.2f * s)
                p.close()
            }
            CharacterOrientation.SIDE -> {
                // Iconic 3-wave sculpted crown + crisp sideburn + sharp tapered nape behind ear!
                p.moveTo(-20.0f * s, -29.2f * s)
                p.cubicTo(-23.0f * s, -43.5f * s, -15.8f * s, -51.8f * s, -6.6f * s, -52.0f * s)
                p.quadTo(-2.4f * s, -53.8f * s, 1.8f * s, -51.8f * s)
                p.quadTo(6.8f * s, -53.5f * s, 10.8f * s, -50.0f * s)
                p.cubicTo(14.8f * s, -47.4f * s, 17.4f * s, -42.4f * s, 16.8f * s, -37.0f * s)
                p.quadTo(17.0f * s, -34.0f * s, 14.4f * s, -32.6f * s)
                p.cubicTo(10.6f * s, -35.2f * s, 5.2f * s, -34.0f * s, 1.4f * s, -28.6f * s)
                p.lineTo(0.2f * s, -22.5f * s)
                p.lineTo(-2.8f * s, -23.4f * s)
                // Crisp tapered V-nape tucked cleanly behind ear!
                p.cubicTo(-5.8f * s, -20.5f * s, -6.4f * s, -15.4f * s, -5.8f * s, -11.4f * s)
                p.cubicTo(-13.4f * s, -13.5f * s, -20.0f * s, -20.5f * s, -20.0f * s, -29.2f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                // Full shifted back-left hair crown + clean tapered V-nape!
                p.moveTo(-21.4f * s, -30.5f * s)
                p.cubicTo(-23.6f * s, -47.5f * s, -12.0f * s, -53.6f * s, -2.4f * s, -52.6f * s)
                p.quadTo(2.4f * s, -54.0f * s, 7.2f * s, -51.6f * s)
                p.cubicTo(12.2f * s, -49.5f * s, 16.0f * s, -44.2f * s, 16.2f * s, -33.5f * s)
                p.cubicTo(13.0f * s, -35.0f * s, 8.6f * s, -32.0f * s, 5.8f * s, -24.2f * s)
                p.cubicTo(4.0f * s, -17.5f * s, 1.0f * s, -12.0f * s, -5.8f * s, -10.5f * s)
                p.cubicTo(-15.4f * s, -12.6f * s, -21.2f * s, -21.5f * s, -21.4f * s, -30.5f * s)
                p.close()
            }
            CharacterOrientation.BACK -> {
                // Organic sculpted back crown tapering cleanly into narrow V-nape (softer upper-outer shoulders!)
                p.moveTo(-18.8f * s, -31.0f * s)
                p.cubicTo(-20.4f * s, -47.8f * s, -11.4f * s, -53.2f * s, -4.0f * s, -52.6f * s)
                p.quadTo(0f, -54.2f * s, 4.0f * s, -52.6f * s)
                p.cubicTo(11.4f * s, -53.2f * s, 20.4f * s, -47.8f * s, 18.8f * s, -31.0f * s)
                p.cubicTo(17.8f * s, -20.5f * s, 12.2f * s, -12.8f * s, 6.4f * s, -10.2f * s)
                p.quadTo(3.2f * s, -9.2f * s, 0f, hair.napeBottomY * s)
                p.quadTo(-3.2f * s, -9.2f * s, -6.4f * s, -10.2f * s)
                p.cubicTo(-12.2f * s, -12.8f * s, -17.8f * s, -20.5f * s, -18.8f * s, -31.0f * s)
                p.close()
            }
        }

        // Deep soft-matte studio hair volume gradient
        canvas.fillPathRadial(
            p, 1.0f * s, -44.2f * s, 28.5f * s,
            intArrayOf(
                scaleAlpha(pal.hairHighlight, alphaInt),
                scaleAlpha(pal.hairMid, alphaInt),
                scaleAlpha(pal.hairDark, alphaInt)
            ),
            floatArrayOf(0f, 0.50f, 1f)
        )

        // Organic Soft Layered Hair Waves (Subtle matte sculpted clumps — ZERO turban stripes or spoke lines!)
        canvas.save()
        canvas.clipPath(p)
        val sheenSoft = withAlpha(pal.hairSheen, 0x26, alphaInt)
        val sheenSubtle = withAlpha(pal.hairSheen, 0x18, alphaInt)
        val grooveC = scaleAlpha(pal.hairGroove, alphaInt)
        val sw = (1.00f * s).coerceAtLeast(0.75f)
        val sp = canvas.detailPath

        if (frame.isBackFacing) {
            // Soft curved organic hair locks sweeping naturally from top crown down to tapered nape!
            val wx = if (frame.isThreeQuarterBack) -3.0f * s else 0f
            // Soft matte upper-crown halo sheen
            canvas.fillOvalRadial(
                wx - 14.0f * s, -51.0f * s, wx + 14.0f * s, -36.0f * s,
                wx, -44.5f * s, 14.0f * s,
                intArrayOf(sheenSoft, withAlpha(pal.hairSheen, 0x00, alphaInt)),
                floatArrayOf(0f, 1f)
            )
            // Organic S-curved lock clumps (natural flowing wave, NOT straight spokes!)
            for (i in -3..3) {
                val spread = i * 4.5f * s
                val curveBias = if (i < 0) -2.2f * s else 2.2f * s
                sp.reset()
                sp.moveTo(wx + i * 1.1f * s, -50.0f * s)
                sp.cubicTo(
                    wx + spread * 0.95f + curveBias, -40.0f * s,
                    wx + spread * 1.15f, -26.0f * s,
                    wx + spread * 0.48f, -10.0f * s
                )
                canvas.strokePath(sp, grooveC, sw * 0.65f)
            }
            // Subtle glossy curved wave ribbons on left & right crown flanks
            for (side in floatArrayOf(-1f, 1f)) {
                sp.reset()
                sp.moveTo(wx + side * 2.0f * s, -49.0f * s)
                sp.cubicTo(wx + side * 12.0f * s, -44.0f * s, wx + side * 15.0f * s, -28.0f * s, wx + side * 7.5f * s, -12.5f * s)
                sp.cubicTo(wx + side * 11.5f * s, -27.5f * s, wx + side * 8.8f * s, -42.0f * s, wx + side * 1.0f * s, -47.5f * s)
                sp.close()
                canvas.fillPathSolid(sp, sheenSubtle)
            }
        } else if (frame.isSide) {
            // Natural downward-sweeping wavy locks curving from top crown DOWN behind the ear (ZERO horizontal stripes!)
            canvas.fillOvalRadial(
                -14.0f * s, -52.0f * s, 14.0f * s, -36.0f * s,
                -1.0f * s, -44.5f * s, 14.5f * s,
                intArrayOf(sheenSoft, withAlpha(pal.hairSheen, 0x00, alphaInt)),
                floatArrayOf(0f, 1f)
            )
            // Sculpted S-curved locks flowing from top crown diagonally down-back to nape
            val lockStarts = floatArrayOf(11.5f, 5.5f, -1.5f, -8.5f, -14.5f)
            val lockEnds = floatArrayOf(-1.5f, -6.5f, -11.5f, -15.5f, -17.5f)
            for (k in lockStarts.indices) {
                val sx0 = lockStarts[k] * s
                val ex0 = lockEnds[k] * s
                sp.reset()
                sp.moveTo(sx0, -50.0f * s + abs(k - 1) * 1.8f * s)
                sp.cubicTo(
                    sx0 - 5.5f * s, -40.0f * s,
                    ex0 - 2.0f * s, -28.0f * s,
                    ex0, -12.0f * s
                )
                canvas.strokePath(sp, grooveC, sw * 0.72f)
            }
            // Soft sweeping highlight ribbon over upper front wave
            sp.reset()
            sp.moveTo(12.5f * s, -45.5f * s)
            sp.cubicTo(4.0f * s, -51.0f * s, -6.0f * s, -48.5f * s, -14.0f * s, -37.5f * s)
            sp.cubicTo(-6.5f * s, -45.5f * s, 3.5f * s, -47.8f * s, 11.8f * s, -43.0f * s)
            sp.close()
            canvas.fillPathSolid(sp, sheenSoft)
        } else {
            // FRONT & 3/4 FRONT: Soft matte natural side-part wave with feathered directional locks!
            val partX = if (frame.isThreeQuarterFront) -9.5f * s else hair.partOffsetX * s
            canvas.fillOvalRadial(
                partX - 4.0f * s, -52.5f * s, 18.0f * s, -36.5f * s,
                2.5f * s, -45.0f * s, 15.0f * s,
                intArrayOf(sheenSoft, withAlpha(pal.hairSheen, 0x00, alphaInt)),
                floatArrayOf(0f, 1f)
            )
            // Soft curved lock ribbon sweeping across crown from side part
            sp.reset()
            sp.moveTo(partX + 1.5f * s, -42.5f * s)
            sp.cubicTo(-1.5f * s, -49.8f * s, 9.2f * s, -50.2f * s, 16.0f * s, -40.5f * s)
            sp.cubicTo(9.2f * s, -46.8f * s, -0.8f * s, -46.2f * s, partX + 1.0f * s, -40.2f * s)
            sp.close()
            canvas.fillPathSolid(sp, sheenSoft)

            // Crisp natural side-part crease & flowing lock grooves
            sp.reset()
            sp.moveTo(partX - 0.6f * s, -37.2f * s)
            sp.quadTo(partX + 1.4f * s, -43.2f * s, partX + 3.4f * s, -48.4f * s)
            canvas.strokePath(sp, grooveC, sw * 1.10f)

            sp.reset()
            sp.moveTo(partX + 1.6f * s, -44.2f * s)
            sp.quadTo(2.6f * s, -50.2f * s, 16.0f * s, -42.2f * s)
            canvas.strokePath(sp, grooveC, sw * 0.72f)

            sp.reset()
            sp.moveTo(partX + 1.4f * s, -39.5f * s)
            sp.quadTo(3.4f * s, -43.4f * s, 15.2f * s, -35.8f * s)
            canvas.strokePath(sp, grooveC, sw * 0.65f)
        }
        canvas.restore()

        canvas.strokePath(p, scaleAlpha(0x5E0B0E18, alphaInt), (0.74f * s).coerceAtLeast(0.60f))

        // Side & 3/4 Back Ear cleanly layered over hair/jawline junction
        if (frame.isSide) {
            drawSingleEar(-3.1f * s, earY, earRx * 1.20f, earRy * 1.05f, 1f)
        } else if (frame.isThreeQuarterBack) {
            drawSingleEar(5.6f * s, earY, earRx * 1.10f, earRy * 1.02f, 1f)
        }

        canvas.restore()
    }
}
