package com.example.engine

import com.example.model.AnimationPresetType
import com.example.model.CharacterOrientation
import com.example.model.FacialExpression
import com.example.model.PoseKeyframeOffsets
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.util.ArrayDeque
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Automated pixel-level visual verification harness for [ReferenceHuman2DRenderer].
 *
 * Uses the exact same shared production drawing code via [AwtRef2DCanvas], compares all 5
 * orientations against the uploaded reference turnaround (`image_8a5b8477_c5811283.jpg`),
 * computes Silhouette IoU, Perceptual Color Similarity, and Combined Overall Match %, and
 * writes a 3-row visual diff sheet to `build/reports/ref_comparison.png`.
 */
class ReferenceCharacterVisualMatchTest {

    private class AwtRef2DPath : Ref2DPath {
        val path = Path2D.Float(Path2D.WIND_NON_ZERO)
        override fun reset() = path.reset()
        override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
        override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
        override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) = path.quadTo(cx, cy, x, y)
        override fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) =
            path.curveTo(c1x, c1y, c2x, c2y, x, y)
        override fun close() = path.closePath()
    }

    private class AwtRef2DCanvas(private val g: Graphics2D) : Ref2DCanvas {
        override val primaryPath: Ref2DPath = AwtRef2DPath()
        override val detailPath: Ref2DPath = AwtRef2DPath()

        private data class SavedState(val tx: AffineTransform, val clip: Shape?)
        private val stack = ArrayDeque<SavedState>()

        init {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        }

        private fun unwrap(p: Ref2DPath): Path2D.Float = (p as AwtRef2DPath).path
        private fun argbToColor(argb: Int): Color = Color(argb, true)

        override fun save() {
            stack.push(SavedState(AffineTransform(g.transform), g.clip))
        }

        override fun restore() {
            val s = stack.pop()
            g.transform = s.tx
            g.clip = s.clip
        }

        override fun translate(dx: Float, dy: Float) { g.translate(dx.toDouble(), dy.toDouble()) }
        override fun rotate(deg: Float) { g.rotate(Math.toRadians(deg.toDouble())) }
        override fun scale(sx: Float, sy: Float) { g.scale(sx.toDouble(), sy.toDouble()) }
        override fun clipPath(path: Ref2DPath) { g.clip(unwrap(path)) }

        override fun fillPathSolid(path: Ref2DPath, argb: Int) {
            g.paint = argbToColor(argb)
            g.fill(unwrap(path))
        }

        override fun fillPathLinear(
            path: Ref2DPath,
            x0: Float, y0: Float,
            x1: Float, y1: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            val dx = x1 - x0
            val dy = y1 - y0
            if (dx * dx + dy * dy < 0.001f) {
                fillPathSolid(path, colors[0])
                return
            }
            g.paint = LinearGradientPaint(
                Point2D.Float(x0, y0),
                Point2D.Float(x1, y1),
                stops,
                colors.map(::argbToColor).toTypedArray()
            )
            g.fill(unwrap(path))
        }

        override fun fillPathRadial(
            path: Ref2DPath,
            cx: Float, cy: Float, radius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            g.paint = RadialGradientPaint(
                Point2D.Float(cx, cy),
                radius.coerceAtLeast(0.5f),
                stops,
                colors.map(::argbToColor).toTypedArray()
            )
            g.fill(unwrap(path))
        }

        override fun strokePath(path: Ref2DPath, argb: Int, width: Float) {
            g.paint = argbToColor(argb)
            g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(unwrap(path))
        }

        override fun fillRectSolid(l: Float, t: Float, r: Float, b: Float, argb: Int) {
            g.paint = argbToColor(argb)
            g.fill(Rectangle2D.Float(l, t, r - l, b - t))
        }

        override fun fillRectLinear(
            l: Float, t: Float, r: Float, b: Float,
            x0: Float, y0: Float, x1: Float, y1: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            val dx = x1 - x0
            val dy = y1 - y0
            if (dx * dx + dy * dy < 0.001f) {
                fillRectSolid(l, t, r, b, colors[0])
                return
            }
            g.paint = LinearGradientPaint(
                Point2D.Float(x0, y0),
                Point2D.Float(x1, y1),
                stops,
                colors.map(::argbToColor).toTypedArray()
            )
            g.fill(Rectangle2D.Float(l, t, r - l, b - t))
        }

        override fun fillOvalSolid(l: Float, t: Float, r: Float, b: Float, argb: Int) {
            g.paint = argbToColor(argb)
            g.fill(Ellipse2D.Float(l, t, r - l, b - t))
        }

        override fun fillOvalRadial(
            l: Float, t: Float, r: Float, b: Float,
            cx: Float, cy: Float, radius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            g.paint = RadialGradientPaint(
                Point2D.Float(cx, cy),
                radius.coerceAtLeast(0.5f),
                stops,
                colors.map(::argbToColor).toTypedArray()
            )
            g.fill(Ellipse2D.Float(l, t, r - l, b - t))
        }

        override fun strokeOval(l: Float, t: Float, r: Float, b: Float, argb: Int, width: Float) {
            g.paint = argbToColor(argb)
            g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(Ellipse2D.Float(l, t, r - l, b - t))
        }

        override fun fillCircleSolid(cx: Float, cy: Float, radius: Float, argb: Int) {
            fillOvalSolid(cx - radius, cy - radius, cx + radius, cy + radius, argb)
        }

        override fun fillCircleRadial(
            cx: Float, cy: Float, radius: Float,
            fx: Float, fy: Float, gradRadius: Float,
            colors: IntArray,
            stops: FloatArray
        ) {
            g.paint = RadialGradientPaint(
                Point2D.Float(fx, fy),
                gradRadius.coerceAtLeast(0.5f),
                stops,
                colors.map(::argbToColor).toTypedArray()
            )
            g.fill(Ellipse2D.Float(cx - radius, cy - radius, radius * 2f, radius * 2f))
        }

        override fun strokeArc(l: Float, t: Float, r: Float, b: Float, startDeg: Float, sweepDeg: Float, argb: Int, width: Float) {
            g.paint = argbToColor(argb)
            g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            // Android drawArc uses clockwise degrees from +X; AWT Arc2D uses counter-clockwise degrees from +X
            g.draw(Arc2D.Float(l, t, r - l, b - t, -startDeg, -sweepDeg, Arc2D.OPEN))
        }

        override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, argb: Int, width: Float) {
            g.paint = argbToColor(argb)
            g.stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(Line2D.Float(x0, y0, x1, y1))
        }
    }

    private data class PoseBox(
        val orientation: CharacterOrientation,
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int
    ) {
        val w: Int get() = x1 - x0 + 1
        val h: Int get() = y1 - y0 + 1
    }

    private data class MatchScore(
        val orientation: CharacterOrientation,
        val silhouetteIoU: Double,
        val colorSimilarity: Double,
        val fullImageSimilarity: Double,
        val overallMatch: Double
    )

    private fun resolveRefImageFile(): File? {
        val candidates = listOf(
            File("../public/assets/aistudio/image_8a5b8477_c5811283.jpg"),
            File("public/assets/aistudio/image_8a5b8477_c5811283.jpg"),
            File("/app/applet/public/assets/aistudio/image_8a5b8477_c5811283.jpg")
        )
        return candidates.firstOrNull { it.exists() }
    }

    private fun isRefForeground(rgb: Int, bgR: Int, bgG: Int, bgB: Int): Boolean {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return abs(r - bgR) + abs(g - bgG) + abs(b - bgB) > 36
    }

    private fun extractFivePoseBoxes(img: BufferedImage): List<PoseBox> {
        val w = img.width
        val maxY = min(img.height, 645) // exclude bottom-right sparkle watermark
        val bg = img.getRGB(10, 10)
        val bgR = (bg shr 16) and 0xFF
        val bgG = (bg shr 8) and 0xFF
        val bgB = bg and 0xFF

        val colCount = IntArray(w)
        for (x in 0 until w) {
            var c = 0
            for (y in 0 until maxY) {
                if (isRefForeground(img.getRGB(x, y), bgR, bgG, bgB)) c++
            }
            colCount[x] = c
        }

        val segments = mutableListOf<Pair<Int, Int>>()
        var inSeg = false
        var segStart = 0
        for (x in 0 until w) {
            if (!inSeg && colCount[x] >= 8) {
                inSeg = true
                segStart = x
            } else if (inSeg && colCount[x] < 4) {
                if (x - segStart > 40) segments.add(segStart to (x - 1))
                inSeg = false
            }
        }
        if (inSeg && w - segStart > 40) segments.add(segStart to (w - 1))

        val orientations = listOf(
            CharacterOrientation.FRONT,
            CharacterOrientation.THREE_QUARTER_FRONT,
            CharacterOrientation.SIDE,
            CharacterOrientation.THREE_QUARTER_BACK,
            CharacterOrientation.BACK
        )
        return segments.take(5).mapIndexed { idx, (x0, x1) ->
            var y0 = maxY
            var y1 = 0
            for (y in 0 until maxY) {
                for (x in x0..x1) {
                    if (isRefForeground(img.getRGB(x, y), bgR, bgG, bgB)) {
                        if (y < y0) y0 = y
                        if (y > y1) y1 = y
                    }
                }
            }
            PoseBox(orientations[idx], x0, y0, x1, y1)
        }
    }

    private fun renderPoseImage(orientation: CharacterOrientation): BufferedImage {
        val canvasW = 480
        val canvasH = 640
        val img = BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        val awtCanvas = AwtRef2DCanvas(g)
        awtCanvas.save()
        awtCanvas.translate(canvasW * 0.5f, canvasH * 0.50f)
        ReferenceHuman2DRenderer.drawFullReferenceCharacter(
            canvas = awtCanvas,
            orientation = orientation,
            s = 2.65f
        )
        awtCanvas.restore()
        g.dispose()
        return img
    }

    private fun findAlphaBounds(img: BufferedImage): IntArray {
        var minX = img.width
        var minY = img.height
        var maxX = 0
        var maxY = 0
        for (y in 0 until img.height) {
            for (x in 0 until img.width) {
                val a = (img.getRGB(x, y) ushr 24) and 0xFF
                if (a > 24) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        return intArrayOf(minX, minY, maxX, maxY)
    }

    private fun perceptualColorDistance(rgb1: Int, rgb2: Int): Double {
        val r1 = (rgb1 shr 16) and 0xFF
        val g1 = (rgb1 shr 8) and 0xFF
        val b1 = rgb1 and 0xFF
        val r2 = (rgb2 shr 16) and 0xFF
        val g2 = (rgb2 shr 8) and 0xFF
        val b2 = rgb2 and 0xFF
        val rMean = (r1 + r2) * 0.5
        val dr = (r1 - r2).toDouble()
        val dg = (g1 - g2).toDouble()
        val db = (b1 - b2).toDouble()
        return sqrt((2.0 + rMean / 256.0) * dr * dr + 4.0 * dg * dg + (2.0 + (255.0 - rMean) / 256.0) * db * db)
    }

    @Test
    fun verifyFiveViewVisualMatchAgainstReference() {
        val refFile = resolveRefImageFile()
        Assume.assumeTrue("Reference image not present in workspace; skipping turnaround diff", refFile != null)
        val refSheet = ImageIO.read(refFile!!)
        val bgRgb = refSheet.getRGB(10, 10)
        val bgR = (bgRgb shr 16) and 0xFF
        val bgG = (bgRgb shr 8) and 0xFF
        val bgB = bgRgb and 0xFF
        val bgColor = Color(bgR, bgG, bgB)

        val boxes = extractFivePoseBoxes(refSheet)
        assertTrue("Expected 5 reference poses", boxes.size == 5)

        val tileW = 300
        val tileH = 480
        val targetCharH = 440
        val marginTop = 20

        val sheetOut = BufferedImage(tileW * 5, tileH * 3 + 40, BufferedImage.TYPE_INT_RGB)
        val sg = sheetOut.createGraphics()
        sg.color = bgColor
        sg.fillRect(0, 0, sheetOut.width, sheetOut.height)
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        sg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val scores = mutableListOf<MatchScore>()

        boxes.forEachIndexed { idx, box ->
            // 1. Prepare height-normalized Reference tile (matched height = targetCharH, centered X)
            val refTile = BufferedImage(tileW, tileH, BufferedImage.TYPE_INT_RGB)
            val rg = refTile.createGraphics()
            rg.color = bgColor
            rg.fillRect(0, 0, tileW, tileH)
            rg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            val refScale = targetCharH.toDouble() / box.h.toDouble()
            val refDrawW = (box.w * refScale).toInt()
            val refDrawX = (tileW - refDrawW) / 2
            rg.drawImage(
                refSheet,
                refDrawX, marginTop, refDrawX + refDrawW, marginTop + targetCharH,
                box.x0, box.y0, box.x1 + 1, box.y1 + 1,
                null
            )
            rg.dispose()

            // 2. Render our live shared 2D character and height-normalize identically
            val rawRen = renderPoseImage(box.orientation)
            val b = findAlphaBounds(rawRen)
            val rw = max(1, b[2] - b[0] + 1)
            val rh = max(1, b[3] - b[1] + 1)
            val renTile = BufferedImage(tileW, tileH, BufferedImage.TYPE_INT_ARGB)
            val ng = renTile.createGraphics()
            ng.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            val renScale = targetCharH.toDouble() / rh.toDouble()
            val renDrawW = (rw * renScale).toInt()
            val renDrawX = (tileW - renDrawW) / 2
            ng.drawImage(
                rawRen,
                renDrawX, marginTop, renDrawX + renDrawW, marginTop + targetCharH,
                b[0], b[1], b[2] + 1, b[3] + 1,
                null
            )
            ng.dispose()

            // 3. Pixel-by-pixel comparison & diff heatmap generation
            val diffTile = BufferedImage(tileW, tileH, BufferedImage.TYPE_INT_RGB)
            var intersection = 0
            var union = 0
            var overlapColorSimSum = 0.0
            var fullCanvasSimSum = 0.0
            val maxColorDist = 764.83 // max weighted CIE redmean RGB distance

            // Also track region-by-region silhouette IoU (Head 0..26%, Torso/Arms 26..63%, Legs/Shoes 63..100%)
            val zoneInter = IntArray(3)
            val zoneUnion = IntArray(3)
            val zoneColorSum = DoubleArray(3)

            for (y in 0 until tileH) {
                val relY = (y - marginTop).toFloat() / targetCharH.toFloat()
                val zone = when {
                    relY < 0.26f -> 0
                    relY < 0.63f -> 1
                    else -> 2
                }
                for (x in 0 until tileW) {
                    val refPx = refTile.getRGB(x, y)
                    val renPx = renTile.getRGB(x, y)
                    val renA = (renPx ushr 24) and 0xFF
                    val refFg = isRefForeground(refPx, bgR, bgG, bgB)
                    val renFg = renA > 40

                    // Composite rendered pixel over background for full-canvas perceptual check
                    val alphaF = renA / 255.0
                    val compR = ((renPx shr 16 and 0xFF) * alphaF + bgR * (1.0 - alphaF)).toInt()
                    val compG = ((renPx shr 8 and 0xFF) * alphaF + bgG * (1.0 - alphaF)).toInt()
                    val compB = ((renPx and 0xFF) * alphaF + bgB * (1.0 - alphaF)).toInt()
                    val compRgb = (compR shl 16) or (compG shl 8) or compB

                    val fullDist = perceptualColorDistance(refPx, compRgb)
                    fullCanvasSimSum += (1.0 - (fullDist / maxColorDist)).coerceIn(0.0, 1.0)

                    if (refFg || renFg) {
                        union++
                        zoneUnion[zone]++
                        if (refFg && renFg) {
                            intersection++
                            zoneInter[zone]++
                            val cDist = perceptualColorDistance(refPx, compRgb)
                            val cSim = (1.0 - (cDist / maxColorDist)).coerceIn(0.0, 1.0)
                            overlapColorSimSum += cSim
                            zoneColorSum[zone] += cSim
                            // Diff heatmap: green = great color match, yellow/orange = color delta
                            val gVal = (cSim * 220).toInt().coerceIn(40, 220)
                            val rVal = ((1.0 - cSim) * 255).toInt().coerceIn(0, 255)
                            diffTile.setRGB(x, y, (rVal shl 16) or (gVal shl 8) or 50)
                        } else if (refFg) {
                            // Missing in our render -> Bright Red
                            diffTile.setRGB(x, y, 0xE53935)
                        } else {
                            // Extra in our render -> Bright Blue
                            diffTile.setRGB(x, y, 0x1E88E5)
                        }
                    } else {
                        diffTile.setRGB(x, y, 0x1A202C)
                    }
                }
            }

            val iou = if (union > 0) intersection.toDouble() / union.toDouble() * 100.0 else 0.0
            val colorSim = if (intersection > 0) overlapColorSimSum / intersection.toDouble() * 100.0 else 0.0
            val fullSim = fullCanvasSimSum / (tileW * tileH).toDouble() * 100.0
            val overall = 0.45 * iou + 0.40 * colorSim + 0.15 * fullSim

            val zHeadIou = if (zoneUnion[0] > 0) zoneInter[0] * 100.0 / zoneUnion[0] else 0.0
            val zTorsoIou = if (zoneUnion[1] > 0) zoneInter[1] * 100.0 / zoneUnion[1] else 0.0
            val zLegsIou = if (zoneUnion[2] > 0) zoneInter[2] * 100.0 / zoneUnion[2] else 0.0
            val zHeadCol = if (zoneInter[0] > 0) zoneColorSum[0] * 100.0 / zoneInter[0] else 0.0
            val zTorsoCol = if (zoneInter[1] > 0) zoneColorSum[1] * 100.0 / zoneInter[1] else 0.0
            val zLegsCol = if (zoneInter[2] > 0) zoneColorSum[2] * 100.0 / zoneInter[2] else 0.0

            scores.add(MatchScore(box.orientation, iou, colorSim, fullSim, overall))
            println(
                "MATCH %-20s | Overall=%5.1f%% | IoU=%5.1f%% (Head=%4.1f%% Torso=%4.1f%% Legs=%4.1f%%) | Color=%5.1f%% (H=%4.1f%% T=%4.1f%% L=%4.1f%%) | aspectRef=%.3f aspectRen=%.3f"
                    .format(
                        box.orientation.name,
                        overall,
                        iou, zHeadIou, zTorsoIou, zLegsIou,
                        colorSim, zHeadCol, zTorsoCol, zLegsCol,
                        box.w.toFloat() / box.h,
                        rw.toFloat() / rh
                    )
            )

            // Draw into visual comparison sheet
            val ox = idx * tileW
            sg.drawImage(refTile, ox, 32, null)
            // Composite renTile over matching background color for Row 2
            sg.color = bgColor
            sg.fillRect(ox, 32 + tileH, tileW, tileH)
            sg.drawImage(renTile, ox, 32 + tileH, null)
            sg.drawImage(diffTile, ox, 32 + tileH * 2, null)

            sg.color = Color(0x1E293B)
            sg.font = Font("SansSerif", Font.BOLD, 14)
            sg.drawString("${box.orientation.name}  (${"%.1f".format(overall)}%)", ox + 12, 22)
        }

        val avgOverall = scores.map { it.overallMatch }.average()
        val avgIou = scores.map { it.silhouetteIoU }.average()
        val avgColor = scores.map { it.colorSimilarity }.average()
        println("=========================================================================")
        println("5-VIEW AVERAGE | Overall=${"%.1f".format(avgOverall)}% | Silhouette IoU=${"%.1f".format(avgIou)}% | Color=${"%.1f".format(avgColor)}%")
        println("=========================================================================")

        sg.dispose()
        val outFile = File("build/reports/ref_comparison.png")
        outFile.parentFile.mkdirs()
        ImageIO.write(sheetOut, "png", outFile)
        println("WROTE COMPARISON SHEET: ${outFile.absolutePath}")

        // Generate 3x Zoomed High-Res Facial Structure Comparison Sheet (all 5 heads side-by-side!)
        val faceZoomW = 260
        val faceZoomH = 260
        val faceSheet = BufferedImage(faceZoomW * 5, faceZoomH * 3 + 32, BufferedImage.TYPE_INT_ARGB)
        val fg = faceSheet.createGraphics()
        fg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        fg.color = Color(0xD8DCE4)
        fg.fillRect(0, 0, faceSheet.width, faceSheet.height)
        for ((idx, box) in boxes.withIndex()) {
            val sx0 = idx * tileW + (tileW * 0.20).toInt()
            val sy0 = 32 + (tileH * 0.01).toInt()
            val sw = (tileW * 0.60).toInt()
            val sh = (tileH * 0.34).toInt()
            val dx = idx * faceZoomW
            // Row 1: Target Head Zoom
            fg.drawImage(sheetOut, dx, 32, dx + faceZoomW, 32 + faceZoomH, sx0, sy0, sx0 + sw, sy0 + sh, null)
            // Row 2: Our 2D Render Head Zoom
            fg.drawImage(sheetOut, dx, 32 + faceZoomH, dx + faceZoomW, 32 + faceZoomH * 2, sx0, sy0 + tileH, sx0 + sw, sy0 + tileH + sh, null)
            // Row 3: Pixel Diff Head Zoom
            fg.drawImage(sheetOut, dx, 32 + faceZoomH * 2, dx + faceZoomW, 32 + faceZoomH * 3, sx0, sy0 + tileH * 2, sx0 + sw, sy0 + tileH * 2 + sh, null)
            fg.color = Color(0x1E293B)
            fg.font = Font("SansSerif", Font.BOLD, 13)
            fg.drawString("${box.orientation.name} HEAD", dx + 10, 22)
        }
        fg.dispose()
        val faceFile = File("build/reports/face_comparison.png")
        ImageIO.write(faceSheet, "png", faceFile)
        println("WROTE FACE ZOOM SHEET: ${faceFile.absolutePath}")

        org.junit.Assert.assertTrue(
            "5-view average visual match (${"%.1f".format(avgOverall)}%) should be >= 90.0%",
            avgOverall >= 90.0
        )
    }

    @Test
    fun customBlueprintRendersCleanlyAcrossAllFiveTurnaroundViews() {
        val customHero = Character2DBlueprints.createCustom(
            id = "custom_festival_hero",
            displayName = "Rohan (Teal Kurta)",
            face = FaceStructureSpec(cheekWidth = 15.2f, eyeRy = 3.1f),
            outfit = OutfitSpec(hasMandarinCollar = true, hasPlacketEmbroidery = true, buttonCount = 4),
            body = BodyProportionsSpec(shoulderHalfFront = 22.5f, chestHalfFront = 18.4f, hemHalfFront = 19.6f),
            palette = Character2DPalette(
                topLight = 0xFF4CC9C0L,
                topMid = 0xFF2FA89FL,
                topShadow = 0xFF1F7F78L,
                topDeep = 0xFF155B56L
            )
        )

        for (orientation in CharacterOrientation.entries) {
            val frame = Turnaround2DProjection.solve(orientation, customHero)
            org.junit.Assert.assertTrue("Shoulder half must be positive for $orientation", frame.shoulderHalf > 0f)
            org.junit.Assert.assertTrue("Hem half must be positive for $orientation", frame.hemHalf > 0f)

            val img = BufferedImage(320, 480, BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            val canvas = AwtRef2DCanvas(g)
            canvas.save()
            canvas.translate(160f, 220f)
            ReferenceHuman2DRenderer.drawFullReferenceCharacter(
                canvas = canvas,
                orientation = orientation,
                s = 2.0f,
                blueprint = customHero
            )
            canvas.restore()
            g.dispose()

            var opaquePixels = 0
            for (y in 0 until img.height) {
                for (x in 0 until img.width) {
                    if (((img.getRGB(x, y) ushr 24) and 0xFF) > 128) opaquePixels++
                }
            }
            org.junit.Assert.assertTrue(
                "Custom blueprint should render rich foreground silhouette for $orientation (got $opaquePixels px)",
                opaquePixels > 5000
            )
        }
    }

    @Test
    fun verifyFourXZoomAndTalkingLipSyncAcrossViews() {
        // 1. Verify talking pose waveform produces natural closed pauses AND wide syllable openings
        val sampleTimes = (0..60).map { it * 0.05f } // 0.0s .. 3.0s at 20 Hz
        for (expr in listOf(
            FacialExpression.TALKING,
            FacialExpression.HAPPY,
            FacialExpression.ANGRY,
            FacialExpression.SAD
        )) {
            val openings = sampleTimes.map { t ->
                val base = ProceduralRigRenderer.computePose(AnimationPresetType.TALKING, t)
                base.withOffsets(PoseKeyframeOffsets(), expression = expr).mouthOpen
            }
            val minO = openings.minOrNull() ?: 1f
            val maxO = openings.maxOrNull() ?: 0f
            val distinctSteps = openings.map { (it * 10f).toInt() }.distinct().size
            println("TALK WAVE %-8s | min=%.3f max=%.3f distinctLevels=%d".format(expr.name, minO, maxO, distinctSteps))
            assertTrue("$expr talking should close between syllables (min=$minO)", minO < 0.08f)
            assertTrue("$expr talking should open wide on stressed vowels (max=$maxO)", maxO > 0.60f)
            assertTrue("$expr talking should animate smoothly across >= 6 openness levels (got $distinctSteps)", distinctSteps >= 6)
        }

        // 2. Render 4x Close-Up Zoom Sheet matching user's 3.5x-4x device preview on #101827 background
        val darkStudioBg = Color(0x10, 0x18, 0x27)
        val tileW = 420
        val tileH = 440
        data class ZoomCell(
            val label: String,
            val orientation: CharacterOrientation,
            val expr: FacialExpression
        )
        val zoomCells = listOf(
            ZoomCell("FRONT - Neutral (4x)", CharacterOrientation.FRONT, FacialExpression.NEUTRAL),
            ZoomCell("FRONT - Happy (4x)", CharacterOrientation.FRONT, FacialExpression.HAPPY),
            ZoomCell("3/4 FRONT - Neutral (4x)", CharacterOrientation.THREE_QUARTER_FRONT, FacialExpression.NEUTRAL),
            ZoomCell("SIDE - Neutral (4x)", CharacterOrientation.SIDE, FacialExpression.NEUTRAL)
        )
        val zoomSheet = BufferedImage(tileW * 2, tileH * 2, BufferedImage.TYPE_INT_RGB)
        val zg = zoomSheet.createGraphics()
        zg.color = darkStudioBg
        zg.fillRect(0, 0, zoomSheet.width, zoomSheet.height)
        zg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        zoomCells.forEachIndexed { idx, cell ->
            val gx = (idx % 2) * tileW
            val gy = (idx / 2) * tileH
            val sub = BufferedImage(tileW, tileH, BufferedImage.TYPE_INT_RGB)
            val sg = sub.createGraphics()
            sg.color = darkStudioBg
            sg.fillRect(0, 0, tileW, tileH)
            val canvas = AwtRef2DCanvas(sg)
            canvas.save()
            // Position character so head + collar + upper shoulders fill the 420x440 viewport at s = 7.6f
            canvas.translate(tileW * 0.50f, tileH * 1.18f)
            ReferenceHuman2DRenderer.drawFullReferenceCharacter(
                canvas = canvas,
                orientation = cell.orientation,
                s = 7.6f,
                facialExpression = cell.expr
            )
            canvas.restore()
            sg.color = Color(0x94, 0xA3, 0xB8)
            sg.font = Font("SansSerif", Font.BOLD, 14)
            sg.drawString(cell.label, 14, 24)
            sg.dispose()
            zg.drawImage(sub, gx, gy, null)
        }
        zg.dispose()
        val zoomOut = File("build/reports/zoom_4x_face.png")
        zoomOut.parentFile.mkdirs()
        ImageIO.write(zoomSheet, "png", zoomOut)
        println("WROTE 4X ZOOM SHEET: ${zoomOut.absolutePath}")

        // 3. Render 8-Frame Talking Lip-Sync Strip across syllables, expressions, and orientations
        data class TalkCell(
            val label: String,
            val orientation: CharacterOrientation,
            val expr: FacialExpression,
            val mouthOpen: Float,
            val speechPhase: Float
        )
        val talkCells = listOf(
            TalkCell("FRONT Closed (M/P)", CharacterOrientation.FRONT, FacialExpression.TALKING, 0.02f, 0.1f),
            TalkCell("FRONT Parted (Ee)", CharacterOrientation.FRONT, FacialExpression.TALKING, 0.24f, 0.4f),
            TalkCell("FRONT Open (Ah)", CharacterOrientation.FRONT, FacialExpression.TALKING, 0.60f, 0.8f),
            TalkCell("FRONT Wide (Oh)", CharacterOrientation.FRONT, FacialExpression.TALKING, 0.92f, 1.3f),
            TalkCell("3/4 FRONT Talk", CharacterOrientation.THREE_QUARTER_FRONT, FacialExpression.TALKING, 0.65f, 0.9f),
            TalkCell("SIDE Talk", CharacterOrientation.SIDE, FacialExpression.TALKING, 0.65f, 0.9f),
            TalkCell("ANGRY Talk", CharacterOrientation.FRONT, FacialExpression.ANGRY, 0.58f, 0.7f),
            TalkCell("SAD Talk", CharacterOrientation.FRONT, FacialExpression.SAD, 0.46f, 1.1f)
        )
        val talkTileW = 300
        val talkTileH = 320
        val talkSheet = BufferedImage(talkTileW * 4, talkTileH * 2, BufferedImage.TYPE_INT_RGB)
        val tg = talkSheet.createGraphics()
        tg.color = darkStudioBg
        tg.fillRect(0, 0, talkSheet.width, talkSheet.height)

        val mouthRegionSnapshots = mutableListOf<IntArray>()
        talkCells.forEachIndexed { idx, cell ->
            val gx = (idx % 4) * talkTileW
            val gy = (idx / 4) * talkTileH
            val sub = BufferedImage(talkTileW, talkTileH, BufferedImage.TYPE_INT_RGB)
            val sg = sub.createGraphics()
            sg.color = darkStudioBg
            sg.fillRect(0, 0, talkTileW, talkTileH)
            val canvas = AwtRef2DCanvas(sg)
            canvas.save()
            canvas.translate(talkTileW * 0.50f, talkTileH * 1.16f)
            ReferenceHuman2DRenderer.drawFullReferenceCharacter(
                canvas = canvas,
                orientation = cell.orientation,
                s = 5.6f,
                facialExpression = cell.expr,
                mouthOpen = cell.mouthOpen,
                speechPhase = cell.speechPhase
            )
            canvas.restore()
            sg.color = Color(0x94, 0xA3, 0xB8)
            sg.font = Font("SansSerif", Font.BOLD, 13)
            sg.drawString(cell.label, 12, 22)
            sg.dispose()
            tg.drawImage(sub, gx, gy, null)

            if (idx < 4) {
                // Capture mouth ROI pixels for the 4 FRONT syllable states (centered on mouth at y ~ 115px)
                val roi = IntArray(90 * 65)
                sub.getRGB(105, 85, 90, 65, roi, 0, 90)
                mouthRegionSnapshots.add(roi)
            }
        }
        tg.dispose()
        val talkOut = File("build/reports/talking_mouth_strip.png")
        ImageIO.write(talkSheet, "png", talkOut)
        println("WROTE TALKING STRIP: ${talkOut.absolutePath}")

        // Assert that Closed -> Parted -> Open -> Wide visibly change pixels in the mouth ROI!
        for (i in 0 until mouthRegionSnapshots.size - 1) {
            var changedPx = 0
            val a = mouthRegionSnapshots[i]
            val b = mouthRegionSnapshots[i + 1]
            for (k in a.indices) {
                if (perceptualColorDistance(a[k], b[k]) > 18.0) changedPx++
            }
            println("MOUTH DELTA step $i->${i + 1}: $changedPx changed pixels")
            assertTrue("Talking mouth frame $i and ${i + 1} must visibly animate ($changedPx px)", changedPx > 120)
        }
    }
}
