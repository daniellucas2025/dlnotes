package com.daniellucas.dlnotes.data

import java.util.UUID

/**
 * Creates an independent Room record for the same document.
 *
 * Large local attachments and cover images remain shared by path to avoid
 * duplicating storage; both records are tracked by the orphan-media cleanup.
 */
fun Note.duplicateAsCopy(
    newId: String = UUID.randomUUID().toString(),
    now: Long = System.currentTimeMillis(),
): Note = copy(
    id = newId,
    title = if (title.isBlank()) "Sem título (cópia)" else "$title (cópia)",
    pinned = false,
    createdAt = now,
    updatedAt = now,
    deletedAt = null,
)
