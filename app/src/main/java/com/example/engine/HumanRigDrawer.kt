package com.example.engine

import android.graphics.*
import com.example.model.*
import kotlin.math.abs
import kotlin.math.max

/**
 * High-detail anatomical Real-Human 2D Illustrated Rig & PNG-to-Skeleton Cutout Articulated Rig.
 * Powered by [CharacterAngleSystem] for true 5-angle turnaround accuracy (`FRONT`, `THREE_QUARTER_FRONT`,
 * `SIDE`, `THREE_QUARTER_BACK`, `BACK`), articulated hands (`OPEN`, `FIST`, `POINT`, `PROP_GRIP`),
 * floor-pinned dynamic contact shadows, tailored sleeves/cuffs, and 2-tone studio cel-shading.
 */
internal object HumanRigDrawer {

    private class HumanScratch {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val clothOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val interiorOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val shadowMatrix = Matrix()
        val shadowGradient = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(0x66120B07, 0x3D120B07, 0x00120B07),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        val rect = RectF()
        val rect2 = RectF()
        val path = Path()
        val path2 = Path()
        val path3 = Path()
        val headPath = Path()
        val fineOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val tearAnchorsBuf = ArrayList<ClipVisualFxEngine.TearEyeAnchor>(2)
    }

    private val scratchLocal = ThreadLocal.withInitial { HumanScratch() }

    fun drawRealHuman(
        canvas: Canvas,
        rig: CharacterRigDefinition,
        orientation: CharacterOrientation,
        pose: ProceduralRigRenderer.PoseAngles,
        s: Float,
        alphaInt: Int,
        skin: Int,
        primary: Int,
        secondary: Int,
        accent: Int,
        hair: Int,
        eyeColor: Int,
        propType: CharacterPropType = CharacterPropType.NONE,
        propAttachment: PropAttachmentPoint = PropAttachmentPoint.RIGHT_HAND,
        customPropBitmap: Bitmap? = null,
        propScale: Float = 1.0f,
        handPose: HandPoseType = HandPoseType.OPEN,
        organicFace: OrganicFacialState? = null,
        tearsConfig: TearsFxConfig = TearsFxConfig(),
        globalFrame: Int = 0,
        fps: Int = 24,
        clipSeed: Int = 0,
        pseudo3D: Pseudo3DConfig = Pseudo3DConfig(),
        phase: Float = 0f,
        isRun: Boolean = false,
        timeSec: Float = 0f,
        drawGroundShadow: Boolean = true,
        bypassFrontBackArmClamp: Boolean = false,
        socketProps: List<BoneSocketAttachment> = emptyList(),
        clothPhysics: ClothPhysicsConfig = ClothPhysicsConfig(),
        sceneWindStrength: Float = 0.45f,
        motionVx: Float = 0f,
        drawAccessory: (Canvas, CharacterAccessory, Float, Int, Int, Paint, Int) -> Unit
    ) {
        val clothActive = clothPhysics.enabled && clothPhysics.flowMultiplier > 0.01f
        val effClothWind = VerletCloth2DEngine.effectiveWind(
            cloth = clothPhysics,
            sceneWindStrength = sceneWindStrength,
            facingDir = if (orientation == CharacterOrientation.SIDE) -1f else 1f
        )
        val effMotionVx = motionVx + pose.accessoryFlutterDeg * 1.4f
        val effSocketProps = PropAndModularChartRenderer.resolveEffectiveSocketList(
            socketProps = socketProps,
            legacyPropType = propType,
            legacyAttachment = propAttachment,
            legacyScale = propScale
        )
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val clothOutline = scratch.clothOutline
        // Warm-charcoal studio ink: crisp outer silhouette without harsh pure-black cutout feel
        clothOutline.color = withAlpha(0xFF231B17.toInt(), (alphaInt * 0.88f).toInt())
        clothOutline.strokeWidth = 2.0f * s
        val interiorOutline = scratch.interiorOutline
        interiorOutline.color = withAlpha(0xFF231B17.toInt(), (alphaInt * 0.62f).toInt())
        interiorOutline.strokeWidth = 1.2f * s

        val profile = CharacterAngleSystem.profileFor(orientation, rig.buildType)
        val isBack = !profile.showsFace
        val isSide = orientation == CharacterOrientation.SIDE
        val p3dActive = pseudo3D.isActive
        val isMoving = abs(pose.leftLegDeg - pose.rightLegDeg) > 4f ||
            abs(pose.leftArmDeg - pose.rightArmDeg) > 4f ||
            isRun
        val limbFX = Pseudo3DRigEngine.computeLimbDepthFX(
            angle = orientation,
            phase = phase,
            isRun = isRun,
            state = pseudo3D,
            torsoRotDeg = pose.bodyTiltDeg,
            restArmDeg = 0f,
            isMoving = isMoving
        )
        val breath = Pseudo3DRigEngine.computeBreathingWave(timeSec, pseudo3D.breathingAmount, p3dActive)
        val torsoTx = Pseudo3DRigEngine.computeSlotTransform("chest_body", orientation, pseudo3D, timeSec)
        val headTx = Pseudo3DRigEngine.computeSlotTransform("head", orientation, pseudo3D, timeSec)
        val faceTx = Pseudo3DRigEngine.computeSlotTransform("eyeball", orientation, pseudo3D, timeSec)
        val hairFrontTx = Pseudo3DRigEngine.computeSlotTransform("hair_front", orientation, pseudo3D, timeSec)
        val hairBackTx = Pseudo3DRigEngine.computeSlotTransform("hair_back", orientation, pseudo3D, timeSec)
        val accTx = Pseudo3DRigEngine.computeSlotTransform("accessory", orientation, pseudo3D, timeSec)

        val leftShoulderX = profile.leftShoulderX * s * torsoTx.scaleX
        val rightShoulderX = profile.rightShoulderX * s * torsoTx.scaleX
        val leftHipX = profile.leftHipX * s
        val rightHipX = profile.rightHipX * s
        val waistHalf = profile.waistHalfWidth * s * torsoTx.scaleX
        val faceShiftX = profile.faceShiftX * s

        // 1. Live Breathing Floor-Pinned Ground Contact Shadow (soft pre-allocated RadialGradient, zero alloc)
        if (drawGroundShadow) {
            val jumpLift = (-pose.bodyBobY).coerceAtLeast(0f)
            val isReclining = abs(pose.bodyTiltDeg) > 45f
            val shadowScale = (1f - (jumpLift / 115f)).coerceIn(0.45f, 1.12f)
            val shadow3D = Pseudo3DRigEngine.computeGroundShadowParams(
                hipShiftXNorm = torsoTx.dx,
                verticalLiftNorm = (jumpLift / 32f).coerceIn(0f, 1f),
                rimLightAngleDeg = pseudo3D.rimLightAngleDeg,
                rimLightIntensity = pseudo3D.rimLightIntensity,
                enabled = p3dActive
            )
            val shadowPaint = scratch.shadowPaint
            shadowPaint.shader = scratch.shadowGradient
            shadowPaint.alpha = (255f * shadowScale * shadow3D.alphaMultiplier * (alphaInt / 255f)).toInt().coerceIn(0, 255)
            val shOffX = shadow3D.offsetXRatio * 34f * s
            val shOffY = shadow3D.offsetYRatio * 10f * s
            val invSqX = if (abs(pose.squashX) > 0.05f) 1f / pose.squashX else 1f
            val invSqY = if (abs(pose.squashY) > 0.05f) 1f / pose.squashY else 1f
            canvas.save()
            // Keep ground shadow strictly level along the road plane (undo body tilt & squash)
            canvas.scale(invSqX, invSqY)
            canvas.rotate(-pose.bodyTiltDeg)
            if (isReclining) {
                val reclineY = (44f - pose.bodyBobY * 0.25f) * s + shOffY
                val rx = (68f * s * shadowScale).coerceAtLeast(1f)
                val ry = (11f * s * shadowScale).coerceAtLeast(1f)
                scratch.shadowMatrix.reset()
                scratch.shadowMatrix.setScale(rx, ry)
                scratch.shadowMatrix.postTranslate(shOffX, reclineY)
                scratch.shadowGradient.setLocalMatrix(scratch.shadowMatrix)
                scratch.rect.set(shOffX - rx, reclineY - ry, shOffX + rx, reclineY + ry)
                canvas.drawOval(scratch.rect, shadowPaint)
            } else {
                val floorY = (91f - pose.bodyBobY) * s + shOffY
                val rx = (44f * s * shadowScale * shadow3D.scaleX).coerceAtLeast(1f)
                val ry = (10.5f * s * shadowScale * shadow3D.scaleY).coerceAtLeast(1f)
                scratch.shadowMatrix.reset()
                scratch.shadowMatrix.setScale(rx, ry)
                scratch.shadowMatrix.postTranslate(shOffX, floorY)
                scratch.shadowGradient.setLocalMatrix(scratch.shadowMatrix)
                scratch.rect.set(shOffX - rx, floorY - ry, shOffX + rx, floorY + ry)
                canvas.drawOval(scratch.rect, shadowPaint)
            }
            shadowPaint.shader = null
            canvas.restore()
        }

        // 2. Cape behind body if equipped (Verlet cloth physics + physical sway)
        if (rig.accessory == CharacterAccessory.CAPE && !isBack) {
            drawHumanCape(
                canvas = canvas,
                s = s,
                color = accent,
                alphaInt = alphaInt,
                flutterDeg = pose.accessoryFlutterDeg,
                scratch = scratch,
                clothPhysics = clothPhysics,
                effWind = effClothWind,
                motionVx = effMotionVx,
                timeSec = timeSec,
                clipSeed = clipSeed
            )
        }

        // Back hair drape for long hairstyles (Verlet flowing chains behind shoulders)
        if (!isBack && rig.hairStyle == HumanHairStyle.WAVY_LONG) {
            val hairShift = -faceShiftX * 0.35f + hairBackTx.dx * 42f * s
            if (clothActive) {
                val darkHair = darken(hair, 0.84f * hairBackTx.brightness)
                val shadowHair = darken(hair, 0.65f * hairBackTx.brightness)
                val outlineCol = withAlpha(0xFF231B17.toInt(), (alphaInt * 0.85f).toInt())
                // Left & right flowing Verlet hair locks behind shoulders
                VerletCloth2DEngine.drawVerletRibbon(
                    canvas = canvas,
                    anchorX = -11f * s + hairShift,
                    anchorY = -66f * s,
                    nodeCount = 6,
                    segmentLen = 11.8f * s,
                    startHalfW = 13.5f * s,
                    endHalfW = 7.5f * s,
                    fillColor = darkHair,
                    shadowColor = shadowHair,
                    outlineColor = outlineCol,
                    outlineWidth = 1.6f * s,
                    alphaInt = alphaInt,
                    timeSec = timeSec,
                    windStrength = effClothWind,
                    gravity = clothPhysics.gravity,
                    stiffness = clothPhysics.stiffness,
                    flowMultiplier = clothPhysics.flowMultiplier,
                    motionVx = effMotionVx,
                    seed = clipSeed + 13
                )
                VerletCloth2DEngine.drawVerletRibbon(
                    canvas = canvas,
                    anchorX = 11f * s + hairShift,
                    anchorY = -66f * s,
                    nodeCount = 6,
                    segmentLen = 11.8f * s,
                    startHalfW = 13.5f * s,
                    endHalfW = 7.5f * s,
                    fillColor = darkHair,
                    shadowColor = shadowHair,
                    outlineColor = outlineCol,
                    outlineWidth = 1.6f * s,
                    alphaInt = alphaInt,
                    timeSec = timeSec,
                    windStrength = effClothWind * 1.05f,
                    gravity = clothPhysics.gravity,
                    stiffness = clothPhysics.stiffness,
                    flowMultiplier = clothPhysics.flowMultiplier,
                    motionVx = effMotionVx,
                    seed = clipSeed + 29
                )
            } else {
                fill.color = withAlpha(darken(hair, 0.84f * hairBackTx.brightness), alphaInt)
                val backHair = scratch.path
                backHair.reset()
                canvas.save()
                if (hairBackTx.rotationDeltaDeg != 0f) {
                    canvas.translate(0f, -68f * s)
                    canvas.rotate(hairBackTx.rotationDeltaDeg)
                    canvas.translate(0f, 68f * s)
                }
                backHair.moveTo(-21f * s + hairShift, -72f * s)
                backHair.quadTo(-29f * s + hairShift, -32f * s, -22f * s + hairShift, -8f * s)
                backHair.quadTo(hairShift, -2f * s, 22f * s + hairShift, -8f * s)
                backHair.quadTo(29f * s + hairShift, -32f * s, 21f * s + hairShift, -72f * s)
                backHair.close()
                canvas.drawPath(backHair, fill)
                canvas.restore()
            }
        }

        val hasLongSleeves = when (rig.costumeStyle) {
            HumanCostumeStyle.FORMAL_SUIT,
            HumanCostumeStyle.HOODIE_STREET,
            HumanCostumeStyle.CASUAL_JACKET,
            HumanCostumeStyle.KURTA_TRADITIONAL,
            HumanCostumeStyle.DESI_KURTA_DHOTI,
            HumanCostumeStyle.FANTASY_ARMOR -> true
            else -> false
        }
        val showAccentCuff = hasLongSleeves && rig.costumeStyle != HumanCostumeStyle.DESI_KURTA_DHOTI
        val isSleeveless = rig.costumeStyle == HumanCostumeStyle.SPORT_ATHLETIC

        val pantColor = when (rig.costumeStyle) {
            HumanCostumeStyle.VILLAGE_DHOTI, HumanCostumeStyle.DESI_KURTA_DHOTI -> secondary
            HumanCostumeStyle.SAREE_DRAPE -> darken(primary, 0.82f)
            else -> secondary
        }

        val leftFollow = CharacterAngleSystem.computeShoulderFollowThrough(orientation, pose.leftArmDeg, s)
        val rightFollow = CharacterAngleSystem.computeShoulderFollowThrough(orientation, pose.rightArmDeg, s)

        fun drawLeftArm() {
            val fx = limbFX.leftArm
            val shade = if (p3dActive) fx.brightness else profile.leftArmDepthShade
            val effUpper = if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.leftArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.leftArmDeg + limbFX.armRestCompensationDeg * 0.25f
            }
            val effFore = if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.leftForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.leftForearmDeg
            }
            drawAnatomicalArm(
                canvas = canvas,
                ox = leftShoulderX + leftFollow.offsetX + torsoTx.dx * 24f * s,
                oy = -31.5f * s + leftFollow.offsetY - breath.shoulderLiftNorm * 16f * s,
                upperDeg = effUpper,
                forearmDeg = effFore,
                handDeg = pose.leftHandDeg,
                s = s,
                upperColor = darken(if (isSleeveless) skin else primary, shade),
                forearmColor = darken(if (hasLongSleeves) primary else skin, shade),
                cuffColor = if (showAccentCuff) darken(accent, shade) else null,
                skin = darken(skin, shade),
                outline = clothOutline,
                interiorOutline = interiorOutline,
                alphaInt = alphaInt,
                mirrorThumb = CharacterAngleSystem.resolveHandMirrorThumb(orientation, isLeftArm = true),
                handPose = handPose,
                propType = if (propAttachment == PropAttachmentPoint.LEFT_HAND) propType else CharacterPropType.NONE,
                customPropBitmap = customPropBitmap,
                propScale = propScale,
                propSwayDeg = pose.propSwayDeg,
                propSwayOffsetX = pose.propSwayOffsetX * s,
                propSwayOffsetY = pose.propSwayOffsetY * s,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                isNearSideInProfile = orientation == CharacterOrientation.THREE_QUARTER_BACK,
                sleevesBlendWithTorso = !isSleeveless,
                socketProps = effSocketProps,
                handSocket = PropAttachmentPoint.LEFT_HAND,
                orientation = orientation
            )
        }

        fun drawRightArm() {
            val fx = limbFX.rightArm
            val shade = if (p3dActive) fx.brightness else profile.rightArmDepthShade
            val effUpper = if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.rightArmDeg * 0.45f + fx.upperArmAngleDeg).coerceIn(-12f, 12f)
            } else {
                pose.rightArmDeg + limbFX.armRestCompensationDeg * 0.25f
            }
            val effFore = if (limbFX.frontBackArmFxApplied && !bypassFrontBackArmClamp) {
                (pose.rightForearmDeg * 0.45f + fx.lowerArmAngleDeg).coerceIn(-14f, 14f)
            } else {
                pose.rightForearmDeg
            }
            drawAnatomicalArm(
                canvas = canvas,
                ox = rightShoulderX + rightFollow.offsetX + torsoTx.dx * 24f * s,
                oy = -31.5f * s + rightFollow.offsetY - breath.shoulderLiftNorm * 16f * s,
                upperDeg = effUpper,
                forearmDeg = effFore,
                handDeg = pose.rightHandDeg,
                s = s,
                upperColor = darken(if (isSleeveless) skin else primary, shade),
                forearmColor = darken(if (hasLongSleeves) primary else skin, shade),
                cuffColor = if (showAccentCuff) darken(accent, shade) else null,
                skin = darken(skin, shade),
                outline = clothOutline,
                interiorOutline = interiorOutline,
                alphaInt = alphaInt,
                mirrorThumb = CharacterAngleSystem.resolveHandMirrorThumb(orientation, isLeftArm = false),
                handPose = handPose,
                propType = if (propAttachment == PropAttachmentPoint.RIGHT_HAND) propType else CharacterPropType.NONE,
                customPropBitmap = customPropBitmap,
                propScale = propScale,
                propSwayDeg = pose.propSwayDeg,
                propSwayOffsetX = pose.propSwayOffsetX * s,
                propSwayOffsetY = pose.propSwayOffsetY * s,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                isNearSideInProfile = orientation == CharacterOrientation.SIDE ||
                    orientation == CharacterOrientation.THREE_QUARTER_FRONT,
                sleevesBlendWithTorso = !isSleeveless,
                socketProps = effSocketProps,
                handSocket = PropAttachmentPoint.RIGHT_HAND,
                orientation = orientation
            )
        }

        fun drawLeftLeg() {
            val fx = limbFX.leftLeg
            val baseShade = if (p3dActive) fx.brightness else profile.leftLegDepthShade
            val isFrontOrBack = orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK
            val shade = if (!p3dActive && isFrontOrBack && pose.leftLegDepthBias < -0.20f) baseShade * 0.93f else baseShade
            drawAnatomicalLeg(
                canvas = canvas,
                ox = leftHipX,
                oy = (20f + pose.leftLegLiftY) * s,
                thighDeg = pose.leftLegDeg,
                kneeDeg = pose.leftKneeDeg,
                s = s,
                pantColor = darken(pantColor, shade),
                shoeColor = darken(accent, shade),
                skin = darken(skin, shade),
                costumeStyle = rig.costumeStyle,
                shoeView = profile.leftShoeView,
                outline = clothOutline,
                interiorOutline = interiorOutline,
                alphaInt = alphaInt,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                thighScaleY = pose.leftThighScaleY,
                shinScaleY = pose.leftShinScaleY
            )
        }

        fun drawRightLeg() {
            val fx = limbFX.rightLeg
            val baseShade = if (p3dActive) fx.brightness else profile.rightLegDepthShade
            val isFrontOrBack = orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK
            val shade = if (!p3dActive && isFrontOrBack && pose.rightLegDepthBias < -0.20f) baseShade * 0.93f else baseShade
            drawAnatomicalLeg(
                canvas = canvas,
                ox = rightHipX,
                oy = (20f + pose.rightLegLiftY) * s,
                thighDeg = pose.rightLegDeg,
                kneeDeg = pose.rightKneeDeg,
                s = s,
                pantColor = darken(pantColor, shade),
                shoeColor = darken(accent, shade),
                skin = darken(skin, shade),
                costumeStyle = rig.costumeStyle,
                shoeView = profile.rightShoeView,
                outline = clothOutline,
                interiorOutline = interiorOutline,
                alphaInt = alphaInt,
                limbScaleX = fx.scaleX,
                limbScaleY = fx.scaleY,
                thighScaleY = pose.rightThighScaleY,
                shinScaleY = pose.rightShinScaleY
            )
        }

        fun drawPelvisBridge() {
            fill.color = withAlpha(darken(pantColor, 0.90f), alphaInt)
            scratch.rect.set(-waistHalf * 0.96f, 10f * s, waistHalf * 0.96f, 26f * s)
            canvas.drawRoundRect(scratch.rect, 9f * s, 9f * s, fill)
        }

        fun drawTorsoSection() {
            canvas.save()
            if (p3dActive) {
                canvas.translate(torsoTx.dx * 36f * s, torsoTx.dy * 36f * s)
                canvas.rotate(torsoTx.rotationDeltaDeg)
                canvas.scale(1f, breath.chestScaleY)
            }
            // Behind-torso Bone-Socket props (BACK backpack/wings/guitar & WAIST behind pass)
            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(0f, -8f * s)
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
                    orientation = orientation
                )
                canvas.restore()

                canvas.save()
                canvas.translate(0f, 20f * s)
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
                    orientation = orientation
                )
                canvas.restore()
            }
            val hemWave = if (clothActive) {
                VerletCloth2DEngine.computeHemWaveOffset(
                    timeSec = timeSec,
                    windStrength = effClothWind,
                    motionVx = effMotionVx,
                    flowMultiplier = clothPhysics.flowMultiplier,
                    seed = clipSeed + 41
                )
            } else {
                0f
            }
            drawHumanTorsoAndCostume(
                canvas = canvas,
                style = rig.costumeStyle,
                profile = profile,
                leftShoulderX = leftShoulderX,
                rightShoulderX = rightShoulderX,
                waistHalf = waistHalf,
                s = s,
                primary = primary,
                secondary = secondary,
                accent = accent,
                skin = skin,
                outline = clothOutline,
                alphaInt = alphaInt,
                hemWaveOffset = hemWave
            )
            // Front-of-torso Bone-Socket props (BACK when facing away or IN_FRONT, and WAIST front pass)
            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(0f, -8f * s)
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
                    orientation = orientation
                )
                canvas.restore()

                canvas.save()
                canvas.translate(0f, 20f * s)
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
                    orientation = orientation
                )
                canvas.restore()
            }
            canvas.restore()
        }

        fun drawBodyAccessories() {
            // 5-Angle Consistent Scarf / Gamcha Drape (never disappears in SIDE, 3/4, FRONT, or BACK; zero alloc)
            if (rig.accessory == CharacterAccessory.SCARF) {
                val scarfMain = withAlpha(accent, alphaInt)
                val scarfShadow = withAlpha(darken(accent, 0.80f), alphaInt)
                val scarfHighlight = withAlpha(lighten(accent, 1.16f), (alphaInt * 0.55f).toInt())
                val flutter = pose.accessoryFlutterDeg * 0.85f + hairFrontTx.rotationDeltaDeg * 0.55f
                val collarShiftX = if (p3dActive) torsoTx.dx * 28f * s else 0f

                canvas.save()
                canvas.translate(collarShiftX, 0f)
                when (orientation) {
                    CharacterOrientation.SIDE -> {
                        // Subtle back-drape tip behind shoulder (Verlet cloth when active)
                        if (clothActive) {
                            VerletCloth2DEngine.drawVerletRibbon(
                                canvas = canvas,
                                anchorX = -8.2f * s,
                                anchorY = -31f * s,
                                nodeCount = 5,
                                segmentLen = 6.2f * s,
                                startHalfW = 4.2f * s,
                                endHalfW = 3.4f * s,
                                fillColor = darken(accent, 0.80f),
                                shadowColor = darken(accent, 0.62f),
                                outlineColor = clothOutline.color,
                                outlineWidth = 1.8f * s,
                                alphaInt = alphaInt,
                                timeSec = timeSec,
                                windStrength = effClothWind,
                                gravity = clothPhysics.gravity,
                                stiffness = clothPhysics.stiffness * 0.85f,
                                flowMultiplier = clothPhysics.flowMultiplier,
                                motionVx = effMotionVx,
                                seed = clipSeed + 51
                            )
                            VerletCloth2DEngine.drawVerletRibbon(
                                canvas = canvas,
                                anchorX = 8.5f * s,
                                anchorY = -27.5f * s,
                                nodeCount = 6,
                                segmentLen = 7.4f * s,
                                startHalfW = 5.4f * s,
                                endHalfW = 4.6f * s,
                                fillColor = accent,
                                shadowColor = darken(accent, 0.72f),
                                outlineColor = clothOutline.color,
                                outlineWidth = 1.8f * s,
                                alphaInt = alphaInt,
                                timeSec = timeSec,
                                windStrength = effClothWind,
                                gravity = clothPhysics.gravity,
                                stiffness = clothPhysics.stiffness * 0.82f,
                                flowMultiplier = clothPhysics.flowMultiplier,
                                motionVx = effMotionVx,
                                seed = clipSeed + 57
                            )
                        } else {
                            val backTip = scratch.path2
                            backTip.reset()
                            backTip.moveTo(-11.5f * s, -32f * s)
                            backTip.lineTo(-4.5f * s, -31f * s)
                            backTip.lineTo(-7.5f * s - flutter * 0.18f * s, -9f * s)
                            backTip.lineTo(-14.5f * s - flutter * 0.22f * s, -12f * s)
                            backTip.close()
                            fill.color = scarfShadow
                            canvas.drawPath(backTip, fill)
                            canvas.drawPath(backTip, clothOutline)

                            canvas.save()
                            canvas.translate(8.5f * s, -27.5f * s)
                            canvas.rotate(flutter * 0.65f)
                            val frontTail = scratch.path
                            frontTail.reset()
                            frontTail.moveTo(-4.5f * s, 0f)
                            frontTail.lineTo(5.8f * s, -1f * s)
                            frontTail.cubicTo(8.5f * s, 12f * s, 7.2f * s, 24f * s, 4.8f * s, 34f * s)
                            frontTail.lineTo(-4.8f * s, 32f * s)
                            frontTail.cubicTo(-3.2f * s, 21f * s, -3.5f * s, 10f * s, -4.5f * s, 0f)
                            frontTail.close()
                            fill.color = scarfMain
                            canvas.drawPath(frontTail, fill)
                            canvas.drawLine(0.8f * s, 3f * s, 0.2f * s, 28f * s, interiorOutline)
                            canvas.drawPath(frontTail, clothOutline)
                            canvas.restore()
                        }

                        // Curved side collar wrap spanning neck cleanly (-12..+14.5)
                        scratch.rect.set(-12.0f * s, -38.5f * s, 14.5f * s, -26.5f * s)
                        fill.color = scarfMain
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, fill)
                        scratch.rect2.set(-9.5f * s, -36.8f * s, 11.5f * s, -32.2f * s)
                        fill.color = scarfHighlight
                        canvas.drawRoundRect(scratch.rect2, 3f * s, 3f * s, fill)
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, clothOutline)
                    }
                    CharacterOrientation.THREE_QUARTER_FRONT -> {
                        val wrapLeft = (leftShoulderX * 0.62f).coerceAtMost(-10f * s)
                        val wrapRight = (rightShoulderX * 0.66f).coerceAtLeast(11f * s)
                        if (clothActive) {
                            VerletCloth2DEngine.drawVerletRibbon(
                                canvas = canvas,
                                anchorX = wrapRight * 0.58f,
                                anchorY = -27.5f * s,
                                nodeCount = 6,
                                segmentLen = 7.6f * s,
                                startHalfW = 6.0f * s,
                                endHalfW = 5.2f * s,
                                fillColor = accent,
                                shadowColor = darken(accent, 0.72f),
                                outlineColor = clothOutline.color,
                                outlineWidth = 1.8f * s,
                                alphaInt = alphaInt,
                                timeSec = timeSec,
                                windStrength = effClothWind,
                                gravity = clothPhysics.gravity,
                                stiffness = clothPhysics.stiffness * 0.80f,
                                flowMultiplier = clothPhysics.flowMultiplier,
                                motionVx = effMotionVx,
                                seed = clipSeed + 63
                            )
                        } else {
                            canvas.save()
                            canvas.translate(wrapRight * 0.58f, -27.5f * s)
                            canvas.rotate(flutter * 0.75f)
                            val tail = scratch.path
                            tail.reset()
                            tail.moveTo(-5.8f * s, 0f)
                            tail.lineTo(5.8f * s, 0f)
                            tail.cubicTo(8.5f * s, 11f * s, 9.5f * s, 22f * s, 8.2f * s, 33f * s)
                            tail.lineTo(-3.6f * s, 34.5f * s)
                            tail.cubicTo(-4.8f * s, 22f * s, -5.2f * s, 11f * s, -5.8f * s, 0f)
                            tail.close()
                            fill.color = scarfMain
                            canvas.drawPath(tail, fill)
                            canvas.drawLine(0.8f * s, 4f * s, 2.2f * s, 29f * s, interiorOutline)
                            canvas.drawPath(tail, clothOutline)
                            canvas.restore()
                        }

                        // Collar wrap across collarbone
                        scratch.rect.set(wrapLeft, -38.5f * s, wrapRight, -26.2f * s)
                        fill.color = scarfMain
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, fill)
                        scratch.rect2.set(wrapLeft + 2.5f * s, -36.8f * s, wrapRight - 2.5f * s, -32.2f * s)
                        fill.color = scarfHighlight
                        canvas.drawRoundRect(scratch.rect2, 3f * s, 3f * s, fill)
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, clothOutline)
                    }
                    CharacterOrientation.FRONT -> {
                        val wrapLeft = (leftShoulderX * 0.65f).coerceAtMost(-12f * s)
                        val wrapRight = (rightShoulderX * 0.65f).coerceAtLeast(12f * s)
                        if (clothActive) {
                            VerletCloth2DEngine.drawVerletRibbon(
                                canvas = canvas,
                                anchorX = 9.2f * s,
                                anchorY = -27.5f * s,
                                nodeCount = 6,
                                segmentLen = 7.6f * s,
                                startHalfW = 6.0f * s,
                                endHalfW = 5.4f * s,
                                fillColor = accent,
                                shadowColor = darken(accent, 0.72f),
                                outlineColor = clothOutline.color,
                                outlineWidth = 1.8f * s,
                                alphaInt = alphaInt,
                                timeSec = timeSec,
                                windStrength = effClothWind,
                                gravity = clothPhysics.gravity,
                                stiffness = clothPhysics.stiffness * 0.80f,
                                flowMultiplier = clothPhysics.flowMultiplier,
                                motionVx = effMotionVx,
                                seed = clipSeed + 67
                            )
                        } else {
                            canvas.save()
                            canvas.translate(9.2f * s, -27.5f * s)
                            canvas.rotate(flutter * 0.80f)
                            val tail = scratch.path
                            tail.reset()
                            tail.moveTo(-6f * s, 0f)
                            tail.lineTo(6f * s, 0f)
                            tail.lineTo(9.5f * s, 32f * s)
                            tail.lineTo(-3.2f * s, 34f * s)
                            tail.close()
                            fill.color = scarfMain
                            canvas.drawPath(tail, fill)
                            canvas.drawLine(0.6f * s, 4f * s, 2.5f * s, 29f * s, interiorOutline)
                            canvas.drawPath(tail, clothOutline)
                            canvas.restore()
                        }

                        scratch.rect.set(wrapLeft, -38.5f * s, wrapRight, -26.2f * s)
                        fill.color = scarfMain
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, fill)
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, clothOutline)
                    }
                    CharacterOrientation.THREE_QUARTER_BACK, CharacterOrientation.BACK -> {
                        val wrapLeft = (leftShoulderX * 0.64f).coerceAtMost(-11f * s)
                        val wrapRight = (rightShoulderX * 0.64f).coerceAtLeast(11f * s)
                        val tailAnchorX = if (orientation == CharacterOrientation.THREE_QUARTER_BACK) -7.5f * s else -6.0f * s
                        if (clothActive) {
                            VerletCloth2DEngine.drawVerletRibbon(
                                canvas = canvas,
                                anchorX = tailAnchorX,
                                anchorY = -27.5f * s,
                                nodeCount = 6,
                                segmentLen = 7.6f * s,
                                startHalfW = 6.0f * s,
                                endHalfW = 5.2f * s,
                                fillColor = accent,
                                shadowColor = darken(accent, 0.72f),
                                outlineColor = clothOutline.color,
                                outlineWidth = 1.8f * s,
                                alphaInt = alphaInt,
                                timeSec = timeSec,
                                windStrength = effClothWind,
                                gravity = clothPhysics.gravity,
                                stiffness = clothPhysics.stiffness * 0.80f,
                                flowMultiplier = clothPhysics.flowMultiplier,
                                motionVx = effMotionVx,
                                seed = clipSeed + 71
                            )
                        } else {
                            canvas.save()
                            canvas.translate(tailAnchorX, -27.5f * s)
                            canvas.rotate(flutter * 0.85f)
                            val tail = scratch.path
                            tail.reset()
                            tail.moveTo(-6.2f * s, 0f)
                            tail.lineTo(6.2f * s, 0f)
                            tail.lineTo(3.6f * s, 34f * s)
                            tail.lineTo(-9.2f * s, 32f * s)
                            tail.close()
                            fill.color = scarfMain
                            canvas.drawPath(tail, fill)
                            canvas.drawLine(-0.8f * s, 4f * s, -2.5f * s, 29f * s, interiorOutline)
                            canvas.drawPath(tail, clothOutline)
                            canvas.restore()
                        }

                        scratch.rect.set(wrapLeft, -38.5f * s, wrapRight, -26.2f * s)
                        fill.color = scarfMain
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, fill)
                        canvas.drawRoundRect(scratch.rect, 6.2f * s, 6.2f * s, clothOutline)
                    }
                }
                canvas.restore()
            }

            if (rig.accessory == CharacterAccessory.CAPE && isBack) {
                drawHumanCape(
                    canvas = canvas,
                    s = s,
                    color = accent,
                    alphaInt = alphaInt,
                    flutterDeg = pose.accessoryFlutterDeg,
                    scratch = scratch,
                    clothPhysics = clothPhysics,
                    effWind = effClothWind,
                    motionVx = effMotionVx,
                    timeSec = timeSec,
                    clipSeed = clipSeed
                )
            }
        }

        fun drawNeckSection() {
            val neckW = (if (isSide) 6.8f else 7.5f) * s
            val neckPath = scratch.path
            neckPath.reset()
            neckPath.moveTo(-neckW * 0.86f, -52f * s)
            neckPath.lineTo(neckW * 0.86f, -52f * s)
            neckPath.quadTo(neckW * 0.95f, -38f * s, neckW * 1.48f, -31f * s)
            neckPath.quadTo(0f, -27.5f * s, -neckW * 1.48f, -31f * s)
            neckPath.quadTo(-neckW * 0.95f, -38f * s, -neckW * 0.86f, -52f * s)
            neckPath.close()
            fill.color = withAlpha(skin, alphaInt)
            canvas.drawPath(neckPath, fill)
            fill.color = withAlpha(darken(skin, 0.78f), alphaInt)
            scratch.rect.set(-neckW * 0.88f, -51f * s, neckW * 0.88f, -40f * s)
            canvas.drawOval(scratch.rect, fill)
            canvas.drawPath(neckPath, clothOutline)
        }

        fun drawHeadSection() {
            // Sculpted 5-Angle Real-Human Head Group with Guardrail #1 counter-stabilized rotation & ZERO skewY
            canvas.save()
            canvas.translate(
                headTx.dx * 42f * s,
                -68f * s + headTx.dy * 42f * s - breath.verticalLiftNorm * 14f * s
            )
            canvas.rotate(pose.headNodDeg + (organicFace?.headMicroNodDeg ?: 0f) + limbFX.headCounterRotDeg)

            if (rig.accessory == CharacterAccessory.HALO) {
                val haloPaint = scratch.stroke
                haloPaint.strokeWidth = 4.5f * s
                haloPaint.color = withAlpha(0xFFFACC15.toInt(), alphaInt)
                scratch.rect.set(-24f * s, -40f * s, 24f * s, -28f * s)
                canvas.drawOval(scratch.rect, haloPaint)
            }

            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(accTx.dx * 38f * s, -25f * s + accTx.dy * 38f * s)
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
                    orientation = orientation
                )
                canvas.restore()
            }

            if (!isSide) {
                drawHumanEars(canvas, profile, s, skin, clothOutline, alphaInt)
            }

            val headW = profile.headHalfWidth * s * headTx.scaleX
            val headPath = buildHeadContourPath(profile.headProfileMode, headW, faceShiftX, s, scratch.headPath)
            fill.color = withAlpha(skin, alphaInt)
            canvas.drawPath(headPath, fill)

            canvas.save()
            canvas.clipPath(headPath)
            val shadowCrescent = scratch.path
            shadowCrescent.reset()
            if (isBack) {
                shadowCrescent.moveTo(headW * 0.35f, -26f * s)
                shadowCrescent.cubicTo(headW * 0.88f, -4f * s, headW * 0.78f, 16f * s, -headW * 0.15f, 24f * s)
                shadowCrescent.lineTo(headW + 5f * s, 26f * s)
                shadowCrescent.lineTo(headW + 5f * s, -28f * s)
                shadowCrescent.close()
            } else {
                shadowCrescent.moveTo(headW * 0.44f, -24f * s)
                shadowCrescent.cubicTo(headW * 0.88f, -6f * s, headW * 0.72f, 14f * s, -headW * 0.22f, 23f * s)
                shadowCrescent.lineTo(headW + 6f * s, 26f * s)
                shadowCrescent.lineTo(headW + 6f * s, -28f * s)
                shadowCrescent.close()
            }
            fill.color = withAlpha(darken(skin, 0.85f), alphaInt)
            canvas.drawPath(shadowCrescent, fill)
            if (!isBack) {
                fill.color = withAlpha(lighten(skin, 1.15f), (alphaInt * 0.50f).toInt())
                scratch.rect.set(-headW * 0.74f, -15f * s, -headW * 0.22f, 1f * s)
                canvas.drawOval(scratch.rect, fill)
            }
            canvas.restore()
            canvas.drawPath(headPath, clothOutline)

            // Facial Features (shifted cleanly by 2.5D parallax when active; Tears FX inherits the shifted canvas!)
            if (profile.showsFace) {
                canvas.save()
                if (p3dActive) {
                    canvas.translate(faceTx.dx * 42f * s, faceTx.dy * 42f * s)
                    canvas.scale(faceTx.scaleX, faceTx.scaleY)
                }
                drawHumanFaceFeatures(
                    canvas = canvas,
                    rig = rig,
                    profile = profile,
                    pose = pose,
                    s = s,
                    alphaInt = alphaInt,
                    skin = skin,
                    hair = hair,
                    eyeColor = eyeColor,
                    organicFace = organicFace,
                    tearsConfig = tearsConfig,
                    globalFrame = globalFrame,
                    fps = fps,
                    clipSeed = clipSeed
                )
                if (effSocketProps.isNotEmpty()) {
                    canvas.save()
                    canvas.translate(faceShiftX, -4f * s)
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
                        orientation = orientation
                    )
                    canvas.restore()
                }
                canvas.restore()
            }

            // Layered 5-Angle Hairstyles with 2.5D parallax & delayed sway
            canvas.save()
            if (p3dActive) {
                canvas.translate(hairFrontTx.dx * 38f * s, hairFrontTx.dy * 38f * s)
                canvas.rotate(hairFrontTx.rotationDeltaDeg * 0.65f)
            }
            drawHumanHair(
                canvas = canvas,
                hairStyle = rig.hairStyle,
                profile = profile,
                headW = headW,
                s = s,
                hairColor = hair,
                outline = clothOutline,
                alphaInt = alphaInt,
                clothPhysics = clothPhysics,
                effWind = effClothWind,
                motionVx = effMotionVx,
                timeSec = timeSec,
                clipSeed = clipSeed
            )
            canvas.restore()

            if (isSide) {
                drawHumanEars(canvas, profile, s, skin, clothOutline, alphaInt)
            }

            if (rig.accessory != CharacterAccessory.NONE) {
                canvas.save()
                if (p3dActive) {
                    canvas.translate(accTx.dx * 38f * s, accTx.dy * 38f * s)
                }
                canvas.rotate(pose.accessoryFlutterDeg * 0.25f + accTx.rotationDeltaDeg * 0.7f)
                drawAccessory(canvas, rig.accessory, s, accent, primary, clothOutline, alphaInt)
                canvas.restore()
            }

            if (effSocketProps.isNotEmpty()) {
                canvas.save()
                canvas.translate(accTx.dx * 38f * s, -25f * s + accTx.dy * 38f * s)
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
                    orientation = orientation
                )
                canvas.restore()
            }
            canvas.restore()
        }

        if (p3dActive) {
            // Exact 5-angle 2.5D layer ordering (Guardrails #2 & #6 — zero mid-stride arm popping, LEFT-near 3/4 BACK)
            var pelvisDrawn = false
            for (layer in limbFX.layerOrder) {
                when (layer) {
                    Pseudo3DPartLayer.L_LEG -> {
                        if (!pelvisDrawn) {
                            drawPelvisBridge()
                            pelvisDrawn = true
                        }
                        drawLeftLeg()
                    }
                    Pseudo3DPartLayer.R_LEG -> {
                        if (!pelvisDrawn) {
                            drawPelvisBridge()
                            pelvisDrawn = true
                        }
                        drawRightLeg()
                    }
                    Pseudo3DPartLayer.L_ARM -> drawLeftArm()
                    Pseudo3DPartLayer.R_ARM -> drawRightArm()
                    Pseudo3DPartLayer.NECK -> drawNeckSection()
                    Pseudo3DPartLayer.TORSO -> drawTorsoSection()
                    Pseudo3DPartLayer.BODY_ACC -> drawBodyAccessories()
                    Pseudo3DPartLayer.HEAD -> drawHeadSection()
                }
            }
        } else {
            // 100% Backward-compatible legacy draw order when Pseudo-3D is disabled (Guardrail #8)
            val armLayering = CharacterAngleSystem.resolveArmLayering(
                profile = profile,
                leftArmDeg = pose.leftArmDeg,
                rightArmDeg = pose.rightArmDeg,
                leftForearmDeg = pose.leftForearmDeg,
                rightForearmDeg = pose.rightForearmDeg
            )
            if (armLayering.leftArmBehindTorso) drawLeftArm()
            if (armLayering.rightArmBehindTorso) drawRightArm()
            drawPelvisBridge()
            val isFrontOrBack = orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK
            val drawLeftLegFirst = if (isFrontOrBack) {
                pose.leftLegDepthBias <= pose.rightLegDepthBias
            } else {
                profile.leftLegDepthShade <= profile.rightLegDepthShade
            }
            if (drawLeftLegFirst) {
                drawLeftLeg()
                drawRightLeg()
            } else {
                drawRightLeg()
                drawLeftLeg()
            }
            drawTorsoSection()
            drawBodyAccessories()
            drawNeckSection()
            drawHeadSection()
            if (!armLayering.leftArmBehindTorso) drawLeftArm()
            if (!armLayering.rightArmBehindTorso) drawRightArm()
        }
    }

    private fun buildHeadContourPath(
        mode: HeadAngleProfileMode,
        headW: Float,
        faceShiftX: Float,
        s: Float,
        outPath: Path
    ): Path = outPath.apply {
        reset()
        when (mode) {
            HeadAngleProfileMode.SIDE_PROFILE -> {
                // True anatomical side profile: rounded cranium, brow ridge, nose contour, lips & chin!
                moveTo(-headW * 0.96f, -4f * s)
                cubicTo(-headW * 0.96f, -27f * s, headW * 0.72f, -27f * s, headW * 0.82f, -8f * s)
                // Brow -> Nose tip -> Upper/lower lips -> Chin -> Jawline
                lineTo(headW * 0.86f, -2f * s)
                lineTo(headW * 1.14f, 4.5f * s) // sculpted nose tip
                lineTo(headW * 0.85f, 6.2f * s) // under nose
                quadTo(headW * 0.96f, 10.5f * s, headW * 0.82f, 13.5f * s) // lip contour
                quadTo(headW * 0.88f, 18.8f * s, headW * 0.56f, 22.5f * s) // chin
                cubicTo(headW * 0.08f, 23.5f * s, -headW * 0.62f, 19f * s, -headW * 0.96f, -4f * s)
                close()
            }
            HeadAngleProfileMode.THREE_QUARTER_FRONT -> {
                moveTo(-headW, -4f * s)
                cubicTo(-headW, -27f * s, headW, -27f * s, headW * 0.96f, -4f * s)
                // Slight cheek curve on the turned side
                cubicTo(headW * 1.04f, 6f * s, headW * 0.70f, 19.5f * s, faceShiftX * 0.36f, 23.5f * s)
                cubicTo(-headW * 0.62f, 20.5f * s, -headW, 9f * s, -headW, -4f * s)
                close()
            }
            HeadAngleProfileMode.THREE_QUARTER_BACK -> {
                moveTo(-headW * 0.96f, -4f * s)
                cubicTo(-headW, -27f * s, headW, -27f * s, headW, -4f * s)
                cubicTo(headW, 10f * s, headW * 0.60f, 20.5f * s, faceShiftX * 0.30f, 22.8f * s)
                cubicTo(-headW * 0.68f, 19.5f * s, -headW * 0.98f, 8f * s, -headW * 0.96f, -4f * s)
                close()
            }
            else -> {
                // FRONT & BACK symmetric sculpted cranium + tapered jaw
                moveTo(-headW, -4f * s)
                cubicTo(-headW, -27f * s, headW, -27f * s, headW, -4f * s)
                cubicTo(headW, 9f * s, headW * 0.60f, 20.5f * s, 0f, 23.5f * s)
                cubicTo(-headW * 0.60f, 20.5f * s, -headW, 9f * s, -headW, -4f * s)
                close()
            }
        }
    }

    private fun drawHumanEars(
        canvas: Canvas,
        profile: CharacterAngleProfile,
        s: Float,
        skin: Int,
        outline: Paint,
        alphaInt: Int
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val innerStroke = scratch.stroke
        innerStroke.strokeWidth = 1.25f * s
        innerStroke.color = withAlpha(darken(skin, 0.64f), alphaInt)
        val earSkin = withAlpha(darken(skin, 0.94f), alphaInt)
        val earW = 4.1f * s
        val earH = 6.8f * s
        if (profile.showLeftEar) {
            val ex = profile.leftEarX * s
            scratch.rect.set(ex - earW, -5.5f * s, ex + earW, -5.5f * s + earH * 2f)
            fill.color = earSkin
            canvas.drawOval(scratch.rect, fill)
            canvas.drawOval(scratch.rect, outline)
            scratch.rect2.set(ex - earW * 0.52f, -2.8f * s, ex + earW * 0.56f, 4.6f * s)
            canvas.drawArc(scratch.rect2, 135f, 185f, false, innerStroke)
        }
        if (profile.showRightEar) {
            val ex = profile.rightEarX * s
            scratch.rect.set(ex - earW, -5.5f * s, ex + earW, -5.5f * s + earH * 2f)
            fill.color = earSkin
            canvas.drawOval(scratch.rect, fill)
            canvas.drawOval(scratch.rect, outline)
            scratch.rect2.set(ex - earW * 0.56f, -2.8f * s, ex + earW * 0.52f, 4.6f * s)
            canvas.drawArc(scratch.rect2, -140f, 185f, false, innerStroke)
        }
    }

    private fun drawHumanTorsoAndCostume(
        canvas: Canvas,
        style: HumanCostumeStyle,
        profile: CharacterAngleProfile,
        leftShoulderX: Float,
        rightShoulderX: Float,
        waistHalf: Float,
        s: Float,
        primary: Int,
        secondary: Int,
        accent: Int,
        skin: Int,
        outline: Paint,
        alphaInt: Int,
        hemWaveOffset: Float = 0f
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val isBack = !profile.showsFace
        val isSide = profile.orientation == CharacterOrientation.SIDE
        val chestShift = profile.chestForwardShift * s
        val bottomY = when (style) {
            HumanCostumeStyle.DESI_KURTA_DHOTI -> 44f * s
            HumanCostumeStyle.KURTA_TRADITIONAL, HumanCostumeStyle.VILLAGE_DHOTI -> 40f * s
            HumanCostumeStyle.FANTASY_ARMOR -> 32f * s
            else -> 24f * s
        }
        val hemShift = if (bottomY >= 32f * s) (hemWaveOffset * 5.2f * s).coerceIn(-12f * s, 12f * s) else 0f

        val leftTopX = when (profile.orientation) {
            CharacterOrientation.SIDE -> -waistHalf * 0.84f
            CharacterOrientation.THREE_QUARTER_FRONT -> leftShoulderX + 2.8f * s
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> leftShoulderX + 1.8f * s
            CharacterOrientation.THREE_QUARTER_BACK -> leftShoulderX + 1.5f * s
        }
        val rightTopX = when (profile.orientation) {
            CharacterOrientation.SIDE -> waistHalf * 1.04f
            CharacterOrientation.THREE_QUARTER_BACK -> rightShoulderX - 2.8f * s
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> rightShoulderX - 1.8f * s
            CharacterOrientation.THREE_QUARTER_FRONT -> rightShoulderX - 1.5f * s
        }
        val leftWaistX = -waistHalf + chestShift * 0.25f
        val rightWaistX = waistHalf + chestShift * 0.35f

        val torsoPath = scratch.path
        torsoPath.reset()
        torsoPath.moveTo(leftTopX, -32f * s)
        torsoPath.quadTo(chestShift * 0.4f, -38.5f * s, rightTopX, -32f * s)
        torsoPath.cubicTo(
            rightTopX + chestShift * 0.35f, -10f * s,
            rightWaistX * 1.04f, 4f * s,
            rightWaistX, 12f * s
        )
        torsoPath.lineTo(rightWaistX * 1.08f + hemShift, bottomY)
        torsoPath.quadTo(chestShift * 0.25f + hemShift * 0.7f, bottomY + 5.5f * s, leftWaistX * 1.08f + hemShift, bottomY)
        torsoPath.lineTo(leftWaistX, 12f * s)
        torsoPath.cubicTo(
            leftWaistX * 1.04f, 4f * s,
            leftTopX - chestShift * 0.15f, -10f * s,
            leftTopX, -32f * s
        )
        torsoPath.close()

        fill.color = withAlpha(primary, alphaInt)
        canvas.drawPath(torsoPath, fill)

        // Clipped 2-tone cel-shading shadow side + soft rim highlight (zero alloc)
        canvas.save()
        canvas.clipPath(torsoPath)
        val torsoShadow = scratch.path2
        torsoShadow.reset()
        torsoShadow.moveTo(rightTopX * 0.36f, -39f * s)
        torsoShadow.quadTo(rightWaistX * 0.48f, 4f * s, rightWaistX * 0.28f, bottomY + 8f * s)
        torsoShadow.lineTo(rightTopX + 16f * s, bottomY + 8f * s)
        torsoShadow.lineTo(rightTopX + 16f * s, -39f * s)
        torsoShadow.close()
        fill.color = withAlpha(darken(primary, 0.78f), alphaInt)
        canvas.drawPath(torsoShadow, fill)

        val torsoHighlight = scratch.path3
        torsoHighlight.reset()
        torsoHighlight.moveTo(leftTopX - 4f * s, -35f * s)
        torsoHighlight.lineTo(leftTopX * 0.46f, -35f * s)
        torsoHighlight.quadTo(leftWaistX * 0.60f, -4f * s, leftWaistX * 0.74f, bottomY)
        torsoHighlight.lineTo(leftTopX - 6f * s, bottomY)
        torsoHighlight.close()
        fill.color = withAlpha(lighten(primary, 1.18f), (alphaInt * 0.42f).toInt())
        canvas.drawPath(torsoHighlight, fill)
        canvas.restore()
        canvas.drawPath(torsoPath, outline)

        // Back-view anatomical seams (rear collar, shoulder-blade contour, waist sash; zero alloc)
        if (isBack) {
            val backSeam = scratch.stroke
            backSeam.strokeWidth = 1.25f * s
            backSeam.color = withAlpha(darken(primary, 0.66f), (alphaInt * 0.72f).toInt())
            val centerBackX = profile.faceShiftX * 0.32f * s
            // Consistent rear collar accent band for kurta costumes so collar never pops off in back views
            if (style == HumanCostumeStyle.KURTA_TRADITIONAL || style == HumanCostumeStyle.DESI_KURTA_DHOTI) {
                fill.color = withAlpha(accent, alphaInt)
                scratch.rect.set(centerBackX - 9.5f * s, -37.2f * s, centerBackX + 9.5f * s, -30.4f * s)
                canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, fill)
                canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, scratch.interiorOutline)
            } else {
                scratch.rect.set(centerBackX - 10f * s, -37f * s, centerBackX + 10f * s, -29f * s)
                canvas.drawArc(scratch.rect, 12f, 156f, false, backSeam)
            }
            // Subtle vertical spine/center-back tailoring seam
            canvas.drawLine(centerBackX, -29f * s, centerBackX, bottomY - 4f * s, backSeam)
            // Rear waist sash / belt for traditional & armor costumes
            if (style == HumanCostumeStyle.VILLAGE_DHOTI || style == HumanCostumeStyle.FANTASY_ARMOR || style == HumanCostumeStyle.SAREE_DRAPE) {
                fill.color = withAlpha(accent, alphaInt)
                scratch.rect.set(leftWaistX * 1.04f, 11f * s, rightWaistX * 1.04f, 19f * s)
                canvas.drawRoundRect(scratch.rect, 3.5f * s, 3.5f * s, fill)
                canvas.drawRoundRect(scratch.rect, 3.5f * s, 3.5f * s, outline)
            }
            return
        }

        // Front / 3/4 Front / Side costume details shifted smoothly with angle perspective (zero alloc)
        val detailShiftX = profile.faceShiftX * 0.42f * s
        val detailScaleX = if (isSide) 0.55f else 1f
        canvas.save()
        canvas.translate(detailShiftX, 0f)
        canvas.scale(detailScaleX, 1f)

        val p = scratch.path
        when (style) {
            HumanCostumeStyle.CASUAL_JACKET -> {
                fill.color = withAlpha(lighten(secondary, 1.4f), alphaInt)
                p.reset()
                p.moveTo(-8f * s, -34f * s)
                p.lineTo(8f * s, -34f * s)
                p.lineTo(5f * s, 24f * s)
                p.lineTo(-5f * s, 24f * s)
                p.close()
                canvas.drawPath(p, fill)
                fill.color = withAlpha(accent, alphaInt)
                canvas.drawCircle(-9f * s, -12f * s, 2.2f * s, fill)
                canvas.drawCircle(-9f * s, 2f * s, 2.2f * s, fill)
            }
            HumanCostumeStyle.KURTA_TRADITIONAL -> {
                fill.color = withAlpha(accent, alphaInt)
                scratch.rect.set(-9f * s, -37f * s, 9f * s, -30f * s)
                canvas.drawRoundRect(scratch.rect, 3f * s, 3f * s, fill)
                scratch.rect.set(-3.2f * s, -31f * s, 3.2f * s, 2f * s)
                canvas.drawRoundRect(scratch.rect, 2f * s, 2f * s, fill)
                fill.color = withAlpha(0xFFFFFBEB.toInt(), alphaInt)
                canvas.drawCircle(0f, -22f * s, 1.6f * s, fill)
                canvas.drawCircle(0f, -13f * s, 1.6f * s, fill)
                canvas.drawCircle(0f, -4f * s, 1.6f * s, fill)
            }
            HumanCostumeStyle.SAREE_DRAPE -> {
                p.reset()
                p.moveTo(-waistHalf * 0.95f, -33f * s)
                p.lineTo(-waistHalf * 0.25f, -34f * s)
                p.lineTo(waistHalf * 1.02f, 22f * s)
                p.lineTo(waistHalf * 0.35f, 25f * s)
                p.close()
                fill.color = withAlpha(accent, (alphaInt * 0.92f).toInt())
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                fill.color = withAlpha(secondary, alphaInt)
                scratch.rect.set(-waistHalf, 12f * s, waistHalf, 21f * s)
                canvas.drawRoundRect(scratch.rect, 3f * s, 3f * s, fill)
            }
            HumanCostumeStyle.FORMAL_SUIT -> {
                p.reset()
                p.moveTo(-10f * s, -34f * s)
                p.lineTo(10f * s, -34f * s)
                p.lineTo(0f, -2f * s)
                p.close()
                fill.color = withAlpha(0xFFF8FAFC.toInt(), alphaInt)
                canvas.drawPath(p, fill)
                p.reset()
                p.moveTo(-3.2f * s, -32f * s)
                p.lineTo(3.2f * s, -32f * s)
                p.lineTo(4.5f * s, -7f * s)
                p.lineTo(0f, 1f * s)
                p.lineTo(-4.5f * s, -7f * s)
                p.close()
                fill.color = withAlpha(accent, alphaInt)
                canvas.drawPath(p, fill)
            }
            HumanCostumeStyle.SPORT_ATHLETIC -> {
                fill.color = withAlpha(skin, alphaInt)
                p.reset()
                p.moveTo(-9f * s, -35f * s)
                p.lineTo(9f * s, -35f * s)
                p.lineTo(0f, -23f * s)
                p.close()
                canvas.drawPath(p, fill)
                fill.color = withAlpha(accent, alphaInt)
                canvas.drawRect(-waistHalf * 0.94f, -12f * s, waistHalf * 0.94f, -4f * s, fill)
            }
            HumanCostumeStyle.HOODIE_STREET -> {
                val cordPaint = scratch.stroke
                cordPaint.color = withAlpha(0xFFF8FAFC.toInt(), alphaInt)
                cordPaint.strokeWidth = 2.2f * s
                canvas.drawLine(-5f * s, -31f * s, -6f * s, -12f * s, cordPaint)
                canvas.drawLine(5f * s, -31f * s, 6f * s, -12f * s, cordPaint)
                fill.color = withAlpha(darken(primary, 0.82f), alphaInt)
                scratch.rect.set(-13f * s, 2f * s, 13f * s, 18f * s)
                canvas.drawRoundRect(scratch.rect, 5f * s, 5f * s, fill)
                canvas.drawRoundRect(scratch.rect, 5f * s, 5f * s, outline)
            }
            HumanCostumeStyle.VILLAGE_DHOTI -> {
                fill.color = withAlpha(accent, alphaInt)
                scratch.rect.set(-waistHalf * 1.05f, 10f * s, waistHalf * 1.05f, 19f * s)
                canvas.drawRoundRect(scratch.rect, 4f * s, 4f * s, fill)
                val fold = scratch.stroke
                fold.color = withAlpha(darken(secondary, 0.72f), alphaInt)
                fold.strokeWidth = 2f * s
                canvas.drawLine(0f, 19f * s, 0f, bottomY, fold)
            }
            HumanCostumeStyle.DESI_KURTA_DHOTI -> {
                val detailStroke = scratch.stroke
                detailStroke.strokeWidth = 1.25f * s
                detailStroke.color = withAlpha(darken(primary, 0.42f), alphaInt)
                p.reset()
                p.moveTo(-8.2f * s, -36.5f * s)
                p.lineTo(8.2f * s, -36.5f * s)
                p.lineTo(0f, -19.5f * s)
                p.close()
                fill.color = withAlpha(skin, alphaInt)
                canvas.drawPath(p, fill)
                canvas.drawPath(p, detailStroke)

                p.reset()
                p.moveTo(-8.2f * s, -36.5f * s)
                p.lineTo(-14.2f * s, -24.5f * s)
                p.lineTo(-5.8f * s, -28.0f * s)
                p.lineTo(0f, -19.5f * s)
                p.close()
                fill.color = withAlpha(darken(primary, 0.90f), alphaInt)
                canvas.drawPath(p, fill)
                canvas.drawPath(p, detailStroke)

                p.reset()
                p.moveTo(8.2f * s, -36.5f * s)
                p.lineTo(14.2f * s, -24.5f * s)
                p.lineTo(5.8f * s, -28.0f * s)
                p.lineTo(0f, -19.5f * s)
                p.close()
                canvas.drawPath(p, fill)
                canvas.drawPath(p, detailStroke)

                scratch.rect.set(-2.5f * s, -20.5f * s, 2.5f * s, -3.5f * s)
                fill.color = withAlpha(darken(primary, 0.93f), alphaInt)
                canvas.drawRect(scratch.rect, fill)
                canvas.drawRect(scratch.rect, detailStroke)
                fill.color = withAlpha(darken(primary, 0.78f), alphaInt)
                canvas.drawCircle(0f, -15.5f * s, 1.35f * s, fill)
                canvas.drawCircle(0f, -15.5f * s, 1.35f * s, detailStroke)
                canvas.drawCircle(0f, -9.2f * s, 1.35f * s, fill)
                canvas.drawCircle(0f, -9.2f * s, 1.35f * s, detailStroke)

                val slitDark = withAlpha(darken(primary, 0.44f), alphaInt)
                fill.color = slitDark
                p.reset()
                p.moveTo(-waistHalf * 1.02f, 25f * s)
                p.lineTo(-waistHalf * 1.09f, bottomY + 1.2f * s)
                p.lineTo(-waistHalf * 0.88f, bottomY + 1.2f * s)
                p.close()
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                p.reset()
                p.moveTo(waistHalf * 1.02f, 25f * s)
                p.lineTo(waistHalf * 1.09f, bottomY + 1.2f * s)
                p.lineTo(waistHalf * 0.88f, bottomY + 1.2f * s)
                p.close()
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
            }
            HumanCostumeStyle.FANTASY_ARMOR -> {
                fill.color = withAlpha(accent, alphaInt)
                p.reset()
                p.moveTo(0f, -24f * s)
                p.lineTo(12f * s, -14f * s)
                p.lineTo(8f * s, 4f * s)
                p.lineTo(0f, 10f * s)
                p.lineTo(-8f * s, 4f * s)
                p.lineTo(-12f * s, -14f * s)
                p.close()
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                scratch.rect.set(-waistHalf, 12f * s, waistHalf, 20f * s)
                canvas.drawRoundRect(scratch.rect, 3f * s, 3f * s, fill)
            }
        }
        canvas.restore()
    }

    private fun drawHumanFaceFeatures(
        canvas: Canvas,
        rig: CharacterRigDefinition,
        profile: CharacterAngleProfile,
        pose: ProceduralRigRenderer.PoseAngles,
        s: Float,
        alphaInt: Int,
        skin: Int,
        hair: Int,
        eyeColor: Int,
        organicFace: OrganicFacialState? = null,
        tearsConfig: TearsFxConfig = TearsFxConfig(),
        globalFrame: Int = 0,
        fps: Int = 24,
        clipSeed: Int = 0
    ) {
        val scratch = scratchLocal.get()!!
        val isSide = profile.orientation == CharacterOrientation.SIDE
        val faceShiftX = profile.faceShiftX * s
        val isFeminineStyle = rig.costumeStyle == HumanCostumeStyle.SAREE_DRAPE ||
            rig.accessory == CharacterAccessory.DESI_BINDI_JEWEL
        val hasDesiPagdiTilak = rig.accessory == CharacterAccessory.DESI_PAGDI_TILAK
        val hasBindi = rig.accessory == CharacterAccessory.DESI_BINDI_JEWEL
        val fill = scratch.fill
        val stroke = scratch.stroke

        val eyeCount = if (isSide) 1 else 2

        val face = organicFace ?: FacialExpressionEngine.evaluateOrganicFace(
            activePresetId = null,
            previousPresetId = null,
            fallbackExpression = pose.facialExpression,
            framesSinceKey = 999,
            globalFrame = 0,
            fps = 24,
            baseMouthOpen = pose.mouthOpen,
            blinkOverride = if (pose.blinkClosed) true else null
        )

        // 0. Forehead Red Vertical Tilak (Raju/Ramesh/Dada Ji/Pandit) or Round Red Bindi (Meera Devi)
        val foreheadX = if (isSide) faceShiftX * 1.15f else faceShiftX * 0.54f
        if (hasDesiPagdiTilak) {
            fill.color = withAlpha(0xFFDC2626.toInt(), alphaInt)
            val tilakRx = (if (isSide) 1.0f else 1.55f) * s
            scratch.rect.set(foreheadX - tilakRx, -15.8f * s, foreheadX + tilakRx, -8.8f * s)
            canvas.drawOval(scratch.rect, fill)
            fill.color = withAlpha(0xFFFB923C.toInt(), (alphaInt * 0.55f).toInt())
            scratch.rect.set(foreheadX - tilakRx * 0.42f, -14.8f * s, foreheadX + tilakRx * 0.42f, -10.5f * s)
            canvas.drawOval(scratch.rect, fill)
        } else if (hasBindi) {
            fill.color = withAlpha(0xFFDC2626.toInt(), alphaInt)
            canvas.drawCircle(foreheadX, -11.4f * s, 2.0f * s, fill)
        }

        // 1. Bold Sculpted Organic Eyebrows (zero alloc)
        stroke.color = withAlpha(darken(hair, 0.90f), alphaInt)
        stroke.strokeWidth = (if (isFeminineStyle) 1.95f else 2.85f) * s
        for (eyeIdx in 0 until eyeCount) {
            val isRight = isSide || eyeIdx == 1
            val ex = when {
                isSide -> 9.2f * s
                eyeIdx == 0 -> -7.7f * s + faceShiftX * 0.54f
                else -> 7.7f * s + faceShiftX * 0.54f
            }
            val scaleX = if (isRight) profile.rightEyeScaleX else profile.leftEyeScaleX
            val isLeft = !isRight && !isSide
            val lift = (if (isLeft) face.leftBrowLift else face.rightBrowLift) * 3.1f * s
            val tiltDeg = if (isLeft) face.leftBrowTiltDeg else face.rightBrowTiltDeg
            val tiltRad = tiltDeg * (Math.PI.toFloat() / 180f)
            val halfW = 5.1f * s * scaleX
            val tiltDy = kotlin.math.sin(tiltRad) * halfW
            val baseY = -9.2f * s - lift
            val outerY = baseY - tiltDy + 0.5f * s
            val innerY = baseY + tiltDy
            val archControlY = (outerY + innerY) * 0.5f - (1.85f + (if (isLeft) face.leftBrowLift else face.rightBrowLift).coerceAtLeast(0f) * 1.4f) * s

            val browPath = scratch.path
            browPath.reset()
            if (isLeft) {
                browPath.moveTo(ex - halfW, outerY)
                browPath.quadTo(ex, archControlY, ex + halfW * 0.92f, innerY)
            } else {
                browPath.moveTo(ex - halfW * 0.92f, innerY)
                browPath.quadTo(ex, archControlY, ex + halfW, outerY)
            }
            canvas.drawPath(browPath, stroke)
        }

        // 2. Pixel-Perfect Expressive Almond Cartoon Eyes with Dual Catchlights & Clean Lashes (zero alloc)
        for (eyeIdx in 0 until eyeCount) {
            val isRight = isSide || eyeIdx == 1
            val ex = when {
                isSide -> 9.2f * s
                eyeIdx == 0 -> -7.7f * s + faceShiftX * 0.54f
                else -> 7.7f * s + faceShiftX * 0.54f
            }
            val scaleX = if (isRight) profile.rightEyeScaleX else profile.leftEyeScaleX
            val eyeHalfW = 4.85f * s * scaleX
            val eyeClosed = if (isRight) face.isBlinkingRight else face.isBlinkingLeft
            val lidClose = if (isRight) face.rightEyelidClose else face.leftEyelidClose
            val eyeOpen = (if (isRight) face.rightEyeOpenness else face.leftEyeOpenness).coerceIn(0.22f, 1.38f)

            if (eyeClosed && face.happyEyeArc >= 0.45f) {
                stroke.color = withAlpha(0xFF1A1512.toInt(), alphaInt)
                stroke.strokeWidth = 2.3f * s
                scratch.rect.set(ex - eyeHalfW, -5.0f * s, ex + eyeHalfW, 1.4f * s)
                canvas.drawArc(scratch.rect, 195f, 150f, false, stroke)
            } else if (eyeClosed) {
                stroke.color = withAlpha(0xFF1A1512.toInt(), alphaInt)
                stroke.strokeWidth = 2.0f * s
                scratch.rect.set(ex - eyeHalfW, -4.1f * s, ex + eyeHalfW, 1.0f * s)
                canvas.drawArc(scratch.rect, 12f, 156f, false, stroke)
            } else {
                val topY = -5.4f * s * eyeOpen.coerceIn(0.65f, 1.32f)
                val botY = (1.9f - face.cheekSquint * 0.9f) * s
                scratch.rect.set(ex - eyeHalfW, topY, ex + eyeHalfW, botY)

                fill.color = withAlpha(0xFFFFFFFF.toInt(), alphaInt)
                canvas.drawOval(scratch.rect, fill)

                canvas.save()
                val eyeClip = scratch.path
                eyeClip.reset()
                eyeClip.addOval(scratch.rect, Path.Direction.CW)
                canvas.clipPath(eyeClip)

                val gazeOffsetX = faceShiftX * 0.08f + face.eyeLookX * 1.9f * s * scaleX
                val gazeOffsetY = face.eyeLookY * 1.35f * s
                val irisR = (3.05f * face.pupilScale.coerceIn(0.76f, 1.18f)) * s
                val cy = (topY + botY) * 0.5f + gazeOffsetY

                // Rich espresso/colored iris ring
                fill.color = withAlpha(eyeColor, alphaInt)
                scratch.rect2.set(ex + gazeOffsetX - irisR * scaleX, cy - irisR, ex + gazeOffsetX + irisR * scaleX, cy + irisR)
                canvas.drawOval(scratch.rect2, fill)
                // Deep velvety pupil
                fill.color = withAlpha(0xFF0A0A0D.toInt(), alphaInt)
                scratch.rect2.set(ex + gazeOffsetX - irisR * 0.58f * scaleX, cy - irisR * 0.58f, ex + gazeOffsetX + irisR * 0.58f * scaleX, cy + irisR * 0.58f)
                canvas.drawOval(scratch.rect2, fill)
                // Crisp primary white catchlight + delicate secondary glint
                fill.color = withAlpha(0xFFFFFFFF.toInt(), alphaInt)
                canvas.drawCircle(ex + gazeOffsetX + 1.0f * s * scaleX, cy - 1.15f * s, 0.98f * s, fill)
                canvas.drawCircle(ex + gazeOffsetX - 0.85f * s * scaleX, cy + 0.95f * s, 0.42f * s, fill)

                if (lidClose > 0.06f) {
                    val lidBottom = topY + (botY - topY) * (lidClose * 0.92f)
                    fill.color = withAlpha(darken(skin, 0.93f), alphaInt)
                    canvas.drawRect(ex - eyeHalfW * 1.15f, topY - 2f * s, ex + eyeHalfW * 1.15f, lidBottom, fill)
                    stroke.color = withAlpha(0xFF141210.toInt(), alphaInt)
                    stroke.strokeWidth = 1.6f * s
                    canvas.drawLine(ex - eyeHalfW, lidBottom, ex + eyeHalfW, lidBottom, stroke)
                }
                canvas.restore()

                // Crisp upper lash line + subtle lower rim
                stroke.color = withAlpha(0xFF14100E.toInt(), alphaInt)
                stroke.strokeWidth = (if (isFeminineStyle) 2.0f else 1.75f) * s
                scratch.rect2.set(ex - eyeHalfW, topY - 0.25f * s, ex + eyeHalfW, botY + 0.15f * s)
                canvas.drawArc(scratch.rect2, 190f, 160f, false, stroke)
                stroke.strokeWidth = 0.85f * s
                stroke.color = withAlpha(0xFF3E2B22.toInt(), (alphaInt * 0.65f).toInt())
                scratch.rect2.set(ex - eyeHalfW, topY, ex + eyeHalfW, botY)
                canvas.drawArc(scratch.rect2, 18f, 144f, false, stroke)

                if (isFeminineStyle) {
                    val outerSign = if (!isRight && !isSide) -1f else 1f
                    stroke.color = withAlpha(0xFF14100E.toInt(), alphaInt)
                    stroke.strokeWidth = 1.4f * s
                    canvas.drawLine(
                        ex + outerSign * eyeHalfW * 0.92f,
                        topY + (botY - topY) * 0.34f,
                        ex + outerSign * (eyeHalfW + 1.9f * s),
                        topY + (botY - topY) * 0.12f,
                        stroke
                    )
                }

                if (face.showTear && !tearsConfig.isActive) {
                    fill.color = withAlpha(0xD938BDF8.toInt(), alphaInt)
                    scratch.rect2.set(ex + 1.8f * s, botY - 0.5f * s, ex + 4.2f * s, botY + 3.8f * s)
                    canvas.drawOval(scratch.rect2, fill)
                }
            }
        }

        // 2b. Animated Tears FX anchored smoothly under eyes
        if (tearsConfig.isActive) {
            val tearAnchors = scratch.tearAnchorsBuf
            tearAnchors.clear()
            for (eyeIdx in 0 until eyeCount) {
                val isRight = isSide || eyeIdx == 1
                val ex = when {
                    isSide -> 9.2f * s
                    eyeIdx == 0 -> -7.7f * s + faceShiftX * 0.54f
                    else -> 7.7f * s + faceShiftX * 0.54f
                }
                val sideSign = if (isSide) 1f else if (!isRight) -1f else 1f
                tearAnchors.add(
                    ClipVisualFxEngine.TearEyeAnchor(
                        x = ex + sideSign * 0.8f * s,
                        y = 1.6f * s,
                        sideSign = sideSign
                    )
                )
            }
            ClipVisualFxEngine.drawTearsAtEyes(
                canvas = canvas,
                config = tearsConfig,
                eyeAnchors = tearAnchors,
                scale = s,
                globalFrame = globalFrame,
                fps = fps,
                alphaInt = alphaInt,
                seed = clipSeed
            )
        }

        // 3. Clean Subtle Sculpted Nose (zero alloc)
        if (!isSide) {
            val noseX = faceShiftX * 0.62f
            fill.color = withAlpha(darken(skin, 0.84f), (alphaInt * 0.65f).toInt())
            scratch.rect.set(noseX - 2.3f * s, 4.2f * s, noseX + 2.3f * s, 6.7f * s)
            canvas.drawOval(scratch.rect, fill)
            stroke.color = withAlpha(darken(skin, 0.58f), alphaInt)
            stroke.strokeWidth = 1.35f * s
            scratch.rect.set(noseX - 2.4f * s, 2.2f * s, noseX + 2.4f * s, 6.4f * s)
            canvas.drawArc(scratch.rect, 20f, 140f, false, stroke)
        }

        // 4. Dynamic Duchenne Cheek Warmth (zero alloc)
        val cheekAlpha = ((0x1A + (face.cheekSquint * 0x2C).toInt()) * alphaInt) / 255
        fill.color = Color.argb(cheekAlpha.coerceIn(0, 255), 225, 29, 72)
        val cheekLift = face.cheekSquint * 1.4f * s
        if (!isSide) {
            scratch.rect.set(-14f * s + faceShiftX * 0.35f, 3f * s - cheekLift, -6f * s + faceShiftX * 0.35f, 8.2f * s - cheekLift)
            canvas.drawOval(scratch.rect, fill)
            scratch.rect.set(6f * s + faceShiftX * 0.35f, 3f * s - cheekLift, 14f * s + faceShiftX * 0.35f, 8.2f * s - cheekLift)
            canvas.drawOval(scratch.rect, fill)
        } else {
            scratch.rect.set(5f * s, 3f * s - cheekLift, 11.5f * s, 8.2f * s - cheekLift)
            canvas.drawOval(scratch.rect, fill)
        }

        // 5. Fluid Organic Sculpted Lips & Mouth (zero alloc)
        val mouthX = if (isSide) faceShiftX * 0.92f else faceShiftX * 0.55f
        val mouthY = (if (hasDesiPagdiTilak) 13.0f else 12.2f) * s - face.cheekSquint * 0.7f * s
        val angleWidthScale = if (isSide) 0.58f else if (profile.orientation == CharacterOrientation.THREE_QUARTER_FRONT) 0.90f else 1f
        val halfW = (5.9f * face.mouthScaleX.coerceIn(0.68f, 1.35f) * angleWidthScale) * s
        val curveY = face.smileCurve * 4.2f * s
        val openAmount = face.mouthOpen.coerceIn(0f, 1f)

        if (face.showGrittedTeeth && openAmount > 0.10f) {
            val h = (2.1f + openAmount * 2.8f) * s * face.mouthScaleY.coerceIn(0.8f, 1.3f)
            fill.color = withAlpha(0xFF7F1D1D.toInt(), alphaInt)
            scratch.rect.set(mouthX - halfW, mouthY - h * 0.55f, mouthX + halfW, mouthY + h * 0.75f)
            canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, fill)
            fill.color = withAlpha(0xFFF8FAFC.toInt(), alphaInt)
            scratch.rect.set(mouthX - halfW * 0.84f, mouthY - h * 0.36f, mouthX + halfW * 0.84f, mouthY + h * 0.45f)
            canvas.drawRoundRect(scratch.rect, 1.4f * s, 1.4f * s, fill)
            stroke.color = withAlpha(0xFF641818.toInt(), alphaInt)
            stroke.strokeWidth = 1.2f * s
            canvas.drawLine(mouthX - halfW * 0.82f, mouthY + 0.1f * s, mouthX + halfW * 0.82f, mouthY + 0.1f * s, stroke)
        } else if (openAmount > 0.14f) {
            val openH = (2.2f + openAmount * 6.8f) * s * face.mouthScaleY.coerceIn(0.8f, 1.35f)
            val cornerY = mouthY - curveY * 0.42f
            val upperMidY = mouthY - openH * 0.36f + curveY * 0.12f
            val lowerMidY = mouthY + openH * 0.92f + curveY * 0.35f

            val mouthPath = scratch.path
            mouthPath.reset()
            mouthPath.moveTo(mouthX - halfW, cornerY)
            mouthPath.quadTo(mouthX, upperMidY, mouthX + halfW, cornerY)
            mouthPath.quadTo(mouthX, lowerMidY, mouthX - halfW, cornerY)
            mouthPath.close()
            fill.color = withAlpha(0xFF7F1D1D.toInt(), alphaInt)
            canvas.drawPath(mouthPath, fill)

            canvas.save()
            canvas.clipPath(mouthPath)
            fill.color = withAlpha(0xFFE11D48.toInt(), alphaInt)
            scratch.rect.set(mouthX - halfW * 0.62f, mouthY + openH * 0.25f, mouthX + halfW * 0.62f, mouthY + openH * 1.15f)
            canvas.drawOval(scratch.rect, fill)
            if (face.showTeeth) {
                fill.color = withAlpha(0xFFF8FAFC.toInt(), alphaInt)
                scratch.rect.set(mouthX - halfW * 0.78f, upperMidY - 0.5f * s, mouthX + halfW * 0.78f, upperMidY + 2.3f * s)
                canvas.drawRoundRect(scratch.rect, 1.4f * s, 1.4f * s, fill)
            }
            canvas.restore()

            stroke.color = withAlpha(0xFF7A3832.toInt(), alphaInt)
            stroke.strokeWidth = 1.5f * s
            canvas.drawPath(mouthPath, stroke)
        } else {
            fill.color = withAlpha(if (isFeminineStyle) 0xFFC04258.toInt() else 0xFFA25C4A.toInt(), (alphaInt * 0.78f).toInt())
            scratch.rect.set(mouthX - halfW * 0.76f, mouthY - 0.8f * s, mouthX + halfW * 0.76f, mouthY + 2.5f * s + curveY.coerceAtLeast(0f) * 0.25f)
            canvas.drawOval(scratch.rect, fill)
            stroke.color = withAlpha(0xFF6B2D26.toInt(), alphaInt)
            stroke.strokeWidth = 1.8f * s
            val cornerY = mouthY - curveY * 0.52f
            val midY = mouthY + curveY * 0.62f
            val lipPath = scratch.path
            lipPath.reset()
            lipPath.moveTo(mouthX - halfW, cornerY)
            lipPath.quadTo(mouthX, midY, mouthX + halfW, cornerY)
            canvas.drawPath(lipPath, stroke)
        }

        // 6. Iconic Curled Desi Handlebar Mustache (zero alloc)
        if (hasDesiPagdiTilak) {
            val stacheY = mouthY - 3.6f * s - openAmount * 1.2f * s
            val stacheW = 11.5f * s * angleWidthScale
            val stachePath = scratch.path
            stachePath.reset()
            stachePath.moveTo(mouthX, stacheY - 2.1f * s)
            stachePath.cubicTo(
                mouthX + stacheW * 0.36f, stacheY - 3.0f * s,
                mouthX + stacheW * 0.82f, stacheY + 0.6f * s,
                mouthX + stacheW, stacheY - 1.8f * s
            )
            stachePath.cubicTo(
                mouthX + stacheW * 1.08f, stacheY + 1.8f * s,
                mouthX + stacheW * 0.45f, stacheY + 3.2f * s,
                mouthX, stacheY + 1.0f * s
            )
            stachePath.cubicTo(
                mouthX - stacheW * 0.45f, stacheY + 3.2f * s,
                mouthX - stacheW * 1.08f, stacheY + 1.8f * s,
                mouthX - stacheW, stacheY - 1.8f * s
            )
            stachePath.cubicTo(
                mouthX - stacheW * 0.82f, stacheY + 0.6f * s,
                mouthX - stacheW * 0.36f, stacheY - 3.0f * s,
                mouthX, stacheY - 2.1f * s
            )
            stachePath.close()
            fill.color = withAlpha(hair, alphaInt)
            canvas.drawPath(stachePath, fill)
            stroke.color = withAlpha(darken(hair, 0.62f), alphaInt)
            stroke.strokeWidth = 0.9f * s
            canvas.drawPath(stachePath, stroke)
        }
    }

    private fun drawHumanHair(
        canvas: Canvas,
        hairStyle: HumanHairStyle,
        profile: CharacterAngleProfile,
        headW: Float,
        s: Float,
        hairColor: Int,
        outline: Paint,
        alphaInt: Int,
        clothPhysics: ClothPhysicsConfig = ClothPhysicsConfig(),
        effWind: Float = 0f,
        motionVx: Float = 0f,
        timeSec: Float = 0f,
        clipSeed: Int = 0
    ) {
        if (hairStyle == HumanHairStyle.NONE) return
        val scratch = scratchLocal.get()!!
        val isBack = profile.showsBackHairFull
        val isSide = profile.orientation == CharacterOrientation.SIDE
        val fill = scratch.fill
        fill.color = withAlpha(hairColor, alphaInt)
        val highlight = scratch.stroke
        highlight.strokeWidth = 2.2f * s
        highlight.color = withAlpha(lighten(hairColor, 1.38f), (alphaInt * 0.55f).toInt())

        val p = scratch.path
        if (isBack) {
            val is3QBack = profile.orientation == CharacterOrientation.THREE_QUARTER_BACK
            p.reset()
            p.moveTo(-headW - 2f * s, -4f * s)
            p.cubicTo(-headW - 3f * s, -27f * s, headW + 3f * s, -27f * s, headW + 2f * s, -4f * s)
            if (is3QBack) {
                p.cubicTo(headW * 0.85f, 11f * s, headW * 0.25f, 16f * s, -headW * 0.35f, 15f * s)
                p.quadTo(-headW * 0.92f, 14f * s, -headW - 2f * s, -4f * s)
            } else {
                p.cubicTo(headW + 1f * s, 12f * s, headW * 0.65f, 17f * s, 0f, 15f * s)
                p.cubicTo(-headW * 0.65f, 17f * s, -headW - 1f * s, 12f * s, -headW - 2f * s, -4f * s)
            }
            p.close()
            canvas.drawPath(p, fill)
            canvas.drawPath(p, outline)
            scratch.rect.set(-headW * 0.62f, -21f * s, headW * 0.62f, -9f * s)
            canvas.drawArc(scratch.rect, 200f, 140f, false, highlight)
            if (hairStyle == HumanHairStyle.TRADITIONAL_BUN) {
                val bunX = if (is3QBack) -headW * 0.35f else 0f
                canvas.drawCircle(bunX, -4f * s, 11f * s, fill)
                canvas.drawCircle(bunX, -4f * s, 11f * s, outline)
            } else if (hairStyle == HumanHairStyle.WAVY_LONG) {
                if (clothPhysics.enabled && clothPhysics.flowMultiplier > 0.01f) {
                    VerletCloth2DEngine.drawVerletRibbon(
                        canvas = canvas,
                        anchorX = -headW * 0.36f,
                        anchorY = 6f * s,
                        nodeCount = 6,
                        segmentLen = 8.4f * s,
                        startHalfW = headW * 0.72f,
                        endHalfW = headW * 0.42f,
                        fillColor = hairColor,
                        shadowColor = darken(hairColor, 0.72f),
                        outlineColor = outline.color,
                        outlineWidth = outline.strokeWidth,
                        alphaInt = alphaInt,
                        timeSec = timeSec,
                        windStrength = effWind,
                        gravity = clothPhysics.gravity,
                        stiffness = clothPhysics.stiffness,
                        flowMultiplier = clothPhysics.flowMultiplier,
                        motionVx = motionVx,
                        seed = clipSeed + 19
                    )
                    VerletCloth2DEngine.drawVerletRibbon(
                        canvas = canvas,
                        anchorX = headW * 0.36f,
                        anchorY = 6f * s,
                        nodeCount = 6,
                        segmentLen = 8.4f * s,
                        startHalfW = headW * 0.72f,
                        endHalfW = headW * 0.42f,
                        fillColor = hairColor,
                        shadowColor = darken(hairColor, 0.72f),
                        outlineColor = outline.color,
                        outlineWidth = outline.strokeWidth,
                        alphaInt = alphaInt,
                        timeSec = timeSec,
                        windStrength = effWind * 1.06f,
                        gravity = clothPhysics.gravity,
                        stiffness = clothPhysics.stiffness,
                        flowMultiplier = clothPhysics.flowMultiplier,
                        motionVx = motionVx,
                        seed = clipSeed + 37
                    )
                } else {
                    p.reset()
                    p.moveTo(-headW - 1f * s, 4f * s)
                    p.quadTo(-headW - 4f * s, 28f * s, -headW * 0.65f, 42f * s)
                    p.quadTo(0f, 47f * s, headW * 0.65f, 42f * s)
                    p.quadTo(headW + 4f * s, 28f * s, headW + 1f * s, 4f * s)
                    p.close()
                    canvas.drawPath(p, fill)
                    canvas.drawPath(p, outline)
                }
            }
            return
        }

        when (hairStyle) {
            HumanHairStyle.SHORT_FADE -> {
                if (isSide) {
                    p.reset()
                    p.moveTo(-headW - 1f * s, 8f * s)
                    p.cubicTo(-headW - 3f * s, -26f * s, headW * 0.85f, -28f * s, headW * 0.90f, -8f * s)
                    p.quadTo(2f * s, -14f * s, -4f * s, -3f * s)
                    p.lineTo(-6f * s, 8f * s)
                    p.quadTo(-headW * 0.65f, 11f * s, -headW - 1f * s, 8f * s)
                    p.close()
                    canvas.drawPath(p, fill)
                    scratch.rect.set(-12f * s, -20f * s, 8f * s, -8f * s)
                    canvas.drawArc(scratch.rect, 200f, 140f, false, highlight)
                } else {
                    scratch.rect.set(-headW - 1.5f * s, -25f * s, headW + 1.5f * s, 2f * s)
                    canvas.drawArc(scratch.rect, 185f, 170f, true, fill)
                    scratch.rect.set(-12f * s, -20f * s, 12f * s, -8f * s)
                    canvas.drawArc(scratch.rect, 200f, 140f, false, highlight)
                }
            }
            HumanHairStyle.SIDE_PART -> {
                p.reset()
                p.moveTo(-headW - 1f * s, if (isSide) 7f * s else -4f * s)
                p.cubicTo(-headW - 3f * s, -27f * s, headW + 2f * s, -28f * s, headW * (if (isSide) 0.94f else 1.05f), -6f * s)
                p.quadTo(6f * s, -15f * s, -6f * s, -10f * s)
                p.quadTo(-15f * s, -6f * s, -headW - 1f * s, if (isSide) 7f * s else -4f * s)
                p.close()
                canvas.drawPath(p, fill)
                scratch.rect.set(-13f * s, -21f * s, 11f * s, -9f * s)
                canvas.drawArc(scratch.rect, 195f, 145f, false, highlight)
            }
            HumanHairStyle.WAVY_LONG -> {
                scratch.rect.set(-headW - 3f * s, -26f * s, headW + 2.5f * s, 4f * s)
                canvas.drawArc(scratch.rect, 180f, 180f, true, fill)
                scratch.rect.set(-headW - 4f * s, -14f * s, -headW + 8f * s, 24f * s)
                canvas.drawOval(scratch.rect, fill)
                if (!isSide) {
                    scratch.rect.set(headW - 7f * s, -14f * s, headW + 4f * s, 22f * s)
                    canvas.drawOval(scratch.rect, fill)
                }
            }
            HumanHairStyle.TRADITIONAL_BUN -> {
                val bunX = if (isSide) -headW * 0.85f else 0f
                val bunY = if (isSide) -16f * s else -26f * s
                canvas.drawCircle(bunX, bunY, 10.5f * s, fill)
                scratch.rect.set(-headW - 1.5f * s, -24f * s, headW + 1.2f * s, 2f * s)
                canvas.drawArc(scratch.rect, 182f, 176f, true, fill)
            }
            HumanHairStyle.CURLY_AFRO -> {
                for (i in -3..3) {
                    val cx = i * 6.5f * s - (if (isSide) 2f * s else 0f)
                    val cy = -18f * s + abs(i) * 2.2f * s
                    canvas.drawCircle(cx, cy, 9.5f * s, fill)
                }
            }
            HumanHairStyle.SPIKY -> {
                p.reset()
                p.moveTo(-headW, -6f * s)
                p.lineTo(-headW - 4f * s, -20f * s)
                p.lineTo(-10f * s, -17f * s)
                p.lineTo(-5f * s, -30f * s)
                p.lineTo(4f * s, -19f * s)
                p.lineTo(13f * s, -28f * s)
                p.lineTo(headW + 2f * s, -14f * s)
                p.lineTo(headW, -5f * s)
                p.quadTo(0f, -14f * s, -headW, -6f * s)
                p.close()
                canvas.drawPath(p, fill)
            }
            HumanHairStyle.NONE -> Unit
        }
    }

    private fun drawAnatomicalArm(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        upperDeg: Float,
        forearmDeg: Float,
        handDeg: Float = 0f,
        s: Float,
        upperColor: Int,
        forearmColor: Int,
        cuffColor: Int?,
        skin: Int,
        outline: Paint,
        interiorOutline: Paint,
        alphaInt: Int,
        mirrorThumb: Boolean,
        handPose: HandPoseType,
        propType: CharacterPropType = CharacterPropType.NONE,
        customPropBitmap: Bitmap? = null,
        propScale: Float = 1.0f,
        propSwayDeg: Float = 0f,
        propSwayOffsetX: Float = 0f,
        propSwayOffsetY: Float = 0f,
        limbScaleX: Float = 1f,
        limbScaleY: Float = 1f,
        isNearSideInProfile: Boolean = false,
        sleevesBlendWithTorso: Boolean = true,
        socketProps: List<BoneSocketAttachment> = emptyList(),
        handSocket: PropAttachmentPoint = PropAttachmentPoint.RIGHT_HAND,
        orientation: CharacterOrientation = CharacterOrientation.FRONT
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val isContinuousSleeve = upperColor == forearmColor

        canvas.save()
        canvas.translate(ox, oy)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(upperDeg)

        // Tapered Organic Upper Arm / Sleeve Path (reused scratch.path — zero alloc)
        val upperLen = 28f * s
        val topW = 6.2f * s
        val elbowW = 4.7f * s
        val upperPath = scratch.path
        upperPath.reset()
        upperPath.moveTo(-topW, 2f * s)
        upperPath.quadTo(0f, -6.0f * s, topW, 2f * s)
        upperPath.cubicTo(topW * 1.05f, upperLen * 0.42f, elbowW * 1.08f, upperLen * 0.78f, elbowW, upperLen)
        upperPath.quadTo(0f, upperLen + 3.8f * s, -elbowW, upperLen)
        upperPath.cubicTo(-elbowW * 1.08f, upperLen * 0.78f, -topW * 1.05f, upperLen * 0.42f, -topW, 2f * s)
        upperPath.close()

        // Seamless rounded shoulder deltoid cap + elbow joint cap so upper arm blends cleanly into torso & forearm
        val capR = topW * 1.04f
        fill.color = withAlpha(upperColor, alphaInt)
        canvas.drawCircle(0f, 0.5f * s, capR, fill)
        canvas.drawCircle(0f, upperLen - 2.2f * s, elbowW * 1.06f, fill)
        canvas.drawPath(upperPath, fill)

        canvas.save()
        canvas.clipPath(upperPath)
        fill.color = withAlpha(darken(upperColor, 0.80f), alphaInt)
        canvas.drawRect(topW * 0.24f, -6f * s, topW + 4f * s, upperLen + 6f * s, fill)
        fill.color = withAlpha(lighten(upperColor, 1.18f), (alphaInt * 0.42f).toInt())
        canvas.drawRect(-topW - 2f * s, -4f * s, -topW * 0.42f, upperLen + 4f * s, fill)
        canvas.restore()

        // Stroke ONLY outer silhouette edges (NO closed box seam across chest/shoulder or horizontal cut across elbow!)
        val upperStroke = scratch.path2
        upperStroke.reset()
        // Outer shoulder top cap arc (leaves chest-facing inner armpit edge open when sleeved near-side arm overlaps torso)
        scratch.rect.set(-capR, 0.5f * s - capR, capR, 0.5f * s + capR)
        if (isNearSideInProfile && sleevesBlendWithTorso) {
            // Soft outer-top deltoid silhouette only (blends smoothly into kurta shoulder instead of boxy rectangle)
            canvas.drawArc(scratch.rect, 212f, 112f, false, outline)
        } else {
            canvas.drawArc(scratch.rect, 200f, 140f, false, outline)
        }
        // Left & right outer sleeve edges only (open at elbow joint!)
        upperStroke.moveTo(-topW, 2.2f * s)
        upperStroke.cubicTo(-topW * 1.05f, upperLen * 0.42f, -elbowW * 1.08f, upperLen * 0.78f, -elbowW, upperLen - 1.5f * s)
        upperStroke.moveTo(topW, 2.2f * s)
        upperStroke.cubicTo(topW * 1.05f, upperLen * 0.42f, elbowW * 1.08f, upperLen * 0.78f, elbowW, upperLen - 1.5f * s)
        canvas.drawPath(upperStroke, outline)

        // Elbow pivot -> Rounded Joint Cap + Tapered Organic Forearm (seamless continuous cloth or short-sleeve hem)
        canvas.translate(0f, upperLen - 2.5f * s)
        canvas.rotate(forearmDeg)
        val foreLen = 24f * s
        val foreTopW = 4.7f * s
        val wristW = 3.2f * s
        val forePath = scratch.path
        forePath.reset()
        forePath.moveTo(-foreTopW, 1f * s)
        forePath.quadTo(0f, -3.8f * s, foreTopW, 1f * s)
        forePath.cubicTo(foreTopW * 1.05f, foreLen * 0.35f, wristW * 1.15f, foreLen * 0.75f, wristW, foreLen)
        forePath.quadTo(0f, foreLen + 2.5f * s, -wristW, foreLen)
        forePath.cubicTo(-wristW * 1.15f, foreLen * 0.75f, -foreTopW * 1.05f, foreLen * 0.35f, -foreTopW, 1f * s)
        forePath.close()

        fill.color = withAlpha(forearmColor, alphaInt)
        canvas.drawCircle(0f, 0.2f * s, foreTopW * 1.04f, fill)
        canvas.drawPath(forePath, fill)

        canvas.save()
        canvas.clipPath(forePath)
        fill.color = withAlpha(darken(forearmColor, 0.83f), alphaInt)
        canvas.drawRect(foreTopW * 0.24f, -4f * s, foreTopW + 3f * s, foreLen + 4f * s, fill)
        fill.color = withAlpha(lighten(forearmColor, 1.14f), (alphaInt * 0.40f).toInt())
        canvas.drawRect(-foreTopW - 2f * s, -3f * s, -foreTopW * 0.38f, foreLen + 3f * s, fill)
        if (cuffColor != null) {
            fill.color = withAlpha(cuffColor, alphaInt)
            canvas.drawRect(-wristW * 1.4f, foreLen - 4.2f * s, wristW * 1.4f, foreLen + 2f * s, fill)
        }
        canvas.restore()

        // Stroke ONLY outer left/right forearm silhouette + wrist hem (ZERO black ring cutting across continuous elbow!)
        val foreStroke = scratch.path2
        foreStroke.reset()
        foreStroke.moveTo(-foreTopW, 0.5f * s)
        foreStroke.cubicTo(-foreTopW * 1.05f, foreLen * 0.35f, -wristW * 1.15f, foreLen * 0.75f, -wristW, foreLen)
        foreStroke.quadTo(0f, foreLen + 2.4f * s, wristW, foreLen)
        foreStroke.cubicTo(wristW * 1.15f, foreLen * 0.75f, foreTopW * 1.05f, foreLen * 0.35f, foreTopW, 0.5f * s)
        canvas.drawPath(foreStroke, outline)

        if (!isContinuousSleeve) {
            // Short-sleeve cuff line where sleeve meets bare forearm skin
            val sleeveHem = scratch.path3
            sleeveHem.reset()
            sleeveHem.moveTo(-foreTopW * 0.95f, 0.8f * s)
            sleeveHem.quadTo(0f, 2.8f * s, foreTopW * 0.95f, 0.8f * s)
            canvas.drawPath(sleeveHem, interiorOutline)
        } else if (abs(forearmDeg) > 15f) {
            // Delicate cloth bend crease at inner elbow only when arm bends noticeably
            val creaseSide = if (forearmDeg < 0f) 1f else -1f
            val crease = scratch.path3
            crease.reset()
            crease.moveTo(creaseSide * foreTopW * 0.12f, 0.4f * s)
            crease.quadTo(creaseSide * foreTopW * 0.52f, 1.5f * s, creaseSide * foreTopW * 0.82f, 0.3f * s)
            canvas.drawPath(crease, interiorOutline)
        }

        // Articulated Sculpted Human Hand honoring HandPoseType (OPEN / FIST / POINT / PROP_GRIP)
        canvas.translate(0f, foreLen + 1.4f * s)
        if (handDeg != 0f) {
            canvas.rotate(handDeg)
        }
        val handProps = if (socketProps.isNotEmpty()) {
            socketProps
        } else if (propType != CharacterPropType.NONE) {
            listOf(BoneSocketAttachment(id = "arm_legacy", socket = handSocket, propType = propType, scale = propScale))
        } else {
            emptyList()
        }
        if (handProps.isNotEmpty()) {
            canvas.save()
            canvas.translate(0f, 3f * s)
            PropAndModularChartRenderer.drawSocketAttachments(
                canvas = canvas,
                attachments = handProps,
                socket = handSocket,
                behindPass = true,
                s = s,
                swayDeg = propSwayDeg,
                alphaInt = alphaInt,
                swayOffsetX = propSwayOffsetX,
                swayOffsetY = propSwayOffsetY,
                fallbackBitmap = customPropBitmap,
                orientation = orientation
            )
            canvas.restore()
        }
        drawArticulatedHand(canvas, handPose, mirrorThumb, s, skin, outline, alphaInt)

        if (handProps.isNotEmpty()) {
            canvas.save()
            canvas.translate(0f, 3f * s)
            PropAndModularChartRenderer.drawSocketAttachments(
                canvas = canvas,
                attachments = handProps,
                socket = handSocket,
                behindPass = false,
                s = s,
                swayDeg = propSwayDeg,
                alphaInt = alphaInt,
                swayOffsetX = propSwayOffsetX,
                swayOffsetY = propSwayOffsetY,
                fallbackBitmap = customPropBitmap,
                orientation = orientation
            )
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawArticulatedHand(
        canvas: Canvas,
        handPose: HandPoseType,
        mirrorThumb: Boolean,
        s: Float,
        skin: Int,
        outline: Paint,
        alphaInt: Int
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val thumbSign = if (mirrorThumb) 1f else -1f
        val shadowSkin = withAlpha(darken(skin, 0.84f), alphaInt)
        val mainSkin = withAlpha(skin, alphaInt)

        when (handPose) {
            HandPoseType.FIST -> {
                scratch.rect.set(-4.6f * s, -2.0f * s, 4.6f * s, 5.8f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, fill)
                fill.color = shadowSkin
                scratch.rect2.set(-3.8f * s, 2.2f * s, 3.8f * s, 5.4f * s)
                canvas.drawRoundRect(scratch.rect2, 1.8f * s, 1.8f * s, fill)
                canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, outline)
                scratch.rect.set(thumbSign * 1.2f * s - 2.6f * s, 0.4f * s, thumbSign * 1.2f * s + 2.6f * s, 3.8f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 1.6f * s, 1.6f * s, fill)
                canvas.drawRoundRect(scratch.rect, 1.6f * s, 1.6f * s, outline)
            }
            HandPoseType.POINT -> {
                scratch.rect.set(-4.4f * s, -2.2f * s, 4.4f * s, 5.2f * s)
                fill.color = mainSkin
                canvas.drawOval(scratch.rect, fill)
                canvas.drawOval(scratch.rect, outline)
                val fingerX = thumbSign * 1.6f * s
                scratch.rect.set(fingerX - 1.65f * s, 3.2f * s, fingerX + 1.65f * s, 11.4f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 1.6f * s, 1.6f * s, fill)
                canvas.drawRoundRect(scratch.rect, 1.6f * s, 1.6f * s, outline)
                scratch.rect.set(thumbSign * 3.0f * s - 1.8f * s, -0.5f * s, thumbSign * 3.0f * s + 1.8f * s, 4.0f * s)
                canvas.drawOval(scratch.rect, fill)
                canvas.drawOval(scratch.rect, outline)
            }
            HandPoseType.PROP_GRIP -> {
                scratch.rect.set(-4.8f * s, -2.2f * s, 4.8f * s, 6.4f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 3.0f * s, 3.0f * s, fill)
                fill.color = shadowSkin
                scratch.rect2.set(-3.4f * s, 0.6f * s, 3.4f * s, 5.2f * s)
                canvas.drawRoundRect(scratch.rect2, 2.0f * s, 2.0f * s, fill)
                canvas.drawRoundRect(scratch.rect, 3.0f * s, 3.0f * s, outline)
                scratch.rect.set(thumbSign * 2.2f * s - 2.3f * s, -0.6f * s, thumbSign * 2.2f * s + 2.3f * s, 3.6f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 1.8f * s, 1.8f * s, fill)
                canvas.drawRoundRect(scratch.rect, 1.8f * s, 1.8f * s, outline)
            }
            HandPoseType.OPEN -> {
                val fineOutline = scratch.fineOutline
                fineOutline.color = outline.color
                fineOutline.strokeWidth = (outline.strokeWidth * 0.78f).coerceAtLeast(1.0f * s)
                val palmPath = scratch.path
                palmPath.reset()
                palmPath.moveTo(-3.4f * s, -1.6f * s)
                palmPath.lineTo(3.4f * s, -1.6f * s)
                palmPath.cubicTo(4.6f * s, 0.8f * s, 4.4f * s, 4.6f * s, 3.3f * s, 6.0f * s)
                palmPath.lineTo(-3.3f * s, 6.0f * s)
                palmPath.cubicTo(-4.4f * s, 4.6f * s, -4.6f * s, 0.8f * s, -3.4f * s, -1.6f * s)
                palmPath.close()

                // 4 articulated fingers (Index, Middle, Ring, Pinky) — zero alloc
                fill.color = mainSkin
                for (fi in 0 until 4) {
                    val fx = when (fi) {
                        0 -> thumbSign * 2.35f
                        1 -> thumbSign * 0.75f
                        2 -> -thumbSign * 0.85f
                        else -> -thumbSign * 2.35f
                    }
                    val fyEnd = when (fi) {
                        0 -> 10.6f
                        1 -> 11.7f
                        2 -> 10.9f
                        else -> 9.2f
                    }
                    val fw = when (fi) {
                        0 -> 1.15f
                        1 -> 1.18f
                        2 -> 1.12f
                        else -> 1.02f
                    }
                    scratch.rect.set((fx - fw) * s, 4.2f * s, (fx + fw) * s, fyEnd * s)
                    canvas.drawRoundRect(scratch.rect, fw * s, fw * s, fill)
                    canvas.drawRoundRect(scratch.rect, fw * s, fw * s, fineOutline)
                }
                fill.color = mainSkin
                canvas.drawPath(palmPath, fill)
                fill.color = shadowSkin
                scratch.rect.set(-3.8f * s, -1.0f * s, 3.8f * s, 5.8f * s)
                canvas.drawArc(scratch.rect, -20f, 130f, false, fill)
                canvas.drawPath(palmPath, fineOutline)

                canvas.save()
                canvas.translate(thumbSign * 3.4f * s, 1.6f * s)
                canvas.rotate(thumbSign * -28f)
                scratch.rect.set(-1.35f * s, -1.0f * s, 1.35f * s, 5.6f * s)
                fill.color = mainSkin
                canvas.drawRoundRect(scratch.rect, 1.3f * s, 1.3f * s, fill)
                canvas.drawRoundRect(scratch.rect, 1.3f * s, 1.3f * s, fineOutline)
                canvas.restore()
            }
        }
    }

    private fun drawAnatomicalLeg(
        canvas: Canvas,
        ox: Float,
        oy: Float,
        thighDeg: Float,
        kneeDeg: Float,
        s: Float,
        pantColor: Int,
        shoeColor: Int,
        skin: Int,
        costumeStyle: HumanCostumeStyle,
        shoeView: ShoeAngleView,
        outline: Paint,
        interiorOutline: Paint,
        alphaInt: Int,
        limbScaleX: Float = 1f,
        limbScaleY: Float = 1f,
        thighScaleY: Float = 1f,
        shinScaleY: Float = 1f
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val isDhotiStyle = costumeStyle == HumanCostumeStyle.DESI_KURTA_DHOTI ||
            costumeStyle == HumanCostumeStyle.VILLAGE_DHOTI
        val effThighSY = thighScaleY.coerceIn(0.34f, 1.15f)
        val effShinSY = shinScaleY.coerceIn(0.40f, 1.15f)
        canvas.save()
        canvas.translate(ox, oy)
        if (limbScaleX != 1f || limbScaleY != 1f) {
            canvas.scale(limbScaleX, limbScaleY)
        }
        canvas.rotate(thighDeg)

        // Seamless Organic Thigh Path + Rounded Hip & Knee Cloth Caps (zero alloc)
        val thighLen = 32f * s * effThighSY
        val hipW = (if (isDhotiStyle) 9.8f else 7.6f) * s
        val kneeW = (if (isDhotiStyle) 6.6f else 5.6f) * s
        val thighPath = scratch.path
        thighPath.reset()
        thighPath.moveTo(-hipW, 2f * s)
        thighPath.quadTo(0f, -5.2f * s, hipW, 2f * s)
        thighPath.cubicTo(hipW * 1.08f, thighLen * 0.45f, kneeW * 1.10f, thighLen * 0.80f, kneeW, thighLen)
        thighPath.quadTo(0f, thighLen + 3.8f * s, -kneeW, thighLen)
        thighPath.cubicTo(-kneeW * 1.10f, thighLen * 0.80f, -hipW * 1.08f, thighLen * 0.45f, -hipW, 2f * s)
        thighPath.close()

        fill.color = withAlpha(pantColor, alphaInt)
        canvas.drawCircle(0f, 1.0f * s, hipW * 1.02f, fill)
        canvas.drawCircle(0f, thighLen - 2.2f * s, kneeW * 1.08f, fill)
        canvas.drawPath(thighPath, fill)

        canvas.save()
        canvas.clipPath(thighPath)
        fill.color = withAlpha(darken(pantColor, if (isDhotiStyle) 0.90f else 0.82f), alphaInt)
        canvas.drawRect(hipW * 0.28f, -6f * s, hipW + 4f * s, thighLen + 5f * s, fill)
        if (isDhotiStyle) {
            val pleatPaint = scratch.stroke
            pleatPaint.strokeWidth = 1.2f * s
            pleatPaint.color = withAlpha(darken(pantColor, 0.82f), alphaInt)
            val pleat = scratch.path2
            pleat.reset()
            pleat.moveTo(-hipW * 0.55f, 4f * s)
            pleat.quadTo(0f, thighLen * 0.55f, kneeW * 0.65f, thighLen * 0.92f)
            canvas.drawPath(pleat, pleatPaint)
        } else {
            fill.color = withAlpha(lighten(pantColor, 1.14f), (alphaInt * 0.35f).toInt())
            canvas.drawRect(-hipW - 2f * s, -4f * s, -hipW * 0.40f, thighLen + 4f * s, fill)
        }
        canvas.restore()

        // Stroke ONLY the outer left & right trouser edges of thigh (ZERO horizontal black ring across hip or knee!)
        val thighStroke = scratch.path2
        thighStroke.reset()
        thighStroke.moveTo(-hipW, 2f * s)
        thighStroke.cubicTo(-hipW * 1.08f, thighLen * 0.45f, -kneeW * 1.10f, thighLen * 0.80f, -kneeW, thighLen - 1.5f * s)
        thighStroke.moveTo(hipW, 2f * s)
        thighStroke.cubicTo(hipW * 1.08f, thighLen * 0.45f, kneeW * 1.10f, thighLen * 0.80f, kneeW, thighLen - 1.5f * s)
        canvas.drawPath(thighStroke, outline)

        // Knee pivot -> Seamless Continuous Cloth Calf (exact matching pantColor, zero robot-pipe seam!)
        canvas.translate(0f, thighLen - 2.5f * s)
        canvas.rotate(kneeDeg)
        val calfLen = 31f * s * effShinSY
        val calfTopW = (if (isDhotiStyle) 6.7f else 5.6f) * s
        val ankleW = (if (isDhotiStyle) 4.4f else 4.1f) * s
        val calfClothBottom = if (isDhotiStyle) calfLen - 4.5f * s else calfLen
        val calfBaseColor = pantColor
        val calfPath = scratch.path
        calfPath.reset()
        calfPath.moveTo(-calfTopW, 0.8f * s)
        calfPath.quadTo(0f, -3.6f * s, calfTopW, 0.8f * s)
        calfPath.cubicTo(calfTopW * 1.10f, calfClothBottom * 0.35f, ankleW * 1.16f, calfClothBottom * 0.78f, ankleW, calfClothBottom)
        calfPath.quadTo(0f, calfClothBottom + 2.4f * s, -ankleW, calfClothBottom)
        calfPath.cubicTo(-ankleW * 1.12f, calfClothBottom * 0.78f, -calfTopW * 1.06f, calfClothBottom * 0.35f, -calfTopW, 0.8f * s)
        calfPath.close()

        fill.color = withAlpha(calfBaseColor, alphaInt)
        canvas.drawCircle(0f, 0.2f * s, calfTopW * 1.04f, fill)
        canvas.drawPath(calfPath, fill)

        canvas.save()
        canvas.clipPath(calfPath)
        fill.color = withAlpha(darken(calfBaseColor, if (isDhotiStyle) 0.90f else 0.82f), alphaInt)
        canvas.drawRect(calfTopW * 0.26f, -4f * s, calfTopW + 3f * s, calfClothBottom + 4f * s, fill)
        canvas.restore()

        // Stroke ONLY outer left & right calf edges + bottom trouser cuff hem (ZERO black line across the knee!)
        val calfStroke = scratch.path2
        calfStroke.reset()
        calfStroke.moveTo(-calfTopW, 0.2f * s)
        calfStroke.cubicTo(-calfTopW * 1.06f, calfClothBottom * 0.35f, -ankleW * 1.12f, calfClothBottom * 0.78f, -ankleW, calfClothBottom)
        calfStroke.quadTo(0f, calfClothBottom + 2.2f * s, ankleW, calfClothBottom)
        calfStroke.cubicTo(ankleW * 1.16f, calfClothBottom * 0.78f, calfTopW * 1.10f, calfClothBottom * 0.35f, calfTopW, 0.2f * s)
        canvas.drawPath(calfStroke, outline)

        // Delicate interior cloth fold crease ONLY when knee bends noticeably (> 14°)
        if (abs(kneeDeg) > 14f) {
            val bendSide = if (kneeDeg > 0f) -1f else 1f
            val kneeCrease = scratch.path3
            kneeCrease.reset()
            kneeCrease.moveTo(bendSide * calfTopW * 0.14f, 0.5f * s)
            kneeCrease.quadTo(bendSide * calfTopW * 0.55f, 1.8f * s, bendSide * calfTopW * 0.85f, 0.2f * s)
            canvas.drawPath(kneeCrease, interiorOutline)
        }

        // 5-Angle Directional Footwear: keep planted foot flat along the ground plane!
        val shoeTop = calfLen - 2f * s
        val stanceFlatness = (1f - (abs(kneeDeg) / 28f)).coerceIn(0f, 1f)
        val footGroundCounterRot = (-(thighDeg + kneeDeg) * stanceFlatness * 0.85f).coerceIn(-28f, 28f)
        canvas.save()
        canvas.translate(0f, shoeTop)
        canvas.rotate(footGroundCounterRot)
        canvas.translate(0f, -shoeTop)

        if (isDhotiStyle) {
            drawChappalFootwear(canvas, ankleW, calfClothBottom, shoeTop, shoeView, s, skin, outline, alphaInt)
        } else {
            val shoePath = scratch.path
            when (shoeView) {
                ShoeAngleView.FRONT_OUTWARD_LEFT -> {
                    shoePath.reset()
                    shoePath.moveTo(ankleW * 1.18f, shoeTop)
                    shoePath.lineTo(-ankleW * 1.25f, shoeTop)
                    shoePath.quadTo(-ankleW * 2.15f, shoeTop + 2.0f * s, -ankleW * 2.05f, shoeTop + 7.2f * s)
                    shoePath.lineTo(-ankleW * 2.05f, shoeTop + 9.6f * s)
                    shoePath.lineTo(ankleW * 1.25f, shoeTop + 9.6f * s)
                    shoePath.close()
                    fill.color = withAlpha(darken(shoeColor, 0.68f), alphaInt)
                    canvas.drawPath(shoePath, fill)
                    fill.color = withAlpha(0xFFF1F5F9.toInt(), alphaInt)
                    scratch.rect.set(-ankleW * 2.08f, shoeTop + 7.0f * s, ankleW * 1.28f, shoeTop + 10.0f * s)
                    canvas.drawRoundRect(scratch.rect, 2f * s, 2f * s, fill)
                    canvas.drawPath(shoePath, outline)
                }
                ShoeAngleView.FRONT_OUTWARD_RIGHT -> {
                    shoePath.reset()
                    shoePath.moveTo(-ankleW * 1.18f, shoeTop)
                    shoePath.lineTo(ankleW * 1.25f, shoeTop)
                    shoePath.quadTo(ankleW * 2.15f, shoeTop + 2.0f * s, ankleW * 2.05f, shoeTop + 7.2f * s)
                    shoePath.lineTo(ankleW * 2.05f, shoeTop + 9.6f * s)
                    shoePath.lineTo(-ankleW * 1.25f, shoeTop + 9.6f * s)
                    shoePath.close()
                    fill.color = withAlpha(darken(shoeColor, 0.68f), alphaInt)
                    canvas.drawPath(shoePath, fill)
                    fill.color = withAlpha(0xFFF1F5F9.toInt(), alphaInt)
                    scratch.rect.set(-ankleW * 1.28f, shoeTop + 7.0f * s, ankleW * 2.08f, shoeTop + 10.0f * s)
                    canvas.drawRoundRect(scratch.rect, 2f * s, 2f * s, fill)
                    canvas.drawPath(shoePath, outline)
                }
                ShoeAngleView.REAR_HEEL -> {
                    scratch.rect.set(-ankleW * 1.32f, shoeTop, ankleW * 1.32f, shoeTop + 9.4f * s)
                    fill.color = withAlpha(darken(shoeColor, 0.62f), alphaInt)
                    canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, fill)
                    fill.color = withAlpha(0xFFE2E8F0.toInt(), alphaInt)
                    scratch.rect2.set(-ankleW * 1.36f, shoeTop + 6.8f * s, ankleW * 1.36f, shoeTop + 9.8f * s)
                    canvas.drawRoundRect(scratch.rect2, 1.8f * s, 1.8f * s, fill)
                    canvas.drawRoundRect(scratch.rect, 3.2f * s, 3.2f * s, outline)
                }
                ShoeAngleView.PROFILE_RIGHT -> {
                    shoePath.reset()
                    shoePath.moveTo(-ankleW * 1.35f, shoeTop)
                    shoePath.lineTo(ankleW * 1.25f, shoeTop)
                    shoePath.quadTo(ankleW * 2.85f, shoeTop + 1.5f * s, ankleW * 2.75f, shoeTop + 7.2f * s)
                    shoePath.lineTo(ankleW * 2.75f, shoeTop + 9.6f * s)
                    shoePath.lineTo(-ankleW * 1.45f, shoeTop + 9.6f * s)
                    shoePath.close()
                    fill.color = withAlpha(darken(shoeColor, 0.68f), alphaInt)
                    canvas.drawPath(shoePath, fill)
                    fill.color = withAlpha(0xFFF1F5F9.toInt(), alphaInt)
                    scratch.rect.set(-ankleW * 1.45f, shoeTop + 7.0f * s, ankleW * 2.78f, shoeTop + 10.0f * s)
                    canvas.drawRoundRect(scratch.rect, 2f * s, 2f * s, fill)
                    canvas.drawPath(shoePath, outline)
                }
            }
        }
        canvas.restore()

        canvas.restore()
    }

    /**
     * Traditional Indian Brown Leather Chappals (Kolhapuri Sandals) with bare ankle/instep skin,
     * angled brown leather strap, and contoured flat dark-brown sole across all 5 turnaround angles.
     */
    private fun drawChappalFootwear(
        canvas: Canvas,
        ankleW: Float,
        dhotiBottomY: Float,
        shoeTop: Float,
        shoeView: ShoeAngleView,
        s: Float,
        skin: Int,
        outline: Paint,
        alphaInt: Int
    ) {
        val scratch = scratchLocal.get()!!
        val fill = scratch.fill
        val p = scratch.path
        val strapColor = withAlpha(0xFF6E472B.toInt(), alphaInt)
        val soleColor = withAlpha(0xFF4A2E1A.toInt(), alphaInt)
        val skinCol = withAlpha(skin, alphaInt)

        // Bare ankle bridge peeking cleanly beneath gathered dhoti cuff (zero alloc)
        fill.color = skinCol
        scratch.rect.set(-ankleW * 0.72f, dhotiBottomY - 1.5f * s, ankleW * 0.72f, shoeTop + 3.2f * s)
        canvas.drawRect(scratch.rect, fill)

        when (shoeView) {
            ShoeAngleView.FRONT_OUTWARD_LEFT -> {
                p.reset()
                p.moveTo(ankleW * 0.95f, shoeTop)
                p.lineTo(-ankleW * 0.75f, shoeTop)
                p.quadTo(-ankleW * 2.35f, shoeTop + 2.5f * s, -ankleW * 2.25f, shoeTop + 7.2f * s)
                p.lineTo(ankleW * 1.15f, shoeTop + 7.2f * s)
                p.close()
                fill.color = skinCol
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                p.reset()
                p.moveTo(-ankleW * 1.65f, shoeTop + 2.4f * s)
                p.quadTo(-ankleW * 0.65f, shoeTop + 0.4f * s, ankleW * 0.25f, shoeTop + 6.8f * s)
                p.lineTo(-ankleW * 0.55f, shoeTop + 7.2f * s)
                p.quadTo(-ankleW * 1.15f, shoeTop + 3.2f * s, -ankleW * 1.85f, shoeTop + 5.2f * s)
                p.close()
                fill.color = strapColor
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                scratch.rect.set(-ankleW * 2.45f, shoeTop + 6.6f * s, ankleW * 1.32f, shoeTop + 10.0f * s)
                fill.color = soleColor
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, fill)
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, outline)
            }
            ShoeAngleView.FRONT_OUTWARD_RIGHT -> {
                p.reset()
                p.moveTo(-ankleW * 0.95f, shoeTop)
                p.lineTo(ankleW * 0.75f, shoeTop)
                p.quadTo(ankleW * 2.35f, shoeTop + 2.5f * s, ankleW * 2.25f, shoeTop + 7.2f * s)
                p.lineTo(-ankleW * 1.15f, shoeTop + 7.2f * s)
                p.close()
                fill.color = skinCol
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                p.reset()
                p.moveTo(ankleW * 1.65f, shoeTop + 2.4f * s)
                p.quadTo(ankleW * 0.65f, shoeTop + 0.4f * s, -ankleW * 0.25f, shoeTop + 6.8f * s)
                p.lineTo(ankleW * 0.55f, shoeTop + 7.2f * s)
                p.quadTo(ankleW * 1.15f, shoeTop + 3.2f * s, ankleW * 1.85f, shoeTop + 5.2f * s)
                p.close()
                fill.color = strapColor
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                scratch.rect.set(-ankleW * 1.32f, shoeTop + 6.6f * s, ankleW * 2.45f, shoeTop + 10.0f * s)
                fill.color = soleColor
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, fill)
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, outline)
            }
            ShoeAngleView.REAR_HEEL -> {
                scratch.rect.set(-ankleW * 1.15f, shoeTop + 0.8f * s, ankleW * 1.15f, shoeTop + 7.2f * s)
                fill.color = skinCol
                canvas.drawRoundRect(scratch.rect, 2.6f * s, 2.6f * s, fill)
                canvas.drawRoundRect(scratch.rect, 2.6f * s, 2.6f * s, outline)
                scratch.rect.set(-ankleW * 1.32f, shoeTop + 6.6f * s, ankleW * 1.32f, shoeTop + 10.0f * s)
                fill.color = soleColor
                canvas.drawRoundRect(scratch.rect, 2.0f * s, 2.0f * s, fill)
                canvas.drawRoundRect(scratch.rect, 2.0f * s, 2.0f * s, outline)
            }
            ShoeAngleView.PROFILE_RIGHT -> {
                p.reset()
                p.moveTo(-ankleW * 1.15f, shoeTop)
                p.lineTo(ankleW * 0.95f, shoeTop)
                p.quadTo(ankleW * 2.85f, shoeTop + 2.2f * s, ankleW * 2.75f, shoeTop + 7.2f * s)
                p.lineTo(-ankleW * 1.35f, shoeTop + 7.2f * s)
                p.close()
                fill.color = skinCol
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                p.reset()
                p.moveTo(ankleW * 1.85f, shoeTop + 2.4f * s)
                p.quadTo(ankleW * 0.90f, shoeTop + 0.5f * s, ankleW * 0.05f, shoeTop + 7.0f * s)
                p.lineTo(ankleW * 0.85f, shoeTop + 7.2f * s)
                p.quadTo(ankleW * 1.35f, shoeTop + 3.2f * s, ankleW * 2.05f, shoeTop + 5.0f * s)
                p.close()
                fill.color = strapColor
                canvas.drawPath(p, fill)
                canvas.drawPath(p, outline)
                scratch.rect.set(-ankleW * 1.48f, shoeTop + 6.6f * s, ankleW * 2.90f, shoeTop + 10.0f * s)
                fill.color = soleColor
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, fill)
                canvas.drawRoundRect(scratch.rect, 2.2f * s, 2.2f * s, outline)
            }
        }
    }

    private fun drawHumanCape(
        canvas: Canvas,
        s: Float,
        color: Int,
        alphaInt: Int,
        flutterDeg: Float = 0f,
        scratch: HumanScratch = scratchLocal.get()!!,
        clothPhysics: ClothPhysicsConfig = ClothPhysicsConfig(),
        effWind: Float = 0f,
        motionVx: Float = 0f,
        timeSec: Float = 0f,
        clipSeed: Int = 0
    ) {
        if (clothPhysics.enabled && clothPhysics.flowMultiplier > 0.01f) {
            VerletCloth2DEngine.drawVerletCape(
                canvas = canvas,
                leftAnchorX = -24f * s,
                leftAnchorY = -32f * s,
                rightAnchorX = 24f * s,
                rightAnchorY = -32f * s,
                capeLength = 94f * s,
                flareExtra = 0.16f,
                fillColor = color,
                innerShadowColor = darken(color, 0.66f),
                outlineColor = withAlpha(0xFF231B17.toInt(), (alphaInt * 0.75f).toInt()),
                outlineWidth = 1.8f * s,
                alphaInt = (alphaInt * 0.94f).toInt(),
                timeSec = timeSec,
                windStrength = effWind,
                gravity = clothPhysics.gravity,
                stiffness = clothPhysics.stiffness,
                flowMultiplier = clothPhysics.flowMultiplier,
                motionVx = motionVx,
                seed = clipSeed + 23
            )
            return
        }
        val fill = scratch.fill
        fill.color = withAlpha(color, (alphaInt * 0.92f).toInt())
        val swayShift = (flutterDeg * 0.65f).coerceIn(-18f, 18f) * s
        val path = scratch.path
        path.reset()
        path.moveTo(-24f * s, -32f * s)
        path.lineTo(24f * s, -32f * s)
        path.quadTo(32f * s + swayShift * 0.5f, 14f * s, 38f * s + swayShift, 60f * s)
        path.quadTo(swayShift * 0.7f, 70f * s, -38f * s + swayShift, 60f * s)
        path.quadTo(-32f * s + swayShift * 0.5f, 14f * s, -24f * s, -32f * s)
        path.close()
        canvas.drawPath(path, fill)
    }

    /**
     * Renders an imported PNG character using 2D Alpha-Aware Linear Blend Skinning (LBS)
     * and Hierarchical Forward Kinematics via [SkeletonMeshDeformer] so joints bend smoothly
     * without seams, black clipPath cutouts, or duplicated limb slices.
     */
    fun drawSkeletonPngRig(
        canvas: Canvas,
        bitmap: Bitmap,
        skeleton: SkeletonRigConfig,
        pose: ProceduralRigRenderer.PoseAngles,
        rigScale: Float,
        alpha: Float,
        tintOverlayColor: Int?,
        propType: CharacterPropType = CharacterPropType.NONE,
        propAttachment: PropAttachmentPoint = PropAttachmentPoint.RIGHT_HAND,
        customPropBitmap: Bitmap? = null,
        propScale: Float = 1.0f,
        socketProps: List<BoneSocketAttachment> = emptyList()
    ) {
        val effProps = PropAndModularChartRenderer.resolveEffectiveSocketList(
            socketProps = socketProps,
            legacyPropType = propType,
            legacyAttachment = propAttachment,
            legacyScale = propScale
        )
        val alphaInt = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val s = rigScale

        fun drawSkeletonSocketsPass(behindPass: Boolean) {
            if (effProps.isEmpty()) return
            for (socket in PropAttachmentPoint.entries) {
                if (effProps.none { it.isActiveProp && it.socket == socket }) continue
                canvas.save()
                when (socket) {
                    PropAttachmentPoint.LEFT_HAND -> {
                        canvas.translate(-24f * s, -30f * s)
                        canvas.rotate(pose.leftArmDeg)
                        canvas.translate(0f, 25f * s)
                        canvas.rotate(pose.leftForearmDeg)
                        canvas.translate(0f, 26f * s)
                    }
                    PropAttachmentPoint.RIGHT_HAND -> {
                        canvas.translate(24f * s, -30f * s)
                        canvas.rotate(pose.rightArmDeg)
                        canvas.translate(0f, 25f * s)
                        canvas.rotate(pose.rightForearmDeg)
                        canvas.translate(0f, 26f * s)
                    }
                    PropAttachmentPoint.HEAD -> {
                        canvas.translate(0f, -68f * s)
                        canvas.rotate(pose.headNodDeg)
                        canvas.translate(0f, -26f * s)
                    }
                    PropAttachmentPoint.FACE -> {
                        canvas.translate(0f, -68f * s)
                        canvas.rotate(pose.headNodDeg)
                        canvas.translate(0f, -4f * s)
                    }
                    PropAttachmentPoint.BACK -> canvas.translate(0f, -8f * s)
                    PropAttachmentPoint.WAIST -> canvas.translate(0f, 20f * s)
                }
                PropAndModularChartRenderer.drawSocketAttachments(
                    canvas = canvas,
                    attachments = effProps,
                    socket = socket,
                    behindPass = behindPass,
                    s = s,
                    swayDeg = pose.propSwayDeg,
                    alphaInt = alphaInt,
                    swayOffsetX = pose.propSwayOffsetX * s,
                    swayOffsetY = pose.propSwayOffsetY * s,
                    fallbackBitmap = customPropBitmap
                )
                canvas.restore()
            }
        }

        drawSkeletonSocketsPass(behindPass = true)
        SkeletonMeshDeformer.drawDeformedSkeletonRig(
            canvas = canvas,
            bitmap = bitmap,
            skeleton = skeleton,
            pose = pose,
            rigScale = rigScale,
            alpha = alpha,
            tintOverlayColor = tintOverlayColor
        )
        drawSkeletonSocketsPass(behindPass = false)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255)
    )

    private fun lighten(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255)
    )
}
