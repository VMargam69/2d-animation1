package com.example.engine

import com.example.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Stage 1 Pure-JVM Verification Suite:
 * - Dual-Schema 36-Slot `studio_v1` & 30-Slot `official_fc` auto-detection, aliases, and dual-side fallback
 * - Concentric Ball-Joint Math (`ballAy`, `ballSpan`, 8-layer order, anatomical `fitPartTargetDimensions`)
 * - W3C PNG `tEXt` `fcMeta` lossless codec (IEEE CRC32, duplicate replacement, corrupt CRC rejection)
 * - 2-Path PNG pixel analyzer (`alpha > 4` + 1px anti-alias pad, 4-corner solid-BG removal, modular sheet classifier)
 * - Assembled `data-pivot` SVG Auto-Converter + Do-Not-Undo inner-`<g>` transform invariant
 * - `RigFitConfig` sanitization & `.fcchar.json` Moshi backward compatibility
 */
class Stage1RigAndMetaTest {

    @Test
    fun dualSchema_countsAndAliasesResolveAccurately() {
        assertEquals(30, AtlasSchemaEngine.slotsForSchema(AtlasSchemaType.OFFICIAL_FC_30).size)
        assertEquals(36, AtlasSchemaEngine.slotsForSchema(AtlasSchemaType.STUDIO_V1_36).size)
        assertEquals(36, AtlasSchemaEngine.STUDIO_V1_BOXES.size)
        assertEquals(36, AtlasSchemaEngine.STUDIO_V1_SLOT_ID_MAP.size)

        // Exact synonyms between studio_v1 and official_fc
        assertEquals(AtlasPartSlot.CHEST_BODY, AtlasSchemaEngine.resolveSlotFromAnyId("slot_torso"))
        assertEquals(AtlasPartSlot.CHEST_BODY, AtlasSchemaEngine.resolveSlotFromAnyId("slot_chest_body"))
        assertEquals(AtlasPartSlot.BROW_IDLE, AtlasSchemaEngine.resolveSlotFromAnyId("slot_brow_neutral"))
        assertEquals(AtlasPartSlot.LIP_IDLE, AtlasSchemaEngine.resolveSlotFromAnyId("slot_lip_neutral"))
        assertEquals(AtlasPartSlot.LIP_SHOCKED, AtlasSchemaEngine.resolveSlotFromAnyId("slot_lip_shock"))
        assertEquals(AtlasPartSlot.R_UPPER_ARM, AtlasSchemaEngine.resolveSlotFromAnyId("slot_arm_upper"))
        assertEquals(AtlasPartSlot.L_UPPER_ARM, AtlasSchemaEngine.resolveSlotFromAnyId("slot_l_arm_upper"))
        assertEquals(AtlasPartSlot.R_FOOT, AtlasSchemaEngine.resolveSlotFromAnyId("slot_foot"))
        assertEquals(AtlasPartSlot.L_FOOT, AtlasSchemaEngine.resolveSlotFromAnyId("slot_l_foot"))
        assertEquals(AtlasPartSlot.L_HAND_OPEN, AtlasSchemaEngine.resolveSlotFromAnyId("slot_l_hand_open"))
    }

    @Test
    fun dualSchema_svgAutoDetection_distinguishesStudioV1FromOfficialFc() {
        val officialSvg = """<svg viewBox="0 0 2048 2048"><g id="slot_chest_body"/><g id="slot_brow_idle"/><g id="slot_lip_idle"/></svg>"""
        val studioSvg = """<svg viewBox="0 0 2048 2048"><g id="slot_torso"/><g id="slot_arm_upper"/><g id="slot_l_foot"/><g id="slot_l_hand_open"/></svg>"""
        val explicitStudioSvg = """<svg data-schema="studio_v1" viewBox="0 0 2048 2048"><g id="slot_head"/></svg>"""

        assertEquals(AtlasSchemaType.OFFICIAL_FC_30, AtlasSchemaEngine.detectSchemaFromSvg(officialSvg))
        assertEquals(AtlasSchemaType.STUDIO_V1_36, AtlasSchemaEngine.detectSchemaFromSvg(studioSvg))
        assertEquals(AtlasSchemaType.STUDIO_V1_36, AtlasSchemaEngine.detectSchemaFromSvg(explicitStudioSvg))
    }

    @Test
    fun dualSideResolution_prefersDedicatedUnflippedLeftAndFallsBackToMirroredRight() {
        val bothSides = mapOf(
            AtlasPartSlot.R_UPPER_ARM to "right_arm_art",
            AtlasPartSlot.L_UPPER_ARM to "left_arm_art"
        )
        val (leftDedicated, mirrorLeftDedicated) = AtlasSchemaEngine.resolveDualSidePart(
            bothSides, AtlasPartSlot.L_UPPER_ARM, AtlasPartSlot.R_UPPER_ARM, requestLeft = true
        )
        assertEquals("left_arm_art", leftDedicated)
        assertFalse("Dedicated Left slot must NOT be mirrored", mirrorLeftDedicated)

        val rightOnly = mapOf(AtlasPartSlot.R_UPPER_ARM to "right_arm_art")
        val (leftFallback, mirrorLeftFallback) = AtlasSchemaEngine.resolveDualSidePart(
            rightOnly, AtlasPartSlot.L_UPPER_ARM, AtlasPartSlot.R_UPPER_ARM, requestLeft = true
        )
        assertEquals("right_arm_art", leftFallback)
        assertTrue("Missing Left slot must fall back to mirrored Right", mirrorLeftFallback)
    }

    @Test
    fun concentricBallJointMath_ballAnchorAndSpanAndLayerReorderAreExact() {
        // ballAy = clamp((W * 0.48) / max(H, 1), 0.10, 0.28)
        assertEquals(0.10f, ConcentricBallJointMath.computeBallAnchorY(10f, 200f), 1e-4f)
        assertEquals(0.28f, ConcentricBallJointMath.computeBallAnchorY(150f, 150f), 1e-4f)
        assertEquals(0.192f, ConcentricBallJointMath.computeBallAnchorY(40f, 100f), 1e-4f)

        // ballSpan = max(H * 0.52, H - W * 0.92) - overlap
        val spanNoOverlap = ConcentricBallJointMath.computeBallSpan(30f, 100f, 0f)
        assertEquals(72.4f, spanNoOverlap, 1e-3f)
        val spanWithOverlap = ConcentricBallJointMath.computeBallSpan(30f, 100f, 10f)
        assertEquals(62.4f, spanWithOverlap, 1e-3f)
        assertTrue(spanWithOverlap < spanNoOverlap)

        // 8-layer reorder preserves all 8 canonical layers
        val reordered = ConcentricBallJointMath.reorderLayer(null, "Torso", moveForward = true)
        assertEquals(8, reordered.size)
        assertEquals("Torso", reordered[3])
        assertEquals("Neck", reordered[2])

        // Anatomical fitPartTargetDimensions never outputs raw 2048px dimensions
        val fittedHead = ConcentricBallJointMath.fitPartTargetDimensions(AtlasPartSlot.HEAD, 320f, 420f, rigHeight = 200f)
        assertTrue("Head must be fitted anatomically, not 320px", fittedHead.width <= 68.1f && fittedHead.height <= 72.1f)
    }

    @Test
    fun pngFcMetaCodec_ieeeCrc32AndLosslessTextChunkRoundTrip() {
        // Known IEEE 802.3 CRC32 check value for ASCII "123456789" is 0xCBF43926
        val checkBytes = "123456789".toByteArray(Charsets.US_ASCII)
        assertEquals(0xCBF43926.toInt(), PngFcMetaCodec.computeCrc32(checkBytes))

        val minimalPng = buildMinimalValidPng()
        assertTrue(PngFcMetaCodec.hasValidPngSignature(minimalPng))
        assertNull(PngFcMetaCodec.extractFcMetaFromPngBytes(minimalPng))

        val meta = PngFcMeta(
            v = 1,
            name = "Aarav Studio Hero",
            angle = "THREE_QUARTER_FRONT",
            schema = AtlasSchemaType.STUDIO_V1_36.id,
            geo = mapOf("upperArmLen" to 42.5f, "torsoH" to 72f),
            rigFit = RigFitConfig(
                neckY = -6f,
                overlap = 8f,
                shoulderX = 4f,
                eyeY = -3f,
                faceSc = 112f,
                tuckBehind = true,
                autoPatch = true,
                armsOverTorso = true
            ),
            boxes = mapOf(
                "head" to AtlasSlotBox(40f, 40f, 320f, 420f),
                "l_foot" to AtlasSlotBox(1844f, 1180f, 184f, 280f)
            )
        )

        val injected = PngFcMetaCodec.injectFcMetaIntoPngBytes(minimalPng, meta)
        val extracted = PngFcMetaCodec.extractFcMetaFromPngBytes(injected)
        assertNotNull("Injected fcMeta must extract cleanly", extracted)
        assertEquals("Aarav Studio Hero", extracted!!.name)
        assertEquals(AtlasSchemaType.STUDIO_V1_36.id, extracted.schema)
        assertEquals(-6f, extracted.rigFit.neckY, 1e-3f)
        assertEquals(8f, extracted.rigFit.overlap, 1e-3f)
        assertTrue(extracted.rigFit.autoPatch)
        assertEquals(320f, extracted.boxes["head"]?.w ?: 0f, 1e-3f)

        // Re-injecting replaces previous fcMeta rather than duplicating chunks
        val reinjected = PngFcMetaCodec.injectFcMetaIntoPngBytes(injected, meta.copy(name = "UpdatedHero"))
        val extracted2 = PngFcMetaCodec.extractFcMetaFromPngBytes(reinjected)
        assertEquals("UpdatedHero", extracted2?.name)
        assertTrue("Replacing fcMeta must not double-append chunk", reinjected.size <= injected.size + 16)

        // Corrupting a byte inside the fcMeta chunk fails CRC32 check safely
        val corrupted = injected.copyOf()
        val metaOffset = corrupted.indexOfSubArray("fcMeta".toByteArray(Charsets.ISO_8859_1))
        assertTrue(metaOffset > 8)
        corrupted[metaOffset + 12] = (corrupted[metaOffset + 12].toInt() xor 0xFF).toByte()
        assertNull("Corrupted CRC must return null safely", PngFcMetaCodec.extractFcMetaFromPngBytes(corrupted))
    }

    @Test
    fun pngPixelAnalyzer_tightBoundsAlphaGt4AndCornerBgRemoval() {
        val w = 64
        val h = 64
        val pixels = IntArray(w * h)
        // Put faint noise alpha=3 (ignored) and real art alpha=255 inside [10..20, 12..24]
        pixels[2 * w + 2] = (3 shl 24) or 0xFFFFFF
        for (y in 12..24) {
            for (x in 10..20) {
                pixels[y * w + x] = (255 shl 24) or 0xFF8844
            }
        }
        val tight = PngFcMetaCodec.computeTightBoundsAlphaGt4(pixels, w, h)
        assertNotNull(tight)
        // 1px anti-alias pad -> [9..21] width 13, [11..25] height 15 scaled to 2048
        val scale = 2048f / 64f
        assertEquals(9f * scale, tight!!.x, 1e-2f)
        assertEquals(11f * scale, tight.y, 1e-2f)
        assertEquals(13f * scale, tight.w, 1e-2f)
        assertEquals(15f * scale, tight.h, 1e-2f)

        // 4-corner solid white background flood removal preserves colored interior
        val bgPixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        for (y in 20..44) {
            for (x in 20..44) {
                bgPixels[y * w + x] = 0xFF2266CC.toInt()
            }
        }
        val removed = PngFcMetaCodec.removeSolidCornerBackground(bgPixels, w, h)
        assertTrue("Outer white background must be cleared", removed > 3000)
        assertEquals(0, (bgPixels[0] ushr 24) and 0xFF)
        assertEquals(255, (bgPixels[32 * w + 32] ushr 24) and 0xFF)
    }

    @Test
    fun assembledSvgConverter_detectsAndPacksWithStrictInnerGroupTransformInvariant() {
        val rawAssembledSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 600">
              <defs><linearGradient id="shirtGrad"><stop offset="0%" stop-color="#FF9933"/></linearGradient></defs>
              <g id="Head" data-pivot="200,110"><circle cx="200" cy="100" r="45" fill="#F2C6A0"/></g>
              <g id="Chest" data-pivot="200,220"><rect x="155" y="150" width="90" height="120" fill="url(#shirtGrad)"/></g>
              <g id="R_UpperArm" data-pivot="145,165"><rect x="130" y="160" width="26" height="70" fill="#FF9933"/></g>
              <g id="L_UpperArm" data-pivot="255,165"><rect x="244" y="160" width="26" height="70" fill="#FF9933"/></g>
              <g id="R_UpperLeg" data-pivot="180,275"><rect x="165" y="270" width="28" height="90" fill="#FFFFFF"/></g>
              <g id="L_UpperLeg" data-pivot="220,275"><rect x="207" y="270" width="28" height="90" fill="#FFFFFF"/></g>
            </svg>
        """.trimIndent()

        assertTrue(AssembledSvgConverter.isRawAssembledPivotSvg(rawAssembledSvg))

        val res = AssembledSvgConverter.convertAssembledSvgToStudioAtlas(rawAssembledSvg, "VillageHero")
        assertTrue(res.converted)
        assertEquals(AtlasSchemaType.STUDIO_V1_36, res.schema)
        assertTrue(res.packedSlots.containsAll(listOf(AtlasPartSlot.HEAD, AtlasPartSlot.CHEST_BODY, AtlasPartSlot.R_UPPER_ARM, AtlasPartSlot.L_UPPER_ARM)))
        assertTrue(res.atlasSvg.contains("data-schema=\"studio_v1\""))
        assertTrue(res.atlasSvg.contains("data-rig-geo="))
        assertTrue(res.atlasSvg.contains("<defs>"))
        assertFalse("Converted SVG must no longer trigger raw assembled detector", AssembledSvgConverter.isRawAssembledPivotSvg(res.atlasSvg))

        // STRICT DO-NOT-UNDO INVARIANT: NO <g id="slot_..."> may ever have a transform attribute on itself!
        val slotTagMatches = Regex("""<g\b[^>]*\bid\s*=\s*["']slot_[^"']+["'][^>]*>""").findAll(res.atlasSvg).toList()
        assertTrue("Must emit slotted groups", slotTagMatches.size >= 6)
        for (tag in slotTagMatches) {
            assertFalse(
                "Slot wrapper must NEVER carry transform attribute: ${tag.value}",
                tag.value.contains("transform=", ignoreCase = true)
            )
        }
    }

    @Test
    fun characterCodeCodec_preservesRigFitAndLegacyV1Compatibility() {
        val legacyJson = """
            {
              "schemaVersion": 1,
              "name": "LegacyHero",
              "pose": "THREE_QUARTER_FRONT",
              "resolution": 2048,
              "renderMode": "PNG"
            }
        """.trimIndent()
        val parsedLegacy = CharacterCodeCodec.fromJson(legacyJson)
        assertNotNull("Legacy v1 .fcchar.json must still parse cleanly", parsedLegacy)
        val legacyRigCfg = CharacterCodeCodec.toRigConfig(parsedLegacy!!)
        assertEquals(AtlasSchemaType.OFFICIAL_FC_30.id, legacyRigCfg.schemaType)
        assertEquals(100f, legacyRigCfg.rigFit.faceSc, 1e-3f)
        assertTrue(legacyRigCfg.rigFit.tuckBehind)

        val modernCfg = SpriteAtlasRigConfig(
            textureName = "StudioHero",
            schemaType = AtlasSchemaType.STUDIO_V1_36.id,
            rigFit = RigFitConfig(neckY = 12f, overlap = 5f, autoPatch = true, faceSc = 125f)
        )
        val roundTrip = CharacterCodeCodec.fromJson(CharacterCodeCodec.toJson(CharacterCodeCodec.fromRigConfig(modernCfg)))
        assertNotNull(roundTrip)
        assertEquals(AtlasSchemaType.STUDIO_V1_36.id, roundTrip!!.atlasSchema)
        val rtFit = roundTrip.rigFit!!
        assertEquals(12f, rtFit.neckY, 1e-3f)
        assertTrue(rtFit.autoPatch)
        assertEquals(125f, rtFit.faceSc, 1e-3f)
    }

    private fun buildMinimalValidPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        // Minimal 1x1 IHDR (13 bytes)
        val ihdr = byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0)
        writeRawChunk(out, "IHDR", ihdr)
        // Minimal empty IDAT
        writeRawChunk(out, "IDAT", byteArrayOf(0x78, 0x9C.toByte(), 0x63, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01))
        // IEND
        writeRawChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writeRawChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val len = data.size
        out.write((len ushr 24) and 0xFF)
        out.write((len ushr 16) and 0xFF)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
        val t = type.toByteArray(Charsets.ISO_8859_1)
        out.write(t)
        out.write(data)
        val crcBuf = ByteArray(4 + data.size)
        System.arraycopy(t, 0, crcBuf, 0, 4)
        System.arraycopy(data, 0, crcBuf, 4, data.size)
        val crc = PngFcMetaCodec.computeCrc32(crcBuf)
        out.write((crc ushr 24) and 0xFF)
        out.write((crc ushr 16) and 0xFF)
        out.write((crc ushr 8) and 0xFF)
        out.write(crc and 0xFF)
    }

    private fun ByteArray.indexOfSubArray(needle: ByteArray): Int {
        outer@ for (i in 0..(size - needle.size)) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
