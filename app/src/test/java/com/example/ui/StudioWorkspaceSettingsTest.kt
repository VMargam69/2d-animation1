package com.example.ui

import com.example.model.PanelSurfaceStyle
import com.example.model.ScreenOrientationPreference
import com.example.model.StatusBarPreference
import com.example.model.StudioWorkspaceLayoutMath
import com.example.model.ToolRailStyle
import com.example.model.UiSizeScale
import com.example.viewmodel.ActiveEditorSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioWorkspaceSettingsTest {

    @Test
    fun resolveEffectiveDensityScale_matchesConfiguredPresets() {
        assertEquals(0.86f, StudioWorkspaceLayoutMath.resolveEffectiveDensityScale(UiSizeScale.COMPACT), 0.0001f)
        assertEquals(1.00f, StudioWorkspaceLayoutMath.resolveEffectiveDensityScale(UiSizeScale.NORMAL), 0.0001f)
        assertEquals(1.12f, StudioWorkspaceLayoutMath.resolveEffectiveDensityScale(UiSizeScale.LARGE), 0.0001f)
    }

    @Test
    fun computePortraitSplitFractions_guaranteesZeroViewportBlocking() {
        // Half dock mode gives 52% live canvas + 48% dock
        val (halfCanvas, halfDock) = StudioWorkspaceLayoutMath.computePortraitSplitFractions(
            hasLiveInspectorOpen = true,
            compactDock = false,
            userCanvasFraction = 0.40f
        )
        assertEquals(0.52f, halfCanvas, 0.0001f)
        assertEquals(0.48f, halfDock, 0.0001f)

        // Compact dock mode gives 64% live canvas + 36% dock
        val (compactCanvas, compactDock) = StudioWorkspaceLayoutMath.computePortraitSplitFractions(
            hasLiveInspectorOpen = true,
            compactDock = true,
            userCanvasFraction = 0.40f
        )
        assertEquals(0.64f, compactCanvas, 0.0001f)
        assertEquals(0.36f, compactDock, 0.0001f)

        // Timeline mode respects clamped user drag fraction
        val (clampedLow, _) = StudioWorkspaceLayoutMath.computePortraitSplitFractions(false, false, 0.10f)
        assertEquals(0.32f, clampedLow, 0.0001f)
        val (clampedHigh, _) = StudioWorkspaceLayoutMath.computePortraitSplitFractions(false, false, 0.95f)
        assertEquals(0.72f, clampedHigh, 0.0001f)
    }

    @Test
    fun computeLandscapeSplitWeights_andLayoutDetection() {
        assertEquals(0.60f to 0.40f, StudioWorkspaceLayoutMath.computeLandscapeSplitWeights(hasLiveInspectorOpen = true))
        assertEquals(0.64f to 0.36f, StudioWorkspaceLayoutMath.computeLandscapeSplitWeights(hasLiveInspectorOpen = false))

        assertTrue(StudioWorkspaceLayoutMath.isLandscapeStudioLayout(800f, 360f))
        assertFalse(StudioWorkspaceLayoutMath.isLandscapeStudioLayout(360f, 800f))
        assertFalse(StudioWorkspaceLayoutMath.isLandscapeStudioLayout(500f, 360f))

        assertEquals(54f, StudioWorkspaceLayoutMath.resolveLandscapeRailWidthDp(ToolRailStyle.SLIM_ICONS), 0.001f)
        assertEquals(76f, StudioWorkspaceLayoutMath.resolveLandscapeRailWidthDp(ToolRailStyle.ICONS_AND_LABELS), 0.001f)
    }

    @Test
    fun enumParsers_handleValidAndUnknownStringsSafely() {
        assertEquals(StatusBarPreference.HIDDEN_FULLSCREEN, StudioWorkspaceLayoutMath.parseStatusBar("HIDDEN_FULLSCREEN"))
        assertEquals(StatusBarPreference.VISIBLE, StudioWorkspaceLayoutMath.parseStatusBar("INVALID"))
        assertEquals(UiSizeScale.LARGE, StudioWorkspaceLayoutMath.parseUiSize("LARGE"))
        assertEquals(UiSizeScale.NORMAL, StudioWorkspaceLayoutMath.parseUiSize(null))
        assertEquals(ScreenOrientationPreference.LANDSCAPE, StudioWorkspaceLayoutMath.parseOrientation("LANDSCAPE"))
        assertEquals(ScreenOrientationPreference.AUTO, StudioWorkspaceLayoutMath.parseOrientation("UNKNOWN"))
        assertEquals(ToolRailStyle.ICONS_AND_LABELS, StudioWorkspaceLayoutMath.parseToolRailStyle("ICONS_AND_LABELS"))
        assertEquals(PanelSurfaceStyle.TRANSLUCENT, StudioWorkspaceLayoutMath.parsePanelStyle("TRANSLUCENT"))
    }

    @Test
    fun activeEditorSheet_classifiesAll14LiveInspectorsAsInlineNonBlocking() {
        val expectedInline = listOf(
            ActiveEditorSheet.SCENE_VFX_STUDIO,
            ActiveEditorSheet.TRANSFORM_INSPECTOR,
            ActiveEditorSheet.CHARACTER_ACTING_PROPS,
            ActiveEditorSheet.CAMERA_CHROMA_STUDIO,
            ActiveEditorSheet.PSEUDO_3D_INSPECTOR,
            ActiveEditorSheet.TEARS_FX_INSPECTOR,
            ActiveEditorSheet.SHADOW_INSPECTOR,
            ActiveEditorSheet.COLOR_ADJUST_INSPECTOR,
            ActiveEditorSheet.MASK_INSPECTOR,
            ActiveEditorSheet.SPEED_SETTINGS,
            ActiveEditorSheet.TRANSITIONS,
            ActiveEditorSheet.EASING_CURVE_EDITOR,
            ActiveEditorSheet.LAYER_MANAGER,
            ActiveEditorSheet.BACKGROUND_PICKER
        )
        for (sheet in expectedInline) {
            assertTrue("Expected $sheet to dock inline without blocking canvas", sheet.isInlineLiveInspector())
        }

        val expectedModal = listOf(
            ActiveEditorSheet.NONE,
            ActiveEditorSheet.PROJECT_SETTINGS,
            ActiveEditorSheet.WORKSPACE_SETTINGS,
            ActiveEditorSheet.EXPORT_DIALOG,
            ActiveEditorSheet.ADD_SHAPE,
            ActiveEditorSheet.ADD_TEXT,
            ActiveEditorSheet.TEMPLATES,
            ActiveEditorSheet.DIRECTOR_SCRIPT_STUDIO,
            ActiveEditorSheet.TUTORIAL_GUIDE
        )
        for (sheet in expectedModal) {
            assertFalse("Expected $sheet to stay modal/setup", sheet.isInlineLiveInspector())
        }
    }
}
