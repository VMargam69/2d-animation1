package com.example.engine

import android.content.Context
import com.example.model.*
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 100% Offline FrameCraft 2D Python Script Engine (`fpy`).
 *
 * Executes real Python 3 scripts inside embedded C++ PocketPy v2.2.0 ([NativePythonBridge])
 * and compiles the emitted sandboxed `fpy` operations into fully editable [ProjectDocument]
 * scenes, characters, lip-sync dialogue beats, camera boxes, weather/VFX, props, inline SVGs,
 * and keyframes.
 */
object FrameCraftPythonEngine {

    enum class ScriptRunMode(val label: String, val subtitle: String) {
        EDIT_CURRENT("Edit Current Scene", "Modifies or adds to active scene"),
        REPLACE_PROJECT("New / Replace Timeline", "Builds fresh scenes from script"),
        APPEND_SCENES("Append Scenes", "Adds new scenes after existing ones")
    }

    data class PythonCompileReport(
        val isValid: Boolean,
        val engineName: String,
        val opCount: Int = 0,
        val budgetExceeded: Boolean = false,
        val sceneCount: Int = 0,
        val clipCount: Int = 0,
        val characterCount: Int = 0,
        val dialogueBeatCount: Int = 0,
        val lipSyncBeatCount: Int = 0,
        val cameraShotCount: Int = 0,
        val keyframeCount: Int = 0,
        val inlineSvgCount: Int = 0,
        val totalDurationSec: Float = 0f,
        val stdout: String = "",
        val sanitizedScript: String = "",
        val warnings: List<String> = emptyList(),
        val error: String? = null
    )

    data class PythonCompileResult(
        val project: ProjectDocument,
        val spawnedCharacters: List<CharacterRigDefinition>,
        val spawnedMediaAssets: List<LocalMediaAsset>,
        val report: PythonCompileReport
    )

    /** Returns true if pasted input looks like legacy `.fcscript.json` rather than Python (`fpy`). */
    fun looksLikeLegacyJson(raw: String): Boolean {
        val t = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .trim()
        return t.startsWith("{") && (t.contains("\"scenes\"") || t.contains("\"format\""))
    }

    /**
     * Runs a fast PocketPy dry-run & compiles a preview report without mutating saved project state.
     */
    fun dryRun(
        rawScript: String,
        currentProject: ProjectDocument,
        existingCharacters: List<CharacterRigDefinition>,
        existingMediaAssets: List<LocalMediaAsset>,
        runMode: ScriptRunMode = ScriptRunMode.EDIT_CURRENT
    ): PythonCompileReport {
        val summary = FpyApiRegistry.buildLiveSceneSummary(currentProject, existingCharacters, existingMediaAssets)
        val charsCsv = FpyApiRegistry.buildCharacterCsv(existingCharacters)
        val animsCsv = FpyApiRegistry.buildAnimationCatalogCsv()
        val exec = NativePythonBridge.execute(rawScript, summary, charsCsv, animsCsv)
        val cleaned = NativePythonBridge.sanitizePythonInput(rawScript)
        if (!exec.ok) {
            return PythonCompileReport(
                isValid = false,
                engineName = exec.engine,
                opCount = exec.opCount,
                budgetExceeded = exec.budgetExceeded,
                stdout = exec.stdout,
                sanitizedScript = cleaned,
                error = exec.error.ifBlank { "Python execution failed" }
            )
        }
        val compiled = compileOpsIntoProject(
            context = null,
            ops = exec.ops,
            exec = exec,
            sanitizedScript = cleaned,
            currentProject = currentProject,
            existingCharacters = existingCharacters,
            existingMediaAssets = existingMediaAssets,
            runMode = runMode
        )
        return compiled.report
    }

    /**
     * Executes [rawScript] in PocketPy v2.2.0 and compiles all emitted `fpy` ops into a [ProjectDocument].
     */
    fun executeAndCompile(
        context: Context?,
        rawScript: String,
        currentProject: ProjectDocument,
        existingCharacters: List<CharacterRigDefinition>,
        existingMediaAssets: List<LocalMediaAsset>,
        runMode: ScriptRunMode = ScriptRunMode.EDIT_CURRENT
    ): Result<PythonCompileResult> {
        val summary = FpyApiRegistry.buildLiveSceneSummary(currentProject, existingCharacters, existingMediaAssets)
        val charsCsv = FpyApiRegistry.buildCharacterCsv(existingCharacters)
        val animsCsv = FpyApiRegistry.buildAnimationCatalogCsv()
        val cleaned = NativePythonBridge.sanitizePythonInput(rawScript)
        val exec = NativePythonBridge.execute(cleaned, summary, charsCsv, animsCsv)
        if (!exec.ok) {
            return Result.failure(IllegalArgumentException(exec.error.ifBlank { "Python script error" }))
        }
        return runCatching {
            compileOpsIntoProject(
                context = context,
                ops = exec.ops,
                exec = exec,
                sanitizedScript = cleaned,
                currentProject = currentProject,
                existingCharacters = existingCharacters,
                existingMediaAssets = existingMediaAssets,
                runMode = runMode
            )
        }
    }

    internal fun compileOpsIntoProject(
        context: Context?,
        ops: List<NativePythonBridge.FpyOperation>,
        exec: NativePythonBridge.PythonExecutionResult,
        sanitizedScript: String,
        currentProject: ProjectDocument,
        existingCharacters: List<CharacterRigDefinition>,
        existingMediaAssets: List<LocalMediaAsset>,
        runMode: ScriptRunMode
    ): PythonCompileResult {
        val warnings = mutableListOf<String>()
        var projectName = currentProject.name
        var ratioPreset = currentProject.aspectRatioPreset
        var width = currentProject.width
        var height = currentProject.height
        var fps = currentProject.fps.coerceIn(12, 60)
        var audioDucking = currentProject.audioDucking
        val inlineSvgAssets = currentProject.inlineSvgAssets.toMutableMap()
        val spawnedCharacters = mutableListOf<CharacterRigDefinition>()
        val spawnedMedia = mutableListOf<LocalMediaAsset>()

        val hasAddScene = ops.any { it.op == "add_scene" }
        val effectiveMode = when {
            runMode == ScriptRunMode.EDIT_CURRENT && hasAddScene && ops.any { it.op == "set_project" } ->
                ScriptRunMode.REPLACE_PROJECT
            else -> runMode
        }

        val scenes = when (effectiveMode) {
            ScriptRunMode.REPLACE_PROJECT -> mutableListOf()
            ScriptRunMode.APPEND_SCENES -> currentProject.scenes.toMutableList()
            ScriptRunMode.EDIT_CURRENT -> currentProject.scenes.ifEmpty { listOf(AnimationScene()) }.toMutableList()
        }

        var activeSceneIdx = when (effectiveMode) {
            ScriptRunMode.REPLACE_PROJECT -> -1
            ScriptRunMode.APPEND_SCENES -> (scenes.size - 1).coerceAtLeast(-1)
            ScriptRunMode.EDIT_CURRENT -> currentProject.activeSceneIndex.coerceIn(0, (scenes.size - 1).coerceAtLeast(0))
        }

        fun ensureActiveScene(): AnimationScene {
            if (activeSceneIdx !in scenes.indices) {
                val created = AnimationScene(
                    name = "Scene ${scenes.size + 1}",
                    durationFrames = fps * 6
                )
                scenes.add(created)
                activeSceneIdx = scenes.lastIndex
            }
            return scenes[activeSceneIdx]
        }

        fun updateActiveScene(block: (AnimationScene) -> AnimationScene) {
            val cur = ensureActiveScene()
            scenes[activeSceneIdx] = block(cur)
        }

        fun ensureLayer(scene: AnimationScene, type: LayerType, preferredName: String? = null): Pair<AnimationScene, AnimationLayer> {
            val existing = scene.layers.firstOrNull {
                it.type == type && (preferredName == null || it.name.equals(preferredName, ignoreCase = true))
            } ?: scene.layers.firstOrNull { it.type == type }
            if (existing != null) return scene to existing
            val layer = AnimationLayer(
                name = preferredName ?: type.displayName,
                type = type,
                orderIndex = scene.layers.size
            )
            return scene.copy(layers = scene.layers + layer) to layer
        }

        fun resolveCharacter(name: String, characterId: String): CharacterRigDefinition? {
            if (characterId.isNotBlank()) {
                existingCharacters.firstOrNull { it.id == characterId }?.let { return it }
            }
            existingCharacters.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
            existingCharacters.firstOrNull { it.name.contains(name, ignoreCase = true) }?.let { return it }
            return existingCharacters.firstOrNull()
        }

        fun findClipIndex(scene: AnimationScene, target: String, atFrame: Int = -1): Int {
            val exactMatches = scene.clips.withIndex().filter { it.value.name.equals(target, ignoreCase = true) }
            val candidates = if (exactMatches.isNotEmpty()) {
                exactMatches
            } else {
                scene.clips.withIndex().filter {
                    it.value.id == target || it.value.name.contains(target, ignoreCase = true)
                }
            }
            if (candidates.isEmpty()) return -1
            if (atFrame >= 0) {
                candidates.lastOrNull { atFrame in it.value.startFrame until it.value.endFrame }?.let { return it.index }
                candidates.lastOrNull { it.value.startFrame <= atFrame }?.let { return it.index }
            }
            return candidates.last().index
        }

        fun secToFrame(sec: Float): Int = (sec.coerceAtLeast(0f) * fps).roundToInt()

        var dialogueCount = 0
        var lipSyncBeatCount = 0
        var cameraShotCount = 0
        var inlineSvgCount = 0
        var keyframeCount = 0

        for (op in ops) {
            when (op.op) {
                "set_project" -> {
                    val n = op.str("name").trim()
                    if (n.isNotEmpty()) projectName = n
                    val r = parseAspectRatio(op.str("ratio", "16:9"))
                    ratioPreset = r
                    width = r.defaultWidth
                    height = r.defaultHeight
                    fps = op.intVal("fps", fps).coerceIn(12, 60)
                }

                "add_scene" -> {
                    val sName = op.str("name", "Scene ${scenes.size + 1}").ifBlank { "Scene ${scenes.size + 1}" }
                    val durSec = op.num("duration", 6f).coerceIn(1f, 180f)
                    val bgTop = normalizeHex(op.str("bg_top", "#1A2438"), "#1A2438")
                    val bgAsset = op.str("bg_asset")
                    val resolvedAsset = resolveMediaAsset(bgAsset, existingMediaAssets)
                    val newScene = AnimationScene(
                        name = sName,
                        backgroundColorHex = bgTop,
                        backgroundBundledKey = resolvedAsset?.bundledResKey,
                        backgroundImagePath = resolvedAsset?.localFilePath,
                        durationFrames = max(fps, secToFrame(durSec))
                    )
                    scenes.add(newScene)
                    activeSceneIdx = scenes.lastIndex
                }

                "set_background" -> {
                    val topHex = normalizeHex(op.str("top_hex", "#1A2438"), "#1A2438")
                    val assetId = op.str("asset_id")
                    val resolved = resolveMediaAsset(assetId, existingMediaAssets)
                    updateActiveScene { sc ->
                        sc.copy(
                            backgroundColorHex = topHex,
                            backgroundBundledKey = resolved?.bundledResKey ?: sc.backgroundBundledKey,
                            backgroundImagePath = resolved?.localFilePath ?: sc.backgroundImagePath
                        )
                    }
                }

                "set_world" -> {
                    val biome = parseWorldBiome(op.str("biome", "VILLAGE_COURTYARD"))
                    val timeOfDay = ProceduralWorld2DEngine.normalizeHours(op.num("time_of_day", biome.defaultTimeOfDay))
                    val seed = op.num("seed", 42f).toInt()
                    val clouds = op.num("clouds", 0.55f).coerceIn(0f, 1f)
                    val godRays = op.num("god_rays", 0.5f).coerceIn(0f, 1f)
                    val wind = op.num("wind", 0.5f).coerceIn(0f, 1f)
                    val foreground = op.bool("foreground", true)
                    updateActiveScene { sc ->
                        val existing = sc.vfxConfig.worldConfig
                        val worldCfg = existing.copy(
                            enabled = biome != World2DBiome.NONE,
                            biome = biome,
                            timeOfDayHours = timeOfDay,
                            seed = seed,
                            cloudDensity = clouds,
                            godRaysIntensity = godRays,
                            windStrength = wind,
                            foregroundFoliageEnabled = foreground,
                            groundShadowEnabled = true
                        )
                        sc.copy(vfxConfig = sc.vfxConfig.copy(worldConfig = worldCfg))
                    }
                }

                "set_world_anim" -> {
                    val scroll = parseWorldScrollMode(op.str("scroll", "NONE"))
                    val scrollSpeed = op.num("scroll_speed", 0.35f).coerceIn(0f, 1.5f)
                    val motionSpeed = op.num("motion_speed", 1.0f).coerceIn(0f, 3.0f)
                    val timelapse = op.bool("timelapse", false)
                    val endHour = ProceduralWorld2DEngine.normalizeHours(op.num("end_hour", 21.5f))
                    val driftZoom = op.num("drift_zoom", 0f).coerceIn(0f, 0.5f)
                    updateActiveScene { sc ->
                        val prevWorld = sc.vfxConfig.worldConfig
                        val updatedAnim = prevWorld.animation.copy(
                            scrollMode = scroll,
                            scrollSpeed = scrollSpeed,
                            motionSpeed = motionSpeed,
                            timelapseEnabled = timelapse,
                            timelapseEndHour = endHour,
                            driftZoomAmount = driftZoom
                        )
                        sc.copy(
                            vfxConfig = sc.vfxConfig.copy(
                                worldConfig = prevWorld.copy(animation = updatedAnim)
                            )
                        )
                    }
                }

                "set_weather" -> {
                    val style = parseWeatherStyle(op.str("style", "NONE"))
                    val intensity = op.num("intensity", 0.6f).coerceIn(0f, 1f)
                    updateActiveScene { sc ->
                        val cfg = WeatherParticleConfig(
                            enabled = style != WeatherParticleStyle.NONE,
                            style = style,
                            density = intensity,
                            opacity = (0.45f + intensity * 0.45f).coerceIn(0.2f, 0.95f)
                        )
                        sc.copy(
                            vfxConfig = sc.vfxConfig.copy(weatherConfig = cfg),
                            weatherLayers = if (cfg.isActive) listOf(cfg) else emptyList()
                        )
                    }
                }

                "set_vfx" -> {
                    val pType = parseParticleType(op.str("style", "NONE"))
                    val mood = parseLightingMood(op.str("color_grade", "NONE"))
                    val chroma = parseChromaKey(op.str("chroma_key", "NONE"))
                    updateActiveScene { sc ->
                        sc.copy(
                            chromaKeyMode = chroma,
                            vfxConfig = sc.vfxConfig.copy(
                                particleType = pType,
                                lightingMood = mood
                            )
                        )
                    }
                }

                "add_character" -> {
                    val name = op.str("name", "Hero").ifBlank { "Hero" }
                    val x = op.num("x", 0.5f).coerceIn(0.02f, 0.98f)
                    val y = op.num("y", 0.65f).coerceIn(0.05f, 0.96f)
                    val scale = op.num("scale", 1.0f).coerceIn(0.2f, 3.0f)
                    val orient = parseOrientation(op.str("orientation", "FRONT"))
                    val presetRaw = op.str("preset", "IDLE")
                    val resolvedFb = resolveFullBodyForPython(presetRaw)
                    val preset = resolvedFb?.fallbackPreset ?: parsePreset(presetRaw)
                    val exprRaw = op.str("expression", "NEUTRAL")
                    val expr = if (resolvedFb != null && (exprRaw.equals("NEUTRAL", true) || exprRaw.equals("AUTO", true))) {
                        resolvedFb.defaultExpression
                    } else {
                        parseExpression(exprRaw)
                    }
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 0f)
                    val charId = op.str("character_id")
                    val rig = resolveCharacter(name, charId)

                    updateActiveScene { sc ->
                        val (scWithLayer, layer) = ensureLayer(sc, LayerType.CHARACTER, "Characters")
                        val startF = secToFrame(startS)
                        val durF = if (durS > 0.05f) secToFrame(durS) else (scWithLayer.durationFrames - startF).coerceAtLeast(fps)
                        val clip = TimelineClip(
                            layerId = layer.id,
                            name = name,
                            startFrame = startF,
                            durationFrames = durF,
                            characterId = rig?.id,
                            orientation = orient,
                            animationPresetType = preset,
                            fullBodyAnimationId = resolvedFb?.id,
                            facialExpression = expr,
                            handPose = resolvedFb?.defaultHandPose ?: HandPoseType.OPEN,
                            keyframes = listOf(
                                TransformKeyframe(
                                    frame = 0,
                                    x = x,
                                    y = y,
                                    scaleX = scale,
                                    scaleY = scale
                                )
                            )
                        )
                        keyframeCount++
                        val newDur = max(scWithLayer.durationFrames, clip.endFrame)
                        scWithLayer.copy(
                            durationFrames = newDur,
                            clips = scWithLayer.clips + clip
                        )
                    }
                }

                "set_action" -> {
                    val target = op.str("target")
                    val presetRaw = op.str("preset", "IDLE")
                    val exprRaw = op.str("expression", "AUTO")
                    val orientRaw = op.str("orientation")
                    val fbIdRaw = op.str("full_body_id")
                    val resolvedFb = resolveFullBodyForPython(presetRaw, fbIdRaw)
                    val preset = resolvedFb?.fallbackPreset ?: parsePreset(presetRaw)
                    val expr = if (resolvedFb != null && exprRaw.equals("AUTO", true)) {
                        resolvedFb.defaultExpression
                    } else {
                        parseExpression(exprRaw)
                    }
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) {
                            warnings.add("set_action: clip '$target' not found")
                            sc
                        } else {
                            val clip = sc.clips[idx]
                            val nextFbId = when {
                                resolvedFb != null -> resolvedFb.id
                                fbIdRaw.isNotBlank() -> fbIdRaw
                                isExactLegacyPreset(presetRaw) -> null
                                else -> clip.fullBodyAnimationId
                            }
                            val updated = clip.copy(
                                animationPresetType = preset,
                                facialExpression = expr,
                                orientation = if (orientRaw.isNotBlank()) parseOrientation(orientRaw) else clip.orientation,
                                fullBodyAnimationId = nextFbId,
                                handPose = resolvedFb?.defaultHandPose ?: clip.handPose
                            )
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "talk" -> {
                    val target = op.str("target")
                    val text = op.str("text")
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 2.5f).coerceIn(0.3f, 60f)
                    val expr = parseExpression(op.str("expression", "TALKING"))
                    val orientRaw = op.str("orientation")
                    val bubbleStyle = parseBubbleStyle(op.str("bubble_style", "SPEECH"))
                    val shotRaw = op.str("camera_shot", "CLOSE_UP")

                    updateActiveScene { sc ->
                        val startF = secToFrame(startS)
                        val durF = max(6, secToFrame(durS))
                        val endF = startF + durF
                        val idx = findClipIndex(sc, target, atFrame = startF)
                        if (idx < 0) {
                            warnings.add("talk: clip '$target' not found")
                            sc
                        } else {
                            val clip = sc.clips[idx]
                            val requestedOrient = if (orientRaw.isNotBlank()) parseOrientation(orientRaw) else clip.orientation
                            val isLocomotion = clip.animationPresetType in LOCOMOTION_PRESETS
                            val needsBeatSplit = startF > clip.startFrame &&
                                (requestedOrient != clip.orientation || isLocomotion)

                            val clipsMut = sc.clips.toMutableList()
                            val speakerClip: TimelineClip
                            val focusTf: TransformKeyframe

                            if (needsBeatSplit) {
                                // Preserve prior walk/action clip cleanly up to startF and chain a seamless talking beat clip!
                                val splitLocal = (startF - clip.startFrame).coerceAtLeast(1)
                                focusTf = sampleClipTransformAt(clip, splitLocal)
                                val trimmedPrior = clip.copy(durationFrames = splitLocal)
                                clipsMut[idx] = trimmedPrior

                                val lipTracks = buildSyllableLipSyncTracks(text, 0, durF, fps)
                                lipSyncBeatCount += lipTracks.size
                                val facialTrack = SimultaneousTrackClip(
                                    trackType = SimultaneousTrackType.FACIAL_OVERRIDE,
                                    startLocalFrame = 0,
                                    durationFrames = durF,
                                    expressionOverride = expr
                                )
                                val remainingDur = max(durF, (sc.durationFrames - startF).coerceAtLeast(durF))
                                speakerClip = clip.copy(
                                    id = UUID.randomUUID().toString(),
                                    startFrame = startF,
                                    durationFrames = remainingDur,
                                    orientation = requestedOrient,
                                    flipHorizontal = if (requestedOrient == CharacterOrientation.FRONT || requestedOrient == CharacterOrientation.BACK) false else clip.flipHorizontal,
                                    animationPresetType = AnimationPresetType.TALKING,
                                    fullBodyAnimationId = null,
                                    facialExpression = expr,
                                    speakingMode = CharacterSpeakingMode.AUTO_LIP_SYNC,
                                    keyframes = listOf(focusTf.copy(frame = 0)),
                                    simultaneousTracks = listOf(facialTrack) + lipTracks
                                )
                                clipsMut.add(speakerClip)
                            } else {
                                val localStart = (startF - clip.startFrame).coerceAtLeast(0)
                                focusTf = sampleClipTransformAt(clip, localStart)
                                val lipTracks = buildSyllableLipSyncTracks(text, localStart, durF, fps)
                                lipSyncBeatCount += lipTracks.size
                                val talkTrack = SimultaneousTrackClip(
                                    trackType = SimultaneousTrackType.FACIAL_OVERRIDE,
                                    startLocalFrame = localStart,
                                    durationFrames = durF,
                                    expressionOverride = expr
                                )
                                // Keep speakingMode = AUTO_LIP_SYNC so mouth ONLY animates inside [startF, endF) via LIP_SYNC tracks!
                                speakerClip = clip.copy(
                                    speakingMode = CharacterSpeakingMode.AUTO_LIP_SYNC,
                                    orientation = requestedOrient,
                                    durationFrames = max(clip.durationFrames, endF - clip.startFrame),
                                    simultaneousTracks = clip.simultaneousTracks + talkTrack + lipTracks
                                )
                                clipsMut[idx] = speakerClip
                            }

                            val beat = DialogueOverlayBeat(
                                speakerCharacterId = speakerClip.characterId,
                                speakerClipId = speakerClip.id,
                                speakerName = speakerClip.name,
                                text = text,
                                language = detectLanguageCode(text),
                                startFrame = startF,
                                endFrame = endF,
                                showSpeechBubble = bubbleStyle != TextBubbleStyle.NONE && bubbleStyle != TextBubbleStyle.SUBTITLE,
                                showSubtitle = bubbleStyle == TextBubbleStyle.SUBTITLE,
                                bubbleStyle = if (bubbleStyle == TextBubbleStyle.SUBTITLE) TextBubbleStyle.SPEECH else bubbleStyle
                            )
                            dialogueCount++

                            val newCamBoxes = sc.cameraBoxes.toMutableList()
                            if (shotRaw.isNotBlank() && !shotRaw.equals("NONE", ignoreCase = true)) {
                                val shotType = parseCameraShotType(shotRaw)
                                val focusX = focusTf.x.coerceIn(0.12f, 0.88f)
                                val focusY = (focusTf.y + shotType.focusHeadBiasY).coerceIn(0.15f, 0.85f)
                                newCamBoxes.add(
                                    CameraBoxClip(
                                        label = ('A' + (newCamBoxes.size % 26)).toString(),
                                        startFrame = startF,
                                        endFrame = endF,
                                        centerX = focusX,
                                        centerY = focusY,
                                        zoom = shotType.defaultZoom,
                                        rotation = shotType.defaultRollDeg
                                    )
                                )
                                cameraShotCount++
                            }

                            sc.copy(
                                durationFrames = max(sc.durationFrames, endF),
                                clips = clipsMut,
                                dialogueOverlays = sc.dialogueOverlays + beat,
                                cameraBoxes = newCamBoxes
                            )
                        }
                    }
                }

                "walk_to" -> {
                    val target = op.str("target")
                    val toX = op.num("to_x", 0.5f).coerceIn(0.02f, 0.98f)
                    val toYRaw = op.num("to_y", -1f)
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 2.0f).coerceIn(0.2f, 60f)
                    val orientRaw = op.str("orientation")
                    val presetRaw = op.str("preset", "WALK")
                    val resolvedFb = resolveFullBodyForPython(presetRaw)
                    val preset = resolvedFb?.fallbackPreset ?: parsePreset(presetRaw)
                    val walkFbId = resolvedFb?.id

                    updateActiveScene { sc ->
                        val walkStartGlobal = secToFrame(startS)
                        val walkDurF = max(6, secToFrame(durS))
                        val walkEndGlobal = walkStartGlobal + walkDurF
                        val idx = findClipIndex(sc, target, atFrame = walkStartGlobal)
                        if (idx < 0) {
                            warnings.add("walk_to: clip '$target' not found")
                            sc
                        } else {
                            val clip = sc.clips[idx]
                            val localStart = (walkStartGlobal - clip.startFrame).coerceAtLeast(0)
                            val sampledStart = sampleClipTransformAt(clip, localStart)
                            val destY = if (toYRaw >= 0f) toYRaw.coerceIn(0.05f, 0.96f) else sampledStart.y
                            val walkingLeft = toX < sampledStart.x - 0.01f
                            val resolvedOrient = if (orientRaw.isNotBlank()) parseOrientation(orientRaw) else CharacterOrientation.SIDE
                            val resolvedFlip = if (abs(toX - sampledStart.x) > 0.01f) walkingLeft else clip.flipHorizontal

                            val needsBeatSplit = walkStartGlobal > clip.startFrame &&
                                (resolvedOrient != clip.orientation || preset != clip.animationPresetType || walkFbId != clip.fullBodyAnimationId || resolvedFlip != clip.flipHorizontal)

                            val clipsMut = sc.clips.toMutableList()
                            if (needsBeatSplit) {
                                val splitLocal = (walkStartGlobal - clip.startFrame).coerceAtLeast(1)
                                clipsMut[idx] = clip.copy(durationFrames = splitLocal)

                                val kfStart = sampledStart.copy(frame = 0, easing = EasingType.EASE_IN_OUT)
                                val kfEnd = sampledStart.copy(frame = walkDurF, x = toX, y = destY, easing = EasingType.EASE_IN_OUT)
                                keyframeCount += 2
                                val remainingDur = max(walkDurF + 1, (sc.durationFrames - walkStartGlobal).coerceAtLeast(walkDurF + 1))
                                val walkClip = clip.copy(
                                    id = UUID.randomUUID().toString(),
                                    startFrame = walkStartGlobal,
                                    durationFrames = remainingDur,
                                    orientation = resolvedOrient,
                                    flipHorizontal = resolvedFlip,
                                    animationPresetType = preset,
                                    fullBodyAnimationId = walkFbId,
                                    speakingMode = CharacterSpeakingMode.AUTO_LIP_SYNC,
                                    keyframes = listOf(kfStart, kfEnd),
                                    simultaneousTracks = emptyList()
                                )
                                clipsMut.add(walkClip)
                            } else {
                                val localEnd = localStart + walkDurF
                                val kfStart = sampledStart.copy(frame = localStart, easing = EasingType.EASE_IN_OUT)
                                val kfEnd = sampledStart.copy(frame = localEnd, x = toX, y = destY, easing = EasingType.EASE_IN_OUT)
                                val mergedKfs = mergeKeyframes(clip.keyframes, listOf(kfStart, kfEnd))
                                keyframeCount += 2
                                val updated = clip.copy(
                                    orientation = resolvedOrient,
                                    flipHorizontal = resolvedFlip,
                                    animationPresetType = preset,
                                    fullBodyAnimationId = walkFbId,
                                    durationFrames = max(clip.durationFrames, localEnd + 1),
                                    keyframes = mergedKfs
                                )
                                clipsMut[idx] = updated
                            }
                            sc.copy(
                                durationFrames = max(sc.durationFrames, walkEndGlobal),
                                clips = clipsMut
                            )
                        }
                    }
                }

                "set_orientation" -> {
                    val target = op.str("target")
                    val orient = parseOrientation(op.str("orientation", "FRONT"))
                    val flipX = op.bool("flip_x", false)
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val updated = sc.clips[idx].copy(orientation = orient, flipHorizontal = flipX)
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "set_expression" -> {
                    val target = op.str("target")
                    val expr = parseExpression(op.str("expression", "NEUTRAL"))
                    val mouth = parseMouthOverride(op.str("mouth"))
                    val eye = parseEyeOverride(op.str("eye"))
                    val brow = parseBrowOverride(op.str("brow"))
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val c = sc.clips[idx]
                            val updated = c.copy(
                                facialExpression = expr,
                                mouthShapeOverride = mouth ?: c.mouthShapeOverride,
                                eyeShapeOverride = eye ?: c.eyeShapeOverride,
                                eyebrowShapeOverride = brow ?: c.eyebrowShapeOverride
                            )
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "set_hand_pose" -> {
                    val target = op.str("target")
                    val handPose = parseHandPose(op.str("right", op.str("left", "OPEN")))
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val updated = sc.clips[idx].copy(handPose = handPose)
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "pose_ik" -> {
                    val target = op.str("target")
                    val offsets = PoseKeyframeOffsets(
                        headNodOffset = op.num("head", 0f),
                        torsoTiltOffset = op.num("torso", 0f),
                        leftArmOffset = op.num("l_arm", 0f),
                        leftForearmOffset = op.num("l_forearm", 0f),
                        rightArmOffset = op.num("r_arm", 0f),
                        rightForearmOffset = op.num("r_forearm", 0f),
                        leftLegOffset = op.num("l_leg", 0f),
                        rightLegOffset = op.num("r_leg", 0f)
                    )
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val c = sc.clips[idx]
                            val baseKf = c.keyframes.firstOrNull() ?: TransformKeyframe(0)
                            val updatedKfs = listOf(baseKf.copy(poseOffsets = offsets)) + c.keyframes.drop(1)
                            val updated = c.copy(keyframes = updatedKfs)
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "move" -> {
                    val target = op.str("target")
                    val x = op.num("x", 0.5f).coerceIn(0.0f, 1.0f)
                    val y = op.num("y", 0.65f).coerceIn(0.0f, 1.0f)
                    val scale = op.num("scale", -1f)
                    val rot = op.num("rotation", 0f)
                    val opacity = op.num("opacity", -1f)
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val c = sc.clips[idx]
                            val base = c.keyframes.firstOrNull() ?: TransformKeyframe(0)
                            val next = base.copy(
                                x = x,
                                y = y,
                                scaleX = if (scale > 0f) scale.coerceIn(0.1f, 4f) else base.scaleX,
                                scaleY = if (scale > 0f) scale.coerceIn(0.1f, 4f) else base.scaleY,
                                rotation = rot,
                                opacity = if (opacity >= 0f) opacity.coerceIn(0f, 1f) else base.opacity
                            )
                            val updated = c.copy(keyframes = listOf(next) + c.keyframes.drop(1))
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "add_keyframe" -> {
                    val target = op.str("target")
                    val tSec = op.num("t", 0f).coerceAtLeast(0f)
                    val x = op.num("x", -1f)
                    val y = op.num("y", -1f)
                    val scale = op.num("scale", -1f)
                    val rot = op.num("rotation", 0f)
                    val opacity = op.num("opacity", -1f)
                    val easing = parseEasing(op.str("easing", "EASE_IN_OUT"))
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) {
                            warnings.add("add_keyframe: clip '$target' not found")
                            sc
                        } else {
                            val c = sc.clips[idx]
                            val localFrame = (secToFrame(tSec) - c.startFrame).coerceAtLeast(0)
                            val ref = c.keyframes.lastOrNull { it.frame <= localFrame } ?: c.keyframes.firstOrNull() ?: TransformKeyframe(0)
                            val kf = ref.copy(
                                frame = localFrame,
                                x = if (x >= 0f) x.coerceIn(0f, 1f) else ref.x,
                                y = if (y >= 0f) y.coerceIn(0f, 1f) else ref.y,
                                scaleX = if (scale > 0f) scale.coerceIn(0.1f, 4f) else ref.scaleX,
                                scaleY = if (scale > 0f) scale.coerceIn(0.1f, 4f) else ref.scaleY,
                                rotation = rot,
                                opacity = if (opacity >= 0f) opacity.coerceIn(0f, 1f) else ref.opacity,
                                easing = easing
                            )
                            keyframeCount++
                            val updated = c.copy(
                                durationFrames = max(c.durationFrames, localFrame + 1),
                                keyframes = mergeKeyframes(c.keyframes, listOf(kf))
                            )
                            sc.copy(
                                durationFrames = max(sc.durationFrames, updated.endFrame),
                                clips = sc.clips.toMutableList().apply { this[idx] = updated }
                            )
                        }
                    }
                }

                "set_motion_path" -> {
                    val target = op.str("target")
                    val ptsCsv = op.str("points_csv")
                    val points = ptsCsv.split(";").mapNotNull { token ->
                        val parts = token.trim().split(",")
                        if (parts.size >= 2) {
                            val px = parts[0].trim().toFloatOrNull()
                            val py = parts[1].trim().toFloatOrNull()
                            if (px != null && py != null) NormalizedPoint(px.coerceIn(0f, 1f), py.coerceIn(0f, 1f)) else null
                        } else null
                    }
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0 || points.size < 2) sc else {
                            val updated = sc.clips[idx].copy(motionPathControlPoints = points)
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "add_prop" -> {
                    val name = op.str("name", "Prop").ifBlank { "Prop" }
                    val propType = parsePropType(op.str("prop_type", "LANTERN"))
                    val x = op.num("x", 0.5f).coerceIn(0.02f, 0.98f)
                    val y = op.num("y", 0.65f).coerceIn(0.05f, 0.96f)
                    val scale = op.num("scale", 1.0f).coerceIn(0.2f, 3.0f)
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 0f)
                    val sway = op.bool("sway", false)

                    updateActiveScene { sc ->
                        val (scWithLayer, layer) = ensureLayer(sc, LayerType.SHAPE, "Props")
                        val startF = secToFrame(startS)
                        val durF = if (durS > 0.05f) secToFrame(durS) else (scWithLayer.durationFrames - startF).coerceAtLeast(fps)
                        val clip = TimelineClip(
                            layerId = layer.id,
                            name = name,
                            startFrame = startF,
                            durationFrames = durF,
                            propType = propType,
                            propSwayEnabled = sway,
                            shapeKind = ShapeKind.STAR,
                            shapeFillHex = "#F59E0B",
                            keyframes = listOf(TransformKeyframe(0, x = x, y = y, scaleX = scale, scaleY = scale))
                        )
                        scWithLayer.copy(
                            durationFrames = max(scWithLayer.durationFrames, clip.endFrame),
                            clips = scWithLayer.clips + clip
                        )
                    }
                }

                "attach_prop" -> {
                    val target = op.str("target")
                    val propType = parsePropType(op.str("prop_type", "SWORD"))
                    val socket = parsePropSocket(op.str("socket", "RIGHT_HAND"))
                    val scale = op.num("scale", 1.0f).coerceIn(0.25f, 3.0f)
                    val offsetX = op.num("offset_x", 0f).coerceIn(-60f, 60f)
                    val offsetY = op.num("offset_y", 0f).coerceIn(-60f, 60f)
                    val rotation = op.num("rotation", 0f).coerceIn(-180f, 180f)
                    val behind = op.bool("behind", false)
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val endS = op.num("end", -1f)

                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val clip = sc.clips[idx]
                            val updated = if (propType == CharacterPropType.NONE) {
                                PropSocketAssetCache.updateSocketOnClip(clip, socket, null)
                            } else {
                                val startLocal = (secToFrame(startS) - clip.startFrame).coerceAtLeast(0)
                                val endLocal = if (endS >= 0f) {
                                    (secToFrame(endS) - clip.startFrame).coerceAtLeast(startLocal)
                                } else {
                                    -1
                                }
                                val att = BoneSocketAttachment(
                                    id = "fpy_${socket.name.lowercase()}",
                                    socket = socket,
                                    propType = propType,
                                    scale = scale,
                                    offsetX = offsetX,
                                    offsetY = offsetY,
                                    rotationDeg = rotation,
                                    zOrder = if (behind) PropSocketZOrder.BEHIND else PropSocketZOrder.AUTO,
                                    startLocalFrame = startLocal,
                                    endLocalFrame = endLocal
                                )
                                PropSocketAssetCache.updateSocketOnClip(clip, socket, att)
                            }
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "set_cloth_physics" -> {
                    val target = op.str("target")
                    val enabled = op.bool("enabled", true)
                    val wind = op.num("wind", 0.5f).coerceIn(0f, 1.5f)
                    val stiffness = op.num("stiffness", 0.5f).coerceIn(0.1f, 1.0f)
                    val gravity = op.num("gravity", 0.8f).coerceIn(0.2f, 1.5f)
                    val flow = op.num("flow", 1.0f).coerceIn(0f, 1.8f)

                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val updated = sc.clips[idx].copy(
                                clothPhysics = ClothPhysicsConfig(
                                    enabled = enabled,
                                    windStrength = wind,
                                    stiffness = stiffness,
                                    gravity = gravity,
                                    flowMultiplier = flow
                                )
                            )
                            sc.copy(clips = sc.clips.toMutableList().apply { this[idx] = updated })
                        }
                    }
                }

                "set_ambient_life" -> {
                    val birds = op.num("birds", 4f).toInt().coerceIn(0, 8)
                    val butterflies = op.num("butterflies", 5f).toInt().coerceIn(0, 10)
                    val fish = op.num("fish", 3f).toInt().coerceIn(0, 6)
                    val animals = op.bool("animals", true)
                    val flagWind = op.num("flag_wind", 0.6f).coerceIn(0f, 1.5f)
                    val anyActive = birds > 0 || butterflies > 0 || fish > 0 || animals

                    updateActiveScene { sc ->
                        val world = sc.vfxConfig.worldConfig
                        val updatedWorld = world.copy(
                            ambientWildlife = anyActive,
                            ambientLife = world.ambientLife.copy(
                                enabled = anyActive,
                                birdCount = birds,
                                butterflyCount = butterflies,
                                fishCount = fish,
                                grazingAnimalsEnabled = animals,
                                flagWindStrength = flagWind
                            )
                        )
                        sc.copy(vfxConfig = sc.vfxConfig.copy(worldConfig = updatedWorld))
                    }
                }

                "add_svg_asset" -> {
                    val name = op.str("name", "SvgProp").ifBlank { "SvgProp" }
                    val type = parseSvgAssetType(op.str("asset_type", "PROP"))
                    val svgXml = op.str("svg_xml").trim()
                    val x = op.num("x", 0.5f).coerceIn(0.02f, 0.98f)
                    val y = op.num("y", 0.65f).coerceIn(0.05f, 0.96f)
                    val scale = op.num("scale", 1.0f).coerceIn(0.15f, 3.5f)
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 0f)

                    if (svgXml.contains("<svg")) {
                        val assetId = "fpy_svg_${UUID.randomUUID().toString().take(8)}"
                        val rawDef = InlineSvgAssetDef(id = assetId, type = type, svgXml = svgXml)
                        val persisted = InlineSvgAssetSpawner.spawnAndPersist(context, rawDef)
                        if (persisted == null) {
                            warnings.add("add_svg_asset '$name': SVG rejected by sanitizer")
                            continue
                        }
                        inlineSvgAssets[assetId] = persisted
                        inlineSvgCount++

                        val spawnedPath: String? = persisted.localSvgPath
                        if (type == InlineSvgAssetType.CHARACTER) {
                            spawnedCharacters.add(InlineSvgAssetSpawner.buildCharacterRigFromInlineSvg(persisted, name))
                        } else {
                            val mediaType = if (type == InlineSvgAssetType.BG) MediaAssetType.BACKGROUND else MediaAssetType.SVG
                            spawnedMedia.add(
                                LocalMediaAsset(
                                    id = assetId,
                                    name = name,
                                    category = type.displayName,
                                    type = mediaType,
                                    localFilePath = persisted.localSvgPath,
                                    mimeType = "image/svg+xml",
                                    isBundled = false
                                )
                            )
                        }

                        updateActiveScene { sc ->
                            val (scWithLayer, layer) = ensureLayer(sc, LayerType.IMAGE, "SVG Props")
                            val startF = secToFrame(startS)
                            val durF = if (durS > 0.05f) secToFrame(durS) else (scWithLayer.durationFrames - startF).coerceAtLeast(fps)
                            val clip = TimelineClip(
                                layerId = layer.id,
                                name = name,
                                startFrame = startF,
                                durationFrames = durF,
                                inlineSvgAssetId = assetId,
                                imagePath = spawnedPath,
                                keyframes = listOf(TransformKeyframe(0, x = x, y = y, scaleX = scale, scaleY = scale))
                            )
                            scWithLayer.copy(
                                durationFrames = max(scWithLayer.durationFrames, clip.endFrame),
                                clips = scWithLayer.clips + clip
                            )
                        }
                    } else {
                        warnings.add("add_svg_asset '$name': missing <svg> root element")
                    }
                }

                "add_text" -> {
                    val text = op.str("text")
                    val x = op.num("x", 0.5f).coerceIn(0.05f, 0.95f)
                    val y = op.num("y", 0.86f).coerceIn(0.05f, 0.95f)
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 2.5f).coerceIn(0.3f, 60f)
                    val style = parseBubbleStyle(op.str("style", "SUBTITLE"))
                    val color = normalizeHex(op.str("color", "#FFFFFF"), "#FFFFFF")
                    val fontSizeScale = op.num("font_size", 1.0f).coerceIn(0.4f, 3.0f)

                    updateActiveScene { sc ->
                        val (scWithLayer, layer) = ensureLayer(sc, LayerType.TEXT, "Titles & Text")
                        val startF = secToFrame(startS)
                        val durF = max(6, secToFrame(durS))
                        val clip = TimelineClip(
                            layerId = layer.id,
                            name = text.take(24).ifBlank { "Text" },
                            startFrame = startF,
                            durationFrames = durF,
                            textContent = text,
                            textColorHex = color,
                            textSizeSp = 34f * fontSizeScale,
                            textBubbleStyle = style,
                            keyframes = listOf(TransformKeyframe(0, x = x, y = y))
                        )
                        scWithLayer.copy(
                            durationFrames = max(scWithLayer.durationFrames, clip.endFrame),
                            clips = scWithLayer.clips + clip
                        )
                    }
                }

                "add_shape" -> {
                    val name = op.str("name", "Shape").ifBlank { "Shape" }
                    val kind = parseShapeKind(op.str("kind", "CIRCLE"))
                    val x = op.num("x", 0.5f).coerceIn(0.02f, 0.98f)
                    val y = op.num("y", 0.5f).coerceIn(0.02f, 0.98f)
                    val scale = op.num("scale", 1.0f).coerceIn(0.15f, 4.0f)
                    val color = normalizeHex(op.str("color", "#38BDF8"), "#38BDF8")
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 0f)

                    updateActiveScene { sc ->
                        val (scWithLayer, layer) = ensureLayer(sc, LayerType.SHAPE, "Shapes")
                        val startF = secToFrame(startS)
                        val durF = if (durS > 0.05f) secToFrame(durS) else (scWithLayer.durationFrames - startF).coerceAtLeast(fps)
                        val clip = TimelineClip(
                            layerId = layer.id,
                            name = name,
                            startFrame = startF,
                            durationFrames = durF,
                            shapeKind = kind,
                            shapeFillHex = color,
                            keyframes = listOf(TransformKeyframe(0, x = x, y = y, scaleX = scale, scaleY = scale))
                        )
                        scWithLayer.copy(
                            durationFrames = max(scWithLayer.durationFrames, clip.endFrame),
                            clips = scWithLayer.clips + clip
                        )
                    }
                }

                "set_layer_order" -> {
                    val target = op.str("target")
                    val zIdx = op.intVal("z_index", 0)
                    val visible = op.bool("visible", true)
                    val blend = parseBlendMode(op.str("blend_mode", "NORMAL"))
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val clip = sc.clips[idx]
                            val updatedClip = clip.copy(depthOrder = zIdx)
                            val updatedLayers = sc.layers.map { l ->
                                if (l.id == clip.layerId) l.copy(isVisible = visible, blendMode = blend) else l
                            }
                            sc.copy(
                                layers = updatedLayers,
                                clips = sc.clips.toMutableList().apply { this[idx] = updatedClip }
                            )
                        }
                    }
                }

                "duplicate_clip" -> {
                    val target = op.str("target")
                    val newName = op.str("new_name", "Copy").ifBlank { "Copy" }
                    val ox = op.num("offset_x", 0.1f)
                    val oy = op.num("offset_y", 0.0f)
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else {
                            val orig = sc.clips[idx]
                            val copyClip = orig.copy(
                                id = UUID.randomUUID().toString(),
                                name = newName,
                                keyframes = orig.keyframes.map {
                                    it.copy(
                                        x = (it.x + ox).coerceIn(0.02f, 0.98f),
                                        y = (it.y + oy).coerceIn(0.05f, 0.96f)
                                    )
                                }
                            )
                            sc.copy(clips = sc.clips + copyClip)
                        }
                    }
                }

                "delete_clip" -> {
                    val target = op.str("target")
                    updateActiveScene { sc ->
                        val idx = findClipIndex(sc, target)
                        if (idx < 0) sc else sc.copy(clips = sc.clips.filterIndexed { i, _ -> i != idx })
                    }
                }

                "set_camera" -> {
                    val x = op.num("x", 0.5f).coerceIn(0.05f, 0.95f)
                    val y = op.num("y", 0.5f).coerceIn(0.05f, 0.95f)
                    val zoom = op.num("zoom", 1.0f).coerceIn(0.5f, 3.5f)
                    val rot = op.num("rotation", 0f).coerceIn(-45f, 45f)
                    updateActiveScene { sc ->
                        val kf = CameraKeyframe(frame = 0, x = x, y = y, zoom = zoom, rotation = rot)
                        val others = sc.cameraKeyframes.filterNot { it.frame == 0 }
                        sc.copy(cameraKeyframes = (others + kf).sortedBy { it.frame })
                    }
                }

                "add_camera_key" -> {
                    val t = op.num("t", 0f).coerceAtLeast(0f)
                    val x = op.num("x", 0.5f).coerceIn(0.05f, 0.95f)
                    val y = op.num("y", 0.5f).coerceIn(0.05f, 0.95f)
                    val zoom = op.num("zoom", 1.0f).coerceIn(0.5f, 3.5f)
                    val rot = op.num("rotation", 0f).coerceIn(-45f, 45f)
                    val easing = parseEasing(op.str("easing", "EASE_IN_OUT"))
                    updateActiveScene { sc ->
                        val frame = secToFrame(t)
                        val kf = CameraKeyframe(frame = frame, x = x, y = y, zoom = zoom, rotation = rot, easing = easing)
                        val others = sc.cameraKeyframes.filterNot { it.frame == frame }
                        sc.copy(
                            durationFrames = max(sc.durationFrames, frame + 1),
                            cameraKeyframes = (others + kf).sortedBy { it.frame }
                        )
                    }
                }

                "add_camera_shot" -> {
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 2.5f).coerceIn(0.2f, 60f)
                    val shotType = parseCameraShotType(op.str("shot_type", "MEDIUM"))
                    val focus = op.str("focus_target")
                    val customZoom = op.num("zoom", -1f)
                    val panX = op.num("pan_x", 0f)
                    val panY = op.num("pan_y", 0f)

                    updateActiveScene { sc ->
                        val startF = secToFrame(startS)
                        val endF = startF + max(6, secToFrame(durS))
                        val focusClip = if (focus.isNotBlank()) {
                            val idx = findClipIndex(sc, focus)
                            if (idx >= 0) sc.clips[idx] else null
                        } else null
                        val kf = focusClip?.keyframes?.firstOrNull()
                        val cx = ((kf?.x ?: 0.5f) + panX).coerceIn(0.10f, 0.90f)
                        val cy = ((kf?.y ?: 0.50f) + (if (focusClip != null) shotType.focusHeadBiasY else 0f) + panY).coerceIn(0.10f, 0.90f)
                        val zoom = if (customZoom > 0f) customZoom.coerceIn(0.5f, 3.5f) else shotType.defaultZoom
                        val box = CameraBoxClip(
                            label = ('A' + (sc.cameraBoxes.size % 26)).toString(),
                            startFrame = startF,
                            endFrame = endF,
                            centerX = cx,
                            centerY = cy,
                            zoom = zoom,
                            rotation = shotType.defaultRollDeg
                        )
                        cameraShotCount++
                        sc.copy(
                            durationFrames = max(sc.durationFrames, endF),
                            cameraBoxes = sc.cameraBoxes + box
                        )
                    }
                }

                "set_camera_preset" -> {
                    val preset = op.str("preset", "STATIC").uppercase()
                    updateActiveScene { sc ->
                        val endF = (sc.durationFrames - 1).coerceAtLeast(1)
                        val keys = when (preset) {
                            "ZOOM_IN", "SLOW_PUSH_IN" -> listOf(
                                CameraKeyframe(0, 0.5f, 0.5f, 1.0f),
                                CameraKeyframe(endF, 0.5f, 0.48f, 1.38f, easing = EasingType.EASE_IN_OUT)
                            )
                            "ZOOM_OUT" -> listOf(
                                CameraKeyframe(0, 0.5f, 0.48f, 1.38f),
                                CameraKeyframe(endF, 0.5f, 0.5f, 1.0f, easing = EasingType.EASE_IN_OUT)
                            )
                            "PAN_LEFT" -> listOf(
                                CameraKeyframe(0, 0.62f, 0.5f, 1.25f),
                                CameraKeyframe(endF, 0.38f, 0.5f, 1.25f, easing = EasingType.EASE_IN_OUT)
                            )
                            "PAN_RIGHT" -> listOf(
                                CameraKeyframe(0, 0.38f, 0.5f, 1.25f),
                                CameraKeyframe(endF, 0.62f, 0.5f, 1.25f, easing = EasingType.EASE_IN_OUT)
                            )
                            "SHAKE" -> listOf(
                                CameraKeyframe(0, 0.5f, 0.5f, 1.15f, -1.5f),
                                CameraKeyframe(endF / 2, 0.51f, 0.49f, 1.18f, 1.8f),
                                CameraKeyframe(endF, 0.5f, 0.5f, 1.15f, 0f)
                            )
                            else -> listOf(CameraKeyframe(0, 0.5f, 0.5f, 1.0f))
                        }
                        sc.copy(cameraKeyframes = keys)
                    }
                }

                "set_transition" -> {
                    val tr = parseTransition(op.str("style", "FADE"))
                    val durF = max(4, secToFrame(op.num("duration", 0.5f).coerceIn(0.1f, 3.0f)))
                    updateActiveScene { sc ->
                        sc.copy(clips = sc.clips.map { it.copy(transitionIn = tr, transitionFrames = durF) })
                    }
                }

                "add_audio" -> {
                    val name = op.str("name", "Audio").ifBlank { "Audio" }
                    val assetId = op.str("asset_id")
                    val role = parseAudioRole(op.str("role", "BGM"))
                    val startS = op.num("start", 0f).coerceAtLeast(0f)
                    val durS = op.num("duration", 0f)
                    val vol = op.num("volume", 0.8f).coerceIn(0f, 1f)
                    val media = resolveMediaAsset(assetId.ifBlank { name }, existingMediaAssets)

                    updateActiveScene { sc ->
                        val (scWithLayer, layer) = ensureLayer(sc, LayerType.AUDIO, "Audio")
                        val startF = secToFrame(startS)
                        val durF = if (durS > 0.05f) secToFrame(durS) else (scWithLayer.durationFrames - startF).coerceAtLeast(fps)
                        val clip = TimelineClip(
                            layerId = layer.id,
                            name = name,
                            startFrame = startF,
                            durationFrames = durF,
                            audioPath = media?.localFilePath,
                            audioLabel = media?.name ?: name,
                            audioTrackRole = role,
                            audioVolume = vol
                        )
                        scWithLayer.copy(
                            durationFrames = max(scWithLayer.durationFrames, clip.endFrame),
                            clips = scWithLayer.clips + clip
                        )
                    }
                }

                "set_audio_ducking" -> {
                    audioDucking = audioDucking.copy(
                        duckingEnabled = op.bool("enabled", true),
                        duckTargetVolume = op.num("bgm_duck_volume", 0.25f).coerceIn(0.05f, 0.85f)
                    )
                }

                else -> warnings.add("Unknown fpy op '${op.op}' ignored")
            }
        }

        if (scenes.isEmpty()) {
            scenes.add(currentProject.activeScene)
            activeSceneIdx = 0
        }

        // Normalize camera shots across every compiled scene so Director cuts never overlap
        val normalizedScenes = scenes.map { sc ->
            if (sc.cameraBoxes.size > 1) {
                sc.copy(cameraBoxes = resolveCameraBoxes(sc.cameraBoxes))
            } else {
                sc
            }
        }

        val finalProject = currentProject.copy(
            name = projectName,
            aspectRatioPreset = ratioPreset,
            width = width,
            height = height,
            fps = fps,
            activeSceneIndex = activeSceneIdx.coerceIn(0, normalizedScenes.lastIndex),
            scenes = normalizedScenes,
            audioDucking = audioDucking,
            inlineSvgAssets = inlineSvgAssets,
            updatedAt = System.currentTimeMillis()
        )

        val totalClips = normalizedScenes.sumOf { it.clips.size }
        val totalChars = normalizedScenes.sumOf { sc -> sc.clips.count { it.characterId != null } }
        val totalDurationSec = normalizedScenes.sumOf { it.durationFrames }.toFloat() / fps.coerceAtLeast(1)

        val report = PythonCompileReport(
            isValid = true,
            engineName = exec.engine,
            opCount = exec.opCount,
            budgetExceeded = exec.budgetExceeded,
            sceneCount = normalizedScenes.size,
            clipCount = totalClips,
            characterCount = totalChars,
            dialogueBeatCount = dialogueCount,
            lipSyncBeatCount = lipSyncBeatCount,
            cameraShotCount = cameraShotCount,
            keyframeCount = keyframeCount,
            inlineSvgCount = inlineSvgCount,
            totalDurationSec = totalDurationSec,
            stdout = exec.stdout,
            sanitizedScript = sanitizedScript,
            warnings = warnings,
            error = null
        )

        return PythonCompileResult(
            project = finalProject,
            spawnedCharacters = spawnedCharacters,
            spawnedMediaAssets = spawnedMedia,
            report = report
        )
    }

    // ────────────────────────── 2D Timeline & Lip-Sync Algorithms ──────────────────────────

    private val LOCOMOTION_PRESETS = setOf(
        AnimationPresetType.WALK,
        AnimationPresetType.JOGGING,
        AnimationPresetType.RUNNING,
        AnimationPresetType.FLYING
    )

    /**
     * Linearly samples a clip's [TransformKeyframe] state at [localFrame] so beat-split
     * continuation clips start at the exact interpolated position without visual popping.
     */
    internal fun sampleClipTransformAt(clip: TimelineClip, localFrame: Int): TransformKeyframe {
        val sorted = clip.keyframes.sortedBy { it.frame }
        if (sorted.isEmpty()) return TransformKeyframe(frame = localFrame.coerceAtLeast(0))
        if (localFrame <= sorted.first().frame) return sorted.first().copy(frame = localFrame.coerceAtLeast(0))
        if (localFrame >= sorted.last().frame) return sorted.last().copy(frame = localFrame.coerceAtLeast(0))

        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (localFrame in a.frame..b.frame) {
                val span = (b.frame - a.frame).coerceAtLeast(1).toFloat()
                val rawT = ((localFrame - a.frame) / span).coerceIn(0f, 1f)
                val t = when (b.easing) {
                    EasingType.EASE_IN_OUT -> rawT * rawT * (3f - 2f * rawT)
                    EasingType.EASE_IN -> rawT * rawT
                    EasingType.EASE_OUT -> 1f - (1f - rawT) * (1f - rawT)
                    else -> rawT
                }
                return a.copy(
                    frame = localFrame,
                    x = a.x + (b.x - a.x) * t,
                    y = a.y + (b.y - a.y) * t,
                    scaleX = a.scaleX + (b.scaleX - a.scaleX) * t,
                    scaleY = a.scaleY + (b.scaleY - a.scaleY) * t,
                    rotation = a.rotation + (b.rotation - a.rotation) * t,
                    opacity = a.opacity + (b.opacity - a.opacity) * t
                )
            }
        }
        return sorted.last().copy(frame = localFrame.coerceAtLeast(0))
    }

    /**
     * Deterministic Multilingual (Odia / Hindi / English) Text-to-Viseme Lip-Sync Compiler.
     * Emits frame-accurate [SimultaneousTrackType.LIP_SYNC] beats strictly inside
     * `[localStartFrame, localStartFrame + durationFrames)` so characters never flap mouths during silence.
     */
    internal fun buildSyllableLipSyncTracks(
        text: String,
        localStartFrame: Int,
        durationFrames: Int,
        fps: Int
    ): List<SimultaneousTrackClip> {
        val safeDur = durationFrames.coerceAtLeast(4)
        val step = max(2, (fps / 8).coerceIn(2, 4)) // ~6-8 visemes/sec for crisp 2D cartoon lip-sync
        val slots = (safeDur / step).coerceAtLeast(1)

        val visemePattern = extractVisemeSequence(text)
        val tracks = ArrayList<SimultaneousTrackClip>(slots)
        var cursor = localStartFrame
        val endFrame = localStartFrame + safeDur

        for (i in 0 until slots) {
            val remaining = endFrame - cursor
            if (remaining <= 0) break
            val beatDur = if (i == slots - 1) remaining else minOf(step, remaining)
            val mouth = if (i == slots - 1) {
                MouthShapeOverride.NEUTRAL // clean mouth close at end of utterance
            } else {
                val idx = ((i.toFloat() / slots.toFloat()) * visemePattern.size).toInt()
                    .coerceIn(0, visemePattern.lastIndex)
                val candidate = visemePattern[idx]
                // Alternate open/closed naturally if two identical open visemes sit side by side
                if (i > 0 && candidate != MouthShapeOverride.NEUTRAL && tracks.lastOrNull()?.mouthOverride == candidate) {
                    if (i % 2 == 1) MouthShapeOverride.NEUTRAL else MouthShapeOverride.TALK_EE
                } else {
                    candidate
                }
            }
            tracks.add(
                SimultaneousTrackClip(
                    trackType = SimultaneousTrackType.LIP_SYNC,
                    startLocalFrame = cursor,
                    durationFrames = beatDur,
                    mouthOverride = mouth
                )
            )
            cursor += beatDur
        }
        return tracks
    }

    private fun extractVisemeSequence(text: String): List<MouthShapeOverride> {
        if (text.isBlank()) return listOf(MouthShapeOverride.TALK_AA, MouthShapeOverride.NEUTRAL)
        val out = mutableListOf<MouthShapeOverride>()
        val openVowels = setOf('a', 'A', 'ଅ', 'ଆ', 'ା', 'अ', 'आ', 'ा')
        val wideVowels = setOf('e', 'E', 'i', 'I', 'y', 'Y', 'ଇ', 'ଈ', 'ଏ', 'ଐ', 'ି', 'ୀ', 'େ', 'ୈ', 'इ', 'ई', 'ए', 'ऐ', 'ि', 'ी', 'े', 'ै')
        val roundVowels = setOf('o', 'O', 'u', 'U', 'w', 'W', 'ଉ', 'ଊ', 'ଓ', 'ଔ', 'ୁ', 'ୂ', 'ୋ', 'ୌ', 'उ', 'ऊ', 'ओ', 'औ', 'ु', 'ू', 'ो', 'ौ')
        val pauseChars = setOf(' ', ',', '.', '!', '?', ';', ':', '।', '\n')

        var consonantStreak = 0
        for (ch in text.trim()) {
            when {
                ch in pauseChars -> {
                    if (out.lastOrNull() != MouthShapeOverride.NEUTRAL) {
                        out.add(MouthShapeOverride.NEUTRAL)
                    }
                    consonantStreak = 0
                }
                ch in openVowels -> {
                    out.add(MouthShapeOverride.TALK_AA)
                    consonantStreak = 0
                }
                ch in wideVowels -> {
                    out.add(MouthShapeOverride.TALK_EE)
                    consonantStreak = 0
                }
                ch in roundVowels -> {
                    out.add(MouthShapeOverride.SHOCK_O)
                    consonantStreak = 0
                }
                ch.isLetter() -> {
                    consonantStreak++
                    // Indic consonants carry an inherent 'a' vowel (schwa), so emit crisp cadence every 2 chars
                    val isIndic = ch in '\u0900'..'\u097F' || ch in '\u0B00'..'\u0B7F'
                    if (isIndic || consonantStreak >= 2) {
                        out.add(if (out.size % 3 == 0) MouthShapeOverride.TALK_AA else MouthShapeOverride.TALK_EE)
                        consonantStreak = 0
                    }
                }
            }
        }
        if (out.isEmpty()) {
            out.add(MouthShapeOverride.TALK_AA)
            out.add(MouthShapeOverride.TALK_EE)
            out.add(MouthShapeOverride.NEUTRAL)
        }
        return out
    }

    /**
     * Sorts Director [CameraBoxClip] entries chronologically and clamps overlaps cleanly
     * so cuts transition frame-accurately without competing camera boxes.
     */
    internal fun resolveCameraBoxes(boxes: List<CameraBoxClip>): List<CameraBoxClip> {
        if (boxes.size <= 1) return boxes
        val sorted = boxes.sortedWith(compareBy<CameraBoxClip> { it.startFrame }.thenBy { it.endFrame })
        val resolved = ArrayList<CameraBoxClip>(sorted.size)
        for (i in sorted.indices) {
            val cur = sorted[i]
            val nextStart = sorted.getOrNull(i + 1)?.startFrame
            val clampedEnd = if (nextStart != null && cur.endFrame > nextStart) {
                nextStart
            } else {
                cur.endFrame
            }
            if (clampedEnd > cur.startFrame) {
                resolved.add(
                    cur.copy(
                        label = ('A' + (resolved.size % 26)).toString(),
                        endFrame = clampedEnd
                    )
                )
            }
        }
        return resolved
    }

    // ────────────────────────── Helper Enum / Data Parsers ──────────────────────────

    private fun mergeKeyframes(
        existing: List<TransformKeyframe>,
        additions: List<TransformKeyframe>
    ): List<TransformKeyframe> {
        val byFrame = linkedMapOf<Int, TransformKeyframe>()
        existing.forEach { byFrame[it.frame] = it }
        additions.forEach { byFrame[it.frame] = it }
        return byFrame.values.sortedBy { it.frame }
    }

    private fun resolveMediaAsset(idOrName: String, assets: List<LocalMediaAsset>): LocalMediaAsset? {
        if (idOrName.isBlank()) return null
        return assets.firstOrNull { it.id == idOrName }
            ?: assets.firstOrNull { it.name.equals(idOrName, ignoreCase = true) }
    }

    private fun normalizeHex(raw: String, fallback: String): String {
        val t = raw.trim()
        if (t.matches(Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$"))) return t
        return fallback
    }

    private fun detectLanguageCode(text: String): String = when {
        text.any { it in '\u0B00'..'\u0B7F' } -> "or"
        text.any { it in '\u0900'..'\u097F' } -> "hi"
        else -> "en"
    }

    private fun parseAspectRatio(raw: String): AspectRatioPreset = when (raw.trim().uppercase()) {
        "9:16", "RATIO_9_16", "PORTRAIT" -> AspectRatioPreset.RATIO_9_16
        "1:1", "RATIO_1_1", "SQUARE" -> AspectRatioPreset.RATIO_1_1
        "4:5", "RATIO_4_5" -> AspectRatioPreset.RATIO_4_5
        "4:3", "RATIO_4_3" -> AspectRatioPreset.RATIO_4_3
        else -> AspectRatioPreset.RATIO_16_9
    }

    private fun parseOrientation(raw: String): CharacterOrientation = when (raw.trim().uppercase().replace(" ", "_").replace("/", "_")) {
        "THREE_QUARTER_FRONT", "3_4_FRONT", "3_4", "3_4_F" -> CharacterOrientation.THREE_QUARTER_FRONT
        "THREE_QUARTER_BACK", "3_4_BACK", "3_4_B" -> CharacterOrientation.THREE_QUARTER_BACK
        "SIDE", "PROFILE" -> CharacterOrientation.SIDE
        "BACK", "REAR" -> CharacterOrientation.BACK
        else -> CharacterOrientation.FRONT
    }

    private fun isExactLegacyPreset(raw: String): Boolean {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return AnimationPresetType.entries.any { it.name == norm }
    }

    /**
     * Dynamically resolves ANY animation in [FullBodyAnimationCatalog] by ID (`fb_cricket_batting`),
     * slug (`cricket_batting`), or human name (`Cricket Batting`, `Old Man Walk`, `Sitting Talking`)
     * while preserving exact basic enum names (`WALK`, `IDLE`, `TALKING`, etc.) as clean presets.
     */
    private fun resolveFullBodyForPython(
        rawPreset: String,
        explicitFullBodyId: String = ""
    ): FullBodyAnimationDef? {
        if (explicitFullBodyId.isNotBlank()) {
            return FullBodyAnimationCatalog.resolveByIdOrName(explicitFullBodyId)
        }
        val trimmed = rawPreset.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("fb_", ignoreCase = true)) {
            return FullBodyAnimationCatalog.resolveByIdOrName(trimmed)
        }
        if (isExactLegacyPreset(trimmed)) return null
        return FullBodyAnimationCatalog.resolveByIdOrName(trimmed)
    }

    private fun parsePreset(raw: String): AnimationPresetType {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return AnimationPresetType.entries.firstOrNull { it.name == norm }
            ?: FullBodyAnimationCatalog.resolveByIdOrName(raw)?.fallbackPreset
            ?: AnimationPresetType.IDLE
    }

    private fun parseExpression(raw: String): FacialExpression {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return FacialExpression.entries.firstOrNull { it.name == norm } ?: FacialExpression.AUTO
    }

    private fun parseMouthOverride(raw: String): MouthShapeOverride? {
        if (raw.isBlank()) return null
        val norm = raw.trim().uppercase().replace(" ", "_")
        return MouthShapeOverride.entries.firstOrNull { it.name == norm }
    }

    private fun parseEyeOverride(raw: String): EyeShapeOverride? {
        if (raw.isBlank()) return null
        val norm = raw.trim().uppercase().replace(" ", "_")
        return EyeShapeOverride.entries.firstOrNull { it.name == norm }
    }

    private fun parseBrowOverride(raw: String): EyebrowShapeOverride? {
        if (raw.isBlank()) return null
        val norm = raw.trim().uppercase().replace(" ", "_")
        return EyebrowShapeOverride.entries.firstOrNull { it.name == norm }
    }

    private fun parseHandPose(raw: String): HandPoseType {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return HandPoseType.entries.firstOrNull { it.name == norm } ?: HandPoseType.OPEN
    }

    private fun parseEasing(raw: String): EasingType {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return EasingType.entries.firstOrNull { it.name == norm } ?: EasingType.EASE_IN_OUT
    }

    private fun parseWorldBiome(raw: String): World2DBiome {
        val norm = raw.trim().uppercase().replace(" ", "_").replace("-", "_")
        return when (norm) {
            "OFF", "NONE", "" -> World2DBiome.NONE
            "VILLAGE", "VILLAGE_COURTYARD", "COURTYARD" -> World2DBiome.VILLAGE_COURTYARD
            "FOREST", "FOREST_RIVER", "RIVER", "JUNGLE" -> World2DBiome.FOREST_RIVER
            "MOUNTAIN", "MOUNTAIN_DAWN", "HIMALAYA", "ALPINE" -> World2DBiome.MOUNTAIN_DAWN
            "CITY", "CITY_NIGHT", "STREET", "METROPOLIS" -> World2DBiome.CITY_NIGHT
            "TEMPLE", "TEMPLE_FESTIVAL", "FESTIVAL", "MANDIR" -> World2DBiome.TEMPLE_FESTIVAL
            "DESERT", "DESERT_DUNES", "DUNES", "OASIS" -> World2DBiome.DESERT_DUNES
            else -> World2DBiome.entries.firstOrNull { it.name == norm } ?: World2DBiome.VILLAGE_COURTYARD
        }
    }

    private fun parseWorldScrollMode(raw: String): WorldScrollMode {
        val norm = raw.trim().uppercase().replace(" ", "_").replace("-", "_")
        return when (norm) {
            "LEFT", "SCROLL_LEFT", "WALK_LEFT", "PAN_LEFT" -> WorldScrollMode.SCROLL_LEFT
            "RIGHT", "SCROLL_RIGHT", "WALK_RIGHT", "PAN_RIGHT" -> WorldScrollMode.SCROLL_RIGHT
            else -> WorldScrollMode.NONE
        }
    }

    private fun parseWeatherStyle(raw: String): WeatherParticleStyle {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return WeatherParticleStyle.entries.firstOrNull { it.name == norm } ?: WeatherParticleStyle.NONE
    }

    private fun parseParticleType(raw: String): SceneParticleType {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return SceneParticleType.entries.firstOrNull { it.name == norm } ?: SceneParticleType.NONE
    }

    private fun parseLightingMood(raw: String): SceneLightingMood {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return SceneLightingMood.entries.firstOrNull { it.name == norm } ?: SceneLightingMood.NONE
    }

    private fun parseChromaKey(raw: String): ChromaKeyMode {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return when {
            norm.contains("GREEN") -> ChromaKeyMode.GREEN_SCREEN
            norm.contains("BLUE") -> ChromaKeyMode.BLUE_SCREEN
            else -> ChromaKeyMode.NONE
        }
    }

    private fun parseBubbleStyle(raw: String): TextBubbleStyle {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return TextBubbleStyle.entries.firstOrNull { it.name == norm } ?: TextBubbleStyle.SPEECH
    }

    private fun parseCameraShotType(raw: String): CameraShotType = when (raw.trim().uppercase().replace(" ", "_")) {
        "WIDE", "WIDE_ESTABLISHING" -> CameraShotType.WIDE_ESTABLISHING
        "MEDIUM", "MEDIUM_TWO_SHOT" -> CameraShotType.MEDIUM_TWO_SHOT
        "CLOSE_UP", "CLOSE_UP_SPEAKER" -> CameraShotType.CLOSE_UP_SPEAKER
        "EXTREME_CLOSE_UP", "EXTREME_CLOSE_UP_REACTION" -> CameraShotType.EXTREME_CLOSE_UP_REACTION
        "OVER_THE_SHOULDER", "OTS" -> CameraShotType.OVER_THE_SHOULDER
        "SLOW_PUSH_IN", "PUSH_IN" -> CameraShotType.SLOW_PUSH_IN
        "WHIP_PAN" -> CameraShotType.WHIP_PAN
        "DUTCH_TILT" -> CameraShotType.DUTCH_TILT
        "CAMERA_SHAKE", "SHAKE" -> CameraShotType.CAMERA_SHAKE
        else -> CameraShotType.MEDIUM_TWO_SHOT
    }

    private fun parsePropType(raw: String): CharacterPropType {
        val norm = raw.trim().uppercase().replace(" ", "_").replace("-", "_")
        return when (norm) {
            "NONE", "OFF", "CLEAR", "DETACH" -> CharacterPropType.NONE
            "GLASSES", "SHADES", "GOGGLES" -> CharacterPropType.SUNGLASSES
            "BAG", "SCHOOL_BAG", "PACK" -> CharacterPropType.BACKPACK
            "WAND" -> CharacterPropType.MAGIC_WAND
            "MIC" -> CharacterPropType.MICROPHONE
            "MUG", "COFFEE", "CUP" -> CharacterPropType.COFFEE_MUG
            "PHONE", "MOBILE" -> CharacterPropType.SMARTPHONE
            "WING", "ANGEL_WINGS", "FAIRY_WINGS" -> CharacterPropType.WINGS
            else -> CharacterPropType.entries.firstOrNull { it.name == norm } ?: CharacterPropType.LANTERN
        }
    }

    private fun parsePropSocket(raw: String): PropAttachmentPoint {
        val norm = raw.trim().uppercase().replace(" ", "_").replace("-", "_")
        return when (norm) {
            "RIGHT_HAND", "R_HAND", "RIGHT", "HAND" -> PropAttachmentPoint.RIGHT_HAND
            "LEFT_HAND", "L_HAND", "LEFT" -> PropAttachmentPoint.LEFT_HAND
            "HEAD", "TOP", "CROWN", "HAT" -> PropAttachmentPoint.HEAD
            "FACE", "EYES", "MASK" -> PropAttachmentPoint.FACE
            "BACK", "SPINE", "SHOULDERS" -> PropAttachmentPoint.BACK
            "WAIST", "HIP", "BELT" -> PropAttachmentPoint.WAIST
            else -> PropAttachmentPoint.entries.firstOrNull { it.name == norm } ?: PropAttachmentPoint.RIGHT_HAND
        }
    }

    private fun parseSvgAssetType(raw: String): InlineSvgAssetType {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return InlineSvgAssetType.entries.firstOrNull { it.name == norm } ?: InlineSvgAssetType.PROP
    }

    private fun parseShapeKind(raw: String): ShapeKind {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return ShapeKind.entries.firstOrNull { it.name == norm } ?: ShapeKind.CIRCLE
    }

    private fun parseBlendMode(raw: String): LayerBlendMode {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return LayerBlendMode.entries.firstOrNull { it.name == norm } ?: LayerBlendMode.NORMAL
    }

    private fun parseTransition(raw: String): TransitionType = when (raw.trim().uppercase().replace(" ", "_")) {
        "FADE", "CROSSFADE" -> TransitionType.FADE
        "SLIDE_LEFT" -> TransitionType.SLIDE_LEFT
        "SLIDE_UP" -> TransitionType.SLIDE_UP
        "ZOOM_POP" -> TransitionType.ZOOM_POP
        else -> TransitionType.NONE
    }

    private fun parseAudioRole(raw: String): AudioTrackRole {
        val norm = raw.trim().uppercase().replace(" ", "_")
        return AudioTrackRole.entries.firstOrNull { it.name == norm } ?: AudioTrackRole.BGM
    }
}
