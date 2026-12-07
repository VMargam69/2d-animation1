package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.example.model.BoneSocketAttachment
import com.example.model.CharacterPropType
import com.example.model.PropAttachmentPoint
import com.example.model.TimelineClip
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Thread-safe bitmap cache, zero-permission PNG/SVG prop importer, and backward-compatible
 * multi-socket prop resolver for [BoneSocketAttachment].
 */
object PropSocketAssetCache {

    private const val MAX_PROP_SIDE_PX = 640
    private const val SVG_RASTER_PX = 512

    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun clearCache() {
        bitmapCache.evictAll()
    }

    /**
     * Resolves all active [BoneSocketAttachment] entries for [clip] at [localFrame], seamlessly
     * bridging legacy single-prop fields (`propType`/`propAttachment`) so older projects remain 100% compatible.
     */
    fun resolveEffectivePropsAtFrame(
        clip: TimelineClip,
        localFrame: Int
    ): List<BoneSocketAttachment> {
        val activeMulti = clip.boneSocketProps.filter { it.isActiveAtLocalFrame(localFrame) }
        val hasLegacy = clip.propType != CharacterPropType.NONE
        if (!hasLegacy) return activeMulti
        val legacyOverridden = clip.boneSocketProps.any { it.socket == clip.propAttachment }
        if (legacyOverridden) return activeMulti
        val legacyEntry = BoneSocketAttachment(
            id = "legacy_${clip.id}_${clip.propAttachment.name}",
            socket = clip.propAttachment,
            propType = clip.propType,
            customImagePath = clip.customPropImagePath,
            scale = clip.propScale,
            swayEnabled = clip.propSwayEnabled,
            swayStrength = clip.propSwayStrength
        )
        return activeMulti + legacyEntry
    }

    /**
     * Returns all configured (including currently hidden/out-of-window) socket attachments for UI editing,
     * including a synthesized entry if a legacy single prop is active on a socket not yet in [TimelineClip.boneSocketProps].
     */
    fun resolveEditableProps(clip: TimelineClip): List<BoneSocketAttachment> {
        val list = clip.boneSocketProps.toMutableList()
        if (clip.propType != CharacterPropType.NONE && list.none { it.socket == clip.propAttachment }) {
            list.add(
                BoneSocketAttachment(
                    id = "legacy_${clip.id}_${clip.propAttachment.name}",
                    socket = clip.propAttachment,
                    propType = clip.propType,
                    customImagePath = clip.customPropImagePath,
                    scale = clip.propScale,
                    swayEnabled = clip.propSwayEnabled,
                    swayStrength = clip.propSwayStrength
                )
            )
        }
        return list
    }

    /**
     * Upserts or removes the attachment on [socket], keeping legacy single-prop fields synchronized cleanly.
     */
    fun updateSocketOnClip(
        clip: TimelineClip,
        socket: PropAttachmentPoint,
        attachment: BoneSocketAttachment?
    ): TimelineClip {
        val base = resolveEditableProps(clip).filterNot { it.socket == socket }.toMutableList()
        if (attachment != null && attachment.propType != CharacterPropType.NONE) {
            base.add(attachment.copy(socket = socket))
        }
        // Keep legacy fields mirrored to the first active attachment (or NONE) for legacy inspectors/exports
        val primary = base.firstOrNull { it.isActiveProp }
        return clip.copy(
            boneSocketProps = base,
            propType = primary?.propType ?: CharacterPropType.NONE,
            propAttachment = primary?.socket ?: PropAttachmentPoint.RIGHT_HAND,
            customPropImagePath = if (primary?.propType == CharacterPropType.CUSTOM_PNG) primary.customImagePath else null,
            propScale = primary?.scale ?: 1.0f
        )
    }

    fun resolveBitmap(
        attachment: BoneSocketAttachment,
        fallbackBitmap: Bitmap? = null
    ): Bitmap? {
        if (!attachment.isActiveProp) return null
        return when (attachment.propType) {
            CharacterPropType.CUSTOM_SVG -> {
                val xml = attachment.inlineSvgXml ?: return null
                val key = "psvg:${attachment.id}:${xml.hashCode()}"
                bitmapCache.get(key)?.takeIf { !it.isRecycled } ?: run {
                    val bmp = SvgAtlasRenderer.renderSvgStringToBitmap(xml, SVG_RASTER_PX)
                    if (bmp != null) bitmapCache.put(key, bmp)
                    bmp
                }
            }
            CharacterPropType.CUSTOM_PNG -> {
                val path = attachment.customImagePath
                if (path.isNullOrBlank()) return fallbackBitmap
                val key = "ppng:$path"
                bitmapCache.get(key)?.takeIf { !it.isRecycled } ?: run {
                    val f = File(path)
                    if (!f.exists()) return fallbackBitmap
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return fallbackBitmap
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_PROP_SIDE_PX)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val bmp = BitmapFactory.decodeFile(f.absolutePath, opts)
                    if (bmp != null) bitmapCache.put(key, bmp)
                    bmp ?: fallbackBitmap
                }
            }
            else -> null
        }
    }

    /** Zero-permission Android Photo Picker PNG prop import into internal `filesDir/prop_assets/`. */
    fun importPropPngFromUri(context: Context, uri: Uri): Result<Pair<String, String>> = runCatching {
        val dir = File(context.filesDir, "prop_assets").apply { mkdirs() }
        val displayName = queryDisplayName(context, uri)?.substringBeforeLast('.')?.trim()?.take(24)?.ifBlank { "PNG Prop" } ?: "PNG Prop"
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file is not a valid image." }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_PROP_SIDE_PX)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: error("Could not decode PNG prop.")

        val outFile = File(dir, "socket_prop_${UUID.randomUUID().toString().take(8)}.png")
        FileOutputStream(outFile).use { fos -> decoded.compress(Bitmap.CompressFormat.PNG, 95, fos) }
        bitmapCache.put("ppng:${outFile.absolutePath}", decoded)
        outFile.absolutePath to displayName
    }

    /** Zero-permission SAF OpenDocument SVG prop import with upfront validation. */
    fun importPropSvgFromUri(context: Context, uri: Uri): Result<Pair<String, String>> = runCatching {
        val displayName = queryDisplayName(context, uri)?.substringBeforeLast('.')?.trim()?.take(24)?.ifBlank { "SVG Prop" } ?: "SVG Prop"
        val svgText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("Could not read selected SVG file.")
        require(svgText.contains("<svg", ignoreCase = true)) { "Selected file does not contain valid <svg> markup." }
        val bmp = SvgAtlasRenderer.renderSvgStringToBitmap(svgText, SVG_RASTER_PX)
            ?: error("Could not parse SVG prop vector.")
        bitmapCache.put("psvg_preview:${svgText.hashCode()}", bmp)
        svgText to displayName
    }

    private fun computeInSampleSize(w: Int, h: Int, maxSide: Int): Int {
        var sample = 1
        val largest = max(w, h)
        while (largest / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
