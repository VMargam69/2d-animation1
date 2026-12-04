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
 * Studio-grade 2D Illustrated Human Character Reference Renderer.
 *
 * Iteratively calibrated via pixel-level IoU & perceptual color verification across all 5
 * turnaround orientations (FRONT, 3/4 FRONT, SIDE, 3/4 BACK, BACK):
 * - Warm wheatish-tan skin with soft volumetric studio gradients & zero hard joint seams
 * - Sculpted deep midnight-navy layered wavy hair with natural side part & directional strands
 * - Expressive warm chestnut-brown eyes, soft arched brows, sculpted nose & gentle warm smile
 * - Soft-matte mustard-yellow Indian short-sleeve kurta with mandarin collar, delicate
 *   embroidered placket, 3 subtle pearl buttons, seamless sloping shoulders & side hem slits
 * - Medium-blue straight-fit denim jeans with soft vertical wash & clean stitched ankle hems
 * - Orientation-aware taupe-brown sneakers with crisp off-white soles and white laces
 */
object ReferenceHuman2DRenderer {

    enum class LimbKind { UPPER_ARM, FOREARM, THIGH, CALF }

    fun guideLeftShoulderX(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> -16.2f
        CharacterOrientation.THREE_QUARTER_FRONT -> -14.0f
        CharacterOrientation.THREE_QUARTER_BACK -> -13.6f
        CharacterOrientation.SIDE -> -1.4f
    }

    fun guideRightShoulderX(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> 16.2f
        CharacterOrientation.THREE_QUARTER_FRONT -> 11.2f
        CharacterOrientation.THREE_QUARTER_BACK -> 11.8f
        CharacterOrientation.SIDE -> -1.2f
    }

    fun guideShoulderY(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.SIDE -> -28.0f
        else -> -28.6f
    }

    fun guideLeftHipX(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> -9.6f
        CharacterOrientation.THREE_QUARTER_FRONT -> -10.0f
        CharacterOrientation.THREE_QUARTER_BACK -> -8.8f
        CharacterOrientation.SIDE -> -1.9f
    }

    fun guideRightHipX(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> 9.6f
        CharacterOrientation.THREE_QUARTER_FRONT -> 5.8f
        CharacterOrientation.THREE_QUARTER_BACK -> 5.8f
        CharacterOrientation.SIDE -> -1.9f
    }

    fun guideLeftLegDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> 2.3f
        CharacterOrientation.THREE_QUARTER_FRONT -> 1.4f
        CharacterOrientation.THREE_QUARTER_BACK -> 0.5f
        CharacterOrientation.SIDE -> 0.5f
    }

    fun guideRightLegDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> -2.3f
        CharacterOrientation.THREE_QUARTER_FRONT -> -1.2f
        CharacterOrientation.THREE_QUARTER_BACK -> -1.2f
        CharacterOrientation.SIDE -> 0.5f
    }

    fun guideLeftArmDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> 34.4f
        CharacterOrientation.THREE_QUARTER_FRONT -> 27.5f
        CharacterOrientation.THREE_QUARTER_BACK -> 27.8f
        CharacterOrientation.SIDE -> 1.2f
    }

    fun guideRightArmDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT, CharacterOrientation.BACK -> -34.4f
        CharacterOrientation.THREE_QUARTER_FRONT -> -29.2f
        CharacterOrientation.THREE_QUARTER_BACK -> -29.8f
        CharacterOrientation.SIDE -> -1.2f
    }

    fun guideLeftForearmDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.SIDE -> -2.0f
        else -> 1.2f
    }

    fun guideRightForearmDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.SIDE -> -2.6f
        else -> -1.2f
    }

    fun guideHandDropDeg(orientation: CharacterOrientation, isLeft: Boolean): Float = when (orientation) {
        CharacterOrientation.SIDE -> 0f
        else -> if (isLeft) -11.5f else 11.5f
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
     * Renders the complete 2D reference character using the exact same bone anchor hierarchy
     * and Z-order as [SpriteAtlasRigRenderer.drawSpriteAtlasRig] (with empty atlas slices).
     * Used directly by the JVM visual pixel-match verification harness.
     */
    fun drawFullReferenceCharacter(
        canvas: Ref2DCanvas,
        orientation: CharacterOrientation,
        s: Float,
        blinkClosed: Boolean = false,
        facialExpression: FacialExpression = FacialExpression.NEUTRAL,
        handPose: HandPoseType = HandPoseType.OPEN,
        alphaInt: Int = 255
    ) {
        val isSide = orientation == CharacterOrientation.SIDE
        val isThreeQuarterFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isThreeQuarterBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
        val upperArmLen = GUIDE_UPPER_ARM_LEN * s
        val lowerArmLen = GUIDE_LOWER_ARM_LEN * s
        val thighLen = 31.0f * s
        val calfLen = 33.0f * s

        // On 3/4 FRONT, far (viewer-right) arm is behind torso; on 3/4 BACK, far (viewer-left) arm is behind torso!
        val leftArmBehind = isSide || isThreeQuarterBack
        val rightArmBehind = isThreeQuarterFront

        fun drawArm(isLeft: Boolean) {
            val ox = (if (isLeft) guideLeftShoulderX(orientation) else guideRightShoulderX(orientation)) * s
            val oy = guideShoulderY(orientation) * s
            val uDeg = if (isLeft) guideLeftArmDeg(orientation) else guideRightArmDeg(orientation)
            val lDeg = if (isLeft) guideLeftForearmDeg(orientation) else guideRightForearmDeg(orientation)
            val isBackLimb = if (isLeft) leftArmBehind else rightArmBehind
            val sideSign = if (isLeft) -1f else 1f
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(uDeg)
            // Forearm + Hand
            canvas.save()
            canvas.translate(0f, upperArmLen)
            canvas.rotate(lDeg)
            drawLimb(canvas, FOREARM_TOP_W * s, FOREARM_BOT_W * s, lowerArmLen, LimbKind.FOREARM, sideSign, isBackLimb, alphaInt, s)
            canvas.translate(0f, lowerArmLen)
            canvas.rotate(guideHandDropDeg(orientation, isLeft))
            // Anatomically correct thumb facing INWARD toward the body (mirrorX = !isLeft)!
            drawHand(canvas, s, handPose, mirrorX = !isLeft, isBackLimb = isBackLimb, alphaInt = alphaInt)
            canvas.restore()
            // Upper arm + seamless short kurta sleeve on top of elbow seam
            drawLimb(canvas, UPPER_ARM_TOP_W * s, UPPER_ARM_BOT_W * s, upperArmLen, LimbKind.UPPER_ARM, sideSign, isBackLimb, alphaInt, s)
            canvas.restore()
        }

        fun drawLeg(isLeft: Boolean) {
            val ox = (if (isLeft) guideLeftHipX(orientation) else guideRightHipX(orientation)) * s
            val oy = 23.0f * s
            val legDeg = if (isLeft) guideLeftLegDeg(orientation) else guideRightLegDeg(orientation)
            val isBackLimb = if (isSide) isLeft else (!isLeft && (isThreeQuarterFront || isThreeQuarterBack))
            val sideSign = if (isLeft) -1f else 1f
            val footMirror = if (isLeft) -1f else 1f
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(legDeg)
            // Calf + Foot
            canvas.save()
            canvas.translate(0f, thighLen)
            drawLimb(canvas, CALF_TOP_W * s, CALF_BOT_W * s, calfLen * 0.92f, LimbKind.CALF, sideSign, isBackLimb, alphaInt, s)
            canvas.translate(0f, calfLen * 0.90f)
            canvas.rotate(-legDeg) // keep shoe sole flat & grounded horizontally!
            drawFoot(canvas, s, orientation, footMirror, isBackLimb, alphaInt)
            canvas.restore()
            // Thigh
            drawLimb(canvas, THIGH_TOP_W * s, THIGH_BOT_W * s, thighLen, LimbKind.THIGH, sideSign, isBackLimb, alphaInt, s)
            canvas.restore()
        }

        // Exact SpriteAtlasRigRenderer Z-order
        if (leftArmBehind) drawArm(isLeft = true)
        if (rightArmBehind) drawArm(isLeft = false)
        if (isThreeQuarterFront || isThreeQuarterBack) {
            drawLeg(isLeft = false)
            drawLeg(isLeft = true)
        } else {
            drawLeg(isLeft = true)
            drawLeg(isLeft = false)
        }
        canvas.save()
        canvas.translate(0f, -32f * s)
        drawNeck(canvas, s, orientation, alphaInt)
        canvas.restore()
        drawTorso(canvas, s, orientation, alphaInt)
        if (!leftArmBehind) drawArm(isLeft = true)
        if (!rightArmBehind) drawArm(isLeft = false)
        // Draw Head cleanly AFTER shoulders/sleeves so chin/hair always frame the mandarin collar naturally
        canvas.save()
        canvas.translate(0f, -36f * s)
        drawHead(canvas, s, orientation, blinkClosed, facialExpression, alphaInt)
        canvas.restore()
    }

    // Calibrated soft-matte studio palette sampled directly from the 5-view reference sheet
    private const val SKIN_LIGHT = 0xFFDFAA84L
    private const val SKIN_MID = 0xFFC78A65L
    private const val SKIN_SHADOW = 0xFFA26646L
    private const val SKIN_DEEP = 0xFF814B31L
    private const val SKIN_BLUSH = 0x44C66B52L
    private const val SKIN_EDGE = 0x346E3E28L

    private const val HAIR_HIGHLIGHT = 0xFF333D58L
    private const val HAIR_MID = 0xFF1B2131L
    private const val HAIR_DARK = 0xFF10141FL
    private const val HAIR_STRAND_LIGHT = 0x424B597CL
    private const val HAIR_STRAND_DARK = 0x620A0D16L

    // Soft matte woven mustard-yellow cotton kurta (calibrated to Row 1 warm saffron-ochre)
    private const val KURTA_LIGHT = 0xFFEAC770L
    private const val KURTA_MID = 0xFFD9B25BL
    private const val KURTA_SHADOW = 0xFFC29842L
    private const val KURTA_DEEP = 0xFFA27A2EL
    private const val KURTA_EDGE = 0x267D5A1FL
    private const val KURTA_EMBROIDERY = 0xA4A67424L
    private const val KURTA_BUTTON = 0xFFF2E2B5L

    // Matte classic medium-blue denim jeans
    private const val DENIM_LIGHT = 0xFF5A7CA0L
    private const val DENIM_MID = 0xFF456487L
    private const val DENIM_SHADOW = 0xFF334C6AL
    private const val DENIM_DEEP = 0xFF283D56L
    private const val DENIM_SEAM = 0x327B9DC0L
    private const val DENIM_EDGE = 0x3E1E2F42L

    // Casual taupe-brown sneakers with crisp off-white rubber soles
    private const val SHOE_LIGHT = 0xFF7D6658L
    private const val SHOE_MID = 0xFF665145L
    private const val SHOE_DARK = 0xFF4C3B31L
    private const val SHOE_SOLE = 0xFFD4CFC7L
    private const val SHOE_TREAD = 0xFF9C958CL
    private const val SHOE_LACE = 0xFFE3DED6L

    private fun scaleAlpha(argb: Long, alphaInt: Int): Int {
        val c = argb.toInt()
        val a = (((c ushr 24) and 0xFF) * alphaInt / 255).coerceIn(0, 255)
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
        alphaInt: Int
    ) {
        val isBack = orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK
        val isSide = orientation == CharacterOrientation.SIDE
        val halfTop = if (isSide) 5.4f * s else 5.4f * s
        val halfBot = if (isSide) 7.0f * s else 7.6f * s
        val p = canvas.primaryPath
        p.reset()
        p.moveTo(-halfTop, -11.5f * s)
        p.lineTo(halfTop, -11.5f * s)
        p.cubicTo(halfTop * 1.05f, -5.5f * s, halfBot * 0.90f, -1.0f * s, halfBot, 2.5f * s)
        p.quadTo(0f, 5.2f * s, -halfBot, 2.5f * s)
        p.cubicTo(-halfBot * 0.90f, -1.0f * s, -halfTop * 1.05f, -5.5f * s, -halfTop, -11.5f * s)
        p.close()

        val cL = scaleAlpha(if (isBack) SKIN_SHADOW else SKIN_MID, alphaInt)
        val cM = scaleAlpha(if (isBack) SKIN_MID else SKIN_LIGHT, alphaInt)
        val cR = scaleAlpha(SKIN_SHADOW, alphaInt)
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
            -halfTop * 1.6f, -15.5f * s, halfTop * 1.6f, -3.2f * s,
            0f, -11.0f * s, halfTop * 1.6f,
            intArrayOf(scaleAlpha(0xA468371E, alphaInt), scaleAlpha(0x0068371E, alphaInt)),
            floatArrayOf(0f, 1f)
        )
        canvas.restore()

        canvas.strokePath(p, scaleAlpha(SKIN_EDGE, alphaInt), (0.75f * s).coerceAtLeast(0.6f))
    }

    // -------------------------------------------------------------------------
    // 2. TORSO — Mustard-Yellow Indian Short-Sleeve Kurta with Smooth Sloping Shoulders,
    //    Mandarin Collar, Delicate Embroidered Placket, 3 Pearl Buttons & Side Slits
    // -------------------------------------------------------------------------
    fun drawTorso(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        alphaInt: Int
    ) {
        val isSide = orientation == CharacterOrientation.SIDE
        val isThreeQuarterFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isThreeQuarterBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
        val isBack = orientation == CharacterOrientation.BACK || isThreeQuarterBack

        val shoulderHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 21.6f * s
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 18.0f * s
            CharacterOrientation.SIDE -> 12.6f * s
        }
        val chestHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 17.6f * s
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 15.6f * s
            CharacterOrientation.SIDE -> 12.8f * s
        }
        val hemHalf = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 19.0f * s
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 16.8f * s
            CharacterOrientation.SIDE -> 13.8f * s
        }

        // Raised collar & smooth full trapezius shoulder line matching reference exactly!
        val collarTopY = -36.4f * s
        val shoulderTopY = -33.6f * s
        val armpitY = -12.0f * s
        val hemY = 31.0f * s
        val centerShift = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> 5.6f * s
            CharacterOrientation.THREE_QUARTER_BACK -> -5.0f * s
            CharacterOrientation.SIDE -> 3.2f * s
            else -> 0f
        }
        // Subtle asymmetric shoulder shift on 3/4 & side views so torso & shoulders match rotated perspective
        val leftShX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> -shoulderHalf * 1.05f
            CharacterOrientation.THREE_QUARTER_BACK -> -shoulderHalf * 0.96f
            CharacterOrientation.SIDE -> -shoulderHalf * 1.06f
            else -> -shoulderHalf
        }
        val rightShX = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> shoulderHalf * 0.90f
            CharacterOrientation.THREE_QUARTER_BACK -> shoulderHalf * 1.05f
            CharacterOrientation.SIDE -> shoulderHalf * 0.94f
            else -> shoulderHalf
        }

        // 1. Main Kurta Tunic Body Silhouette with full natural sloping trapezius shoulders
        val tp = canvas.primaryPath
        tp.reset()
        tp.moveTo(-7.2f * s, shoulderTopY - 0.8f * s)
        tp.quadTo(centerShift * 0.35f, shoulderTopY + 1.8f * s, 7.2f * s, shoulderTopY - 0.8f * s)
        // Full smooth organic shoulder curve flowing right over deltoid into upper sleeve
        tp.cubicTo(
            rightShX * 0.65f, shoulderTopY - 0.8f * s,
            rightShX * 1.00f, shoulderTopY + 1.2f * s,
            rightShX, shoulderTopY + 6.0f * s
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
            leftShX, shoulderTopY + 6.0f * s
        )
        tp.cubicTo(
            leftShX * 1.00f, shoulderTopY + 1.2f * s,
            leftShX * 0.65f, shoulderTopY - 0.8f * s,
            -7.2f * s, shoulderTopY - 0.8f * s
        )
        tp.close()

        // Soft matte woven mustard-yellow horizontal shading
        val gradColors = if (isBack) {
            intArrayOf(
                scaleAlpha(KURTA_SHADOW, alphaInt),
                scaleAlpha(KURTA_MID, alphaInt),
                scaleAlpha(KURTA_LIGHT, alphaInt),
                scaleAlpha(KURTA_MID, alphaInt),
                scaleAlpha(KURTA_SHADOW, alphaInt)
            )
        } else {
            intArrayOf(
                scaleAlpha(KURTA_SHADOW, alphaInt),
                scaleAlpha(KURTA_LIGHT, alphaInt),
                scaleAlpha(KURTA_MID, alphaInt),
                scaleAlpha(KURTA_SHADOW, alphaInt)
            )
        }
        val gradStops = if (isBack) {
            floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f)
        } else {
            floatArrayOf(0f, 0.36f, 0.74f, 1f)
        }
        canvas.fillPathLinear(tp, -hemHalf, 0f, hemHalf, 0f, gradColors, gradStops)

        canvas.save()
        canvas.clipPath(tp)
        // Gentle top-to-bottom natural studio diffuse lighting
        canvas.fillRectLinear(
            -shoulderHalf * 1.2f, shoulderTopY - 2f * s, shoulderHalf * 1.2f, hemY + 4f * s,
            0f, shoulderTopY, 0f, hemY,
            intArrayOf(
                scaleAlpha(0x22FFF4C8, alphaInt),
                scaleAlpha(0x00DAB35C, alphaInt),
                scaleAlpha(0x1E785318, alphaInt)
            ),
            floatArrayOf(0f, 0.55f, 1f)
        )

        // Subtle vertical cotton drape shading
        canvas.fillOvalRadial(
            -chestHalf * 0.70f, -6f * s, -chestHalf * 0.15f, hemY,
            -chestHalf * 0.42f, 10f * s, chestHalf * 0.52f,
            intArrayOf(scaleAlpha(0x168A601E, alphaInt), scaleAlpha(0x008A601E, alphaInt)),
            floatArrayOf(0f, 1f)
        )
        canvas.fillOvalRadial(
            chestHalf * 0.15f, -6f * s, chestHalf * 0.72f, hemY,
            chestHalf * 0.44f, 10f * s, chestHalf * 0.54f,
            intArrayOf(scaleAlpha(0x188A601E, alphaInt), scaleAlpha(0x008A601E, alphaInt)),
            floatArrayOf(0f, 1f)
        )

        // Bottom stitched hem line
        canvas.drawLine(
            -hemHalf, hemY - 2.4f * s, hemHalf, hemY - 2.4f * s,
            scaleAlpha(0x529C7228, alphaInt), (0.72f * s).coerceAtLeast(0.6f)
        )

        // Signature Kurta Side Slits
        val slitTopY = hemY - 12.2f * s
        if (isSide) {
            val sx = -0.2f * s
            canvas.drawLine(sx, slitTopY, sx, hemY + 1.5f * s, scaleAlpha(0xC25C3E16, alphaInt), (1.35f * s).coerceAtLeast(1.05f))
            canvas.drawLine(sx, shoulderTopY + 11f * s, sx, slitTopY, scaleAlpha(0x369A7025, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
        } else {
            val slitInset = if (isThreeQuarterFront || isThreeQuarterBack) 1.5f * s else 1.1f * s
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

        // Delicate Traditional Embroidered Placket & 3 Pearl Buttons (FRONT & 3/4 FRONT)
        if (!isBack && !isSide) {
            val px = centerShift
            val placketW = if (isThreeQuarterFront) 1.65f * s else 1.95f * s
            val placketTopY = shoulderTopY + 1.6f * s
            val placketBotY = -5.5f * s

            canvas.fillRectLinear(
                px - placketW, placketTopY, px + placketW, placketBotY,
                px - placketW, 0f, px + placketW, 0f,
                intArrayOf(scaleAlpha(KURTA_SHADOW, alphaInt), scaleAlpha(KURTA_LIGHT, alphaInt), scaleAlpha(KURTA_SHADOW, alphaInt)),
                floatArrayOf(0f, 0.5f, 1f)
            )
            val bp = canvas.detailPath
            bp.reset()
            bp.moveTo(px - placketW, placketTopY)
            bp.lineTo(px - placketW, placketBotY)
            bp.quadTo(px, placketBotY + 2.0f * s, px + placketW, placketBotY)
            bp.lineTo(px + placketW, placketTopY)
            canvas.strokePath(bp, scaleAlpha(KURTA_EMBROIDERY, alphaInt), (0.65f * s).coerceAtLeast(0.52f))

            val embColor = scaleAlpha(KURTA_EMBROIDERY, alphaInt)
            val embW = (0.62f * s).coerceAtLeast(0.50f)
            val embSpread = if (isThreeQuarterFront) 3.6f * s else 4.2f * s
            for (side in floatArrayOf(-1f, 1f)) {
                val ex0 = px + side * (placketW + 0.7f * s)
                val exOut = px + side * embSpread
                val ep = canvas.detailPath
                ep.reset()
                ep.moveTo(ex0, placketTopY + 1.8f * s)
                ep.cubicTo(exOut, placketTopY + 5.0f * s, ex0, placketTopY + 9.0f * s, exOut, placketTopY + 12.6f * s)
                ep.cubicTo(ex0, placketTopY + 16.0f * s, exOut * 0.95f + px * 0.05f, placketTopY + 19.6f * s, ex0, placketBotY + 0.6f * s)
                canvas.strokePath(ep, embColor, embW)

                for (step in 0..3) {
                    val dy = placketTopY + 4.2f * s + step * 5.2f * s
                    canvas.fillCircleSolid(px + side * (embSpread - 0.6f * s), dy, (0.50f * s).coerceAtLeast(0.42f), embColor)
                }
            }
            val mp = canvas.detailPath
            mp.reset()
            mp.moveTo(px - embSpread * 0.76f, placketBotY + 0.3f * s)
            mp.quadTo(px, placketBotY + 5.6f * s, px + embSpread * 0.76f, placketBotY + 0.3f * s)
            canvas.strokePath(mp, embColor, embW)
            canvas.fillCircleSolid(px, placketBotY + 3.8f * s, (0.62f * s).coerceAtLeast(0.48f), embColor)

            // 3 tiny subtle pearl buttons
            for (i in 0..2) {
                val by = placketTopY + 4.8f * s + i * 6.0f * s
                canvas.fillCircleSolid(px + 0.22f * s, by + 0.25f * s, (0.85f * s).coerceAtLeast(0.68f), scaleAlpha(0x70875E1D, alphaInt))
                canvas.fillCircleSolid(px, by, (0.76f * s).coerceAtLeast(0.62f), scaleAlpha(KURTA_BUTTON, alphaInt))
            }
        }
        canvas.restore()

        canvas.strokePath(tp, scaleAlpha(KURTA_EDGE, alphaInt), (0.82f * s).coerceAtLeast(0.68f))

        // 2. Mandarin / Band Standing Collar hugging the base of the neck cleanly
        val colHalfW = if (isSide) 6.6f * s else 7.6f * s
        val cp = canvas.detailPath
        cp.reset()
        cp.moveTo(-colHalfW, collarTopY)
        cp.quadTo(centerShift * 0.3f, collarTopY + (if (isBack) -0.6f else 2.2f) * s, colHalfW, collarTopY)
        cp.lineTo(colHalfW * 1.10f, shoulderTopY + 1.8f * s)
        cp.quadTo(centerShift * 0.3f, shoulderTopY + (if (isBack) 1.4f else 4.2f) * s, -colHalfW * 1.10f, shoulderTopY + 1.8f * s)
        cp.close()

        canvas.fillPathLinear(
            cp, -colHalfW, collarTopY, colHalfW, collarTopY,
            intArrayOf(scaleAlpha(KURTA_SHADOW, alphaInt), scaleAlpha(KURTA_LIGHT, alphaInt), scaleAlpha(KURTA_SHADOW, alphaInt)),
            floatArrayOf(0f, 0.48f, 1f)
        )
        canvas.strokePath(cp, scaleAlpha(KURTA_EDGE, alphaInt), (0.78f * s).coerceAtLeast(0.65f))

        if (!isBack && !isSide) {
            val notchP = canvas.detailPath
            notchP.reset()
            notchP.moveTo(centerShift - 1.1f * s, collarTopY + 1.0f * s)
            notchP.lineTo(centerShift, shoulderTopY + 3.0f * s)
            notchP.lineTo(centerShift + 1.1f * s, collarTopY + 1.0f * s)
            notchP.close()
            canvas.fillPathSolid(notchP, scaleAlpha(SKIN_SHADOW, alphaInt))
        }
    }

    // -------------------------------------------------------------------------
    // 3. SEAMLESS ANATOMICAL LIMBS — Short Kurta Sleeves + Smooth Skin Arms + Denim Jeans
    //    (Side-edge contour strokes ONLY -> ZERO elbow, knee, or shoulder joint cut lines!)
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
        s: Float
    ) {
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

        p.moveTo(-topHalf, 0f)
        p.cubicTo(-topHalf, -capTop, topHalf, -capTop, topHalf, 0f)
        p.cubicTo(ctrl[0], ctrl[1], ctrl[2], ctrl[3], botHalf, length)
        p.cubicTo(botHalf, length + capBot, -botHalf, length + capBot, -botHalf, length)
        p.cubicTo(ctrl[6], ctrl[7], ctrl[4], ctrl[5], -topHalf, 0f)
        p.close()

        // Helper to stroke ONLY the left & right anatomical side edges (leaves elbow & knee 100% seamless!)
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
            canvas.fillPathLinear(
                p, -topHalf, 0f, topHalf, 0f,
                intArrayOf(
                    tint(SKIN_SHADOW, isBackLimb, alphaInt),
                    tint(SKIN_LIGHT, isBackLimb, alphaInt),
                    tint(SKIN_MID, isBackLimb, alphaInt),
                    tint(SKIN_SHADOW, isBackLimb, alphaInt)
                ),
                floatArrayOf(0f, 0.36f, 0.72f, 1f)
            )
            strokeSideEdgesOnly(tint(SKIN_EDGE, isBackLimb, alphaInt), (0.72f * s).coerceAtLeast(0.6f))

            // Seamless Mustard-Yellow Short Kurta Sleeve draped over upper 62% of UPPER_ARM!
            // Smooth top cap blends seamlessly inside torso shoulder slope -> ZERO shoulder seam!
            if (kind == LimbKind.UPPER_ARM) {
                val sleeveEndY = length * 0.62f
                val sleeveTopHalf = topHalf * 1.04f
                val sleeveBotHalf = (topHalf * 0.45f + botHalf * 0.55f) * 1.22f
                val sp = canvas.detailPath
                sp.reset()
                sp.moveTo(-sleeveTopHalf, 0f)
                sp.cubicTo(-sleeveTopHalf * 0.90f, -capTop * 0.65f, sleeveTopHalf * 0.90f, -capTop * 0.65f, sleeveTopHalf, 0f)
                sp.lineTo(sleeveBotHalf, sleeveEndY)
                sp.quadTo(0f, sleeveEndY + 2.0f * s, -sleeveBotHalf, sleeveEndY)
                sp.close()

                // Soft under-sleeve dark opening shadow cast on skin
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectLinear(
                    -sleeveBotHalf, sleeveEndY - 0.4f * s, sleeveBotHalf, sleeveEndY + 3.8f * s,
                    0f, sleeveEndY, 0f, sleeveEndY + 3.6f * s,
                    intArrayOf(scaleAlpha(0x645C321A, alphaInt), scaleAlpha(0x005C321A, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.restore()

                // Soft-matte sleeve shading matching torso side seamlessly (no sharp contrast stripe at deltoid!)
                val lightOuter = if (outerSign > 0f) -sleeveBotHalf else sleeveBotHalf
                val shadowInner = -lightOuter
                canvas.fillPathLinear(
                    sp, lightOuter, 0f, shadowInner, 0f,
                    intArrayOf(
                        tint(KURTA_MID, isBackLimb, alphaInt),
                        tint(KURTA_LIGHT, isBackLimb, alphaInt),
                        tint(KURTA_MID, isBackLimb, alphaInt),
                        tint(KURTA_SHADOW, isBackLimb, alphaInt)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f)
                )

                // Crisp stitched sleeve cuff hem line + lower side edge strokes (ZERO upper shoulder seam line!)
                canvas.drawLine(
                    -sleeveBotHalf * 0.94f, sleeveEndY - 1.5f * s,
                    sleeveBotHalf * 0.94f, sleeveEndY - 1.5f * s,
                    tint(0x4A8C6320, isBackLimb, alphaInt), (0.65f * s).coerceAtLeast(0.52f)
                )
                val cuffEdge = canvas.detailPath
                cuffEdge.reset()
                cuffEdge.moveTo(sleeveTopHalf * 1.06f, sleeveEndY * 0.36f)
                cuffEdge.lineTo(sleeveBotHalf, sleeveEndY)
                cuffEdge.quadTo(0f, sleeveEndY + 2.0f * s, -sleeveBotHalf, sleeveEndY)
                cuffEdge.lineTo(-sleeveTopHalf * 1.06f, sleeveEndY * 0.36f)
                canvas.strokePath(cuffEdge, tint(KURTA_EDGE, isBackLimb, alphaInt), (0.70f * s).coerceAtLeast(0.58f))
            }
        } else {
            // Soft Matte Medium-Blue Denim Jeans (seamless thigh -> knee -> calf!)
            val lightX0 = if (outerSign > 0f) -topHalf else topHalf
            val lightX1 = -lightX0
            canvas.fillPathLinear(
                p, lightX0, 0f, lightX1, 0f,
                intArrayOf(
                    tint(DENIM_SHADOW, isBackLimb, alphaInt),
                    tint(DENIM_LIGHT, isBackLimb, alphaInt),
                    tint(DENIM_MID, isBackLimb, alphaInt),
                    tint(DENIM_DEEP, isBackLimb, alphaInt)
                ),
                floatArrayOf(0f, 0.38f, 0.72f, 1f)
            )

            canvas.save()
            canvas.clipPath(p)
            // Subtle outer denim stitch seam line
            val seamX = outerSign * (topHalf * 0.72f)
            canvas.drawLine(
                seamX, 0f, outerSign * (botHalf * 0.74f), length,
                tint(DENIM_SEAM, isBackLimb, alphaInt), (0.72f * s).coerceAtLeast(0.58f)
            )

            if (kind == LimbKind.CALF) {
                // Clean stitched denim ankle cuff hem near bottom of calf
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

            strokeSideEdgesOnly(tint(DENIM_EDGE, isBackLimb, alphaInt), (0.78f * s).coerceAtLeast(0.65f))
        }
    }

    // -------------------------------------------------------------------------
    // 4. NATURAL 5-FINGER HUMAN HAND (Warm Skin + Soft Volumetric Shading)
    // -------------------------------------------------------------------------
    fun drawHand(
        canvas: Ref2DCanvas,
        s: Float,
        handPose: HandPoseType,
        mirrorX: Boolean,
        isBackLimb: Boolean,
        alphaInt: Int
    ) {
        canvas.save()
        if (mirrorX) canvas.scale(-1f, 1f)
        val p = canvas.primaryPath
        p.reset()
        when (handPose) {
            HandPoseType.FIST -> {
                p.moveTo(-2.4f * s, -0.8f * s)
                p.lineTo(2.4f * s, -0.8f * s)
                p.lineTo(4.0f * s, 2.0f * s)
                p.quadTo(4.3f * s, 5.8f * s, 2.3f * s, 6.8f * s)
                p.lineTo(-2.5f * s, 6.6f * s)
                p.quadTo(-4.0f * s, 5.6f * s, -3.6f * s, 2.0f * s)
                p.close()
            }
            HandPoseType.POINT -> {
                p.moveTo(-2.3f * s, -0.8f * s)
                p.lineTo(2.3f * s, -0.8f * s)
                p.lineTo(4.2f * s, 2.6f * s)
                p.lineTo(2.1f * s, 4.0f * s)
                p.lineTo(1.7f * s, 10.6f * s)
                p.quadTo(0.9f * s, 11.7f * s, 0.2f * s, 10.4f * s)
                p.lineTo(0.0f * s, 5.6f * s)
                p.lineTo(-3.0f * s, 5.4f * s)
                p.quadTo(-4.0f * s, 3.8f * s, -2.3f * s, -0.8f * s)
                p.close()
            }
            else -> {
                // Compact natural 5-finger A-pose hand calibrated to reference fingertip length
                p.moveTo(-2.3f * s, -1.0f * s)
                p.lineTo(2.3f * s, -1.0f * s)
                p.lineTo(3.9f * s, 1.5f * s)
                p.lineTo(5.3f * s, 4.2f * s)
                p.quadTo(4.8f * s, 5.2f * s, 3.8f * s, 4.5f * s)
                p.lineTo(2.6f * s, 3.2f * s)
                // Index
                p.lineTo(2.9f * s, 9.2f * s)
                p.quadTo(2.2f * s, 10.0f * s, 1.5f * s, 9.0f * s)
                p.lineTo(1.2f * s, 5.2f * s)
                // Middle
                p.lineTo(0.8f * s, 10.1f * s)
                p.quadTo(0.15f * s, 10.8f * s, -0.5f * s, 9.9f * s)
                p.lineTo(-0.5f * s, 5.3f * s)
                // Ring
                p.lineTo(-1.05f * s, 9.4f * s)
                p.quadTo(-1.7f * s, 10.0f * s, -2.2f * s, 9.0f * s)
                p.lineTo(-2.0f * s, 5.1f * s)
                // Pinky
                p.lineTo(-2.85f * s, 8.0f * s)
                p.quadTo(-3.45f * s, 8.4f * s, -3.7f * s, 7.4f * s)
                p.lineTo(-3.2f * s, 2.9f * s)
                p.close()
            }
        }
        canvas.fillPathLinear(
            p, -3.8f * s, 0f, 5.0f * s, 5.5f * s,
            intArrayOf(
                tint(SKIN_LIGHT, isBackLimb, alphaInt),
                tint(SKIN_MID, isBackLimb, alphaInt),
                tint(SKIN_SHADOW, isBackLimb, alphaInt)
            ),
            floatArrayOf(0f, 0.55f, 1f)
        )
        canvas.drawLine(-1.9f * s, 4.3f * s, 1.8f * s, 4.3f * s, scaleAlpha(0x327D4A30, alphaInt), (0.60f * s).coerceAtLeast(0.5f))
        canvas.strokePath(p, tint(SKIN_EDGE, isBackLimb, alphaInt), (0.70f * s).coerceAtLeast(0.58f))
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
        alphaInt: Int
    ) {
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
                    intArrayOf(tint(SHOE_DARK, isBackLimb, alphaInt), tint(SHOE_LIGHT, isBackLimb, alphaInt), tint(SHOE_MID, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.45f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(-7.0f * s, 7.4f * s, 7.0f * s, 9.2f * s, tint(SHOE_SOLE, isBackLimb, alphaInt))
                canvas.fillRectSolid(-7.0f * s, 9.1f * s, 7.0f * s, 10.6f * s, tint(SHOE_TREAD, isBackLimb, alphaInt))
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
                    intArrayOf(tint(SHOE_DARK, isBackLimb, alphaInt), tint(SHOE_MID, isBackLimb, alphaInt), tint(SHOE_DARK, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.5f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(-6.4f * s, 7.3f * s, 6.4f * s, 9.1f * s, tint(SHOE_SOLE, isBackLimb, alphaInt))
                canvas.fillRectSolid(-6.4f * s, 9.0f * s, 6.4f * s, 10.4f * s, tint(SHOE_TREAD, isBackLimb, alphaInt))
                canvas.restore()
                canvas.drawLine(0f, -1.0f * s, 0f, 7.2f * s, scaleAlpha(0x482E221B, alphaInt), (0.75f * s).coerceAtLeast(0.6f))
                canvas.strokePath(p, scaleAlpha(0x52362820, alphaInt), (0.80f * s).coerceAtLeast(0.65f))
            }
            else -> {
                val toeReach = when (orientation) {
                    CharacterOrientation.SIDE -> 17.4f * s
                    CharacterOrientation.THREE_QUARTER_FRONT -> 15.6f * s
                    else -> 14.8f * s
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
                    intArrayOf(tint(SHOE_DARK, isBackLimb, alphaInt), tint(SHOE_LIGHT, isBackLimb, alphaInt), tint(SHOE_MID, isBackLimb, alphaInt)),
                    floatArrayOf(0f, 0.52f, 1f)
                )
                canvas.save()
                canvas.clipPath(p)
                canvas.fillRectSolid(heelBack - 1.5f * s, 7.2f * s, toeReach + 2f * s, 8.9f * s, tint(SHOE_SOLE, isBackLimb, alphaInt))
                canvas.fillRectSolid(heelBack - 1.5f * s, 8.8f * s, toeReach + 2f * s, 10.4f * s, tint(SHOE_TREAD, isBackLimb, alphaInt))
                canvas.restore()

                val laceC = tint(SHOE_LACE, isBackLimb, alphaInt)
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
    // 6. HEAD, FACE & LAYERED DARK NAVY HAIR — Calibrated Across All 5 Angles
    // -------------------------------------------------------------------------
    fun drawHead(
        canvas: Ref2DCanvas,
        s: Float,
        orientation: CharacterOrientation,
        blinkClosed: Boolean,
        facialExpression: FacialExpression,
        alphaInt: Int
    ) {
        val isSide = orientation == CharacterOrientation.SIDE
        val isThreeQuarterFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isThreeQuarterBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
        val isFullBack = orientation == CharacterOrientation.BACK
        val isBack = isFullBack || isThreeQuarterBack

        // Lower head (+3.2*s) so chin sits closer to mandarin collar matching reference!
        canvas.save()
        canvas.translate(0f, 3.2f * s)

        val faceShift = when (orientation) {
            CharacterOrientation.FRONT -> 0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 5.0f * s
            CharacterOrientation.SIDE -> 9.0f * s
            CharacterOrientation.THREE_QUARTER_BACK -> 6.2f * s
            CharacterOrientation.BACK -> 0f
        }

        // 1. Base / Back Hair Volume (wider & fuller back crown matching Row 1 Reference!)
        val p = canvas.primaryPath
        p.reset()
        when (orientation) {
            CharacterOrientation.SIDE -> {
                // Full voluminous rounded back hair sweeping smoothly behind head to nape
                p.moveTo(-19.5f * s, -29.0f * s)
                p.cubicTo(-22.2f * s, -48.5f * s, 10.5f * s, -54.5f * s, 16.5f * s, -36.5f * s)
                p.cubicTo(15.0f * s, -24.0f * s, 1.5f * s, -17.5f * s, -4.5f * s, -10.5f * s)
                p.cubicTo(-13.8f * s, -11.8f * s, -19.8f * s, -19.0f * s, -19.5f * s, -29.0f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                p.moveTo(-20.2f * s, -30.0f * s)
                p.cubicTo(-22.2f * s, -51.5f * s, 16.5f * s, -53.5f * s, 17.5f * s, -32.0f * s)
                p.cubicTo(16.8f * s, -19.5f * s, 8.2f * s, -10.5f * s, -5.0f * s, -9.8f * s)
                p.cubicTo(-15.8f * s, -11.0f * s, -20.5f * s, -19.5f * s, -20.2f * s, -30.0f * s)
                p.close()
            }
            CharacterOrientation.BACK -> {
                p.moveTo(-19.4f * s, -30.0f * s)
                p.cubicTo(-21.2f * s, -52.5f * s, 21.2f * s, -52.5f * s, 19.4f * s, -30.0f * s)
                p.cubicTo(18.8f * s, -19.0f * s, 13.8f * s, -11.0f * s, 8.0f * s, -9.5f * s)
                p.quadTo(0f, -7.8f * s, -8.0f * s, -9.5f * s)
                p.cubicTo(-13.8f * s, -11.0f * s, -18.8f * s, -19.0f * s, -19.4f * s, -30.0f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_FRONT -> {
                p.moveTo(-20.2f * s, -29.0f * s)
                p.cubicTo(-22.0f * s, -51.5f * s, 18.8f * s, -52.0f * s, 18.2f * s, -29.0f * s)
                p.cubicTo(18.0f * s, -21.0f * s, 14.5f * s, -15.5f * s, 10.5f * s, -14.2f * s)
                p.quadTo(0f, -12.5f * s, -11.5f * s, -14.2f * s)
                p.cubicTo(-16.0f * s, -15.5f * s, -20.0f * s, -21.0f * s, -20.2f * s, -29.0f * s)
                p.close()
            }
            else -> {
                p.moveTo(-19.2f * s, -29.0f * s)
                p.cubicTo(-20.8f * s, -51.5f * s, 20.8f * s, -51.5f * s, 19.2f * s, -29.0f * s)
                p.cubicTo(18.8f * s, -21.0f * s, 15.2f * s, -15.5f * s, 11.2f * s, -14.2f * s)
                p.quadTo(0f, -12.5f * s, -11.2f * s, -14.2f * s)
                p.cubicTo(-15.2f * s, -15.5f * s, -18.8f * s, -21.0f * s, -19.2f * s, -29.0f * s)
                p.close()
            }
        }
        canvas.fillPathRadial(
            p, -2f * s, -42f * s, 28f * s,
            intArrayOf(scaleAlpha(HAIR_HIGHLIGHT, alphaInt), scaleAlpha(HAIR_MID, alphaInt), scaleAlpha(HAIR_DARK, alphaInt)),
            floatArrayOf(0f, 0.52f, 1f)
        )

        // 2. Ears (properly sized with warm shaded inner conch)
        fun drawSingleEar(ecx: Float, ecy: Float, rx: Float, ry: Float, flipConch: Float) {
            canvas.fillOvalRadial(
                ecx - rx, ecy - ry, ecx + rx, ecy + ry,
                ecx, ecy - ry * 0.2f, max(rx, ry) * 1.25f,
                intArrayOf(scaleAlpha(SKIN_LIGHT, alphaInt), scaleAlpha(SKIN_MID, alphaInt), scaleAlpha(SKIN_SHADOW, alphaInt)),
                floatArrayOf(0f, 0.58f, 1f)
            )
            canvas.fillOvalSolid(
                ecx - rx * 0.44f + flipConch * rx * 0.14f,
                ecy - ry * 0.42f,
                ecx + rx * 0.44f + flipConch * rx * 0.14f,
                ecy + ry * 0.46f,
                scaleAlpha(0x74854B31, alphaInt)
            )
            canvas.strokeOval(ecx - rx, ecy - ry, ecx + rx, ecy + ry, scaleAlpha(SKIN_EDGE, alphaInt), (0.72f * s).coerceAtLeast(0.6f))
        }

        if (orientation == CharacterOrientation.FRONT || isFullBack) {
            drawSingleEar(-18.6f * s, -21.8f * s, 3.0f * s, 5.1f * s, 1f)
            drawSingleEar(18.6f * s, -21.8f * s, 3.0f * s, 5.1f * s, -1f)
        } else if (isThreeQuarterFront) {
            drawSingleEar(-17.2f * s, -21.8f * s, 3.4f * s, 5.2f * s, 1f)
            drawSingleEar(16.0f * s, -22.0f * s, 1.8f * s, 4.3f * s, -1f)
        }

        // 3. Soft Rounded Youthful Head & Cheek/Jaw Silhouette (slightly wider/warmer matching Row 1!)
        if (!isFullBack) {
            p.reset()
            when (orientation) {
                CharacterOrientation.SIDE -> {
                    p.moveTo(-12.5f * s, -28.0f * s)
                    p.cubicTo(-13.0f * s, -45.5f * s, 12.6f * s, -46.0f * s, 14.4f * s, -29.2f * s)
                    p.lineTo(14.5f * s, -24.2f * s)
                    // Soft sculpted child nose profile
                    p.quadTo(18.4f * s, -19.8f * s, 14.9f * s, -17.6f * s)
                    p.lineTo(15.0f * s, -14.8f * s)
                    p.quadTo(15.8f * s, -13.5f * s, 14.3f * s, -12.0f * s)
                    p.quadTo(14.0f * s, -6.6f * s, 9.2f * s, -5.4f * s)
                    p.quadTo(0.2f * s, -6.0f * s, -6.2f * s, -11.0f * s)
                    p.quadTo(-11.8f * s, -16.5f * s, -12.5f * s, -28.0f * s)
                    p.close()
                }
                CharacterOrientation.THREE_QUARTER_BACK -> {
                    p.moveTo(-4.0f * s, -32.0f * s)
                    p.cubicTo(6.2f * s, -42.0f * s, 15.6f * s, -38.0f * s, 15.4f * s, -24.8f * s)
                    p.quadTo(17.2f * s, -20.2f * s, 15.0f * s, -18.0f * s)
                    p.cubicTo(14.6f * s, -10.5f * s, 10.2f * s, -5.8f * s, 2.0f * s, -5.4f * s)
                    p.quadTo(-5.8f * s, -6.8f * s, -8.8f * s, -13.5f * s)
                    p.close()
                }
                CharacterOrientation.THREE_QUARTER_FRONT -> {
                    p.moveTo(-16.2f * s, -27.2f * s)
                    p.cubicTo(-16.6f * s, -46.5f * s, 15.8f * s, -46.5f * s, 16.0f * s, -27.2f * s)
                    p.cubicTo(16.4f * s, -18.0f * s, 14.8f * s, -9.8f * s, 8.8f * s, -6.0f * s)
                    p.quadTo(3.4f * s, -3.8f * s, -5.6f * s, -6.8f * s)
                    p.cubicTo(-13.0f * s, -10.2f * s, -16.0f * s, -18.0f * s, -16.2f * s, -27.2f * s)
                    p.close()
                }
                else -> {
                    p.moveTo(-17.2f * s, -27.2f * s)
                    p.cubicTo(-17.8f * s, -46.5f * s, 17.8f * s, -46.5f * s, 17.2f * s, -27.2f * s)
                    p.cubicTo(17.0f * s, -17.4f * s, 13.8f * s, -9.6f * s, 7.2f * s, -6.0f * s)
                    p.quadTo(0f, -3.6f * s, -7.2f * s, -6.0f * s)
                    p.cubicTo(-13.8f * s, -9.6f * s, -17.0f * s, -17.4f * s, -17.2f * s, -27.2f * s)
                    p.close()
                }
            }

            val gradCx = if (isSide) 7.4f * s else faceShift * 0.55f - 1.2f * s
            val gradCy = -27.5f * s
            canvas.fillPathRadial(
                p, gradCx, gradCy, 26.5f * s,
                intArrayOf(
                    scaleAlpha(SKIN_LIGHT, alphaInt),
                    scaleAlpha(SKIN_MID, alphaInt),
                    scaleAlpha(SKIN_SHADOW, alphaInt)
                ),
                floatArrayOf(0f, 0.62f, 1f)
            )

            if (!isThreeQuarterBack) {
                canvas.save()
                canvas.clipPath(p)
                if (!isSide) {
                    val blushY = -17.6f * s
                    val blushSpan = if (isThreeQuarterFront) 7.8f * s else 9.2f * s
                    canvas.fillOvalRadial(
                        faceShift - blushSpan - 4.8f * s, blushY - 3.2f * s,
                        faceShift - blushSpan + 4.8f * s, blushY + 3.2f * s,
                        faceShift - blushSpan, blushY, 4.8f * s,
                        intArrayOf(scaleAlpha(SKIN_BLUSH, alphaInt), scaleAlpha(0x00C97056, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    canvas.fillOvalRadial(
                        faceShift + blushSpan - 4.8f * s, blushY - 3.2f * s,
                        faceShift + blushSpan + 4.8f * s, blushY + 3.2f * s,
                        faceShift + blushSpan, blushY, 4.8f * s,
                        intArrayOf(scaleAlpha(SKIN_BLUSH, alphaInt), scaleAlpha(0x00C97056, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                }
                // Soft hairline cast shadow across upper forehead
                canvas.fillRectLinear(
                    -19f * s, -39f * s, 19f * s, -29.5f * s,
                    0f, -38f * s, 0f, -30.0f * s,
                    intArrayOf(scaleAlpha(0x4278442C, alphaInt), scaleAlpha(0x0078442C, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.restore()
            }
            canvas.strokePath(p, scaleAlpha(SKIN_EDGE, alphaInt), (0.75f * s).coerceAtLeast(0.6f))
        }

        // 4. Warm Expressive Facial Features (Natural chestnut almond eyes, calm brows, sculpted nose & warm smile!)
        if (!isBack) {
            val eyeY = -24.4f * s
            val browY = -30.4f * s
            val noseY = -18.2f * s
            val mouthY = -12.6f * s
            val eyeSpan = if (isThreeQuarterFront) 5.8f * s else 6.8f * s
            val lx = if (isSide) 10.2f * s else faceShift - eyeSpan
            val rx = faceShift + eyeSpan

            fun drawExpressiveEye(ex: Float, rxEye: Float, ryEye: Float, gazeOffset: Float) {
                if (blinkClosed) {
                    canvas.strokeArc(
                        ex - rxEye, eyeY - ryEye * 0.55f, ex + rxEye, eyeY + ryEye * 1.15f,
                        12f, 156f, scaleAlpha(0xEE221A18, alphaInt), (1.40f * s).coerceAtLeast(1.05f)
                    )
                    return
                }
                // Warm soft rounded-almond eye matching Row 1 reference!
                val ep = canvas.detailPath
                ep.reset()
                ep.moveTo(ex - rxEye, eyeY + ryEye * 0.14f)
                ep.cubicTo(ex - rxEye * 0.62f, eyeY - ryEye * 1.24f, ex + rxEye * 0.62f, eyeY - ryEye * 1.24f, ex + rxEye, eyeY + ryEye * 0.10f)
                ep.cubicTo(ex + rxEye * 0.62f, eyeY + ryEye * 1.18f, ex - rxEye * 0.62f, eyeY + ryEye * 1.18f, ex - rxEye, eyeY + ryEye * 0.14f)
                ep.close()

                canvas.fillPathSolid(ep, scaleAlpha(0xFFF5F6F9, alphaInt))

                canvas.save()
                canvas.clipPath(ep)
                // Soft upper lid sclera shadow
                canvas.fillRectLinear(
                    ex - rxEye, eyeY - ryEye * 1.2f, ex + rxEye, eyeY - ryEye * 0.05f,
                    ex, eyeY - ryEye * 1.15f, ex, eyeY - ryEye * 0.05f,
                    intArrayOf(scaleAlpha(0x52827068, alphaInt), scaleAlpha(0x00827068, alphaInt)),
                    floatArrayOf(0f, 1f)
                )

                val irisX = ex + gazeOffset
                val irisY = eyeY + ryEye * 0.04f
                val irisR = ryEye * 0.90f
                canvas.fillCircleRadial(
                    irisX, irisY, irisR,
                    irisX, irisY + irisR * 0.22f, irisR,
                    intArrayOf(
                        scaleAlpha(0xFF7D4C30, alphaInt),
                        scaleAlpha(0xFF4E2D1B, alphaInt),
                        scaleAlpha(0xFF2B170E, alphaInt)
                    ),
                    floatArrayOf(0f, 0.65f, 1f)
                )
                canvas.fillCircleSolid(irisX, irisY - irisR * 0.02f, irisR * 0.44f, scaleAlpha(0xFF140E0E, alphaInt))
                canvas.fillCircleSolid(
                    irisX - irisR * 0.30f, irisY - irisR * 0.30f,
                    (irisR * 0.21f).coerceAtLeast(0.55f),
                    scaleAlpha(0xE0FFFFFF, alphaInt)
                )
                canvas.restore()

                val lashP = canvas.detailPath
                lashP.reset()
                lashP.moveTo(ex - rxEye * 1.04f, eyeY + ryEye * 0.12f)
                lashP.cubicTo(ex - rxEye * 0.58f, eyeY - ryEye * 1.28f, ex + rxEye * 0.58f, eyeY - ryEye * 1.28f, ex + rxEye * 1.04f, eyeY + ryEye * 0.08f)
                canvas.strokePath(lashP, scaleAlpha(0xE22A1E1B, alphaInt), (1.18f * s).coerceAtLeast(0.92f))

                // Soft lower eye rim & upper lid crease
                canvas.strokeArc(
                    ex - rxEye * 0.86f, eyeY - ryEye * 1.85f, ex + rxEye * 0.86f, eyeY + ryEye * 0.35f,
                    202f, 136f, scaleAlpha(0x58804C32, alphaInt), (0.68f * s).coerceAtLeast(0.55f)
                )
            }

            if (isSide) {
                drawExpressiveEye(lx, 2.45f * s, 2.55f * s, 0.72f * s)
            } else {
                val farScale = if (isThreeQuarterFront) 0.82f else 1.0f
                val gaze = if (isThreeQuarterFront) 0.52f * s else 0f
                drawExpressiveEye(lx, 4.25f * s, 2.68f * s, gaze)
                drawExpressiveEye(rx, 4.25f * s * farScale, 2.68f * s, gaze * 1.15f)
            }

            // Soft natural gently-arched dark eyebrows matching reference calmly!
            val browTilt = when (facialExpression) {
                FacialExpression.ANGRY -> 1.6f * s
                FacialExpression.SAD -> -1.3f * s
                else -> 0f
            }
            val browColor = scaleAlpha(0xDC2A2220, alphaInt)
            if (isSide) {
                val bp = canvas.detailPath
                bp.reset()
                bp.moveTo(lx - 2.6f * s, browY + 0.6f * s)
                bp.quadTo(lx + 0.4f * s, browY - 0.5f * s, lx + 3.4f * s, browY + 0.4f * s)
                canvas.strokePath(bp, browColor, (1.80f * s).coerceAtLeast(1.25f))
            } else {
                val farW = if (isThreeQuarterFront) 0.82f else 1.0f
                val bp = canvas.detailPath
                bp.reset()
                bp.moveTo(lx - 4.4f * s, browY + 0.75f * s - browTilt * 0.4f)
                bp.quadTo(lx - 0.3f * s, browY - 0.65f * s, lx + 3.5f * s, browY + 0.25f * s + browTilt * 0.7f)
                canvas.strokePath(bp, browColor, (1.85f * s).coerceAtLeast(1.30f))

                bp.reset()
                bp.moveTo(rx - 3.5f * s * farW, browY + 0.25f * s + browTilt * 0.7f)
                bp.quadTo(rx + 0.3f * s * farW, browY - 0.65f * s, rx + 4.4f * s * farW, browY + 0.75f * s - browTilt * 0.4f)
                canvas.strokePath(bp, browColor, (1.85f * s).coerceAtLeast(1.30f))
            }

            // Soft sculpted 2D button-human nose (warm bridge highlight + gentle terracotta shadow under tip)
            if (!isSide) {
                val nx = faceShift + (if (isThreeQuarterFront) 1.5f * s else 0f)
                canvas.fillOvalRadial(
                    nx - 2.5f * s, noseY - 2.4f * s, nx + 2.5f * s, noseY + 0.8f * s,
                    nx, noseY - 0.9f * s, 2.5f * s,
                    intArrayOf(scaleAlpha(0x64FFE2C8, alphaInt), scaleAlpha(0x00FFE2C8, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                canvas.fillOvalRadial(
                    nx - 2.6f * s, noseY - 0.2f * s, nx + 2.6f * s, noseY + 2.2f * s,
                    nx, noseY + 0.9f * s, 2.6f * s,
                    intArrayOf(scaleAlpha(0x528A5035, alphaInt), scaleAlpha(0x008A5035, alphaInt)),
                    floatArrayOf(0f, 1f)
                )
                val np = canvas.detailPath
                np.reset()
                np.moveTo(nx - 2.4f * s, noseY + 0.1f * s)
                np.quadTo(nx, noseY + 1.45f * s, nx + 2.4f * s, noseY + 0.1f * s)
                canvas.strokePath(np, scaleAlpha(0x888A5035, alphaInt), (0.95f * s).coerceAtLeast(0.75f))
            }

            // Calm Warm Friendly Smile (subtle natural shaded lips + tiny chin dimple shadow)
            val mx = if (isSide) 12.6f * s else faceShift + (if (isThreeQuarterFront) 0.5f * s else 0f)
            val lipColor = scaleAlpha(0xD48F4C3A, alphaInt)
            when (facialExpression) {
                FacialExpression.SHOCKED, FacialExpression.TALKING -> {
                    canvas.fillOvalSolid(mx - 2.5f * s, mouthY - 1.5f * s, mx + 2.5f * s, mouthY + 2.0f * s, scaleAlpha(0xD27A3730, alphaInt))
                    canvas.strokeOval(mx - 2.5f * s, mouthY - 1.5f * s, mx + 2.5f * s, mouthY + 2.0f * s, lipColor, (1.0f * s).coerceAtLeast(0.8f))
                }
                FacialExpression.HAPPY -> {
                    canvas.strokeArc(mx - 4.8f * s, mouthY - 2.4f * s, mx + 4.8f * s, mouthY + 2.2f * s, 14f, 152f, lipColor, (1.25f * s).coerceAtLeast(1.0f))
                }
                FacialExpression.ANGRY, FacialExpression.SAD -> {
                    canvas.strokeArc(mx - 3.8f * s, mouthY - 0.4f * s, mx + 3.8f * s, mouthY + 2.6f * s, 200f, 140f, lipColor, (1.20f * s).coerceAtLeast(0.95f))
                }
                else -> {
                    val mHalf = if (isSide) 2.3f * s else if (isThreeQuarterFront) 4.1f * s else 4.7f * s
                    canvas.fillOvalRadial(
                        mx - mHalf * 0.95f, mouthY - 1.1f * s, mx + mHalf * 0.95f, mouthY + 2.2f * s,
                        mx, mouthY + 0.5f * s, mHalf,
                        intArrayOf(scaleAlpha(0x52B86B56, alphaInt), scaleAlpha(0x00B86B56, alphaInt)),
                        floatArrayOf(0f, 1f)
                    )
                    val mp = canvas.detailPath
                    mp.reset()
                    mp.moveTo(mx - mHalf, mouthY - 0.15f * s)
                    mp.quadTo(mx, mouthY + 1.35f * s, mx + mHalf, mouthY - 0.15f * s)
                    canvas.strokePath(mp, lipColor, (1.10f * s).coerceAtLeast(0.88f))
                    canvas.drawLine(mx - mHalf * 0.36f, mouthY + 2.0f * s, mx + mHalf * 0.36f, mouthY + 2.0f * s, scaleAlpha(0x568A5035, alphaInt), (0.72f * s).coerceAtLeast(0.58f))
                }
            }
        }

        // 5. Layered Midnight-Navy Hair Crown — Authentic Asymmetric Side-Part Wave & Sculpted Strands!
        p.reset()
        when (orientation) {
            CharacterOrientation.FRONT -> {
                // Distinct natural side part on viewer-left (-10.5) with lush diagonal wave sweeping up & right!
                p.moveTo(-18.8f * s, -24.2f * s)
                p.cubicTo(-20.4f * s, -36.5f * s, -17.5f * s, -45.5f * s, -10.8f * s, -47.2f * s)
                // Soft side-part wave lift sweeping up toward center-right crown
                p.cubicTo(-6.2f * s, -52.2f * s, 8.8f * s, -53.2f * s, 16.6f * s, -45.5f * s)
                p.cubicTo(20.6f * s, -41.0f * s, 20.2f * s, -32.0f * s, 18.8f * s, -24.2f * s)
                // Diagonal forehead fringe sweeping smoothly from right temple up to the left side part!
                p.cubicTo(16.8f * s, -29.2f * s, 12.2f * s, -32.8f * s, 3.2f * s, -34.6f * s)
                p.cubicTo(-3.8f * s, -36.2f * s, -8.8f * s, -37.8f * s, -11.4f * s, -36.2f * s)
                p.cubicTo(-14.6f * s, -33.6f * s, -17.0f * s, -29.8f * s, -18.8f * s, -24.2f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_FRONT -> {
                // Full rounded back-left volume + distinct side-part wave sweeping cleanly across right forehead!
                p.moveTo(-19.5f * s, -23.5f * s)
                p.cubicTo(-22.4f * s, -38.5f * s, -17.0f * s, -48.5f * s, -8.5f * s, -49.5f * s)
                p.cubicTo(-2.5f * s, -53.0f * s, 11.5f * s, -52.5f * s, 16.5f * s, -44.2f * s)
                p.cubicTo(19.0f * s, -39.5f * s, 18.2f * s, -33.0f * s, 16.8f * s, -27.8f * s)
                p.cubicTo(14.6f * s, -32.2f * s, 9.8f * s, -34.5f * s, 2.2f * s, -35.8f * s)
                p.cubicTo(-4.8f * s, -36.8f * s, -10.2f * s, -32.6f * s, -13.8f * s, -26.5f * s)
                p.quadTo(-16.8f * s, -24.8f * s, -19.5f * s, -23.5f * s)
                p.close()
            }
            CharacterOrientation.SIDE -> {
                // Rich voluminous wavy back hair with 3 organic subtle crown wave tufts sweeping to nape!
                p.moveTo(-19.8f * s, -28.5f * s)
                p.cubicTo(-22.6f * s, -43.0f * s, -15.5f * s, -51.5f * s, -6.5f * s, -51.8f * s)
                p.quadTo(-2.5f * s, -53.2f * s, 1.5f * s, -51.6f * s)
                p.quadTo(6.5f * s, -53.0f * s, 10.5f * s, -49.8f * s)
                p.cubicTo(14.8f * s, -47.5f * s, 17.4f * s, -42.5f * s, 17.0f * s, -37.2f * s)
                p.quadTo(17.2f * s, -34.2f * s, 14.8f * s, -32.8f * s)
                // Clean forehead hairline down to temple sideburn in front of ear
                p.cubicTo(10.8f * s, -35.5f * s, 5.2f * s, -34.2f * s, 1.4f * s, -28.8f * s)
                p.lineTo(0.2f * s, -23.2f * s)
                p.lineTo(-3.2f * s, -23.2f * s)
                // Behind ear down to nape
                p.cubicTo(-5.8f * s, -20.5f * s, -6.2f * s, -14.8f * s, -5.0f * s, -10.5f * s)
                p.cubicTo(-14.2f * s, -12.0f * s, -20.2f * s, -19.2f * s, -19.8f * s, -28.5f * s)
                p.close()
            }
            CharacterOrientation.THREE_QUARTER_BACK -> {
                // Full lush rounded back-left hair crown with subtle sculpted top wave
                p.moveTo(-20.4f * s, -29.5f * s)
                p.cubicTo(-22.8f * s, -47.5f * s, -10.5f * s, -53.5f * s, -1.0f * s, -52.5f * s)
                p.cubicTo(7.5f * s, -53.2f * s, 16.5f * s, -46.5f * s, 17.2f * s, -33.5f * s)
                p.cubicTo(13.8f * s, -35.0f * s, 9.2f * s, -32.0f * s, 6.4f * s, -24.2f * s)
                p.cubicTo(4.6f * s, -17.2f * s, 1.5f * s, -11.5f * s, -5.4f * s, -9.8f * s)
                p.cubicTo(-16.0f * s, -11.2f * s, -20.8f * s, -20.5f * s, -20.4f * s, -29.5f * s)
                p.close()
            }
            CharacterOrientation.BACK -> {
                p.moveTo(-19.6f * s, -30.0f * s)
                p.cubicTo(-21.8f * s, -49.5f * s, -9.0f * s, -53.5f * s, 0f, -52.4f * s)
                p.cubicTo(9.0f * s, -53.5f * s, 21.8f * s, -49.5f * s, 19.6f * s, -30.0f * s)
                p.cubicTo(19.0f * s, -19.0f * s, 13.6f * s, -10.8f * s, 7.6f * s, -9.2f * s)
                p.quadTo(0f, -7.5f * s, -7.6f * s, -9.2f * s)
                p.cubicTo(-13.6f * s, -10.8f * s, -19.0f * s, -19.0f * s, -19.6f * s, -30.0f * s)
                p.close()
            }
        }

        canvas.fillPathRadial(
            p, 1.0f * s, -44.0f * s, 28.5f * s,
            intArrayOf(
                scaleAlpha(HAIR_HIGHLIGHT, alphaInt),
                scaleAlpha(HAIR_MID, alphaInt),
                scaleAlpha(HAIR_DARK, alphaInt)
            ),
            floatArrayOf(0f, 0.46f, 1f)
        )

        // Subtle sculpted directional hair strand highlights & side-part wave grooves
        canvas.save()
        canvas.clipPath(p)
        val strandHi = scaleAlpha(0x224B597CL, alphaInt)
        val strandLo = scaleAlpha(0x5A080B13L, alphaInt)
        val sw = (1.10f * s).coerceAtLeast(0.82f)
        val sp = canvas.detailPath
        if (isBack) {
            // Subtle organic curves radiating gently from back crown whorl to nape
            for (offset in floatArrayOf(-11.5f, -5.5f, 0.5f, 6.5f, 12.0f)) {
                sp.reset()
                sp.moveTo(offset * 0.45f * s, -47.0f * s)
                sp.quadTo(offset * 1.15f * s, -31.0f * s, offset * 0.55f * s, -10.5f * s)
                canvas.strokePath(sp, strandLo, sw * 0.72f)
            }
            canvas.strokeArc(-11.5f * s, -46.5f * s, 11.5f * s, -36.5f * s, 205f, 130f, strandHi, sw * 1.05f)
        } else if (isSide) {
            for (dy in floatArrayOf(-46.5f, -41.0f, -35.0f)) {
                sp.reset()
                sp.moveTo(11.5f * s, dy * s)
                sp.quadTo(-4.0f * s, (dy - 3.2f) * s, -18.5f * s, (dy + 9.0f) * s)
                canvas.strokePath(sp, strandHi, sw * 0.85f)
            }
            sp.reset()
            sp.moveTo(-4.5f * s, -44f * s)
            sp.quadTo(-12.5f * s, -29f * s, -10.5f * s, -12f * s)
            canvas.strokePath(sp, strandLo, sw * 0.85f)
        } else {
            // Crisp natural side-part crease + sweeping layered locks across crown!
            sp.reset()
            sp.moveTo(-11.2f * s, -37.8f * s)
            sp.quadTo(-9.0f * s, -43.5f * s, -7.2f * s, -47.5f * s)
            canvas.strokePath(sp, strandLo, sw * 1.15f)

            sp.reset()
            sp.moveTo(-9.5f * s, -40.2f * s)
            sp.quadTo(1.5f * s, -47.5f * s, 16.0f * s, -39.5f * s)
            canvas.strokePath(sp, strandHi, sw * 1.15f)

            sp.reset()
            sp.moveTo(-8.5f * s, -44.2f * s)
            sp.quadTo(2.5f * s, -50.2f * s, 16.5f * s, -43.0f * s)
            canvas.strokePath(sp, strandLo, sw * 0.85f)

            sp.reset()
            sp.moveTo(-7.0f * s, -38.8f * s)
            sp.quadTo(3.5f * s, -42.5f * s, 15.5f * s, -35.5f * s)
            canvas.strokePath(sp, strandLo, sw * 0.72f)
        }
        canvas.restore()

        canvas.strokePath(p, scaleAlpha(0x660B0E18, alphaInt), (0.80f * s).coerceAtLeast(0.65f))

        // Side & 3/4 Back Ear cleanly layered over the hair/jawline junction
        if (isSide) {
            drawSingleEar(-2.6f * s, -21.5f * s, 3.6f * s, 5.2f * s, 1f)
        } else if (isThreeQuarterBack) {
            drawSingleEar(6.4f * s, -21.8f * s, 3.2f * s, 5.0f * s, 1f)
        }

        canvas.restore()
    }
}
