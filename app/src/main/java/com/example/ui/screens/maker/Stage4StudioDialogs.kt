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
 * Character Skin Tone (Hue-Cone + Proportional Power-Curve) & Master Outfit Recolor Dialog
 * with full SVG `<defs>` gradient support and non-destructive 1-click Reset All.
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
    var customSkinHex by remember { mutableStateOf("#E8B48A") }
    var activeZone by remember { mutableStateOf(OutfitGarmentZone.SHIRT) }
    var customOutfitHex by remember { mutableStateOf("#06B6D4") }
    var lastAppliedNote by remember { mutableStateOf<String?>(null) }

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
                .heightIn(max = 680.dp)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = PinkLayer.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PinkLayer.copy(alpha = 0.45f)),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Palette, null, tint = PinkLayer, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column {
                            Text("Skin & Outfit Recolor", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, fontWeight = FontWeight.Bold)
                            Text("HD SVG Gradients & PNG • Protects outlines & eyes", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Close recolor dialog", tint = StudioTextSecondary)
                    }
                }

                if (isBusy) {
                    LinearProgressIndicator(
                        color = ElectricCyan,
                        trackColor = StudioPanel,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (lastAppliedNote != null) {
                    Surface(
                        color = StudioBadgeEmeraldBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, EmeraldLayer.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = EmeraldLayer, modifier = Modifier.size(15.dp))
                            Text(
                                text = lastAppliedNote.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldLayer,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Section 1: 6 Skin Tone Presets + Custom
                    Text("Skin Tone Presets", style = MaterialTheme.typography.labelLarge, color = ElectricCyan, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkinTonePreset.entries.forEach { preset ->
                            val swatchColor = Color(ProceduralRigRenderer.parseColorSafe(preset.hex, 0xFFE8B48A.toInt()))
                            val isSelected = customSkinHex.equals(preset.hex, ignoreCase = true)
                            Surface(
                                onClick = {
                                    customSkinHex = preset.hex
                                    lastAppliedNote = "Skin tone -> ${preset.label} (${preset.hex})"
                                    onApplySkinHex(preset.hex)
                                },
                                enabled = !isBusy,
                                color = if (isSelected) ElectricCyanDim else StudioPanel,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (isSelected) ElectricCyan else StudioBorder),
                                modifier = Modifier
                                    .width(72.dp)
                                    .testTag("recolor_skin_${preset.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                                    )
                                    Text(
                                        preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) ElectricCyan else StudioTextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val previewSkin = Color(ProceduralRigRenderer.parseColorSafe(customSkinHex, 0xFFE8B48A.toInt()))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(previewSkin)
                                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                        )
                        OutlinedTextField(
                            value = customSkinHex,
                            onValueChange = { customSkinHex = it.take(7) },
                            label = { Text("Custom Skin Hex") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("recolor_custom_skin_input")
                        )
                        Button(
                            onClick = {
                                lastAppliedNote = "Skin tone -> $customSkinHex"
                                onApplySkinHex(customSkinHex)
                            },
                            enabled = !isBusy && CharacterRecolorCore.parseHexRgb(customSkinHex) != null,
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = StudioObsidian),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("recolor_apply_custom_skin_btn")
                        ) {
                            Text("Apply", fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = StudioBorderSubtle)

                    // Section 2: Master Outfit & Hair Recolor (5 zones)
                    Text("Outfit, Hair & Gear Recolor", style = MaterialTheme.typography.labelLarge, color = AmberKeyframe, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutfitGarmentZone.entries.forEach { zone ->
                            val selected = zone == activeZone
                            FilterChip(
                                selected = selected,
                                onClick = { activeZone = zone },
                                label = { Text(zone.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = StudioPanel,
                                    labelColor = StudioTextSecondary,
                                    selectedContainerColor = AmberKeyframe.copy(alpha = 0.22f),
                                    selectedLabelColor = AmberKeyframe
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = StudioBorderSubtle,
                                    selectedBorderColor = AmberKeyframe
                                ),
                                modifier = Modifier.testTag("recolor_zone_${zone.id}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OUTFIT_SWATCHES.forEachIndexed { idx, hex ->
                            val swatchColor = Color(ProceduralRigRenderer.parseColorSafe(hex, 0xFF1E40AF.toInt()))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (customOutfitHex.equals(hex, true)) 2.5.dp else 1.dp,
                                        color = if (customOutfitHex.equals(hex, true)) ElectricCyan else StudioBorder,
                                        shape = CircleShape
                                    )
                                    .clickable(enabled = !isBusy) {
                                        customOutfitHex = hex
                                        lastAppliedNote = "Dyed ${activeZone.label} -> $hex"
                                        onApplyOutfitHex(activeZone, hex)
                                    }
                                    .testTag("recolor_outfit_swatch_$idx")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val previewOutfit = Color(ProceduralRigRenderer.parseColorSafe(customOutfitHex, 0xFF1E40AF.toInt()))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(previewOutfit)
                                .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                        )
                        OutlinedTextField(
                            value = customOutfitHex,
                            onValueChange = { customOutfitHex = it.take(7) },
                            label = { Text("${activeZone.label} Hex") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                lastAppliedNote = "Dyed ${activeZone.label} -> $customOutfitHex"
                                onApplyOutfitHex(activeZone, customOutfitHex)
                            },
                            enabled = !isBusy && CharacterRecolorCore.parseHexRgb(customOutfitHex) != null,
                            colors = ButtonDefaults.buttonColors(containerColor = AmberKeyframe, contentColor = StudioObsidian),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("recolor_apply_outfit_btn")
                        ) {
                            Text("Dye", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            lastAppliedNote = "Restored original colors"
                            onResetAll()
                        },
                        enabled = hasBackup && !isBusy,
                        border = BorderStroke(1.dp, CoralPlayhead),
                        modifier = Modifier.testTag("recolor_reset_all_btn")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, tint = CoralPlayhead, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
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
