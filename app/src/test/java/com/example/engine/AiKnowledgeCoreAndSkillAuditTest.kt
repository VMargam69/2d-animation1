package com.example.engine

import com.example.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

class AiKnowledgeCoreAndSkillAuditTest {

    private val forbiddenBrandsAndStale = listOf(
        "2.1.6",
        "CapCut",
        "KineMaster",
        "Blender",
        "Prisma3D",
        "Pixar",
        "Maya",
        "Mixamo",
        "Unreal",
        "Unity",
        "Gemini",
        "ChatGPT",
        "Claude"
    )

    private val sampleCharacters = listOf(
        CharacterRigDefinition(id = "rig_hero", name = "Aarav", category = CharacterCategory.DESI),
        CharacterRigDefinition(id = "rig_meera", name = "Meera", category = CharacterCategory.DESI)
    )

    private fun buildRichSampleProject(): Pair<ProjectDocument, String> {
        val base = ProjectDocument(name = "Village Tale")
        val activeScene = base.activeScene
        val propLayer = AnimationLayer(id = "layer_props", name = "Props", type = LayerType.SHAPE)
        val charLayer = AnimationLayer(id = "layer_chars", name = "Characters", type = LayerType.CHARACTER)
        val propLayerId = propLayer.id
        val charLayerId = charLayer.id

        val extraClips = mutableListOf<TimelineClip>()
        val selectedId = "clip_selected_star"
        extraClips.add(
            TimelineClip(
                id = "clip_ground_road",
                layerId = propLayerId,
                name = "Ground_Road",
                startFrame = 0,
                durationFrames = 240,
                keyframes = listOf(TransformKeyframe(frame = 0, x = 0.5f, y = 0.85f))
            )
        )
        extraClips.add(
            TimelineClip(
                id = "clip_hero_main",
                layerId = charLayerId,
                name = "Hero",
                startFrame = 0,
                durationFrames = 240,
                characterId = sampleCharacters.first().id,
                fullBodyAnimationId = "fb_walk",
                keyframes = listOf(TransformKeyframe(frame = 0, x = 0.35f, y = 0.72f))
            )
        )
        extraClips.add(
            TimelineClip(
                id = selectedId,
                layerId = propLayerId,
                name = "Tree_HeroSpecial",
                startFrame = 0,
                durationFrames = 240,
                keyframes = listOf(TransformKeyframe(frame = 0, x = 0.55f, y = 0.65f))
            )
        )
        for (i in 1..20) {
            extraClips.add(
                TimelineClip(
                    id = "clip_tree_$i",
                    layerId = propLayerId,
                    name = "Tree_%02d".format(i),
                    startFrame = 0,
                    durationFrames = 240,
                    keyframes = listOf(TransformKeyframe(frame = 0, x = 0.1f + (i % 8) * 0.1f, y = 0.6f))
                )
            )
        }

        val updatedScene = activeScene.copy(
            layers = activeScene.layers + listOf(propLayer, charLayer),
            clips = activeScene.clips + extraClips
        )
        val updatedScenes = base.scenes.mapIndexed { idx, s ->
            if (idx == base.activeSceneIndex) updatedScene else s
        }
        return base.copy(scenes = updatedScenes) to selectedId
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                out[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        return out
    }

    @Test
    fun allThreeQuickCopyPrompts_stayWithin48KbAndHaveFullKnowledgeParity() {
        val (project, selectedId) = buildRichSampleProject()
        val chars = sampleCharacters
        val media = emptyList<LocalMediaAsset>()
        val allAnims = FullBodyAnimationCatalog.allAnimations
        assertEquals(200, allAnims.size)

        for (kind in FrameCraftAiKnowledgeCore.SkillPackageKind.entries) {
            val prompt = FrameCraftAiKnowledgeCore.buildQuickCopyPrompt(
                kind = kind,
                project = project,
                characters = chars,
                mediaAssets = media,
                userInstructions = "Create an expressive 2D cricket duel scene.",
                selectedClipId = selectedId
            )
            val byteLen = prompt.toByteArray(Charsets.UTF_8).size
            assertTrue(
                "${kind.name} Quick Copy prompt exceeded 48 KB: $byteLen bytes",
                byteLen <= FrameCraftAiKnowledgeCore.MAX_QUICK_COPY_BYTES
            )
            assertTrue("${kind.name} missing <HARD_RULES>", prompt.contains("<HARD_RULES>"))
            assertTrue("${kind.name} missing <FEW_SHOT_EXAMPLES>", prompt.contains("<FEW_SHOT_EXAMPLES>"))
            assertTrue("${kind.name} missing <A_TO_Z_WORKFLOW_RECIPES>", prompt.contains("<A_TO_Z_WORKFLOW_RECIPES>"))
            assertTrue("${kind.name} missing <PRE_DELIVERY_CHECKLIST>", prompt.contains("<PRE_DELIVERY_CHECKLIST>"))
            assertTrue("${kind.name} missing <COMPLETE_FPY_API>", prompt.contains("<COMPLETE_FPY_API>"))

            // Every single fpy command must be documented
            for (cmd in FpyApiRegistry.commands) {
                assertTrue(
                    "${kind.name} prompt missing fpy command `${cmd.name}`",
                    prompt.contains("${cmd.name}(")
                )
            }
            // Every single one of the 200 full-body animations must be present
            for (anim in allAnims) {
                assertTrue(
                    "${kind.name} prompt missing animation `${anim.id}`",
                    prompt.contains(anim.id)
                )
            }
            // Zero forbidden brands or stale 2.1.6 version strings
            for (forbidden in forbiddenBrandsAndStale) {
                assertFalse(
                    "${kind.name} prompt contained forbidden token `$forbidden`",
                    prompt.contains(forbidden, ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun allThreeSkillMarkdowns_haveValidYamlFrontmatterAndZeroForbiddenTokens() {
        val (project, selectedId) = buildRichSampleProject()
        val chars = sampleCharacters

        for (kind in FrameCraftAiKnowledgeCore.SkillPackageKind.entries) {
            val md = FrameCraftAiKnowledgeCore.buildSkillMarkdown(
                kind = kind,
                project = project,
                characters = chars,
                mediaAssets = emptyList(),
                userInstructions = "Enhance character acting",
                selectedClipId = selectedId
            )
            assertTrue("${kind.name} SKILL.md must start with YAML frontmatter", md.startsWith("---\n"))
            assertTrue("${kind.name} SKILL.md missing name:", md.contains("name: ${kind.slug}"))
            assertTrue("${kind.name} SKILL.md missing description:", md.contains("description: "))
            assertTrue("${kind.name} SKILL.md missing <HARD_RULES>", md.contains("<HARD_RULES>"))
            assertTrue("${kind.name} SKILL.md missing <COMPLETE_FPY_API>", md.contains("<COMPLETE_FPY_API>"))
            for (cmd in FpyApiRegistry.commands) {
                assertTrue("${kind.name} SKILL.md missing `${cmd.name}`", md.contains("${cmd.name}("))
            }
            for (anim in FullBodyAnimationCatalog.allAnimations) {
                assertTrue("${kind.name} SKILL.md missing `${anim.id}`", md.contains(anim.id))
            }
            for (forbidden in forbiddenBrandsAndStale) {
                assertFalse(
                    "${kind.name} SKILL.md contained forbidden token `$forbidden`",
                    md.contains(forbidden, ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun skillZipExporter_newStoryIsCleanWhileEditAndCharacterIncludeManifestAndViews() {
        val (project, selectedId) = buildRichSampleProject()
        val chars = sampleCharacters
        val fakeSnapshots = listOf(
            SceneSnapshotCalloutRenderer.RenderedSnapshot("01_scene_start.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02)),
            SceneSnapshotCalloutRenderer.RenderedSnapshot("02_scene_mid.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0x04))
        )

        // 1. NEW_STORY must NEVER leak old scene_manifest.json or assets/views/* even if snapshots are supplied!
        val (newZipBytes, newSummary) = SkillPackageExporter.buildSkillZipBytes(
            kind = FrameCraftAiKnowledgeCore.SkillPackageKind.NEW_STORY,
            project = project,
            characters = chars,
            mediaAssets = emptyList(),
            selectedClipId = selectedId,
            snapshots = fakeSnapshots
        )
        val newEntries = readZipEntries(newZipBytes)
        val newPrefix = "framecraft-new-story-skill/"
        assertEquals(0, newSummary.snapshotCount)
        assertTrue(newEntries.containsKey("${newPrefix}SKILL.md"))
        assertTrue(newEntries.containsKey("${newPrefix}PROMPT.txt"))
        assertTrue(newEntries.containsKey("${newPrefix}references/fpy_api_full.md"))
        assertTrue(newEntries.containsKey("${newPrefix}references/animations_catalog.json"))
        assertTrue(newEntries.containsKey("${newPrefix}references/asset_vault.json"))
        assertTrue(newEntries.containsKey("${newPrefix}scripts/pro_examples.py"))
        assertFalse(
            "NEW_STORY zip must NOT contain scene_manifest.json",
            newEntries.keys.any { it.contains("scene_manifest.json") }
        )
        assertFalse(
            "NEW_STORY zip must NOT contain assets/views/",
            newEntries.keys.any { it.contains("assets/views/") }
        )

        // 2. EDIT_SCENE & CHARACTER_ACTING MUST include scene_manifest.json and assets/views/*.jpg
        for (kind in listOf(
            FrameCraftAiKnowledgeCore.SkillPackageKind.EDIT_SCENE,
            FrameCraftAiKnowledgeCore.SkillPackageKind.CHARACTER_ACTING
        )) {
            val (zipBytes, summary) = SkillPackageExporter.buildSkillZipBytes(
                kind = kind,
                project = project,
                characters = chars,
                mediaAssets = emptyList(),
                selectedClipId = selectedId,
                snapshots = fakeSnapshots
            )
            val entries = readZipEntries(zipBytes)
            val prefix = "${kind.slug}/"
            assertEquals(2, summary.snapshotCount)
            assertTrue(entries.containsKey("${prefix}SKILL.md"))
            assertTrue(entries.containsKey("${prefix}references/scene_manifest.json"))
            assertTrue(entries.containsKey("${prefix}assets/views/01_scene_start.jpg"))
            assertTrue(entries.containsKey("${prefix}assets/views/02_scene_mid.jpg"))
        }
    }

    @Test
    fun smartAssemblyPrefixGrouping_groupsBulkPropsInQuickCopyButKeepsFullManifestExpanded() {
        val (project, selectedId) = buildRichSampleProject()
        val chars = sampleCharacters

        val quickTelemetry = FrameCraftAiKnowledgeCore.buildSceneTelemetryBlock(
            project = project,
            characters = chars,
            mediaAssets = emptyList(),
            selectedClipId = selectedId,
            groupLargeAssemblies = true
        )
        assertTrue("Expected grouped Tree_* summary in telemetry", quickTelemetry.contains("[GROUP] Tree_*"))
        assertTrue("Ground_Road must stay individually preserved", quickTelemetry.contains("Ground_Road"))
        assertTrue("Hero character must stay individually preserved", quickTelemetry.contains("Hero"))
        assertTrue("Selected Tree_HeroSpecial must stay individually preserved", quickTelemetry.contains("Tree_HeroSpecial"))

        val manifestJson = FrameCraftAiKnowledgeCore.buildSceneManifestJson(
            project = project,
            characters = chars,
            mediaAssets = emptyList(),
            selectedClipId = selectedId
        )
        for (i in 1..20) {
            val expectedName = "Tree_%02d".format(i)
            assertTrue(
                "Manifest JSON must keep `$expectedName` expanded individually",
                manifestJson.contains(expectedName)
            )
        }
    }

    @Test
    fun marginCalloutLayout_ranksPrioritiesClampsBoundsAndPreventsOverlap() {
        val clusteredTargets = listOf(
            SceneSnapshotCalloutRenderer.CalloutTarget("env1", "Tree_01", "Prop", 200f, 360f, 30, 0xFF888888.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("prop1", "Bench", "Prop", 210f, 360f, 55, 0xFF888888.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("char1", "Aarav", "Char", 220f, 360f, 80, 0xFF00E5FF.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("sel1", "SelectedHero", "Selected", 230f, 360f, 100, 0xFFFFB703.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("char2", "Meera", "Char", 900f, 360f, 80, 0xFF00E5FF.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("prop2", "Cart", "Prop", 920f, 360f, 55, 0xFF888888.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("prop3", "Lamp", "Prop", 940f, 360f, 55, 0xFF888888.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("prop4", "Sign", "Prop", 960f, 360f, 55, 0xFF888888.toInt()),
            SceneSnapshotCalloutRenderer.CalloutTarget("env_drop", "ExtraLowPriority", "Env", 980f, 360f, 10, 0xFF888888.toInt())
        )

        val placed = SceneSnapshotCalloutRenderer.computeMarginCalloutLayout(
            targets = clusteredTargets,
            width = 1280,
            height = 720,
            maxCallouts = 8
        )
        assertEquals(8, placed.size)
        assertTrue("Selected target must be retained", placed.any { it.target.id == "sel1" })
        assertFalse("Lowest priority 9th target must be dropped", placed.any { it.target.id == "env_drop" })

        for (p in placed) {
            assertTrue("boxTop out of bounds: ${p.boxTop}", p.boxTop >= 16f)
            assertTrue("boxBottom out of bounds: ${p.boxBottom}", p.boxBottom <= 720f - 16f)
            assertTrue("boxLeft out of bounds: ${p.boxLeft}", p.boxLeft >= 16f)
            assertTrue("boxRight out of bounds: ${p.boxRight}", p.boxRight <= 1280f - 16f)
        }

        // Verify ZERO vertical box-to-box overlap on both LEFT and RIGHT columns
        for (side in SceneSnapshotCalloutRenderer.CalloutSide.entries) {
            val col = placed.filter { it.side == side }.sortedBy { it.boxTop }
            for (i in 1 until col.size) {
                assertTrue(
                    "Overlap detected on $side column between ${col[i - 1].target.label} and ${col[i].target.label}",
                    col[i].boxTop >= col[i - 1].boxBottom
                )
            }
        }
    }

    @Test
    fun fullPageViewsAndHygiene_sourceAuditMatchesGuardrails() {
        val repoRoot = listOf(File("."), File("..")).firstOrNull { File(it, "app/src/main/java").exists() }
            ?: return

        val settingsFile = File(repoRoot, "app/src/main/java/com/example/ui/components/StudioWorkspaceSettingsDialog.kt")
        val settingsSrc = settingsFile.readText()
        assertFalse(
            "StudioWorkspaceSettingsDialog must NOT use Compose Dialog popup",
            settingsSrc.contains("androidx.compose.ui.window.Dialog") ||
                Regex("""(?<![A-Za-z0-9_])Dialog\s*\(""").containsMatchIn(settingsSrc)
        )
        assertTrue("StudioWorkspaceSettingsDialog must wire BackHandler", settingsSrc.contains("BackHandler"))
        assertTrue("StudioWorkspaceSettingsDialog must preserve studio_workspace_settings_dialog tag", settingsSrc.contains("studio_workspace_settings_dialog"))
        assertTrue("StudioWorkspaceSettingsDialog must apply statusBarsPadding", settingsSrc.contains("statusBarsPadding()"))

        val exportFile = File(repoRoot, "app/src/main/java/com/example/ui/screens/editor/EditorCreationAndExportDialogs.kt")
        val exportSrc = exportFile.readText()
        val exportFnBody = exportSrc.substringAfter("fun OfflineExportDialog(").substringBefore("fun StudioGuideDialog(")
        assertFalse("OfflineExportDialog must NOT use AlertDialog( popup", exportFnBody.contains("AlertDialog("))
        assertTrue("OfflineExportDialog must wire BackHandler", exportFnBody.contains("BackHandler"))
        assertTrue("OfflineExportDialog must use offline_export_fullpage_screen tag", exportFnBody.contains("offline_export_fullpage_screen"))

        val filesToHygieneAudit = listOf(
            "app/src/main/java/com/example/engine/FpyApiRegistry.kt",
            "app/src/main/java/com/example/engine/FrameCraftAiKnowledgeCore.kt",
            "app/src/main/java/com/example/engine/ModularActionEngine.kt",
            "app/src/main/java/com/example/engine/TimelineNleEngine.kt",
            "app/src/main/java/com/example/ui/components/StudioWorkspaceSettingsDialog.kt",
            "app/src/main/java/com/example/ui/screens/editor/EditorCreationAndExportDialogs.kt",
            "app/src/main/java/com/example/ui/screens/editor/DirectorScriptDialog.kt",
            "app/src/main/java/com/example/ui/screens/editor/BottomEditingToolbar.kt",
            "app/src/main/java/com/example/ui/screens/editor/TimelinePanel.kt",
            "app/src/main/java/com/example/ui/screens/editor/Pseudo3DInspectorSheet.kt"
        )
        for (rel in filesToHygieneAudit) {
            val content = File(repoRoot, rel).readText()
            assertFalse("$rel must NOT contain .blur(", content.contains(".blur("))
            for (forbidden in forbiddenBrandsAndStale) {
                assertFalse(
                    "$rel contained forbidden token `$forbidden`",
                    content.contains(forbidden, ignoreCase = true)
                )
            }
        }
    }
}
