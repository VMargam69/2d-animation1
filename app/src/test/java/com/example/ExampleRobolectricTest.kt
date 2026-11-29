package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.data.BuiltInCatalog
import com.example.engine.*
import com.example.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("FrameCraft", appName)
    }

    @Test
    fun `render scene and encode valid animated GIF89a offline`() {
        val project = BuiltInCatalog.sceneTemplates.first().buildProject("Gif Test")
        val charsById = BuiltInCatalog.builtInCharacters.associateBy { it.id }
        val renderer = SceneRenderer { _, _ -> null }

        val w = 160
        val h = 90
        val encoder = GifEncoder(width = w, height = h, delayCentiseconds = 4, loopCount = 0)
        encoder.start()

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (frame in 0 until 6) {
            renderer.renderFrame(
                canvas = canvas,
                width = w,
                height = h,
                scene = project.activeScene,
                frame = frame * 4,
                fps = 24,
                charactersById = charsById,
                drawEditorOverlays = false
            )
            encoder.addFrame(bitmap)
        }
        bitmap.recycle()

        val out = ByteArrayOutputStream()
        encoder.finish(out)
        val bytes = out.toByteArray()
        assertTrue("GIF output should be non-empty", bytes.size > 800)
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B.toByte(), bytes.last())
    }

    @Test
    fun `export PNG sequence writes valid PNG files to offline storage`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val project = BuiltInCatalog.sceneTemplates.first().buildProject("Png Test")
        val charsById = BuiltInCatalog.builtInCharacters.associateBy { it.id }
        val renderer = SceneRenderer { _, _ -> null }
        val exporter = AnimationExporter(context, renderer)

        val result = exporter.export(
            project = project,
            charactersById = charsById,
            request = ExportRequest(
                format = ExportFormat.PNG_SEQUENCE,
                resolution = ExportResolution.SD_480,
                fps = 12,
                durationFrames = 4
            )
        ) { _, _ -> }

        assertEquals(4, result.totalFrames)
        assertTrue(result.sizeBytes > 0)
        val dir = File(result.filePath)
        assertTrue(dir.exists() && dir.isDirectory)
        val firstPng = File(dir, "frame_0001.png")
        assertTrue(firstPng.exists())
        val header = firstPng.readBytes().take(4)
        assertEquals(listOf(0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte()), header)
    }

    @Test
    fun `render 2048x2048 4-band SVG atlas at 512px and 2048px preserves all 4 quadrant colors without top-left cropping`() {
        val fourBandSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 2048 2048" width="2048" height="2048">
              <rect x="0" y="0" width="1024" height="1024" fill="#E63946"/>
              <rect x="1024" y="0" width="1024" height="1024" fill="#2A9D8F"/>
              <rect x="0" y="1024" width="1024" height="1024" fill="#2563EB"/>
              <rect x="1024" y="1024" width="1024" height="1024" fill="#F4A261"/>
            </svg>
        """.trimIndent()

        val expectedBySlot = mapOf(
            AtlasPartSlot.HEAD to Triple(0xE6, 0x39, 0x46),
            AtlasPartSlot.CHEST_BODY to Triple(0x2A, 0x9D, 0x8F),
            AtlasPartSlot.HAND_OPEN to Triple(0x25, 0x63, 0xEB),
            AtlasPartSlot.PROP_HAND_R to Triple(0xF4, 0xA2, 0x61)
        )

        for (targetDim in listOf(512, 2048)) {
            val bmp = SvgAtlasRenderer.renderSvgStringToBitmap(fourBandSvg, targetSize = targetDim)
            assertNotNull("SVG bitmap @ ${targetDim}px must render", bmp)
            assertEquals(targetDim, bmp!!.width)
            assertEquals(targetDim, bmp.height)

            val slices = SpriteAtlasEngine.sliceAtlasIntoParts(bmp)
            bmp.recycle()

            for ((slot, expectedRgb) in expectedBySlot) {
                val slice = slices[slot]
                assertNotNull("Slot ${slot.name} @ ${targetDim}px must exist", slice)
                val px = slice!!.getPixel(slice.width / 2, slice.height / 2)
                val a = (px ushr 24) and 0xFF
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                assertTrue("Slot ${slot.name} @ ${targetDim}px must be opaque (a=$a)", a > 240)
                assertTrue(
                    "Slot ${slot.name} @ ${targetDim}px expected RGB $expectedRgb but got ($r,$g,$b)",
                    kotlin.math.abs(r - expectedRgb.first) <= 12 &&
                        kotlin.math.abs(g - expectedRgb.second) <= 12 &&
                        kotlin.math.abs(b - expectedRgb.third) <= 12
                )
            }
            slices.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
