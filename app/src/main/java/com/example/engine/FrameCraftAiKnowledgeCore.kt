package com.example.engine

import com.example.model.*
import java.util.Locale

/**
 * Single-Source-of-Truth AI Knowledge Core for FrameCraft 2D.
 *
 * Powers BOTH the 3 Quick Copy Prompts (`<= 48 KB` safe clipboard budget) AND the
 * 3 Downloadable Self-Contained Skill `.zip` Packages (zero artificial `SKILL.md` cap).
 *
 * Every runtime version, `fpy` command, live Kotlin enum, full-body animation (200+),
 * local rig, and media asset is read dynamically so future additions propagate everywhere
 * with zero manual duplication.
 */
object FrameCraftAiKnowledgeCore {

    const val MAX_QUICK_COPY_BYTES = 48 * 1024
    private const val ASSEMBLY_GROUP_THRESHOLD = 6

    enum class SkillPackageKind(
        val slug: String,
        val zipFileName: String,
        val displayTitle: String,
        val shortButtonLabel: String,
        val description: String,
        val includesSceneContext: Boolean,
        val isCharacterFocused: Boolean
    ) {
        NEW_STORY(
            slug = "framecraft-new-story-skill",
            zipFileName = "framecraft-new-story-skill.zip",
            displayTitle = "New 2D Story Skill",
            shortButtonLabel = "New Story Skill .zip",
            description = "Create a brand-new offline 2D animated story in Python (fpy) with characters, 200+ full-body animations, multilingual lip-sync, 2D worlds, props, cloth physics, and dynamic camera cuts.",
            includesSceneContext = false,
            isCharacterFocused = false
        ),
        EDIT_SCENE(
            slug = "framecraft-edit-scene-skill",
            zipFileName = "framecraft-edit-scene-skill.zip",
            displayTitle = "Edit Current Scene Skill",
            shortButtonLabel = "Edit Scene Skill .zip",
            description = "Inspect and enhance an existing FrameCraft 2D scene using live scene telemetry, leader-line visual snapshots, and non-destructive Python (fpy) edits.",
            includesSceneContext = true,
            isCharacterFocused = false
        ),
        CHARACTER_ACTING(
            slug = "framecraft-character-acting-skill",
            zipFileName = "framecraft-character-acting-skill.zip",
            displayTitle = "Character & Acting Skill",
            shortButtonLabel = "Character Acting .zip",
            description = "Direct expressive 5-angle character acting, 200+ full-body animations, facial lip-sync, hand poses, cloth physics, and bone-socket props in Python (fpy).",
            includesSceneContext = true,
            isCharacterFocused = true
        )
    }

    /**
     * Generates a self-contained, trademark-free Quick Copy prompt (`<= 48 KB` safe clipboard cap)
     * with 100% parity to the downloadable `SKILL.md` structure.
     */
    fun buildQuickCopyPrompt(
        kind: SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String,
        selectedClipId: String? = null
    ): String {
        val full = buildCoreDocument(
            kind = kind,
            project = project,
            characters = characters,
            mediaAssets = mediaAssets,
            userInstructions = userInstructions,
            selectedClipId = selectedClipId,
            includeYamlFrontmatter = false,
            groupLargeAssemblies = true
        )
        return enforceClipboardBudget(full, MAX_QUICK_COPY_BYTES)
    }

    /**
     * Generates the complete, uncapped `SKILL.md` compliant with the open `agentskills.io`
     * specification (YAML frontmatter + full `<HARD_RULES>`, `<FEW_SHOT_EXAMPLES>`,
     * `<A_TO_Z_WORKFLOW_RECIPES>`, `<PRE_DELIVERY_CHECKLIST>`, live enums, and full `fpy` API).
     */
    fun buildSkillMarkdown(
        kind: SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String = "",
        selectedClipId: String? = null
    ): String = buildCoreDocument(
        kind = kind,
        project = project,
        characters = characters,
        mediaAssets = mediaAssets,
        userInstructions = userInstructions,
        selectedClipId = selectedClipId,
        includeYamlFrontmatter = true,
        groupLargeAssemblies = false
    )

    /**
     * Builds the standalone `PROMPT.txt` bundled inside each Skill `.zip` so users can paste
     * or upload the zip directly to any AI coding assistant.
     */
    fun buildZipPromptTxt(
        kind: SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String = "",
        selectedClipId: String? = null
    ): String = buildString {
        appendLine("Read SKILL.md and all files in references/ (and assets/views/ if present) inside this skill package.")
        appendLine("Follow every rule in <HARD_RULES>, <FEW_SHOT_EXAMPLES>, and <PRE_DELIVERY_CHECKLIST>.")
        appendLine("Return ONLY a single runnable Python 3 script starting with `import fpy` inside one ```python code block.")
        appendLine()
        appendLine("USER REQUEST:")
        appendLine(resolveDefaultBrief(kind, userInstructions))
        if (kind.includesSceneContext) {
            appendLine()
            appendLine("ACTIVE PROJECT: \"${project.name}\" | Scene: \"${project.activeScene.name}\" | Clips: ${project.activeScene.clips.size}")
            val selected = project.activeScene.clips.firstOrNull { it.id == selectedClipId }
            if (selected != null) {
                appendLine("SELECTED CLIP: \"${selected.name}\" (orient=${selected.orientation.name}, preset=${selected.fullBodyAnimationId ?: selected.animationPresetType.name})")
            }
        }
    }

    /**
     * Builds full markdown API reference for `references/fpy_api_full.md` inside Skill `.zip`.
     */
    fun buildFullApiReferenceMarkdown(): String = buildString {
        val version = NativePythonBridge.engineVersion()
        appendLine("# FrameCraft 2D Python API Reference (`fpy`)")
        appendLine()
        appendLine("- Runtime: **$version**")
        appendLine("- Commands: **${FpyApiRegistry.commands.size}** bound functions")
        appendLine("- Full-Body Animations: **${FullBodyAnimationCatalog.allAnimations.size}** (auto-synced via `fpy.list_animations()` & `fpy.ANIMATIONS`)")
        appendLine("- Sandbox Limit: **${FpyApiRegistry.MAX_SANDBOX_OPS}** operations per script, 3s watchdog")
        appendLine()
        FpyApiRegistry.CommandCategory.entries.forEach { cat ->
            appendLine("## ${cat.displayName}")
            FpyApiRegistry.commands.filter { it.category == cat }.forEach { spec ->
                appendLine("- `fpy.${spec.signature}` — ${spec.summary}")
            }
            appendLine()
        }
        appendLine("## Live Enums")
        append(buildLiveEnumsBlock())
        appendLine()
        appendLine("## All Full-Body Animations (${FullBodyAnimationCatalog.allAnimations.size} Auto-Synced)")
        append(buildGroupedAnimationsBlock())
    }

    /**
     * Builds structured JSON of ALL live animations in [FullBodyAnimationCatalog.allAnimations]
     * for `references/animations_catalog.json`.
     */
    fun buildAnimationsCatalogJson(): String = buildString {
        val all = FullBodyAnimationCatalog.allAnimations
        appendLine("{")
        appendLine("  \"count\": ${all.size},")
        appendLine("  \"autoSynced\": true,")
        appendLine("  \"animations\": [")
        all.forEachIndexed { idx, def ->
            val comma = if (idx < all.lastIndex) "," else ""
            appendLine(
                "    {\"id\":\"${jsonEsc(def.id)}\",\"name\":\"${jsonEsc(def.name)}\"," +
                    "\"category\":\"${def.category.name}\",\"fallbackPreset\":\"${def.fallbackPreset.name}\"," +
                    "\"defaultExpression\":\"${def.defaultExpression.name}\",\"defaultHandPose\":\"${def.defaultHandPose.name}\"," +
                    "\"propHint\":\"${jsonEsc(def.propHint ?: "")}\",\"tags\":\"${jsonEsc(def.tags)}\"}$comma"
            )
        }
        appendLine("  ]")
        appendLine("}")
    }

    /**
     * Builds structured JSON of available character rigs & local media assets for `references/asset_vault.json`.
     */
    fun buildAssetVaultJson(
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>
    ): String = buildString {
        appendLine("{")
        appendLine("  \"characterRigCount\": ${characters.size},")
        appendLine("  \"characters\": [")
        characters.forEachIndexed { idx, ch ->
            val comma = if (idx < characters.lastIndex) "," else ""
            appendLine(
                "    {\"id\":\"${jsonEsc(ch.id)}\",\"name\":\"${jsonEsc(ch.name)}\"," +
                    "\"category\":\"${ch.category.name}\",\"pinned\":${ch.isPinned}}$comma"
            )
        }
        appendLine("  ],")
        appendLine("  \"localMediaCount\": ${mediaAssets.size},")
        appendLine("  \"mediaAssets\": [")
        mediaAssets.forEachIndexed { idx, asset ->
            val comma = if (idx < mediaAssets.lastIndex) "," else ""
            appendLine(
                "    {\"id\":\"${jsonEsc(asset.id)}\",\"name\":\"${jsonEsc(asset.name)}\"," +
                    "\"type\":\"${asset.type.name}\"}$comma"
            )
        }
        appendLine("  ]")
        appendLine("}")
    }

    /**
     * Builds COMPLETE ungrouped live scene JSON for `references/scene_manifest.json`
     * (never truncates any background, world, prop, character, text, or camera clip).
     */
    fun buildSceneManifestJson(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        selectedClipId: String? = null
    ): String = buildString {
        val scene = project.activeScene
        val fps = project.fps.coerceAtLeast(1)
        val durSec = scene.durationFrames.toFloat() / fps
        val wc = scene.vfxConfig.worldConfig
        val wa = wc.animation
        val life = wc.ambientLife
        appendLine("{")
        appendLine("  \"projectName\": \"${jsonEsc(project.name)}\",")
        appendLine("  \"aspectRatio\": \"${project.aspectRatioPreset.label}\",")
        appendLine("  \"width\": ${project.width},")
        appendLine("  \"height\": ${project.height},")
        appendLine("  \"fps\": $fps,")
        appendLine("  \"activeSceneIndex\": ${project.activeSceneIndex},")
        appendLine("  \"activeSceneName\": \"${jsonEsc(scene.name)}\",")
        appendLine("  \"durationFrames\": ${scene.durationFrames},")
        appendLine("  \"durationSec\": ${String.format(Locale.US, "%.2f", durSec)},")
        appendLine("  \"backgroundColorHex\": \"${jsonEsc(scene.backgroundColorHex)}\",")
        appendLine("  \"backgroundBundledKey\": \"${jsonEsc(scene.backgroundBundledKey ?: "")}\",")
        appendLine("  \"chromaKeyMode\": \"${scene.chromaKeyMode.name}\",")
        appendLine("  \"world2D\": {")
        appendLine("    \"active\": ${wc.isActive},")
        appendLine("    \"biome\": \"${wc.biome.name}\",")
        appendLine("    \"timeOfDayHours\": ${String.format(Locale.US, "%.2f", wc.timeOfDayHours)},")
        appendLine("    \"seed\": ${wc.seed},")
        appendLine("    \"scrollMode\": \"${wa.scrollMode.name}\",")
        appendLine("    \"scrollSpeed\": ${String.format(Locale.US, "%.2f", wa.scrollSpeed)},")
        appendLine("    \"motionSpeed\": ${String.format(Locale.US, "%.2f", wa.motionSpeed)},")
        appendLine("    \"ambientLife\": {\"enabled\":${life.enabled},\"birds\":${life.birdCount},\"butterflies\":${life.butterflyCount},\"fish\":${life.fishCount},\"animals\":${life.grazingAnimalsEnabled}}")
        appendLine("  },")
        appendLine("  \"vfx\": {")
        appendLine("    \"weather\": \"${scene.vfxConfig.weatherConfig.style.name}\",")
        appendLine("    \"weatherDensity\": ${String.format(Locale.US, "%.2f", scene.vfxConfig.weatherConfig.density)},")
        appendLine("    \"particles\": \"${scene.vfxConfig.particleType.name}\",")
        appendLine("    \"lightingMood\": \"${scene.vfxConfig.lightingMood.name}\"")
        appendLine("  },")
        appendLine("  \"selectedClipId\": \"${jsonEsc(selectedClipId ?: "")}\",")
        appendLine("  \"layerCount\": ${scene.layers.size},")
        appendLine("  \"clipCount\": ${scene.clips.size},")
        appendLine("  \"clips\": [")
        scene.clips.forEachIndexed { idx, clip ->
            val comma = if (idx < scene.clips.lastIndex) "," else ""
            val kf = clip.keyframes.firstOrNull()
            val startS = clip.startFrame.toFloat() / fps
            val endS = clip.endFrame.toFloat() / fps
            val layer = scene.layers.firstOrNull { it.id == clip.layerId }
            val activeProps = PropSocketAssetCache.resolveEditableProps(clip)
                .filter { it.isActiveProp }
                .joinToString(",") { "${it.socket.name}=${it.propType.name}" }
            appendLine(
                "    {\"id\":\"${jsonEsc(clip.id)}\",\"name\":\"${jsonEsc(clip.name)}\"," +
                    "\"selected\":${clip.id == selectedClipId}," +
                    "\"layerType\":\"${layer?.type?.name ?: "CHARACTER"}\"," +
                    "\"startSec\":${String.format(Locale.US, "%.2f", startS)}," +
                    "\"endSec\":${String.format(Locale.US, "%.2f", endS)}," +
                    "\"x\":${String.format(Locale.US, "%.3f", kf?.x ?: 0.5f)}," +
                    "\"y\":${String.format(Locale.US, "%.3f", kf?.y ?: 0.65f)}," +
                    "\"scale\":${String.format(Locale.US, "%.2f", kf?.scaleX ?: 1f)}," +
                    "\"orientation\":\"${clip.orientation.name}\"," +
                    "\"flipX\":${clip.flipHorizontal}," +
                    "\"preset\":\"${clip.animationPresetType.name}\"," +
                    "\"fullBodyAnimationId\":\"${jsonEsc(clip.fullBodyAnimationId ?: "")}\"," +
                    "\"expression\":\"${clip.facialExpression.name}\"," +
                    "\"handPose\":\"${clip.handPose.name}\"," +
                    "\"keyframes\":${clip.keyframes.size}," +
                    "\"clothEnabled\":${clip.clothPhysics.enabled}," +
                    "\"socketProps\":\"${jsonEsc(activeProps)}\"}$comma"
            )
        }
        appendLine("  ],")
        appendLine("  \"dialogueBeats\": ${scene.dialogueOverlays.size},")
        appendLine("  \"cameraBoxes\": ${scene.cameraBoxes.size},")
        appendLine("  \"cameraKeyframes\": ${scene.cameraKeyframes.size},")
        appendLine("  \"availableRigCount\": ${characters.size},")
        appendLine("  \"localMediaCount\": ${mediaAssets.size}")
        appendLine("}")
    }

    /**
     * Builds runnable Python examples bundled into `scripts/pro_examples.py` inside every Skill `.zip`.
     */
    fun buildProExamplesPy(): String = buildString {
        appendLine("# FrameCraft 2D — Verified Offline Python (fpy) Reference Examples")
        appendLine("# Runtime: ${NativePythonBridge.engineVersion()} | Max ${FpyApiRegistry.MAX_SANDBOX_OPS} fpy ops")
        appendLine("# Dynamic Animation Discovery: fpy.ANIMATIONS / fpy.list_animations(category='', query='')")
        appendLine()
        FpyApiRegistry.proTemplates.forEachIndexed { idx, tpl ->
            appendLine("# ====================================================================")
            appendLine("# EXAMPLE ${idx + 1}: ${tpl.title} — ${tpl.subtitle}")
            appendLine("# ====================================================================")
            appendLine(tpl.code.trim())
            appendLine()
        }
    }

    /**
     * Builds live scene telemetry text with optional smart prefix grouping for large scenes
     * (`>= 6` clips sharing a prefix like `Tree_* x10`) while keeping every background, world,
     * character, and selected clip 100% preserved.
     */
    fun buildSceneTelemetryBlock(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        selectedClipId: String? = null,
        groupLargeAssemblies: Boolean = true
    ): String = buildString {
        val scene = project.activeScene
        val fps = project.fps.coerceAtLeast(1)
        val durSec = scene.durationFrames.toFloat() / fps
        appendLine("PROJECT: \"${project.name}\" | Ratio=${project.aspectRatioPreset.label} (${project.width}x${project.height}) | FPS=$fps | Scenes=${project.scenes.size}")
        appendLine("ACTIVE_SCENE[${project.activeSceneIndex}]: \"${scene.name}\" | duration=${String.format(Locale.US, "%.2f", durSec)}s (${scene.durationFrames}f) | bg=${scene.backgroundColorHex} | bg_key=${scene.backgroundBundledKey ?: "NONE"} | chroma=${scene.chromaKeyMode.name}")
        val wc = scene.vfxConfig.worldConfig
        if (wc.isActive) {
            val wa = wc.animation
            val life = wc.ambientLife
            appendLine(
                "WORLD_2D: biome=${wc.biome.name}, time=${String.format(Locale.US, "%.1f", wc.timeOfDayHours)}h, seed=${wc.seed}, " +
                    "scroll=${wa.scrollMode.name}(${String.format(Locale.US, "%.2f", wa.scrollSpeed)}), motion=${String.format(Locale.US, "%.1f", wa.motionSpeed)}x, " +
                    "timelapse=${wa.timelapseEnabled}->${String.format(Locale.US, "%.1f", wa.timelapseEndHour)}h, drift_zoom=${String.format(Locale.US, "%.2f", wa.driftZoomAmount)}, " +
                    "ambient_life=(birds=${life.birdCount},butterflies=${life.butterflyCount},fish=${life.fishCount},animals=${life.grazingAnimalsEnabled})"
            )
        }
        if (scene.vfxConfig.hasActiveVfx) {
            appendLine(
                "VFX: particles=${scene.vfxConfig.particleType.name}, mood=${scene.vfxConfig.lightingMood.name}, " +
                    "weather=${scene.vfxConfig.weatherConfig.style.name}(${String.format(Locale.US, "%.2f", scene.vfxConfig.weatherConfig.density)})"
            )
        }
        appendLine("AVAILABLE_RIGS (${characters.size}): " + characters.take(28).joinToString(", ") { "${it.name}[id=${it.id}]" })
        if (mediaAssets.isNotEmpty()) {
            appendLine("LOCAL_MEDIA (${mediaAssets.size}): " + mediaAssets.take(18).joinToString(", ") { "${it.name}(${it.type.name},id=${it.id})" })
        }

        val layerTypeById = scene.layers.associate { it.id to it.type }
        val clips = scene.clips
        appendLine("CLIPS (${clips.size}):")

        if (!groupLargeAssemblies || clips.size < ASSEMBLY_GROUP_THRESHOLD) {
            clips.forEach { clip ->
                appendLine(formatClipTelemetryLine(clip, fps, layerTypeById[clip.layerId], clip.id == selectedClipId))
            }
        } else {
            // Smart Prefix Grouping ONLY for repetitive prop/shape/background assemblies (>= 6 clips sharing a prefix)
            // Characters, Background/Environment layers, and the Selected clip ALWAYS stay 100% individual!
            val envAndHeroClips = mutableListOf<TimelineClip>()
            val groupableCandidates = mutableListOf<TimelineClip>()
            for (clip in clips) {
                val lType = layerTypeById[clip.layerId] ?: LayerType.CHARACTER
                val isEnv = lType == LayerType.BACKGROUND || isEnvironmentName(clip.name)
                val isHero = clip.id == selectedClipId || lType == LayerType.CHARACTER || clip.characterId != null
                if (isEnv || isHero) {
                    envAndHeroClips.add(clip)
                } else {
                    groupableCandidates.add(clip)
                }
            }

            // Print environment & hero clips individually (100% preserved)
            envAndHeroClips.forEach { clip ->
                appendLine(formatClipTelemetryLine(clip, fps, layerTypeById[clip.layerId], clip.id == selectedClipId))
            }

            // Group remaining clips by prefix before '_' or digits if count >= ASSEMBLY_GROUP_THRESHOLD
            val byPrefix = groupableCandidates.groupBy { extractAssemblyPrefix(it.name) }
            for ((prefix, group) in byPrefix) {
                if (prefix.isNotEmpty() && group.size >= ASSEMBLY_GROUP_THRESHOLD) {
                    val xs = group.map { it.keyframes.firstOrNull()?.x ?: 0.5f }
                    val ys = group.map { it.keyframes.firstOrNull()?.y ?: 0.65f }
                    val minX = xs.minOrNull() ?: 0f
                    val maxX = xs.maxOrNull() ?: 1f
                    val minY = ys.minOrNull() ?: 0f
                    val maxY = ys.maxOrNull() ?: 1f
                    val sampleNames = group.take(4).joinToString(", ") { it.name }
                    val more = if (group.size > 4) ", +${group.size - 4} more" else ""
                    appendLine(
                        "  - [GROUP] ${prefix}_* (x${group.size} parts) | bounds=[x=${String.format(Locale.US, "%.2f", minX)}..${String.format(Locale.US, "%.2f", maxX)}, " +
                            "y=${String.format(Locale.US, "%.2f", minY)}..${String.format(Locale.US, "%.2f", maxY)}] | parts: $sampleNames$more"
                    )
                } else {
                    group.forEach { clip ->
                        appendLine(formatClipTelemetryLine(clip, fps, layerTypeById[clip.layerId], clip.id == selectedClipId))
                    }
                }
            }
        }

        if (scene.dialogueOverlays.isNotEmpty()) {
            appendLine("DIALOGUE_BEATS (${scene.dialogueOverlays.size}): " + scene.dialogueOverlays.take(8).joinToString(" | ") {
                val s = it.startFrame.toFloat() / fps
                val e = it.endFrame.toFloat() / fps
                "${it.speakerName}[${String.format(Locale.US, "%.1f", s)}s..${String.format(Locale.US, "%.1f", e)}s]:\"${it.text.take(40)}\""
            })
        }
        if (scene.cameraBoxes.isNotEmpty() || scene.cameraKeyframes.isNotEmpty()) {
            appendLine("CAMERA: boxes=${scene.cameraBoxes.size}, keyframes=${scene.cameraKeyframes.size}")
        }
    }.trim()

    private fun formatClipTelemetryLine(
        clip: TimelineClip,
        fps: Int,
        layerType: LayerType?,
        isSelected: Boolean
    ): String {
        val kf = clip.keyframes.firstOrNull()
        val startS = clip.startFrame.toFloat() / fps
        val endS = clip.endFrame.toFloat() / fps
        val activeSockets = PropSocketAssetCache.resolveEditableProps(clip)
            .filter { it.isActiveProp }
            .joinToString(",") { "${it.socket.name}=${it.propType.name}" }
        val socketSuffix = if (activeSockets.isNotBlank()) ", props=[$activeSockets]" else ""
        val fbSuffix = if (!clip.fullBodyAnimationId.isNullOrBlank()) ", fb=${clip.fullBodyAnimationId}" else ""
        val selPrefix = if (isSelected) "★SELECTED " else ""
        val typeTag = layerType?.name ?: "CHARACTER"
        return "  - $selPrefix\"${clip.name}\" ($typeTag) [t=${String.format(Locale.US, "%.1f", startS)}s..${String.format(Locale.US, "%.1f", endS)}s, " +
            "pos=(${String.format(Locale.US, "%.2f", kf?.x ?: 0.5f)},${String.format(Locale.US, "%.2f", kf?.y ?: 0.65f)}), " +
            "scale=${String.format(Locale.US, "%.2f", kf?.scaleX ?: 1f)}, orient=${clip.orientation.name}, " +
            "preset=${clip.animationPresetType.name}$fbSuffix, expr=${clip.facialExpression.name}, kfs=${clip.keyframes.size}$socketSuffix]"
    }

    internal fun isEnvironmentName(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower.contains("ground") || lower.contains("road") || lower.contains("river") ||
            lower.contains("bank") || lower.contains("terrain") || lower.contains("sky") ||
            lower.contains("bg") || lower.contains("background") || lower.contains("village") ||
            lower.contains("forest") || lower.contains("hill") || lower.contains("mountain")
    }

    internal fun extractAssemblyPrefix(name: String): String {
        val trimmed = name.trim()
        val us = trimmed.indexOf('_')
        if (us in 2..20) return trimmed.substring(0, us)
        val digitsIdx = trimmed.indexOfFirst { it.isDigit() }
        if (digitsIdx in 2..20) return trimmed.substring(0, digitsIdx).trimEnd('_', '-', ' ')
        return ""
    }

    private fun buildCoreDocument(
        kind: SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String,
        selectedClipId: String?,
        includeYamlFrontmatter: Boolean,
        groupLargeAssemblies: Boolean
    ): String = buildString {
        val engineVer = NativePythonBridge.engineVersion()
        val cmdCount = FpyApiRegistry.commands.size
        val animCount = FullBodyAnimationCatalog.allAnimations.size

        if (includeYamlFrontmatter) {
            appendLine("---")
            appendLine("name: ${kind.slug}")
            appendLine("description: ${kind.description}")
            appendLine("license: MIT")
            appendLine("compatibility: FrameCraft 2D Offline Studio ($engineVer, $cmdCount fpy commands, $animCount full-body animations)")
            appendLine("---")
            appendLine()
            appendLine("# FrameCraft 2D — ${kind.displayTitle}")
            appendLine()
        } else {
            appendLine("You are a 2D Animation Director writing a 100% offline Python 3 (`fpy`) script for FrameCraft 2D Studio ($engineVer).")
            appendLine("Output ONLY a clean, runnable Python script starting with `import fpy` inside a single ```python code block (no extra prose).")
            appendLine()
        }

        // 1. <HARD_RULES>
        appendLine("<HARD_RULES>")
        appendLine("1. Runtime & Sandbox: $engineVer offline Python 3 sandbox. Use ONLY `import fpy`, `math`, and `random` (no external libraries, network, or file I/O). Stay strictly under ${FpyApiRegistry.MAX_SANDBOX_OPS} `fpy.*` calls per script.")
        appendLine("2. Normalized 2D Stage Coordinates: x=0.0 (left edge) to 1.0 (right edge), y=0.0 (top sky) to 1.0 (bottom edge). Standing characters belong on the ground plane around y=0.65..0.72 with >= 0.16 horizontal spacing.")
        appendLine("3. Keyword-Arg & Exact-Name Safety: Always pass explicit keyword arguments (`x=0.35, y=0.68, duration=2.5`) and reference existing clips by their EXACT name (e.g. `fpy.talk(\"Aarav\", ...)`). Never invent clip names in Edit Mode.")
        appendLine("4. Loop Unpacking: Prefer flat loop unpacking (`for idx, item in enumerate(items):`); nested tuple loops are also auto-rewritten cleanly by the engine.")
        appendLine("5. Command Disambiguation:")
        appendLine("   - Full-Body Acting ($animCount auto-synced animations): Pass ANY full-body animation ID (e.g. `fb_cricket_batting`, `fb_sitting_talking`, `fb_namaskar`) OR human display name (`'Sitting Talking'`, `'Old Man Walk'`) directly to `add_character(preset=...)`, `set_action(preset=... / full_body_id=...)`, or `walk_to(preset=...)`.")
        appendLine("   - Live Discovery: Inspect `fpy.list_animations(category='', query='')` or `fpy.ANIMATIONS` inside Python instead of guessing animation IDs.")
        appendLine("   - Expressions vs Lip-Sync: Use `fpy.set_expression(...)` for static face/mouth/eye/brow overrides; use `fpy.talk(...)` for automatic multilingual (Odia/Hindi/English) syllable lip-sync + speech bubbles + camera focus cuts.")
        if (kind == SkillPackageKind.EDIT_SCENE) {
            appendLine("6. Edit-Mode Non-Destructive Rule: Do NOT call `fpy.set_project(...)` or `fpy.add_scene(...)` unless the user explicitly asks for a brand-new scene—modify the existing active scene clips directly!")
        } else if (kind == SkillPackageKind.CHARACTER_ACTING) {
            appendLine("6. Character Acting Focus: Use 5-angle orientations (`FRONT`, `THREE_QUARTER_FRONT`, `SIDE`, `THREE_QUARTER_BACK`, `BACK`) deliberately, combine `set_cloth_physics` + `attach_prop` for rich silhouette life, and pair dialogue beats with `CLOSE_UP` / `MEDIUM` camera shots.")
        } else {
            appendLine("6. New-Story Craft: Start with `fpy.set_project(...)` and `fpy.add_scene(...)`, build a vivid 2D World (`fpy.set_world(...)` + `fpy.set_ambient_life(...)`), use `EASE_IN_OUT` motion keyframes (never robotic linear slides), and compose 2+ camera cuts.")
        }
        appendLine("7. Night & Atmospheric Lighting: For night/evening scenes (`time_of_day >= 19.0` or `<= 5.5`), pair `set_world(time_of_day=21.5)` with practical light props (`LANTERN`), `set_vfx(style='FIREFLIES', color_grade='MIDNIGHT_BLUE')` or `WARM_CINEMA`, and clear contrast.")
        appendLine("</HARD_RULES>")
        appendLine()

        // 2. <FEW_SHOT_EXAMPLES>
        appendLine("<FEW_SHOT_EXAMPLES>")
        appendLine("# Example 1 — Keyword Args & Normalized Stage Coordinates")
        appendLine("# ✅ DO:")
        appendLine("hero = fpy.add_character(name='Aarav', x=0.30, y=0.68, scale=1.0, orientation='THREE_QUARTER_FRONT', preset='fb_namaskar', expression='HAPPY')")
        appendLine("# ❌ DON'T (pixel coordinates push character off-screen!):")
        appendLine("# fpy.add_character('Aarav', 540, 720)")
        appendLine()
        appendLine("# Example 2 — Real Movement + Seamless Talk Beat-Split")
        appendLine("# ✅ DO:")
        appendLine("fpy.walk_to(target='Aarav', to_x=0.58, to_y=0.68, start=0.0, duration=2.4, orientation='SIDE', preset='fb_old_man_walk')")
        appendLine("fpy.talk(target='Aarav', text='ନମସ୍କାର ସାଙ୍ଗ!', start=2.5, duration=3.0, expression='TALKING', orientation='FRONT', bubble_style='SPEECH', camera_shot='CLOSE_UP')")
        appendLine("# ❌ DON'T (setting WALK without walk_to leaves character walking in place!):")
        appendLine("# fpy.set_action('Aarav', preset='WALK')")
        appendLine()
        appendLine("# Example 3 — Non-Destructive Edit Mode")
        appendLine("# ✅ DO (preserves existing scene & adds cloth + prop + weather):")
        appendLine("fpy.set_weather(style='RAIN', intensity=0.65)")
        appendLine("fpy.attach_prop(target='Aarav', prop_type='UMBRELLA', socket='RIGHT_HAND', scale=1.1)")
        appendLine("fpy.set_cloth_physics(target='Aarav', enabled=True, wind=0.75, flow=1.2)")
        appendLine("# ❌ DON'T (calling set_project + add_scene wipes the current scene in Edit Mode!):")
        appendLine("# fpy.set_project('New'); fpy.add_scene('Reset')")
        appendLine()
        appendLine("# Example 4 — Live Dynamic Animation Discovery")
        appendLine("# ✅ DO:")
        appendLine("cricket_anims = fpy.list_animations(query='cricket')")
        appendLine("chosen = cricket_anims[0] if len(cricket_anims) > 0 else 'fb_cricket_batting'")
        appendLine("fpy.set_action(target='Aarav', preset=chosen)")
        appendLine("</FEW_SHOT_EXAMPLES>")
        appendLine()

        // 3. <A_TO_Z_WORKFLOW_RECIPES>
        appendLine("<A_TO_Z_WORKFLOW_RECIPES>")
        appendLine("SCRIPTABLE VIA `fpy` (Use these exact commands):")
        appendLine("- Project & Multi-Scene Timeline: `set_project`, `add_scene`, `set_transition`")
        appendLine("- 2D Living World & Parallax: `set_world` (6 biomes, time-of-day, clouds, god-rays), `set_world_anim` (parallax scroll, timelapse, drift zoom), `set_ambient_life` (birds, butterflies, fish, grazing animals, wind flag)")
        appendLine("- Weather, Particles & Grading: `set_weather`, `set_vfx` (particles, color_grade, chroma_key GREEN_SCREEN/BLUE_SCREEN for external video editors)")
        appendLine("- Characters & 200+ Full-Body 5-Angle Acting: `add_character`, `set_action`, `walk_to`, `set_orientation`, `set_expression`, `set_hand_pose`, `pose_ik`, `list_animations`")
        appendLine("- Multilingual Lip-Sync & Subtitles: `talk` (auto syllable lip-sync for Odia/Hindi/English + speech/thought/shout/subtitle bubbles), `add_text`")
        appendLine("- Secondary Physics & 6-Socket Props: `set_cloth_physics` (Verlet hair/scarf/kurta flow), `attach_prop` (RIGHT_HAND/LEFT_HAND/HEAD/FACE/BACK/WAIST), `add_prop`, `add_svg_asset` (custom inline SVG)")
        appendLine("- Keyframes, Curves & Layers: `move`, `add_keyframe` (`EASE_IN_OUT`/`BOUNCE`), `set_motion_path`, `set_layer_order`, `duplicate_clip`, `delete_clip`")
        appendLine("- Cinema Camera & Audio Ducking: `set_camera`, `add_camera_key`, `add_camera_shot`, `set_camera_preset`, `add_audio`, `set_audio_ducking`")
        appendLine("UI-ONLY TOOLS (Do NOT invent `fpy` commands for these—tell the user if needed):")
        appendLine("- Direct touch IK bone dragging, freehand onion-skin brush drawing, custom PNG Sprite-Atlas slicing (Slot-Pro), Pseudo-3D depth sliders, and 4K MP4/GIF/PNG video rendering.")
        appendLine("</A_TO_Z_WORKFLOW_RECIPES>")
        appendLine()

        // 4. <PRE_DELIVERY_CHECKLIST>
        appendLine("<PRE_DELIVERY_CHECKLIST>")
        appendLine("Before outputting the final Python script, verify ALL 6 items:")
        appendLine("[ ] 1. Exact Clip Names: Every `target=` matches an existing clip or a variable returned by `add_character`/`add_prop`/`add_svg_asset`.")
        appendLine("[ ] 2. Keyword Args & Bounds: All coordinates are normalized `0.0..1.0`, standing characters rest at `y=0.65..0.72` with `>= 0.16` X spacing.")
        appendLine("[ ] 3. Sandbox Budget: Total `fpy.*` calls stay strictly `<= ${FpyApiRegistry.MAX_SANDBOX_OPS}` and use ONLY `fpy`, `math`, `random`.")
        appendLine("[ ] 4. Valid Animations & Smooth Easing: Every animation ID/name exists in `<COMPLETE_FPY_API>` (or `fpy.list_animations()`), and organic motion uses `EASE_IN_OUT` easing.")
        appendLine("[ ] 5. Cinematic Framing & Lighting: Includes purposeful camera cuts (`add_camera_shot` / `add_camera_key`) and matched world lighting/weather.")
        appendLine("[ ] 6. Clean Code Output: Single runnable ```python block starting with `import fpy`, preserving Odia/Hindi/English dialogue accurately.")
        appendLine("</PRE_DELIVERY_CHECKLIST>")
        appendLine()

        // 5. <SCENE_TELEMETRY> (ONLY for Edit Scene & Character Acting — NEVER pollutes New Story!)
        if (kind.includesSceneContext) {
            appendLine("<SCENE_TELEMETRY>")
            appendLine(
                buildSceneTelemetryBlock(
                    project = project,
                    characters = characters,
                    mediaAssets = mediaAssets,
                    selectedClipId = selectedClipId,
                    groupLargeAssemblies = groupLargeAssemblies
                )
            )
            appendLine("</SCENE_TELEMETRY>")
            appendLine()
        } else {
            appendLine("<AVAILABLE_STUDIO_ASSETS>")
            appendLine("Available Character Rigs (${characters.size}): ${characters.take(24).joinToString(", ") { it.name }.ifBlank { "Hero, Friend" }}")
            if (mediaAssets.isNotEmpty()) {
                appendLine("Local Media Assets (${mediaAssets.size}): ${mediaAssets.take(16).joinToString(", ") { "${it.name}[id=${it.id}]" }}")
            }
            appendLine("</AVAILABLE_STUDIO_ASSETS>")
            appendLine()
        }

        // 6. <COMPLETE_FPY_API> (Dynamic 38 commands + Live Enums + All 200 auto-synced animations!)
        appendLine("<COMPLETE_FPY_API>")
        appendLine("AVAILABLE `fpy` COMMANDS ($engineVer, $cmdCount commands, max ${FpyApiRegistry.MAX_SANDBOX_OPS} ops):")
        FpyApiRegistry.CommandCategory.entries.forEach { cat ->
            appendLine("# ${cat.displayName}")
            FpyApiRegistry.commands.filter { it.category == cat }.forEach { spec ->
                appendLine("- fpy.${spec.signature}  # ${spec.summary}")
            }
        }
        appendLine()
        appendLine("VALID ENUMS (Live Studio Definitions):")
        append(buildLiveEnumsBlock())
        appendLine()
        appendLine("FULL-BODY ANIMATIONS ($animCount auto-synced — pass ANY ID or display name to add_character(preset=...), set_action(preset=... / full_body_id=...), or walk_to(preset=...); inspect live via fpy.list_animations() or fpy.ANIMATIONS):")
        append(buildGroupedAnimationsBlock())
        appendLine("</COMPLETE_FPY_API>")
        appendLine()

        // 7. User Brief
        appendLine("USER BRIEF:")
        appendLine(resolveDefaultBrief(kind, userInstructions))
    }

    private fun buildLiveEnumsBlock(): String = buildString {
        appendLine("- orientation: ${CharacterOrientation.entries.joinToString(", ") { it.name }}")
        appendLine("- preset: ${AnimationPresetType.entries.joinToString(", ") { it.name }} (OR any full-body animation ID/name below!)")
        appendLine("- expression: ${FacialExpression.entries.joinToString(", ") { it.name }}")
        appendLine("- hand_pose: ${HandPoseType.entries.joinToString(", ") { it.name }}")
        appendLine("- mouth: ${MouthShapeOverride.entries.joinToString(", ") { it.name }}")
        appendLine("- eye: ${EyeShapeOverride.entries.joinToString(", ") { it.name }}")
        appendLine("- brow: ${EyebrowShapeOverride.entries.joinToString(", ") { it.name }}")
        appendLine("- camera_shot: WIDE, MEDIUM, CLOSE_UP, EXTREME_CLOSE_UP, OVER_THE_SHOULDER, SLOW_PUSH_IN, WHIP_PAN, DUTCH_TILT, CAMERA_SHAKE")
        appendLine("- world biome: ${World2DBiome.entries.joinToString(", ") { it.name }}")
        appendLine("- world scroll: ${WorldScrollMode.entries.joinToString(", ") { it.name }}")
        appendLine("- weather: ${WeatherParticleStyle.entries.joinToString(", ") { it.name }}")
        appendLine("- vfx style: ${SceneParticleType.entries.joinToString(", ") { it.name }}")
        appendLine("- color_grade: ${SceneLightingMood.entries.joinToString(", ") { it.name }}")
        appendLine("- chroma_key: ${ChromaKeyMode.entries.joinToString(", ") { it.name }}")
        appendLine("- prop_type: ${CharacterPropType.entries.joinToString(", ") { it.name }}")
        appendLine("- socket: ${PropAttachmentPoint.entries.joinToString(", ") { it.name }}")
        appendLine("- bubble_style: ${TextBubbleStyle.entries.joinToString(", ") { it.name }}")
        appendLine("- easing: ${EasingType.entries.joinToString(", ") { it.name }}")
        appendLine("- blend_mode: ${LayerBlendMode.entries.joinToString(", ") { it.name }}")
        appendLine("- transition: ${TransitionType.entries.joinToString(", ") { it.name }}")
        appendLine("- shape kind: ${ShapeKind.entries.joinToString(", ") { it.name }}")
        appendLine("- svg asset_type: ${InlineSvgAssetType.entries.joinToString(", ") { it.name }}")
        appendLine("- audio role: ${AudioTrackRole.entries.joinToString(", ") { it.name }}")
    }

    private fun buildGroupedAnimationsBlock(): String = buildString {
        val allAnims = FullBodyAnimationCatalog.allAnimations
        FullBodyAnimCategory.entries
            .filter { it != FullBodyAnimCategory.ALL }
            .forEach { cat ->
                val ids = allAnims.filter { it.category == cat }.map { it.id }
                if (ids.isNotEmpty()) {
                    appendLine("- ${cat.name} (${ids.size}): ${ids.joinToString(", ")}")
                }
            }
    }

    private fun resolveDefaultBrief(kind: SkillPackageKind, instructions: String): String {
        val trimmed = instructions.trim()
        if (trimmed.isNotBlank()) return trimmed
        return when (kind) {
            SkillPackageKind.NEW_STORY ->
                "Create a lively 8-second 2D animated short story with 2 expressive characters, natural dialogue, smooth camera cuts, and atmospheric 2D world lighting."
            SkillPackageKind.EDIT_SCENE ->
                "Enhance the current active scene with smoother character acting, expressive talking dialogue, dynamic camera close-ups, cloth physics, and subtle atmosphere."
            SkillPackageKind.CHARACTER_ACTING ->
                "Direct expressive multi-angle character acting on the active character using full-body animations, synchronized facial expressions, hand poses, cloth flow, and socket props."
        }
    }

    internal fun enforceClipboardBudget(text: String, maxBytes: Int): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        val suffix = "\n# [Truncated safely to ${maxBytes / 1024} KB clipboard cap — export Skill .zip for uncapped full context]"
        val limit = (maxBytes - suffix.toByteArray(Charsets.UTF_8).size).coerceAtLeast(1024)
        var endChar = text.length
        while (endChar > 0 && text.substring(0, endChar).toByteArray(Charsets.UTF_8).size > limit) {
            endChar -= 256
        }
        val safeEnd = endChar.coerceAtLeast(0)
        return text.substring(0, safeEnd).trimEnd() + suffix
    }

    private fun jsonEsc(s: String): String = buildString(s.length + 8) {
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
    }
}
