package com.example.engine

import com.example.model.*

/**
 * Single Source of Truth for the 4-way synchronized FrameCraft 2D Offline Python API (`fpy`).
 *
 * Strictly synchronized with:
 *  1) `app/src/main/cpp/pocketpy_jni.cpp` (PocketPy v2.1.6 MIT native bindings)
 *  2) `NativePythonBridge.kt` (JNI bridge + JSON op parser)
 *  3) `FrameCraftPythonEngine.kt` (2D scene/timeline compiler)
 *  4) `FpyApiRegistry.kt` (this registry, Pro templates, and Dual AI Prompt builders)
 */
object FpyApiRegistry {

    const val MAX_SANDBOX_OPS = 500
    const val WATCHDOG_TIMEOUT_MS = 3000L

    enum class CommandCategory(val displayName: String) {
        PROJECT_SCENE("Project & Scene"),
        CHARACTER_ACTING("Character & 2D Acting"),
        PROPS_TEXT_LAYERS("Props, SVG & Layers"),
        CAMERA_CINEMA("Camera & Transitions"),
        AUDIO_INSPECT("Audio & Scene Inspect")
    }

    data class FpyCommandSpec(
        val name: String,
        val signature: String,
        val category: CommandCategory,
        val summary: String
    )

    data class PythonScriptTemplate(
        val id: String,
        val title: String,
        val subtitle: String,
        val badge: String,
        val code: String
    )

    val commands: List<FpyCommandSpec> = listOf(
        // 1..5 Project & Scene
        FpyCommandSpec(
            "set_project",
            "set_project(name='Untitled 2D Film', ratio='16:9', fps=30)",
            CommandCategory.PROJECT_SCENE,
            "Configure project title, aspect ratio ('16:9','9:16','1:1','4:5','4:3'), and FPS."
        ),
        FpyCommandSpec(
            "add_scene",
            "add_scene(name='Scene 1', duration=6.0, bg_top='#1A2438', bg_bottom='#2F4162', bg_asset='')",
            CommandCategory.PROJECT_SCENE,
            "Create and activate a new 2D scene with duration in seconds and backdrop."
        ),
        FpyCommandSpec(
            "set_background",
            "set_background(top_hex='#1A2438', bottom_hex='#2F4162', asset_id='')",
            CommandCategory.PROJECT_SCENE,
            "Update active scene sky/backdrop hex color or media asset ID."
        ),
        FpyCommandSpec(
            "set_world",
            "set_world(biome='VILLAGE_COURTYARD', time_of_day=16.5, seed=42, clouds=0.55, god_rays=0.5, wind=0.5, foreground=True)",
            CommandCategory.PROJECT_SCENE,
            "Build a 6-layer 2.5D parallax procedural world ('VILLAGE_COURTYARD','FOREST_RIVER','MOUNTAIN_DAWN','CITY_NIGHT','TEMPLE_FESTIVAL','DESERT_DUNES','NONE') with 0-24h sky, clouds, god rays & foreground sway."
        ),
        FpyCommandSpec(
            "set_world_anim",
            "set_world_anim(scroll='NONE', scroll_speed=0.35, motion_speed=1.0, timelapse=False, end_hour=21.5, drift_zoom=0.0)",
            CommandCategory.PROJECT_SCENE,
            "Animate 2D world background: seamless parallax scroll ('NONE','SCROLL_LEFT','SCROLL_RIGHT'), living motion speed, Day->Night sky timelapse, and slow drift zoom."
        ),
        FpyCommandSpec(
            "set_weather",
            "set_weather(style='NONE', intensity=0.6)",
            CommandCategory.PROJECT_SCENE,
            "Enable weather particles ('RAIN','SNOW','FOG','FALLING_LEAVES','FIRE_SPARKS','SMOKE','DUST_MOTES','NONE')."
        ),
        FpyCommandSpec(
            "set_vfx",
            "set_vfx(style='NONE', color_grade='NONE', chroma_key='NONE')",
            CommandCategory.PROJECT_SCENE,
            "Set scene particle style, lighting mood ('GOLDEN_HOUR','MIDNIGHT_BLUE','NOIR_DRAMATIC','WARM_CINEMA'), or chroma key."
        ),

        // 6..16 Characters & 2D Acting
        FpyCommandSpec(
            "add_character",
            "add_character(name='Hero', x=0.5, y=0.65, scale=1.0, orientation='FRONT', preset='IDLE', expression='NEUTRAL', start=0.0, duration=0.0, character_id='')",
            CommandCategory.CHARACTER_ACTING,
            "Spawn a 2D character clip on stage (returns handle name)."
        ),
        FpyCommandSpec(
            "set_action",
            "set_action(target='', preset='IDLE', expression='AUTO', orientation='', full_body_id='')",
            CommandCategory.CHARACTER_ACTING,
            "Change character animation preset, expression, 5-view orientation, or full-body action ID."
        ),
        FpyCommandSpec(
            "talk",
            "talk(target='', text='', start=0.0, duration=2.5, expression='TALKING', orientation='', bubble_style='SPEECH', camera_shot='CLOSE_UP')",
            CommandCategory.CHARACTER_ACTING,
            "Animate syllable-synced lip-sync talking beat with Odia/Hindi/EN bubble/subtitle and speaker camera shot."
        ),
        FpyCommandSpec(
            "walk_to",
            "walk_to(target='', to_x=0.5, to_y=-1.0, start=0.0, duration=2.0, orientation='', preset='WALK')",
            CommandCategory.CHARACTER_ACTING,
            "Walk/run a character smoothly to target stage coordinates with auto-facing and beat chaining."
        ),
        FpyCommandSpec(
            "set_orientation",
            "set_orientation(target='', orientation='FRONT', flip_x=False)",
            CommandCategory.CHARACTER_ACTING,
            "Set 5-view turnaround angle ('FRONT','THREE_QUARTER_FRONT','SIDE','THREE_QUARTER_BACK','BACK') & horizontal flip."
        ),
        FpyCommandSpec(
            "set_expression",
            "set_expression(target='', expression='NEUTRAL', mouth='', eye='', brow='')",
            CommandCategory.CHARACTER_ACTING,
            "Set facial expression and optional mouth/eye/eyebrow shape overrides."
        ),
        FpyCommandSpec(
            "set_hand_pose",
            "set_hand_pose(target='', left='OPEN', right='OPEN')",
            CommandCategory.CHARACTER_ACTING,
            "Set hand gesture pose ('OPEN','FIST','POINT','PEACE','THUMBS_UP','PROP_GRIP')."
        ),
        FpyCommandSpec(
            "pose_ik",
            "pose_ik(target='', head=0.0, torso=0.0, l_arm=0.0, l_forearm=0.0, r_arm=0.0, r_forearm=0.0, l_leg=0.0, r_leg=0.0)",
            CommandCategory.CHARACTER_ACTING,
            "Apply fine-tuned IK bone angle offsets (degrees) to character pose."
        ),
        FpyCommandSpec(
            "move",
            "move(target='', x=0.5, y=0.65, scale=-1.0, rotation=0.0, opacity=-1.0)",
            CommandCategory.CHARACTER_ACTING,
            "Set base normalized position (0..1), uniform scale, rotation deg, and opacity."
        ),
        FpyCommandSpec(
            "add_keyframe",
            "add_keyframe(target='', t=0.0, x=-1.0, y=-1.0, scale=-1.0, rotation=0.0, opacity=-1.0, easing='EASE_IN_OUT')",
            CommandCategory.CHARACTER_ACTING,
            "Add a transform keyframe at time t (seconds) with easing curve."
        ),
        FpyCommandSpec(
            "set_motion_path",
            "set_motion_path(target='', points_csv='', auto_orient=False)",
            CommandCategory.CHARACTER_ACTING,
            "Attach a curved Bezier motion path using semicolon-separated points 'x1,y1;x2,y2;x3,y3'."
        ),

        // 17..23 Props, SVG & Layers
        FpyCommandSpec(
            "add_prop",
            "add_prop(name='Prop', prop_type='TREE', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0, sway=False)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Add a standalone stage prop ('LANTERN','UMBRELLA','SWORD','MICROPHONE','BOOK','FLOWER', etc.)."
        ),
        FpyCommandSpec(
            "attach_prop",
            "attach_prop(target='', prop_type='SWORD', socket='RIGHT_HAND', scale=1.0, offset_x=0.0, offset_y=0.0, rotation=0.0, behind=False, start=0.0, end=-1.0)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Attach a prop directly to a character bone socket ('RIGHT_HAND','LEFT_HAND','HEAD','FACE','BACK','WAIST') with offset, rotation, Z-order, and attach/detach window."
        ),
        FpyCommandSpec(
            "set_cloth_physics",
            "set_cloth_physics(target='', enabled=True, wind=0.5, stiffness=0.5, gravity=0.8, flow=1.0)",
            CommandCategory.CHARACTER_ACTING,
            "Configure 2D Verlet cloth & hair secondary physics (flowing hair, scarf/gamcha, cape, kurta hem) on a character clip."
        ),
        FpyCommandSpec(
            "set_ambient_life",
            "set_ambient_life(birds=4, butterflies=5, fish=3, animals=True, flag_wind=0.6)",
            CommandCategory.PROJECT_SCENE,
            "Configure 2D World living ecosystem: flapping sky birds (0..8), meadow butterflies (0..10), river/pond fish (0..6), grazing deer/cows, and Verlet flag wind."
        ),
        FpyCommandSpec(
            "add_svg_asset",
            "add_svg_asset(name='SvgProp', asset_type='PROP', svg_xml='', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Spawn a custom inline SVG asset ('PROP','TREE','ANIMAL','BG','CHARACTER') directly onto stage."
        ),
        FpyCommandSpec(
            "add_text",
            "add_text(text='', x=0.5, y=0.86, start=0.0, duration=2.5, style='SUBTITLE', color='#FFFFFF', font_size=1.0)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Add title, comic speech bubble, or subtitle clip (supports Odia/Hindi/English)."
        ),
        FpyCommandSpec(
            "add_shape",
            "add_shape(name='Shape', kind='CIRCLE', x=0.5, y=0.5, scale=1.0, color='#38BDF8', start=0.0, duration=0.0)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Add vector shape clip ('CIRCLE','RECTANGLE','STAR','SPEECH_BUBBLE','ARROW')."
        ),
        FpyCommandSpec(
            "set_layer_order",
            "set_layer_order(target='', z_index=0, visible=True, blend_mode='NORMAL')",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Control clip layer depth order, visibility, and blend mode ('NORMAL','MULTIPLY','SCREEN','ADD','OVERLAY')."
        ),
        FpyCommandSpec(
            "duplicate_clip",
            "duplicate_clip(target='', new_name='Copy', offset_x=0.1, offset_y=0.0)",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Duplicate an existing clip with an optional normalized XY offset."
        ),
        FpyCommandSpec(
            "delete_clip",
            "delete_clip(target='')",
            CommandCategory.PROPS_TEXT_LAYERS,
            "Remove a named clip from the active scene."
        ),

        // 24..28 Camera & Transitions
        FpyCommandSpec(
            "set_camera",
            "set_camera(x=0.5, y=0.5, zoom=1.0, rotation=0.0)",
            CommandCategory.CAMERA_CINEMA,
            "Set starting frame-0 camera framing (center x/y, zoom, roll degrees)."
        ),
        FpyCommandSpec(
            "add_camera_key",
            "add_camera_key(t=0.0, x=0.5, y=0.5, zoom=1.0, rotation=0.0, easing='EASE_IN_OUT')",
            CommandCategory.CAMERA_CINEMA,
            "Add a camera keyframe at time t (seconds) with easing."
        ),
        FpyCommandSpec(
            "add_camera_shot",
            "add_camera_shot(start=0.0, duration=2.5, shot_type='MEDIUM', focus_target='', zoom=-1.0, pan_x=0.0, pan_y=0.0)",
            CommandCategory.CAMERA_CINEMA,
            "Add a Director Camera Box cut ('WIDE','MEDIUM','CLOSE_UP','EXTREME_CLOSE_UP','OVER_THE_SHOULDER','DUTCH_TILT')."
        ),
        FpyCommandSpec(
            "set_camera_preset",
            "set_camera_preset(preset='STATIC')",
            CommandCategory.CAMERA_CINEMA,
            "Apply quick camera movement preset ('STATIC','ZOOM_IN','ZOOM_OUT','PAN_LEFT','PAN_RIGHT','SHAKE')."
        ),
        FpyCommandSpec(
            "set_transition",
            "set_transition(style='CROSSFADE', duration=0.5)",
            CommandCategory.CAMERA_CINEMA,
            "Set scene transition style ('FADE','SLIDE_LEFT','SLIDE_UP','ZOOM_POP','NONE')."
        ),

        // 29..32 Audio & Live Inspection
        FpyCommandSpec(
            "add_audio",
            "add_audio(name='Audio', asset_id='', role='BGM', start=0.0, duration=0.0, volume=0.8)",
            CommandCategory.AUDIO_INSPECT,
            "Add BGM, Dialogue, or SFX audio track clip by local media asset ID or name."
        ),
        FpyCommandSpec(
            "set_audio_ducking",
            "set_audio_ducking(enabled=True, bgm_duck_volume=0.25)",
            CommandCategory.AUDIO_INSPECT,
            "Enable or tune automatic BGM ducking during dialogue."
        ),
        FpyCommandSpec(
            "get_scene_summary",
            "get_scene_summary()",
            CommandCategory.AUDIO_INSPECT,
            "Returns a live text summary of current scenes, characters, clips, and camera state."
        ),
        FpyCommandSpec(
            "list_characters",
            "list_characters()",
            CommandCategory.AUDIO_INSPECT,
            "Returns comma-separated character rig names available in this studio."
        )
    )

    val allCommandNames: Set<String> = commands.map { it.name }.toSet()

    val proTemplates: List<PythonScriptTemplate> = listOf(
        PythonScriptTemplate(
            id = "tpl_village_talk",
            title = "Village Dialogue",
            subtitle = "2 friends talking with close-up reaction cuts",
            badge = "Talk + Cam",
            code = """
import fpy

fpy.set_project("Evening Village Talk", ratio="16:9", fps=24)
fpy.add_scene("Village Courtyard", duration=8.0, bg_top="#1B2A4A", bg_bottom="#C97C4B")
fpy.set_world(biome="VILLAGE_COURTYARD", time_of_day=17.1, seed=42, clouds=0.55, god_rays=0.65, wind=0.5, foreground=True)
fpy.set_vfx(style="FIREFLIES", color_grade="GOLDEN_HOUR")

# Spawn two 2D characters facing each other in 3/4 view
a = fpy.add_character("Aarav", x=0.32, y=0.66, scale=1.05, orientation="THREE_QUARTER_FRONT", preset="IDLE", expression="HAPPY")
b = fpy.add_character("Rohan", x=0.68, y=0.66, scale=1.05, orientation="THREE_QUARTER_FRONT", preset="IDLE", expression="NEUTRAL")
fpy.set_orientation(b, orientation="THREE_QUARTER_FRONT", flip_x=True)

# Establishing shot -> speaker close-ups with animated lip-sync
fpy.add_camera_shot(start=0.0, duration=1.5, shot_type="WIDE")
fpy.talk(a, "ନମସ୍କାର ସାଙ୍ଗ! ଆଜି ସନ୍ଧ୍ୟା ପାଗ ବହୁତ ସୁନ୍ଦର ଅଛି।", start=1.5, duration=3.0, expression="TALKING", bubble_style="SPEECH", camera_shot="CLOSE_UP")
fpy.talk(b, "ହଁ ଭାଇ, ଚାଲ ମେଳା ବୁଲି ଯିବା!", start=4.7, duration=2.8, expression="HAPPY", bubble_style="SPEECH", camera_shot="CLOSE_UP")
print("Village Dialogue ready!")
""".trimIndent()
        ),
        PythonScriptTemplate(
            id = "tpl_walk_and_talk",
            title = "Walk & Greet",
            subtitle = "Side walk-in, turn front & animated speech",
            badge = "5-View",
            code = """
import fpy

fpy.set_project("Walk and Greet", ratio="16:9", fps=24)
fpy.add_scene("Morning Riverbank", duration=7.5, bg_top="#2D5A88", bg_bottom="#9AD1D4")
fpy.set_world(biome="FOREST_RIVER", time_of_day=9.2, seed=19, clouds=0.6, god_rays=0.55, wind=0.45, foreground=True)
fpy.set_world_anim(scroll="SCROLL_LEFT", scroll_speed=0.22, motion_speed=1.15)
fpy.set_weather(style="DUST_MOTES", intensity=0.4)

hero = fpy.add_character("Hero", x=0.14, y=0.68, scale=1.0, orientation="SIDE", preset="WALK", expression="HAPPY")
fpy.walk_to(hero, to_x=0.50, to_y=0.68, start=0.0, duration=2.6, orientation="SIDE", preset="WALK")

# Turn to face viewer & talk with smooth lip-sync
fpy.add_camera_key(t=0.0, x=0.35, y=0.52, zoom=1.05)
fpy.add_camera_key(t=2.8, x=0.50, y=0.48, zoom=1.42, easing="EASE_IN_OUT")
fpy.talk(hero, "Hello everyone! Welcome to our 2D Python Animation Studio!", start=2.8, duration=3.8, expression="TALKING", orientation="FRONT", bubble_style="SUBTITLE", camera_shot="MEDIUM")
print("Walk & Greet compiled!")
""".trimIndent()
        ),
        PythonScriptTemplate(
            id = "tpl_monsoon_drama",
            title = "Monsoon Drama",
            subtitle = "Rain storm, angry/sad dialogue & dramatic tilt",
            badge = "Weather VFX",
            code = """
import fpy

fpy.set_project("Monsoon Confrontation", ratio="16:9", fps=24)
fpy.add_scene("Stormy Street", duration=8.0, bg_top="#0F172A", bg_bottom="#334155")
fpy.set_world(biome="CITY_NIGHT", time_of_day=21.8, seed=77, clouds=0.75, god_rays=0.25, wind=0.7, foreground=True)
fpy.set_weather(style="RAIN", intensity=0.82)
fpy.set_vfx(style="NONE", color_grade="MIDNIGHT_BLUE")

p1 = fpy.add_character("Vikram", x=0.30, y=0.66, scale=1.08, orientation="THREE_QUARTER_FRONT", preset="IDLE", expression="ANGRY")
p2 = fpy.add_character("Kiran", x=0.70, y=0.66, scale=1.08, orientation="THREE_QUARTER_FRONT", preset="IDLE", expression="SAD")
fpy.set_orientation(p2, orientation="THREE_QUARTER_FRONT", flip_x=True)

fpy.talk(p1, "Why did you hide the truth from us?!", start=0.6, duration=3.0, expression="ANGRY", bubble_style="SHOUT", camera_shot="DUTCH_TILT")
fpy.talk(p2, "I had no other choice... please listen.", start=3.9, duration=3.4, expression="SAD", bubble_style="SPEECH", camera_shot="EXTREME_CLOSE_UP")
""".trimIndent()
        ),
        PythonScriptTemplate(
            id = "tpl_festival_loop",
            title = "Festival Crowd Loop",
            subtitle = "Python for-loop spawning staggered cheering crowd",
            badge = "Python Loop",
            code = """
import fpy
import math

fpy.set_project("Festival Celebration", ratio="16:9", fps=24)
fpy.add_scene("Town Square", duration=7.0, bg_top="#2B1055", bg_bottom="#7597DE")
fpy.set_vfx(style="CONFETTI", color_grade="WARM_CINEMA")

# Real Python loop with math for natural crowd spacing & rhythm!
presets = ["DANCING", "WAVING", "JUMPING", "DANCING", "WAVING"]
for i in range(5):
    cx = 0.16 + i * 0.17
    cy = 0.64 + 0.04 * math.sin(i * 1.3)
    sc = 0.88 + 0.08 * (i % 2)
    name = "Dancer_" + str(i + 1)
    fpy.add_character(name, x=cx, y=cy, scale=sc, orientation="FRONT", preset=presets[i], expression="HAPPY")
    fpy.add_keyframe(name, t=0.0, x=cx, y=cy, scale=sc)
    fpy.add_keyframe(name, t=3.5, x=cx, y=cy - 0.03, scale=sc * 1.04, easing="EASE_IN_OUT")
    fpy.add_keyframe(name, t=7.0, x=cx, y=cy, scale=sc, easing="EASE_IN_OUT")

fpy.add_text("Happy Festival!", x=0.5, y=0.16, start=0.4, duration=5.8, style="NONE", color="#FDE047", font_size=1.35)
fpy.set_camera_preset("ZOOM_IN")
print("Spawned 5 dancers via Python loop!")
""".trimIndent()
        ),
        PythonScriptTemplate(
            id = "tpl_svg_lantern_path",
            title = "SVG Lantern Path",
            subtitle = "Inline SVG prop floating along curved Bezier path",
            badge = "Inline SVG",
            code = """
import fpy

fpy.set_project("Night Lantern", ratio="16:9", fps=24)
fpy.add_scene("Moonlit Sky", duration=7.0, bg_top="#0B1120", bg_bottom="#1E3A5F")
fpy.set_vfx(style="FIREFLIES", color_grade="MIDNIGHT_BLUE")

lantern_svg = '<svg viewBox="0 0 120 160" xmlns="http://www.w3.org/2000/svg"><ellipse cx="60" cy="78" rx="34" ry="48" fill="#F59E0B" stroke="#78350F" stroke-width="4"/><ellipse cx="60" cy="78" rx="18" ry="38" fill="#FDE68A" opacity="0.85"/><rect x="44" y="22" width="32" height="10" rx="4" fill="#92400E"/><rect x="46" y="124" width="28" height="10" rx="4" fill="#92400E"/></svg>'

lantern = fpy.add_svg_asset("SkyLantern", "PROP", lantern_svg, x=0.18, y=0.72, scale=0.65)
fpy.set_motion_path(lantern, "0.18,0.72;0.42,0.34;0.74,0.48;0.86,0.18", auto_orient=False)
fpy.add_keyframe(lantern, t=0.0, x=0.18, y=0.72, scale=0.62)
fpy.add_keyframe(lantern, t=6.8, x=0.86, y=0.18, scale=0.42, easing="EASE_IN_OUT")

hero = fpy.add_character("Stargazer", x=0.35, y=0.70, scale=1.0, orientation="THREE_QUARTER_FRONT", preset="WAVING", expression="HAPPY")
fpy.talk(hero, "Look at that glowing lantern!", start=1.2, duration=3.2, expression="HAPPY", bubble_style="SUBTITLE", camera_shot="MEDIUM")
""".trimIndent()
        )
    )

    /**
     * Generates a compact, live human- & AI-readable snapshot of the current 2D project
     * for both `fpy.get_scene_summary()` inside PocketPy AND the "Edit Current Scene AI Prompt".
     */
    fun buildLiveSceneSummary(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("PROJECT: \"${project.name}\" | Ratio=${project.aspectRatioPreset.label} (${project.width}x${project.height}) | FPS=${project.fps} | Scenes=${project.scenes.size}")
        val scene = project.activeScene
        val durSec = scene.durationFrames.toFloat() / project.fps.coerceAtLeast(1)
        sb.appendLine("ACTIVE_SCENE[${project.activeSceneIndex}]: \"${scene.name}\" | duration=${"%.2f".format(durSec)}s (${scene.durationFrames}f) | bg=${scene.backgroundColorHex} | chroma=${scene.chromaKeyMode.name}")
        if (scene.vfxConfig.worldConfig.isActive) {
            val wc = scene.vfxConfig.worldConfig
            val wa = wc.animation
            sb.appendLine(
                "WORLD_2D: biome=${wc.biome.name}, time=${"%.1f".format(wc.timeOfDayHours)}h, seed=${wc.seed}, " +
                    "scroll=${wa.scrollMode.name}(${"%.2f".format(wa.scrollSpeed)}), motion=${"%.1f".format(wa.motionSpeed)}x, " +
                    "timelapse=${wa.timelapseEnabled}->${"%.1f".format(wa.timelapseEndHour)}h, drift_zoom=${"%.2f".format(wa.driftZoomAmount)}"
            )
        }
        if (scene.vfxConfig.hasActiveVfx) {
            sb.appendLine("VFX: particles=${scene.vfxConfig.particleType.name}, mood=${scene.vfxConfig.lightingMood.name}, weather=${scene.vfxConfig.weatherConfig.style.name}")
        }
        sb.appendLine("AVAILABLE_RIGS (${characters.size}): " + characters.take(24).joinToString(", ") { "${it.name}[id=${it.id}]" })
        if (mediaAssets.isNotEmpty()) {
            sb.appendLine("LOCAL_MEDIA (${mediaAssets.size}): " + mediaAssets.take(16).joinToString(", ") { "${it.name}(${it.type.name},id=${it.id})" })
        }
        sb.appendLine("CLIPS (${scene.clips.size}):")
        scene.clips.forEach { clip ->
            val kf = clip.keyframes.firstOrNull()
            val startS = clip.startFrame.toFloat() / project.fps.coerceAtLeast(1)
            val durS = clip.durationFrames.toFloat() / project.fps.coerceAtLeast(1)
            val activeSockets = PropSocketAssetCache.resolveEditableProps(clip)
                .filter { it.isActiveProp }
                .joinToString(",") { "${it.socket.name}=${it.propType.name}" }
            val socketSuffix = if (activeSockets.isNotBlank()) ", props=[$activeSockets]" else ""
            sb.appendLine(
                "  - \"${clip.name}\" [t=${"%.1f".format(startS)}s..${"%.1f".format(startS + durS)}s, " +
                    "pos=(${"%.2f".format(kf?.x ?: 0.5f)},${"%.2f".format(kf?.y ?: 0.65f)}), " +
                    "scale=${"%.2f".format(kf?.scaleX ?: 1f)}, orient=${clip.orientation.name}, " +
                    "preset=${clip.animationPresetType.name}, expr=${clip.facialExpression.name}, kfs=${clip.keyframes.size}$socketSuffix]"
            )
        }
        if (scene.cameraBoxes.isNotEmpty() || scene.cameraKeyframes.isNotEmpty()) {
            sb.appendLine("CAMERA: boxes=${scene.cameraBoxes.size}, keyframes=${scene.cameraKeyframes.size}")
        }
        return sb.toString().trim()
    }

    fun buildCharacterCsv(characters: List<CharacterRigDefinition>): String =
        characters.joinToString(",") { it.name }

    private fun buildCompactApiReference(): String = buildString {
        appendLine("AVAILABLE `fpy` COMMANDS (PocketPy v2.1.6 Offline Python 3 Sandbox, max $MAX_SANDBOX_OPS ops):")
        CommandCategory.entries.forEach { cat ->
            appendLine("# ${cat.displayName}")
            commands.filter { it.category == cat }.forEach { spec ->
                appendLine("- fpy.${spec.signature}  # ${spec.summary}")
            }
        }
        appendLine()
        appendLine("VALID ENUMS:")
        appendLine("- orientation: FRONT, THREE_QUARTER_FRONT, SIDE, THREE_QUARTER_BACK, BACK")
        appendLine("- preset: IDLE, IDLE_HAPPY, WALK, JOGGING, RUNNING, SITTING, STANDING, TALKING, WAVING, JUMPING, DANCING, FIGHTING, FLYING, CRYING, CELEBRATING, FALLING, SLEEPING")
        appendLine("- expression: AUTO, NEUTRAL, HAPPY, ANGRY, SAD, SHOCKED, LAUGHING, TALKING, SLEEPING")
        appendLine("- camera_shot: WIDE, MEDIUM, CLOSE_UP, EXTREME_CLOSE_UP, OVER_THE_SHOULDER, SLOW_PUSH_IN, WHIP_PAN, DUTCH_TILT, CAMERA_SHAKE")
        appendLine("- world biome: NONE, VILLAGE_COURTYARD, FOREST_RIVER, MOUNTAIN_DAWN, CITY_NIGHT, TEMPLE_FESTIVAL, DESERT_DUNES")
        appendLine("- world scroll: NONE, SCROLL_LEFT, SCROLL_RIGHT")
        appendLine("- weather: NONE, RAIN, FOG, FALLING_LEAVES, FIRE_SPARKS, SMOKE, DUST_MOTES, SNOW")
        appendLine("- vfx style: NONE, RAIN, SNOW, FIREFLIES, PETALS, SPARKLES, CONFETTI, EMBERS")
        appendLine("- color_grade: NONE, GOLDEN_HOUR, MIDNIGHT_BLUE, NOIR_DRAMATIC, NEON_CYBER, WARM_CINEMA")
        appendLine("- prop_type: NONE, SWORD, SHIELD, CROWN, SUNGLASSES, BACKPACK, GUITAR, WINGS, LANTERN, UMBRELLA, MICROPHONE, MAGIC_WAND, BOOK, FLOWER, COFFEE_MUG, SMARTPHONE")
        appendLine("- socket: RIGHT_HAND, LEFT_HAND, HEAD, FACE, BACK, WAIST")
        appendLine("- bubble_style: SPEECH, THOUGHT, SHOUT, SUBTITLE, NONE")
        appendLine("- easing: LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, BOUNCE")
    }

    /**
     * Trademark-free AI Prompt Builder for generating a BRAND-NEW 2D animated story in Python (`fpy`).
     */
    fun buildNewStoryAiPrompt(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        storyInstructions: String
    ): String {
        val storyBlock = storyInstructions.trim().ifBlank {
            "Create a lively 8-second 2D animated short story with 2 expressive characters, natural dialogue, smooth camera cuts, and atmospheric lighting."
        }
        return buildString {
            appendLine("You are a 2D Animation Director writing an offline Python 3 script for a native 2D Animation Studio.")
            appendLine("Output ONLY a clean, runnable Python script starting with `import fpy` inside a single ```python code block (no extra prose).")
            appendLine()
            appendLine("RULES:")
            appendLine("1. Use ONLY `import fpy` and standard `math` / `random` (no external libraries or file I/O).")
            appendLine("2. Normalized stage coordinates: x=0.0 (left) to 1.0 (right), y=0.0 (top) to 1.0 (bottom). Ground level for characters is around y=0.65..0.72.")
            appendLine("3. Use Python loops, variables, and `fpy.talk(...)` / `fpy.walk_to(...)` / `fpy.add_camera_shot(...)` cleanly. Stay under $MAX_SANDBOX_OPS fpy calls.")
            appendLine("4. Preserve Unicode Odia/Hindi/English dialogue text accurately inside `fpy.talk(...)` or `fpy.add_text(...)`.")
            appendLine("5. Match character names to available rigs when possible:")
            appendLine("   Available Rigs: ${characters.take(18).joinToString(", ") { it.name }.ifBlank { "Hero, Friend" }}")
            if (mediaAssets.isNotEmpty()) {
                appendLine("   Local Media Assets: ${mediaAssets.take(12).joinToString(", ") { "${it.name}[id=${it.id}]" }}")
            }
            appendLine()
            append(buildCompactApiReference())
            appendLine()
            appendLine("STORY BRIEF:")
            appendLine(storyBlock)
        }
    }

    /**
     * Trademark-free AI Prompt Builder for EDITING / ENHANCING the CURRENT active 2D scene in Python (`fpy`).
     */
    fun buildEditCurrentSceneAiPrompt(
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        editInstructions: String
    ): String {
        val request = editInstructions.trim().ifBlank {
            "Enhance the current scene with smoother character acting, expressive talking dialogue, dynamic camera close-ups, and subtle atmosphere."
        }
        return buildString {
            appendLine("You are a 2D Animation Director editing an EXISTING scene in an offline 2D Animation Studio via Python (`fpy`).")
            appendLine("Output ONLY a runnable Python script starting with `import fpy` inside a single ```python code block.")
            appendLine()
            appendLine("CURRENT LIVE SCENE STATE:")
            appendLine(buildLiveSceneSummary(project, characters, mediaAssets))
            appendLine()
            appendLine("EDITING RULES:")
            appendLine("1. Refer to existing clips by their EXACT name (e.g. `fpy.talk(\"Aarav\", ...)`, `fpy.walk_to(\"Hero\", ...)`, `fpy.add_keyframe(...)`, `fpy.set_weather(...)`).")
            appendLine("2. Do NOT call `fpy.add_scene(...)` unless the user explicitly asks to add a brand-new scene; modify the current active scene directly.")
            appendLine("3. You may inspect `fpy.get_scene_summary()` or `fpy.list_characters()` inside the script if needed.")
            appendLine("4. Stay strictly under $MAX_SANDBOX_OPS fpy calls and use ONLY `fpy` and `math`/`random`.")
            appendLine()
            append(buildCompactApiReference())
            appendLine()
            appendLine("REQUESTED EDITS:")
            appendLine(request)
        }
    }

    /**
     * 1-Tap AI Error Fix Prompt whenever PocketPy reports a syntax/runtime traceback.
     */
    fun buildFixErrorAiPrompt(script: String, errorMsg: String): String = buildString {
        appendLine("Fix the following Python (`fpy`) 2D animation script so it runs cleanly in PocketPy v2.1.6.")
        appendLine("Return ONLY the corrected Python script inside a single ```python code block.")
        appendLine()
        appendLine("ERROR TRACEBACK:")
        appendLine(errorMsg)
        appendLine()
        append(buildCompactApiReference())
        appendLine()
        appendLine("BROKEN SCRIPT:")
        appendLine("```python")
        appendLine(script.trim())
        appendLine("```")
    }
}
