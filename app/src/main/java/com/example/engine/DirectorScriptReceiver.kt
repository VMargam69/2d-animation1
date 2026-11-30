package com.example.engine

import android.content.Context
import com.example.model.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

enum class DirectorScriptImportMode(val label: String) {
    REPLACE_TIMELINE("Replace Timeline"),
    APPEND_SCENES("Append Scenes")
}

/**
 * Fine-grained Selective Track Import checkboxes for `.fcscript.json` import.
 * All 6 categories default to `true` for 100% backward compatibility.
 */
data class DirectorScriptTrackSelection(
    val charactersAndActing: Boolean = true,
    val cameraShots: Boolean = true,
    val backgroundsAndParallax: Boolean = true,
    val vfxWeatherAndGrading: Boolean = true,
    val audioAndDucking: Boolean = true,
    val subtitlesAndBubbles: Boolean = true
) {
    val allSelected: Boolean
        get() = charactersAndActing &&
            cameraShots &&
            backgroundsAndParallax &&
            vfxWeatherAndGrading &&
            audioAndDucking &&
            subtitlesAndBubbles

    val anySelected: Boolean
        get() = charactersAndActing ||
            cameraShots ||
            backgroundsAndParallax ||
            vfxWeatherAndGrading ||
            audioAndDucking ||
            subtitlesAndBubbles
}

data class DirectorScriptDryRunReport(
    val isValid: Boolean,
    val formatVersion: Int = 3,
    val scriptTitle: String? = null,
    val sceneCount: Int = 0,
    val totalDurationSec: Float = 0f,
    val inlineSvgCount: Int = 0,
    val customAnimationCount: Int = 0,
    val customTransitionCount: Int = 0,
    val layerCount: Int = 0,
    val clipCount: Int = 0,
    val characterClipCount: Int = 0,
    val keyframeCount: Int = 0,
    val cameraShotCount: Int = 0,
    val cameraBoxCount: Int = 0,
    val lipSyncTrackCount: Int = 0,
    val clipOperationCount: Int = 0,
    val weatherLayerCount: Int = 0,
    val vfxSceneCount: Int = 0,
    val dialogueOverlayCount: Int = 0,
    val universalKeyframeTrackCount: Int = 0,
    val universalKeyframeCount: Int = 0,
    val audioDuckingConfigured: Boolean = false,
    val requestedAspectRatio: String? = null,
    val sanitizationFixes: List<String> = emptyList(),
    val sanitizedJson: String = "",
    val errorHint: String? = null,
    val errorSnippet: String? = null,
    val warnings: List<String> = emptyList(),
    val errors: List<String> = emptyList()
)

data class DirectorScriptCompileResult(
    val project: ProjectDocument,
    val spawnedCharacters: List<CharacterRigDefinition>,
    val spawnedMediaAssets: List<LocalMediaAsset>,
    val report: DirectorScriptDryRunReport
)

/**
 * 100% Offline Director Script Receiver & Compiler (`.fcscript.json`).
 *
 * Parses, validates (dry-run), and compiles structured director scripts into fully editable
 * FrameCraft [ProjectDocument] timelines with:
 * - Inline SVG Asset Spawning (`CHARACTER`, `TREE`, `ANIMAL`, `PROP`, `BG`)
 * - Universal Custom Animations & Custom Transitions
 * - Dialogue-Driven Cinematic Auto-Focus Camera (9 [CameraShotType]s with speaker tracking & reaction cuts)
 * - Full Studio Tool execution: masking, `split`, `flipX`/`flipY`, `duplicate`, `delete`, `speed`,
 *   `trim`, curved Bezier `motionPath`, custom `cubicBezier`, `IK Pose`, auto audio-driven lip-sync
 *   (`lipSyncAudioId` via [AudioWaveformExtractor]), VFX, colour grading, aspect ratio, and
 *   layer properties (`zIndex`, `visible`, `locked`, `blendMode`, `parentLayerId`).
 */
object DirectorScriptReceiver {

    // ────────────────────────── Script JSON Schema DTOs ──────────────────────────

    data class ScriptDocumentDto(
        val format: String? = null,
        val schemaVersion: Int? = 3,
        val projectName: String? = null,
        val ratio: String? = null,
        val aspectRatio: String? = null,
        val fps: Int? = null,
        val inlineSvgAssets: List<ScriptInlineSvgDto>? = null,
        val customAnimations: Map<String, ScriptCustomAnimationDto>? = null,
        val customTransitions: Map<String, ScriptCustomTransitionDto>? = null,
        val audioDucking: ScriptAudioDuckingDto? = null,
        val keyframeTracks: List<ScriptUniversalKeyframeTrackDto>? = null,
        val scenes: List<ScriptSceneDto>? = null
    )

    data class ScriptUniversalMotionPathDto(
        val controlPoints: List<ScriptPointDto>? = null,
        val points: List<ScriptPointDto>? = null,
        val autoOrientToPath: Boolean? = false,
        val orientOffsetDeg: Float? = 0f
    )

    data class ScriptUniversalKeyframeDto(
        val frame: Int? = null,
        val tSec: Float? = null,
        val value: Float? = null,
        val floatValue: Float? = null,
        val vec2: List<Float>? = null,
        val x: Float? = null,
        val y: Float? = null,
        val colorHex: String? = null,
        val boolValue: Boolean? = null,
        val stringValue: String? = null,
        val curve: String? = null,
        val easing: String? = null,
        val cubicBezier: List<Float>? = null,
        val springStiffness: Float? = null,
        val springDamping: Float? = null
    )

    data class ScriptUniversalKeyframeTrackDto(
        val id: String? = null,
        val targetId: String? = null,
        val propertyPath: String? = null,
        val domain: String? = null,
        val valueType: String? = null,
        val loopMode: String? = null,
        val enabled: Boolean? = true,
        val motionPath: ScriptUniversalMotionPathDto? = null,
        val motionPoints: List<ScriptPointDto>? = null,
        val autoOrientToPath: Boolean? = null,
        val orientOffsetDeg: Float? = null,
        val keyframes: List<ScriptUniversalKeyframeDto>? = null
    )

    data class ScriptAudioDuckingDto(
        val duckingEnabled: Boolean? = null,
        val duckTargetVolume: Float? = null,
        val attackMs: Int? = null,
        val releaseMs: Int? = null,
        val voiceThreshold: Float? = null
    )

    data class ScriptWeatherLayerDto(
        val enabled: Boolean? = true,
        val style: String? = null,
        val density: Float? = 0.6f,
        val windSpeed: Float? = 0.5f,
        val windAngleDeg: Float? = 12f,
        val sizeScale: Float? = 1.0f,
        val opacity: Float? = 0.78f,
        val startSec: Float? = 0f,
        val endSec: Float? = -1f,
        val seed: Int? = 104729
    )

    data class ScriptDialogueOverlayDto(
        val id: String? = null,
        val speakerCharacterId: String? = null,
        val speakerClipId: String? = null,
        val speakerName: String? = null,
        val text: String? = null,
        val language: String? = "en",
        val startSec: Float? = null,
        val endSec: Float? = null,
        val startFrame: Int? = null,
        val endFrame: Int? = null,
        val showSpeechBubble: Boolean? = null,
        val showSubtitle: Boolean? = null,
        val bubbleStyle: String? = null,
        val bubbleFillHex: String? = null,
        val textColorHex: String? = null,
        val subtitleBgHex: String? = null,
        val subtitleTextHex: String? = null
    )

    data class ScriptInlineSvgDto(
        val id: String? = null,
        val name: String? = null,
        val type: String? = "PROP",
        val viewBox: String? = "0 0 256 256",
        val svgXml: String? = null
    )

    data class ScriptCustomAnimKeyframeDto(
        val t: Float = 0f,
        val dx: Float = 0f,
        val dy: Float = 0f,
        val rotation: Float = 0f,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val opacity: Float = 1f,
        val cubicBezier: List<Float>? = null
    )

    data class ScriptCustomAnimTrackDto(
        val targetNodeId: String? = null,
        val keyframes: List<ScriptCustomAnimKeyframeDto>? = null
    )

    data class ScriptCustomAnimationDto(
        val durationSec: Float? = 1.0f,
        val loopMode: String? = "LOOP",
        val tracks: List<ScriptCustomAnimTrackDto>? = null
    )

    data class ScriptCustomTransitionTransformDto(
        val dx: Float = 0f,
        val dy: Float = 0f,
        val scale: Float = 1f,
        val rotation: Float = 0f,
        val alpha: Float = 1f
    )

    data class ScriptCustomTransitionFlashDto(
        val colorHex: String? = "#FFFFFF",
        val peakAlpha: Float = 0f
    )

    data class ScriptCustomTransitionDto(
        val durationSec: Float? = 0.6f,
        val clipPathType: String? = "WIPE_ANGLE",
        val angleDeg: Float = 0f,
        val customSvgPath: String? = null,
        val outgoing: ScriptCustomTransitionTransformDto? = null,
        val incoming: ScriptCustomTransitionTransformDto? = null,
        val flashOverlay: ScriptCustomTransitionFlashDto? = null,
        val cubicBezier: List<Float>? = null
    )

    data class ScriptVfxDto(
        val particleType: String? = null,
        val style: String? = null,
        val intensity: Float? = 0.65f,
        val speed: Float? = 1.0f,
        val lightingMood: String? = null,
        val vignette: Float? = 0f,
        val cameraShake: Float? = 0f
    )

    data class ScriptLayerDto(
        val id: String? = null,
        val name: String? = null,
        val type: String? = null,
        val zIndex: Int? = null,
        val visible: Boolean? = true,
        val locked: Boolean? = false,
        val blendMode: String? = "NORMAL",
        val parentLayerId: String? = null,
        val colorHex: String? = null,
        val parallaxDepth: Float? = null
    )

    data class ScriptMaskDto(
        val type: String? = "NONE",
        val radius: Float? = 0.46f,
        val centerX: Float? = 0f,
        val centerY: Float? = 0f,
        val width: Float? = 0.72f,
        val height: Float? = 0.72f,
        val feather: Float? = 0f,
        val invert: Boolean? = false
    )

    data class ScriptTearsDto(
        val style: String? = "OFF",
        val intensity: Float? = 0.75f,
        val speed: Float? = 1.0f
    )

    data class ScriptShadowDto(
        val enabled: Boolean? = true,
        val mode: String? = "GROUND_ELLIPSE",
        val opacity: Float? = 0.42f,
        val softness: Float? = 0.45f,
        val scaleX: Float? = 1.0f,
        val scaleY: Float? = 0.32f,
        val offsetX: Float? = 0f,
        val offsetY: Float? = 0f,
        val colorHex: String? = "#0B101B"
    )

    data class ScriptColorAdjustDto(
        val brightness: Float? = 0f,
        val contrast: Float? = 1f,
        val saturation: Float? = 1f,
        val hueDeg: Float? = 0f,
        val warmth: Float? = 0f
    )

    data class ScriptPseudo3DDto(
        val enabled: Boolean? = null,
        val preset: String? = null,
        val headYawDeg: Float? = null,
        val headPitchDeg: Float? = null,
        val bodyTurnDeg: Float? = null,
        val bodyLeanDeg: Float? = null,
        val depthParallaxStrength: Float? = null,
        val breathingAmount: Float? = null,
        val secondarySwayAmount: Float? = null,
        val depthShadingStrength: Float? = null,
        val rimLightIntensity: Float? = null,
        val rimLightAngleDeg: Float? = null,
        val autoDriveFromAnimation: Boolean? = null,
        val autoAngleSwap: Boolean? = null
    )

    data class ScriptPointDto(
        val x: Float = 0.5f,
        val y: Float = 0.5f
    )

    data class ScriptIkPoseDto(
        val headNod: Float = 0f,
        val torsoTilt: Float = 0f,
        val leftArm: Float = 0f,
        val leftForearm: Float = 0f,
        val rightArm: Float = 0f,
        val rightForearm: Float = 0f,
        val leftLeg: Float = 0f,
        val leftKnee: Float = 0f,
        val rightLeg: Float = 0f,
        val rightKnee: Float = 0f
    )

    data class ScriptKeyframeDto(
        val frame: Int? = null,
        val tSec: Float? = null,
        val x: Float? = null,
        val y: Float? = null,
        val rotation: Float? = null,
        val scaleX: Float? = null,
        val scaleY: Float? = null,
        val opacity: Float? = null,
        val easing: String? = null,
        val cubicBezier: List<Float>? = null,
        val expression: String? = null,
        val facialPresetId: String? = null,
        val mouthShape: String? = null,
        val eyeShape: String? = null,
        val eyebrowShape: String? = null,
        val handPose: String? = null,
        val armGesture: String? = null,
        val blink: Boolean? = null,
        val ikPose: ScriptIkPoseDto? = null,
        val enforceJointLimits: Boolean? = null,
        val savedPoseId: String? = null
    )

    data class ScriptClipOperationDto(
        val op: String? = null,
        val targetClipId: String? = null,
        val targetLayerId: String? = null,
        val newLayerId: String? = null,
        val zOrderAction: String? = null,
        val newCharacterId: String? = null,
        val newImageAssetId: String? = null,
        val tears: ScriptTearsDto? = null,
        val shadow: ScriptShadowDto? = null,
        val colorAdjust: ScriptColorAdjustDto? = null,
        val mask: ScriptMaskDto? = null,
        val pseudo3d: ScriptPseudo3DDto? = null,
        val pseudo3D: ScriptPseudo3DDto? = null,
        val atSec: Float? = null,
        val atFrame: Int? = null,
        val enabled: Boolean? = null,
        val offsetSec: Float? = null,
        val newClipId: String? = null,
        val multiplier: Float? = null,
        val startSec: Float? = null,
        val durationSec: Float? = null,
        val audioTrimStartMs: Long? = null,
        val audioTrimEndMs: Long? = null
    )

    data class ScriptClipDto(
        val id: String? = null,
        val layerId: String? = null,
        val name: String? = null,
        val startSec: Float? = null,
        val startFrame: Int? = null,
        val durationSec: Float? = null,
        val durationFrames: Int? = null,
        val characterId: String? = null,
        val inlineSvgAssetId: String? = null,
        val imageAssetId: String? = null,
        val audioAssetId: String? = null,
        val lipSyncAudioId: String? = null,
        val customAnimationId: String? = null,
        val orientation: String? = null,
        val animationPreset: String? = null,
        val fullBodyAnimationId: String? = null,
        val armGesturePreset: String? = null,
        val armGesture: String? = null,
        val facialExpression: String? = null,
        val facialOverridesEnabled: Boolean? = null,
        val mouthShapeOverride: String? = null,
        val eyeShapeOverride: String? = null,
        val eyebrowShapeOverride: String? = null,
        val handPose: String? = null,
        val modularExpressionId: String? = null,
        val modularHandId: String? = null,
        val modularLegId: String? = null,
        val speakingMode: String? = null,
        val eyeblinkMode: String? = null,
        val enforceJointLimits: Boolean? = null,
        val propType: String? = null,
        val propAttachment: String? = null,
        val propSwayEnabled: Boolean? = null,
        val propSwayStrength: Float? = null,
        val propSwayStiffness: Float? = null,
        val propSwayDamping: Float? = null,
        val propSwayMaxAngleDeg: Float? = null,
        val parallaxDepth: Float? = null,
        val speed: Float? = null,
        val loopAnimation: Boolean? = true,
        val transitionIn: String? = null,
        val transitionOut: String? = null,
        val flipX: Boolean? = null,
        val flipY: Boolean? = null,
        val mask: ScriptMaskDto? = null,
        val tears: ScriptTearsDto? = null,
        val shadow: ScriptShadowDto? = null,
        val colorAdjust: ScriptColorAdjustDto? = null,
        val adjust: ScriptColorAdjustDto? = null,
        val pseudo3d: ScriptPseudo3DDto? = null,
        val pseudo3D: ScriptPseudo3DDto? = null,
        val motionPath: List<ScriptPointDto>? = null,
        val textContent: String? = null,
        val textColorHex: String? = null,
        val textBubbleStyle: String? = null,
        val shapeKind: String? = null,
        val shapeFillHex: String? = null,
        val audioTrimStartMs: Long? = null,
        val audioTrimEndMs: Long? = null,
        val audioTrackRole: String? = null,
        val audioVolume: Float? = null,
        val depthOrder: Int? = 0,
        val keyframes: List<ScriptKeyframeDto>? = null
    )

    data class ScriptCameraShotDto(
        val tSec: Float? = null,
        val frame: Int? = null,
        val durationSec: Float? = null,
        val shotType: String? = null,
        val focusTargetCharacterId: String? = null,
        val focusTargetClipId: String? = null,
        val secondaryTargetCharacterId: String? = null,
        val x: Float? = null,
        val y: Float? = null,
        val zoom: Float? = null,
        val rotation: Float? = null,
        val easing: String? = null,
        val cubicBezier: List<Float>? = null,
        val shakeIntensity: Float? = null
    )

    data class ScriptCameraBoxDto(
        val id: String? = null,
        val label: String? = null,
        val startSec: Float? = null,
        val endSec: Float? = null,
        val startFrame: Int? = null,
        val endFrame: Int? = null,
        val centerX: Float? = null,
        val centerY: Float? = null,
        val x: Float? = null,
        val y: Float? = null,
        val zoom: Float? = null,
        val rotation: Float? = null,
        val easing: String? = null,
        val cubicBezier: List<Float>? = null
    )

    data class ScriptSceneDto(
        val name: String? = null,
        val durationSec: Float? = null,
        val durationFrames: Int? = null,
        val backgroundColorHex: String? = null,
        val backgroundAssetId: String? = null,
        val colourGrading: String? = null,
        val colorGrading: String? = null,
        val vfx: ScriptVfxDto? = null,
        val weatherLayers: List<ScriptWeatherLayerDto>? = null,
        val dialogueOverlays: List<ScriptDialogueOverlayDto>? = null,
        val customTransitionInId: String? = null,
        val customTransitionOutId: String? = null,
        val layers: List<ScriptLayerDto>? = null,
        val clips: List<ScriptClipDto>? = null,
        val clipOperations: List<ScriptClipOperationDto>? = null,
        val cameraShots: List<ScriptCameraShotDto>? = null,
        val cameraBoxes: List<ScriptCameraBoxDto>? = null,
        val keyframeTracks: List<ScriptUniversalKeyframeTrackDto>? = null
    )

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    /**
     * Auto-sanitizes messy LLM output (markdown fences, prose, comments, trailing commas)
     * before parsing and dry-run validating `.fcscript.json` without mutating the project.
     */
    fun validateAndDryRun(
        scriptJson: String,
        existingCharacters: List<CharacterRigDefinition>,
        existingMediaAssets: List<LocalMediaAsset>
    ): Pair<ScriptDocumentDto?, DirectorScriptDryRunReport> {
        val rawTrimmed = scriptJson.trim()
        if (rawTrimmed.isEmpty()) {
            return null to DirectorScriptDryRunReport(
                isValid = false,
                errors = listOf("Director script JSON is empty.")
            )
        }

        val sanitization = DirectorScriptJsonSanitizer.sanitizeLlmJson(rawTrimmed)
        val cleaned = sanitization.sanitizedJson
        if (cleaned.isEmpty()) {
            return null to DirectorScriptDryRunReport(
                isValid = false,
                sanitizationFixes = sanitization.fixesApplied,
                errors = listOf("No JSON object found in input."),
                errorHint = "Ensure the pasted text contains a `{ ... }` `.fcscript.json` object."
            )
        }

        val parsed = runCatching {
            moshi.adapter(ScriptDocumentDto::class.java).fromJson(cleaned)
        }.getOrElse { err ->
            val (hint, snippet) = DirectorScriptJsonSanitizer.extractErrorDiagnostics(cleaned, err)
            return null to DirectorScriptDryRunReport(
                isValid = false,
                sanitizationFixes = sanitization.fixesApplied,
                sanitizedJson = cleaned,
                errorHint = hint,
                errorSnippet = snippet,
                errors = listOf("Invalid JSON syntax: ${err.message ?: "unable to parse"}")
            )
        } ?: return null to DirectorScriptDryRunReport(
            isValid = false,
            sanitizationFixes = sanitization.fixesApplied,
            sanitizedJson = cleaned,
            errorHint = "Root JSON value must be an object `{ ... }`.",
            errors = listOf("JSON parsed to null document.")
        )

        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()

        val inlineSvgs = parsed.inlineSvgAssets.orEmpty()
        val inlineIds = HashSet<String>()
        var validInlineCount = 0
        for ((idx, svgDto) in inlineSvgs.withIndex()) {
            val id = svgDto.id?.takeIf { it.isNotBlank() }
            if (id == null) {
                warnings.add("inlineSvgAssets[$idx] missing 'id' — will be skipped.")
                continue
            }
            val xml = svgDto.svgXml.orEmpty()
            val check = InlineSvgAssetSpawner.sanitizeSvgXml(xml, svgDto.viewBox ?: "0 0 256 256")
            if (!check.isValid) {
                warnings.add("inlineSvgAssets['$id'] rejected: ${check.errorMessage}")
            } else {
                inlineIds.add(id)
                validInlineCount++
            }
        }

        val customAnims = parsed.customAnimations.orEmpty()
        val customTrans = parsed.customTransitions.orEmpty()
        val scenes = parsed.scenes.orEmpty()
        val docUniversalTracks = parsed.keyframeTracks.orEmpty()
        if (scenes.isEmpty() && validInlineCount == 0 && customAnims.isEmpty() && customTrans.isEmpty() && docUniversalTracks.isEmpty()) {
            errors.add("Script contains no scenes, inline SVGs, custom animations, custom transitions, or universal keyframeTracks.")
        }

        val knownCharIds = existingCharacters.map { it.id }.toSet() + inlineIds
        val knownAssetIds = existingMediaAssets.map { it.id }.toSet() + inlineIds

        val resolvedFps = (parsed.fps ?: 24).coerceIn(12, 60)
        var totalDurationSec = 0f
        var totalLayers = 0
        var totalClips = 0
        var totalCharacterClips = 0
        var totalKeyframes = 0
        var totalCameraShots = 0
        var totalCameraBoxes = 0
        var totalLipSync = 0
        var totalOps = 0
        var totalWeatherLayers = 0
        var totalVfxScenes = 0
        var totalDialogueOverlays = 0
        var totalUniversalTracks = 0
        var totalUniversalKeyframes = 0

        fun validateUniversalTracks(tracks: List<ScriptUniversalKeyframeTrackDto>, scopeLabel: String) {
            for ((tIdx, tDto) in tracks.withIndex()) {
                val tid = tDto.targetId?.trim()
                val prop = tDto.propertyPath?.trim()
                val kfs = tDto.keyframes.orEmpty()
                if (tid.isNullOrBlank() || prop.isNullOrBlank()) {
                    warnings.add("$scopeLabel keyframeTracks[$tIdx] missing targetId or propertyPath — will be skipped.")
                    continue
                }
                if (kfs.isEmpty()) {
                    warnings.add("$scopeLabel keyframeTracks['$tid.$prop'] has no keyframes — will be skipped.")
                    continue
                }
                totalUniversalTracks++
                totalUniversalKeyframes += kfs.size
            }
        }
        validateUniversalTracks(docUniversalTracks, "Document")

        for ((sIdx, scene) in scenes.withIndex()) {
            val sceneSec = scene.durationSec
                ?: scene.durationFrames?.let { it.toFloat() / resolvedFps.toFloat() }
                ?: 6.0f
            totalDurationSec += sceneSec.coerceAtLeast(0.5f)
            totalLayers += scene.layers.orEmpty().size
            val clips = scene.clips.orEmpty()
            totalClips += clips.size
            totalOps += scene.clipOperations.orEmpty().size
            val boxesCount = scene.cameraBoxes.orEmpty().size
            totalCameraBoxes += boxesCount
            totalCameraShots += scene.cameraShots.orEmpty().size + boxesCount
            val weatherCount = scene.weatherLayers.orEmpty().size
            totalWeatherLayers += weatherCount
            val hasSceneVfx = weatherCount > 0 ||
                !scene.colourGrading.isNullOrBlank() ||
                !scene.colorGrading.isNullOrBlank() ||
                !scene.vfx?.particleType.isNullOrBlank() ||
                !scene.vfx?.style.isNullOrBlank() ||
                !scene.vfx?.lightingMood.isNullOrBlank()
            if (hasSceneVfx) totalVfxScenes++
            totalDialogueOverlays += scene.dialogueOverlays.orEmpty().size
            validateUniversalTracks(scene.keyframeTracks.orEmpty(), "Scene ${sIdx + 1}")
            for (clip in clips) {
                totalKeyframes += max(1, clip.keyframes.orEmpty().size)
                if (!clip.characterId.isNullOrBlank()) totalCharacterClips++
                if (!clip.lipSyncAudioId.isNullOrBlank()) totalLipSync++
                val cid = clip.characterId
                if (!cid.isNullOrBlank() && cid !in knownCharIds) {
                    warnings.add("Scene ${sIdx + 1}: characterId '$cid' not found — will fall back to first available character.")
                }
                val bgId = clip.imageAssetId
                if (!bgId.isNullOrBlank() && bgId !in knownAssetIds) {
                    warnings.add("Scene ${sIdx + 1}: imageAssetId '$bgId' not found in library.")
                }
                val animId = clip.customAnimationId
                if (!animId.isNullOrBlank() && animId !in customAnims.keys) {
                    warnings.add("Scene ${sIdx + 1}: customAnimationId '$animId' not defined in customAnimations{}.")
                }
            }
            val transIn = scene.customTransitionInId
            if (!transIn.isNullOrBlank() && transIn !in customTrans.keys) {
                warnings.add("Scene ${sIdx + 1}: customTransitionInId '$transIn' not defined in customTransitions{}.")
            }
            val transOut = scene.customTransitionOutId
            if (!transOut.isNullOrBlank() && transOut !in customTrans.keys) {
                warnings.add("Scene ${sIdx + 1}: customTransitionOutId '$transOut' not defined in customTransitions{}.")
            }
        }

        val reqRatio = parsed.ratio ?: parsed.aspectRatio
        if (!reqRatio.isNullOrBlank() && StudioCapabilityRegistry.resolveAspectRatio(reqRatio) == null) {
            warnings.add("Unknown aspect ratio '$reqRatio' — keeping current project aspect ratio.")
        }

        val resolvedTitle = parsed.projectName?.takeIf { it.isNotBlank() }
            ?: scenes.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: "Director Script"

        val report = DirectorScriptDryRunReport(
            isValid = errors.isEmpty(),
            formatVersion = parsed.schemaVersion ?: 3,
            scriptTitle = resolvedTitle,
            sceneCount = scenes.size,
            totalDurationSec = ((totalDurationSec * 10f).roundToInt() / 10f),
            inlineSvgCount = validInlineCount,
            customAnimationCount = customAnims.size,
            customTransitionCount = customTrans.size,
            layerCount = totalLayers,
            clipCount = totalClips,
            characterClipCount = totalCharacterClips,
            keyframeCount = totalKeyframes,
            cameraShotCount = totalCameraShots,
            cameraBoxCount = totalCameraBoxes,
            lipSyncTrackCount = totalLipSync,
            clipOperationCount = totalOps,
            weatherLayerCount = totalWeatherLayers,
            vfxSceneCount = totalVfxScenes,
            dialogueOverlayCount = totalDialogueOverlays,
            universalKeyframeTrackCount = totalUniversalTracks,
            universalKeyframeCount = totalUniversalKeyframes,
            audioDuckingConfigured = parsed.audioDucking != null,
            requestedAspectRatio = reqRatio,
            sanitizationFixes = sanitization.fixesApplied,
            sanitizedJson = cleaned,
            errorHint = if (errors.isNotEmpty()) "Ensure at least one scene, inline SVG, custom animation, transition, or keyframeTrack is provided." else null,
            warnings = warnings,
            errors = errors
        )
        return parsed to report
    }

    /** Convenience helper for 1-tap "Copy Fix Prompt for AI" when validation fails. */
    fun buildErrorFixPrompt(rawInput: String, report: DirectorScriptDryRunReport): String =
        DirectorScriptJsonSanitizer.buildErrorFixPrompt(
            rawInput = rawInput,
            errors = report.errors,
            errorHint = report.errorHint,
            errorSnippet = report.errorSnippet
        )

    /**
     * Compiles a validated `.fcscript.json` document into [currentProject], spawning any inline
     * SVG assets, storing custom animations & transitions, executing all studio clip operations,
     * auto-generating lip-sync mouth keyframes from audio waveforms, and compiling dialogue-driven
     * cinematic camera shots.
     */
    fun compileIntoProject(
        context: Context?,
        scriptJson: String,
        currentProject: ProjectDocument,
        existingCharacters: List<CharacterRigDefinition>,
        existingMediaAssets: List<LocalMediaAsset>,
        importMode: DirectorScriptImportMode,
        trackSelection: DirectorScriptTrackSelection = DirectorScriptTrackSelection(),
        waveformProvider: (audioPath: String) -> AudioWaveformData? = { path ->
            runCatching { AudioWaveformExtractor.getCached(path) }.getOrNull()
                ?: java.io.File(path).takeIf { it.exists() }?.let { AudioWaveformExtractor.parseWavWaveform(it, 240) }
        }
    ): Result<DirectorScriptCompileResult> {
        if (!trackSelection.anySelected) {
            return Result.failure(IllegalArgumentException("Select at least one track category to import."))
        }
        val (dto, report) = validateAndDryRun(scriptJson, existingCharacters, existingMediaAssets)
        if (dto == null || !report.isValid) {
            return Result.failure(IllegalArgumentException(report.errors.firstOrNull() ?: "Invalid director script"))
        }

        val fps = (dto.fps ?: currentProject.fps).coerceIn(12, 60)
        val requestedRatio = StudioCapabilityRegistry.resolveAspectRatio(dto.ratio ?: dto.aspectRatio)
        val newRatio = requestedRatio ?: currentProject.aspectRatioPreset
        val newWidth = if (requestedRatio != null) requestedRatio.defaultWidth else currentProject.width
        val newHeight = if (requestedRatio != null) requestedRatio.defaultHeight else currentProject.height

        // 1. Spawn & persist Inline SVG Assets
        val mergedInlineSvgs = LinkedHashMap(currentProject.inlineSvgAssets)
        val spawnedCharacters = mutableListOf<CharacterRigDefinition>()
        val spawnedMediaAssets = mutableListOf<LocalMediaAsset>()

        for (svgDto in dto.inlineSvgAssets.orEmpty()) {
            val id = svgDto.id?.takeIf { it.isNotBlank() } ?: continue
            val xml = svgDto.svgXml ?: continue
            val assetType = parseEnumIgnoreCase<InlineSvgAssetType>(svgDto.type) ?: InlineSvgAssetType.PROP
            val rawDef = InlineSvgAssetDef(
                id = id,
                type = assetType,
                viewBox = svgDto.viewBox ?: "0 0 256 256",
                svgXml = xml
            )
            val persisted = InlineSvgAssetSpawner.spawnAndPersist(context, rawDef) ?: continue
            mergedInlineSvgs[id] = persisted

            if (assetType == InlineSvgAssetType.CHARACTER) {
                spawnedCharacters.add(InlineSvgAssetSpawner.buildCharacterRigFromInlineSvg(persisted, svgDto.name))
            } else {
                val mediaType = if (assetType == InlineSvgAssetType.BG) MediaAssetType.BACKGROUND else MediaAssetType.SVG
                spawnedMediaAssets.add(
                    LocalMediaAsset(
                        id = id,
                        name = svgDto.name?.takeIf { it.isNotBlank() } ?: id,
                        category = assetType.displayName,
                        type = mediaType,
                        localFilePath = persisted.localSvgPath,
                        mimeType = "image/svg+xml",
                        isBundled = false
                    )
                )
            }
        }

        // 2. Compile Custom Animations
        val mergedCustomAnims = LinkedHashMap(currentProject.customAnimations)
        for ((animId, animDto) in dto.customAnimations.orEmpty()) {
            if (animId.isBlank()) continue
            val loopMode = parseEnumIgnoreCase<CustomAnimLoopMode>(animDto.loopMode) ?: CustomAnimLoopMode.LOOP
            val tracks = animDto.tracks.orEmpty().mapNotNull { tDto ->
                val targetId = tDto.targetNodeId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val kfs = tDto.keyframes.orEmpty().map { k ->
                    CustomAnimKeyframe(
                        t = k.t.coerceIn(0f, 1f),
                        dx = k.dx,
                        dy = k.dy,
                        rotation = k.rotation,
                        scaleX = k.scaleX.coerceIn(0.05f, 8f),
                        scaleY = k.scaleY.coerceIn(0.05f, 8f),
                        opacity = k.opacity.coerceIn(0f, 1f),
                        cubicBezier = k.cubicBezier?.takeIf { it.size >= 4 } ?: listOf(0.42f, 0f, 0.58f, 1f)
                    )
                }.sortedBy { it.t }
                if (kfs.isEmpty()) null else CustomAnimTrack(targetNodeId = targetId, keyframes = kfs)
            }
            if (tracks.isNotEmpty()) {
                mergedCustomAnims[animId] = CustomAnimationDef(
                    id = animId,
                    durationSec = (animDto.durationSec ?: 1.0f).coerceIn(0.08f, 120f),
                    loopMode = loopMode,
                    tracks = tracks
                )
            }
        }

        // 3. Compile Custom Transitions
        val mergedCustomTrans = LinkedHashMap(currentProject.customTransitions)
        for ((transId, tDto) in dto.customTransitions.orEmpty()) {
            if (transId.isBlank()) continue
            val clipType = parseEnumIgnoreCase<CustomTransitionClipType>(tDto.clipPathType)
                ?: CustomTransitionClipType.WIPE_ANGLE
            mergedCustomTrans[transId] = CustomTransitionDef(
                id = transId,
                durationSec = (tDto.durationSec ?: 0.6f).coerceIn(0.1f, 8f),
                clipPathType = clipType,
                angleDeg = tDto.angleDeg,
                customSvgPath = tDto.customSvgPath,
                outgoing = tDto.outgoing?.let {
                    CustomTransitionTransform(it.dx, it.dy, it.scale, it.rotation, it.alpha)
                } ?: CustomTransitionTransform(),
                incoming = tDto.incoming?.let {
                    CustomTransitionTransform(it.dx, it.dy, it.scale, it.rotation, it.alpha)
                } ?: CustomTransitionTransform(),
                flashOverlay = tDto.flashOverlay?.let {
                    CustomTransitionFlash(it.colorHex ?: "#FFFFFF", it.peakAlpha.coerceIn(0f, 1f))
                },
                cubicBezier = tDto.cubicBezier?.takeIf { it.size >= 4 } ?: listOf(0.42f, 0f, 0.58f, 1f)
            )
        }

        // Build lookup tables across existing + newly spawned assets
        val allCharacters = existingCharacters + spawnedCharacters
        val charactersById = allCharacters.associateBy { it.id }
        val allMediaAssets = existingMediaAssets + spawnedMediaAssets
        val mediaById = allMediaAssets.associateBy { it.id }

        // Map existing timeline audio clips by id so lipSyncAudioId can reference them too
        val existingAudioPathById = HashMap<String, String>()
        for (scene in currentProject.scenes) {
            for (clip in scene.clips) {
                if (!clip.audioPath.isNullOrBlank()) {
                    existingAudioPathById[clip.id] = clip.audioPath
                }
            }
        }
        for (asset in allMediaAssets) {
            if (asset.type == MediaAssetType.AUDIO && !asset.localFilePath.isNullOrBlank()) {
                existingAudioPathById[asset.id] = asset.localFilePath
            }
        }

        // 4. Compile Scenes
        val compiledScenes = mutableListOf<AnimationScene>()
        val baseSceneIndex = if (importMode == DirectorScriptImportMode.APPEND_SCENES) currentProject.scenes.size else 0

        for ((idx, sceneDto) in dto.scenes.orEmpty().withIndex()) {
            val sceneDurationFrames = (sceneDto.durationFrames
                ?: sceneDto.durationSec?.let { (it * fps).roundToInt() }
                ?: 144).coerceIn(12, fps * 300)

            // Resolve background asset
            val bgAsset = sceneDto.backgroundAssetId?.let { mediaById[it] }
            val bgInline = sceneDto.backgroundAssetId?.let { mergedInlineSvgs[it] }

            // Resolve VFX & colour grading
            val vfxDto = sceneDto.vfx
            val mood = parseEnumIgnoreCase<SceneLightingMood>(
                sceneDto.colourGrading ?: sceneDto.colorGrading ?: vfxDto?.lightingMood
            ) ?: SceneLightingMood.NONE
            val particle = parseEnumIgnoreCase<SceneParticleType>(
                vfxDto?.particleType ?: vfxDto?.style
            ) ?: SceneParticleType.NONE
            var sceneVfx = SceneVfxConfig(
                particleType = particle,
                particleIntensity = (vfxDto?.intensity ?: 0.65f).coerceIn(0f, 1f),
                particleSpeed = (vfxDto?.speed ?: 1.0f).coerceIn(0.2f, 3f),
                lightingMood = mood,
                vignetteIntensity = (vfxDto?.vignette ?: 0f).coerceIn(0f, 1f),
                cameraShakeIntensity = (vfxDto?.cameraShake ?: 0f).coerceIn(0f, 1f)
            )

            // Build layers (preserving zIndex, visible, locked, blendMode, parentLayerId)
            val layersById = LinkedHashMap<String, AnimationLayer>()
            sceneDto.layers.orEmpty()
                .sortedBy { it.zIndex ?: 0 }
                .forEachIndexed { lIdx, lDto ->
                    val layerType = parseEnumIgnoreCase<LayerType>(lDto.type) ?: LayerType.IMAGE
                    val layerId = lDto.id?.takeIf { it.isNotBlank() } ?: "layer_${idx}_$lIdx"
                    layersById[layerId] = AnimationLayer(
                        id = layerId,
                        name = lDto.name?.takeIf { it.isNotBlank() } ?: layerType.displayName,
                        type = layerType,
                        isVisible = lDto.visible ?: true,
                        isLocked = lDto.locked ?: false,
                        colorHex = lDto.colorHex ?: layerType.defaultColorHex,
                        orderIndex = lDto.zIndex ?: lIdx,
                        blendMode = parseEnumIgnoreCase<LayerBlendMode>(lDto.blendMode) ?: LayerBlendMode.NORMAL,
                        parentLayerId = lDto.parentLayerId,
                        parallaxDepth = ParallaxCameraMath.clampDepth(lDto.parallaxDepth ?: 1.0f)
                    )
                }

            // Ensure helper to auto-create layer if a clip references an undeclared layerId
            fun ensureLayer(requestedLayerId: String?, inferredType: LayerType, clipName: String): String {
                if (!requestedLayerId.isNullOrBlank() && layersById.containsKey(requestedLayerId)) {
                    return requestedLayerId
                }
                val newId = requestedLayerId?.takeIf { it.isNotBlank() } ?: "layer_${UUID.randomUUID().toString().take(8)}"
                layersById[newId] = AnimationLayer(
                    id = newId,
                    name = clipName.ifBlank { inferredType.displayName },
                    type = inferredType,
                    orderIndex = layersById.size
                )
                return newId
            }

            // Compile clips
            val clips = mutableListOf<TimelineClip>()
            for ((cIdx, cDto) in sceneDto.clips.orEmpty().withIndex()) {
                val clipId = cDto.id?.takeIf { it.isNotBlank() } ?: "clip_${idx}_$cIdx"
                val inferredType = inferClipLayerType(cDto, mergedInlineSvgs)
                val clipName = cDto.name?.takeIf { it.isNotBlank() }
                    ?: cDto.characterId?.let { charactersById[it]?.name }
                    ?: cDto.inlineSvgAssetId
                    ?: "Clip ${cIdx + 1}"
                val layerId = ensureLayer(cDto.layerId, inferredType, clipName)
                if (cDto.parallaxDepth != null) {
                    val existingLayer = layersById[layerId]
                    if (existingLayer != null) {
                        layersById[layerId] = existingLayer.copy(
                            parallaxDepth = ParallaxCameraMath.clampDepth(cDto.parallaxDepth)
                        )
                    }
                }

                val startFrame = (cDto.startFrame
                    ?: cDto.startSec?.let { (it * fps).roundToInt() }
                    ?: 0).coerceIn(0, sceneDurationFrames - 1)
                val durationFrames = (cDto.durationFrames
                    ?: cDto.durationSec?.let { (it * fps).roundToInt() }
                    ?: (sceneDurationFrames - startFrame)).coerceIn(4, sceneDurationFrames)

                val resolvedCharId = when {
                    !cDto.characterId.isNullOrBlank() && charactersById.containsKey(cDto.characterId) -> cDto.characterId
                    inferredType == LayerType.CHARACTER -> allCharacters.firstOrNull()?.id
                    else -> null
                }

                val inlineId = cDto.inlineSvgAssetId?.takeIf { mergedInlineSvgs.containsKey(it) }
                val imgAsset = cDto.imageAssetId?.let { mediaById[it] }
                val audioAsset = cDto.audioAssetId?.let { mediaById[it] }
                val resolvedAudioPath = audioAsset?.localFilePath
                    ?: cDto.audioAssetId?.let { existingAudioPathById[it] }
                if (!resolvedAudioPath.isNullOrBlank()) {
                    existingAudioPathById[clipId] = resolvedAudioPath
                }

                val resolvedOrientation = parseEnumIgnoreCase<CharacterOrientation>(cDto.orientation)
                    ?: CharacterOrientation.FRONT
                val clipEnforceLimits = cDto.enforceJointLimits ?: true

                // Compile keyframes (including custom cubicBezier, expressions, overrides, arm gestures, and clamped IK pose!)
                val compiledKfs = compileKeyframes(
                    rawKfs = cDto.keyframes,
                    fps = fps,
                    durationFrames = durationFrames,
                    defaultEnforceJointLimits = clipEnforceLimits,
                    orientation = resolvedOrientation
                )

                // Compile curved Bezier motionPath control points
                val motionPoints = cDto.motionPath.orEmpty().map {
                    NormalizedPoint(it.x.coerceIn(-0.5f, 1.5f), it.y.coerceIn(-0.5f, 1.5f))
                }

                // Auto Audio-Driven Lip-Sync via AudioWaveformExtractor
                val lipSyncAudioPath = cDto.lipSyncAudioId?.let { existingAudioPathById[it] }
                val finalKeyframes = if (!cDto.lipSyncAudioId.isNullOrBlank() && inferredType == LayerType.CHARACTER) {
                    applyAutoAudioLipSync(
                        baseKeyframes = compiledKfs,
                        audioPath = lipSyncAudioPath,
                        durationFrames = durationFrames,
                        fps = fps,
                        waveformProvider = waveformProvider
                    )
                } else {
                    compiledKfs
                }

                val resolvedArmGesture = parseEnumIgnoreCase<ArmGestureTrackPreset>(
                    cDto.armGesturePreset ?: cDto.armGesture
                ) ?: ArmGestureTrackPreset.NONE
                val resolvedAudioRole = parseEnumIgnoreCase<AudioTrackRole>(cDto.audioTrackRole)
                    ?: AudioTrackRole.BGM

                val resolvedFullBodyDef = FullBodyAnimationCatalog.resolveByIdOrName(cDto.fullBodyAnimationId)
                    ?: FullBodyAnimationCatalog.resolveByIdOrName(cDto.animationPreset)
                val resolvedLegacyPreset = parseEnumIgnoreCase<AnimationPresetType>(cDto.animationPreset)
                    ?: resolvedFullBodyDef?.fallbackPreset
                    ?: if (!cDto.lipSyncAudioId.isNullOrBlank()) AnimationPresetType.TALKING else AnimationPresetType.IDLE

                val clip = TimelineClip(
                    id = clipId,
                    layerId = layerId,
                    name = clipName,
                    startFrame = startFrame,
                    durationFrames = durationFrames,
                    characterId = resolvedCharId,
                    orientation = resolvedOrientation,
                    animationPresetType = resolvedLegacyPreset,
                    fullBodyAnimationId = resolvedFullBodyDef?.id,
                    facialExpression = parseEnumIgnoreCase<FacialExpression>(cDto.facialExpression) ?: FacialExpression.AUTO,
                    facialOverridesEnabled = cDto.facialOverridesEnabled ?: true,
                    mouthShapeOverride = parseEnumIgnoreCase<MouthShapeOverride>(cDto.mouthShapeOverride) ?: MouthShapeOverride.AUTO,
                    eyeShapeOverride = parseEnumIgnoreCase<EyeShapeOverride>(cDto.eyeShapeOverride) ?: EyeShapeOverride.AUTO,
                    eyebrowShapeOverride = parseEnumIgnoreCase<EyebrowShapeOverride>(cDto.eyebrowShapeOverride) ?: EyebrowShapeOverride.AUTO,
                    handPose = parseEnumIgnoreCase<HandPoseType>(cDto.handPose) ?: HandPoseType.OPEN,
                    armGesturePreset = resolvedArmGesture,
                    propType = parseEnumIgnoreCase<CharacterPropType>(cDto.propType) ?: CharacterPropType.NONE,
                    propAttachment = parseEnumIgnoreCase<PropAttachmentPoint>(cDto.propAttachment) ?: PropAttachmentPoint.RIGHT_HAND,
                    propSwayEnabled = cDto.propSwayEnabled ?: true,
                    propSwayStrength = (cDto.propSwayStrength ?: 1.0f).coerceIn(0f, 2.0f),
                    propSwayStiffness = (cDto.propSwayStiffness ?: 45f).coerceIn(10f, 120f),
                    propSwayDamping = (cDto.propSwayDamping ?: 5.5f).coerceIn(1f, 20f),
                    propSwayMaxAngleDeg = (cDto.propSwayMaxAngleDeg ?: 42f).coerceIn(5f, 80f),
                    speedMultiplier = (cDto.speed ?: 1.0f).coerceIn(0.25f, 4.0f),
                    loopAnimation = cDto.loopAnimation ?: true,
                    transitionIn = parseEnumIgnoreCase<TransitionType>(cDto.transitionIn) ?: TransitionType.NONE,
                    transitionOut = parseEnumIgnoreCase<TransitionType>(cDto.transitionOut) ?: TransitionType.NONE,
                    imagePath = imgAsset?.localFilePath ?: inlineId?.let { mergedInlineSvgs[it]?.localSvgPath },
                    bundledBgKey = imgAsset?.bundledResKey,
                    textContent = cDto.textContent,
                    textColorHex = cDto.textColorHex ?: "#FFFFFF",
                    textBubbleStyle = parseEnumIgnoreCase<TextBubbleStyle>(cDto.textBubbleStyle) ?: TextBubbleStyle.NONE,
                    shapeKind = parseEnumIgnoreCase<ShapeKind>(cDto.shapeKind),
                    shapeFillHex = cDto.shapeFillHex ?: "#38BDF8",
                    audioPath = resolvedAudioPath,
                    audioLabel = audioAsset?.name ?: clipName,
                    audioTrimStartMs = (cDto.audioTrimStartMs ?: 0L).coerceAtLeast(0L),
                    audioTrimEndMs = (cDto.audioTrimEndMs ?: 0L).coerceAtLeast(0L),
                    audioTrackRole = resolvedAudioRole,
                    audioVolume = (cDto.audioVolume ?: 1.0f).coerceIn(0f, 1.5f),
                    keyframes = finalKeyframes,
                    flipHorizontal = cDto.flipX ?: false,
                    flipVertical = cDto.flipY ?: false,
                    depthOrder = cDto.depthOrder ?: 0,
                    inlineSvgAssetId = inlineId,
                    customAnimationId = cDto.customAnimationId?.takeIf { mergedCustomAnims.containsKey(it) },
                    maskType = parseEnumIgnoreCase<ClipMaskType>(cDto.mask?.type) ?: ClipMaskType.NONE,
                    maskRadius = (cDto.mask?.radius ?: 0.46f).coerceIn(0.08f, 0.95f),
                    maskConfig = buildMaskConfigFromDto(cDto.mask),
                    tearsConfig = buildTearsConfigFromDto(cDto.tears),
                    shadowConfig = buildShadowConfigFromDto(cDto.shadow),
                    colorAdjust = buildColorAdjustFromDto(cDto.colorAdjust ?: cDto.adjust),
                    pseudo3D = buildPseudo3DConfigFromDto(cDto.pseudo3D ?: cDto.pseudo3d),
                    motionPathControlPoints = motionPoints,
                    lipSyncAudioClipId = cDto.lipSyncAudioId,
                    speakingMode = parseEnumIgnoreCase<CharacterSpeakingMode>(cDto.speakingMode) ?: CharacterSpeakingMode.AUTO_LIP_SYNC,
                    eyeblinkMode = parseEnumIgnoreCase<CharacterEyeblinkMode>(cDto.eyeblinkMode) ?: CharacterEyeblinkMode.ENABLE,
                    modularExpressionId = ModularActionEngine.findById(cDto.modularExpressionId)?.id,
                    modularHandId = ModularActionEngine.findById(cDto.modularHandId)?.id,
                    modularLegId = ModularActionEngine.findById(cDto.modularLegId)?.id,
                    forceBlink = parseEnumIgnoreCase<CharacterEyeblinkMode>(cDto.eyeblinkMode) == CharacterEyeblinkMode.EYE_CLOSED
                )
                clips.add(clip)
            }

            // Execute Clip & Layer Operations: split, flipX, flipY, duplicate, delete, speed, trim, replace, tears, shadow, adjust, mask, duplicateLayer, sort
            executeClipOperations(
                clips = clips,
                layersById = layersById,
                mediaById = mediaById,
                operations = sceneDto.clipOperations.orEmpty(),
                fps = fps,
                sceneDurationFrames = sceneDurationFrames
            )

            // Compile Visual Multi-Camera Boxes (cameraBoxes[]) and/or Dialogue-Driven Auto-Focus Shots (cameraShots[])
            val (shotCameraKeyframes, requestedShake) = compileCinematicCameraShots(
                shots = sceneDto.cameraShots.orEmpty(),
                clips = clips,
                fps = fps,
                sceneDurationFrames = sceneDurationFrames
            )
            val explicitCameraBoxes = compileCameraBoxes(
                rawBoxes = sceneDto.cameraBoxes.orEmpty(),
                fps = fps,
                sceneDurationFrames = sceneDurationFrames
            )
            val compiledCameraBoxes = if (explicitCameraBoxes.isNotEmpty()) {
                explicitCameraBoxes
            } else if (shotCameraKeyframes.isNotEmpty()) {
                CameraBoxEngine.fromCameraKeyframes(shotCameraKeyframes, sceneDurationFrames)
            } else {
                emptyList()
            }
            val cameraKeyframes = if (shotCameraKeyframes.isNotEmpty()) {
                shotCameraKeyframes
            } else if (compiledCameraBoxes.isNotEmpty()) {
                CameraBoxEngine.toCameraKeyframes(compiledCameraBoxes)
            } else {
                emptyList()
            }
            if (requestedShake > sceneVfx.cameraShakeIntensity) {
                sceneVfx = sceneVfx.copy(cameraShakeIntensity = requestedShake.coerceIn(0f, 1f))
            }

            val orderedLayers = layersById.values.sortedBy { it.orderIndex }
                .mapIndexed { i, l -> l.copy(orderIndex = i) }

            // Compile Deterministic Weather Particle Layers (Phase 5)
            val compiledWeatherLayers = sceneDto.weatherLayers.orEmpty().mapNotNull { wDto ->
                val style = parseEnumIgnoreCase<WeatherParticleStyle>(wDto.style) ?: return@mapNotNull null
                if (style == WeatherParticleStyle.NONE) return@mapNotNull null
                WeatherParticleConfig(
                    enabled = wDto.enabled ?: true,
                    style = style,
                    density = (wDto.density ?: 0.6f).coerceIn(0f, 1f),
                    windSpeed = (wDto.windSpeed ?: 0.5f).coerceIn(0f, 2.5f),
                    windAngleDeg = (wDto.windAngleDeg ?: 12f).coerceIn(-65f, 65f),
                    sizeScale = (wDto.sizeScale ?: 1.0f).coerceIn(0.4f, 2.4f),
                    opacity = (wDto.opacity ?: 0.78f).coerceIn(0f, 1f),
                    startSec = (wDto.startSec ?: 0f).coerceAtLeast(0f),
                    endSec = wDto.endSec ?: -1f,
                    seed = wDto.seed ?: 104729
                )
            }

            // Compile Opt-In Dialogue Overlays (Phase 6: OFF by default unless explicitly set true!)
            val compiledDialogueOverlays = sceneDto.dialogueOverlays.orEmpty().mapNotNull { dDto ->
                val text = dDto.text?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val startF = (dDto.startFrame
                    ?: dDto.startSec?.let { (it * fps).roundToInt() }
                    ?: 0).coerceIn(0, (sceneDurationFrames - 1).coerceAtLeast(0))
                val endF = (dDto.endFrame
                    ?: dDto.endSec?.let { (it * fps).roundToInt() }
                    ?: (startF + fps * 2)).coerceIn(startF + 1, sceneDurationFrames)
                val normalizedLang = when (dDto.language?.trim()?.lowercase()) {
                    "or", "odia", "oriya" -> DialogueLanguage.ODIA.code
                    "hi", "hindi" -> DialogueLanguage.HINDI.code
                    else -> DialogueLanguage.ENGLISH.code
                }
                DialogueOverlayBeat(
                    id = dDto.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                    speakerCharacterId = dDto.speakerCharacterId,
                    speakerClipId = dDto.speakerClipId,
                    speakerName = dDto.speakerName.orEmpty(),
                    text = text,
                    language = normalizedLang,
                    startFrame = startF,
                    endFrame = endF,
                    showSpeechBubble = dDto.showSpeechBubble ?: false,
                    showSubtitle = dDto.showSubtitle ?: false,
                    bubbleStyle = parseEnumIgnoreCase<TextBubbleStyle>(dDto.bubbleStyle) ?: TextBubbleStyle.SPEECH,
                    bubbleFillHex = dDto.bubbleFillHex ?: "#FFFFFF",
                    textColorHex = dDto.textColorHex ?: "#0F172A",
                    subtitleBgHex = dDto.subtitleBgHex ?: "#0F172A",
                    subtitleTextHex = dDto.subtitleTextHex ?: "#F8FAFC"
                )
            }

            // Compile Universal Advance Keyframe Tracks (scene-level + top-level document tracks on scene 0)
            val rawUniversalTracks = if (idx == 0) {
                dto.keyframeTracks.orEmpty() + sceneDto.keyframeTracks.orEmpty()
            } else {
                sceneDto.keyframeTracks.orEmpty()
            }
            val compiledUniversalTracks = compileUniversalKeyframeTracks(
                rawTracks = rawUniversalTracks,
                fps = fps,
                sceneDurationFrames = sceneDurationFrames
            )

            compiledScenes.add(
                AnimationScene(
                    id = UUID.randomUUID().toString(),
                    name = sceneDto.name?.takeIf { it.isNotBlank() } ?: "Scene ${baseSceneIndex + idx + 1}",
                    backgroundColorHex = sceneDto.backgroundColorHex ?: "#162033",
                    backgroundBundledKey = bgAsset?.bundledResKey,
                    backgroundImagePath = bgAsset?.localFilePath ?: bgInline?.localSvgPath,
                    cameraKeyframes = cameraKeyframes,
                    cameraBoxes = compiledCameraBoxes,
                    cameraLayerEnabled = true,
                    vfxConfig = sceneVfx,
                    weatherLayers = compiledWeatherLayers,
                    dialogueOverlays = compiledDialogueOverlays,
                    durationFrames = sceneDurationFrames,
                    layers = orderedLayers,
                    clips = clips,
                    customTransitionInId = sceneDto.customTransitionInId?.takeIf { mergedCustomTrans.containsKey(it) },
                    customTransitionOutId = sceneDto.customTransitionOutId?.takeIf { mergedCustomTrans.containsKey(it) },
                    universalKeyframeTracks = compiledUniversalTracks
                )
            )
        }

        val filteredCompiledScenes = if (trackSelection.allSelected) {
            compiledScenes
        } else {
            compiledScenes.mapIndexed { idx, incomingScene ->
                val baseScene = if (importMode == DirectorScriptImportMode.REPLACE_TIMELINE) {
                    currentProject.scenes.getOrNull(idx) ?: currentProject.activeScene
                } else {
                    null
                }
                applySelectiveTrackFilter(
                    incoming = incomingScene,
                    existing = baseScene,
                    selection = trackSelection
                )
            }
        }

        val finalScenes = when {
            filteredCompiledScenes.isEmpty() && !dto.keyframeTracks.isNullOrEmpty() && currentProject.scenes.isNotEmpty() -> {
                val activeIdx = currentProject.activeSceneIndex.coerceIn(0, currentProject.scenes.lastIndex)
                val targetScene = currentProject.scenes[activeIdx]
                val extraTracks = compileUniversalKeyframeTracks(
                    rawTracks = dto.keyframeTracks,
                    fps = fps,
                    sceneDurationFrames = targetScene.durationFrames
                ).filter { isUniversalTrackAllowed(it, trackSelection) }
                currentProject.scenes.mapIndexed { sIdx, sc ->
                    if (sIdx == activeIdx) sc.copy(universalKeyframeTracks = sc.universalKeyframeTracks + extraTracks) else sc
                }
            }
            filteredCompiledScenes.isEmpty() -> currentProject.scenes
            importMode == DirectorScriptImportMode.REPLACE_TIMELINE -> filteredCompiledScenes
            else -> currentProject.scenes + filteredCompiledScenes
        }
        val targetActiveIdx = when {
            filteredCompiledScenes.isEmpty() -> currentProject.activeSceneIndex
            importMode == DirectorScriptImportMode.REPLACE_TIMELINE -> 0
            else -> currentProject.scenes.size
        }.coerceIn(0, (finalScenes.size - 1).coerceAtLeast(0))

        // Compile Smart Auto Audio Ducking Config (Phase 7) — gated by audioAndDucking selection
        val compiledDucking = if (trackSelection.audioAndDucking) {
            dto.audioDucking?.let { d ->
                val base = currentProject.audioDucking
                base.copy(
                    duckingEnabled = d.duckingEnabled ?: base.duckingEnabled,
                    duckTargetVolume = (d.duckTargetVolume ?: base.duckTargetVolume).coerceIn(0.05f, 0.85f),
                    attackMs = (d.attackMs ?: base.attackMs).coerceIn(30, 800),
                    releaseMs = (d.releaseMs ?: base.releaseMs).coerceIn(80, 1500),
                    voiceThreshold = (d.voiceThreshold ?: base.voiceThreshold).coerceIn(0.03f, 0.50f)
                )
            } ?: currentProject.audioDucking
        } else {
            currentProject.audioDucking
        }

        val updatedProject = currentProject.copy(
            name = dto.projectName?.takeIf { it.isNotBlank() } ?: currentProject.name,
            fps = fps,
            aspectRatioPreset = newRatio,
            width = newWidth,
            height = newHeight,
            activeSceneIndex = targetActiveIdx,
            scenes = finalScenes,
            inlineSvgAssets = mergedInlineSvgs,
            customAnimations = mergedCustomAnims,
            customTransitions = mergedCustomTrans,
            audioDucking = compiledDucking,
            updatedAt = System.currentTimeMillis()
        )

        return Result.success(
            DirectorScriptCompileResult(
                project = updatedProject,
                spawnedCharacters = spawnedCharacters,
                spawnedMediaAssets = spawnedMediaAssets,
                report = report
            )
        )
    }

    /**
     * Merges ONLY the selected categories from [incoming] into [existing] (when replacing) or strips
     * unchecked categories cleanly (when appending).
     */
    private fun applySelectiveTrackFilter(
        incoming: AnimationScene,
        existing: AnimationScene?,
        selection: DirectorScriptTrackSelection
    ): AnimationScene {
        val incomingLayerById = incoming.layers.associateBy { it.id }
        val existingLayerById = existing?.layers?.associateBy { it.id }.orEmpty()

        fun isClipAllowed(clip: TimelineClip, layerLookup: Map<String, AnimationLayer>): Boolean {
            val layerType = layerLookup[clip.layerId]?.type
            return when {
                layerType == LayerType.AUDIO || !clip.audioPath.isNullOrBlank() -> selection.audioAndDucking
                layerType == LayerType.TEXT || !clip.textContent.isNullOrBlank() -> selection.subtitlesAndBubbles
                layerType == LayerType.BACKGROUND -> selection.backgroundsAndParallax
                layerType == LayerType.CHARACTER || clip.characterId != null -> selection.charactersAndActing
                layerType == LayerType.SHAPE -> selection.charactersAndActing
                else -> selection.charactersAndActing || selection.backgroundsAndParallax
            }
        }

        val keptIncomingClips = incoming.clips.filter { isClipAllowed(it, incomingLayerById) }
        val keptExistingClips = existing?.clips
            ?.filter { !isClipAllowed(it, existingLayerById) }
            .orEmpty()

        // Avoid ID collisions when merging preserved existing clips with incoming clips
        val incomingClipIds = keptIncomingClips.map { it.id }.toSet()
        val incomingLayerIds = incoming.layers.map { it.id }.toSet()
        val mergedLayersMap = LinkedHashMap<String, AnimationLayer>()

        // Preserve existing layers for unchecked categories first
        if (existing != null) {
            val neededExistingLayerIds = keptExistingClips.map { it.layerId }.toSet()
            for (layer in existing.layers.sortedBy { it.orderIndex }) {
                val categoryKeptFromExisting = when (layer.type) {
                    LayerType.AUDIO -> !selection.audioAndDucking
                    LayerType.TEXT -> !selection.subtitlesAndBubbles
                    LayerType.BACKGROUND -> !selection.backgroundsAndParallax
                    LayerType.CHARACTER, LayerType.SHAPE -> !selection.charactersAndActing
                    else -> layer.id in neededExistingLayerIds
                }
                if (categoryKeptFromExisting || layer.id in neededExistingLayerIds) {
                    mergedLayersMap[layer.id] = layer
                }
            }
        }

        // Add incoming layers for checked categories (and preserve existing parallaxDepth if Backgrounds/Parallax unchecked)
        val neededIncomingLayerIds = keptIncomingClips.map { it.layerId }.toSet()
        for (layer in incoming.layers.sortedBy { it.orderIndex }) {
            val layerAllowed = when (layer.type) {
                LayerType.AUDIO -> selection.audioAndDucking
                LayerType.TEXT -> selection.subtitlesAndBubbles
                LayerType.BACKGROUND -> selection.backgroundsAndParallax
                LayerType.CHARACTER, LayerType.SHAPE -> selection.charactersAndActing
                else -> layer.id in neededIncomingLayerIds || selection.charactersAndActing
            }
            if (layerAllowed || layer.id in neededIncomingLayerIds) {
                val adjustedLayer = if (!selection.backgroundsAndParallax) {
                    val prevDepth = existingLayerById[layer.id]?.parallaxDepth ?: 1.0f
                    layer.copy(parallaxDepth = prevDepth)
                } else {
                    layer
                }
                mergedLayersMap[adjustedLayer.id] = adjustedLayer
            }
        }

        val finalClips = keptExistingClips.filter { it.id !in incomingClipIds } + keptIncomingClips
        val finalLayers = mergedLayersMap.values
            .sortedBy { it.orderIndex }
            .mapIndexed { idx, l -> l.copy(orderIndex = idx) }
            .ifEmpty { existing?.layers ?: incoming.layers }

        val mergedUniversalTracks = buildList {
            if (existing != null) {
                addAll(existing.universalKeyframeTracks.filter { !isUniversalTrackAllowed(it, selection) })
            }
            addAll(incoming.universalKeyframeTracks.filter { isUniversalTrackAllowed(it, selection) })
        }

        return (existing ?: incoming).copy(
            name = incoming.name,
            durationFrames = max(incoming.durationFrames, existing?.durationFrames ?: incoming.durationFrames),
            backgroundColorHex = if (selection.backgroundsAndParallax) incoming.backgroundColorHex else (existing?.backgroundColorHex ?: "#162033"),
            backgroundBundledKey = if (selection.backgroundsAndParallax) incoming.backgroundBundledKey else existing?.backgroundBundledKey,
            backgroundImagePath = if (selection.backgroundsAndParallax) incoming.backgroundImagePath else existing?.backgroundImagePath,
            cameraKeyframes = if (selection.cameraShots) incoming.cameraKeyframes else (existing?.cameraKeyframes ?: emptyList()),
            cameraBoxes = if (selection.cameraShots) incoming.cameraBoxes else (existing?.cameraBoxes ?: emptyList()),
            cameraLayerEnabled = if (selection.cameraShots) incoming.cameraLayerEnabled else (existing?.cameraLayerEnabled ?: true),
            vfxConfig = if (selection.vfxWeatherAndGrading) incoming.vfxConfig else (existing?.vfxConfig ?: SceneVfxConfig()),
            weatherLayers = if (selection.vfxWeatherAndGrading) incoming.weatherLayers else (existing?.weatherLayers ?: emptyList()),
            customTransitionInId = if (selection.vfxWeatherAndGrading) incoming.customTransitionInId else existing?.customTransitionInId,
            customTransitionOutId = if (selection.vfxWeatherAndGrading) incoming.customTransitionOutId else existing?.customTransitionOutId,
            dialogueOverlays = if (selection.subtitlesAndBubbles) incoming.dialogueOverlays else (existing?.dialogueOverlays ?: emptyList()),
            layers = finalLayers,
            clips = finalClips,
            universalKeyframeTracks = mergedUniversalTracks
        )
    }

    private fun isUniversalTrackAllowed(
        track: UniversalKeyframeTrack,
        selection: DirectorScriptTrackSelection
    ): Boolean {
        val path = track.propertyPath.lowercase()
        return when {
            track.domain == UniversalPropertyDomain.CAMERA || path.startsWith("camera.") -> selection.cameraShots
            track.domain == UniversalPropertyDomain.BACKGROUND_PARALLAX || path.startsWith("bg.") || path.startsWith("parallax.") -> selection.backgroundsAndParallax
            track.domain == UniversalPropertyDomain.VFX_WEATHER || track.domain == UniversalPropertyDomain.TRANSITION || path.startsWith("vfx.") || path.startsWith("weather.") || path.startsWith("colorgrading.") -> selection.vfxWeatherAndGrading
            path.startsWith("audio.") -> selection.audioAndDucking
            else -> selection.charactersAndActing
        }
    }

    // ────────────────────────── Sub-Compilers ──────────────────────────

    private fun inferClipLayerType(
        dto: ScriptClipDto,
        inlineSvgs: Map<String, InlineSvgAssetDef>
    ): LayerType {
        if (!dto.characterId.isNullOrBlank()) return LayerType.CHARACTER
        if (!dto.audioAssetId.isNullOrBlank()) return LayerType.AUDIO
        if (!dto.textContent.isNullOrBlank()) return LayerType.TEXT
        if (!dto.shapeKind.isNullOrBlank()) return LayerType.SHAPE
        val svgDef = dto.inlineSvgAssetId?.let { inlineSvgs[it] }
        if (svgDef != null) {
            return when (svgDef.type) {
                InlineSvgAssetType.CHARACTER -> LayerType.CHARACTER
                InlineSvgAssetType.BG -> LayerType.BACKGROUND
                else -> LayerType.IMAGE
            }
        }
        return LayerType.IMAGE
    }

    private fun compileKeyframes(
        rawKfs: List<ScriptKeyframeDto>?,
        fps: Int,
        durationFrames: Int,
        defaultEnforceJointLimits: Boolean = true,
        orientation: CharacterOrientation = CharacterOrientation.FRONT
    ): List<TransformKeyframe> {
        if (rawKfs.isNullOrEmpty()) {
            return listOf(TransformKeyframe(frame = 0, x = 0.5f, y = AIBlueprintExporter.GROUND_Y_NORMALIZED))
        }
        var curX = 0.5f
        var curY = AIBlueprintExporter.GROUND_Y_NORMALIZED
        var curRot = 0f
        var curSx = 1f
        var curSy = 1f
        var curOpacity = 1f

        return rawKfs.map { dto ->
            val f = (dto.frame ?: dto.tSec?.let { (it * fps).roundToInt() } ?: 0)
                .coerceIn(0, (durationFrames - 1).coerceAtLeast(0))
            if (dto.x != null) curX = dto.x
            if (dto.y != null) curY = dto.y
            if (dto.rotation != null) curRot = dto.rotation
            if (dto.scaleX != null) curSx = dto.scaleX.coerceIn(0.05f, 6f)
            if (dto.scaleY != null) curSy = dto.scaleY.coerceIn(0.05f, 6f)
            if (dto.opacity != null) curOpacity = dto.opacity.coerceIn(0f, 1f)

            val bez = dto.cubicBezier
            val easing = when {
                bez != null && bez.size >= 4 -> EasingType.CUSTOM_CUBIC
                else -> parseEnumIgnoreCase<EasingType>(dto.easing) ?: EasingType.EASE_IN_OUT
            }
            val resolvedSavedPose = dto.savedPoseId?.let { StudioCapabilityRegistry.findSavedPose(it) }
            val rawPoseOffsets = dto.ikPose?.let { ik ->
                PoseKeyframeOffsets(
                    headNodOffset = ik.headNod,
                    torsoTiltOffset = ik.torsoTilt,
                    leftArmOffset = ik.leftArm,
                    leftForearmOffset = ik.leftForearm,
                    rightArmOffset = ik.rightArm,
                    rightForearmOffset = ik.rightForearm,
                    leftLegOffset = ik.leftLeg,
                    leftKneeOffset = ik.leftKnee,
                    rightLegOffset = ik.rightLeg,
                    rightKneeOffset = ik.rightKnee
                )
            } ?: resolvedSavedPose?.let { sp ->
                sp.ikJointOffsets.copy(
                    headNodOffset = (sp.ikJointOffsets.headNodOffset + sp.headTilt).coerceIn(-65f, 65f)
                )
            }
            val enforceLimits = dto.enforceJointLimits ?: defaultEnforceJointLimits
            val poseOffsets = if (rawPoseOffsets != null) {
                IkRigSolver.clampPoseOffsets(
                    offsets = rawPoseOffsets,
                    enforceJointLimits = enforceLimits,
                    orientation = orientation
                )
            } else {
                PoseKeyframeOffsets()
            }

            TransformKeyframe(
                frame = f,
                x = curX,
                y = curY,
                rotation = curRot,
                scaleX = curSx,
                scaleY = curSy,
                opacity = curOpacity,
                easing = easing,
                easingP1X = bez?.getOrNull(0) ?: 0.42f,
                easingP1Y = bez?.getOrNull(1) ?: 0f,
                easingP2X = bez?.getOrNull(2) ?: 0.58f,
                easingP2Y = bez?.getOrNull(3) ?: 1f,
                poseOffsets = poseOffsets,
                expressionOverride = parseEnumIgnoreCase<FacialExpression>(dto.expression)
                    ?: resolvedSavedPose?.expression?.takeIf { it != FacialExpression.AUTO },
                facialPresetId = dto.facialPresetId,
                mouthShapeOverride = parseEnumIgnoreCase<MouthShapeOverride>(dto.mouthShape),
                eyeShapeOverride = parseEnumIgnoreCase<EyeShapeOverride>(dto.eyeShape),
                eyebrowShapeOverride = parseEnumIgnoreCase<EyebrowShapeOverride>(dto.eyebrowShape),
                handPoseOverride = parseEnumIgnoreCase<HandPoseType>(dto.handPose)
                    ?: resolvedSavedPose?.handPose,
                armGestureOverride = parseEnumIgnoreCase<ArmGestureTrackPreset>(dto.armGesture),
                blinkOverride = dto.blink
            )
        }.sortedBy { it.frame }
            .distinctBy { it.frame }
    }

    /**
     * Generates organic, audio-amplitude-synced [MouthShapeOverride] keyframes when `lipSyncAudioId`
     * is provided, using real waveform peaks from [AudioWaveformExtractor] (or rhythmic syllable
     * cadence if the audio file isn't present in a unit test).
     */
    private fun applyAutoAudioLipSync(
        baseKeyframes: List<TransformKeyframe>,
        audioPath: String?,
        durationFrames: Int,
        fps: Int,
        waveformProvider: (String) -> AudioWaveformData?
    ): List<TransformKeyframe> {
        val waveform = audioPath?.let { waveformProvider(it) }
        val stepFrames = max(2, fps / 8) // ~8 mouth changes per second for crisp speech sync
        val sortedBase = baseKeyframes.sortedBy { it.frame }
        val byFrame = LinkedHashMap<Int, TransformKeyframe>()
        for (kf in sortedBase) byFrame[kf.frame] = kf

        var lastMouth: MouthShapeOverride? = null
        var frame = 0
        while (frame < durationFrames) {
            val amp = if (waveform != null && waveform.amplitudes.isNotEmpty()) {
                val frac = (frame.toFloat() / durationFrames.coerceAtLeast(1).toFloat()).coerceIn(0f, 0.999f)
                val idx = (frac * waveform.amplitudes.size).toInt().coerceIn(0, waveform.amplitudes.lastIndex)
                waveform.amplitudes[idx]
            } else {
                // Deterministic speech envelope fallback when audio file is offline/unloaded
                val t = frame.toFloat() / fps.coerceAtLeast(1).toFloat()
                (abs(sin(t * 7.3f)) * (0.45f + 0.55f * abs(sin(t * 2.1f)))).coerceIn(0f, 1f)
            }

            val mouth = when {
                amp < 0.14f -> MouthShapeOverride.NEUTRAL
                amp < 0.36f -> MouthShapeOverride.SMILE
                amp < 0.62f -> MouthShapeOverride.TALK_EE
                amp < 0.84f -> MouthShapeOverride.TALK_AA
                else -> MouthShapeOverride.OPEN_LAUGH
            }

            if (mouth != lastMouth) {
                lastMouth = mouth
                val existing = byFrame[frame]
                if (existing != null) {
                    byFrame[frame] = existing.copy(mouthShapeOverride = existing.mouthShapeOverride ?: mouth)
                } else {
                    val eval = KeyframeEvaluator.evaluateKeyframes(sortedBase, frame)
                    byFrame[frame] = TransformKeyframe(
                        frame = frame,
                        x = eval.x,
                        y = eval.y,
                        rotation = eval.rotation,
                        scaleX = eval.scaleX,
                        scaleY = eval.scaleY,
                        opacity = eval.opacity,
                        easing = EasingType.LINEAR,
                        poseOffsets = eval.poseOffsets,
                        mouthShapeOverride = mouth
                    )
                }
            }
            frame += stepFrames
        }
        return byFrame.values.sortedBy { it.frame }
    }

    private fun buildMaskConfigFromDto(dto: ScriptMaskDto?): ClipMaskConfig {
        if (dto == null) return ClipMaskConfig()
        val parsedType = parseEnumIgnoreCase<ClipMaskType>(dto.type) ?: ClipMaskType.NONE
        return ClipMaskConfig(
            type = parsedType,
            centerX = (dto.centerX ?: 0f).coerceIn(-0.6f, 0.6f),
            centerY = (dto.centerY ?: 0f).coerceIn(-0.6f, 0.6f),
            width = (dto.width ?: ((dto.radius ?: 0.36f) * 2f)).coerceIn(0.08f, 1.5f),
            height = (dto.height ?: ((dto.radius ?: 0.36f) * 2f)).coerceIn(0.08f, 1.5f),
            feather = (dto.feather ?: 0f).coerceIn(0f, 1f),
            invert = dto.invert ?: false
        )
    }

    private fun buildTearsConfigFromDto(dto: ScriptTearsDto?): TearsFxConfig {
        if (dto == null) return TearsFxConfig()
        val parsedStyle = parseEnumIgnoreCase<TearsFxStyle>(dto.style) ?: TearsFxStyle.OFF
        return TearsFxConfig(
            style = parsedStyle,
            intensity = (dto.intensity ?: 0.75f).coerceIn(0f, 1f),
            speed = (dto.speed ?: 1.0f).coerceIn(0.5f, 2.0f)
        )
    }

    private fun buildShadowConfigFromDto(dto: ScriptShadowDto?): ShadowConfig {
        if (dto == null) return ShadowConfig()
        val parsedMode = parseEnumIgnoreCase<ShadowMode>(dto.mode) ?: ShadowMode.GROUND_ELLIPSE
        return ShadowConfig(
            enabled = dto.enabled ?: true,
            mode = parsedMode,
            opacity = (dto.opacity ?: 0.42f).coerceIn(0f, 1f),
            softness = (dto.softness ?: 0.45f).coerceIn(0f, 1f),
            scaleX = (dto.scaleX ?: 1.0f).coerceIn(0.2f, 2.5f),
            scaleY = (dto.scaleY ?: 0.32f).coerceIn(0.1f, 2.0f),
            offsetX = (dto.offsetX ?: 0f).coerceIn(-0.6f, 0.6f),
            offsetY = (dto.offsetY ?: 0f).coerceIn(-0.6f, 0.6f),
            colorHex = dto.colorHex?.takeIf { it.isNotBlank() } ?: "#0B101B"
        )
    }

    private fun buildColorAdjustFromDto(dto: ScriptColorAdjustDto?): ClipColorAdjust {
        if (dto == null) return ClipColorAdjust()
        return ClipColorAdjust(
            brightness = (dto.brightness ?: 0f).coerceIn(-1f, 1f),
            contrast = (dto.contrast ?: 1f).coerceIn(0.2f, 2.5f),
            saturation = (dto.saturation ?: 1f).coerceIn(0f, 2.5f),
            hueDeg = (dto.hueDeg ?: 0f).coerceIn(-180f, 180f),
            warmth = (dto.warmth ?: 0f).coerceIn(-1f, 1f)
        )
    }

    private fun buildPseudo3DConfigFromDto(dto: ScriptPseudo3DDto?): Pseudo3DConfig {
        if (dto == null) return Pseudo3DConfig()
        val parsedPreset = parseEnumIgnoreCase<Pseudo3DPreset>(dto.preset)
        val hasExplicitOverride = dto.headYawDeg != null ||
            dto.headPitchDeg != null ||
            dto.bodyTurnDeg != null ||
            dto.bodyLeanDeg != null ||
            dto.depthParallaxStrength != null ||
            dto.breathingAmount != null ||
            dto.secondarySwayAmount != null ||
            dto.depthShadingStrength != null ||
            dto.rimLightIntensity != null ||
            dto.rimLightAngleDeg != null
        val basePreset = when {
            parsedPreset != null -> parsedPreset
            dto.enabled == false -> Pseudo3DPreset.OFF
            dto.enabled == true || hasExplicitOverride -> Pseudo3DPreset.LIVE2D_STUDIO
            else -> Pseudo3DPreset.OFF
        }
        val base = Pseudo3DConfig.fromPreset(basePreset)
        val resolvedEnabled = dto.enabled ?: (basePreset != Pseudo3DPreset.OFF)
        return Pseudo3DRigEngine.sanitize(
            base.copy(
                enabled = resolvedEnabled,
                preset = if (!resolvedEnabled) Pseudo3DPreset.OFF else base.preset,
                headYawDeg = dto.headYawDeg ?: base.headYawDeg,
                headPitchDeg = dto.headPitchDeg ?: base.headPitchDeg,
                bodyTurnDeg = dto.bodyTurnDeg ?: base.bodyTurnDeg,
                bodyLeanDeg = dto.bodyLeanDeg ?: base.bodyLeanDeg,
                depthParallaxStrength = dto.depthParallaxStrength ?: base.depthParallaxStrength,
                breathingAmount = dto.breathingAmount ?: base.breathingAmount,
                secondarySwayAmount = dto.secondarySwayAmount ?: base.secondarySwayAmount,
                depthShadingStrength = dto.depthShadingStrength ?: base.depthShadingStrength,
                rimLightIntensity = dto.rimLightIntensity ?: base.rimLightIntensity,
                rimLightAngleDeg = dto.rimLightAngleDeg ?: base.rimLightAngleDeg,
                autoDriveFromAnimation = dto.autoDriveFromAnimation ?: base.autoDriveFromAnimation,
                autoAngleSwap = dto.autoAngleSwap ?: base.autoAngleSwap
            )
        )
    }

    /**
     * Executes full Studio clip & layer operations declared in `clipOperations[]`:
     * `split`, `flipX`, `flipY`, `duplicate`, `delete`, `speed`, `trim`,
     * `replace`, `tears`, `shadow`, `adjust`, `mask`, `duplicateLayer`, and `sort`.
     */
    private fun executeClipOperations(
        clips: MutableList<TimelineClip>,
        layersById: LinkedHashMap<String, AnimationLayer>,
        mediaById: Map<String, LocalMediaAsset>,
        operations: List<ScriptClipOperationDto>,
        fps: Int,
        sceneDurationFrames: Int
    ) {
        for (opDto in operations) {
            val opName = opDto.op?.trim()?.lowercase() ?: continue

            // Layer-level operations
            if (opName == "duplicatelayer" || opName == "duplicate_layer") {
                val srcLayerId = opDto.targetLayerId
                    ?: opDto.targetClipId?.let { cid -> clips.firstOrNull { it.id == cid }?.layerId }
                    ?: continue
                val srcLayer = layersById[srcLayerId] ?: continue
                val newLayerId = opDto.newLayerId?.takeIf { it.isNotBlank() } ?: "${srcLayer.id}_copy"
                val sortedAsc = layersById.values.sortedBy { it.orderIndex }.toMutableList()
                val srcIdx = sortedAsc.indexOfFirst { it.id == srcLayerId }
                if (srcIdx >= 0) {
                    val copiedLayer = srcLayer.copy(
                        id = newLayerId,
                        name = "${srcLayer.name} (Copy)",
                        isLocked = false
                    )
                    sortedAsc.add(srcIdx + 1, copiedLayer)
                    layersById.clear()
                    sortedAsc.forEachIndexed { idx, l -> layersById[l.id] = l.copy(orderIndex = idx) }
                    val copiedClips = clips.filter { it.layerId == srcLayerId }.map { c ->
                        c.copy(
                            id = UUID.randomUUID().toString(),
                            layerId = newLayerId
                        )
                    }
                    clips.addAll(copiedClips)
                }
                continue
            }

            if (opName == "sort" || opName == "reorderlayer" || opName == "zorder") {
                val targetLayerId = opDto.targetLayerId
                    ?: opDto.targetClipId?.let { cid -> clips.firstOrNull { it.id == cid }?.layerId }
                    ?: continue
                val sortedAsc = layersById.values.sortedBy { it.orderIndex }.toMutableList()
                val curIdx = sortedAsc.indexOfFirst { it.id == targetLayerId }
                if (curIdx >= 0) {
                    val item = sortedAsc.removeAt(curIdx)
                    val action = opDto.zOrderAction?.trim()?.uppercase() ?: "BRING_TO_FRONT"
                    when (action) {
                        "BRING_TO_FRONT", "FRONT" -> sortedAsc.add(item)
                        "SEND_TO_BACK", "BACK" -> sortedAsc.add(0, item)
                        "BRING_FORWARD", "UP", "FORWARD" -> sortedAsc.add((curIdx + 1).coerceAtMost(sortedAsc.size), item)
                        "SEND_BACKWARD", "DOWN", "BACKWARD" -> sortedAsc.add((curIdx - 1).coerceAtLeast(0), item)
                        else -> sortedAsc.add(item)
                    }
                    layersById.clear()
                    sortedAsc.forEachIndexed { idx, l -> layersById[l.id] = l.copy(orderIndex = idx) }
                }
                continue
            }

            val targetId = opDto.targetClipId ?: continue
            val idx = clips.indexOfFirst { it.id == targetId }
            if (idx < 0) continue
            val target = clips[idx]

            when (opName) {
                "split" -> {
                    val splitGlobalFrame = opDto.atFrame
                        ?: opDto.atSec?.let { (it * fps).roundToInt() }
                        ?: (target.startFrame + target.durationFrames / 2)
                    val localSplit = splitGlobalFrame - target.startFrame
                    if (localSplit in 2 until (target.durationFrames - 2)) {
                        val evalAtSplit = KeyframeEvaluator.evaluate(target, splitGlobalFrame)
                        val leftKfs = target.keyframes.filter { it.frame < localSplit } +
                            TransformKeyframe(
                                frame = localSplit,
                                x = evalAtSplit.x, y = evalAtSplit.y,
                                rotation = evalAtSplit.rotation,
                                scaleX = evalAtSplit.scaleX, scaleY = evalAtSplit.scaleY,
                                opacity = evalAtSplit.opacity,
                                poseOffsets = evalAtSplit.poseOffsets
                            )
                        val rightKfs = listOf(
                            TransformKeyframe(
                                frame = 0,
                                x = evalAtSplit.x, y = evalAtSplit.y,
                                rotation = evalAtSplit.rotation,
                                scaleX = evalAtSplit.scaleX, scaleY = evalAtSplit.scaleY,
                                opacity = evalAtSplit.opacity,
                                poseOffsets = evalAtSplit.poseOffsets
                            )
                        ) + target.keyframes.filter { it.frame > localSplit }
                            .map { it.copy(frame = it.frame - localSplit) }

                        val firstHalf = target.copy(
                            durationFrames = localSplit,
                            keyframes = leftKfs.distinctBy { it.frame }.sortedBy { it.frame }
                        )
                        val secondHalf = target.copy(
                            id = opDto.newClipId?.takeIf { it.isNotBlank() } ?: "${target.id}_part2",
                            name = "${target.name} (2)",
                            startFrame = splitGlobalFrame,
                            durationFrames = target.durationFrames - localSplit,
                            keyframes = rightKfs.distinctBy { it.frame }.sortedBy { it.frame }
                        )
                        clips[idx] = firstHalf
                        clips.add(idx + 1, secondHalf)
                    }
                }
                "flipx" -> {
                    val enabled = opDto.enabled ?: !target.flipHorizontal
                    clips[idx] = target.copy(flipHorizontal = enabled)
                }
                "flipy" -> {
                    val enabled = opDto.enabled ?: !target.flipVertical
                    clips[idx] = target.copy(flipVertical = enabled)
                }
                "duplicate" -> {
                    val offsetFrames = ((opDto.offsetSec ?: 0f) * fps).roundToInt()
                    val clone = target.copy(
                        id = opDto.newClipId?.takeIf { it.isNotBlank() } ?: "${target.id}_copy",
                        name = "${target.name} Copy",
                        startFrame = (target.startFrame + offsetFrames).coerceIn(0, sceneDurationFrames - 1)
                    )
                    clips.add(idx + 1, clone)
                }
                "delete" -> {
                    clips.removeAt(idx)
                }
                "speed" -> {
                    val mult = (opDto.multiplier ?: 1.0f).coerceIn(0.25f, 4.0f)
                    clips[idx] = target.copy(speedMultiplier = mult)
                }
                "trim" -> {
                    val newStart = opDto.startSec?.let { (it * fps).roundToInt() }
                        ?.coerceIn(0, sceneDurationFrames - 1) ?: target.startFrame
                    val newDur = opDto.durationSec?.let { (it * fps).roundToInt() }
                        ?.coerceIn(4, sceneDurationFrames) ?: target.durationFrames
                    clips[idx] = target.copy(
                        startFrame = newStart,
                        durationFrames = newDur,
                        audioTrimStartMs = opDto.audioTrimStartMs ?: target.audioTrimStartMs,
                        audioTrimEndMs = opDto.audioTrimEndMs ?: target.audioTrimEndMs
                    )
                }
                "replace" -> {
                    val nextCharId = opDto.newCharacterId?.takeIf { it.isNotBlank() }
                    val nextMedia = opDto.newImageAssetId?.let { mediaById[it] }
                    clips[idx] = when {
                        nextCharId != null -> target.copy(characterId = nextCharId)
                        nextMedia != null -> target.copy(
                            imagePath = nextMedia.localFilePath,
                            bundledBgKey = nextMedia.bundledResKey,
                            inlineSvgAssetId = null
                        )
                        else -> target
                    }
                }
                "tears" -> {
                    clips[idx] = target.copy(tearsConfig = buildTearsConfigFromDto(opDto.tears))
                }
                "shadow" -> {
                    clips[idx] = target.copy(shadowConfig = buildShadowConfigFromDto(opDto.shadow))
                }
                "adjust", "coloradjust" -> {
                    clips[idx] = target.copy(colorAdjust = buildColorAdjustFromDto(opDto.colorAdjust))
                }
                "mask" -> {
                    val cfg = buildMaskConfigFromDto(opDto.mask)
                    clips[idx] = target.copy(
                        maskType = cfg.type,
                        maskRadius = (opDto.mask?.radius ?: (cfg.width * 0.5f)).coerceIn(0.08f, 0.95f),
                        maskConfig = cfg
                    )
                }
                "pseudo3d", "pseudo_3d", "2.5d" -> {
                    clips[idx] = target.copy(
                        pseudo3D = buildPseudo3DConfigFromDto(opDto.pseudo3D ?: opDto.pseudo3d)
                    )
                }
            }
        }
    }

    /**
     * Compiles dialogue-driven cinematic camera shots (`focusTargetCharacterId` + [CameraShotType])
     * into smooth [CameraKeyframe]s that automatically frame & track speaking/walking characters
     * and cut to reaction shots.
     */
    private fun compileCinematicCameraShots(
        shots: List<ScriptCameraShotDto>,
        clips: List<TimelineClip>,
        fps: Int,
        sceneDurationFrames: Int
    ): Pair<List<CameraKeyframe>, Float> {
        if (shots.isEmpty()) return emptyList<CameraKeyframe>() to 0f

        val byFrame = LinkedHashMap<Int, CameraKeyframe>()
        var peakCameraShake = 0f

        fun findClipForTarget(charId: String?, clipId: String?): TimelineClip? {
            if (!clipId.isNullOrBlank()) {
                clips.firstOrNull { it.id == clipId }?.let { return it }
            }
            if (!charId.isNullOrBlank()) {
                clips.firstOrNull { it.characterId == charId || it.inlineSvgAssetId == charId }?.let { return it }
            }
            return null
        }

        val sortedShots = shots.sortedBy { shot ->
            shot.frame ?: shot.tSec?.let { (it * fps).roundToInt() } ?: 0
        }

        for (i in sortedShots.indices) {
            val shot = sortedShots[i]
            val startFrame = (shot.frame ?: shot.tSec?.let { (it * fps).roundToInt() } ?: 0)
                .coerceIn(0, (sceneDurationFrames - 1).coerceAtLeast(0))
            val shotType = parseEnumIgnoreCase<CameraShotType>(shot.shotType) ?: CameraShotType.WIDE_ESTABLISHING
            val primaryClip = findClipForTarget(shot.focusTargetCharacterId, shot.focusTargetClipId)
            val secondaryClip = findClipForTarget(shot.secondaryTargetCharacterId, null)

            val bez = shot.cubicBezier
            val easing = when {
                bez != null && bez.size >= 4 -> EasingType.CUSTOM_CUBIC
                shotType == CameraShotType.WHIP_PAN -> EasingType.EASE_OUT
                shotType == CameraShotType.SLOW_PUSH_IN -> EasingType.EASE_IN_OUT
                else -> parseEnumIgnoreCase<EasingType>(shot.easing) ?: EasingType.EASE_IN_OUT
            }

            fun resolveFrameXY(atFrame: Int): Pair<Float, Float> {
                if (shot.x != null && shot.y != null) return shot.x to shot.y
                if (shotType == CameraShotType.WIDE_ESTABLISHING && primaryClip == null) {
                    return 0.5f to 0.5f
                }
                val pEval = primaryClip?.let { KeyframeEvaluator.evaluate(it, atFrame) }
                val sEval = secondaryClip?.let { KeyframeEvaluator.evaluate(it, atFrame) }
                return when {
                    shotType == CameraShotType.MEDIUM_TWO_SHOT && pEval != null && sEval != null -> {
                        val mx = (pEval.x + sEval.x) * 0.5f
                        val my = ((pEval.y + sEval.y) * 0.5f + shotType.focusHeadBiasY).coerceIn(0.15f, 0.85f)
                        mx to my
                    }
                    shotType == CameraShotType.OVER_THE_SHOULDER && pEval != null -> {
                        val sideBias = if (sEval != null && sEval.x < pEval.x) -0.06f else 0.06f
                        (pEval.x + sideBias).coerceIn(0.12f, 0.88f) to
                            (pEval.y + shotType.focusHeadBiasY).coerceIn(0.15f, 0.85f)
                    }
                    pEval != null -> {
                        pEval.x.coerceIn(0.10f, 0.90f) to
                            (pEval.y + shotType.focusHeadBiasY).coerceIn(0.14f, 0.86f)
                    }
                    else -> (shot.x ?: 0.5f) to (shot.y ?: 0.5f)
                }
            }

            val (fx, fy) = resolveFrameXY(startFrame)
            val baseZoom = (shot.zoom ?: shotType.defaultZoom).coerceIn(0.4f, 3.2f)
            val baseRot = shot.rotation ?: shotType.defaultRollDeg

            if (shotType == CameraShotType.CAMERA_SHAKE) {
                peakCameraShake = max(peakCameraShake, shot.shakeIntensity ?: 0.45f)
            }

            byFrame[startFrame] = CameraKeyframe(
                frame = startFrame,
                x = fx,
                y = fy,
                zoom = baseZoom,
                rotation = baseRot,
                easing = easing,
                easingP1X = bez?.getOrNull(0) ?: 0.42f,
                easingP1Y = bez?.getOrNull(1) ?: 0f,
                easingP2X = bez?.getOrNull(2) ?: 0.58f,
                easingP2Y = bez?.getOrNull(3) ?: 1f
            )

            // Determine end of this shot (next shot start or explicit durationSec)
            val nextShotFrame = sortedShots.getOrNull(i + 1)?.let {
                it.frame ?: it.tSec?.let { s -> (s * fps).roundToInt() }
            }
            val endFrame = (shot.durationSec?.let { startFrame + (it * fps).roundToInt() }
                ?: nextShotFrame?.let { (it - 2).coerceAtLeast(startFrame) }
                ?: (sceneDurationFrames - 1)).coerceIn(startFrame, (sceneDurationFrames - 1).coerceAtLeast(0))

            // Add tracking / slow push-in end keyframe if target moves or shot pushes in
            if (endFrame > startFrame + 3) {
                val (endX, endY) = resolveFrameXY(endFrame)
                val endZoom = when (shotType) {
                    CameraShotType.SLOW_PUSH_IN -> (baseZoom * 1.28f).coerceAtMost(2.8f)
                    else -> baseZoom
                }
                val movedSignificantly = abs(endX - fx) > 0.015f || abs(endY - fy) > 0.015f || abs(endZoom - baseZoom) > 0.03f
                if (movedSignificantly) {
                    byFrame[endFrame] = CameraKeyframe(
                        frame = endFrame,
                        x = endX,
                        y = endY,
                        zoom = endZoom,
                        rotation = baseRot,
                        easing = EasingType.EASE_IN_OUT
                    )
                }
            }
        }

        return byFrame.values.sortedBy { it.frame } to peakCameraShake
    }

    /**
     * Compiles explicit `scenes[].cameraBoxes[]` (`id: "A"|"B"|"C"`, `startSec`, `endSec`,
     * `centerX`, `centerY`, `zoom`, `rotation`, `easing`, `cubicBezier`) into visual [CameraBoxClip]s
     * directly editable on the Director stage and orange Camera Track.
     */
    private fun compileCameraBoxes(
        rawBoxes: List<ScriptCameraBoxDto>,
        fps: Int,
        sceneDurationFrames: Int
    ): List<CameraBoxClip> {
        if (rawBoxes.isEmpty()) return emptyList()
        val maxF = sceneDurationFrames.coerceAtLeast(CameraBoxEngine.MIN_BOX_DURATION_FRAMES)
        val parsed = rawBoxes.mapIndexed { idx, dto ->
            val startF = (dto.startFrame
                ?: dto.startSec?.let { (it * fps).roundToInt() }
                ?: (idx * (maxF / rawBoxes.size.coerceAtLeast(1)))).coerceIn(0, (maxF - CameraBoxEngine.MIN_BOX_DURATION_FRAMES).coerceAtLeast(0))
            val defaultEnd = (startF + (maxF / rawBoxes.size.coerceAtLeast(1)).coerceAtLeast(CameraBoxEngine.MIN_BOX_DURATION_FRAMES))
                .coerceAtMost(maxF)
            val endF = (dto.endFrame
                ?: dto.endSec?.let { (it * fps).roundToInt() }
                ?: defaultEnd).coerceIn(
                (startF + CameraBoxEngine.MIN_BOX_DURATION_FRAMES).coerceAtMost(maxF),
                maxF.coerceAtLeast(startF + CameraBoxEngine.MIN_BOX_DURATION_FRAMES)
            )
            val bez = dto.cubicBezier
            val easing = when {
                bez != null && bez.size >= 4 -> EasingType.CUSTOM_CUBIC
                else -> parseEnumIgnoreCase<EasingType>(dto.easing) ?: EasingType.EASE_IN_OUT
            }
            val handles = if (bez != null && bez.size >= 4) {
                floatArrayOf(bez[0], bez[1], bez[2], bez[3])
            } else {
                KeyframeEvaluator.defaultBezierHandles(easing)
            }
            val rawLabel = (dto.label ?: dto.id)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 3 }
            CameraBoxClip(
                id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: "cam_box_${CameraBoxEngine.indexToLabel(idx).lowercase()}_$startF",
                label = rawLabel ?: CameraBoxEngine.indexToLabel(idx),
                startFrame = startF,
                endFrame = endF,
                centerX = (dto.centerX ?: dto.x ?: 0.5f).coerceIn(CameraBoxEngine.MIN_CENTER_NORM, CameraBoxEngine.MAX_CENTER_NORM),
                centerY = (dto.centerY ?: dto.y ?: 0.5f).coerceIn(CameraBoxEngine.MIN_CENTER_NORM, CameraBoxEngine.MAX_CENTER_NORM),
                zoom = (dto.zoom ?: 1.0f).coerceIn(CameraBoxEngine.MIN_ZOOM, CameraBoxEngine.MAX_ZOOM),
                rotation = (dto.rotation ?: 0f).coerceIn(-180f, 180f),
                easing = easing,
                easingP1X = handles[0],
                easingP1Y = handles[1],
                easingP2X = handles[2],
                easingP2Y = handles[3]
            )
        }
        return CameraBoxEngine.relabelChronologically(parsed)
    }

    private fun compileUniversalKeyframeTracks(
        rawTracks: List<ScriptUniversalKeyframeTrackDto>,
        fps: Int,
        sceneDurationFrames: Int
    ): List<UniversalKeyframeTrack> {
        if (rawTracks.isEmpty()) return emptyList()
        val maxFrame = (sceneDurationFrames * 4).coerceAtLeast(fps * 30)
        return rawTracks.mapNotNull { tDto ->
            val targetId = tDto.targetId?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val propertyPath = tDto.propertyPath?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val rawKfs = tDto.keyframes.orEmpty()
            if (rawKfs.isEmpty()) return@mapNotNull null

            val inferredValueType = parseEnumIgnoreCase<UniversalValueType>(tDto.valueType) ?: run {
                val sample = rawKfs.first()
                when {
                    sample.colorHex != null -> UniversalValueType.COLOR
                    sample.boolValue != null -> UniversalValueType.BOOLEAN
                    sample.stringValue != null -> UniversalValueType.STRING
                    (sample.vec2 != null && sample.vec2.size >= 2) ||
                        (sample.x != null && sample.y != null) ||
                        tDto.motionPath != null || !tDto.motionPoints.isNullOrEmpty() -> UniversalValueType.VEC2
                    else -> UniversalValueType.FLOAT
                }
            }

            val inferredDomain = parseEnumIgnoreCase<UniversalPropertyDomain>(tDto.domain) ?: run {
                val pLow = propertyPath.lowercase()
                val tLow = targetId.lowercase()
                when {
                    pLow.startsWith("bg.") || pLow.startsWith("colourgrading.") || pLow.startsWith("colorgrading.") ||
                        pLow.contains("parallax") || tLow == "bg" || tLow == "background" -> UniversalPropertyDomain.BACKGROUND_PARALLAX
                    pLow.startsWith("camera.") || tLow == "camera" -> UniversalPropertyDomain.CAMERA
                    pLow.startsWith("transition.") || tLow.startsWith("transition") -> UniversalPropertyDomain.TRANSITION
                    pLow.startsWith("vfx.") || pLow.startsWith("weather.") || tLow == "vfx" || tLow.startsWith("weather") -> UniversalPropertyDomain.VFX_WEATHER
                    pLow.startsWith("mask.") -> UniversalPropertyDomain.MASK
                    pLow.startsWith("svg.") -> UniversalPropertyDomain.INLINE_SVG
                    pLow.startsWith("transform.") || pLow.startsWith("character.") ||
                        pLow.startsWith("expression.") || pLow.startsWith("ik.") ||
                        pLow.startsWith("propsway.") || pLow.startsWith("pseudo3d.") -> UniversalPropertyDomain.CHARACTER
                    else -> UniversalPropertyDomain.CUSTOM
                }
            }

            val loopMode = parseEnumIgnoreCase<UniversalLoopMode>(tDto.loopMode) ?: UniversalLoopMode.ONCE

            val compiledKfs = rawKfs.map { k ->
                val f = (k.frame ?: k.tSec?.let { (it * fps).roundToInt() } ?: 0).coerceIn(0, maxFrame)
                val bez = k.cubicBezier
                val curve = when {
                    bez != null && bez.size >= 4 -> UniversalCurveType.CUSTOM_CUBIC
                    else -> parseEnumIgnoreCase<UniversalCurveType>(k.curve ?: k.easing) ?: UniversalCurveType.EASE_IN_OUT
                }
                UniversalKeyframe(
                    frame = f,
                    floatValue = k.floatValue ?: k.value,
                    vec2X = k.vec2?.getOrNull(0) ?: k.x,
                    vec2Y = k.vec2?.getOrNull(1) ?: k.y,
                    colorHex = k.colorHex,
                    boolValue = k.boolValue,
                    stringValue = k.stringValue,
                    curve = curve,
                    bezierP1X = (bez?.getOrNull(0) ?: 0.42f).coerceIn(0f, 1f),
                    bezierP1Y = (bez?.getOrNull(1) ?: 0f).coerceIn(-2f, 3f),
                    bezierP2X = (bez?.getOrNull(2) ?: 0.58f).coerceIn(0f, 1f),
                    bezierP2Y = (bez?.getOrNull(3) ?: 1f).coerceIn(-2f, 3f),
                    springStiffness = (k.springStiffness ?: 180f).coerceIn(10f, 2000f),
                    springDamping = (k.springDamping ?: 14f).coerceIn(0.5f, 200f)
                )
            }.sortedBy { it.frame }.distinctBy { it.frame }

            val rawPts = tDto.motionPath?.controlPoints ?: tDto.motionPath?.points ?: tDto.motionPoints
            val motionSpec = if (!rawPts.isNullOrEmpty() && rawPts.size >= 2) {
                UniversalMotionPathSpec(
                    controlPoints = rawPts.map { NormalizedPoint(it.x.coerceIn(-1f, 2f), it.y.coerceIn(-1f, 2f)) },
                    autoOrientToPath = tDto.motionPath?.autoOrientToPath ?: tDto.autoOrientToPath ?: false,
                    orientOffsetDeg = tDto.motionPath?.orientOffsetDeg ?: tDto.orientOffsetDeg ?: 0f
                )
            } else null

            UniversalKeyframeTrack(
                id = tDto.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                targetId = targetId,
                propertyPath = propertyPath,
                domain = inferredDomain,
                valueType = inferredValueType,
                loopMode = loopMode,
                enabled = tDto.enabled ?: true,
                motionPath = motionSpec,
                keyframes = compiledKfs
            )
        }
    }

    private inline fun <reified T : Enum<T>> parseEnumIgnoreCase(raw: String?): T? {
        if (raw.isNullOrBlank()) return null
        val norm = raw.trim().replace('-', '_').replace(' ', '_')
        return enumValues<T>().firstOrNull { it.name.equals(norm, ignoreCase = true) }
    }

    /**
     * Built-in 100% offline demo `.fcscript.json` showcasing inline SVG spawning (swaying tree),
     * a custom animation, a custom iris+flash transition, dialogue auto-focus camera shots,
     * curved motion path, VFX, and colour grading.
     */
    fun sampleDemoDirectorScriptJson(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>
    ): String {
        val heroId = characters.firstOrNull()?.id ?: "hero_1"
        val buddyId = characters.getOrNull(1)?.id ?: heroId
        return """
{
  "format": "framecraft.director_script",
  "schemaVersion": 3,
  "ratio": "${project.aspectRatioPreset.label}",
  "fps": ${project.fps},
  "inlineSvgAssets": [
    {
      "id": "svg_breezy_tree",
      "name": "Breezy Pine Tree",
      "type": "TREE",
      "viewBox": "0 0 256 256",
      "svgXml": "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 256 256'><g id='trunk' data-pivot='128,236'><rect x='114' y='140' width='28' height='104' rx='8' fill='#7C4A27'/></g><g id='tree_canopy' data-pivot='128,144'><circle cx='128' cy='94' r='62' fill='#1F7A52'/><circle cx='86' cy='116' r='42' fill='#2DA36B'/><circle cx='170' cy='116' r='42' fill='#186342'/></g></svg>"
    }
  ],
  "customAnimations": {
    "gentle_tree_breeze": {
      "durationSec": 2.4,
      "loopMode": "PING_PONG",
      "tracks": [
        {
          "targetNodeId": "tree_canopy",
          "keyframes": [
            { "t": 0.0, "rotation": -5.0, "scaleX": 1.0, "scaleY": 1.0, "cubicBezier": [0.42, 0.0, 0.58, 1.0] },
            { "t": 1.0, "rotation": 6.0, "scaleX": 1.03, "scaleY": 0.98, "cubicBezier": [0.42, 0.0, 0.58, 1.0] }
          ]
        }
      ]
    },
    "excited_wave_bounce": {
      "durationSec": 1.2,
      "loopMode": "PING_PONG",
      "tracks": [
        {
          "targetNodeId": "RIGHT_ARM",
          "keyframes": [
            { "t": 0.0, "rotation": -18.0, "cubicBezier": [0.34, 1.4, 0.64, 1.0] },
            { "t": 1.0, "rotation": 26.0, "cubicBezier": [0.34, 1.4, 0.64, 1.0] }
          ]
        },
        {
          "targetNodeId": "HEAD",
          "keyframes": [
            { "t": 0.0, "rotation": -6.0 },
            { "t": 1.0, "rotation": 8.0 }
          ]
        }
      ]
    }
  },
  "customTransitions": {
    "golden_iris_reveal": {
      "durationSec": 0.65,
      "clipPathType": "IRIS_CIRCLE",
      "angleDeg": 0.0,
      "outgoing": { "dx": 0.0, "dy": 0.0, "scale": 1.06, "rotation": 0.0, "alpha": 0.2 },
      "incoming": { "dx": 0.0, "dy": 0.0, "scale": 1.0, "rotation": 0.0, "alpha": 1.0 },
      "flashOverlay": { "colorHex": "#FDE68A", "peakAlpha": 0.35 },
      "cubicBezier": [0.22, 1.0, 0.36, 1.0]
    }
  },
  "scenes": [
    {
      "name": "Golden Grove Dialogue",
      "durationSec": 5.0,
      "backgroundColorHex": "#14263B",
      "colourGrading": "GOLDEN_HOUR",
      "vfx": { "particleType": "FIREFLIES", "intensity": 0.7, "speed": 1.0, "vignette": 0.25 },
      "customTransitionInId": "golden_iris_reveal",
      "layers": [
        { "id": "layer_tree", "name": "Breezy Tree", "type": "IMAGE", "zIndex": 0, "blendMode": "NORMAL" },
        { "id": "layer_hero", "name": "Speaker", "type": "CHARACTER", "zIndex": 1, "blendMode": "NORMAL" },
        { "id": "layer_buddy", "name": "Listener", "type": "CHARACTER", "zIndex": 2, "blendMode": "NORMAL" },
        { "id": "layer_caption", "name": "Speech Bubble", "type": "TEXT", "zIndex": 3, "blendMode": "NORMAL" }
      ],
      "clips": [
        {
          "id": "clip_tree",
          "layerId": "layer_tree",
          "name": "Breezy Pine Tree",
          "inlineSvgAssetId": "svg_breezy_tree",
          "customAnimationId": "gentle_tree_breeze",
          "startSec": 0.0,
          "durationSec": 5.0,
          "keyframes": [
            { "tSec": 0.0, "x": 0.18, "y": 0.62, "scaleX": 1.35, "scaleY": 1.35 }
          ]
        },
        {
          "id": "clip_hero",
          "layerId": "layer_hero",
          "name": "Speaker",
          "characterId": "$heroId",
          "startSec": 0.0,
          "durationSec": 5.0,
          "animationPreset": "TALKING",
          "customAnimationId": "excited_wave_bounce",
          "facialExpression": "HAPPY",
          "motionPath": [
            { "x": 0.28, "y": 0.82 },
            { "x": 0.36, "y": 0.78 },
            { "x": 0.40, "y": 0.82 }
          ],
          "keyframes": [
            { "tSec": 0.0, "x": 0.28, "y": 0.82, "scaleX": 0.95, "scaleY": 0.95, "easing": "EASE_IN_OUT" },
            { "tSec": 2.2, "x": 0.40, "y": 0.82, "scaleX": 0.98, "scaleY": 0.98, "easing": "EASE_OUT" }
          ]
        },
        {
          "id": "clip_buddy",
          "layerId": "layer_buddy",
          "name": "Listener",
          "characterId": "$buddyId",
          "startSec": 0.0,
          "durationSec": 5.0,
          "animationPreset": "IDLE_HAPPY",
          "facialExpression": "LAUGHING",
          "flipX": true,
          "keyframes": [
            { "tSec": 0.0, "x": 0.72, "y": 0.82, "scaleX": 0.95, "scaleY": 0.95 }
          ]
        },
        {
          "id": "clip_speech",
          "layerId": "layer_caption",
          "name": "Dialogue",
          "startSec": 1.0,
          "durationSec": 3.0,
          "textContent": "The forest is alive tonight!",
          "textColorHex": "#0F172A",
          "textBubbleStyle": "SPEECH",
          "keyframes": [
            { "tSec": 0.0, "x": 0.42, "y": 0.34, "scaleX": 0.92, "scaleY": 0.92 }
          ]
        }
      ],
      "cameraShots": [
        { "tSec": 0.0, "shotType": "WIDE_ESTABLISHING" },
        { "tSec": 1.2, "shotType": "CLOSE_UP_SPEAKER", "focusTargetClipId": "clip_hero" },
        { "tSec": 3.4, "shotType": "EXTREME_CLOSE_UP_REACTION", "focusTargetClipId": "clip_buddy" }
      ]
    }
  ]
}
        """.trimIndent()
    }
}
