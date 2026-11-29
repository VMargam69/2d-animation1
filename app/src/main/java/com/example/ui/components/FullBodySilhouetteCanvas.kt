package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.engine.CharacterAngleSystem
import com.example.engine.FullBodyAnimationCatalog
import com.example.engine.FullBodyAnimationDef
import com.example.engine.FullBodyMotionSample
import com.example.engine.FullBodySilhouetteStyle
import com.example.model.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Ultra-lightweight, zero-recomposition live-animated white silhouette renderer for the
 * 5-Orientation Full-Body Animation Library grid.
 *
 * Reads [clockSecondsProvider] ONLY inside the Compose [Canvas] draw phase so scrolling
 * 160+ animated cards stays locked at 60fps with zero external GIFs and zero broken images.
 */
@Composable
fun FullBodySilhouetteCanvas(
    definition: FullBodyAnimationDef,
    orientation: CharacterOrientation,
    clockSecondsProvider: () -> Float,
    speedMultiplier: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val clockSec = clockSecondsProvider()
        val cycleSec = (definition.defaultDurationFrames.coerceAtLeast(14) / 24f) / speedMultiplier.coerceIn(0.4f, 2.5f)
        val rawPhase = if (cycleSec > 0.05f) clockSec / cycleSec else 0f
        val phase = ((rawPhase % 1f) + 1f) % 1f
        val sample = FullBodyAnimationCatalog.evaluate(definition, phase, orientation)

        if (sample.silhouetteStyle == FullBodySilhouetteStyle.FACE_CLOSEUP) {
            drawFaceCloseupSilhouette(sample, orientation)
        } else {
            drawFullBodyAnatomicalSilhouette(sample, orientation)
        }
    }
}

private val SilhouettePureWhite = Color(0xFFF8FAFC)
private val SilhouetteNearWhite = Color(0xFFEDF2F7)
private val SilhouetteFarDepth = Color(0xFFB8C4D4)
private val SilhouetteFeatureDark = Color(0xFF141820)
private val SilhouettePropAccent = Color(0xFFD8E4F2)
private val SilhouetteGroundHint = Color(0x3394A3B8)

private fun DrawScope.drawFullBodyAnatomicalSilhouette(
    sample: FullBodyMotionSample,
    orientation: CharacterOrientation
) {
    val minDim = min(size.width, size.height)
    val isReclining = abs(sample.bodyTiltDeg) > 45f || sample.silhouetteStyle == FullBodySilhouetteStyle.RECLINING_BACK
    val scale = (minDim / if (isReclining) 235f else 208f)
    val cx = size.width * 0.50f
    val cy = size.height * when {
        isReclining -> 0.58f
        sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_FLOOR -> 0.56f
        sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_CHAIR -> 0.54f
        else -> 0.54f
    }

    val profile = CharacterAngleSystem.profileFor(orientation, HumanBuildType.ATHLETIC)
    val isSide = orientation == CharacterOrientation.SIDE
    val isBack = !profile.showsFace

    // Subtle ground reference line beneath character feet/body
    val groundY = if (isReclining) cy + 32f * scale else cy + 86f * scale
    drawLine(
        color = SilhouetteGroundHint,
        start = Offset(cx - 46f * scale, groundY),
        end = Offset(cx + 46f * scale, groundY),
        strokeWidth = (1.6f * scale).coerceAtLeast(1f),
        cap = StrokeCap.Round
    )

    // Optional minimalist chair/stool cue for seated poses
    if (sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_CHAIR) {
        val seatY = cy + 34f * scale
        drawLine(
            color = Color(0x4D94A3B8),
            start = Offset(cx - 22f * scale, seatY),
            end = Offset(cx + 22f * scale, seatY),
            strokeWidth = (2.4f * scale).coerceAtLeast(1.5f),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x3894A3B8),
            start = Offset(cx - 16f * scale, seatY),
            end = Offset(cx - 16f * scale, groundY),
            strokeWidth = (2.0f * scale).coerceAtLeast(1.2f),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x3894A3B8),
            start = Offset(cx + 16f * scale, seatY),
            end = Offset(cx + 16f * scale, groundY),
            strokeWidth = (2.0f * scale).coerceAtLeast(1.2f),
            cap = StrokeCap.Round
        )
    }

    val lShoulderX = profile.leftShoulderX * scale
    val rShoulderX = profile.rightShoulderX * scale
    val lHipX = profile.leftHipX * scale
    val rHipX = profile.rightHipX * scale
    val waistHalf = profile.waistHalfWidth * scale
    val shoulderY = -30f * scale
    val hipY = 18f * scale

    val leftArmColor = if (profile.leftArmDepthShade < 0.92f) SilhouetteFarDepth else SilhouettePureWhite
    val rightArmColor = if (profile.rightArmDepthShade < 0.92f) SilhouetteFarDepth else SilhouettePureWhite
    val leftLegColor = if (profile.leftLegDepthShade < 0.92f) SilhouetteFarDepth else SilhouettePureWhite
    val rightLegColor = if (profile.rightLegDepthShade < 0.92f) SilhouetteFarDepth else SilhouettePureWhite

    withTransform({
        translate(left = cx, top = cy + sample.bodyBobY * scale)
        rotate(degrees = sample.bodyTiltDeg, pivot = Offset.Zero)
        scale(scaleX = sample.squashX, scaleY = sample.squashY, pivot = Offset.Zero)
    }) {
        // 1. Far arm behind torso
        if (profile.leftArmBehindTorso) {
            drawSilhouetteArm(
                ox = lShoulderX,
                oy = shoulderY,
                upperDeg = sample.leftArmDeg,
                forearmDeg = sample.leftForearmDeg,
                s = scale,
                color = leftArmColor,
                propHint = null
            )
        }
        if (profile.rightArmBehindTorso) {
            drawSilhouetteArm(
                ox = rShoulderX,
                oy = shoulderY,
                upperDeg = sample.rightArmDeg,
                forearmDeg = sample.rightForearmDeg,
                s = scale,
                color = rightArmColor,
                propHint = if (sample.propHint == "reins" || sample.propHint == "steering") sample.propHint else null
            )
        }

        // 2. Pelvis connector + Far leg -> Near leg
        drawRoundRect(
            color = SilhouetteNearWhite,
            topLeft = Offset(-waistHalf * 0.96f, 10f * scale),
            size = Size(waistHalf * 1.92f, 16f * scale),
            cornerRadius = CornerRadius(8f * scale, 8f * scale)
        )

        val leftLegFirst = profile.leftLegDepthShade <= profile.rightLegDepthShade
        if (leftLegFirst) {
            drawSilhouetteLeg(lHipX, hipY, sample.leftLegDeg, sample.leftKneeDeg, scale, leftLegColor, isSide)
            drawSilhouetteLeg(rHipX, hipY, sample.rightLegDeg, sample.rightKneeDeg, scale, rightLegColor, isSide)
        } else {
            drawSilhouetteLeg(rHipX, hipY, sample.rightLegDeg, sample.rightKneeDeg, scale, rightLegColor, isSide)
            drawSilhouetteLeg(lHipX, hipY, sample.leftLegDeg, sample.leftKneeDeg, scale, leftLegColor, isSide)
        }

        // 3. Sculpted anatomical torso silhouette
        val torsoPath = Path().apply {
            val lTop = lShoulderX * 1.02f
            val rTop = rShoulderX * 1.02f
            val lWaist = -waistHalf * 0.88f
            val rWaist = waistHalf * 0.88f
            val lHem = -waistHalf * 1.02f
            val rHem = waistHalf * 1.02f
            moveTo(lTop, -35f * scale)
            quadraticTo(0f, -40f * scale, rTop, -35f * scale)
            cubicTo(rTop * 1.04f, -14f * scale, rWaist * 1.04f, 0f, rWaist, 8f * scale)
            lineTo(rHem, 21f * scale)
            quadraticTo(0f, 25f * scale, lHem, 21f * scale)
            lineTo(lWaist, 8f * scale)
            cubicTo(lWaist * 1.04f, 0f, lTop * 1.04f, -14f * scale, lTop, -35f * scale)
            close()
        }
        drawPath(torsoPath, color = SilhouettePureWhite)

        // Subtle neck column
        val neckW = (if (isSide) 6.5f else 7.2f) * scale
        drawRoundRect(
            color = SilhouettePureWhite,
            topLeft = Offset(-neckW, -50f * scale),
            size = Size(neckW * 2f, 18f * scale),
            cornerRadius = CornerRadius(4f * scale, 4f * scale)
        )

        // 4. Head silhouette (5-angle accurate, with subtle inner face cues on front/3Q/side, clean blank on back)
        withTransform({
            translate(left = 0f, top = -50f * scale)
            rotate(degrees = sample.headNodDeg, pivot = Offset.Zero)
        }) {
            val headW = (if (isSide) 16.5f else 18.2f) * scale
            val headH = 21.5f * scale
            drawOval(
                color = SilhouettePureWhite,
                topLeft = Offset(-headW, -headH * 1.85f),
                size = Size(headW * 2f, headH * 2f)
            )
            // Subtle nose silhouette bump in SIDE view
            if (isSide) {
                val nose = Path().apply {
                    moveTo(headW * 0.85f, -headH * 1.02f)
                    lineTo(headW * 1.24f, -headH * 0.78f)
                    lineTo(headW * 0.85f, -headH * 0.62f)
                    close()
                }
                drawPath(nose, color = SilhouettePureWhite)
            }
            // Minimal dark-cutout face hints so expressions & talking read cleanly on front/3Q/side
            if (!isBack) {
                val fx = profile.faceShiftX * scale * 0.72f
                val eyeY = -headH * 0.96f
                if (isSide) {
                    val ex = headW * 0.56f
                    if (sample.blinkClosed) {
                        drawLine(SilhouetteFeatureDark, Offset(ex - 2.6f * scale, eyeY), Offset(ex + 2.6f * scale, eyeY), strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
                    } else {
                        drawCircle(SilhouetteFeatureDark, radius = 2.0f * scale, center = Offset(ex, eyeY))
                    }
                    val mouthY = -headH * 0.45f
                    if (sample.mouthOpen > 0.18f) {
                        drawOval(
                            color = SilhouetteFeatureDark,
                            topLeft = Offset(headW * 0.48f, mouthY - 1.5f * scale),
                            size = Size(4.4f * scale, (2.2f + sample.mouthOpen * 4.0f) * scale)
                        )
                    }
                } else {
                    val eyeSpread = (if (orientation == CharacterOrientation.THREE_QUARTER_FRONT) 6.2f else 6.8f) * scale
                    val gx = sample.gazeX * 1.8f * scale
                    val gy = sample.gazeY * 1.5f * scale
                    if (sample.blinkClosed) {
                        drawLine(SilhouetteFeatureDark, Offset(fx - eyeSpread - 2.5f * scale, eyeY), Offset(fx - eyeSpread + 2.5f * scale, eyeY), strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
                        drawLine(SilhouetteFeatureDark, Offset(fx + eyeSpread - 2.5f * scale, eyeY), Offset(fx + eyeSpread + 2.5f * scale, eyeY), strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
                    } else {
                        drawCircle(SilhouetteFeatureDark, radius = 1.9f * scale, center = Offset(fx - eyeSpread + gx, eyeY + gy))
                        drawCircle(SilhouetteFeatureDark, radius = 1.9f * scale, center = Offset(fx + eyeSpread + gx, eyeY + gy))
                    }
                    val mouthY = -headH * 0.44f
                    if (sample.mouthOpen > 0.16f) {
                        val mh = (2.0f + sample.mouthOpen * 4.2f) * scale
                        drawOval(
                            color = SilhouetteFeatureDark,
                            topLeft = Offset(fx - 4.0f * scale, mouthY - mh * 0.45f),
                            size = Size(8.0f * scale, mh)
                        )
                    } else if (sample.happySmile) {
                        val smile = Path().apply {
                            moveTo(fx - 4.4f * scale, mouthY - 0.8f * scale)
                            quadraticTo(fx, mouthY + 3.2f * scale, fx + 4.4f * scale, mouthY - 0.8f * scale)
                        }
                        drawPath(smile, color = SilhouetteFeatureDark, style = Stroke(width = 1.6f * scale, cap = StrokeCap.Round))
                    }
                }
            }

            // Head-mounted props (Water Matka / Basket on Head)
            if (sample.propHint == "matka_head" || sample.propHint == "box_head") {
                drawHeadPropSilhouette(sample.propHint, headH, scale)
            }
        }

        // 5. Near arms in front of torso (with prop silhouette on primary hand)
        val rightProp = sample.propHint?.takeIf { it != "matka_head" && it != "box_head" && it != "bori" && it != "matka" }
        val leftProp = sample.propHint?.takeIf { it == "bori" || it == "matka" || it == "baby" || it == "plate" }

        if (!profile.leftArmBehindTorso) {
            drawSilhouetteArm(
                ox = lShoulderX,
                oy = shoulderY,
                upperDeg = sample.leftArmDeg,
                forearmDeg = sample.leftForearmDeg,
                s = scale,
                color = leftArmColor,
                propHint = leftProp
            )
        }
        if (!profile.rightArmBehindTorso) {
            drawSilhouetteArm(
                ox = rShoulderX,
                oy = shoulderY,
                upperDeg = sample.rightArmDeg,
                forearmDeg = sample.rightForearmDeg,
                s = scale,
                color = rightArmColor,
                propHint = rightProp
            )
        }
    }
}

private fun DrawScope.drawSilhouetteArm(
    ox: Float,
    oy: Float,
    upperDeg: Float,
    forearmDeg: Float,
    s: Float,
    color: Color,
    propHint: String?
) {
    val upperLen = 27f * s
    val foreLen = 23f * s
    val upperW = 5.6f * s
    val elbowW = 4.4f * s
    val wristW = 3.2f * s

    withTransform({
        translate(left = ox, top = oy)
        rotate(degrees = upperDeg, pivot = Offset.Zero)
    }) {
        // Seamless deltoid shoulder cap
        drawCircle(color = color, radius = upperW * 0.96f, center = Offset.Zero)
        // Tapered upper arm
        val upperPath = Path().apply {
            moveTo(-upperW, 0f)
            lineTo(upperW, 0f)
            lineTo(elbowW, upperLen)
            lineTo(-elbowW, upperLen)
            close()
        }
        drawPath(upperPath, color = color)
        drawCircle(color = color, radius = elbowW, center = Offset(0f, upperLen))

        // Forearm + Hand
        withTransform({
            translate(left = 0f, top = upperLen)
            rotate(degrees = forearmDeg, pivot = Offset.Zero)
        }) {
            val forePath = Path().apply {
                moveTo(-elbowW * 0.96f, 0f)
                lineTo(elbowW * 0.96f, 0f)
                lineTo(wristW, foreLen)
                lineTo(-wristW, foreLen)
                close()
            }
            drawPath(forePath, color = color)
            drawOval(
                color = color,
                topLeft = Offset(-4.0f * s, foreLen - 1.5f * s),
                size = Size(8.0f * s, 9.5f * s)
            )

            // Crisp minimalist white prop silhouette attached directly at wrist socket
            if (propHint != null) {
                drawHandPropSilhouette(propHint, 0f, foreLen + 4f * s, s)
            }
        }
    }
}

private fun DrawScope.drawSilhouetteLeg(
    ox: Float,
    oy: Float,
    thighDeg: Float,
    kneeDeg: Float,
    s: Float,
    color: Color,
    isSide: Boolean
) {
    val thighLen = 30f * s
    val shinLen = 29f * s
    val hipW = 7.0f * s
    val kneeW = 5.2f * s
    val ankleW = 3.6f * s

    withTransform({
        translate(left = ox, top = oy)
        rotate(degrees = thighDeg, pivot = Offset.Zero)
    }) {
        drawCircle(color = color, radius = hipW * 0.92f, center = Offset.Zero)
        val thighPath = Path().apply {
            moveTo(-hipW, 0f)
            lineTo(hipW, 0f)
            lineTo(kneeW, thighLen)
            lineTo(-kneeW, thighLen)
            close()
        }
        drawPath(thighPath, color = color)
        drawCircle(color = color, radius = kneeW, center = Offset(0f, thighLen))

        withTransform({
            translate(left = 0f, top = thighLen)
            rotate(degrees = kneeDeg, pivot = Offset.Zero)
        }) {
            val shinPath = Path().apply {
                moveTo(-kneeW * 0.95f, 0f)
                lineTo(kneeW * 0.95f, 0f)
                lineTo(ankleW, shinLen)
                lineTo(-ankleW, shinLen)
                close()
            }
            drawPath(shinPath, color = color)
            // Foot silhouette (extends forward cleanly in Side/3Q views)
            val footLeft = if (isSide) -4.5f * s else -5.5f * s
            val footW = if (isSide) 16.5f * s else 12.5f * s
            drawRoundRect(
                color = color,
                topLeft = Offset(footLeft, shinLen - 2f * s),
                size = Size(footW, 7.2f * s),
                cornerRadius = CornerRadius(3.6f * s, 3.6f * s)
            )
        }
    }
}

private fun DrawScope.drawHeadPropSilhouette(propHint: String, headH: Float, s: Float) {
    if (propHint == "matka_head") {
        drawOval(
            color = SilhouettePropAccent,
            topLeft = Offset(-13f * s, -headH * 1.85f - 21f * s),
            size = Size(26f * s, 22f * s)
        )
        drawRoundRect(
            color = SilhouettePropAccent,
            topLeft = Offset(-7.5f * s, -headH * 1.85f - 25f * s),
            size = Size(15f * s, 5f * s),
            cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
        )
    } else {
        drawRoundRect(
            color = SilhouettePropAccent,
            topLeft = Offset(-16f * s, -headH * 1.85f - 14f * s),
            size = Size(32f * s, 14f * s),
            cornerRadius = CornerRadius(4f * s, 4f * s)
        )
    }
}

private fun DrawScope.drawHandPropSilhouette(propHint: String, x: Float, y: Float, s: Float) {
    val strokeW = (2.6f * s).coerceAtLeast(1.6f)
    when (propHint) {
        "axe" -> {
            drawLine(SilhouettePropAccent, Offset(x, y - 16f * s), Offset(x, y + 24f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            val blade = Path().apply {
                moveTo(x, y + 16f * s)
                lineTo(x + 12f * s, y + 12f * s)
                lineTo(x + 12f * s, y + 25f * s)
                lineTo(x, y + 22f * s)
                close()
            }
            drawPath(blade, SilhouettePropAccent)
        }
        "sword" -> {
            drawLine(SilhouettePropAccent, Offset(x, y - 4f * s), Offset(x + 28f * s, y + 20f * s), strokeWidth = strokeW * 1.25f, cap = StrokeCap.Round)
            drawLine(SilhouettePropAccent, Offset(x - 4f * s, y + 4f * s), Offset(x + 6f * s, y - 4f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "stick", "broom", "oar", "hal" -> {
            drawLine(SilhouettePropAccent, Offset(x - 4f * s, y - 18f * s), Offset(x + 10f * s, y + 32f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            if (propHint == "broom" || propHint == "oar") {
                drawOval(SilhouettePropAccent, Offset(x + 4f * s, y + 26f * s), Size(11f * s, 14f * s))
            }
        }
        "lantern", "torch", "mashaal" -> {
            drawLine(SilhouettePropAccent, Offset(x, y), Offset(x, y + 14f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawRoundRect(SilhouettePropAccent, Offset(x - 6f * s, y + 12f * s), Size(12f * s, 15f * s), CornerRadius(3f * s, 3f * s))
        }
        "phone" -> {
            drawRoundRect(SilhouettePropAccent, Offset(x - 4.5f * s, y - 8f * s), Size(9f * s, 14f * s), CornerRadius(2f * s, 2f * s))
        }
        "cup" -> {
            drawRoundRect(SilhouettePropAccent, Offset(x - 5f * s, y - 4f * s), Size(10f * s, 11f * s), CornerRadius(2f * s, 2f * s))
        }
        "plate" -> {
            drawOval(SilhouettePropAccent, Offset(x - 13f * s, y - 3f * s), Size(26f * s, 7f * s))
        }
        "bori", "matka" -> {
            drawOval(SilhouettePropAccent, Offset(x - 13f * s, y - 14f * s), Size(26f * s, 24f * s))
        }
        "box", "bag" -> {
            drawRoundRect(SilhouettePropAccent, Offset(x - 10f * s, y + 2f * s), Size(20f * s, 16f * s), CornerRadius(3f * s, 3f * s))
        }
        "steering" -> {
            drawCircle(SilhouettePropAccent, radius = 11f * s, center = Offset(x + 4f * s, y), style = Stroke(width = strokeW))
        }
        "gun" -> {
            drawLine(SilhouettePropAccent, Offset(x, y), Offset(x + 22f * s, y), strokeWidth = strokeW * 1.4f, cap = StrokeCap.Round)
            drawLine(SilhouettePropAccent, Offset(x + 2f * s, y), Offset(x, y + 8f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "bow" -> {
            val arc = Path().apply {
                moveTo(x + 4f * s, y - 18f * s)
                quadraticTo(x + 18f * s, y, x + 4f * s, y + 18f * s)
            }
            drawPath(arc, SilhouettePropAccent, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            drawLine(SilhouettePropAccent, Offset(x - 8f * s, y), Offset(x + 22f * s, y), strokeWidth = strokeW * 0.75f)
        }
        "hammer" -> {
            drawLine(SilhouettePropAccent, Offset(x, y - 6f * s), Offset(x + 16f * s, y + 12f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawRoundRect(SilhouettePropAccent, Offset(x + 11f * s, y + 6f * s), Size(11f * s, 7f * s), CornerRadius(2f * s, 2f * s))
        }
        "baby" -> {
            drawOval(SilhouettePropAccent, Offset(x - 12f * s, y - 6f * s), Size(24f * s, 13f * s))
            drawCircle(SilhouettePropAccent, radius = 5.5f * s, center = Offset(x - 10f * s, y - 2f * s))
        }
        "ball" -> {
            drawCircle(SilhouettePropAccent, radius = 7.5f * s, center = Offset(x + 6f * s, y + 2f * s))
        }
        "umbrella" -> {
            drawLine(SilhouettePropAccent, Offset(x, y), Offset(x, y - 24f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            val canopy = Path().apply {
                moveTo(x - 20f * s, y - 22f * s)
                quadraticTo(x, y - 36f * s, x + 20f * s, y - 22f * s)
                close()
            }
            drawPath(canopy, SilhouettePropAccent)
        }
        "book" -> {
            drawRoundRect(SilhouettePropAccent, Offset(x - 9f * s, y - 6f * s), Size(18f * s, 13f * s), CornerRadius(2f * s, 2f * s))
        }
        "guitar" -> {
            drawOval(SilhouettePropAccent, Offset(x - 10f * s, y - 6f * s), Size(18f * s, 14f * s))
            drawLine(SilhouettePropAccent, Offset(x + 6f * s, y - 2f * s), Offset(x + 24f * s, y - 10f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "dhol" -> {
            drawRoundRect(SilhouettePropAccent, Offset(x - 12f * s, y - 8f * s), Size(24f * s, 16f * s), CornerRadius(5f * s, 5f * s))
        }
        else -> Unit
    }
}

/**
 * Crisp close-up animated white face silhouette (used for `Eyeblink` and
 * `Laughing Slightly No Movement`, matching the dedicated face-closeup silhouette cards).
 */
private fun DrawScope.drawFaceCloseupSilhouette(
    sample: FullBodyMotionSample,
    orientation: CharacterOrientation
) {
    val minDim = min(size.width, size.height)
    val s = minDim / 110f
    val cx = size.width * 0.50f
    val cy = size.height * 0.52f
    val isBack = orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK
    val isSide = orientation == CharacterOrientation.SIDE
    val shiftX = when (orientation) {
        CharacterOrientation.FRONT -> 0f
        CharacterOrientation.THREE_QUARTER_FRONT -> 5.5f * s
        CharacterOrientation.SIDE -> 10.5f * s
        CharacterOrientation.THREE_QUARTER_BACK -> -5.5f * s
        CharacterOrientation.BACK -> 0f
    }

    withTransform({
        translate(left = cx, top = cy + sample.bodyBobY * s * 0.5f)
        rotate(degrees = sample.headNodDeg, pivot = Offset.Zero)
    }) {
        val hw = (if (isSide) 24f else 27f) * s
        val hh = 31f * s
        // Hair crest + face oval silhouette
        drawOval(
            color = SilhouettePureWhite,
            topLeft = Offset(-hw * 1.06f, -hh * 1.12f),
            size = Size(hw * 2.12f, hh * 1.15f)
        )
        drawOval(
            color = SilhouettePureWhite,
            topLeft = Offset(-hw, -hh * 0.92f),
            size = Size(hw * 2f, hh * 1.88f)
        )
        // Ears
        if (!isSide) {
            drawOval(SilhouettePureWhite, Offset(-hw - 4.5f * s, -4f * s), Size(7f * s, 13f * s))
            drawOval(SilhouettePureWhite, Offset(hw - 2.5f * s, -4f * s), Size(7f * s, 13f * s))
        }
        if (isBack) return@withTransform

        // Expressive animated eyebrows, eyes (live blink!), and smiling/laughing mouth
        val eyeY = -4f * s
        val browY = -13f * s
        val eyeSpread = (if (orientation == CharacterOrientation.THREE_QUARTER_FRONT) 9.5f else 11.0f) * s
        val eyePositions = if (isSide) listOf(shiftX + 5f * s) else listOf(shiftX - eyeSpread, shiftX + eyeSpread)

        eyePositions.forEach { ex ->
            // Eyebrow
            drawLine(
                color = SilhouetteFeatureDark,
                start = Offset(ex - 5.2f * s, browY),
                end = Offset(ex + 5.2f * s, browY - (if (sample.happySmile) 1.6f else 0f) * s),
                strokeWidth = 2.6f * s,
                cap = StrokeCap.Round
            )
            // Eye (blink vs happy arc vs open)
            if (sample.blinkClosed) {
                val closedPath = Path().apply {
                    moveTo(ex - 5.0f * s, eyeY)
                    quadraticTo(ex, eyeY + 3.2f * s, ex + 5.0f * s, eyeY)
                }
                drawPath(closedPath, SilhouetteFeatureDark, style = Stroke(width = 2.6f * s, cap = StrokeCap.Round))
            } else if (sample.eyeOverride == EyeShapeOverride.HAPPY_ARC || sample.happySmile) {
                val arcPath = Path().apply {
                    moveTo(ex - 4.8f * s, eyeY + 1.5f * s)
                    quadraticTo(ex, eyeY - 4.4f * s, ex + 4.8f * s, eyeY + 1.5f * s)
                }
                drawPath(arcPath, SilhouetteFeatureDark, style = Stroke(width = 2.6f * s, cap = StrokeCap.Round))
            } else {
                drawCircle(SilhouetteFeatureDark, radius = 3.2f * s, center = Offset(ex, eyeY))
            }
        }

        // Mouth
        val mouthX = shiftX
        val mouthY = 14.5f * s
        if (sample.mouthOpen > 0.16f) {
            val mh = (4.5f + sample.mouthOpen * 7.5f) * s
            drawOval(
                color = SilhouetteFeatureDark,
                topLeft = Offset(mouthX - 8.5f * s, mouthY - mh * 0.4f),
                size = Size(17f * s, mh)
            )
        } else if (sample.happySmile) {
            val smile = Path().apply {
                moveTo(mouthX - 9.0f * s, mouthY - 1.5f * s)
                quadraticTo(mouthX, mouthY + 6.8f * s, mouthX + 9.0f * s, mouthY - 1.5f * s)
            }
            drawPath(smile, SilhouetteFeatureDark, style = Stroke(width = 2.6f * s, cap = StrokeCap.Round))
        } else {
            drawLine(
                color = SilhouetteFeatureDark,
                start = Offset(mouthX - 6.5f * s, mouthY),
                end = Offset(mouthX + 6.5f * s, mouthY),
                strokeWidth = 2.4f * s,
                cap = StrokeCap.Round
            )
        }
    }
}
