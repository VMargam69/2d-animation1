package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.example.model.ProceduralWorld2DConfig
import com.example.model.WorldCustomAssetKind
import com.example.model.WorldCustomLayer
import com.example.model.WorldCustomLayerPlane
import com.example.model.WorldLayerAnimType
import com.example.model.WorldScrollMode
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Thread-safe, zero-OOM bitmap cache and zero-permission URI importer for user-uploaded
 * PNG/WebP and SVG parallax layers inside ProceduralWorld2DConfig.
 */
object WorldCustomAssetCache {

    private const val MAX_DECODED_SIDE_PX = 1600
    private const val SVG_RASTER_PX = 1280

    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun clearCache() {
        bitmapCache.evictAll()
    }

    /**
     * Copies a picked PNG/image URI (from zero-permission Android Photo Picker) into internal
     * app storage (`filesDir/world_assets/`) with safe downscaling, returning a ready [WorldCustomLayer].
     */
    fun importPngLayerFromUri(
        context: Context,
        uri: Uri,
        plane: WorldCustomLayerPlane = WorldCustomLayerPlane.MIDGROUND
    ): Result<WorldCustomLayer> = runCatching {
        val dir = File(context.filesDir, "world_assets").apply { mkdirs() }
        val rawName = queryDisplayName(context, uri)
            ?.substringBeforeLast('.')
            ?.trim()
            ?.take(28)
            ?.ifBlank { "PNG Layer" }
            ?: "PNG Layer"

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file is not a valid image." }

        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODED_SIDE_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("Could not decode selected PNG image.")

        val outFile = File(dir, "world_png_${UUID.randomUUID().toString().take(8)}.png")
        FileOutputStream(outFile).use { fos ->
            decoded.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmapCache.put("file:${outFile.absolutePath}", decoded)

        WorldCustomLayer(
            name = rawName,
            kind = WorldCustomAssetKind.PNG,
            localFilePath = outFile.absolutePath,
            plane = plane,
            x = 0.5f,
            y = when (plane) {
                WorldCustomLayerPlane.SKY -> 0.25f
                WorldCustomLayerPlane.FAR_HORIZON -> 0.52f
                WorldCustomLayerPlane.MIDGROUND -> 0.58f
                WorldCustomLayerPlane.STAGE -> 0.68f
                WorldCustomLayerPlane.FOREGROUND -> 0.78f
            },
            scale = 0.62f,
            opacity = 1f
        )
    }

    /**
     * Reads a picked `.svg` file URI (from zero-permission SAF OpenDocument), validates it with
     * [SvgAtlasRenderer.parseSvgSafe], and embeds the XML cleanly inside [WorldCustomLayer].
     */
    fun importSvgLayerFromUri(
        context: Context,
        uri: Uri,
        plane: WorldCustomLayerPlane = WorldCustomLayerPlane.MIDGROUND
    ): Result<WorldCustomLayer> = runCatching {
        val rawName = queryDisplayName(context, uri)
            ?.substringBeforeLast('.')
            ?.trim()
            ?.take(28)
            ?.ifBlank { "SVG Layer" }
            ?: "SVG Layer"

        val svgText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("Could not read selected SVG file.")
        require(svgText.contains("<svg", ignoreCase = true)) { "File does not contain valid <svg> vector markup." }
        val bmp = SvgAtlasRenderer.renderSvgStringToBitmap(svgText, SVG_RASTER_PX)
            ?: error("Could not parse SVG vector graphics.")

        val layer = WorldCustomLayer(
            name = rawName,
            kind = WorldCustomAssetKind.SVG,
            inlineSvgXml = svgText,
            plane = plane,
            x = 0.5f,
            y = when (plane) {
                WorldCustomLayerPlane.SKY -> 0.25f
                WorldCustomLayerPlane.FAR_HORIZON -> 0.52f
                WorldCustomLayerPlane.MIDGROUND -> 0.58f
                WorldCustomLayerPlane.STAGE -> 0.68f
                WorldCustomLayerPlane.FOREGROUND -> 0.78f
            },
            scale = 0.62f,
            opacity = 1f
        )
        bitmapCache.put("svg:${layer.id}", bmp)
        layer
    }

    fun resolveBitmap(layer: WorldCustomLayer): Bitmap? {
        if (!layer.visible) return null
        return when (layer.kind) {
            WorldCustomAssetKind.SVG -> {
                val key = "svg:${layer.id}"
                bitmapCache.get(key)?.takeIf { !it.isRecycled } ?: run {
                    val xml = layer.inlineSvgXml
                    val rendered = when {
                        !xml.isNullOrBlank() -> SvgAtlasRenderer.renderSvgStringToBitmap(xml, SVG_RASTER_PX)
                        !layer.localFilePath.isNullOrBlank() -> {
                            val f = File(layer.localFilePath)
                            if (f.exists()) SvgAtlasRenderer.renderSvgFileToBitmap(f, SVG_RASTER_PX) else null
                        }
                        else -> null
                    }
                    if (rendered != null) bitmapCache.put(key, rendered)
                    rendered
                }
            }
            WorldCustomAssetKind.PNG -> {
                val path = layer.localFilePath ?: return null
                val key = "file:$path"
                bitmapCache.get(key)?.takeIf { !it.isRecycled } ?: run {
                    val f = File(path)
                    if (!f.exists()) return null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODED_SIDE_PX)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val bmp = BitmapFactory.decodeFile(f.absolutePath, opts)
                    if (bmp != null) bitmapCache.put(key, bmp)
                    bmp
                }
            }
        }
    }

    fun drawCustomLayersForPlane(
        canvas: Canvas,
        width: Float,
        height: Float,
        timeSec: Float,
        config: ProceduralWorld2DConfig,
        plane: WorldCustomLayerPlane,
        paint: Paint
    ) {
        val matching = config.customLayers.filter { it.visible && it.plane == plane }
        if (matching.isEmpty()) return
        val rect = RectF()
        paint.isFilterBitmap = true
        val worldMotionMult = config.animation.motionSpeed.coerceIn(0f, 3f)
        for (idx in matching.indices) {
            val layer = matching[idx]
            val bmp = resolveBitmap(layer) ?: continue
            val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
            val refSize = min(width, height) * layer.scale.coerceIn(0.08f, 3.5f)
            val drawW: Float
            val drawH: Float
            if (aspect >= 1f) {
                drawW = refSize * aspect.coerceAtMost(2.8f)
                drawH = drawW / aspect
            } else {
                drawH = refSize / aspect.coerceAtLeast(0.35f)
                drawW = drawH * aspect
            }

            val layerSpeed = layer.animSpeed.coerceIn(0.1f, 4.0f)
            val layerT = timeSec * layerSpeed * (if (worldMotionMult > 0.01f) worldMotionMult else 1f)
            var cx = layer.x * width
            var cy = layer.y * height
            var animScale = 1f
            var animRotDeg = 0f

            when (layer.animType) {
                WorldLayerAnimType.STATIC -> {
                    // Sync static custom props (e.g. uploaded trees/houses) with world parallax scroll when active!
                    if (config.animation.scrollMode != WorldScrollMode.NONE && plane != WorldCustomLayerPlane.SKY) {
                        val scrollNorm = ProceduralWorld2DEngine.computeParallaxScrollOffsetNorm(
                            config = config,
                            depth = plane.parallaxDepth,
                            timeSec = timeSec
                        )
                        val span = 1.50f
                        val shiftedNorm = (layer.x + scrollNorm * span)
                        val wrapped = (((shiftedNorm + 0.25f) % span) + span) % span - 0.25f
                        cx = wrapped * width
                    }
                }
                WorldLayerAnimType.SCROLL_LEFT -> {
                    val span = 1.50f
                    val shifted = layer.x - (timeSec * 0.22f * layerSpeed * plane.parallaxDepth.coerceAtLeast(0.25f))
                    val wrapped = (((shifted + 0.25f) % span) + span) % span - 0.25f
                    cx = wrapped * width
                }
                WorldLayerAnimType.SCROLL_RIGHT -> {
                    val span = 1.50f
                    val shifted = layer.x + (timeSec * 0.22f * layerSpeed * plane.parallaxDepth.coerceAtLeast(0.25f))
                    val wrapped = (((shifted + 0.25f) % span) + span) % span - 0.25f
                    cx = wrapped * width
                }
                WorldLayerAnimType.FLOAT_BOB -> {
                    cy += sin(layerT * 2.4f + idx * 1.3f) * height * 0.032f
                }
                WorldLayerAnimType.PULSE -> {
                    animScale = 1f + 0.085f * sin(layerT * 3.0f + idx * 0.9f)
                }
                WorldLayerAnimType.SPIN -> {
                    animRotDeg = (layerT * 52f) % 360f
                }
            }

            val swayDeg = if (layer.windSwayAmount > 0.01f) {
                sin((timeSec * worldMotionMult) * (1.4f + config.windStrength * 2.0f) + idx * 1.7f) *
                    (layer.windSwayAmount * (3.5f + config.windStrength * 8.5f))
            } else 0f

            canvas.save()
            canvas.translate(cx, cy)
            if (swayDeg != 0f) {
                // Pivot subtle wind sway around the bottom edge of the prop/foliage
                canvas.translate(0f, drawH * 0.45f)
                canvas.rotate(swayDeg)
                canvas.translate(0f, -drawH * 0.45f)
            }
            val totalRot = layer.rotationDeg + animRotDeg
            if (totalRot != 0f) {
                canvas.rotate(totalRot)
            }
            val sx = (if (layer.flipHorizontal) -1f else 1f) * animScale
            if (sx != 1f || animScale != 1f) {
                canvas.scale(sx, animScale)
            }
            paint.alpha = (layer.opacity.coerceIn(0.05f, 1f) * 255f).toInt().coerceIn(1, 255)
            rect.set(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f)
            canvas.drawBitmap(bmp, null, rect, paint)
            canvas.restore()
        }
        paint.alpha = 255
    }

    private fun computeInSampleSize(w: Int, h: Int, maxSide: Int): Int {
        var sample = 1
        val largest = max(w, h)
        while (largest / (sample * 2) >= maxSide) {
            sample *= 2
        }
        return sample
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
