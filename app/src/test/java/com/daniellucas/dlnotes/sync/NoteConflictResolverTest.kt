package com.daniellucas.dlnotes.sync

import com.daniellucas.dlnotes.data.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NoteConflictResolverTest {
    @Test
    fun preservesBothEditsWhenBothDevicesChangedSinceBaseline() {
        val base = Note(id = "n1", title = "Base", content = "Original", plain = "Original", updatedAt = 10L)
        val local = base.copy(title = "Alteração local", content = "Local", plain = "Local", updatedAt = 20L)
        val remote = base.copy(title = "Alteração tablet", content = "Tablet", plain = "Tablet", updatedAt = 30L)

        val result = NoteConflictResolver.resolve(
            local = local,
            remote = remote,
            baselineHash = NoteConflictResolver.contentHash(base),
            now = 99L,
            conflictId = "conflict-copy",
        )

        assertEquals(remote, result.selected)
        val copy = result.conflictCopy!!
        assertEquals("conflict-copy", copy.id)
        assertEquals("Alteração local (conflito deste aparelho)", copy.title)
        assertEquals("Local", copy.content)
        assertFalse(copy.pinned)
        assertEquals(99L, copy.createdAt)
        assertEquals(99L, copy.updatedAt)
        assertNull(copy.deletedAt)
    }

    @Test
    fun keepsLocalEditWhenOnlyLocalChanged() {
        val base = Note(id = "n1", title = "Base", updatedAt = 10L)
        val local = base.copy(title = "Local", updatedAt = 20L)
        val remote = base.copy(updatedAt = 10L)

        val result = NoteConflictResolver.resolve(local, remote, NoteConflictResolver.contentHash(base))

        assertEquals(local, result.selected)
        assertNull(result.conflictCopy)
    }

    @Test
    fun acceptsRemoteEditWhenOnlyRemoteChanged() {
        val base = Note(id = "n1", title = "Base", updatedAt = 10L)
        val local = base
        val remote = base.copy(title = "Remoto", updatedAt = 20L)

        val result = NoteConflictResolver.resolve(local, remote, NoteConflictResolver.contentHash(base))

        assertEquals(remote, result.selected)
        assertNull(result.conflictCopy)
    }

    @Test
    fun timestampOnlyChangeDoesNotCreateConflictAndKeepsNewestRecord() {
        val base = Note(id = "n1", title = "Mesmo conteúdo", content = "Texto", updatedAt = 10L)
        val local = base.copy(updatedAt = 20L)
        val remote = base.copy(updatedAt = 30L)

        val result = NoteConflictResolver.resolve(
            local,
            remote,
            NoteConflictResolver.contentHash(base),
        )

        assertEquals(remote, result.selected)
        assertNull(result.conflictCopy)
    }

    @Test
    fun fallsBackToLatestTimestampWhenNoBaselineExists() {
        val local = Note(id = "n1", title = "Local", updatedAt = 20L)
        val remote = Note(id = "n1", title = "Remoto", updatedAt = 30L)

        val result = NoteConflictResolver.resolve(local, remote, null)

        assertEquals(remote, result.selected)
        assertNull(result.conflictCopy)
    }
}
