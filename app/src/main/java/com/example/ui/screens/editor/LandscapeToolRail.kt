package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LocalWorkspaceSettings
import com.example.model.StudioWorkspaceLayoutMath
import com.example.model.TimelineClip
import com.example.model.ToolRailStyle
import com.example.ui.theme.*
import com.example.viewmodel.ActiveEditorSheet
import kotlinx.coroutines.flow.StateFlow

/**
 * Vertically scrollable Landscape Pro Left Tool Rail (Slim Icons 54dp or Icons + Labels 76dp).
 * Eliminates the tall bottom bar in Landscape mode so the 2D Stage Preview gets maximum height
 * while keeping every single studio control 1-tap accessible with zero vertical button clipping.
 */
@Composable
fun LandscapeToolRail(
    selectedClip: TimelineClip?,
    activeSheet: ActiveEditorSheet,
    isDrawingMode: Boolean,
    isIkPosingMode: Boolean,
    isBonePoseMode: Boolean,
    isBoneSocketDockOpen: Boolean,
    isCameraKeyMode: Boolean,
    hasActiveVfx: Boolean,
    showGridOverlay: Boolean,
    onOpenCharacters: () -> Unit,
    onOpenPresetsForSelectedChar: () -> Unit,
    onToggleIkPosing: () -> Unit,
    onOpenIkStudio: () -> Unit,
    onToggleBonePose: () -> Unit,
    onOpenBoneSocketDock: () -> Unit,
    onOpenCharacterActingProps: () -> Unit,
    onOpenTransform: () -> Unit,
    onOpenCameraStudio: () -> Unit,
    onToggleCameraKeyMode: () -> Unit,
    onOpenSceneVfx: () -> Unit,
    onOpenPseudo3D: () -> Unit,
    onOpenColorAdjust: () -> Unit,
    onOpenShadowFx: () -> Unit,
    onOpenTearsFx: () -> Unit,
    onOpenMaskInspector: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenTransitions: () -> Unit,
    onOpenEasingCurve: () -> Unit,
    onOpenLayers: () -> Unit,
    onOpenBackground: () -> Unit,
    onOpenShapes: () -> Unit,
    onOpenText: () -> Unit,
    onToggleDrawing: () -> Unit,
    onOpenMedia: () -> Unit,
    onQuickAddImage: () -> Unit,
    onQuickAddAudio: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenDirectorScript: () -> Unit,
    onToggleGridOverlay: () -> Unit,
    onSplitClip: () -> Unit,
    onDuplicateClip: () -> Unit,
    onFlipHorizontal: () -> Unit,
    onDeleteClip: () -> Unit,
    onOpenWorkspaceSettings: () -> Unit,
    playbackFrameFlow: StateFlow<Int>? = null,
    fps: Int = 24,
    isPlaying: Boolean = false,
    onTogglePlayback: (() -> Unit)? = null,
    pinnedDockHeightDp: Dp = 70.dp,
    modifier: Modifier = Modifier
) {
    val wsSettings = LocalWorkspaceSettings.current
    val railStyle = wsSettings.toolRailStyle
    val railWidth = StudioWorkspaceLayoutMath.resolveLandscapeRailWidthDp(railStyle).dp
    val showLabels = railStyle == ToolRailStyle.ICONS_AND_LABELS
    val isCharSelected = selectedClip?.characterId != null
    val hasClip = selectedClip != null

    Surface(
        color = StudioCharcoal.copy(alpha = wsSettings.panelStyle.panelAlpha),
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .testTag("landscape_tool_rail")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Core Stage & Creation Tools
            RailToolButton(
                icon = Icons.Rounded.PersonAdd,
                label = "Chars",
                showLabel = showLabels,
                tint = ElectricCyan,
                testTag = "rail_chars_btn",
                onClick = onOpenCharacters
            )
            RailToolButton(
                icon = Icons.Rounded.AutoAwesome,
                label = "World",
                showLabel = showLabels,
                active = activeSheet == ActiveEditorSheet.SCENE_VFX_STUDIO,
                badgeDot = hasActiveVfx,
                tint = AmberKeyframe,
                testTag = "rail_world_btn",
                onClick = onOpenSceneVfx
            )
            RailToolButton(
                icon = Icons.Rounded.Videocam,
                label = "Camera",
                showLabel = showLabels,
                active = activeSheet == ActiveEditorSheet.CAMERA_CHROMA_STUDIO || isCameraKeyMode,
                tint = AmberKeyframe,
                testTag = "rail_camera_btn",
                onClick = onOpenCameraStudio
            )
            RailToolButton(
                icon = Icons.Rounded.Wallpaper,
                label = "BG",
                showLabel = showLabels,
                active = activeSheet == ActiveEditorSheet.BACKGROUND_PICKER,
                tint = EmeraldLayer,
                testTag = "rail_bg_btn",
                onClick = onOpenBackground
            )
            RailToolButton(
                icon = Icons.Rounded.Layers,
                label = "Layers",
                showLabel = showLabels,
                active = activeSheet == ActiveEditorSheet.LAYER_MANAGER,
                tint = ElectricCyan,
                testTag = "rail_layers_btn",
                onClick = onOpenLayers
            )

            // Context-sensitive Selected Clip / Character Controls
            if (hasClip) {
                HorizontalDivider(color = StudioBorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                RailToolButton(
                    icon = Icons.Rounded.OpenWith,
                    label = "Transform",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.TRANSFORM_INSPECTOR,
                    tint = ElectricCyan,
                    testTag = "rail_transform_btn",
                    onClick = onOpenTransform
                )
                if (isCharSelected) {
                    RailToolButton(
                        icon = Icons.Rounded.AccessibilityNew,
                        label = "IK Pose",
                        showLabel = showLabels,
                        active = isIkPosingMode,
                        tint = AmberKeyframe,
                        testTag = "rail_ik_btn",
                        onClick = onToggleIkPosing
                    )
                    RailToolButton(
                        icon = Icons.Rounded.SportsMartialArts,
                        label = "IK Studio",
                        showLabel = showLabels,
                        active = activeSheet == ActiveEditorSheet.IK_STUDIO,
                        tint = AmberKeyframe,
                        testTag = "rail_ik_studio_btn",
                        onClick = onOpenIkStudio
                    )
                    RailToolButton(
                        icon = Icons.Rounded.Tune,
                        label = "Bones",
                        showLabel = showLabels,
                        active = isBonePoseMode,
                        tint = ElectricCyan,
                        testTag = "rail_bones_btn",
                        onClick = onToggleBonePose
                    )
                    RailToolButton(
                        icon = Icons.Rounded.Mood,
                        label = "Acting",
                        showLabel = showLabels,
                        active = activeSheet == ActiveEditorSheet.CHARACTER_ACTING_PROPS,
                        tint = EmeraldLayer,
                        testTag = "rail_acting_btn",
                        onClick = onOpenCharacterActingProps
                    )
                    RailToolButton(
                        icon = Icons.Rounded.Handyman,
                        label = "Sockets",
                        showLabel = showLabels,
                        active = isBoneSocketDockOpen,
                        tint = EmeraldLayer,
                        testTag = "rail_sockets_btn",
                        onClick = onOpenBoneSocketDock
                    )
                    RailToolButton(
                        icon = Icons.Rounded.DirectionsRun,
                        label = "Actions",
                        showLabel = showLabels,
                        tint = ElectricCyan,
                        testTag = "rail_presets_btn",
                        onClick = onOpenPresetsForSelectedChar
                    )
                    RailToolButton(
                        icon = Icons.Rounded.ViewInAr,
                        label = "2.5D",
                        showLabel = showLabels,
                        active = activeSheet == ActiveEditorSheet.PSEUDO_3D_INSPECTOR,
                        tint = ElectricCyan,
                        testTag = "rail_pseudo3d_btn",
                        onClick = onOpenPseudo3D
                    )
                }
                RailToolButton(
                    icon = Icons.Rounded.ColorLens,
                    label = "Color",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.COLOR_ADJUST_INSPECTOR,
                    tint = ElectricCyan,
                    testTag = "rail_color_btn",
                    onClick = onOpenColorAdjust
                )
                RailToolButton(
                    icon = Icons.Rounded.Contrast,
                    label = "Shadow",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.SHADOW_INSPECTOR,
                    tint = StudioTextPrimary,
                    testTag = "rail_shadow_btn",
                    onClick = onOpenShadowFx
                )
                RailToolButton(
                    icon = Icons.Rounded.WaterDrop,
                    label = "Tears",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.TEARS_FX_INSPECTOR,
                    tint = ElectricCyan,
                    testTag = "rail_tears_btn",
                    onClick = onOpenTearsFx
                )
                RailToolButton(
                    icon = Icons.Rounded.Crop,
                    label = "Mask",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.MASK_INSPECTOR,
                    tint = StudioTextPrimary,
                    testTag = "rail_mask_btn",
                    onClick = onOpenMaskInspector
                )
                RailToolButton(
                    icon = Icons.Rounded.Speed,
                    label = "Speed",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.SPEED_SETTINGS,
                    tint = AmberKeyframe,
                    testTag = "rail_speed_btn",
                    onClick = onOpenSpeed
                )
                RailToolButton(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "Trans",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.TRANSITIONS,
                    tint = ElectricCyan,
                    testTag = "rail_transitions_btn",
                    onClick = onOpenTransitions
                )
                RailToolButton(
                    icon = Icons.Rounded.Timeline,
                    label = "Easing",
                    showLabel = showLabels,
                    active = activeSheet == ActiveEditorSheet.EASING_CURVE_EDITOR,
                    tint = ElectricCyan,
                    testTag = "rail_easing_btn",
                    onClick = onOpenEasingCurve
                )
                RailToolButton(
                    icon = Icons.Rounded.ContentCut,
                    label = "Split",
                    showLabel = showLabels,
                    tint = StudioTextPrimary,
                    testTag = "rail_split_btn",
                    onClick = onSplitClip
                )
                RailToolButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Clone",
                    showLabel = showLabels,
                    tint = StudioTextPrimary,
                    testTag = "rail_duplicate_btn",
                    onClick = onDuplicateClip
                )
                RailToolButton(
                    icon = Icons.Rounded.Flip,
                    label = "Flip",
                    showLabel = showLabels,
                    tint = StudioTextPrimary,
                    testTag = "rail_flip_btn",
                    onClick = onFlipHorizontal
                )
                RailToolButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    showLabel = showLabels,
                    tint = CoralPlayhead,
                    testTag = "rail_delete_btn",
                    onClick = onDeleteClip
                )
            }

            HorizontalDivider(color = StudioBorderSubtle, modifier = Modifier.padding(vertical = 2.dp))

            // Add Assets & Draw / Audio / Script / Workspace Settings
            RailToolButton(
                icon = Icons.Rounded.Brush,
                label = "Draw",
                showLabel = showLabels,
                active = isDrawingMode,
                tint = EmeraldLayer,
                testTag = "rail_draw_btn",
                onClick = onToggleDrawing
            )
            RailToolButton(
                icon = Icons.Rounded.Title,
                label = "Text",
                showLabel = showLabels,
                tint = StudioTextPrimary,
                testTag = "rail_text_btn",
                onClick = onOpenText
            )
            RailToolButton(
                icon = Icons.Rounded.Interests,
                label = "Shape",
                showLabel = showLabels,
                tint = StudioTextPrimary,
                testTag = "rail_shape_btn",
                onClick = onOpenShapes
            )
            RailToolButton(
                icon = Icons.Rounded.Image,
                label = "Photo",
                showLabel = showLabels,
                tint = StudioTextPrimary,
                testTag = "rail_image_btn",
                onClick = onQuickAddImage
            )
            RailToolButton(
                icon = Icons.Rounded.LibraryMusic,
                label = "Audio",
                showLabel = showLabels,
                tint = EmeraldLayer,
                testTag = "rail_audio_btn",
                onClick = onQuickAddAudio
            )
            RailToolButton(
                icon = Icons.Rounded.PermMedia,
                label = "Media",
                showLabel = showLabels,
                tint = StudioTextPrimary,
                testTag = "rail_media_btn",
                onClick = onOpenMedia
            )
            RailToolButton(
                icon = Icons.Rounded.DashboardCustomize,
                label = "Scenes",
                showLabel = showLabels,
                tint = StudioTextPrimary,
                testTag = "rail_templates_btn",
                onClick = onOpenTemplates
            )
            RailToolButton(
                icon = Icons.Rounded.Code,
                label = "Script",
                showLabel = showLabels,
                tint = ElectricCyan,
                testTag = "rail_script_btn",
                onClick = onOpenDirectorScript
            )
            RailToolButton(
                icon = Icons.Rounded.GridOn,
                label = "Grid",
                showLabel = showLabels,
                active = showGridOverlay,
                tint = ElectricCyan,
                testTag = "rail_grid_btn",
                onClick = onToggleGridOverlay
            )
            RailToolButton(
                icon = Icons.Rounded.Videocam,
                label = "CamBox",
                showLabel = showLabels,
                active = isCameraKeyMode,
                tint = AmberKeyframe,
                testTag = "rail_camkey_btn",
                onClick = onToggleCameraKeyMode
            )
            RailToolButton(
                icon = Icons.Rounded.Settings,
                label = "Studio",
                showLabel = showLabels,
                active = activeSheet == ActiveEditorSheet.WORKSPACE_SETTINGS,
                tint = ElectricCyan,
                testTag = "rail_workspace_settings_btn",
                onClick = onOpenWorkspaceSettings
            )
        }

        if (playbackFrameFlow != null && onTogglePlayback != null) {
            HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)
            PinnedRailPlaybackDock(
                playbackFrameFlow = playbackFrameFlow,
                fps = fps,
                isPlaying = isPlaying,
                onTogglePlayback = onTogglePlayback,
                dockHeight = pinnedDockHeightDp
            )
        }
        }
    }
}

@Composable
private fun PinnedRailPlaybackDock(
    playbackFrameFlow: StateFlow<Int>,
    fps: Int,
    isPlaying: Boolean,
    onTogglePlayback: () -> Unit,
    dockHeight: Dp
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(dockHeight)
            .background(StudioObsidian.copy(alpha = 0.72f))
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .testTag("landscape_pinned_play_dock"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        LiveCompactTimecode(
            playbackFrameFlow = playbackFrameFlow,
            fps = fps,
            mmSsOnly = true
        )
        FilledIconButton(
            onClick = onTogglePlayback,
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (isPlaying) CoralPlayhead else ElectricCyan,
                contentColor = if (isPlaying) StudioTextPrimary else StudioObsidian
            ),
            modifier = Modifier
                .size(44.dp)
                .testTag("landscape_pinned_play_btn")
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause playback" else "Start playback",
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun RailToolButton(
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    tint: Color,
    active: Boolean = false,
    badgeDot: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    val bg = if (active) tint.copy(alpha = 0.20f) else Color.Transparent
    val border = if (active) BorderStroke(1.dp, tint.copy(alpha = 0.65f)) else null
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 3.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) tint else tint.copy(alpha = 0.88f),
                    modifier = Modifier.size(20.dp)
                )
                if (badgeDot) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .align(Alignment.TopEnd)
                            .clip(RoundedCornerShape(3.dp))
                            .background(AmberKeyframe)
                    )
                }
            }
            if (showLabel) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = label,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) StudioTextPrimary else StudioTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
