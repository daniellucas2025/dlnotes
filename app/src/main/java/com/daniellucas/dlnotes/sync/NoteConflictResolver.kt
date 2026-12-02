package com.daniellucas.dlnotes.sync

import com.daniellucas.dlnotes.data.Note
import java.security.MessageDigest
import java.util.UUID

/**
 * Three-way merge for notes. The baseline hash is the last version this device
 * successfully synchronized. If both sides changed since that baseline, keep
 * the remote version under the original ID and preserve the local edit as a
 * separate conflict copy instead of silently discarding either version.
 */
object NoteConflictResolver {
    data class Resolution(
        val selected: Note,
        val conflictCopy: Note? = null,
    )

    fun contentHash(note: Note): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(note.copy(updatedAt = 0L).toString().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun resolve(
        local: Note,
        remote: Note,
        baselineHash: String?,
        now: Long = System.currentTimeMillis(),
        conflictId: String = UUID.randomUUID().toString(),
    ): Resolution {
        val localHash = contentHash(local)
        val remoteHash = contentHash(remote)

        if (baselineHash != null &&
            localHash != baselineHash &&
            remoteHash != baselineHash &&
            localHash != remoteHash
        ) {
            val baseTitle = local.title.ifBlank { "Nota sem título" }
            val preserved = local.copy(
                id = conflictId,
                title = "$baseTitle (conflito deste aparelho)",
                pinned = false,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
            return Resolution(selected = remote, conflictCopy = preserved)
        }

        val selected = when {
            localHash == remoteHash && remote.updatedAt > local.updatedAt -> remote
            localHash == remoteHash -> local
            remoteHash == baselineHash -> local
            localHash == baselineHash -> remote
            remote.updatedAt > local.updatedAt -> remote
            else -> local
        }
        return Resolution(selected = selected)
    }
}
