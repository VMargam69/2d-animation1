package com.example.ui.screens.maker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.*
import com.example.model.AtlasPartSlot
import com.example.model.AtlasSchemaEngine
import com.example.model.AtlasSchemaType
import com.example.ui.theme.*

/**
 * 8-Category Collapsible Slot Audit grouping matching FrameCraft Studio's 36-slot specification.
 */
enum class AuditSlotGroup(
    val title: String,
    val slots: List<AtlasPartSlot>
) {
    HEAD_NECK("Head & Neck", listOf(AtlasPartSlot.HEAD, AtlasPartSlot.NECK)),
    HAIR_EAR("Hair & Ear", listOf(AtlasPartSlot.HAIR_FRONT, AtlasPartSlot.HAIR_BACK, AtlasPartSlot.EAR)),
    TORSO_ACC("Torso & Acc", listOf(AtlasPartSlot.CHEST_BODY, AtlasPartSlot.ACCESSORY, AtlasPartSlot.ACCESSORY_BODY)),
    EYES("Eyes", listOf(AtlasPartSlot.EYE_WHITE, AtlasPartSlot.EYEBALL, AtlasPartSlot.EYELID)),
    BROWS("Brows", listOf(AtlasPartSlot.BROW_IDLE, AtlasPartSlot.BROW_HAPPY, AtlasPartSlot.BROW_ANGRY, AtlasPartSlot.BROW_SCARED)),
    LIPS("Lips", listOf(AtlasPartSlot.LIP_IDLE, AtlasPartSlot.LIP_HAPPY, AtlasPartSlot.LIP_ANGRY, AtlasPartSlot.LIP_SCARED, AtlasPartSlot.LIP_SHOCKED)),
    ARMS_HANDS(
        "Arms & Hands",
        listOf(
            AtlasPartSlot.R_UPPER_ARM, AtlasPartSlot.L_UPPER_ARM,
            AtlasPartSlot.R_LOWER_ARM, AtlasPartSlot.L_LOWER_ARM,
            AtlasPartSlot.HAND_OPEN, AtlasPartSlot.L_HAND_OPEN,
            AtlasPartSlot.HAND_FIST, AtlasPartSlot.HAND_POINT,
            AtlasPartSlot.PROP_HAND_L, AtlasPartSlot.PROP_HAND_R
        )
    ),
    LEGS_FEET(
        "Legs & Feet",
        listOf(
            AtlasPartSlot.R_UPPER_LEG, AtlasPartSlot.L_UPPER_LEG,
            AtlasPartSlot.R_LOWER_LEG, AtlasPartSlot.L_LOWER_LEG,
            AtlasPartSlot.R_FOOT, AtlasPartSlot.L_FOOT
        )
    )
}

private val OUTFIT_SWATCHES = listOf(
    "#06B6D4", "#1E40AF", "#E65100", "#B91C1C", "#15803D", "#6D28D9",
    "#F59E0B", "#E11D48", "#0F766E", "#334155", "#F8FAFC", "#18181B"
)

/**
 * Non-blocking inline dock for Skin Tone & Master Outfit Recolor.
 * Sits cleanly below (portrait) or beside (tablet) the Live Preview so every swatch tap
 * updates the visible character in real time without hiding the preview behind a modal dialog.
 */
@Composable
fun CharacterRecolorInlineDock(
    activeRecolorState: ActiveRecolorState,
    recolorAllAngles: Boolean,
    hasBackup: Boolean,
    isBusy: Boolean,
    onToggleRecolorAllAngles: (Boolean) -> Unit,
    onApplySkinHex: (String) -> Unit,
    onApplyOutfitHex: (OutfitGarmentZone, String) -> Unit,
    onClearOutfitZone: (OutfitGarmentZone) -> Unit,
    onResetAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioCharcoal,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, OrangeLayer.copy(alpha = 0.55f)),
        modifier = modifier.testTag("character_recolor_inline_dock")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Compact Header Row: Title + All 5 Angles toggle + Reset + Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = OrangeLayer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Skin & Outfit Recolor",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        onClick = { onToggleRecolorAllAngles(!recolorAllAngles) },
                        color = if (recolorAllAngles) EmeraldLayer.copy(alpha = 0.20f) else StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (recolorAllAngles) EmeraldLayer else StudioBorderSubtle),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("recolor_all_angles_toggle")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Sync recolor across all 5 angles",
                                tint = if (recolorAllAngles) EmeraldLayer else StudioTextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (recolorAllAngles) "5 Angles" else "1 Angle",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (recolorAllAngles) EmeraldLayer else StudioTextSecondary,
                                fontWeight = if (recolorAllAngles) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        onClick = { if (hasBackup && !isBusy) onResetAll() },
                        color = if (hasBackup) CoralPlayhead.copy(alpha = 0.14f) else StudioPanel,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (hasBackup) CoralPlayhead.copy(alpha = 0.65f) else StudioBorderSubtle),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("recolor_reset_all_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 7.dp)
                        ) {
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasBackup) CoralPlayhead else StudioTextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        onClick = onClose,
                        color = EmeraldLayer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(27.dp)
                            .testTag("recolor_done_btn")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 9.dp)
                        ) {
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioObsidian,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    color = ElectricCyan,
                    trackColor = StudioPanel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            CharacterRecolorControlsBody(
                activeRecolorState = activeRecolorState,
                isBusy = isBusy,
                onApplySkinHex = onApplySkinHex,
                onApplyOutfitHex = onApplyOutfitHex,
                onClearOutfitZone = onClearOutfitZone,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

/**
 * Character Skin Tone (Hue-Cone + Proportional Power-Curve) & Master Outfit Recolor Dialog
 * preserved as a compatible wrapper; CharacterMakerScreen uses [CharacterRecolorInlineDock].
 */
@Composable
fun CharacterRecolorDialog(
    hasBackup: Boolean,
    isBusy: Boolean,
    onApplySkinHex: (String) -> Unit,
    onApplyOutfitHex: (OutfitGarmentZone, String) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = StudioCharcoal,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 520.dp)
                .heightIn(max = 620.dp)
                .testTag("character_recolor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Skin & Outfit Recolor", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, "Close recolor dialog", tint = StudioTextSecondary)
                    }
                }

                CharacterRecolorControlsBody(
                    activeRecolorState = ActiveRecolorState(),
                    isBusy = isBusy,
                    onApplySkinHex = onApplySkinHex,
                    onApplyOutfitHex = onApplyOutfitHex,
                    onClearOutfitZone = {},
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onResetAll,
                        enabled = hasBackup && !isBusy,
                        border = BorderStroke(1.dp, CoralPlayhead),
                        modifier = Modifier.testTag("recolor_reset_all_btn")
                    ) {
                        Text("Reset All", color = CoralPlayhead, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldLayer, contentColor = StudioObsidian),
                        modifier = Modifier.testTag("recolor_done_btn")
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CharacterRecolorControlsBody(
    activeRecolorState: ActiveRecolorState,
    isBusy: Boolean,
    onApplySkinHex: (String) -> Unit,
    onApplyOutfitHex: (OutfitGarmentZone, String) -> Unit,
    onClearOutfitZone: (OutfitGarmentZone) -> Unit,
    modifier: Modifier = Modifier
) {
    var customSkinHex by remember(activeRecolorState.skinHex) {
        mutableStateOf(activeRecolorState.skinHex ?: "#E8B48A")
    }
    var activeZone by remember { mutableStateOf(OutfitGarmentZone.SHIRT) }
    var customOutfitHex by remember(activeZone, activeRecolorState.outfitHexByZone[activeZone]) {
        mutableStateOf(activeRecolorState.outfitHexByZone[activeZone] ?: "#06B6D4")
    }
    var showCustomHexInputs by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Section 1: Skin Tone Presets (compact single-row cards)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Skin Tone (protects ink, eyes & outfit)",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            Surface(
                onClick = { showCustomHexInputs = !showCustomHexInputs },
                color = if (showCustomHexInputs) ElectricCyanDim else StudioPanel,
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(1.dp, if (showCustomHexInputs) ElectricCyan else StudioBorderSubtle),
                modifier = Modifier.height(22.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 7.dp)
                ) {
                    Text(
                        text = if (showCustomHexInputs) "Hide Hex" else "#Hex",
                        fontSize = 10.sp,
                        color = if (showCustomHexInputs) ElectricCyan else StudioTextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkinTonePreset.entries.forEach { preset ->
                val swatchColor = Color(ProceduralRigRenderer.parseColorSafe(preset.hex, 0xFFE8B48A.toInt()))
                val isSelected = activeRecolorState.skinHex.equals(preset.hex, ignoreCase = true)
                Surface(
                    onClick = {
                        customSkinHex = preset.hex
                        onApplySkinHex(preset.hex)
                    },
                    enabled = !isBusy,
                    color = if (isSelected) ElectricCyanDim else StudioPanel,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ElectricCyan else StudioBorderSubtle),
                    modifier = Modifier
                        .width(58.dp)
                        .testTag("recolor_skin_${preset.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 5.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                        )
                        Text(
                            text = preset.label,
                            fontSize = 10.sp,
                            color = if (isSelected) ElectricCyan else StudioTextPrimary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (showCustomHexInputs) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val previewSkin = Color(ProceduralRigRenderer.parseColorSafe(customSkinHex, 0xFFE8B48A.toInt()))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(previewSkin)
                        .border(1.dp, StudioBorder, RoundedCornerShape(7.dp))
                )
                OutlinedTextField(
                    value = customSkinHex,
                    onValueChange = { customSkinHex = it.take(7) },
                    label = { Text("Skin Hex", style = MaterialTheme.typography.labelSmall) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("recolor_custom_skin_input")
                )
                Button(
                    onClick = { onApplySkinHex(customSkinHex) },
                    enabled = !isBusy && CharacterRecolorCore.parseHexRgb(customSkinHex) != null,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("recolor_apply_custom_skin_btn")
                ) {
                    Text("Apply", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        HorizontalDivider(color = StudioBorderSubtle)

        // Section 2: Outfit, Hair & Gear Zones + 12 Swatches
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Outfit, Hair & Gear (preserves trim & shading)",
                style = MaterialTheme.typography.labelSmall,
                color = AmberKeyframe,
                fontWeight = FontWeight.Bold
            )
            if (activeRecolorState.outfitHexByZone.containsKey(activeZone)) {
                Surface(
                    onClick = { if (!isBusy) onClearOutfitZone(activeZone) },
                    color = CoralPlayhead.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, CoralPlayhead.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .height(22.dp)
                        .testTag("recolor_clear_zone_btn")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 7.dp)
                    ) {
                        Text(
                            text = "Clear ${activeZone.label.substringBefore("/")}",
                            fontSize = 10.sp,
                            color = CoralPlayhead,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutfitGarmentZone.entries.forEach { zone ->
                val selected = zone == activeZone
                val activeZoneHex = activeRecolorState.outfitHexByZone[zone]
                Surface(
                    onClick = { activeZone = zone },
                    color = if (selected) AmberKeyframe.copy(alpha = 0.22f) else StudioPanel,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (selected) AmberKeyframe else StudioBorderSubtle),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("recolor_zone_${zone.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        if (activeZoneHex != null) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(ProceduralRigRenderer.parseColorSafe(activeZoneHex, 0xFF06B6D4.toInt())))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                            )
                        }
                        Text(
                            text = zone.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) AmberKeyframe else StudioTextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            val activeZoneHex = activeRecolorState.outfitHexByZone[activeZone]
            OUTFIT_SWATCHES.forEachIndexed { idx, hex ->
                val swatchColor = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFF1E40AF.toInt()))
                val isSelected = activeZoneHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) ElectricCyan else StudioBorder,
                            shape = CircleShape
                        )
                        .clickable(enabled = !isBusy) {
                            customOutfitHex = hex
                            onApplyOutfitHex(activeZone, hex)
                        }
                        .testTag("recolor_outfit_swatch_$idx")
                )
            }
        }

        if (showCustomHexInputs) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val previewOutfit = Color(ProceduralRigRenderer.parseColorSafe(customOutfitHex, 0xFF1E40AF.toInt()))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(previewOutfit)
                        .border(1.dp, StudioBorder, RoundedCornerShape(7.dp))
                )
                OutlinedTextField(
                    value = customOutfitHex,
                    onValueChange = { customOutfitHex = it.take(7) },
                    label = { Text("${activeZone.label} Hex", style = MaterialTheme.typography.labelSmall) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { onApplyOutfitHex(activeZone, customOutfitHex) },
                    enabled = !isBusy && CharacterRecolorCore.parseHexRgb(customOutfitHex) != null,
                    colors = ButtonDefaults.buttonColors(containerColor = AmberKeyframe, contentColor = StudioObsidian),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("recolor_apply_outfit_btn")
                ) {
                    Text("Dye", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Combined 8-Category Collapsible Slot Audit + AndroidSVG 1.4 Compliance Validator Dialog.
 * - Tapping any slot spotlights & zooms the Atlas canvas directly onto that slot.
 * - Tapping Edit opens Slot Editor Pro 520×520 directly on that slot (including MISSING slots!).
 */
@Composable
fun SlotAuditAndSvgComplianceDialog(
    schema: AtlasSchemaType,
    loadedSlots: Set<AtlasPartSlot>,
    svgComplianceReport: SvgComplianceReport?,
    onSpotlightSlot: (AtlasPartSlot) -> Unit,
    onEditSlotPro: (AtlasPartSlot) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 8-Category Slot Audit, 1 = AndroidSVG 1.4 Check
    val expandedGroups = remember { mutableStateMapOf<AuditSlotGroup, Boolean>().apply { AuditSlotGroup.entries.forEach { put(it, true) } } }
    val schemaSlots = remember(schema) { AtlasSchemaEngine.slotsForSchema(schema).toSet() }
    val totalActive = schemaSlots.size
    val okCount = schemaSlots.count { it in loadedSlots }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = StudioCharcoal,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp)
                .testTag("slot_audit_compliance_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Verified, null, tint = EmeraldLayer, modifier = Modifier.size(20.dp))
                        Column {
                            Text("Slot Audit & AndroidSVG Check", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, fontWeight = FontWeight.Bold)
                            Text("${schema.displayName} • $okCount / $totalActive slots populated", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Close audit dialog", tint = StudioTextSecondary)
                    }
                }

                // 2-Tab switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("8-Group Slot Audit ($okCount/$totalActive)") },
                        modifier = Modifier.testTag("audit_tab_slots")
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = {
                            val badge = svgComplianceReport?.let { "${it.scorePercent}%" } ?: "PNG"
                            Text("AndroidSVG 1.4 ($badge)")
                        },
                        modifier = Modifier.testTag("audit_tab_svg")
                    )
                }

                HorizontalDivider(color = StudioBorderSubtle)

                if (activeTab == 0) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuditSlotGroup.entries.forEach { group ->
                            val groupSlots = group.slots.filter { it in schemaSlots }
                            if (groupSlots.isEmpty()) return@forEach
                            val groupOk = groupSlots.count { it in loadedSlots }
                            val isExpanded = expandedGroups[group] ?: true

                            Surface(
                                color = StudioPanel,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, StudioBorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { expandedGroups[group] = !isExpanded }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = ElectricCyan,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(group.title, style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary, fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            text = "$groupOk/${groupSlots.size} OK",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (groupOk == groupSlots.size) EmeraldLayer else AmberKeyframe,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    if (isExpanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            groupSlots.forEach { slot ->
                                                val isOk = slot in loadedSlots
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(StudioCard)
                                                        .clickable {
                                                            onSpotlightSlot(slot)
                                                            onDismiss()
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                        .testTag("audit_slot_row_${slot.id}"),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Surface(
                                                        color = if (isOk) EmeraldLayer.copy(alpha = 0.2f) else CoralPlayhead.copy(alpha = 0.2f),
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = if (isOk) "OK" else "MISSING",
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = if (isOk) EmeraldLayer else CoralPlayhead,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = slot.label,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = StudioTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = "Focus",
                                                        fontSize = 10.sp,
                                                        color = ElectricCyan,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    IconButton(
                                                        onClick = {
                                                            onDismiss()
                                                            onEditSlotPro(slot)
                                                        },
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .testTag("audit_edit_slot_${slot.id}")
                                                    ) {
                                                        Icon(Icons.Rounded.Brush, "Edit ${slot.label}", tint = Color(0xFFF472B6), modifier = Modifier.size(15.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (svgComplianceReport == null) {
                            Surface(
                                color = StudioPanel,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, StudioBorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("PNG Raster Mode Active", style = MaterialTheme.typography.titleSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                                    Text(
                                        "This character is currently using a transparent PNG atlas. Import or export an SVG atlas to run AndroidSVG 1.4 vector compliance checks.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
                                    )
                                }
                            }
                        } else {
                            Surface(
                                color = if (svgComplianceReport.passed) EmeraldLayer.copy(alpha = 0.14f) else CoralPlayhead.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (svgComplianceReport.passed) EmeraldLayer else CoralPlayhead),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (svgComplianceReport.passed) "ANDROIDSVG 1.4 PASSED" else "COMPLIANCE ISSUES FOUND",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (svgComplianceReport.passed) EmeraldLayer else CoralPlayhead,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = "${svgComplianceReport.detectedSchema.displayName} • viewBox: ${svgComplianceReport.viewBox ?: "none"} • ${svgComplianceReport.slotCount} slots",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioTextSecondary
                                        )
                                    }
                                    Text(
                                        text = "${svgComplianceReport.scorePercent}%",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = if (svgComplianceReport.passed) EmeraldLayer else CoralPlayhead,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            svgComplianceReport.issues.forEach { issue ->
                                val tint = when (issue.severity) {
                                    SvgComplianceSeverity.PASS -> EmeraldLayer
                                    SvgComplianceSeverity.WARNING -> AmberKeyframe
                                    SvgComplianceSeverity.ERROR -> CoralPlayhead
                                }
                                val icon = when (issue.severity) {
                                    SvgComplianceSeverity.PASS -> Icons.Rounded.CheckCircle
                                    SvgComplianceSeverity.WARNING -> Icons.Rounded.Warning
                                    SvgComplianceSeverity.ERROR -> Icons.Rounded.Error
                                }
                                Surface(
                                    color = StudioPanel,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(issue.title, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, fontWeight = FontWeight.Bold)
                                            Text(issue.detail, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
