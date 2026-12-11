package com.example.engine

import android.graphics.Bitmap

/**
 * Zero-Copy C++17 Pixel Turbo JNI bridge (compiled directly into `libframecraft_py.so`
 * with `-O3` and `-ljnigraphics` `AndroidBitmap_lockPixels`).
 *
 * Accelerates FrameCraft's 4 CPU-heavy pixel kernels while preserving 100% transparent
 * pure-Kotlin fallback when running inside host-JVM unit tests or on non-RGBA_8888 bitmaps:
 *  1. HD / 2K / 4K Export Edge-Preserving Luminance Unsharp Mask (2-row sliding buffer, zero full-frame copy)
 *  2. Animated GIF 6x6x6+Grayscale Quantization + Open-Addressed LZW Sub-Block Compression
 *  3. Character Skin Hue-Cone & Garment Proportional Power-Curve Recoloring (premultiplied-alpha exact)
 *  4. PNG Import 4-Connected Solid-Corner BFS Flood-Fill & Feathered Background Cutout
 */
object NativePixelTurbo {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    init {
        isNativeLoaded = try {
            System.loadLibrary("framecraft_py")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private external fun nativeSharpenBitmapInPlace(
        bitmap: Bitmap,
        strength: Float,
        threshold: Int,
        maxHalo: Int
    ): Boolean

    private external fun nativeEncodeGifFrameBitmap(bitmap: Bitmap): ByteArray?

    private external fun nativeEncodeGifFrameArgb(pixels: IntArray, count: Int): ByteArray?

    private external fun nativeRecolorBitmapSkinInPlace(
        bitmap: Bitmap,
        targetSkinRgb: Int,
        baseSkinRgb: Int
    ): Boolean

    private external fun nativeRecolorBitmapGarmentRegionInPlace(
        bitmap: Bitmap,
        rx: Int,
        ry: Int,
        rw: Int,
        rh: Int,
        targetGarmentRgb: Int,
        protectSkin: Boolean,
        baseSkinRgb: Int
    ): Boolean

    private external fun nativeRemoveSolidCornerBackgroundArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int
    ): Int

    private external fun nativeRemoveSolidBackgroundBitmapInPlace(
        bitmap: Bitmap,
        tolerance: Int
    ): Boolean

    fun sharpenBitmapInPlace(
        bitmap: Bitmap,
        strength: Float,
        threshold: Int = 5,
        maxHalo: Int = 24
    ): Boolean {
        if (!isNativeLoaded || bitmap.isRecycled || !bitmap.isMutable) return false
        if (bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeSharpenBitmapInPlace(bitmap, strength, threshold, maxHalo)
        }.getOrDefault(false)
    }

    fun encodeGifFrameFromBitmap(bitmap: Bitmap): ByteArray? {
        if (!isNativeLoaded || bitmap.isRecycled) return null
        if (bitmap.config != Bitmap.Config.ARGB_8888) return null
        return runCatching {
            nativeEncodeGifFrameBitmap(bitmap)
        }.getOrNull()
    }

    fun encodeGifFrameFromArgb(pixels: IntArray, count: Int): ByteArray? {
        if (!isNativeLoaded || count <= 0) return null
        return runCatching {
            nativeEncodeGifFrameArgb(pixels, count)
        }.getOrNull()
    }

    fun recolorBitmapSkinInPlace(
        bitmap: Bitmap,
        targetSkinRgb: Int,
        baseSkinRgb: Int? = null
    ): Boolean {
        if (!isNativeLoaded || bitmap.isRecycled || !bitmap.isMutable) return false
        if (bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeRecolorBitmapSkinInPlace(bitmap, targetSkinRgb and 0xFFFFFF, baseSkinRgb ?: -1)
        }.getOrDefault(false)
    }

    fun recolorBitmapGarmentRegionInPlace(
        bitmap: Bitmap,
        rx: Int,
        ry: Int,
        rw: Int,
        rh: Int,
        targetGarmentRgb: Int,
        protectSkin: Boolean = true,
        baseSkinRgb: Int? = null
    ): Boolean {
        if (!isNativeLoaded || bitmap.isRecycled || !bitmap.isMutable) return false
        if (bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeRecolorBitmapGarmentRegionInPlace(
                bitmap = bitmap,
                rx = rx,
                ry = ry,
                rw = rw,
                rh = rh,
                targetGarmentRgb = targetGarmentRgb and 0xFFFFFF,
                protectSkin = protectSkin,
                baseSkinRgb = baseSkinRgb ?: -1
            )
        }.getOrDefault(false)
    }

    /**
     * Returns removed pixel count (`>= 0`) when native turbo handled the BFS flood-fill,
     * or `-1` when caller should execute the pure-Kotlin fallback.
     */
    fun removeSolidCornerBackgroundArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        tolerance: Int = 34
    ): Int {
        if (!isNativeLoaded) return -1
        return runCatching {
            nativeRemoveSolidCornerBackgroundArgb(pixels, width, height, tolerance)
        }.getOrDefault(-1)
    }

    fun removeSolidBackgroundBitmapInPlace(bitmap: Bitmap, tolerance: Int = 36): Boolean {
        if (!isNativeLoaded || bitmap.isRecycled || !bitmap.isMutable) return false
        if (bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeRemoveSolidBackgroundBitmapInPlace(bitmap, tolerance)
        }.getOrDefault(false)
    }
}
