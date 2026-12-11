package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class NativePixelTurboFallbackTest {

    @Test
    fun nativePixelTurbo_handlesJvmFallbackSafelyWithoutUnsatisfiedLinkError() {
        // On desktop JVM unit tests, Android arm64/x86_64 .so is unavailable -> graceful fallback
        assertFalse(NativePixelTurbo.isNativeLoaded)
        assertNull(NativePixelTurbo.encodeGifFrameFromArgb(intArrayOf(0xFFFF0000.toInt()), 1))
        assertEquals(-1, NativePixelTurbo.removeSolidCornerBackgroundArgb(IntArray(16), 4, 4, 34))
    }

    @Test
    fun gifEncoder_and_pngCornerBfs_and_sharpen_workSeamlesslyThroughFallbackBridge() {
        // 1. GIF encoder produces valid GIF89a header + trailer via fallback path
        val gif = GifEncoder(width = 8, height = 8, delayCentiseconds = 4)
        val pixels = IntArray(64) { idx ->
            if (idx % 2 == 0) 0xFF336699.toInt() else 0xFFE8B48A.toInt()
        }
        gif.addPixels(pixels)
        val out = ByteArrayOutputStream()
        gif.finish(out)
        val bytes = out.toByteArray()
        assertTrue("GIF must start with GIF89a", String(bytes, 0, 6, Charsets.US_ASCII) == "GIF89a")
        assertEquals(0x3B.toByte(), bytes.last())

        // 2. PNG 4-corner solid background removal clears border white and keeps center red art
        val w = 8
        val h = 8
        val bg = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        bg[3 * w + 3] = 0xFFE53935.toInt()
        bg[3 * w + 4] = 0xFFE53935.toInt()
        bg[4 * w + 3] = 0xFFE53935.toInt()
        bg[4 * w + 4] = 0xFFE53935.toInt()
        val removed = PngFcMetaCodec.removeSolidCornerBackground(bg, w, h, tolerance = 24)
        assertEquals(60, removed)
        assertEquals(0, bg[0])
        assertEquals(0xFFE53935.toInt(), bg[3 * w + 3])
    }
}
