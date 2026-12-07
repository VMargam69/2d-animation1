package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-JVM deterministic math helpers for [StudioProSlider]:
 * fraction conversion, bipolar origin fill ranges, semantic default inference,
 * discrete stepping, and magnetic default-notch snapping.
 */
object StudioProSliderMath {

    fun valueToFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float {
        val span = range.endInclusive - range.start
        if (span <= 0.00001f || !value.isFinite()) return 0f
        return ((value - range.start) / span).coerceIn(0f, 1f)
    }

    fun isBipolarRange(range: ClosedFloatingPointRange<Float>): Boolean =
        range.start < -0.0001f && range.endInclusive > 0.0001f

    fun resolveDefaultValue(
        range: ClosedFloatingPointRange<Float>,
        explicitDefault: Float? = null,
        labelHint: String = ""
    ): Float {
        if (explicitDefault != null && explicitDefault.isFinite()) {
            return explicitDefault.coerceIn(range.start, range.endInclusive)
        }
        val lower = labelHint.lowercase()
        val inferred: Float? = when {
            isBipolarRange(range) -> 0f
            (lower.contains("scale") || lower.contains("zoom") || lower.contains("speed") ||
                lower.contains("flow") || lower.contains("contrast") || lower.contains("saturation") ||
                lower.contains("opacity") || lower.contains("fade") || lower.contains("alpha") ||
                lower.contains("volume")) && 1f in range -> 1f
            (lower.contains("position") || lower.contains("pos ") || lower.contains("center") ||
                lower.contains("horizon") || lower.contains("wind") || lower.contains("stiffness")) &&
                0.5f in range -> 0.5f
            else -> null
        }
        return (inferred ?: range.start).coerceIn(range.start, range.endInclusive)
    }

    fun isAtDefault(
        value: Float,
        defaultValue: Float,
        range: ClosedFloatingPointRange<Float>
    ): Boolean {
        val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
        val eps = (span * 0.008f).coerceAtLeast(0.002f)
        return abs(value - defaultValue) <= eps
    }

    /**
     * Converts normalized drag [fraction] in 0..1 to value in [range], applying discrete [steps]
     * or subtle magnetic snapping near [defaultValue] when [magneticSnapRadius] > 0.
     */
    fun fractionToValue(
        fraction: Float,
        range: ClosedFloatingPointRange<Float>,
        defaultValue: Float? = null,
        steps: Int = 0,
        magneticSnapRadius: Float = 0.022f
    ): Float {
        val clamped = fraction.coerceIn(0f, 1f)
        val span = range.endInclusive - range.start
        if (span <= 0.00001f) return range.start

        if (steps > 0) {
            val idx = (clamped * (steps + 1)).roundToInt().coerceIn(0, steps + 1)
            return (range.start + (idx.toFloat() / (steps + 1).toFloat()) * span)
                .coerceIn(range.start, range.endInclusive)
        }

        if (defaultValue != null && magneticSnapRadius > 0f) {
            val defFrac = valueToFraction(defaultValue, range)
            if (abs(clamped - defFrac) <= magneticSnapRadius) {
                return defaultValue.coerceIn(range.start, range.endInclusive)
            }
        }
        return (range.start + clamped * span).coerceIn(range.start, range.endInclusive)
    }

    /**
     * Returns (startFraction, endFraction) for the active glowing fill bar.
     * Bipolar ranges (-180..+180) fill outward from the zero/default anchor;
     * unipolar ranges fill cleanly from 0f to current fraction.
     */
    fun computeActiveTrackRange(
        fraction: Float,
        defaultFraction: Float,
        bipolar: Boolean
    ): Pair<Float, Float> {
        val f = fraction.coerceIn(0f, 1f)
        if (!bipolar) return 0f to f
        val d = defaultFraction.coerceIn(0f, 1f)
        return if (f >= d) d to f else f to d
    }
}

/**
 * Precision Studio Slider featuring:
 * - Sleek Canvas double-ring thumb (scales smoothly with spring physics while dragging)
 * - Bipolar center-origin glowing track for negative..positive controls (-180..+180)
 * - Magnetic default-notch snapping + throttled tactile haptic detents
 * - Tappable monospace Value Pill Badge with 1-tap reset to semantic default
 * - Full 48dp accessibility touch target & TalkBack semantics, zero vertical-scroll conflict
 */
@Composable
fun StudioProSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Float? = null,
    accentColor: Color = ElectricCyan,
    steps: Int = 0,
    enabled: Boolean = true,
    compact: Boolean = false,
    testTag: String = "",
    onValueChangeFinished: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val resolvedDefault = remember(valueRange, defaultValue, label) {
        StudioProSliderMath.resolveDefaultValue(valueRange, defaultValue, label)
    }
    val atDefault = StudioProSliderMath.isAtDefault(value, resolvedDefault, valueRange)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp)
    ) {
        if (label.isNotEmpty() || valueText.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    color = if (enabled) StudioTextSecondary else StudioTextSecondary.copy(alpha = 0.45f),
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))

                // 1-Tap Reset Value Pill Badge
                val badgeBg = when {
                    !enabled -> StudioObsidian.copy(alpha = 0.5f)
                    !atDefault -> accentColor.copy(alpha = 0.16f)
                    else -> StudioObsidian.copy(alpha = 0.82f)
                }
                val badgeBorder = when {
                    !enabled -> StudioBorder.copy(alpha = 0.4f)
                    !atDefault -> accentColor.copy(alpha = 0.62f)
                    else -> StudioBorder.copy(alpha = 0.75f)
                }
                val badgeModifier = Modifier
                    .heightIn(min = 26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(
                        if (enabled && !atDefault) {
                            Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onValueChange(resolvedDefault)
                                onValueChangeFinished?.invoke()
                            }
                        } else {
                            Modifier
                        }
                    )
                    .then(if (testTag.isNotEmpty()) Modifier.testTag("${testTag}_reset_badge") else Modifier)

                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, badgeBorder),
                    modifier = badgeModifier
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = valueText,
                            color = if (!enabled) {
                                StudioTextSecondary.copy(alpha = 0.5f)
                            } else if (!atDefault) {
                                accentColor
                            } else {
                                StudioTextPrimary
                            },
                            fontSize = if (compact) 10.5.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                        if (enabled && !atDefault) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset $label to default",
                                tint = accentColor.copy(alpha = 0.90f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
            }
        }

        StudioProTrackSlider(
            value = value,
            valueRange = valueRange,
            onValueChange = onValueChange,
            defaultValue = resolvedDefault,
            accentColor = accentColor,
            steps = steps,
            enabled = enabled,
            compact = compact,
            testTag = testTag,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}

/**
 * Standalone Precision Double-Ring Canvas Slider Track (usable inside custom headers
 * such as keyframe rows, timeline zoom bars, and compact inline docks).
 *
 * Uses `detectHorizontalDragGestures` + `detectTapGestures` so vertical scrolling in parent
 * containers works seamlessly while horizontal drags stay rock-solid and accurate.
 */
@Composable
fun StudioProTrackSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Float? = null,
    accentColor: Color = ElectricCyan,
    steps: Int = 0,
    enabled: Boolean = true,
    compact: Boolean = false,
    testTag: String = "",
    onValueChangeFinished: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val resolvedDefault = remember(valueRange, defaultValue) {
        StudioProSliderMath.resolveDefaultValue(valueRange, defaultValue)
    }
    val bipolar = remember(valueRange) { StudioProSliderMath.isBipolarRange(valueRange) }
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val currentFraction = StudioProSliderMath.valueToFraction(clampedValue, valueRange)
    val defaultFraction = StudioProSliderMath.valueToFraction(resolvedDefault, valueRange)

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)
    val latestDefault by rememberUpdatedState(resolvedDefault)
    val latestSteps by rememberUpdatedState(steps)
    val latestEnabled by rememberUpdatedState(enabled)

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var lastHapticNotch by remember { mutableIntStateOf(Int.MIN_VALUE) }

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.24f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "pro_slider_thumb_scale"
    )

    fun dispatchPositionX(posX: Float, padPx: Float) {
        if (!latestEnabled) return
        val usableW = (trackWidthPx - padPx * 2f).coerceAtLeast(1f)
        val rawFrac = ((posX - padPx) / usableW).coerceIn(0f, 1f)
        val nextVal = StudioProSliderMath.fractionToValue(
            fraction = rawFrac,
            range = latestRange,
            defaultValue = latestDefault,
            steps = latestSteps
        )

        // Throttled haptic detents: fire once when snapping to default, hitting min/max, or changing step
        val notchCode = when {
            latestSteps > 0 -> {
                val frac = StudioProSliderMath.valueToFraction(nextVal, latestRange)
                (frac * (latestSteps + 1)).roundToInt() + 100
            }
            StudioProSliderMath.isAtDefault(nextVal, latestDefault, latestRange) -> 0
            nextVal <= latestRange.start + 0.0001f -> -1
            nextVal >= latestRange.endInclusive - 0.0001f -> 1
            else -> Int.MIN_VALUE
        }
        if (notchCode != Int.MIN_VALUE && notchCode != lastHapticNotch) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        lastHapticNotch = notchCode
        latestOnValueChange(nextVal)
    }

    val trackHeightDp = if (compact) 34.dp else 40.dp
    val effectiveAccent = if (enabled) accentColor else StudioTextSecondary.copy(alpha = 0.4f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(trackHeightDp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(clampedValue, valueRange, steps)
                setProgress { target ->
                    if (!enabled) return@setProgress false
                    val coerced = target.coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(coerced)
                    onValueChangeFinished?.invoke()
                    true
                }
            }
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .pointerInput(enabled, valueRange, resolvedDefault, steps) {
                if (!enabled) return@pointerInput
                val padPx = 12.dp.toPx()
                detectTapGestures(
                    onTap = { offset ->
                        dispatchPositionX(offset.x, padPx)
                        latestOnFinished?.invoke()
                    },
                    onDoubleTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnValueChange(latestDefault)
                        latestOnFinished?.invoke()
                    }
                )
            }
            .pointerInput(enabled, valueRange, resolvedDefault, steps) {
                if (!enabled) return@pointerInput
                val padPx = 12.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        dispatchPositionX(startOffset.x, padPx)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dispatchPositionX(change.position.x, padPx)
                    },
                    onDragEnd = {
                        isDragging = false
                        lastHapticNotch = Int.MIN_VALUE
                        latestOnFinished?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        lastHapticNotch = Int.MIN_VALUE
                        latestOnFinished?.invoke()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 12.dp.toPx()
            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
            val cy = size.height * 0.5f
            val trackH = if (compact) 4.5.dp.toPx() else 5.5.dp.toPx()
            val trackTop = cy - trackH * 0.5f
            val cornerR = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            // 1. Recessed studio dark rail + subtle rim
            drawRoundRect(
                color = StudioObsidian,
                topLeft = Offset(padPx, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = cornerR
            )
            drawRoundRect(
                color = StudioBorder.copy(alpha = 0.72f),
                topLeft = Offset(padPx, trackTop),
                size = Size(usableW, trackH),
                cornerRadius = cornerR,
                style = Stroke(width = 1.dp.toPx())
            )

            // 2. Active luminous fill bar (bipolar from center/zero or left-to-thumb)
            val (fillStartFrac, fillEndFrac) = StudioProSliderMath.computeActiveTrackRange(
                fraction = currentFraction,
                defaultFraction = defaultFraction,
                bipolar = bipolar
            )
            val fillLeft = padPx + fillStartFrac * usableW
            val fillWidth = ((fillEndFrac - fillStartFrac) * usableW).coerceAtLeast(0f)
            if (fillWidth > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            effectiveAccent.copy(alpha = 0.65f),
                            effectiveAccent
                        ),
                        startX = fillLeft,
                        endX = fillLeft + fillWidth
                    ),
                    topLeft = Offset(fillLeft, trackTop),
                    size = Size(fillWidth, trackH),
                    cornerRadius = cornerR
                )
            }

            // 3. Optional discrete step ticks (when steps <= 12)
            if (steps in 1..12) {
                val totalStops = steps + 1
                for (i in 0..totalStops) {
                    val tx = padPx + (i.toFloat() / totalStops) * usableW
                    drawCircle(
                        color = StudioTextSecondary.copy(alpha = 0.45f),
                        radius = 1.6.dp.toPx(),
                        center = Offset(tx, cy)
                    )
                }
            }

            // 4. Default / Zero Notch Indicator on track
            if (defaultFraction in 0.03f..0.97f) {
                val notchX = padPx + defaultFraction * usableW
                val notchHalfH = trackH * 0.95f
                drawLine(
                    color = StudioTextPrimary.copy(alpha = 0.58f),
                    start = Offset(notchX, cy - notchHalfH),
                    end = Offset(notchX, cy + notchHalfH),
                    strokeWidth = 1.5.dp.toPx()
                )
            }

            // 5. Signature Double-Ring Precision Thumb
            val thumbX = padPx + currentFraction * usableW
            val outerR = (if (compact) 8.2.dp.toPx() else 9.2.dp.toPx()) * thumbScale
            val innerCoreR = (if (compact) 3.4.dp.toPx() else 3.9.dp.toPx()) * thumbScale

            // Soft active halo ring when dragging
            if (isDragging) {
                drawCircle(
                    color = effectiveAccent.copy(alpha = 0.22f),
                    radius = outerR * 1.55f,
                    center = Offset(thumbX, cy)
                )
            }

            // Dark crisp base disc (separates inner core & outer ring cleanly)
            drawCircle(
                color = StudioObsidian,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
            // Outer precision ring
            drawCircle(
                color = effectiveAccent,
                radius = outerR,
                center = Offset(thumbX, cy),
                style = Stroke(width = 2.2.dp.toPx())
            )
            // Inner glowing precision core
            drawCircle(
                color = if (enabled) Color.White else StudioTextSecondary,
                radius = innerCoreR,
                center = Offset(thumbX, cy)
            )
        }
    }
}
