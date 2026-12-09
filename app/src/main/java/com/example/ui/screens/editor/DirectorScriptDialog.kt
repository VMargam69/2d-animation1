package com.example.ui.screens.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.DirectorScriptHistoryEntry
import com.example.engine.*
import com.example.model.CharacterRigDefinition
import com.example.model.LocalMediaAsset
import com.example.model.ProjectDocument
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 100% Offline 2D Python Script Studio (`fpy`) powered by PocketPy v2.2.0 (MIT) via Android NDK.
 *
 * - Tab 0 (`Python`): 1-Tap Pro 2D Templates, Run Mode selector, Monospace Code Editor,
 *                     Live PocketPy Dry-Run & Stdout preview, 1-Tap AI Fix Prompt, Run & 1-Tap Undo Safety.
 * - Tab 1 (`AI Skills`): Trademark-free 3 Quick Copy Prompts (`New Story`, `Edit Scene`, `Character & Acting`),
 *                        3 Downloadable Skill `.zip` packages (with Leader-Line snapshots & 5-Angle Turnarounds),
 *                        Live Scene Summary copy, `.py` export, and full 38-command `fpy` API Reference.
 * - Tab 2 (`History`): Last 10 offline applied Python/legacy scripts with 1-tap Load, Copy, Re-Run & Delete.
 */
@Composable
fun DirectorScriptDialog(
    project: ProjectDocument,
    characters: List<CharacterRigDefinition>,
    mediaAssets: List<LocalMediaAsset>,
    scriptHistory: List<DirectorScriptHistoryEntry> = emptyList(),
    canUndo: Boolean = false,
    selectedClipId: String? = null,
    sceneRenderer: SceneRenderer? = null,
    onUndo: () -> Unit = {},
    onRunPythonScript: (
        script: String,
        mode: FrameCraftPythonEngine.ScriptRunMode
    ) -> Unit = { _, _ -> },
    onApplyDirectorScript: (
        scriptJson: String,
        mode: DirectorScriptImportMode,
        trackSelection: DirectorScriptTrackSelection
    ) -> Unit,
    onDeleteHistoryEntry: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onExportBlueprintToSaf: (Uri, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Python, 1 = AI Skills, 2 = History
    var pythonCode by remember { mutableStateOf(FpyApiRegistry.proTemplates.first().code) }
    var runMode by remember { mutableStateOf(FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT) }
    var storyInstructions by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var showApiCheatSheet by remember { mutableStateOf(false) }
    var pendingSkillExportKind by remember { mutableStateOf<FrameCraftAiKnowledgeCore.SkillPackageKind?>(null) }
    var skillExportBusy by remember { mutableStateOf(false) }

    val engineVersion = remember { NativePythonBridge.engineVersion() }
    val boundCmdCount = remember { FpyApiRegistry.commands.size }
    val isLegacyJsonInput = remember(pythonCode) {
        FrameCraftPythonEngine.looksLikeLegacyJson(pythonCode)
    }

    // Live PocketPy dry-run validation off main thread whenever pythonCode or runMode changes
    var dryRunReport by remember { mutableStateOf<FrameCraftPythonEngine.PythonCompileReport?>(null) }
    var dryRunBusy by remember { mutableStateOf(false) }

    LaunchedEffect(pythonCode, runMode, project.id, characters.size) {
        if (pythonCode.isBlank() || isLegacyJsonInput) {
            dryRunReport = null
            dryRunBusy = false
            return@LaunchedEffect
        }
        dryRunBusy = true
        val report = withContext(Dispatchers.Default) {
            FrameCraftPythonEngine.dryRun(
                rawScript = pythonCode,
                currentProject = project,
                existingCharacters = characters,
                existingMediaAssets = mediaAssets,
                runMode = runMode
            )
        }
        dryRunReport = report
        dryRunBusy = false
    }

    val openPyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (!loaded.isNullOrBlank()) {
                    pythonCode = loaded
                    statusBanner = "Loaded script (${loaded.length} chars)."
                } else {
                    statusBanner = "Could not read selected file."
                }
            }
        }
    }

    val savePyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-python")
    ) { uri: Uri? ->
        if (uri != null && pythonCode.isNotBlank()) {
            onExportBlueprintToSaf(uri, pythonCode)
            statusBanner = "Saved .py script successfully."
        }
    }

    val saveSkillZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val kind = pendingSkillExportKind
        pendingSkillExportKind = null
        if (uri != null && kind != null) {
            skillExportBusy = true
            statusBanner = "Packaging ${kind.displayTitle}..."
            scope.launch {
                val res = withContext(Dispatchers.Default) {
                    SkillPackageExporter.exportSkillZipToSafUri(
                        context = context,
                        uri = uri,
                        kind = kind,
                        project = project,
                        characters = characters,
                        mediaAssets = mediaAssets,
                        userInstructions = storyInstructions,
                        selectedClipId = selectedClipId,
                        sceneRenderer = sceneRenderer
                    )
                }
                skillExportBusy = false
                statusBanner = res.fold(
                    onSuccess = { sum ->
                        val kb = (sum.totalBytes / 1024).coerceAtLeast(1)
                        val snapNote = if (sum.snapshotCount > 0) " • ${sum.snapshotCount} callout views" else ""
                        "Saved ${sum.fileName} ($kb KB • ${sum.entryCount} files$snapNote)"
                    },
                    onFailure = { err ->
                        "Skill ZIP export failed: ${err.message ?: "unknown error"}"
                    }
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = StudioPanel,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StudioBorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 620.dp)
                .fillMaxHeight(0.91f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = ElectricCyanDim,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Python Script Studio (fpy)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$engineVersion • $boundCmdCount fpy cmds • ${FpyApiRegistry.MAX_SANDBOX_OPS}-op sandbox",
                                fontSize = 11.sp,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("director_script_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Python Script Studio",
                            tint = StudioTextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 3-Tab Selector: Python | AI Prompts | History
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioCharcoal)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ScriptStudioTabPill(
                        label = "Python",
                        icon = Icons.Rounded.Terminal,
                        selected = activeTab == 0,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("python_tab_editor"),
                        onClick = { activeTab = 0 }
                    )
                    ScriptStudioTabPill(
                        label = "AI Skills",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = activeTab == 1,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("python_tab_ai_prompts"),
                        onClick = { activeTab = 1 }
                    )
                    ScriptStudioTabPill(
                        label = if (scriptHistory.isNotEmpty()) "History (${scriptHistory.size})" else "History",
                        icon = Icons.Rounded.History,
                        selected = activeTab == 2,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("director_tab_history"),
                        onClick = { activeTab = 2 }
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (!statusBanner.isNullOrBlank()) {
                    Surface(
                        color = EmeraldLayer.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = EmeraldLayer, modifier = Modifier.size(16.dp))
                            Text(statusBanner!!, fontSize = 11.5.sp, color = StudioTextPrimary, modifier = Modifier.weight(1f))
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (activeTab) {
                        0 -> PythonEditorTabContent(
                            code = pythonCode,
                            runMode = runMode,
                            isLegacyJson = isLegacyJsonInput,
                            dryRunBusy = dryRunBusy,
                            dryRunReport = dryRunReport,
                            canUndo = canUndo,
                            onCodeChange = { pythonCode = it; statusBanner = null },
                            onSelectTemplate = { tpl ->
                                pythonCode = tpl.code
                                runMode = FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT
                                statusBanner = "Loaded template: ${tpl.title}"
                            },
                            onRunModeChange = { runMode = it },
                            onPasteClipboard = {
                                val pasted = readTextFromClipboard(context)
                                if (!pasted.isNullOrBlank()) {
                                    pythonCode = pasted
                                    statusBanner = "Pasted ${pasted.length} chars from clipboard."
                                } else {
                                    statusBanner = "Clipboard is empty."
                                }
                            },
                            onOpenFile = { openPyLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                            onClear = { pythonCode = ""; statusBanner = null },
                            onCopyFixPrompt = { err ->
                                val fixPrompt = FpyApiRegistry.buildFixErrorAiPrompt(pythonCode, err)
                                copyTextToClipboard(context, "Python Fix Prompt", fixPrompt)
                                statusBanner = "Copied AI Fix Prompt! Paste in your AI chat to repair script."
                            },
                            onUndo = {
                                onUndo()
                                statusBanner = "Reverted last script change (1-Tap Undo)."
                            },
                            onRun = {
                                if (isLegacyJsonInput) {
                                    val legacyMode = if (runMode == FrameCraftPythonEngine.ScriptRunMode.APPEND_SCENES) {
                                        DirectorScriptImportMode.APPEND_SCENES
                                    } else {
                                        DirectorScriptImportMode.REPLACE_TIMELINE
                                    }
                                    onApplyDirectorScript(pythonCode, legacyMode, DirectorScriptTrackSelection())
                                } else {
                                    onRunPythonScript(pythonCode, runMode)
                                }
                            }
                        )

                        1 -> DualAiPromptsTabContent(
                            project = project,
                            characters = characters,
                            mediaAssets = mediaAssets,
                            storyInstructions = storyInstructions,
                            showApiCheatSheet = showApiCheatSheet,
                            skillExportBusy = skillExportBusy,
                            onStoryInstructionsChange = { storyInstructions = it },
                            onToggleCheatSheet = { showApiCheatSheet = !showApiCheatSheet },
                            onCopyNewStoryPrompt = {
                                val prompt = FpyApiRegistry.buildNewStoryAiPrompt(
                                    project = project,
                                    characters = characters,
                                    mediaAssets = mediaAssets,
                                    storyInstructions = storyInstructions
                                )
                                copyTextToClipboard(context, "2D New Story Python Prompt", prompt)
                                statusBanner = "Copied New Story AI Prompt (${prompt.length / 1024} KB)! Paste in any AI chat."
                            },
                            onCopyEditScenePrompt = {
                                val prompt = FpyApiRegistry.buildEditCurrentSceneAiPrompt(
                                    project = project,
                                    characters = characters,
                                    mediaAssets = mediaAssets,
                                    editInstructions = storyInstructions,
                                    selectedClipId = selectedClipId
                                )
                                copyTextToClipboard(context, "2D Edit Current Scene Python Prompt", prompt)
                                statusBanner = "Copied Edit Current Scene AI Prompt with live telemetry!"
                            },
                            onCopyCharacterActingPrompt = {
                                val prompt = FpyApiRegistry.buildCharacterActingAiPrompt(
                                    project = project,
                                    characters = characters,
                                    mediaAssets = mediaAssets,
                                    actingInstructions = storyInstructions,
                                    selectedClipId = selectedClipId
                                )
                                copyTextToClipboard(context, "2D Character & Acting Python Prompt", prompt)
                                statusBanner = "Copied Character & 5-Angle Acting AI Prompt!"
                            },
                            onExportSkillZip = { kind ->
                                if (!skillExportBusy) {
                                    pendingSkillExportKind = kind
                                    saveSkillZipLauncher.launch(kind.zipFileName)
                                }
                            },
                            onCopySceneSummary = {
                                val summary = FpyApiRegistry.buildLiveSceneSummary(project, characters, mediaAssets, selectedClipId)
                                copyTextToClipboard(context, "Live 2D Scene Summary", summary)
                                statusBanner = "Copied live 2D scene summary."
                            },
                            onSavePyFile = {
                                val safeName = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").ifBlank { "animation" }
                                savePyLauncher.launch("${safeName}_script.py")
                            }
                        )

                        else -> ScriptHistoryTabContent(
                            historyEntries = scriptHistory,
                            onInspectEntry = { entry ->
                                pythonCode = entry.scriptJson
                                activeTab = 0
                                statusBanner = "Loaded '${entry.title}' into Python editor."
                            },
                            onCopyEntry = { entry ->
                                copyTextToClipboard(context, entry.title, entry.scriptJson)
                                statusBanner = "Copied '${entry.title}' to clipboard."
                            },
                            onReapplyEntry = { entry ->
                                onRunPythonScript(entry.scriptJson, FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT)
                            },
                            onDeleteEntry = onDeleteHistoryEntry,
                            onClearAll = onClearHistory
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PythonEditorTabContent(
    code: String,
    runMode: FrameCraftPythonEngine.ScriptRunMode,
    isLegacyJson: Boolean,
    dryRunBusy: Boolean,
    dryRunReport: FrameCraftPythonEngine.PythonCompileReport?,
    canUndo: Boolean,
    onCodeChange: (String) -> Unit,
    onSelectTemplate: (FpyApiRegistry.PythonScriptTemplate) -> Unit,
    onRunModeChange: (FrameCraftPythonEngine.ScriptRunMode) -> Unit,
    onPasteClipboard: () -> Unit,
    onOpenFile: () -> Unit,
    onClear: () -> Unit,
    onCopyFixPrompt: (String) -> Unit,
    onUndo: () -> Unit,
    onRun: () -> Unit
) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // 1-Tap Pro 2D Python Templates (compact horizontal pills — never clipped)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "1-Tap Pro 2D Templates",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = StudioTextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    FpyApiRegistry.proTemplates.forEach { tpl ->
                        val isLoaded = code.trim() == tpl.code.trim()
                        Surface(
                            color = if (isLoaded) ElectricCyanDim else StudioCharcoal,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isLoaded) ElectricCyan else ElectricCyan.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectTemplate(tpl) }
                                .testTag("python_tpl_${tpl.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tpl.title,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioTextPrimary,
                                    maxLines = 1
                                )
                                Surface(
                                    color = ElectricCyan.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = tpl.badge,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ElectricCyan,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Run Mode Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FrameCraftPythonEngine.ScriptRunMode.entries.forEach { mode ->
                    val selected = runMode == mode
                    Surface(
                        color = if (selected) ElectricCyanDim else StudioCharcoal,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (selected) ElectricCyan else StudioBorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onRunModeChange(mode) }
                            .testTag("python_mode_${mode.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = when (mode) {
                                    FrameCraftPythonEngine.ScriptRunMode.EDIT_CURRENT -> "Edit Scene"
                                    FrameCraftPythonEngine.ScriptRunMode.REPLACE_PROJECT -> "New Film"
                                    FrameCraftPythonEngine.ScriptRunMode.APPEND_SCENES -> "Append"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) ElectricCyan else StudioTextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Quick Editor Toolbar: Paste | Open .py | Clear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onPasteClipboard,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("python_paste_btn")
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Paste", fontSize = 11.5.sp, color = ElectricCyan, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onOpenFile,
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("python_open_file_btn")
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, tint = StudioTextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Open .py", fontSize = 11.5.sp, color = StudioTextPrimary)
                }
                OutlinedButton(
                    onClick = onClear,
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("python_clear_btn")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear script", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
                }
            }

            // Monospace Python Code Editor
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                label = { Text("Python 3 Script (`import fpy`)", fontSize = 11.5.sp) },
                placeholder = {
                    Text(
                        "import fpy\nfpy.add_scene(\"My Story\", duration=6.0)\nhero = fpy.add_character(\"Hero\", x=0.5, y=0.66)\nfpy.talk(hero, \"Hello!\", start=0.5, duration=3.0)",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = StudioTextMuted
                    )
                },
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = StudioTextPrimary
                ),
                minLines = 6,
                maxLines = 11,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioBorderSubtle,
                    focusedContainerColor = StudioObsidian,
                    unfocusedContainerColor = StudioObsidian
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("python_code_editor_input")
            )

            // Live PocketPy Dry-Run Diagnostic Card
            if (isLegacyJson) {
                Surface(
                    color = AmberKeyframe.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Info, null, tint = AmberKeyframe, modifier = Modifier.size(18.dp))
                        Text(
                            "Legacy .fcscript.json detected — compatible! Tap Run to apply automatically.",
                            fontSize = 11.sp,
                            color = StudioTextPrimary
                        )
                    }
                }
            } else if (dryRunBusy) {
                Text("Checking Python syntax in PocketPy...", fontSize = 11.sp, color = StudioTextSecondary)
            } else if (dryRunReport != null) {
                val ok = dryRunReport.isValid
                Surface(
                    color = if (ok) EmeraldLayer.copy(alpha = 0.10f) else Color(0x26EF4444),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (ok) EmeraldLayer.copy(alpha = 0.45f) else Color(0xAAEF4444)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (ok) Icons.Rounded.Verified else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (ok) EmeraldLayer else Color(0xFFF87171),
                                modifier = Modifier.size(16.dp)
                            )
                            val lipText = if (dryRunReport.lipSyncBeatCount > 0) {
                                " (${dryRunReport.lipSyncBeatCount} lip-sync)"
                            } else ""
                            Text(
                                text = if (ok) {
                                    "Ready • ${dryRunReport.opCount}/${FpyApiRegistry.MAX_SANDBOX_OPS} ops • ${dryRunReport.sceneCount} scene, ${dryRunReport.clipCount} clips, ${dryRunReport.dialogueBeatCount} talk$lipText, ${dryRunReport.cameraShotCount} cam"
                                } else {
                                    "Python Error (${dryRunReport.engineName})"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (ok) EmeraldLayer else Color(0xFFFCA5A5)
                            )
                        }
                        if (!ok && !dryRunReport.error.isNullOrBlank()) {
                            Text(
                                text = dryRunReport.error,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = Color(0xFFFECACA),
                                lineHeight = 14.sp
                            )
                            OutlinedButton(
                                onClick = { onCopyFixPrompt(dryRunReport.error) },
                                border = BorderStroke(1.dp, AmberKeyframe),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("python_copy_fix_prompt_btn")
                            ) {
                                Icon(Icons.Rounded.Build, null, tint = AmberKeyframe, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Fix Prompt for AI", color = AmberKeyframe, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (dryRunReport.stdout.isNotBlank()) {
                            Text(
                                text = "Output: ${dryRunReport.stdout.trim()}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = ElectricCyan.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        }

        // Sticky Pinned Footer: 1-Tap Undo Safety + Run Python Script (always reachable!)
        HorizontalDivider(color = StudioBorderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (canUndo) {
                OutlinedButton(
                    onClick = onUndo,
                    border = BorderStroke(1.dp, AmberKeyframe.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("python_undo_safety_btn")
                ) {
                    Icon(Icons.Rounded.Undo, null, tint = AmberKeyframe, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Undo", color = AmberKeyframe, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = onRun,
                enabled = code.isNotBlank() && (isLegacyJson || dryRunReport?.isValid != false),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("python_run_script_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isLegacyJson) "Apply Legacy JSON" else "Run Python Script",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DualAiPromptsTabContent(
    project: ProjectDocument,
    characters: List<CharacterRigDefinition>,
    mediaAssets: List<LocalMediaAsset>,
    storyInstructions: String,
    showApiCheatSheet: Boolean,
    skillExportBusy: Boolean,
    onStoryInstructionsChange: (String) -> Unit,
    onToggleCheatSheet: () -> Unit,
    onCopyNewStoryPrompt: () -> Unit,
    onCopyEditScenePrompt: () -> Unit,
    onCopyCharacterActingPrompt: () -> Unit,
    onExportSkillZip: (FrameCraftAiKnowledgeCore.SkillPackageKind) -> Unit,
    onCopySceneSummary: () -> Unit,
    onSavePyFile: () -> Unit
) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live Stage Telemetry Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BlueprintStatChip("Stage", "${project.aspectRatioPreset.label} • ${project.fps}fps", ElectricCyan, Modifier.weight(1f))
            BlueprintStatChip("Anims / Rigs", "${FullBodyAnimationCatalog.allAnimations.size} / ${characters.size}", EmeraldLayer, Modifier.weight(1f))
            BlueprintStatChip("Python API", "${FpyApiRegistry.commands.size} fpy cmds", AmberKeyframe, Modifier.weight(1f))
        }

        // Story / Edit Instructions Input (Odia / Hindi / English)
        OutlinedTextField(
            value = storyInstructions,
            onValueChange = onStoryInstructionsChange,
            label = { Text("Story or Edit Instructions (Odia / Hindi / English)", fontSize = 11.5.sp) },
            placeholder = {
                Text(
                    "e.g. \"ଦୁଇ ସାଙ୍ଗ ବର୍ଷାରେ ଗାଁ ରାସ୍ତାରେ କଥା ହେଉଛନ୍ତି...\" or \"Make Hero walk left and add rain + close-up talk\"",
                    fontSize = 11.sp,
                    color = StudioTextMuted
                )
            },
            minLines = 3,
            maxLines = 5,
            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = StudioTextPrimary),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
                unfocusedBorderColor = StudioBorderSubtle,
                focusedContainerColor = StudioObsidian,
                unfocusedContainerColor = StudioObsidian
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("python_ai_story_input")
        )

        // Section 1: 3 Quick Copy Prompts (<= 48 KB clipboard-safe, 100% parity with SKILL.md)
        Text(
            text = "Quick Copy Prompts (Self-Contained • Auto-Synced)",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = StudioTextSecondary
        )

        Button(
            onClick = onCopyNewStoryPrompt,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("python_copy_new_story_prompt_btn")
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("Copy New Story AI Prompt", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }

        Button(
            onClick = onCopyEditScenePrompt,
            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLayer, contentColor = StudioObsidian),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("python_copy_edit_scene_prompt_btn")
        ) {
            Icon(Icons.Rounded.EditNote, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("Copy Edit Current Scene AI Prompt", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }

        Button(
            onClick = onCopyCharacterActingPrompt,
            colors = ButtonDefaults.buttonColors(containerColor = AmberKeyframe, contentColor = StudioObsidian),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("python_copy_character_acting_prompt_btn")
        ) {
            Icon(Icons.Rounded.AccessibilityNew, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("Copy Character & 5-Angle Acting Prompt", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }

        // Section 2: 3 Downloadable Skill .zip Packages (Zero Storage Permission SAF)
        Surface(
            color = StudioObsidian,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.FolderZip, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (skillExportBusy) "Exporting Skill Package..." else "Downloadable AI Skill Packages (.zip)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary
                    )
                }
                Text(
                    text = "Includes full SKILL.md, PROMPT.txt, 38 fpy cmds, 200+ animations & Leader-Line scene/5-angle snapshots.",
                    fontSize = 10.5.sp,
                    color = StudioTextSecondary,
                    lineHeight = 14.sp
                )
                FrameCraftAiKnowledgeCore.SkillPackageKind.entries.forEach { kind ->
                    val accent = when (kind) {
                        FrameCraftAiKnowledgeCore.SkillPackageKind.NEW_STORY -> ElectricCyan
                        FrameCraftAiKnowledgeCore.SkillPackageKind.EDIT_SCENE -> EmeraldLayer
                        FrameCraftAiKnowledgeCore.SkillPackageKind.CHARACTER_ACTING -> AmberKeyframe
                    }
                    OutlinedButton(
                        onClick = { onExportSkillZip(kind) },
                        enabled = !skillExportBusy,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("python_export_skill_${kind.name.lowercase()}_btn")
                    ) {
                        Icon(Icons.Rounded.Download, null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(kind.shortButtonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCopySceneSummary,
                border = BorderStroke(1.dp, StudioBorderSubtle),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("python_copy_scene_summary_btn")
            ) {
                Icon(Icons.Rounded.ContentCopy, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Scene Summary", fontSize = 11.5.sp, color = ElectricCyan)
            }
            OutlinedButton(
                onClick = onSavePyFile,
                border = BorderStroke(1.dp, StudioBorderSubtle),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("python_save_py_btn")
            ) {
                Icon(Icons.Rounded.SaveAlt, null, tint = EmeraldLayer, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Save .py File", fontSize = 11.5.sp, color = EmeraldLayer)
            }
        }

        // Expandable Full fpy API Reference
        Surface(
            color = StudioObsidian,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, StudioBorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleCheatSheet)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "fpy API Reference (${FpyApiRegistry.commands.size} Commands)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StudioTextPrimary
                    )
                    Icon(
                        imageVector = if (showApiCheatSheet) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Toggle fpy API reference",
                        tint = StudioTextSecondary
                    )
                }
                if (showApiCheatSheet) {
                    HorizontalDivider(color = StudioBorderSubtle)
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FpyApiRegistry.CommandCategory.entries.forEach { cat ->
                            Text(
                                text = cat.displayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = AmberKeyframe
                            )
                            FpyApiRegistry.commands.filter { it.category == cat }.forEach { spec ->
                                Text(
                                    text = "fpy.${spec.signature}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = ElectricCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptStudioTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) ElectricCyanDim else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)) else null,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ElectricCyan else StudioTextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ElectricCyan else StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun readTextFromClipboard(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
