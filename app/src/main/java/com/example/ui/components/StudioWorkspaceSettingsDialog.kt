package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.*
import com.example.ui.theme.*

/**
 * Adaptive Studio Workspace Settings dialog saved automatically in SharedPreferences.
 * Controls Status Bar fullscreen peek, UI Size & Touch Density, Screen Orientation
 * (Auto / Landscape Pro / Portrait), Landscape Tool Rail Style, and Panel Opacity Style.
 */
@Composable
fun StudioWorkspaceSettingsDialog(
    settings: StudioWorkspaceSettings,
    onUpdateSettings: ((StudioWorkspaceSettings) -> StudioWorkspaceSettings) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = StudioCharcoal,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp)
                .testTag("studio_workspace_settings_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPanel)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = ElectricCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Workspace Settings",
                                tint = ElectricCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Studio Workspace Settings",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Adaptive Pro Studio layout • Saved automatically",
                            fontSize = 11.5.sp,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("workspace_settings_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Workspace Settings",
                            tint = StudioTextSecondary
                        )
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)

                // Scrollable Setting Sections
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 1. Notification / Status Bar
                    SettingsSectionHeader(
                        icon = Icons.Rounded.Fullscreen,
                        title = "Notification / Status Bar",
                        subtitle = "Hide top system bar for maximum 2D stage height"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatusBarPreference.entries.forEach { pref ->
                            SettingsOptionCard(
                                title = pref.label,
                                subtitle = pref.subtitle,
                                selected = settings.statusBar == pref,
                                testTag = "ws_statusbar_${pref.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onUpdateSettings { it.copy(statusBar = pref) }
                                }
                            )
                        }
                    }

                    // 2. UI Size & Touch Density
                    SettingsSectionHeader(
                        icon = Icons.Rounded.FormatSize,
                        title = "UI Size & Touch Density",
                        subtitle = "Scale controls to maximize your 2D canvas preview"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UiSizeScale.entries.forEach { scale ->
                            SettingsOptionCard(
                                title = scale.label,
                                subtitle = scale.subtitle,
                                selected = settings.uiSize == scale,
                                testTag = "ws_uisize_${scale.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onUpdateSettings { it.copy(uiSize = scale) }
                                }
                            )
                        }
                    }

                    // 3. Screen Orientation
                    SettingsSectionHeader(
                        icon = Icons.Rounded.ScreenRotation,
                        title = "Screen Orientation",
                        subtitle = "Switch between Studio Pro Landscape or 1-Hand Portrait"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScreenOrientationPreference.entries.forEach { orient ->
                            SettingsOptionCard(
                                title = orient.label,
                                subtitle = orient.subtitle,
                                selected = settings.orientation == orient,
                                testTag = "ws_orientation_${orient.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onUpdateSettings { it.copy(orientation = orient) }
                                }
                            )
                        }
                    }

                    // 4. Landscape Left Tool Rail Style
                    SettingsSectionHeader(
                        icon = Icons.Rounded.ViewSidebar,
                        title = "Left Tool Rail Style",
                        subtitle = "Compact icon-only rail or labeled studio buttons in Landscape"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ToolRailStyle.entries.forEach { rail ->
                            SettingsOptionCard(
                                title = rail.label,
                                subtitle = rail.subtitle,
                                selected = settings.toolRailStyle == rail,
                                testTag = "ws_rail_${rail.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onUpdateSettings { it.copy(toolRailStyle = rail) }
                                }
                            )
                        }
                    }

                    // 5. Panel Style
                    SettingsSectionHeader(
                        icon = Icons.Rounded.Layers,
                        title = "Panel Style",
                        subtitle = "Choose opaque dock panels or 88% layered translucent panels"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PanelSurfaceStyle.entries.forEach { panel ->
                            SettingsOptionCard(
                                title = panel.label,
                                subtitle = panel.subtitle,
                                selected = settings.panelStyle == panel,
                                testTag = "ws_panel_${panel.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onUpdateSettings { it.copy(panelStyle = panel) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ElectricCyan,
            modifier = Modifier.size(19.dp)
        )
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = StudioTextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = StudioTextSecondary
            )
        }
    }
}

@Composable
private fun SettingsOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (selected) ElectricCyan.copy(alpha = 0.14f) else StudioObsidian.copy(alpha = 0.72f)
    val borderColor = if (selected) ElectricCyan else StudioBorder

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) StudioTextPrimary else StudioTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(ElectricCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = StudioObsidian,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = StudioTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
