package com.example.ui.screens.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.PropSocketAssetCache
import com.example.model.*
import com.example.ui.components.StudioProSlider
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Non-blocking Docked Multi-Socket Bone Prop Panel.
 *
 * Docks below/beside the live Preview Canvas so users can attach props across all 6 character
 * bone sockets (Right Hand, Left Hand, Head, Face, Back, Waist), upload PNG/SVG props,
 * adjust local scale/offset/rotation/Z-order/sway, and set attach/detach frame windows
 * while watching the character animate in real time.
 */
@Composable
fun BoneSocketPropDock(
    clip: TimelineClip,
    characterName: String,
    currentFrame: Int,
    fps: Int,
    isPlaying: Boolean,
    onTogglePlayback: () -> Unit,
    onUpdateClip: ((TimelineClip) -> TimelineClip) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedSocketName by rememberSaveable(clip.id) { mutableStateOf(PropAttachmentPoint.RIGHT_HAND.name) }
    val selectedSocket = remember(selectedSocketName) {
        PropAttachmentPoint.entries.firstOrNull { it.name == selectedSocketName } ?: PropAttachmentPoint.RIGHT_HAND
    }
    var uploadStatusMsg by remember { mutableStateOf<String?>(null) }

    val editableProps = remember(clip) { PropSocketAssetCache.resolveEditableProps(clip) }
    val activeCount = remember(editableProps) { editableProps.count { it.isActiveProp } }
    val currentAtt = remember(editableProps, selectedSocket) {
        editableProps.firstOrNull { it.socket == selectedSocket }
    }
    val currentLocalFrame = (currentFrame - clip.startFrame).coerceIn(0, (clip.durationFrames - 1).coerceAtLeast(0))

    fun applySocketUpdate(updated: BoneSocketAttachment?) {
        onUpdateClip { c -> PropSocketAssetCache.updateSocketOnClip(c, selectedSocket, updated) }
    }

    // Zero-permission Android Photo Picker for transparent PNG props
    val pngPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    PropSocketAssetCache.importPropPngFromUri(context, uri)
                }
                res.onSuccess { (path, label) ->
                    val base = currentAtt ?: BoneSocketAttachment(
                        id = "sock_${selectedSocket.name.lowercase()}",
                        socket = selectedSocket
                    )
                    applySocketUpdate(
                        base.copy(
                            propType = CharacterPropType.CUSTOM_PNG,
                            customImagePath = path,
                            inlineSvgXml = null,
                            label = label,
                            visible = true
                        )
                    )
                    uploadStatusMsg = "PNG \"$label\" attached to ${selectedSocket.displayName}"
                }.onFailure { err ->
                    uploadStatusMsg = err.message ?: "Could not import PNG prop."
                }
            }
        }
    }

    // Zero-permission SAF OpenDocument picker for crisp SVG vector props
    val svgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    PropSocketAssetCache.importPropSvgFromUri(context, uri)
                }
                res.onSuccess { (svgXml, label) ->
                    val base = currentAtt ?: BoneSocketAttachment(
                        id = "sock_${selectedSocket.name.lowercase()}",
                        socket = selectedSocket
                    )
                    applySocketUpdate(
                        base.copy(
                            propType = CharacterPropType.CUSTOM_SVG,
                            customImagePath = null,
                            inlineSvgXml = svgXml,
                            label = label,
                            visible = true
                        )
                    )
                    uploadStatusMsg = "SVG \"$label\" attached to ${selectedSocket.displayName}"
                }.onFailure { err ->
                    uploadStatusMsg = err.message ?: "Could not import SVG prop."
                }
            }
        }
    }

    val builtInProps = remember {
        CharacterPropType.entries.filter {
            it != CharacterPropType.NONE &&
                it != CharacterPropType.CUSTOM_PNG &&
                it != CharacterPropType.CUSTOM_SVG
        }
    }

    Surface(
        color = StudioPanel,
        shape = RectangleShape,
        modifier = modifier
            .fillMaxWidth()
            .testTag("bone_socket_prop_dock")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalDivider(color = StudioBorder, thickness = 1.dp)

            // Header Bar: Title + Live Play/Pause + Done
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioCharcoal)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmberKeyframe.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Category,
                        contentDescription = "Bone Sockets",
                        tint = AmberKeyframe,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bone Sockets • $characterName",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$activeCount/6 attached • Live preview",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeCount > 0) EmeraldLayer else StudioTextMuted,
                        maxLines = 1
                    )
                }

                // Live Play / Pause Preview Button
                Surface(
                    onClick = onTogglePlayback,
                    shape = RoundedCornerShape(10.dp),
                    color = if (isPlaying) AmberKeyframe.copy(alpha = 0.18f) else EmeraldLayer.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, if (isPlaying) AmberKeyframe else EmeraldLayer),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("socket_dock_play_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                            tint = if (isPlaying) AmberKeyframe else EmeraldLayer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isPlaying) "Pause" else "Play",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPlaying) AmberKeyframe else EmeraldLayer
                        )
                    }
                }

                Button(
                    onClick = onDone,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = StudioObsidian
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("socket_dock_done_btn")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)

            // Scrollable Socket & Fine-Tune Body
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. 6 Bone Socket Selector Cards
                Text(
                    text = "1. SELECT BONE SOCKET",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PropAttachmentPoint.entries) { socket ->
                        val att = editableProps.firstOrNull { it.socket == socket && it.isActiveProp }
                        val isSelected = selectedSocket == socket
                        val hasProp = att != null
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isSelected -> ElectricCyan.copy(alpha = 0.18f)
                                hasProp -> EmeraldLayer.copy(alpha = 0.10f)
                                else -> StudioObsidian
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = when {
                                    isSelected -> ElectricCyan
                                    hasProp -> EmeraldLayer.copy(alpha = 0.65f)
                                    else -> StudioBorder
                                }
                            ),
                            modifier = Modifier
                                .widthIn(min = 82.dp)
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedSocketName = socket.name }
                                .testTag("socket_card_${socket.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = socketIcon(socket),
                                        contentDescription = socket.displayName,
                                        tint = if (isSelected) ElectricCyan else if (hasProp) EmeraldLayer else StudioTextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = socket.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = StudioTextPrimary,
                                        maxLines = 1
                                    )
                                    if (hasProp) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(EmeraldLayer)
                                        )
                                    }
                                }
                                Text(
                                    text = att?.let { a ->
                                        a.label.takeIf { it.isNotBlank() } ?: a.propType.displayName
                                    } ?: "Empty",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasProp) EmeraldLayer else StudioTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 2. Choose Prop or Upload PNG / SVG
                Text(
                    text = "2. PROP FOR ${selectedSocket.displayName.uppercase(Locale.US)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = currentAtt == null || currentAtt.propType == CharacterPropType.NONE,
                            onClick = { applySocketUpdate(null) },
                            label = { Text("Empty") },
                            modifier = Modifier.testTag("socket_prop_none")
                        )
                    }
                    items(builtInProps) { prop ->
                        FilterChip(
                            selected = currentAtt?.propType == prop,
                            onClick = {
                                val base = currentAtt ?: BoneSocketAttachment(
                                    id = "sock_${selectedSocket.name.lowercase()}",
                                    socket = selectedSocket
                                )
                                applySocketUpdate(
                                    base.copy(
                                        propType = prop,
                                        customImagePath = null,
                                        inlineSvgXml = null,
                                        label = "",
                                        visible = true
                                    )
                                )
                            },
                            label = { Text(prop.displayName) },
                            modifier = Modifier.testTag("socket_prop_${prop.name.lowercase()}")
                        )
                    }
                }

                // Zero-permission Custom PNG & SVG Upload Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            pngPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        border = BorderStroke(1.dp, ElectricCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("socket_upload_png_btn")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Upload PNG", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    }
                    OutlinedButton(
                        onClick = {
                            svgPicker.launch(arrayOf("image/svg+xml", "text/xml", "application/xml", "*/*"))
                        },
                        border = BorderStroke(1.dp, VioletLayer),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("socket_upload_svg_btn")
                    ) {
                        Icon(Icons.Rounded.Draw, null, tint = VioletLayer, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Upload SVG", style = MaterialTheme.typography.labelMedium, color = VioletLayer)
                    }
                }

                uploadStatusMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }

                // 3. Per-Socket Fine Controls (Transform, Z-Order, Sway, Attach/Detach Window)
                if (currentAtt != null && currentAtt.propType != CharacterPropType.NONE) {
                    HorizontalDivider(color = StudioBorderSubtle)

                    // Z-Order + Quick Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "3. LAYER & POSITION",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = StudioTextSecondary
                        )
                        TextButton(
                            onClick = {
                                applySocketUpdate(
                                    currentAtt.copy(
                                        scale = 1.0f,
                                        offsetX = 0f,
                                        offsetY = 0f,
                                        rotationDeg = 0f,
                                        flipHorizontal = false
                                    )
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("socket_reset_transform_btn")
                        ) {
                            Text("Reset Pos", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PropSocketZOrder.entries) { z ->
                            FilterChip(
                                selected = currentAtt.zOrder == z,
                                onClick = { applySocketUpdate(currentAtt.copy(zOrder = z)) },
                                label = { Text(z.displayName) },
                                modifier = Modifier.testTag("socket_z_${z.name.lowercase()}")
                            )
                        }
                        item {
                            FilterChip(
                                selected = currentAtt.flipHorizontal,
                                onClick = { applySocketUpdate(currentAtt.copy(flipHorizontal = !currentAtt.flipHorizontal)) },
                                label = { Text("Flip H") },
                                modifier = Modifier.testTag("socket_flip_h_btn")
                            )
                        }
                        item {
                            FilterChip(
                                selected = !currentAtt.visible,
                                onClick = { applySocketUpdate(currentAtt.copy(visible = !currentAtt.visible)) },
                                label = { Text(if (currentAtt.visible) "Visible" else "Hidden") },
                                modifier = Modifier.testTag("socket_visible_btn")
                            )
                        }
                        item {
                            FilterChip(
                                selected = false,
                                onClick = { applySocketUpdate(null) },
                                label = { Text("Remove", color = CoralPlayhead) },
                                modifier = Modifier.testTag("socket_clear_btn")
                            )
                        }
                    }

                    // Scale, Offset X, Offset Y, Rotation Sliders
                    SocketCompactSlider(
                        label = "Size Scale",
                        value = currentAtt.scale,
                        valueRange = 0.30f..2.50f,
                        valueText = String.format(Locale.US, "%.2fx", currentAtt.scale),
                        tag = "socket_scale_slider",
                        onValueChange = { v -> applySocketUpdate(currentAtt.copy(scale = v)) }
                    )
                    SocketCompactSlider(
                        label = "Offset X",
                        value = currentAtt.offsetX,
                        valueRange = -45f..45f,
                        valueText = "${currentAtt.offsetX.roundToInt()}",
                        tag = "socket_offset_x_slider",
                        onValueChange = { v -> applySocketUpdate(currentAtt.copy(offsetX = v)) }
                    )
                    SocketCompactSlider(
                        label = "Offset Y",
                        value = currentAtt.offsetY,
                        valueRange = -45f..45f,
                        valueText = "${currentAtt.offsetY.roundToInt()}",
                        tag = "socket_offset_y_slider",
                        onValueChange = { v -> applySocketUpdate(currentAtt.copy(offsetY = v)) }
                    )
                    SocketCompactSlider(
                        label = "Rotation",
                        value = currentAtt.rotationDeg,
                        valueRange = -180f..180f,
                        valueText = "${currentAtt.rotationDeg.roundToInt()}°",
                        tag = "socket_rotation_slider",
                        onValueChange = { v -> applySocketUpdate(currentAtt.copy(rotationDeg = v)) }
                    )

                    // Sway Physics Toggle + Strength
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Spring Sway Physics",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextPrimary
                        )
                        Switch(
                            checked = currentAtt.swayEnabled,
                            onCheckedChange = { enabled -> applySocketUpdate(currentAtt.copy(swayEnabled = enabled)) },
                            modifier = Modifier.testTag("socket_sway_switch")
                        )
                    }
                    if (currentAtt.swayEnabled) {
                        SocketCompactSlider(
                            label = "Sway Strength",
                            value = currentAtt.swayStrength,
                            valueRange = 0f..2.0f,
                            valueText = "${(currentAtt.swayStrength * 100f).roundToInt()}%",
                            tag = "socket_sway_slider",
                            onValueChange = { v -> applySocketUpdate(currentAtt.copy(swayStrength = v)) }
                        )
                    }

                    HorizontalDivider(color = StudioBorderSubtle)

                    // 4. Attach / Detach Timeline Window
                    val isFullClip = currentAtt.startLocalFrame <= 0 && currentAtt.endLocalFrame < 0
                    val isActiveNow = currentAtt.isActiveAtLocalFrame(currentLocalFrame)
                    val safeFps = fps.coerceAtLeast(1).toFloat()
                    val windowLabel = if (isFullClip) {
                        "Full Clip"
                    } else {
                        val sSec = currentAtt.startLocalFrame / safeFps
                        val eStr = if (currentAtt.endLocalFrame < 0) "End" else String.format(Locale.US, "%.1fs", currentAtt.endLocalFrame / safeFps)
                        String.format(Locale.US, "%.1fs → %s", sSec, eStr)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "4. ATTACH / DETACH WINDOW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioTextSecondary
                            )
                            Text(
                                text = "$windowLabel • Now: f$currentLocalFrame (${if (isActiveNow) "Attached" else "Detached"})",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActiveNow) EmeraldLayer else AmberKeyframe
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val newEnd = if (currentAtt.endLocalFrame in 0 until currentLocalFrame) -1 else currentAtt.endLocalFrame
                                applySocketUpdate(currentAtt.copy(startLocalFrame = currentLocalFrame, endLocalFrame = newEnd))
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("socket_window_set_start")
                        ) {
                            Text("Attach Here", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val newStart = currentAtt.startLocalFrame.coerceAtMost(currentLocalFrame)
                                applySocketUpdate(currentAtt.copy(startLocalFrame = newStart, endLocalFrame = currentLocalFrame))
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("socket_window_set_end")
                        ) {
                            Text("Detach Here", style = MaterialTheme.typography.labelSmall, color = AmberKeyframe, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                applySocketUpdate(currentAtt.copy(startLocalFrame = 0, endLocalFrame = -1))
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, if (isFullClip) ElectricCyan else StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("socket_window_full")
                        ) {
                            Text("Full Clip", style = MaterialTheme.typography.labelSmall, color = if (isFullClip) ElectricCyan else StudioTextSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SocketCompactSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    tag: String,
    onValueChange: (Float) -> Unit
) {
    StudioProSlider(
        label = label,
        value = value,
        valueRange = valueRange,
        valueText = valueText,
        onValueChange = onValueChange,
        accentColor = ElectricCyan,
        compact = true,
        testTag = tag
    )
}

private fun socketIcon(socket: PropAttachmentPoint): ImageVector = when (socket) {
    PropAttachmentPoint.RIGHT_HAND -> Icons.Rounded.FrontHand
    PropAttachmentPoint.LEFT_HAND -> Icons.Rounded.BackHand
    PropAttachmentPoint.HEAD -> Icons.Rounded.Face
    PropAttachmentPoint.FACE -> Icons.Rounded.Visibility
    PropAttachmentPoint.BACK -> Icons.Rounded.Backpack
    PropAttachmentPoint.WAIST -> Icons.Rounded.AccessibilityNew
}
