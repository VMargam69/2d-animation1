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

    @Test
    fun landscapeCollapsedTimelineHeight_scalesWithUiSizeAndClampsOnCompactScreens() {
        // Standard 412dp+ landscape workspace (~370dp below 42dp toolbar)
        assertEquals(
            68f,
            StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(370f, UiSizeScale.COMPACT),
            0.001f
        )
        assertEquals(
            70f,
            StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(370f, UiSizeScale.NORMAL),
            0.001f
        )
        assertEquals(
            74f,
            StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(370f, UiSizeScale.LARGE),
            0.001f
        )

        // Compact 360dp landscape phone (~318dp workspace below 42dp toolbar)
        val compactCollapsed = StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(318f, UiSizeScale.NORMAL)
        assertEquals(70f, compactCollapsed, 0.001f)
        val canvasRemainingFraction = (318f - compactCollapsed) / 318f
        assertTrue(
            "Collapsed mode should give ~75%..80% live canvas height, got $canvasRemainingFraction",
            canvasRemainingFraction in 0.74f..0.82f
        )

        // Ultra-short multi-window viewport (185dp workspace) clamps safely without collapsing canvas
        val clampedShort = StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(185f, UiSizeScale.LARGE)
        assertTrue("Collapsed height should clamp safely on ultra-short viewports: $clampedShort", clampedShort in 64f..68f)
        assertTrue("Canvas preview above collapsed timeline must stay >= 117dp", 185f - clampedShort >= 117f)
    }

    @Test
    fun landscapeExpandedTimelineBounds_guaranteeMinimumLiveCanvasPreviewStrip() {
        // Compact 360dp phone (~318dp workspace below toolbar)
        val compactWorkspace = 318f
        val compactExpanded = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineHeightDp(compactWorkspace)
        val compactFraction = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineFraction(compactWorkspace)
        assertEquals(159f, compactExpanded, 0.001f)
        assertEquals(0.50f, compactFraction, 0.001f)
        assertTrue(
            "Compact phone expanded timeline must leave >= 120dp live canvas preview",
            compactWorkspace - compactExpanded >= 120f
        )

        // Standard 412dp phone (~370dp workspace)
        val stdWorkspace = 370f
        val stdExpanded = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineHeightDp(stdWorkspace)
        val stdFraction = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineFraction(stdWorkspace)
        assertTrue("Standard expanded fraction must stay ~48%-52%, got $stdFraction", stdFraction in 0.48f..0.52f)
        assertTrue("Standard expanded timeline must leave >= 120dp canvas", stdWorkspace - stdExpanded >= 120f)

        // Tight 250dp split-screen height must clamp expanded timeline so canvas stays >= 120dp
        val tightWorkspace = 250f
        val tightExpanded = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineHeightDp(tightWorkspace, minCanvasPreviewDp = 120f)
        assertTrue(
            "Tight viewport must preserve >= 120dp live canvas preview (left ${tightWorkspace - tightExpanded}dp)",
            tightWorkspace - tightExpanded >= 120f
        )
    }

    @Test
    fun landscapeRightInspectorWidth_preservesAtLeast54PercentCanvasWidth() {
        val narrowStage = 520f
        val narrowInspector = StudioWorkspaceLayoutMath.computeLandscapeRightInspectorWidthDp(narrowStage)
        assertTrue(
            "Narrow landscape stage must keep >= 54% live canvas width",
            (narrowStage - narrowInspector) / narrowStage >= 0.54f
        )

        val wideTabletStage = 1000f
        val tabletInspector = StudioWorkspaceLayoutMath.computeLandscapeRightInspectorWidthDp(wideTabletStage)
        assertEquals(360f, tabletInspector, 0.001f)
        assertTrue("Wide tablet inspector must cap at 360dp", tabletInspector <= 360f)
    }

    @Test
    fun landscapeLeftQuickStripVisibility_showsOnlyWhenWideMarginCollapsedUnzoomedNoInspector() {
        // Wide landscape stage (780dp x 280dp, 16:9 aspect -> fitWidth = 270 * 1.7778 = 480dp, leftMargin = 150dp >= 52dp)
        val wideLeftMargin = StudioWorkspaceLayoutMath.computeLandscapeCanvasLeftMarginDp(
            canvasContainerWidthDp = 780f,
            canvasContainerHeightDp = 280f,
            stageAspectRatio = 16f / 9f
        )
        assertEquals(150f, wideLeftMargin, 0.5f)
        assertTrue(
            "Should show floating quick strip in wide collapsed unzoomed Landscape without inspector",
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = false,
                canvasZoom = 1.0f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )
        assertTrue(
            "Boundary zoom 1.05f should still allow quick strip",
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = false,
                canvasZoom = 1.05f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )

        // Portrait mode -> always false
        assertFalse(
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = false,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = false,
                canvasZoom = 1.0f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )

        // Right Inspector open -> auto-hide
        assertFalse(
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = true,
                isTimelineExpanded = false,
                canvasZoom = 1.0f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )

        // Expanded NLE Timeline -> auto-hide
        assertFalse(
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = true,
                canvasZoom = 1.0f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )

        // Zoomed canvas (> 1.05f) -> auto-hide
        assertFalse(
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = false,
                canvasZoom = 1.06f,
                canvasContainerWidthDp = 780f,
                canvasContainerHeightDp = 280f,
                stageAspectRatio = 16f / 9f
            )
        )

        // Narrow landscape stage where 16:9 canvas nearly fills width (520dp x 300dp -> leftMargin = 6dp < 52dp) -> auto-hide
        val tightMargin = StudioWorkspaceLayoutMath.computeLandscapeCanvasLeftMarginDp(
            canvasContainerWidthDp = 520f,
            canvasContainerHeightDp = 300f,
            stageAspectRatio = 16f / 9f
        )
        assertTrue("Expected tight left margin < 52dp, got $tightMargin", tightMargin < 52f)
        assertFalse(
            StudioWorkspaceLayoutMath.shouldShowLandscapeCanvasLeftQuickStrip(
                isLandscapeStudioLayout = true,
                hasAnyLiveDockOpen = false,
                isTimelineExpanded = false,
                canvasZoom = 1.0f,
                canvasContainerWidthDp = 520f,
                canvasContainerHeightDp = 300f,
                stageAspectRatio = 16f / 9f
            )
        )
    }

    @Test
    fun miniScrubberXToFrame_mapsInsetBoundsAccuratelyAcrossZeroToMaxFrame() {
        val widthPx = 420f
        val insetPx = 10f
        val maxFrame = 240

        // Touch at or left of start inset maps cleanly to frame 0
        assertEquals(0, StudioWorkspaceLayoutMath.mapScrubberXToFrame(0f, widthPx, insetPx, maxFrame))
        assertEquals(0, StudioWorkspaceLayoutMath.mapScrubberXToFrame(10f, widthPx, insetPx, maxFrame))

        // Midpoint maps cleanly to half of maxFrame
        assertEquals(120, StudioWorkspaceLayoutMath.mapScrubberXToFrame(210f, widthPx, insetPx, maxFrame))

        // Touch at or right of end inset maps cleanly to maxFrame
        assertEquals(240, StudioWorkspaceLayoutMath.mapScrubberXToFrame(410f, widthPx, insetPx, maxFrame))
        assertEquals(240, StudioWorkspaceLayoutMath.mapScrubberXToFrame(460f, widthPx, insetPx, maxFrame))

        // Zero maxFrame stays safe
        assertEquals(0, StudioWorkspaceLayoutMath.mapScrubberXToFrame(210f, widthPx, insetPx, 0))
    }
}


