package com.example.model

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StatusBarPreference(val label: String, val subtitle: String) {
    HIDDEN_FULLSCREEN("Hidden (Fullscreen)", "Swipe down to peek"),
    VISIBLE("Visible", "Show clock & battery")
}

enum class UiSizeScale(val label: String, val subtitle: String, val densityScale: Float) {
    COMPACT("Compact 86%", "86% • Max Viewport", 0.86f),
    NORMAL("Normal 100%", "100% • Balanced", 1.00f),
    LARGE("Large 112%", "112% • Easy Touch", 1.12f)
}

enum class ScreenOrientationPreference(val label: String, val subtitle: String) {
    AUTO("Auto", "Follow device rotation"),
    LANDSCAPE("Landscape (Pro)", "Wide side-by-side split"),
    PORTRAIT("Portrait", "1-hand vertical split")
}

enum class ToolRailStyle(val label: String, val subtitle: String) {
    SLIM_ICONS("Slim Icons", "48dp crisp icons only"),
    ICONS_AND_LABELS("Icons + Labels", "Labeled studio rail")
}

enum class PanelSurfaceStyle(val label: String, val subtitle: String, val panelAlpha: Float) {
    SOLID("Solid", "Crisp opaque studio dock", 1.0f),
    TRANSLUCENT("Translucent 88%", "Layered studio surface", 0.88f)
}

@Immutable
data class StudioWorkspaceSettings(
    val statusBar: StatusBarPreference = StatusBarPreference.VISIBLE,
    val uiSize: UiSizeScale = UiSizeScale.NORMAL,
    val orientation: ScreenOrientationPreference = ScreenOrientationPreference.AUTO,
    val toolRailStyle: ToolRailStyle = ToolRailStyle.SLIM_ICONS,
    val panelStyle: PanelSurfaceStyle = PanelSurfaceStyle.SOLID,
    val portraitDockCompact: Boolean = false
)

val LocalWorkspaceSettings = staticCompositionLocalOf { StudioWorkspaceSettings() }

/**
 * Pure-JVM deterministic layout & scaling math for adaptive Portrait/Landscape 2D Studio ergonomics.
 */
object StudioWorkspaceLayoutMath {

    /**
     * Clamps density scale safely so 48dp accessibility touch targets never shrink dangerously
     * and text stays legible on both compact phones and large tablets.
     */
    fun resolveEffectiveDensityScale(scale: UiSizeScale): Float =
        scale.densityScale.coerceIn(0.84f, 1.15f)

    /**
     * Returns (canvasFraction, dockFraction) for Portrait vertical split.
     * Ensures 0% viewport blocking: canvas always stays >= 52% visible in Half mode
     * and expands to 64% in Compact Dock mode.
     */
    fun computePortraitSplitFractions(
        hasLiveInspectorOpen: Boolean,
        compactDock: Boolean,
        userCanvasFraction: Float
    ): Pair<Float, Float> {
        val canvasFrac = if (hasLiveInspectorOpen) {
            if (compactDock) 0.64f else 0.52f
        } else {
            userCanvasFraction.coerceIn(0.32f, 0.72f)
        }
        return canvasFrac to (1f - canvasFrac)
    }

    /**
     * Returns (canvasWeight, rightDockWeight) for Landscape Studio Pro side-by-side split.
     * Gives wider viewport (64%) when Timeline is shown, and balanced 60%/40% when an Inspector
     * with sliders is active so sliders stay comfortable while 2D preview remains 100% live.
     */
    fun computeLandscapeSplitWeights(hasLiveInspectorOpen: Boolean): Pair<Float, Float> {
        return if (hasLiveInspectorOpen) 0.60f to 0.40f else 0.64f to 0.36f
    }

    /**
     * Determines whether the screen should render Landscape Pro Side-by-Side layout
     * based on container dimensions (BoxWithConstraints) rather than fixed device assumptions.
     */
    fun isLandscapeStudioLayout(maxWidthDp: Float, maxHeightDp: Float): Boolean {
        return maxWidthDp > maxHeightDp && maxWidthDp >= 560f
    }

    /**
     * Returns left rail width in dp for Landscape Pro mode depending on [ToolRailStyle].
     */
    fun resolveLandscapeRailWidthDp(style: ToolRailStyle): Float = when (style) {
        ToolRailStyle.SLIM_ICONS -> 54f
        ToolRailStyle.ICONS_AND_LABELS -> 76f
    }

    /**
     * Computes Landscape Collapsed Mini-Timeline height in dp (~68dp..74dp scaled with [uiSize]),
     * clamped safely so the live 2D canvas preview above never collapses on ultra-short screens.
     */
    fun computeLandscapeCollapsedTimelineHeightDp(
        workspaceHeightDp: Float,
        uiSize: UiSizeScale
    ): Float {
        val target = when (uiSize) {
            UiSizeScale.COMPACT -> 68f
            UiSizeScale.NORMAL -> 70f
            UiSizeScale.LARGE -> 74f
        }
        val safeWorkspace = workspaceHeightDp.coerceAtLeast(160f)
        val maxAllowed = (safeWorkspace - 120f).coerceAtLeast(64f)
        return target.coerceAtMost(maxAllowed).coerceIn(64f, 76f)
    }

    /**
     * Computes Landscape Expanded Multi-Track Timeline height in dp (~48%..52% of workspace height),
     * guaranteeing at least [minCanvasPreviewDp] live canvas preview strip above even on compact
     * 360dp landscape phones.
     */
    fun computeLandscapeExpandedTimelineHeightDp(
        workspaceHeightDp: Float,
        minCanvasPreviewDp: Float = 120f
    ): Float {
        val safeWorkspace = workspaceHeightDp.coerceAtLeast(200f)
        val desired = safeWorkspace * 0.50f
        val maxForCanvas = (safeWorkspace - minCanvasPreviewDp).coerceAtLeast(safeWorkspace * 0.42f)
        val minExpanded = 136f.coerceAtMost(maxForCanvas)
        return desired.coerceIn(minExpanded, maxForCanvas)
    }

    /**
     * Returns Landscape Expanded Timeline height as a fraction of workspace height.
     */
    fun computeLandscapeExpandedTimelineFraction(
        workspaceHeightDp: Float,
        minCanvasPreviewDp: Float = 120f
    ): Float {
        val safeWorkspace = workspaceHeightDp.coerceAtLeast(200f)
        return (computeLandscapeExpandedTimelineHeightDp(safeWorkspace, minCanvasPreviewDp) / safeWorkspace)
            .coerceIn(0.36f, 0.58f)
    }

    /**
     * Returns right slide-over inspector drawer width in dp for Landscape mode,
     * leaving at least 55% of the stage width for live 2D canvas preview.
     */
    fun computeLandscapeRightInspectorWidthDp(availableStageWidthDp: Float): Float {
        val safeStage = availableStageWidthDp.coerceAtLeast(320f)
        val desired = (safeStage * 0.38f).coerceIn(248f, 360f)
        return desired.coerceAtMost(safeStage * 0.45f)
    }

    const val MIN_LANDSCAPE_LEFT_QUICK_STRIP_MARGIN_DP = 52f

    /**
     * Computes exact free horizontal pillarbox margin (in dp) on the left of the aspect-fitted
     * stage rect inside `EditorCanvasPane`'s container.
     */
    fun computeLandscapeCanvasLeftMarginDp(
        canvasContainerWidthDp: Float,
        canvasContainerHeightDp: Float,
        stageAspectRatio: Float
    ): Float {
        if (canvasContainerWidthDp <= 0f || canvasContainerHeightDp <= 0f) return 0f
        val safeAspect = stageAspectRatio.coerceIn(0.4f, 2.5f)
        val availW = (canvasContainerWidthDp - 12f).coerceAtLeast(100f)
        val availH = (canvasContainerHeightDp - 10f).coerceAtLeast(88f)
        val fitWidth = minOf(availW, availH * safeAspect).coerceAtLeast(100f)
        return ((canvasContainerWidthDp - fitWidth) * 0.5f).coerceAtLeast(0f)
    }

    /**
     * Pure anti-overlap visibility guard for the Landscape Left-Side Smart Floating Quick-Tools Strip.
     * Returns `true` ONLY when Landscape mode is active, no right inspector is open, timeline is
     * collapsed, zoom is near default (`<= 1.05f`), and free left pillarbox margin is `>= 52.dp`.
     */
    fun shouldShowLandscapeCanvasLeftQuickStrip(
        isLandscapeStudioLayout: Boolean,
        hasAnyLiveDockOpen: Boolean,
        isTimelineExpanded: Boolean,
        canvasZoom: Float,
        canvasContainerWidthDp: Float,
        canvasContainerHeightDp: Float,
        stageAspectRatio: Float
    ): Boolean {
        if (!isLandscapeStudioLayout) return false
        if (hasAnyLiveDockOpen) return false
        if (isTimelineExpanded) return false
        if (canvasZoom > 1.05f) return false
        val leftMarginDp = computeLandscapeCanvasLeftMarginDp(
            canvasContainerWidthDp = canvasContainerWidthDp,
            canvasContainerHeightDp = canvasContainerHeightDp,
            stageAspectRatio = stageAspectRatio
        )
        return leftMarginDp >= MIN_LANDSCAPE_LEFT_QUICK_STRIP_MARGIN_DP
    }

    /**
     * Maps horizontal touch X coordinate inside an inset mini-scrubber track accurately to `[0..maxFrame]`.
     */
    fun mapScrubberXToFrame(
        touchX: Float,
        trackWidthPx: Float,
        insetPx: Float,
        maxFrame: Int
    ): Int {
        if (maxFrame <= 0) return 0
        val safeInset = insetPx.coerceAtLeast(0f).coerceAtMost(trackWidthPx * 0.45f)
        val usableWidth = (trackWidthPx - safeInset * 2f).coerceAtLeast(1f)
        val frac = ((touchX - safeInset) / usableWidth).coerceIn(0f, 1f)
        return kotlin.math.round(frac * maxFrame).toInt().coerceIn(0, maxFrame)
    }

    fun parseStatusBar(name: String?): StatusBarPreference =
        StatusBarPreference.entries.firstOrNull { it.name == name } ?: StatusBarPreference.VISIBLE

    fun parseUiSize(name: String?): UiSizeScale =
        UiSizeScale.entries.firstOrNull { it.name == name } ?: UiSizeScale.NORMAL

    fun parseOrientation(name: String?): ScreenOrientationPreference =
        ScreenOrientationPreference.entries.firstOrNull { it.name == name } ?: ScreenOrientationPreference.AUTO

    fun parseToolRailStyle(name: String?): ToolRailStyle =
        ToolRailStyle.entries.firstOrNull { it.name == name } ?: ToolRailStyle.SLIM_ICONS

    fun parsePanelStyle(name: String?): PanelSurfaceStyle =
        PanelSurfaceStyle.entries.firstOrNull { it.name == name } ?: PanelSurfaceStyle.SOLID
}

/**
 * Offline SharedPreferences persistence store for [StudioWorkspaceSettings].
 */
class StudioWorkspaceSettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadFromPrefs())
    val settings: StateFlow<StudioWorkspaceSettings> = _settings.asStateFlow()

    private fun loadFromPrefs(): StudioWorkspaceSettings = StudioWorkspaceSettings(
        statusBar = StudioWorkspaceLayoutMath.parseStatusBar(prefs.getString(KEY_STATUS_BAR, null)),
        uiSize = StudioWorkspaceLayoutMath.parseUiSize(prefs.getString(KEY_UI_SIZE, null)),
        orientation = StudioWorkspaceLayoutMath.parseOrientation(prefs.getString(KEY_ORIENTATION, null)),
        toolRailStyle = StudioWorkspaceLayoutMath.parseToolRailStyle(prefs.getString(KEY_RAIL_STYLE, null)),
        panelStyle = StudioWorkspaceLayoutMath.parsePanelStyle(prefs.getString(KEY_PANEL_STYLE, null)),
        portraitDockCompact = prefs.getBoolean(KEY_PORTRAIT_COMPACT, false)
    )

    fun update(transform: (StudioWorkspaceSettings) -> StudioWorkspaceSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString(KEY_STATUS_BAR, next.statusBar.name)
            .putString(KEY_UI_SIZE, next.uiSize.name)
            .putString(KEY_ORIENTATION, next.orientation.name)
            .putString(KEY_RAIL_STYLE, next.toolRailStyle.name)
            .putString(KEY_PANEL_STYLE, next.panelStyle.name)
            .putBoolean(KEY_PORTRAIT_COMPACT, next.portraitDockCompact)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "framecraft_workspace_prefs"
        private const val KEY_STATUS_BAR = "status_bar_pref"
        private const val KEY_UI_SIZE = "ui_size_scale"
        private const val KEY_ORIENTATION = "screen_orientation"
        private const val KEY_RAIL_STYLE = "tool_rail_style"
        private const val KEY_PANEL_STYLE = "panel_surface_style"
        private const val KEY_PORTRAIT_COMPACT = "portrait_dock_compact"
    }
}
