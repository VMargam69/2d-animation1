package com.example.model

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

enum class AtlasPoseTemplate(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
    val badgeText: String,
    val defaultOrientation: CharacterOrientation
) {
    FRONT(
        id = "front",
        displayName = "Front",
        shortLabel = "Front",
        subtitle = "Symmetrical straight-on pose ideal for dialogue, lip-sync closeups, and presenter scenes.",
        badgeText = "Dialogue Rig",
        defaultOrientation = CharacterOrientation.FRONT
    ),
    THREE_QUARTER_FRONT(
        id = "three_quarter_front",
        displayName = "3/4 Front",
        shortLabel = "3/4 F",
        subtitle = "Dynamic cartoon storytelling angle with natural depth layering & expressive face rig.",
        badgeText = "Recommended",
        defaultOrientation = CharacterOrientation.THREE_QUARTER_FRONT
    ),
    SIDE(
        id = "side",
        displayName = "Side Profile",
        shortLabel = "Side",
        subtitle = "Crisp profile rig built for smooth walk cycles, running strides, and side-scrolling action.",
        badgeText = "Action Walk",
        defaultOrientation = CharacterOrientation.SIDE
    ),
    THREE_QUARTER_BACK(
        id = "three_quarter_back",
        displayName = "3/4 Back",
        shortLabel = "3/4 B",
        subtitle = "Over-the-shoulder cinematic angle for dramatic reveals, chases, and depth shots.",
        badgeText = "Over-Shoulder",
        defaultOrientation = CharacterOrientation.THREE_QUARTER_BACK
    ),
    BACK(
        id = "back",
        displayName = "Back View",
        shortLabel = "Back",
        subtitle = "Full rear turnaround angle showcasing hair flow, capes, scarves, and hero exits.",
        badgeText = "Turnaround",
        defaultOrientation = CharacterOrientation.BACK
    );

    companion object {
        fun fromId(raw: String?): AtlasPoseTemplate {
            val clean = raw?.trim()?.lowercase() ?: return THREE_QUARTER_FRONT
            return when (clean) {
                "back_side", "side_profile", "profile" -> SIDE
                "3_4_front", "3/4 front", "3-4 front", "three_quarter_front" -> THREE_QUARTER_FRONT
                "3_4_back", "3/4 back", "3-4 back", "three_quarter_back" -> THREE_QUARTER_BACK
                "front" -> FRONT
                "back", "rear" -> BACK
                else -> entries.firstOrNull {
                    it.id.equals(clean, ignoreCase = true) || it.name.equals(clean, ignoreCase = true)
                } ?: THREE_QUARTER_FRONT
            }
        }

        fun fromOrientation(orientation: CharacterOrientation): AtlasPoseTemplate = when (orientation) {
            CharacterOrientation.FRONT -> FRONT
            CharacterOrientation.THREE_QUARTER_FRONT -> THREE_QUARTER_FRONT
            CharacterOrientation.SIDE -> SIDE
            CharacterOrientation.THREE_QUARTER_BACK -> THREE_QUARTER_BACK
            CharacterOrientation.BACK -> BACK
        }
    }
}

enum class AtlasResolution(val px: Int, val label: String) {
    RES_2048(2048, "2048×2048"),
    RES_4096(4096, "4096×4096");

    companion object {
        fun fromPx(px: Int): AtlasResolution = if (px >= 4096) RES_4096 else RES_2048
    }
}

enum class HandPoseType(val displayName: String, val shortLabel: String) {
    OPEN("Open Hand", "Open"),
    FIST("Closed Fist", "Fist"),
    POINT("Pointing", "Point"),
    PROP_GRIP("Prop Grip", "Prop")
}

enum class MakerTestAnimation(
    val displayName: String,
    val groupLabel: String,
    val preset: AnimationPresetType,
    val expression: FacialExpression,
    val handPose: HandPoseType,
    val mouthSlotOverride: AtlasPartSlot? = null,
    val blinkOverride: Boolean? = null
) {
    IDLE("Idle", "Motion", AnimationPresetType.IDLE, FacialExpression.NEUTRAL, HandPoseType.OPEN),
    WALK("Walk", "Motion", AnimationPresetType.WALK, FacialExpression.HAPPY, HandPoseType.OPEN),
    RUN("Run", "Motion", AnimationPresetType.RUNNING, FacialExpression.HAPPY, HandPoseType.FIST),
    EYE_CLOSE("Eye Close / Blink", "Face", AnimationPresetType.IDLE, FacialExpression.SLEEPING, HandPoseType.OPEN, blinkOverride = true),
    TALK_1("Talk 1 (Calm)", "Talk", AnimationPresetType.TALKING, FacialExpression.TALKING, HandPoseType.OPEN),
    TALK_2("Talk 2 (Happy)", "Talk", AnimationPresetType.TALKING, FacialExpression.HAPPY, HandPoseType.OPEN),
    TALK_3("Talk 3 (Pointing)", "Talk", AnimationPresetType.TALKING, FacialExpression.TALKING, HandPoseType.POINT),
    TALK_4("Talk 4 (Excited)", "Talk", AnimationPresetType.IDLE_HAPPY, FacialExpression.LAUGHING, HandPoseType.OPEN),
    TALK_5("Talk 5 (Angry)", "Talk", AnimationPresetType.TALKING, FacialExpression.ANGRY, HandPoseType.FIST),
    TALK_6("Talk 6 (Sad)", "Talk", AnimationPresetType.TALKING, FacialExpression.SAD, HandPoseType.OPEN),
    TALK_7("Talk 7 (Shocked)", "Talk", AnimationPresetType.TALKING, FacialExpression.SHOCKED, HandPoseType.OPEN),
    TALK_8("Talk 8 (Waving)", "Talk", AnimationPresetType.WAVING, FacialExpression.TALKING, HandPoseType.OPEN),
    TALK_9("Talk 9 (Prop Speech)", "Talk", AnimationPresetType.TALKING, FacialExpression.HAPPY, HandPoseType.PROP_GRIP),
    TALK_10("Talk 10 (Walk & Talk)", "Talk", AnimationPresetType.WALK, FacialExpression.TALKING, HandPoseType.OPEN),
    HAND_OPEN("Hand: Open", "Hands", AnimationPresetType.WAVING, FacialExpression.HAPPY, HandPoseType.OPEN),
    HAND_FIST("Hand: Fist", "Hands", AnimationPresetType.IDLE, FacialExpression.ANGRY, HandPoseType.FIST),
    HAND_POINT("Hand: Point", "Hands", AnimationPresetType.TALKING, FacialExpression.NEUTRAL, HandPoseType.POINT),
    HAND_PROP("Hand: Prop", "Hands", AnimationPresetType.WAVING, FacialExpression.HAPPY, HandPoseType.PROP_GRIP),
    MTH1("Mouth: MTH1 (Idle)", "Mouth", AnimationPresetType.IDLE, FacialExpression.NEUTRAL, HandPoseType.OPEN, AtlasPartSlot.LIP_IDLE),
    MTH2("Mouth: MTH2 (Happy)", "Mouth", AnimationPresetType.IDLE_HAPPY, FacialExpression.HAPPY, HandPoseType.OPEN, AtlasPartSlot.LIP_HAPPY),
    MTH3("Mouth: MTH3 (Scared)", "Mouth", AnimationPresetType.TALKING, FacialExpression.SAD, HandPoseType.OPEN, AtlasPartSlot.LIP_SCARED),
    MTH4("Mouth: MTH4 (Angry)", "Mouth", AnimationPresetType.TALKING, FacialExpression.ANGRY, HandPoseType.FIST, AtlasPartSlot.LIP_ANGRY)
}

enum class AtlasSlotCategory(val displayName: String) {
    CORE("Core & Hair"),
    FACE("Eyes, Brows & Lips"),
    ARMS("Arms"),
    LEGS("Legs"),
    HANDS("Hands & Props")
}

/**
 * Fixed, strictly non-overlapping normalized (0..1) sprite-atlas slot layout supporting both
 * 2048x2048 and 4096x4096 transparent PNG and crisp vector SVG sprite sheets.
 */
enum class AtlasPartSlot(
    val id: String,
    val label: String,
    val shortCode: String,
    val category: AtlasSlotCategory,
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float,
    val pivotU: Float,
    val pivotV: Float,
    val guideColorHex: String,
    val isStudioExtended: Boolean = false
) {
    // Band 1: Core Head, Hair & Chest (v: 0.01..0.29)
    HEAD("head", "Head", "HEAD", AtlasSlotCategory.CORE, 0.01f, 0.01f, 0.24f, 0.29f, 0.50f, 0.86f, "#38BDF8"),
    HAIR_FRONT("hair_front", "Hair Front", "HAIR_F", AtlasSlotCategory.CORE, 0.25f, 0.01f, 0.48f, 0.29f, 0.50f, 0.50f, "#A78BFA"),
    HAIR_BACK("hair_back", "Hair Back", "HAIR_B", AtlasSlotCategory.CORE, 0.49f, 0.01f, 0.72f, 0.29f, 0.50f, 0.45f, "#818CF8"),
    CHEST_BODY("chest_body", "Chest / Body", "BODY", AtlasSlotCategory.CORE, 0.73f, 0.01f, 0.99f, 0.29f, 0.50f, 0.55f, "#10B981"),

    // Band 2A: Eyes & Eyebrows (v: 0.31..0.40)
    EYE_WHITE("eye_white", "Eye White", "EYE_W", AtlasSlotCategory.FACE, 0.01f, 0.31f, 0.15f, 0.40f, 0.50f, 0.50f, "#E2E8F0"),
    EYEBALL("eyeball", "Eyeballs", "PUPIL", AtlasSlotCategory.FACE, 0.16f, 0.31f, 0.30f, 0.40f, 0.50f, 0.50f, "#22D3EE"),
    EYELID("eyelid", "Eyelids / Lashes", "LID", AtlasSlotCategory.FACE, 0.31f, 0.31f, 0.45f, 0.40f, 0.50f, 0.50f, "#F472B6"),
    BROW_IDLE("brow_idle", "Eyebrow Idle", "BRW_ID", AtlasSlotCategory.FACE, 0.46f, 0.31f, 0.59f, 0.40f, 0.50f, 0.50f, "#FBBF24"),
    BROW_HAPPY("brow_happy", "Eyebrow Happy", "BRW_HP", AtlasSlotCategory.FACE, 0.60f, 0.31f, 0.73f, 0.40f, 0.50f, 0.50f, "#34D399"),
    BROW_ANGRY("brow_angry", "Eyebrow Angry", "BRW_AN", AtlasSlotCategory.FACE, 0.74f, 0.31f, 0.86f, 0.40f, 0.50f, 0.50f, "#F87171"),
    BROW_SCARED("brow_scared", "Eyebrow Scared", "BRW_SC", AtlasSlotCategory.FACE, 0.87f, 0.31f, 0.99f, 0.40f, 0.50f, 0.50f, "#C084FC"),

    // Band 2B: Mouth / Lips (MTH1-MTH4 + Shocked) & Accessories (v: 0.41..0.50)
    LIP_IDLE("lip_idle", "Mouth / Lip Idle (MTH1)", "MTH1", AtlasSlotCategory.FACE, 0.01f, 0.41f, 0.16f, 0.50f, 0.50f, 0.50f, "#FB7185"),
    LIP_HAPPY("lip_happy", "Mouth / Lip Happy (MTH2)", "MTH2", AtlasSlotCategory.FACE, 0.17f, 0.41f, 0.32f, 0.50f, 0.50f, 0.50f, "#F43F5E"),
    LIP_SCARED("lip_scared", "Mouth / Lip Scared (MTH3)", "MTH3", AtlasSlotCategory.FACE, 0.33f, 0.41f, 0.48f, 0.50f, 0.50f, 0.50f, "#EC4899"),
    LIP_ANGRY("lip_angry", "Mouth / Lip Angry (MTH4)", "MTH4", AtlasSlotCategory.FACE, 0.49f, 0.41f, 0.64f, 0.50f, 0.50f, 0.50f, "#EF4444"),
    LIP_SHOCKED("lip_shocked", "Mouth / Lip Shocked", "MTH_O", AtlasSlotCategory.FACE, 0.65f, 0.41f, 0.80f, 0.50f, 0.50f, 0.50f, "#F97316"),
    ACCESSORY("accessory", "Accessories (Hat/Glasses)", "ACC", AtlasSlotCategory.CORE, 0.81f, 0.41f, 0.99f, 0.50f, 0.50f, 0.72f, "#FACC15"),

    // Band 3: Upper & Lower Arms and Legs (v: 0.51..0.79)
    L_UPPER_ARM("l_upper_arm", "Left Upper Arm", "L_UARM", AtlasSlotCategory.ARMS, 0.010f, 0.51f, 0.125f, 0.79f, 0.50f, 0.14f, "#F59E0B"),
    L_LOWER_ARM("l_lower_arm", "Left Lower Arm", "L_LARM", AtlasSlotCategory.ARMS, 0.135f, 0.51f, 0.250f, 0.79f, 0.50f, 0.14f, "#FBBF24"),
    R_UPPER_ARM("r_upper_arm", "Right Upper Arm", "R_UARM", AtlasSlotCategory.ARMS, 0.260f, 0.51f, 0.375f, 0.79f, 0.50f, 0.14f, "#EC4899"),
    R_LOWER_ARM("r_lower_arm", "Right Lower Arm", "R_LARM", AtlasSlotCategory.ARMS, 0.385f, 0.51f, 0.500f, 0.79f, 0.50f, 0.14f, "#F472B6"),
    L_UPPER_LEG("l_upper_leg", "Left Upper Leg", "L_ULEG", AtlasSlotCategory.LEGS, 0.510f, 0.51f, 0.625f, 0.79f, 0.50f, 0.14f, "#8B5CF6"),
    L_LOWER_LEG("l_lower_leg", "Left Lower Leg", "L_LLEG", AtlasSlotCategory.LEGS, 0.635f, 0.51f, 0.750f, 0.79f, 0.50f, 0.14f, "#A78BFA"),
    R_UPPER_LEG("r_upper_leg", "Right Upper Leg", "R_ULEG", AtlasSlotCategory.LEGS, 0.760f, 0.51f, 0.875f, 0.79f, 0.50f, 0.14f, "#FB923C"),
    R_LOWER_LEG("r_lower_leg", "Right Lower Leg", "R_LLEG", AtlasSlotCategory.LEGS, 0.885f, 0.51f, 0.995f, 0.79f, 0.50f, 0.14f, "#FDBA74"),

    // Band 4: Hand Poses & Prop Hands (v: 0.805..0.990)
    HAND_OPEN("hand_open", "Hand Pose: Open", "H_OPEN", AtlasSlotCategory.HANDS, 0.010f, 0.805f, 0.195f, 0.990f, 0.50f, 0.18f, "#2DD4BF"),
    HAND_FIST("hand_fist", "Hand Pose: Fist", "H_FIST", AtlasSlotCategory.HANDS, 0.205f, 0.805f, 0.390f, 0.990f, 0.50f, 0.18f, "#14B8A6"),
    HAND_POINT("hand_point", "Hand Pose: Point", "H_PNT", AtlasSlotCategory.HANDS, 0.400f, 0.805f, 0.585f, 0.990f, 0.50f, 0.18f, "#06B6D4"),
    PROP_HAND_L("prop_hand_l", "Prop Hand (Left)", "PROP_L", AtlasSlotCategory.HANDS, 0.595f, 0.805f, 0.790f, 0.990f, 0.50f, 0.18f, "#38BDF8"),
    PROP_HAND_R("prop_hand_r", "Prop Hand (Right)", "PROP_R", AtlasSlotCategory.HANDS, 0.800f, 0.805f, 0.990f, 0.990f, 0.50f, 0.18f, "#60A5FA"),

    // Extended Dual-Side & Anatomical Slots (studio_v1 36-Slot Schema; non-overlapping in studio_v1 2048 layout)
    NECK("neck", "Neck", "NECK", AtlasSlotCategory.CORE, 400f / 2048f, 150f / 2048f, 540f / 2048f, 360f / 2048f, 0.50f, 0.82f, "#F59E0B", isStudioExtended = true),
    EAR("ear", "Ear", "EAR", AtlasSlotCategory.CORE, 1000f / 2048f, 280f / 2048f, 1140f / 2048f, 440f / 2048f, 0.50f, 0.50f, "#FB923C", isStudioExtended = true),
    ACCESSORY_BODY("accessory_body", "Body Accessory (Scarf/Cape)", "ACC_B", AtlasSlotCategory.CORE, 1610f / 2048f, 265f / 2048f, 2000f / 2048f, 480f / 2048f, 0.50f, 0.35f, "#FBBF24", isStudioExtended = true),
    R_FOOT("r_foot", "Right Foot / Shoe", "R_FOOT", AtlasSlotCategory.LEGS, 1648f / 2048f, 1180f / 2048f, 1832f / 2048f, 1460f / 2048f, 0.42f, 0.25f, "#FB7185", isStudioExtended = true),
    L_FOOT("l_foot", "Left Foot / Shoe", "L_FOOT", AtlasSlotCategory.LEGS, 1844f / 2048f, 1180f / 2048f, 2028f / 2048f, 1460f / 2048f, 0.42f, 0.25f, "#F472B6", isStudioExtended = true),
    L_HAND_OPEN("l_hand_open", "Left Hand: Open", "LH_OPN", AtlasSlotCategory.HANDS, 350f / 2048f, 1580f / 2048f, 645f / 2048f, 1990f / 2048f, 0.50f, 0.18f, "#34D399", isStudioExtended = true);

    val widthU: Float get() = u1 - u0
    val heightV: Float get() = v1 - v0

    fun containsNormalized(u: Float, v: Float): Boolean = u in u0..u1 && v in v0..v1

    companion object {
        val officialEntries: List<AtlasPartSlot> by lazy { entries.filter { !it.isStudioExtended } }

        fun fromId(id: String?): AtlasPartSlot? {
            if (id.isNullOrBlank()) return null
            val clean = id.trim().lowercase()
            entries.firstOrNull { it.id == clean }?.let { return it }
            return AtlasSchemaEngine.resolveSlotFromAnyId(clean)
        }

        fun hitTest(u: Float, v: Float, schema: AtlasSchemaType = AtlasSchemaType.OFFICIAL_FC_30): AtlasPartSlot? {
            if (schema == AtlasSchemaType.STUDIO_V1_36) {
                val px = u * 2048f
                val py = v * 2048f
                return AtlasSchemaEngine.hitTestStudioV1(px, py)
            }
            return officialEntries.firstOrNull { it.containsNormalized(u, v) }
        }
    }
}

enum class AtlasSchemaType(val id: String, val displayName: String, val slotCount: Int) {
    OFFICIAL_FC_30("official_fc", "Official FC (30-Slot)", 30),
    STUDIO_V1_36("studio_v1", "Studio Pro (36-Slot Dual-Side)", 36);

    companion object {
        fun fromId(raw: String?): AtlasSchemaType =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: OFFICIAL_FC_30
    }
}

/**
 * Pixel-space bounding box inside a canonical 2048×2048 atlas sheet.
 */
data class AtlasSlotBox(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
) {
    val u0: Float get() = (x / 2048f).coerceIn(0f, 1f)
    val v0: Float get() = (y / 2048f).coerceIn(0f, 1f)
    val u1: Float get() = ((x + w) / 2048f).coerceIn(0f, 1f)
    val v1: Float get() = ((y + h) / 2048f).coerceIn(0f, 1f)
    val widthU: Float get() = (u1 - u0).coerceAtLeast(0.0005f)
    val heightV: Float get() = (v1 - v0).coerceAtLeast(0.0005f)
    val right: Float get() = x + w
    val bottom: Float get() = y + h

    fun containsPx(px: Float, py: Float): Boolean = px in x..right && py in y..bottom
}

/**
 * Live Rig Fit, Concentric Ball-Joint & Layer Order configuration persisted in `.fcchar.json`,
 * project JSON, and PNG `fcMeta` chunks. All fields have backward-compatible defaults.
 */
data class RigFitConfig(
    val neckY: Float = 0f,           // -45..45
    val overlap: Float = 0f,         // -30..35
    val shoulderX: Float = 0f,       // -35..35
    val shoulderY: Float = 0f,       // -35..35
    val hipX: Float = 0f,            // -30..30
    val hipY: Float = 0f,            // -35..35
    val eyeY: Float = 0f,            // -45..45
    val eyeGap: Float = 0f,          // -25..25
    val mouthY: Float = 0f,          // -45..45
    val faceSc: Float = 100f,        // 55..165 (%)
    val tuckBehind: Boolean = true,
    val autoPatch: Boolean = false,
    val armsOverTorso: Boolean = false,
    val layerOrder: List<String>? = null
) {
    fun sanitized(): RigFitConfig = copy(
        neckY = clampFinite(neckY, -45f, 45f, 0f),
        overlap = clampFinite(overlap, -30f, 35f, 0f),
        shoulderX = clampFinite(shoulderX, -35f, 35f, 0f),
        shoulderY = clampFinite(shoulderY, -35f, 35f, 0f),
        hipX = clampFinite(hipX, -30f, 30f, 0f),
        hipY = clampFinite(hipY, -35f, 35f, 0f),
        eyeY = clampFinite(eyeY, -45f, 45f, 0f),
        eyeGap = clampFinite(eyeGap, -25f, 25f, 0f),
        mouthY = clampFinite(mouthY, -45f, 45f, 0f),
        faceSc = clampFinite(faceSc, 55f, 165f, 100f),
        layerOrder = layerOrder?.filter { it in CANONICAL_LAYERS }?.distinct()
            ?.takeIf { it.size == CANONICAL_LAYERS.size }
    )

    companion object {
        val CANONICAL_LAYERS: List<String> = listOf(
            "Head", "BodyAcc", "Torso", "Neck", "L_Arm", "R_Arm", "L_Leg", "R_Leg"
        )

        private fun clampFinite(v: Float, lo: Float, hi: Float, fallback: Float): Float =
            if (v.isFinite()) v.coerceIn(lo, hi) else fallback
    }
}

/**
 * Dual-schema (`studio_v1` 36-slot + `official_fc` 30-slot) coordinate mapper, auto-detector,
 * mirror-pair registry, and slot alias resolver.
 */
object AtlasSchemaEngine {

    /** Exact 36-slot `studio_v1` 2048×2048 layout matching the FrameCraft Studio specification. */
    val STUDIO_V1_BOXES: Map<AtlasPartSlot, AtlasSlotBox> = linkedMapOf(
        // Band 1 (0..512): Head, Neck, Torso, Hair, Ear, Accessories
        AtlasPartSlot.HEAD to AtlasSlotBox(40f, 40f, 320f, 420f),
        AtlasPartSlot.NECK to AtlasSlotBox(400f, 150f, 140f, 210f),
        AtlasPartSlot.CHEST_BODY to AtlasSlotBox(580f, 30f, 380f, 450f),
        AtlasPartSlot.HAIR_FRONT to AtlasSlotBox(980f, 4f, 300f, 272f),
        AtlasPartSlot.EAR to AtlasSlotBox(1000f, 280f, 140f, 160f),
        AtlasPartSlot.HAIR_BACK to AtlasSlotBox(1284f, 40f, 294f, 420f),
        AtlasPartSlot.ACCESSORY to AtlasSlotBox(1610f, 40f, 390f, 200f),
        AtlasPartSlot.ACCESSORY_BODY to AtlasSlotBox(1610f, 265f, 390f, 215f),

        // Band 2 (512..1024): Eyes, Brows, Lips
        AtlasPartSlot.EYE_WHITE to AtlasSlotBox(40f, 560f, 200f, 150f),
        AtlasPartSlot.EYEBALL to AtlasSlotBox(270f, 560f, 160f, 150f),
        AtlasPartSlot.EYELID to AtlasSlotBox(460f, 560f, 210f, 150f),
        AtlasPartSlot.BROW_IDLE to AtlasSlotBox(740f, 585f, 260f, 100f),
        AtlasPartSlot.BROW_HAPPY to AtlasSlotBox(1050f, 585f, 260f, 100f),
        AtlasPartSlot.BROW_ANGRY to AtlasSlotBox(1360f, 585f, 260f, 100f),
        AtlasPartSlot.BROW_SCARED to AtlasSlotBox(1670f, 585f, 260f, 100f),
        AtlasPartSlot.LIP_IDLE to AtlasSlotBox(60f, 790f, 300f, 150f),
        AtlasPartSlot.LIP_HAPPY to AtlasSlotBox(440f, 790f, 300f, 150f),
        AtlasPartSlot.LIP_ANGRY to AtlasSlotBox(820f, 790f, 300f, 150f),
        AtlasPartSlot.LIP_SCARED to AtlasSlotBox(1200f, 790f, 300f, 150f),
        AtlasPartSlot.LIP_SHOCKED to AtlasSlotBox(1580f, 790f, 300f, 150f),

        // Band 3 (1024..1536): Dual-Side Arms, Legs & Feet
        AtlasPartSlot.R_UPPER_ARM to AtlasSlotBox(24f, 1070f, 184f, 420f),
        AtlasPartSlot.L_UPPER_ARM to AtlasSlotBox(220f, 1070f, 184f, 420f),
        AtlasPartSlot.R_LOWER_ARM to AtlasSlotBox(420f, 1070f, 184f, 420f),
        AtlasPartSlot.L_LOWER_ARM to AtlasSlotBox(616f, 1070f, 184f, 420f),
        AtlasPartSlot.R_UPPER_LEG to AtlasSlotBox(824f, 1070f, 194f, 420f),
        AtlasPartSlot.L_UPPER_LEG to AtlasSlotBox(1030f, 1070f, 194f, 420f),
        AtlasPartSlot.R_LOWER_LEG to AtlasSlotBox(1240f, 1070f, 188f, 420f),
        AtlasPartSlot.L_LOWER_LEG to AtlasSlotBox(1440f, 1070f, 188f, 420f),
        AtlasPartSlot.R_FOOT to AtlasSlotBox(1648f, 1180f, 184f, 280f),
        AtlasPartSlot.L_FOOT to AtlasSlotBox(1844f, 1180f, 184f, 280f),

        // Band 4 (1536..2048): Dual-Side Hands & Props
        AtlasPartSlot.HAND_OPEN to AtlasSlotBox(30f, 1580f, 295f, 410f),
        AtlasPartSlot.L_HAND_OPEN to AtlasSlotBox(350f, 1580f, 295f, 410f),
        AtlasPartSlot.HAND_FIST to AtlasSlotBox(675f, 1580f, 295f, 410f),
        AtlasPartSlot.HAND_POINT to AtlasSlotBox(1000f, 1580f, 295f, 410f),
        AtlasPartSlot.PROP_HAND_L to AtlasSlotBox(1325f, 1580f, 325f, 410f),
        AtlasPartSlot.PROP_HAND_R to AtlasSlotBox(1680f, 1580f, 340f, 410f)
    )

    val STUDIO_V1_SLOT_ID_MAP: Map<AtlasPartSlot, String> = linkedMapOf(
        AtlasPartSlot.HEAD to "slot_head",
        AtlasPartSlot.NECK to "slot_neck",
        AtlasPartSlot.CHEST_BODY to "slot_torso",
        AtlasPartSlot.HAIR_FRONT to "slot_hair_front",
        AtlasPartSlot.EAR to "slot_ear",
        AtlasPartSlot.HAIR_BACK to "slot_hair_back",
        AtlasPartSlot.ACCESSORY to "slot_accessory_head",
        AtlasPartSlot.ACCESSORY_BODY to "slot_accessory_body",
        AtlasPartSlot.EYE_WHITE to "slot_eye_white",
        AtlasPartSlot.EYEBALL to "slot_eyeball",
        AtlasPartSlot.EYELID to "slot_eyelid",
        AtlasPartSlot.BROW_IDLE to "slot_brow_neutral",
        AtlasPartSlot.BROW_HAPPY to "slot_brow_happy",
        AtlasPartSlot.BROW_ANGRY to "slot_brow_angry",
        AtlasPartSlot.BROW_SCARED to "slot_brow_scared",
        AtlasPartSlot.LIP_IDLE to "slot_lip_neutral",
        AtlasPartSlot.LIP_HAPPY to "slot_lip_happy",
        AtlasPartSlot.LIP_ANGRY to "slot_lip_angry",
        AtlasPartSlot.LIP_SCARED to "slot_lip_scared",
        AtlasPartSlot.LIP_SHOCKED to "slot_lip_shock",
        AtlasPartSlot.R_UPPER_ARM to "slot_arm_upper",
        AtlasPartSlot.L_UPPER_ARM to "slot_l_arm_upper",
        AtlasPartSlot.R_LOWER_ARM to "slot_arm_lower",
        AtlasPartSlot.L_LOWER_ARM to "slot_l_arm_lower",
        AtlasPartSlot.R_UPPER_LEG to "slot_leg_upper",
        AtlasPartSlot.L_UPPER_LEG to "slot_l_leg_upper",
        AtlasPartSlot.R_LOWER_LEG to "slot_leg_lower",
        AtlasPartSlot.L_LOWER_LEG to "slot_l_leg_lower",
        AtlasPartSlot.R_FOOT to "slot_foot",
        AtlasPartSlot.L_FOOT to "slot_l_foot",
        AtlasPartSlot.HAND_OPEN to "slot_hand_open",
        AtlasPartSlot.L_HAND_OPEN to "slot_l_hand_open",
        AtlasPartSlot.HAND_FIST to "slot_hand_fist",
        AtlasPartSlot.HAND_POINT to "slot_hand_point",
        AtlasPartSlot.PROP_HAND_L to "slot_prop_hand_l",
        AtlasPartSlot.PROP_HAND_R to "slot_prop_hand_r"
    )

    val OFFICIAL_FC_SLOT_ID_MAP: Map<AtlasPartSlot, String> by lazy {
        AtlasPartSlot.officialEntries.associateWith { "slot_${it.id}" }
    }

    /** Bidirectional dual-side mirror pairs for 1-tap Mirror in Atlas Pro Tools. */
    val ATLAS_MIRROR_PAIRS: Map<AtlasPartSlot, AtlasPartSlot> = linkedMapOf(
        AtlasPartSlot.R_UPPER_ARM to AtlasPartSlot.L_UPPER_ARM,
        AtlasPartSlot.L_UPPER_ARM to AtlasPartSlot.R_UPPER_ARM,
        AtlasPartSlot.R_LOWER_ARM to AtlasPartSlot.L_LOWER_ARM,
        AtlasPartSlot.L_LOWER_ARM to AtlasPartSlot.R_LOWER_ARM,
        AtlasPartSlot.R_UPPER_LEG to AtlasPartSlot.L_UPPER_LEG,
        AtlasPartSlot.L_UPPER_LEG to AtlasPartSlot.R_UPPER_LEG,
        AtlasPartSlot.R_LOWER_LEG to AtlasPartSlot.L_LOWER_LEG,
        AtlasPartSlot.L_LOWER_LEG to AtlasPartSlot.R_LOWER_LEG,
        AtlasPartSlot.R_FOOT to AtlasPartSlot.L_FOOT,
        AtlasPartSlot.L_FOOT to AtlasPartSlot.R_FOOT,
        AtlasPartSlot.HAND_OPEN to AtlasPartSlot.L_HAND_OPEN,
        AtlasPartSlot.L_HAND_OPEN to AtlasPartSlot.HAND_OPEN,
        AtlasPartSlot.PROP_HAND_R to AtlasPartSlot.PROP_HAND_L,
        AtlasPartSlot.PROP_HAND_L to AtlasPartSlot.PROP_HAND_R
    )

    private val aliasToSlot: Map<String, AtlasPartSlot> by lazy {
        val m = LinkedHashMap<String, AtlasPartSlot>()
        for (slot in AtlasPartSlot.entries) {
            m[slot.id] = slot
            m["slot_${slot.id}"] = slot
            m[slot.shortCode.lowercase()] = slot
        }
        for ((slot, studioId) in STUDIO_V1_SLOT_ID_MAP) {
            m[studioId] = slot
            m[studioId.removePrefix("slot_")] = slot
        }
        // Extra common synonyms (neutral<->idle, shock<->shocked, torso<->chest_body, foot/arm/leg aliases)
        m["torso"] = AtlasPartSlot.CHEST_BODY
        m["slot_torso"] = AtlasPartSlot.CHEST_BODY
        m["chest"] = AtlasPartSlot.CHEST_BODY
        m["accessory_head"] = AtlasPartSlot.ACCESSORY
        m["slot_accessory_head"] = AtlasPartSlot.ACCESSORY
        m["brow_neutral"] = AtlasPartSlot.BROW_IDLE
        m["slot_brow_neutral"] = AtlasPartSlot.BROW_IDLE
        m["lip_neutral"] = AtlasPartSlot.LIP_IDLE
        m["slot_lip_neutral"] = AtlasPartSlot.LIP_IDLE
        m["lip_shock"] = AtlasPartSlot.LIP_SHOCKED
        m["slot_lip_shock"] = AtlasPartSlot.LIP_SHOCKED
        m["arm_upper"] = AtlasPartSlot.R_UPPER_ARM
        m["slot_arm_upper"] = AtlasPartSlot.R_UPPER_ARM
        m["arm_lower"] = AtlasPartSlot.R_LOWER_ARM
        m["slot_arm_lower"] = AtlasPartSlot.R_LOWER_ARM
        m["leg_upper"] = AtlasPartSlot.R_UPPER_LEG
        m["slot_leg_upper"] = AtlasPartSlot.R_UPPER_LEG
        m["leg_lower"] = AtlasPartSlot.R_LOWER_LEG
        m["slot_leg_lower"] = AtlasPartSlot.R_LOWER_LEG
        m["foot"] = AtlasPartSlot.R_FOOT
        m["slot_foot"] = AtlasPartSlot.R_FOOT
        m["l_arm_upper"] = AtlasPartSlot.L_UPPER_ARM
        m["l_arm_lower"] = AtlasPartSlot.L_LOWER_ARM
        m["l_leg_upper"] = AtlasPartSlot.L_UPPER_LEG
        m["l_leg_lower"] = AtlasPartSlot.L_LOWER_LEG
        m
    }

    fun resolveSlotFromAnyId(rawId: String?): AtlasPartSlot? {
        if (rawId.isNullOrBlank()) return null
        return aliasToSlot[rawId.trim().lowercase()]
    }

    fun slotIdForSchema(slot: AtlasPartSlot, schema: AtlasSchemaType): String = when (schema) {
        AtlasSchemaType.STUDIO_V1_36 -> STUDIO_V1_SLOT_ID_MAP[slot] ?: "slot_${slot.id}"
        AtlasSchemaType.OFFICIAL_FC_30 -> OFFICIAL_FC_SLOT_ID_MAP[slot] ?: "slot_${slot.id}"
    }

    fun slotsForSchema(schema: AtlasSchemaType): List<AtlasPartSlot> = when (schema) {
        AtlasSchemaType.STUDIO_V1_36 -> AtlasPartSlot.entries
        AtlasSchemaType.OFFICIAL_FC_30 -> AtlasPartSlot.officialEntries
    }

    fun boxForSlot(
        slot: AtlasPartSlot,
        schema: AtlasSchemaType,
        customBoxes: Map<String, AtlasSlotBox> = emptyMap()
    ): AtlasSlotBox {
        // Check explicit custom boxes by either canonical id or studio_v1 id
        customBoxes[slot.id]?.let { return it }
        customBoxes["slot_${slot.id}"]?.let { return it }
        STUDIO_V1_SLOT_ID_MAP[slot]?.let { sid ->
            customBoxes[sid]?.let { return it }
            customBoxes[sid.removePrefix("slot_")]?.let { return it }
        }
        return if (schema == AtlasSchemaType.STUDIO_V1_36) {
            STUDIO_V1_BOXES[slot] ?: AtlasSlotBox(slot.u0 * 2048f, slot.v0 * 2048f, slot.widthU * 2048f, slot.heightV * 2048f)
        } else {
            AtlasSlotBox(slot.u0 * 2048f, slot.v0 * 2048f, slot.widthU * 2048f, slot.heightV * 2048f)
        }
    }

    /**
     * Auto-detects whether an SVG atlas uses `official_fc` (30-slot) or `studio_v1` (36-slot dual-side).
     * Explicit `official_fc` markers (`slot_chest_body`, `slot_l_upper_arm`, `slot_brow_idle`, `slot_lip_idle`)
     * select `OFFICIAL_FC_30`; `studio_v1` markers (`slot_torso`, `slot_arm_upper`, `slot_brow_neutral`,
     * `slot_lip_neutral`, `slot_l_hand_open`, `slot_l_foot`, `data-schema="studio_v1"`) select `STUDIO_V1_36`.
     */
    fun detectSchemaFromSvg(svgContent: String?): AtlasSchemaType {
        if (svgContent.isNullOrBlank()) return AtlasSchemaType.OFFICIAL_FC_30
        val lower = svgContent.lowercase()
        if (lower.contains("data-schema=\"studio_v1\"") || lower.contains("data-schema='studio_v1'")) {
            return AtlasSchemaType.STUDIO_V1_36
        }
        val officialMarkers = listOf(
            "slot_chest_body", "slot_l_upper_arm", "slot_brow_idle", "slot_lip_idle"
        )
        val studioMarkers = listOf(
            "slot_torso", "slot_arm_upper", "slot_l_arm_upper", "slot_brow_neutral",
            "slot_lip_neutral", "slot_lip_shock", "slot_l_hand_open", "slot_l_foot",
            "slot_accessory_head", "slot_accessory_body"
        )
        val officialHits = officialMarkers.count { lower.contains(it) }
        val studioHits = studioMarkers.count { lower.contains(it) }
        return when {
            officialHits > 0 && officialHits >= studioHits -> AtlasSchemaType.OFFICIAL_FC_30
            studioHits > 0 -> AtlasSchemaType.STUDIO_V1_36
            else -> AtlasSchemaType.OFFICIAL_FC_30
        }
    }

    fun hitTestStudioV1(px: Float, py: Float): AtlasPartSlot? =
        STUDIO_V1_BOXES.entries.firstOrNull { (_, box) -> box.containsPx(px, py) }?.key

    /**
     * Resolves a dedicated unflipped Left slot if present, otherwise falls back to mirroring the Right slot.
     * Returns `Pair(resolvedSlot, shouldMirrorX)`.
     */
    fun <T : Any> resolveDualSidePart(
        parts: Map<AtlasPartSlot, T>,
        leftSlot: AtlasPartSlot,
        rightSlot: AtlasPartSlot,
        requestLeft: Boolean
    ): Pair<T?, Boolean> {
        if (!requestLeft) {
            return (parts[rightSlot] ?: parts[leftSlot]) to false
        }
        val dedicatedLeft = parts[leftSlot]
        if (dedicatedLeft != null) {
            return dedicatedLeft to false
        }
        val rightFallback = parts[rightSlot]
        return if (rightFallback != null) rightFallback to true else null to false
    }
}

data class AtlasPartPlacement(
    val slotId: String,
    val partImagePath: String? = null,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val svgInline: String? = null
)

data class SpriteAtlasRigConfig(
    val poseTemplate: AtlasPoseTemplate = AtlasPoseTemplate.THREE_QUARTER_FRONT,
    val resolutionPx: Int = 2048,
    val textureName: String = "CustomHero",
    val renderMode: String = "PNG", // "PNG" or "SVG"
    val importedFullSheetPath: String? = null,
    val inlineAtlasSvg: String? = null,
    val placements: Map<String, AtlasPartPlacement> = emptyMap(),
    val metadataJsonPath: String? = null,
    val faceBakedInHead: Boolean = false,
    val schemaType: String = AtlasSchemaType.OFFICIAL_FC_30.id,
    val rigFit: RigFitConfig = RigFitConfig(),
    val slotBoxes: Map<String, AtlasSlotBox> = emptyMap(),
    val angleAtlasPaths: Map<String, String> = emptyMap(),
    val angleInlineSvgs: Map<String, String> = emptyMap()
) {
    val resolvedSchema: AtlasSchemaType
        get() = AtlasSchemaType.fromId(schemaType)

    fun placementFor(slot: AtlasPartSlot): AtlasPartPlacement =
        placements[slot.id] ?: AtlasPartPlacement(slotId = slot.id)

    fun isSlotVisible(slot: AtlasPartSlot): Boolean = placements[slot.id]?.visible ?: true
    fun isSlotLocked(slot: AtlasPartSlot): Boolean = placements[slot.id]?.locked ?: false
    val isSvgMode: Boolean
        get() = renderMode.equals("SVG", ignoreCase = true) ||
            importedFullSheetPath?.endsWith(".svg", ignoreCase = true) == true ||
            !inlineAtlasSvg.isNullOrBlank() ||
            angleAtlasPaths.values.any { it.endsWith(".svg", ignoreCase = true) }

    val hasMultiAngleAtlases: Boolean
        get() = angleAtlasPaths.values.count { it.isNotBlank() } >= 2

    fun resolveAtlasPathFor(
        orientation: CharacterOrientation,
        fallbackPath: String? = importedFullSheetPath
    ): String? {
        angleAtlasPaths[orientation.name]?.takeIf { it.isNotBlank() }?.let { return it }
        val base = fallbackPath?.takeIf { it.isNotBlank() } ?: importedFullSheetPath
        if (!base.isNullOrBlank() && base.startsWith("asset://characters/hd_kaito_cyberrunner/")) {
            val fileName = when (orientation) {
                CharacterOrientation.FRONT -> "atlas.svg"
                CharacterOrientation.THREE_QUARTER_FRONT -> "atlas_34_front.svg"
                CharacterOrientation.SIDE -> "atlas_side.svg"
                CharacterOrientation.THREE_QUARTER_BACK -> "atlas_34_back.svg"
                CharacterOrientation.BACK -> "atlas_back.svg"
            }
            return "asset://characters/hd_kaito_cyberrunner/$fileName"
        }
        return base
    }

    fun resolveInlineSvgFor(orientation: CharacterOrientation): String? {
        angleInlineSvgs[orientation.name]?.takeIf { it.isNotBlank() }?.let { return it }
        return if (poseTemplate.defaultOrientation == orientation) inlineAtlasSvg else null
    }

    fun withAngleAtlas(
        orientation: CharacterOrientation,
        path: String?,
        inlineSvg: String? = null
    ): SpriteAtlasRigConfig {
        val nextPaths = LinkedHashMap(angleAtlasPaths)
        if (!path.isNullOrBlank()) {
            nextPaths[orientation.name] = path
        }
        val nextSvgs = LinkedHashMap(angleInlineSvgs)
        if (!inlineSvg.isNullOrBlank()) {
            nextSvgs[orientation.name] = inlineSvg
        }
        return copy(
            poseTemplate = AtlasPoseTemplate.fromOrientation(orientation),
            importedFullSheetPath = path ?: importedFullSheetPath,
            inlineAtlasSvg = inlineSvg ?: if (path == importedFullSheetPath) this.inlineAtlasSvg else null,
            angleAtlasPaths = nextPaths,
            angleInlineSvgs = nextSvgs
        )
    }
}

/**
 * Clean, human-readable FrameCraft Character Code Format (.fcchar.json) schema v1.
 * Enables artists and developers to author, copy/paste, share, and import/export crisp
 * 30-slot (`official_fc`) or 36-slot dual-side (`studio_v1`) SVG or PNG character rigs completely offline.
 */
data class CharacterCodeSlot(
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val assetPath: String? = null,
    val svgPathData: String? = null
)

data class FrameCraftCharacterCode(
    val schemaVersion: Int = 1,
    val id: String? = null,
    val name: String = "CustomHero",
    val category: String = "DESI",
    val orientation: String = "THREE_QUARTER_FRONT",
    val poseTemplate: String = "three_quarter_front",
    val atlasSize: Int = 2048,
    val renderMode: String = "SVG",
    val atlasFile: String? = null,
    val atlasSvg: String? = null,
    val slots: Map<String, CharacterCodeSlot> = emptyMap(),
    val animations: List<String> = listOf("idle", "walk", "run", "talk1", "mth1", "mth2", "mth3", "mth4"),
    val faceBakedInHead: Boolean = false,
    val atlasSchema: String = AtlasSchemaType.OFFICIAL_FC_30.id,
    val rigFit: RigFitConfig? = null,
    val slotBoxes: Map<String, AtlasSlotBox> = emptyMap(),
    val angleAtlasFiles: Map<String, String> = emptyMap()
)

object CharacterCodeCodec {
    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }
    private val codeAdapter by lazy {
        moshi.adapter(FrameCraftCharacterCode::class.java).indent("  ")
    }
    private val atlasConfigAdapter by lazy {
        moshi.adapter(SpriteAtlasRigConfig::class.java)
    }

    fun toJson(code: FrameCraftCharacterCode): String = codeAdapter.toJson(code)

    fun fromJson(rawJson: String): FrameCraftCharacterCode? {
        if (rawJson.length > 4 * 1024 * 1024) return null
        return runCatching {
            val parsed = codeAdapter.fromJson(rawJson) ?: return null
            if (parsed.schemaVersion !in 1..2) return null
            parsed
        }.getOrNull()
    }

    fun encodeAtlasConfig(config: SpriteAtlasRigConfig): String = atlasConfigAdapter.toJson(config)
    fun decodeAtlasConfig(rawJson: String): SpriteAtlasRigConfig? =
        runCatching { atlasConfigAdapter.fromJson(rawJson) }.getOrNull()

    fun fromRigConfig(
        config: SpriteAtlasRigConfig,
        category: CharacterCategory = CharacterCategory.LATEST,
        atlasFileName: String? = null,
        inlineSvgAtlas: String? = null
    ): FrameCraftCharacterCode {
        val slotsMap = LinkedHashMap<String, CharacterCodeSlot>()
        for (slot in AtlasPartSlot.entries) {
            val p = config.placementFor(slot)
            if (!p.partImagePath.isNullOrBlank() || !p.svgInline.isNullOrBlank() ||
                !p.visible || p.locked || p.offsetX != 0f || p.offsetY != 0f ||
                p.scale != 1f || p.rotationDeg != 0f
            ) {
                slotsMap[slot.id] = CharacterCodeSlot(
                    x = p.offsetX,
                    y = p.offsetY,
                    scale = p.scale,
                    rotation = p.rotationDeg,
                    pivotX = slot.pivotU,
                    pivotY = slot.pivotV,
                    visible = p.visible,
                    locked = p.locked,
                    assetPath = p.partImagePath?.substringAfterLast('/'),
                    svgPathData = p.svgInline
                )
            }
        }
        return FrameCraftCharacterCode(
            schemaVersion = 1,
            name = config.textureName.trim().ifBlank { "CustomHero" },
            category = category.name,
            orientation = config.poseTemplate.defaultOrientation.name,
            poseTemplate = config.poseTemplate.id,
            atlasSize = if (config.resolutionPx >= 4096) 4096 else 2048,
            renderMode = if (config.isSvgMode || !inlineSvgAtlas.isNullOrBlank()) "SVG" else "PNG",
            atlasFile = atlasFileName,
            atlasSvg = inlineSvgAtlas ?: config.inlineAtlasSvg,
            slots = slotsMap,
            animations = listOf("idle", "walk", "run", "eyeclose", "talk1", "talk2", "mth1", "mth2", "mth3", "mth4"),
            faceBakedInHead = config.faceBakedInHead,
            atlasSchema = config.schemaType,
            rigFit = config.rigFit.sanitized(),
            slotBoxes = config.slotBoxes,
            angleAtlasFiles = config.angleAtlasPaths.mapValues { it.value.substringAfterLast('/') }
        )
    }

    fun toRigConfig(
        code: FrameCraftCharacterCode,
        resolvedAtlasPath: String? = null,
        resolvedSlotPaths: Map<String, String> = emptyMap(),
        resolvedAngleAtlasPaths: Map<String, String> = emptyMap()
    ): SpriteAtlasRigConfig {
        val placements = LinkedHashMap<String, AtlasPartPlacement>()
        for ((slotId, slotData) in code.slots) {
            val validSlot = AtlasPartSlot.fromId(slotId) ?: continue
            placements[validSlot.id] = AtlasPartPlacement(
                slotId = validSlot.id,
                partImagePath = resolvedSlotPaths[validSlot.id],
                visible = slotData.visible,
                locked = slotData.locked,
                offsetX = slotData.x.coerceIn(-0.6f, 0.6f),
                offsetY = slotData.y.coerceIn(-0.6f, 0.6f),
                scale = slotData.scale.coerceIn(0.25f, 2.8f),
                rotationDeg = slotData.rotation,
                svgInline = slotData.svgPathData
            )
        }
        val pose = AtlasPoseTemplate.fromId(code.poseTemplate)
        val detectedSchema = if (code.atlasSchema.equals(AtlasSchemaType.STUDIO_V1_36.id, true)) {
            AtlasSchemaType.STUDIO_V1_36.id
        } else if (!code.atlasSvg.isNullOrBlank()) {
            AtlasSchemaEngine.detectSchemaFromSvg(code.atlasSvg).id
        } else {
            code.atlasSchema.ifBlank { AtlasSchemaType.OFFICIAL_FC_30.id }
        }
        val mergedAngles = LinkedHashMap<String, String>(resolvedAngleAtlasPaths)
        if (!resolvedAtlasPath.isNullOrBlank() && mergedAngles[pose.defaultOrientation.name].isNullOrBlank()) {
            mergedAngles[pose.defaultOrientation.name] = resolvedAtlasPath
        }
        return SpriteAtlasRigConfig(
            poseTemplate = pose,
            resolutionPx = if (code.atlasSize >= 4096) 4096 else 2048,
            textureName = code.name.trim().ifBlank { "CustomHero" },
            renderMode = if (code.renderMode.equals("SVG", ignoreCase = true)) "SVG" else "PNG",
            importedFullSheetPath = resolvedAtlasPath,
            inlineAtlasSvg = code.atlasSvg,
            placements = placements,
            faceBakedInHead = code.faceBakedInHead,
            schemaType = detectedSchema,
            rigFit = (code.rigFit ?: RigFitConfig()).sanitized(),
            slotBoxes = code.slotBoxes,
            angleAtlasPaths = mergedAngles
        )
    }
}
