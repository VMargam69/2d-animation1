package com.example.engine

import com.example.model.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Filter categories displayed in the Full-Body Animation Library screen.
 */
enum class FullBodyAnimCategory(val displayName: String) {
    ALL("All"),
    IDLE_WALK("Idle/Walk"),
    TALKING("Talking"),
    VILLAGE_DESI("Village/Desi"),
    ACTION("Action"),
    SITTING("Sitting"),
    EMOTION("Emotions")
}

/**
 * Silhouette framing / posture archetype used both by the live 24fps white-silhouette preview cards
 * and orientation-aware floor-shadow / body-tilt alignment on the main stage.
 */
enum class FullBodySilhouetteStyle {
    FULL_BODY,
    FACE_CLOSEUP,
    SEATED_CHAIR,
    SEATED_FLOOR,
    RECLINING_BACK,
    CROUCHING_STEALTH
}

/**
 * Declarative definition of one offline full-body animation preset in [FullBodyAnimationCatalog].
 */
data class FullBodyAnimationDef(
    val id: String,
    val name: String,
    val category: FullBodyAnimCategory,
    val defaultDurationFrames: Int = 40,
    val fallbackPreset: AnimationPresetType = AnimationPresetType.IDLE,
    val defaultExpression: FacialExpression = FacialExpression.AUTO,
    val defaultMouth: MouthShapeOverride = MouthShapeOverride.AUTO,
    val defaultEye: EyeShapeOverride = EyeShapeOverride.AUTO,
    val defaultEyebrow: EyebrowShapeOverride = EyebrowShapeOverride.AUTO,
    val defaultHandPose: HandPoseType = HandPoseType.OPEN,
    val silhouetteStyle: FullBodySilhouetteStyle = FullBodySilhouetteStyle.FULL_BODY,
    val propHint: String? = null,
    val supportedOrientations: List<CharacterOrientation> = CharacterOrientation.entries,
    val tags: String = ""
)

/**
 * Orientation-adapted, finite-clamped skeletal evaluation of a [FullBodyAnimationDef] at normalized phase `0f..1f`.
 * Follows Android Canvas anatomical rotation convention:
 * - Left arm: `+arm` swings outward-left/up; `-forearm` folds elbow inward across chest/face.
 * - Right arm: `-arm` swings outward-right/up; `+forearm` folds elbow inward across chest/face.
 * - Legs: `-leg` lifts thigh forward; `+knee` bends shin downward/back.
 */
data class FullBodyMotionSample(
    val bodyBobY: Float = 0f,
    val bodyTiltDeg: Float = 0f,
    val squashX: Float = 1f,
    val squashY: Float = 1f,
    val headNodDeg: Float = 0f,
    val leftArmDeg: Float = 10f,
    val rightArmDeg: Float = -10f,
    val leftForearmDeg: Float = 0f,
    val rightForearmDeg: Float = 0f,
    val leftLegDeg: Float = 4f,
    val rightLegDeg: Float = -4f,
    val leftKneeDeg: Float = 0f,
    val rightKneeDeg: Float = 0f,
    val mouthOpen: Float = 0f,
    val happySmile: Boolean = false,
    val blinkClosed: Boolean = false,
    val wingFlapDeg: Float = 0f,
    val wheelSpinDeg: Float = 0f,
    val facialExpression: FacialExpression = FacialExpression.AUTO,
    val mouthOverride: MouthShapeOverride = MouthShapeOverride.AUTO,
    val eyeOverride: EyeShapeOverride = EyeShapeOverride.AUTO,
    val eyebrowOverride: EyebrowShapeOverride = EyebrowShapeOverride.AUTO,
    val handPose: HandPoseType = HandPoseType.OPEN,
    val silhouetteStyle: FullBodySilhouetteStyle = FullBodySilhouetteStyle.FULL_BODY,
    val propHint: String? = null,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f
)

/**
 * 100% Offline, 5-Orientation, 155+ Full-Body Skeletal Animation Catalog & Motion Evaluator.
 *
 * Powers:
 * 1. The 5-Orientation Animation Library live-animated white silhouette grid (zero external GIFs).
 * 2. Live 30fps preview & MP4/GIF/PNG export via [ProceduralRigRenderer] & [SpriteAtlasRigRenderer].
 * 3. Automatic `.fcblueprint.json` registration via [StudioCapabilityRegistry].
 * 4. `.fcscript.json` Director Script resolution by ID or display name via [resolveByIdOrName].
 */
object FullBodyAnimationCatalog {

    val allAnimations: List<FullBodyAnimationDef> = listOf(
        // ════════════════════════════════════════════════════════════════════════
        // 1. CORE LOCOMOTION & POSES (32)
        // ════════════════════════════════════════════════════════════════════════
        FullBodyAnimationDef("fb_idle", "Idle", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, tags = "stand breathe default rest"),
        FullBodyAnimationDef("fb_idle_happy", "Idle Happy", FullBodyAnimCategory.IDLE_WALK, 44, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "smile cheerful khush"),
        FullBodyAnimationDef("fb_idle_angry", "Idle Angry", FullBodyAnimCategory.EMOTION, 44, AnimationPresetType.IDLE, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEye = EyeShapeOverride.SQUINT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "gussa mad furious"),
        FullBodyAnimationDef("fb_idle_sad", "Idle Sad", FullBodyAnimCategory.EMOTION, 50, AnimationPresetType.IDLE, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "udaas dukh gloomy"),
        FullBodyAnimationDef("fb_idle_no_movement", "Idle No Movement", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.STANDING, FacialExpression.NEUTRAL, tags = "still static freeze stand"),
        FullBodyAnimationDef("fb_idle_happy_no_movement", "Idle Happy No Movement", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "still smile static"),
        FullBodyAnimationDef("fb_idle_sad_no_movement", "Idle Sad No Movement", FullBodyAnimCategory.EMOTION, 48, AnimationPresetType.STANDING, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "still sad static"),
        FullBodyAnimationDef("fb_idle_angry_no_movement", "Idle Angry No Movement", FullBodyAnimCategory.EMOTION, 48, AnimationPresetType.STANDING, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "still angry static"),
        FullBodyAnimationDef("fb_walk", "Walk", FullBodyAnimCategory.IDLE_WALK, 34, AnimationPresetType.WALK, FacialExpression.NEUTRAL, tags = "chalna stride stroll"),
        FullBodyAnimationDef("fb_walking_slowly", "Walking Slowly", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.WALK, FacialExpression.NEUTRAL, tags = "dheere slow stroll tired"),
        FullBodyAnimationDef("fb_angry_walk", "Angry Walk", FullBodyAnimCategory.IDLE_WALK, 28, AnimationPresetType.WALK, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "stomp march furious"),
        FullBodyAnimationDef("fb_sad_walk", "Sad Walk", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.WALK, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "slumped depressed walk"),
        FullBodyAnimationDef("fb_proud_walk", "Proud Walk", FullBodyAnimCategory.IDLE_WALK, 32, AnimationPresetType.WALK, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "confident strut hero"),
        FullBodyAnimationDef("fb_old_man_walk", "Old Man Walk", FullBodyAnimCategory.VILLAGE_DESI, 46, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "stick", tags = "dada budha cane hunched"),
        FullBodyAnimationDef("fb_run", "Run", FullBodyAnimCategory.IDLE_WALK, 22, AnimationPresetType.RUNNING, FacialExpression.AUTO, defaultHandPose = HandPoseType.FIST, tags = "bhaagna dash fast"),
        FullBodyAnimationDef("fb_jogging", "Jogging", FullBodyAnimCategory.IDLE_WALK, 28, AnimationPresetType.JOGGING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.FIST, tags = "exercise light run"),
        FullBodyAnimationDef("fb_sprint", "Sprint", FullBodyAnimCategory.ACTION, 18, AnimationPresetType.RUNNING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.FIST, tags = "chase escape speed"),
        FullBodyAnimationDef("fb_sneak_walk", "Sneak Walk", FullBodyAnimCategory.ACTION, 38, AnimationPresetType.WALK, FacialExpression.AUTO, silhouetteStyle = FullBodySilhouetteStyle.CROUCHING_STEALTH, tags = "chori stealth tiptoe creep"),
        FullBodyAnimationDef("fb_tiptoe_walk", "Tip Toe Walk", FullBodyAnimCategory.IDLE_WALK, 36, AnimationPresetType.WALK, FacialExpression.AUTO, tags = "quiet sneaky careful"),
        FullBodyAnimationDef("fb_jump", "Jump", FullBodyAnimCategory.ACTION, 30, AnimationPresetType.JUMPING, FacialExpression.HAPPY, tags = "koodna leap hop"),
        FullBodyAnimationDef("fb_jump_up", "Jump Up", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.JUMPING, FacialExpression.HAPPY, tags = "celebrate leap high"),
        FullBodyAnimationDef("fb_jump_down", "Jump Down", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.JUMPING, FacialExpression.SHOCKED, tags = "land drop descend"),
        FullBodyAnimationDef("fb_long_jump", "Long Jump", FullBodyAnimCategory.ACTION, 32, AnimationPresetType.JUMPING, FacialExpression.HAPPY, tags = "leap across obstacle"),
        FullBodyAnimationDef("fb_falling", "Falling", FullBodyAnimCategory.ACTION, 32, AnimationPresetType.JUMPING, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.SHOCK_O, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, silhouetteStyle = FullBodySilhouetteStyle.RECLINING_BACK, tags = "girna trip slip collapse"),
        FullBodyAnimationDef("fb_fainting", "Fainting", FullBodyAnimCategory.ACTION, 40, AnimationPresetType.SLEEPING, FacialExpression.SLEEPING, defaultEye = EyeShapeOverride.CLOSED_SLEEP, silhouetteStyle = FullBodySilhouetteStyle.RECLINING_BACK, tags = "behosh dizzy collapse"),
        FullBodyAnimationDef("fb_sleeping_on_back", "Sleeping On Back", FullBodyAnimCategory.SITTING, 60, AnimationPresetType.SLEEPING, FacialExpression.SLEEPING, defaultEye = EyeShapeOverride.CLOSED_SLEEP, silhouetteStyle = FullBodySilhouetteStyle.RECLINING_BACK, tags = "sona rest nap bed lying"),
        FullBodyAnimationDef("fb_sitting", "Sitting", FullBodyAnimCategory.SITTING, 48, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, tags = "baithna chair bench"),
        FullBodyAnimationDef("fb_sitting_floor_idle", "Sitting Floor Idle", FullBodyAnimCategory.SITTING, 50, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "zameen floor cross legged"),
        FullBodyAnimationDef("fb_sitting_cross_legged", "Sitting Cross Legged", FullBodyAnimCategory.SITTING, 50, AnimationPresetType.SITTING, FacialExpression.HAPPY, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "palthi desi sit"),
        FullBodyAnimationDef("fb_leaning_on_wall_using_phone", "Leaning On Wall Using Phone", FullBodyAnimCategory.SITTING, 48, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "phone", tags = "mobile scroll casual wall"),
        FullBodyAnimationDef("fb_standing_attention", "Standing Attention", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.STANDING, FacialExpression.NEUTRAL, tags = "straight discipline parade"),
        FullBodyAnimationDef("fb_stretching", "Stretching", FullBodyAnimCategory.IDLE_WALK, 48, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, tags = "morning wakeup yawn stretch"),

        // ════════════════════════════════════════════════════════════════════════
        // 2. TALKING, EMOTIONS & REACTIONS (54)
        // ════════════════════════════════════════════════════════════════════════
        FullBodyAnimationDef("fb_talking", "Talking", FullBodyAnimCategory.TALKING, 36, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_AA, tags = "bolna speech dialogue chat"),
        FullBodyAnimationDef("fb_talking_angry", "Talking Angry", FullBodyAnimCategory.TALKING, 30, AnimationPresetType.TALKING, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEye = EyeShapeOverride.SQUINT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.POINT, tags = "scold shout argue gussa"),
        FullBodyAnimationDef("fb_talking_happy", "Talking Happy", FullBodyAnimCategory.TALKING, 34, AnimationPresetType.TALKING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "cheerful explain friendly"),
        FullBodyAnimationDef("fb_talking_sad", "Talking Sad", FullBodyAnimCategory.TALKING, 42, AnimationPresetType.TALKING, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "sorry emotional plea"),
        FullBodyAnimationDef("fb_talking_explaining", "Talking Explaining", FullBodyAnimCategory.TALKING, 36, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_EE, tags = "teach lecture explain"),
        FullBodyAnimationDef("fb_talking_with_hands_on_side", "Talking With Hands On Side", FullBodyAnimCategory.TALKING, 36, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_AA, tags = "kamar hips scold lecture"),
        FullBodyAnimationDef("fb_talking_whispering", "Talking Whispering", FullBodyAnimCategory.TALKING, 40, AnimationPresetType.TALKING, FacialExpression.AUTO, defaultMouth = MouthShapeOverride.TALK_EE, tags = "secret gossip hush"),
        FullBodyAnimationDef("fb_angry", "Angry", FullBodyAnimCategory.EMOTION, 36, AnimationPresetType.IDLE, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEye = EyeShapeOverride.SQUINT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "mad furious rage gussa"),
        FullBodyAnimationDef("fb_angry_fight", "Angry Fight", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEye = EyeShapeOverride.SQUINT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "ladai brawl combat argue"),
        FullBodyAnimationDef("fb_angry_lip_sync", "Angry Lip-Sync", FullBodyAnimCategory.TALKING, 30, AnimationPresetType.TALKING, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.TALK_AA, defaultEye = EyeShapeOverride.SQUINT_ANGRY, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, defaultHandPose = HandPoseType.FIST, tags = "yell lipsing angry dialogue"),
        FullBodyAnimationDef("fb_lip_sync_with_hand", "Lip-Sync With Hand", FullBodyAnimCategory.TALKING, 34, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_AA, tags = "dialogue gesture lipsing"),
        FullBodyAnimationDef("fb_lip_sync_with_hand_2", "Lip-Sync With Hand 2", FullBodyAnimCategory.TALKING, 34, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_EE, defaultHandPose = HandPoseType.POINT, tags = "both hands speech lipsing"),
        FullBodyAnimationDef("fb_listener", "Listener", FullBodyAnimCategory.TALKING, 44, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, tags = "sunna listen nod attentive"),
        FullBodyAnimationDef("fb_listener_nodding", "Listener Nodding", FullBodyAnimCategory.TALKING, 38, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "agree nod haan"),
        FullBodyAnimationDef("fb_look_around", "Look Around", FullBodyAnimCategory.EMOTION, 48, AnimationPresetType.IDLE, FacialExpression.AUTO, tags = "search scan left right"),
        FullBodyAnimationDef("fb_look_behind", "Look Behind", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, tags = "peeche turn back check"),
        FullBodyAnimationDef("fb_look_behind_talk", "Look Behind Talk", FullBodyAnimCategory.TALKING, 38, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_AA, tags = "peeche bolna turn talk"),
        FullBodyAnimationDef("fb_look_left", "Look Left", FullBodyAnimCategory.EMOTION, 40, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, tags = "baayein glance side"),
        FullBodyAnimationDef("fb_look_right", "Look Right", FullBodyAnimCategory.EMOTION, 40, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, tags = "daayein glance side"),
        FullBodyAnimationDef("fb_look_up", "Look Up", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.IDLE, FacialExpression.AUTO, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, tags = "upar sky ceiling"),
        FullBodyAnimationDef("fb_look_down", "Look Down", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.IDLE, FacialExpression.SAD, tags = "neeche floor inspect"),
        FullBodyAnimationDef("fb_laugh", "Laugh", FullBodyAnimCategory.EMOTION, 28, AnimationPresetType.IDLE_HAPPY, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.SMILE, defaultEye = EyeShapeOverride.HAPPY_ARC, tags = "hasna funny giggle comedy"),
        FullBodyAnimationDef("fb_laughing_slightly_no_movement", "Laughing Slightly No Movement", FullBodyAnimCategory.EMOTION, 40, AnimationPresetType.IDLE_HAPPY, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.SMILE, defaultEye = EyeShapeOverride.HAPPY_ARC, silhouetteStyle = FullBodySilhouetteStyle.FACE_CLOSEUP, tags = "smile chuckle face closeup"),
        FullBodyAnimationDef("fb_laughing_loud", "Laughing Loud", FullBodyAnimCategory.EMOTION, 26, AnimationPresetType.IDLE_HAPPY, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.TALK_AA, defaultEye = EyeShapeOverride.HAPPY_ARC, tags = "belly laugh hilarious"),
        FullBodyAnimationDef("fb_crying", "Crying", FullBodyAnimCategory.EMOTION, 36, AnimationPresetType.IDLE, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "rona tears sob weep"),
        FullBodyAnimationDef("fb_crying_on_knees", "Crying On Knees", FullBodyAnimCategory.EMOTION, 44, AnimationPresetType.SITTING, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "despair heartbreak kneel"),
        FullBodyAnimationDef("fb_wiping_tears", "Wiping Tears", FullBodyAnimCategory.EMOTION, 38, AnimationPresetType.IDLE, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "aansu emotional cry"),
        FullBodyAnimationDef("fb_depressed", "Depressed", FullBodyAnimCategory.EMOTION, 54, AnimationPresetType.IDLE, FacialExpression.SAD, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "being depressed hopeless"),
        FullBodyAnimationDef("fb_fear", "Fear", FullBodyAnimCategory.EMOTION, 24, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.SHOCK_O, defaultEye = EyeShapeOverride.WIDE_SHOCK, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "darna scared horror ghost"),
        FullBodyAnimationDef("fb_shivering_fear", "Shivering Fear", FullBodyAnimCategory.EMOTION, 20, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultEye = EyeShapeOverride.WIDE_SHOCK, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "kaampna cold terrified"),
        FullBodyAnimationDef("fb_shocked_jump", "Shocked Jump", FullBodyAnimCategory.EMOTION, 26, AnimationPresetType.JUMPING, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.SHOCK_O, defaultEye = EyeShapeOverride.WIDE_SHOCK, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, tags = "chaunkna startled"),
        FullBodyAnimationDef("fb_surprised", "Surprised", FullBodyAnimCategory.EMOTION, 32, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.SHOCK_O, defaultEye = EyeShapeOverride.WIDE_SHOCK, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, tags = "hairan amazed wow"),
        FullBodyAnimationDef("fb_fed_up", "Fed Up", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.IDLE, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, defaultEyebrow = EyebrowShapeOverride.FURROWED_ANGRY, tags = "irritated annoyed pak gaya"),
        FullBodyAnimationDef("fb_bored", "Bored", FullBodyAnimCategory.EMOTION, 50, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultMouth = MouthShapeOverride.FROWN, defaultEye = EyeShapeOverride.SAD_DROOP, tags = "lazy dull waiting"),
        FullBodyAnimationDef("fb_carefree", "Carefree", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "bindaas relaxed chill"),
        FullBodyAnimationDef("fb_doubt", "Doubt", FullBodyAnimCategory.EMOTION, 44, AnimationPresetType.THINKING, FacialExpression.NEUTRAL, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "shak confused wonder"),
        FullBodyAnimationDef("fb_thinking", "Thinking", FullBodyAnimCategory.EMOTION, 46, AnimationPresetType.THINKING, FacialExpression.NEUTRAL, tags = "sochna chin ponder"),
        FullBodyAnimationDef("fb_idea", "Idea", FullBodyAnimCategory.EMOTION, 36, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, defaultHandPose = HandPoseType.POINT, tags = "eureka bulb finger up"),
        FullBodyAnimationDef("fb_clapping", "Clapping", FullBodyAnimCategory.ACTION, 24, AnimationPresetType.CLAPPING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "taali applaud cheer"),
        FullBodyAnimationDef("fb_clapping_excited", "Clapping Excited", FullBodyAnimCategory.ACTION, 22, AnimationPresetType.CLAPPING, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.SMILE, defaultEye = EyeShapeOverride.HAPPY_ARC, tags = "ovation celebrate"),
        FullBodyAnimationDef("fb_coughing", "Coughing", FullBodyAnimCategory.EMOTION, 28, AnimationPresetType.IDLE, FacialExpression.SAD, defaultMouth = MouthShapeOverride.SHOCK_O, defaultHandPose = HandPoseType.FIST, tags = "khaansi sick ill"),
        FullBodyAnimationDef("fb_sneezing", "Sneezing", FullBodyAnimCategory.EMOTION, 30, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultEye = EyeShapeOverride.CLOSED_SLEEP, tags = "chheenk cold achhoo"),
        FullBodyAnimationDef("fb_yawning", "Yawning", FullBodyAnimCategory.EMOTION, 46, AnimationPresetType.IDLE, FacialExpression.SLEEPING, defaultMouth = MouthShapeOverride.SHOCK_O, defaultEye = EyeShapeOverride.SAD_DROOP, tags = "ubaasi sleepy tired"),
        FullBodyAnimationDef("fb_hand_on_forehead", "Hand On Forehead", FullBodyAnimCategory.EMOTION, 42, AnimationPresetType.THINKING, FacialExpression.SAD, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "facepalm headache tension"),
        FullBodyAnimationDef("fb_hands_covering_face", "Hands Covering Face", FullBodyAnimCategory.EMOTION, 40, AnimationPresetType.IDLE, FacialExpression.SAD, defaultEyebrow = EyebrowShapeOverride.WORRIED_SAD, tags = "shame shy hide face cry"),
        FullBodyAnimationDef("fb_hands_on_hips", "Hands On Hips", FullBodyAnimCategory.EMOTION, 44, AnimationPresetType.STANDING, FacialExpression.ANGRY, tags = "bossy proud kamar"),
        FullBodyAnimationDef("fb_crossed_arms", "Crossed Arms", FullBodyAnimCategory.EMOTION, 46, AnimationPresetType.STANDING, FacialExpression.NEUTRAL, tags = "folded arms stubborn serious"),
        FullBodyAnimationDef("fb_hiding", "Hiding", FullBodyAnimCategory.ACTION, 42, AnimationPresetType.IDLE, FacialExpression.SHOCKED, silhouetteStyle = FullBodySilhouetteStyle.CROUCHING_STEALTH, tags = "chhupna duck cover peek"),
        FullBodyAnimationDef("fb_hugging", "Hugging", FullBodyAnimCategory.EMOTION, 40, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, defaultEye = EyeShapeOverride.HAPPY_ARC, tags = "gale milna embrace love"),
        FullBodyAnimationDef("fb_bye_bye", "Bye Bye", FullBodyAnimCategory.TALKING, 30, AnimationPresetType.WAVING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "wave goodbye tata hello"),
        FullBodyAnimationDef("fb_waving_both_hands", "Waving Both Hands", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.WAVING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "call help welcome"),
        FullBodyAnimationDef("fb_eyeblink", "Eyeblink", FullBodyAnimCategory.EMOTION, 36, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, silhouetteStyle = FullBodySilhouetteStyle.FACE_CLOSEUP, tags = "aankh blink face closeup"),
        FullBodyAnimationDef("fb_pointing_forward", "Pointing Forward", FullBodyAnimCategory.TALKING, 34, AnimationPresetType.TALKING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.POINT, tags = "ishara blame direct"),
        FullBodyAnimationDef("fb_shrug", "Shrug", FullBodyAnimCategory.EMOTION, 36, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultEyebrow = EyebrowShapeOverride.RAISED_SURPRISE, tags = "dont know pata nahi"),

        // ════════════════════════════════════════════════════════════════════════
        // 3. DESI, VILLAGE & EVERYDAY STORY ACTIONS (75)
        // ════════════════════════════════════════════════════════════════════════
        FullBodyAnimationDef("fb_namaskar", "Namaskar", FullBodyAnimCategory.VILLAGE_DESI, 44, AnimationPresetType.STANDING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "namaste pranam greet pray"),
        FullBodyAnimationDef("fb_namaskar_sitting", "Namaskar Sitting", FullBodyAnimCategory.SITTING, 46, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "namaste baithke pray"),
        FullBodyAnimationDef("fb_salute", "Salute", FullBodyAnimCategory.ACTION, 40, AnimationPresetType.STANDING, FacialExpression.NEUTRAL, tags = "police army respect jai hind"),
        FullBodyAnimationDef("fb_gods_ashirwaad", "God's Ashirwaad", FullBodyAnimCategory.VILLAGE_DESI, 48, AnimationPresetType.STANDING, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "blessing aashirwad bhagwan elder"),
        FullBodyAnimationDef("fb_touching_feet_pranam", "Touching Feet Pranam", FullBodyAnimCategory.VILLAGE_DESI, 46, AnimationPresetType.IDLE, FacialExpression.HAPPY, silhouetteStyle = FullBodySilhouetteStyle.CROUCHING_STEALTH, tags = "pair chhuna elder respect"),
        FullBodyAnimationDef("fb_puja_aarti", "Puja Aarti", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "plate", tags = "mandir temple diya worship"),
        FullBodyAnimationDef("fb_bail_gadi", "Bail Gadi", FullBodyAnimCategory.VILLAGE_DESI, 32, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "reins", tags = "bullock cart village farmer kisan"),
        FullBodyAnimationDef("fb_boat_drive_stand", "Boat Drive Stand", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.STANDING, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "oar", tags = "naav paddle river boatman"),
        FullBodyAnimationDef("fb_boat_rowing_seated", "Boat Rowing Seated", FullBodyAnimCategory.SITTING, 36, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "oar", tags = "naav row seated river"),
        FullBodyAnimationDef("fb_car_drive", "Car Drive", FullBodyAnimCategory.SITTING, 36, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "steering", tags = "gaadi steering wheel auto"),
        FullBodyAnimationDef("fb_driving_bus", "Driving Bus", FullBodyAnimCategory.SITTING, 36, AnimationPresetType.SITTING, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "steering", tags = "truck bus steering big wheel"),
        FullBodyAnimationDef("fb_bike_riding", "Bike Riding", FullBodyAnimCategory.SITTING, 28, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, tags = "motorcycle scooter handlebar"),
        FullBodyAnimationDef("fb_bicycle_riding", "Bicycle Riding", FullBodyAnimCategory.SITTING, 26, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, tags = "cycle pedal village"),
        FullBodyAnimationDef("fb_tractor_driving", "Tractor Driving", FullBodyAnimCategory.VILLAGE_DESI, 32, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "steering", tags = "khet farmer tractor"),
        FullBodyAnimationDef("fb_carrying_baby", "Carrying Baby", FullBodyAnimCategory.VILLAGE_DESI, 42, AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, propHint = "baby", tags = "bacha cradle mother father"),
        FullBodyAnimationDef("fb_carrying_bori", "Carrying Bori", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bori", tags = "sack grain bag shoulder"),
        FullBodyAnimationDef("fb_carrying_heavy_bori", "Carrying Heavy Bori", FullBodyAnimCategory.VILLAGE_DESI, 44, AnimationPresetType.WALK, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bori", tags = "heavy sack struggle weight"),
        FullBodyAnimationDef("fb_carrying_water_matka", "Carrying Water Matka", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "matka", tags = "ghada pot waist water well"),
        FullBodyAnimationDef("fb_carrying_water_matka_on_head", "Carrying Water Matka On Head", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "matka_head", tags = "sir pe matka pot head"),
        FullBodyAnimationDef("fb_carrying_object_on_head", "Carrying Object On Head", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "box_head", tags = "basket tokri head carry"),
        FullBodyAnimationDef("fb_carrying_with_both_hands", "Carrying With Both Hands", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "box", tags = "box crate hold front"),
        FullBodyAnimationDef("fb_carrying_shopping_bag", "Carrying Shopping Bag", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.WALK, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bag", tags = "thaila bazaar market"),
        FullBodyAnimationDef("fb_carrying_bucket", "Carrying Bucket", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bag", tags = "balti water farm"),
        FullBodyAnimationDef("fb_cleaning_field", "Cleaning Field", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.CROUCHING_STEALTH, propHint = "broom", tags = "khet safai farming grass"),
        FullBodyAnimationDef("fb_sweeping_broom", "Sweeping Broom", FullBodyAnimCategory.VILLAGE_DESI, 32, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "broom", tags = "jhaadu clean house"),
        FullBodyAnimationDef("fb_combing_head", "Combing Head", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "comb", tags = "kanghi hair groom ready"),
        FullBodyAnimationDef("fb_cooking", "Cooking", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "spoon", tags = "khana banana kitchen chulha"),
        FullBodyAnimationDef("fb_making_roti", "Making Roti", FullBodyAnimCategory.VILLAGE_DESI, 28, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "belan chapati kitchen desi"),
        FullBodyAnimationDef("fb_stirring_pot", "Stirring Pot", FullBodyAnimCategory.VILLAGE_DESI, 32, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "spoon", tags = "handi kadhai chef"),
        FullBodyAnimationDef("fb_cutting_tree", "Cutting Tree", FullBodyAnimCategory.VILLAGE_DESI, 28, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "axe", tags = "kulhadi ped woodcutter chop"),
        FullBodyAnimationDef("fb_chopping_wood", "Chopping Wood", FullBodyAnimCategory.VILLAGE_DESI, 26, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "axe", tags = "lakdi axe swing"),
        FullBodyAnimationDef("fb_door_open_slowly", "Door Open Slowly", FullBodyAnimCategory.ACTION, 44, AnimationPresetType.IDLE, FacialExpression.AUTO, defaultHandPose = HandPoseType.PROP_GRIP, tags = "darwaza kholna peek enter"),
        FullBodyAnimationDef("fb_knocking_door", "Knocking Door", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.FIST, tags = "darwaza khatkhatana knock"),
        FullBodyAnimationDef("fb_drink_water_from_glass", "Drink Water From Glass", FullBodyAnimCategory.VILLAGE_DESI, 42, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "cup", tags = "paani peena thirsty glass"),
        FullBodyAnimationDef("fb_sitting_and_drinking_tea", "Sitting And Drinking Tea", FullBodyAnimCategory.SITTING, 44, AnimationPresetType.SITTING, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_CHAIR, propHint = "cup", tags = "chai peena tea sip relax"),
        FullBodyAnimationDef("fb_eating_hold_plate", "Eating / Hold Plate Eating", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "plate", tags = "khana thali food bite"),
        FullBodyAnimationDef("fb_eating_floor", "Eating On Floor", FullBodyAnimCategory.SITTING, 40, AnimationPresetType.SITTING, FacialExpression.HAPPY, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, propHint = "plate", tags = "zameen khana thali"),
        FullBodyAnimationDef("fb_giving_things", "Giving Things", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "dena gift hand over offer"),
        FullBodyAnimationDef("fb_receiving_things", "Receiving Things", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "lena accept take gift"),
        FullBodyAnimationDef("fb_counting_money", "Counting Money", FullBodyAnimCategory.VILLAGE_DESI, 30, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultMouth = MouthShapeOverride.SMILE, tags = "paise seth cash notes"),
        FullBodyAnimationDef("fb_gun_fire", "Gun Fire", FullBodyAnimCategory.ACTION, 24, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "gun", tags = "bandook shoot police dacoit"),
        FullBodyAnimationDef("fb_bow_and_arrow", "Bow And Arrow", FullBodyAnimCategory.ACTION, 36, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bow", tags = "dhanush teer archer epic"),
        FullBodyAnimationDef("fb_hal_chalana", "Hal Chalana", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "hal", tags = "plough khet farmer bail"),
        FullBodyAnimationDef("fb_sowing_seeds", "Sowing Seeds", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.WALK, FacialExpression.HAPPY, tags = "beej bona kisan farm"),
        FullBodyAnimationDef("fb_watering_plants", "Watering Plants", FullBodyAnimCategory.VILLAGE_DESI, 40, AnimationPresetType.IDLE, FacialExpression.HAPPY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "cup", tags = "paudhe garden water"),
        FullBodyAnimationDef("fb_gaay_bhens_charana", "Gaay Bhens Charana", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "stick", tags = "cattle shepherd cow herd"),
        FullBodyAnimationDef("fb_hammering", "Hammering", FullBodyAnimCategory.VILLAGE_DESI, 24, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "hammer", tags = "hathoda blacksmith strike"),
        FullBodyAnimationDef("fb_hammer_nail", "Hammer Nail", FullBodyAnimCategory.VILLAGE_DESI, 24, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "hammer", tags = "keel carpenter fix"),
        FullBodyAnimationDef("fb_hit_on_head", "Hit On Head", FullBodyAnimCategory.ACTION, 28, AnimationPresetType.IDLE, FacialExpression.SHOCKED, defaultMouth = MouthShapeOverride.SHOCK_O, tags = "bonk cartoon dizzy comedy"),
        FullBodyAnimationDef("fb_hold_lantern_search", "Hold Lantern Search", FullBodyAnimCategory.VILLAGE_DESI, 40, AnimationPresetType.WALK, FacialExpression.AUTO, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "lantern", tags = "lalten night dark search"),
        FullBodyAnimationDef("fb_walk_with_lantern", "Walk With Lantern", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.WALK, FacialExpression.AUTO, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "lantern", tags = "lalten night dark walk"),
        FullBodyAnimationDef("fb_kick", "Kick", FullBodyAnimCategory.ACTION, 24, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.FIST, tags = "laat martial fight strike"),
        FullBodyAnimationDef("fb_kicking_ball", "Kicking Ball", FullBodyAnimCategory.ACTION, 26, AnimationPresetType.FIGHTING, FacialExpression.HAPPY, propHint = "ball", tags = "football soccer play sport"),
        FullBodyAnimationDef("fb_punching", "Punching", FullBodyAnimCategory.ACTION, 22, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.FIST, tags = "mukka box fight combo"),
        FullBodyAnimationDef("fb_sword_fight", "Sword Fight", FullBodyAnimCategory.ACTION, 26, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "sword", tags = "talwar warrior slash"),
        FullBodyAnimationDef("fb_lathi_charge", "Lathi Charge", FullBodyAnimCategory.ACTION, 26, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "stick", tags = "danda police stick swing"),
        FullBodyAnimationDef("fb_talking_on_mobile", "Talking On Mobile", FullBodyAnimCategory.TALKING, 38, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_AA, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "phone", tags = "call smartphone ear"),
        FullBodyAnimationDef("fb_talking_on_phone", "Talking On Phone", FullBodyAnimCategory.TALKING, 38, AnimationPresetType.TALKING, FacialExpression.TALKING, defaultMouth = MouthShapeOverride.TALK_EE, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "phone", tags = "telephone call ear chat"),
        FullBodyAnimationDef("fb_texting_on_phone", "Texting On Phone", FullBodyAnimCategory.VILLAGE_DESI, 40, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "phone", tags = "whatsapp chat typing mobile"),
        FullBodyAnimationDef("fb_reading_book", "Reading Book", FullBodyAnimCategory.VILLAGE_DESI, 48, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "book", tags = "kitaab study school"),
        FullBodyAnimationDef("fb_dance", "Dance", FullBodyAnimCategory.ACTION, 34, AnimationPresetType.DANCING, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.SMILE, tags = "naachna party celebration"),
        FullBodyAnimationDef("fb_desi_bhangra_dance", "Desi Bhangra Dance", FullBodyAnimCategory.VILLAGE_DESI, 28, AnimationPresetType.DANCING, FacialExpression.LAUGHING, defaultMouth = MouthShapeOverride.SMILE, tags = "punjabi wedding shaadi"),
        FullBodyAnimationDef("fb_yoga_meditation", "Yoga Meditation", FullBodyAnimCategory.SITTING, 60, AnimationPresetType.SITTING, FacialExpression.SLEEPING, defaultEye = EyeShapeOverride.CLOSED_SLEEP, silhouetteStyle = FullBodySilhouetteStyle.SEATED_FLOOR, tags = "dhyan peace om rishi"),
        FullBodyAnimationDef("fb_walk_with_axe", "Walk With Axe", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "axe", tags = "kulhadi woodcutter jungle"),
        FullBodyAnimationDef("fb_walk_with_bori", "Walk With Bori", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "bori", tags = "sack grain shoulder walk"),
        FullBodyAnimationDef("fb_walk_with_hal", "Walk With Hal", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "hal", tags = "plough kisan shoulder"),
        FullBodyAnimationDef("fb_walk_with_mashaal", "Walk With Mashaal", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.WALK, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "mashaal", tags = "fire torch night protest"),
        FullBodyAnimationDef("fb_walk_with_stick", "Walk With Stick", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "stick", tags = "lathi danda cane elder"),
        FullBodyAnimationDef("fb_walk_with_sword", "Walk With Sword", FullBodyAnimCategory.ACTION, 32, AnimationPresetType.WALK, FacialExpression.ANGRY, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "sword", tags = "talwar soldier raja"),
        FullBodyAnimationDef("fb_walk_with_thela", "Walk With Thela", FullBodyAnimCategory.VILLAGE_DESI, 38, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "thela", tags = "cart push vendor sabzi"),
        FullBodyAnimationDef("fb_walk_with_torch", "Walk With Torch", FullBodyAnimCategory.VILLAGE_DESI, 34, AnimationPresetType.WALK, FacialExpression.AUTO, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "torch", tags = "flashlight night watchman"),
        FullBodyAnimationDef("fb_walk_with_umbrella", "Walk With Umbrella", FullBodyAnimCategory.VILLAGE_DESI, 36, AnimationPresetType.WALK, FacialExpression.NEUTRAL, defaultHandPose = HandPoseType.PROP_GRIP, propHint = "umbrella", tags = "chhata rain monsoon"),
        FullBodyAnimationDef("fb_picking_up_object", "Picking Up Object", FullBodyAnimCategory.ACTION, 38, AnimationPresetType.IDLE, FacialExpression.NEUTRAL, silhouetteStyle = FullBodySilhouetteStyle.CROUCHING_STEALTH, tags = "uthaana bend grab floor"),
        FullBodyAnimationDef("fb_throwing_stone", "Throwing Stone", FullBodyAnimCategory.ACTION, 26, AnimationPresetType.FIGHTING, FacialExpression.ANGRY, defaultHandPose = HandPoseType.FIST, tags = "patthar fekna toss"),
        FullBodyAnimationDef("fb_pushing_heavy_box", "Pushing Heavy Box", FullBodyAnimCategory.ACTION, 34, AnimationPresetType.WALK, FacialExpression.ANGRY, defaultMouth = MouthShapeOverride.GRIT_ANGRY, propHint = "box", tags = "dhakka strain effort")
    )

    private val byIdMap: Map<String, FullBodyAnimationDef> = allAnimations.associateBy { it.id.lowercase() }

    private val byNormalizedNameMap: Map<String, FullBodyAnimationDef> = buildMap {
        allAnimations.forEach { def ->
            put(normalizeKey(def.id), def)
            put(normalizeKey(def.name), def)
            put(normalizeKey(def.id.removePrefix("fb_")), def)
        }
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    fun findById(id: String?): FullBodyAnimationDef? {
        if (id.isNullOrBlank()) return null
        return byIdMap[id.trim().lowercase()]
    }

    /**
     * Resolves a full-body animation by exact ID (`fb_namaskar`), slug (`namaskar`, `walk_with_axe`),
     * or human-readable name (`God's Ashirwaad`, `Bail Gadi`, `Sitting And Drinking Tea`).
     */
    fun resolveByIdOrName(query: String?): FullBodyAnimationDef? {
        if (query.isNullOrBlank()) return null
        val trimmed = query.trim()
        byIdMap[trimmed.lowercase()]?.let { return it }
        val norm = normalizeKey(trimmed)
        byNormalizedNameMap[norm]?.let { return it }
        // Fuzzy fallback for partial matches from Director Scripts
        return allAnimations.firstOrNull {
            normalizeKey(it.name) == norm || normalizeKey(it.id).endsWith("_$norm")
        }
    }

    /**
     * Maps any legacy [AnimationPresetType] to its corresponding canonical [FullBodyAnimationDef].
     */
    fun forLegacyPreset(preset: AnimationPresetType): FullBodyAnimationDef = when (preset) {
        AnimationPresetType.IDLE -> byIdMap["fb_idle"]!!
        AnimationPresetType.IDLE_HAPPY -> byIdMap["fb_idle_happy"]!!
        AnimationPresetType.WALK -> byIdMap["fb_walk"]!!
        AnimationPresetType.JOGGING -> byIdMap["fb_jogging"]!!
        AnimationPresetType.RUNNING -> byIdMap["fb_run"]!!
        AnimationPresetType.SITTING -> byIdMap["fb_sitting"]!!
        AnimationPresetType.STANDING -> byIdMap["fb_idle_no_movement"]!!
        AnimationPresetType.TALKING -> byIdMap["fb_talking"]!!
        AnimationPresetType.WAVING -> byIdMap["fb_bye_bye"]!!
        AnimationPresetType.JUMPING -> byIdMap["fb_jump"]!!
        AnimationPresetType.DANCING -> byIdMap["fb_dance"]!!
        AnimationPresetType.FIGHTING -> byIdMap["fb_angry_fight"]!!
        AnimationPresetType.FLYING -> byIdMap["fb_jump_up"]!!
        AnimationPresetType.SLEEPING -> byIdMap["fb_sleeping_on_back"]!!
        AnimationPresetType.CLAPPING -> byIdMap["fb_clapping"]!!
        AnimationPresetType.THINKING -> byIdMap["fb_thinking"]!!
    }

    fun filter(
        query: String = "",
        category: FullBodyAnimCategory = FullBodyAnimCategory.ALL,
        orientation: CharacterOrientation = CharacterOrientation.FRONT
    ): List<FullBodyAnimationDef> {
        val q = query.trim().lowercase()
        return allAnimations.filter { def ->
            val catOk = category == FullBodyAnimCategory.ALL || def.category == category
            val orientOk = orientation in def.supportedOrientations
            val queryOk = q.isEmpty() ||
                def.name.lowercase().contains(q) ||
                def.id.lowercase().contains(q) ||
                def.tags.lowercase().contains(q) ||
                def.category.displayName.lowercase().contains(q)
            catOk && orientOk && queryOk
        }
    }

    /**
     * Evaluates any [FullBodyAnimationDef] at normalized loop [phase] (`0f..1f`) and adapts its
     * biomechanical projection cleanly for [orientation] (`FRONT`, `3/4 FRONT`, `3/4 BACK`, `BACK`, `SIDE`).
     */
    fun evaluate(
        animationId: String,
        phase: Float,
        orientation: CharacterOrientation = CharacterOrientation.THREE_QUARTER_FRONT
    ): FullBodyMotionSample {
        val def = resolveByIdOrName(animationId) ?: byIdMap["fb_idle"]!!
        return evaluate(def, phase, orientation)
    }

    fun evaluate(
        def: FullBodyAnimationDef,
        phase: Float,
        orientation: CharacterOrientation = CharacterOrientation.THREE_QUARTER_FRONT
    ): FullBodyMotionSample {
        val p = if (phase.isFinite()) ((phase % 1f) + 1f) % 1f else 0f
        val raw = evaluateCanonicalPose(def, p, orientation)
        return adaptForOrientation(raw, orientation)
    }

    /**
     * Adapts sagittal stride/arm projection cleanly across all 5 turnaround orientations:
     * - `FRONT` (0°) & `BACK` (180°): Foreshortens sagittal thigh swing (0.44x) with enhanced knee lift
     *   and gentle lateral hip shift so front/back walks look crisp instead of wide scissors.
     * - `3/4 FRONT` (45°) & `3/4 BACK` (135°): Natural 0.86x diagonal stride + clean arm clearance.
     * - `SIDE` (90°): Full 1.0x sagittal stride, deep elbow swing, and profile torso lean.
     * - `BACK` & `3/4 BACK`: Suppresses mouth/facial overrides cleanly (no face visible from rear).
     */
    internal fun adaptForOrientation(
        sample: FullBodyMotionSample,
        orientation: CharacterOrientation
    ): FullBodyMotionSample {
        val isReclining = sample.silhouetteStyle == FullBodySilhouetteStyle.RECLINING_BACK
        val isSeated = sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_CHAIR ||
            sample.silhouetteStyle == FullBodySilhouetteStyle.SEATED_FLOOR

        val legSwingScale = when {
            isReclining || isSeated -> when (orientation) {
                CharacterOrientation.FRONT, CharacterOrientation.BACK -> 0.58f
                CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 0.88f
                CharacterOrientation.SIDE -> 1.0f
            }
            else -> when (orientation) {
                CharacterOrientation.FRONT, CharacterOrientation.BACK -> 0.46f
                CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 0.78f
                CharacterOrientation.SIDE -> 1.0f
            }
        }
        val kneeScale = when (orientation) {
            CharacterOrientation.FRONT, CharacterOrientation.BACK -> if (isSeated) 0.72f else 0.85f
            CharacterOrientation.THREE_QUARTER_FRONT, CharacterOrientation.THREE_QUARTER_BACK -> 0.94f
            CharacterOrientation.SIDE -> 1.0f
        }
        val tiltScale = when {
            isReclining -> 1.0f
            orientation == CharacterOrientation.FRONT || orientation == CharacterOrientation.BACK -> 0.55f
            orientation == CharacterOrientation.THREE_QUARTER_FRONT || orientation == CharacterOrientation.THREE_QUARTER_BACK -> 0.85f
            else -> 1.0f
        }
        val isBackFacing = orientation == CharacterOrientation.BACK || orientation == CharacterOrientation.THREE_QUARTER_BACK

        return sample.copy(
            bodyBobY = finiteClamp(sample.bodyBobY, -90f, 65f),
            bodyTiltDeg = finiteClamp(sample.bodyTiltDeg * tiltScale, -95f, 95f),
            squashX = finiteClamp(sample.squashX, 0.78f, 1.25f),
            squashY = finiteClamp(sample.squashY, 0.78f, 1.25f),
            headNodDeg = finiteClamp(sample.headNodDeg, -55f, 55f),
            leftArmDeg = finiteClamp(sample.leftArmDeg, -175f, 175f),
            rightArmDeg = finiteClamp(sample.rightArmDeg, -175f, 175f),
            leftForearmDeg = finiteClamp(sample.leftForearmDeg, -155f, 155f),
            rightForearmDeg = finiteClamp(sample.rightForearmDeg, -155f, 155f),
            leftLegDeg = finiteClamp(sample.leftLegDeg * legSwingScale, -125f, 125f),
            rightLegDeg = finiteClamp(sample.rightLegDeg * legSwingScale, -125f, 125f),
            leftKneeDeg = finiteClamp(sample.leftKneeDeg * kneeScale, -35f, 140f),
            rightKneeDeg = finiteClamp(sample.rightKneeDeg * kneeScale, -35f, 140f),
            mouthOpen = if (isBackFacing) 0f else finiteClamp(sample.mouthOpen, 0f, 1f),
            happySmile = if (isBackFacing) false else sample.happySmile,
            blinkClosed = if (isBackFacing) false else sample.blinkClosed,
            facialExpression = if (isBackFacing) FacialExpression.NEUTRAL else sample.facialExpression,
            mouthOverride = if (isBackFacing) MouthShapeOverride.AUTO else sample.mouthOverride,
            eyeOverride = if (isBackFacing) EyeShapeOverride.AUTO else sample.eyeOverride,
            eyebrowOverride = if (isBackFacing) EyebrowShapeOverride.AUTO else sample.eyebrowOverride
        )
    }

    private fun finiteClamp(v: Float, minVal: Float, maxVal: Float): Float =
        if (v.isFinite()) v.coerceIn(minVal, maxVal) else 0f

    // ────────────────────────── Reusable Biomechanical Helpers ──────────────────────────

    private fun walkBaseImpl(
        rad: Float,
        strideAmp: Float = 24f,
        armAmp: Float = 24f,
        bounceAmp: Float = 6.5f,
        leanDeg: Float = 3.2f,
        kneeLift: Float = 32f,
        foreBase: Float = 14f,
        crouchOffsetY: Float = 0f,
        def: FullBodyAnimationDef,
        orientation: CharacterOrientation,
        backFlexDeg: Float = (foreBase * 0.65f).coerceIn(6f, 52f),
        forwardFlexDeg: Float = (foreBase + 11f).coerceIn(backFlexDeg + 6f, 84f),
        frontMinOutwardDeg: Float = 4.0f,
        frontMaxOutwardDeg: Float = 10.0f,
        frontBackFlexDeg: Float = 4.5f,
        frontForwardFlexDeg: Float = 10.5f
    ): FullBodyMotionSample {
        val stride = sin(rad)
        val doubleBounce = (1f - cos(rad * 2f)) * 0.5f
        // True swing-forward knee flexion: swL peaks at rad=0 (left leg swinging forward),
        // swR peaks at rad=PI (right leg swinging forward), landing heel-first without stiff /\ splay.
        val swL = max(0f, cos(rad))
        val swR = max(0f, -cos(rad))
        val toeOffL = max(0f, -sin(rad - 0.55f)) * 8.5f
        val toeOffR = max(0f, sin(rad - 0.55f)) * 8.5f
        val arms = CharacterAngleSystem.computeLocomotionArmPose(
            orientation = orientation,
            rad = rad,
            armAmpSagittal = armAmp,
            backFlexDeg = backFlexDeg,
            forwardFlexDeg = forwardFlexDeg,
            frontMinOutwardDeg = frontMinOutwardDeg,
            frontMaxOutwardDeg = frontMaxOutwardDeg,
            frontBackFlexDeg = frontBackFlexDeg,
            frontForwardFlexDeg = frontForwardFlexDeg
        )
        return FullBodyMotionSample(
            bodyBobY = crouchOffsetY - doubleBounce * bounceAmp,
            bodyTiltDeg = leanDeg + stride * 1.4f,
            squashX = 1.015f - doubleBounce * 0.025f,
            squashY = 0.985f + doubleBounce * 0.025f,
            headNodDeg = -doubleBounce * 2.0f,
            leftArmDeg = arms.leftArmDeg,
            rightArmDeg = arms.rightArmDeg,
            leftForearmDeg = arms.leftForearmDeg,
            rightForearmDeg = arms.rightForearmDeg,
            leftLegDeg = -stride * strideAmp,
            rightLegDeg = stride * strideAmp,
            leftKneeDeg = swL * kneeLift + toeOffL + 3f,
            rightKneeDeg = swR * kneeLift + toeOffR + 3f,
            wingFlapDeg = stride * 26f,
            wheelSpinDeg = (rad / (2f * PI.toFloat())) * 360f,
            facialExpression = def.defaultExpression,
            mouthOverride = def.defaultMouth,
            eyeOverride = def.defaultEye,
            eyebrowOverride = def.defaultEyebrow,
            handPose = def.defaultHandPose,
            silhouetteStyle = def.silhouetteStyle,
            propHint = def.propHint
        )
    }

    private fun speechWave(rad: Float): Float =
        ((0.5f + 0.5f * sin(rad * 3f)) * (0.65f + 0.35f * sin(rad * 5f + 0.7f))).coerceIn(0f, 1f)

    private fun evaluateCanonicalPose(
        def: FullBodyAnimationDef,
        p: Float,
        orientation: CharacterOrientation = CharacterOrientation.THREE_QUARTER_FRONT
    ): FullBodyMotionSample {
        fun walkBase(
            rad: Float,
            strideAmp: Float = 34f,
            armAmp: Float = 24f,
            bounceAmp: Float = 6.5f,
            leanDeg: Float = 3.5f,
            kneeLift: Float = 28f,
            foreBase: Float = 14f,
            crouchOffsetY: Float = 0f,
            defArg: FullBodyAnimationDef = def,
            backFlexDeg: Float = (foreBase * 0.45f).coerceIn(4f, 52f),
            forwardFlexDeg: Float = (foreBase + 10f).coerceIn(backFlexDeg + 6f, 84f),
            frontMinOutwardDeg: Float = 4.0f,
            frontMaxOutwardDeg: Float = 10.0f,
            frontBackFlexDeg: Float = 4.5f,
            frontForwardFlexDeg: Float = 10.5f
        ): FullBodyMotionSample = walkBaseImpl(
            rad = rad,
            strideAmp = strideAmp,
            armAmp = armAmp,
            bounceAmp = bounceAmp,
            leanDeg = leanDeg,
            kneeLift = kneeLift,
            foreBase = foreBase,
            crouchOffsetY = crouchOffsetY,
            def = defArg,
            orientation = orientation,
            backFlexDeg = backFlexDeg,
            forwardFlexDeg = forwardFlexDeg,
            frontMinOutwardDeg = frontMinOutwardDeg,
            frontMaxOutwardDeg = frontMaxOutwardDeg,
            frontBackFlexDeg = frontBackFlexDeg,
            frontForwardFlexDeg = frontForwardFlexDeg
        )

        val rad = (p * 2.0 * PI).toFloat()
        val s1 = sin(rad)
        val c1 = cos(rad)
        val s2 = sin(rad * 2f)
        val s3 = sin(rad * 3f)
        val s4 = sin(rad * 4f)
        val blink = p in 0.87f..0.93f
        val speech = speechWave(rad)

        fun base(
            bodyBobY: Float = s1 * 2.2f,
            bodyTiltDeg: Float = 0f,
            squashX: Float = 1f,
            squashY: Float = 1f,
            headNodDeg: Float = s1 * 2.2f,
            leftArmDeg: Float = 12f + s1 * 3f,
            rightArmDeg: Float = -12f - s1 * 3f,
            leftForearmDeg: Float = -6f,
            rightForearmDeg: Float = 6f,
            leftLegDeg: Float = 3f,
            rightLegDeg: Float = -3f,
            leftKneeDeg: Float = 2f,
            rightKneeDeg: Float = 2f,
            mouthOpen: Float = 0f,
            happySmile: Boolean = def.defaultExpression == FacialExpression.HAPPY || def.defaultExpression == FacialExpression.LAUGHING,
            blinkClosed: Boolean = blink,
            gazeX: Float = 0f,
            gazeY: Float = 0f
        ) = FullBodyMotionSample(
            bodyBobY = bodyBobY,
            bodyTiltDeg = bodyTiltDeg,
            squashX = squashX,
            squashY = squashY,
            headNodDeg = headNodDeg,
            leftArmDeg = leftArmDeg,
            rightArmDeg = rightArmDeg,
            leftForearmDeg = leftForearmDeg,
            rightForearmDeg = rightForearmDeg,
            leftLegDeg = leftLegDeg,
            rightLegDeg = rightLegDeg,
            leftKneeDeg = leftKneeDeg,
            rightKneeDeg = rightKneeDeg,
            mouthOpen = mouthOpen,
            happySmile = happySmile,
            blinkClosed = blinkClosed,
            wingFlapDeg = s1 * 10f,
            wheelSpinDeg = p * 120f,
            facialExpression = def.defaultExpression,
            mouthOverride = def.defaultMouth,
            eyeOverride = def.defaultEye,
            eyebrowOverride = def.defaultEyebrow,
            handPose = def.defaultHandPose,
            silhouetteStyle = def.silhouetteStyle,
            propHint = def.propHint,
            gazeX = gazeX,
            gazeY = gazeY
        )

        return when (def.id) {
            // ── Core Locomotion & Poses ──
            "fb_idle" -> base(bodyBobY = s1 * 2.4f, headNodDeg = s1 * 2.4f, leftArmDeg = 12f + s1 * 4f, rightArmDeg = -12f - s1 * 4f)
            "fb_idle_happy" -> base(bodyBobY = -abs(s1) * 6.5f, bodyTiltDeg = s1 * 3.8f, headNodDeg = s2 * 4.8f, leftArmDeg = 20f + s1 * 11f, rightArmDeg = -20f - s1 * 11f, leftForearmDeg = -16f, rightForearmDeg = 16f, happySmile = true)
            "fb_idle_angry" -> base(bodyBobY = s2 * 2.2f, bodyTiltDeg = 5.5f + s1 * 1.8f, headNodDeg = 6f + s2 * 2f, leftArmDeg = 28f + s2 * 5f, rightArmDeg = -28f - s2 * 5f, leftForearmDeg = -36f, rightForearmDeg = 36f, leftLegDeg = 8f, rightLegDeg = -8f)
            "fb_idle_sad" -> base(bodyBobY = 4f + s1 * 2.2f, bodyTiltDeg = 7f + s1 * 1.4f, headNodDeg = 16f + s1 * 2.5f, leftArmDeg = 6f, rightArmDeg = -6f, leftForearmDeg = -10f, rightForearmDeg = 10f)
            "fb_idle_no_movement" -> base(bodyBobY = 0f, headNodDeg = 0f, leftArmDeg = 8f, rightArmDeg = -8f, leftForearmDeg = -4f, rightForearmDeg = 4f, blinkClosed = blink)
            "fb_idle_happy_no_movement" -> base(bodyBobY = 0f, headNodDeg = -2f, leftArmDeg = 10f, rightArmDeg = -10f, happySmile = true, blinkClosed = blink)
            "fb_idle_sad_no_movement" -> base(bodyBobY = 3f, bodyTiltDeg = 5f, headNodDeg = 14f, leftArmDeg = 6f, rightArmDeg = -6f, blinkClosed = blink)
            "fb_idle_angry_no_movement" -> base(bodyBobY = 0f, bodyTiltDeg = 4f, headNodDeg = 5f, leftArmDeg = 22f, rightArmDeg = -22f, leftForearmDeg = -26f, rightForearmDeg = 26f, blinkClosed = false)

            "fb_walk" -> walkBase(
                rad, 24f, 24f, 6.5f, 3.2f, 32f, 14f, 0f, def,
                backFlexDeg = 9.5f, forwardFlexDeg = 25f,
                frontMinOutwardDeg = 4.0f, frontMaxOutwardDeg = 10.0f,
                frontBackFlexDeg = 4.5f, frontForwardFlexDeg = 10.5f
            )
            "fb_walking_slowly" -> walkBase(
                rad, 22f, 16f, 3.8f, 2.5f, 18f, 10f, 1.5f, def,
                backFlexDeg = 4.5f, forwardFlexDeg = 16f,
                frontMinOutwardDeg = 3.0f, frontMaxOutwardDeg = 7.5f,
                frontBackFlexDeg = 4.0f, frontForwardFlexDeg = 8.5f
            )
            "fb_angry_walk" -> walkBase(
                rad, 40f, 32f, 9f, 9f, 34f, 24f, 0f, def,
                backFlexDeg = 12f, forwardFlexDeg = 34f,
                frontMinOutwardDeg = 6.0f, frontMaxOutwardDeg = 13.0f,
                frontBackFlexDeg = 8.0f, frontForwardFlexDeg = 16.0f
            )
            "fb_sad_walk" -> walkBase(
                rad, 20f, 10f, 3.2f, 10f, 16f, 8f, 4f, def,
                backFlexDeg = 4f, forwardFlexDeg = 12f,
                frontMinOutwardDeg = 2.5f, frontMaxOutwardDeg = 6.0f,
                frontBackFlexDeg = 4.0f, frontForwardFlexDeg = 7.5f
            ).copy(headNodDeg = 16f + s1 * 3f)
            "fb_proud_walk" -> walkBase(
                rad, 36f, 28f, 8f, -4.5f, 30f, 18f, -1f, def,
                backFlexDeg = 8f, forwardFlexDeg = 26f,
                frontMinOutwardDeg = 5.0f, frontMaxOutwardDeg = 11.5f,
                frontBackFlexDeg = 5.0f, frontForwardFlexDeg = 11.5f
            ).copy(headNodDeg = -6f + s2 * 3f, happySmile = true)
            "fb_old_man_walk" -> walkBase(rad, 18f, 10f, 4f, 17f, 18f, 22f, 8f, def).copy(
                rightArmDeg = -34f + s1 * 12f, rightForearmDeg = 42f - s1 * 8f,
                leftArmDeg = 12f, leftForearmDeg = -28f, headNodDeg = 12f + s1 * 2f
            )
            "fb_run" -> walkBase(
                rad, 62f, 52f, 15.5f, 16f, 46f, 60f, 0f, def,
                backFlexDeg = 46f, forwardFlexDeg = 76f,
                frontMinOutwardDeg = 7.0f, frontMaxOutwardDeg = 17.0f,
                frontBackFlexDeg = 12.0f, frontForwardFlexDeg = 26.0f
            )
            "fb_jogging" -> walkBase(
                rad, 48f, 38f, 11.5f, 9f, 38f, 44f, 0f, def,
                backFlexDeg = 34f, forwardFlexDeg = 58f,
                frontMinOutwardDeg = 6.0f, frontMaxOutwardDeg = 14.0f,
                frontBackFlexDeg = 10.0f, frontForwardFlexDeg = 22.0f
            )
            "fb_sprint" -> walkBase(
                rad, 72f, 58f, 17.5f, 22f, 54f, 68f, 0f, def,
                backFlexDeg = 52f, forwardFlexDeg = 84f,
                frontMinOutwardDeg = 8.0f, frontMaxOutwardDeg = 18.5f,
                frontBackFlexDeg = 14.0f, frontForwardFlexDeg = 28.0f
            )
            "fb_sneak_walk" -> walkBase(rad, 28f, 22f, 5f, 18f, 44f, 48f, 14f, def).copy(
                leftArmDeg = 32f + s1 * 14f, rightArmDeg = -32f - s1 * 14f,
                leftForearmDeg = -58f, rightForearmDeg = 58f
            )
            "fb_tiptoe_walk" -> walkBase(rad, 24f, 26f, 7f, 6f, 34f, 42f, -3f, def).copy(
                leftArmDeg = 46f + s1 * 10f, rightArmDeg = -46f - s1 * 10f
            )

            "fb_jump", "fb_jump_up", "fb_jump_down", "fb_long_jump" -> {
                val crouchEnv = when {
                    p < 0.22f -> (0.5f - 0.5f * cos((p / 0.22f) * 2.0 * PI)).toFloat()
                    p > 0.80f -> (0.5f - 0.5f * cos(((p - 0.80f) / 0.20f) * 2.0 * PI)).toFloat()
                    else -> 0f
                }
                val airEnv = if (p in 0.22f..0.80f) sin(((p - 0.22f) / 0.58f) * PI).toFloat() else 0f
                val jumpH = when (def.id) {
                    "fb_jump_up" -> 54f
                    "fb_jump_down" -> 34f
                    "fb_long_jump" -> 42f
                    else -> 46f
                }
                val lean = if (def.id == "fb_long_jump") airEnv * 18f else if (def.id == "fb_jump_down") -airEnv * 8f else 0f
                base(
                    bodyBobY = crouchEnv * 14f - airEnv * jumpH,
                    bodyTiltDeg = lean,
                    squashX = 1f + crouchEnv * 0.11f - airEnv * 0.06f,
                    squashY = 1f - crouchEnv * 0.11f + airEnv * 0.07f,
                    headNodDeg = crouchEnv * 6f - airEnv * 8f,
                    leftArmDeg = 18f + crouchEnv * 14f + airEnv * 124f,
                    rightArmDeg = -18f - crouchEnv * 14f - airEnv * 124f,
                    leftForearmDeg = -18f - crouchEnv * 18f + airEnv * 8f,
                    rightForearmDeg = 18f + crouchEnv * 18f - airEnv * 8f,
                    leftLegDeg = -crouchEnv * 28f + airEnv * (if (def.id == "fb_long_jump") -36f else 18f),
                    rightLegDeg = -crouchEnv * 24f + airEnv * (if (def.id == "fb_long_jump") 34f else -14f),
                    leftKneeDeg = 8f + crouchEnv * 46f + airEnv * 28f,
                    rightKneeDeg = 8f + crouchEnv * 46f + airEnv * 24f,
                    happySmile = def.id != "fb_jump_down"
                )
            }

            "fb_falling" -> {
                // Seamless periodic cycle: stumble & fall (0..0.46) -> impact bounce & settle (0.46..0.76) -> smooth push-up recovery (0.76..1.0)
                val fallProgress = when {
                    p < 0.46f -> (0.5f - 0.5f * cos((p / 0.46f) * PI)).toFloat()
                    p < 0.76f -> 1f
                    else -> (0.5f + 0.5f * cos(((p - 0.76f) / 0.24f) * PI)).toFloat()
                }
                val impactBounce = if (p in 0.44f..0.64f) sin(((p - 0.44f) / 0.20f) * PI).toFloat() * 6f else 0f
                base(
                    bodyBobY = fallProgress * 34f - impactBounce,
                    bodyTiltDeg = 12f + fallProgress * 76f,
                    headNodDeg = -14f + fallProgress * 10f,
                    leftArmDeg = 60f + fallProgress * 78f + s4 * 12f * (1f - fallProgress),
                    rightArmDeg = -52f - fallProgress * 65f - s4 * 12f * (1f - fallProgress),
                    leftForearmDeg = -28f,
                    rightForearmDeg = 28f,
                    leftLegDeg = -14f - fallProgress * 22f,
                    rightLegDeg = 14f + fallProgress * 12f,
                    leftKneeDeg = 18f + (1f - fallProgress) * 24f,
                    rightKneeDeg = 12f,
                    mouthOpen = 0.75f * (1f - fallProgress * 0.6f),
                    blinkClosed = p in 0.48f..0.78f
                )
            }

            "fb_fainting" -> {
                // Seamless periodic dizzy slump (0..0.46) -> ground rest (0.46..0.76) -> gentle rise recovery (0.76..1.0)
                val slump = when {
                    p < 0.46f -> (0.5f - 0.5f * cos((p / 0.46f) * PI)).toFloat()
                    p < 0.76f -> 1f
                    else -> (0.5f + 0.5f * cos(((p - 0.76f) / 0.24f) * PI)).toFloat()
                }
                base(
                    bodyBobY = slump * 38f,
                    bodyTiltDeg = slump * 84f,
                    headNodDeg = 18f * slump,
                    leftArmDeg = 16f + slump * 24f,
                    rightArmDeg = -16f - slump * 32f,
                    leftForearmDeg = -14f,
                    rightForearmDeg = 14f,
                    leftLegDeg = -12f * slump,
                    rightLegDeg = 10f * slump,
                    leftKneeDeg = 26f * (1f - slump * 0.5f),
                    rightKneeDeg = 20f * (1f - slump * 0.5f),
                    blinkClosed = true
                )
            }

            "fb_sleeping_on_back" -> base(
                bodyBobY = 34f + s1 * 1.5f,
                bodyTiltDeg = 88f,
                squashX = 1.02f + s1 * 0.02f,
                squashY = 0.98f - s1 * 0.02f,
                headNodDeg = -4f + s1 * 2f,
                leftArmDeg = 16f + s1 * 3f,
                rightArmDeg = -18f - s1 * 3f,
                leftForearmDeg = -28f,
                rightForearmDeg = 26f,
                leftLegDeg = -6f,
                rightLegDeg = 4f,
                leftKneeDeg = 10f,
                rightKneeDeg = 14f,
                mouthOpen = 0.12f + max(0f, s1) * 0.24f,
                blinkClosed = true
            )

            "fb_sitting" -> base(
                bodyBobY = 20f + s1 * 1.6f,
                bodyTiltDeg = -2f + s1 * 1f,
                leftArmDeg = 20f + s1 * 3f,
                rightArmDeg = -20f - s1 * 3f,
                leftForearmDeg = -42f,
                rightForearmDeg = 42f,
                leftLegDeg = -74f,
                rightLegDeg = -68f,
                leftKneeDeg = 78f,
                rightKneeDeg = 74f
            )

            "fb_sitting_floor_idle", "fb_sitting_cross_legged" -> base(
                bodyBobY = 34f + s1 * 1.5f,
                bodyTiltDeg = s1 * 1.5f,
                leftArmDeg = 24f + s1 * 3f,
                rightArmDeg = -24f - s1 * 3f,
                leftForearmDeg = -48f,
                rightForearmDeg = 48f,
                leftLegDeg = -86f,
                rightLegDeg = 86f,
                leftKneeDeg = 112f,
                rightKneeDeg = 112f
            )

            "fb_leaning_on_wall_using_phone" -> base(
                bodyBobY = 3f + s1 * 1.4f,
                bodyTiltDeg = -9f,
                headNodDeg = 18f + s1 * 2f,
                leftArmDeg = 26f,
                leftForearmDeg = -76f + s2 * 4f,
                rightArmDeg = -32f,
                rightForearmDeg = 78f - s2 * 4f,
                leftLegDeg = -14f,
                rightLegDeg = 10f,
                leftKneeDeg = 24f,
                rightKneeDeg = 6f,
                gazeY = 0.5f
            )

            "fb_standing_attention" -> base(bodyBobY = s1 * 0.8f, headNodDeg = 0f, leftArmDeg = 5f, rightArmDeg = -5f, leftForearmDeg = -2f, rightForearmDeg = 2f, leftLegDeg = 2f, rightLegDeg = -2f)

            "fb_stretching" -> {
                val stretch = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = -stretch * 6f,
                    bodyTiltDeg = -stretch * 7f,
                    squashX = 1f - stretch * 0.04f,
                    squashY = 1f + stretch * 0.06f,
                    headNodDeg = -stretch * 12f,
                    leftArmDeg = 18f + stretch * 145f,
                    rightArmDeg = -18f - stretch * 145f,
                    leftForearmDeg = -14f - stretch * 24f,
                    rightForearmDeg = 14f + stretch * 24f,
                    mouthOpen = stretch * 0.55f,
                    blinkClosed = stretch > 0.65f
                )
            }

            // ── Talking, Emotions & Reactions ──
            "fb_talking" -> base(
                bodyBobY = s1 * 2.2f, bodyTiltDeg = s1 * 2f, headNodDeg = s2 * 5.5f,
                leftArmDeg = 24f + s1 * 18f, rightArmDeg = -36f - c1 * 22f,
                leftForearmDeg = -36f + s1 * 14f, rightForearmDeg = 46f - s2 * 18f,
                mouthOpen = speech, happySmile = true
            )
            "fb_talking_angry" -> base(
                bodyBobY = -abs(s2) * 3.5f, bodyTiltDeg = 8f + s2 * 3.5f, headNodDeg = 4f + s2 * 6f,
                leftArmDeg = 32f + s2 * 18f, rightArmDeg = -72f - s2 * 24f,
                leftForearmDeg = -48f, rightForearmDeg = 28f + s2 * 22f,
                mouthOpen = speech, happySmile = false, blinkClosed = false
            )
            "fb_talking_happy" -> base(
                bodyBobY = -abs(s2) * 4.5f, bodyTiltDeg = s1 * 4f, headNodDeg = -3f + s2 * 5f,
                leftArmDeg = 36f + s1 * 22f, rightArmDeg = -38f - s1 * 22f,
                leftForearmDeg = -46f + c1 * 18f, rightForearmDeg = 46f - c1 * 18f,
                mouthOpen = speech, happySmile = true
            )
            "fb_talking_sad" -> base(
                bodyBobY = 4f + s1 * 2f, bodyTiltDeg = 7f + s1 * 2f, headNodDeg = 14f + s1 * 4f,
                leftArmDeg = 22f + s1 * 8f, rightArmDeg = -28f - c1 * 10f,
                leftForearmDeg = -42f, rightForearmDeg = 48f,
                mouthOpen = speech * 0.65f, happySmile = false
            )
            "fb_talking_explaining" -> base(
                bodyBobY = s1 * 2f, bodyTiltDeg = 3f + s1 * 2.5f, headNodDeg = s2 * 4.5f,
                leftArmDeg = 42f + s1 * 16f, rightArmDeg = -48f - c1 * 18f,
                leftForearmDeg = -58f + c1 * 16f, rightForearmDeg = 64f - s1 * 16f,
                mouthOpen = speech, happySmile = true
            )
            "fb_talking_with_hands_on_side" -> base(
                bodyBobY = s2 * 2.2f, bodyTiltDeg = s1 * 3.5f, headNodDeg = s2 * 6f,
                leftArmDeg = 48f, leftForearmDeg = -96f,
                rightArmDeg = -48f, rightForearmDeg = 96f,
                leftLegDeg = 7f, rightLegDeg = -7f,
                mouthOpen = speech
            )
            "fb_talking_whispering" -> base(
                bodyBobY = 3f + s1 * 1.4f, bodyTiltDeg = 10f, headNodDeg = 6f + s2 * 3f,
                leftArmDeg = 14f, rightArmDeg = -64f,
                rightForearmDeg = 114f + s2 * 5f,
                mouthOpen = speech * 0.45f, gazeX = 0.65f
            )
            "fb_angry" -> base(
                bodyBobY = s2 * 2.5f, bodyTiltDeg = 6f + s2 * 2f, headNodDeg = 5f + s2 * 3f,
                leftArmDeg = 42f + s2 * 8f, rightArmDeg = -42f - s2 * 8f,
                leftForearmDeg = -58f, rightForearmDeg = 58f,
                leftLegDeg = 10f, rightLegDeg = -10f, blinkClosed = false
            )
            "fb_angry_fight" -> {
                val jabL = max(0f, s1)
                val jabR = max(0f, -s1)
                base(
                    bodyBobY = -abs(s2) * 6f + 6f, bodyTiltDeg = 10f + (jabR - jabL) * 10f, headNodDeg = -5f + s2 * 3f,
                    leftArmDeg = 48f + jabL * 64f, leftForearmDeg = -80f + jabL * 68f,
                    rightArmDeg = -52f - jabR * 64f, rightForearmDeg = 82f - jabR * 70f,
                    leftLegDeg = -22f - jabR * 8f, rightLegDeg = 26f + jabL * 8f,
                    leftKneeDeg = 22f + abs(s1) * 12f, rightKneeDeg = 24f + abs(c1) * 12f,
                    mouthOpen = if (jabL > 0.6f || jabR > 0.6f) 0.55f else 0.1f, blinkClosed = false
                )
            }
            "fb_angry_lip_sync" -> base(
                bodyBobY = -abs(s2) * 3f, bodyTiltDeg = 7f + s1 * 3f, headNodDeg = 3f + s2 * 5f,
                leftArmDeg = 46f + s2 * 16f, rightArmDeg = -58f - c1 * 22f,
                leftForearmDeg = -64f, rightForearmDeg = 66f - s2 * 20f,
                mouthOpen = speech, blinkClosed = false
            )
            "fb_lip_sync_with_hand" -> base(
                bodyBobY = s1 * 2.2f, headNodDeg = s2 * 4.5f,
                leftArmDeg = 16f + s1 * 6f, leftForearmDeg = -20f,
                rightArmDeg = -46f - s1 * 20f, rightForearmDeg = 64f - c1 * 18f,
                mouthOpen = speech, happySmile = true
            )
            "fb_lip_sync_with_hand_2" -> base(
                bodyBobY = s1 * 2.4f, bodyTiltDeg = s1 * 2.2f, headNodDeg = s2 * 5f,
                leftArmDeg = 44f + s1 * 18f, leftForearmDeg = -62f + c1 * 18f,
                rightArmDeg = -48f - c1 * 20f, rightForearmDeg = 66f - s1 * 18f,
                mouthOpen = speech, happySmile = true
            )
            "fb_listener" -> base(bodyBobY = s1 * 1.8f, bodyTiltDeg = 2.5f, headNodDeg = 4f + s2 * 5f, leftArmDeg = 16f, rightArmDeg = -16f, leftForearmDeg = -24f, rightForearmDeg = 24f)
            "fb_listener_nodding" -> base(bodyBobY = s2 * 2f, bodyTiltDeg = 3f, headNodDeg = 4f + s2 * 12f, leftArmDeg = 18f, rightArmDeg = -18f, leftForearmDeg = -28f, rightForearmDeg = 28f, happySmile = true)
            "fb_look_around" -> base(bodyBobY = s1 * 1.6f, bodyTiltDeg = s1 * 4f, headNodDeg = s1 * 10f, leftArmDeg = 18f, rightArmDeg = -18f, gazeX = s1 * 0.9f)
            "fb_look_behind" -> base(bodyBobY = s1 * 1.8f, bodyTiltDeg = -12f + s1 * 3f, headNodDeg = -8f + s1 * 4f, leftArmDeg = 24f, rightArmDeg = -28f, leftForearmDeg = -32f, rightForearmDeg = 22f, gazeX = -0.9f)
            "fb_look_behind_talk" -> base(bodyBobY = s1 * 2f, bodyTiltDeg = -10f + s1 * 2f, headNodDeg = -6f + s2 * 5f, leftArmDeg = 28f + s1 * 12f, rightArmDeg = -42f - c1 * 14f, leftForearmDeg = -42f, rightForearmDeg = 54f, mouthOpen = speech, gazeX = -0.85f)
            "fb_look_left" -> base(bodyTiltDeg = -4f, headNodDeg = 4f, gazeX = -0.95f)
            "fb_look_right" -> base(bodyTiltDeg = 4f, headNodDeg = 4f, gazeX = 0.95f)
            "fb_look_up" -> base(bodyTiltDeg = -5f, headNodDeg = -18f + s1 * 3f, gazeY = -0.85f)
            "fb_look_down" -> base(bodyTiltDeg = 7f, headNodDeg = 22f + s1 * 3f, gazeY = 0.85f)
            "fb_laugh", "fb_laughing_loud" -> {
                val amp = if (def.id == "fb_laughing_loud") 1.35f else 1f
                base(
                    bodyBobY = -abs(s3) * 7f * amp, bodyTiltDeg = -5f - abs(s3) * 6f * amp,
                    headNodDeg = -10f - abs(s3) * 8f * amp,
                    leftArmDeg = 32f + abs(s3) * 18f, leftForearmDeg = -78f,
                    rightArmDeg = -32f - abs(s3) * 18f, rightForearmDeg = 78f,
                    mouthOpen = (0.55f + abs(s3) * 0.45f).coerceIn(0f, 1f), happySmile = true, blinkClosed = true
                )
            }
            "fb_laughing_slightly_no_movement" -> base(bodyBobY = s2 * 1.2f, headNodDeg = -2f + s2 * 2f, mouthOpen = 0.25f + abs(s2) * 0.25f, happySmile = true)
            "fb_crying" -> base(
                bodyBobY = 4f + abs(s3) * 3.5f, bodyTiltDeg = 10f + s3 * 2.5f, headNodDeg = 18f + s3 * 4f,
                leftArmDeg = 56f, leftForearmDeg = -112f + s3 * 8f,
                rightArmDeg = -56f, rightForearmDeg = 112f - s3 * 8f,
                mouthOpen = 0.35f + abs(s3) * 0.25f, blinkClosed = true
            )
            "fb_crying_on_knees" -> base(
                bodyBobY = 34f + abs(s3) * 3f, bodyTiltDeg = 16f + s3 * 2f, headNodDeg = 22f + s3 * 4f,
                leftArmDeg = 58f, leftForearmDeg = -114f + s3 * 8f,
                rightArmDeg = -58f, rightForearmDeg = 114f - s3 * 8f,
                leftLegDeg = -84f, rightLegDeg = -80f, leftKneeDeg = 118f, rightKneeDeg = 118f,
                mouthOpen = 0.4f, blinkClosed = true
            )
            "fb_wiping_tears" -> base(
                bodyBobY = 3f + s1 * 2f, bodyTiltDeg = 6f, headNodDeg = 12f + s1 * 3f,
                leftArmDeg = 16f, leftForearmDeg = -22f,
                rightArmDeg = -64f + s2 * 6f, rightForearmDeg = 118f + s2 * 14f,
                blinkClosed = p in 0.25f..0.75f
            )
            "fb_depressed" -> base(
                bodyBobY = 8f + s1 * 1.8f, bodyTiltDeg = 14f + s1 * 1.5f, headNodDeg = 26f + s1 * 2.5f,
                leftArmDeg = 4f, rightArmDeg = -4f, leftForearmDeg = -8f, rightForearmDeg = 8f,
                leftKneeDeg = 10f, rightKneeDeg = 10f, gazeY = 0.7f
            )
            "fb_fear", "fb_shivering_fear" -> {
                val shiver = if (def.id == "fb_shivering_fear") s4 * 6f else s4 * 3.5f
                base(
                    bodyBobY = 8f + abs(s4) * 3f, bodyTiltDeg = -6f + shiver, headNodDeg = -4f + shiver,
                    leftArmDeg = 52f + shiver, leftForearmDeg = -96f,
                    rightArmDeg = -52f + shiver, rightForearmDeg = 96f,
                    leftLegDeg = -14f, rightLegDeg = 14f, leftKneeDeg = 22f, rightKneeDeg = 22f,
                    mouthOpen = 0.65f, blinkClosed = false
                )
            }
            "fb_shocked_jump" -> {
                val pop = sin(p * PI).toFloat()
                base(
                    bodyBobY = -pop * 26f, bodyTiltDeg = -pop * 10f, headNodDeg = -pop * 12f,
                    leftArmDeg = 24f + pop * 95f, rightArmDeg = -24f - pop * 95f,
                    leftForearmDeg = -42f, rightForearmDeg = 42f,
                    leftLegDeg = pop * 18f, rightLegDeg = -pop * 18f, leftKneeDeg = pop * 28f, rightKneeDeg = pop * 28f,
                    mouthOpen = 0.85f * pop, blinkClosed = false
                )
            }
            "fb_surprised" -> base(
                bodyBobY = -abs(s1) * 6f, bodyTiltDeg = -6f + s1 * 2f, headNodDeg = -8f,
                leftArmDeg = 58f + s1 * 12f, leftForearmDeg = -78f,
                rightArmDeg = -58f - s1 * 12f, rightForearmDeg = 78f,
                mouthOpen = 0.7f, blinkClosed = false
            )
            "fb_fed_up" -> base(
                bodyBobY = 3f + s1 * 2f, bodyTiltDeg = -5f + s1 * 2f, headNodDeg = -6f + s1 * 5f,
                leftArmDeg = 44f, leftForearmDeg = -88f, rightArmDeg = -44f, rightForearmDeg = 88f
            )
            "fb_bored" -> base(
                bodyBobY = 4f + s1 * 2f, bodyTiltDeg = -6f + s1 * 2f, headNodDeg = 8f + s1 * 3f,
                leftArmDeg = 14f, rightArmDeg = -46f, rightForearmDeg = 86f,
                leftLegDeg = -6f, rightLegDeg = 10f
            )
            "fb_carefree" -> base(
                bodyBobY = -abs(s1) * 4f, bodyTiltDeg = s1 * 5f, headNodDeg = -5f + s1 * 4f,
                leftArmDeg = 112f + s1 * 6f, leftForearmDeg = -118f,
                rightArmDeg = -112f - s1 * 6f, rightForearmDeg = 118f,
                happySmile = true
            )
            "fb_doubt" -> base(
                bodyBobY = s1 * 1.8f, bodyTiltDeg = -4f + s1 * 2f, headNodDeg = -6f + c1 * 5f,
                leftArmDeg = 42f, leftForearmDeg = -84f,
                rightArmDeg = -64f + s1 * 5f, rightForearmDeg = 116f + c1 * 6f,
                gazeX = 0.45f, gazeY = -0.35f
            )
            "fb_thinking" -> base(
                bodyBobY = s1 * 2f, bodyTiltDeg = -5f + s1 * 2f, headNodDeg = -8f + c1 * 5f,
                leftArmDeg = 22f, leftForearmDeg = -56f,
                rightArmDeg = -66f + s1 * 4f, rightForearmDeg = 120f + c1 * 5f
            )
            "fb_idea" -> {
                val pop = (0.5f - 0.5f * cos(rad))
                base(
                    bodyBobY = -pop * 8f, bodyTiltDeg = -3f, headNodDeg = -10f * pop,
                    leftArmDeg = 16f, leftForearmDeg = -26f,
                    rightArmDeg = -142f - pop * 18f, rightForearmDeg = 18f,
                    happySmile = true
                )
            }
            "fb_clapping", "fb_clapping_excited" -> {
                val clap = abs(s2)
                val boost = if (def.id == "fb_clapping_excited") 1.3f else 1f
                base(
                    bodyBobY = -clap * 7.5f * boost, bodyTiltDeg = s1 * 4.5f * boost, headNodDeg = -clap * 6f,
                    leftArmDeg = 46f + (1f - clap) * 20f, leftForearmDeg = -34f - clap * 46f,
                    rightArmDeg = -46f - (1f - clap) * 20f, rightForearmDeg = 34f + clap * 46f,
                    leftLegDeg = -8f + s1 * 6f, rightLegDeg = 8f - s1 * 6f, happySmile = true
                )
            }
            "fb_coughing" -> {
                val cough = max(0f, s2)
                base(
                    bodyBobY = 4f + cough * 5f, bodyTiltDeg = 10f + cough * 8f, headNodDeg = 10f + cough * 12f,
                    leftArmDeg = 16f, rightArmDeg = -64f - cough * 10f, rightForearmDeg = 116f,
                    mouthOpen = 0.2f + cough * 0.65f, blinkClosed = cough > 0.5f
                )
            }
            "fb_sneezing" -> {
                val inhale = if (p < 0.55f) sin((p / 0.55f) * PI).toFloat() else 0f
                val burst = if (p >= 0.55f) sin(((p - 0.55f) / 0.45f) * PI).toFloat() else 0f
                base(
                    bodyBobY = -inhale * 5f + burst * 10f, bodyTiltDeg = -inhale * 12f + burst * 22f,
                    headNodDeg = -inhale * 16f + burst * 26f,
                    leftArmDeg = 38f + burst * 28f, leftForearmDeg = -78f,
                    rightArmDeg = -38f - burst * 28f, rightForearmDeg = 78f,
                    mouthOpen = inhale * 0.5f + burst * 0.85f, blinkClosed = burst > 0.2f
                )
            }
            "fb_yawning" -> {
                val yawn = sin(p * PI).toFloat()
                base(
                    bodyBobY = -yawn * 3f, bodyTiltDeg = -yawn * 5f, headNodDeg = -yawn * 10f,
                    leftArmDeg = 16f + yawn * 46f, leftForearmDeg = -20f - yawn * 92f,
                    rightArmDeg = -16f - yawn * 10f,
                    mouthOpen = yawn * 0.9f, blinkClosed = yawn > 0.45f
                )
            }
            "fb_hand_on_forehead" -> base(
                bodyBobY = 3f + s1 * 1.8f, bodyTiltDeg = 5f, headNodDeg = 12f + s1 * 3f,
                leftArmDeg = 14f, rightArmDeg = -84f + s1 * 4f, rightForearmDeg = 122f,
                blinkClosed = p > 0.35f
            )
            "fb_hands_covering_face" -> base(
                bodyBobY = 4f + s1 * 2f, bodyTiltDeg = 7f + s1 * 2f, headNodDeg = 12f,
                leftArmDeg = 74f, leftForearmDeg = -118f,
                rightArmDeg = -74f, rightForearmDeg = 118f, blinkClosed = true
            )
            "fb_hands_on_hips" -> base(
                bodyBobY = s1 * 1.8f, bodyTiltDeg = s1 * 2.5f, headNodDeg = -4f + s1 * 2f,
                leftArmDeg = 48f, leftForearmDeg = -96f,
                rightArmDeg = -48f, rightForearmDeg = 96f,
                leftLegDeg = 8f, rightLegDeg = -8f
            )
            "fb_crossed_arms" -> base(
                bodyBobY = s1 * 1.6f, bodyTiltDeg = -2f, headNodDeg = s1 * 2f,
                leftArmDeg = 32f, leftForearmDeg = -102f,
                rightArmDeg = -32f, rightForearmDeg = 102f,
                leftLegDeg = 6f, rightLegDeg = -6f
            )
            "fb_hiding" -> base(
                bodyBobY = 24f + s1 * 2f, bodyTiltDeg = 18f + s1 * 2f, headNodDeg = 8f + s1 * 5f,
                leftArmDeg = 56f, leftForearmDeg = -96f,
                rightArmDeg = -56f, rightForearmDeg = 96f,
                leftLegDeg = -58f, rightLegDeg = -52f, leftKneeDeg = 86f, rightKneeDeg = 82f,
                gazeX = s1 * 0.7f
            )
            "fb_hugging" -> base(
                bodyBobY = s1 * 2.5f, bodyTiltDeg = 4f + s1 * 3f, headNodDeg = 6f + s1 * 4f,
                leftArmDeg = 54f + s1 * 8f, leftForearmDeg = -74f - s1 * 12f,
                rightArmDeg = -54f - s1 * 8f, rightForearmDeg = 74f + s1 * 12f,
                happySmile = true, blinkClosed = true
            )
            "fb_bye_bye" -> base(
                bodyBobY = s1 * 2.8f, headNodDeg = -5f + s1 * 4f,
                leftArmDeg = 14f, leftForearmDeg = -12f,
                rightArmDeg = -142f + s2 * 18f, rightForearmDeg = 24f + s2 * 24f,
                happySmile = true
            )
            "fb_waving_both_hands" -> base(
                bodyBobY = -abs(s2) * 5f, headNodDeg = -4f + s2 * 4f,
                leftArmDeg = 144f + s2 * 18f, leftForearmDeg = -22f - s2 * 22f,
                rightArmDeg = -144f - s2 * 18f, rightForearmDeg = 22f + s2 * 22f,
                happySmile = true
            )
            "fb_eyeblink" -> base(
                bodyBobY = s1 * 1.2f, headNodDeg = s1 * 1.5f,
                blinkClosed = p in 0.38f..0.52f || p in 0.84f..0.93f
            )
            "fb_pointing_forward" -> base(
                bodyBobY = s1 * 2f, bodyTiltDeg = 6f + s1 * 2f, headNodDeg = 2f + s2 * 3f,
                leftArmDeg = 20f, leftForearmDeg = -32f,
                rightArmDeg = -84f + s2 * 8f, rightForearmDeg = 8f,
                mouthOpen = speech * 0.6f
            )
            "fb_shrug" -> {
                val lift = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = -lift * 3f, headNodDeg = 6f * lift,
                    leftArmDeg = 26f + lift * 28f, leftForearmDeg = -64f - lift * 26f,
                    rightArmDeg = -26f - lift * 28f, rightForearmDeg = 64f + lift * 26f
                )
            }

            // ── Desi, Village & Everyday Story Actions ──
            "fb_namaskar" -> {
                val bow = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = bow * 3f, bodyTiltDeg = bow * 11f, headNodDeg = bow * 14f,
                    leftArmDeg = 34f, leftForearmDeg = -108f,
                    rightArmDeg = -34f, rightForearmDeg = 108f,
                    happySmile = true
                )
            }
            "fb_namaskar_sitting" -> {
                val bow = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = 34f + bow * 2f, bodyTiltDeg = bow * 12f, headNodDeg = bow * 14f,
                    leftArmDeg = 34f, leftForearmDeg = -108f,
                    rightArmDeg = -34f, rightForearmDeg = 108f,
                    leftLegDeg = -86f, rightLegDeg = 86f, leftKneeDeg = 112f, rightKneeDeg = 112f,
                    happySmile = true
                )
            }
            "fb_salute" -> base(
                bodyBobY = s1 * 1f, headNodDeg = -2f,
                leftArmDeg = 6f, leftForearmDeg = -4f,
                rightArmDeg = -106f, rightForearmDeg = 118f,
                leftLegDeg = 2f, rightLegDeg = -2f
            )
            "fb_gods_ashirwaad" -> base(
                bodyBobY = s1 * 1.8f, bodyTiltDeg = -2f, headNodDeg = 3f + s1 * 2f,
                leftArmDeg = 18f, leftForearmDeg = -24f,
                rightArmDeg = -102f + s1 * 6f, rightForearmDeg = 46f + s1 * 5f,
                happySmile = true
            )
            "fb_touching_feet_pranam" -> {
                val bend = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = 12f + bend * 14f, bodyTiltDeg = 16f + bend * 32f, headNodDeg = 18f + bend * 14f,
                    leftArmDeg = 12f - bend * 28f, rightArmDeg = -12f - bend * 28f,
                    leftForearmDeg = -12f, rightForearmDeg = 12f,
                    leftLegDeg = -24f * bend, rightLegDeg = -20f * bend,
                    leftKneeDeg = 34f * bend, rightKneeDeg = 34f * bend
                )
            }
            "fb_puja_aarti" -> base(
                bodyBobY = s1 * 2.5f, bodyTiltDeg = s1 * 3f, headNodDeg = 4f + s1 * 3f,
                leftArmDeg = 20f, leftForearmDeg = -48f,
                rightArmDeg = -64f + c1 * 18f, rightForearmDeg = 52f + s1 * 24f,
                happySmile = true
            )
            "fb_bail_gadi" -> base(
                bodyBobY = 18f + abs(s2) * 4.5f, bodyTiltDeg = 6f + s2 * 3f, headNodDeg = s2 * 4f,
                leftArmDeg = 56f + s2 * 10f, leftForearmDeg = -44f - s2 * 12f,
                rightArmDeg = -68f - s2 * 14f, rightForearmDeg = 46f + s2 * 14f,
                leftLegDeg = -72f, rightLegDeg = -64f, leftKneeDeg = 76f, rightKneeDeg = 72f
            )
            "fb_boat_drive_stand" -> base(
                bodyBobY = 6f + s1 * 4f, bodyTiltDeg = 12f + s1 * 12f, headNodDeg = 4f + s1 * 4f,
                leftArmDeg = 42f + s1 * 28f, leftForearmDeg = -36f + c1 * 20f,
                rightArmDeg = -48f + s1 * 28f, rightForearmDeg = 42f + c1 * 20f,
                leftLegDeg = -16f, rightLegDeg = 18f, leftKneeDeg = 20f, rightKneeDeg = 18f
            )
            "fb_boat_rowing_seated" -> base(
                bodyBobY = 20f + s1 * 2f, bodyTiltDeg = s1 * 14f, headNodDeg = -s1 * 4f,
                leftArmDeg = 54f + s1 * 32f, leftForearmDeg = -48f - c1 * 22f,
                rightArmDeg = -54f - s1 * 32f, rightForearmDeg = 48f + c1 * 22f,
                leftLegDeg = -74f, rightLegDeg = -68f, leftKneeDeg = 76f, rightKneeDeg = 72f
            )
            "fb_car_drive", "fb_driving_bus", "fb_tractor_driving" -> {
                val steer = s1 * (if (def.id == "fb_driving_bus") 22f else 14f)
                val bump = if (def.id == "fb_tractor_driving") abs(s3) * 4.5f else abs(s2) * 1.8f
                base(
                    bodyBobY = 20f + bump, bodyTiltDeg = 4f + s1 * 2f, headNodDeg = s2 * 2.5f,
                    leftArmDeg = 58f + steer, leftForearmDeg = -44f - steer * 0.4f,
                    rightArmDeg = -58f + steer, rightForearmDeg = 44f - steer * 0.4f,
                    leftLegDeg = -76f, rightLegDeg = -70f, leftKneeDeg = 78f, rightKneeDeg = 74f
                )
            }
            "fb_bike_riding", "fb_bicycle_riding" -> {
                val pedal = if (def.id == "fb_bicycle_riding") s1 * 28f else 0f
                base(
                    bodyBobY = 18f + abs(s2) * 3f, bodyTiltDeg = 16f + s1 * 2f, headNodDeg = -8f,
                    leftArmDeg = 66f, leftForearmDeg = -28f,
                    rightArmDeg = -66f, rightForearmDeg = 28f,
                    leftLegDeg = -58f + pedal, rightLegDeg = -58f - pedal,
                    leftKneeDeg = 74f - pedal * 0.7f, rightKneeDeg = 74f + pedal * 0.7f,
                    happySmile = true
                )
            }
            "fb_carrying_baby" -> base(
                bodyBobY = s1 * 2.6f, bodyTiltDeg = s1 * 4f, headNodDeg = 14f + s1 * 3f,
                leftArmDeg = 38f + s1 * 6f, leftForearmDeg = -88f,
                rightArmDeg = -38f + s1 * 6f, rightForearmDeg = 88f,
                happySmile = true
            )
            "fb_carrying_bori", "fb_walk_with_bori" -> walkBase(rad, 28f, 12f, 6f, 12f, 26f, 18f, 4f, def).copy(
                leftArmDeg = 18f + s1 * 14f, leftForearmDeg = -20f,
                rightArmDeg = -112f, rightForearmDeg = 94f
            )
            "fb_carrying_heavy_bori" -> walkBase(rad, 22f, 8f, 7f, 22f, 32f, 22f, 10f, def).copy(
                leftArmDeg = 114f, leftForearmDeg = -96f,
                rightArmDeg = -114f, rightForearmDeg = 96f, headNodDeg = 10f
            )
            "fb_carrying_water_matka" -> walkBase(rad, 28f, 16f, 5.5f, -4f, 24f, 16f, 2f, def).copy(
                leftArmDeg = 36f, leftForearmDeg = -76f,
                rightArmDeg = -22f - s1 * 16f, rightForearmDeg = 20f
            )
            "fb_carrying_water_matka_on_head", "fb_carrying_object_on_head" -> walkBase(rad, 26f, 8f, 4.2f, 1f, 22f, 14f, 1f, def).copy(
                leftArmDeg = 136f + s1 * 3f, leftForearmDeg = -74f,
                rightArmDeg = -136f - s1 * 3f, rightForearmDeg = 74f,
                headNodDeg = -2f
            )
            "fb_carrying_with_both_hands" -> walkBase(rad, 28f, 10f, 5.5f, 4f, 24f, 18f, 2f, def).copy(
                leftArmDeg = 52f + s2 * 3f, leftForearmDeg = -64f,
                rightArmDeg = -52f - s2 * 3f, rightForearmDeg = 64f
            )
            "fb_carrying_shopping_bag", "fb_carrying_bucket" -> walkBase(rad, 30f, 22f, 6f, 4f, 26f, 14f, 1f, def).copy(
                rightArmDeg = -16f - s1 * 8f, rightForearmDeg = 10f
            )
            "fb_cleaning_field" -> base(
                bodyBobY = 16f + abs(s1) * 4f, bodyTiltDeg = 28f + s1 * 8f, headNodDeg = 14f,
                leftArmDeg = 34f + s1 * 26f, leftForearmDeg = -32f + c1 * 18f,
                rightArmDeg = -42f + s1 * 26f, rightForearmDeg = 46f + c1 * 18f,
                leftLegDeg = -28f, rightLegDeg = 22f, leftKneeDeg = 38f, rightKneeDeg = 28f
            )
            "fb_sweeping_broom" -> base(
                bodyBobY = 6f + abs(s1) * 3f, bodyTiltDeg = 14f + s1 * 6f, headNodDeg = 10f,
                leftArmDeg = 36f + s1 * 24f, leftForearmDeg = -52f + c1 * 16f,
                rightArmDeg = -46f + s1 * 24f, rightForearmDeg = 48f + c1 * 16f,
                leftLegDeg = -12f, rightLegDeg = 14f, leftKneeDeg = 16f, rightKneeDeg = 16f
            )
            "fb_combing_head" -> base(
                bodyBobY = s1 * 1.8f, headNodDeg = -4f + s1 * 5f,
                leftArmDeg = 18f, leftForearmDeg = -30f,
                rightArmDeg = -118f + s2 * 14f, rightForearmDeg = 108f - s2 * 22f,
                happySmile = true
            )
            "fb_cooking", "fb_stirring_pot" -> base(
                bodyBobY = 3f + s1 * 2f, bodyTiltDeg = 8f + s1 * 2.5f, headNodDeg = 12f + s1 * 3f,
                leftArmDeg = 42f, leftForearmDeg = -64f,
                rightArmDeg = -52f + c1 * 16f, rightForearmDeg = 68f + s1 * 22f
            )
            "fb_making_roti" -> base(
                bodyBobY = 34f + s2 * 2f, bodyTiltDeg = 12f + s2 * 3f, headNodDeg = 18f,
                leftArmDeg = 46f + s2 * 14f, leftForearmDeg = -58f - s2 * 18f,
                rightArmDeg = -46f - s2 * 14f, rightForearmDeg = 58f + s2 * 18f,
                leftLegDeg = -84f, rightLegDeg = 84f, leftKneeDeg = 112f, rightKneeDeg = 112f
            )
            "fb_cutting_tree", "fb_chopping_wood" -> {
                val chop = (0.5f - 0.5f * cos(rad))
                val strike = sin(p * PI).toFloat()
                base(
                    bodyBobY = 4f + strike * 8f, bodyTiltDeg = -10f + chop * 34f, headNodDeg = -6f + chop * 16f,
                    leftArmDeg = 138f - chop * 108f, leftForearmDeg = -28f - strike * 24f,
                    rightArmDeg = -138f + chop * 108f, rightForearmDeg = 28f + strike * 24f,
                    leftLegDeg = -20f, rightLegDeg = 24f, leftKneeDeg = 22f + chop * 12f, rightKneeDeg = 18f
                )
            }
            "fb_door_open_slowly" -> {
                val pull = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = 2f + pull * 2f, bodyTiltDeg = 6f - pull * 10f, headNodDeg = 4f,
                    leftArmDeg = 14f, rightArmDeg = -68f + pull * 34f, rightForearmDeg = 24f + pull * 42f,
                    leftLegDeg = -10f, rightLegDeg = 12f
                )
            }
            "fb_knocking_door" -> {
                val knock = abs(s3)
                base(
                    bodyBobY = s1 * 1.5f, bodyTiltDeg = 5f, headNodDeg = s3 * 3f,
                    leftArmDeg = 14f, rightArmDeg = -78f - knock * 14f, rightForearmDeg = 76f - knock * 30f
                )
            }
            "fb_drink_water_from_glass" -> {
                val sip = sin(p * PI).toFloat()
                base(
                    bodyBobY = s1 * 1.5f, bodyTiltDeg = -sip * 6f, headNodDeg = -sip * 16f,
                    leftArmDeg = 14f, leftForearmDeg = -18f,
                    rightArmDeg = -32f - sip * 44f, rightForearmDeg = 46f + sip * 68f,
                    mouthOpen = sip * 0.28f
                )
            }
            "fb_sitting_and_drinking_tea" -> {
                val sip = sin(p * PI).toFloat()
                base(
                    bodyBobY = 20f + s1 * 1.4f, bodyTiltDeg = -sip * 5f, headNodDeg = -sip * 12f,
                    leftArmDeg = 24f, leftForearmDeg = -46f,
                    rightArmDeg = -34f - sip * 42f, rightForearmDeg = 52f + sip * 62f,
                    leftLegDeg = -74f, rightLegDeg = -68f, leftKneeDeg = 78f, rightKneeDeg = 74f,
                    happySmile = true
                )
            }
            "fb_eating_hold_plate" -> {
                val bite = sin(p * PI).toFloat()
                base(
                    bodyBobY = s1 * 1.8f, bodyTiltDeg = 3f, headNodDeg = 8f - bite * 8f,
                    leftArmDeg = 44f, leftForearmDeg = -76f,
                    rightArmDeg = -36f - bite * 36f, rightForearmDeg = 58f + bite * 56f,
                    mouthOpen = if (p > 0.55f) abs(s3) * 0.42f else bite * 0.55f,
                    happySmile = true
                )
            }
            "fb_eating_floor" -> {
                val bite = sin(p * PI).toFloat()
                base(
                    bodyBobY = 34f + s1 * 1.5f, bodyTiltDeg = 10f - bite * 4f, headNodDeg = 16f - bite * 10f,
                    leftArmDeg = 32f, leftForearmDeg = -64f,
                    rightArmDeg = -38f - bite * 34f, rightForearmDeg = 60f + bite * 52f,
                    leftLegDeg = -84f, rightLegDeg = 84f, leftKneeDeg = 112f, rightKneeDeg = 112f,
                    mouthOpen = bite * 0.5f, happySmile = true
                )
            }
            "fb_giving_things" -> {
                val extend = sin(p * PI).toFloat()
                base(
                    bodyBobY = 2f, bodyTiltDeg = extend * 10f, headNodDeg = extend * 6f,
                    leftArmDeg = 32f + extend * 44f, leftForearmDeg = -56f + extend * 38f,
                    rightArmDeg = -32f - extend * 44f, rightForearmDeg = 56f - extend * 38f,
                    happySmile = true
                )
            }
            "fb_receiving_things" -> {
                val pullIn = sin(p * PI).toFloat()
                base(
                    bodyBobY = 2f, bodyTiltDeg = 6f - pullIn * 8f, headNodDeg = pullIn * 8f,
                    leftArmDeg = 72f - pullIn * 36f, leftForearmDeg = -26f - pullIn * 54f,
                    rightArmDeg = -72f + pullIn * 36f, rightForearmDeg = 26f + pullIn * 54f,
                    happySmile = true
                )
            }
            "fb_counting_money" -> base(
                bodyBobY = s1 * 1.5f, bodyTiltDeg = 4f, headNodDeg = 14f + s2 * 3f,
                leftArmDeg = 38f, leftForearmDeg = -84f,
                rightArmDeg = -42f + s3 * 6f, rightForearmDeg = 86f - s3 * 16f,
                happySmile = true
            )
            "fb_gun_fire" -> {
                val recoil = if (p in 0.45f..0.62f) sin(((p - 0.45f) / 0.17f) * PI).toFloat() else 0f
                base(
                    bodyBobY = 4f, bodyTiltDeg = 6f - recoil * 10f, headNodDeg = -recoil * 8f,
                    leftArmDeg = 74f + recoil * 16f, leftForearmDeg = -22f,
                    rightArmDeg = -88f - recoil * 18f, rightForearmDeg = 12f,
                    leftLegDeg = -18f, rightLegDeg = 22f, leftKneeDeg = 18f, rightKneeDeg = 14f,
                    blinkClosed = recoil > 0.4f
                )
            }
            "fb_bow_and_arrow" -> {
                val draw = 0.5f - 0.5f * cos(rad)
                base(
                    bodyBobY = 3f, bodyTiltDeg = -4f * draw, headNodDeg = -2f,
                    leftArmDeg = 88f, leftForearmDeg = -8f,
                    rightArmDeg = -76f - draw * 24f, rightForearmDeg = 42f + draw * 68f,
                    leftLegDeg = -20f, rightLegDeg = 20f, leftKneeDeg = 16f, rightKneeDeg = 16f
                )
            }
            "fb_hal_chalana" -> walkBase(rad, 30f, 12f, 6.5f, 16f, 28f, 20f, 6f, def).copy(
                leftArmDeg = 58f + s2 * 6f, leftForearmDeg = -34f,
                rightArmDeg = -64f - s2 * 6f, rightForearmDeg = 36f
            )
            "fb_sowing_seeds" -> walkBase(rad, 28f, 18f, 5f, 8f, 24f, 16f, 2f, def).copy(
                leftArmDeg = 38f, leftForearmDeg = -78f,
                rightArmDeg = -58f + s1 * 48f, rightForearmDeg = 46f - c1 * 34f
            )
            "fb_watering_plants" -> base(
                bodyBobY = 4f + s1 * 2f, bodyTiltDeg = 14f + s1 * 4f, headNodDeg = 14f,
                leftArmDeg = 24f, leftForearmDeg = -38f,
                rightArmDeg = -58f + s1 * 18f, rightForearmDeg = 38f + c1 * 16f,
                happySmile = true
            )
            "fb_gaay_bhens_charana" -> walkBase(rad, 28f, 18f, 5f, 4f, 24f, 14f, 1f, def).copy(
                rightArmDeg = -74f + s2 * 24f, rightForearmDeg = 36f - s2 * 18f
            )
            "fb_hammering", "fb_hammer_nail" -> {
                val swing = (0.5f - 0.5f * cos(rad))
                val isHeavy = def.id == "fb_hammering"
                base(
                    bodyBobY = (if (isHeavy) 4f else 2f) + swing * 5f,
                    bodyTiltDeg = (if (isHeavy) -6f else 4f) + swing * (if (isHeavy) 22f else 10f),
                    headNodDeg = 6f + swing * 8f,
                    leftArmDeg = 38f, leftForearmDeg = -64f,
                    rightArmDeg = if (isHeavy) -136f + swing * 96f else -92f + swing * 52f,
                    rightForearmDeg = 42f + swing * 22f,
                    leftLegDeg = -14f, rightLegDeg = 16f, leftKneeDeg = 16f, rightKneeDeg = 14f
                )
            }
            "fb_hit_on_head" -> {
                val bonk = sin(p * PI).toFloat()
                base(
                    bodyBobY = bonk * 12f, bodyTiltDeg = s3 * 8f, squashX = 1f + bonk * 0.14f, squashY = 1f - bonk * 0.14f,
                    headNodDeg = bonk * 18f + s3 * 6f,
                    leftArmDeg = 96f, leftForearmDeg = -112f,
                    rightArmDeg = -96f, rightForearmDeg = 112f,
                    mouthOpen = 0.65f * bonk, blinkClosed = bonk > 0.35f
                )
            }
            "fb_hold_lantern_search" -> walkBase(rad, 24f, 12f, 4.5f, 8f, 22f, 14f, 2f, def).copy(
                rightArmDeg = -96f + s1 * 12f, rightForearmDeg = 32f,
                headNodDeg = s1 * 8f, gazeX = s1 * 0.8f
            )
            "fb_kick", "fb_kicking_ball" -> {
                val kick = sin(p * PI).toFloat()
                val high = if (def.id == "fb_kick") 1.15f else 0.9f
                base(
                    bodyBobY = -kick * 6f, bodyTiltDeg = -kick * 18f, headNodDeg = kick * 6f,
                    leftArmDeg = 42f + kick * 36f, leftForearmDeg = -58f,
                    rightArmDeg = -46f - kick * 32f, rightForearmDeg = 62f,
                    leftLegDeg = 12f, leftKneeDeg = 12f,
                    rightLegDeg = 22f - kick * 108f * high, rightKneeDeg = 44f - kick * 38f
                )
            }
            "fb_punching" -> {
                val punch = max(0f, s1)
                val punch2 = max(0f, -s1)
                base(
                    bodyBobY = 4f - abs(s2) * 4f, bodyTiltDeg = 12f + (punch2 - punch) * 12f,
                    leftArmDeg = 52f + punch * 68f, leftForearmDeg = -84f + punch * 76f,
                    rightArmDeg = -56f - punch2 * 70f, rightForearmDeg = 86f - punch2 * 78f,
                    leftLegDeg = -22f, rightLegDeg = 24f, leftKneeDeg = 22f, rightKneeDeg = 20f
                )
            }
            "fb_sword_fight", "fb_lathi_charge" -> {
                val slash = sin(rad)
                base(
                    bodyBobY = 4f - abs(s2) * 5f, bodyTiltDeg = 12f + slash * 14f, headNodDeg = -4f + s2 * 4f,
                    leftArmDeg = 42f - slash * 22f, leftForearmDeg = -54f,
                    rightArmDeg = -104f + slash * 68f, rightForearmDeg = 28f - slash * 24f,
                    leftLegDeg = -24f, rightLegDeg = 26f, leftKneeDeg = 24f, rightKneeDeg = 22f
                )
            }
            "fb_talking_on_mobile", "fb_talking_on_phone" -> base(
                bodyBobY = s1 * 1.8f, bodyTiltDeg = -3f + s1 * 2f, headNodDeg = 5f + s2 * 4f,
                leftArmDeg = 18f + s1 * 12f, leftForearmDeg = -34f + c1 * 10f,
                rightArmDeg = -72f, rightForearmDeg = 124f,
                mouthOpen = speech, happySmile = true
            )
            "fb_texting_on_phone" -> base(
                bodyBobY = s1 * 1.4f, bodyTiltDeg = 5f, headNodDeg = 20f + s1 * 2f,
                leftArmDeg = 34f, leftForearmDeg = -82f + s3 * 4f,
                rightArmDeg = -34f, rightForearmDeg = 82f - s3 * 4f,
                gazeY = 0.65f
            )
            "fb_reading_book" -> base(
                bodyBobY = s1 * 1.4f, bodyTiltDeg = 4f, headNodDeg = 18f + s1 * 2f,
                leftArmDeg = 40f, leftForearmDeg = -74f,
                rightArmDeg = -40f, rightForearmDeg = 74f,
                gazeX = s1 * 0.4f, gazeY = 0.6f
            )
            "fb_dance" -> base(
                bodyBobY = -abs(s2) * 12f, bodyTiltDeg = s1 * 12f, headNodDeg = -s1 * 10f,
                leftArmDeg = 96f + s1 * 48f, leftForearmDeg = -36f + c1 * 24f,
                rightArmDeg = -96f + s1 * 48f, rightForearmDeg = 36f - c1 * 24f,
                leftLegDeg = -18f + s1 * 24f, rightLegDeg = 18f + s1 * 24f,
                leftKneeDeg = 16f + abs(s2) * 18f, rightKneeDeg = 16f + abs(s2) * 18f,
                happySmile = true
            )
            "fb_desi_bhangra_dance" -> base(
                bodyBobY = -abs(s2) * 14f, bodyTiltDeg = s1 * 10f, headNodDeg = s2 * 8f,
                leftArmDeg = 136f + s2 * 22f, leftForearmDeg = -48f - s2 * 26f,
                rightArmDeg = -136f - s2 * 22f, rightForearmDeg = 48f + s2 * 26f,
                leftLegDeg = -28f * max(0f, s1), rightLegDeg = -28f * max(0f, -s1),
                leftKneeDeg = 22f + max(0f, s1) * 52f, rightKneeDeg = 22f + max(0f, -s1) * 52f,
                happySmile = true
            )
            "fb_yoga_meditation" -> base(
                bodyBobY = 34f + s1 * 1.6f, bodyTiltDeg = 0f, headNodDeg = 2f + s1 * 1.5f,
                leftArmDeg = 32f, leftForearmDeg = -54f,
                rightArmDeg = -32f, rightForearmDeg = 54f,
                leftLegDeg = -88f, rightLegDeg = 88f, leftKneeDeg = 118f, rightKneeDeg = 118f,
                blinkClosed = true
            )
            "fb_walk_with_axe" -> walkBase(rad, 32f, 24f, 6f, 4f, 26f, 16f, 0f, def).copy(
                rightArmDeg = -104f + s1 * 6f, rightForearmDeg = 96f
            )
            "fb_walk_with_hal" -> walkBase(rad, 28f, 18f, 6f, 6f, 24f, 14f, 2f, def).copy(
                rightArmDeg = -112f + s1 * 6f, rightForearmDeg = 88f
            )
            "fb_walk_with_mashaal" -> walkBase(rad, 34f, 24f, 6.5f, 5f, 28f, 16f, 0f, def).copy(
                rightArmDeg = -126f + s1 * 8f, rightForearmDeg = 26f
            )
            "fb_walk_with_stick" -> walkBase(rad, 26f, 18f, 5f, 8f, 22f, 16f, 2f, def).copy(
                rightArmDeg = -36f + s1 * 16f, rightForearmDeg = 44f - s1 * 10f
            )
            "fb_walk_with_sword" -> walkBase(rad, 34f, 26f, 6.5f, 5f, 28f, 18f, 0f, def).copy(
                rightArmDeg = -56f - s1 * 14f, rightForearmDeg = 26f
            )
            "fb_walk_with_thela" -> walkBase(rad, 28f, 8f, 5.5f, 16f, 28f, 18f, 5f, def).copy(
                leftArmDeg = 66f, leftForearmDeg = -18f,
                rightArmDeg = -66f, rightForearmDeg = 18f
            )
            "fb_walk_with_torch" -> walkBase(rad, 30f, 20f, 5.5f, 5f, 26f, 14f, 0f, def).copy(
                rightArmDeg = -78f + s1 * 10f, rightForearmDeg = 22f
            )
            "fb_walk_with_umbrella" -> walkBase(rad, 30f, 22f, 5.5f, 3f, 24f, 14f, 0f, def).copy(
                rightArmDeg = -114f + s1 * 4f, rightForearmDeg = 56f
            )
            "fb_picking_up_object" -> {
                val dip = sin(p * PI).toFloat()
                base(
                    bodyBobY = dip * 24f, bodyTiltDeg = dip * 38f, headNodDeg = dip * 18f,
                    leftArmDeg = 14f, rightArmDeg = -16f - dip * 48f, rightForearmDeg = 12f + dip * 20f,
                    leftLegDeg = -dip * 44f, rightLegDeg = -dip * 38f,
                    leftKneeDeg = dip * 68f, rightKneeDeg = dip * 62f
                )
            }
            "fb_throwing_stone" -> {
                val windup = if (p < 0.45f) sin((p / 0.45f) * PI).toFloat() else 0f
                val release = if (p >= 0.45f) sin(((p - 0.45f) / 0.55f) * PI).toFloat() else 0f
                base(
                    bodyBobY = 3f - release * 4f, bodyTiltDeg = -windup * 16f + release * 22f,
                    leftArmDeg = 46f + windup * 26f - release * 30f, leftForearmDeg = -32f,
                    rightArmDeg = -46f - windup * 102f + release * 106f, rightForearmDeg = 52f - release * 42f,
                    leftLegDeg = -18f - release * 10f, rightLegDeg = 22f + windup * 10f,
                    leftKneeDeg = 18f, rightKneeDeg = 16f
                )
            }
            "fb_pushing_heavy_box" -> walkBase(rad, 24f, 6f, 4f, 26f, 30f, 16f, 8f, def).copy(
                leftArmDeg = 76f, leftForearmDeg = -14f,
                rightArmDeg = -76f, rightForearmDeg = 14f
            )

            else -> base()
        }
    }
}
