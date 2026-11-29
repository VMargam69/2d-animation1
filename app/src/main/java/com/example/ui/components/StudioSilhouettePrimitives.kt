package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.example.engine.ShoeAngleView
import com.example.model.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shared studio-grade 2D human cartoon silhouette primitives used across:
 * - [FullBodySilhouetteCanvas] (161 Full-Body animations across 5 orientations)
 * - [com.example.ui.screens.editor.LiveSilhouettePreviewCanvas] (206 Modular Expressions, Hand Parts & Leg Parts)
 *
 * Pure Compose DrawScope vector paths — 100% offline, zero external PNGs/GIFs,
 * and zero Compose state allocations so LazyVerticalGrid stays locked at 60fps.
 */
object StudioSilhouettePalette {
    val CardSurface = Color(0xFF12141A)
    val CardSelectedSurface = Color(0xFF182030)
    val CardBorder = Color(0xFF222630)
    val PureWhite = Color(0xFFFFFFFF)
    val CrispWhite = Color(0xFFF8FAFC)
    val BackLimbWhite = Color(0xFFDDE3EC)
    val SeparatorDark = Color(0xFF12151C)
    val FaceInk = Color(0xFF14171F)
    val FaceSubtleInk = Color(0xFF2C3240)
    val PropWhite = Color(0xFFE6ECF5)
}

/**
 * Draws a sculpted human cartoon head silhouette with:
 * - Tapered cheekbone-to-jawline-to-chin contour (never a plain oval/egg)
 * - Textured short wavy/curly hair crown silhouette along top & temples
 * - Symmetrical or perspective-accurate BOTH ears (adapting cleanly across 5 orientations & head turns)
 */
fun DrawScope.drawSculptedHumanHeadSilhouette(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    orientation: CharacterOrientation = CharacterOrientation.FRONT,
    headTurnNormalized: Float = 0f,
    fillColor: Color = StudioSilhouettePalette.PureWhite,
    separatorColor: Color? = StudioSilhouettePalette.SeparatorDark,
    showEarDetail: Boolean = false
) {
    val isSide = orientation == CharacterOrientation.SIDE
    val isThreeQFront = orientation == CharacterOrientation.THREE_QUARTER_FRONT
    val isThreeQBack = orientation == CharacterOrientation.THREE_QUARTER_BACK
    val isBack = orientation == CharacterOrientation.BACK || isThreeQBack

    val sepWidth = if (separatorColor != null) 1.2.dp.toPx() else 0f

    // 1. Perspective-accurate Ears (both visible in FRONT/BACK, shifted in 3/4, single back-temple ear in SIDE)
    val showLeftEar = !isSide && (headTurnNormalized >= -0.20f)
    val showRightEar = !isSide && (headTurnNormalized <= 0.20f) && !isThreeQFront && !isThreeQBack

    fun drawEar(ex: Float, ey: Float, ew: Float, eh: Float, isLeft: Boolean) {
        val earPath = Path().apply {
            if (isLeft) {
                moveTo(ex + ew * 0.25f, ey - eh * 0.48f)
                cubicTo(ex - ew * 0.78f, ey - eh * 0.56f, ex - ew * 0.92f, ey + eh * 0.10f, ex - ew * 0.35f, ey + eh * 0.48f)
                cubicTo(ex - ew * 0.05f, ey + eh * 0.62f, ex + ew * 0.28f, ey + eh * 0.44f, ex + ew * 0.30f, ey + eh * 0.18f)
                close()
            } else {
                moveTo(ex - ew * 0.25f, ey - eh * 0.48f)
                cubicTo(ex + ew * 0.78f, ey - eh * 0.56f, ex + ew * 0.92f, ey + eh * 0.10f, ex + ew * 0.35f, ey + eh * 0.48f)
                cubicTo(ex + ew * 0.05f, ey + eh * 0.62f, ex - ew * 0.28f, ey + eh * 0.44f, ex - ew * 0.30f, ey + eh * 0.18f)
                close()
            }
        }
        if (separatorColor != null && sepWidth > 0f) {
            drawPath(earPath, color = separatorColor, style = Stroke(width = sepWidth, join = StrokeJoin.Round))
        }
        drawPath(earPath, color = fillColor)
        if (showEarDetail) {
            val innerSign = if (isLeft) -1f else 1f
            drawArc(
                color = StudioSilhouettePalette.FaceInk.copy(alpha = 0.24f),
                startAngle = if (isLeft) 115f else -65f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(ex + innerSign * ew * 0.12f - ew * 0.28f, ey - eh * 0.24f),
                size = Size(ew * 0.56f, eh * 0.52f),
                style = Stroke(width = (rx * 0.045f).coerceAtLeast(0.8f), cap = StrokeCap.Round)
            )
        }
    }

    val earY = cy + ry * 0.03f
    val earW = rx * 0.26f
    val earH = ry * 0.36f
    if (isSide) {
        drawEar(cx - rx * 0.22f, earY + ry * 0.02f, earW * 0.9f, earH * 0.9f, isLeft = true)
    } else {
        if (showLeftEar) {
            val leftScale = if (isThreeQFront) 0.95f else 1.0f
            drawEar(cx - rx * 0.88f, earY, earW * leftScale, earH, isLeft = true)
        }
        if (showRightEar) {
            drawEar(cx + rx * 0.88f, earY, earW, earH, isLeft = false)
        } else if (isThreeQFront) {
            // Subtle far-cheek ear hint in 3/4 FRONT
            drawEar(cx + rx * 0.84f, earY, earW * 0.62f, earH * 0.84f, isLeft = false)
        } else if (isThreeQBack) {
            drawEar(cx + rx * 0.84f, earY, earW * 0.72f, earH * 0.88f, isLeft = false)
        }
    }

    // 2. Sculpted Face/Jawline + Chin Contour (realistic cheekbone -> angled jaw -> soft chin)
    val facePath = Path().apply {
        if (isSide) {
            // Crisp side-profile human head with forehead, brow ridge, nose tip, lips, and chin
            moveTo(cx - rx * 0.78f, cy - ry * 0.20f)
            cubicTo(cx - rx * 0.84f, cy - ry * 0.88f, cx - rx * 0.15f, cy - ry * 1.06f, cx + rx * 0.42f, cy - ry * 0.94f)
            cubicTo(cx + rx * 0.84f, cy - ry * 0.80f, cx + rx * 0.92f, cy - ry * 0.46f, cx + rx * 0.84f, cy - ry * 0.16f)
            // Nose protrusion
            lineTo(cx + rx * 1.12f, cy + ry * 0.06f)
            lineTo(cx + rx * 0.86f, cy + ry * 0.16f)
            // Lips & chin
            cubicTo(cx + rx * 0.92f, cy + ry * 0.38f, cx + rx * 0.84f, cy + ry * 0.76f, cx + rx * 0.48f, cy + ry * 0.94f)
            cubicTo(cx + rx * 0.06f, cy + ry * 1.02f, cx - rx * 0.56f, cy + ry * 0.84f, cx - rx * 0.74f, cy + ry * 0.36f)
            cubicTo(cx - rx * 0.82f, cy + ry * 0.12f, cx - rx * 0.80f, cy - ry * 0.04f, cx - rx * 0.78f, cy - ry * 0.20f)
            close()
        } else {
            val jawShift = if (isThreeQFront) rx * 0.08f else if (isThreeQBack) -rx * 0.08f else headTurnNormalized * rx * 0.12f
            // Left temple -> left cheekbone -> tapered jaw -> chin -> right jaw -> right cheekbone -> right temple
            moveTo(cx - rx * 0.86f, cy - ry * 0.26f)
            cubicTo(cx - rx * 0.92f, cy - ry * 0.86f, cx - rx * 0.46f, cy - ry * 1.04f, cx, cy - ry * 1.04f)
            cubicTo(cx + rx * 0.46f, cy - ry * 1.04f, cx + rx * 0.92f, cy - ry * 0.86f, cx + rx * 0.86f, cy - ry * 0.26f)
            // Right cheek -> jaw angle -> chin
            cubicTo(cx + rx * 0.86f, cy + ry * 0.18f, cx + rx * 0.74f, cy + ry * 0.56f, cx + rx * 0.48f + jawShift * 0.3f, cy + ry * 0.78f)
            cubicTo(cx + rx * 0.28f + jawShift * 0.5f, cy + ry * 0.96f, cx + rx * 0.14f + jawShift, cy + ry * 1.00f, cx + jawShift, cy + ry * 1.00f)
            // Chin -> left jaw angle -> left cheek
            cubicTo(cx - rx * 0.14f + jawShift, cy + ry * 1.00f, cx - rx * 0.28f + jawShift * 0.5f, cy + ry * 0.96f, cx - rx * 0.48f + jawShift * 0.3f, cy + ry * 0.78f)
            cubicTo(cx - rx * 0.74f, cy + ry * 0.56f, cx - rx * 0.86f, cy + ry * 0.18f, cx - rx * 0.86f, cy - ry * 0.26f)
            close()
        }
    }

    // 3. Textured Short Wavy Hair Crown Silhouette (scalloped hair tufts crowning top & temples)
    val hairCrownPath = Path().apply {
        val leftBaseX = if (isSide) cx - rx * 0.86f else cx - rx * 0.92f
        val rightBaseX = if (isSide) cx + rx * 0.82f else cx + rx * 0.92f
        val startAngleDeg = if (isSide) 168f else 188f
        val endAngleDeg = if (isSide) -38f else -8f
        val tufts = if (isSide) 11 else 13

        moveTo(leftBaseX, cy - ry * 0.06f)
        for (i in 0 until tufts) {
            val t0 = i.toFloat() / tufts.toFloat()
            val tMid = (i + 0.5f) / tufts.toFloat()
            val t1 = (i + 1f) / tufts.toFloat()

            val a0 = (startAngleDeg + (endAngleDeg - startAngleDeg) * t0) * PI / 180.0
            val aMid = (startAngleDeg + (endAngleDeg - startAngleDeg) * tMid) * PI / 180.0
            val a1 = (startAngleDeg + (endAngleDeg - startAngleDeg) * t1) * PI / 180.0

            // Subtle organic tuft volume peaking over top crown
            val crownWeight = sin(tMid * PI).toFloat()
            val puffOut = 1.12f + crownWeight * 0.14f + (if (i % 2 == 0) 0.03f else -0.01f)
            val valleyR = 1.02f + crownWeight * 0.06f

            val xMid = cx + cos(aMid).toFloat() * rx * puffOut
            val yMid = cy - ry * 0.22f - sin(aMid).toFloat() * ry * (0.86f * puffOut)
            val x1 = cx + cos(a1).toFloat() * rx * valleyR
            val y1 = cy - ry * 0.22f - sin(a1).toFloat() * ry * (0.84f * valleyR)

            if (i == 0) {
                val x0 = cx + cos(a0).toFloat() * rx * valleyR
                val y0 = cy - ry * 0.22f - sin(a0).toFloat() * ry * (0.84f * valleyR)
                lineTo(x0, y0)
            }
            quadraticTo(xMid, yMid, x1, y1)
        }
        if (isBack) {
            // Full rear hair covering nape cleanly in BACK / 3/4 BACK views (all offsets relative to cx)
            cubicTo(cx + rx * 0.88f, cy + ry * 0.42f, cx + rx * 0.58f, cy + ry * 0.78f, cx, cy + ry * 0.78f)
            cubicTo(cx - rx * 0.58f, cy + ry * 0.78f, cx - rx * 0.88f, cy + ry * 0.42f, leftBaseX, cy - ry * 0.06f)
        } else {
            // Clean temple hairline curve tucking back into upper forehead (all offsets relative to cx)
            val rightInsetX = cx + (rightBaseX - cx) * 0.88f
            val leftInsetX = cx + (leftBaseX - cx) * 0.88f
            quadraticTo(rightBaseX, cy - ry * 0.14f, rightInsetX, cy - ry * 0.34f)
            cubicTo(cx + rx * 0.48f, cy - ry * 0.56f, cx - rx * 0.48f, cy - ry * 0.56f, leftInsetX, cy - ry * 0.34f)
            quadraticTo(leftBaseX, cy - ry * 0.14f, leftBaseX, cy - ry * 0.06f)
        }
        close()
    }

    if (separatorColor != null && sepWidth > 0f) {
        drawPath(hairCrownPath, color = separatorColor, style = Stroke(width = sepWidth, join = StrokeJoin.Round))
        drawPath(facePath, color = separatorColor, style = Stroke(width = sepWidth, join = StrokeJoin.Round))
    }
    drawPath(facePath, color = fillColor)
    drawPath(hairCrownPath, color = fillColor)
}

/**
 * Draws studio-grade expressive face ink (`#14171F`) on a white silhouette head.
 * Supports BOTH:
 * - `detailed = true` (Modular Expressions cards & Face Closeup cards): sculpted tapered brows,
 *   almond upper-eyelid arches + iris + white specular highlight + lower lid hint, nose bridge/nostrils,
 *   and lip-contoured mouths with teeth/interior.
 * - `detailed = false` (Full-Body mini silhouette): refined miniature brows, delicate eye curves/irises,
 *   tiny nose mark, and clean emotion-matched mouth (never a crude giant `:)`)!
 */
fun DrawScope.drawRefinedSilhouetteFace(
    fcx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    expression: FacialExpression,
    eyeOverride: EyeShapeOverride,
    eyebrowOverride: EyebrowShapeOverride,
    mouthOverride: MouthShapeOverride,
    blinkClosed: Boolean,
    mouthOpen: Float,
    happySmile: Boolean,
    gazeX: Float = 0f,
    gazeY: Float = 0f,
    isSide: Boolean = false,
    detailed: Boolean = true,
    isDoubtAsymmetric: Boolean = false
) {
    val ink = StudioSilhouettePalette.FaceInk
    val softInk = StudioSilhouettePalette.FaceSubtleInk
    val white = StudioSilhouettePalette.PureWhite

    // Resolve effective eye/brow/mouth states combining explicit overrides + FacialExpression fallback
    val effBrow = when {
        eyebrowOverride != EyebrowShapeOverride.AUTO -> eyebrowOverride
        expression == FacialExpression.ANGRY -> EyebrowShapeOverride.FURROWED_ANGRY
        expression == FacialExpression.SAD -> EyebrowShapeOverride.WORRIED_SAD
        expression == FacialExpression.SHOCKED -> EyebrowShapeOverride.RAISED_SURPRISE
        expression == FacialExpression.HAPPY || expression == FacialExpression.LAUGHING -> EyebrowShapeOverride.ARCHED_HAPPY
        else -> EyebrowShapeOverride.NEUTRAL
    }
    val effEye = when {
        blinkClosed || eyeOverride == EyeShapeOverride.CLOSED_SLEEP || expression == FacialExpression.SLEEPING -> EyeShapeOverride.CLOSED_SLEEP
        eyeOverride != EyeShapeOverride.AUTO -> eyeOverride
        expression == FacialExpression.ANGRY -> EyeShapeOverride.SQUINT_ANGRY
        expression == FacialExpression.SAD -> EyeShapeOverride.SAD_DROOP
        expression == FacialExpression.LAUGHING -> EyeShapeOverride.HAPPY_ARC
        expression == FacialExpression.SHOCKED -> EyeShapeOverride.WIDE_SHOCK
        else -> EyeShapeOverride.NORMAL
    }
    val effMouth = when {
        mouthOverride != MouthShapeOverride.AUTO -> mouthOverride
        mouthOpen > 0.38f -> MouthShapeOverride.TALK_AA
        mouthOpen > 0.16f -> MouthShapeOverride.TALK_EE
        expression == FacialExpression.ANGRY -> MouthShapeOverride.GRIT_ANGRY
        expression == FacialExpression.SAD -> MouthShapeOverride.FROWN
        expression == FacialExpression.SHOCKED -> MouthShapeOverride.SHOCK_O
        expression == FacialExpression.LAUGHING -> MouthShapeOverride.OPEN_LAUGH
        expression == FacialExpression.TALKING -> MouthShapeOverride.TALK_AA
        expression == FacialExpression.HAPPY || happySmile -> MouthShapeOverride.SMILE
        else -> MouthShapeOverride.NEUTRAL
    }

    val eyeDx = if (isSide) 0f else rx * 0.34f
    val eyeY = cy - ry * 0.04f + gazeY * ry * 0.08f
    val gazeShiftX = gazeX * rx * 0.09f
    val sides = if (isSide) listOf(1f) else listOf(-1f, 1f)

    // ─── 1. SCULPTED NATURAL EYEBROWS ───
    val browBaseY = eyeY - ry * (if (detailed) 0.24f else 0.25f)
    sides.forEach { side ->
        val bx = if (isSide) fcx + rx * 0.44f else fcx + side * eyeDx
        val halfW = rx * (if (isSide) 0.15f else 0.20f)
        val innerX = if (isSide) bx - halfW else bx - side * halfW
        val outerX = if (isSide) bx + halfW else bx + side * halfW

        var innerDy = 0f
        var midDy = -ry * 0.045f
        var outerDy = 0f

        when (effBrow) {
            EyebrowShapeOverride.FURROWED_ANGRY -> {
                innerDy = ry * 0.105f
                midDy = ry * 0.015f
                outerDy = -ry * 0.065f
            }
            EyebrowShapeOverride.WORRIED_SAD -> {
                innerDy = -ry * 0.095f
                midDy = -ry * 0.045f
                outerDy = ry * 0.075f
            }
            EyebrowShapeOverride.RAISED_SURPRISE -> {
                innerDy = -ry * 0.08f
                midDy = -ry * 0.16f
                outerDy = -ry * 0.04f
            }
            EyebrowShapeOverride.ARCHED_HAPPY -> {
                innerDy = -ry * 0.03f
                midDy = -ry * 0.09f
                outerDy = -ry * 0.02f
            }
            EyebrowShapeOverride.SKEPTICAL_ONE_UP -> {
                if (side > 0f) {
                    innerDy = -ry * 0.08f
                    midDy = -ry * 0.14f
                    outerDy = -ry * 0.05f
                } else {
                    innerDy = ry * 0.03f
                    midDy = -ry * 0.01f
                    outerDy = ry * 0.02f
                }
            }
            else -> {
                if (expression == FacialExpression.HAPPY || happySmile) {
                    innerDy = -ry * 0.03f
                    midDy = -ry * 0.085f
                    outerDy = -ry * 0.015f
                }
            }
        }
        if (isDoubtAsymmetric && effBrow != EyebrowShapeOverride.SKEPTICAL_ONE_UP && side > 0f) {
            innerDy -= ry * 0.08f
            midDy -= ry * 0.12f
            outerDy -= ry * 0.04f
        }

        val browThick = (ry * (if (detailed) 0.072f else 0.082f)).coerceAtLeast(1.1f)
        val midX = (innerX + outerX) * 0.5f
        // Sculpted tapered eyebrow polygon (thicker inner edge -> sleek tapered outer tail)
        val browPath = Path().apply {
            moveTo(innerX, browBaseY + innerDy - browThick * 0.55f)
            quadraticTo(midX, browBaseY + midDy - browThick * 0.62f, outerX, browBaseY + outerDy - browThick * 0.22f)
            lineTo(outerX, browBaseY + outerDy + browThick * 0.26f)
            quadraticTo(midX, browBaseY + midDy + browThick * 0.42f, innerX, browBaseY + innerDy + browThick * 0.52f)
            close()
        }
        drawPath(browPath, color = ink)
    }

    // Glabella frown crease for Angry / Sad expressions (detailed close-ups)
    if (detailed && !isSide && (effBrow == EyebrowShapeOverride.FURROWED_ANGRY || effBrow == EyebrowShapeOverride.WORRIED_SAD)) {
        val creaseW = (rx * 0.036f).coerceAtLeast(0.8f)
        drawLine(
            color = softInk.copy(alpha = 0.55f),
            start = Offset(fcx - rx * 0.055f, browBaseY + ry * 0.02f),
            end = Offset(fcx - rx * 0.04f, browBaseY + ry * 0.13f),
            strokeWidth = creaseW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = softInk.copy(alpha = 0.55f),
            start = Offset(fcx + rx * 0.055f, browBaseY + ry * 0.02f),
            end = Offset(fcx + rx * 0.04f, browBaseY + ry * 0.13f),
            strokeWidth = creaseW,
            cap = StrokeCap.Round
        )
    }

    // ─── 2. DETAILED EXPRESSIVE EYES (UPPER EYELID ARCH + IRIS + CATCHLIGHT) ───
    val eyeStroke = (ry * (if (detailed) 0.058f else 0.075f)).coerceAtLeast(1.0f)
    sides.forEach { side ->
        val ex = (if (isSide) fcx + rx * 0.44f else fcx + side * eyeDx) + gazeShiftX
        val closedHere = effEye == EyeShapeOverride.CLOSED_SLEEP ||
            (effEye == EyeShapeOverride.WINK_RIGHT && side > 0f) ||
            (effEye == EyeShapeOverride.WINK_LEFT && side < 0f)
        val ew = rx * (if (isSide) 0.13f else if (detailed) 0.18f else 0.16f)

        when {
            closedHere -> {
                val lidPath = Path().apply {
                    moveTo(ex - ew, eyeY - ry * 0.01f)
                    quadraticTo(ex, eyeY + ry * 0.095f, ex + ew, eyeY - ry * 0.01f)
                }
                drawPath(lidPath, color = ink, style = Stroke(width = eyeStroke * 1.05f, cap = StrokeCap.Round))
            }
            effEye == EyeShapeOverride.HAPPY_ARC -> {
                val arcPath = Path().apply {
                    moveTo(ex - ew, eyeY + ry * 0.045f)
                    quadraticTo(ex, eyeY - ry * 0.105f, ex + ew, eyeY + ry * 0.045f)
                }
                drawPath(arcPath, color = ink, style = Stroke(width = eyeStroke * 1.1f, cap = StrokeCap.Round))
            }
            else -> {
                val isSquint = effEye == EyeShapeOverride.SQUINT_ANGRY
                val isSadDroop = effEye == EyeShapeOverride.SAD_DROOP || (effEye == EyeShapeOverride.NORMAL && expression == FacialExpression.SAD)
                val isWide = effEye == EyeShapeOverride.WIDE_SHOCK
                val lidArchH = when {
                    isWide -> ry * 0.145f
                    isSquint -> ry * 0.045f
                    isSadDroop -> ry * 0.065f
                    else -> ry * 0.105f
                }
                val innerLidDrop = when {
                    isSquint && !isSide -> ry * 0.055f
                    isSadDroop && !isSide -> -ry * 0.025f
                    else -> 0f
                }
                val outerLidDrop = when {
                    isSquint && !isSide -> -ry * 0.025f
                    isSadDroop && !isSide -> ry * 0.055f
                    else -> 0f
                }
                val leftEndY = eyeY + (if (side < 0f) outerLidDrop else innerLidDrop)
                val rightEndY = eyeY + (if (side < 0f) innerLidDrop else outerLidDrop)

                // Upper eyelid lash arc
                val upperLid = Path().apply {
                    moveTo(ex - ew, leftEndY + ry * 0.01f)
                    quadraticTo(ex, eyeY - lidArchH, ex + ew, rightEndY + ry * 0.01f)
                }
                drawPath(upperLid, color = ink, style = Stroke(width = eyeStroke * 1.15f, cap = StrokeCap.Round))

                // Subtle lower eyelid line on detailed expressions
                if (detailed) {
                    val lowerDip = if (isWide) ry * 0.11f else if (isSquint) ry * 0.05f else ry * 0.075f
                    val lowerLid = Path().apply {
                        moveTo(ex - ew * 0.72f, eyeY + ry * 0.045f)
                        quadraticTo(ex, eyeY + lowerDip, ex + ew * 0.72f, eyeY + ry * 0.045f)
                    }
                    drawPath(lowerLid, color = softInk.copy(alpha = 0.45f), style = Stroke(width = eyeStroke * 0.58f, cap = StrokeCap.Round))
                }

                // Crisp Iris/Pupil nestled cleanly under upper lid
                val irisRx = rx * (if (isWide) 0.088f else if (detailed) 0.078f else 0.082f)
                val irisRy = ry * (if (isWide) 0.095f else if (isSquint) 0.062f else if (detailed) 0.082f else 0.074f)
                val irisY = eyeY + (if (isSquint) ry * 0.015f else ry * 0.005f)
                drawOval(
                    color = ink,
                    topLeft = Offset(ex - irisRx, irisY - irisRy),
                    size = Size(irisRx * 2f, irisRy * 2f)
                )
                // Tiny specular catchlight inside iris (gives real living cartoon eyes, never dead dots)
                if (detailed || irisRx >= 1.5f) {
                    drawCircle(
                        color = white,
                        radius = (irisRx * 0.34f).coerceAtLeast(0.65f),
                        center = Offset(ex + irisRx * 0.28f, irisY - irisRy * 0.28f)
                    )
                }
            }
        }
    }

    // ─── 3. SUBTLE SCULPTED NOSE BRIDGE / TIP CONTOUR ───
    if (!isSide) {
        val noseY = cy + ry * 0.21f
        val noseStroke = (rx * 0.042f).coerceAtLeast(0.85f)
        if (detailed) {
            // Subtle nose bridge hint + curved tip + delicate nostril ticks
            val noseBridge = Path().apply {
                moveTo(fcx - rx * 0.035f, eyeY + ry * 0.06f)
                quadraticTo(fcx - rx * 0.06f, noseY - ry * 0.04f, fcx - rx * 0.015f, noseY + ry * 0.03f)
            }
            drawPath(noseBridge, color = softInk.copy(alpha = 0.32f), style = Stroke(width = noseStroke * 0.8f, cap = StrokeCap.Round))
            val noseTip = Path().apply {
                moveTo(fcx - rx * 0.11f, noseY + ry * 0.01f)
                quadraticTo(fcx, noseY + ry * 0.09f, fcx + rx * 0.11f, noseY + ry * 0.01f)
            }
            drawPath(noseTip, color = softInk.copy(alpha = 0.65f), style = Stroke(width = noseStroke, cap = StrokeCap.Round))
        } else {
            val miniNose = Path().apply {
                moveTo(fcx - rx * 0.06f, noseY)
                quadraticTo(fcx, noseY + ry * 0.055f, fcx + rx * 0.06f, noseY)
            }
            drawPath(miniNose, color = softInk.copy(alpha = 0.55f), style = Stroke(width = noseStroke * 0.85f, cap = StrokeCap.Round))
        }
    }

    // ─── 4. REALISTIC LIP-CONTOURED EXPRESSIVE MOUTH ───
    val mx = if (isSide) fcx + rx * 0.54f else fcx
    val my = cy + ry * 0.49f
    val mw = rx * (if (isSide) 0.16f else if (detailed) 0.27f else 0.23f)
    val lipStroke = (ry * (if (detailed) 0.052f else 0.068f)).coerceAtLeast(1.0f)

    when (effMouth) {
        MouthShapeOverride.SMILE -> {
            if (detailed) {
                // Warm open smile with upper lip contour + crisp white teeth + lower lip line
                val mouthPath = Path().apply {
                    moveTo(mx - mw, my - ry * 0.02f)
                    quadraticTo(mx, my + ry * 0.03f, mx + mw, my - ry * 0.02f)
                    cubicTo(mx + mw * 0.72f, my + ry * 0.21f, mx - mw * 0.72f, my + ry * 0.21f, mx - mw, my - ry * 0.02f)
                    close()
                }
                drawPath(mouthPath, color = ink)
                // Upper teeth band
                val teethPath = Path().apply {
                    moveTo(mx - mw * 0.78f, my + ry * 0.005f)
                    quadraticTo(mx, my + ry * 0.03f, mx + mw * 0.78f, my + ry * 0.005f)
                    lineTo(mx + mw * 0.62f, my + ry * 0.075f)
                    quadraticTo(mx, my + ry * 0.095f, mx - mw * 0.62f, my + ry * 0.075f)
                    close()
                }
                drawPath(teethPath, color = white)
                // Subtle lower lip contour line below smile
                drawArc(
                    color = softInk.copy(alpha = 0.45f),
                    startAngle = 25f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(mx - mw * 0.55f, my + ry * 0.12f),
                    size = Size(mw * 1.10f, ry * 0.10f),
                    style = Stroke(width = lipStroke * 0.65f, cap = StrokeCap.Round)
                )
            } else {
                val smilePath = Path().apply {
                    moveTo(mx - mw * 0.92f, my - ry * 0.01f)
                    quadraticTo(mx, my + ry * 0.13f, mx + mw * 0.92f, my - ry * 0.01f)
                }
                drawPath(smilePath, color = ink, style = Stroke(width = lipStroke, cap = StrokeCap.Round))
            }
        }

        MouthShapeOverride.SMIRK -> {
            val smirkPath = Path().apply {
                moveTo(mx - mw * 0.75f, my + ry * 0.03f)
                quadraticTo(mx + mw * 0.15f, my + ry * 0.07f, mx + mw * 0.95f, my - ry * 0.06f)
            }
            drawPath(smirkPath, color = ink, style = Stroke(width = lipStroke * 1.05f, cap = StrokeCap.Round))
        }

        MouthShapeOverride.OPEN_LAUGH, MouthShapeOverride.TALK_AA -> {
            val openH = ry * (if (effMouth == MouthShapeOverride.OPEN_LAUGH) 0.25f else (0.14f + mouthOpen * 0.14f).coerceIn(0.14f, 0.26f))
            val cavity = Path().apply {
                moveTo(mx - mw * 0.95f, my - ry * 0.04f)
                quadraticTo(mx, my - ry * 0.09f, mx + mw * 0.95f, my - ry * 0.04f)
                cubicTo(mx + mw * 0.85f, my + openH, mx - mw * 0.85f, my + openH, mx - mw * 0.95f, my - ry * 0.04f)
                close()
            }
            drawPath(cavity, color = ink)
            // Crisp upper teeth bar
            val teeth = Path().apply {
                moveTo(mx - mw * 0.72f, my - ry * 0.035f)
                quadraticTo(mx, my - ry * 0.065f, mx + mw * 0.72f, my - ry * 0.035f)
                lineTo(mx + mw * 0.62f, my + ry * 0.035f)
                quadraticTo(mx, my + ry * 0.045f, mx - mw * 0.62f, my + ry * 0.035f)
                close()
            }
            drawPath(teeth, color = white)
            // Subtle tongue arc at bottom of open laugh/talk
            if (detailed && openH > ry * 0.16f) {
                drawOval(
                    color = softInk.copy(alpha = 0.55f),
                    topLeft = Offset(mx - mw * 0.42f, my + openH * 0.45f),
                    size = Size(mw * 0.84f, openH * 0.40f)
                )
            }
        }

        MouthShapeOverride.GRIT_ANGRY, MouthShapeOverride.TALK_EE -> {
            val isAngryGrit = effMouth == MouthShapeOverride.GRIT_ANGRY
            val upperArch = if (isAngryGrit) -ry * 0.095f else -ry * 0.045f
            val lowerDip = if (isAngryGrit) ry * 0.085f else ry * 0.105f
            val gritPath = Path().apply {
                moveTo(mx - mw * 0.96f, my + ry * 0.04f)
                quadraticTo(mx, my + upperArch, mx + mw * 0.96f, my + ry * 0.04f)
                quadraticTo(mx, my + lowerDip + ry * 0.04f, mx - mw * 0.96f, my + ry * 0.04f)
                close()
            }
            drawPath(gritPath, color = ink)
            // Crisp clenched teeth slit inside angry/EE mouth
            val teeth = Path().apply {
                moveTo(mx - mw * 0.66f, my + ry * 0.015f)
                quadraticTo(mx, my + upperArch * 0.45f, mx + mw * 0.66f, my + ry * 0.015f)
                quadraticTo(mx, my + lowerDip * 0.55f, mx - mw * 0.66f, my + ry * 0.015f)
                close()
            }
            drawPath(teeth, color = white)
            if (detailed) {
                drawLine(
                    color = ink.copy(alpha = 0.55f),
                    start = Offset(mx - mw * 0.56f, my + ry * 0.01f),
                    end = Offset(mx + mw * 0.56f, my + ry * 0.01f),
                    strokeWidth = (ry * 0.025f).coerceAtLeast(0.7f)
                )
            }
        }

        MouthShapeOverride.SHOCK_O -> {
            val ow = mw * 0.58f
            val oh = ry * 0.16f
            drawOval(
                color = ink,
                topLeft = Offset(mx - ow, my - oh * 0.55f),
                size = Size(ow * 2f, oh * 1.65f)
            )
            if (detailed) {
                drawOval(
                    color = white,
                    topLeft = Offset(mx - ow * 0.55f, my - oh * 0.42f),
                    size = Size(ow * 1.10f, oh * 0.34f)
                )
            }
        }

        MouthShapeOverride.FROWN -> {
            if (detailed) {
                // Expressive downturned sad mouth with sculpted lip arch + soft lower lip shadow
                val sadPath = Path().apply {
                    moveTo(mx - mw * 0.88f, my + ry * 0.09f)
                    quadraticTo(mx, my - ry * 0.08f, mx + mw * 0.88f, my + ry * 0.09f)
                    quadraticTo(mx, my + ry * 0.04f, mx - mw * 0.88f, my + ry * 0.09f)
                    close()
                }
                drawPath(sadPath, color = ink)
                drawArc(
                    color = softInk.copy(alpha = 0.42f),
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(mx - mw * 0.48f, my + ry * 0.10f),
                    size = Size(mw * 0.96f, ry * 0.10f),
                    style = Stroke(width = lipStroke * 0.65f, cap = StrokeCap.Round)
                )
            } else {
                val frownPath = Path().apply {
                    moveTo(mx - mw * 0.82f, my + ry * 0.07f)
                    quadraticTo(mx, my - ry * 0.07f, mx + mw * 0.82f, my + ry * 0.07f)
                }
                drawPath(frownPath, color = ink, style = Stroke(width = lipStroke, cap = StrokeCap.Round))
            }
        }

        else -> {
            // Refined neutral closed lips (subtle cupid's bow + soft lower lip shadow)
            val neutralLip = Path().apply {
                moveTo(mx - mw * 0.78f, my + ry * 0.02f)
                quadraticTo(mx, my + ry * 0.055f, mx + mw * 0.78f, my + ry * 0.02f)
            }
            drawPath(neutralLip, color = ink, style = Stroke(width = lipStroke * 0.95f, cap = StrokeCap.Round))
            if (detailed) {
                drawLine(
                    color = softInk.copy(alpha = 0.35f),
                    start = Offset(mx - mw * 0.34f, my + ry * 0.11f),
                    end = Offset(mx + mw * 0.34f, my + ry * 0.11f),
                    strokeWidth = lipStroke * 0.55f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Draws a smooth Bezier-contoured anatomical limb segment (bicep/sleeve, forearm, thigh, calf/trouser)
 * with optional dark separator outline (`#12151C`, `1.2dp`) so overlapping limbs never merge into a flat white blob.
 */
fun DrawScope.drawSculptedBezierLimb(
    start: Offset,
    end: Offset,
    startRadius: Float,
    midRadius: Float,
    endRadius: Float,
    fillColor: Color,
    separatorColor: Color? = StudioSilhouettePalette.SeparatorDark,
    cuffFlareRatio: Float = 1.0f
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    if (len < 0.5f) {
        if (separatorColor != null) {
            drawCircle(color = separatorColor, radius = startRadius + 1.2.dp.toPx(), center = start)
        }
        drawCircle(color = fillColor, radius = startRadius, center = start)
        return
    }
    val ux = dx / len
    val uy = dy / len
    val nx = -uy
    val ny = ux

    val midPt = Offset(start.x + dx * 0.44f, start.y + dy * 0.44f)
    val endR = endRadius * cuffFlareRatio

    val limbPath = Path().apply {
        // Rounded proximal cap -> sculpted Bezier side 1 -> rounded distal cuff -> Bezier side 2
        val sL = Offset(start.x + nx * startRadius, start.y + ny * startRadius)
        val sR = Offset(start.x - nx * startRadius, start.y - ny * startRadius)
        val eL = Offset(end.x + nx * endR, end.y + ny * endR)
        val eR = Offset(end.x - nx * endR, end.y - ny * endR)
        val cL = Offset(midPt.x + nx * midRadius, midPt.y + ny * midRadius)
        val cR = Offset(midPt.x - nx * midRadius, midPt.y - ny * midRadius)

        moveTo(sL.x, sL.y)
        quadraticTo(cL.x, cL.y, eL.x, eL.y)
        quadraticTo(end.x + ux * endR * 0.65f, end.y + uy * endR * 0.65f, eR.x, eR.y)
        quadraticTo(cR.x, cR.y, sR.x, sR.y)
        quadraticTo(start.x - ux * startRadius * 0.72f, start.y - uy * startRadius * 0.72f, sL.x, sL.y)
        close()
    }

    if (separatorColor != null) {
        drawPath(
            path = limbPath,
            color = separatorColor,
            style = Stroke(width = 2.0.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
    }
    drawPath(path = limbPath, color = fillColor)
}

/**
 * Draws a sculpted 5-finger gesturing cartoon hand silhouette at [wrist] oriented along `(ux, uy)`.
 * Renders distinct fingers & thumb for `OPEN`, compact clenched knuckles for `FIST`,
 * extended index finger for `POINT`, and cupped grip for `PROP_GRIP`.
 */
fun DrawScope.drawSculptedSilhouetteHand(
    wrist: Offset,
    dirX: Float,
    dirY: Float,
    handScale: Float,
    handPose: HandPoseType,
    thumbSideSign: Float,
    fillColor: Color,
    separatorColor: Color? = StudioSilhouettePalette.SeparatorDark
) {
    val angleDeg = (atan2(dirY.toDouble(), dirX.toDouble()) * 180.0 / PI).toFloat() - 90f
    val r = handScale.coerceAtLeast(2.2f)
    val sepStroke = if (separatorColor != null) 1.5.dp.toPx() else 0f

    withTransform({
        translate(left = wrist.x, top = wrist.y)
        rotate(degrees = angleDeg, pivot = Offset.Zero)
    }) {
        when (handPose) {
            HandPoseType.FIST -> {
                val fistPath = Path().apply {
                    moveTo(-r * 0.86f, -r * 0.15f)
                    lineTo(r * 0.86f, -r * 0.15f)
                    cubicTo(r * 1.10f, r * 0.35f, r * 1.02f, r * 1.15f, r * 0.62f, r * 1.38f)
                    lineTo(-r * 0.62f, r * 1.38f)
                    cubicTo(-r * 1.02f, r * 1.15f, -r * 1.10f, r * 0.35f, -r * 0.86f, -r * 0.15f)
                    close()
                }
                if (separatorColor != null) {
                    drawPath(fistPath, color = separatorColor, style = Stroke(width = sepStroke, join = StrokeJoin.Round))
                }
                drawPath(fistPath, color = fillColor)
                // Tucked thumb nub
                val tx = thumbSideSign * r * 0.82f
                drawCircle(color = fillColor, radius = r * 0.42f, center = Offset(tx, r * 0.48f))
            }

            HandPoseType.POINT -> {
                // Palm + extended index finger + angled thumb
                val pointPath = Path().apply {
                    moveTo(-r * 0.72f, -r * 0.12f)
                    lineTo(r * 0.72f, -r * 0.12f)
                    cubicTo(r * 0.92f, r * 0.35f, r * 0.85f, r * 1.05f, r * 0.45f, r * 1.24f)
                    lineTo(-r * 0.45f, r * 1.24f)
                    cubicTo(-r * 0.85f, r * 1.05f, -r * 0.92f, r * 0.35f, -r * 0.72f, -r * 0.12f)
                    close()
                }
                val idxX = thumbSideSign * r * 0.34f
                val fingerStart = Offset(idxX, r * 0.90f)
                val fingerEnd = Offset(idxX + thumbSideSign * r * 0.12f, r * 2.55f)
                if (separatorColor != null) {
                    drawPath(pointPath, color = separatorColor, style = Stroke(width = sepStroke, join = StrokeJoin.Round))
                    drawLine(separatorColor, fingerStart, fingerEnd, strokeWidth = r * 0.56f + sepStroke, cap = StrokeCap.Round)
                }
                drawPath(pointPath, color = fillColor)
                drawLine(fillColor, fingerStart, fingerEnd, strokeWidth = r * 0.52f, cap = StrokeCap.Round)
                drawLine(
                    color = fillColor,
                    start = Offset(thumbSideSign * r * 0.62f, r * 0.32f),
                    end = Offset(thumbSideSign * r * 1.38f, r * 0.92f),
                    strokeWidth = r * 0.46f,
                    cap = StrokeCap.Round
                )
            }

            HandPoseType.PROP_GRIP -> {
                val gripPath = Path().apply {
                    moveTo(-r * 0.82f, -r * 0.12f)
                    lineTo(r * 0.82f, -r * 0.12f)
                    cubicTo(r * 1.12f, r * 0.40f, r * 1.05f, r * 1.28f, r * 0.55f, r * 1.52f)
                    lineTo(-r * 0.55f, r * 1.52f)
                    cubicTo(-r * 1.05f, r * 1.28f, -r * 1.12f, r * 0.40f, -r * 0.82f, -r * 0.12f)
                    close()
                }
                if (separatorColor != null) {
                    drawPath(gripPath, color = separatorColor, style = Stroke(width = sepStroke, join = StrokeJoin.Round))
                }
                drawPath(gripPath, color = fillColor)
                drawLine(
                    color = fillColor,
                    start = Offset(thumbSideSign * r * 0.65f, r * 0.25f),
                    end = Offset(thumbSideSign * r * 1.32f, r * 0.78f),
                    strokeWidth = r * 0.48f,
                    cap = StrokeCap.Round
                )
            }

            HandPoseType.OPEN -> {
                // Sculpted 5-finger open human palm (trapezoidal palm + distinct splayed thumb + 4 tapered fingers)
                val palmPath = Path().apply {
                    moveTo(-r * 0.68f, -r * 0.14f)
                    lineTo(r * 0.68f, -r * 0.14f)
                    cubicTo(r * 0.96f, r * 0.32f, r * 0.94f, r * 1.02f, r * 0.72f, r * 1.24f)
                    lineTo(-r * 0.72f, r * 1.24f)
                    cubicTo(-r * 0.94f, r * 1.02f, -r * 0.96f, r * 0.32f, -r * 0.68f, -r * 0.14f)
                    close()
                }
                val thumbStart = Offset(thumbSideSign * r * 0.64f, r * 0.38f)
                val thumbEnd = Offset(thumbSideSign * r * 1.48f, r * 1.06f)

                // 4 tapered fingers (Index, Middle, Ring, Pinky) with natural length cascade & slight splay
                val fingers = listOf(
                    Triple(thumbSideSign * 0.52f, 2.28f, 0.34f), // Index
                    Triple(thumbSideSign * 0.16f, 2.48f, 0.35f), // Middle
                    Triple(-thumbSideSign * 0.20f, 2.30f, 0.33f), // Ring
                    Triple(-thumbSideSign * 0.54f, 1.96f, 0.29f)  // Pinky
                )

                if (separatorColor != null) {
                    drawPath(palmPath, color = separatorColor, style = Stroke(width = sepStroke, join = StrokeJoin.Round))
                    drawLine(separatorColor, thumbStart, thumbEnd, strokeWidth = r * 0.42f + sepStroke * 0.8f, cap = StrokeCap.Round)
                    fingers.forEach { (fx, fy, fw) ->
                        drawLine(
                            color = separatorColor,
                            start = Offset(fx * r, r * 1.05f),
                            end = Offset(fx * r * 1.18f, fy * r),
                            strokeWidth = fw * r + sepStroke * 0.7f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawPath(palmPath, color = fillColor)
                drawLine(fillColor, thumbStart, thumbEnd, strokeWidth = r * 0.42f, cap = StrokeCap.Round)
                fingers.forEach { (fx, fy, fw) ->
                    drawLine(
                        color = fillColor,
                        start = Offset(fx * r, r * 1.02f),
                        end = Offset(fx * r * 1.18f, fy * r),
                        strokeWidth = fw * r,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

/**
 * Draws a distinct sculpted human shoe/foot silhouette (heel, arched instep, rounded toe box)
 * oriented cleanly for `FRONT`, `3/4 FRONT`, `SIDE`, and `BACK` poses.
 */
fun DrawScope.drawSculptedSilhouetteShoe(
    ankle: Offset,
    shinDirX: Float,
    shinDirY: Float,
    shoeScale: Float,
    shoeView: ShoeAngleView,
    fillColor: Color,
    separatorColor: Color? = StudioSilhouettePalette.SeparatorDark,
    flipHorizontal: Boolean = false
) {
    val r = shoeScale.coerceAtLeast(2.4f)
    val sepStroke = if (separatorColor != null) 1.5.dp.toPx() else 0f
    // Subtle shin tilt follow-through capped so standing feet always plant flat cleanly
    val rawShinTilt = (atan2(shinDirY.toDouble(), shinDirX.toDouble()) * 180.0 / PI).toFloat() - 90f
    val footTilt = (rawShinTilt * 0.42f).coerceIn(-38f, 38f)

    withTransform({
        translate(left = ankle.x, top = ankle.y)
        rotate(degrees = footTilt, pivot = Offset.Zero)
        if (flipHorizontal) {
            scale(scaleX = -1f, scaleY = 1f, pivot = Offset.Zero)
        }
    }) {
        val shoePath = when (shoeView) {
            ShoeAngleView.FRONT_OUTWARD_LEFT -> Path().apply {
                moveTo(r * 0.72f, -r * 0.35f)
                lineTo(r * 0.92f, r * 0.65f)
                quadraticTo(r * 0.85f, r * 1.08f, r * 0.15f, r * 1.10f)
                lineTo(-r * 1.48f, r * 1.08f)
                cubicTo(-r * 2.15f, r * 1.05f, -r * 2.18f, r * 0.32f, -r * 1.38f, r * 0.12f)
                quadraticTo(-r * 0.88f, -r * 0.04f, -r * 0.68f, -r * 0.35f)
                close()
            }
            ShoeAngleView.FRONT_OUTWARD_RIGHT -> Path().apply {
                moveTo(-r * 0.72f, -r * 0.35f)
                lineTo(-r * 0.92f, r * 0.65f)
                quadraticTo(-r * 0.85f, r * 1.08f, -r * 0.15f, r * 1.10f)
                lineTo(r * 1.48f, r * 1.08f)
                cubicTo(r * 2.15f, r * 1.05f, r * 2.18f, r * 0.32f, r * 1.38f, r * 0.12f)
                quadraticTo(r * 0.88f, -r * 0.04f, r * 0.68f, -r * 0.35f)
                close()
            }
            ShoeAngleView.PROFILE_RIGHT -> Path().apply {
                // Classic side-profile shoe: distinct heel -> arched instep -> rounded toe box
                moveTo(-r * 0.84f, -r * 0.35f)
                lineTo(-r * 1.06f, r * 0.86f)
                quadraticTo(-r * 1.02f, r * 1.14f, -r * 0.40f, r * 1.14f)
                lineTo(r * 2.02f, r * 1.12f)
                cubicTo(r * 2.66f, r * 1.08f, r * 2.70f, r * 0.28f, r * 1.88f, r * 0.14f)
                cubicTo(r * 1.24f, r * 0.04f, r * 0.88f, -r * 0.12f, r * 0.72f, -r * 0.38f)
                close()
            }
            ShoeAngleView.REAR_HEEL -> Path().apply {
                moveTo(-r * 0.85f, -r * 0.35f)
                lineTo(-r * 1.08f, r * 0.78f)
                quadraticTo(0f, r * 1.18f, r * 1.08f, r * 0.78f)
                lineTo(r * 0.85f, -r * 0.35f)
                close()
            }
        }
        if (separatorColor != null) {
            drawPath(shoePath, color = separatorColor, style = Stroke(width = sepStroke, join = StrokeJoin.Round))
        }
        drawPath(shoePath, color = fillColor)
    }
}

/**
 * Draws a sculpted sloped-shoulder kurta/tunic torso silhouette with natural trapezius collar,
 * subtle waist taper, and soft hem flare (never a boxy rectangle).
 */
fun DrawScope.drawSculptedKurtaTorsoSilhouette(
    leftShoulderX: Float,
    rightShoulderX: Float,
    waistHalf: Float,
    shoulderY: Float,
    hemY: Float,
    neckHalfW: Float,
    s: Float,
    isSide: Boolean,
    isKurtaLong: Boolean,
    fillColor: Color = StudioSilhouettePalette.PureWhite,
    separatorColor: Color? = StudioSilhouettePalette.SeparatorDark
) {
    val lSh = leftShoulderX
    val rSh = rightShoulderX
    val lWaist = if (isSide) -waistHalf * 0.84f else -waistHalf * 0.86f
    val rWaist = if (isSide) waistHalf * 0.96f else waistHalf * 0.86f
    val hemFlare = if (isKurtaLong) 1.16f else 1.02f
    val lHem = lWaist * hemFlare
    val rHem = rWaist * hemFlare
    val waistY = shoulderY + (hemY - shoulderY) * 0.54f

    // Sculpted neck column flaring smoothly into trapezius
    val neckPath = Path().apply {
        moveTo(-neckHalfW * 0.92f, shoulderY - 17f * s)
        lineTo(neckHalfW * 0.92f, shoulderY - 17f * s)
        cubicTo(neckHalfW * 0.96f, shoulderY - 7f * s, neckHalfW * 1.45f, shoulderY - 3f * s, rSh * 0.56f, shoulderY - 3f * s)
        lineTo(lSh * 0.56f, shoulderY - 3f * s)
        cubicTo(-neckHalfW * 1.45f, shoulderY - 3f * s, -neckHalfW * 0.96f, shoulderY - 7f * s, -neckHalfW * 0.92f, shoulderY - 17f * s)
        close()
    }

    // Sloped-shoulder kurta/tunic torso body
    val torsoPath = Path().apply {
        moveTo(lSh, shoulderY + 1.5f * s)
        // Natural trapezius shoulder slope into neck base
        quadraticTo(lSh * 0.52f, shoulderY - 4.8f * s, -neckHalfW * 1.05f, shoulderY - 6.2f * s)
        quadraticTo(0f, shoulderY - 4.5f * s, neckHalfW * 1.05f, shoulderY - 6.2f * s)
        quadraticTo(rSh * 0.52f, shoulderY - 4.8f * s, rSh, shoulderY + 1.5f * s)
        // Right side ribcage -> subtle waist taper -> kurta hem flare
        cubicTo(rSh * 0.98f, shoulderY + 15f * s, rWaist * 1.06f, waistY - 4f * s, rWaist, waistY)
        cubicTo(rWaist * 1.02f, waistY + (hemY - waistY) * 0.45f, rHem * 1.02f, hemY - 4f * s, rHem, hemY)
        // Crisp kurta bottom hem curve
        quadraticTo(0f, hemY + 3.2f * s, lHem, hemY)
        // Left kurta hem -> waist -> left shoulder
        cubicTo(lHem * 1.02f, hemY - 4f * s, lWaist * 1.02f, waistY + (hemY - waistY) * 0.45f, lWaist, waistY)
        cubicTo(lWaist * 1.06f, waistY - 4f * s, lSh * 0.98f, shoulderY + 15f * s, lSh, shoulderY + 1.5f * s)
        close()
    }

    if (separatorColor != null) {
        drawPath(torsoPath, color = separatorColor, style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round))
    }
    drawPath(neckPath, color = fillColor)
    drawPath(torsoPath, color = fillColor)
}
