package com.example.ui.screens.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BuiltInCatalog
import com.example.engine.ProVideoRenderEngine
import com.example.engine.ProceduralRigRenderer
import com.example.model.*
import com.example.ui.components.StudioProSlider
import com.example.ui.theme.*
import com.example.viewmodel.ExportUiState
import java.util.Locale

@Composable
fun AddShapeDialog(
    onAddShape: (ShapeKind, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedKind by remember { mutableStateOf(ShapeKind.SPEECH_BUBBLE) }
    var fillHex by remember { mutableStateOf("#38BDF8") }
    val swatches = listOf("#38BDF8", "#F59E0B", "#10B981", "#F43F5E", "#A78BFA", "#FFFFFF", "#1E293B")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Add Vector Shape", color = StudioTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ShapeKind.entries) { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.displayName) }
                        )
                    }
                }
                Text("Fill Color", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(swatches) { hex ->
                        val col = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFF38BDF8.toInt()))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    if (hex == fillHex) 3.dp else 1.dp,
                                    if (hex == fillHex) ElectricCyan else StudioBorder,
                                    CircleShape
                                )
                                .clickable { fillHex = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddShape(selectedKind, fillHex, "#F8FAFC") },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                modifier = Modifier.testTag("confirm_add_shape_btn")
            ) {
                Text("Add Shape", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = StudioTextSecondary) }
        }
    )
}

@Composable
fun AddTextDialog(
    onAddText: (String, String, Float, TextBubbleStyle, String) -> Unit,
    onDismiss: () -> Unit
) {
    var content by remember { mutableStateOf("Scene Title") }
    var colorHex by remember { mutableStateOf("#FFFFFF") }
    var sizeSp by remember { mutableFloatStateOf(32f) }
    var bubbleStyle by remember { mutableStateOf(TextBubbleStyle.NONE) }
    var bubbleFillHex by remember { mutableStateOf("#FFFFFF") }
    val textSwatches = listOf("#FFFFFF", "#0F172A", "#FEF08A", "#38BDF8", "#F43F5E", "#34D399", "#F59E0B")
    val bubbleSwatches = listOf("#FFFFFF", "#FDE047", "#E0F2FE", "#FCE7F3", "#DCFCE7", "#1E293B")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Add Text & Comic Bubble", color = StudioTextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Caption / Dialogue") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_text_input")
                )

                Text("Comic Bubble Style", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(TextBubbleStyle.entries) { style ->
                        val selected = bubbleStyle == style
                        FilterChip(
                            selected = selected,
                            onClick = {
                                bubbleStyle = style
                                // Smart contrast default when switching to light comic bubbles
                                if (style == TextBubbleStyle.SPEECH || style == TextBubbleStyle.THOUGHT || style == TextBubbleStyle.SHOUT) {
                                    if (colorHex == "#FFFFFF") colorHex = "#0F172A"
                                    if (style == TextBubbleStyle.SHOUT && bubbleFillHex == "#FFFFFF") bubbleFillHex = "#FDE047"
                                } else if (colorHex == "#0F172A") {
                                    colorHex = "#FFFFFF"
                                }
                            },
                            label = { Text(style.displayName) },
                            modifier = Modifier.testTag("text_bubble_style_${style.name.lowercase()}")
                        )
                    }
                }

                StudioProSlider(
                    label = "Text Size",
                    value = sizeSp,
                    valueRange = 18f..68f,
                    valueText = "${sizeSp.toInt()}sp",
                    defaultValue = 36f,
                    onValueChange = { sizeSp = it },
                    compact = true,
                    testTag = "add_text_size_slider"
                )

                Text("Text Color", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(textSwatches) { hex ->
                        val col = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFFFFFFFF.toInt()))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    if (hex == colorHex) 3.dp else 1.dp,
                                    if (hex == colorHex) ElectricCyan else StudioBorder,
                                    CircleShape
                                )
                                .clickable { colorHex = hex }
                        )
                    }
                }

                if (bubbleStyle == TextBubbleStyle.SPEECH || bubbleStyle == TextBubbleStyle.THOUGHT || bubbleStyle == TextBubbleStyle.SHOUT) {
                    Text("Bubble Fill Color", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bubbleSwatches) { hex ->
                            val col = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFFFFFFFF.toInt()))
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        if (hex == bubbleFillHex) 3.dp else 1.dp,
                                        if (hex == bubbleFillHex) AmberKeyframe else StudioBorder,
                                        CircleShape
                                    )
                                    .clickable { bubbleFillHex = hex }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddText(content, colorHex, sizeSp, bubbleStyle, bubbleFillHex) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                modifier = Modifier.testTag("confirm_add_text_btn")
            ) {
                Text(if (bubbleStyle == TextBubbleStyle.NONE) "Add Text" else "Add ${bubbleStyle.displayName}", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = StudioTextSecondary) }
        }
    )
}

@Composable
fun BackgroundPickerDialog(
    onSelectBundled: (String) -> Unit,
    onSelectSolidColor: (String) -> Unit,
    onOpenMediaLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val bgColors = listOf("#151B28", "#0F172A", "#1E293B", "#14532D", "#451A03", "#312E81", "#F8FAFC", "#00B140")
    val isDocked = LocalInlineDockContext.current != null

    AdaptiveInspectorDialogOrDock(
        title = "Scene Background",
        subtitle = "Tap scenery or studio colors for instant live preview",
        accentColor = ElectricCyan,
        onDismiss = onDismiss,
        testTag = "background_picker_dock"
    ) {
        Text("Bundled Offline Scenery", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BuiltInCatalog.bundledMediaAssets) { asset ->
                val resId = BuiltInCatalog.bundledBackgroundDrawableRes(asset.bundledResKey)
                if (resId != null && asset.bundledResKey != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .size(width = 112.dp, height = 68.dp)
                            .clickable {
                                onSelectBundled(asset.bundledResKey)
                                if (!isDocked) onDismiss()
                            }
                    ) {
                        Image(
                            painter = painterResource(resId),
                            contentDescription = asset.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        Text("Solid Studio Colors (includes Chroma Green)", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(bgColors) { hex ->
                val c = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFF151B28.toInt()))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(1.dp, StudioBorder, CircleShape)
                        .clickable {
                            onSelectSolidColor(hex)
                            if (!isDocked) onDismiss()
                        }
                )
            }
        }

        OutlinedButton(
            onClick = {
                onDismiss()
                onOpenMediaLibrary()
            },
            border = BorderStroke(1.dp, ElectricCyan),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.PermMedia, null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Pick From Offline Media Library", color = StudioTextPrimary)
        }
    }
}

@Composable
fun TemplatesPickerDialog(
    onApplyTemplate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Apply Offline Scene Template", color = StudioTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BuiltInCatalog.sceneTemplates.forEach { tpl ->
                    Surface(
                        color = StudioCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioBorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onApplyTemplate(tpl.id) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(tpl.title, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                            Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = StudioTextSecondary) }
        }
    )
}

@Composable
fun OfflineExportDialog(
    project: ProjectDocument,
    exportState: ExportUiState,
    onStartExport: (ExportFormat, ExportResolution, Int, Int, ExportQuality, ExportSharpness, ExportVideoCodec) -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    var format by remember { mutableStateOf(ExportFormat.MP4) }
    var resolution by remember { mutableStateOf(ExportResolution.FHD_1080) }
    var quality by remember { mutableStateOf(ExportQuality.HIGH_HD) }
    var sharpness by remember { mutableStateOf(ExportSharpness.CRISP_PRO) }
    var codec by remember { mutableStateOf(ExportVideoCodec.AUTO_PRO) }
    var fps by remember { mutableIntStateOf(project.fps) }
    var durationFrames by remember { mutableIntStateOf(project.activeScene.durationFrames) }

    val renderPlan = remember(project.width, project.height, resolution, fps, quality, sharpness, codec, format) {
        ProVideoRenderEngine.computeRenderPlan(
            srcWidth = project.width,
            srcHeight = project.height,
            resolution = resolution,
            fps = fps,
            quality = quality,
            sharpness = sharpness,
            codec = codec,
            forMp4 = format == ExportFormat.MP4,
            maxHeapBytes = Runtime.getRuntime().maxMemory()
        )
    }

    BackHandler(enabled = exportState !is ExportUiState.Exporting, onBack = onDismiss)

    Surface(
        color = StudioObsidian,
        modifier = Modifier
            .fillMaxSize()
            .testTag("offline_export_fullpage_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Full-Page TopAppBar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioPanel)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { if (exportState !is ExportUiState.Exporting) onDismiss() },
                    enabled = exportState !is ExportUiState.Exporting,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("export_screen_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back from Pro Export",
                        tint = if (exportState is ExportUiState.Exporting) StudioTextMuted else StudioTextPrimary
                    )
                }
                Surface(
                    color = ElectricCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MovieFilter,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Render Setup & 2D Pro Export",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.name} • ${project.aspectRatioPreset.label} • ${project.activeScene.chromaKeyMode.displayName}",
                        fontSize = 11.5.sp,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)

            // Scrollable Full-Page Configuration Content
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (exportState) {
                        is ExportUiState.Exporting -> {
                            val frac = (exportState.currentFrame.toFloat() / exportState.totalFrames.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val pct = (frac * 100).toInt()
                            Surface(
                                color = StudioPanel,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Rendering ${exportState.format.displayName} locally ($pct%)...",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = StudioTextPrimary
                                    )
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        color = ElectricCyan,
                                        trackColor = StudioCard,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                    )
                                    Text(
                                        "Frame ${exportState.currentFrame} of ${exportState.totalFrames}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElectricCyan
                                    )
                                }
                            }
                        }

                        is ExportUiState.Success -> {
                            val out = exportState.output
                            val sizeText = if (out.sizeBytes >= 1024L * 1024L) {
                                String.format(Locale.US, "%.2f MB", out.sizeBytes / (1024.0 * 1024.0))
                            } else {
                                "${(out.sizeBytes / 1024L).coerceAtLeast(1L)} KB"
                            }
                            val specLine = buildString {
                                if (out.width > 0 && out.height > 0) append("${out.width}×${out.height} • ")
                                append("${out.fps} FPS")
                                if (out.bitrateKbps > 0) {
                                    append(String.format(Locale.US, " • %.1f Mbps", out.bitrateKbps / 1000f))
                                }
                                if (out.codecLabel.isNotBlank()) {
                                    append(" • ${out.codecLabel}")
                                }
                                if (out.supersampleFactor > 1.05f) {
                                    append(String.format(Locale.US, " • %.2fx SSAA", out.supersampleFactor))
                                }
                            }
                            Surface(
                                color = EmeraldLayer.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, EmeraldLayer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = EmeraldLayer)
                                        Text("Pro Export Verified & Saved", style = MaterialTheme.typography.titleMedium, color = EmeraldLayer)
                                    }
                                    Text("Format: ${out.format.displayName} (${out.quality.label})", style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
                                    Text(specLine, style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text("Frames: ${out.totalFrames} • Size: $sizeText", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                                    Text("Saved to: ${out.displayPath}", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                                }
                            }
                        }

                        is ExportUiState.Error -> {
                            Surface(
                                color = CoralPlayhead.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CoralPlayhead),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Export Failed", style = MaterialTheme.typography.titleMedium, color = CoralPlayhead)
                                    Text(exportState.message, style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
                                }
                            }
                        }

                        ExportUiState.Idle -> {
                            Text("Output Format", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportFormat.entries.forEach { fmt ->
                                    val selected = fmt == format
                                    Surface(
                                        color = if (selected) ElectricCyanDim else StudioPanel,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) ElectricCyan else StudioBorderSubtle),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { format = fmt }
                                            .testTag("export_format_${fmt.name.lowercase()}")
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(fmt.displayName, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                                            Text(fmt.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                                        }
                                    }
                                }
                            }

                            Text("Resolution", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportResolution.entries.forEach { res ->
                                    FilterChip(
                                        selected = resolution == res,
                                        onClick = { resolution = res },
                                        label = { Text(res.label) },
                                        modifier = Modifier.testTag("export_res_${res.name.lowercase()}")
                                    )
                                }
                            }

                            Text("Video Quality & Clarity", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportQuality.entries.forEach { q ->
                                    FilterChip(
                                        selected = quality == q,
                                        onClick = { quality = q },
                                        label = { Text(q.label) },
                                        modifier = Modifier.testTag("export_quality_${q.name.lowercase()}")
                                    )
                                }
                            }

                            if (format != ExportFormat.GIF) {
                                Text("Detail Sharpness (Edge-Preserving)", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExportSharpness.entries.forEach { sh ->
                                        FilterChip(
                                            selected = sharpness == sh,
                                            onClick = { sharpness = sh },
                                            label = { Text(sh.label) },
                                            modifier = Modifier.testTag("export_sharpness_${sh.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            if (format == ExportFormat.MP4) {
                                Text("Video Codec", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExportVideoCodec.entries.forEach { vc ->
                                        FilterChip(
                                            selected = codec == vc,
                                            onClick = { codec = vc },
                                            label = { Text(vc.label) },
                                            modifier = Modifier.testTag("export_codec_${vc.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = StudioPanel,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, StudioBorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val ssaaTag = if (renderPlan.usesSupersampling) {
                                        String.format(
                                            Locale.US,
                                            "%.2fx SSAA (%d×%d → %d×%d)",
                                            renderPlan.supersampleFactor,
                                            renderPlan.renderWidth,
                                            renderPlan.renderHeight,
                                            renderPlan.outWidth,
                                            renderPlan.outHeight
                                        )
                                    } else {
                                        "Native ${renderPlan.outWidth}×${renderPlan.outHeight} 32-bit"
                                    }
                                    val detailLine = if (format == ExportFormat.MP4) {
                                        val codecTag = if (renderPlan.preferHevc) "H.265 4K HEVC" else "H.264 High"
                                        String.format(
                                            Locale.US,
                                            "%d×%d • %d FPS • %.1f Mbps %s",
                                            renderPlan.outWidth,
                                            renderPlan.outHeight,
                                            fps,
                                            renderPlan.bitrateBps / 1_000_000f,
                                            codecTag
                                        )
                                    } else {
                                        "${renderPlan.outWidth}×${renderPlan.outHeight} • $fps FPS • 32-bit Full Clarity"
                                    }
                                    Text(detailLine, style = MaterialTheme.typography.labelLarge, color = ElectricCyan, fontWeight = FontWeight.SemiBold)
                                    if (format != ExportFormat.GIF) {
                                        Text(
                                            "$ssaaTag • ${sharpness.label}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = EmeraldLayer
                                        )
                                    }
                                    Text(quality.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                                }
                            }

                            Text("Frame Rate", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(12, 24, 30, 60).forEach { r ->
                                    FilterChip(
                                        selected = fps == r,
                                        onClick = { fps = r },
                                        label = { Text("$r FPS") },
                                        modifier = Modifier.testTag("export_fps_$r")
                                    )
                                }
                            }

                            val maxExportFrames = project.activeScene.durationFrames.coerceAtLeast(24).toFloat()
                            StudioProSlider(
                                label = "Export Frames",
                                value = durationFrames.toFloat(),
                                valueRange = 12f..maxExportFrames,
                                valueText = "$durationFrames / ${project.activeScene.durationFrames}",
                                defaultValue = maxExportFrames,
                                onValueChange = { durationFrames = it.toInt() },
                                compact = false,
                                testTag = "export_frames_slider"
                            )
                        }
                    }
                }
            }

            // Sticky Full-Width Bottom Action Bar (zero overlap in Portrait & Landscape!)
            HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioPanel)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (exportState) {
                    is ExportUiState.Exporting -> {
                        OutlinedButton(
                            onClick = onCancelExport,
                            border = BorderStroke(1.dp, CoralPlayhead),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("cancel_export_btn")
                        ) {
                            Text("Cancel Export", color = CoralPlayhead, fontWeight = FontWeight.Bold)
                        }
                    }

                    is ExportUiState.Success -> {
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLayer, contentColor = StudioObsidian),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("export_done_btn")
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold)
                        }
                    }

                    ExportUiState.Idle, is ExportUiState.Error -> {
                        OutlinedButton(
                            onClick = onDismiss,
                            border = BorderStroke(1.dp, StudioBorderSubtle),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("export_close_btn")
                        ) {
                            Text("Close", color = StudioTextSecondary, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onStartExport(format, resolution, fps, durationFrames, quality, sharpness, codec) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("start_export_btn")
                        ) {
                            Icon(Icons.Rounded.MovieCreation, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (resolution == ExportResolution.UHD_4K) "Render 4K Pro Export" else "Render Pro Export",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        title = { Text("Offline Studio Quick Guide", color = StudioTextPrimary) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GuideStep("1. Pick a Character", "Tap Character in the bottom bar to browse all categories, pin favorites, or build/import custom offline characters.")
                GuideStep("2. Choose an Animation", "Select Front, 3/4 Front, 3/4 Back, Back, or Side orientation and pick a live motion preset (Walk, Run, Talk, Wave, Jump, Dance).")
                GuideStep("3. Animate with Keyframes", "Scrub the timeline frame ruler, drag your character across the canvas to auto-keyframe motion, or tap + Key to lock poses with Linear, Hold, or Ease In-Out interpolation.")
                GuideStep("4. Onion Skin & Layers", "Toggle the Layers icon in the top bar for translucent ghost frames. Hide, lock, rename, or reorder layers in the timeline.")
                GuideStep("5. Export 100% Offline", "Tap Export to render MP4 (H.264), Animated GIF, or lossless PNG frame sequences directly to device storage—no internet required.")
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian)
            ) {
                Text("Got It", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun GuideStep(title: String, body: String) {
    Surface(
        color = StudioCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
            Text(body, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
        }
    }
}
