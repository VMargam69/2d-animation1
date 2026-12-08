package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.LocalWorkspaceSettings
import com.example.ui.theme.*

@Immutable
data class InlineDockContext(
    val isPlaying: Boolean,
    val onTogglePlayback: () -> Unit,
    val isPortrait: Boolean,
    val isCompactHeight: Boolean,
    val onToggleCompactHeight: () -> Unit
)

val LocalInlineDockContext = staticCompositionLocalOf<InlineDockContext?> { null }

/**
 * Automatically renders inside [LiveInspectorDockShell] (zero canvas overlap!) whenever
 * hosted inside EditorScreen's Adaptive Split Dock via [LocalInlineDockContext],
 * or falls back cleanly to a centered Dialog if opened standalone.
 */
@Composable
fun AdaptiveInspectorDialogOrDock(
    title: String,
    subtitle: String? = null,
    accentColor: Color = ElectricCyan,
    onDismiss: () -> Unit,
    headerExtra: (@Composable RowScope.() -> Unit)? = null,
    testTag: String = "live_inspector_dock",
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val dockCtx = LocalInlineDockContext.current
    if (dockCtx != null) {
        LiveInspectorDockShell(
            title = title,
            subtitle = subtitle,
            accentColor = accentColor,
            isPlaying = dockCtx.isPlaying,
            onTogglePlayback = dockCtx.onTogglePlayback,
            isPortrait = dockCtx.isPortrait,
            isCompactHeight = dockCtx.isCompactHeight,
            onToggleCompactHeight = dockCtx.onToggleCompactHeight,
            headerExtra = headerExtra,
            onDone = onDismiss,
            testTag = testTag,
            modifier = Modifier.fillMaxSize()
        ) {
            if (scrollable) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
            } else {
                content()
            }
        }
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = StudioPanel,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, StudioBorder),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 500.dp)
                    .heightIn(max = 620.dp)
                    .testTag(testTag)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioCharcoal)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        headerExtra?.invoke(this)
                        TextButton(onClick = onDismiss) {
                            Text("Done", color = accentColor, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider(color = StudioBorderSubtle)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(14.dp)
                            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )
                }
            }
        }
    }
}

/**
 * Shared Zero-Viewport-Blocking Live Dock Shell used by all 13+ 2D live inspectors.
 * Renders cleanly inside the Portrait bottom split OR the Landscape right split so
 * every slider adjustment updates the 2D Stage Preview live without any pop-up overlap.
 */
@Composable
fun LiveInspectorDockShell(
    title: String,
    subtitle: String? = null,
    accentColor: Color = ElectricCyan,
    isPlaying: Boolean = false,
    onTogglePlayback: (() -> Unit)? = null,
    isPortrait: Boolean = true,
    isCompactHeight: Boolean = false,
    onToggleCompactHeight: (() -> Unit)? = null,
    headerExtra: (@Composable RowScope.() -> Unit)? = null,
    onDone: () -> Unit,
    testTag: String = "live_inspector_dock",
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val wsSettings = LocalWorkspaceSettings.current
    val panelAlpha = wsSettings.panelStyle.panelAlpha

    Column(
        modifier = modifier
            .background(StudioPanel.copy(alpha = panelAlpha))
            .testTag(testTag)
    ) {
        // Slim 38dp Live Inspector Header Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(StudioCharcoal.copy(alpha = panelAlpha))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 9.5.sp,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (headerExtra != null) {
                headerExtra()
            }

            // Live Play/Pause right on dock header so animator can watch motion while tuning sliders
            if (onTogglePlayback != null) {
                Surface(
                    color = if (isPlaying) CoralPlayhead.copy(alpha = 0.2f) else EmeraldLayer.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isPlaying) CoralPlayhead.copy(alpha = 0.6f) else EmeraldLayer.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTogglePlayback)
                        .testTag("${testTag}_play_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                            tint = if (isPlaying) CoralPlayhead else EmeraldLayer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Portrait Compact 36% <-> Half 48% Dock Height Toggle
            if (isPortrait && onToggleCompactHeight != null) {
                Surface(
                    color = StudioCard,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleCompactHeight)
                        .testTag("${testTag}_height_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (isCompactHeight) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (isCompactHeight) "Expand dock to half" else "Compact dock",
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isCompactHeight) "36%" else "48%",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = StudioTextSecondary
                        )
                    }
                }
            }

            // Done / Return to Timeline button
            Surface(
                color = accentColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDone)
                    .testTag("${testTag}_done_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Done",
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Done",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
            }
        }

        HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)

        // Inspector body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            content = content
        )
    }
}
