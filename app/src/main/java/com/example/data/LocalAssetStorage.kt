package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import com.example.engine.CharacterPackImporter
import com.example.engine.SpriteAtlasEngine
import com.example.engine.SvgAtlasRenderer
import com.example.model.AnimationScene
import com.example.model.AtlasPartSlot
import com.example.model.CharacterRigDefinition
import com.example.model.CustomRigMode
import com.example.model.MediaAssetType
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class LocalAssetStorage(private val context: Context) {

    private val assetsDir: File by lazy {
        File(context.filesDir, "offline_media_assets").apply { mkdirs() }
    }

    private val customCharactersDir: File by lazy {
        File(context.filesDir, "custom_characters").apply { mkdirs() }
    }

    private val atlasSidecarsDir: File by lazy {
        File(customCharactersDir, "sidecars").apply { mkdirs() }
    }

    companion object {
        const val THUMBNAIL_ATLAS_MAX_DIM: Int = 512
        const val PREVIEW_ATLAS_MAX_DIM: Int = 1024
        const val STAGE_ATLAS_MAX_DIM: Int = 2048
        const val BUNDLED_BG_MAX_DIM: Int = 1280
        const val EXPORT_ASSET_MAX_DIM: Int = 3840
        const val EXPORT_SVG_ATLAS_MAX_DIM: Int = 4096
    }

    /**
     * Thread-safe byte-bounded LRU cache that reports whether a [put] triggered an eviction
     * and tracks cumulative eviction count so thumbnail grids can verify zero cache-eviction
     * ping-pong loops in pure-JVM unit tests.
     */
    class BoundedByteCache<V : Any>(
        val maxBytes: Int,
        private val sizeOfValue: (V) -> Int
    ) {
        private val map = LinkedHashMap<String, V>(16, 0.75f, true)
        private val sizes = HashMap<String, Int>(16)
        private var currentBytes: Int = 0
        private var totalEvictions: Int = 0

        @Synchronized
        fun get(key: String): V? = map[key]

        /** Inserts [value] under [key] and returns true if any OTHER entry was evicted to stay within [maxBytes]. */
        @Synchronized
        fun putAndCheckEvicted(key: String, value: V): Boolean {
            val newSize = sizeOfValue(value).coerceAtLeast(1024)
            val prevSize = sizes.put(key, newSize)
            if (prevSize != null) {
                currentBytes -= prevSize
            }
            map[key] = value
            currentBytes += newSize

            var evictedOther = false
            val iter = map.entries.iterator()
            while (currentBytes > maxBytes && iter.hasNext()) {
                val oldest = iter.next()
                if (oldest.key == key && map.size == 1) break
                val removedSize = sizes.remove(oldest.key) ?: 0
                currentBytes = (currentBytes - removedSize).coerceAtLeast(0)
                iter.remove()
                totalEvictions++
                if (oldest.key != key) {
                    evictedOther = true
                }
            }
            return evictedOther
        }

        @Synchronized
        fun remove(key: String): V? {
            val removed = map.remove(key)
            val oldSize = sizes.remove(key)
            if (oldSize != null) {
                currentBytes = (currentBytes - oldSize).coerceAtLeast(0)
            }
            return removed
        }

        @Synchronized
        fun evictAll() {
            map.clear()
            sizes.clear()
            currentBytes = 0
        }

        @Synchronized
        fun sizeBytes(): Int = currentBytes

        @Synchronized
        fun entryCount(): Int = map.size

        @Synchronized
        fun evictionCount(): Int = totalEvictions
    }

    private val maxBitmapCacheBytes: Int = run {
        val heapShare = (Runtime.getRuntime().maxMemory() / 6L).toInt().coerceAtLeast(16 * 1024 * 1024)
        minOf(36 * 1024 * 1024, heapShare)
    }

    private val maxAtlasSlicesCacheBytes: Int = run {
        val heapShare = (Runtime.getRuntime().maxMemory() / 5L).toInt().coerceAtLeast(24 * 1024 * 1024)
        minOf(48 * 1024 * 1024, heapShare)
    }

    private val maxThumbnailAtlasCacheBytes: Int = run {
        val heapShare = (Runtime.getRuntime().maxMemory() / 12L).toInt().coerceAtLeast(16 * 1024 * 1024)
        minOf(24 * 1024 * 1024, heapShare)
    }

    private val bitmapCache = object : LruCache<String, Bitmap>(maxBitmapCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            runCatching { value.allocationByteCount }.getOrElse { value.byteCount }.coerceAtLeast(1024)
    }

    private val atlasSlicesCache = BoundedByteCache<Map<AtlasPartSlot, Bitmap>>(maxAtlasSlicesCacheBytes) { map ->
        var total = 1024
        for (bmp in map.values) {
            total += runCatching { bmp.allocationByteCount }.getOrElse { bmp.byteCount }
        }
        total.coerceAtLeast(1024)
    }

    /** Dedicated lightweight 512px thumbnail slice cache (~1.0 MB per HD SVG character -> 16-24 resident simultaneously). */
    private val thumbnailAtlasSlicesCache = BoundedByteCache<Map<AtlasPartSlot, Bitmap>>(maxThumbnailAtlasCacheBytes) { map ->
        var total = 1024
        for (bmp in map.values) {
            total += runCatching { bmp.allocationByteCount }.getOrElse { bmp.byteCount }
        }
        total.coerceAtLeast(1024)
    }

    /** Dedicated Ultra-HD 4096px SVG/PNG export slice cache used exclusively during MP4/Video Export so export stays razor-sharp without bloating live preview RAM. */
    private val exportAtlasSlicesCache = BoundedByteCache<Map<AtlasPartSlot, Bitmap>>(48 * 1024 * 1024) { map ->
        var total = 1024
        for (bmp in map.values) {
            total += runCatching { bmp.allocationByteCount }.getOrElse { bmp.byteCount }
        }
        total.coerceAtLeast(1024)
    }

    private val rigMetadataMoshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightLoads = ConcurrentHashMap.newKeySet<String>()

    private val _bitmapVersion = MutableStateFlow(0)
    /** Increments whenever an async background bitmap decode finishes so Compose Canvas redraws without blocking the UI thread. */
    val bitmapVersion: StateFlow<Int> = _bitmapVersion.asStateFlow()

    private val _thumbnailVersion = MutableStateFlow(0)
    /** Dedicated invalidation counter for lightweight CharacterLibrary / AnimationLibrary thumbnail atlas cards. */
    val thumbnailVersion: StateFlow<Int> = _thumbnailVersion.asStateFlow()

    data class ImportedAssetResult(
        val filePath: String,
        val displayName: String,
        val mimeType: String,
        val mediaType: MediaAssetType
    )

    data class ExportedAtlasResult(
        val internalPath: String,
        val publicDisplayPath: String,
        val resolutionPx: Int
    )

    suspend fun importUriToOfflineStorage(uri: Uri, preferredType: MediaAssetType? = null): ImportedAssetResult? =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri) ?: "application/octet-stream"
                val rawName = queryDisplayName(uri) ?: "asset_${System.currentTimeMillis()}"
                val cleanBase = rawName.substringBeforeLast('.').ifBlank { "Asset" }
                val rawExt = rawName.substringAfterLast('.', "").lowercase()
                val ext = when {
                    mimeType.contains("svg", ignoreCase = true) || rawExt == "svg" -> "svg"
                    rawExt.isNotBlank() && rawExt != rawName.lowercase() -> rawExt
                    mimeType.contains("png", ignoreCase = true) -> "png"
                    mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> "jpg"
                    mimeType.contains("webp", ignoreCase = true) -> "webp"
                    mimeType.contains("gif", ignoreCase = true) -> "gif"
                    mimeType.contains("video", ignoreCase = true) -> "mp4"
                    mimeType.contains("audio", ignoreCase = true) -> "mp3"
                    else -> "bin"
                }
                val fileName = "${UUID.randomUUID()}.$ext"
                val outFile = File(assetsDir, fileName)
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null

                val inferredType = preferredType ?: when {
                    mimeType.contains("gif") || ext.equals("gif", true) -> MediaAssetType.GIF
                    mimeType.contains("svg") || ext.equals("svg", true) -> MediaAssetType.SVG
                    mimeType.startsWith("video/") -> MediaAssetType.VIDEO
                    mimeType.startsWith("audio/") -> MediaAssetType.AUDIO
                    else -> MediaAssetType.IMAGE
                }

                ImportedAssetResult(
                    filePath = outFile.absolutePath,
                    displayName = cleanBase,
                    mimeType = mimeType,
                    mediaType = inferredType
                )
            } catch (_: Exception) {
                null
            }
        }

    fun deleteOfflineFile(path: String?) {
        if (path.isNullOrBlank()) return
        val exactKey = "file:$path"
        val keyPrefix = "file:$path:"
        bitmapCache.snapshot().keys.forEach { key ->
            if (key == exactKey || key.startsWith(keyPrefix)) {
                bitmapCache.remove(key)
            }
        }
        atlasSlicesCache.remove(path)
        thumbnailAtlasSlicesCache.remove(path)
        exportAtlasSlicesCache.remove(path)
        com.example.engine.AudioWaveformExtractor.evict(path)
        if (path.startsWith(com.example.engine.CharacterPackImporter.ASSET_URI_PREFIX)) return
        runCatching {
            val file = File(path)
            if (file.exists() && (file.parentFile?.absolutePath == assetsDir.absolutePath ||
                    file.canonicalPath.startsWith(customCharactersDir.canonicalPath + File.separator))
            ) {
                file.delete()
            }
        }
    }

    /**
     * Non-blocking bitmap lookup for the UI draw thread.
     * Returns immediately if already decoded in [bitmapCache]; otherwise schedules a deduplicated
     * decode on [Dispatchers.IO] and bumps [bitmapVersion] once ready so the Canvas invalidates smoothly.
     */
    fun getCachedOrRequestBitmap(
        path: String?,
        bundledKey: String?,
        maxDimension: Int = 1280
    ): Bitmap? {
        if (!path.isNullOrBlank()) {
            val cacheKey = "file:$path:$maxDimension"
            bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
            if (inFlightLoads.add(cacheKey)) {
                ioScope.launch {
                    try {
                        val decoded = loadBitmapFromFile(path, maxDimension)
                        if (decoded != null) {
                            _bitmapVersion.value = _bitmapVersion.value + 1
                        }
                    } finally {
                        inFlightLoads.remove(cacheKey)
                    }
                }
            }
            return null
        }
        if (!bundledKey.isNullOrBlank()) {
            val normalizedKey = BuiltInCatalog.normalizeBundledBgKey(bundledKey) ?: return null
            val resId = BuiltInCatalog.bundledBackgroundDrawableRes(normalizedKey) ?: return null
            val cacheKey = "res:$resId"
            bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
            if (inFlightLoads.add(cacheKey)) {
                ioScope.launch {
                    try {
                        val decoded = loadBundledBackgroundBitmap(normalizedKey)
                        if (decoded != null) {
                            _bitmapVersion.value = _bitmapVersion.value + 1
                        }
                    } finally {
                        inFlightLoads.remove(cacheKey)
                    }
                }
            }
            return null
        }
        return null
    }

    /** Proactively decodes all bitmaps referenced by [scene] on Dispatchers.IO so playback & scrubbing never stall. */
    fun prefetchSceneAssets(
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>
    ) {
        ioScope.launch {
            var loadedAny = false
            if (!scene.backgroundImagePath.isNullOrBlank()) {
                if (loadBitmapFromFile(scene.backgroundImagePath) != null) loadedAny = true
            } else if (!scene.backgroundBundledKey.isNullOrBlank()) {
                if (loadBundledBackgroundBitmap(scene.backgroundBundledKey) != null) loadedAny = true
            }
            for (clip in scene.clips) {
                if (!clip.imagePath.isNullOrBlank()) {
                    if (loadBitmapFromFile(clip.imagePath) != null) loadedAny = true
                }
                if (!clip.bundledBgKey.isNullOrBlank()) {
                    if (loadBundledBackgroundBitmap(clip.bundledBgKey) != null) loadedAny = true
                }
                if (!clip.customPropImagePath.isNullOrBlank()) {
                    if (loadBitmapFromFile(clip.customPropImagePath) != null) loadedAny = true
                }
                val rig = clip.characterId?.let { charactersById[it] }
                val rigPath = rig?.customImagePath
                if (!rigPath.isNullOrBlank()) {
                    if (rig.spriteAtlasRig != null || rig.skeletonRig?.rigMode == CustomRigMode.ATLAS_RIG_PRO) {
                        val resolvedAtlasPath = rig.spriteAtlasRig?.resolveAtlasPathFor(clip.orientation, rigPath)
                            ?: KaitoCyberRunnerSvgCatalog.resolveAngleAtlasPath(rigPath, clip.orientation)
                        if (loadOrSliceAtlasBlocking(resolvedAtlasPath) != null) loadedAny = true
                    } else if (loadBitmapFromFile(rigPath) != null) {
                        loadedAny = true
                    }
                }
            }
            if (loadedAny) {
                _bitmapVersion.value = _bitmapVersion.value + 1
            }
        }
    }

    /**
     * Non-blocking O(1) lookup for fast, lag-free stage sprite-atlas parts on the UI/Canvas thread.
     * Uses crisp 1024px SVG rasterization for interactive preview (4x faster & 4x less RAM) while
     * [loadOrSliceAtlasForExport] renders SVGs at full 4096px Ultra-HD during video export.
     */
    fun getCachedOrSliceAtlas(path: String?): Map<AtlasPartSlot, Bitmap>? {
        if (path.isNullOrBlank()) return null
        atlasSlicesCache.get(path)?.let { cached ->
            if (cached.values.none { it.isRecycled }) return cached
            atlasSlicesCache.remove(path)
        }
        val key = "atlas:$path"
        if (inFlightLoads.add(key)) {
            ioScope.launch {
                try {
                    val previewDim = if (SvgAtlasRenderer.isSvgPath(path)) PREVIEW_ATLAS_MAX_DIM else STAGE_ATLAS_MAX_DIM
                    val (slices, evictedOther) = loadOrSliceAtlasWithStatus(path, previewDim)
                    if (slices != null && !evictedOther) {
                        _bitmapVersion.value = _bitmapVersion.value + 1
                    }
                } finally {
                    inFlightLoads.remove(key)
                }
            }
        }
        return null
    }

    /**
     * Lightweight O(1) thumbnail atlas slice lookup (`512px`, ~1.0 MB per character) used exclusively by
     * CharacterLibraryScreen and AnimationLibraryScreen cards so 16-24 HD SVG characters stay resident
     * simultaneously with zero cache eviction and zero blinking.
     */
    fun getCachedOrSliceAtlasThumbnail(path: String?): Map<AtlasPartSlot, Bitmap>? {
        if (path.isNullOrBlank()) return null
        thumbnailAtlasSlicesCache.get(path)?.let { cached ->
            if (cached.values.none { it.isRecycled }) return cached
            thumbnailAtlasSlicesCache.remove(path)
        }
        // If full-res stage slices are already warm in memory, reuse them immediately without decoding again
        atlasSlicesCache.get(path)?.let { stageWarm ->
            if (stageWarm.values.none { it.isRecycled }) return stageWarm
        }
        val key = "atlas_thumb:$path"
        if (inFlightLoads.add(key)) {
            ioScope.launch {
                try {
                    val (slices, evictedOther) = loadOrSliceAtlasThumbnailWithStatus(path, THUMBNAIL_ATLAS_MAX_DIM)
                    if (slices != null && !evictedOther) {
                        _thumbnailVersion.value = _thumbnailVersion.value + 1
                    }
                } finally {
                    inFlightLoads.remove(key)
                }
            }
        }
        return null
    }

    /** Blocking lightweight thumbnail decode + normalized slicing (`512px` default, ~1.0 MB per character). */
    fun loadOrSliceAtlasThumbnailBlocking(
        path: String?,
        maxDimension: Int = THUMBNAIL_ATLAS_MAX_DIM
    ): Map<AtlasPartSlot, Bitmap>? = loadOrSliceAtlasThumbnailWithStatus(path, maxDimension).first

    private fun resolveAtlasSchemaAndBoxes(path: String): Pair<com.example.model.AtlasSchemaType, Map<String, com.example.model.AtlasSlotBox>> {
        if (SvgAtlasRenderer.isSvgPath(path)) {
            val svgText = readSvgTextFromPath(path)
            return com.example.model.AtlasSchemaEngine.detectSchemaFromSvg(svgText) to emptyMap()
        }
        if (path.endsWith(".png", ignoreCase = true) && !path.startsWith(CharacterPackImporter.ASSET_URI_PREFIX)) {
            val file = File(path)
            if (file.exists() && file.length() in 32L..(24L * 1024L * 1024L)) {
                val meta = runCatching {
                    com.example.engine.PngFcMetaCodec.extractFcMetaFromPngBytes(file.readBytes())
                }.getOrNull()
                if (meta != null) {
                    return com.example.model.AtlasSchemaType.fromId(meta.schema) to meta.boxes
                }
            }
        }
        return com.example.model.AtlasSchemaType.OFFICIAL_FC_30 to emptyMap()
    }

    private fun loadOrSliceAtlasThumbnailWithStatus(
        path: String?,
        maxDimension: Int
    ): Pair<Map<AtlasPartSlot, Bitmap>?, Boolean> {
        if (path.isNullOrBlank()) return null to false
        thumbnailAtlasSlicesCache.get(path)?.let { cached ->
            if (cached.values.none { it.isRecycled }) return cached to false
            thumbnailAtlasSlicesCache.remove(path)
        }
        val safeDim = maxDimension.coerceIn(256, 512)
        val fullBmp = decodeBitmapUncached(path, maxDimension = safeDim) ?: return null to false
        val (schema, boxes) = resolveAtlasSchemaAndBoxes(path)
        val slices = SpriteAtlasEngine.sliceAtlasIntoParts(fullBmp, schema = schema, customBoxes = boxes)
        if (!fullBmp.isRecycled) {
            fullBmp.recycle()
        }
        var evictedOther = false
        if (slices.isNotEmpty()) {
            evictedOther = thumbnailAtlasSlicesCache.putAndCheckEvicted(path, slices)
        }
        return slices to evictedOther
    }

    /** Blocking decode + normalized slicing for Dispatchers.IO prefetch (fast preview resolution for SVGs). */
    fun loadOrSliceAtlasBlocking(path: String?, maxDimension: Int = STAGE_ATLAS_MAX_DIM): Map<AtlasPartSlot, Bitmap>? {
        val targetDim = if (path != null && SvgAtlasRenderer.isSvgPath(path)) {
            minOf(maxDimension, PREVIEW_ATLAS_MAX_DIM)
        } else {
            maxDimension
        }
        return loadOrSliceAtlasWithStatus(path, targetDim).first
    }

    /**
     * Ultra-High-Quality Export Slicer used by Video Export (`AnimationExporter`):
     * Rasterizes `.svg` character atlases at full **4096×4096** vector resolution and decodes
     * high-res PNG atlases up to **3840/4096px** so exported 1080p/4K videos remain razor sharp.
     */
    fun loadOrSliceAtlasForExport(path: String?): Map<AtlasPartSlot, Bitmap>? {
        if (path.isNullOrBlank()) return null
        exportAtlasSlicesCache.get(path)?.let { cached ->
            if (cached.values.none { it.isRecycled }) return cached
            exportAtlasSlicesCache.remove(path)
        }
        val isSvg = SvgAtlasRenderer.isSvgPath(path)
        val exportDim = if (isSvg) EXPORT_SVG_ATLAS_MAX_DIM else EXPORT_ASSET_MAX_DIM
        val fullBmp = decodeBitmapUncached(path, maxDimension = exportDim)
            ?: decodeBitmapUncached(path, maxDimension = STAGE_ATLAS_MAX_DIM)
            ?: return null
        val (schema, boxes) = resolveAtlasSchemaAndBoxes(path)
        val slices = SpriteAtlasEngine.sliceAtlasIntoParts(fullBmp, schema = schema, customBoxes = boxes)
        if (!fullBmp.isRecycled) {
            fullBmp.recycle()
        }
        if (slices.isNotEmpty()) {
            exportAtlasSlicesCache.putAndCheckEvicted(path, slices)
        }
        return slices.ifEmpty { null }
    }

    private fun loadOrSliceAtlasWithStatus(
        path: String?,
        maxDimension: Int
    ): Pair<Map<AtlasPartSlot, Bitmap>?, Boolean> {
        if (path.isNullOrBlank()) return null to false
        atlasSlicesCache.get(path)?.let { cached ->
            if (cached.values.none { it.isRecycled }) return cached to false
            atlasSlicesCache.remove(path)
        }
        // Cap live-slicing decode at 2048px (1024px for interactive SVG preview) for silky 60fps & 4GB-RAM safety
        val safeDim = maxDimension.coerceIn(768, STAGE_ATLAS_MAX_DIM)
        val fullBmp = decodeBitmapUncached(path, maxDimension = safeDim) ?: return null to false
        val (schema, boxes) = resolveAtlasSchemaAndBoxes(path)
        val slices = SpriteAtlasEngine.sliceAtlasIntoParts(fullBmp, schema = schema, customBoxes = boxes)
        if (!fullBmp.isRecycled) {
            fullBmp.recycle()
        }
        var evictedOther = false
        if (slices.isNotEmpty()) {
            evictedOther = atlasSlicesCache.putAndCheckEvicted(path, slices)
        }
        return slices to evictedOther
    }

    fun invalidateAtlasSlices(path: String?) {
        if (path.isNullOrBlank()) return
        atlasSlicesCache.remove(path)
        thumbnailAtlasSlicesCache.remove(path)
        exportAtlasSlicesCache.remove(path)
    }

    suspend fun inspectImageDimensions(path: String): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (SvgAtlasRenderer.isSvgPath(path)) {
            return@withContext 2048 to 2048
        }
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (path.startsWith(CharacterPackImporter.ASSET_URI_PREFIX)) {
                val assetRel = path.removePrefix(CharacterPackImporter.ASSET_URI_PREFIX)
                context.assets.open(assetRel).use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } else {
                BitmapFactory.decodeFile(path, opts)
            }
            opts.outWidth to opts.outHeight
        }.getOrDefault(0 to 0)
    }

    fun loadBundledAssetPacks(): List<CharacterRigDefinition> =
        com.example.engine.CharacterPackImporter.loadBundledAssetPacks(context)

    suspend fun importCharacterPackUri(uri: Uri): com.example.engine.CharacterPackImportResult =
        withContext(Dispatchers.IO) {
            com.example.engine.CharacterPackImporter.importCharacterPackFromUri(context, uri)
        }

    suspend fun importCharacterCodeText(rawCodeJson: String): com.example.engine.CharacterPackImportResult =
        withContext(Dispatchers.IO) {
            val packId = "code_${UUID.randomUUID().toString().take(10)}"
            val packDir = File(customCharactersDir, packId).apply { mkdirs() }
            com.example.engine.CharacterPackImporter.importFromCharacterCodeString(packDir, packId, rawCodeJson)
        }

    fun saveAtlasSidecarConfig(characterId: String, config: com.example.model.SpriteAtlasRigConfig) {
        runCatching {
            val safeId = characterId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(atlasSidecarsDir, "$safeId.atlas.json")
            file.writeText(com.example.model.CharacterCodeCodec.encodeAtlasConfig(config), Charsets.UTF_8)
        }
    }

    fun loadAtlasSidecarConfig(characterId: String): com.example.model.SpriteAtlasRigConfig? {
        return runCatching {
            val safeId = characterId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(atlasSidecarsDir, "$safeId.atlas.json")
            if (!file.exists()) return null
            com.example.model.CharacterCodeCodec.decodeAtlasConfig(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun deleteAtlasSidecarConfig(characterId: String) {
        runCatching {
            val safeId = characterId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            File(atlasSidecarsDir, "$safeId.atlas.json").delete()
        }
    }

    suspend fun exportCleanAtlasSvg(svgContent: String, textureName: String): String? = withContext(Dispatchers.IO) {
        if (!com.example.engine.SvgAtlasRenderer.isSafeSvgContent(svgContent)) return@withContext null
        runCatching {
            val safeName = textureName.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .ifBlank { "CustomHero" }
            val uniqueTag = UUID.randomUUID().toString().replace("-", "").take(8)
            val fileName = "${safeName}_$uniqueTag.svg"
            val outFile = File(assetsDir, fileName)
            outFile.writeText(svgContent, Charsets.UTF_8)
            invalidateAtlasSlices(outFile.absolutePath)
            outFile.absolutePath
        }.getOrNull()
    }

    fun readSvgTextFromPath(path: String?): String? {
        if (path.isNullOrBlank() || !com.example.engine.SvgAtlasRenderer.isSvgPath(path)) return null
        return runCatching {
            if (path.startsWith(com.example.engine.CharacterPackImporter.ASSET_URI_PREFIX)) {
                val assetRel = path.removePrefix(com.example.engine.CharacterPackImporter.ASSET_URI_PREFIX)
                context.assets.open(assetRel).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                val file = File(path)
                if (file.exists() && file.length() <= 4L * 1024L * 1024L) file.readText(Charsets.UTF_8) else null
            }
        }.getOrNull()
    }

    suspend fun writeTextToSafUri(uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }

    /** Saves a lightweight waveform + lip-sync JSON sidecar inside the app's project files folder. */
    suspend fun saveProjectWaveformSidecar(
        projectId: String,
        clipName: String,
        jsonContent: String
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "waveform_exports").apply { mkdirs() }
            val safeProj = projectId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(16).ifBlank { "project" }
            val safeClip = clipName.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(28).ifBlank { "audio" }
            val outFile = File(dir, "${safeProj}_${safeClip}.waveform.json")
            outFile.writeText(jsonContent, Charsets.UTF_8)
            outFile
        }.getOrNull()
    }

    suspend fun readTextFromSafUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buf = CharArray(8192)
                val sb = StringBuilder()
                var total = 0
                while (true) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > 4 * 1024 * 1024) return@use null
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
        }.getOrNull()
    }

    /**
     * Saves a clean transparent ARGB_8888 PNG sprite atlas offline (optionally embedding lossless
     * W3C `fcMeta` `tEXt` metadata before `IEND`), updates the slice cache, and optionally exports
     * a copy into Pictures/FrameCraft via MediaStore (zero broad permissions).
     */
    suspend fun exportTransparentAtlasPng(
        bitmap: Bitmap,
        textureName: String,
        saveToGallery: Boolean = true,
        fcMeta: com.example.engine.PngFcMeta? = null
    ): ExportedAtlasResult? = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = textureName.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .ifBlank { "CustomHero" }
            val uniqueTag = UUID.randomUUID().toString().replace("-", "").take(8)
            val fileName = "${safeName}_${bitmap.width}x${bitmap.height}_$uniqueTag.png"
            val internalFile = File(assetsDir, fileName)
            val rawPngStream = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, rawPngStream)
            val baseBytes = rawPngStream.toByteArray()
            val finalBytes = if (fcMeta != null) {
                com.example.engine.PngFcMetaCodec.injectFcMetaIntoPngBytes(baseBytes, fcMeta)
            } else {
                baseBytes
            }
            FileOutputStream(internalFile).use { out ->
                out.write(finalBytes)
                out.flush()
            }

            // Pre-populate slice cache immediately so preview/stage is instant
            val schema = fcMeta?.let { com.example.model.AtlasSchemaType.fromId(it.schema) }
                ?: com.example.model.AtlasSchemaType.OFFICIAL_FC_30
            val boxes = fcMeta?.boxes ?: emptyMap()
            val slices = SpriteAtlasEngine.sliceAtlasIntoParts(bitmap, schema = schema, customBoxes = boxes)
            atlasSlicesCache.putAndCheckEvicted(internalFile.absolutePath, slices)
            thumbnailAtlasSlicesCache.remove(internalFile.absolutePath)
            _bitmapVersion.value = _bitmapVersion.value + 1
            _thumbnailVersion.value = _thumbnailVersion.value + 1

            var publicLabel = internalFile.name
            if (saveToGallery) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FrameCraft")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    if (uri != null) {
                        resolver.openOutputStream(uri)?.use { out ->
                            out.write(finalBytes)
                            out.flush()
                        }
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        publicLabel = "Pictures/FrameCraft/$fileName"
                    }
                } else {
                    val extDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "FrameCraft").apply { mkdirs() }
                    val extFile = File(extDir, fileName)
                    FileOutputStream(extFile).use { out ->
                        out.write(finalBytes)
                        out.flush()
                    }
                    publicLabel = extFile.absolutePath
                }
            }

            ExportedAtlasResult(
                internalPath = internalFile.absolutePath,
                publicDisplayPath = publicLabel,
                resolutionPx = bitmap.width
            )
        }.getOrNull()
    }

    /** Saves a local JSON rig metadata sidecar file alongside the exported PNG sprite atlas. */
    suspend fun saveAtlasRigMetadataJson(character: CharacterRigDefinition): String? = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = character.name.trim()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .ifBlank { "CustomHero" }
            val jsonFile = File(assetsDir, "${safeName}_${character.id.take(8)}.rig.json")
            val adapter = rigMetadataMoshi.adapter(CharacterRigDefinition::class.java).indent("  ")
            jsonFile.writeText(adapter.toJson(character))
            jsonFile.absolutePath
        }.getOrNull()
    }

    fun loadBitmapFromFile(path: String?, maxDimension: Int = 1280): Bitmap? {
        if (path.isNullOrBlank()) return null
        val cacheKey = "file:$path:$maxDimension"
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        val bmp = decodeBitmapUncached(path, maxDimension)
        if (bmp != null && !bmp.isRecycled) {
            bitmapCache.put(cacheKey, bmp)
        }
        return bmp
    }

    private fun decodeBitmapUncached(path: String, maxDimension: Int): Bitmap? {
        val isAsset = path.startsWith(CharacterPackImporter.ASSET_URI_PREFIX)
        val isSvg = SvgAtlasRenderer.isSvgPath(path)

        if (isSvg) {
            val targetPx = maxDimension.coerceIn(64, 4096)
            return if (isAsset) {
                SvgAtlasRenderer.renderAssetSvgToBitmap(context, path, targetPx)
            } else {
                SvgAtlasRenderer.renderSvgFileToBitmap(File(path), targetPx)
            }
        }

        if (isAsset) {
            val assetRel = path.removePrefix(CharacterPackImporter.ASSET_URI_PREFIX)
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open(assetRel).use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@runCatching SvgAtlasRenderer.renderAssetSvgToBitmap(context, path, maxDimension.coerceIn(64, 3840))
                }
                var sample = 1
                while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.assets.open(assetRel).use { BitmapFactory.decodeStream(it, null, opts) }
            }.getOrNull()
        }

        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            // Fallback SVG sniffing: if BitmapFactory returned invalid bounds, route XML/SVG files through AndroidSVG
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                if (looksLikeSvgFile(file)) {
                    return@runCatching SvgAtlasRenderer.renderSvgFileToBitmap(file, maxDimension.coerceIn(64, 3840))
                }
                return@runCatching null
            }
            var sample = 1
            while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    private fun looksLikeSvgFile(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() <= 0L || file.length() > 4L * 1024L * 1024L) return@runCatching false
        file.inputStream().use { inp ->
            val buf = ByteArray(256)
            val n = inp.read(buf)
            if (n <= 0) return@runCatching false
            val head = String(buf, 0, n, Charsets.UTF_8).lowercase()
            head.contains("<svg") || (head.contains("<?xml") && head.contains("svg"))
        }
    }.getOrDefault(false)

    fun loadBundledBackgroundBitmap(
        key: String?,
        maxDimension: Int = BUNDLED_BG_MAX_DIM,
        highColorDepth: Boolean = false
    ): Bitmap? {
        val normalizedKey = BuiltInCatalog.normalizeBundledBgKey(key) ?: return null
        val resId = BuiltInCatalog.bundledBackgroundDrawableRes(normalizedKey) ?: return null
        val safeMaxDim = maxDimension.coerceIn(512, 4096)
        val cacheKey = if (safeMaxDim == BUNDLED_BG_MAX_DIM && !highColorDepth) {
            "res:$resId"
        } else {
            "res:$resId:${safeMaxDim}:${if (highColorDepth) "32" else "16"}"
        }
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        return runCatching {
            // CRITICAL: inScaled = false prevents Android xxhdpi/xxxhdpi devices from upscaling res/drawable/
            // JPEGs 3x-4x into 40-66MB bitmaps that immediately evict themselves out of bitmapCache or OOM!
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inScaled = false
            }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            var sample = 1
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                while (bounds.outWidth / sample > safeMaxDim || bounds.outHeight / sample > safeMaxDim) {
                    sample *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = sample
                inPreferredConfig = if (highColorDepth) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeResource(context.resources, resId, opts)?.also { bmp ->
                bitmapCache.put(cacheKey, bmp)
            }
        }.getOrNull()
    }

    suspend fun cleanPngBackground(sourcePath: String, tolerance: Int): String? = withContext(Dispatchers.IO) {
        val bmp = loadBitmapFromFile(sourcePath, maxDimension = 1024) ?: return@withContext null
        val outFile = File(assetsDir, "cutout_${UUID.randomUUID()}.png")
        com.example.engine.PngSkeletonProcessor.removeSolidBackgroundToPng(bmp, outFile, tolerance)
    }

    suspend fun saveBlank2048ModularChartTemplate(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = com.example.engine.PropAndModularChartRenderer.generateBlank2048ChartTemplate(2048)
            val outFile = File(assetsDir, "FrameCraft_2048x2048_Modular_Chart_Template.png")
            FileOutputStream(outFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmapCache.put("file:${outFile.absolutePath}:1280", bmp)
            _bitmapVersion.value = _bitmapVersion.value + 1
            outFile.absolutePath
        }.getOrNull()
    }

    fun trimMemoryCaches() {
        bitmapCache.evictAll()
        atlasSlicesCache.evictAll()
        thumbnailAtlasSlicesCache.evictAll()
        exportAtlasSlicesCache.evictAll()
        SvgAtlasRenderer.clearCache()
        com.example.engine.InlineSvgAssetSpawner.clearCaches()
    }

    fun shutdown() {
        ioScope.cancel()
        inFlightLoads.clear()
        bitmapCache.evictAll()
        atlasSlicesCache.evictAll()
        thumbnailAtlasSlicesCache.evictAll()
        exportAtlasSlicesCache.evictAll()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
