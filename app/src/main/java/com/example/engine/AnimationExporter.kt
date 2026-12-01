package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import com.example.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportRequest(
    val format: ExportFormat,
    val resolution: ExportResolution,
    val fps: Int,
    val durationFrames: Int,
    val quality: ExportQuality = ExportQuality.HIGH_HD
)

data class ExportOutput(
    val displayPath: String,
    val filePath: String,
    val format: ExportFormat,
    val totalFrames: Int,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 24,
    val bitrateKbps: Int = 0,
    val quality: ExportQuality = ExportQuality.HIGH_HD
)

class AnimationExporter(
    private val context: Context,
    private val sceneRenderer: SceneRenderer
) {

    suspend fun export(
        project: ProjectDocument,
        charactersById: Map<String, CharacterRigDefinition>,
        request: ExportRequest,
        onProgress: (currentFrame: Int, totalFrames: Int) -> Unit
    ): ExportOutput = withContext(Dispatchers.Default) {
        val scene = project.activeScene
        val totalFrames = request.durationFrames.coerceIn(1, scene.durationFrames.coerceAtLeast(1))
        val (outW, outH) = computeExportDimensions(project.width, project.height, request.resolution.longEdge)
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "FrameCraft" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseFileName = "${safeName}_$stamp"

        // Dedicated high-clarity export renderer keeps full 32-bit ARGB_8888 export-sized background cached across all frames
        val exportRenderer = sceneRenderer.createIndependentCopy(highQualityExport = true)

        // Throttle Compose UI progress callbacks (~15 updates/sec max) so UI stays buttery smooth
        var lastReportMs = 0L
        val throttledProgress: (Int, Int) -> Unit = { cur, tot ->
            val now = SystemClock.uptimeMillis()
            if (cur == tot || cur == 1 || (now - lastReportMs) >= 65L) {
                lastReportMs = now
                onProgress(cur, tot)
            }
        }

        try {
            when (request.format) {
                ExportFormat.PNG_SEQUENCE -> exportPngSequence(
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps, outW, outH, request.quality, baseFileName, throttledProgress
                )
                ExportFormat.GIF -> exportAnimatedGif(
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps, outW, outH, request.quality, baseFileName, throttledProgress
                )
                ExportFormat.MP4 -> exportMp4Video(
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps, outW, outH, request.quality, baseFileName, throttledProgress
                )
            }
        } finally {
            exportRenderer.clearScaledCache()
        }
    }

    private suspend fun exportPngSequence(
        renderer: SceneRenderer,
        project: ProjectDocument,
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>,
        totalFrames: Int,
        fps: Int,
        outW: Int,
        outH: Int,
        quality: ExportQuality,
        baseName: String,
        onProgress: (Int, Int) -> Unit
    ): ExportOutput {
        val rootDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "FrameCraft/$baseName")
        rootDir.mkdirs()

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var totalBytes = 0L

        try {
            for (frame in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                renderer.renderFrame(
                    canvas = canvas,
                    width = outW,
                    height = outH,
                    scene = scene,
                    frame = frame,
                    fps = fps,
                    charactersById = charactersById,
                    onionSkinEnabled = false,
                    showMotionPaths = false,
                    selectedClipId = null,
                    drawEditorOverlays = false,
                    isPlaying = true,
                    inlineSvgAssets = project.inlineSvgAssets,
                    customAnimations = project.customAnimations,
                    customTransitions = project.customTransitions,
                    audioSyncTracks = project.audioSyncTracks
                )
                val frameFile = File(rootDir, String.format(Locale.US, "frame_%04d.png", frame + 1))
                BufferedOutputStream(FileOutputStream(frameFile), 32 * 1024).use { bos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
                }
                totalBytes += frameFile.length()
                onProgress(frame + 1, totalFrames)
            }
        } finally {
            bitmap.recycle()
        }

        return ExportOutput(
            displayPath = "Movies/FrameCraft/$baseName ($totalFrames PNGs)",
            filePath = rootDir.absolutePath,
            format = ExportFormat.PNG_SEQUENCE,
            totalFrames = totalFrames,
            sizeBytes = totalBytes,
            width = outW,
            height = outH,
            fps = fps,
            quality = quality
        )
    }

    private suspend fun exportAnimatedGif(
        renderer: SceneRenderer,
        project: ProjectDocument,
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>,
        totalFrames: Int,
        fps: Int,
        outW: Int,
        outH: Int,
        quality: ExportQuality,
        baseName: String,
        onProgress: (Int, Int) -> Unit
    ): ExportOutput {
        val gifMaxEdge = when (quality) {
            ExportQuality.STANDARD -> 720
            ExportQuality.HIGH_HD -> 960
            ExportQuality.ULTRA_MASTER -> 1080
        }
        val (gifW, gifH) = computeExportDimensions(outW, outH, minOf(outW.coerceAtLeast(outH), gifMaxEdge))
        val delayCs = (100 / fps.coerceIn(6, 30)).coerceAtLeast(3)
        val encoder = GifEncoder(width = gifW, height = gifH, delayCentiseconds = delayCs, loopCount = 0)
        encoder.start()

        val bitmap = Bitmap.createBitmap(gifW, gifH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        try {
            for (frame in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                renderer.renderFrame(
                    canvas = canvas,
                    width = gifW,
                    height = gifH,
                    scene = scene,
                    frame = frame,
                    fps = fps,
                    charactersById = charactersById,
                    onionSkinEnabled = false,
                    showMotionPaths = false,
                    selectedClipId = null,
                    drawEditorOverlays = false,
                    isPlaying = true,
                    inlineSvgAssets = project.inlineSvgAssets,
                    customAnimations = project.customAnimations,
                    customTransitions = project.customTransitions,
                    audioSyncTracks = project.audioSyncTracks
                )
                encoder.addFrame(bitmap)
                onProgress(frame + 1, totalFrames)
            }
        } finally {
            bitmap.recycle()
        }

        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "FrameCraft")
        outDir.mkdirs()
        val localFile = File(outDir, "$baseName.gif")
        withContext(Dispatchers.IO) {
            BufferedOutputStream(FileOutputStream(localFile), 64 * 1024).use { bos ->
                encoder.finish(bos)
            }
        }

        val displayLocation = withContext(Dispatchers.IO) {
            publishToMediaStoreIfSupported(
                sourceFile = localFile,
                fileName = "$baseName.gif",
                mimeType = "image/gif",
                isVideo = false
            )
        } ?: "Pictures/FrameCraft/$baseName.gif"

        return ExportOutput(
            displayPath = displayLocation,
            filePath = localFile.absolutePath,
            format = ExportFormat.GIF,
            totalFrames = totalFrames,
            sizeBytes = localFile.length(),
            width = gifW,
            height = gifH,
            fps = fps,
            quality = quality
        )
    }

    private suspend fun exportMp4Video(
        renderer: SceneRenderer,
        project: ProjectDocument,
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>,
        totalFrames: Int,
        fps: Int,
        rawW: Int,
        rawH: Int,
        quality: ExportQuality,
        baseName: String,
        onProgress: (Int, Int) -> Unit
    ): ExportOutput {
        // H.264 requires dimensions divisible by 16 for universal hardware encoder compatibility
        var (outW, outH) = computeMp4ExportDimensions(rawW, rawH, maxOf(rawW, rawH))

        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "FrameCraft")
        outDir.mkdirs()
        val localFile = File(outDir, "$baseName.mp4")

        val safeFps = fps.coerceIn(12, 60)
        var activeBitrateBps = computeMp4BitrateBps(outW, outH, safeFps, quality)

        // Configure H.264 High Profile + VBR + HD BT.709 color tags for maximum visual clarity,
        // with automatic fallback to standard profile or 1080p if a budget hardware codec rejects High/2K.
        fun openConfiguredEncoder(): MediaCodec {
            val attempts = buildList {
                add(Triple(outW, outH, true))
                add(Triple(outW, outH, false))
                if (maxOf(outW, outH) > 1920) {
                    val (fhdW, fhdH) = computeMp4ExportDimensions(rawW, rawH, 1920)
                    add(Triple(fhdW, fhdH, true))
                    add(Triple(fhdW, fhdH, false))
                }
            }
            var lastError: Throwable? = null
            for ((w, h, useHighProfile) in attempts) {
                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                try {
                    val bps = computeMp4BitrateBps(w, h, safeFps, quality)
                    val fmt = buildMp4VideoFormat(w, h, safeFps, bps, useHighProfile)
                    codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    outW = w
                    outH = h
                    activeBitrateBps = bps
                    return codec
                } catch (err: Throwable) {
                    lastError = err
                    runCatching { codec.release() }
                }
            }
            throw (lastError ?: IllegalStateException("Failed to configure H.264 video encoder"))
        }

        val encoder = openConfiguredEncoder()
        val muxer = MediaMuxer(localFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var writtenFrames = 0L

        try {
            val inputSurface = encoder.createInputSurface()
            encoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / safeFps

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                // Non-blocking drain (0us) during active frame loop eliminates artificial 10ms/frame stalls!
                val timeoutUs = if (endOfStream) 5_000L else 0L
                val deadlineMs = SystemClock.uptimeMillis() + if (endOfStream) 6_000L else 2_000L
                var eosRetries = 0
                var iterations = 0
                while (iterations < 1200) {
                    iterations++
                    if (SystemClock.uptimeMillis() > deadlineMs) break
                    val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosRetries++
                            if (eosRetries > 400) break
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outputIndex >= 0 -> {
                            eosRetries = 0
                            val encodedData = encoder.getOutputBuffer(outputIndex)
                            if (encodedData != null && bufferInfo.size > 0 &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                // Stamp exact deterministic frame PTS so playback is 100% smooth at target FPS
                                // with zero Thread.sleep() stalls!
                                bufferInfo.presentationTimeUs = writtenFrames * frameDurationUs
                                writtenFrames++
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            for (frame in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inputSurface.lockHardwareCanvas()
                } else {
                    inputSurface.lockCanvas(null)
                }
                try {
                    renderer.renderFrame(
                        canvas = canvas,
                        width = outW,
                        height = outH,
                        scene = scene,
                        frame = frame,
                        fps = safeFps,
                        charactersById = charactersById,
                        onionSkinEnabled = false,
                        showMotionPaths = false,
                        selectedClipId = null,
                        drawEditorOverlays = false,
                        isPlaying = true,
                        inlineSvgAssets = project.inlineSvgAssets,
                        customAnimations = project.customAnimations,
                        customTransitions = project.customTransitions,
                        audioSyncTracks = project.audioSyncTracks
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(endOfStream = false)
                onProgress(frame + 1, totalFrames)
            }

            drainEncoder(endOfStream = true)
            inputSurface.release()
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }

        // Phase 7: Optional offline Smart Auto Audio Ducking mux into MP4 if scene has audio clips
        val hasAudio = scene.clips.any { !it.audioPath.isNullOrBlank() && File(it.audioPath).exists() }
        var finalMp4 = localFile
        if (hasAudio && localFile.exists()) {
            val muxedFile = File(outDir, "${baseName}_muxed.mp4")
            val totalDurationMs = ((totalFrames * 1000L) / safeFps.coerceAtLeast(1)).coerceAtLeast(250L)
            val muxedOk = AudioDuckingEngine.remuxVideoWithDuckedAudio(
                videoOnlyMp4 = localFile,
                outputMp4 = muxedFile,
                sceneClips = scene.clips,
                audioSyncTracks = project.audioSyncTracks,
                duckingConfig = project.audioDucking,
                totalDurationMs = totalDurationMs,
                fps = safeFps
            )
            if (muxedOk && muxedFile.exists() && muxedFile.length() > 0L) {
                if (localFile.delete() && muxedFile.renameTo(localFile)) {
                    finalMp4 = localFile
                } else {
                    finalMp4 = muxedFile
                }
            } else {
                muxedFile.delete()
            }
        }

        val displayLocation = withContext(Dispatchers.IO) {
            publishToMediaStoreIfSupported(
                sourceFile = finalMp4,
                fileName = "$baseName.mp4",
                mimeType = "video/mp4",
                isVideo = true
            )
        } ?: "Movies/FrameCraft/$baseName.mp4"

        return ExportOutput(
            displayPath = displayLocation,
            filePath = finalMp4.absolutePath,
            format = ExportFormat.MP4,
            totalFrames = totalFrames,
            sizeBytes = finalMp4.length(),
            width = outW,
            height = outH,
            fps = safeFps,
            bitrateKbps = activeBitrateBps / 1000,
            quality = quality
        )
    }

    private fun publishToMediaStoreIfSupported(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        isVideo: Boolean
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !sourceFile.exists()) return null
        return runCatching {
            val collection = if (isVideo) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val relDir = if (isVideo) {
                "${Environment.DIRECTORY_MOVIES}/FrameCraft"
            } else {
                "${Environment.DIRECTORY_PICTURES}/FrameCraft"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: throw IllegalStateException("Failed to open MediaStore output stream")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            "$relDir/$fileName"
        }.getOrNull()
    }

    companion object {
        fun computeExportDimensions(srcW: Int, srcH: Int, targetLongEdge: Int): Pair<Int, Int> {
            val w = srcW.coerceAtLeast(16)
            val h = srcH.coerceAtLeast(16)
            val ratio = w.toFloat() / h.toFloat()
            val (rawW, rawH) = if (w >= h) {
                targetLongEdge to (targetLongEdge / ratio).toInt()
            } else {
                (targetLongEdge * ratio).toInt() to targetLongEdge
            }
            val evenW = (rawW / 2) * 2
            val evenH = (rawH / 2) * 2
            return evenW.coerceAtLeast(64) to evenH.coerceAtLeast(64)
        }

        /**
         * Computes nearest-16 macroblock-aligned H.264 MP4 dimensions preserving aspect ratio
         * cleanly across 16:9, 9:16, 1:1, and 4:5 canvases without truncation drift.
         */
        fun computeMp4ExportDimensions(srcW: Int, srcH: Int, targetLongEdge: Int): Pair<Int, Int> {
            val (evenW, evenH) = computeExportDimensions(srcW, srcH, targetLongEdge)
            val alignedW = (((evenW + 8) / 16) * 16).coerceAtLeast(160)
            val alignedH = (((evenH + 8) / 16) * 16).coerceAtLeast(160)
            return alignedW to alignedH
        }

        /**
         * Computes high-clarity H.264 video bitrate scaled by pixel count, frame rate, and [ExportQuality].
         * Eliminates macroblocking and blur on fine 2D character line art and painterly backgrounds.
         */
        fun computeMp4BitrateBps(
            outW: Int,
            outH: Int,
            fps: Int,
            quality: ExportQuality = ExportQuality.HIGH_HD
        ): Int {
            val pixels = outW.toLong().coerceAtLeast(160L) * outH.toLong().coerceAtLeast(160L)
            val safeFps = fps.coerceIn(12, 60).toLong()
            val rawBps = (pixels.toDouble() * safeFps.toDouble() * quality.bitsPerPixel.toDouble()).toLong()
            val minBps = when (quality) {
                ExportQuality.STANDARD -> 3_000_000L
                ExportQuality.HIGH_HD -> 6_000_000L
                ExportQuality.ULTRA_MASTER -> 10_000_000L
            }
            val maxBps = when (quality) {
                ExportQuality.STANDARD -> 16_000_000L
                ExportQuality.HIGH_HD -> 32_000_000L
                ExportQuality.ULTRA_MASTER -> 50_000_000L
            }
            return rawBps.coerceIn(minBps, maxBps).toInt()
        }

        private fun buildMp4VideoFormat(
            outW: Int,
            outH: Int,
            fps: Int,
            bitrateBps: Int,
            highProfile: Boolean
        ): MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (highProfile) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                val level = when {
                    outW.toLong() * outH.toLong() > 2_100_000L || fps > 30 -> MediaCodecInfo.CodecProfileLevel.AVCLevel51
                    outW.toLong() * outH.toLong() > 950_000L -> MediaCodecInfo.CodecProfileLevel.AVCLevel42
                    else -> MediaCodecInfo.CodecProfileLevel.AVCLevel4
                }
                setInteger(MediaFormat.KEY_LEVEL, level)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                    setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                    setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                }
            }
        }
    }
}
