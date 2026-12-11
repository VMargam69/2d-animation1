package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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
    val quality: ExportQuality = ExportQuality.HIGH_HD,
    val sharpness: ExportSharpness = ExportSharpness.CRISP_PRO,
    val codec: ExportVideoCodec = ExportVideoCodec.AUTO_PRO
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
    val quality: ExportQuality = ExportQuality.HIGH_HD,
    val codecLabel: String = "H.264 High",
    val supersampleFactor: Float = 1f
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
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps,
                    request.resolution, request.quality, request.sharpness, baseFileName, throttledProgress
                )
                ExportFormat.GIF -> exportAnimatedGif(
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps,
                    outW, outH, request.quality, baseFileName, throttledProgress
                )
                ExportFormat.MP4 -> exportMp4Video(
                    exportRenderer, project, scene, charactersById, totalFrames, request.fps,
                    request.resolution, request.quality, request.sharpness, request.codec, baseFileName, throttledProgress
                )
            }
        } finally {
            exportRenderer.clearScaledCache()
        }
    }

    /**
     * Reusable zero-per-frame-allocation SSAA + Edge-Preserving Luminance Sharpen pipeline.
     * Allocates bitmaps and pixel arrays ONCE per export job and recycles them cleanly in [release].
     */
    private class ProFramePipeline private constructor(
        val outW: Int,
        val outH: Int,
        val renderW: Int,
        val renderH: Int,
        val supersampleFactor: Float,
        private val renderBitmap: Bitmap,
        private val renderCanvas: Canvas,
        private val outBitmap: Bitmap,
        private val outCanvas: Canvas?,
        private val srcPixels: IntArray?,
        private val dstPixels: IntArray?,
        private val sharpenStrength: Float,
        private val sharpenThreshold: Int,
        private val sharpenMaxHalo: Int
    ) {
        private val srcRect = Rect(0, 0, renderW, renderH)
        private val dstRect = Rect(0, 0, outW, outH)
        private val downsamplePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

        fun renderAndProcess(
            renderer: SceneRenderer,
            project: ProjectDocument,
            scene: AnimationScene,
            frame: Int,
            fps: Int,
            charactersById: Map<String, CharacterRigDefinition>
        ): Bitmap {
            renderer.renderFrame(
                canvas = renderCanvas,
                width = renderW,
                height = renderH,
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

            // Step 1: High-precision filtered SSAA downscale (e.g. 2560x1440 -> 1280x720 or 2880x1632 -> 1920x1088)
            val targetCanvas = outCanvas
            if (targetCanvas != null && renderBitmap !== outBitmap) {
                targetCanvas.drawBitmap(renderBitmap, srcRect, dstRect, downsamplePaint)
            }

            // Step 2: Luminance-only edge-preserving unsharp mask (zero hue shift, black ink protected)
            if (sharpenStrength > 0.01f) {
                val handledNative = NativePixelTurbo.sharpenBitmapInPlace(
                    bitmap = outBitmap,
                    strength = sharpenStrength,
                    threshold = sharpenThreshold,
                    maxHalo = sharpenMaxHalo
                )
                if (!handledNative) {
                    val src = srcPixels ?: IntArray(outW * outH)
                    val dst = dstPixels ?: IntArray(outW * outH)
                    outBitmap.getPixels(src, 0, outW, 0, 0, outW, outH)
                    ProVideoRenderEngine.applyEdgePreservingLumaSharpen(
                        srcPixels = src,
                        dstPixels = dst,
                        width = outW,
                        height = outH,
                        strength = sharpenStrength,
                        threshold = sharpenThreshold,
                        maxHalo = sharpenMaxHalo
                    )
                    outBitmap.setPixels(dst, 0, outW, 0, 0, outW, outH)
                }
            }
            return outBitmap
        }

        fun release() {
            if (renderBitmap !== outBitmap && !renderBitmap.isRecycled) {
                renderBitmap.recycle()
            }
            if (!outBitmap.isRecycled) {
                outBitmap.recycle()
            }
        }

        companion object {
            fun createOrNull(outW: Int, outH: Int, plan: ProRenderPlan): ProFramePipeline? {
                val useSsaa = plan.usesSupersampling && (plan.renderWidth > outW || plan.renderHeight > outH)
                val renderW = if (useSsaa) plan.renderWidth else outW
                val renderH = if (useSsaa) plan.renderHeight else outH
                val useSharpen = plan.usesSharpening
                val needKotlinScratch = useSharpen && !NativePixelTurbo.isNativeLoaded
                var rBmp: Bitmap? = null
                var oBmp: Bitmap? = null
                return try {
                    rBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    oBmp = if (useSsaa) Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888) else rBmp
                    val srcPix = if (needKotlinScratch) IntArray(outW * outH) else null
                    val dstPix = if (needKotlinScratch) IntArray(outW * outH) else null
                    ProFramePipeline(
                        outW = outW,
                        outH = outH,
                        renderW = renderW,
                        renderH = renderH,
                        supersampleFactor = if (useSsaa) renderW.toFloat() / outW.coerceAtLeast(1).toFloat() else 1f,
                        renderBitmap = rBmp,
                        renderCanvas = Canvas(rBmp),
                        outBitmap = oBmp,
                        outCanvas = if (useSsaa) Canvas(oBmp) else null,
                        srcPixels = srcPix,
                        dstPixels = dstPix,
                        sharpenStrength = plan.sharpenStrength,
                        sharpenThreshold = plan.sharpenThreshold,
                        sharpenMaxHalo = plan.sharpenMaxHalo
                    )
                } catch (_: OutOfMemoryError) {
                    if (oBmp != null && oBmp !== rBmp && !oBmp.isRecycled) oBmp.recycle()
                    if (rBmp != null && !rBmp.isRecycled) rBmp.recycle()
                    null
                }
            }
        }
    }

    private suspend fun exportPngSequence(
        renderer: SceneRenderer,
        project: ProjectDocument,
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>,
        totalFrames: Int,
        fps: Int,
        resolution: ExportResolution,
        quality: ExportQuality,
        sharpness: ExportSharpness,
        baseName: String,
        onProgress: (Int, Int) -> Unit
    ): ExportOutput {
        val rootDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "FrameCraft/$baseName")
        rootDir.mkdirs()

        val plan = ProVideoRenderEngine.computeRenderPlan(
            srcWidth = project.width,
            srcHeight = project.height,
            resolution = resolution,
            fps = fps,
            quality = quality,
            sharpness = sharpness,
            codec = ExportVideoCodec.H264_HIGH,
            forMp4 = false,
            maxHeapBytes = Runtime.getRuntime().maxMemory()
        )
        val outW = plan.outWidth
        val outH = plan.outHeight
        val pipeline = ProFramePipeline.createOrNull(outW, outH, plan)
        val fallbackBitmap = if (pipeline == null) Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888) else null
        val fallbackCanvas = fallbackBitmap?.let { Canvas(it) }
        var totalBytes = 0L

        try {
            for (frame in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val frameBitmap = if (pipeline != null) {
                    pipeline.renderAndProcess(renderer, project, scene, frame, fps, charactersById)
                } else {
                    val bmp = requireNotNull(fallbackBitmap)
                    val cnv = requireNotNull(fallbackCanvas)
                    renderer.renderFrame(
                        canvas = cnv,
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
                    bmp
                }
                val frameFile = File(rootDir, String.format(Locale.US, "frame_%04d.png", frame + 1))
                BufferedOutputStream(FileOutputStream(frameFile), 32 * 1024).use { bos ->
                    frameBitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
                }
                totalBytes += frameFile.length()
                onProgress(frame + 1, totalFrames)
            }
        } finally {
            pipeline?.release()
            if (fallbackBitmap != null && !fallbackBitmap.isRecycled) fallbackBitmap.recycle()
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
            quality = quality,
            codecLabel = "PNG Lossless 32-bit",
            supersampleFactor = pipeline?.supersampleFactor ?: 1f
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

    private data class EncoderAttempt(
        val width: Int,
        val height: Int,
        val mime: String,
        val highProfile: Boolean,
        val codecLabel: String
    )

    private suspend fun exportMp4Video(
        renderer: SceneRenderer,
        project: ProjectDocument,
        scene: AnimationScene,
        charactersById: Map<String, CharacterRigDefinition>,
        totalFrames: Int,
        fps: Int,
        resolution: ExportResolution,
        quality: ExportQuality,
        sharpness: ExportSharpness,
        codecPreference: ExportVideoCodec,
        baseName: String,
        onProgress: (Int, Int) -> Unit
    ): ExportOutput {
        // H.264 / H.265 macroblock-aligned dimensions
        var (outW, outH) = computeMp4ExportDimensions(project.width, project.height, resolution.longEdge)

        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "FrameCraft")
        outDir.mkdirs()
        val localFile = File(outDir, "$baseName.mp4")

        val safeFps = fps.coerceIn(12, 60)
        var activeBitrateBps = ProVideoRenderEngine.computeTunedBitrateBps(outW, outH, safeFps, quality, isHevc = false)
        var activeCodecLabel = "H.264 High"
        var activeIsHevc = false

        // Multi-tier hardware encoder negotiation:
        // Tries H.265 HEVC Main (for 2K/4K Auto Pro or explicit H.265) -> H.264 High Profile VBR -> H.264 Std
        // and gracefully steps down 4K -> 2K -> 1080p if older device hardware lacks a 4K encoder.
        fun openConfiguredEncoder(): MediaCodec {
            val wantHevc = codecPreference == ExportVideoCodec.HEVC_H265 ||
                (codecPreference == ExportVideoCodec.AUTO_PRO && maxOf(outW, outH) >= 2560)

            fun MutableList<EncoderAttempt>.addTier(w: Int, h: Int, tryHevc: Boolean) {
                if (tryHevc) {
                    add(EncoderAttempt(w, h, MediaFormat.MIMETYPE_VIDEO_HEVC, true, "H.265 HEVC"))
                }
                add(EncoderAttempt(w, h, MediaFormat.MIMETYPE_VIDEO_AVC, true, "H.264 High"))
                add(EncoderAttempt(w, h, MediaFormat.MIMETYPE_VIDEO_AVC, false, "H.264 Std"))
            }

            val attempts = buildList {
                addTier(outW, outH, wantHevc)
                if (maxOf(outW, outH) > 2560) {
                    val (qhdW, qhdH) = computeMp4ExportDimensions(project.width, project.height, ExportResolution.QHD_1440.longEdge)
                    addTier(qhdW, qhdH, wantHevc)
                }
                if (maxOf(outW, outH) > 1920) {
                    val (fhdW, fhdH) = computeMp4ExportDimensions(project.width, project.height, ExportResolution.FHD_1080.longEdge)
                    addTier(fhdW, fhdH, codecPreference == ExportVideoCodec.HEVC_H265)
                }
            }

            var lastError: Throwable? = null
            for (attempt in attempts) {
                val isHevc = attempt.mime == MediaFormat.MIMETYPE_VIDEO_HEVC
                var codec: MediaCodec? = null
                try {
                    codec = MediaCodec.createEncoderByType(attempt.mime)
                    val bps = ProVideoRenderEngine.computeTunedBitrateBps(attempt.width, attempt.height, safeFps, quality, isHevc)
                    val fmt = buildMp4VideoFormat(attempt.width, attempt.height, safeFps, bps, attempt.mime, attempt.highProfile)
                    codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    outW = attempt.width
                    outH = attempt.height
                    activeBitrateBps = bps
                    activeCodecLabel = attempt.codecLabel
                    activeIsHevc = isHevc
                    return codec
                } catch (err: Throwable) {
                    lastError = err
                    runCatching { codec?.release() }
                }
            }
            throw (lastError ?: IllegalStateException("Failed to configure video encoder"))
        }

        val encoder = openConfiguredEncoder()

        // Compute ProRenderPlan against the settled encoder resolution so SSAA & sharpening
        // automatically fine-tune for 720p (2.0x SSAA), 1080p (1.25x-1.5x SSAA), 2K, or 4K UHD.
        val settledLongEdge = maxOf(outW, outH)
        val settledResolution = when {
            settledLongEdge >= 3200 -> ExportResolution.UHD_4K
            settledLongEdge >= 2200 -> ExportResolution.QHD_1440
            settledLongEdge >= 1600 -> ExportResolution.FHD_1080
            settledLongEdge >= 1080 -> ExportResolution.HD_720
            else -> ExportResolution.SD_480
        }
        val renderPlan = ProVideoRenderEngine.computeRenderPlan(
            srcWidth = outW,
            srcHeight = outH,
            resolution = settledResolution,
            fps = safeFps,
            quality = quality,
            sharpness = sharpness,
            codec = if (activeIsHevc) ExportVideoCodec.HEVC_H265 else ExportVideoCodec.H264_HIGH,
            forMp4 = true,
            maxHeapBytes = Runtime.getRuntime().maxMemory()
        )
        val proPipeline = if (renderPlan.usesSupersampling || renderPlan.usesSharpening) {
            ProFramePipeline.createOrNull(outW, outH, renderPlan)
        } else {
            null
        }
        val blitPaint = Paint(Paint.DITHER_FLAG)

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
                val deadlineMs = SystemClock.uptimeMillis() + if (endOfStream) 8_000L else 2_000L
                var eosRetries = 0
                var iterations = 0
                while (iterations < 1600) {
                    iterations++
                    if (SystemClock.uptimeMillis() > deadlineMs) break
                    val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosRetries++
                            if (eosRetries > 500) break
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
                if (proPipeline != null) {
                    // Pro Pipeline: SSAA render -> high-precision downscale -> edge-preserving luminance sharpen -> 1:1 surface blit
                    val processedBitmap = proPipeline.renderAndProcess(
                        renderer = renderer,
                        project = project,
                        scene = scene,
                        frame = frame,
                        fps = safeFps,
                        charactersById = charactersById
                    )
                    val canvas = inputSurface.lockHardwareCanvas()
                    try {
                        canvas.drawBitmap(processedBitmap, 0f, 0f, blitPaint)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                } else {
                    // Direct 32-bit native hardware canvas path (zero extra copy when 1x & Natural sharpness)
                    val canvas = inputSurface.lockHardwareCanvas()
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
                }
                drainEncoder(endOfStream = false)
                onProgress(frame + 1, totalFrames)
            }

            drainEncoder(endOfStream = true)
            inputSurface.release()
        } finally {
            proPipeline?.release()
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
            quality = quality,
            codecLabel = activeCodecLabel,
            supersampleFactor = proPipeline?.supersampleFactor ?: 1f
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
         * Computes fine-tuned high-clarity video bitrate scaled by resolution, frame rate, and [ExportQuality].
         * Delegates to [ProVideoRenderEngine.computeTunedBitrateBps] for 720p/1080p/2K/4K optimization.
         */
        fun computeMp4BitrateBps(
            outW: Int,
            outH: Int,
            fps: Int,
            quality: ExportQuality = ExportQuality.HIGH_HD,
            isHevc: Boolean = false
        ): Int = ProVideoRenderEngine.computeTunedBitrateBps(outW, outH, fps, quality, isHevc)

        private fun buildMp4VideoFormat(
            outW: Int,
            outH: Int,
            fps: Int,
            bitrateBps: Int,
            mime: String,
            highProfile: Boolean
        ): MediaFormat = MediaFormat.createVideoFormat(mime, outW, outH).apply {
            val pixels = outW.toLong() * outH.toLong()
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // Offline quality priority (1 = best-effort non-realtime quality instead of 0 = low-latency realtime)
            setInteger(MediaFormat.KEY_PRIORITY, 1)

            if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain)
                val hevcLevel = if (pixels > 3_800_000L || fps > 30) {
                    MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel51
                } else {
                    MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel41
                }
                setInteger(MediaFormat.KEY_LEVEL, hevcLevel)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            } else if (highProfile) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                val avcLevel = when {
                    pixels > 4_000_000L -> MediaCodecInfo.CodecProfileLevel.AVCLevel52
                    pixels > 2_100_000L || fps > 30 -> MediaCodecInfo.CodecProfileLevel.AVCLevel51
                    pixels > 950_000L -> MediaCodecInfo.CodecProfileLevel.AVCLevel42
                    else -> MediaCodecInfo.CodecProfileLevel.AVCLevel4
                }
                setInteger(MediaFormat.KEY_LEVEL, avcLevel)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            }
        }
    }
}
