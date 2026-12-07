package com.example.engine

import com.example.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests verifying the 6-socket Bone-Socket Prop Attachment System:
 * - Simultaneous 6-socket attachment & updates via [PropSocketAssetCache.updateSocketOnClip]
 * - Backward compatibility with legacy single-prop fields (`propType`/`propAttachment`)
 * - Dynamic Attach/Detach local frame windows (`startLocalFrame`..`endLocalFrame`)
 * - Smart Z-Order resolution (`AUTO` behind-torso on `BACK` socket vs `IN_FRONT` / `BEHIND`)
 * - Secondary motion sway physics activation for multi-socket props
 */
class BoneSocketPropTest {

    @Test
    fun allSixSocketsAttachSimultaneouslyAndPreserveSettings() {
        var clip = TimelineClip(
            layerId = "char_layer",
            name = "Hero",
            characterId = "rig_hero",
            startFrame = 0,
            durationFrames = 120
        )

        val assignments = mapOf(
            PropAttachmentPoint.RIGHT_HAND to CharacterPropType.SWORD,
            PropAttachmentPoint.LEFT_HAND to CharacterPropType.SHIELD,
            PropAttachmentPoint.HEAD to CharacterPropType.CROWN,
            PropAttachmentPoint.FACE to CharacterPropType.SUNGLASSES,
            PropAttachmentPoint.BACK to CharacterPropType.WINGS,
            PropAttachmentPoint.WAIST to CharacterPropType.LANTERN
        )

        assignments.forEach { (socket, prop) ->
            clip = PropSocketAssetCache.updateSocketOnClip(
                clip = clip,
                socket = socket,
                attachment = BoneSocketAttachment(
                    id = "sock_${socket.name}",
                    socket = socket,
                    propType = prop,
                    scale = 1.2f,
                    offsetX = 5f,
                    offsetY = -3f,
                    rotationDeg = 15f
                )
            )
        }

        val active = PropSocketAssetCache.resolveEffectivePropsAtFrame(clip, localFrame = 30)
        assertEquals("All 6 bone sockets should be active simultaneously", 6, active.size)
        assignments.forEach { (socket, expectedProp) ->
            val found = active.first { it.socket == socket }
            assertEquals(expectedProp, found.propType)
            assertEquals(1.2f, found.scale, 0.001f)
            assertEquals(5f, found.offsetX, 0.001f)
            assertEquals(-3f, found.offsetY, 0.001f)
            assertEquals(15f, found.rotationDeg, 0.001f)
        }

        // Removing one socket leaves the remaining 5 intact
        val afterRemove = PropSocketAssetCache.updateSocketOnClip(clip, PropAttachmentPoint.FACE, null)
        val remaining = PropSocketAssetCache.resolveEffectivePropsAtFrame(afterRemove, localFrame = 30)
        assertEquals(5, remaining.size)
        assertTrue(remaining.none { it.socket == PropAttachmentPoint.FACE })
    }

    @Test
    fun legacySinglePropRemainsBackwardCompatible() {
        val legacyClip = TimelineClip(
            layerId = "char_layer",
            name = "LegacyHero",
            characterId = "rig_hero",
            propType = CharacterPropType.UMBRELLA,
            propAttachment = PropAttachmentPoint.LEFT_HAND,
            propScale = 1.35f
        )

        val resolved = PropSocketAssetCache.resolveEffectivePropsAtFrame(legacyClip, localFrame = 10)
        assertEquals(1, resolved.size)
        assertEquals(CharacterPropType.UMBRELLA, resolved.first().propType)
        assertEquals(PropAttachmentPoint.LEFT_HAND, resolved.first().socket)
        assertEquals(1.35f, resolved.first().scale, 0.001f)

        // Adding a HEAD crown alongside legacy LEFT_HAND umbrella preserves both
        val upgraded = PropSocketAssetCache.updateSocketOnClip(
            clip = legacyClip,
            socket = PropAttachmentPoint.HEAD,
            attachment = BoneSocketAttachment(socket = PropAttachmentPoint.HEAD, propType = CharacterPropType.CROWN)
        )
        val both = PropSocketAssetCache.resolveEffectivePropsAtFrame(upgraded, localFrame = 10)
        assertEquals(2, both.size)
        assertTrue(both.any { it.socket == PropAttachmentPoint.LEFT_HAND && it.propType == CharacterPropType.UMBRELLA })
        assertTrue(both.any { it.socket == PropAttachmentPoint.HEAD && it.propType == CharacterPropType.CROWN })
    }

    @Test
    fun attachDetachTimelineWindowControlsFrameVisibility() {
        val timedSword = BoneSocketAttachment(
            id = "timed_sword",
            socket = PropAttachmentPoint.RIGHT_HAND,
            propType = CharacterPropType.SWORD,
            startLocalFrame = 20,
            endLocalFrame = 60
        )
        val fullClipCrown = BoneSocketAttachment(
            id = "full_crown",
            socket = PropAttachmentPoint.HEAD,
            propType = CharacterPropType.CROWN,
            startLocalFrame = 0,
            endLocalFrame = -1
        )
        val clip = TimelineClip(
            layerId = "char_layer",
            name = "TimedHero",
            characterId = "rig_hero",
            durationFrames = 120,
            boneSocketProps = listOf(timedSword, fullClipCrown)
        )

        // Before startLocalFrame (f10): only crown is active
        val f10 = PropSocketAssetCache.resolveEffectivePropsAtFrame(clip, 10)
        assertEquals(1, f10.size)
        assertEquals(CharacterPropType.CROWN, f10.first().propType)

        // Inside window (f20 and f60 inclusive): both sword & crown are active
        assertEquals(2, PropSocketAssetCache.resolveEffectivePropsAtFrame(clip, 20).size)
        assertEquals(2, PropSocketAssetCache.resolveEffectivePropsAtFrame(clip, 60).size)

        // After detach (f61): only crown remains
        val f61 = PropSocketAssetCache.resolveEffectivePropsAtFrame(clip, 61)
        assertEquals(1, f61.size)
        assertEquals(CharacterPropType.CROWN, f61.first().propType)
    }

    @Test
    fun zOrderResolvesSmartAutoForBackSocket() {
        val autoBack = BoneSocketAttachment(socket = PropAttachmentPoint.BACK, propType = CharacterPropType.BACKPACK, zOrder = PropSocketZOrder.AUTO)
        val autoHand = BoneSocketAttachment(socket = PropAttachmentPoint.RIGHT_HAND, propType = CharacterPropType.SWORD, zOrder = PropSocketZOrder.AUTO)
        val forcedBehind = BoneSocketAttachment(socket = PropAttachmentPoint.RIGHT_HAND, propType = CharacterPropType.SHIELD, zOrder = PropSocketZOrder.BEHIND)
        val forcedFront = BoneSocketAttachment(socket = PropAttachmentPoint.BACK, propType = CharacterPropType.WINGS, zOrder = PropSocketZOrder.IN_FRONT)

        assertTrue("BACK socket with AUTO should default behind torso", autoBack.resolvesBehindBone())
        assertFalse("RIGHT_HAND socket with AUTO should default in front", autoHand.resolvesBehindBone())
        assertTrue("Explicit BEHIND must resolve behind", forcedBehind.resolvesBehindBone())
        assertFalse("Explicit IN_FRONT must resolve in front", forcedFront.resolvesBehindBone())
    }

    @Test
    fun swayPhysicsActivatesForMultiSocketPropsWithoutLegacyField() {
        val rig = CharacterRigDefinition(id = "rig_test", name = "TestHero", category = CharacterCategory.DESI)
        val clip = TimelineClip(
            id = "clip_wings_sway_test",
            layerId = "char_layer",
            name = "Hero",
            characterId = rig.id,
            animationPresetType = AnimationPresetType.RUNNING,
            propType = CharacterPropType.NONE,
            propSwayEnabled = true,
            boneSocketProps = listOf(
                BoneSocketAttachment(
                    socket = PropAttachmentPoint.BACK,
                    propType = CharacterPropType.WINGS,
                    swayEnabled = true,
                    swayStrength = 1.2f
                )
            )
        )

        val peakAngle = (8..16).maxOf { f ->
            kotlin.math.abs(
                PropSwayPhysicsEngine.evaluatePropSway(
                    clip = clip,
                    rig = rig,
                    frame = f,
                    fps = 24
                ).angleDeg
            )
        }
        assertTrue("Multi-socket wings on running character should produce non-zero sway (peak=$peakAngle)", peakAngle > 0.1f)
    }
}
