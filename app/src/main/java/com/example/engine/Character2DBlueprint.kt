package com.example.engine

/**
 * Reusable Data-Driven 2D Character Blueprint System.
 *
 * Separating anatomy, facial structure, hairstyle, outfit, proportions, and studio color ramps
 * into pure immutable data classes makes building new 2D characters (different ages, genders,
 * ethnicities, hairstyles, outfits, or body types) effortless—just define or `.copy(...)` a
 * [Character2DBlueprint] without duplicating any 5-view turnaround vector rendering code.
 */
enum class HairStyle2D {
    SIDE_PART_WAVE,
    SHORT_CROP,
    BOB_CUT,
    PONYTAIL,
    CURLY_VOLUMINOUS
}

enum class TopGarment2D {
    INDIAN_KURTA,
    TSHIRT,
    COLLARED_SHIRT,
    JACKET
}

enum class BottomGarment2D {
    STRAIGHT_JEANS,
    TROUSERS,
    SHORTS
}

enum class ShoeStyle2D {
    CASUAL_SNEAKER,
    FORMAL_SHOE,
    SANDAL
}

/**
 * Parametric facial proportions in rig units (scale = 1.0).
 * All 5 turnaround orientations derive their facial contours & landmarks from these metrics.
 */
data class FaceStructureSpec(
    val headDropY: Float = 3.1f,
    val cheekWidth: Float = 15.6f,
    val cheekFullness: Float = 1.0f,
    val jawSoftness: Float = 1.0f,
    val chinY: Float = -4.6f,
    val eyeY: Float = -25.0f,
    val eyeSpacing: Float = 7.30f,
    val eyeRx: Float = 4.58f,
    val eyeRy: Float = 2.98f,
    val irisRadiusRatio: Float = 0.94f,
    val pupilRadiusRatio: Float = 0.43f,
    val browY: Float = -30.2f,
    val browThickness: Float = 1.84f,
    val browArchHeight: Float = 0.52f,
    val noseY: Float = -18.4f,
    val noseWidth: Float = 2.40f,
    val noseProtrusionSide: Float = 3.6f,
    val mouthY: Float = -12.9f,
    val mouthHalfWidth: Float = 4.45f,
    val smileDepth: Float = 0.56f,
    val earRx: Float = 2.65f,
    val earRy: Float = 4.25f,
    val earY: Float = -23.0f
)

data class HairStyleSpec(
    val style: HairStyle2D = HairStyle2D.SIDE_PART_WAVE,
    val crownTopY: Float = -53.2f,
    val partOffsetX: Float = -10.5f,
    val volumeScale: Float = 1.0f,
    val sideburnLength: Float = 1.0f,
    val napeBottomY: Float = -9.6f
)

data class OutfitSpec(
    val topStyle: TopGarment2D = TopGarment2D.INDIAN_KURTA,
    val bottomStyle: BottomGarment2D = BottomGarment2D.STRAIGHT_JEANS,
    val shoeStyle: ShoeStyle2D = ShoeStyle2D.CASUAL_SNEAKER,
    val sleeveLengthRatio: Float = 0.62f,
    val tunicHemY: Float = 31.0f,
    val hasMandarinCollar: Boolean = true,
    val hasPlacketEmbroidery: Boolean = true,
    val hasSideSlits: Boolean = true,
    val buttonCount: Int = 3
)

data class BodyProportionsSpec(
    val shoulderHalfFront: Float = 21.5f,
    val chestHalfFront: Float = 17.6f,
    val hemHalfFront: Float = 19.0f,
    val upperArmLen: Float = 26.4f,
    val lowerArmLen: Float = 24.2f,
    val thighLen: Float = 31.0f,
    val calfLen: Float = 33.0f,
    val upperArmTopW: Float = 10.8f,
    val upperArmBotW: Float = 7.6f,
    val forearmTopW: Float = 7.6f,
    val forearmBotW: Float = 5.4f,
    val thighTopW: Float = 15.4f,
    val thighBotW: Float = 12.8f,
    val calfTopW: Float = 12.8f,
    val calfBotW: Float = 11.2f
)

data class Character2DPalette(
    // Calibrated warm Indian wheatish-bronze studio skin ramp matching Row 1 reference
    val skinHighlight: Long = 0xFFD99E78L,
    val skinLight: Long = 0xFFCE8F69L,
    val skinMid: Long = 0xFFB87854L,
    val skinShadow: Long = 0xFF945A3CL,
    val skinDeep: Long = 0xFF744229L,
    val skinBlush: Long = 0x34BC634AL,
    val skinEdge: Long = 0x28623620L,
    val lipLine: Long = 0xB88B4B38L,
    val lipFill: Long = 0x42AE604BL,
    val lipLowerGlow: Long = 0x46E6B290L,
    // Expressive warm eyes & natural feathered brows
    val scleraLight: Long = 0xFFF7F2EDL,
    val scleraShade: Long = 0xFFD8C8BDL,
    val irisGlow: Long = 0xFF965E38L,
    val irisMid: Long = 0xFF5F351EL,
    val irisLimbal: Long = 0xFF2D170CL,
    val pupilColor: Long = 0xFF160E0CL,
    val lashColor: Long = 0xD62B1A14L,
    val browColor: Long = 0xD4262126L,
    // Layered hair ramp
    val hairSheen: Long = 0xFF34405DL,
    val hairHighlight: Long = 0xFF252E46L,
    val hairMid: Long = 0xFF191F2FL,
    val hairDark: Long = 0xFF0F131EL,
    val hairGroove: Long = 0x34080B12L,
    // Top garment ramp (saffron/mustard cotton kurta)
    val topLight: Long = 0xFFEAC770L,
    val topMid: Long = 0xFFD9B25BL,
    val topShadow: Long = 0xFFC29842L,
    val topDeep: Long = 0xFFA27A2EL,
    val topEdge: Long = 0x287D5A1FL,
    val topEmbroidery: Long = 0xAAA37020L,
    val topButton: Long = 0xFFF2E2B5L,
    // Bottom garment ramp (medium-blue denim jeans)
    val bottomWash: Long = 0xFF6B8EB3L,
    val bottomLight: Long = 0xFF5A7CA0L,
    val bottomMid: Long = 0xFF456487L,
    val bottomShadow: Long = 0xFF334C6AL,
    val bottomDeep: Long = 0xFF283D56L,
    val bottomSeam: Long = 0x367B9DC0L,
    val bottomEdge: Long = 0x3C1E2F42L,
    // Footwear ramp (taupe-brown casual sneakers)
    val shoeLight: Long = 0xFF7D6658L,
    val shoeMid: Long = 0xFF665145L,
    val shoeDark: Long = 0xFF4C3B31L,
    val shoeSole: Long = 0xFFD4CFC7L,
    val shoeTread: Long = 0xFF9C958CL,
    val shoeLace: Long = 0xFFE3DED6L
)

data class Character2DBlueprint(
    val id: String,
    val displayName: String,
    val face: FaceStructureSpec = FaceStructureSpec(),
    val hair: HairStyleSpec = HairStyleSpec(),
    val outfit: OutfitSpec = OutfitSpec(),
    val body: BodyProportionsSpec = BodyProportionsSpec(),
    val palette: Character2DPalette = Character2DPalette()
)

/**
 * Built-in catalog of ready-to-use parametric 2D character blueprints.
 * New characters can be created in a few lines by copying [DEFAULT_INDIAN_BOY]
 * and overriding face, hair, outfit, body, or palette fields.
 */
object Character2DBlueprints {
    val DEFAULT_INDIAN_BOY = Character2DBlueprint(
        id = "indian_boy_kurta_v1",
        displayName = "Aarav (Kurta & Jeans)"
    )

    /**
     * Quick helper for creating custom future 2D characters from any skin/hair/garment palette
     * and facial/body overrides while keeping 5-view turnaround alignment intact.
     */
    fun createCustom(
        id: String,
        displayName: String,
        face: FaceStructureSpec = DEFAULT_INDIAN_BOY.face,
        hair: HairStyleSpec = DEFAULT_INDIAN_BOY.hair,
        outfit: OutfitSpec = DEFAULT_INDIAN_BOY.outfit,
        body: BodyProportionsSpec = DEFAULT_INDIAN_BOY.body,
        palette: Character2DPalette = DEFAULT_INDIAN_BOY.palette
    ): Character2DBlueprint = Character2DBlueprint(
        id = id,
        displayName = displayName,
        face = face,
        hair = hair,
        outfit = outfit,
        body = body,
        palette = palette
    )
}
