package com.daniellucas.dlnotes.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Utilitário para exportar e importar cadernos e mapas mentais completos no formato `.dlnote`.
 * Um arquivo `.dlnote` é um container compactado (ZIP) contendo:
 * - manifest.json (metadados e estrutura da nota)
 * - arquivos anexados (PDFs, imagens, áudios, capas)
 */
object DlNotePackageHelper {

    fun exportToDlNote(ctx: Context, note: Note): File {
        val exportDir = File(ctx.cacheDir, "dlnote_exports").apply { mkdirs() }
        val safeTitle = note.title.ifBlank { "Sem_Titulo" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(30)
        val outFile = File(exportDir, "${safeTitle}_${System.currentTimeMillis()}.dlnote")

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            // 1. Gravar manifest.json
            val manifest = JSONObject().apply {
                put("formatVersion", 1)
                put("id", note.id)
                put("title", note.title)
                put("content", note.content)
                put("plain", note.plain)
                put("paper", note.paper)
                put("strokes", note.strokes)
                put("tags", note.tags)
                put("color", note.color)
                put("cover", note.cover)
                put("coverImage", note.coverImage)
                put("docType", note.docType)
                put("mindMapData", note.mindMapData)
                put("attachments", note.attachments)
                put("workspace", note.workspace)
                put("exportedAt", System.currentTimeMillis())
            }

            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            // 2. Incluir anexos físicos locais
            if (note.attachments.isNotBlank()) {
                runCatching {
                    val arr = JSONArray(note.attachments)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawPath = obj.optString("uri").ifBlank { obj.optString("path") }
                        if (rawPath.isNotBlank() && !rawPath.startsWith("http")) {
                            val f = File(rawPath)
                            if (f.exists() && f.isFile) {
                                zip.putNextEntry(ZipEntry("attachments/${f.name}"))
                                FileInputStream(f).use { it.copyTo(zip) }
                                zip.closeEntry()
                            }
                        }
                    }
                }
            }

            // 3. Incluir imagem de capa se for arquivo local
            if (note.coverImage.isNotBlank() && !note.coverImage.startsWith("custom:") && !note.coverImage.startsWith("http")) {
                val f = File(note.coverImage)
                if (f.exists() && f.isFile) {
                    zip.putNextEntry(ZipEntry("covers/${f.name}"))
                    FileInputStream(f).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }

        return outFile
    }

    fun importDlNote(ctx: Context, uri: Uri, targetWorkspace: String = "Pessoal"): Note? {
        val attachmentsDir = File(ctx.filesDir, "attachments").apply { mkdirs() }
        val coversDir = File(ctx.filesDir, "covers").apply { mkdirs() }

        var manifestJson: String? = null
        val copiedAttachments = mutableMapOf<String, String>() // oldFileName -> newFullPath
        var newCoverPath: String? = null

        ctx.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (name == "manifest.json") {
                        manifestJson = zip.bufferedReader(Charsets.UTF_8).readText()
                    } else if (name.startsWith("attachments/")) {
                        val fileName = name.substringAfter("attachments/")
                        if (fileName.isNotBlank()) {
                            val dest = File(attachmentsDir, "${System.currentTimeMillis()}_$fileName")
                            FileOutputStream(dest).use { zip.copyTo(it) }
                            copiedAttachments[fileName] = dest.absolutePath
                        }
                    } else if (name.startsWith("covers/")) {
                        val fileName = name.substringAfter("covers/")
                        if (fileName.isNotBlank()) {
                            val dest = File(coversDir, "${System.currentTimeMillis()}_$fileName")
                            FileOutputStream(dest).use { zip.copyTo(it) }
                            newCoverPath = dest.absolutePath
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        val rawManifest = manifestJson ?: return null

        val obj = runCatching { JSONObject(rawManifest) }.getOrNull() ?: return null
        val newId = UUID.randomUUID().toString()

        // Ajustar caminhos dos anexos para o novo dispositivo/caminho
        var attachmentsStr = obj.optString("attachments", "")
        if (attachmentsStr.isNotBlank() && copiedAttachments.isNotEmpty()) {
            runCatching {
                val arr = JSONArray(attachmentsStr)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val oldUri = item.optString("uri").ifBlank { item.optString("path") }
                    val oldName = oldUri.substringAfterLast('/')
                    copiedAttachments[oldName]?.let { newPath ->
                        if (item.has("uri")) item.put("uri", newPath)
                        if (item.has("path")) item.put("path", newPath)
                    }
                }
                attachmentsStr = arr.toString()
            }
        }

        return Note(
            id = newId,
            title = obj.optString("title", "Nota Importada"),
            content = obj.optString("content", ""),
            plain = obj.optString("plain", ""),
            paper = obj.optString("paper", "BLANK"),
            strokes = obj.optString("strokes", ""),
            attachments = attachmentsStr,
            folderId = null,
            tags = obj.optString("tags", ""),
            pinned = false,
            color = obj.optInt("color", 0),
            cover = obj.optInt("cover", 0),
            coverImage = newCoverPath ?: obj.optString("coverImage", ""),
            isLocked = false,
            bookmarkedPages = "",
            docType = obj.optString("docType", "NOTE"),
            mindMapData = obj.optString("mindMapData", ""),
            workspace = targetWorkspace,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            deletedAt = null
        )
    }
}
