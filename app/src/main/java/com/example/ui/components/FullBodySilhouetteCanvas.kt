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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.engine.CharacterAngleSystem
import com.example.engine.FullBodyAnimCategory
import com.example.engine.FullBodyAnimationCatalog
import com.example.engine.FullBodyAnimationDef
import com.example.engine.FullBodyMotionSample
import com.example.engine.FullBodySilhouetteStyle
import com.example.engine.ShoeAngleView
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
 * Renders studio-grade sculpted 2D human silhouettes (~1:6.5 head-to-body ratio, wavy hair + ears,
 * sloped-shoulder kurta/tunic + tapered trousers, 5-finger hands, distinct shoes, and crisp dark
 * depth-overlap contours) completely offline inside Compose [Canvas] draw phase for 60fps scrolling.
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
            drawFaceCloseupSilhouette(definition, sample, orientation)
        } else {
            drawFullBodyAnatomicalSilhouette(definition, sample, orientation)
        }
    }
}

private fun fkEnd(origin: Offset, length: Float, angleDeg: Float): Offset {
    val rad = angleDeg * (PI / 180.0)
    return Offset(
        x = origin.x - sin(rad).toFloat() * length,
        y = origin.y + cos(rad).toFloat() * length
    )
}

private fun DrawScope.drawFullBodyAnatomicalSilhouette(
    definition: FullBodyAnimationDef,
    sample: FullBodyMotionSample,
    orientation: CharacterOrientation
) {
    val minDim = min(size.width, size.height)
    val isReclining = abs(sample.bodyTiltDeg) > 45f || sample.silhouetteStyle == FullBodySilhouetteStyle.RECLINING_BACK
    val scale = minDim / if (isReclining) 232f else 198f
    val cx = size.width * 0.50f
    val cy = size.height * when {
        isReclining -> 0.56f
        sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_FLOOR -> 0.54f
        sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_CHAIR -> 0.52f
        else -> 0.51f
    }

    val profile = CharacterAngleSystem.profileFor(orientation, HumanBuildType.ATHLETIC)
    val isSide = orientation == CharacterOrientation.SIDE
    val isBack = !profile.showsFace

    // Minimalist chair/stool cue ONLY for seated-chair poses (no heavy ground bar under standing shoes)
    if (sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_CHAIR) {
        val seatY = cy + 32f * scale
        val chairBottomY = cy + 84f * scale
        drawLine(
            color = Color(0x4D94A3B8),
            start = Offset(cx - 21f * scale, seatY),
            end = Offset(cx + 21f * scale, seatY),
            strokeWidth = (2.2f * scale).coerceAtLeast(1.4f),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x3694A3B8),
            start = Offset(cx - 15f * scale, seatY),
            end = Offset(cx - 15f * scale, chairBottomY),
            strokeWidth = (1.8f * scale).coerceAtLeast(1.1f),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x3694A3B8),
            start = Offset(cx + 15f * scale, seatY),
            end = Offset(cx + 15f * scale, chairBottomY),
            strokeWidth = (1.8f * scale).coerceAtLeast(1.1f),
            cap = StrokeCap.Round
        )
    }

    // Dynamic arm Z-order & subtle anatomical shoulder follow-through
    val armLayering = CharacterAngleSystem.resolveArmLayering(
        profile = profile,
        leftArmDeg = sample.leftArmDeg,
        rightArmDeg = sample.rightArmDeg,
        leftForearmDeg = sample.leftForearmDeg,
        rightForearmDeg = sample.rightForearmDeg
    )
    val leftShoulderFollow = CharacterAngleSystem.computeShoulderFollowThrough(orientation, sample.leftArmDeg, scale)
    val rightShoulderFollow = CharacterAngleSystem.computeShoulderFollowThrough(orientation, sample.rightArmDeg, scale)

    // Refined human ~1:6.5 anatomical landmarks (sloped shoulders, natural waist, proportional thighs/shins)
    val lShoulderX = profile.leftShoulderX * 0.78f * scale
    val rShoulderX = profile.rightShoulderX * 0.78f * scale
    val lHipX = profile.leftHipX * 0.86f * scale
    val rHipX = profile.rightHipX * 0.86f * scale
    val waistHalf = profile.waistHalfWidth * 0.84f * scale
    val shoulderY = -39f * scale
    val hipY = 14f * scale

    // Use flowing kurta tunic on standing/talking/village/emotion poses; sleeker tunic on active stride/jump/kick poses
    val idLower = definition.id.lowercase()
    val isDynamicLocomotion = idLower.contains("walk") || idLower.contains("run") ||
        idLower.contains("jog") || idLower.contains("jump") || idLower.contains("kick") ||
        idLower.contains("sprint") || idLower.contains("climb") || idLower.contains("crawl") ||
        definition.category == FullBodyAnimCategory.ACTION
    val isKurtaLong = !isDynamicLocomotion && !isReclining
    val hemY = if (isKurtaLong) 27f * scale else 18f * scale

    val isFrontOrBack = orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK
    val leftArmColor = if (profile.leftArmDepthShade < 0.92f) StudioSilhouettePalette.BackLimbWhite else StudioSilhouettePalette.PureWhite
    val rightArmColor = if (profile.rightArmDepthShade < 0.92f) StudioSilhouettePalette.BackLimbWhite else StudioSilhouettePalette.PureWhite
    val leftLegColor = if (
        profile.leftLegDepthShade < 0.92f || (isFrontOrBack && sample.leftLegDepthBias < -0.18f)
    ) StudioSilhouettePalette.BackLimbWhite else StudioSilhouettePalette.PureWhite
    val rightLegColor = if (
        profile.rightLegDepthShade < 0.92f || (isFrontOrBack && sample.rightLegDepthBias < -0.18f)
    ) StudioSilhouettePalette.BackLimbWhite else StudioSilhouettePalette.PureWhite

    val leftThumbSign = if (CharacterAngleSystem.resolveHandMirrorThumb(orientation, isLeftArm = true)) 1f else -1f
    val rightThumbSign = if (CharacterAngleSystem.resolveHandMirrorThumb(orientation, isLeftArm = false)) 1f else -1f

    withTransform({
        translate(left = cx, top = cy + sample.bodyBobY * scale)
        rotate(degrees = sample.bodyTiltDeg, pivot = Offset.Zero)
        scale(scaleX = sample.squashX, scaleY = sample.squashY, pivot = Offset.Zero)
    }) {
        // 1. Far arm(s) behind torso (when dynamically trailing in 3/4 or Side views)
        if (armLayering.leftArmBehindTorso) {
            drawSculptedSilhouetteArm(
                shoulder = Offset(lShoulderX + leftShoulderFollow.offsetX, shoulderY + leftShoulderFollow.offsetY),
                upperDeg = sample.leftArmDeg,
                forearmDeg = sample.leftForearmDeg,
                s = scale,
                fillColor = leftArmColor,
                separatorColor = null,
                handPose = sample.handPose,
                thumbSideSign = leftThumbSign,
                propHint = null
            )
        }
        if (armLayering.rightArmBehindTorso) {
            drawSculptedSilhouetteArm(
                shoulder = Offset(rShoulderX + rightShoulderFollow.offsetX, shoulderY + rightShoulderFollow.offsetY),
                upperDeg = sample.rightArmDeg,
                forearmDeg = sample.rightForearmDeg,
                s = scale,
                fillColor = rightArmColor,
                separatorColor = null,
                handPose = sample.handPose,
                thumbSideSign = rightThumbSign,
                propHint = if (sample.propHint == "reins" || sample.propHint == "steering") sample.propHint else null
            )
        }

        // 2. Pelvis connector + Sculpted Tapered Trouser Legs & Distinct Shoes
        drawRoundRect(
            color = StudioSilhouettePalette.BackLimbWhite,
            topLeft = Offset(-waistHalf * 0.90f, 7f * scale),
            size = Size(waistHalf * 1.80f, 15f * scale),
            cornerRadius = CornerRadius(7f * scale, 7f * scale)
        )

        val leftLegFirst = if (isFrontOrBack) {
            sample.leftLegDepthBias <= sample.rightLegDepthBias
        } else {
            profile.leftLegDepthShade <= profile.rightLegDepthShade
        }
        val leftHipPos = Offset(lHipX, hipY + sample.leftLegLiftY * scale)
        val rightHipPos = Offset(rHipX, hipY + sample.rightLegLiftY * scale)
        if (leftLegFirst) {
            drawSculptedSilhouetteLeg(
                hip = leftHipPos,
                thighDeg = sample.leftLegDeg,
                kneeDeg = sample.leftKneeDeg,
                s = scale,
                fillColor = leftLegColor,
                separatorColor = if (isFrontOrBack) StudioSilhouettePalette.SeparatorDark else null,
                shoeView = profile.leftShoeView,
                thighScaleY = sample.leftThighScaleY,
                shinScaleY = sample.leftShinScaleY
            )
            drawSculptedSilhouetteLeg(
                hip = rightHipPos,
                thighDeg = sample.rightLegDeg,
                kneeDeg = sample.rightKneeDeg,
                s = scale,
                fillColor = rightLegColor,
                separatorColor = StudioSilhouettePalette.SeparatorDark,
                shoeView = profile.rightShoeView,
                thighScaleY = sample.rightThighScaleY,
                shinScaleY = sample.rightShinScaleY
            )
        } else {
            drawSculptedSilhouetteLeg(
                hip = rightHipPos,
                thighDeg = sample.rightLegDeg,
                kneeDeg = sample.rightKneeDeg,
                s = scale,
                fillColor = rightLegColor,
                separatorColor = if (isFrontOrBack) StudioSilhouettePalette.SeparatorDark else null,
                shoeView = profile.rightShoeView,
                thighScaleY = sample.rightThighScaleY,
                shinScaleY = sample.rightShinScaleY
            )
            drawSculptedSilhouetteLeg(
                hip = leftHipPos,
                thighDeg = sample.leftLegDeg,
                kneeDeg = sample.leftKneeDeg,
                s = scale,
                fillColor = leftLegColor,
                separatorColor = StudioSilhouettePalette.SeparatorDark,
                shoeView = profile.leftShoeView,
                thighScaleY = sample.leftThighScaleY,
                shinScaleY = sample.leftShinScaleY
            )
        }

        // 3. Sculpted Sloped-Shoulder Kurta / Tunic Torso Silhouette (with crisp hem separation over thighs)
        drawSculptedKurtaTorsoSilhouette(
            leftShoulderX = lShoulderX * 1.06f,
            rightShoulderX = rShoulderX * 1.06f,
            waistHalf = waistHalf,
            shoulderY = shoulderY,
            hemY = hemY,
            neckHalfW = (if (isSide) 4.8f else 5.2f) * scale,
            s = scale,
            isSide = isSide,
            isKurtaLong = isKurtaLong,
            fillColor = StudioSilhouettePalette.PureWhite,
            separatorColor = StudioSilhouettePalette.SeparatorDark
        )

        // 4. Sculpted Human Head (~1:6.5 ratio: tapered jaw/chin, textured short wavy hair crown, both ears)
        withTransform({
            translate(left = 0f, top = -50f * scale)
            rotate(degrees = sample.headNodDeg, pivot = Offset.Zero)
        }) {
            val headRx = (if (isSide) 9.8f else 11.4f) * scale
            val headRy = 12.8f * scale
            val headCy = -17.5f * scale

            drawSculptedHumanHeadSilhouette(
                cx = 0f,
                cy = headCy,
                rx = headRx,
                ry = headRy,
                orientation = orientation,
                headTurnNormalized = 0f,
                fillColor = StudioSilhouettePalette.PureWhite,
                separatorColor = StudioSilhouettePalette.SeparatorDark,
                showEarDetail = false
            )

            // Subtle, refined miniature facial expressions matching preset emotion (never crude giant :) )
            if (!isBack) {
                val fcx = when (orientation) {
                    CharacterOrientation.THREE_QUARTER_FRONT -> headRx * 0.22f
                    CharacterOrientation.SIDE -> 0f
                    else -> 0f
                }
                val isDoubt = definition.name.contains("Doubt", ignoreCase = true) ||
                    definition.name.contains("Question", ignoreCase = true) ||
                    definition.name.contains("Think", ignoreCase = true)
                drawRefinedSilhouetteFace(
                    fcx = fcx,
                    cy = headCy + headRy * 0.04f,
                    rx = headRx,
                    ry = headRy,
                    expression = if (sample.facialExpression != FacialExpression.AUTO) sample.facialExpression else definition.defaultExpression,
                    eyeOverride = sample.eyeOverride,
                    eyebrowOverride = sample.eyebrowOverride,
                    mouthOverride = sample.mouthOverride,
                    blinkClosed = sample.blinkClosed,
                    mouthOpen = sample.mouthOpen,
                    happySmile = sample.happySmile,
                    gazeX = sample.gazeX,
                    gazeY = sample.gazeY,
                    isSide = isSide,
                    detailed = false,
                    isDoubtAsymmetric = isDoubt
                )
            }

            // Head-mounted props (Water Matka / Basket / Firewood Bundle on Head)
            if (sample.propHint == "matka_head" || sample.propHint == "box_head" || sample.propHint == "firewood_head") {
                drawHeadPropSilhouette(sample.propHint, headCy - headRy * 1.18f, scale)
            }
        }

        // 5. Foreground arm(s) in front of torso with crisp dark depth-overlap separation & sculpted 5-finger palms
        val rightProp = sample.propHint?.takeIf {
            it != "matka_head" && it != "box_head" && it != "firewood_head" && it != "bori" && it != "matka"
        }
        val leftProp = sample.propHint?.takeIf { it == "bori" || it == "matka" || it == "baby" || it == "plate" }

        if (!armLayering.leftArmBehindTorso) {
            drawSculptedSilhouetteArm(
                shoulder = Offset(lShoulderX + leftShoulderFollow.offsetX, shoulderY + leftShoulderFollow.offsetY),
                upperDeg = sample.leftArmDeg,
                forearmDeg = sample.leftForearmDeg,
                s = scale,
                fillColor = leftArmColor,
                separatorColor = StudioSilhouettePalette.SeparatorDark,
                handPose = sample.handPose,
                thumbSideSign = leftThumbSign,
                propHint = leftProp
            )
        }
        if (!armLayering.rightArmBehindTorso) {
            drawSculptedSilhouetteArm(
                shoulder = Offset(rShoulderX + rightShoulderFollow.offsetX, shoulderY + rightShoulderFollow.offsetY),
                upperDeg = sample.rightArmDeg,
                forearmDeg = sample.rightForearmDeg,
                s = scale,
                fillColor = rightArmColor,
                separatorColor = StudioSilhouettePalette.SeparatorDark,
                handPose = sample.handPose,
                thumbSideSign = rightThumbSign,
                propHint = rightProp
            )
        }
    }
}

private fun DrawScope.drawSculptedSilhouetteArm(
    shoulder: Offset,
    upperDeg: Float,
    forearmDeg: Float,
    s: Float,
    fillColor: Color,
    separatorColor: Color?,
    handPose: HandPoseType,
    thumbSideSign: Float,
    propHint: String?
) {
    val upperLen = 28f * s
    val foreLen = 24f * s
    val elbow = fkEnd(shoulder, upperLen, upperDeg)
    val totalForeDeg = upperDeg + forearmDeg
    val wrist = fkEnd(elbow, foreLen, totalForeDeg)

    // Upper sleeve (natural deltoid -> tapered elbow)
    drawSculptedBezierLimb(
        start = shoulder,
        end = elbow,
        startRadius = 5.0f * s,
        midRadius = 5.1f * s,
        endRadius = 4.0f * s,
        fillColor = fillColor,
        separatorColor = separatorColor,
        cuffFlareRatio = 1.0f
    )
    // Forearm sleeve with subtle shirt/kurta wrist cuff flare
    drawSculptedBezierLimb(
        start = elbow,
        end = wrist,
        startRadius = 4.0f * s,
        midRadius = 3.7f * s,
        endRadius = 3.1f * s,
        fillColor = fillColor,
        separatorColor = separatorColor,
        cuffFlareRatio = 1.12f
    )

    // Sculpted 5-finger gesturing hand / fist / point / prop grip
    val dirX = wrist.x - elbow.x
    val dirY = wrist.y - elbow.y
    drawSculptedSilhouetteHand(
        wrist = wrist,
        dirX = dirX,
        dirY = dirY,
        handScale = 3.25f * s,
        handPose = handPose,
        thumbSideSign = thumbSideSign,
        fillColor = fillColor,
        separatorColor = separatorColor
    )

    // Crisp minimalist white prop silhouette attached directly at wrist socket
    if (propHint != null) {
        withTransform({
            translate(left = wrist.x, top = wrist.y)
            rotate(degrees = totalForeDeg, pivot = Offset.Zero)
        }) {
            drawHandPropSilhouette(propHint, 0f, 4f * s, s)
        }
    }
}

private fun DrawScope.drawSculptedSilhouetteLeg(
    hip: Offset,
    thighDeg: Float,
    kneeDeg: Float,
    s: Float,
    fillColor: Color,
    separatorColor: Color?,
    shoeView: ShoeAngleView,
    thighScaleY: Float = 1f,
    shinScaleY: Float = 1f
) {
    val effThighSY = thighScaleY.coerceIn(0.34f, 1.15f)
    val effShinSY = shinScaleY.coerceIn(0.40f, 1.15f)
    val thighLen = 33f * s * effThighSY
    val shinLen = 33f * s * effShinSY
    val depthWidthBoost = 1f + (1f - effThighSY).coerceIn(0f, 0.45f) * 0.16f
    val knee = fkEnd(hip, thighLen, thighDeg)
    val totalShinDeg = thighDeg + kneeDeg
    val ankle = fkEnd(knee, shinLen, totalShinDeg)

    // Tapered trouser thigh (full hip -> contoured thigh -> sleek knee; foreshortens cleanly on knee lift)
    drawSculptedBezierLimb(
        start = hip,
        end = knee,
        startRadius = 6.8f * s * depthWidthBoost,
        midRadius = 6.2f * s * depthWidthBoost,
        endRadius = 4.9f * s * depthWidthBoost,
        fillColor = fillColor,
        separatorColor = separatorColor,
        cuffFlareRatio = 1.0f
    )
    // Contoured trouser calf -> subtle hem cuff at ankle
    drawSculptedBezierLimb(
        start = knee,
        end = ankle,
        startRadius = 4.9f * s,
        midRadius = 5.0f * s,
        endRadius = 3.9f * s,
        fillColor = fillColor,
        separatorColor = separatorColor,
        cuffFlareRatio = 1.08f
    )
    // Distinct angled sculpted shoe
    drawSculptedSilhouetteShoe(
        ankle = ankle,
        shinDirX = ankle.x - knee.x,
        shinDirY = ankle.y - knee.y,
        shoeScale = 4.2f * s,
        shoeView = shoeView,
        fillColor = fillColor,
        separatorColor = separatorColor
    )
}

private fun DrawScope.drawHeadPropSilhouette(propHint: String, crownTopY: Float, s: Float) {
    val propColor = StudioSilhouettePalette.PropWhite
    if (propHint == "matka_head") {
        drawOval(
            color = propColor,
            topLeft = Offset(-12f * s, crownTopY - 19f * s),
            size = Size(24f * s, 20f * s)
        )
        drawRoundRect(
            color = propColor,
            topLeft = Offset(-7f * s, crownTopY - 23f * s),
            size = Size(14f * s, 4.8f * s),
            cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
        )
    } else if (propHint == "firewood_head") {
        drawRoundRect(
            color = propColor,
            topLeft = Offset(-20f * s, crownTopY - 11f * s),
            size = Size(40f * s, 5.5f * s),
            cornerRadius = CornerRadius(2.8f * s, 2.8f * s)
        )
        drawRoundRect(
            color = propColor,
            topLeft = Offset(-17f * s, crownTopY - 16.5f * s),
            size = Size(34f * s, 5.2f * s),
            cornerRadius = CornerRadius(2.6f * s, 2.6f * s)
        )
    } else {
        drawRoundRect(
            color = propColor,
            topLeft = Offset(-15f * s, crownTopY - 13f * s),
            size = Size(30f * s, 13f * s),
            cornerRadius = CornerRadius(3.8f * s, 3.8f * s)
        )
    }
}

private fun DrawScope.drawHandPropSilhouette(propHint: String, x: Float, y: Float, s: Float) {
    val propColor = StudioSilhouettePalette.PropWhite
    val strokeW = (2.5f * s).coerceAtLeast(1.5f)
    when (propHint) {
        "axe" -> {
            drawLine(propColor, Offset(x, y - 16f * s), Offset(x, y + 24f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            val blade = Path().apply {
                moveTo(x, y + 16f * s)
                lineTo(x + 12f * s, y + 12f * s)
                lineTo(x + 12f * s, y + 25f * s)
                lineTo(x, y + 22f * s)
                close()
            }
            drawPath(blade, propColor)
        }
        "sword" -> {
            drawLine(propColor, Offset(x, y - 4f * s), Offset(x + 28f * s, y + 20f * s), strokeWidth = strokeW * 1.25f, cap = StrokeCap.Round)
            drawLine(propColor, Offset(x - 4f * s, y + 4f * s), Offset(x + 6f * s, y - 4f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "stick", "broom", "oar", "hal" -> {
            drawLine(propColor, Offset(x - 4f * s, y - 18f * s), Offset(x + 10f * s, y + 32f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            if (propHint == "broom" || propHint == "oar") {
                drawOval(propColor, Offset(x + 4f * s, y + 26f * s), Size(11f * s, 14f * s))
            }
        }
        "lantern", "torch", "mashaal" -> {
            drawLine(propColor, Offset(x, y), Offset(x, y + 14f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawRoundRect(propColor, Offset(x - 6f * s, y + 12f * s), Size(12f * s, 15f * s), CornerRadius(3f * s, 3f * s))
        }
        "phone" -> {
            drawRoundRect(propColor, Offset(x - 4.5f * s, y - 8f * s), Size(9f * s, 14f * s), CornerRadius(2f * s, 2f * s))
        }
        "cup" -> {
            drawRoundRect(propColor, Offset(x - 5f * s, y - 4f * s), Size(10f * s, 11f * s), CornerRadius(2f * s, 2f * s))
        }
        "plate" -> {
            drawOval(propColor, Offset(x - 13f * s, y - 3f * s), Size(26f * s, 7f * s))
        }
        "bori", "matka" -> {
            drawOval(propColor, Offset(x - 13f * s, y - 14f * s), Size(26f * s, 24f * s))
        }
        "box", "bag" -> {
            drawRoundRect(propColor, Offset(x - 10f * s, y + 2f * s), Size(20f * s, 16f * s), CornerRadius(3f * s, 3f * s))
        }
        "steering" -> {
            drawCircle(propColor, radius = 11f * s, center = Offset(x + 4f * s, y), style = Stroke(width = strokeW))
        }
        "gun" -> {
            drawLine(propColor, Offset(x, y), Offset(x + 22f * s, y), strokeWidth = strokeW * 1.4f, cap = StrokeCap.Round)
            drawLine(propColor, Offset(x + 2f * s, y), Offset(x, y + 8f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "bow" -> {
            val arc = Path().apply {
                moveTo(x + 4f * s, y - 18f * s)
                quadraticTo(x + 18f * s, y, x + 4f * s, y + 18f * s)
            }
            drawPath(arc, propColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            drawLine(propColor, Offset(x - 8f * s, y), Offset(x + 22f * s, y), strokeWidth = strokeW * 0.75f)
        }
        "hammer" -> {
            drawLine(propColor, Offset(x, y - 6f * s), Offset(x + 16f * s, y + 12f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawRoundRect(propColor, Offset(x + 11f * s, y + 6f * s), Size(11f * s, 7f * s), CornerRadius(2f * s, 2f * s))
        }
        "baby" -> {
            drawOval(propColor, Offset(x - 12f * s, y - 6f * s), Size(24f * s, 13f * s))
            drawCircle(propColor, radius = 5.5f * s, center = Offset(x - 10f * s, y - 2f * s))
        }
        "ball" -> {
            drawCircle(propColor, radius = 7.5f * s, center = Offset(x + 6f * s, y + 2f * s))
        }
        "umbrella" -> {
            drawLine(propColor, Offset(x, y), Offset(x, y - 24f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            val canopy = Path().apply {
                moveTo(x - 20f * s, y - 22f * s)
                quadraticTo(x, y - 36f * s, x + 20f * s, y - 22f * s)
                close()
            }
            drawPath(canopy, propColor)
        }
        "book" -> {
            drawRoundRect(propColor, Offset(x - 9f * s, y - 6f * s), Size(18f * s, 13f * s), CornerRadius(2f * s, 2f * s))
        }
        "guitar" -> {
            drawOval(propColor, Offset(x - 10f * s, y - 6f * s), Size(18f * s, 14f * s))
            drawLine(propColor, Offset(x + 6f * s, y - 2f * s), Offset(x + 24f * s, y - 10f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
        "dhol" -> {
            drawRoundRect(propColor, Offset(x - 12f * s, y - 8f * s), Size(24f * s, 16f * s), CornerRadius(5f * s, 5f * s))
        }
        "rope" -> {
            drawLine(propColor, Offset(x, y - 20f * s), Offset(x, y + 30f * s), strokeWidth = strokeW * 0.9f, cap = StrokeCap.Round)
        }
        "sickle" -> {
            drawLine(propColor, Offset(x, y - 4f * s), Offset(x + 4f * s, y + 8f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            val curve = Path().apply {
                moveTo(x + 4f * s, y + 8f * s)
                quadraticTo(x + 17f * s, y + 14f * s, x + 7f * s, y + 25f * s)
            }
            drawPath(curve, propColor, style = Stroke(width = strokeW * 1.1f, cap = StrokeCap.Round))
        }
        "fishing_rod" -> {
            drawLine(propColor, Offset(x - 4f * s, y + 6f * s), Offset(x + 28f * s, y - 24f * s), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
            drawLine(propColor, Offset(x + 28f * s, y - 24f * s), Offset(x + 28f * s, y + 18f * s), strokeWidth = strokeW * 0.45f, cap = StrokeCap.Round)
        }
        "bat" -> {
            drawLine(propColor, Offset(x, y - 6f * s), Offset(x, y + 6f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawRoundRect(propColor, Offset(x - 4.2f * s, y + 5f * s), Size(8.4f * s, 26f * s), CornerRadius(2.4f * s, 2.4f * s))
        }
        "pen" -> {
            drawLine(propColor, Offset(x - 2f * s, y - 6f * s), Offset(x + 9f * s, y + 9f * s), strokeWidth = strokeW * 0.75f, cap = StrokeCap.Round)
        }
        "laptop" -> {
            drawLine(propColor, Offset(x - 10f * s, y + 6f * s), Offset(x + 10f * s, y + 6f * s), strokeWidth = strokeW * 1.1f, cap = StrokeCap.Round)
            drawLine(propColor, Offset(x + 8f * s, y + 6f * s), Offset(x + 14f * s, y - 8f * s), strokeWidth = strokeW * 1.1f, cap = StrokeCap.Round)
        }
        "toothbrush" -> {
            drawLine(propColor, Offset(x - 8f * s, y), Offset(x + 9f * s, y), strokeWidth = strokeW * 0.7f, cap = StrokeCap.Round)
            drawRoundRect(propColor, Offset(x + 6f * s, y - 4f * s), Size(5f * s, 4f * s), CornerRadius(1f * s, 1f * s))
        }
        "churner" -> {
            drawLine(propColor, Offset(x, y - 14f * s), Offset(x, y + 26f * s), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawOval(propColor, Offset(x - 6f * s, y + 22f * s), Size(12f * s, 6f * s))
        }
        else -> Unit
    }
}

/**
 * Crisp close-up animated sculpted white face silhouette (used for `Eyeblink` and
 * `Laughing Slightly No Movement`, matching the studio sculpted expression head style).
 */
private fun DrawScope.drawFaceCloseupSilhouette(
    definition: FullBodyAnimationDef,
    sample: FullBodyMotionSample,
    orientation: CharacterOrientation
) {
    val minDim = min(size.width, size.height)
    val s = minDim / 108f
    val cx = size.width * 0.50f
    val cy = size.height * 0.52f
    val isBack = orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK
    val isSide = orientation == CharacterOrientation.SIDE

    withTransform({
        translate(left = cx, top = cy + sample.bodyBobY * s * 0.45f)
        rotate(degrees = sample.headNodDeg, pivot = Offset.Zero)
    }) {
        val rx = (if (isSide) 24f else 26.5f) * s
        val ry = 31.5f * s

        drawSculptedHumanHeadSilhouette(
            cx = 0f,
            cy = 0f,
            rx = rx,
            ry = ry,
            orientation = orientation,
            headTurnNormalized = 0f,
            fillColor = StudioSilhouettePalette.PureWhite,
            separatorColor = null,
            showEarDetail = true
        )

        if (isBack) return@withTransform

        val fcx = when (orientation) {
            CharacterOrientation.THREE_QUARTER_FRONT -> rx * 0.20f
            CharacterOrientation.SIDE -> 0f
            else -> 0f
        }
        drawRefinedSilhouetteFace(
            fcx = fcx,
            cy = ry * 0.03f,
            rx = rx,
            ry = ry,
            expression = if (sample.facialExpression != FacialExpression.AUTO) sample.facialExpression else definition.defaultExpression,
            eyeOverride = sample.eyeOverride,
            eyebrowOverride = sample.eyebrowOverride,
            mouthOverride = sample.mouthOverride,
            blinkClosed = sample.blinkClosed,
            mouthOpen = sample.mouthOpen,
            happySmile = sample.happySmile,
            gazeX = sample.gazeX,
            gazeY = sample.gazeY,
            isSide = isSide,
            detailed = true,
            isDoubtAsymmetric = definition.name.contains("Doubt", ignoreCase = true)
        )
    }
}
