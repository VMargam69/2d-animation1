package com.example.ui.screens.editor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.KeyframeEvaluator
import com.example.engine.SceneRenderer
import com.example.model.*
import com.example.ui.components.StudioWorkspaceSettingsDialog
import com.example.ui.theme.*
import com.example.viewmodel.ActiveEditorSheet
import com.example.viewmodel.StudioUiState

@Composable
fun EditorScreen(
    state: StudioUiState,
    workspaceSettings: StudioWorkspaceSettings = StudioWorkspaceSettings(),
    onUpdateWorkspaceSettings: ((StudioWorkspaceSettings) -> StudioWorkspaceSettings) -> Unit = {},
    playbackFrameFlow: kotlinx.coroutines.flow.StateFlow<Int>,
    bitmapVersionFlow: kotlinx.coroutines.flow.StateFlow<Int>,
    sceneRenderer: SceneRenderer,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleOnionSkin: () -> Unit,
    onToggleMotionPaths: () -> Unit,
    onSave: () -> Unit,
    onResetProject: () -> Unit,
    onOpenSheet: (ActiveEditorSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onOpenCharacterLibrary: () -> Unit,
    onOpenPresetsForSelectedChar: (characterId: String, clipId: String) -> Unit,
    onOpenMediaLibrary: () -> Unit,
    onQuickImportImageUri: (Uri) -> Unit,
    onQuickImportAudioUri: (Uri) -> Unit,
    onSelectClip: (String?) -> Unit,
    onCommitClipTranslation: (clipId: String, totalDx: Float, totalDy: Float) -> Unit,
    onCommitIkPose: (clipId: String, finalOffsets: PoseKeyframeOffsets) -> Unit = { _, _ -> },
    onCommitCameraPan: (totalDx: Float, totalDy: Float) -> Unit = { _, _ -> },
    onFinishStroke: (List<NormalizedPoint>) -> Unit,
    onBrushStyleChange: (String, Float, BrushStyle) -> Unit,
    onUndoStroke: () -> Unit = {},
    onClearStrokes: () -> Unit = {},
    onToggleDrawingMode: () -> Unit,
    onZoomCanvas: (Float) -> Unit,
    onResetViewport: () -> Unit,
    onSelectScene: (Int) -> Unit,
    onAddScene: () -> Unit,
    onDuplicateScene: () -> Unit = {},
    onTogglePlayback: () -> Unit,
    onStepFrame: (Int) -> Unit,
    onSeekFrame: (Int) -> Unit,
    onToggleLoop: () -> Unit,
    onCyclePlaybackSpeed: () -> Unit = {},
    onToggleKeyframe: () -> Unit,
    onSelectKeyframeNode: (clipId: String, globalFrame: Int) -> Unit,
    onCycleSelectedKeyframeEasing: () -> Unit,
    onApplyEasingCurve: (EasingType, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
    onApplyQuickMotion: (presetId: String, label: String) -> Unit = { _, _ -> },
    onAdjustTimelineZoom: (Float) -> Unit,
    onSetTimelineZoom: (Float) -> Unit = {},
    onToggleLayerVisibility: (String) -> Unit,
    onToggleLayerLock: (String) -> Unit,
    onAddLayer: (LayerType, String) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onReorderLayer: (String, Boolean) -> Unit,
    onBringLayerToFront: (String) -> Unit = {},
    onSendLayerToBack: (String) -> Unit = {},
    onBringLayerForward: (String) -> Unit = {},
    onSendLayerBackward: (String) -> Unit = {},
    onMoveLayerToPosition: (String, Int) -> Unit = { _, _ -> },
    onDuplicateLayer: (String) -> Unit = {},
    onUpdateLayerParallaxDepth: (String, Float) -> Unit = { _, _ -> },
    onDeleteLayer: (String) -> Unit,
    onReplaceCharacterClip: (String) -> Unit = {},
    onReplaceMediaClip: (String) -> Unit = {},
    onUpdateTransform: ((TransformKeyframe) -> TransformKeyframe) -> Unit,
    onUpdateSelectedClip: ((TimelineClip) -> TimelineClip) -> Unit,
    onUpdateSelectedClipPseudo3D: (Pseudo3DConfig) -> Unit = {},
    onToggleUniversalFloatKeyframe: (clipId: String, propertyPath: String, value: Float) -> Unit = { _, _, _ -> },
    onUpsertUniversalFloatKeyframeCoalesced: (clipId: String, propertyPath: String, value: Float) -> Unit = { _, _, _ -> },
    onSplitClip: () -> Unit,
    onSplitClipById: (String) -> Unit = { onSplitClip() },
    onDuplicateClip: () -> Unit,
    onDuplicateClipById: (String) -> Unit = { onDuplicateClip() },
    onFlipClip: (Boolean) -> Unit,
    onDeleteClip: () -> Unit,
    onDeleteClipById: (clipId: String, ripple: Boolean) -> Unit = { _, _ -> onDeleteClip() },
    onToggleClipHoldCut: (String) -> Unit = {},
    onTrimClipToPlayhead: (String) -> Unit = {},
    onTrimOrMoveClip: (clipId: String, newStartFrame: Int, newDurationFrames: Int, isMoveOnly: Boolean) -> Unit = { _, _, _, _ -> },
    onMoveClipAcrossTracks: (
        clipId: String,
        targetLayerId: String?,
        targetStartFrame: Int,
        createNewTrack: Boolean,
        insertAtTop: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    onToggleTimelineMultiSelectMode: () -> Unit = {},
    onToggleTimelineClipMultiSelect: (String) -> Unit = {},
    onSelectAllTimelineClips: () -> Unit = {},
    onDeleteSelectedTimelineClips: () -> Unit = {},
    onAddShape: (ShapeKind, String, String) -> Unit,
    onAddText: (String, String, Float, TextBubbleStyle, String) -> Unit,
    onSetBackgroundBundled: (String) -> Unit,
    onSetBackgroundColor: (String) -> Unit,
    onApplyTemplate: (String) -> Unit,
    onUpdateProjectSettings: (String, AspectRatioPreset, Int, Int, Int, Int, PreviewQuality) -> Unit,
    onStartExport: (ExportFormat, ExportResolution, Int, Int, ExportQuality, ExportSharpness, ExportVideoCodec) -> Unit,
    onCancelExport: () -> Unit,
    onToggleIkPosingMode: () -> Unit = {},
    onToggleIkFlipBend: () -> Unit = {},
    onToggleIkJointLimits: () -> Unit = {},
    onMirrorIkPose: () -> Unit = {},
    onToggleCameraKeyMode: () -> Unit = {},
    onToggleCameraViewportMode: () -> Unit = {},
    onAddCameraBox: () -> Unit = {},
    onSelectCameraBox: (String?) -> Unit = {},
    onCommitCameraBoxTransform: (boxId: String, centerX: Float, centerY: Float, zoom: Float, rotation: Float) -> Unit = { _, _, _, _, _ -> },
    onTrimOrMoveCameraBox: (boxId: String, newStartFrame: Int, newEndFrame: Int) -> Unit = { _, _, _ -> },
    onDuplicateCameraBox: (String) -> Unit = {},
    onSplitCameraBox: (String) -> Unit = {},
    onDeleteCameraBox: (String) -> Unit = {},
    onDeleteCameraBoxRipple: (boxId: String, ripple: Boolean) -> Unit = { id, _ -> onDeleteCameraBox(id) },
    onTrimCameraBoxToPlayhead: (String) -> Unit = {},
    onCycleCameraBoxEasing: (String) -> Unit = {},
    onStepAdjacentKeyframe: (Boolean) -> Unit = {},
    onStampPoseKey: () -> Unit = {},
    onResetPoseAtCurrentFrame: () -> Unit = {},
    onSetChromaKeyMode: (ChromaKeyMode) -> Unit = {},
    onSetCameraFocusClip: (String?) -> Unit = {},
    onToggleCameraLayerEnabled: () -> Unit = {},
    onToggleCameraLayerLocked: () -> Unit = {},
    onSelectCameraKeyframe: (Int) -> Unit = {},
    onUpdateCameraEasing: (EasingType) -> Unit = {},
    onUpdateCamera: ((CameraKeyframe) -> CameraKeyframe) -> Unit = {},
    onDeleteCameraKeyframeAtFrame: () -> Unit = {},
    onResetAllCameraKeyframes: () -> Unit = {},
    onApplyCinematicCameraPreset: (presetId: String, label: String, intensity: Float) -> Unit = { _, _, _ -> },
    onUpdateSceneVfx: ((SceneVfxConfig) -> SceneVfxConfig) -> Unit = {},
    onUpsertDialogueOverlay: (DialogueOverlayBeat) -> Unit = {},
    onRemoveDialogueOverlay: (String) -> Unit = {},
    onUpdateAudioDucking: ((AudioDuckingConfig) -> AudioDuckingConfig) -> Unit = {},
    onImportCustomPropUri: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
    onTrimAudioClip: (
        clipId: String,
        newStartFrame: Int,
        newDurationFrames: Int,
        newTrimStartMs: Long,
        newTrimEndMs: Long
    ) -> Unit = { _, _, _, _, _ -> },
    onResetAudioTrim: () -> Unit = {},
    onWaveformSensitivityChange: (Float) -> Unit = {},
    onSaveWaveformJsonToProject: (clipName: String, json: String, onResult: (String) -> Unit) -> Unit = { _, _, _ -> },
    onWriteWaveformJsonToSafUri: (uri: Uri, json: String, onResult: (String) -> Unit) -> Unit = { _, _, _ -> },
    onDropFacialExpression: (layerId: String, clipId: String?, globalFrame: Int, presetId: String) -> Unit = { _, _, _, _ -> },
    onSetFacialShapeOverride: (mouth: MouthShapeOverride?, eye: EyeShapeOverride?, eyebrow: EyebrowShapeOverride?) -> Unit = { _, _, _ -> },
    onClearFacialShapeOverrides: () -> Unit = {},
    onApplyDirectorScript: (
        scriptJson: String,
        mode: com.example.engine.DirectorScriptImportMode,
        trackSelection: com.example.engine.DirectorScriptTrackSelection
    ) -> Unit = { _, _, _ -> },
    onRunPythonScript: (
        script: String,
        mode: com.example.engine.FrameCraftPythonEngine.ScriptRunMode
    ) -> Unit = { _, _ -> },
    onDeleteScriptHistoryEntry: (String) -> Unit = {},
    onClearScriptHistory: () -> Unit = {},
    onExportBlueprintToSaf: (Uri, String) -> Unit = { _, _ -> },
    onOpenIkStudio: (initialTab: Int) -> Unit = {},
    onCommitIkStudioPose: (clipId: String, offsets: PoseKeyframeOffsets, expression: FacialExpression, handPose: HandPoseType) -> Unit = { _, _, _, _ -> },
    onSavePoseToLibrary: (String, PoseCategory, PoseKeyframeOffsets, GazeTarget, Float, FacialExpression, HandPoseType) -> Unit = { _, _, _, _, _, _, _ -> },
    onRenameSavedPose: (poseId: String, newName: String, newCategory: PoseCategory) -> Unit = { _, _, _ -> },
    onDeleteSavedPose: (poseId: String) -> Unit = {},
    onDeleteSavedPoses: (Set<String>) -> Unit = { ids -> ids.forEach(onDeleteSavedPose) },
    onApplySavedPose: (SavedPose) -> Unit = {},
    onInsertModularAction: (clipId: String, action: com.example.engine.ModularActionDef) -> Unit = { _, _ -> },
    onApplyModularControl: (clipId: String, selection: com.example.engine.ModularControlSelection) -> Unit = { _, _ -> },
    loadPoseThumbnail: (String?) -> android.graphics.Bitmap? = { null },
    loadCharacterBitmap: (String?) -> android.graphics.Bitmap? = { null },
    loadAtlasSlices: (String?) -> Map<AtlasPartSlot, android.graphics.Bitmap>? = { null }
) {
    // Non-exported stage composition grid toggle, Zen fullscreen mode & resizable canvas/timeline split
    var showGridOverlay by remember { mutableStateOf(false) }
    var isZenMode by remember { mutableStateOf(false) }
    var canvasSplitFraction by remember { mutableFloatStateOf(0.52f) }
    var isDraggingSplitHandle by remember { mutableStateOf(false) }
    var isBonePoseMode by remember { mutableStateOf(false) }
    var isBoneSocketDockOpen by remember { mutableStateOf(false) }
    var bonePoseAutoKey by remember { mutableStateOf(true) }
    var isLandscapeTimelineExpanded by remember { mutableStateOf(false) }
    val bonePoseState = remember { EditorBonePoseState() }

    val activeScene = state.project.activeScene
    val selectedCharacterClip = remember(state.selectedClip) {
        state.selectedClip?.takeIf { it.characterId != null }
    }

    LaunchedEffect(
        state.isPlaying,
        state.isDrawingMode,
        state.isCameraKeyMode,
        state.isIkPosingMode,
        selectedCharacterClip?.id
    ) {
        if (state.isPlaying || state.isDrawingMode || state.isCameraKeyMode || state.isIkPosingMode || selectedCharacterClip == null) {
            isBonePoseMode = false
            bonePoseState.isActiveState.value = false
            bonePoseState.targetClipIdState.value = null
        }
        if (state.isDrawingMode || state.isCameraKeyMode || state.isIkPosingMode || selectedCharacterClip == null) {
            isBoneSocketDockOpen = false
        }
    }

    LaunchedEffect(
        isBonePoseMode,
        selectedCharacterClip?.id,
        selectedCharacterClip?.keyframes,
        state.currentFrame
    ) {
        val clip = selectedCharacterClip
        if (isBonePoseMode && clip != null) {
            if (!bonePoseState.isScrubbingState.value) {
                val evalOffsets = KeyframeEvaluator.evaluate(clip, state.currentFrame).poseOffsets
                bonePoseState.syncFromOffsets(clip.id, evalOffsets)
            }
            bonePoseState.isActiveState.value = true
        } else {
            bonePoseState.isActiveState.value = false
            bonePoseState.targetClipIdState.value = null
        }
    }

    // Smart back handling: exit active editing modes or deselect clip before exiting editor
    BackHandler {
        when {
            isBonePoseMode -> {
                val clip = selectedCharacterClip
                if (clip != null && bonePoseState.hasPendingChangesState.value) {
                    onCommitIkPose(clip.id, bonePoseState.snapshotOffsets())
                    bonePoseState.hasPendingChangesState.value = false
                }
                isBonePoseMode = false
            }
            state.isTimelineMultiSelectMode -> onToggleTimelineMultiSelectMode()
            state.isDrawingMode -> onToggleDrawingMode()
            state.isIkPosingMode -> onToggleIkPosingMode()
            state.isCameraKeyMode -> onToggleCameraKeyMode()
            state.selectedClipId != null -> onSelectClip(null)
            else -> onBack()
        }
    }

    val quickImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onQuickImportImageUri(uri)
    }

    val quickAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onQuickImportAudioUri(uri)
    }

    val customPropPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImportCustomPropUri(uri) { savedPath ->
                onUpdateSelectedClip { clip ->
                    clip.copy(
                        propType = CharacterPropType.CUSTOM_PNG,
                        customPropImagePath = savedPath
                    )
                }
            }
        }
    }

    val audioLayer = remember(activeScene.layers) {
        activeScene.layers.firstOrNull { it.type == LayerType.AUDIO }
    }
    val audioClip = remember(activeScene.clips, audioLayer) {
        activeScene.clips.firstOrNull { clip ->
            !clip.audioPath.isNullOrBlank() || (audioLayer != null && clip.layerId == audioLayer.id)
        }
    }
    val isAudioMuted = audioLayer?.isVisible == false
    val isWorldVfxDockOpen = state.activeSheet == ActiveEditorSheet.SCENE_VFX_STUDIO
    val isInlineInspectorSheetOpen = state.activeSheet.isInlineLiveInspector()
    val hasAnyLiveDockOpen = isInlineInspectorSheetOpen ||
        (isBonePoseMode && selectedCharacterClip != null) ||
        (isBoneSocketDockOpen && selectedCharacterClip != null)
    var activeWorldDragTarget by remember { mutableStateOf<com.example.engine.WorldDragTarget?>(null) }

    LaunchedEffect(state.activeSheet) {
        if (!isWorldVfxDockOpen) {
            activeWorldDragTarget = null
        }
        if (isInlineInspectorSheetOpen) {
            isBonePoseMode = false
            isBoneSocketDockOpen = false
        }
    }

    // Keep Landscape Right Slide-Over Inspector spacious while preserving interactive Collapsed Mini-Timeline
    LaunchedEffect(hasAnyLiveDockOpen) {
        if (hasAnyLiveDockOpen && isLandscapeTimelineExpanded) {
            isLandscapeTimelineExpanded = false
        }
    }

    BackHandler(enabled = isZenMode) {
        isZenMode = false
    }

    BackHandler(enabled = isInlineInspectorSheetOpen) {
        activeWorldDragTarget = null
        onCloseSheet()
    }

    BackHandler(enabled = isBoneSocketDockOpen) {
        isBoneSocketDockOpen = false
    }

    val handleWorldDragDelta: (Float, Float) -> Unit = { dxNorm, dyNorm ->
        val target = activeWorldDragTarget
        if (target != null) {
            onUpdateSceneVfx { vfx ->
                vfx.copy(
                    worldConfig = com.example.engine.ProceduralWorld2DEngine.applyWorldDragDelta(
                        config = vfx.worldConfig,
                        target = target,
                        dxNorm = dxNorm,
                        dyNorm = dyNorm
                    )
                )
            }
        }
    }

    // Shared Zero-Blocking Live Inspector Dock renderer (used identically by Portrait bottom split & Landscape right split)
    val renderActiveLiveDock: @Composable (isPortrait: Boolean, dockModifier: Modifier) -> Unit = { isPortrait, dockModifier ->
        val dockContext = InlineDockContext(
            isPlaying = state.isPlaying,
            onTogglePlayback = onTogglePlayback,
            isPortrait = isPortrait,
            isCompactHeight = workspaceSettings.portraitDockCompact,
            onToggleCompactHeight = {
                onUpdateWorkspaceSettings { it.copy(portraitDockCompact = !it.portraitDockCompact) }
            }
        )
        Box(modifier = dockModifier) {
            if (isWorldVfxDockOpen) {
                SceneVfxInlineDock(
                    vfxConfig = activeScene.vfxConfig,
                    activeDragTarget = activeWorldDragTarget,
                    onSelectDragTarget = { activeWorldDragTarget = it },
                    onUpdateVfx = onUpdateSceneVfx,
                    onDone = {
                        activeWorldDragTarget = null
                        onCloseSheet()
                    },
                    isPlaying = state.isPlaying,
                    onTogglePlayback = onTogglePlayback,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isBonePoseMode && selectedCharacterClip != null) {
                val localF = (state.currentFrame - selectedCharacterClip.startFrame).coerceAtLeast(0)
                val hasKeyHere = selectedCharacterClip.keyframes.any { it.frame == localF }
                val charLabel = state.charactersById[selectedCharacterClip.characterId]?.name
                    ?: selectedCharacterClip.name
                BonePoseInlineDock(
                    characterName = charLabel,
                    currentFrame = state.currentFrame,
                    maxFrames = activeScene.durationFrames,
                    hasKeyframeAtCurrentFrame = hasKeyHere,
                    autoKeyEnabled = bonePoseAutoKey,
                    boneState = bonePoseState,
                    onToggleAutoKey = { bonePoseAutoKey = !bonePoseAutoKey },
                    onStepFrame = { delta ->
                        val nextFrame = (state.currentFrame + delta)
                            .coerceIn(0, (activeScene.durationFrames - 1).coerceAtLeast(0))
                        onSeekFrame(nextFrame)
                    },
                    onCommitPose = { offsets ->
                        onCommitIkPose(selectedCharacterClip.id, offsets)
                    },
                    onDone = { isBonePoseMode = false },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isBoneSocketDockOpen && selectedCharacterClip != null) {
                val charLabel = state.charactersById[selectedCharacterClip.characterId]?.name
                    ?: selectedCharacterClip.name
                BoneSocketPropDock(
                    clip = selectedCharacterClip,
                    characterName = charLabel,
                    currentFrame = state.currentFrame,
                    fps = state.project.fps,
                    isPlaying = state.isPlaying,
                    onTogglePlayback = onTogglePlayback,
                    onUpdateClip = onUpdateSelectedClip,
                    onDone = { isBoneSocketDockOpen = false },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CompositionLocalProvider(LocalInlineDockContext provides dockContext) {
                    when (state.activeSheet) {
                        ActiveEditorSheet.TRANSFORM_INSPECTOR -> {
                            state.selectedClip?.let { clip ->
                                TransformInspectorDialog(
                                    clip = clip,
                                    currentFrame = state.currentFrame,
                                    onUpdateTransform = onUpdateTransform,
                                    onFlipHorizontal = { onFlipClip(true) },
                                    onFlipVertical = { onFlipClip(false) },
                                    onUpdateClip = onUpdateSelectedClip,
                                    isIkPosingMode = state.isIkPosingMode,
                                    onToggleIkPosingMode = onToggleIkPosingMode,
                                    onOpenEasingCurveEditor = { onOpenSheet(ActiveEditorSheet.EASING_CURVE_EDITOR) },
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.CHARACTER_ACTING_PROPS -> {
                            state.selectedClip?.let { clip ->
                                CharacterActingAndPropsDialog(
                                    clip = clip,
                                    currentFrame = state.currentFrame,
                                    fps = state.project.fps,
                                    dialogueOverlays = state.project.activeScene.dialogueOverlays,
                                    isIkPosingMode = state.isIkPosingMode,
                                    onToggleIkPosingMode = onToggleIkPosingMode,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onUpdateTransform = onUpdateTransform,
                                    onUpsertDialogueOverlay = onUpsertDialogueOverlay,
                                    onRemoveDialogueOverlay = onRemoveDialogueOverlay,
                                    onResetPoseAtFrame = onResetPoseAtCurrentFrame,
                                    onImportCustomPropPng = { _ ->
                                        customPropPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onFlipHorizontal = { onFlipClip(true) },
                                    onFlipVertical = { onFlipClip(false) },
                                    onOpenModularControl = { onOpenIkStudio(1) },
                                    onOpenBoneSocketDock = {
                                        onCloseSheet()
                                        isBonePoseMode = false
                                        isBoneSocketDockOpen = true
                                    },
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.CAMERA_CHROMA_STUDIO -> {
                            CameraAndChromaKeyDialog(
                                scene = state.project.activeScene,
                                currentFrame = state.currentFrame,
                                isCameraKeyMode = state.isCameraKeyMode,
                                onToggleCameraKeyMode = onToggleCameraKeyMode,
                                onSetChromaKeyMode = onSetChromaKeyMode,
                                onSetCameraFocusClip = onSetCameraFocusClip,
                                onToggleCameraLayerEnabled = onToggleCameraLayerEnabled,
                                onToggleCameraLayerLocked = onToggleCameraLayerLocked,
                                onSelectCameraKeyframe = onSelectCameraKeyframe,
                                onUpdateCameraEasing = onUpdateCameraEasing,
                                onUpdateCamera = onUpdateCamera,
                                onDeleteCameraKeyframeAtFrame = onDeleteCameraKeyframeAtFrame,
                                onResetAllCameraKeyframes = onResetAllCameraKeyframes,
                                onApplyCinematicPreset = onApplyCinematicCameraPreset,
                                onDismiss = onCloseSheet
                            )
                        }
                        ActiveEditorSheet.EASING_CURVE_EDITOR -> {
                            val targetClip = state.selectedClip ?: state.project.activeScene.clips.firstOrNull()
                            if (targetClip != null) {
                                EasingCurveEditorDialog(
                                    clip = targetClip,
                                    currentFrame = state.currentFrame,
                                    onApplyEasing = onApplyEasingCurve,
                                    onApplyQuickMotion = onApplyQuickMotion,
                                    onDismiss = onCloseSheet
                                )
                            } else {
                                LaunchedEffect(Unit) { onCloseSheet() }
                            }
                        }
                        ActiveEditorSheet.SPEED_SETTINGS -> {
                            state.selectedClip?.let { clip ->
                                SpeedAndDurationDialog(
                                    clip = clip,
                                    audioDucking = state.project.audioDucking,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onUpdateAudioDucking = onUpdateAudioDucking,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.TRANSITIONS -> {
                            state.selectedClip?.let { clip ->
                                TransitionsDialog(
                                    clip = clip,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.LAYER_MANAGER -> {
                            LayerManagerDialog(
                                layers = state.project.activeScene.layers,
                                onAddLayer = onAddLayer,
                                onRenameLayer = onRenameLayer,
                                onReorderLayer = onReorderLayer,
                                onUpdateLayerParallaxDepth = onUpdateLayerParallaxDepth,
                                onToggleVisibility = onToggleLayerVisibility,
                                onToggleLock = onToggleLayerLock,
                                onDuplicateLayer = onDuplicateLayer,
                                onDeleteLayer = onDeleteLayer,
                                onDismiss = onCloseSheet
                            )
                        }
                        ActiveEditorSheet.BACKGROUND_PICKER -> {
                            BackgroundPickerDialog(
                                onSelectBundled = onSetBackgroundBundled,
                                onSelectSolidColor = onSetBackgroundColor,
                                onOpenMediaLibrary = onOpenMediaLibrary,
                                onDismiss = onCloseSheet
                            )
                        }
                        ActiveEditorSheet.TEARS_FX_INSPECTOR -> {
                            state.selectedClip?.let { targetClip ->
                                TearsFxInspectorDialog(
                                    clip = targetClip,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.SHADOW_INSPECTOR -> {
                            state.selectedClip?.let { targetClip ->
                                ShadowInspectorDialog(
                                    clip = targetClip,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.COLOR_ADJUST_INSPECTOR -> {
                            state.selectedClip?.let { targetClip ->
                                ColorAdjustInspectorDialog(
                                    clip = targetClip,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.MASK_INSPECTOR -> {
                            state.selectedClip?.let { targetClip ->
                                MaskInspectorDialog(
                                    clip = targetClip,
                                    onUpdateClip = onUpdateSelectedClip,
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        ActiveEditorSheet.PSEUDO_3D_INSPECTOR -> {
                            state.selectedClip?.let { targetClip ->
                                Pseudo3DInspectorDialog(
                                    clip = targetClip,
                                    universalTracks = state.project.activeScene.universalKeyframeTracks,
                                    currentFrame = state.currentFrame,
                                    onConfigChange = onUpdateSelectedClipPseudo3D,
                                    onToggleKeyframe = { path, value ->
                                        onToggleUniversalFloatKeyframe(targetClip.id, path, value)
                                    },
                                    onUpsertKeyframeCoalesced = { path, value ->
                                        onUpsertUniversalFloatKeyframeCoalesced(targetClip.id, path, value)
                                    },
                                    onDismiss = onCloseSheet
                                )
                            } ?: LaunchedEffect(Unit) { onCloseSheet() }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
    ) {
        val isLandscapeWide = StudioWorkspaceLayoutMath.isLandscapeStudioLayout(
            maxWidthDp = maxWidth.value,
            maxHeightDp = maxHeight.value
        )

        if (isZenMode) {
            // 100% Pure Live 2D Stage Fullscreen Preview (Zen Mode)
            Box(modifier = Modifier.fillMaxSize()) {
                EditorCanvasPane(
                    project = state.project,
                    currentFrame = state.currentFrame,
                    playbackFrameFlow = playbackFrameFlow,
                    bitmapVersionFlow = bitmapVersionFlow,
                    isPlaying = state.isPlaying,
                    charactersById = state.charactersById,
                    selectedClipId = state.selectedClipId,
                    canvasZoom = state.canvasZoom,
                    canvasPanX = state.canvasPanX,
                    canvasPanY = state.canvasPanY,
                    isDrawingMode = state.isDrawingMode,
                    isIkPosingMode = state.isIkPosingMode,
                    ikFlipBend = state.ikFlipBend,
                    ikJointLimitsEnabled = state.ikJointLimitsEnabled,
                    isCameraKeyMode = state.isCameraKeyMode,
                    selectedCameraBoxId = state.selectedCameraBoxId,
                    isCameraPreviewMode = state.isCameraPreviewMode,
                    isBonePoseMode = isBonePoseMode,
                    liveBonePoseState = bonePoseState,
                    showGridOverlay = showGridOverlay,
                    brushColorHex = state.brushColorHex,
                    brushWidthRatio = state.brushWidthRatio,
                    brushStyle = state.brushStyle,
                    sceneRenderer = sceneRenderer,
                    onSelectClip = onSelectClip,
                    onCommitClipTranslation = onCommitClipTranslation,
                    onCommitIkPose = onCommitIkPose,
                    onCommitCameraPan = onCommitCameraPan,
                    onSelectCameraBox = onSelectCameraBox,
                    onAddCameraBox = onAddCameraBox,
                    onToggleCameraViewportMode = onToggleCameraViewportMode,
                    onCommitCameraBoxTransform = onCommitCameraBoxTransform,
                    onUpdateCamera = onUpdateCamera,
                    onOpenCameraStudio = { isZenMode = false; onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                    onResetCamera = onResetAllCameraKeyframes,
                    onExitCameraKeyMode = onToggleCameraKeyMode,
                    onToggleIkFlipBend = onToggleIkFlipBend,
                    onToggleIkJointLimits = onToggleIkJointLimits,
                    onMirrorIkPose = onMirrorIkPose,
                    onStampPoseKey = onStampPoseKey,
                    onResetPoseAtFrame = onResetPoseAtCurrentFrame,
                    onOpenIkStudio = { tab -> isZenMode = false; onOpenIkStudio(tab) },
                    onExitIkPosingMode = onToggleIkPosingMode,
                    onToggleBonePoseMode = { isZenMode = false; isBonePoseMode = !isBonePoseMode },
                    onFinishStroke = onFinishStroke,
                    onBrushStyleChange = onBrushStyleChange,
                    onUndoStroke = onUndoStroke,
                    onClearStrokes = onClearStrokes,
                    onExitDrawingMode = onToggleDrawingMode,
                    onZoomBy = onZoomCanvas,
                    onResetViewport = onResetViewport,
                    onQuickAddCharacter = onOpenCharacterLibrary,
                    isWorldStudioOpen = false,
                    worldDragTargetLabel = null,
                    onWorldDragDelta = { _, _ -> },
                    modifier = Modifier.fillMaxSize()
                )

                // Minimal Floating Zen Exit + Play Pill (Top-Right)
                Surface(
                    color = StudioObsidian.copy(alpha = 0.84f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(10.dp)
                        .testTag("zen_floating_bar")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        IconButton(
                            onClick = onTogglePlayback,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("zen_play_btn")
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = if (state.isPlaying) CoralPlayhead else EmeraldLayer
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { isZenMode = false }
                                .padding(horizontal = 10.dp)
                                .testTag("zen_exit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "Exit Zen Preview",
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Exit Zen",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricCyan
                            )
                        }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // A. Compact Single-Row Top Toolbar (42dp in Landscape Pro, 50dp in Portrait)
                EditorTopToolbar(
                    project = state.project,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    onBack = onBack,
                    onOpenSettings = { onOpenSheet(ActiveEditorSheet.PROJECT_SETTINGS) },
                    onOpenWorkspaceSettings = { onOpenSheet(ActiveEditorSheet.WORKSPACE_SETTINGS) },
                    onToggleZenMode = { isZenMode = true },
                    isZenMode = isZenMode,
                    compactLandscape = isLandscapeWide,
                    onToggleOnionSkin = onToggleOnionSkin,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onSave = onSave,
                    onOpenExport = { onOpenSheet(ActiveEditorSheet.EXPORT_DIALOG) },
                    onResetProject = onResetProject,
                    onOpenGuide = { onOpenSheet(ActiveEditorSheet.TUTORIAL_GUIDE) },
                    onOpenDirectorScript = { onOpenSheet(ActiveEditorSheet.DIRECTOR_SCRIPT_STUDIO) }
                )

                // B. Adaptive Portrait (Vertical Split) vs Landscape Pro (Left Tool Rail + 60-64% Canvas + 36-40% Right Dock)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val workspaceHeightPx = with(LocalDensity.current) { maxHeight.toPx().coerceAtLeast(240f) }

                    if (isLandscapeWide) {
                        val collapsedTimelineHeightDp = StudioWorkspaceLayoutMath.computeLandscapeCollapsedTimelineHeightDp(
                            workspaceHeightDp = maxHeight.value,
                            uiSize = workspaceSettings.uiSize
                        )
                        val expandedTimelineHeightDp = StudioWorkspaceLayoutMath.computeLandscapeExpandedTimelineHeightDp(
                            workspaceHeightDp = maxHeight.value
                        )
                        val animatedTimelineHeight by animateDpAsState(
                            targetValue = if (isLandscapeTimelineExpanded) expandedTimelineHeightDp.dp else collapsedTimelineHeightDp.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "landscape_timeline_height"
                        )
                        val openLandscapeMotions: () -> Unit = {
                            val charClip = selectedCharacterClip ?: activeScene.clips.firstOrNull { it.characterId != null }
                            val charId = charClip?.characterId
                            if (charClip != null && charId != null) {
                                if (state.selectedClipId != charClip.id) onSelectClip(charClip.id)
                                onOpenPresetsForSelectedChar(charId, charClip.id)
                            } else {
                                onOpenCharacterLibrary()
                            }
                        }
                        val toggleLandscapePose: () -> Unit = {
                            val charClip = selectedCharacterClip ?: activeScene.clips.firstOrNull { it.characterId != null }
                            if (charClip != null) {
                                if (state.selectedClipId != charClip.id) onSelectClip(charClip.id)
                                if (isInlineInspectorSheetOpen) onCloseSheet()
                                isBoneSocketDockOpen = false
                                isBonePoseMode = !isBonePoseMode
                            } else {
                                onOpenCharacterLibrary()
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    WindowInsets.displayCutout
                                        .union(WindowInsets.navigationBars)
                                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                                )
                        ) {
                            // LEFT: Scrollable Tool Rail above Pinned Bottom-Left Timecode + Play/Pause Dock
                            LandscapeToolRail(
                                selectedClip = state.selectedClip,
                                activeSheet = state.activeSheet,
                                isDrawingMode = state.isDrawingMode,
                                isIkPosingMode = state.isIkPosingMode,
                                isBonePoseMode = isBonePoseMode,
                                isBoneSocketDockOpen = isBoneSocketDockOpen,
                                isCameraKeyMode = state.isCameraKeyMode,
                                hasActiveVfx = activeScene.vfxConfig.hasActiveVfx,
                                showGridOverlay = showGridOverlay,
                                onOpenCharacters = onOpenCharacterLibrary,
                                onOpenPresetsForSelectedChar = {
                                    val clip = state.selectedClip
                                    val charId = clip?.characterId
                                    if (clip != null && charId != null) {
                                        onOpenPresetsForSelectedChar(charId, clip.id)
                                    }
                                },
                                onToggleIkPosing = onToggleIkPosingMode,
                                onOpenIkStudio = { onOpenIkStudio(0) },
                                onToggleBonePose = {
                                    if (isInlineInspectorSheetOpen) onCloseSheet()
                                    isBoneSocketDockOpen = false
                                    isBonePoseMode = !isBonePoseMode
                                },
                                onOpenBoneSocketDock = {
                                    if (isInlineInspectorSheetOpen) onCloseSheet()
                                    isBonePoseMode = false
                                    isBoneSocketDockOpen = !isBoneSocketDockOpen
                                },
                                onOpenCharacterActingProps = { onOpenSheet(ActiveEditorSheet.CHARACTER_ACTING_PROPS) },
                                onOpenTransform = { onOpenSheet(ActiveEditorSheet.TRANSFORM_INSPECTOR) },
                                onOpenCameraStudio = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                                onToggleCameraKeyMode = onToggleCameraKeyMode,
                                onOpenSceneVfx = { onOpenSheet(ActiveEditorSheet.SCENE_VFX_STUDIO) },
                                onOpenPseudo3D = { onOpenSheet(ActiveEditorSheet.PSEUDO_3D_INSPECTOR) },
                                onOpenColorAdjust = { onOpenSheet(ActiveEditorSheet.COLOR_ADJUST_INSPECTOR) },
                                onOpenShadowFx = { onOpenSheet(ActiveEditorSheet.SHADOW_INSPECTOR) },
                                onOpenTearsFx = { onOpenSheet(ActiveEditorSheet.TEARS_FX_INSPECTOR) },
                                onOpenMaskInspector = { onOpenSheet(ActiveEditorSheet.MASK_INSPECTOR) },
                                onOpenSpeed = { onOpenSheet(ActiveEditorSheet.SPEED_SETTINGS) },
                                onOpenTransitions = { onOpenSheet(ActiveEditorSheet.TRANSITIONS) },
                                onOpenEasingCurve = { onOpenSheet(ActiveEditorSheet.EASING_CURVE_EDITOR) },
                                onOpenLayers = { onOpenSheet(ActiveEditorSheet.LAYER_MANAGER) },
                                onOpenBackground = { onOpenSheet(ActiveEditorSheet.BACKGROUND_PICKER) },
                                onOpenShapes = { onOpenSheet(ActiveEditorSheet.ADD_SHAPE) },
                                onOpenText = { onOpenSheet(ActiveEditorSheet.ADD_TEXT) },
                                onToggleDrawing = onToggleDrawingMode,
                                onOpenMedia = onOpenMediaLibrary,
                                onQuickAddImage = {
                                    quickImagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onQuickAddAudio = { quickAudioPicker.launch(arrayOf("audio/*")) },
                                onOpenTemplates = { onOpenSheet(ActiveEditorSheet.TEMPLATES) },
                                onOpenDirectorScript = { onOpenSheet(ActiveEditorSheet.DIRECTOR_SCRIPT_STUDIO) },
                                onToggleGridOverlay = { showGridOverlay = !showGridOverlay },
                                onSplitClip = onSplitClip,
                                onDuplicateClip = onDuplicateClip,
                                onFlipHorizontal = { onFlipClip(true) },
                                onDeleteClip = onDeleteClip,
                                onOpenWorkspaceSettings = { onOpenSheet(ActiveEditorSheet.WORKSPACE_SETTINGS) },
                                playbackFrameFlow = playbackFrameFlow,
                                fps = state.project.fps,
                                isPlaying = state.isPlaying,
                                onTogglePlayback = onTogglePlayback,
                                pinnedDockHeightDp = collapsedTimelineHeightDp.dp
                            )
                            VerticalDivider(color = StudioBorderSubtle, thickness = 1.dp)

                            // RIGHT WORKSPACE: Live 2D Canvas (+ Right Slide-Over Inspector) stacked above Collapsible NLE Timeline
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    val rightInspectorWidthDp =
                                        StudioWorkspaceLayoutMath.computeLandscapeRightInspectorWidthDp(maxWidth.value)
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        EditorCanvasPane(
                                            project = state.project,
                                            currentFrame = state.currentFrame,
                                            playbackFrameFlow = playbackFrameFlow,
                                            bitmapVersionFlow = bitmapVersionFlow,
                                            isPlaying = state.isPlaying,
                                            charactersById = state.charactersById,
                                            selectedClipId = state.selectedClipId,
                                            canvasZoom = state.canvasZoom,
                                            canvasPanX = state.canvasPanX,
                                            canvasPanY = state.canvasPanY,
                                            isDrawingMode = state.isDrawingMode,
                                            isIkPosingMode = state.isIkPosingMode,
                                            ikFlipBend = state.ikFlipBend,
                                            ikJointLimitsEnabled = state.ikJointLimitsEnabled,
                                            isCameraKeyMode = state.isCameraKeyMode,
                                            selectedCameraBoxId = state.selectedCameraBoxId,
                                            isCameraPreviewMode = state.isCameraPreviewMode,
                                            isBonePoseMode = isBonePoseMode,
                                            liveBonePoseState = bonePoseState,
                                            showGridOverlay = showGridOverlay,
                                            brushColorHex = state.brushColorHex,
                                            brushWidthRatio = state.brushWidthRatio,
                                            brushStyle = state.brushStyle,
                                            sceneRenderer = sceneRenderer,
                                            onSelectClip = onSelectClip,
                                            onCommitClipTranslation = onCommitClipTranslation,
                                            onCommitIkPose = onCommitIkPose,
                                            onCommitCameraPan = onCommitCameraPan,
                                            onSelectCameraBox = onSelectCameraBox,
                                            onAddCameraBox = onAddCameraBox,
                                            onToggleCameraViewportMode = onToggleCameraViewportMode,
                                            onCommitCameraBoxTransform = onCommitCameraBoxTransform,
                                            onUpdateCamera = onUpdateCamera,
                                            onOpenCameraStudio = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                                            onResetCamera = onResetAllCameraKeyframes,
                                            onExitCameraKeyMode = onToggleCameraKeyMode,
                                            onToggleIkFlipBend = onToggleIkFlipBend,
                                            onToggleIkJointLimits = onToggleIkJointLimits,
                                            onMirrorIkPose = onMirrorIkPose,
                                            onStampPoseKey = onStampPoseKey,
                                            onResetPoseAtFrame = onResetPoseAtCurrentFrame,
                                            onOpenIkStudio = onOpenIkStudio,
                                            onExitIkPosingMode = onToggleIkPosingMode,
                                            onToggleBonePoseMode = { isBonePoseMode = !isBonePoseMode },
                                            onFinishStroke = onFinishStroke,
                                            onBrushStyleChange = onBrushStyleChange,
                                            onUndoStroke = onUndoStroke,
                                            onClearStrokes = onClearStrokes,
                                            onExitDrawingMode = onToggleDrawingMode,
                                            onZoomBy = onZoomCanvas,
                                            onResetViewport = onResetViewport,
                                            onQuickAddCharacter = onOpenCharacterLibrary,
                                            isWorldStudioOpen = isWorldVfxDockOpen,
                                            worldDragTargetLabel = activeWorldDragTarget?.label,
                                            onWorldDragDelta = handleWorldDragDelta,
                                            landscapeQuickTools = LandscapeCanvasQuickToolsConfig(
                                                hasAnyLiveDockOpen = hasAnyLiveDockOpen,
                                                isTimelineExpanded = isLandscapeTimelineExpanded,
                                                hasCharacterInScene = activeScene.clips.any { it.characterId != null },
                                                onToggleOnionSkin = onToggleOnionSkin,
                                                onToggleIkSkeleton = {
                                                    val charClip = selectedCharacterClip
                                                        ?: activeScene.clips.firstOrNull { it.characterId != null }
                                                    if (charClip != null) {
                                                        if (state.selectedClipId != charClip.id) onSelectClip(charClip.id)
                                                        onToggleIkPosingMode()
                                                    }
                                                },
                                                onToggleGridOverlay = { showGridOverlay = !showGridOverlay },
                                                onToggleCameraKeyMode = onToggleCameraKeyMode,
                                                onFlipHorizontal = { onFlipClip(true) }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        )

                                        if (hasAnyLiveDockOpen) {
                                            VerticalDivider(color = StudioBorderSubtle, thickness = 1.dp)
                                            renderActiveLiveDock(
                                                false,
                                                Modifier
                                                    .width(rightInspectorWidthDp.dp)
                                                    .fillMaxHeight()
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)

                                // Two-State Collapsible Landscape Timeline (Collapsed Mini-Scrubber <-> Expanded Multi-Track NLE)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(animatedTimelineHeight)
                                ) {
                                    if (isLandscapeTimelineExpanded) {
                                        TimelinePanel(
                                            project = state.project,
                                            currentFrame = state.currentFrame,
                                            playbackFrameFlow = playbackFrameFlow,
                                            isPlaying = state.isPlaying,
                                            isLooping = state.isLooping,
                                            playbackSpeed = state.playbackSpeed,
                                            selectedClipId = state.selectedClipId,
                                            selectedLayerId = state.selectedLayerId,
                                            timelineZoom = state.timelineZoom,
                                            onSelectScene = onSelectScene,
                                            onAddScene = onAddScene,
                                            onDuplicateScene = onDuplicateScene,
                                            onTogglePlayback = onTogglePlayback,
                                            onSeekFrame = onSeekFrame,
                                            onToggleLoop = onToggleLoop,
                                            onCyclePlaybackSpeed = onCyclePlaybackSpeed,
                                            onToggleKeyframe = onToggleKeyframe,
                                            onSelectKeyframeNode = onSelectKeyframeNode,
                                            onCycleSelectedKeyframeEasing = onCycleSelectedKeyframeEasing,
                                            onOpenEasingEditor = { onOpenSheet(ActiveEditorSheet.EASING_CURVE_EDITOR) },
                                            onAdjustTimelineZoom = onAdjustTimelineZoom,
                                            onSelectClip = { onSelectClip(it) },
                                            onToggleLayerVisibility = onToggleLayerVisibility,
                                            onToggleLayerLock = onToggleLayerLock,
                                            onBringLayerToFront = onBringLayerToFront,
                                            onSendLayerToBack = onSendLayerToBack,
                                            onBringLayerForward = onBringLayerForward,
                                            onSendLayerBackward = onSendLayerBackward,
                                            onMoveLayerToPosition = onMoveLayerToPosition,
                                            onDuplicateLayer = onDuplicateLayer,
                                            onDeleteLayer = onDeleteLayer,
                                            onOpenLayerManager = { onOpenSheet(ActiveEditorSheet.LAYER_MANAGER) },
                                            onTrimAudioClip = onTrimAudioClip,
                                            waveformSensitivity = state.waveformSensitivity,
                                            onWaveformSensitivityChange = onWaveformSensitivityChange,
                                            onDropFacialExpression = onDropFacialExpression,
                                            onSetFacialShapeOverride = onSetFacialShapeOverride,
                                            onClearFacialShapeOverrides = onClearFacialShapeOverrides,
                                            onToggleCameraLayerEnabled = onToggleCameraLayerEnabled,
                                            onToggleCameraLayerLocked = onToggleCameraLayerLocked,
                                            onSelectCameraKeyframe = onSelectCameraKeyframe,
                                            onStampCameraKeyframe = { onUpdateCamera { it } },
                                            onOpenCameraStudio = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                                            isCameraKeyMode = state.isCameraKeyMode,
                                            selectedCameraBoxId = state.selectedCameraBoxId,
                                            onAddCameraBox = onAddCameraBox,
                                            onSelectCameraBox = onSelectCameraBox,
                                            onTrimOrMoveCameraBox = onTrimOrMoveCameraBox,
                                            onDuplicateCameraBox = onDuplicateCameraBox,
                                            onSplitCameraBox = onSplitCameraBox,
                                            onDeleteCameraBox = onDeleteCameraBox,
                                            onDeleteCameraBoxRipple = onDeleteCameraBoxRipple,
                                            onTrimCameraBoxToPlayhead = onTrimCameraBoxToPlayhead,
                                            onCycleCameraBoxEasing = onCycleCameraBoxEasing,
                                            onSetTimelineZoom = onSetTimelineZoom,
                                            onToggleClipHoldCut = onToggleClipHoldCut,
                                            onSplitClip = onSplitClipById,
                                            onDuplicateClip = onDuplicateClipById,
                                            onTrimClipToPlayhead = onTrimClipToPlayhead,
                                            onDeleteClip = onDeleteClipById,
                                            onTrimOrMoveClip = onTrimOrMoveClip,
                                            onMoveClipAcrossTracks = onMoveClipAcrossTracks,
                                            isMultiSelectMode = state.isTimelineMultiSelectMode,
                                            selectedClipIds = state.selectedTimelineClipIds,
                                            onToggleMultiSelectMode = onToggleTimelineMultiSelectMode,
                                            onToggleClipMultiSelect = onToggleTimelineClipMultiSelect,
                                            onSelectAllClips = onSelectAllTimelineClips,
                                            onDeleteSelectedClips = onDeleteSelectedTimelineClips,
                                            landscapeExpandedExtras = LandscapeTimelineHeaderExtras(
                                                onStepFrame = onStepFrame,
                                                onOpenMotions = openLandscapeMotions,
                                                onTogglePose = toggleLandscapePose,
                                                isPoseActive = isBonePoseMode || state.isIkPosingMode,
                                                onCollapseTimeline = { isLandscapeTimelineExpanded = false }
                                            ),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        LandscapeCollapsedMiniTimeline(
                                            project = state.project,
                                            currentFrame = state.currentFrame,
                                            playbackFrameFlow = playbackFrameFlow,
                                            selectedClipId = state.selectedClipId,
                                            selectedLayerId = state.selectedLayerId,
                                            isPoseActive = isBonePoseMode || state.isIkPosingMode,
                                            onSeekFrame = onSeekFrame,
                                            onOpenMotions = openLandscapeMotions,
                                            onTogglePose = toggleLandscapePose,
                                            onToggleKeyframe = onToggleKeyframe,
                                            onExpandTimeline = { isLandscapeTimelineExpanded = true },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                    // Portrait Resizable Vertical Split: 0% Viewport Blocking (52% Half / 64% Compact when Dock open)
                    val (effectiveCanvasFrac, effectiveDockFrac) =
                        StudioWorkspaceLayoutMath.computePortraitSplitFractions(
                            hasLiveInspectorOpen = hasAnyLiveDockOpen,
                            compactDock = workspaceSettings.portraitDockCompact,
                            userCanvasFraction = canvasSplitFraction
                        )
                    Column(modifier = Modifier.fillMaxSize()) {
                        EditorCanvasPane(
                            project = state.project,
                            currentFrame = state.currentFrame,
                            playbackFrameFlow = playbackFrameFlow,
                            bitmapVersionFlow = bitmapVersionFlow,
                            isPlaying = state.isPlaying,
                            charactersById = state.charactersById,
                            selectedClipId = state.selectedClipId,
                            canvasZoom = state.canvasZoom,
                            canvasPanX = state.canvasPanX,
                            canvasPanY = state.canvasPanY,
                            isDrawingMode = state.isDrawingMode,
                            isIkPosingMode = state.isIkPosingMode,
                            ikFlipBend = state.ikFlipBend,
                            ikJointLimitsEnabled = state.ikJointLimitsEnabled,
                            isCameraKeyMode = state.isCameraKeyMode,
                            selectedCameraBoxId = state.selectedCameraBoxId,
                            isCameraPreviewMode = state.isCameraPreviewMode,
                            isBonePoseMode = isBonePoseMode,
                            liveBonePoseState = bonePoseState,
                            showGridOverlay = showGridOverlay,
                            brushColorHex = state.brushColorHex,
                            brushWidthRatio = state.brushWidthRatio,
                            brushStyle = state.brushStyle,
                            sceneRenderer = sceneRenderer,
                            onSelectClip = onSelectClip,
                            onCommitClipTranslation = onCommitClipTranslation,
                            onCommitIkPose = onCommitIkPose,
                            onCommitCameraPan = onCommitCameraPan,
                            onSelectCameraBox = onSelectCameraBox,
                            onAddCameraBox = onAddCameraBox,
                            onToggleCameraViewportMode = onToggleCameraViewportMode,
                            onCommitCameraBoxTransform = onCommitCameraBoxTransform,
                            onUpdateCamera = onUpdateCamera,
                            onOpenCameraStudio = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                            onResetCamera = onResetAllCameraKeyframes,
                            onExitCameraKeyMode = onToggleCameraKeyMode,
                            onToggleIkFlipBend = onToggleIkFlipBend,
                            onToggleIkJointLimits = onToggleIkJointLimits,
                            onMirrorIkPose = onMirrorIkPose,
                            onStampPoseKey = onStampPoseKey,
                            onResetPoseAtFrame = onResetPoseAtCurrentFrame,
                            onOpenIkStudio = onOpenIkStudio,
                            onExitIkPosingMode = onToggleIkPosingMode,
                            onToggleBonePoseMode = { isBonePoseMode = !isBonePoseMode },
                            onFinishStroke = onFinishStroke,
                            onBrushStyleChange = onBrushStyleChange,
                            onUndoStroke = onUndoStroke,
                            onClearStrokes = onClearStrokes,
                            onExitDrawingMode = onToggleDrawingMode,
                            onZoomBy = onZoomCanvas,
                            onResetViewport = onResetViewport,
                            onQuickAddCharacter = onOpenCharacterLibrary,
                            isWorldStudioOpen = isWorldVfxDockOpen,
                            worldDragTargetLabel = activeWorldDragTarget?.label,
                            onWorldDragDelta = handleWorldDragDelta,
                            modifier = Modifier
                                .weight(effectiveCanvasFrac)
                                .fillMaxWidth()
                        )

                        // Slim Horizontal Drag Handle to Dynamically Resize Canvas vs. Timeline/Dock
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(StudioCharcoal)
                                .pointerInput(workspaceHeightPx, hasAnyLiveDockOpen) {
                                    detectVerticalDragGestures(
                                        onDragStart = { isDraggingSplitHandle = true },
                                        onDragEnd = { isDraggingSplitHandle = false },
                                        onDragCancel = { isDraggingSplitHandle = false }
                                    ) { change, dragAmount ->
                                        change.consume()
                                        if (hasAnyLiveDockOpen) {
                                            if (dragAmount > 18f && !workspaceSettings.portraitDockCompact) {
                                                onUpdateWorkspaceSettings { it.copy(portraitDockCompact = true) }
                                            } else if (dragAmount < -18f && workspaceSettings.portraitDockCompact) {
                                                onUpdateWorkspaceSettings { it.copy(portraitDockCompact = false) }
                                            }
                                        } else {
                                            val deltaFraction = dragAmount / workspaceHeightPx
                                            canvasSplitFraction = (canvasSplitFraction + deltaFraction).coerceIn(0.32f, 0.72f)
                                        }
                                    }
                                }
                                .testTag("canvas_timeline_drag_handle")
                        ) {
                            HorizontalDivider(
                                color = StudioBorderSubtle,
                                thickness = 1.dp,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                            Box(
                                modifier = Modifier
                                    .width(38.dp)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isDraggingSplitHandle) ElectricCyan else StudioBorder)
                            )
                        }

                        if (hasAnyLiveDockOpen) {
                            renderActiveLiveDock(
                                true,
                                Modifier
                                    .weight(effectiveDockFrac)
                                    .fillMaxWidth()
                            )
                        } else {
                            TimelinePanel(
                            project = state.project,
                            currentFrame = state.currentFrame,
                            playbackFrameFlow = playbackFrameFlow,
                            isPlaying = state.isPlaying,
                            isLooping = state.isLooping,
                            playbackSpeed = state.playbackSpeed,
                            selectedClipId = state.selectedClipId,
                            selectedLayerId = state.selectedLayerId,
                            timelineZoom = state.timelineZoom,
                            onSelectScene = onSelectScene,
                            onAddScene = onAddScene,
                            onDuplicateScene = onDuplicateScene,
                            onTogglePlayback = onTogglePlayback,
                            onSeekFrame = onSeekFrame,
                            onToggleLoop = onToggleLoop,
                            onCyclePlaybackSpeed = onCyclePlaybackSpeed,
                            onToggleKeyframe = onToggleKeyframe,
                            onSelectKeyframeNode = onSelectKeyframeNode,
                            onCycleSelectedKeyframeEasing = onCycleSelectedKeyframeEasing,
                            onOpenEasingEditor = { onOpenSheet(ActiveEditorSheet.EASING_CURVE_EDITOR) },
                            onAdjustTimelineZoom = onAdjustTimelineZoom,
                            onSelectClip = { onSelectClip(it) },
                            onToggleLayerVisibility = onToggleLayerVisibility,
                            onToggleLayerLock = onToggleLayerLock,
                            onBringLayerToFront = onBringLayerToFront,
                            onSendLayerToBack = onSendLayerToBack,
                            onBringLayerForward = onBringLayerForward,
                            onSendLayerBackward = onSendLayerBackward,
                            onMoveLayerToPosition = onMoveLayerToPosition,
                            onDuplicateLayer = onDuplicateLayer,
                            onDeleteLayer = onDeleteLayer,
                            onOpenLayerManager = { onOpenSheet(ActiveEditorSheet.LAYER_MANAGER) },
                            onTrimAudioClip = onTrimAudioClip,
                            waveformSensitivity = state.waveformSensitivity,
                            onWaveformSensitivityChange = onWaveformSensitivityChange,
                            onDropFacialExpression = onDropFacialExpression,
                            onSetFacialShapeOverride = onSetFacialShapeOverride,
                            onClearFacialShapeOverrides = onClearFacialShapeOverrides,
                            onToggleCameraLayerEnabled = onToggleCameraLayerEnabled,
                            onToggleCameraLayerLocked = onToggleCameraLayerLocked,
                            onSelectCameraKeyframe = onSelectCameraKeyframe,
                            onStampCameraKeyframe = { onUpdateCamera { it } },
                            onOpenCameraStudio = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                            isCameraKeyMode = state.isCameraKeyMode,
                            selectedCameraBoxId = state.selectedCameraBoxId,
                            onAddCameraBox = onAddCameraBox,
                            onSelectCameraBox = onSelectCameraBox,
                            onTrimOrMoveCameraBox = onTrimOrMoveCameraBox,
                            onDuplicateCameraBox = onDuplicateCameraBox,
                            onSplitCameraBox = onSplitCameraBox,
                            onDeleteCameraBox = onDeleteCameraBox,
                            onDeleteCameraBoxRipple = onDeleteCameraBoxRipple,
                            onTrimCameraBoxToPlayhead = onTrimCameraBoxToPlayhead,
                            onCycleCameraBoxEasing = onCycleCameraBoxEasing,
                            onSetTimelineZoom = onSetTimelineZoom,
                            onToggleClipHoldCut = onToggleClipHoldCut,
                            onSplitClip = onSplitClipById,
                            onDuplicateClip = onDuplicateClipById,
                            onTrimClipToPlayhead = onTrimClipToPlayhead,
                            onDeleteClip = onDeleteClipById,
                            onTrimOrMoveClip = onTrimOrMoveClip,
                            onMoveClipAcrossTracks = onMoveClipAcrossTracks,
                            isMultiSelectMode = state.isTimelineMultiSelectMode,
                            selectedClipIds = state.selectedTimelineClipIds,
                            onToggleMultiSelectMode = onToggleTimelineMultiSelectMode,
                            onToggleClipMultiSelect = onToggleTimelineClipMultiSelect,
                            onSelectAllClips = onSelectAllTimelineClips,
                            onDeleteSelectedClips = onDeleteSelectedTimelineClips,
                                modifier = Modifier
                                    .weight(effectiveDockFrac)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // C. Portrait Bottom Toolbar (hidden in Landscape Pro where LandscapeToolRail sits on the left!)
            if (!isLandscapeWide) {
                BottomEditingToolbar(
                selectedClip = state.selectedClip,
                isDrawingMode = state.isDrawingMode,
                isIkPosingMode = state.isIkPosingMode,
                isCameraKeyMode = state.isCameraKeyMode,
                onionSkinEnabled = state.project.onionSkinEnabled,
                showMotionPaths = state.project.showMotionPaths,
                showGridOverlay = showGridOverlay,
                isAudioMuted = isAudioMuted,
                hasActiveVfx = activeScene.vfxConfig.hasActiveVfx,
                onDeselectClip = { onSelectClip(null) },
                onOpenCharacters = onOpenCharacterLibrary,
                onOpenPresetsForSelectedChar = {
                    val clip = state.selectedClip
                    val charId = clip?.characterId
                    if (clip != null && charId != null) {
                        onOpenPresetsForSelectedChar(charId, clip.id)
                    }
                },
                onToggleIkPosing = onToggleIkPosingMode,
                onOpenIkStudio = onOpenIkStudio,
                onStampPoseKey = onStampPoseKey,
                onStepAdjacentKeyframe = onStepAdjacentKeyframe,
                onResetPoseAtCurrentFrame = onResetPoseAtCurrentFrame,
                onOpenCharacterActingProps = { onOpenSheet(ActiveEditorSheet.CHARACTER_ACTING_PROPS) },
                onAddCameraBox = onAddCameraBox,
                onToggleCameraKeyMode = onToggleCameraKeyMode,
                onOpenCameraChroma = { onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO) },
                onOpenSceneVfx = { onOpenSheet(ActiveEditorSheet.SCENE_VFX_STUDIO) },
                onOpenEasingCurve = { onOpenSheet(ActiveEditorSheet.EASING_CURVE_EDITOR) },
                onOpenMedia = onOpenMediaLibrary,
                onOpenTemplates = { onOpenSheet(ActiveEditorSheet.TEMPLATES) },
                onOpenSettings = { onOpenSheet(ActiveEditorSheet.PROJECT_SETTINGS) },
                onAddScene = onAddScene,
                onDuplicateScene = onDuplicateScene,
                onQuickAddImage = {
                    quickImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onQuickAddAudio = {
                    quickAudioPicker.launch(arrayOf("audio/*"))
                },
                onToggleAudioMute = {
                    if (audioLayer != null) {
                        onToggleLayerVisibility(audioLayer.id)
                    } else {
                        quickAudioPicker.launch(arrayOf("audio/*"))
                    }
                },
                onOpenAudioSpeed = {
                    if (audioClip != null) {
                        onSelectClip(audioClip.id)
                        onOpenSheet(ActiveEditorSheet.SPEED_SETTINGS)
                    } else {
                        quickAudioPicker.launch(arrayOf("audio/*"))
                    }
                },
                onExportWaveformJson = {
                    val targetAudio = state.selectedClip?.takeIf { !it.audioPath.isNullOrBlank() } ?: audioClip
                    if (targetAudio != null) {
                        onSelectClip(targetAudio.id)
                        onOpenSheet(ActiveEditorSheet.WAVEFORM_EXPORT)
                    } else {
                        quickAudioPicker.launch(arrayOf("audio/*"))
                    }
                },
                onResetAudioTrim = onResetAudioTrim,
                onOpenShapes = { onOpenSheet(ActiveEditorSheet.ADD_SHAPE) },
                onOpenText = { onOpenSheet(ActiveEditorSheet.ADD_TEXT) },
                onToggleDrawing = onToggleDrawingMode,
                onOpenBackground = { onOpenSheet(ActiveEditorSheet.BACKGROUND_PICKER) },
                onOpenLayers = { onOpenSheet(ActiveEditorSheet.LAYER_MANAGER) },
                onToggleOnionSkin = onToggleOnionSkin,
                onToggleGridOverlay = { showGridOverlay = !showGridOverlay },
                onOpenTransform = { onOpenSheet(ActiveEditorSheet.TRANSFORM_INSPECTOR) },
                onOpenSpeed = { onOpenSheet(ActiveEditorSheet.SPEED_SETTINGS) },
                onToggleMotionPath = onToggleMotionPaths,
                onOpenTransitions = { onOpenSheet(ActiveEditorSheet.TRANSITIONS) },
                onOpenSceneTransitions = {
                    val targetClip = state.selectedClip ?: activeScene.clips.firstOrNull()
                    if (targetClip != null) {
                        onSelectClip(targetClip.id)
                        onOpenSheet(ActiveEditorSheet.TRANSITIONS)
                    } else {
                        onOpenSheet(ActiveEditorSheet.CAMERA_CHROMA_STUDIO)
                    }
                },
                onSplitClip = onSplitClip,
                onDuplicateClip = onDuplicateClip,
                onFlipHorizontal = { onFlipClip(true) },
                onDeleteClip = onDeleteClip,
                onReplaceClip = {
                    val clip = state.selectedClip
                    if (clip != null) {
                        if (clip.characterId != null) {
                            onReplaceCharacterClip(clip.id)
                        } else {
                            onReplaceMediaClip(clip.id)
                        }
                    }
                },
                onOpenTearsFx = { onOpenSheet(ActiveEditorSheet.TEARS_FX_INSPECTOR) },
                onOpenShadowFx = { onOpenSheet(ActiveEditorSheet.SHADOW_INSPECTOR) },
                onOpenColorAdjust = { onOpenSheet(ActiveEditorSheet.COLOR_ADJUST_INSPECTOR) },
                onOpenMaskInspector = { onOpenSheet(ActiveEditorSheet.MASK_INSPECTOR) },
                onOpenPseudo3D = { onOpenSheet(ActiveEditorSheet.PSEUDO_3D_INSPECTOR) },
                isBoneSocketDockOpen = isBoneSocketDockOpen,
                onOpenBoneSocketDock = {
                    if (isWorldVfxDockOpen) onCloseSheet()
                    isBonePoseMode = false
                    isBoneSocketDockOpen = !isBoneSocketDockOpen
                },
                canBringSelectedLayerForward = run {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    val sortedTopDown = activeScene.layers.sortedByDescending { it.orderIndex }
                    val idx = sortedTopDown.indexOfFirst { it.id == selLayerId }
                    idx > 0
                },
                canSendSelectedLayerBackward = run {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    val sortedTopDown = activeScene.layers.sortedByDescending { it.orderIndex }
                    val idx = sortedTopDown.indexOfFirst { it.id == selLayerId }
                    idx in 0 until sortedTopDown.lastIndex
                },
                onBringSelectedLayerToFront = {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    if (selLayerId != null) onBringLayerToFront(selLayerId)
                },
                onBringSelectedLayerForward = {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    if (selLayerId != null) onBringLayerForward(selLayerId)
                },
                onSendSelectedLayerBackward = {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    if (selLayerId != null) onSendLayerBackward(selLayerId)
                },
                onSendSelectedLayerToBack = {
                    val selLayerId = state.selectedClip?.layerId ?: state.selectedLayerId
                    if (selLayerId != null) onSendLayerToBack(selLayerId)
                }
            )
            }
        }
        }

        // Floating Status Pill Feedback
        AnimatedVisibility(
            visible = state.statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 52.dp)
        ) {
            state.statusBanner?.let { msg ->
                Surface(
                    color = StudioObsidian.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ElectricCyan)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioTextPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        // Lag-Free Full-Page Screens (Zero Pop-Up Dialog Overlays!)
        when (state.activeSheet) {
            ActiveEditorSheet.WORKSPACE_SETTINGS -> {
                StudioWorkspaceSettingsDialog(
                    settings = workspaceSettings,
                    onUpdateSettings = onUpdateWorkspaceSettings,
                    onDismiss = onCloseSheet
                )
            }
            ActiveEditorSheet.EXPORT_DIALOG -> {
                OfflineExportDialog(
                    project = state.project,
                    exportState = state.exportState,
                    onStartExport = onStartExport,
                    onCancelExport = onCancelExport,
                    onDismiss = onCloseSheet
                )
            }
            else -> Unit
        }
    }

    // Active Setup & Creation Modals (All 14 live inspectors are docked non-blocking inside the Split Workspace above!)
    when (state.activeSheet) {
        ActiveEditorSheet.NONE,
        ActiveEditorSheet.WORKSPACE_SETTINGS,
        ActiveEditorSheet.EXPORT_DIALOG,
        ActiveEditorSheet.SCENE_VFX_STUDIO,
        ActiveEditorSheet.TRANSFORM_INSPECTOR,
        ActiveEditorSheet.CHARACTER_ACTING_PROPS,
        ActiveEditorSheet.CAMERA_CHROMA_STUDIO,
        ActiveEditorSheet.EASING_CURVE_EDITOR,
        ActiveEditorSheet.SPEED_SETTINGS,
        ActiveEditorSheet.TRANSITIONS,
        ActiveEditorSheet.LAYER_MANAGER,
        ActiveEditorSheet.BACKGROUND_PICKER,
        ActiveEditorSheet.TEARS_FX_INSPECTOR,
        ActiveEditorSheet.SHADOW_INSPECTOR,
        ActiveEditorSheet.COLOR_ADJUST_INSPECTOR,
        ActiveEditorSheet.MASK_INSPECTOR,
        ActiveEditorSheet.PSEUDO_3D_INSPECTOR -> Unit

        ActiveEditorSheet.PROJECT_SETTINGS -> {
            ProjectSettingsDialog(
                project = state.project,
                onDismiss = onCloseSheet,
                onApply = onUpdateProjectSettings
            )
        }
        ActiveEditorSheet.ADD_SHAPE -> {
            AddShapeDialog(onAddShape = onAddShape, onDismiss = onCloseSheet)
        }
        ActiveEditorSheet.ADD_TEXT -> {
            AddTextDialog(onAddText = onAddText, onDismiss = onCloseSheet)
        }
        ActiveEditorSheet.TEMPLATES -> {
            TemplatesPickerDialog(onApplyTemplate = onApplyTemplate, onDismiss = onCloseSheet)
        }
        ActiveEditorSheet.WAVEFORM_EXPORT -> {
            val targetAudio = state.selectedClip?.takeIf { !it.audioPath.isNullOrBlank() } ?: audioClip
            if (targetAudio != null) {
                WaveformExportDialog(
                    project = state.project,
                    audioClip = targetAudio,
                    waveformSensitivity = state.waveformSensitivity,
                    onSaveToProject = onSaveWaveformJsonToProject,
                    onSaveToSafUri = onWriteWaveformJsonToSafUri,
                    onDismiss = onCloseSheet
                )
            } else {
                onCloseSheet()
            }
        }
        ActiveEditorSheet.DIRECTOR_SCRIPT_STUDIO -> {
            DirectorScriptDialog(
                project = state.project,
                characters = state.characters,
                mediaAssets = state.mediaAssets,
                scriptHistory = state.directorScriptHistory,
                canUndo = state.canUndo,
                selectedClipId = state.selectedClipId,
                sceneRenderer = sceneRenderer,
                onUndo = onUndo,
                onRunPythonScript = onRunPythonScript,
                onApplyDirectorScript = onApplyDirectorScript,
                onDeleteHistoryEntry = onDeleteScriptHistoryEntry,
                onClearHistory = onClearScriptHistory,
                onExportBlueprintToSaf = onExportBlueprintToSaf,
                onDismiss = onCloseSheet
            )
        }
        ActiveEditorSheet.IK_STUDIO -> {
            val charClip = state.selectedClip?.takeIf { it.characterId != null }
                ?: state.project.activeScene.clips.firstOrNull { it.characterId != null }
            val charRig = charClip?.characterId?.let { state.charactersById[it] } ?: state.characters.firstOrNull()
            if (charClip != null && charRig != null) {
                val bmpVer by bitmapVersionFlow.collectAsState()
                val customBmp = remember(charRig.customImagePath, bmpVer) {
                    loadCharacterBitmap(charRig.customImagePath)
                }
                val atlasPath = charRig.spriteAtlasRig?.importedFullSheetPath ?: charRig.customImagePath
                val atlasSlices = remember(atlasPath, bmpVer) {
                    loadAtlasSlices(atlasPath)
                }
                IkStudioModal(
                    clip = charClip,
                    rig = charRig,
                    currentFrame = state.currentFrame,
                    fps = state.project.fps,
                    initialTab = state.ikStudioInitialTab,
                    savedPoses = state.savedPoses,
                    customBitmap = customBmp,
                    atlasSlices = atlasSlices,
                    thumbnailLoader = loadPoseThumbnail,
                    onStepFrame = onStepFrame,
                    onSavePoseToLibrary = onSavePoseToLibrary,
                    onRenameSavedPose = onRenameSavedPose,
                    onDeleteSavedPose = onDeleteSavedPose,
                    onDeleteSavedPoses = onDeleteSavedPoses,
                    onApplySavedPose = onApplySavedPose,
                    onInsertModularAction = onInsertModularAction,
                    onApplyModularControl = onApplyModularControl,
                    onCommitIkPose = onCommitIkStudioPose,
                    onChangeOrientation = { nextOri ->
                        onUpdateSelectedClip { it.copy(orientation = nextOri) }
                    },
                    onDismiss = onCloseSheet
                )
            } else {
                onCloseSheet()
            }
        }
        ActiveEditorSheet.TUTORIAL_GUIDE -> {
            StudioGuideDialog(onDismiss = onCloseSheet)
        }
    }
}
