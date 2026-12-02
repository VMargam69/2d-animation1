package com.example.engine

import com.example.model.AnimationPresetType
import com.example.model.CharacterOrientation
import com.example.model.Pseudo3DConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Canonical skeletal layer buckets for 5-angle 2.5D depth sorting.
 */
enum class Pseudo3DPartLayer {
    L_LEG,
    L_ARM,
    R_LEG,
    R_ARM,
    NECK,
    TORSO,
    BODY_ACC,
    HEAD
}

/**
 * Deterministic per-slot 2.5D transform output.
 * [skewY] is strictly kept at `0f` (Guardrail #1: Zero whole-body or head skewY shear).
 */
data class Pseudo3DSlotTransform(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeltaDeg: Float = 0f,
    val skewY: Float = 0f,
    val brightness: Float = 1f,
    val zDepthBias: Float = 0f
) {
    companion object {
        val IDENTITY = Pseudo3DSlotTransform()
    }
}

/**
 * Smooth 3.2-second breathing oscillator output for chest expansion and shoulder lift.
 */
data class Pseudo3DBreathingWave(
    val chestScaleY: Float = 1f,
    val verticalLiftNorm: Float = 0f,
    val shoulderLiftNorm: Float = 0f
) {
    companion object {
        val NEUTRAL = Pseudo3DBreathingWave()
    }
}

/**
 * Per-limb 2.5D perspective, brightness, and biomechanics transform.
 */
data class Pseudo3DLimbDepthState(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val brightness: Float = 1f,
    val upperArmAngleDeg: Float = 0f,
    val lowerArmAngleDeg: Float = 0f,
    val kneeBendDeg: Float = 0f,
    val depthSign: Float = 0f
) {
    companion object {
        val NEUTRAL = Pseudo3DLimbDepthState()
    }
}

/**
 * Complete 5-angle biomechanics and depth-shading snapshot for a single animation frame.
 * Enforces all 8 Anti-Bug Guardrails deterministically.
 */
data class Pseudo3DLimbFX(
    val leftArm: Pseudo3DLimbDepthState = Pseudo3DLimbDepthState.NEUTRAL,
    val rightArm: Pseudo3DLimbDepthState = Pseudo3DLimbDepthState.NEUTRAL,
    val leftLeg: Pseudo3DLimbDepthState = Pseudo3DLimbDepthState.NEUTRAL,
    val rightLeg: Pseudo3DLimbDepthState = Pseudo3DLimbDepthState.NEUTRAL,
    val facingDir: Float = 1f,
    val layerOrder: List<Pseudo3DPartLayer> = Pseudo3DRigEngine.layerOrderFor(CharacterOrientation.FRONT),
    val headCounterRotDeg: Float = 0f,
    val rootSkewY: Float = 0f,
    val headSkewY: Float = 0f,
    val armRestCompensationDeg: Float = 0f,
    val frontBackArmFxApplied: Boolean = false,
    val leftFootFacingSign: Float = -1f,
    val rightFootFacingSign: Float = 1f
)

/**
 * Dynamic 3D ground contact shadow parameters derived from hip shift, vertical lift, and light angle.
 */
data class Pseudo3DGroundShadowParams(
    val offsetXRatio: Float = 0f,
    val offsetYRatio: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val alphaMultiplier: Float = 1f
) {
    companion object {
        val NEUTRAL = Pseudo3DGroundShadowParams()
    }
}

/**
 * Deterministic edge-only 2.5D rim highlight & far-edge cel shadow parameters.
 * Guarantees ZERO interior wash across face, black hair, eyes, or torso:
 * - [rimHighlightAlpha] is strictly `<= 0.30f * rimLightIntensity` (soft warm gold `#FFE8B3`)
 *   applied ONLY along a thin `3f–5f` px (scaled) light-facing silhouette edge.
 * - [celShadowMaxAlpha] is strictly `<= 0.10f * rimLightIntensity` (warm neutral dark `#2A1F1A`)
 *   via `MULTIPLY`, confined strictly to the far `20%` edge band (`[celShadowEdgeStart] = 0.80f..1.0f`,
 *   with `0f` shadow across the light side, center, face, and hair).
 */
data class Pseudo3DRimLightParams(
    val active: Boolean = false,
    val rimHighlightAlpha: Float = 0f,
    val rimStrokePx: Float = 0f,
    val rimShiftX: Float = 0f,
    val rimShiftY: Float = 0f,
    val celShadowMaxAlpha: Float = 0f,
    val celShadowEdgeStart: Float = 0.80f
) {
    companion object {
        val OFF = Pseudo3DRimLightParams()
    }
}

/**
 * 100% Pure-Kotlin Live2D-Style 2.5D Pseudo-3D Character Rigging & Biomechanics Engine.
 *
 * ZERO `android.*` imports — safe on JVM unit tests, Compose preview, Canvas draw threads, and MP4 export.
 * All outputs are 100% deterministic functions of `(config, orientation, phase, timeSec)`.
 */
object Pseudo3DRigEngine {

    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val BREATH_PERIOD_SEC = 3.2f
    private const val HYSTERESIS_DEG = 10.0f
    const val TURNAROUND_DELIBERATE_THRESHOLD_DEG = 38.0f

    // Exact 5-angle layer ordering (Guardrails #2 & #6 — never swaps arms over torso mid-stride in FRONT/BACK,
    // and enforces LEFT-near ordering in THREE_QUARTER_BACK).
    private val ORDER_SIDE = listOf(
        Pseudo3DPartLayer.L_LEG,
        Pseudo3DPartLayer.L_ARM,
        Pseudo3DPartLayer.R_LEG,
        Pseudo3DPartLayer.NECK,
        Pseudo3DPartLayer.TORSO,
        Pseudo3DPartLayer.BODY_ACC,
        Pseudo3DPartLayer.HEAD,
        Pseudo3DPartLayer.R_ARM
    )

    private val ORDER_THREE_QUARTER_FRONT = listOf(
        Pseudo3DPartLayer.L_ARM,
        Pseudo3DPartLayer.L_LEG,
        Pseudo3DPartLayer.R_LEG,
        Pseudo3DPartLayer.NECK,
        Pseudo3DPartLayer.TORSO,
        Pseudo3DPartLayer.BODY_ACC,
        Pseudo3DPartLayer.R_ARM,
        Pseudo3DPartLayer.HEAD
    )

    private val ORDER_THREE_QUARTER_BACK = listOf(
        Pseudo3DPartLayer.R_ARM,
        Pseudo3DPartLayer.R_LEG,
        Pseudo3DPartLayer.L_LEG,
        Pseudo3DPartLayer.NECK,
        Pseudo3DPartLayer.TORSO,
        Pseudo3DPartLayer.BODY_ACC,
        Pseudo3DPartLayer.L_ARM,
        Pseudo3DPartLayer.HEAD
    )

    private val ORDER_FRONT = listOf(
        Pseudo3DPartLayer.L_LEG,
        Pseudo3DPartLayer.R_LEG,
        Pseudo3DPartLayer.L_ARM,
        Pseudo3DPartLayer.R_ARM,
        Pseudo3DPartLayer.NECK,
        Pseudo3DPartLayer.TORSO,
        Pseudo3DPartLayer.BODY_ACC,
        Pseudo3DPartLayer.HEAD
    )

    private val ORDER_BACK = listOf(
        Pseudo3DPartLayer.HEAD,
        Pseudo3DPartLayer.L_LEG,
        Pseudo3DPartLayer.R_LEG,
        Pseudo3DPartLayer.L_ARM,
        Pseudo3DPartLayer.R_ARM,
        Pseudo3DPartLayer.NECK,
        Pseudo3DPartLayer.TORSO,
        Pseudo3DPartLayer.BODY_ACC
    )

    /** Returns the canonical stable layer Z-order for any of the 5 viewing angles. */
    fun layerOrderFor(orientation: CharacterOrientation): List<Pseudo3DPartLayer> = when (orientation) {
        CharacterOrientation.SIDE -> ORDER_SIDE
        CharacterOrientation.THREE_QUARTER_FRONT -> ORDER_THREE_QUARTER_FRONT
        CharacterOrientation.THREE_QUARTER_BACK -> ORDER_THREE_QUARTER_BACK
        CharacterOrientation.FRONT -> ORDER_FRONT
        CharacterOrientation.BACK -> ORDER_BACK
    }

    /** Clamps all angles and strengths into safe physiological and rendering ranges. */
    fun sanitize(config: Pseudo3DConfig): Pseudo3DConfig {
        val rawAngle = config.rimLightAngleDeg
        val wrappedAngle = if (rawAngle.isFinite()) {
            ((rawAngle % 360f) + 360f) % 360f
        } else {
            35f
        }
        return config.copy(
            headYawDeg = safeClamp(config.headYawDeg, -45f, 45f),
            headPitchDeg = safeClamp(config.headPitchDeg, -30f, 30f),
            bodyTurnDeg = safeClamp(config.bodyTurnDeg, -35f, 35f),
            bodyLeanDeg = safeClamp(config.bodyLeanDeg, -20f, 20f),
            depthParallaxStrength = safeClamp(config.depthParallaxStrength, 0f, 1f),
            breathingAmount = safeClamp(config.breathingAmount, 0f, 1f),
            secondarySwayAmount = safeClamp(config.secondarySwayAmount, 0f, 1f),
            depthShadingStrength = safeClamp(config.depthShadingStrength, 0f, 1f),
            rimLightIntensity = safeClamp(config.rimLightIntensity, 0f, 1f),
            rimLightAngleDeg = wrappedAngle
        )
    }

    /**
     * Smooth 3.2-second cosine breathing wave (`±1.5%` chest scaleY and gentle vertical shoulder lift).
     */
    fun computeBreathingWave(
        timeSec: Float,
        breathingAmount: Float,
        enabled: Boolean = true
    ): Pseudo3DBreathingWave {
        if (!enabled) return Pseudo3DBreathingWave.NEUTRAL
        val amount = safeClamp(breathingAmount, 0f, 1f)
        if (amount <= 0.001f) return Pseudo3DBreathingWave.NEUTRAL
        val t = if (timeSec.isFinite()) timeSec else 0f
        val wave = -cos(t * TWO_PI / BREATH_PERIOD_SEC) // -1..+1 smooth inhale/exhale
        return Pseudo3DBreathingWave(
            chestScaleY = 1f + 0.015f * amount * wave,
            verticalLiftNorm = 0.012f * amount * wave,
            shoulderLiftNorm = 0.010f * amount * wave
        )
    }

    /**
     * Normalizes both `"slot_eyeball"` and `"eyeball"` style identifiers to a canonical lowercase ID.
     */
    fun normalizeSlotId(slotId: String): String =
        slotId.trim().lowercase().removePrefix("slot_")

    /**
     * Computes deterministic Live2D-style per-slot 2.5D parallax, width foreshortening,
     * and phase-delayed secondary sway (0.08s front hair/acc, 0.14s back hair).
     *
     * Outputs `dx`/`dy` in head-width-normalized units (e.g., `dx = +0.10f` means +10% of head width).
     * Enforces Guardrail #1 (`skewY == 0f` strictly) and Guardrail #8 (exact identity when disabled).
     */
    fun computeSlotTransform(
        slotId: String,
        angle: CharacterOrientation,
        state: Pseudo3DConfig,
        timeSec: Float
    ): Pseudo3DSlotTransform {
        if (!state.enabled) return Pseudo3DSlotTransform.IDENTITY
        val cfg = sanitize(state)
        val normSlot = normalizeSlotId(slotId)
        val t = if (timeSec.isFinite()) timeSec else 0f

        val normYaw = cfg.headYawDeg / 45f      // -1..+1
        val normPitch = cfg.headPitchDeg / 30f  // -1..+1
        val normBody = cfg.bodyTurnDeg / 35f    // -1..+1
        val strength = cfg.depthParallaxStrength
        val swayAmt = cfg.secondarySwayAmount

        val angleDepthScale = when (angle) {
            CharacterOrientation.FRONT -> 1.0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.85f
            CharacterOrientation.SIDE -> 0.55f
            CharacterOrientation.THREE_QUARTER_BACK -> 0.75f
            CharacterOrientation.BACK -> 0.65f
        }

        // Secondary sway oscillators with deterministic phase lags (0.08s front hair, 0.14s back hair)
        val frontSway = sin((t - 0.08f) * 3.1f) * swayAmt
        val backSway = sin((t - 0.14f) * 2.7f) * swayAmt
        val breath = computeBreathingWave(t, cfg.breathingAmount, enabled = true)

        // Base parallax travel magnitude (normalized to part/head reference size)
        val maxShiftX = 0.24f * strength * angleDepthScale
        val maxShiftY = 0.14f * strength * angleDepthScale

        return when (normSlot) {
            // Head base: subtle horizontal volume foreshortening, STRICTLY zero skewY
            "head" -> {
                val headScaleX = (1f - 0.12f * abs(normYaw) * strength).coerceIn(0.75f, 1.0f)
                Pseudo3DSlotTransform(
                    dx = normBody * 0.03f * strength,
                    dy = normPitch * 0.025f * strength - breath.verticalLiftNorm * 0.4f,
                    scaleX = headScaleX,
                    scaleY = 1f,
                    rotationDeltaDeg = 0f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = 0f
                )
            }

            // Facial features (positive Z depth: +0.35..+0.60 -> move in +X when headYawDeg > 0)
            "eyeball", "eye_white", "eyelid", "eye_closed", "brow_idle", "brow_angry", "brow_sad" -> {
                val zDepth = when (normSlot) {
                    "eyeball" -> 0.52f
                    "eye_white", "eyelid", "eye_closed" -> 0.45f
                    else -> 0.48f
                }
                val featScaleX = (1f - 0.10f * abs(normYaw) * strength).coerceIn(0.78f, 1.0f)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth,
                    dy = normPitch * maxShiftY * zDepth,
                    scaleX = featScaleX,
                    scaleY = 1f,
                    rotationDeltaDeg = 0f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            // Nose / mouth / lips (most forward facial volume: +0.58..+0.65)
            "lip_idle", "lip_happy", "lip_sad", "lip_talk_aa", "lip_talk_oo", "nose" -> {
                val zDepth = if (normSlot == "nose") 0.65f else 0.58f
                val featScaleX = (1f - 0.11f * abs(normYaw) * strength).coerceIn(0.76f, 1.0f)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth,
                    dy = normPitch * maxShiftY * zDepth,
                    scaleX = featScaleX,
                    scaleY = 1f,
                    rotationDeltaDeg = 0f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            // Front hair & head accessories (positive Z depth + 0.08s delayed secondary sway)
            "hair_front", "accessory" -> {
                val zDepth = if (normSlot == "hair_front") 0.42f else 0.50f
                val swayDx = (frontSway * 0.018f) + (normYaw * 0.015f * swayAmt)
                val swayRot = frontSway * 2.4f + (-normYaw * 1.8f * swayAmt)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth + swayDx,
                    dy = normPitch * maxShiftY * zDepth,
                    scaleX = (1f - 0.08f * abs(normYaw) * strength).coerceIn(0.80f, 1.0f),
                    scaleY = 1f,
                    rotationDeltaDeg = swayRot,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            // Back hair (negative Z depth: -0.45 -> moves in -X when headYawDeg > 0 + 0.14s lag sway)
            // Keep brightness = 1f so black hair stays rich black with zero washout.
            "hair_back" -> {
                val zDepth = -0.45f
                val swayDx = backSway * 0.026f
                val swayRot = backSway * 3.8f + (-normYaw * 2.5f * swayAmt)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth + swayDx,
                    dy = normPitch * maxShiftY * zDepth,
                    scaleX = (1f - 0.06f * abs(normYaw) * strength).coerceIn(0.82f, 1.0f),
                    scaleY = 1f,
                    rotationDeltaDeg = swayRot,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            // Ears (opposite sides of skull; slight negative/lateral parallax, neutral brightness = 1f)
            "ear_left", "l_ear" -> {
                val zDepth = -0.22f
                val visScale = (1f - 0.18f * max(0f, -normYaw) * strength).coerceIn(0.68f, 1.05f)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth,
                    dy = normPitch * maxShiftY * 0.15f,
                    scaleX = visScale,
                    scaleY = 1f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            "ear_right", "r_ear" -> {
                val zDepth = -0.22f
                val visScale = (1f - 0.18f * max(0f, normYaw) * strength).coerceIn(0.68f, 1.05f)
                Pseudo3DSlotTransform(
                    dx = normYaw * maxShiftX * zDepth,
                    dy = normPitch * maxShiftY * 0.15f,
                    scaleX = visScale,
                    scaleY = 1f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = zDepth
                )
            }

            // Torso / chest / neck / hip: subtle breathing expansion + body turn compression (brightness = 1f)
            "chest_body", "torso" -> {
                val torsoScaleX = (1f - 0.09f * abs(normBody) * strength).coerceIn(0.80f, 1.0f)
                Pseudo3DSlotTransform(
                    dx = normBody * 0.025f * strength,
                    dy = -breath.verticalLiftNorm * 0.35f,
                    scaleX = torsoScaleX,
                    scaleY = breath.chestScaleY,
                    rotationDeltaDeg = cfg.bodyLeanDeg * 0.35f,
                    skewY = 0f,
                    brightness = 1f,
                    zDepthBias = 0f
                )
            }

            "neck" -> Pseudo3DSlotTransform(
                dx = normBody * 0.015f * strength,
                dy = -breath.verticalLiftNorm * 0.3f,
                scaleX = 1f,
                scaleY = 1f,
                skewY = 0f,
                brightness = 1f,
                zDepthBias = -0.10f
            )

            "hip_pelvis" -> Pseudo3DSlotTransform(
                dx = normBody * 0.015f * strength,
                dy = 0f,
                scaleX = (1f - 0.06f * abs(normBody) * strength).coerceIn(0.84f, 1.0f),
                scaleY = 1f,
                skewY = 0f,
                brightness = 1f,
                zDepthBias = 0f
            )

            else -> Pseudo3DSlotTransform.IDENTITY
        }
    }

    /**
     * Smooth, clean, neutral depth brightness curve for `FRONT`/`BACK` limb depth `v in -1..1`:
     * near/neutral limbs stay `1.00f` (never washed out); receding far limbs darken cleanly to `0.86f`.
     */
    fun computeDepthBrightness(depthValue: Float, depthShadingStrength: Float = 1f): Float {
        val v = safeClamp(depthValue, -1f, 1f)
        val shade = safeClamp(depthShadingStrength, 0f, 1f)
        val raw = if (v >= 0f) 1.0f else 1f + v * 0.14f
        return (1f + (raw - 1f) * shade).coerceIn(0.86f, 1.0f)
    }

    /**
     * Resolves shoe/foot horizontal facing sign (`+1f` = toe right, `-1f` = toe left) across all 5 angles
     * so a pre-mirrored left shoe NEVER points backward in `SIDE`, `3/4 FRONT`, or `3/4 BACK` (Guardrail #7).
     */
    fun resolveFootFacingSigns(angle: CharacterOrientation): Pair<Float, Float> = when (angle) {
        CharacterOrientation.SIDE -> 1f to 1f
        CharacterOrientation.THREE_QUARTER_FRONT -> 1f to 1f
        CharacterOrientation.THREE_QUARTER_BACK -> -1f to -1f
        CharacterOrientation.FRONT -> -1f to 1f
        CharacterOrientation.BACK -> -1f to 1f
    }

    /**
     * Computes full 5-angle biomechanics, uniform perspective scaling, depth brightness,
     * swing-forward knee phase, restrained FRONT/BACK arm FX, and 3/4 rest-arm compensation.
     *
     * Enforces ALL 8 Anti-Bug Guardrails:
     * - #1: `rootSkewY = 0f`, `headSkewY = 0f`, `headCounterRotDeg = -torsoRotDeg * 0.85f`
     * - #2: Stable per-angle `layerOrder` (never pops arms over torso mid-stride in `FRONT`/`BACK`)
     * - #3: Uniform leg/shoe scaling (`sc = 1f + depth * 0.085f` walk / `0.10f` run; `sy = sc * (1f - lift * 0.09f / 0.13f)`)
     * - #4: Restrained `FRONT`/`BACK` arms (`±5.5°` upper, `±8°` lower, scale `0.925..1.075`) scoped strictly to `FRONT`/`BACK`;
     *       `3/4` rest-arm compensation `-restArmDeg * 0.85f`
     * - #5: Swing-forward knee phase `swR = max(0f, -cos(w))`, `swL = max(0f, +cos(w))`,
     *       with `facingDir = +1f` (`SIDE`/`3/4 FRONT`) and `-1f` (`3/4 BACK`)
     * - #6: Exact camera-near brightness & scale (`SIDE` Near `R` 1.03/1.04, Far `L` 0.94/0.78;
     *       `3/4 FRONT` Near `R` 1.03/1.04, Far `L` 0.94/0.80;
     *       `3/4 BACK` Near `L` 1.03/1.04, Far `R` 0.94/0.80)
     * - #7: Consistent shoe/foot facing signs across all 5 angles
     * - #8: Neutral reset (`brightness = 1f`, `scale = 1f`, `skewY = 0f`) when `!state.enabled`
     */
    fun computeLimbDepthFX(
        angle: CharacterOrientation,
        phase: Float,
        isRun: Boolean,
        state: Pseudo3DConfig,
        torsoRotDeg: Float = 0f,
        restArmDeg: Float = 0f,
        isMoving: Boolean = true
    ): Pseudo3DLimbFX {
        val order = layerOrderFor(angle)
        val (leftFootSign, rightFootSign) = resolveFootFacingSigns(angle)
        val facingDir = when (angle) {
            CharacterOrientation.THREE_QUARTER_BACK -> -1f
            CharacterOrientation.SIDE, CharacterOrientation.THREE_QUARTER_FRONT -> 1f
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> 0f
        }

        // Guardrail #8: Clean reset when disabled
        if (!state.enabled) {
            return Pseudo3DLimbFX(
                leftArm = Pseudo3DLimbDepthState.NEUTRAL,
                rightArm = Pseudo3DLimbDepthState.NEUTRAL,
                leftLeg = Pseudo3DLimbDepthState.NEUTRAL,
                rightLeg = Pseudo3DLimbDepthState.NEUTRAL,
                facingDir = facingDir,
                layerOrder = order,
                headCounterRotDeg = 0f,
                rootSkewY = 0f,
                headSkewY = 0f,
                armRestCompensationDeg = 0f,
                frontBackArmFxApplied = false,
                leftFootFacingSign = leftFootSign,
                rightFootFacingSign = rightFootSign
            )
        }

        val cfg = sanitize(state)
        val p = cfg.depthParallaxStrength
        val shade = cfg.depthShadingStrength
        val w = (if (phase.isFinite()) phase else 0f) * TWO_PI
        val motionScale = if (isMoving) 1f else 0f

        // Guardrail #1: Level, counter-stabilized head (`headRot = -torsoRot * 0.85f`), zero skewY
        val headCounterRot = -torsoRotDeg * 0.85f

        // Guardrail #5: Swing-forward knee phase (active when leg swings forward & lifts)
        val swR = max(0f, -cos(w)) * motionScale
        val swL = max(0f, cos(w)) * motionScale
        val maxKneeDeg = if (isRun) 52f else 34f

        return when (angle) {
            CharacterOrientation.SIDE -> {
                val nearScale = lerp(1f, 1.03f, p)
                val farScale = lerp(1f, 0.94f, p)
                val nearBr = 1.0f
                val farBr = lerp(1f, 0.86f, shade)
                Pseudo3DLimbFX(
                    leftArm = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        depthSign = -1f
                    ),
                    rightArm = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        depthSign = 1f
                    ),
                    leftLeg = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        kneeBendDeg = facingDir * swL * maxKneeDeg,
                        depthSign = -1f
                    ),
                    rightLeg = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        kneeBendDeg = facingDir * swR * maxKneeDeg,
                        depthSign = 1f
                    ),
                    facingDir = 1f,
                    layerOrder = order,
                    headCounterRotDeg = headCounterRot,
                    rootSkewY = 0f,
                    headSkewY = 0f,
                    armRestCompensationDeg = 0f,
                    frontBackArmFxApplied = false,
                    leftFootFacingSign = leftFootSign,
                    rightFootFacingSign = rightFootSign
                )
            }

            CharacterOrientation.THREE_QUARTER_FRONT -> {
                val nearScale = lerp(1f, 1.03f, p)
                val farScale = lerp(1f, 0.94f, p)
                val nearBr = 1.0f
                val farBr = lerp(1f, 0.86f, shade)
                Pseudo3DLimbFX(
                    leftArm = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        depthSign = -1f
                    ),
                    rightArm = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        depthSign = 1f
                    ),
                    leftLeg = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        kneeBendDeg = facingDir * swL * maxKneeDeg,
                        depthSign = -1f
                    ),
                    rightLeg = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        kneeBendDeg = facingDir * swR * maxKneeDeg,
                        depthSign = 1f
                    ),
                    facingDir = 1f,
                    layerOrder = order,
                    headCounterRotDeg = headCounterRot,
                    rootSkewY = 0f,
                    headSkewY = 0f,
                    // Guardrail #4: Rest-arm offset compensation in 3/4 view (zero penguin flap)
                    armRestCompensationDeg = -restArmDeg * 0.85f,
                    frontBackArmFxApplied = false,
                    leftFootFacingSign = leftFootSign,
                    rightFootFacingSign = rightFootSign
                )
            }

            CharacterOrientation.THREE_QUARTER_BACK -> {
                // Guardrail #6: Camera-near side in 3/4 BACK is LEFT (`L_Arm`, `L_Leg`)!
                val nearScale = lerp(1f, 1.03f, p)
                val farScale = lerp(1f, 0.94f, p)
                val nearBr = 1.0f
                val farBr = lerp(1f, 0.86f, shade)
                Pseudo3DLimbFX(
                    leftArm = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        depthSign = 1f
                    ),
                    rightArm = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        depthSign = -1f
                    ),
                    leftLeg = Pseudo3DLimbDepthState(
                        scaleX = nearScale,
                        scaleY = nearScale,
                        brightness = nearBr,
                        kneeBendDeg = facingDir * swL * maxKneeDeg,
                        depthSign = 1f
                    ),
                    rightLeg = Pseudo3DLimbDepthState(
                        scaleX = farScale,
                        scaleY = farScale,
                        brightness = farBr,
                        kneeBendDeg = facingDir * swR * maxKneeDeg,
                        depthSign = -1f
                    ),
                    facingDir = -1f,
                    layerOrder = order,
                    headCounterRotDeg = headCounterRot,
                    rootSkewY = 0f,
                    headSkewY = 0f,
                    armRestCompensationDeg = -restArmDeg * 0.85f,
                    frontBackArmFxApplied = false,
                    leftFootFacingSign = leftFootSign,
                    rightFootFacingSign = rightFootSign
                )
            }

            CharacterOrientation.FRONT, CharacterOrientation.BACK -> {
                val viewSign = if (angle == CharacterOrientation.FRONT) 1f else -1f
                val depthR = sin(w) * viewSign * motionScale
                val depthL = -depthR

                // Guardrail #3: UNIFORM 3D perspective scaling on legs/shoes first, then gentle lift compression
                val legDepthCoef = (if (isRun) 0.10f else 0.085f) * p
                val liftCoef = (if (isRun) 0.13f else 0.09f) * p

                val scLegR = (1f + depthR * legDepthCoef).coerceIn(0.86f, 1.14f)
                val syLegR = (scLegR * (1f - swR * liftCoef)).coerceIn(0.78f, 1.14f)
                val scLegL = (1f + depthL * legDepthCoef).coerceIn(0.86f, 1.14f)
                val syLegL = (scLegL * (1f - swL * liftCoef)).coerceIn(0.78f, 1.14f)

                // Guardrail #4: Restrained FRONT/BACK lateral arm angles (upper ±5.5°, lower ±8°),
                // uniform perspective scale (0.925..1.075), and smooth depth shading (0.80..1.05).
                // Opposite-arm natural stride counter-phase:
                val armDepthR = -depthR
                val armDepthL = -depthL
                val armScaleCoef = 0.075f * p
                val scArmR = (1f + armDepthR * armScaleCoef).coerceIn(0.925f, 1.075f)
                val scArmL = (1f + armDepthL * armScaleCoef).coerceIn(0.925f, 1.075f)

                val upperArmR = (armDepthR * 5.5f * p).coerceIn(-5.5f, 5.5f)
                val lowerArmR = (armDepthR * 8.0f * p).coerceIn(-8.0f, 8.0f)
                val upperArmL = (armDepthL * 5.5f * p).coerceIn(-5.5f, 5.5f)
                val lowerArmL = (armDepthL * 8.0f * p).coerceIn(-8.0f, 8.0f)

                Pseudo3DLimbFX(
                    leftArm = Pseudo3DLimbDepthState(
                        scaleX = scArmL,
                        scaleY = scArmL,
                        brightness = computeDepthBrightness(armDepthL, shade),
                        upperArmAngleDeg = upperArmL,
                        lowerArmAngleDeg = lowerArmL,
                        depthSign = armDepthL
                    ),
                    rightArm = Pseudo3DLimbDepthState(
                        scaleX = scArmR,
                        scaleY = scArmR,
                        brightness = computeDepthBrightness(armDepthR, shade),
                        upperArmAngleDeg = upperArmR,
                        lowerArmAngleDeg = lowerArmR,
                        depthSign = armDepthR
                    ),
                    leftLeg = Pseudo3DLimbDepthState(
                        scaleX = scLegL,
                        scaleY = syLegL,
                        brightness = computeDepthBrightness(depthL, shade),
                        kneeBendDeg = swL * (if (isRun) 18f else 12f),
                        depthSign = depthL
                    ),
                    rightLeg = Pseudo3DLimbDepthState(
                        scaleX = scLegR,
                        scaleY = syLegR,
                        brightness = computeDepthBrightness(depthR, shade),
                        kneeBendDeg = swR * (if (isRun) 18f else 12f),
                        depthSign = depthR
                    ),
                    facingDir = 0f,
                    layerOrder = order,
                    headCounterRotDeg = headCounterRot,
                    rootSkewY = 0f,
                    headSkewY = 0f,
                    armRestCompensationDeg = 0f,
                    frontBackArmFxApplied = true,
                    leftFootFacingSign = leftFootSign,
                    rightFootFacingSign = rightFootSign
                )
            }
        }
    }

    /**
     * Zero-allocation 3×3 mesh grid (4×4 vertices = 32 floats) spherical head warp for
     * `faceBakedInHead == true` atlas characters.
     *
     * Bulges/shifts interior face vertices smoothly in the yaw/pitch direction while keeping
     * outer corners horizontally level (ZERO vertical `skewY` shear).
     */
    fun fillHeadMeshVertices(
        width: Float,
        height: Float,
        state: Pseudo3DConfig,
        outVerts: FloatArray
    ) {
        require(outVerts.size >= 32) { "outVerts must hold at least 32 floats (4x4 mesh)" }
        val safeW = if (width.isFinite() && width > 0f) width else 1f
        val safeH = if (height.isFinite() && height > 0f) height else 1f

        if (!state.enabled) {
            var idx = 0
            for (iy in 0..3) {
                val y = safeH * (iy / 3f)
                for (ix in 0..3) {
                    outVerts[idx++] = safeW * (ix / 3f)
                    outVerts[idx++] = y
                }
            }
            return
        }

        val cfg = sanitize(state)
        val ny = cfg.headYawDeg / 45f
        val np = cfg.headPitchDeg / 30f
        val p = cfg.depthParallaxStrength
        val rimCompress = 1f - 0.10f * abs(ny) * p

        var idx = 0
        for (iy in 0..3) {
            val v = iy / 3f
            val cy = (v - 0.5f) * 2f
            for (ix in 0..3) {
                val u = ix / 3f
                val cx = (u - 0.5f) * 2f
                // Smooth spherical dome weight: peaks 1.0 at nose/eyes center, 0.0 on outer corners
                val dome = max(0f, 1f - (cx * cx * 0.55f + cy * cy * 0.55f))
                val shiftX = ny * safeW * 0.09f * p * dome
                val shiftY = np * safeH * 0.07f * p * dome
                val x = safeW * 0.5f + (u - 0.5f) * safeW * rimCompress + shiftX
                val y = v * safeH + shiftY
                outVerts[idx++] = x
                outVerts[idx++] = y
            }
        }
    }

    /**
     * Synthesizes lively, deterministic micro-yaw, pitch, body-turn, and head-nod accents
     * automatically from the active animation preset when `autoDriveFromAnimation == true`,
     * while honoring any explicitly keyframed channels.
     */
    fun synthesizeAutoPseudo3D(
        baseConfig: Pseudo3DConfig,
        presetType: AnimationPresetType,
        fullBodyAnimationId: String?,
        orientation: CharacterOrientation,
        phase: Float,
        timeSec: Float,
        lipSyncOpenness: Float = 0f,
        hasKeyframedYaw: Boolean = false,
        hasKeyframedPitch: Boolean = false,
        hasKeyframedBodyTurn: Boolean = false
    ): Pseudo3DConfig {
        if (!baseConfig.enabled) return baseConfig
        val cfg = sanitize(baseConfig)
        if (!cfg.autoDriveFromAnimation) return cfg

        val rawT = if (timeSec.isFinite()) timeSec else 0f
        val w = (if (phase.isFinite()) phase else 0f) * TWO_PI
        // Fallback smoothly to phase-derived cycle time when preview canvases only supply normalized phase (0..1)
        val t = if (abs(rawT) > 1e-4f) rawT else (if (phase.isFinite()) phase else 0f) * 2.4f
        val lip = safeClamp(lipSyncOpenness, 0f, 1f)
        val angleScale = when (orientation) {
            CharacterOrientation.FRONT -> 1.0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.88f
            CharacterOrientation.THREE_QUARTER_BACK -> 0.78f
            CharacterOrientation.SIDE -> 0.64f
            CharacterOrientation.BACK -> 0.58f
        }

        val idLower = fullBodyAnimationId?.lowercase().orEmpty()
        var autoYaw = 0f
        var autoPitch = 0f
        var autoBody = 0f

        when {
            idLower.contains("run") || idLower.contains("sprint") || idLower.contains("jog") ||
                presetType == AnimationPresetType.RUNNING || presetType == AnimationPresetType.JOGGING -> {
                autoYaw = sin(w) * 5.8f * angleScale
                autoPitch = -3.8f + abs(sin(w)) * 3.6f
                autoBody = sin(w) * 9.2f * angleScale
            }
            idLower.contains("walk") || idLower.contains("march") || idLower.contains("stroll") ||
                presetType == AnimationPresetType.WALK -> {
                autoYaw = sin(w) * 4.4f * angleScale
                autoPitch = -0.8f + abs(sin(w)) * 2.4f
                autoBody = sin(w) * 6.8f * angleScale
            }
            idLower.contains("jump") || idLower.contains("leap") || idLower.contains("hop") ||
                presetType == AnimationPresetType.JUMPING -> {
                autoYaw = sin(w) * 5.2f * angleScale
                autoPitch = -6.5f * sin(w) + 1.5f
                autoBody = sin(w) * 7.0f * angleScale
            }
            idLower.contains("sit") || idLower.contains("crouch") || idLower.contains("kneel") ||
                presetType == AnimationPresetType.SITTING -> {
                autoYaw = sin(t * 1.4f) * 4.8f * angleScale
                autoPitch = 2.8f + sin(t * 1.1f) * 2.2f
                autoBody = sin(t * 0.9f) * 3.0f * angleScale
            }
            idLower.contains("talk") || idLower.contains("sing") || idLower.contains("shout") ||
                presetType == AnimationPresetType.TALKING || lip > 0.08f -> {
                autoYaw = sin(t * 2.2f) * 6.8f * angleScale
                autoPitch = sin(t * 3.4f) * 2.8f + lip * 4.6f
                autoBody = sin(t * 1.45f) * 4.2f * angleScale
            }
            idLower.contains("dance") || idLower.contains("groove") || idLower.contains("party") ||
                presetType == AnimationPresetType.DANCING -> {
                autoYaw = sin(w) * 10.5f * angleScale
                autoPitch = cos(w * 2f) * 5.0f
                autoBody = sin(w) * 12.5f * angleScale
            }
            idLower.contains("fight") || idLower.contains("punch") || idLower.contains("kick") ||
                idLower.contains("attack") || idLower.contains("sword") ||
                presetType == AnimationPresetType.FIGHTING -> {
                autoYaw = sin(w) * 8.5f * angleScale
                autoPitch = -2.8f + sin(w) * 3.6f
                autoBody = sin(w) * 13.5f * angleScale
            }
            idLower.contains("laugh") || idLower.contains("happy") || idLower.contains("cheer") ||
                idLower.contains("celebrate") || idLower.contains("clap") ||
                presetType == AnimationPresetType.IDLE_HAPPY -> {
                autoYaw = sin(w) * 6.5f * angleScale
                autoPitch = -2.2f + cos(w * 2f) * 3.8f
                autoBody = sin(w) * 5.8f * angleScale
            }
            idLower.contains("cry") || idLower.contains("sad") || idLower.contains("scared") ||
                idLower.contains("shiver") -> {
                autoYaw = sin(w * 2f) * 4.2f * angleScale
                autoPitch = 5.5f + sin(w) * 2.4f
                autoBody = sin(w) * 3.2f * angleScale
            }
            idLower.contains("wave") || idLower.contains("point") || idLower.contains("salute") ||
                presetType == AnimationPresetType.WAVING -> {
                autoYaw = sin(w) * 6.2f * angleScale
                autoPitch = -1.2f + sin(w * 2f) * 2.4f
                autoBody = sin(w) * 4.8f * angleScale
            }
            idLower.contains("think") || presetType == AnimationPresetType.THINKING -> {
                autoYaw = (7.2f + sin(t * 1.1f) * 2.8f) * angleScale
                autoPitch = -4.2f + sin(t * 0.9f) * 1.8f
                autoBody = 3.5f * angleScale
            }
            idLower.contains("sleep") || presetType == AnimationPresetType.SLEEPING -> {
                autoYaw = sin(t * 0.7f) * 2.2f
                autoPitch = 6.8f + sin(t * 1.2f) * 1.4f
                autoBody = 0f
            }
            else -> {
                // Smooth living breathing + subtle 2.5D head-look & chest parallax for Idle and custom loops
                autoYaw = (sin(t * 1.35f) * 4.5f + sin(w) * 1.8f) * angleScale
                autoPitch = sin(t * 0.95f) * 2.2f + cos(w) * 0.9f
                autoBody = (sin(t * 0.85f) * 2.8f + sin(w) * 1.2f) * angleScale
            }
        }

        return sanitize(
            cfg.copy(
                headYawDeg = if (hasKeyframedYaw) cfg.headYawDeg else cfg.headYawDeg + autoYaw,
                headPitchDeg = if (hasKeyframedPitch) cfg.headPitchDeg else cfg.headPitchDeg + autoPitch,
                bodyTurnDeg = if (hasKeyframedBodyTurn) cfg.bodyTurnDeg else cfg.bodyTurnDeg + autoBody
            )
        )
    }

    /**
     * Canonical anchor angle (in degrees `0..180`) for each of the 5 viewing angles.
     */
    fun orientationAnchorAngleDeg(orientation: CharacterOrientation): Float = when (orientation) {
        CharacterOrientation.FRONT -> 0f
        CharacterOrientation.THREE_QUARTER_FRONT -> 45f
        CharacterOrientation.SIDE -> 90f
        CharacterOrientation.THREE_QUARTER_BACK -> 135f
        CharacterOrientation.BACK -> 180f
    }

    /**
     * Resolves 5-angle turnaround orientation from an absolute turnaround angle (`0°..180°`)
     * with `±10°` anti-flicker hysteresis around every boundary (`22.5°`, `67.5°`, `112.5°`, `157.5°`).
     */
    fun resolveTurnaroundOrientationFromAngle(
        currentOrientation: CharacterOrientation,
        turnAngleDeg: Float,
        autoAngleSwap: Boolean
    ): CharacterOrientation {
        if (!autoAngleSwap) return currentOrientation
        val a = abs(if (turnAngleDeg.isFinite()) turnAngleDeg else 0f).coerceIn(0f, 180f)
        val b1 = 22.5f
        val b2 = 67.5f
        val b3 = 112.5f
        val b4 = 157.5f

        return when (currentOrientation) {
            CharacterOrientation.FRONT -> when {
                a >= b4 + HYSTERESIS_DEG -> CharacterOrientation.BACK
                a >= b3 + HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_BACK
                a >= b2 + HYSTERESIS_DEG -> CharacterOrientation.SIDE
                a >= b1 + HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_FRONT
                else -> CharacterOrientation.FRONT
            }
            CharacterOrientation.THREE_QUARTER_FRONT -> when {
                a <= b1 - HYSTERESIS_DEG -> CharacterOrientation.FRONT
                a >= b4 + HYSTERESIS_DEG -> CharacterOrientation.BACK
                a >= b3 + HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_BACK
                a >= b2 + HYSTERESIS_DEG -> CharacterOrientation.SIDE
                else -> CharacterOrientation.THREE_QUARTER_FRONT
            }
            CharacterOrientation.SIDE -> when {
                a <= b1 - HYSTERESIS_DEG -> CharacterOrientation.FRONT
                a <= b2 - HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_FRONT
                a >= b4 + HYSTERESIS_DEG -> CharacterOrientation.BACK
                a >= b3 + HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_BACK
                else -> CharacterOrientation.SIDE
            }
            CharacterOrientation.THREE_QUARTER_BACK -> when {
                a <= b1 - HYSTERESIS_DEG -> CharacterOrientation.FRONT
                a <= b2 - HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_FRONT
                a <= b3 - HYSTERESIS_DEG -> CharacterOrientation.SIDE
                a >= b4 + HYSTERESIS_DEG -> CharacterOrientation.BACK
                else -> CharacterOrientation.THREE_QUARTER_BACK
            }
            CharacterOrientation.BACK -> when {
                a <= b1 - HYSTERESIS_DEG -> CharacterOrientation.FRONT
                a <= b2 - HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_FRONT
                a <= b3 - HYSTERESIS_DEG -> CharacterOrientation.SIDE
                a <= b4 - HYSTERESIS_DEG -> CharacterOrientation.THREE_QUARTER_BACK
                else -> CharacterOrientation.BACK
            }
        }
    }

    /**
     * Resolves 5-angle turnaround orientation from clip base orientation + explicit (non-auto-oscillated)
     * Pseudo-3D yaw/bodyTurn.
     *
     * Guardrail: NEVER switches orientation unless `autoAngleSwap == true` AND the explicit turn magnitude
     * exceeds [TURNAROUND_DELIBERATE_THRESHOLD_DEG] (`38°`), and enforces `±10°` anti-flicker hysteresis
     * so characters walking across a scene remain 100% locked to their viewing angle.
     */
    fun resolveTurnaroundOrientation(
        baseOrientation: CharacterOrientation,
        currentOrientation: CharacterOrientation,
        state: Pseudo3DConfig,
        hasExplicitTurnKeyframeOrInput: Boolean = true
    ): CharacterOrientation {
        if (!state.enabled || !state.autoAngleSwap || !hasExplicitTurnKeyframeOrInput) {
            return baseOrientation
        }
        val cfg = sanitize(state)
        val delta = cfg.bodyTurnDeg + cfg.headYawDeg * 0.65f
        val maxChannelMag = max(abs(cfg.bodyTurnDeg), abs(cfg.headYawDeg))
        // Deliberate wide-turn threshold (> 38°): small walk/talk turns NEVER flip the character's viewing angle
        if (abs(delta) <= TURNAROUND_DELIBERATE_THRESHOLD_DEG && maxChannelMag <= TURNAROUND_DELIBERATE_THRESHOLD_DEG) {
            return baseOrientation
        }
        val baseAngle = orientationAnchorAngleDeg(baseOrientation)
        val effectiveAngle = when (baseOrientation) {
            CharacterOrientation.FRONT -> abs(delta)
            CharacterOrientation.BACK -> (180f - abs(delta)).coerceIn(0f, 180f)
            else -> (baseAngle + delta).coerceIn(0f, 180f)
        }
        return resolveTurnaroundOrientationFromAngle(
            currentOrientation = currentOrientation,
            turnAngleDeg = effectiveAngle,
            autoAngleSwap = true
        )
    }

    /**
     * Computes live, breathing 3D ground contact shadow parameters that track character hip shift
     * (`cx += shiftX * 0.85f`), directional light angle, and shrink/soften naturally when feet lift.
     */
    fun computeGroundShadowParams(
        hipShiftXNorm: Float,
        verticalLiftNorm: Float,
        rimLightAngleDeg: Float,
        rimLightIntensity: Float,
        enabled: Boolean
    ): Pseudo3DGroundShadowParams {
        val shift = safeClamp(hipShiftXNorm, -1f, 1f)
        val lift = safeClamp(verticalLiftNorm, 0f, 1f)
        // Even when full 2.5D is OFF, stride vertical bob still subtly breathes the live contact shadow!
        val scaleShrink = (1f - lift * 0.16f).coerceIn(0.72f, 1.0f)
        val alphaFade = (1f - lift * 0.30f).coerceIn(0.55f, 1.0f)
        if (!enabled) {
            return Pseudo3DGroundShadowParams(
                offsetXRatio = shift * 0.85f,
                offsetYRatio = 0f,
                scaleX = scaleShrink,
                scaleY = (scaleShrink * (1f - lift * 0.06f)).coerceIn(0.68f, 1.0f),
                alphaMultiplier = alphaFade
            )
        }
        val lightRad = (safeClamp(rimLightAngleDeg, -360f, 720f) * PI / 180.0).toFloat()
        val lightStrength = safeClamp(rimLightIntensity, 0f, 1f)

        // Shadow falls opposite the rim light direction + tracks hip sway at 0.85x
        val lightOffsetX = -cos(lightRad) * 0.14f * (0.35f + 0.65f * lightStrength)
        val lightOffsetY = sin(lightRad) * 0.04f * lightStrength

        return Pseudo3DGroundShadowParams(
            offsetXRatio = shift * 0.85f + lightOffsetX,
            offsetYRatio = lightOffsetY,
            scaleX = scaleShrink,
            scaleY = (scaleShrink * (1f - lift * 0.08f)).coerceIn(0.66f, 1.0f),
            alphaMultiplier = alphaFade
        )
    }

    /**
     * Computes deterministic parameters for the clean, true edge-only 2.5D rim highlight (`#FFE8B3`)
     * and ultra-subtle opposite far-edge `MULTIPLY` cel shadow (`#2A1F1A`).
     *
     * Returns [Pseudo3DRimLightParams.OFF] whenever `!config.enabled` or `rimLightIntensity <= 0.005f`
     * so the rim pass is skipped completely with zero `saveLayer` overhead.
     */
    fun computeRimLightParams(
        config: Pseudo3DConfig,
        baseScale: Float = 1f
    ): Pseudo3DRimLightParams {
        if (!config.enabled) return Pseudo3DRimLightParams.OFF
        val intensity = safeClamp(config.rimLightIntensity, 0f, 1f)
        if (intensity <= 0.005f) return Pseudo3DRimLightParams.OFF

        val safeScale = if (baseScale.isFinite() && baseScale > 0.05f) baseScale else 1f
        // Thin outer-edge rim stroke width: 3.6f px at 1x scale (strictly within 3f..5f px scaled to character size)
        val rimStrokePx = (3.6f * safeScale).coerceIn(3.0f * safeScale, 5.0f * safeScale)
        val lightRad = (safeClamp(config.rimLightAngleDeg, -360f, 720f) * PI / 180.0).toFloat()
        // Shift eraser silhouette inward AWAY from light (+cos, +sin) so ONLY the light-facing (-cos, -sin)
        // outer edge remains after DST_OUT — 100% zero interior wash over face, black hair, eyes, or kurta!
        val rimShiftX = cos(lightRad) * rimStrokePx
        val rimShiftY = sin(lightRad) * rimStrokePx

        return Pseudo3DRimLightParams(
            active = true,
            rimHighlightAlpha = (0.28f * intensity).coerceIn(0f, 0.30f * intensity),
            rimStrokePx = rimStrokePx,
            rimShiftX = rimShiftX,
            rimShiftY = rimShiftY,
            celShadowMaxAlpha = (0.10f * intensity).coerceIn(0f, 0.10f * intensity),
            celShadowEdgeStart = 0.80f
        )
    }

    /**
     * Zero-allocation mutable slot transform holder reused inside per-thread renderer scratch buffers.
     */
    class MutableSlotTransform {
        var dx: Float = 0f
        var dy: Float = 0f
        var scaleX: Float = 1f
        var scaleY: Float = 1f
        var rotationDeltaDeg: Float = 0f
        var brightness: Float = 1f

        fun reset() {
            dx = 0f
            dy = 0f
            scaleX = 1f
            scaleY = 1f
            rotationDeltaDeg = 0f
            brightness = 1f
        }
    }

    /**
     * Reusable zero-allocation batch output for all 10 sprite-atlas rig slots + breathing wave.
     * Eliminates 10 Pseudo3DConfig copies, 30 String allocations, 30 redundant trig calls,
     * and 11 data-class allocations per frame.
     */
    class MutableRigSlotTransforms {
        var breathChestScaleY: Float = 1f
        var breathVerticalLiftNorm: Float = 0f
        var breathShoulderLiftNorm: Float = 0f

        val head = MutableSlotTransform()
        val torso = MutableSlotTransform()
        val hairBack = MutableSlotTransform()
        val hairFront = MutableSlotTransform()
        val acc = MutableSlotTransform()
        val eyeWhite = MutableSlotTransform()
        val eyeball = MutableSlotTransform()
        val eyelid = MutableSlotTransform()
        val brow = MutableSlotTransform()
        val lip = MutableSlotTransform()

        fun reset() {
            breathChestScaleY = 1f
            breathVerticalLiftNorm = 0f
            breathShoulderLiftNorm = 0f
            head.reset()
            torso.reset()
            hairBack.reset()
            hairFront.reset()
            acc.reset()
            eyeWhite.reset()
            eyeball.reset()
            eyelid.reset()
            brow.reset()
            lip.reset()
        }
    }

    /**
     * Single-pass, zero-allocation computation of breathing wave and all 10 sprite-atlas slot transforms.
     * Mathematically identical to calling [computeBreathingWave] + 10x [computeSlotTransform].
     */
    fun fillAllRigSlotTransforms(
        angle: CharacterOrientation,
        state: Pseudo3DConfig,
        timeSec: Float,
        out: MutableRigSlotTransforms
    ) {
        if (!state.enabled) {
            out.reset()
            return
        }
        val t = if (timeSec.isFinite()) timeSec else 0f
        val headYawDeg = safeClamp(state.headYawDeg, -45f, 45f)
        val headPitchDeg = safeClamp(state.headPitchDeg, -30f, 30f)
        val bodyTurnDeg = safeClamp(state.bodyTurnDeg, -35f, 35f)
        val bodyLeanDeg = safeClamp(state.bodyLeanDeg, -20f, 20f)
        val strength = safeClamp(state.depthParallaxStrength, 0f, 1f)
        val breathAmt = safeClamp(state.breathingAmount, 0f, 1f)
        val swayAmt = safeClamp(state.secondarySwayAmount, 0f, 1f)

        // 1. Breathing wave (1 cosine call total)
        if (breathAmt > 0.001f) {
            val wave = -cos(t * TWO_PI / BREATH_PERIOD_SEC)
            out.breathChestScaleY = 1f + 0.015f * breathAmt * wave
            out.breathVerticalLiftNorm = 0.012f * breathAmt * wave
            out.breathShoulderLiftNorm = 0.010f * breathAmt * wave
        } else {
            out.breathChestScaleY = 1f
            out.breathVerticalLiftNorm = 0f
            out.breathShoulderLiftNorm = 0f
        }

        val normYaw = headYawDeg / 45f
        val absNormYaw = abs(normYaw)
        val normPitch = headPitchDeg / 30f
        val normBody = bodyTurnDeg / 35f
        val absNormBody = abs(normBody)

        val angleDepthScale = when (angle) {
            CharacterOrientation.FRONT -> 1.0f
            CharacterOrientation.THREE_QUARTER_FRONT -> 0.85f
            CharacterOrientation.SIDE -> 0.55f
            CharacterOrientation.THREE_QUARTER_BACK -> 0.75f
            CharacterOrientation.BACK -> 0.65f
        }

        val frontSway = sin((t - 0.08f) * 3.1f) * swayAmt
        val backSway = sin((t - 0.14f) * 2.7f) * swayAmt
        val maxShiftX = 0.24f * strength * angleDepthScale
        val maxShiftY = 0.14f * strength * angleDepthScale
        val yawShiftX = normYaw * maxShiftX
        val pitchShiftY = normPitch * maxShiftY

        // Head
        out.head.dx = normBody * 0.03f * strength
        out.head.dy = normPitch * 0.025f * strength - out.breathVerticalLiftNorm * 0.4f
        out.head.scaleX = (1f - 0.12f * absNormYaw * strength).coerceIn(0.75f, 1.0f)
        out.head.scaleY = 1f
        out.head.rotationDeltaDeg = 0f
        out.head.brightness = 1f

        // Torso
        out.torso.dx = normBody * 0.025f * strength
        out.torso.dy = -out.breathVerticalLiftNorm * 0.35f
        out.torso.scaleX = (1f - 0.09f * absNormBody * strength).coerceIn(0.80f, 1.0f)
        out.torso.scaleY = out.breathChestScaleY
        out.torso.rotationDeltaDeg = bodyLeanDeg * 0.35f
        out.torso.brightness = 1f

        // Back Hair (-0.45 Z)
        out.hairBack.dx = yawShiftX * -0.45f + backSway * 0.026f
        out.hairBack.dy = pitchShiftY * -0.45f
        out.hairBack.scaleX = (1f - 0.06f * absNormYaw * strength).coerceIn(0.82f, 1.0f)
        out.hairBack.scaleY = 1f
        out.hairBack.rotationDeltaDeg = backSway * 3.8f + (-normYaw * 2.5f * swayAmt)
        out.hairBack.brightness = 1f

        // Front Hair (+0.42 Z) & Accessory (+0.50 Z)
        val frontSwayDx = (frontSway * 0.018f) + (normYaw * 0.015f * swayAmt)
        val frontSwayRot = frontSway * 2.4f + (-normYaw * 1.8f * swayAmt)
        val frontScaleX = (1f - 0.08f * absNormYaw * strength).coerceIn(0.80f, 1.0f)

        out.hairFront.dx = yawShiftX * 0.42f + frontSwayDx
        out.hairFront.dy = pitchShiftY * 0.42f
        out.hairFront.scaleX = frontScaleX
        out.hairFront.scaleY = 1f
        out.hairFront.rotationDeltaDeg = frontSwayRot
        out.hairFront.brightness = 1f

        out.acc.dx = yawShiftX * 0.50f + frontSwayDx
        out.acc.dy = pitchShiftY * 0.50f
        out.acc.scaleX = frontScaleX
        out.acc.scaleY = 1f
        out.acc.rotationDeltaDeg = frontSwayRot
        out.acc.brightness = 1f

        // Eyes & Brows
        val featScaleX = (1f - 0.10f * absNormYaw * strength).coerceIn(0.78f, 1.0f)
        out.eyeWhite.dx = yawShiftX * 0.45f
        out.eyeWhite.dy = pitchShiftY * 0.45f
        out.eyeWhite.scaleX = featScaleX
        out.eyeWhite.scaleY = 1f
        out.eyeWhite.rotationDeltaDeg = 0f
        out.eyeWhite.brightness = 1f

        out.eyelid.dx = out.eyeWhite.dx
        out.eyelid.dy = out.eyeWhite.dy
        out.eyelid.scaleX = featScaleX
        out.eyelid.scaleY = 1f
        out.eyelid.rotationDeltaDeg = 0f
        out.eyelid.brightness = 1f

        out.eyeball.dx = yawShiftX * 0.52f
        out.eyeball.dy = pitchShiftY * 0.52f
        out.eyeball.scaleX = featScaleX
        out.eyeball.scaleY = 1f
        out.eyeball.rotationDeltaDeg = 0f
        out.eyeball.brightness = 1f

        out.brow.dx = yawShiftX * 0.48f
        out.brow.dy = pitchShiftY * 0.48f
        out.brow.scaleX = featScaleX
        out.brow.scaleY = 1f
        out.brow.rotationDeltaDeg = 0f
        out.brow.brightness = 1f

        // Lip (+0.58 Z)
        out.lip.dx = yawShiftX * 0.58f
        out.lip.dy = pitchShiftY * 0.58f
        out.lip.scaleX = (1f - 0.11f * absNormYaw * strength).coerceIn(0.76f, 1.0f)
        out.lip.scaleY = 1f
        out.lip.rotationDeltaDeg = 0f
        out.lip.brightness = 1f
    }

    private fun safeClamp(value: Float, minVal: Float, maxVal: Float): Float {
        if (!value.isFinite()) return 0f.coerceIn(minVal, maxVal)
        return value.coerceIn(minVal, maxVal)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
