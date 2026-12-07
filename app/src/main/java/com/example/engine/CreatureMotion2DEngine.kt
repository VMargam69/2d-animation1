package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.model.AnimationPresetType
import com.example.model.CharacterOrientation
import com.example.model.CharacterRigDefinition
import com.example.model.QuadrupedSpecies
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 2D Creature Motion Engine — articulated locomotion & species anatomy for
 * quadrupeds (Dog / Cow / Deer) and flying birds.
 *
 * Implements authentic gait cycle biomechanics:
 * - Quadruped 4-beat lateral Walk (LH 0.00 -> LF 0.25 -> RH 0.50 -> RF 0.75)
 * - Quadruped 2-beat diagonal Trot (LF+RH 0.00 vs RF+LH 0.50 + crisp bounce)
 * - Quadruped asymmetrical rotary Gallop (hind 0.00/0.14, fore 0.45/0.59 + spine arch flex)
 * - Bird 2-segment articulated folding wings (extended power downstroke, wrist-folded recovery upstroke)
 */
object CreatureMotion2DEngine {

    enum class QuadrupedGait {
        IDLE,
        WALK,
        TROT,
        GALLOP
    }

    data class QuadrupedPoseState(
        val lhUpperDeg: Float,
        val lhLowerDeg: Float,
        val rhUpperDeg: Float,
        val rhLowerDeg: Float,
        val lfUpperDeg: Float,
        val lfLowerDeg: Float,
        val rfUpperDeg: Float,
        val rfLowerDeg: Float,
        val spineArchDeg: Float,
        val bodyBobY: Float,
        val headPitchDeg: Float,
        val earFlutterDeg: Float,
        val tailWagDeg: Float
    )

    data class BirdFlightState(
        val innerWingDeg: Float,
        val outerWingFoldDeg: Float,
        val bodyPitchDeg: Float,
        val liftBobY: Float,
        val tailSpreadDeg: Float,
        val crestBobDeg: Float
    )

    private class DrawScratch {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path()
        val rect = RectF()
    }

    private val scratchTL = object : ThreadLocal<DrawScratch>() {
        override fun initialValue(): DrawScratch = DrawScratch()
    }

    fun mapPresetToGait(preset: AnimationPresetType): QuadrupedGait = when (preset) {
        AnimationPresetType.WALK -> QuadrupedGait.WALK
        AnimationPresetType.JOGGING -> QuadrupedGait.TROT
        AnimationPresetType.RUNNING,
        AnimationPresetType.JUMPING,
        AnimationPresetType.DANCING -> QuadrupedGait.GALLOP
        else -> QuadrupedGait.IDLE
    }

    /**
     * Resolves explicit species or infers Dog / Cow / Deer from rig name or id.
     */
    fun resolveSpecies(
        explicit: QuadrupedSpecies,
        rigName: String,
        rigId: String
    ): QuadrupedSpecies {
        if (explicit != QuadrupedSpecies.AUTO) return explicit
        val probe = "${rigName.lowercase()} ${rigId.lowercase()}"
        return when {
            probe.contains("cow") || probe.contains("gaai") || probe.contains("bull") ||
                probe.contains("ox") || probe.contains("calf") || probe.contains("cattle") -> QuadrupedSpecies.COW
            probe.contains("deer") || probe.contains("harin") || probe.contains("stag") ||
                probe.contains("fawn") || probe.contains("antelope") || probe.contains("elk") -> QuadrupedSpecies.DEER
            else -> QuadrupedSpecies.DOG
        }
    }

    private fun wrapPhase(p: Float): Float {
        val m = p % 1f
        return if (m < 0f) m + 1f else m
    }

    /**
     * Computes upper + lower leg joint angles (in degrees) for one limb at normalized cycle [cyclePhase] in [0, 1).
     * Forelegs bend backward at the knee (positive lowerDeg); hindlegs flex at the hock cleanly.
     */
    private fun solveLegCycle(
        cyclePhase: Float,
        isForeLeg: Boolean,
        swingAmpDeg: Float,
        kneeBendDeg: Float
    ): Pair<Float, Float> {
        val p = wrapPhase(cyclePhase)
        val rad = p * (2.0 * PI)
        val upper = sin(rad).toFloat() * swingAmpDeg
        // Swing lift happens around p in [0.0, 0.5] (bringing leg forward)
        val liftFactor = max(0f, cos(rad - 0.55).toFloat())
        val lower = if (isForeLeg) {
            // Foreleg knee folds backward on forward recovery swing
            liftFactor * kneeBendDeg + max(0f, -sin(rad).toFloat()) * (kneeBendDeg * 0.22f)
        } else {
            // Hindleg hock bends forward during push-off and lifts cleanly on recovery
            -liftFactor * kneeBendDeg * 0.85f + max(0f, sin(rad).toFloat()) * (kneeBendDeg * 0.30f)
        }
        return upper to lower
    }

    /**
     * Pure-JVM deterministic quadruped gait kinematics solver.
     * [phase] is in radians (standard ProceduralRigRenderer cycle phase) or monotonic angle.
     */
    fun solveQuadrupedGait(
        gait: QuadrupedGait,
        phase: Float,
        timeSec: Float
    ): QuadrupedPoseState {
        val safePhase = if (phase.isFinite()) phase else 0f
        val safeTime = if (timeSec.isFinite()) timeSec else 0f
        val baseCycle = wrapPhase(safePhase / (2f * PI.toFloat()))

        return when (gait) {
            QuadrupedGait.IDLE -> {
                val breath = sin((safeTime * 2.4f).toDouble()).toFloat()
                val tailWag = sin((safeTime * 6.2f).toDouble()).toFloat() * 22f
                val earTwitch = sin((safeTime * 3.1f).toDouble()).toFloat() * 5f
                QuadrupedPoseState(
                    lhUpperDeg = 2f + breath * 1.5f,
                    lhLowerDeg = -3f,
                    rhUpperDeg = -2f - breath * 1.5f,
                    rhLowerDeg = -2f,
                    lfUpperDeg = -1.5f + breath * 1.2f,
                    lfLowerDeg = 2f,
                    rfUpperDeg = 1.5f - breath * 1.2f,
                    rfLowerDeg = 2f,
                    spineArchDeg = breath * 1.8f,
                    bodyBobY = breath * 2.2f,
                    headPitchDeg = sin((safeTime * 1.6f).toDouble()).toFloat() * 4.5f,
                    earFlutterDeg = earTwitch,
                    tailWagDeg = tailWag
                )
            }
            QuadrupedGait.WALK -> {
                // Authentic 4-beat lateral walk: LH(0.00) -> LF(0.25) -> RH(0.50) -> RF(0.75)
                val (lhU, lhL) = solveLegCycle(baseCycle + 0.00f, isForeLeg = false, swingAmpDeg = 26f, kneeBendDeg = 26f)
                val (lfU, lfL) = solveLegCycle(baseCycle + 0.25f, isForeLeg = true, swingAmpDeg = 25f, kneeBendDeg = 30f)
                val (rhU, rhL) = solveLegCycle(baseCycle + 0.50f, isForeLeg = false, swingAmpDeg = 26f, kneeBendDeg = 26f)
                val (rfU, rfL) = solveLegCycle(baseCycle + 0.75f, isForeLeg = true, swingAmpDeg = 25f, kneeBendDeg = 30f)
                val doubleWave = sin((baseCycle * 4.0 * PI)).toFloat()
                QuadrupedPoseState(
                    lhUpperDeg = lhU, lhLowerDeg = lhL,
                    rhUpperDeg = rhU, rhLowerDeg = rhL,
                    lfUpperDeg = lfU, lfLowerDeg = lfL,
                    rfUpperDeg = rfU, rfLowerDeg = rfL,
                    spineArchDeg = doubleWave * 3.2f,
                    bodyBobY = -abs(sin((baseCycle * 2.0 * PI)).toFloat()) * 4.5f,
                    headPitchDeg = sin((baseCycle * 4.0 * PI - 0.6)).toFloat() * 5.5f,
                    earFlutterDeg = sin((baseCycle * 4.0 * PI - 1.1)).toFloat() * 7.5f,
                    tailWagDeg = sin((baseCycle * 2.0 * PI + 0.4)).toFloat() * 18f
                )
            }
            QuadrupedGait.TROT -> {
                // Authentic 2-beat diagonal trot: (LF + RH = 0.00) opposite (RF + LH = 0.50)
                val (lfU, lfL) = solveLegCycle(baseCycle + 0.00f, isForeLeg = true, swingAmpDeg = 34f, kneeBendDeg = 40f)
                val (rhU, rhL) = solveLegCycle(baseCycle + 0.00f, isForeLeg = false, swingAmpDeg = 35f, kneeBendDeg = 34f)
                val (rfU, rfL) = solveLegCycle(baseCycle + 0.50f, isForeLeg = true, swingAmpDeg = 34f, kneeBendDeg = 40f)
                val (lhU, lhL) = solveLegCycle(baseCycle + 0.50f, isForeLeg = false, swingAmpDeg = 35f, kneeBendDeg = 34f)
                val trotBounce = abs(sin((baseCycle * 2.0 * PI)).toFloat())
                QuadrupedPoseState(
                    lhUpperDeg = lhU, lhLowerDeg = lhL,
                    rhUpperDeg = rhU, rhLowerDeg = rhL,
                    lfUpperDeg = lfU, lfLowerDeg = lfL,
                    rfUpperDeg = rfU, rfLowerDeg = rfL,
                    spineArchDeg = sin((baseCycle * 4.0 * PI)).toFloat() * 5.0f,
                    bodyBobY = -trotBounce * 9.5f,
                    headPitchDeg = sin((baseCycle * 4.0 * PI - 0.4)).toFloat() * 7.5f,
                    earFlutterDeg = trotBounce * 13f,
                    tailWagDeg = sin((baseCycle * 4.0 * PI)).toFloat() * 20f
                )
            }
            QuadrupedGait.GALLOP -> {
                // Authentic asymmetrical rotary gallop: hind (0.00, 0.14), fore (0.45, 0.59) + dramatic spine arch
                val (lhU, lhL) = solveLegCycle(baseCycle + 0.00f, isForeLeg = false, swingAmpDeg = 48f, kneeBendDeg = 46f)
                val (rhU, rhL) = solveLegCycle(baseCycle + 0.14f, isForeLeg = false, swingAmpDeg = 48f, kneeBendDeg = 46f)
                val (lfU, lfL) = solveLegCycle(baseCycle + 0.45f, isForeLeg = true, swingAmpDeg = 46f, kneeBendDeg = 54f)
                val (rfU, rfL) = solveLegCycle(baseCycle + 0.59f, isForeLeg = true, swingAmpDeg = 46f, kneeBendDeg = 54f)
                val gallopRad = baseCycle * 2.0 * PI
                // Spine pitches up as forelegs push off, compresses as legs gather beneath belly
                val spineArch = sin(gallopRad).toFloat() * 14.5f
                val suspensionLift = -max(0f, sin(gallopRad - 0.5).toFloat()) * 16f - 4f
                QuadrupedPoseState(
                    lhUpperDeg = lhU, lhLowerDeg = lhL,
                    rhUpperDeg = rhU, rhLowerDeg = rhL,
                    lfUpperDeg = lfU, lfLowerDeg = lfL,
                    rfUpperDeg = rfU, rfLowerDeg = rfL,
                    spineArchDeg = spineArch,
                    bodyBobY = suspensionLift,
                    headPitchDeg = -spineArch * 0.55f + 4f,
                    earFlutterDeg = 12f + abs(sin(gallopRad).toFloat()) * 14f,
                    tailWagDeg = -18f + sin(gallopRad + 1.0).toFloat() * 26f
                )
            }
        }
    }

    /**
     * Pure-JVM deterministic 2-segment articulated bird flight solver.
     * Downstroke spreads the outer wing straight for thrust; upstroke folds the wrist cleanly.
     */
    fun solveBirdFlight(
        preset: AnimationPresetType,
        phase: Float,
        timeSec: Float
    ): BirdFlightState {
        val safePhase = if (phase.isFinite()) phase else 0f
        val safeTime = if (timeSec.isFinite()) timeSec else 0f
        val speedMul = when (preset) {
            AnimationPresetType.RUNNING, AnimationPresetType.JUMPING -> 1.65f
            AnimationPresetType.WALK, AnimationPresetType.JOGGING -> 1.25f
            AnimationPresetType.DANCING -> 1.45f
            else -> 0.85f
        }
        val cycle = wrapPhase((safePhase * speedMul) / (2f * PI.toFloat()))
        // Asymmetric stroke: 0.0..0.52 = powerful downstroke, 0.52..1.0 = tucked recovery upstroke
        val innerWingDeg: Float
        val outerWingFoldDeg: Float
        val liftBobY: Float
        if (cycle < 0.52f) {
            val t = cycle / 0.52f
            val ease = (1f - cos((t * PI)).toFloat()) * 0.5f
            innerWingDeg = -58f + ease * 116f // sweeps from +up (-58) down to +58
            // Outer wing stays extended on downstroke (slight flex at tips)
            outerWingFoldDeg = -8f * sin((t * PI)).toFloat()
            liftBobY = -sin((t * PI)).toFloat() * 14f
        } else {
            val t = (cycle - 0.52f) / 0.48f
            val ease = (1f - cos((t * PI)).toFloat()) * 0.5f
            innerWingDeg = 58f - ease * 116f // sweeps back up
            // Wrist folds distinctly during recovery upstroke to cut air drag
            outerWingFoldDeg = sin((t * PI)).toFloat() * 58f
            liftBobY = sin((t * PI)).toFloat() * 6f
        }
        val bodyPitch = -innerWingDeg * 0.14f + sin((safeTime * 2.2f).toDouble()).toFloat() * 3f
        val tailSpread = 10f + max(0f, -innerWingDeg / 58f) * 16f
        val crestBob = sin((cycle * 2.0 * PI - 0.8)).toFloat() * 8f
        return BirdFlightState(
            innerWingDeg = innerWingDeg,
            outerWingFoldDeg = outerWingFoldDeg,
            bodyPitchDeg = bodyPitch,
            liftBobY = liftBobY,
            tailSpreadDeg = tailSpread,
            crestBobDeg = crestBob
        )
    }

    private fun shadeColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun tintLight(color: Int, mix: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * mix).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * mix).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * mix).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /**
     * Draws an articulated 2D Quadruped (Dog / Cow / Deer) with 2-segment legs, spine arch,
     * species-specific head/ears/horns/antlers/coat markings, and dynamic tail.
     */
    fun drawArticulatedQuadruped(
        canvas: Canvas,
        rig: CharacterRigDefinition,
        explicitSpecies: QuadrupedSpecies,
        orientation: CharacterOrientation,
        preset: AnimationPresetType,
        phase: Float,
        timeSec: Float,
        mouthOpen: Float,
        s: Float,
        alphaInt: Int,
        bellyColor: Int,
        primaryColor: Int,
        secondaryColor: Int,
        accentColor: Int
    ) {
        val sc = scratchTL.get() ?: return
        val species = resolveSpecies(explicitSpecies, rig.name, rig.id)
        val gait = mapPresetToGait(preset)
        val qPose = solveQuadrupedGait(gait, phase, timeSec)

        // Species proportions
        val bodyHalfW = when (species) {
            QuadrupedSpecies.COW -> 68f * s
            QuadrupedSpecies.DEER -> 58f * s
            else -> 56f * s
        }
        val bodyHalfH = when (species) {
            QuadrupedSpecies.COW -> 34f * s
            QuadrupedSpecies.DEER -> 24f * s
            else -> 26f * s
        }
        val upperLegLen = when (species) {
            QuadrupedSpecies.DEER -> 38f * s
            QuadrupedSpecies.COW -> 33f * s
            else -> 28f * s
        }
        val lowerLegLen = when (species) {
            QuadrupedSpecies.DEER -> 40f * s
            QuadrupedSpecies.COW -> 32f * s
            else -> 26f * s
        }
        val legThick = when (species) {
            QuadrupedSpecies.DEER -> 9.5f * s
            QuadrupedSpecies.COW -> 15.5f * s
            else -> 13.5f * s
        }

        val hipY = -upperLegLen - lowerLegLen * 0.88f + qPose.bodyBobY * s
        val farLegColor = shadeColor(primaryColor, 0.72f)
        val nearLegColor = primaryColor
        val outlineColor = Color.rgb(34, 24, 20)
        val hoofColor = when (species) {
            QuadrupedSpecies.DOG -> shadeColor(secondaryColor, 0.75f)
            else -> Color.rgb(42, 34, 30)
        }

        val fill = sc.fill
        val stroke = sc.stroke
        val path = sc.path
        val rect = sc.rect

        canvas.save()
        if (orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK) {
            canvas.scale(-1f, 1f)
        }

        // Helper for 2-segment articulated leg
        fun drawQuadLeg(
            anchorX: Float,
            anchorY: Float,
            upperDeg: Float,
            lowerDeg: Float,
            legCol: Int
        ) {
            canvas.save()
            canvas.translate(anchorX, anchorY)
            canvas.rotate(upperDeg)
            // Upper thigh / shoulder
            stroke.color = legCol
            stroke.alpha = alphaInt
            stroke.strokeWidth = legThick
            canvas.drawLine(0f, 0f, 0f, upperLegLen, stroke)

            // Knee / hock joint
            canvas.translate(0f, upperLegLen)
            canvas.rotate(lowerDeg)
            stroke.strokeWidth = legThick * 0.78f
            canvas.drawLine(0f, 0f, 0f, lowerLegLen, stroke)

            // Paw or hoof
            fill.color = hoofColor
            fill.alpha = alphaInt
            if (species == QuadrupedSpecies.DOG) {
                canvas.drawOval(
                    -legThick * 0.45f,
                    lowerLegLen - legThick * 0.35f,
                    legThick * 0.85f,
                    lowerLegLen + legThick * 0.42f,
                    fill
                )
            } else {
                canvas.drawRoundRect(
                    -legThick * 0.48f,
                    lowerLegLen - legThick * 0.35f,
                    legThick * 0.56f,
                    lowerLegLen + legThick * 0.45f,
                    3f * s,
                    3f * s,
                    fill
                )
            }
            canvas.restore()
        }

        // Rotate whole body gently with spine arch pitch
        canvas.translate(0f, hipY)
        canvas.rotate(qPose.spineArchDeg)

        val rearHipX = -bodyHalfW * 0.68f
        val frontShoulderX = bodyHalfW * 0.64f
        val legAttachY = bodyHalfH * 0.42f

        // 1. Far-side legs (behind torso)
        drawQuadLeg(rearHipX - 4f * s, legAttachY, qPose.rhUpperDeg, qPose.rhLowerDeg, farLegColor)
        drawQuadLeg(frontShoulderX - 4f * s, legAttachY, qPose.rfUpperDeg, qPose.rfLowerDeg, farLegColor)

        // 2. Dynamic Wagging / Flowing Tail
        canvas.save()
        canvas.translate(-bodyHalfW * 0.92f, -bodyHalfH * 0.22f)
        canvas.rotate(qPose.tailWagDeg)
        stroke.color = secondaryColor
        stroke.alpha = alphaInt
        when (species) {
            QuadrupedSpecies.COW -> {
                stroke.strokeWidth = 5.5f * s
                path.reset()
                path.moveTo(0f, 0f)
                path.quadTo(-16f * s, 14f * s, -22f * s, 36f * s)
                canvas.drawPath(path, stroke)
                fill.color = outlineColor
                fill.alpha = alphaInt
                canvas.drawOval(-28f * s, 32f * s, -15f * s, 46f * s, fill)
            }
            QuadrupedSpecies.DEER -> {
                fill.color = Color.rgb(248, 245, 238)
                fill.alpha = alphaInt
                canvas.drawOval(-16f * s, -8f * s, 2f * s, 8f * s, fill)
            }
            else -> {
                stroke.strokeWidth = 10f * s
                path.reset()
                path.moveTo(0f, 0f)
                path.quadTo(-18f * s, -12f * s, -26f * s, -32f * s)
                canvas.drawPath(path, stroke)
            }
        }
        canvas.restore()

        // 3. Arched Torso with Belly Highlight + Species Coat Markings
        fill.color = primaryColor
        fill.alpha = alphaInt
        rect.set(-bodyHalfW, -bodyHalfH, bodyHalfW, bodyHalfH)
        canvas.drawRoundRect(rect, bodyHalfH * 0.9f, bodyHalfH * 0.9f, fill)

        // Soft belly light tone
        fill.color = bellyColor
        fill.alpha = (alphaInt * 0.72f).toInt()
        rect.set(-bodyHalfW * 0.65f, bodyHalfH * 0.10f, bodyHalfW * 0.60f, bodyHalfH * 0.90f)
        canvas.drawOval(rect, fill)

        // Species coat details
        if (species == QuadrupedSpecies.COW) {
            fill.color = secondaryColor
            fill.alpha = alphaInt
            canvas.drawOval(-bodyHalfW * 0.42f, -bodyHalfH * 0.72f, bodyHalfW * 0.08f, bodyHalfH * 0.18f, fill)
            canvas.drawOval(bodyHalfW * 0.16f, -bodyHalfH * 0.55f, bodyHalfW * 0.58f, bodyHalfH * 0.20f, fill)
        } else if (species == QuadrupedSpecies.DEER) {
            fill.color = tintLight(bellyColor, 0.45f)
            fill.alpha = (alphaInt * 0.85f).toInt()
            canvas.drawCircle(-bodyHalfW * 0.38f, -bodyHalfH * 0.28f, 4.5f * s, fill)
            canvas.drawCircle(-bodyHalfW * 0.12f, -bodyHalfH * 0.40f, 4.0f * s, fill)
            canvas.drawCircle(bodyHalfW * 0.12f, -bodyHalfH * 0.24f, 4.5f * s, fill)
            canvas.drawCircle(-bodyHalfW * 0.24f, -bodyHalfH * 0.05f, 3.5f * s, fill)
        }

        // Torso subtle outline
        stroke.color = outlineColor
        stroke.alpha = (alphaInt * 0.65f).toInt()
        stroke.strokeWidth = 2.6f * s
        rect.set(-bodyHalfW, -bodyHalfH, bodyHalfW, bodyHalfH)
        canvas.drawRoundRect(rect, bodyHalfH * 0.9f, bodyHalfH * 0.9f, stroke)

        // 4. Near-side legs (in front of torso)
        drawQuadLeg(rearHipX + 3f * s, legAttachY, qPose.lhUpperDeg, qPose.lhLowerDeg, nearLegColor)
        drawQuadLeg(frontShoulderX + 3f * s, legAttachY, qPose.lfUpperDeg, qPose.lfLowerDeg, nearLegColor)

        // 5. Neck & Species Head
        val neckLen = when (species) {
            QuadrupedSpecies.DEER -> 44f * s
            QuadrupedSpecies.COW -> 26f * s
            else -> 24f * s
        }
        val neckStartX = bodyHalfW * 0.76f
        val neckStartY = -bodyHalfH * 0.35f
        val headX = neckStartX + neckLen * 0.55f
        val headY = neckStartY - neckLen * 0.82f

        stroke.color = primaryColor
        stroke.alpha = alphaInt
        stroke.strokeWidth = when (species) {
            QuadrupedSpecies.DEER -> 17f * s
            QuadrupedSpecies.COW -> 26f * s
            else -> 22f * s
        }
        canvas.drawLine(neckStartX, neckStartY, headX, headY, stroke)

        // Collar for dogs / festive bell for cows
        if (species == QuadrupedSpecies.DOG) {
            stroke.color = accentColor
            stroke.strokeWidth = 6f * s
            canvas.drawLine(
                neckStartX + 4f * s,
                neckStartY - 8f * s,
                neckStartX + 16f * s,
                neckStartY - 16f * s,
                stroke
            )
        } else if (species == QuadrupedSpecies.COW) {
            fill.color = Color.rgb(235, 185, 55)
            fill.alpha = alphaInt
            canvas.drawCircle(neckStartX + 10f * s, neckStartY + 8f * s, 6.5f * s, fill)
        }

        // Head group
        canvas.save()
        canvas.translate(headX, headY)
        canvas.rotate(qPose.headPitchDeg)

        when (species) {
            QuadrupedSpecies.COW -> {
                // Curved horns
                stroke.color = Color.rgb(238, 224, 194)
                stroke.alpha = alphaInt
                stroke.strokeWidth = 5.5f * s
                path.reset()
                path.moveTo(-6f * s, -16f * s)
                path.quadTo(-18f * s, -34f * s, -4f * s, -40f * s)
                canvas.drawPath(path, stroke)
                path.reset()
                path.moveTo(4f * s, -16f * s)
                path.quadTo(12f * s, -34f * s, 22f * s, -36f * s)
                canvas.drawPath(path, stroke)

                // Ear
                canvas.save()
                canvas.rotate(-12f + qPose.earFlutterDeg)
                fill.color = secondaryColor
                fill.alpha = alphaInt
                canvas.drawOval(-26f * s, -12f * s, -6f * s, 2f * s, fill)
                canvas.restore()

                // Cranium + broad pink muzzle
                fill.color = primaryColor
                canvas.drawOval(-16f * s, -20f * s, 22f * s, 16f * s, fill)
                fill.color = Color.rgb(236, 174, 168)
                canvas.drawRoundRect(10f * s, -6f * s, 36f * s, 16f * s, 10f * s, 10f * s, fill)
                // Nostrils
                fill.color = outlineColor
                canvas.drawCircle(24f * s, 4f * s, 2.4f * s, fill)
                canvas.drawCircle(30f * s, 4f * s, 2.4f * s, fill)
            }
            QuadrupedSpecies.DEER -> {
                // Branched antlers
                stroke.color = Color.rgb(122, 92, 66)
                stroke.alpha = alphaInt
                stroke.strokeWidth = 4.0f * s
                canvas.drawLine(-4f * s, -14f * s, -12f * s, -44f * s, stroke)
                canvas.drawLine(-8f * s, -28f * s, -22f * s, -36f * s, stroke)
                canvas.drawLine(-10f * s, -34f * s, 2f * s, -44f * s, stroke)
                canvas.drawLine(3f * s, -14f * s, 10f * s, -40f * s, stroke)
                canvas.drawLine(7f * s, -28f * s, 20f * s, -34f * s, stroke)

                // Leaf-shaped deer ear
                canvas.save()
                canvas.rotate(-18f + qPose.earFlutterDeg)
                fill.color = primaryColor
                fill.alpha = alphaInt
                canvas.drawOval(-24f * s, -16f * s, -4f * s, -4f * s, fill)
                canvas.restore()

                // Slender deer head & nose
                fill.color = primaryColor
                canvas.drawOval(-14f * s, -16f * s, 20f * s, 12f * s, fill)
                canvas.drawOval(8f * s, -8f * s, 32f * s, 10f * s, fill)
                fill.color = outlineColor
                canvas.drawCircle(30f * s, 0f, 3.4f * s, fill)
            }
            else -> {
                // Dog cranium + snout + floppy animated ear
                fill.color = primaryColor
                fill.alpha = alphaInt
                canvas.drawCircle(0f, 0f, 20f * s, fill)
                canvas.drawRoundRect(8f * s, -6f * s, 32f * s, 14f * s, 8f * s, 8f * s, fill)

                // Floppy ear reacting to gait
                canvas.save()
                canvas.translate(-8f * s, -10f * s)
                canvas.rotate(14f + qPose.earFlutterDeg)
                fill.color = secondaryColor
                canvas.drawOval(-9f * s, 0f, 8f * s, 24f * s, fill)
                canvas.restore()

                // Black nose
                fill.color = outlineColor
                canvas.drawOval(26f * s, -5f * s, 34f * s, 3f * s, fill)
            }
        }

        // Expressive glossy eye
        fill.color = Color.WHITE
        fill.alpha = alphaInt
        canvas.drawCircle(10f * s, -5f * s, 4.8f * s, fill)
        fill.color = outlineColor
        canvas.drawCircle(11.4f * s, -5f * s, 2.7f * s, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(12.2f * s, -6.2f * s, 1.0f * s, fill)

        // Talking mouth / jaw open
        if (mouthOpen > 0.1f) {
            fill.color = Color.rgb(185, 58, 72)
            fill.alpha = alphaInt
            canvas.drawOval(16f * s, 6f * s, 28f * s, (9f + mouthOpen * 9f) * s, fill)
        }

        canvas.restore() // head
        canvas.restore() // root
    }

    /**
     * Draws an articulated 2D Bird with 2-segment folding feathered wings (extended on downstroke,
     * wrist-folded on upstroke), sculpted crest, fanned counterbalance tail, and animated beak.
     */
    fun drawArticulatedBird(
        canvas: Canvas,
        rig: CharacterRigDefinition,
        orientation: CharacterOrientation,
        preset: AnimationPresetType,
        phase: Float,
        timeSec: Float,
        mouthOpen: Float,
        s: Float,
        alphaInt: Int,
        beakColor: Int,
        primaryColor: Int,
        secondaryColor: Int,
        accentColor: Int
    ) {
        val sc = scratchTL.get() ?: return
        val flight = solveBirdFlight(preset, phase, timeSec)
        val fill = sc.fill
        val stroke = sc.stroke
        val path = sc.path
        val outlineColor = Color.rgb(32, 26, 28)

        fun drawTwoSegmentWing(isNearWing: Boolean) {
            val baseCol = if (isNearWing) secondaryColor else shadeColor(secondaryColor, 0.72f)
            val tipCol = if (isNearWing) primaryColor else shadeColor(primaryColor, 0.68f)
            val phaseOffset = if (isNearWing) 0f else -8f
            val innerLen = 36f * s
            val outerLen = 40f * s

            canvas.save()
            canvas.translate(if (isNearWing) -4f * s else 4f * s, -6f * s)
            canvas.rotate(flight.innerWingDeg + phaseOffset)

            // Inner wing arm (coverts)
            path.reset()
            path.moveTo(0f, -8f * s)
            path.quadTo(-innerLen * 0.5f, -18f * s, -innerLen, -6f * s)
            path.lineTo(-innerLen, 10f * s)
            path.quadTo(-innerLen * 0.45f, 14f * s, 0f, 8f * s)
            path.close()
            fill.color = baseCol
            fill.alpha = alphaInt
            canvas.drawPath(path, fill)

            // Wrist joint -> Outer wing (primary flight feathers) folds cleanly on upstroke!
            canvas.translate(-innerLen, -2f * s)
            canvas.rotate(flight.outerWingFoldDeg)
            path.reset()
            path.moveTo(0f, -7f * s)
            path.quadTo(-outerLen * 0.55f, -14f * s, -outerLen, -2f * s)
            path.lineTo(-outerLen * 0.84f, 6f * s)
            path.lineTo(-outerLen * 0.92f, 11f * s)
            path.lineTo(-outerLen * 0.66f, 13f * s)
            path.quadTo(-outerLen * 0.30f, 12f * s, 0f, 10f * s)
            path.close()
            fill.color = tipCol
            fill.alpha = alphaInt
            canvas.drawPath(path, fill)

            stroke.color = outlineColor
            stroke.alpha = (alphaInt * 0.55f).toInt()
            stroke.strokeWidth = 2.0f * s
            canvas.drawPath(path, stroke)
            canvas.restore()
        }

        canvas.save()
        if (orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK) {
            canvas.scale(-1f, 1f)
        }
        canvas.translate(0f, -68f * s + flight.liftBobY * s)
        canvas.rotate(flight.bodyPitchDeg)

        // 1. Far wing
        drawTwoSegmentWing(isNearWing = false)

        // 2. Counterbalance Fanned Tail
        canvas.save()
        canvas.translate(-34f * s, 4f * s)
        canvas.rotate(-flight.tailSpreadDeg * 0.5f)
        fill.color = shadeColor(secondaryColor, 0.85f)
        fill.alpha = alphaInt
        path.reset()
        path.moveTo(0f, -4f * s)
        path.lineTo(-32f * s, -15f * s)
        path.lineTo(-28f * s, 10f * s)
        path.lineTo(0f, 6f * s)
        path.close()
        canvas.drawPath(path, fill)
        canvas.restore()

        // 3. Sculpted Teardrop Body + Warm Breast Highlight
        fill.color = primaryColor
        fill.alpha = alphaInt
        canvas.drawOval(-38f * s, -24f * s, 34f * s, 26f * s, fill)

        fill.color = tintLight(accentColor, 0.35f)
        fill.alpha = (alphaInt * 0.82f).toInt()
        canvas.drawOval(-16f * s, -6f * s, 28f * s, 23f * s, fill)

        // 4. Sculpted Head + Crest + Animated Beak
        val hx = 28f * s
        val hy = -18f * s
        // Crest feathers
        canvas.save()
        canvas.translate(hx - 4f * s, hy - 16f * s)
        canvas.rotate(flight.crestBobDeg)
        fill.color = accentColor
        fill.alpha = alphaInt
        path.reset()
        path.moveTo(0f, 0f)
        path.quadTo(-12f * s, -14f * s, -22f * s, -6f * s)
        path.quadTo(-10f * s, -2f * s, -2f * s, 4f * s)
        path.close()
        canvas.drawPath(path, fill)
        canvas.restore()

        fill.color = primaryColor
        fill.alpha = alphaInt
        canvas.drawCircle(hx, hy, 18f * s, fill)

        // Beak (upper + lower animated jaw)
        val jawOpen = (mouthOpen * 10f).coerceIn(0f, 12f) * s
        fill.color = beakColor
        path.reset()
        path.moveTo(hx + 14f * s, hy - 5f * s)
        path.lineTo(hx + 34f * s, hy + 1f * s)
        path.lineTo(hx + 14f * s, hy + 4f * s)
        path.close()
        canvas.drawPath(path, fill)

        fill.color = shadeColor(beakColor, 0.85f)
        path.reset()
        path.moveTo(hx + 14f * s, hy + 3f * s)
        path.lineTo(hx + 28f * s, hy + 5f * s + jawOpen)
        path.lineTo(hx + 13f * s, hy + 9f * s + jawOpen * 0.4f)
        path.close()
        canvas.drawPath(path, fill)

        // Glossy eye
        fill.color = Color.WHITE
        canvas.drawCircle(hx + 5f * s, hy - 4f * s, 5.2f * s, fill)
        fill.color = outlineColor
        canvas.drawCircle(hx + 6.5f * s, hy - 4f * s, 2.8f * s, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(hx + 7.4f * s, hy - 5.2f * s, 1.1f * s, fill)

        // 5. Near 2-segment folding wing
        drawTwoSegmentWing(isNearWing = true)

        canvas.restore()
    }
}
