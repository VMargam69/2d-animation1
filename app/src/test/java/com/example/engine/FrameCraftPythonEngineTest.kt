package com.example.engine

import com.example.model.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies 4-way synchronization (pocketpy_jni.cpp <-> NativePythonBridge <-> FrameCraftPythonEngine <-> FpyApiRegistry),
 * PocketPy py_bind safety rules, trademark hygiene, Markdown sanitization, and 2D Python compilation.
 */
class FrameCraftPythonEngineTest {

    @After
    fun tearDown() {
        NativePythonBridge.testExecutorOverride = null
    }

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from CWD=${File(".").absolutePath}")
    }

    @Test
    fun verifyFourWaySyncAndPocketPyBindRules() {
        val jniFile = resolveAppFile("src/main/cpp/pocketpy_jni.cpp")
        val jniSrc = jniFile.readText()

        // 1. Extract all py_bind(mod, "sig", fn) entries from C++ JNI source
        val bindRegex = Regex("""py_bind\(\s*mod\s*,\s*"([^"]+)"\s*,\s*([a-zA-Z0-9_]+)\s*\)""")
        val cppBindings = bindRegex.findAll(jniSrc).map { it.groupValues[1] }.toList()
        val cppCmdNames = cppBindings.map { it.substringBefore("(").trim() }

        assertEquals("Expected 38 PocketPy py_bind entries in pocketpy_jni.cpp", 38, cppBindings.size)
        assertEquals("Duplicate command detected in pocketpy_jni.cpp", cppCmdNames.size, cppCmdNames.toSet().size)
        assertEquals(
            "4-Way Sync mismatch: pocketpy_jni.cpp vs FpyApiRegistry",
            FpyApiRegistry.allCommandNames,
            cppCmdNames.toSet()
        )
        assertTrue(
            "nativeGetBoundCommandCount must return 38",
            jniSrc.contains("return 38;")
        )
        assertTrue(
            "Bootstrap must auto-populate fpy.ANIMATIONS = fpy.list_animations()",
            jniSrc.contains("fpy.ANIMATIONS = fpy.list_animations()")
        )

        // 2. Enforce PocketPy py_bind safety rules:
        //    - < 244 chars
        //    - ZERO [] or {} default args
        //    - EVERY parameter has an explicit `=` default value (PocketPy v2.2.0 treats non-default
        //      args as strictly positional-only and throws TypeError when passed as kwargs!)
        val cppParamMap = mutableMapOf<String, Set<String>>()
        for (sig in cppBindings) {
            assertTrue("py_bind signature >= 244 chars: $sig", sig.length < 244)
            assertFalse("py_bind must not contain [] default arg: $sig", sig.contains("=[]") || sig.contains("= []"))
            assertFalse("py_bind must not contain {} default arg: $sig", sig.contains("={}") || sig.contains("= {}"))

            val fnName = sig.substringBefore("(").trim()
            val inner = sig.substringAfter("(").substringBeforeLast(")").trim()
            val paramNames = mutableSetOf<String>()
            if (inner.isNotEmpty()) {
                val params = inner.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                for (p in params) {
                    assertTrue(
                        "PocketPy v2.2.0 safety violation in fpy.$fnName: parameter '$p' MUST have a default '=' so keyword calls never throw TypeError!",
                        p.contains("=")
                    )
                    paramNames.add(p.substringBefore("=").trim())
                }
            }
            cppParamMap[fnName] = paramNames
        }

        // 2b. Verify every fpy.<cmd>(...kw=...) call inside all 5 Pro Templates uses valid bound cmd & param names
        val callRegex = Regex("""fpy\.([a-zA-Z0-9_]+)\(([^)]*)\)""")
        val kwRegex = Regex("""(?:^|,)\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*=""")
        for (tpl in FpyApiRegistry.proTemplates) {
            for (m in callRegex.findAll(tpl.code)) {
                val cmd = m.groupValues[1]
                val argsText = m.groupValues[2]
                val validParams = cppParamMap[cmd]
                assertTrue("Template '${tpl.id}' calls unbound fpy.$cmd()", validParams != null)
                for (kw in kwRegex.findAll(argsText)) {
                    val kwName = kw.groupValues[1]
                    assertTrue(
                        "Template '${tpl.id}' passes unknown kwarg '$kwName' to fpy.$cmd() (valid: $validParams)",
                        validParams!!.contains(kwName)
                    )
                }
            }
        }

        // 3. Verify exact signature parity between pocketpy_jni.cpp and FpyApiRegistry
        val regSigs = FpyApiRegistry.commands.associate { it.name to it.signature }
        for (sig in cppBindings) {
            val name = sig.substringBefore("(").trim()
            assertEquals("Signature mismatch for fpy.$name", regSigs[name], sig)
        }

        // 4. Verify VM reset, switchvm(0), watchdog, and 500-op sandbox guard exist in C++
        assertTrue("Missing py_switchvm(0)", jniSrc.contains("py_switchvm(0)"))
        assertTrue("Missing py_resetvm()", jniSrc.contains("py_resetvm()"))
        assertTrue("Missing py_watchdog_begin", jniSrc.contains("py_watchdog_begin("))
        assertTrue("Missing kMaxScriptOps = 500", jniSrc.contains("kMaxScriptOps = 500"))

        // 5. Verify FrameCraftPythonEngine handles every non-query command
        val engineSrc = resolveAppFile("src/main/java/com/example/engine/FrameCraftPythonEngine.kt").readText()
        val queryOnly = setOf("get_scene_summary", "list_characters", "list_animations")
        for (cmd in FpyApiRegistry.allCommandNames - queryOnly) {
            assertTrue("FrameCraftPythonEngine missing handler for '$cmd'", engineSrc.contains("\"$cmd\" ->"))
        }

        // 6. Verify trademark hygiene & zero blur in FpyApiRegistry, DirectorScriptDialog, SceneVfxStudioDialog, WorldAmbientLifeTab, BoneSocketPropDock & StudioProSlider
        val uiSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/DirectorScriptDialog.kt").readText()
        val vfxUiSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/SceneVfxStudioDialog.kt").readText()
        val lifeUiSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/WorldAmbientLifeTab.kt").readText()
        val socketUiSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/BoneSocketPropDock.kt").readText()
        val sliderUiSrc = resolveAppFile("src/main/java/com/example/ui/components/StudioProSlider.kt").readText()
        val wsSettingsSrc = resolveAppFile("src/main/java/com/example/ui/components/StudioWorkspaceSettingsDialog.kt").readText()
        val liveDockSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/LiveInspectorDockFrame.kt").readText()
        val railSrc = resolveAppFile("src/main/java/com/example/ui/screens/editor/LandscapeToolRail.kt").readText()
        val regSrc = resolveAppFile("src/main/java/com/example/engine/FpyApiRegistry.kt").readText()
        val forbiddenBrands = listOf("Gemini", "ChatGPT", "Blender", "Prisma3D", "Pixar", "Maya", "Mixamo")
        for (brand in forbiddenBrands) {
            assertFalse("Forbidden brand '$brand' in DirectorScriptDialog.kt", uiSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in SceneVfxStudioDialog.kt", vfxUiSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in WorldAmbientLifeTab.kt", lifeUiSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in BoneSocketPropDock.kt", socketUiSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in StudioProSlider.kt", sliderUiSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in StudioWorkspaceSettingsDialog.kt", wsSettingsSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in LiveInspectorDockFrame.kt", liveDockSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in LandscapeToolRail.kt", railSrc.contains(brand, ignoreCase = true))
            assertFalse("Forbidden brand '$brand' in FpyApiRegistry.kt", regSrc.contains(brand, ignoreCase = true))
        }
        assertFalse("Zero-blur violation in DirectorScriptDialog.kt", uiSrc.contains(".blur("))
        assertFalse("Zero-blur violation in SceneVfxStudioDialog.kt", vfxUiSrc.contains(".blur("))
        assertFalse("Zero-blur violation in WorldAmbientLifeTab.kt", lifeUiSrc.contains(".blur("))
        assertFalse("Zero-blur violation in BoneSocketPropDock.kt", socketUiSrc.contains(".blur("))
        assertFalse("Zero-blur violation in StudioProSlider.kt", sliderUiSrc.contains(".blur("))
        assertFalse("Zero-blur violation in StudioWorkspaceSettingsDialog.kt", wsSettingsSrc.contains(".blur("))
        assertFalse("Zero-blur violation in LiveInspectorDockFrame.kt", liveDockSrc.contains(".blur("))
        assertFalse("Zero-blur violation in LandscapeToolRail.kt", railSrc.contains(".blur("))
    }

    @Test
    fun verifyMarkdownFenceSanitizerAndLegacyJsonDetection() {
        val fenced = "Here is your script:\n```python\nimport fpy\nfpy.set_project(\"Demo\")\n```"
        assertEquals("import fpy\nfpy.set_project(\"Demo\")", NativePythonBridge.sanitizePythonInput(fenced))

        assertTrue(FrameCraftPythonEngine.looksLikeLegacyJson("""{"format":"fcscript","scenes":[]}"""))
        assertFalse(FrameCraftPythonEngine.looksLikeLegacyJson("import fpy\nfpy.add_scene('Intro')"))
    }

    @Test
    fun verifyPythonOpsCompileIntoFullEditable2DSceneWithBeatSplitAndLipSync() {
        val sampleChars = listOf(
            CharacterRigDefinition(id = "rig_aarav", name = "Aarav", category = CharacterCategory.DESI),
            CharacterRigDefinition(id = "rig_rohan", name = "Rohan", category = CharacterCategory.DESI)
        )
        NativePythonBridge.testExecutorOverride = { _, _, _ ->
            """
            {
              "ok": true,
              "engine": "PocketPy 2.2.0 (Test)",
              "opCount": 8,
              "budgetExceeded": false,
              "stdout": "Compiled 2D scene!",
              "error": "",
              "ops": [
                {"op":"set_project","args":{"name":"Monsoon Talk","ratio":"16:9","fps":24}},
                {"op":"add_scene","args":{"name":"Courtyard","duration":8.0,"bg_top":"#122038","bg_bottom":"#283D5C","bg_asset":""}},
                {"op":"set_world","args":{"biome":"VILLAGE_COURTYARD","time_of_day":17.2,"seed":99,"clouds":0.6,"god_rays":0.7,"wind":0.45,"foreground":true}},
                {"op":"set_world_anim","args":{"scroll":"SCROLL_LEFT","scroll_speed":0.42,"motion_speed":1.35,"timelapse":true,"end_hour":22.0,"drift_zoom":0.18}},
                {"op":"set_ambient_life","args":{"birds":6,"butterflies":7,"fish":4,"animals":true,"flag_wind":0.95}},
                {"op":"set_weather","args":{"style":"RAIN","intensity":0.75}},
                {"op":"add_character","args":{"name":"Aarav","x":0.30,"y":0.66,"scale":1.05,"orientation":"SIDE","preset":"WALK","expression":"HAPPY","start":0.0,"duration":0.0,"character_id":""}},
                {"op":"set_cloth_physics","args":{"target":"Aarav","enabled":true,"wind":0.85,"stiffness":0.40,"gravity":0.90,"flow":1.35}},
                {"op":"attach_prop","args":{"target":"Aarav","prop_type":"SWORD","socket":"RIGHT_HAND","scale":1.15,"offset_x":4.0,"offset_y":-2.0,"rotation":12.0,"behind":false,"start":0.0,"end":-1.0}},
                {"op":"attach_prop","args":{"target":"Aarav","prop_type":"CROWN","socket":"HEAD","scale":0.95,"offset_x":0.0,"offset_y":0.0,"rotation":0.0,"behind":false,"start":0.0,"end":4.0}},
                {"op":"walk_to","args":{"target":"Aarav","to_x":0.44,"to_y":0.66,"start":0.0,"duration":2.0,"orientation":"SIDE","preset":"WALK"}},
                {"op":"talk","args":{"target":"Aarav","text":"ନମସ୍କାର ସାଙ୍ଗ!","start":2.2,"duration":3.0,"expression":"TALKING","orientation":"FRONT","bubble_style":"SPEECH","camera_shot":"CLOSE_UP"}},
                {"op":"add_svg_asset","args":{"name":"Lantern","asset_type":"PROP","svg_xml":"<svg viewBox=\"0 0 64 64\"><circle cx=\"32\" cy=\"32\" r=\"20\" fill=\"#F59E0B\"/></svg>","x":0.75,"y":0.30,"scale":0.7,"start":0.0,"duration":0.0}},
                {"op":"add_camera_shot","args":{"start":0.0,"duration":2.5,"shot_type":"WIDE","focus_target":"","zoom":-1.0,"pan_x":0.0,"pan_y":0.0}}
              ]
            }
            """.trimIndent()
        }

        val res = FrameCraftPythonEngine.executeAndCompile(
            context = null,
            rawScript = "import fpy\nprint('test')",
            currentProject = ProjectDocument(),
            existingCharacters = sampleChars,
            existingMediaAssets = emptyList(),
            runMode = FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT
        )

        assertTrue("Compile should succeed: ${res.exceptionOrNull()}", res.isSuccess)
        val compiled = res.getOrThrow()
        assertEquals("Monsoon Talk", compiled.project.name)
        assertEquals(24, compiled.project.fps)
        assertEquals(1, compiled.project.scenes.size)

        val scene = compiled.project.activeScene
        assertTrue("set_world must enable worldConfig", scene.vfxConfig.worldConfig.isActive)
        assertEquals(World2DBiome.VILLAGE_COURTYARD, scene.vfxConfig.worldConfig.biome)
        assertEquals(17.2f, scene.vfxConfig.worldConfig.timeOfDayHours, 0.01f)
        assertEquals(99, scene.vfxConfig.worldConfig.seed)
        val wa = scene.vfxConfig.worldConfig.animation
        assertEquals(WorldScrollMode.SCROLL_LEFT, wa.scrollMode)
        assertEquals(0.42f, wa.scrollSpeed, 0.01f)
        assertEquals(1.35f, wa.motionSpeed, 0.01f)
        assertTrue("set_world_anim timelapse should be enabled", wa.timelapseEnabled)
        assertEquals(22.0f, wa.timelapseEndHour, 0.01f)
        assertEquals(0.18f, wa.driftZoomAmount, 0.01f)
        val life = scene.vfxConfig.worldConfig.ambientLife
        assertTrue("set_ambient_life should enable ambientLife", life.enabled)
        assertEquals(6, life.birdCount)
        assertEquals(7, life.butterflyCount)
        assertEquals(4, life.fishCount)
        assertTrue(life.grazingAnimalsEnabled)
        assertEquals(0.95f, life.flagWindStrength, 0.01f)
        assertEquals(WeatherParticleStyle.RAIN, scene.vfxConfig.weatherConfig.style)
        // Beat-split algorithm produces: Aarav (SIDE WALK beat) + Aarav (FRONT TALK beat) + Lantern SVG = 3 clips
        assertEquals(3, scene.clips.size)
        assertEquals(1, scene.dialogueOverlays.size)
        assertEquals("or", scene.dialogueOverlays.first().language)
        assertEquals(1, compiled.project.inlineSvgAssets.size)

        val aaravClips = scene.clips.filter { it.name == "Aarav" }.sortedBy { it.startFrame }
        assertEquals("Walk + Talk should cleanly chain 2 clips without overwriting SIDE walk", 2, aaravClips.size)

        val walkBeat = aaravClips[0]
        assertEquals("rig_aarav", walkBeat.characterId)
        assertEquals(CharacterOrientation.SIDE, walkBeat.orientation)
        assertEquals(AnimationPresetType.WALK, walkBeat.animationPresetType)
        assertTrue(walkBeat.clothPhysics.enabled)
        assertEquals(0.85f, walkBeat.clothPhysics.windStrength, 0.01f)
        assertEquals(0.40f, walkBeat.clothPhysics.stiffness, 0.01f)
        assertEquals(1.35f, walkBeat.clothPhysics.flowMultiplier, 0.01f)
        assertEquals(2, walkBeat.boneSocketProps.size)
        val swordAtt = walkBeat.boneSocketProps.first { it.socket == PropAttachmentPoint.RIGHT_HAND }
        assertEquals(CharacterPropType.SWORD, swordAtt.propType)
        assertEquals(1.15f, swordAtt.scale, 0.01f)
        assertEquals(4.0f, swordAtt.offsetX, 0.01f)
        val crownAtt = walkBeat.boneSocketProps.first { it.socket == PropAttachmentPoint.HEAD }
        assertEquals(CharacterPropType.CROWN, crownAtt.propType)
        assertEquals(96, crownAtt.endLocalFrame)
        assertTrue("walk_to should emit >= 2 keyframes", walkBeat.keyframes.size >= 2)
        assertEquals(53, walkBeat.endFrame) // trimmed cleanly at talk start (2.2s * 24fps = 53f)

        val talkBeat = aaravClips[1]
        assertEquals(53, talkBeat.startFrame)
        assertEquals(CharacterOrientation.FRONT, talkBeat.orientation)
        assertEquals(AnimationPresetType.TALKING, talkBeat.animationPresetType)
        assertEquals(CharacterSpeakingMode.AUTO_LIP_SYNC, talkBeat.speakingMode)
        assertEquals(0.44f, talkBeat.keyframes.first().x, 0.01f)

        val lipTracks = talkBeat.simultaneousTracks.filter { it.trackType == SimultaneousTrackType.LIP_SYNC }
        assertTrue("Multilingual Odia lip-sync must emit multiple syllable viseme tracks", lipTracks.size >= 8)
        assertEquals("Lip-sync must close mouth cleanly at end of dialogue", MouthShapeOverride.NEUTRAL, lipTracks.last().mouthOverride)
        assertTrue("Report should surface lipSyncBeatCount", compiled.report.lipSyncBeatCount == lipTracks.size)

        // Verify overlapping camera shots (WIDE 0..60 & talk CLOSE_UP 53..125) were normalized cleanly!
        assertEquals(2, scene.cameraBoxes.size)
        assertEquals("A", scene.cameraBoxes[0].label)
        assertEquals("B", scene.cameraBoxes[1].label)
        assertTrue(
            "Camera boxes must never overlap after resolveCameraBoxes",
            scene.cameraBoxes[0].endFrame <= scene.cameraBoxes[1].startFrame
        )
        assertEquals("Compiled 2D scene!", compiled.report.stdout)
    }

    @Test
    fun verifyMultilingualSyllableLipSyncAndCameraBoxNormalizer() {
        val odiaTracks = FrameCraftPythonEngine.buildSyllableLipSyncTracks("ନମସ୍କାର ସାଙ୍ଗ, କେମିତି ଅଛ?", 10, 72, 24)
        val hindiTracks = FrameCraftPythonEngine.buildSyllableLipSyncTracks("नमस्ते दोस्त, कैसे हो?", 0, 60, 24)
        val enTracks = FrameCraftPythonEngine.buildSyllableLipSyncTracks("Hello everyone! Welcome home.", 0, 72, 24)

        assertTrue(odiaTracks.size >= 10)
        assertTrue(hindiTracks.size >= 8)
        assertTrue(enTracks.size >= 10)
        assertTrue(enTracks.any { it.mouthOverride == MouthShapeOverride.TALK_AA || it.mouthOverride == MouthShapeOverride.TALK_EE })
        assertTrue(enTracks.any { it.mouthOverride == MouthShapeOverride.SHOCK_O })
        assertEquals(MouthShapeOverride.NEUTRAL, odiaTracks.last().mouthOverride)

        val overlapping = listOf(
            CameraBoxClip(label = "X", startFrame = 40, endFrame = 120),
            CameraBoxClip(label = "Y", startFrame = 0, endFrame = 60),
            CameraBoxClip(label = "Z", startFrame = 100, endFrame = 180)
        )
        val resolved = FrameCraftPythonEngine.resolveCameraBoxes(overlapping)
        assertEquals(3, resolved.size)
        assertEquals(0 to 40, resolved[0].startFrame to resolved[0].endFrame)
        assertEquals(40 to 100, resolved[1].startFrame to resolved[1].endFrame)
        assertEquals(100 to 180, resolved[2].startFrame to resolved[2].endFrame)
        assertEquals(listOf("A", "B", "C"), resolved.map { it.label })
    }

    @Test
    fun verifyDualAiPromptsContainLiveSceneContextAndTemplates() {
        val sampleChars = listOf(CharacterRigDefinition(id = "r1", name = "Hero", category = CharacterCategory.DESI))
        val proj = ProjectDocument(name = "Village Tale")
        val newPrompt = FpyApiRegistry.buildNewStoryAiPrompt(proj, sampleChars, emptyList(), "Two friends meet")
        val editPrompt = FpyApiRegistry.buildEditCurrentSceneAiPrompt(proj, sampleChars, emptyList(), "Add rain")

        assertTrue(newPrompt.contains("import fpy"))
        assertTrue(newPrompt.contains("Two friends meet"))
        assertTrue(editPrompt.contains("Village Tale"))
        assertTrue(editPrompt.contains("Add rain"))
        assertTrue(FpyApiRegistry.proTemplates.size >= 5)
        FpyApiRegistry.proTemplates.forEach { tpl ->
            assertTrue("Template ${tpl.id} must import fpy", tpl.code.contains("import fpy"))
        }
    }

    @Test
    fun verifyAllFullBodyAnimationsAutoSyncIntoPythonCatalogPromptsAndCompiler() {
        val allAnims = FullBodyAnimationCatalog.allAnimations
        assertEquals("Expected 200 full-body animations in SSOT catalog", 200, allAnims.size)

        // 1. Dynamic CSV passed into PocketPy MUST contain every single animation from FullBodyAnimationCatalog
        val csv = FpyApiRegistry.buildAnimationCatalogCsv()
        val csvLines = csv.lines().filter { it.isNotBlank() }
        assertEquals("Catalog CSV line count must auto-match FullBodyAnimationCatalog.allAnimations", allAnims.size, csvLines.size)
        val csvIds = csvLines.map { it.substringBefore("|") }.toSet()
        for (def in allAnims) {
            assertTrue("Missing animation '${def.id}' in buildAnimationCatalogCsv()", def.id in csvIds)
        }

        // 2. Dynamic AI prompts MUST auto-inject live catalog count & all animation IDs
        val sampleChars = listOf(CharacterRigDefinition(id = "r1", name = "Aarav", category = CharacterCategory.DESI))
        val proj = ProjectDocument(name = "Village Cricket")
        val newPrompt = FpyApiRegistry.buildNewStoryAiPrompt(proj, sampleChars, emptyList(), "Cricket match")
        val editPrompt = FpyApiRegistry.buildEditCurrentSceneAiPrompt(proj, sampleChars, emptyList(), "Make Aarav sit and talk")
        assertTrue(newPrompt.contains("FULL-BODY ANIMATIONS (${allAnims.size} auto-synced"))
        assertTrue(newPrompt.contains("fb_cricket_batting"))
        assertTrue(newPrompt.contains("fb_sitting_talking"))
        assertTrue(newPrompt.contains("fb_pulling_well_rope"))
        assertTrue(newPrompt.contains("list_animations(category='', query='')"))
        assertTrue(editPrompt.contains("fpy.list_animations()"))
        assertTrue(editPrompt.contains("fb_cricket_bowling"))

        // 3. Compiler auto-resolves full-body animations by ID, slug, AND display name in add_character, set_action, walk_to
        NativePythonBridge.testExecutorOverride = { _, _, _ ->
            """
            {
              "ok": true,
              "engine": "PocketPy 2.2.0 (Test)",
              "opCount": 4,
              "budgetExceeded": false,
              "stdout": "",
              "error": "",
              "ops": [
                {"op":"add_scene","args":{"name":"Match","duration":6.0,"bg_top":"#122038","bg_bottom":"#283D5C","bg_asset":""}},
                {"op":"add_character","args":{"name":"Aarav","x":0.25,"y":0.68,"scale":1.0,"orientation":"SIDE","preset":"fb_cricket_batting","expression":"NEUTRAL","start":0.0,"duration":0.0,"character_id":""}},
                {"op":"add_character","args":{"name":"Rohan","x":0.65,"y":0.68,"scale":1.0,"orientation":"FRONT","preset":"Sitting Talking","expression":"AUTO","start":0.0,"duration":0.0,"character_id":""}},
                {"op":"walk_to","args":{"target":"Aarav","to_x":0.55,"to_y":0.68,"start":2.0,"duration":2.0,"orientation":"SIDE","preset":"Old Man Walk"}},
                {"op":"set_action","args":{"target":"Rohan","preset":"Namaskar","expression":"AUTO","orientation":"FRONT","full_body_id":""}}
              ]
            }
            """.trimIndent()
        }

        val res = FrameCraftPythonEngine.executeAndCompile(
            context = null,
            rawScript = "import fpy\nprint(len(fpy.ANIMATIONS))",
            currentProject = proj,
            existingCharacters = sampleChars,
            existingMediaAssets = emptyList(),
            runMode = FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT
        )
        assertTrue("Full-body Python compile must succeed: ${res.exceptionOrNull()}", res.isSuccess)
        assertEquals(
            "NativePythonBridge.execute must automatically receive full catalog CSV",
            allAnims.size,
            NativePythonBridge.lastAnimationsCatalogCsvForTest.lines().filter { it.isNotBlank() }.size
        )

        val scene = res.getOrThrow().project.activeScene
        val aaravClips = scene.clips.filter { it.name == "Aarav" }.sortedBy { it.startFrame }
        assertEquals(2, aaravClips.size)
        assertEquals("fb_cricket_batting", aaravClips[0].fullBodyAnimationId)
        assertEquals(HandPoseType.PROP_GRIP, aaravClips[0].handPose)
        assertEquals("fb_old_man_walk", aaravClips[1].fullBodyAnimationId)
        assertEquals(AnimationPresetType.WALK, aaravClips[1].animationPresetType)

        val rohan = scene.clips.first { it.name == "Rohan" }
        assertEquals("fb_namaskar", rohan.fullBodyAnimationId)
        assertEquals(FacialExpression.HAPPY, rohan.facialExpression)
    }
}
