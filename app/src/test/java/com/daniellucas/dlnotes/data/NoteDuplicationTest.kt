package com.daniellucas.dlnotes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NoteDuplicationTest {
    @Test
    fun duplicatePreservesDocumentDataAndCreatesFreshActiveIdentity() {
        val original = Note(
            id = "original",
            title = "Caderno de estudos",
            content = "<p>Conteúdo</p>",
            plain = "Conteúdo",
            paper = "CORNELL",
            strokes = "[{\"x\":1}]",
            attachments = "[{\"path\":\"/files/a.pdf\"}]",
            folderId = "folder-1",
            tags = "estudo prova",
            pinned = true,
            color = 123,
            cover = 3,
            coverImage = "custom:#111111,#222222,#333333",
            isLocked = true,
            bookmarkedPages = "0,2",
            docType = "MINDMAP",
            mindMapData = "{\"title\":\"Mapa\"}",
            workspace = "Estudos",
            createdAt = 10L,
            updatedAt = 20L,
            deletedAt = 30L,
        )

        val copy = original.duplicateAsCopy(newId = "copy", now = 99L)

        assertEquals("copy", copy.id)
        assertEquals("Caderno de estudos (cópia)", copy.title)
        assertEquals(original.content, copy.content)
        assertEquals(original.plain, copy.plain)
        assertEquals(original.paper, copy.paper)
        assertEquals(original.strokes, copy.strokes)
        assertEquals(original.attachments, copy.attachments)
        assertEquals(original.folderId, copy.folderId)
        assertEquals(original.tags, copy.tags)
        assertEquals(original.color, copy.color)
        assertEquals(original.cover, copy.cover)
        assertEquals(original.coverImage, copy.coverImage)
        assertEquals(original.isLocked, copy.isLocked)
        assertEquals(original.bookmarkedPages, copy.bookmarkedPages)
        assertEquals(original.docType, copy.docType)
        assertEquals(original.mindMapData, copy.mindMapData)
        assertEquals(original.workspace, copy.workspace)
        assertFalse(copy.pinned)
        assertEquals(99L, copy.createdAt)
        assertEquals(99L, copy.updatedAt)
        assertNull(copy.deletedAt)
    }

    @Test
    fun blankTitleGetsReadableCopyName() {
        assertEquals("Sem título (cópia)", Note(title = " ").duplicateAsCopy("copy", 1L).title)
    }
}
