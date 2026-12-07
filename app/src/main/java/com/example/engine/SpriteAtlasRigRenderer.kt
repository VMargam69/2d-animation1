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
        val guideFill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.FILL }
        val guideStroke = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dst = RectF()
        val patchRect = RectF()
        val autoPatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val shadowRect = RectF()
        val shadowMatrix = Matrix()
        val shadowGradient = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(0x66120B07, 0x3D120B07, 0x00120B07),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        val eyeClipPath = Path()
        val guidePath = Path()
        val detailPath = Path()
        val refCanvas = AndroidRef2DCanvas(guidePath, detailPath, guideFill, guideStroke, dst)
        val headMeshVerts = FloatArray(32)
        val rigSlots = Pseudo3DRigEngine.MutableRigSlotTransforms()
        // Quantized brightness ColorMatrixColorFilter pool (0.60f..1.40f in 0.02f steps -> 41 slots, zero per-frame alloc)
        val brightnessFilters = arrayOfNulls<ColorMatrixColorFilter>(41)
        val brightnessMatrix = ColorMatrix()
        var lastTintColor: Int? = null
        var cachedTintFilter: PorterDuffColorFilter? = null

        // 32-entry primitive ring cache for Auto-Patch joint color sampling (eliminates 40 JNI getPixel() calls/frame!)
        private val patchCacheSize = 32
        private val patchBmpIdentity = IntArray(patchCacheSize)
        private val patchBmpGen = IntArray(patchCacheSize)
        private val patchYBucket = IntArray(patchCacheSize)
        private val patchSampledArgb = IntArray(patchCacheSize)
        private var patchWriteCursor = 0

        fun getCachedAutoPatchArgb(bmp: Bitmap, sampleYFrac: Float): Int {
            val id = System.identityHashCode(bmp)
            val gen = bmp.generationId
            val yBucket = (sampleYFrac * 100f).toInt()
            for (i in 0 until patchCacheSize) {
                if (patchBmpIdentity[i] == id && patchBmpGen[i] == gen && patchYBucket[i] == yBucket) {
                    return patchSampledArgb[i]
                }
            }
            val sampled = sampleInteriorPatchArgb(bmp, sampleYFrac)
            val slot = patchWriteCursor
            patchBmpIdentity[slot] = id
            patchBmpGen[slot] = gen
            patchYBucket[slot] = yBucket
            patchSampledArgb[slot] = sampled
            patchWriteCursor = (slot + 1) and (patchCacheSize - 1)
            return sampled
        }

        private fun sampleInteriorPatchArgb(sampleBmp: Bitmap, sampleYFrac: Float): Int {
            val w = sampleBmp.width
            val h = sampleBmp.height
            if (w <= 2 || h <= 2) return 0
            val baseX = (w * 0.50f).toInt().coerceIn(1, w - 2)
            val baseY = (h * sampleYFrac).toInt().coerceIn(1, h - 2)
            val dx = (w * 0.12f).toInt().coerceAtLeast(1)
            val dy = (h * 0.06f).toInt().coerceAtLeast(1)
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0
            var count = 0
            for (i in 0 until 5) {
                val sx = when (i) {
                    1 -> (baseX - dx).coerceIn(0, w - 1)
                    2 -> (baseX + dx).coerceIn(0, w - 1)
                    else -> baseX
                }
                val sy = when (i) {
                    3 -> (baseY - dy).coerceIn(0, h - 1)
                    4 -> (baseY + dy).coerceIn(0, h - 1)
                    else -> baseY
                }
                val px = sampleBmp.getPixel(sx, sy)
                val a = (px ushr 24) and 0xFF
                if (a < 140) continue
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val lum = (299 * r + 587 * g + 114 * b) / 1000
                if (lum < 28 && count > 0) continue
                rSum += r
                gSum += g
                bSum += b
                aSum += a
                count++
            }
            if (count == 0) return 0
            return Color.argb(aSum / count, rSum / count, gSum / count, bSum / count)
        }

        fun tintFilter(tintColor: Int?): PorterDuffColorFilter? {
            if (tintColor == null) return null
            if (lastTintColor != tintColor || cachedTintFilter == null) {
                lastTintColor = tintColor
                cachedTintFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP)
            }
            return cachedTintFilter
        }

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
        drawGroundShadow: Boolean = true,
        rigFit: RigFitConfig = RigFitConfig(),
        showJointDebugOverlay: Boolean = false,
        leftHandDeg: Float = 0f,
        rightHandDeg: Float = 0f,
        bypassFrontBackArmClamp: Boolean = false,
        socketProps: List<BoneSocketAttachment> = emptyList()
    ) {
        val effSocketProps = PropAndModularChartRenderer.resolveEffectiveSocketList(
            socketProps = socketProps,
            legacyPropType = propType,
            legacyAttachment = propAttachment,
            legacyScale = propScale
        )
        val s = rigScale
        val fit = rigFit.sanitized()
        val alphaInt = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val scratch = scratchLocal.get()!!
        val paint = scratch.bmpPaint
        paint.alpha = alphaInt
        val baseTintFilter = scratch.tintFilter(tintOverlayColor)
        paint.colorFilter = baseTintFilter

        val effectiveOrientation = orientation ?: poseTemplate.defaultOrientation
        val isSide = effectiveOrientation == CharacterOrientation.SIDE
        val isThreeQuarterFront = effectiveOrientation == CharacterOrientation.THREE_QUARTER_FRONT
        val isThreeQuarterBack = effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK
        val isBack = effectiveOrientation == CharacterOrientation.BACK
        val isBackView = isBack || isThreeQuarterBack

        val shoulderSpread = (when (effectiveOrientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 22.5f
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 18.5f
            CharacterOrientation.SIDE -> 4.0f
        } + fit.shoulderX * 0.45f) * s
        val hipSpread = (when (effectiveOrientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 13.0f
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 11.0f
            CharacterOrientation.SIDE -> 4.5f
        } + fit.hipX * 0.40f) * s
        val faceShiftX = when (effectiveOrientation) {
            CharacterOrientation.FRONT -> 0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 5.0f * s
            CharacterOrientation.SIDE -> 14.0f * s
            CharacterOrientation.THREE_QUARTER_BACK -> -5.0f * s
            CharacterOrientation.BACK -> 0f
        }
        val shoulderOffsetY = fit.shoulderY * 0.35f * s
        val hipOffsetY = fit.hipY * 0.35f * s
        val neckOffsetY = fit.neckY * 0.35f * s
        val faceScaleMul = (fit.faceSc / 100f).coerceIn(0.40f, 1.60f)
        val eyeOffsetYFit = fit.eyeY * 0.25f * s
        val eyeGapFit = fit.eyeGap * 0.28f * s
        val mouthOffsetYFit = fit.mouthY * 0.25f * s

        val hasSeparateNeck = slices[AtlasPartSlot.NECK]?.let { !it.isRecycled } == true
        val hasSeparateFeet = (slices[AtlasPartSlot.R_FOOT] ?: slices[AtlasPartSlot.L_FOOT])?.let { !it.isRecycled } == true
        val headPivotY = (if (hasSeparateNeck) -38.5f else -36f) * s + neckOffsetY

        val p3dActive = pseudo3D.isActive
        // Symmetric A-pose/idle arms (e.g., +12° left / -12° right) are NOT locomotion — only flag moving
        // when legs actually swing or arms swing asymmetrically (walk/run/action)!
        val isMoving = kotlin.math.abs(pose.leftLegDeg - pose.rightLegDeg) > 4f ||
            kotlin.math.abs(pose.leftLegDeg) > 4f ||
            kotlin.math.abs(pose.rightLegDeg) > 4f ||
            kotlin.math.abs(pose.leftArmDeg + pose.rightArmDeg) > 6f ||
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
        val slots3D = scratch.rigSlots
        Pseudo3DRigEngine.fillAllRigSlotTransforms(effectiveOrientation, pseudo3D, timeSec, slots3D)
        val breathVerticalLiftNorm = slots3D.breathVerticalLiftNorm
        val breathShoulderLiftNorm = slots3D.breathShoulderLiftNorm
        val headBoxW = 56f * s
        val headBoxH = 65f * s
        val headTx = slots3D.head
        val torsoTx = slots3D.torso
        val hairBackTx = slots3D.hairBack
        val hairFrontTx = slots3D.hairFront
        val accTx = slots3D.acc
        val eyeWhiteTx = slots3D.eyeWhite
        val eyeballTx = slots3D.eyeball
        val eyelidTx = slots3D.eyelid
        val browTx = slots3D.brow
        val lipTx = slots3D.lip

        fun applyPartBrightness(brightness: Float) {
            paint.colorFilter = baseTintFilter ?: if (p3dActive) scratch.brightnessFilter(brightness) else null
        }

        val isBlinking = blinkOverride ?: pose.blinkClosed
        val headNodTotal = pose.headNodDeg + (organicFace?.headMicroNodDeg ?: 0f) + limbFX.headCounterRotDeg
        val hasAnyPart = slices.isNotEmpty()
        val showGuide = drawGhostFallbackWhenEmpty && !hasAnyPart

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
            val baseGroundY = if (hasSeparateFeet) 94f else 90f
            val cy = if (isReclining) (46f - pose.bodyBobY * 0.25f) * s + shOffY else (baseGroundY - pose.bodyBobY) * s + shOffY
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
                    headPivotY + (headTx.dy + hairBackTx.dy) * headBoxH - breathVerticalLiftNorm * 14f * s
                )
                canvas.rotate(headNodTotal + hairBackTx.rotationDeltaDeg)
                canvas.scale(hairBackTx.scaleX, hairBackTx.scaleY)
                // Crown-anchored so short & long back hair always hug the top of the skull seamlessly
                canvas.translate(0f, -58f * s)
                drawBitmapAnchored(canvas, hairBackBmp, 70f * s, 82f * s, 0.50f, 0.14f, paint, scratch.dst)
                canvas.restore()
                paint.colorFilter = baseTintFilter
            }
        }

        val isGuideIdleAPose = showGuide &&
            !bypassFrontBackArmClamp &&
            kotlin.math.abs(pose.leftLegDeg) < 3f &&
            kotlin.math.abs(pose.rightLegDeg) < 3f &&
            kotlin.math.abs(pose.leftArmDeg) <= 18f &&
            kotlin.math.abs(pose.rightArmDeg) <= 18f
        val isGuideIdleLegs = showGuide &&
            kotlin.math.abs(pose.leftLegDeg) <= 3f &&
            kotlin.math.abs(pose.rightLegDeg) <= 3f &&
            kotlin.math.abs(pose.leftKneeDeg) <= 3f &&
            kotlin.math.abs(pose.rightKneeDeg) <= 3f
        val guideLeftLegBaseDeg = if (isGuideIdleLegs) ReferenceHuman2DRenderer.guideLeftLegDeg(effectiveOrientation) else 0f
        val guideRightLegBaseDeg = if (isGuideIdleLegs) ReferenceHuman2DRenderer.guideRightLegDeg(effectiveOrientation) else 0f
        val guideLeftShX = ReferenceHuman2DRenderer.guideLeftShoulderX(effectiveOrientation) * s - fit.shoulderX * 0.45f * s
        val guideRightShX = ReferenceHuman2DRenderer.guideRightShoulderX(effectiveOrientation) * s + fit.shoulderX * 0.45f * s
        val guideShY = ReferenceHuman2DRenderer.guideShoulderY(effectiveOrientation) * s
        val guideLeftHipX = ReferenceHuman2DRenderer.guideLeftHipX(effectiveOrientation) * s - fit.hipX * 0.40f * s
        val guideRightHipX = ReferenceHuman2DRenderer.guideRightHipX(effectiveOrientation) * s + fit.hipX * 0.40f * s

        fun drawLeftAtlasArm() {
            val fx = limbFX.leftArm
            val effUpper = if (isGuideIdleAPose) {
                val base = ReferenceHuman2DRenderer.guideLeftArmDeg(effectiveOrientation)
                base + (pose.leftArmDeg - 12f) * (if (isSide) 0.25f else 0.35f)
            } else if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.leftArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.leftArmDeg + if (bypassFrontBackArmClamp) 0f else limbFX.armRestCompensationDeg * 0.25f
            }
            val effLower = if (isGuideIdleAPose) {
                ReferenceHuman2DRenderer.guideLeftForearmDeg(effectiveOrientation)
            } else if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.leftForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.leftForearmDeg
            }
            val (upperBmp, upperMirror) = AtlasSchemaEngine.resolveDualSidePart(
                slices, AtlasPartSlot.L_UPPER_ARM, AtlasPartSlot.R_UPPER_ARM, requestLeft = true
            )
            val (lowerBmp, lowerMirror) = AtlasSchemaEngine.resolveDualSidePart(
                slices, AtlasPartSlot.L_LOWER_ARM, AtlasPartSlot.R_LOWER_ARM, requestLeft = true
            )
            val (handBmp, handMirror) = resolveHandBitmapWithMirror(slices, handPose, isLeft = true)
            applyPartBrightness(fx.brightness)
            drawArmChain(
                canvas = canvas,
                originX = (if (showGuide) guideLeftShX else -shoulderSpread) * torsoTx.scaleX + leftFollow.offsetX + torsoTx.dx * 32f * s,
                originY = (if (showGuide) guideShY else -28.5f * s) + shoulderOffsetY + leftFollow.offsetY - breathShoulderLiftNorm * 18f * s,
                upperDeg = effUpper,
                lowerDeg = effLower,
                handDeg = if (isGuideIdleAPose) ReferenceHuman2DRenderer.guideHandDropDeg(effectiveOrientation, isLeft = true) + leftHandDeg else leftHandDeg,
                upperBmp = upperBmp,
                lowerBmp = lowerBmp,
                handBmp = handBmp,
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
                limbScaleX = if (isGuideIdleAPose) 1f else fx.scaleX,
                limbScaleY = if (isGuideIdleAPose) 1f else fx.scaleY,
                rigFit = fit,
                upperMirrorX = upperMirror,
                lowerMirrorX = lowerMirror,
                handMirrorX = handMirror,
                handPose = handPose,
                showJointDebugOverlay = showJointDebugOverlay,
                guideAccentColor = 0xFF38BDF8.toInt(),
                isBackLimbGuide = if (showGuide) (isSide || isThreeQuarterBack) else armLayering.leftArmBehindTorso,
                limbSideSign = -1f,
                socketProps = effSocketProps,
                handSocket = PropAttachmentPoint.LEFT_HAND,
                orientation = effectiveOrientation
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawRightAtlasArm() {
            val fx = limbFX.rightArm
            val effUpper = if (isGuideIdleAPose) {
                val base = ReferenceHuman2DRenderer.guideRightArmDeg(effectiveOrientation)
                base + (pose.rightArmDeg + 12f) * (if (isSide) 0.25f else 0.35f)
            } else if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.rightArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.rightArmDeg + if (bypassFrontBackArmClamp) 0f else limbFX.armRestCompensationDeg * 0.25f
            }
            val effLower = if (isGuideIdleAPose) {
                ReferenceHuman2DRenderer.guideRightForearmDeg(effectiveOrientation)
            } else if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.rightForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.rightForearmDeg
            }
            val (handBmp, handMirror) = resolveHandBitmapWithMirror(slices, handPose, isLeft = false)
            applyPartBrightness(fx.brightness)
            drawArmChain(
                canvas = canvas,
                originX = (if (showGuide) guideRightShX else shoulderSpread) * torsoTx.scaleX + rightFollow.offsetX + torsoTx.dx * 32f * s,
                originY = (if (showGuide) guideShY else -28.5f * s) + shoulderOffsetY + rightFollow.offsetY - breathShoulderLiftNorm * 18f * s,
                upperDeg = effUpper,
                lowerDeg = effLower,
                handDeg = if (isGuideIdleAPose) ReferenceHuman2DRenderer.guideHandDropDeg(effectiveOrientation, isLeft = false) + rightHandDeg else rightHandDeg,
                upperBmp = slices[AtlasPartSlot.R_UPPER_ARM],
                lowerBmp = slices[AtlasPartSlot.R_LOWER_ARM],
                handBmp = handBmp,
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
                limbScaleX = if (isGuideIdleAPose) 1f else fx.scaleX,
                limbScaleY = if (isGuideIdleAPose) 1f else fx.scaleY,
                rigFit = fit,
                handMirrorX = handMirror,
                handPose = handPose,
                showJointDebugOverlay = showJointDebugOverlay,
                guideAccentColor = 0xFFF59E0B.toInt(),
                isBackLimbGuide = if (showGuide) isThreeQuarterFront else armLayering.rightArmBehindTorso,
                limbSideSign = 1f,
                socketProps = effSocketProps,
                handSocket = PropAttachmentPoint.RIGHT_HAND,
                orientation = effectiveOrientation
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawLeftAtlasLeg() {
            val fx = limbFX.leftLeg
            applyPartBrightness(fx.brightness)
            val (upperBmp, upperMirror) = AtlasSchemaEngine.resolveDualSidePart(
                slices, AtlasPartSlot.L_UPPER_LEG, AtlasPartSlot.R_UPPER_LEG, requestLeft = true
            )
            val (lowerBmp, lowerMirror) = AtlasSchemaEngine.resolveDualSidePart(
                slices, AtlasPartSlot.L_LOWER_LEG, AtlasPartSlot.R_LOWER_LEG, requestLeft = true
            )
            val (footBmp, footMirrorAuto) = AtlasSchemaEngine.resolveDualSidePart(
                slices, AtlasPartSlot.L_FOOT, AtlasPartSlot.R_FOOT, requestLeft = true
            )
            // Guardrail #7: Preserve consistent shoe facing direction across all 5 angles
            val footMirror = if (p3dActive && effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK) -1f else 1f
            val effectiveFootMirror = if (footMirrorAuto) -footMirror else footMirror
            drawLegChain(
                canvas = canvas,
                originX = if (showGuide) guideLeftHipX else -hipSpread,
                originY = 23f * s + hipOffsetY,
                upperDeg = guideLeftLegBaseDeg + pose.leftLegDeg,
                lowerDeg = pose.leftKneeDeg,
                upperBmp = upperBmp,
                lowerBmp = lowerBmp,
                footBmp = footBmp,
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                limbScaleX = if (isGuideIdleLegs) 1f else fx.scaleX,
                limbScaleY = if (isGuideIdleLegs) 1f else fx.scaleY,
                upperMirrorX = upperMirror,
                lowerMirrorX = if (lowerMirror) -footMirror else footMirror,
                footMirrorX = if (showGuide && (footBmp == null || footBmp.isRecycled)) -1f else effectiveFootMirror,
                rigFit = fit,
                showJointDebugOverlay = showJointDebugOverlay,
                guideAccentColor = 0xFFA78BFA.toInt(),
                isBackLimbGuide = isSide,
                limbSideSign = -1f,
                guideOrientation = effectiveOrientation,
                footCounterRotDeg = if (isGuideIdleLegs) -guideLeftLegBaseDeg else 0f
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawRightAtlasLeg() {
            val fx = limbFX.rightLeg
            applyPartBrightness(fx.brightness)
            val footMirror = if (p3dActive && effectiveOrientation == CharacterOrientation.THREE_QUARTER_BACK) -1f else 1f
            val rFootBmp = slices[AtlasPartSlot.R_FOOT]
            drawLegChain(
                canvas = canvas,
                originX = if (showGuide) guideRightHipX else hipSpread,
                originY = 23f * s + hipOffsetY,
                upperDeg = guideRightLegBaseDeg + pose.rightLegDeg,
                lowerDeg = pose.rightKneeDeg,
                upperBmp = slices[AtlasPartSlot.R_UPPER_LEG],
                lowerBmp = slices[AtlasPartSlot.R_LOWER_LEG],
                footBmp = rFootBmp,
                s = s,
                paint = paint,
                scratch = scratch,
                alphaInt = alphaInt,
                showGuide = showGuide,
                limbScaleX = if (isGuideIdleLegs) 1f else fx.scaleX,
                limbScaleY = if (isGuideIdleLegs) 1f else fx.scaleY,
                lowerMirrorX = footMirror,
                footMirrorX = if (showGuide && (rFootBmp == null || rFootBmp.isRecycled)) 1f else footMirror,
                rigFit = fit,
                showJointDebugOverlay = showJointDebugOverlay,
                guideAccentColor = 0xFF34D399.toInt(),
                isBackLimbGuide = isThreeQuarterFront || isThreeQuarterBack,
                limbSideSign = 1f,
                guideOrientation = effectiveOrientation,
                footCounterRotDeg = if (isGuideIdleLegs) -guideRightLegBaseDeg else 0f
            )
            paint.colorFilter = baseTintFilter
        }

        fun drawNeckPart() {
            val neckBmp = slices[AtlasPartSlot.NECK]
            if (neckBmp != null && !neckBmp.isRecycled) {
                canvas.save()
                canvas.translate(torsoTx.dx * 32f * s, -32f * s + neckOffsetY * 0.45f - breathVerticalLiftNorm * 10f * s)
                drawBitmapAnchored(canvas, neckBmp, 16.5f * s, 22f * s, 0.50f, 0.72f, paint, scratch.dst)
                canvas.restore()
            } else if (showGuide) {
                canvas.save()
                canvas.translate(torsoTx.dx * 32f * s, -32f * s + neckOffsetY * 0.45f - breathVerticalLiftNorm * 10f * s)
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawNeck(scratch.refCanvas, s, effectiveOrientation, alphaInt)
                canvas.restore()
            }
        }

        fun drawBodyAccPart() {
            val bodyAccBmp = slices[AtlasPartSlot.ACCESSORY_BODY] ?: return
            if (bodyAccBmp.isRecycled) return
            canvas.save()
            canvas.translate(
                torsoTx.dx * 42f * s,
                -33.5f * s + neckOffsetY * 0.25f + torsoTx.dy * 42f * s - breathVerticalLiftNorm * 10f * s
            )
            if (p3dActive) {
                canvas.rotate(torsoTx.rotationDeltaDeg + pose.accessoryFlutterDeg * 0.20f)
                canvas.scale(torsoTx.scaleX, torsoTx.scaleY)
            } else if (pose.accessoryFlutterDeg != 0f) {
                canvas.rotate(pose.accessoryFlutterDeg * 0.14f)
            }
            val bodyW = if (isSide) 46f * s else 60f * s
            drawBitmapAnchored(canvas, bodyAccBmp, bodyW, 40f * s, 0.50f, 0.26f, paint, scratch.dst)
            canvas.restore()
        }

        fun drawTorsoPart() {
            val bodyBmp = slices[AtlasPartSlot.CHEST_BODY]
            canvas.save()
            if (p3dActive) {
                canvas.translate(torsoTx.dx * 48f * s, torsoTx.dy * 48f * s)
                canvas.rotate(torsoTx.rotationDeltaDeg)
                canvas.scale(torsoTx.scaleX, torsoTx.scaleY)
            }
            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(0f, -6f * s)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.BACK,
                    behindPass = true,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.55f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s * 0.5f,
                    swayOffsetY = pose.propSwayOffsetY * s * 0.5f,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()

                canvas.save()
                canvas.translate(0f, 21f * s)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.WAIST,
                    behindPass = true,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.65f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s * 0.6f,
                    swayOffsetY = pose.propSwayOffsetY * s * 0.6f,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()
            }
            if (bodyBmp != null && !bodyBmp.isRecycled) {
                val bodyW = if (isSide) 44f * s else 58f * s
                drawBitmapAnchored(canvas, bodyBmp, bodyW, 68f * s, 0.50f, 0.54f, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawTorso(scratch.refCanvas, s, effectiveOrientation, alphaInt)
            }
            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(0f, -6f * s)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.BACK,
                    behindPass = false,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.55f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s * 0.5f,
                    swayOffsetY = pose.propSwayOffsetY * s * 0.5f,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()

                canvas.save()
                canvas.translate(0f, 21f * s)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.WAIST,
                    behindPass = false,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.65f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s * 0.6f,
                    swayOffsetY = pose.propSwayOffsetY * s * 0.6f,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()
            }
            canvas.restore()
        }

        fun drawHeadGroup() {
            // Anchored directly to neck/collar pivot + RigFit neckY offset
            canvas.save()
            canvas.translate(
                headTx.dx * headBoxW,
                headPivotY + headTx.dy * headBoxH - breathVerticalLiftNorm * 14f * s
            )
            canvas.rotate(headNodTotal)

            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(accTx.dx * headBoxW, -58f * s + accTx.dy * headBoxH)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.HEAD,
                    behindPass = true,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.78f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s,
                    swayOffsetY = pose.propSwayOffsetY * s,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()
            }

            // Optional dedicated studio_v1 EAR slot behind cranium on Front / 3-4 / Back views
            val earBmp = slices[AtlasPartSlot.EAR]?.takeIf { !it.isRecycled }
            if (earBmp != null && !isSide) {
                if (effectiveOrientation == CharacterOrientation.FRONT || isBack) {
                    canvas.save()
                    canvas.translate(-25.5f * s, -22.5f * s)
                    drawBitmapAnchored(canvas, earBmp, 12f * s, 16f * s, 0.50f, 0.50f, paint, scratch.dst)
                    canvas.restore()

                    canvas.save()
                    canvas.translate(25.5f * s, -22.5f * s)
                    drawBitmapAnchoredMirrored(canvas, earBmp, 12f * s, 16f * s, 0.50f, 0.50f, true, paint, scratch.dst)
                    canvas.restore()
                } else {
                    canvas.save()
                    val earX = if (isThreeQuarterFront) -24.5f * s else -23.0f * s
                    canvas.translate(earX, -22.5f * s)
                    drawBitmapAnchored(canvas, earBmp, 12f * s, 16f * s, 0.50f, 0.50f, paint, scratch.dst)
                    canvas.restore()
                }
            }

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
                        pivotV = 0.88f,
                        pseudo3D = pseudo3D,
                        paint = paint,
                        verts = scratch.headMeshVerts
                    )
                } else {
                    canvas.save()
                    if (p3dActive) {
                        canvas.scale(headTx.scaleX, headTx.scaleY)
                    }
                    drawBitmapAnchored(canvas, headBmp, headBoxW, headBoxH, 0.50f, 0.88f, paint, scratch.dst)
                    canvas.restore()
                }
            } else if (showGuide) {
                val guideExpr = organicFace?.resolvedExpression ?: pose.facialExpression
                val baseMouthOpen = (organicFace?.mouthOpen ?: pose.mouthOpen).coerceIn(0f, 1f)
                val synthesizedTalkWave = if (guideExpr == FacialExpression.TALKING && baseMouthOpen <= 0.005f) {
                    val w1 = 0.5f + 0.5f * kotlin.math.sin(timeSec * 11.2f)
                    val w2 = 0.62f + 0.38f * kotlin.math.sin(timeSec * 17.8f + 0.9f)
                    ((w1 * w2 - 0.14f) / 0.86f).coerceIn(0f, 1f)
                } else {
                    baseMouthOpen
                }
                val guideMouthWidth = (organicFace?.mouthScaleX ?: 1f).coerceIn(0.72f, 1.25f)
                val guideMouthSlot = mouthSlotOverride ?: organicFace?.resolvedMouthSlot
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawHead(
                    canvas = scratch.refCanvas,
                    s = s,
                    orientation = effectiveOrientation,
                    blinkClosed = isBlinking,
                    facialExpression = guideExpr,
                    alphaInt = alphaInt,
                    mouthOpen = synthesizedTalkWave,
                    mouthWidthScale = guideMouthWidth,
                    speechPhase = timeSec,
                    mouthSlotOverride = guideMouthSlot
                )
            }

            // On SIDE profile, ear sits cleanly ON TOP of the side jaw/cranium
            if (earBmp != null && isSide) {
                canvas.save()
                canvas.translate(-6.5f * s, -22f * s)
                drawBitmapAnchored(canvas, earBmp, 12f * s, 16f * s, 0.50f, 0.50f, paint, scratch.dst)
                canvas.restore()
            }

            val eyeY = -22.2f * s + eyeOffsetYFit + eyeWhiteTx.dy * headBoxH
            val eyeParallaxX = eyeWhiteTx.dx * headBoxW
            val eyeCount = if (isSide) 1 else 2
            val eyeX0 = when {
                isSide -> faceShiftX + eyeParallaxX
                isThreeQuarterFront -> -6.5f * s - eyeGapFit + faceShiftX + eyeParallaxX
                else -> -11.5f * s - eyeGapFit + eyeParallaxX
            }
            val eyeX1 = when {
                isSide -> eyeX0
                isThreeQuarterFront -> 13.5f * s + eyeGapFit + faceShiftX + eyeParallaxX
                else -> 11.5f * s + eyeGapFit + eyeParallaxX
            }

            if (!skipFaceOverlays && !isBackView) {
                // Eyes (Eye White -> Clipped Eyeball -> Blink/Squint Eyelid ONLY when closing or closed!)
                val eyeWhite = slices[AtlasPartSlot.EYE_WHITE]?.takeIf { !it.isRecycled }
                val eyeball = slices[AtlasPartSlot.EYEBALL]?.takeIf { !it.isRecycled }
                val eyelid = slices[AtlasPartSlot.EYELID]?.takeIf { !it.isRecycled }
                val hasAnyEyeSlice = eyeWhite != null || eyeball != null || eyelid != null

                if (hasAnyEyeSlice) {
                    for (idx in 0 until eyeCount) {
                        val ex = if (idx == 0) eyeX0 else eyeX1
                        val isRightEye = idx == 1 || (isSide && idx == 0)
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
                        val eyeForeshortenX = when {
                            isSide -> 0.78f
                            isThreeQuarterFront && idx == 1 -> 0.86f
                            else -> 1f
                        }
                        val mirrorEyeShell = !isSide && idx == 0
                        val eyeW = 14.2f * s * faceScaleMul * eyeForeshortenX
                        val eyeH = 11.2f * s * faceScaleMul

                        canvas.save()
                        canvas.translate(ex, eyeY)
                        if (p3dActive) {
                            canvas.scale(eyeWhiteTx.scaleX, eyeWhiteTx.scaleY)
                        }
                        if (eyeClosed) {
                            if (eyelid != null) {
                                val closedY = if (happyArc > 0.5f) -0.8f * s else 0.8f * s
                                canvas.translate(0f, closedY)
                                drawBitmapAnchoredMirrored(canvas, eyelid, eyeW * 1.12f, eyeH * 0.72f, 0.50f, 0.50f, mirrorEyeShell, paint, scratch.dst)
                            } else if (eyeWhite != null || eyeball != null) {
                                scratch.guideStroke.color = Color.argb(alphaInt, 24, 24, 36)
                                scratch.guideStroke.strokeWidth = 2.2f * s
                                if (happyArc > 0.45f) {
                                    scratch.dst.set(-5.2f * s, -2.8f * s, 5.2f * s, 3.2f * s)
                                    canvas.drawArc(scratch.dst, 195f, 150f, false, scratch.guideStroke)
                                } else {
                                    canvas.drawLine(-5.5f * s, 0f, 5.5f * s, 0f, scratch.guideStroke)
                                }
                            }
                        } else {
                            if (eyeWhite != null) {
                                canvas.save()
                                canvas.scale(1f, eyeOpenScaleY)
                                drawBitmapAnchoredMirrored(canvas, eyeWhite, eyeW, eyeH, 0.50f, 0.50f, mirrorEyeShell, paint, scratch.dst)
                                canvas.restore()
                            }
                            if (eyeball != null) {
                                val baseLookX = if (isThreeQuarterFront || isSide) 1.2f * s else 0f
                                val extraP3dLookX = if (p3dActive) (eyeballTx.dx - eyeWhiteTx.dx) * headBoxW else 0f
                                val extraP3dLookY = if (p3dActive) (eyeballTx.dy - eyeWhiteTx.dy) * headBoxH else 0f
                                val lookX = baseLookX + (organicFace?.eyeLookX ?: 0f) * 2.0f * s + extraP3dLookX
                                val lookY = (organicFace?.eyeLookY ?: 0f) * 1.5f * s + extraP3dLookY
                                val pScale = (organicFace?.pupilScale ?: 1f).coerceIn(0.72f, 1.24f)
                                canvas.save()
                                // Only invoke expensive GPU stencil clipPath when extreme gaze or squint approaches the sclera edge
                                val needsOvalClip = eyeWhite != null && (
                                    eyeOpenScaleY < 0.86f ||
                                        kotlin.math.abs(lookX) > eyeW * 0.14f ||
                                        kotlin.math.abs(lookY) > eyeH * 0.10f ||
                                        pScale > 1.08f
                                    )
                                if (needsOvalClip) {
                                    scratch.dst.set(-eyeW * 0.46f, -eyeH * 0.45f * eyeOpenScaleY, eyeW * 0.46f, eyeH * 0.45f * eyeOpenScaleY)
                                    scratch.eyeClipPath.reset()
                                    scratch.eyeClipPath.addOval(scratch.dst, Path.Direction.CW)
                                    canvas.clipPath(scratch.eyeClipPath)
                                }
                                canvas.translate(lookX, lookY + 0.4f * s)
                                canvas.scale(pScale, pScale * eyeOpenScaleY.coerceAtMost(1.05f))
                                drawBitmapAnchored(canvas, eyeball, eyeW * 0.64f, eyeH * 0.86f, 0.50f, 0.50f, paint, scratch.dst)
                                canvas.restore()
                            }
                            // Only draw eyelid overlay when actively squinting/closing (never float blink-arc over open eyes!)
                            if (eyelid != null && lidClose >= 0.18f) {
                                val lidY = (-3.6f + lidClose * 3.8f) * s + (eyelidTx.dy - eyeWhiteTx.dy) * headBoxH
                                val lidH = (4.8f + lidClose * 3.2f) * s * faceScaleMul
                                canvas.save()
                                canvas.translate(0f, lidY)
                                drawBitmapAnchoredMirrored(canvas, eyelid, eyeW * 1.08f, lidH, 0.50f, 0.50f, mirrorEyeShell, paint, scratch.dst)
                                canvas.restore()
                            }
                        }
                        canvas.restore()
                    }
                }
            }

            // Animated Tears FX anchored beneath Sprite Atlas eye coordinates (works even when faceBakedInHead is true!)
            if (!isBackView && tearsConfig.isActive) {
                val tearAnchors = if (isSide) {
                    listOf(ClipVisualFxEngine.TearEyeAnchor(x = eyeX0, y = eyeY + 5.0f * s, sideSign = 1f))
                } else {
                    listOf(
                        ClipVisualFxEngine.TearEyeAnchor(x = eyeX0, y = eyeY + 5.0f * s, sideSign = -1f),
                        ClipVisualFxEngine.TearEyeAnchor(x = eyeX1, y = eyeY + 5.0f * s, sideSign = 1f)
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
                    val baseBrowY = -31.8f * s + eyeOffsetYFit + browTx.dy * headBoxH
                    val browExtraX = (browTx.dx - eyeWhiteTx.dx) * headBoxW
                    val leftLiftY = -(organicFace?.leftBrowLift ?: 0f) * 3.0f * s
                    val rightLiftY = -(organicFace?.rightBrowLift ?: 0f) * 3.0f * s
                    val leftTilt = (organicFace?.leftBrowTiltDeg ?: 0f) * 0.55f
                    val rightTilt = -(organicFace?.rightBrowTiltDeg ?: 0f) * 0.55f
                    val browW = 14.0f * s * faceScaleMul
                    val browH = 5.2f * s * faceScaleMul
                    if (isSide) {
                        canvas.save()
                        canvas.translate(faceShiftX + browTx.dx * headBoxW, baseBrowY + rightLiftY)
                        canvas.rotate(rightTilt)
                        canvas.scale(browTx.scaleX * 0.80f, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, browW, browH, 0.50f, 0.50f, paint, scratch.dst)
                        canvas.restore()
                    } else {
                        canvas.save()
                        canvas.translate(eyeX0 + browExtraX, baseBrowY + leftLiftY)
                        canvas.rotate(leftTilt)
                        canvas.scale(browTx.scaleX, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, browW, browH, 0.50f, 0.50f, paint, scratch.dst)
                        canvas.restore()

                        canvas.save()
                        canvas.translate(eyeX1 + browExtraX, baseBrowY + rightLiftY)
                        canvas.rotate(rightTilt)
                        canvas.scale(-browTx.scaleX, browTx.scaleY)
                        drawBitmapAnchored(canvas, browBmp, browW, browH, 0.50f, 0.50f, paint, scratch.dst)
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
                        faceShiftX * 0.92f + lipTx.dx * headBoxW,
                        -7.8f * s + mouthOffsetYFit + cheekLiftY + lipTx.dy * headBoxH
                    )
                    val sxMouth = (organicFace?.mouthScaleX ?: 1f) * lipTx.scaleX * faceScaleMul * (if (isSide) 0.72f else 1f)
                    val syMouth = (organicFace?.mouthScaleY ?: if (mouthSlotOverride == null && pose.mouthOpen > 0.15f) {
                        1f + pose.mouthOpen * 0.35f
                    } else 1f) * lipTx.scaleY * faceScaleMul
                    canvas.scale(sxMouth, syMouth)
                    drawBitmapAnchored(canvas, mouthBmp, 14.5f * s, 9.5f * s, 0.50f, 0.50f, paint, scratch.dst)
                    canvas.restore()
                }
            }

            // HAIR_FRONT (High crown-anchored so spiky bangs frame the forehead naturally above the eyes!)
            val hairFrontBmp = slices[AtlasPartSlot.HAIR_FRONT]
            if (hairFrontBmp != null && !hairFrontBmp.isRecycled) {
                canvas.save()
                val hairTopY = if (isBackView) -59.0f * s else -62.5f * s
                val hairBoxH = if (isBackView) 56f * s else 42f * s
                canvas.translate(hairFrontTx.dx * headBoxW, hairTopY + hairFrontTx.dy * headBoxH)
                if (hairFrontTx.rotationDeltaDeg != 0f) {
                    canvas.rotate(hairFrontTx.rotationDeltaDeg)
                }
                canvas.scale(hairFrontTx.scaleX, hairFrontTx.scaleY)
                drawBitmapAnchored(canvas, hairFrontBmp, 65f * s, hairBoxH, 0.50f, 0.12f, paint, scratch.dst)
                canvas.restore()
            }

            // ACCESSORY (Headphones / Hat / Crown — Crown-anchored cleanly over hair & ears)
            val accBmp = slices[AtlasPartSlot.ACCESSORY]
            if (accBmp != null && !accBmp.isRecycled) {
                canvas.save()
                val accSideShiftX = if (isSide) -4.5f * s else 0f
                canvas.translate(accSideShiftX + accTx.dx * headBoxW, -60.5f * s + accTx.dy * headBoxH)
                val accRot = pose.accessoryFlutterDeg * 0.25f + accTx.rotationDeltaDeg
                if (accRot != 0f) {
                    canvas.rotate(accRot)
                }
                canvas.scale(accTx.scaleX, accTx.scaleY)
                val accW = if (isSide) 36f * s else 66f * s
                drawBitmapAnchored(canvas, accBmp, accW, 44f * s, 0.50f, 0.18f, paint, scratch.dst)
                canvas.restore()
            }

            // Face-socket Stage Props (Sunglasses, Masks, etc.)
            if (!isBackView && effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(faceShiftX + eyeParallaxX, eyeY)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.FACE,
                    behindPass = false,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.35f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s * 0.35f,
                    swayOffsetY = pose.propSwayOffsetY * s * 0.35f,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()
            }

            // Head-socket Stage Props (front pass)
            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(accTx.dx * headBoxW, -58f * s + accTx.dy * headBoxH)
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effSocketProps,
                    socket = PropAttachmentPoint.HEAD,
                    behindPass = false,
                    s = s,
                    swayDeg = pose.propSwayDeg * 0.78f,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s,
                    swayOffsetY = pose.propSwayOffsetY * s,
                    fallbackBitmap = customPropBitmap,
                    orientation = effectiveOrientation
                )
                canvas.restore()
            }

            canvas.restore() // restore head bone
        }

        val hasCustomOrder = fit.layerOrder != null
        if (showGuide && !hasCustomOrder) {
            // Exact calibrated 5-view reference Z-order ALWAYS wins for blank-atlas 2D guide character
            // (even when LIVE2D_STUDIO pseudo3D is enabled, so arms never clip behind the kurta torso!)
            val guideFrame = Turnaround2DProjection.solve(effectiveOrientation)
            drawHairBack()
            if (guideFrame.leftArmBehindTorso) drawLeftAtlasArm()
            if (guideFrame.rightArmBehindTorso) drawRightAtlasArm()
            if (guideFrame.drawRightLegFirst) {
                drawRightAtlasLeg()
                drawLeftAtlasLeg()
            } else {
                drawLeftAtlasLeg()
                drawRightAtlasLeg()
            }
            drawNeckPart()
            drawTorsoPart()
            drawBodyAccPart()
            if (!guideFrame.leftArmBehindTorso) drawLeftAtlasArm()
            if (!guideFrame.rightArmBehindTorso) drawRightAtlasArm()
            drawHeadGroup()
        } else if (p3dActive || hasCustomOrder || fit.armsOverTorso) {
            val activeOrder = if (p3dActive && !hasCustomOrder && !fit.armsOverTorso) {
                limbFX.layerOrder
            } else {
                ConcentricBallJointMath.resolveLayerOrder(effectiveOrientation, fit, p3dActive)
            }
            drawHairBack()
            for (layer in activeOrder) {
                when (layer) {
                    Pseudo3DPartLayer.L_LEG -> drawLeftAtlasLeg()
                    Pseudo3DPartLayer.R_LEG -> drawRightAtlasLeg()
                    Pseudo3DPartLayer.L_ARM -> drawLeftAtlasArm()
                    Pseudo3DPartLayer.R_ARM -> drawRightAtlasArm()
                    Pseudo3DPartLayer.NECK -> drawNeckPart()
                    Pseudo3DPartLayer.TORSO -> drawTorsoPart()
                    Pseudo3DPartLayer.BODY_ACC -> drawBodyAccPart()
                    Pseudo3DPartLayer.HEAD -> drawHeadGroup()
                }
            }
        } else {
            // 100% Backward-compatible legacy Z-order when Pseudo-3D & custom order are disabled (Guardrail #8)
            drawHairBack()
            if (armLayering.leftArmBehindTorso) drawLeftAtlasArm()
            if (armLayering.rightArmBehindTorso) drawRightAtlasArm()
            drawLeftAtlasLeg()
            drawRightAtlasLeg()
            drawNeckPart()
            drawTorsoPart()
            drawBodyAccPart()
            drawHeadGroup()
            if (!armLayering.leftArmBehindTorso) drawLeftAtlasArm()
            if (!armLayering.rightArmBehindTorso) drawRightAtlasArm()
        }

        if (showJointDebugOverlay) {
            val shL_x = -shoulderSpread * torsoTx.scaleX + leftFollow.offsetX + torsoTx.dx * 32f * s
            val shL_y = -28.5f * s + shoulderOffsetY + leftFollow.offsetY - breathShoulderLiftNorm * 18f * s
            val shR_x = shoulderSpread * torsoTx.scaleX + rightFollow.offsetX + torsoTx.dx * 32f * s
            val shR_y = -28.5f * s + shoulderOffsetY + rightFollow.offsetY - breathShoulderLiftNorm * 18f * s
            val neckX = headTx.dx * headBoxW
            val neckY = headPivotY + headTx.dy * headBoxH - breathVerticalLiftNorm * 14f * s
            val hipY = 23f * s + hipOffsetY

            // Skeletal alignment bars: Shoulder bar, Hip bar, and Spine connector
            scratch.guideStroke.color = 0xAA38BDF8.toInt()
            scratch.guideStroke.strokeWidth = (1.3f * s).coerceAtLeast(1.2f)
            canvas.drawLine(shL_x, shL_y, shR_x, shR_y, scratch.guideStroke)
            canvas.drawLine(-hipSpread, hipY, hipSpread, hipY, scratch.guideStroke)
            scratch.guideStroke.color = 0xCCF472B6.toInt()
            canvas.drawLine(0f, hipY, neckX, neckY, scratch.guideStroke)

            // Spine pelvis anchor & Neck/head pivot indicator ring
            drawConcentricJointRing(
                canvas = canvas,
                cx = 0f,
                cy = hipY,
                radius = 4.2f * s,
                color = 0xE638BDF8.toInt(),
                strokeWidth = 1.4f * s,
                scratch = scratch
            )
            drawConcentricJointRing(
                canvas = canvas,
                cx = neckX,
                cy = neckY,
                radius = 5.6f * s,
                color = 0xFFF472B6.toInt(),
                strokeWidth = 1.6f * s,
                scratch = scratch
            )
        }

        paint.colorFilter = null
    }

    private fun drawArmChain(
        canvas: Canvas,
        originX: Float,
        originY: Float,
        upperDeg: Float,
        lowerDeg: Float,
        handDeg: Float = 0f,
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
        limbScaleY: Float = 1f,
        rigFit: RigFitConfig = RigFitConfig(),
        upperMirrorX: Boolean = false,
        lowerMirrorX: Boolean = false,
        handMirrorX: Boolean = false,
        handPose: HandPoseType = HandPoseType.OPEN,
        showJointDebugOverlay: Boolean = false,
        guideAccentColor: Int = 0xFFF59E0B.toInt(),
        isBackLimbGuide: Boolean = false,
        limbSideSign: Float = 1f,
        socketProps: List<BoneSocketAttachment> = emptyList(),
        handSocket: PropAttachmentPoint = PropAttachmentPoint.RIGHT_HAND,
        orientation: CharacterOrientation = CharacterOrientation.FRONT
    ) {
        val upperBoxW = 20f * s
        val upperBoxH = 34f * s
        val lowerBoxW = 17.5f * s
        val lowerBoxH = 31f * s
        val upperAnchorY = ConcentricBallJointMath.computeBallAnchorY(upperBoxW, upperBoxH)
        val lowerAnchorY = ConcentricBallJointMath.computeBallAnchorY(lowerBoxW, lowerBoxH)
        val upperPatchRx = (upperBoxW * 0.36f).coerceAtLeast(1.5f)
        val upperPatchRy = (upperBoxW * 0.30f).coerceAtLeast(1.2f)
        val overlapDelta = rigFit.overlap * 0.28f * s
        val useCalibratedGuideArmLen = showGuide && (upperBmp == null || upperBmp.isRecycled) && (lowerBmp == null || lowerBmp.isRecycled)
        val baseUpperLen = if (useCalibratedGuideArmLen) ReferenceHuman2DRenderer.GUIDE_UPPER_ARM_LEN * s else 27.5f * s
        val baseLowerLen = if (useCalibratedGuideArmLen) ReferenceHuman2DRenderer.GUIDE_LOWER_ARM_LEN * s else 24.5f * s
        val upperLen = (baseUpperLen - overlapDelta).coerceIn(upperBoxH * 0.34f, upperBoxH * 0.94f)
        val lowerLen = (baseLowerLen - overlapDelta * 0.85f).coerceIn(lowerBoxH * 0.34f, lowerBoxH * 0.94f)
        val upperPivotV = ((0.14f + (upperAnchorY - 0.14f) * 0.65f)).coerceIn(0.10f, 0.26f)
        val lowerPivotV = ((0.14f + (lowerAnchorY - 0.14f) * 0.65f)).coerceIn(0.10f, 0.26f)

        canvas.save()
        canvas.translate(originX, originY)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(upperDeg)

        fun drawLowerAndHand() {
            canvas.save()
            canvas.translate(0f, upperLen)
            canvas.rotate(lowerDeg)
            if (lowerBmp != null && !lowerBmp.isRecycled) {
                drawBitmapAnchoredMirrored(canvas, lowerBmp, lowerBoxW, lowerBoxH, 0.50f, lowerPivotV, lowerMirrorX, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawLimb(
                    canvas = scratch.refCanvas,
                    topW = ReferenceHuman2DRenderer.FOREARM_TOP_W * s,
                    botW = ReferenceHuman2DRenderer.FOREARM_BOT_W * s,
                    length = lowerLen,
                    kind = ReferenceHuman2DRenderer.LimbKind.FOREARM,
                    sideSign = limbSideSign,
                    isBackLimb = isBackLimbGuide,
                    alphaInt = alphaInt,
                    s = s
                )
            }

            if (showJointDebugOverlay) {
                // Forearm bone spine line from elbow to wrist
                scratch.guideStroke.color = guideAccentColor
                scratch.guideStroke.strokeWidth = (1.5f * s).coerceAtLeast(1.3f)
                canvas.drawLine(0f, 0f, 0f, lowerLen, scratch.guideStroke)
            }

            canvas.translate(0f, lowerLen)
            if (handDeg != 0f) {
                canvas.rotate(handDeg)
            }
            val handProps = if (socketProps.isNotEmpty()) {
                socketProps
            } else if (propType != CharacterPropType.NONE) {
                listOf(BoneSocketAttachment(id = "atlas_arm_legacy", socket = handSocket, propType = propType, scale = propScale))
            } else {
                emptyList()
            }
            if (handProps.isNotEmpty()) {
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = handProps,
                    socket = handSocket,
                    behindPass = true,
                    s = s,
                    swayDeg = swayDeg,
                    alphaInt = alphaInt,
                    swayOffsetX = swayOffsetX,
                    swayOffsetY = swayOffsetY,
                    fallbackBitmap = customPropBitmap,
                    orientation = orientation
                )
            }
            if (handBmp != null && !handBmp.isRecycled) {
                drawBitmapAnchoredMirrored(canvas, handBmp, 18.5f * s, 20f * s, 0.50f, 0.16f, handMirrorX, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawHand(scratch.refCanvas, s, handPose, limbSideSign > 0f, isBackLimbGuide, alphaInt)
            }

            if (handProps.isNotEmpty()) {
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = handProps,
                    socket = handSocket,
                    behindPass = false,
                    s = s,
                    swayDeg = swayDeg,
                    alphaInt = alphaInt,
                    swayOffsetX = swayOffsetX,
                    swayOffsetY = swayOffsetY,
                    fallbackBitmap = customPropBitmap,
                    orientation = orientation
                )
            }
            if (showJointDebugOverlay) {
                drawConcentricJointRing(canvas, 0f, 0f, 4.0f * s, 0xFF34D399.toInt(), 1.3f * s, scratch)
            }
            canvas.restore()
        }

        fun drawUpper() {
            if (upperBmp != null && !upperBmp.isRecycled) {
                drawBitmapAnchoredMirrored(canvas, upperBmp, upperBoxW, upperBoxH, 0.50f, upperPivotV, upperMirrorX, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawLimb(
                    canvas = scratch.refCanvas,
                    topW = ReferenceHuman2DRenderer.UPPER_ARM_TOP_W * s,
                    botW = ReferenceHuman2DRenderer.UPPER_ARM_BOT_W * s,
                    length = upperLen,
                    kind = ReferenceHuman2DRenderer.LimbKind.UPPER_ARM,
                    sideSign = limbSideSign,
                    isBackLimb = isBackLimbGuide,
                    alphaInt = alphaInt,
                    s = s
                )
            }
        }

        // DO-NOT-UNDO INVARIANT: When tuckBehind is ON, draw lower child behind upper parent;
        // draw Auto-Patch joint-seam ellipse ON gUpper AFTER upperArt at (0, upperLen) so patch sits above seams!
        if (rigFit.tuckBehind) {
            drawLowerAndHand()
            drawUpper()
        } else {
            drawUpper()
            drawLowerAndHand()
        }

        if (rigFit.autoPatch && upperBmp != null && !upperBmp.isRecycled) {
            // Concentric ball-joint seam cap at shoulder socket & elbow hinge (O(1) cached color, zero JNI getPixel!)
            drawAutoJointPatch(canvas, upperBmp, 0f, 0f, upperPatchRx * 0.82f, upperPatchRy * 0.78f, alphaInt, paint.colorFilter, scratch, sampleYFrac = 0.32f)
            drawAutoJointPatch(canvas, upperBmp, 0f, upperLen, upperPatchRx, upperPatchRy, alphaInt, paint.colorFilter, scratch, sampleYFrac = 0.68f)
        }
        if (showJointDebugOverlay) {
            // Upper arm bone spine line + concentric shoulder & elbow ball-joint sockets
            scratch.guideStroke.color = guideAccentColor
            scratch.guideStroke.strokeWidth = (1.6f * s).coerceAtLeast(1.4f)
            canvas.drawLine(0f, 0f, 0f, upperLen, scratch.guideStroke)
            drawConcentricJointRing(canvas, 0f, 0f, upperPatchRx, guideAccentColor, 1.5f * s, scratch)
            drawConcentricJointRing(canvas, 0f, upperLen, upperPatchRx * 0.90f, guideAccentColor, 1.4f * s, scratch)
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
        footBmp: Bitmap? = null,
        s: Float,
        paint: Paint,
        scratch: DrawScratch,
        alphaInt: Int,
        showGuide: Boolean,
        limbScaleX: Float = 1f,
        limbScaleY: Float = 1f,
        upperMirrorX: Boolean = false,
        lowerMirrorX: Float = 1f,
        footMirrorX: Float = 1f,
        rigFit: RigFitConfig = RigFitConfig(),
        showJointDebugOverlay: Boolean = false,
        guideAccentColor: Int = 0xFF34D399.toInt(),
        isBackLimbGuide: Boolean = false,
        limbSideSign: Float = 1f,
        guideOrientation: CharacterOrientation = CharacterOrientation.FRONT,
        footCounterRotDeg: Float = 0f
    ) {
        val hasFoot = footBmp != null && !footBmp.isRecycled
        val upperBoxW = 23f * s
        val upperBoxH = 39f * s
        val lowerBoxW = 20f * s
        val lowerBoxH = if (hasFoot) 37.5f * s else 41f * s
        val upperAnchorY = ConcentricBallJointMath.computeBallAnchorY(upperBoxW, upperBoxH)
        val lowerAnchorY = ConcentricBallJointMath.computeBallAnchorY(lowerBoxW, lowerBoxH)
        val upperPatchRx = (upperBoxW * 0.36f).coerceAtLeast(1.5f)
        val upperPatchRy = (upperBoxW * 0.30f).coerceAtLeast(1.2f)
        val overlapDelta = rigFit.overlap * 0.28f * s
        val upperLen = (31.0f * s - overlapDelta).coerceIn(upperBoxH * 0.34f, upperBoxH * 0.94f)
        val baseLowerLen = if (hasFoot) 30.0f * s else 33.0f * s
        val lowerLen = (baseLowerLen - overlapDelta * 0.85f).coerceIn(lowerBoxH * 0.34f, lowerBoxH * 0.94f)
        val upperPivotV = ((0.14f + (upperAnchorY - 0.14f) * 0.65f)).coerceIn(0.10f, 0.26f)
        val lowerPivotV = ((0.14f + (lowerAnchorY - 0.14f) * 0.65f)).coerceIn(0.10f, 0.26f)

        canvas.save()
        canvas.translate(originX, originY)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(upperDeg)

        fun drawLowerAndFoot() {
            canvas.save()
            canvas.translate(0f, upperLen)
            canvas.rotate(lowerDeg)
            if (lowerBmp != null && !lowerBmp.isRecycled) {
                drawBitmapAnchoredMirrored(canvas, lowerBmp, lowerBoxW, lowerBoxH, 0.50f, lowerPivotV, lowerMirrorX < 0f, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawLimb(
                    canvas = scratch.refCanvas,
                    topW = ReferenceHuman2DRenderer.CALF_TOP_W * s,
                    botW = ReferenceHuman2DRenderer.CALF_BOT_W * s,
                    length = lowerLen * 0.92f,
                    kind = ReferenceHuman2DRenderer.LimbKind.CALF,
                    sideSign = limbSideSign,
                    isBackLimb = isBackLimbGuide,
                    alphaInt = alphaInt,
                    s = s
                )
            }
            if (showJointDebugOverlay) {
                scratch.guideStroke.color = guideAccentColor
                scratch.guideStroke.strokeWidth = (1.5f * s).coerceAtLeast(1.3f)
                canvas.drawLine(0f, 0f, 0f, lowerLen * 0.90f, scratch.guideStroke)
            }
            if (hasFoot) {
                canvas.translate(0f, lowerLen * 0.90f)
                drawBitmapAnchoredMirrored(canvas, footBmp, 24f * s, 16.5f * s, 0.36f, 0.24f, footMirrorX < 0f, paint, scratch.dst)
                if (showJointDebugOverlay) {
                    drawConcentricJointRing(canvas, 0f, 0f, 4.2f * s, guideAccentColor, 1.3f * s, scratch)
                }
            } else if (showGuide) {
                canvas.translate(0f, lowerLen * 0.90f)
                if (footCounterRotDeg != 0f) {
                    canvas.rotate(footCounterRotDeg)
                }
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawFoot(scratch.refCanvas, s, guideOrientation, footMirrorX, isBackLimbGuide, alphaInt)
            }
            canvas.restore()
        }

        fun drawUpper() {
            if (upperBmp != null && !upperBmp.isRecycled) {
                drawBitmapAnchoredMirrored(canvas, upperBmp, upperBoxW, upperBoxH, 0.50f, upperPivotV, upperMirrorX, paint, scratch.dst)
            } else if (showGuide) {
                scratch.refCanvas.bind(canvas)
                ReferenceHuman2DRenderer.drawLimb(
                    canvas = scratch.refCanvas,
                    topW = ReferenceHuman2DRenderer.THIGH_TOP_W * s,
                    botW = ReferenceHuman2DRenderer.THIGH_BOT_W * s,
                    length = upperLen,
                    kind = ReferenceHuman2DRenderer.LimbKind.THIGH,
                    sideSign = limbSideSign,
                    isBackLimb = isBackLimbGuide,
                    alphaInt = alphaInt,
                    s = s
                )
            }
        }

        if (rigFit.tuckBehind) {
            drawLowerAndFoot()
            drawUpper()
        } else {
            drawUpper()
            drawLowerAndFoot()
        }

        if (rigFit.autoPatch && upperBmp != null && !upperBmp.isRecycled) {
            // Concentric ball-joint seam cap at hip socket & knee hinge (O(1) cached color, zero JNI getPixel!)
            drawAutoJointPatch(canvas, upperBmp, 0f, 0f, upperPatchRx * 0.80f, upperPatchRy * 0.76f, alphaInt, paint.colorFilter, scratch, sampleYFrac = 0.28f)
            drawAutoJointPatch(canvas, upperBmp, 0f, upperLen, upperPatchRx, upperPatchRy, alphaInt, paint.colorFilter, scratch, sampleYFrac = 0.68f)
        }
        if (showJointDebugOverlay) {
            scratch.guideStroke.color = guideAccentColor
            scratch.guideStroke.strokeWidth = (1.6f * s).coerceAtLeast(1.4f)
            canvas.drawLine(0f, 0f, 0f, upperLen, scratch.guideStroke)
            drawConcentricJointRing(canvas, 0f, 0f, upperPatchRx * 0.95f, guideAccentColor, 1.5f * s, scratch)
            drawConcentricJointRing(canvas, 0f, upperLen, upperPatchRx * 0.88f, guideAccentColor, 1.4f * s, scratch)
        }

        canvas.restore()
    }

    private fun drawConcentricJointRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        strokeWidth: Float,
        scratch: DrawScratch
    ) {
        val r = radius.coerceAtLeast(3.0f)
        // Translucent outer socket halo
        val haloColor = (color and 0x00FFFFFF) or 0x33000000
        scratch.guideFill.color = haloColor
        canvas.drawCircle(cx, cy, r * 1.18f, scratch.guideFill)

        // Crisp concentric socket ring + inner pivot dot + hairline crosshair
        scratch.guideStroke.color = color
        scratch.guideStroke.strokeWidth = strokeWidth.coerceAtLeast(1.25f)
        canvas.drawCircle(cx, cy, r, scratch.guideStroke)

        scratch.guideFill.color = color
        canvas.drawCircle(cx, cy, (r * 0.26f).coerceAtLeast(1.8f), scratch.guideFill)

        val cross = (r * 0.56f).coerceAtLeast(2.2f)
        scratch.guideStroke.strokeWidth = (strokeWidth * 0.65f).coerceAtLeast(0.95f)
        canvas.drawLine(cx - cross, cy, cx + cross, cy, scratch.guideStroke)
        canvas.drawLine(cx, cy - cross, cx, cy + cross, scratch.guideStroke)
    }

    /**
     * Draws a seamless concentric joint-cap Auto-Patch ellipse ON the parent upper bone at `(cx, cy)`
     * using an O(1) cached interior median sample (ZERO per-frame JNI Bitmap.getPixel() calls!).
     */
    private fun drawAutoJointPatch(
        canvas: Canvas,
        sampleBmp: Bitmap,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        alphaInt: Int,
        colorFilter: ColorFilter?,
        scratch: DrawScratch,
        sampleYFrac: Float = 0.65f
    ) {
        val sampledArgb = scratch.getCachedAutoPatchArgb(sampleBmp, sampleYFrac)
        val avgA = (sampledArgb ushr 24) and 0xFF
        if (avgA == 0) return
        val combinedAlpha = ((avgA * alphaInt) / 255).coerceIn(0, 255)
        scratch.autoPatchPaint.color = (sampledArgb and 0x00FFFFFF) or (combinedAlpha shl 24)
        scratch.autoPatchPaint.colorFilter = colorFilter
        scratch.patchRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(scratch.patchRect, scratch.autoPatchPaint)
        scratch.autoPatchPaint.colorFilter = null
    }

    private fun drawBitmapAnchoredMirrored(
        canvas: Canvas,
        bmp: Bitmap,
        boxW: Float,
        boxH: Float,
        pivotU: Float,
        pivotV: Float,
        mirrorX: Boolean,
        paint: Paint,
        dst: RectF
    ) {
        if (mirrorX) {
            canvas.save()
            canvas.scale(-1f, 1f)
            drawBitmapAnchored(canvas, bmp, boxW, boxH, pivotU, pivotV, paint, dst)
            canvas.restore()
        } else {
            drawBitmapAnchored(canvas, bmp, boxW, boxH, pivotU, pivotV, paint, dst)
        }
    }

    private fun resolveHandBitmapWithMirror(
        slices: Map<AtlasPartSlot, Bitmap>,
        handPose: HandPoseType,
        isLeft: Boolean
    ): Pair<Bitmap?, Boolean> {
        if (handPose == HandPoseType.OPEN && isLeft) {
            val dedicated = slices[AtlasPartSlot.L_HAND_OPEN]
            if (dedicated != null && !dedicated.isRecycled) return dedicated to false
            val rightOpen = slices[AtlasPartSlot.HAND_OPEN]
            if (rightOpen != null && !rightOpen.isRecycled) return rightOpen to true
        }
        val primary = when (handPose) {
            HandPoseType.OPEN -> AtlasPartSlot.HAND_OPEN
            HandPoseType.FIST -> AtlasPartSlot.HAND_FIST
            HandPoseType.POINT -> AtlasPartSlot.HAND_POINT
            HandPoseType.PROP_GRIP -> if (isLeft) AtlasPartSlot.PROP_HAND_L else AtlasPartSlot.PROP_HAND_R
        }
        val bmp = slices[primary]
            ?: slices[AtlasPartSlot.HAND_OPEN]
            ?: slices[AtlasPartSlot.HAND_FIST]
            ?: slices[AtlasPartSlot.PROP_HAND_R]
            ?: slices[AtlasPartSlot.PROP_HAND_L]
        val shouldMirror = isLeft && primary != AtlasPartSlot.PROP_HAND_L
        return bmp to shouldMirror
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

    private class AndroidRef2DPath(val native: Path) : Ref2DPath {
        override fun reset() = native.reset()
        override fun moveTo(x: Float, y: Float) = native.moveTo(x, y)
        override fun lineTo(x: Float, y: Float) = native.lineTo(x, y)
        override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) = native.quadTo(cx, cy, x, y)
        override fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) =
            native.cubicTo(c1x, c1y, c2x, c2y, x, y)
        override fun close() = native.close()
    }

    private class AndroidRef2DCanvas(
        primaryNative: Path,
        detailNative: Path,
        private val fillPaint: Paint,
        private val strokePaint: Paint,
        private val rect: RectF
    ) : Ref2DCanvas {
        private lateinit var canvas: Canvas
        override val primaryPath: Ref2DPath = AndroidRef2DPath(primaryNative)
        override val detailPath: Ref2DPath = AndroidRef2DPath(detailNative)

        fun bind(target: Canvas) {
            canvas = target
        }

        private fun unwrap(p: Ref2DPath): Path = (p as AndroidRef2DPath).native

        override fun save() { canvas.save() }
        override fun restore() { canvas.restore() }
        override fun translate(dx: Float, dy: Float) { canvas.translate(dx, dy) }
        override fun rotate(deg: Float) { canvas.rotate(deg) }
        override fun scale(sx: Float, sy: Float) { canvas.scale(sx, sy) }
        override fun clipPath(path: Ref2DPath) { canvas.clipPath(unwrap(path)) }

        override fun fillPathSolid(path: Ref2DPath, argb: Int) {
            fillPaint.shader = null
            fillPaint.color = argb
            canvas.drawPath(unwrap(path), fillPaint)
        }

        override fun fillPathLinear(
            path: Ref2DPath,
            x0: Float, y0: Float,
            x1: Float, y1: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            val dx = x1 - x0
            val dy = y1 - y0
            if (dx * dx + dy * dy < 0.001f) {
                fillPathSolid(path, colors[0])
                return
            }
            fillPaint.shader = LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)
            fillPaint.alpha = 255
            canvas.drawPath(unwrap(path), fillPaint)
            fillPaint.shader = null
        }

        override fun fillPathRadial(
            path: Ref2DPath,
            cx: Float, cy: Float, radius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            val r = radius.coerceAtLeast(0.5f)
            fillPaint.shader = RadialGradient(cx, cy, r, colors, stops, Shader.TileMode.CLAMP)
            fillPaint.alpha = 255
            canvas.drawPath(unwrap(path), fillPaint)
            fillPaint.shader = null
        }

        override fun strokePath(path: Ref2DPath, argb: Int, width: Float) {
            strokePaint.color = argb
            strokePaint.strokeWidth = width
            canvas.drawPath(unwrap(path), strokePaint)
        }

        override fun fillRectSolid(l: Float, t: Float, r: Float, b: Float, argb: Int) {
            fillPaint.shader = null
            fillPaint.color = argb
            rect.set(l, t, r, b)
            canvas.drawRect(rect, fillPaint)
        }

        override fun fillRectLinear(
            l: Float, t: Float, r: Float, b: Float,
            x0: Float, y0: Float, x1: Float, y1: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            val dx = x1 - x0
            val dy = y1 - y0
            if (dx * dx + dy * dy < 0.001f) {
                fillRectSolid(l, t, r, b, colors[0])
                return
            }
            fillPaint.shader = LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)
            fillPaint.alpha = 255
            rect.set(l, t, r, b)
            canvas.drawRect(rect, fillPaint)
            fillPaint.shader = null
        }

        override fun fillOvalSolid(l: Float, t: Float, r: Float, b: Float, argb: Int) {
            fillPaint.shader = null
            fillPaint.color = argb
            rect.set(l, t, r, b)
            canvas.drawOval(rect, fillPaint)
        }

        override fun fillOvalRadial(
            l: Float, t: Float, r: Float, b: Float,
            cx: Float, cy: Float, radius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            fillPaint.shader = RadialGradient(cx, cy, radius.coerceAtLeast(0.5f), colors, stops, Shader.TileMode.CLAMP)
            fillPaint.alpha = 255
            rect.set(l, t, r, b)
            canvas.drawOval(rect, fillPaint)
            fillPaint.shader = null
        }

        override fun strokeOval(l: Float, t: Float, r: Float, b: Float, argb: Int, width: Float) {
            strokePaint.color = argb
            strokePaint.strokeWidth = width
            rect.set(l, t, r, b)
            canvas.drawOval(rect, strokePaint)
        }

        override fun fillCircleSolid(cx: Float, cy: Float, radius: Float, argb: Int) {
            fillPaint.shader = null
            fillPaint.color = argb
            canvas.drawCircle(cx, cy, radius, fillPaint)
        }

        override fun fillCircleRadial(
            cx: Float, cy: Float, radius: Float,
            fx: Float, fy: Float, gradRadius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            fillPaint.shader = RadialGradient(fx, fy, gradRadius.coerceAtLeast(0.5f), colors, stops, Shader.TileMode.CLAMP)
            fillPaint.alpha = 255
            canvas.drawCircle(cx, cy, radius, fillPaint)
            fillPaint.shader = null
        }

        override fun strokeArc(l: Float, t: Float, r: Float, b: Float, startDeg: Float, sweepDeg: Float, argb: Int, width: Float) {
            strokePaint.color = argb
            strokePaint.strokeWidth = width
            rect.set(l, t, r, b)
            canvas.drawArc(rect, startDeg, sweepDeg, false, strokePaint)
        }

        override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, argb: Int, width: Float) {
            strokePaint.color = argb
            strokePaint.strokeWidth = width
            canvas.drawLine(x0, y0, x1, y1, strokePaint)
        }
    }
}
