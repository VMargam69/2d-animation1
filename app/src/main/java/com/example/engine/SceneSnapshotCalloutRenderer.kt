package com.example.engine

import android.graphics.*
import com.example.model.*
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Architectural Callout Leader-Line Renderer & Offscreen 2D Scene Snapshot Capturer.
 *
 * - Pure-JVM testable [computeMarginCalloutLayout] routes target dots on stage objects
 *   via clean 2-segment bent leader lines to non-overlapping Left/Right outer margin boxes
 *   so 2D characters and props are NEVER obscured by centered HUD text.
 * - Offscreen `1280x720` JPEG rendering recycles every temporary Bitmap in `try/finally`
 *   to keep peak RAM strictly `< 15 MB`.
 */
object SceneSnapshotCalloutRenderer {

    const val SNAPSHOT_WIDTH = 1280
    const val SNAPSHOT_HEIGHT = 720
    const val MAX_CALLOUTS_PER_VIEW = 8
    private const val MARGIN_PAD_PX = 16f
    private const val BOX_WIDTH_PX = 236f
    private const val BOX_HEIGHT_PX = 44f
    private const val BOX_MIN_GAP_PX = 10f

    enum class CalloutSide { LEFT, RIGHT }

    data class CalloutTarget(
        val id: String,
        val label: String,
        val subtitle: String,
        val anchorX: Float,
        val anchorY: Float,
        val priority: Int,
        val accentColorArgb: Int
    )

    data class PlacedMarginCallout(
        val target: CalloutTarget,
        val side: CalloutSide,
        val boxLeft: Float,
        val boxTop: Float,
        val boxRight: Float,
        val boxBottom: Float,
        val elbowX: Float,
        val elbowY: Float,
        val shelfX: Float,
        val shelfY: Float
    )

    data class RenderedSnapshot(
        val fileName: String,
        val jpegBytes: ByteArray
    )

    /**
     * Pure deterministic layout solver for outer-margin callout boxes with bent 2-segment leader lines.
     * Guarantees:
     *  - Priority ranking: Selected (`100`) -> Characters (`80`) -> Key Props/SVGs/Text (`55`) -> Environment (`30`).
     *  - Capped at [maxCallouts] per view.
     *  - Clamped strictly inside `[MARGIN_PAD_PX .. height - MARGIN_PAD_PX]`.
     *  - Zero box-to-box overlap on both LEFT and RIGHT margins.
     */
    fun computeMarginCalloutLayout(
        targets: List<CalloutTarget>,
        width: Int = SNAPSHOT_WIDTH,
        height: Int = SNAPSHOT_HEIGHT,
        maxCallouts: Int = MAX_CALLOUTS_PER_VIEW
    ): List<PlacedMarginCallout> {
        if (targets.isEmpty() || width <= 0 || height <= 0) return emptyList()
        val w = width.toFloat()
        val h = height.toFloat()
        val boxW = min(BOX_WIDTH_PX, w * 0.24f)
        val boxH = BOX_HEIGHT_PX
        val pad = MARGIN_PAD_PX

        val ranked = targets
            .sortedWith(compareByDescending<CalloutTarget> { it.priority }.thenBy { it.anchorY })
            .take(maxCallouts.coerceAtLeast(1))

        val leftTargets = mutableListOf<CalloutTarget>()
        val rightTargets = mutableListOf<CalloutTarget>()
        for (t in ranked) {
            if (t.anchorX < w * 0.5f) leftTargets.add(t) else rightTargets.add(t)
        }

        // Balance overflow if one side exceeds vertical capacity
        val maxPerSide = max(1, ((h - pad * 2f) / (boxH + BOX_MIN_GAP_PX)).toInt())
        while (leftTargets.size > maxPerSide && rightTargets.size < maxPerSide) {
            rightTargets.add(leftTargets.removeAt(leftTargets.lastIndex))
        }
        while (rightTargets.size > maxPerSide && leftTargets.size < maxPerSide) {
            leftTargets.add(rightTargets.removeAt(rightTargets.lastIndex))
        }

        val placed = mutableListOf<PlacedMarginCallout>()
        placed.addAll(placeMarginColumn(leftTargets, CalloutSide.LEFT, w, h, boxW, boxH, pad))
        placed.addAll(placeMarginColumn(rightTargets, CalloutSide.RIGHT, w, h, boxW, boxH, pad))
        return placed
    }

    private fun placeMarginColumn(
        items: List<CalloutTarget>,
        side: CalloutSide,
        w: Float,
        h: Float,
        boxW: Float,
        boxH: Float,
        pad: Float
    ): List<PlacedMarginCallout> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedBy { it.anchorY }
        val minTop = pad + 34f // Leave clean breathing room under top view title banner
        val maxTop = (h - pad - boxH).coerceAtLeast(minTop)
        val step = boxH + BOX_MIN_GAP_PX

        // Initial desired top Y aligned to each target's anchorY
        val tops = FloatArray(sorted.size) { i ->
            (sorted[i].anchorY - boxH * 0.5f).coerceIn(minTop, maxTop)
        }

        // Forward push pass to eliminate overlaps downward
        for (i in 1 until tops.size) {
            if (tops[i] < tops[i - 1] + step) {
                tops[i] = tops[i - 1] + step
            }
        }
        // Backward clamp pass if bottom overflowed maxTop
        if (tops.last() > maxTop) {
            tops[tops.lastIndex] = maxTop
            for (i in tops.lastIndex - 1 downTo 0) {
                val ceiling = tops[i + 1] - step
                if (tops[i] > ceiling) {
                    tops[i] = ceiling
                }
            }
        }
        // Final hard clamp in case screen height is tiny
        for (i in tops.indices) {
            tops[i] = tops[i].coerceIn(minTop, maxTop)
        }

        val boxLeft = if (side == CalloutSide.LEFT) pad else (w - pad - boxW)
        val boxRight = boxLeft + boxW
        val shelfX = if (side == CalloutSide.LEFT) boxRight else boxLeft
        val elbowOffset = 20f

        return sorted.mapIndexed { i, target ->
            val top = tops[i]
            val bottom = top + boxH
            val cy = (top + bottom) * 0.5f
            val elbowX = if (side == CalloutSide.LEFT) {
                min(target.anchorX, shelfX + elbowOffset)
            } else {
                max(target.anchorX, shelfX - elbowOffset)
            }
            PlacedMarginCallout(
                target = target,
                side = side,
                boxLeft = boxLeft,
                boxTop = top,
                boxRight = boxRight,
                boxBottom = bottom,
                elbowX = elbowX,
                elbowY = cy,
                shelfX = shelfX,
                shelfY = cy
            )
        }
    }

    /**
     * Builds priority-ranked callout targets from an active [AnimationScene] at [frame].
     */
    fun extractSceneCalloutTargets(
        scene: AnimationScene,
        frame: Int,
        selectedClipId: String?,
        width: Int = SNAPSHOT_WIDTH,
        height: Int = SNAPSHOT_HEIGHT
    ): List<CalloutTarget> {
        val layerTypeById = scene.layers.associate { it.id to it.type }
        val activeClips = scene.clips.filter { frame in it.startFrame until it.endFrame }
            .ifEmpty { scene.clips }
        val out = mutableListOf<CalloutTarget>()

        for (clip in activeClips) {
            val lType = layerTypeById[clip.layerId] ?: LayerType.CHARACTER
            val tf = KeyframeEvaluator.evaluate(clip, frame)
            val ax = (tf.x.coerceIn(0.05f, 0.95f)) * width
            val ay = (tf.y.coerceIn(0.08f, 0.92f)) * height
            val isSelected = clip.id == selectedClipId
            val isChar = lType == LayerType.CHARACTER || clip.characterId != null
            val isEnv = lType == LayerType.BACKGROUND || FrameCraftAiKnowledgeCore.isEnvironmentName(clip.name)

            val priority = when {
                isSelected -> 100
                isChar -> 80
                !isEnv -> 55
                else -> 30
            }
            val accent = when {
                isSelected -> 0xFFF59E0B.toInt() // Amber highlight
                isChar -> 0xFF38BDF8.toInt()     // Electric cyan
                !isEnv -> 0xFF10B981.toInt()     // Emerald
                else -> 0xFF94A3B8.toInt()       // Slate environment
            }
            val prefix = if (isSelected) "★ " else ""
            val actionTag = clip.fullBodyAnimationId?.removePrefix("fb_") ?: clip.animationPresetType.name
            val subtitle = String.format(
                Locale.US,
                "(%.2f,%.2f) S:%.1f %s",
                tf.x, tf.y, tf.scaleX, actionTag.take(14)
            )
            out.add(
                CalloutTarget(
                    id = clip.id,
                    label = "$prefix${clip.name.take(18)}",
                    subtitle = subtitle,
                    anchorX = ax,
                    anchorY = ay,
                    priority = priority,
                    accentColorArgb = accent
                )
            )
        }

        // Also include 2D World environment callout when active
        if (scene.vfxConfig.worldConfig.isActive) {
            val wc = scene.vfxConfig.worldConfig
            out.add(
                CalloutTarget(
                    id = "world_2d_env",
                    label = "World: ${wc.biome.name}",
                    subtitle = String.format(Locale.US, "%.1fh • %s", wc.timeOfDayHours, scene.vfxConfig.weatherConfig.style.name),
                    anchorX = width * 0.52f,
                    anchorY = height * 0.18f,
                    priority = 35,
                    accentColorArgb = 0xFF94A3B8.toInt()
                )
            )
        }
        return out
    }

    /**
     * Captures labeled offscreen JPEG snapshots for `EDIT_SCENE` or `CHARACTER_ACTING` Skill packages.
     * Sequential `1280x720` capture with immediate `bitmap.recycle()` (`< 15 MB` peak RAM).
     */
    fun captureSkillSnapshots(
        kind: FrameCraftAiKnowledgeCore.SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        sceneRenderer: SceneRenderer?,
        selectedClipId: String?
    ): List<RenderedSnapshot> {
        if (!kind.includesSceneContext || sceneRenderer == null) return emptyList()
        val scene = project.activeScene
        val fps = project.fps.coerceAtLeast(1)
        val charsById = characters.associateBy { it.id }

        return if (kind.isCharacterFocused) {
            captureCharacter5AngleSnapshots(scene, fps, charsById, sceneRenderer, selectedClipId)
        } else {
            captureSceneTimelineSnapshots(scene, fps, charsById, sceneRenderer, selectedClipId)
        }
    }

    private fun captureSceneTimelineSnapshots(
        scene: AnimationScene,
        fps: Int,
        charsById: Map<String, CharacterRigDefinition>,
        sceneRenderer: SceneRenderer,
        selectedClipId: String?
    ): List<RenderedSnapshot> {
        val lastFrame = (scene.durationFrames - 1).coerceAtLeast(0)
        val midFrame = (lastFrame / 2).coerceAtLeast(0)
        val views = listOf(
            Triple("01_start_frame.jpg", 0, "START FRAME (t=0.0s)"),
            Triple("02_mid_frame.jpg", midFrame, String.format(Locale.US, "MID FRAME (t=%.1fs)", midFrame.toFloat() / fps)),
            Triple("03_end_frame.jpg", lastFrame, String.format(Locale.US, "END FRAME (t=%.1fs)", lastFrame.toFloat() / fps))
        )
        val out = mutableListOf<RenderedSnapshot>()
        for ((fileName, frame, banner) in views) {
            val bytes = renderSingleSnapshotJpeg(
                bannerTitle = "${scene.name} • $banner",
                scene = scene,
                frame = frame,
                fps = fps,
                charsById = charsById,
                sceneRenderer = sceneRenderer,
                selectedClipId = selectedClipId
            )
            if (bytes != null) {
                out.add(RenderedSnapshot(fileName, bytes))
            }
        }
        return out
    }

    private fun captureCharacter5AngleSnapshots(
        scene: AnimationScene,
        fps: Int,
        charsById: Map<String, CharacterRigDefinition>,
        sceneRenderer: SceneRenderer,
        selectedClipId: String?
    ): List<RenderedSnapshot> {
        val heroClip = scene.clips.firstOrNull { it.id == selectedClipId }
            ?: scene.clips.firstOrNull { it.characterId != null }
            ?: return captureSceneTimelineSnapshots(scene, fps, charsById, sceneRenderer, selectedClipId)

        val out = mutableListOf<RenderedSnapshot>()
        val angles = listOf(
            "01_front.jpg" to CharacterOrientation.FRONT,
            "02_three_quarter_front.jpg" to CharacterOrientation.THREE_QUARTER_FRONT,
            "03_side.jpg" to CharacterOrientation.SIDE,
            "04_three_quarter_back.jpg" to CharacterOrientation.THREE_QUARTER_BACK,
            "05_back.jpg" to CharacterOrientation.BACK
        )
        for ((fileName, orient) in angles) {
            val focusedClip = heroClip.copy(
                startFrame = 0,
                durationFrames = max(heroClip.durationFrames, fps * 2),
                orientation = orient,
                flipHorizontal = false,
                keyframes = listOf(TransformKeyframe(frame = 0, x = 0.50f, y = 0.66f, scaleX = 1.25f, scaleY = 1.25f))
            )
            val turnScene = scene.copy(
                clips = listOf(focusedClip),
                cameraBoxes = emptyList(),
                cameraKeyframes = emptyList()
            )
            val bytes = renderSingleSnapshotJpeg(
                bannerTitle = "${heroClip.name} • ${orient.name} TURNAROUND",
                scene = turnScene,
                frame = 0,
                fps = fps,
                charsById = charsById,
                sceneRenderer = sceneRenderer,
                selectedClipId = focusedClip.id
            )
            if (bytes != null) {
                out.add(RenderedSnapshot(fileName, bytes))
            }
        }
        return out
    }

    private fun renderSingleSnapshotJpeg(
        bannerTitle: String,
        scene: AnimationScene,
        frame: Int,
        fps: Int,
        charsById: Map<String, CharacterRigDefinition>,
        sceneRenderer: SceneRenderer,
        selectedClipId: String?
    ): ByteArray? {
        val bmp = Bitmap.createBitmap(SNAPSHOT_WIDTH, SNAPSHOT_HEIGHT, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            sceneRenderer.renderFrame(
                canvas = canvas,
                width = SNAPSHOT_WIDTH,
                height = SNAPSHOT_HEIGHT,
                scene = scene,
                frame = frame,
                fps = fps,
                charactersById = charsById,
                onionSkinEnabled = false,
                showMotionPaths = false,
                selectedClipId = selectedClipId,
                drawEditorOverlays = false,
                isPlaying = false
            )
            val targets = extractSceneCalloutTargets(scene, frame, selectedClipId, SNAPSHOT_WIDTH, SNAPSHOT_HEIGHT)
            val placed = computeMarginCalloutLayout(targets, SNAPSHOT_WIDTH, SNAPSHOT_HEIGHT)
            drawLeaderLineCallouts(canvas, bannerTitle, placed, SNAPSHOT_WIDTH, SNAPSHOT_HEIGHT)

            val baos = ByteArrayOutputStream(64 * 1024)
            bmp.compress(Bitmap.CompressFormat.JPEG, 84, baos)
            baos.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun drawLeaderLineCallouts(
        canvas: Canvas,
        bannerTitle: String,
        placed: List<PlacedMarginCallout>,
        width: Int,
        height: Int
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBD5E1.toInt()
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
        }

        // Top compact banner pill (never blocks center stage)
        val bannerW = min(width - 32f, titlePaint.measureText(bannerTitle) + 32f)
        val bannerRect = RectF(16f, 10f, 16f + bannerW, 38f)
        fillPaint.color = 0xD90A0F1A.toInt()
        canvas.drawRoundRect(bannerRect, 8f, 8f, fillPaint)
        strokePaint.color = 0x9938BDF8.toInt()
        strokePaint.strokeWidth = 1.5f
        canvas.drawRoundRect(bannerRect, 8f, 8f, strokePaint)
        canvas.drawText(bannerTitle, 30f, 29f, titlePaint)

        // Draw bent 2-segment leader lines + target dots + outer-margin dark-glass boxes
        val linePath = Path()
        val rect = RectF()
        for (c in placed) {
            val accent = c.target.accentColorArgb

            // 1. Dark halo under leader line for crisp readability on bright skies
            linePath.reset()
            linePath.moveTo(c.target.anchorX, c.target.anchorY)
            linePath.lineTo(c.elbowX, c.elbowY)
            linePath.lineTo(c.shelfX, c.shelfY)
            strokePaint.color = 0xBB050810.toInt()
            strokePaint.strokeWidth = 4.2f
            canvas.drawPath(linePath, strokePaint)

            strokePaint.color = accent
            strokePaint.strokeWidth = 2.0f
            canvas.drawPath(linePath, strokePaint)

            // 2. Crisp anchor target dot + outer ring (near-zero occlusion!)
            fillPaint.color = 0xFF0A0F1A.toInt()
            canvas.drawCircle(c.target.anchorX, c.target.anchorY, 6.5f, fillPaint)
            fillPaint.color = accent
            canvas.drawCircle(c.target.anchorX, c.target.anchorY, 4.0f, fillPaint)

            // 3. Outer margin dark-glass text box
            rect.set(c.boxLeft, c.boxTop, c.boxRight, c.boxBottom)
            fillPaint.color = 0xDE0B1220.toInt()
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            strokePaint.color = accent
            strokePaint.strokeWidth = 1.6f
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

            val tx = c.boxLeft + 10f
            titlePaint.color = if (abs(accent - 0xFFF59E0B.toInt()) < 2) 0xFFFDE68A.toInt() else 0xFFF8FAFC.toInt()
            canvas.drawText(c.target.label, tx, c.boxTop + 18f, titlePaint)
            canvas.drawText(c.target.subtitle, tx, c.boxTop + 34f, subPaint)
        }
    }
}
