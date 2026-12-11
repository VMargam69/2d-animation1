package com.example.engine

import android.graphics.Bitmap
import android.util.LruCache
import com.example.model.SceneParticleType
import com.example.model.SceneVfxConfig
import com.example.model.WeatherParticleConfig
import com.example.model.WeatherParticleStyle
import com.example.model.WorldCustomAssetKind
import com.example.model.WorldCustomLayer
import com.example.model.WorldCustomLayerPlane
import com.example.model.WorldLayerAnimType

enum class WorldStoryPackCategory(
    val displayName: String,
    val shortLabel: String,
    val accentHex: String
) {
    VILLAGE("Village & Homes", "Village", "#F59E0B"),
    VEHICLES("Vehicles", "Vehicles", "#38BDF8"),
    ANIMALS("Animals & Birds", "Animals", "#34D399"),
    TEMPLE_FX("Temple & FX", "Temple/FX", "#FB7185"),
    NATURE_CRAFT("Sacred & Nature", "Nature", "#A78BFA")
}

data class WorldStoryPackPreset(
    val id: String,
    val name: String,
    val category: WorldStoryPackCategory,
    val defaultPlane: WorldCustomLayerPlane,
    val defaultY: Float,
    val defaultScale: Float,
    val defaultWindSway: Float = 0f,
    val defaultAnimType: WorldLayerAnimType = WorldLayerAnimType.STATIC,
    val defaultAnimSpeed: Float = 0.6f,
    val keywords: String = ""
)

data class WorldParticleQuickPreset(
    val id: String,
    val name: String,
    val svgId: String,
    val accentHex: String,
    val particleType: SceneParticleType? = null,
    val weatherStyle: WeatherParticleStyle? = null
) {
    fun isActiveIn(vfx: SceneVfxConfig): Boolean = when {
        particleType != null -> vfx.particleType == particleType
        weatherStyle != null -> vfx.weatherConfig.enabled && vfx.weatherConfig.style == weatherStyle
        else -> false
    }

    fun toggleIn(vfx: SceneVfxConfig): SceneVfxConfig = when {
        particleType != null -> {
            val active = vfx.particleType == particleType
            vfx.copy(
                particleType = if (active) SceneParticleType.NONE else particleType,
                particleIntensity = if (!active && vfx.particleIntensity < 0.2f) 0.68f else vfx.particleIntensity
            )
        }
        weatherStyle != null -> {
            val active = vfx.weatherConfig.enabled && vfx.weatherConfig.style == weatherStyle
            vfx.copy(
                weatherConfig = if (active) {
                    vfx.weatherConfig.copy(enabled = false, style = WeatherParticleStyle.NONE)
                } else {
                    WeatherParticleConfig(
                        enabled = true,
                        style = weatherStyle,
                        density = 0.65f,
                        windSpeed = 0.45f,
                        opacity = 0.82f
                    )
                }
            )
        }
        else -> vfx
    }
}

/**
 * Unified 66-asset Realistic 2D World Story Pack Catalog + 6 Live Particle Quick Presets.
 *
 * Every asset has a dedicated multi-gradient AndroidSVG 1.4 vector illustration used for BOTH:
 * - Instant cached 128px Visual Thumbnail Cards inside the VFX Dock (`Packs` tab)
 * - Razor-sharp 1280px+ 2D Parallax World Layers on the live animation stage & 4K export
 */
object WorldStoryPackCatalog {

    private val thumbnailCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    val liveParticlePresets: List<WorldParticleQuickPreset> = listOf(
        WorldParticleQuickPreset("p_rain", "Rain", "vfx_rain", "#38BDF8", particleType = SceneParticleType.RAIN),
        WorldParticleQuickPreset("p_petals", "Petals", "vfx_petals", "#F472B6", particleType = SceneParticleType.PETALS),
        WorldParticleQuickPreset("p_fireflies", "Fireflies", "vfx_fireflies", "#FACC15", particleType = SceneParticleType.FIREFLIES),
        WorldParticleQuickPreset("p_snow", "Snow", "vfx_snow", "#E0F2FE", particleType = SceneParticleType.SNOW),
        WorldParticleQuickPreset("p_leaves", "Leaves", "vfx_leaves", "#F97316", weatherStyle = WeatherParticleStyle.FALLING_LEAVES),
        WorldParticleQuickPreset("p_sparks", "Sparks", "vfx_sparks", "#FB923C", weatherStyle = WeatherParticleStyle.FIRE_SPARKS)
    )

    val presets: List<WorldStoryPackPreset> = listOf(
        // -------------------- VILLAGE & HOMES (24) --------------------
        WorldStoryPackPreset("village_house", "Village House", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.56f, 0.62f, keywords = "hut home mud cottage"),
        WorldStoryPackPreset("chai_stall", "Chai Stall", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.66f, 0.54f, keywords = "tea shop tapri kettle"),
        WorldStoryPackPreset("village_well", "Village Well", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.62f, 0.48f, keywords = "kuan water bucket"),
        WorldStoryPackPreset("handpump", "Handpump", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.70f, 0.42f, keywords = "chapakal water tap"),
        WorldStoryPackPreset("charpai", "Charpai", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.73f, 0.44f, keywords = "cot khatiya bed"),
        WorldStoryPackPreset("mitti_chulha", "Mitti Chulha", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.74f, 0.36f, keywords = "stove clay cooking pot"),
        WorldStoryPackPreset("campfire", "Campfire", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.74f, 0.36f, defaultAnimType = WorldLayerAnimType.PULSE, defaultAnimSpeed = 1.4f, keywords = "bonfire fire wood"),
        WorldStoryPackPreset("village_arch", "Village Arch", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.54f, 0.64f, keywords = "gate entrance toran"),
        WorldStoryPackPreset("stairs", "Stone Stairs", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.74f, 0.48f, keywords = "ghat steps"),
        WorldStoryPackPreset("pond_water", "Village Pond", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.72f, 0.68f, keywords = "lake lotus water"),
        WorldStoryPackPreset("wooden_fence", "Wooden Fence", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.72f, 0.52f, keywords = "farm railing"),
        WorldStoryPackPreset("village_road", "Village Road", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.74f, 0.72f, keywords = "path lane dirt"),
        WorldStoryPackPreset("cart_wheel", "Cart Wheel", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.72f, 0.34f, keywords = "gear chakra wooden"),
        WorldStoryPackPreset("river_boat", "River Boat", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.74f, 0.50f, defaultAnimType = WorldLayerAnimType.FLOAT_BOB, defaultAnimSpeed = 0.7f, keywords = "nauka canoe oar"),
        WorldStoryPackPreset("grass_patch", "Grass Patch", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.FOREGROUND, 0.84f, 0.44f, defaultWindSway = 0.55f, keywords = "meadow bush foliage"),
        WorldStoryPackPreset("lamp_post", "Lamp Post", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.60f, 0.52f, keywords = "street light lantern"),
        WorldStoryPackPreset("signboard", "Signboard", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.68f, 0.42f, keywords = "direction board wooden"),
        WorldStoryPackPreset("haystack", "Haystack", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.66f, 0.46f, keywords = "straw farm harvest"),
        WorldStoryPackPreset("school_desk", "School Desk", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.72f, 0.42f, keywords = "bench classroom study"),
        WorldStoryPackPreset("paddy_field", "Paddy Crop", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.FOREGROUND, 0.82f, 0.50f, defaultWindSway = 0.65f, keywords = "rice harvest farm"),
        WorldStoryPackPreset("tulasi_chaura", "Tulsi Chaura", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.69f, 0.40f, keywords = "courtyard holy basil"),
        WorldStoryPackPreset("village_bridge", "Bamboo Bridge", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.70f, 0.62f, keywords = "river crossing footbridge"),
        WorldStoryPackPreset("market_tent", "Market Stall", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.MIDGROUND, 0.62f, 0.58f, keywords = "bazaar haat fruit shop"),
        WorldStoryPackPreset("panchayat_bench", "Stone Bench", WorldStoryPackCategory.VILLAGE, WorldCustomLayerPlane.STAGE, 0.73f, 0.44f, keywords = "panchayat seat park"),

        // -------------------- VEHICLES (8) --------------------
        WorldStoryPackPreset("bullock_cart", "Bullock Cart", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.70f, 0.56f, keywords = "bailgadi farm wagon"),
        WorldStoryPackPreset("auto_rickshaw", "Auto Rickshaw", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.70f, 0.52f, keywords = "tuk tuk tempo taxi"),
        WorldStoryPackPreset("tractor", "Farm Tractor", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.68f, 0.56f, keywords = "farming red vehicle"),
        WorldStoryPackPreset("bicycle", "Bicycle", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.72f, 0.44f, keywords = "cycle ride"),
        WorldStoryPackPreset("village_jeep", "Village Jeep", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.70f, 0.54f, keywords = "suv car offroad"),
        WorldStoryPackPreset("scooter", "Classic Scooter", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.72f, 0.44f, keywords = "bike vespa moped"),
        WorldStoryPackPreset("train_engine", "Express Engine", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.MIDGROUND, 0.64f, 0.62f, keywords = "railway locomotive"),
        WorldStoryPackPreset("wooden_thela", "Push Cart", WorldStoryPackCategory.VEHICLES, WorldCustomLayerPlane.STAGE, 0.72f, 0.48f, keywords = "thela fruit vendor"),

        // -------------------- ANIMALS & BIRDS (8) --------------------
        WorldStoryPackPreset("desi_cow", "Desi Cow", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.70f, 0.46f, keywords = "gai cattle farm"),
        WorldStoryPackPreset("village_dog", "Village Dog", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.74f, 0.34f, keywords = "puppy pet indie"),
        WorldStoryPackPreset("story_bird", "Story Bird", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.MIDGROUND, 0.44f, 0.30f, defaultAnimType = WorldLayerAnimType.FLOAT_BOB, defaultAnimSpeed = 0.9f, keywords = "parrot green tropical"),
        WorldStoryPackPreset("elephant", "Royal Elephant", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.66f, 0.58f, keywords = "hathi jungle festival"),
        WorldStoryPackPreset("peacock", "Peacock", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.70f, 0.44f, keywords = "mor feather bird"),
        WorldStoryPackPreset("village_goat", "Village Goat", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.73f, 0.36f, keywords = "bakri farm animal"),
        WorldStoryPackPreset("white_horse", "Story Horse", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.68f, 0.50f, keywords = "ghoda royal steed"),
        WorldStoryPackPreset("monkey", "Playful Monkey", WorldStoryPackCategory.ANIMALS, WorldCustomLayerPlane.STAGE, 0.72f, 0.34f, keywords = "bandar panchatantra"),

        // -------------------- TEMPLE, MYTH & FX (12) --------------------
        WorldStoryPackPreset("mandir_tower", "Mandir Tower", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.MIDGROUND, 0.50f, 0.68f, keywords = "temple shikhara shrine"),
        WorldStoryPackPreset("temple_bell", "Temple Bell", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.FOREGROUND, 0.22f, 0.36f, defaultWindSway = 0.45f, keywords = "ghanta brass hanging"),
        WorldStoryPackPreset("divine_sword", "Divine Sword", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.STAGE, 0.56f, 0.40f, defaultAnimType = WorldLayerAnimType.FLOAT_BOB, defaultAnimSpeed = 0.8f, keywords = "talwar khanda weapon"),
        WorldStoryPackPreset("royal_throne", "Royal Throne", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.STAGE, 0.66f, 0.54f, keywords = "sinhasan king palace"),
        WorldStoryPackPreset("emotion_icon", "Emotion Burst", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.FOREGROUND, 0.34f, 0.28f, defaultAnimType = WorldLayerAnimType.PULSE, defaultAnimSpeed = 1.6f, keywords = "comic shock exclamation"),
        WorldStoryPackPreset("divine_halo", "Divine Halo", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.MIDGROUND, 0.44f, 0.44f, defaultAnimType = WorldLayerAnimType.SPIN, defaultAnimSpeed = 0.35f, keywords = "chakra aura sun glow"),
        WorldStoryPackPreset("lightning", "Lightning Bolt", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.SKY, 0.32f, 0.48f, defaultAnimType = WorldLayerAnimType.PULSE, defaultAnimSpeed = 2.0f, keywords = "thunder storm electric"),
        WorldStoryPackPreset("dust_puff", "Dust Puff", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.FOREGROUND, 0.76f, 0.36f, keywords = "smoke cloud impact"),
        WorldStoryPackPreset("waterfall", "Waterfall", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.FAR_HORIZON, 0.52f, 0.68f, keywords = "cascade river mountain"),
        WorldStoryPackPreset("trishul", "Golden Trishul", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.STAGE, 0.58f, 0.46f, keywords = "trident shiva sacred"),
        WorldStoryPackPreset("magic_portal", "Mystic Portal", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.MIDGROUND, 0.54f, 0.52f, defaultAnimType = WorldLayerAnimType.SPIN, defaultAnimSpeed = 0.65f, keywords = "vortex fantasy magic"),
        WorldStoryPackPreset("arch_torana", "Festive Toran", WorldStoryPackCategory.TEMPLE_FX, WorldCustomLayerPlane.FOREGROUND, 0.14f, 0.66f, defaultWindSway = 0.30f, keywords = "marigold garland festival"),

        // -------------------- SACRED, POTTERY & NATURE (14) --------------------
        WorldStoryPackPreset("kalash", "Sacred Kalash", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.STAGE, 0.72f, 0.34f, keywords = "coconut mango puja"),
        WorldStoryPackPreset("clay_pot", "Clay Matka", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.STAGE, 0.74f, 0.32f, keywords = "pottery terracotta earthen"),
        WorldStoryPackPreset("diya_lamp", "Diya Lamp", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.STAGE, 0.74f, 0.28f, defaultAnimType = WorldLayerAnimType.PULSE, defaultAnimSpeed = 1.2f, keywords = "oil lamp diwali flame"),
        WorldStoryPackPreset("temple_dome", "Temple Dome", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.54f, 0.56f, keywords = "mandap pavilion architecture"),
        WorldStoryPackPreset("stone_pillar", "Carved Pillar", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.STAGE, 0.60f, 0.56f, keywords = "column palace temple"),
        WorldStoryPackPreset("mango_tree", "Mango Tree", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.52f, 0.66f, defaultWindSway = 0.35f, keywords = "aam fruit shade foliage"),
        WorldStoryPackPreset("pine_tree", "Pine Tree", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.52f, 0.62f, defaultWindSway = 0.28f, keywords = "mountain forest conifer"),
        WorldStoryPackPreset("palm_tree", "Coconut Palm", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.50f, 0.66f, defaultWindSway = 0.48f, keywords = "tropical coastal tree"),
        WorldStoryPackPreset("banyan_tree", "Banyan Tree", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.50f, 0.74f, defaultWindSway = 0.25f, keywords = "bargad village shade roots"),
        WorldStoryPackPreset("fluffy_cloud", "Fluffy Cloud", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.SKY, 0.22f, 0.44f, defaultAnimType = WorldLayerAnimType.SCROLL_LEFT, defaultAnimSpeed = 0.18f, keywords = "sky weather cumulus"),
        WorldStoryPackPreset("mossy_rock", "Mossy Rock", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.STAGE, 0.76f, 0.36f, keywords = "boulder stone nature"),
        WorldStoryPackPreset("vine_arch", "Flowering Vine", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.FOREGROUND, 0.32f, 0.62f, defaultWindSway = 0.35f, keywords = "garden creeper blossoms"),
        WorldStoryPackPreset("bamboo_grove", "Bamboo Grove", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.MIDGROUND, 0.56f, 0.62f, defaultWindSway = 0.45f, keywords = "forest green stalks"),
        WorldStoryPackPreset("sunflower_bush", "Flower Bush", WorldStoryPackCategory.NATURE_CRAFT, WorldCustomLayerPlane.FOREGROUND, 0.80f, 0.40f, defaultWindSway = 0.40f, keywords = "shrub garden marigold")
    )

    fun byId(id: String): WorldStoryPackPreset? = presets.firstOrNull { it.id == id }

    fun presetsIn(category: WorldStoryPackCategory?): List<WorldStoryPackPreset> =
        if (category == null) presets else presets.filter { it.category == category }

    fun search(query: String, category: WorldStoryPackCategory?): List<WorldStoryPackPreset> {
        val base = presetsIn(category)
        val q = query.trim().lowercase()
        if (q.isEmpty()) return base
        return base.filter { p ->
            p.name.lowercase().contains(q) ||
                p.id.lowercase().contains(q) ||
                p.keywords.lowercase().contains(q) ||
                p.category.displayName.lowercase().contains(q)
        }
    }

    fun getSvgXml(id: String): String? =
        WorldStoryPackSvgPart1.buildSvg(id) ?: WorldStoryPackSvgPart2.buildSvg(id)

    /**
     * Renders and caches a crisp 128px visual thumbnail Bitmap from the exact SVG artwork.
     */
    fun getOrRenderThumbnailBitmap(svgId: String, sizePx: Int = 128): Bitmap? {
        val key = "${svgId}_$sizePx"
        thumbnailCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val xml = getSvgXml(svgId) ?: return null
        val bmp = SvgAtlasRenderer.renderSvgStringToBitmap(xml, sizePx) ?: return null
        thumbnailCache.put(key, bmp)
        return bmp
    }

    /**
     * Builds a ready-to-spawn [WorldCustomLayer] with smart parallax plane, subtle default motion,
     * and horizontal staggering so adding multiple props spreads them cleanly across the stage.
     */
    fun createWorldLayer(
        preset: WorldStoryPackPreset,
        existingLayerCount: Int
    ): WorldCustomLayer {
        val svgXml = getSvgXml(preset.id).orEmpty()
        val xSlots = floatArrayOf(0.50f, 0.28f, 0.72f, 0.38f, 0.62f, 0.20f, 0.80f)
        val spawnX = xSlots[existingLayerCount % xSlots.size]
        return WorldCustomLayer(
            name = preset.name,
            kind = WorldCustomAssetKind.SVG,
            inlineSvgXml = svgXml,
            plane = preset.defaultPlane,
            x = spawnX,
            y = preset.defaultY,
            scale = preset.defaultScale,
            rotationDeg = 0f,
            opacity = 1.0f,
            flipHorizontal = false,
            windSwayAmount = preset.defaultWindSway,
            animType = preset.defaultAnimType,
            animSpeed = preset.defaultAnimSpeed,
            visible = true
        )
    }
}
