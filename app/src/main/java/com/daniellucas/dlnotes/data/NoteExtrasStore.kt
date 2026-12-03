package com.daniellucas.dlnotes.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class NoteVersionSnapshot(
    val id: String = UUID.randomUUID().toString(),
    val savedAt: Long = System.currentTimeMillis(),
    val title: String = "",
    val content: String = "",
    val plain: String = "",
    val strokes: String = "",
    val attachments: String = "",
    val paper: String = "BLANK",
)

object NoteVersionHistoryStore {
    private const val MAX_SNAPSHOTS = 15
    private const val MIN_INTERVAL_MS = 25_000L

    fun serializeSnapshots(list: List<NoteVersionSnapshot>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("savedAt", s.savedAt)
                    put("title", s.title)
                    put("content", s.content)
                    put("plain", s.plain)
                    put("strokes", s.strokes)
                    put("attachments", s.attachments)
                    put("paper", s.paper)
                }
            )
        }
        return arr.toString()
    }

    fun parseSnapshots(raw: String): List<NoteVersionSnapshot> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        NoteVersionSnapshot(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            savedAt = o.optLong("savedAt", 0L),
                            title = o.optString("title", ""),
                            content = o.optString("content", ""),
                            plain = o.optString("plain", ""),
                            strokes = o.optString("strokes", ""),
                            attachments = o.optString("attachments", ""),
                            paper = o.optString("paper", "BLANK"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fileFor(ctx: Context, noteId: String): File {
        val dir = File(ctx.filesDir, "note_history").apply { mkdirs() }
        val safe = noteId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(dir, "$safe.json")
    }

    fun load(ctx: Context, noteId: String): List<NoteVersionSnapshot> {
        val f = fileFor(ctx, noteId)
        if (!f.exists()) return emptyList()
        return parseSnapshots(runCatching { f.readText(Charsets.UTF_8) }.getOrDefault(""))
    }

    fun recordIfChanged(ctx: Context, note: Note, force: Boolean = false) {
        if (note.id.isBlank()) return
        val existing = load(ctx, note.id)
        val latest = existing.firstOrNull()
        val sameContent = latest != null &&
            latest.title == note.title &&
            latest.content == note.content &&
            latest.strokes == note.strokes &&
            latest.attachments == note.attachments &&
            latest.paper == note.paper
        if (sameContent) return
        val now = System.currentTimeMillis()
        if (!force && latest != null && (now - latest.savedAt) < MIN_INTERVAL_MS) return

        val snap = NoteVersionSnapshot(
            savedAt = now,
            title = note.title,
            content = note.content,
            plain = note.plain,
            strokes = note.strokes,
            attachments = note.attachments,
            paper = note.paper,
        )
        val updated = (listOf(snap) + existing).take(MAX_SNAPSHOTS)
        runCatching { fileFor(ctx, note.id).writeText(serializeSnapshots(updated), Charsets.UTF_8) }
    }
}

data class UserNoteTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val content: String = "",
    val plain: String = "",
    val paper: String = "BLANK",
    val strokes: String = "",
    val attachments: String = "",
    val color: Int = 0,
    val cover: Int = 0,
)

object UserNoteTemplatesStore {
    private const val FILE_NAME = "user_note_templates.json"

    fun serializeTemplates(list: List<UserNoteTemplate>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("createdAt", t.createdAt)
                    put("content", t.content)
                    put("plain", t.plain)
                    put("paper", t.paper)
                    put("strokes", t.strokes)
                    put("attachments", t.attachments)
                    put("color", t.color)
                    put("cover", t.cover)
                }
            )
        }
        return arr.toString()
    }

    fun parseTemplates(raw: String): List<UserNoteTemplate> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.optString("name", "").trim()
                    if (name.isNotBlank()) {
                        add(
                            UserNoteTemplate(
                                id = o.optString("id", UUID.randomUUID().toString()),
                                name = name,
                                createdAt = o.optLong("createdAt", 0L),
                                content = o.optString("content", ""),
                                plain = o.optString("plain", ""),
                                paper = o.optString("paper", "BLANK"),
                                strokes = o.optString("strokes", ""),
                                attachments = o.optString("attachments", ""),
                                color = o.optInt("color", 0),
                                cover = o.optInt("cover", 0),
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun file(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun load(ctx: Context): List<UserNoteTemplate> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return parseTemplates(runCatching { f.readText(Charsets.UTF_8) }.getOrDefault(""))
    }

    fun saveFromNote(ctx: Context, name: String, note: Note): UserNoteTemplate {
        val cleanName = name.trim().ifBlank { note.title.ifBlank { "Meu Modelo" } }
        val item = UserNoteTemplate(
            name = cleanName,
            content = note.content,
            plain = note.plain,
            paper = note.paper,
            strokes = note.strokes,
            attachments = note.attachments,
            color = note.color,
            cover = note.cover,
        )
        val updated = listOf(item) + load(ctx).filterNot { it.name.equals(cleanName, ignoreCase = true) }
        runCatching { file(ctx).writeText(serializeTemplates(updated), Charsets.UTF_8) }
        return item
    }

    fun delete(ctx: Context, templateId: String) {
        val updated = load(ctx).filterNot { it.id == templateId }
        runCatching { file(ctx).writeText(serializeTemplates(updated), Charsets.UTF_8) }
    }
}
