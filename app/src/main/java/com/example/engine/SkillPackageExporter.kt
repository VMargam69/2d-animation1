package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.model.CharacterRigDefinition
import com.example.model.LocalMediaAsset
import com.example.model.ProjectDocument
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 100% Offline, Zero-Storage-Permission Skill `.zip` Package Builder & SAF Exporter.
 *
 * Produces standards-compliant `agentskills.io` packages:
 *  - `framecraft-new-story-skill.zip` (clean, ZERO old-scene screenshots or manifest!)
 *  - `framecraft-edit-scene-skill.zip` (live `scene_manifest.json` + Leader-Line scene snapshots!)
 *  - `framecraft-character-acting-skill.zip` (live `scene_manifest.json` + 5-Angle Turnaround snapshots!)
 */
object SkillPackageExporter {

    data class SkillExportSummary(
        val fileName: String,
        val entryCount: Int,
        val snapshotCount: Int,
        val totalBytes: Int
    )

    /**
     * Pure-JVM testable `.zip` builder returning exact ZIP bytes.
     */
    fun buildSkillZipBytes(
        kind: FrameCraftAiKnowledgeCore.SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String = "",
        selectedClipId: String? = null,
        snapshots: List<SceneSnapshotCalloutRenderer.RenderedSnapshot> = emptyList()
    ): Pair<ByteArray, SkillExportSummary> {
        val baos = ByteArrayOutputStream(128 * 1024)
        var entryCount = 0
        var writtenSnapshots = 0
        val rootPrefix = "${kind.slug}/"

        ZipOutputStream(baos).use { zos ->
            fun addUtf8(relPath: String, content: String) {
                zos.putNextEntry(ZipEntry(rootPrefix + relPath))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                entryCount++
            }

            // 1. Core Self-Contained SKILL.md (Zero artificial size limit!)
            addUtf8(
                "SKILL.md",
                FrameCraftAiKnowledgeCore.buildSkillMarkdown(
                    kind = kind,
                    project = project,
                    characters = characters,
                    mediaAssets = mediaAssets,
                    userInstructions = userInstructions,
                    selectedClipId = selectedClipId
                )
            )

            // 2. Ready-to-Paste PROMPT.txt
            addUtf8(
                "PROMPT.txt",
                FrameCraftAiKnowledgeCore.buildZipPromptTxt(
                    kind = kind,
                    project = project,
                    characters = characters,
                    mediaAssets = mediaAssets,
                    userInstructions = userInstructions,
                    selectedClipId = selectedClipId
                )
            )

            // 3. References (Full API, Auto-Synced 200+ Animations, Local Asset Vault)
            addUtf8("references/fpy_api_full.md", FrameCraftAiKnowledgeCore.buildFullApiReferenceMarkdown())
            addUtf8("references/animations_catalog.json", FrameCraftAiKnowledgeCore.buildAnimationsCatalogJson())
            addUtf8("references/asset_vault.json", FrameCraftAiKnowledgeCore.buildAssetVaultJson(characters, mediaAssets))

            // 4. Verified Pro Reference Scripts
            addUtf8("scripts/pro_examples.py", FrameCraftAiKnowledgeCore.buildProExamplesPy())

            // 5. Scene Context & Callout Leader-Line Visual Snapshots (ONLY for Edit / Character Skills!)
            if (kind.includesSceneContext) {
                addUtf8(
                    "references/scene_manifest.json",
                    FrameCraftAiKnowledgeCore.buildSceneManifestJson(
                        project = project,
                        characters = characters,
                        mediaAssets = mediaAssets,
                        selectedClipId = selectedClipId
                    )
                )
                for (snap in snapshots) {
                    if (snap.jpegBytes.isNotEmpty()) {
                        zos.putNextEntry(ZipEntry("${rootPrefix}assets/views/${snap.fileName}"))
                        zos.write(snap.jpegBytes)
                        zos.closeEntry()
                        entryCount++
                        writtenSnapshots++
                    }
                }
            }
        }

        val bytes = baos.toByteArray()
        return bytes to SkillExportSummary(
            fileName = kind.zipFileName,
            entryCount = entryCount,
            snapshotCount = writtenSnapshots,
            totalBytes = bytes.size
        )
    }

    /**
     * Builds and writes the Skill `.zip` package directly to a zero-permission Android SAF [uri].
     */
    fun exportSkillZipToSafUri(
        context: Context,
        uri: Uri,
        kind: FrameCraftAiKnowledgeCore.SkillPackageKind,
        project: ProjectDocument,
        characters: List<CharacterRigDefinition>,
        mediaAssets: List<LocalMediaAsset>,
        userInstructions: String = "",
        selectedClipId: String? = null,
        sceneRenderer: SceneRenderer? = null
    ): Result<SkillExportSummary> = runCatching {
        val snapshots = if (kind.includesSceneContext) {
            SceneSnapshotCalloutRenderer.captureSkillSnapshots(
                kind = kind,
                project = project,
                characters = characters,
                sceneRenderer = sceneRenderer,
                selectedClipId = selectedClipId
            )
        } else {
            emptyList()
        }
        val (zipBytes, summary) = buildSkillZipBytes(
            kind = kind,
            project = project,
            characters = characters,
            mediaAssets = mediaAssets,
            userInstructions = userInstructions,
            selectedClipId = selectedClipId,
            snapshots = snapshots
        )
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(zipBytes)
            out.flush()
        } ?: error("Could not open output stream for selected destination.")
        summary
    }
}
