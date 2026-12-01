package com.example.engine

import com.example.model.AtlasPartSlot
import com.example.model.CharacterOrientation
import com.example.model.RigFitConfig
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin Concentric Ball-Joint Math, Anatomical `fitPart()` Target Proportions,
 * and Live 8-Layer Order resolution for FrameCraft 2D Studio Rigs.
 *
 * ZERO `android.*` imports — 100% deterministic & JVM unit-testable.
 */
object ConcentricBallJointMath {

    data class LimbJointGeometry(
        val anchorYNorm: Float,     // ballAy in [0.10..0.28]
        val boneSpanPx: Float,      // concentric center-to-center distance
        val patchRadiusX: Float,    // auto-patch seam ellipse X radius
        val patchRadiusY: Float     // auto-patch seam ellipse Y radius
    )

    data class AnatomicalPartTarget(
        val width: Float,
        val height: Float
    )

    /**
     * Exact concentric ball-joint anchor Y ratio:
     * `ballAy = clamp((W * 0.48) / max(H, 1), 0.10, 0.28)`
     * Ensures rounded limb caps pivot concentrically inside shoulder/elbow/hip/knee sockets.
     */
    fun computeBallAnchorY(width: Float, height: Float): Float {
        val safeW = if (width.isFinite() && width > 0f) width else 1f
        val safeH = if (height.isFinite() && height > 1f) height else 1f
        return ((safeW * 0.48f) / safeH).coerceIn(0.10f, 0.28f)
    }

    /**
     * Exact concentric ball-joint bone span:
     * `ballSpan = max(H * 0.52, H - W * 0.92)`
     * Places the child joint socket right inside the rounded bottom cap of the parent limb.
     */
    fun computeBallSpan(width: Float, height: Float, overlapPx: Float = 0f): Float {
        val safeW = if (width.isFinite() && width > 0f) width else 1f
        val safeH = if (height.isFinite() && height > 1f) height else 1f
        val baseSpan = max(safeH * 0.52f, safeH - safeW * 0.92f)
        val safeOverlap = if (overlapPx.isFinite()) overlapPx else 0f
        return (baseSpan - safeOverlap).coerceAtLeast(safeH * 0.30f)
    }

    /**
     * Computes complete concentric joint geometry for an upper limb segment given its rendered
     * dimensions and `RigFitConfig.overlap`.
     */
    fun computeLimbJointGeometry(
        renderedWidth: Float,
        renderedHeight: Float,
        rigFit: RigFitConfig = RigFitConfig(),
        rigScale: Float = 1f
    ): LimbJointGeometry {
        val fit = rigFit.sanitized()
        val ay = computeBallAnchorY(renderedWidth, renderedHeight)
        val overlapScaled = fit.overlap * 0.28f * rigScale.coerceAtLeast(0.1f)
        val span = computeBallSpan(renderedWidth, renderedHeight, overlapScaled)
        val rx = (renderedWidth * 0.36f).coerceAtLeast(1.5f)
        val ry = (renderedWidth * 0.30f).coerceAtLeast(1.2f)
        return LimbJointGeometry(
            anchorYNorm = ay,
            boneSpanPx = span,
            patchRadiusX = rx,
            patchRadiusY = ry
        )
    }

    /**
     * Resolves the active 8-layer draw order combining angle biomechanics, custom `rigFit.layerOrder`,
     * and the `rigFit.armsOverTorso` toggle.
     */
    fun resolveLayerOrder(
        orientation: CharacterOrientation,
        rigFit: RigFitConfig,
        pseudo3DEnabled: Boolean
    ): List<Pseudo3DPartLayer> {
        val clean = rigFit.sanitized()
        val customNames = clean.layerOrder
        if (customNames != null && customNames.size == RigFitConfig.CANONICAL_LAYERS.size) {
            val mapped = customNames.mapNotNull { layerNameToEnum(it) }
            if (mapped.size == RigFitConfig.CANONICAL_LAYERS.size) {
                return mapped
            }
        }
        val baseOrder = Pseudo3DRigEngine.layerOrderFor(orientation)
        if (!clean.armsOverTorso || pseudo3DEnabled) {
            return baseOrder
        }
        // Move both arms cleanly after TORSO & BODY_ACC when user enables Arms Over Torso
        val withoutArms = baseOrder.filter { it != Pseudo3DPartLayer.L_ARM && it != Pseudo3DPartLayer.R_ARM }.toMutableList()
        val torsoIdx = withoutArms.indexOf(Pseudo3DPartLayer.BODY_ACC)
            .takeIf { it >= 0 }
            ?: withoutArms.indexOf(Pseudo3DPartLayer.TORSO).coerceAtLeast(0)
        withoutArms.add(torsoIdx + 1, Pseudo3DPartLayer.L_ARM)
        withoutArms.add(torsoIdx + 2, Pseudo3DPartLayer.R_ARM)
        return withoutArms
    }

    fun layerNameToEnum(name: String): Pseudo3DPartLayer? = when (name.trim()) {
        "Head" -> Pseudo3DPartLayer.HEAD
        "BodyAcc" -> Pseudo3DPartLayer.BODY_ACC
        "Torso" -> Pseudo3DPartLayer.TORSO
        "Neck" -> Pseudo3DPartLayer.NECK
        "L_Arm" -> Pseudo3DPartLayer.L_ARM
        "R_Arm" -> Pseudo3DPartLayer.R_ARM
        "L_Leg" -> Pseudo3DPartLayer.L_LEG
        "R_Leg" -> Pseudo3DPartLayer.R_LEG
        else -> null
    }

    fun enumToLayerName(layer: Pseudo3DPartLayer): String = when (layer) {
        Pseudo3DPartLayer.HEAD -> "Head"
        Pseudo3DPartLayer.BODY_ACC -> "BodyAcc"
        Pseudo3DPartLayer.TORSO -> "Torso"
        Pseudo3DPartLayer.NECK -> "Neck"
        Pseudo3DPartLayer.L_ARM -> "L_Arm"
        Pseudo3DPartLayer.R_ARM -> "R_Arm"
        Pseudo3DPartLayer.L_LEG -> "L_Leg"
        Pseudo3DPartLayer.R_LEG -> "R_Leg"
    }

    /**
     * Moves a layer up (toward front/top of Z-order) or down (toward back) by 1 slot cleanly.
     */
    fun reorderLayer(
        currentOrder: List<String>?,
        layerName: String,
        moveForward: Boolean
    ): List<String> {
        val base = (currentOrder?.takeIf { it.size == RigFitConfig.CANONICAL_LAYERS.size }
            ?: RigFitConfig.CANONICAL_LAYERS).toMutableList()
        val idx = base.indexOf(layerName)
        if (idx < 0) return base
        val target = if (moveForward) idx + 1 else idx - 1
        if (target !in base.indices) return base
        val tmp = base[target]
        base[target] = base[idx]
        base[idx] = tmp
        return base
    }

    /**
     * Anatomical `fitPart()` targets for Path-2 PNG atlas imports (when no `fcMeta` chunk exists).
     * NEVER uses raw 2048 atlas box pixel sizes directly as rig proportions — fits each cut part
     * into anatomically balanced rig dimensions relative to [rigHeight] (default 200f).
     */
    fun fitPartTargetDimensions(
        slot: AtlasPartSlot,
        srcWidth: Float,
        srcHeight: Float,
        rigHeight: Float = 200f
    ): AnatomicalPartTarget {
        val safeW = srcWidth.coerceAtLeast(1f)
        val safeH = srcHeight.coerceAtLeast(1f)
        val (maxW, maxH) = when (slot) {
            AtlasPartSlot.HEAD -> rigHeight * 0.34f to rigHeight * 0.36f
            AtlasPartSlot.NECK -> rigHeight * 0.13f to rigHeight * 0.12f
            AtlasPartSlot.CHEST_BODY -> rigHeight * 0.35f to rigHeight * 0.36f
            AtlasPartSlot.HAIR_FRONT -> rigHeight * 0.38f to rigHeight * 0.29f
            AtlasPartSlot.HAIR_BACK -> rigHeight * 0.39f to rigHeight * 0.40f
            AtlasPartSlot.EAR -> rigHeight * 0.11f to rigHeight * 0.12f
            AtlasPartSlot.ACCESSORY -> rigHeight * 0.34f to rigHeight * 0.24f
            AtlasPartSlot.ACCESSORY_BODY -> rigHeight * 0.36f to rigHeight * 0.28f
            AtlasPartSlot.R_UPPER_ARM, AtlasPartSlot.L_UPPER_ARM -> rigHeight * 0.12f to rigHeight * 0.20f
            AtlasPartSlot.R_LOWER_ARM, AtlasPartSlot.L_LOWER_ARM -> rigHeight * 0.11f to rigHeight * 0.18f
            AtlasPartSlot.R_UPPER_LEG, AtlasPartSlot.L_UPPER_LEG -> rigHeight * 0.14f to rigHeight * 0.23f
            AtlasPartSlot.R_LOWER_LEG, AtlasPartSlot.L_LOWER_LEG -> rigHeight * 0.13f to rigHeight * 0.23f
            AtlasPartSlot.R_FOOT, AtlasPartSlot.L_FOOT -> rigHeight * 0.14f to rigHeight * 0.10f
            AtlasPartSlot.HAND_OPEN, AtlasPartSlot.L_HAND_OPEN,
            AtlasPartSlot.HAND_FIST, AtlasPartSlot.HAND_POINT,
            AtlasPartSlot.PROP_HAND_L, AtlasPartSlot.PROP_HAND_R -> rigHeight * 0.12f to rigHeight * 0.12f
            AtlasPartSlot.EYE_WHITE, AtlasPartSlot.EYEBALL, AtlasPartSlot.EYELID -> rigHeight * 0.085f to rigHeight * 0.065f
            AtlasPartSlot.BROW_IDLE, AtlasPartSlot.BROW_HAPPY,
            AtlasPartSlot.BROW_ANGRY, AtlasPartSlot.BROW_SCARED -> rigHeight * 0.09f to rigHeight * 0.045f
            AtlasPartSlot.LIP_IDLE, AtlasPartSlot.LIP_HAPPY,
            AtlasPartSlot.LIP_ANGRY, AtlasPartSlot.LIP_SCARED,
            AtlasPartSlot.LIP_SHOCKED -> rigHeight * 0.11f to rigHeight * 0.07f
        }
        val fitScale = min(maxW / safeW, maxH / safeH)
        return AnatomicalPartTarget(
            width = (safeW * fitScale).coerceAtLeast(2f),
            height = (safeH * fitScale).coerceAtLeast(2f)
        )
    }
}
