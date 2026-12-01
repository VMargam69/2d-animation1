package com.example.engine

import com.example.model.ExportQuality
import com.example.model.ExportResolution
import com.example.model.ExportSharpness
import com.example.model.ExportVideoCodec
import kotlin.math.roundToInt

/**
 * Deterministic rendering & encoding execution plan computed by [ProVideoRenderEngine].
 * Coordinates Supersampled Anti-Aliasing (SSAA), luminance-only edge-preserving sharpening,
 * codec selection (H.264 High / H.265 4K HEVC), and resolution-aware high-clarity bitrates.
 */
data class ProRenderPlan(
    val outWidth: Int,
    val outHeight: Int,
    val renderWidth: Int,
    val renderHeight: Int,
    val supersampleFactor: Float,
    val sharpenStrength: Float,
    val sharpenThreshold: Int,
    val sharpenMaxHalo: Int,
    val bitrateBps: Int,
    val preferHevc: Boolean
) {
    val usesSupersampling: Boolean
        get() = renderWidth > outWidth || renderHeight > outHeight

    val usesSharpening: Boolean
        get() = sharpenStrength > 0.01f
}

/**
 * 100% Pure-Kotlin Pro Offline Video Rendering Algorithm Engine (ZERO `android.*` imports).
 *
 * Implements studio-grade 2D animation export enhancements:
 * 1. Adaptive Supersampled Anti-Aliasing (SSAA) for 480p / 720p / 1080p renders
 *    (`2.0x` at 720p -> 2560×1440 internal render; `1.25x–1.5x` at 1080p -> up to 2880×1632 internal render)
 *    with automatic heap-budget awareness so low-RAM devices never OOM.
 * 2. Luminance-only, soft-knee, halo-clamped, dark-protected Edge-Preserving Unsharp Mask
 *    that sharpens fine 2D character outlines, eyes, hair, and background textures while keeping
 *    flat sunset skies smooth, hues untouched, and pure black ink/hair deeply black.
 * 3. Resolution-aware H.264 High Profile & H.265 4K HEVC bitrate tuning (fine-tuned specifically
 *    for crisp 720p, 1080p Full HD, 1440p 2K, and true 3840×2160 4K UHD output).
 */
object ProVideoRenderEngine {

    const val MAX_INTERNAL_SSAA_EDGE: Int = 2880
    const val MAX_EXPORT_4K_EDGE: Int = 3840

    /**
     * Computes a deterministic [ProRenderPlan] tuned for maximum crispness across
     * 480p, 720p HD, 1080p Full HD, 1440p 2K, and 4K UHD.
     */
    fun computeRenderPlan(
        srcWidth: Int,
        srcHeight: Int,
        resolution: ExportResolution,
        fps: Int,
        quality: ExportQuality = ExportQuality.HIGH_HD,
        sharpness: ExportSharpness = ExportSharpness.CRISP_PRO,
        codec: ExportVideoCodec = ExportVideoCodec.AUTO_PRO,
        forMp4: Boolean = true,
        maxHeapBytes: Long = 256L * 1024L * 1024L
    ): ProRenderPlan {
        val (outW, outH) = if (forMp4) {
            AnimationExporter.computeMp4ExportDimensions(srcWidth, srcHeight, resolution.longEdge)
        } else {
            AnimationExporter.computeExportDimensions(srcWidth, srcHeight, resolution.longEdge)
        }
        val safeFps = fps.coerceIn(12, 60)
        val outLongEdge = maxOf(outW, outH)

        // Adaptive SSAA factor:
        // - 480p / 720p: 2.0x SSAA (4 subpixel samples per pixel!) in HD Pro / 4K Master, 1.5x in Standard
        // - 1080p Full HD: 1.5x SSAA (2880×1632) in 4K Master, 1.25x (2400×1360) in HD Pro, 1.0x in Standard
        // - 1440p 2K & 4K UHD: already native super-high pixel density -> 1.0x native 32-bit render
        var ssaa = when {
            outLongEdge <= 1360 -> when (quality) {
                ExportQuality.STANDARD -> 1.5f
                ExportQuality.HIGH_HD -> 2.0f
                ExportQuality.ULTRA_MASTER -> 2.0f
            }
            outLongEdge <= 1984 -> when (quality) {
                ExportQuality.STANDARD -> 1.0f
                ExportQuality.HIGH_HD -> 1.25f
                ExportQuality.ULTRA_MASTER -> 1.5f
            }
            else -> 1.0f
        }

        // Heap-safety budget: ensure SSAA buffer stays <= ~12% of max JVM heap so budget phones never OOM
        val maxBufferBytes = (maxHeapBytes / 8L).coerceAtLeast(12L * 1024L * 1024L)
        while (ssaa > 1.01f) {
            val candW = ((outW * ssaa).roundToInt() / 2) * 2
            val candH = ((outH * ssaa).roundToInt() / 2) * 2
            val candLong = maxOf(candW, candH)
            val candBytes = candW.toLong() * candH.toLong() * 4L
            if (candLong <= MAX_INTERNAL_SSAA_EDGE && candBytes <= maxBufferBytes) {
                break
            }
            ssaa = when {
                ssaa > 1.5f -> 1.5f
                ssaa > 1.25f -> 1.25f
                else -> 1.0f
            }
        }

        val renderW = if (ssaa > 1.01f) (((outW * ssaa).roundToInt() / 2) * 2).coerceAtLeast(outW) else outW
        val renderH = if (ssaa > 1.01f) (((outH * ssaa).roundToInt() / 2) * 2).coerceAtLeast(outH) else outH
        val actualSsaa = renderW.toFloat() / outW.coerceAtLeast(1).toFloat()

        val preferHevc = when (codec) {
            ExportVideoCodec.H264_HIGH -> false
            ExportVideoCodec.HEVC_H265 -> true
            ExportVideoCodec.AUTO_PRO -> outLongEdge >= 2560
        }

        // Resolution-aware sharpen fine-tuning:
        // 720p & 1080p benefit from full crispness after SSAA downscale; 4K uses slightly gentler strength
        // to preserve organic fine textures without over-sharpening.
        val resSharpenScale = when {
            outLongEdge <= 1360 -> 1.08f
            outLongEdge <= 1984 -> 1.00f
            outLongEdge <= 2624 -> 0.90f
            else -> 0.80f
        }
        val effectiveSharpStrength = if (sharpness.strength <= 0.001f) {
            0f
        } else {
            (sharpness.strength * resSharpenScale).coerceIn(0f, 0.90f)
        }

        val bitrateBps = computeTunedBitrateBps(
            outW = outW,
            outH = outH,
            fps = safeFps,
            quality = quality,
            isHevc = preferHevc
        )

        return ProRenderPlan(
            outWidth = outW,
            outHeight = outH,
            renderWidth = renderW,
            renderHeight = renderH,
            supersampleFactor = actualSsaa,
            sharpenStrength = effectiveSharpStrength,
            sharpenThreshold = sharpness.threshold,
            sharpenMaxHalo = sharpness.maxHalo,
            bitrateBps = bitrateBps,
            preferHevc = preferHevc
        )
    }

    /**
     * Resolution-aware H.264 / H.265 bitrate calculator fine-tuned specifically so:
     * - 720p HD receives extra bits-per-pixel headroom (10–16 Mbps) to keep faces & thin vector lines razor-sharp.
     * - 1080p Full HD receives broadcast-grade bitrates (18–30 Mbps) for zero motion smearing.
     * - 1440p 2K & 4K UHD scale smoothly up to 80 Mbps (H.264) / 56 Mbps (HEVC — ~1.4x higher coding efficiency).
     */
    fun computeTunedBitrateBps(
        outW: Int,
        outH: Int,
        fps: Int,
        quality: ExportQuality = ExportQuality.HIGH_HD,
        isHevc: Boolean = false
    ): Int {
        val pixels = outW.toLong().coerceAtLeast(160L) * outH.toLong().coerceAtLeast(160L)
        val safeFps = fps.coerceIn(12, 60).toLong()
        val longEdge = maxOf(outW, outH)

        // Lower resolutions (720p / 1080p) get a small detail-protection bpp multiplier so 8x8/16x16
        // macroblocks never soften small character eyes or outlines; 4K stays efficient within decoder limits.
        val resolutionFactor = when {
            longEdge <= 900 -> 1.35
            longEdge <= 1360 -> 1.25
            longEdge <= 1984 -> 1.10
            longEdge <= 2624 -> 0.82
            else -> 0.68
        }
        val codecFactor = if (isHevc) 0.72 else 1.0
        val rawBps = (pixels.toDouble() * safeFps.toDouble() * quality.bitsPerPixel.toDouble() * resolutionFactor * codecFactor).toLong()

        val minBps = when (quality) {
            ExportQuality.STANDARD -> if (isHevc) 3_000_000L else 4_000_000L
            ExportQuality.HIGH_HD -> if (isHevc) 5_500_000L else 8_000_000L
            ExportQuality.ULTRA_MASTER -> if (isHevc) 9_000_000L else 12_000_000L
        }
        val maxBps = when (quality) {
            ExportQuality.STANDARD -> if (isHevc) 24_000_000L else 34_000_000L
            ExportQuality.HIGH_HD -> if (isHevc) 42_000_000L else 60_000_000L
            ExportQuality.ULTRA_MASTER -> if (isHevc) 58_000_000L else 80_000_000L
        }
        return rawBps.coerceIn(minBps, maxBps).toInt()
    }

    /**
     * Zero-allocation, pure-integer Edge-Preserving Luminance Unsharp Mask.
     *
     * Key pro-grade protections:
     * - Luminance-only detail extraction (`Y = (77*R + 150*G + 29*B) >> 8`) preserves exact original hues.
     * - Soft-knee [threshold] gate leaves flat skies, skin tones, and subtle gradients 100% untouched.
     * - Symmetric [maxHalo] clamp prevents harsh white ringing halos around dark outlines.
     * - Dark-ink protection keeps black hair, eyes, and dark line art deeply black (zero grey lift).
     * - Preserves original ARGB alpha channel untouched.
     */
    fun applyEdgePreservingLumaSharpen(
        srcPixels: IntArray,
        dstPixels: IntArray,
        width: Int,
        height: Int,
        strength: Float,
        threshold: Int = 5,
        maxHalo: Int = 24
    ) {
        val total = width * height
        if (width < 3 || height < 3 || srcPixels.size < total || dstPixels.size < total) return
        val gainFixed = (strength.coerceIn(0f, 1.2f) * 256f).roundToInt()
        if (gainFixed <= 0) {
            System.arraycopy(srcPixels, 0, dstPixels, 0, total)
            return
        }
        val thresh = threshold.coerceIn(0, 64)
        val haloLimit = maxHalo.coerceIn(4, 64)

        // Copy top and bottom border rows untouched
        System.arraycopy(srcPixels, 0, dstPixels, 0, width)
        System.arraycopy(srcPixels, (height - 1) * width, dstPixels, (height - 1) * width, width)

        for (y in 1 until height - 1) {
            val row = y * width
            dstPixels[row] = srcPixels[row]
            dstPixels[row + width - 1] = srcPixels[row + width - 1]

            var idx = row + 1
            val endIdx = row + width - 1
            while (idx < endIdx) {
                val c = srcPixels[idx]
                val rC = (c ushr 16) and 0xFF
                val gC = (c ushr 8) and 0xFF
                val bC = c and 0xFF
                val yC = (77 * rC + 150 * gC + 29 * bC) ushr 8

                val l = srcPixels[idx - 1]
                val r = srcPixels[idx + 1]
                val u = srcPixels[idx - width]
                val d = srcPixels[idx + width]

                val yL = (77 * ((l ushr 16) and 0xFF) + 150 * ((l ushr 8) and 0xFF) + 29 * (l and 0xFF)) ushr 8
                val yR = (77 * ((r ushr 16) and 0xFF) + 150 * ((r ushr 8) and 0xFF) + 29 * (r and 0xFF)) ushr 8
                val yU = (77 * ((u ushr 16) and 0xFF) + 150 * ((u ushr 8) and 0xFF) + 29 * (u and 0xFF)) ushr 8
                val yD = (77 * ((d ushr 16) and 0xFF) + 150 * ((d ushr 8) and 0xFF) + 29 * (d and 0xFF)) ushr 8

                val avgNeighbor = (yL + yR + yU + yD) ushr 2
                val detail = yC - avgNeighbor
                val absDetail = if (detail < 0) -detail else detail

                if (absDetail <= thresh) {
                    dstPixels[idx] = c
                } else {
                    val effectiveDetail = if (detail > 0) detail - thresh else detail + thresh
                    var delta = (effectiveDetail * gainFixed) shr 8
                    if (delta > haloLimit) delta = haloLimit
                    else if (delta < -haloLimit) delta = -haloLimit

                    // Dark-ink protection: never lift pure black hair/eyes/outlines toward grey
                    if (delta > 0 && yC < 24) {
                        delta = (delta * yC) / 24
                    }

                    var nR = rC + delta
                    var nG = gC + delta
                    var nB = bC + delta
                    if (nR < 0) nR = 0 else if (nR > 255) nR = 255
                    if (nG < 0) nG = 0 else if (nG > 255) nG = 255
                    if (nB < 0) nB = 0 else if (nB > 255) nB = 255

                    dstPixels[idx] = (c and -0x1000000) or (nR shl 16) or (nG shl 8) or nB
                }
                idx++
            }
        }
    }
}
