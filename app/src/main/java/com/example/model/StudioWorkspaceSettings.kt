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
