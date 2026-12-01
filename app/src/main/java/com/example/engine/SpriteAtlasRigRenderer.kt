package com.example.engine

import android.graphics.*
import com.example.model.*

/**
 * Hierarchical 2D bone rig renderer for Custom Character Maker Sprite Atlases.
 *
 * Bone Hierarchy:
 *   body root -> head -> eyes / eyebrows / lips / hair_front / hair_back / accessory
 *   body root -> left/right shoulders -> elbows -> wrists -> hand poses / prop hands
 *   body root -> left/right hips -> knees -> ankles
 *
 * Strict Z-Order:
 *   1. Ground contact shadow
 *   2. hair_back
 *   3. Back limbs (far arm + back leg)
 *   4. chest_body (body root)
 *   5. Front leg
 *   6. head -> eye_white -> eyeball -> eyelid -> eyebrow -> lip/mouth
 *   7. hair_front & accessory
 *   8. Front arm + hand pose + attached prop
 *
 * Zero bitmap decoding or slicing happens inside this renderer; all bitmaps are pre-cached O(1) lookups.
 */
object SpriteAtlasRigRenderer {

    private class DrawScratch {
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val guideFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val guideStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val dst = RectF()
        val shadowRect = RectF()
        val shadowMatrix = Matrix()
        val shadowGradient = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(0x66120B07, 0x3D120B07, 0x00120B07),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        val eyeClipPath = Path()
        val headMeshVerts = FloatArray(32)
        // Quantized brightness ColorMatrixColorFilter pool (0.60f..1.40f in 0.02f steps -> 41 slots, zero per-frame alloc)
        val brightnessFilters = arrayOfNulls<ColorMatrixColorFilter>(41)
        val brightnessMatrix = ColorMatrix()

        fun brightnessFilter(brightness: Float): ColorMatrixColorFilter? {
            if (kotlin.math.abs(brightness - 1f) < 0.01f) return null
            val idx = (((brightness - 0.60f) / 0.02f) + 0.5f).toInt().coerceIn(0, brightnessFilters.lastIndex)
            var cached = brightnessFilters[idx]
            if (cached == null) {
                val b = 0.60f + idx * 0.02f
                brightnessMatrix.reset()
                brightnessMatrix.setScale(b, b, b, 1f)
                cached = ColorMatrixColorFilter(brightnessMatrix)
                brightnessFilters[idx] = cached
            }
            return cached
        }
    }

    private val scratchLocal = ThreadLocal.withInitial { DrawScratch() }

    internal fun drawSpriteAtlasRig(
        canvas: Canvas,
        slices: Map<AtlasPartSlot, Bitmap>,
        poseTemplate: AtlasPoseTemplate,
        pose: ProceduralRigRenderer.PoseAngles,
        rigScale: Float,
        alpha: Float = 1f,
        tintOverlayColor: Int? = null,
        handPose: HandPoseType = HandPoseType.OPEN,
        blinkOverride: Boolean? = null,
        mouthSlotOverride: AtlasPartSlot? = null,
        propType: CharacterPropType = CharacterPropType.NONE,
        propAttachment: PropAttachmentPoint = PropAttachmentPoint.RIGHT_HAND,
        customPropBitmap: Bitmap? = null,
        propScale: Float = 1.0f,
        drawGhostFallbackWhenEmpty: Boolean = false,
        skipFaceOverlays: Boolean = false,
        organicFace: OrganicFacialState? = null,
        tearsConfig: TearsFxConfig = TearsFxConfig(),
        globalFrame: Int = 0,
        fps: Int = 24,
        clipSeed: Int = 0,
        orientation: CharacterOrientation? = null,
        pseudo3D: Pseudo3DConfig = Pseudo3DConfig(),
        phase: Float = 0f,
        isRun: Boolean = false,
        timeSec: Float = 0f,
        drawGroundShadow: Boolean = true
    ) {
        val s = rigScale
        val alphaInt = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val scratch = scratchLocal.get()!!
        val paint = scratch.bmpPaint
        paint.alpha = alphaInt
        val baseTintFilter = if (tintOverlayColor != null) {
            PorterDuffColorFilter(tintOverlayColor, PorterDuff.Mode.SRC_ATOP)
        } else {
            null
        }
        paint.colorFilter = baseTintFilter

        val isBackSide = poseTemplate == AtlasPoseTemplate.BACK_SIDE
        val isThreeQuarter = poseTemplate == AtlasPoseTemplate.THREE_QUARTER_FRONT
        val shoulderSpread = when (poseTemplate) {
            AtlasPoseTemplate.FRONT -> 28f * s
            AtlasPoseTemplate.THREE_QUARTER_FRONT -> 22f * s
            AtlasPoseTemplate.BACK_SIDE -> 7f * s
        }
        val hipSpread = when (poseTemplate) {
            AtlasPoseTemplate.FRONT -> 15f * s
            AtlasPoseTemplate.THREE_QUARTER_FRONT -> 13f * s
            AtlasPoseTemplate.BACK_SIDE -> 7f * s
        }
        val faceShiftX = when (poseTemplate) {
            AtlasPoseTemplate.FRONT -> 0f
            AtlasPoseTemplate.THREE_QUARTER_FRONT -> 4.5f * s
            AtlasPoseTemplate.BACK_SIDE -> 9.0f * s
        }

        val effectiveOrientation = orientation ?: poseTemplate.defaultOrientation
        val p3dActive = pseudo3D.isActive
        val isMoving = kotlin.math.abs(pose.leftLegDeg - pose.rightLegDeg) > 4f ||
            kotlin.math.abs(pose.leftArmDeg - pose.rightArmDeg) > 4f ||
            isRun
        val limbFX = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = effectiveOrientation,
            phase = phase,
            isRun = isRun,
            state = pseudo3D,
            torsoRotDeg = pose.bodyTiltDeg,
            restArmDeg = 0f,
            isMoving = isMoving
        )
        val breath = Pseudo3DRigEngine.computeBreathingWave(timeSec, pseudo3D.breathingAmount, p3dActive)
        val headBoxW = 64f * s
        val headBoxH = 68f * s
        val headTx = Pseudo3DRigEngine.computeSlotTransform("head", effectiveOrientation, pseudo3D, timeSec)
        val torsoTx = Pseudo3DRigEngine.computeSlotTransform("chest_body", effectiveOrientation, pseudo3D, timeSec)
        val hairBackTx = Pseudo3DRigEngine.computeSlotTransform("hair_back", effectiveOrientation, pseudo3D, timeSec)
        val hairFrontTx = Pseudo3DRigEngine.computeSlotTransform("hair_front", effectiveOrientation, pseudo3D, timeSec)
        val accTx = Pseudo3DRigEngine.computeSlotTransform("accessory", effectiveOrientation, pseudo3D, timeSec)
        val eyeWhiteTx = Pseudo3DRigEngine.computeSlotTransform("eye_white", effectiveOrientation, pseudo3D, timeSec)
        val eyeballTx = Pseudo3DRigEngine.computeSlotTransform("eyeball", effectiveOrientation, pseudo3D, timeSec)
        val eyelidTx = Pseudo3DRigEngine.computeSlotTransform("eyelid", effectiveOrientation, pseudo3D, timeSec)
        val browTx = Pseudo3DRigEngine.computeSlotTransform("brow_idle", effectiveOrientation, pseudo3D, timeSec)
        val lipTx = Pseudo3DRigEngine.computeSlotTransform("lip_idle", effectiveOrientation, pseudo3D, timeSec)

        fun applyPartBrightness(brightness: Float) {
            paint.colorFilter = baseTintFilter ?: if (p3dActive) scratch.brightnessFilter(brightness) else null
        }

        val isBlinking = blinkOverride ?: pose.blinkClosed
        val headNodTotal = pose.headNodDeg + (organicFace?.headMicroNodDeg ?: 0f) + limbFX.headCounterRotDeg
        val hasAnyPart = slices.isNotEmpty()
        val showGuide = drawGhostFallbackWhenEmpty && !hasAnyPart

        val isBackView = effectiveOrientation == CharacterOrientation.BACK || effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK

        // 1. Floor-pinned dynamic soft radial-gradient ground contact shadow (zero alloc)
        if (drawGroundShadow) {
            val jumpLift = (-pose.bodyBobY).coerceAtLeast(0f)
            val isReclining = kotlin.math.abs(pose.bodyTiltDeg) > 45f
            val shadowScale = (1f - (jumpLift / 115f)).coerceIn(0.45f, 1.10f)
            val shadow3D = Pseudo3DRigEngine.computeGroundShadowParams(
                hipShiftXNorm = torsoTx.dx,
                verticalLiftNorm = (jumpLift / 48f).coerceIn(0f, 1f),
                rimLightAngleDeg = pseudo3D.rimLightAngleDeg,
                rimLightIntensity = pseudo3D.rimLightIntensity,
                enabled = p3dActive
            )
            val shRx = 42f * s * shadowScale * shadow3D.scaleX
            val shRy = 10.5f * s * shadowScale * shadow3D.scaleY
            val shOffX = shadow3D.offsetXRatio * 34f * s
            val shOffY = shadow3D.offsetYRatio * 12f * s
            val shadowAlphaInt = ((alphaInt * 0.96f) * shadowScale * shadow3D.alphaMultiplier).toInt().coerceIn(0, 255)
            canvas.save()
            // Counter-undo character tilt & squash so ground contact shadow stays flat on the road plane
            if (pose.squashX != 1f || pose.squashY != 1f) {
                canvas.scale(1f / pose.squashX.coerceAtLeast(0.2f), 1f / pose.squashY.coerceAtLeast(0.2f))
            }
            if (pose.bodyTiltDeg != 0f) {
                canvas.rotate(-pose.bodyTiltDeg)
            }
            val cx = shOffX
            val cy = if (isReclining) (46f - pose.bodyBobY * 0.25f) * s + shOffY else (88f - pose.bodyBobY) * s + shOffY
            val drawRx = if (isReclining) 68f * s * shadowScale else shRx
            val drawRy = if (isReclining) 11f * s * shadowScale else shRy
            scratch.shadowMatrix.reset()
            scratch.shadowMatrix.postScale(drawRx.coerceAtLeast(1f), drawRy.coerceAtLeast(1f))
            scratch.shadowMatrix.postTranslate(cx, cy)
            scratch.shadowGradient.setLocalMatrix(scratch.shadowMatrix)
            scratch.shadowPaint.shader = scratch.shadowGradient
            scratch.shadowPaint.alpha = shadowAlphaInt
            scratch.shadowRect.set(cx - drawRx, cy - drawRy, cx + drawRx, cy + drawRy)
            canvas.drawOval(scratch.shadowRect, scratch.shadowPaint)
            scratch.shadowPaint.shader = null
            canvas.restore()
        }

        val angleProfile = CharacterAngleSystem.profileFor(effectiveOrientation)
        val armLayering = CharacterAngleSystem.resolveArmLayering(
            profile = angleProfile,
            leftArmDeg = pose.leftArmDeg,
            rightArmDeg = pose.rightArmDeg,
            leftForearmDeg = pose.leftForearmDeg,
            rightForearmDeg = pose.rightForearmDeg
        )

        val leftFollow = CharacterAngleSystem.computeShoulderFollowThrough(effectiveOrientation, pose.leftArmDeg, s)
        val rightFollow = CharacterAngleSystem.computeShoulderFollowThrough(effectiveOrientation, pose.rightArmDeg, s)

        fun drawHairBack() {
            val hairBackBmp = slices[AtlasPartSlot.HAIR_BACK]
            if (hairBackBmp != null && !hairBackBmp.isRecycled) {
                applyPartBrightness(hairBackTx.brightness)
                canvas.save()
                canvas.translate(
                    (headTx.dx + hairBackTx.dx) * headBoxW,
                    -36f * s + (headTx.dy + hairBackTx.dy) * headBoxH - breath.verticalLiftNorm * 14f * s
                )
                canvas.rotate(headNodTotal + hairBackTx.rotationDeltaDeg)
                canvas.scale(hairBackTx.scaleX, hairBackTx.scaleY)
                drawBitmapAnchored(canvas, hairBackBmp, 74f * s, 74f * s, 0.50f, 0.78f, paint, scratch.dst)
                canvas.restore()
                paint.colorFilter = baseTintFilter
            }
        }

        fun drawLeftAtlasArm() {
            val fx = limbFX.leftArm
            val effUpper = if (limbFX.frontBackArmFxApplied) {
                (pose.leftArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.leftArmDeg + limbFX.armRestCompensationDeg * 0.25f
            }
            val effLower = if (limbFX.frontBackArmFxApplied) {
                (pose.leftForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.leftForearmDeg
            }
            applyPartBrightness(fx.brightness)
            drawArmChain(
                canvas = canvas,
                originX = -shoulderSpread * torsoTx.scaleX + leftFollow.offsetX + torsoTx.dx * 32f * s,
                originY = -30.5f * s + leftFollow.offsetY - breath.shoulderLiftNorm * 18f * s,
                upperDeg = effUpper,
                lowerDeg = effLower,
                upperBmp = slices[AtlasPartSlot.L_UPPER_ARM],
                lowerBmp = slices[AtlasPartSlot.L_LOWER_ARM],
                handBmp = resolveHandBitmap(slices, handPose, isLeft = true),
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                propType = if (propAttachment == PropAttachmentPoint.LEFT_HAND) propType else CharacterPropType.NONE,
                customPropBitmap = customPropBitmap,
                propScale = propScale,
                swayDeg = pose.propSwayDeg,
                swayOffsetX = pose.propSwayOffsetX * s,
                swayOffsetY = pose.propSwayOffsetY * s,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawRightAtlasArm() {
            val fx = limbFX.rightArm
            val effUpper = if (limbFX.frontBackArmFxApplied) {
                (pose.rightArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.rightArmDeg + limbFX.armRestCompensationDeg * 0.25f
            }
            val effLower = if (limbFX.frontBackArmFxApplied) {
                (pose.rightForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.rightForearmDeg
            }
            applyPartBrightness(fx.brightness)
            drawArmChain(
                canvas = canvas,
                originX = shoulderSpread * torsoTx.scaleX + rightFollow.offsetX + torsoTx.dx * 32f * s,
                originY = -30.5f * s + rightFollow.offsetY - breath.shoulderLiftNorm * 18f * s,
                upperDeg = effUpper,
                lowerDeg = effLower,
                upperBmp = slices[AtlasPartSlot.R_UPPER_ARM],
                lowerBmp = slices[AtlasPartSlot.R_LOWER_ARM],
                handBmp = resolveHandBitmap(slices, handPose, isLeft = false),
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                propType = if (propAttachment == PropAttachmentPoint.RIGHT_HAND) propType else CharacterPropType.NONE,
                customPropBitmap = customPropBitmap,
                propScale = propScale,
                swayDeg = pose.propSwayDeg,
                swayOffsetX = pose.propSwayOffsetX * s,
                swayOffsetY = pose.propSwayOffsetY * s,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawLeftAtlasLeg() {
            val fx = limbFX.leftLeg
            applyPartBrightness(fx.brightness)
            // Guardrail #7: Preserve consistent shoe facing direction across all 5 angles
            val footMirror = if (p3dActive && effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK) -1f else 1f
            drawLegChain(
                canvas = canvas,
                originX = -hipSpread,
                originY = 18f * s,
                upperDeg = pose.leftLegDeg,
                lowerDeg = pose.leftKneeDeg,
                upperBmp = slices[AtlasPartSlot.L_UPPER_LEG],
                lowerBmp = slices[AtlasPartSlot.L_LOWER_LEG],
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                lowerMirrorX = footMirror
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawRightAtlasLeg() {
            val fx = limbFX.rightLeg
            applyPartBrightness(fx.brightness)
            val footMirror = if (p3dActive && effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK) -1f else 1f
            drawLegChain(
                canvas = canvas,
                originX = hipSpread,
                originY = 18f * s,
                upperDeg = pose.rightLegDeg,
                lowerDeg = pose.rightKneeDeg,
                upperBmp = slices[AtlasPartSlot.R_UPPER_LEG],
                lowerBmp = slices[AtlasPartSlot.R_LOWER_LEG],
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                lowerMirrorX = footMirror
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawTorsoPart() {
            val bodyBmp = slices[AtlasPartSlot.CHEST_BODY]
            canvas.save()
            if (p3dActive) {
                canvas.translate(torsoTx.dx * 48f * s, torsoTx.dy * 48f * s)
                canvas.rotate(torsoTx.rotationDeltaDeg)
                canvas.scale(torsoTx.scaleX, torsoTx.scaleY)
            }
            if (bodyBmp != null && !bodyBmp.isRecycled) {
                val bodyW = if (isBackSide) 52f * s else 66f * s
                drawBitmapAnchored(canvas, bodyBmp, bodyW, 66f * s, 0.50f, 0.56f, paint, scratch.dst)
            } else if (showGuide) {
                drawGhostCapsule(canvas, 0f, -6f * s, if (isBackSide) 36f * s else 50f * s, 58f * s, 0x4438BDF8, alphaInt, scratch)
            }
            canvas.restore()
        }

        fun drawHeadGroup() {
            // Anchored directly to CHEST_BODY's top-neck pivot (-36f * s) so chin/neck never detaches from torso
            canvas.save()
            canvas.translate(
                headTx.dx * headBoxW,
                -36f * s + headTx.dy * headBoxH - breath.verticalLiftNorm * 14f * s
            )
            canvas.rotate(headNodTotal)

            val headBmp = slices[AtlasPartSlot.HEAD]
            if (headBmp != null && !headBmp.isRecycled) {
                val useBakedMeshWarp = skipFaceOverlays && p3dActive &&
                    (kotlin.math.abs(pseudo3D.headYawDeg) > 0.25f || kotlin.math.abs(pseudo3D.headPitchDeg) > 0.25f)
                if (useBakedMeshWarp) {
                    drawHeadBitmapMeshWarped(
                        canvas = canvas,
                        bmp = headBmp,
                        boxW = headBoxW,
                        boxH = headBoxH,
                        pivotU = 0.50f,
                        pivotV = 0.86f,
                        pseudo3D = pseudo3D,
                        paint = paint,
                        verts = scratch.headMeshVerts
                    )
                } else {
                    canvas.save()
                    if (p3dActive) {
                        canvas.scale(headTx.scaleX, headTx.scaleY)
                    }
                    drawBitmapAnchored(canvas, headBmp, headBoxW, headBoxH, 0.50f, 0.86f, paint, scratch.dst)
                    canvas.restore()
                }
            } else if (showGuide) {
                drawGhostHead(canvas, s, alphaInt, scratch)
            }

            val eyeY = -27f * s + eyeWhiteTx.dy * headBoxH
            val eyeParallaxX = eyeWhiteTx.dx * headBoxW
            val eyeOffsets = if (isBackSide) {
                listOf(faceShiftX + eyeParallaxX)
            } else if (isThreeQuarter) {
                listOf(-8f * s + faceShiftX + eyeParallaxX, 11f * s + faceShiftX + eyeParallaxX)
            } else {
                listOf(-11f * s + eyeParallaxX, 11f * s + eyeParallaxX)
            }

            if (!skipFaceOverlays && !isBackView) {
                // Eyes (Eye White -> Clipped Eyeball -> Eyelid / Organic Asymmetric Blink & Squint)
                val eyeWhite = slices[AtlasPartSlot.EYE_WHITE]?.takeIf { !it.isRecycled }
                val eyeball = slices[AtlasPartSlot.EYEBALL]?.takeIf { !it.isRecycled }
                val eyelid = slices[AtlasPartSlot.EYELID]?.takeIf { !it.isRecycled }
                val hasAnyEyeSlice = eyeWhite != null || eyeball != null || eyelid != null

                if (hasAnyEyeSlice) {
                    eyeOffsets.forEachIndexed { idx, ex ->
                        val isRightEye = idx == 1 || (isBackSide && idx == 0)
                        val eyeClosed = when {
                            blinkOverride != null -> blinkOverride
                            organicFace != null -> if (isRightEye) organicFace.isBlinkingRight else organicFace.isBlinkingLeft
                            else -> isBlinking
                        }
                        val lidClose = when {
                            eyeClosed -> 1f
                            organicFace != null -> if (isRightEye) organicFace.rightEyelidClose else organicFace.leftEyelidClose
                            else -> 0f
                        }
                        val eyeOpenScaleY = when {
                            organicFace != null -> (if (isRightEye) organicFace.rightEyeOpenness else organicFace.leftEyeOpenness).coerceIn(0.20f, 1.38f)
                            else -> 1f
                        }
                        val happyArc = organicFace?.happyEyeArc ?: 0f

                        canvas.save()
                        canvas.translate(ex, eyeY)
                        if (p3dActive) {
                            canvas.scale(eyeWhiteTx.scaleX, eyeWhiteTx.scaleY)
                        }
                        if (eyeClosed) {
                            if (eyelid != null) {
                                val closedY = if (happyArc > 0.5f) -1.2f * s else 0.6f * s
                                canvas.translate(0f, closedY)
                                drawBitmapAnchored(canvas, eyelid, 16.5f * s, 9.2f * s, 0.50f, 0.50f, paint, scratch.dst)
                            } else if (eyeWhite != null || eyeball != null) {
                                scratch.guideStroke.color = Color.argb(alphaInt, 24, 24, 36)
                                scratch.guideStroke.strokeWidth = 2.4f * s
                                if (happyArc > 0.45f) {
                                    scratch.dst.set(-5.8f * s, -3.2f * s, 5.8f * s, 3.6f * s)
                                    canvas.drawArc(scratch.dst, 195f, 150f, false, scratch.guideStroke)
                                } else {
                                    canvas.drawLine(-6f * s, 0f, 6f * s, 0f, scratch.guideStroke)
                                }
                            }
                        } else {
                            if (eyeWhite != null) {
                                canvas.save()
                                canvas.scale(1f, eyeOpenScaleY)
                                drawBitmapAnchored(canvas, eyeWhite, 15f * s, 12f * s, 0.50f, 0.50f, paint, scratch.dst)
                                canvas.restore()
                            }
                            if (eyeball != null) {
                                val baseLookX = if (isThreeQuarter || isBackSide) 1.5f * s else 0f
                                val extraP3dLookX = if (p3dActive) (eyeballTx.dx - eyeWhiteTx.dx) * headBoxW else 0f
                                val extraP3dLookY = if (p3dActive) (eyeballTx.dy - eyeWhiteTx.dy) * headBoxH else 0f
                                val lookX = baseLookX + (organicFace?.eyeLookX ?: 0f) * 2.4f * s + extraP3dLookX
                                val lookY = (organicFace?.eyeLookY ?: 0f) * 1.8f * s + extraP3dLookY
                                val pScale = (organicFace?.pupilScale ?: 1f).coerceIn(0.72f, 1.24f)
                                canvas.save()
                                // Clip eyeball cleanly inside eye_white oval when 2.5D parallax shifts gaze
                                if (p3dActive && eyeWhite != null) {
                                    scratch.dst.set(-7.5f * s, -6f * s * eyeOpenScaleY, 7.5f * s, 6f * s * eyeOpenScaleY)
                                    scratch.eyeClipPath.reset()
                                    scratch.eyeClipPath.addOval(scratch.dst, Path.Direction.CW)
                                    canvas.clipPath(scratch.eyeClipPath)
                                }
                                canvas.translate(lookX, lookY)
                                canvas.scale(pScale, pScale * eyeOpenScaleY.coerceAtMost(1.05f))
                                drawBitmapAnchored(canvas, eyeball, 9.5f * s, 9.5f * s, 0.50f, 0.50f, paint, scratch.dst)
                                canvas.restore()
                            }
                            if (eyelid != null) {
                                val lidY = (-4.8f + lidClose * 4.2f) * s + (eyelidTx.dy - eyeWhiteTx.dy) * headBoxH
                                val lidH = (6.4f + lidClose * 3.4f) * s
                                canvas.save()
                                canvas.translate(0f, lidY)
                                drawBitmapAnchored(canvas, eyelid, 16f * s, lidH, 0.50f, 0.50f, paint, scratch.dst)
                                canvas.restore()
                            }
                        }
                        canvas.restore()
                    }
                }
            }

            // Animated Tears FX anchored beneath 2.5D-shifted Sprite Atlas eye coordinates (works even when faceBakedInHead is true!)
            if (!isBackView && tearsConfig.isActive) {
                val tearAnchors = eyeOffsets.mapIndexed { idx, ex ->
                    val sideSign = if (isBackSide) 1f else if (idx == 0) -1f else 1f
                    ClipVisualFxEngine.TearEyeAnchor(
                        x = ex,
                        y = eyeY + 5.2f * s,
                        sideSign = sideSign
                    )
                }
                ClipVisualFxEngine.drawTearsAtEyes(
                    canvas = canvas,
                    config = tearsConfig,
                    eyeAnchors = tearAnchors,
                    scale = s * 1.15f,
                    globalFrame = globalFrame,
                    fps = fps,
                    alphaInt = alphaInt,
                    seed = clipSeed
                )
            }

            if (!skipFaceOverlays && !isBackView) {
                // Eyebrow Expression Swap (automatic slot selection + organic asymmetric lift & tilt + 2.5D parallax)
                val browBmp = resolveEyebrowBitmap(
                    slices = slices,
                    expression = organicFace?.resolvedExpression ?: pose.facialExpression,
                    happySmile = pose.happySmile,
                    browSlotOverride = organicFace?.resolvedBrowSlot
                )
                if (browBmp != null && !browBmp.isRecycled) {
                    val baseBrowY = -37f * s + browTx.dy * headBoxH
                    val browExtraX = (browTx.dx - eyeWhiteTx.dx) * headBoxW
                    val leftLiftY = -(organicFace?.leftBrowLift ?: 0f) * 3.2f * s
                    val rightLiftY = -(organicFace?.rightBrowLift ?: 0f) * 3.2f * s
                    val leftTilt = (organicFace?.leftBrowTiltDeg ?: 0f) * 0.55f
                    val rightTilt = -(organicFace?.rightBrowTiltDeg ?: 0f) * 0.55f
                    if (isBackSide) {
                        canvas.save()
                        canvas.translate(faceShiftX + browTx.dx * headBoxW, baseBrowY + rightLiftY)
                        canvas.rotate(rightTilt)
                        canvas.scale(browTx.scaleX, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, 16f * s, 8f * s, 0.50f, 0.50f, paint, scratch.dst)
                        canvas.restore()
                    } else {
                        canvas.save()
                        canvas.translate(eyeOffsets.first() + browExtraX, baseBrowY + leftLiftY)
                        canvas.rotate(leftTilt)
                        canvas.scale(browTx.scaleX, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, 16f * s, 8f * s, 0.50f, 0.50f, paint, scratch.dst)
                        canvas.restore()

                        canvas.save()
                        canvas.translate(eyeOffsets.last() + browExtraX, baseBrowY + rightLiftY)
                        canvas.rotate(rightTilt)
                        canvas.scale(-browTx.scaleX, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, 16f * s, 8f * s, 0.50f, 0.50f, paint, scratch.dst)
                        canvas.restore()
                    }
                }

                // Mouth / Lips Expression & Talking Lip-Sync + 2.5D forward-Z parallax
                val effectiveMouthSlot = mouthSlotOverride ?: organicFace?.resolvedMouthSlot
                val effectiveMouthOpen = organicFace?.mouthOpen ?: pose.mouthOpen
                val mouthBmp = resolveMouthBitmap(
                    slices = slices,
                    expression = organicFace?.resolvedExpression ?: pose.facialExpression,
                    mouthOpen = effectiveMouthOpen,
                    happySmile = pose.happySmile,
                    mouthSlotOverride = effectiveMouthSlot
                )
                if (mouthBmp != null && !mouthBmp.isRecycled) {
                    canvas.save()
                    val cheekLiftY = -(organicFace?.cheekSquint ?: 0f) * 0.9f * s
                    canvas.translate(
                        faceShiftX * 0.85f + lipTx.dx * headBoxW,
                        -11.5f * s + cheekLiftY + lipTx.dy * headBoxH
                    )
                    val sxMouth = (organicFace?.mouthScaleX ?: 1f) * lipTx.scaleX
                    val syMouth = (organicFace?.mouthScaleY ?: if (mouthSlotOverride == null && pose.mouthOpen > 0.15f) {
                        1f + pose.mouthOpen * 0.35f
                    } else 1f) * lipTx.scaleY
                    canvas.scale(sxMouth, syMouth)
                    drawBitmapAnchored(canvas, mouthBmp, 20f * s, 13f * s, 0.50f, 0.50f, paint, scratch.dst)
                    canvas.restore()
                }
            }

            // HAIR_FRONT & ACCESSORY (on top of head & face with 0.08s phase-lagged secondary sway)
            val hairFrontBmp = slices[AtlasPartSlot.HAIR_FRONT]
            if (hairFrontBmp != null && !hairFrontBmp.isRecycled) {
                canvas.save()
                canvas.translate(hairFrontTx.dx * headBoxW, -37f * s + hairFrontTx.dy * headBoxH)
                if (hairFrontTx.rotationDeltaDeg != 0f) {
                    canvas.rotate(hairFrontTx.rotationDeltaDeg)
                }
                canvas.scale(hairFrontTx.scaleX, hairFrontTx.scaleY)
                drawBitmapAnchored(canvas, hairFrontBmp, 72f * s, 54f * s, 0.50f, 0.50f, paint, scratch.dst)
                canvas.restore()
            }

            val accBmp = slices[AtlasPartSlot.ACCESSORY]
            if (accBmp != null && !accBmp.isRecycled) {
                canvas.save()
                canvas.translate(accTx.dx * headBoxW, -49f * s + accTx.dy * headBoxH)
                val accRot = pose.accessoryFlutterDeg * 0.25f + accTx.rotationDeltaDeg
                if (accRot != 0f) {
                    canvas.rotate(accRot)
                }
                canvas.scale(accTx.scaleX, accTx.scaleY)
                drawBitmapAnchored(canvas, accBmp, 64f * s, 44f * s, 0.50f, 0.72f, paint, scratch.dst)
                canvas.restore()
            }

            // Head-socket Stage Prop
            if (propType != CharacterPropType.NONE && propAttachment == PropAttachmentPoint.HEAD) {
                canvas.save()
                canvas.translate(accTx.dx * headBoxW, -51f * s + accTx.dy * headBoxH)
                PropAndModularChartRenderer.drawPropAtSocket(
                    canvas, propType, customPropBitmap, s * propScale, pose.propSwayDeg * 0.78f, alphaInt,
                    pose.propSwayOffsetX * s, pose.propSwayOffsetY * s
                )
                canvas.restore()
            }

            canvas.restore() // restore head bone
        }

        if (p3dActive) {
            // Exact 5-angle 2.5D Z-order (Guardrails #2 & #6 — zero mid-stride arm popping, LEFT-near 3/4 BACK)
            drawHairBack()
            for (layer in limbFX.layerOrder) {
                when (layer) {
                    Pseudo3DPartLayer.L_LEG -> drawLeftAtlasLeg()
                    Pseudo3DPartLayer.R_LEG -> drawRightAtlasLeg()
                    Pseudo3DPartLayer.L_ARM -> drawLeftAtlasArm()
                    Pseudo3DPartLayer.R_ARM -> drawRightAtlasArm()
                    Pseudo3DPartLayer.NECK -> Unit
                    Pseudo3DPartLayer.TORSO -> drawTorsoPart()
                    Pseudo3DPartLayer.BODY_ACC -> Unit
                    Pseudo3DPartLayer.HEAD -> drawHeadGroup()
                }
            }
        } else {
            // 100% Backward-compatible legacy Z-order when Pseudo-3D is disabled (Guardrail #8)
            drawHairBack()
            if (armLayering.leftArmBehindTorso) drawLeftAtlasArm()
            if (armLayering.rightArmBehindTorso) drawRightAtlasArm()
            drawLeftAtlasLeg()
            drawRightAtlasLeg()
            drawTorsoPart()
            drawHeadGroup()
            if (!armLayering.leftArmBehindTorso) drawLeftAtlasArm()
            if (!armLayering.rightArmBehindTorso) drawRightAtlasArm()
        }

        paint.colorFilter = null
    }

        // (Legacy lines 260..458 moved cleanly into drawHeadGroup() above)

    private fun drawArmChain(
        canvas: Canvas,
        originX: Float,
        originY: Float,
        upperDeg: Float,
        lowerDeg: Float,
        upperBmp: Bitmap?,
        lowerBmp: Bitmap?,
        handBmp: Bitmap?,
        s: Float,
        paint: Paint,
        scratch: DrawScratch,
        alphaInt: Int,
        showGuide: Boolean,
        propType: CharacterPropType,
        customPropBitmap: Bitmap?,
        propScale: Float,
        swayDeg: Float,
        swayOffsetX: Float = 0f,
        swayOffsetY: Float = 0f,
        limbScaleX: Float = 1f,
        limbScaleY: Float = 1f
    ) {
        val upperLen = 28f * s
        val lowerLen = 25f * s

        canvas.save()
        canvas.translate(originX, originY)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(upperDeg)

        if (upperBmp != null && !upperBmp.isRecycled) {
            drawBitmapAnchored(canvas, upperBmp, 22f * s, upperLen * 1.25f, 0.50f, 0.14f, paint, scratch.dst)
        } else if (showGuide) {
            drawGhostCapsule(canvas, 0f, upperLen * 0.5f, 12f * s, upperLen, 0x35F59E0B, alphaInt, scratch)
        }

        canvas.translate(0f, upperLen)
        canvas.rotate(lowerDeg)

        if (lowerBmp != null && !lowerBmp.isRecycled) {
            drawBitmapAnchored(canvas, lowerBmp, 20f * s, lowerLen * 1.22f, 0.50f, 0.14f, paint, scratch.dst)
        } else if (showGuide) {
            drawGhostCapsule(canvas, 0f, lowerLen * 0.5f, 10f * s, lowerLen, 0x35FBBF24, alphaInt, scratch)
        }

        canvas.translate(0f, lowerLen)
        if (handBmp != null && !handBmp.isRecycled) {
            drawBitmapAnchored(canvas, handBmp, 22f * s, 22f * s, 0.50f, 0.18f, paint, scratch.dst)
        } else if (showGuide) {
            scratch.guideFill.color = Color.argb((alphaInt * 0.35f).toInt(), 45, 212, 191)
            canvas.drawCircle(0f, 4f * s, 6.5f * s, scratch.guideFill)
        }

        if (propType != CharacterPropType.NONE) {
            PropAndModularChartRenderer.drawPropAtSocket(
                canvas, propType, customPropBitmap, s * propScale, swayDeg, alphaInt,
                swayOffsetX, swayOffsetY
            )
        }
        canvas.restore()
    }

    private fun drawLegChain(
        canvas: Canvas,
        originX: Float,
        originY: Float,
        upperDeg: Float,
        lowerDeg: Float,
        upperBmp: Bitmap?,
        lowerBmp: Bitmap?,
        s: Float,
        paint: Paint,
        scratch: DrawScratch,
        alphaInt: Int,
        showGuide: Boolean,
        limbScaleX: Float = 1f,
        limbScaleY: Float = 1f,
        lowerMirrorX: Float = 1f
    ) {
        val upperLen = 33f * s
        val lowerLen = 34f * s

        canvas.save()
        canvas.translate(originX, originY)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(upperDeg)

        if (upperBmp != null && !upperBmp.isRecycled) {
            drawBitmapAnchored(canvas, upperBmp, 26f * s, upperLen * 1.25f, 0.50f, 0.14f, paint, scratch.dst)
        } else if (showGuide) {
            drawGhostCapsule(canvas, 0f, upperLen * 0.5f, 14f * s, upperLen, 0x358B5CF6, alphaInt, scratch)
        }

        canvas.translate(0f, upperLen)
        canvas.rotate(lowerDeg)

        if (lowerBmp != null && !lowerBmp.isRecycled) {
            if (lowerMirrorX < 0f) {
                canvas.save()
                canvas.scale(-1f, 1f)
                drawBitmapAnchored(canvas, lowerBmp, 24f * s, lowerLen * 1.25f, 0.50f, 0.14f, paint, scratch.dst)
                canvas.restore()
            } else {
                drawBitmapAnchored(canvas, lowerBmp, 24f * s, lowerLen * 1.25f, 0.50f, 0.14f, paint, scratch.dst)
            }
        } else if (showGuide) {
            drawGhostCapsule(canvas, 0f, lowerLen * 0.5f, 13f * s, lowerLen, 0x35A78BFA, alphaInt, scratch)
        }
        canvas.restore()
    }

    private fun resolveHandBitmap(
        slices: Map<AtlasPartSlot, Bitmap>,
        handPose: HandPoseType,
        isLeft: Boolean
    ): Bitmap? {
        val primary = when (handPose) {
            HandPoseType.OPEN -> AtlasPartSlot.HAND_OPEN
            HandPoseType.FIST -> AtlasPartSlot.HAND_FIST
            HandPoseType.POINT -> AtlasPartSlot.HAND_POINT
            HandPoseType.PROP_GRIP -> if (isLeft) AtlasPartSlot.PROP_HAND_L else AtlasPartSlot.PROP_HAND_R
        }
        return slices[primary]
            ?: slices[AtlasPartSlot.HAND_OPEN]
            ?: slices[AtlasPartSlot.HAND_FIST]
            ?: slices[AtlasPartSlot.PROP_HAND_R]
            ?: slices[AtlasPartSlot.PROP_HAND_L]
    }

    private fun resolveEyebrowBitmap(
        slices: Map<AtlasPartSlot, Bitmap>,
        expression: FacialExpression,
        happySmile: Boolean,
        browSlotOverride: AtlasPartSlot? = null
    ): Bitmap? {
        if (browSlotOverride != null) {
            return slices[browSlotOverride] ?: slices[AtlasPartSlot.BROW_IDLE] ?: slices[AtlasPartSlot.BROW_HAPPY]
        }
        val target = when (expression) {
            FacialExpression.HAPPY, FacialExpression.LAUGHING -> AtlasPartSlot.BROW_HAPPY
            FacialExpression.ANGRY -> AtlasPartSlot.BROW_ANGRY
            FacialExpression.SAD, FacialExpression.SHOCKED -> AtlasPartSlot.BROW_SCARED
            FacialExpression.AUTO -> if (happySmile) AtlasPartSlot.BROW_HAPPY else AtlasPartSlot.BROW_IDLE
            else -> AtlasPartSlot.BROW_IDLE
        }
        return slices[target] ?: slices[AtlasPartSlot.BROW_IDLE] ?: slices[AtlasPartSlot.BROW_HAPPY]
    }

    private fun resolveMouthBitmap(
        slices: Map<AtlasPartSlot, Bitmap>,
        expression: FacialExpression,
        mouthOpen: Float,
        happySmile: Boolean,
        mouthSlotOverride: AtlasPartSlot?
    ): Bitmap? {
        if (mouthSlotOverride != null) {
            return slices[mouthSlotOverride] ?: slices[AtlasPartSlot.LIP_IDLE]
        }
        val target = when {
            expression == FacialExpression.SHOCKED -> AtlasPartSlot.LIP_SHOCKED
            expression == FacialExpression.ANGRY -> AtlasPartSlot.LIP_ANGRY
            expression == FacialExpression.SAD -> AtlasPartSlot.LIP_SCARED
            expression == FacialExpression.HAPPY || expression == FacialExpression.LAUGHING -> AtlasPartSlot.LIP_HAPPY
            expression == FacialExpression.TALKING || mouthOpen > 0.25f -> {
                when {
                    mouthOpen > 0.72f -> AtlasPartSlot.LIP_SHOCKED
                    mouthOpen > 0.45f -> AtlasPartSlot.LIP_HAPPY
                    else -> AtlasPartSlot.LIP_SCARED
                }
            }
            happySmile -> AtlasPartSlot.LIP_HAPPY
            else -> AtlasPartSlot.LIP_IDLE
        }
        return slices[target]
            ?: slices[AtlasPartSlot.LIP_IDLE]
            ?: slices[AtlasPartSlot.LIP_HAPPY]
            ?: slices[AtlasPartSlot.LIP_SHOCKED]
    }

    private fun drawBitmapAnchored(
        canvas: Canvas,
        bmp: Bitmap,
        boxW: Float,
        boxH: Float,
        pivotU: Float,
        pivotV: Float,
        paint: Paint,
        dst: RectF
    ) {
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val boxAspect = boxW / boxH.coerceAtLeast(1f)
        val drawW: Float
        val drawH: Float
        if (aspect > boxAspect) {
            drawW = boxW
            drawH = boxW / aspect
        } else {
            drawH = boxH
            drawW = boxH * aspect
        }
        val left = -drawW * pivotU
        val top = -drawH * pivotV
        dst.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, null, dst, paint)
    }

    /**
     * Zero-allocation 3×3 Canvas.drawBitmapMesh spherical head warp for `faceBakedInHead == true`
     * atlas characters. Preserves crisp head edges with zero vertical skewY shear.
     */
    private fun drawHeadBitmapMeshWarped(
        canvas: Canvas,
        bmp: Bitmap,
        boxW: Float,
        boxH: Float,
        pivotU: Float,
        pivotV: Float,
        pseudo3D: Pseudo3DConfig,
        paint: Paint,
        verts: FloatArray
    ) {
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val boxAspect = boxW / boxH.coerceAtLeast(1f)
        val drawW: Float
        val drawH: Float
        if (aspect > boxAspect) {
            drawW = boxW
            drawH = boxW / aspect
        } else {
            drawH = boxH
            drawW = boxH * aspect
        }
        val left = -drawW * pivotU
        val top = -drawH * pivotV
        Pseudo3DRigEngine.fillHeadMeshVertices(drawW, drawH, pseudo3D, verts)
        canvas.save()
        canvas.translate(left, top)
        canvas.drawBitmapMesh(bmp, 3, 3, verts, 0, null, 0, paint)
        canvas.restore()
    }

    private fun drawGhostCapsule(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        color: Int,
        alphaInt: Int,
        scratch: DrawScratch
    ) {
        scratch.guideFill.color = Color.argb((Color.alpha(color) * alphaInt) / 255, Color.red(color), Color.green(color), Color.blue(color))
        scratch.guideStroke.color = Color.argb((alphaInt * 0.45f).toInt(), 148, 163, 184)
        scratch.guideStroke.strokeWidth = 1.6f
        scratch.dst.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
        val rad = minOf(w, h) * 0.42f
        canvas.drawRoundRect(scratch.dst, rad, rad, scratch.guideFill)
        canvas.drawRoundRect(scratch.dst, rad, rad, scratch.guideStroke)
    }

    private fun drawGhostHead(
        canvas: Canvas,
        s: Float,
        alphaInt: Int,
        scratch: DrawScratch
    ) {
        scratch.guideFill.color = Color.argb((alphaInt * 0.25f).toInt(), 56, 189, 248)
        scratch.guideStroke.color = Color.argb((alphaInt * 0.55f).toInt(), 148, 163, 184)
        scratch.guideStroke.strokeWidth = 1.8f * s
        canvas.drawCircle(0f, -25f * s, 23f * s, scratch.guideFill)
        canvas.drawCircle(0f, -25f * s, 23f * s, scratch.guideStroke)
    }
}
