package com.daniellucas.dlnotes.sync

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.work.*
import com.daniellucas.dlnotes.R
import com.daniellucas.dlnotes.data.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object DriveSync {
    const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    private const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
    private const val BACKUP_NAME = "dlnotes_backup.json.gz"
    private const val LEGACY_BACKUP_NAME = "dlnotes_backup.json"
    val syncProgress = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val mediaSyncTick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val lastConflictCount = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val syncMutex = Mutex()

    sealed class AuthOutcome {
        data class Ready(val email: String?, val token: String) : AuthOutcome()
        data class NeedsConsent(val pendingIntent: PendingIntent) : AuthOutcome()
    }

    /** Solicita acesso direto à pasta privada do Drive + e-mail da conta em uma única tela do Google. */
    suspend fun signInAndAuthorize(activity: Activity): AuthOutcome {
        val auth = authorizeDrive(activity)
        return if (auth.hasResolution()) {
            AuthOutcome.NeedsConsent(auth.pendingIntent!!)
        } else {
            val email = auth.toGoogleSignInAccount()?.email ?: fetchEmail(auth.accessToken!!)
            AuthOutcome.Ready(email, auth.accessToken!!)
        }
    }

    suspend fun fetchEmail(token: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val json = http("https://www.googleapis.com/oauth2/v3/userinfo", "GET", token)
            JSONObject(json).optString("email").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun authorizeDrive(ctx: Context): AuthorizationResult {
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE_APPDATA), Scope(SCOPE_EMAIL)))
            .build()
        return Identity.getAuthorizationClient(ctx).authorize(req).awaitTask()
    }

    suspend fun signOut(ctx: Context) {
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /** Sincroniza dados e preserva edições concorrentes em cópias de conflito. */
    suspend fun syncNow(ctx: Context): Int = syncMutex.withLock { withContext(Dispatchers.IO) {
        syncProgress.value = 5
        try {
            val auth = authorizeDrive(ctx)
            if (auth.hasResolution() || auth.accessToken.isNullOrBlank()) {
                error("Autorização do Google Drive expirada. Conecte novamente nas Configurações.")
            }
            syncProgress.value = 15
            val token = auth.accessToken!!
            val db = NotesDb.get(ctx)

            val fileId = findBackupFileId(token)
            val remote = fileId?.let { downloadJson(token, it) }
            syncProgress.value = 25

            val localFolders = db.folders().all().associateBy { it.id }.toMutableMap()
            val localNotes = db.notes().all().associateBy { it.id }.toMutableMap()
            val baseline = readNoteBaseline(ctx)
            var conflictsPreserved = 0

            if (remote != null) {
                val rf = remote.optJSONArray("folders") ?: JSONArray()
                for (i in 0 until rf.length()) {
                    val f = rf.getJSONObject(i).toFolder()
                    val cur = localFolders[f.id]
                    if (cur == null || f.updatedAt > cur.updatedAt) {
                        db.folders().upsert(f); localFolders[f.id] = f
                    }
                }
                val rn = remote.optJSONArray("notes") ?: JSONArray()
                for (i in 0 until rn.length()) {
                    val n = rn.getJSONObject(i).toNote()
                    val cur = localNotes[n.id]
                    if (cur == null) {
                        db.notes().upsert(n)
                        localNotes[n.id] = n
                    } else {
                        val resolution = NoteConflictResolver.resolve(
                            local = cur,
                            remote = n,
                            baselineHash = baseline[n.id],
                        )
                        resolution.conflictCopy?.let { preserved ->
                            db.notes().upsert(preserved)
                            localNotes[preserved.id] = preserved
                            conflictsPreserved++
                        }
                        if (resolution.selected != cur) {
                            db.notes().upsert(resolution.selected)
                            localNotes[n.id] = resolution.selected
                        }
                    }
                }
            }
            lastConflictCount.value = conflictsPreserved
            syncProgress.value = 35

            val payload = JSONObject().apply {
                put("version", 1)
                put("syncedAt", System.currentTimeMillis())
                put("folders", JSONArray().apply {
                    localFolders.values.forEach { f ->
                        val clean = if (f.deletedAt != null && f.deletedAt < 0L) f.copy(name = "") else f
                        put(clean.toJson())
                    }
                })
                put("notes", JSONArray().apply {
                    localNotes.values.forEach { n ->
                        val clean = if (n.deletedAt != null && n.deletedAt < 0L) {
                            n.copy(title = "", content = "", plain = "", strokes = "", attachments = "", mindMapData = "", coverImage = "", tags = "")
                        } else n
                        put(clean.toJson())
                    }
                })
            }.toString()

            val payloadHash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(payload.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val prefs = ctx.getSharedPreferences("dlnotes_sync_meta", Context.MODE_PRIVATE)
            val lastHash = prefs.getString("last_backup_hash", "") ?: ""
            if (fileId == null) {
                createBackupFile(token, payload)
                prefs.edit().putString("last_backup_hash", payloadHash).apply()
            } else if (payloadHash != lastHash) {
                updateBackupFile(token, fileId, payload)
                prefs.edit().putString("last_backup_hash", payloadHash).apply()
            }
            syncProgress.value = 45

            // Sincroniza arquivos binários de anexos (PDF, imagens, áudios, capas) com a appDataFolder
            syncMediaFiles(ctx, token, localNotes.values)
            writeNoteBaseline(ctx, localNotes.values)
            mediaSyncTick.value = System.currentTimeMillis()
            syncProgress.value = 100

            val repo = SettingsRepo(ctx)
            repo.update(repo.flow.first().copy(lastSyncAt = System.currentTimeMillis()))
            localNotes.values.count { it.deletedAt == null }
        } finally {
            syncProgress.value = null
        }
        }
    }

    private fun noteBaselineFile(ctx: Context) = java.io.File(ctx.filesDir, "dlnotes_sync_note_baseline.json")

    private fun readNoteBaseline(ctx: Context): Map<String, String> {
        val file = noteBaselineFile(ctx)
        if (!file.isFile) return emptyMap()
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, json.optString(key))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeNoteBaseline(ctx: Context, notes: Collection<Note>) {
        val json = JSONObject()
        notes.forEach { json.put(it.id, NoteConflictResolver.contentHash(it)) }
        val file = noteBaselineFile(ctx)
        val temp = java.io.File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.toString(), Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    fun schedule(ctx: Context, enabled: Boolean, wifiOnly: Boolean, intervalMinutes: Int = 15) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork("drive-sync-periodic"); return }
        val net = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val mins = intervalMinutes.coerceAtLeast(15).toLong()
        val req = PeriodicWorkRequestBuilder<DriveSyncWorker>(mins, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build()).build()
        wm.enqueueUniquePeriodicWork("drive-sync-periodic", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun triggerOnce(ctx: Context, wifiOnly: Boolean) {
        val net = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val req = OneTimeWorkRequestBuilder<DriveSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build()).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("drive-sync-now", ExistingWorkPolicy.REPLACE, req)
    }

    private fun findBackupFileId(token: String): String? {
        for (name in listOf(BACKUP_NAME, LEGACY_BACKUP_NAME)) {
            val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=name%3D%27$name%27&fields=files(id)"
            val body = http(url, "GET", token)
            val files = JSONObject(body).optJSONArray("files") ?: continue
            if (files.length() > 0) return files.getJSONObject(0).getString("id")
        }
        return null
    }

    private fun gzipBytes(text: String): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bos).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return bos.toByteArray()
    }

    private fun gunzipOrUtf8(bytes: ByteArray): String {
        val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        return if (isGzip) {
            java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).readText()
        } else {
            bytes.toString(Charsets.UTF_8)
        }
    }

    private fun downloadJson(token: String, fileId: String): JSONObject {
        val conn = (URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $token")
        }
        val code = conn.responseCode
        val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes() ?: ByteArray(0)
        if (code !in 200..299) error("Drive HTTP $code: ${bytes.toString(Charsets.UTF_8)}")
        return JSONObject(gunzipOrUtf8(bytes))
    }

    private fun createBackupFile(token: String, json: String) {
        val boundary = "dlnotes_${System.currentTimeMillis()}"
        val meta = """{"name":"$BACKUP_NAME","parents":["appDataFolder"]}"""
        val gz = gzipBytes(json)
        val head = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: application/gzip\r\n\r\n").toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        val payloadBytes = head + gz + tail
        httpBytes("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart", "POST", token,
            contentType = "multipart/related; boundary=$boundary", body = payloadBytes)
    }

    private fun updateBackupFile(token: String, fileId: String, json: String) {
        val gz = gzipBytes(json)
        httpBytes("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media", "PATCH", token,
            contentType = "application/gzip", body = gz)
    }

    private fun httpBytes(url: String, method: String, token: String, contentType: String, body: ByteArray): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", contentType)
            doOutput = true
            outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) error("Drive HTTP $code: $text")
        return text
    }

    private data class RemoteMediaFile(val id: String, val md5: String?)

    private fun fileMd5(file: java.io.File): String {
        val digest = java.security.MessageDigest.getInstance("MD5")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun syncMediaFiles(ctx: Context, token: String, notes: Collection<Note>) {
        val remoteFiles = listAppDataFiles(token)
        val localFiles = collectReferencedLocalFiles(ctx, notes)
        val referencedRemoteNames = localFiles.keys.map { "media_${it.replace('/', '_')}" }.toSet()
        val orphanedIds = remoteFiles.filterKeys { it.startsWith("media_") && it !in referencedRemoteNames }
            .values.map { it.id }
        val pending = localFiles.entries.filter { (remoteKey, file) ->
            val remoteName = "media_${remoteKey.replace('/', '_')}"
            val remote = remoteFiles[remoteName]
            (file.exists() && file.length() > 0L && (remote == null || remote.md5 != fileMd5(file))) ||
                (!file.exists() && remote != null)
        }
        val total = (pending.size + orphanedIds.size).coerceAtLeast(1)
        var done = 0
        pending.forEach { (remoteKey, file) ->
            val remoteName = "media_${remoteKey.replace('/', '_')}"
            val remote = remoteFiles[remoteName]
            if (file.exists() && file.length() > 0L) {
                if (remote == null) uploadBinaryFile(token, remoteName, file)
                else updateBinaryFile(token, remote.id, file)
            } else if (remote != null) {
                file.parentFile?.mkdirs()
                downloadBinaryFile(token, remote.id, file, remote.md5)
                mediaSyncTick.value = System.currentTimeMillis()
            }
            done++
            syncProgress.value = (45 + (done * 50) / total).coerceIn(45, 95)
        }
        // Remove da nuvem anexos/PDFs de notas excluídas definitivamente da lixeira
        orphanedIds.forEach { fileId ->
            http("https://www.googleapis.com/drive/v3/files/$fileId", "DELETE", token)
            done++
            syncProgress.value = (45 + (done * 50) / total).coerceIn(45, 95)
        }
    }

    private fun collectReferencedLocalFiles(ctx: Context, notes: Collection<Note>): Map<String, java.io.File> {
        val map = linkedMapOf<String, java.io.File>()
        fun addIfInternal(rawPath: String) {
            if (rawPath.isBlank() || rawPath.startsWith("custom:")) return
            val name = rawPath.substringAfterLast('/')
            if (name.isBlank()) return
            val subDir = when {
                rawPath.contains("/covers/") -> "covers"
                else -> "attachments"
            }
            val file = java.io.File(java.io.File(ctx.filesDir, subDir), name)
            map["$subDir/$name"] = file
        }
        for (note in notes) {
            if (note.deletedAt != null && note.deletedAt < 0L) continue
            if (note.coverImage.isNotBlank()) addIfInternal(note.coverImage)
            if (note.attachments.isNotBlank()) {
                runCatching {
                    val arr = JSONArray(note.attachments)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val p = obj.optString("uri").ifBlank { obj.optString("path") }
                        if (p.isNotBlank()) addIfInternal(p)
                    }
                }
            }
        }
        return map
    }

    private fun listAppDataFiles(token: String): Map<String, RemoteMediaFile> {
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&pageSize=1000&fields=files(id,name,md5Checksum)"
        val body = http(url, "GET", token)
        val arr = JSONObject(body).optJSONArray("files") ?: return emptyMap()
        val out = hashMapOf<String, RemoteMediaFile>()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            out[f.getString("name")] = RemoteMediaFile(
                id = f.getString("id"),
                md5 = f.optString("md5Checksum").takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    private fun uploadBinaryFile(token: String, remoteName: String, file: java.io.File) {
        val boundary = "dlmedia_${System.currentTimeMillis()}"
        val meta = """{"name":"$remoteName","parents":["appDataFolder"]}"""
        val header = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
        val footer = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        val conn = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            doOutput = true
            outputStream.use { out ->
                out.write(header)
                file.inputStream().use { it.copyTo(out) }
                out.write(footer)
            }
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
            error("Drive media upload HTTP $code: $err")
        }
    }

    private fun updateBinaryFile(token: String, fileId: String, file: java.io.File) {
        val conn = (URL("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media").openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/octet-stream")
            doOutput = true
            file.inputStream().use { input -> outputStream.use { output -> input.copyTo(output) } }
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
            error("Drive media update HTTP $code: $err")
        }
    }

    private fun downloadBinaryFile(token: String, fileId: String, dest: java.io.File, expectedMd5: String?) {
        val conn = (URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $token")
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
            error("Drive media download HTTP $code: $err")
        }
        val tmp = java.io.File(dest.parentFile, "${dest.name}.tmp")
        try {
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.isFile || tmp.length() <= 0L) error("Download incompleto do anexo: ${dest.name}")
            if (expectedMd5 != null && fileMd5(tmp) != expectedMd5) {
                error("A verificação de integridade do anexo falhou: ${dest.name}")
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        } catch (error: Throwable) {
            tmp.delete()
            throw error
        }
    }

    private fun http(url: String, method: String, token: String, contentType: String? = null, body: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) error("Drive HTTP $code: $text")
        return text
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }
}

private fun Folder.toJson() = JSONObject().apply {
    put("id", id); put("name", name); put("color", color); put("parentId", parentId ?: JSONObject.NULL)
    put("workspace", workspace)
    put("updatedAt", updatedAt); put("deletedAt", deletedAt ?: JSONObject.NULL)
}
private fun JSONObject.toFolder() = Folder(
    id = getString("id"), name = getString("name"),
    color = optInt("color", 0),
    parentId = if (isNull("parentId")) null else optString("parentId"),
    workspace = optString("workspace", "Pessoal"),
    updatedAt = optLong("updatedAt", 0L),
    deletedAt = if (isNull("deletedAt")) null else optLong("deletedAt")
)
private fun Note.toJson() = JSONObject().apply {
    put("id", id); put("title", title); put("content", content); put("plain", plain)
    put("paper", paper); put("strokes", strokes); put("attachments", attachments)
    put("folderId", folderId ?: JSONObject.NULL); put("tags", tags)
    put("pinned", pinned); put("color", color); put("cover", cover); put("coverImage", coverImage)
    put("isLocked", isLocked); put("bookmarkedPages", bookmarkedPages)
    put("docType", docType); put("mindMapData", mindMapData)
    put("workspace", workspace)
    put("createdAt", createdAt); put("updatedAt", updatedAt)
    put("deletedAt", deletedAt ?: JSONObject.NULL)
}
private fun JSONObject.toNote() = Note(
    id = getString("id"), title = optString("title", ""),
    content = optString("content", ""), plain = optString("plain", ""),
    paper = optString("paper", "BLANK"), strokes = optString("strokes", ""),
    attachments = optString("attachments", ""),
    folderId = if (isNull("folderId")) null else optString("folderId"),
    tags = optString("tags", ""), pinned = optBoolean("pinned", false),
    color = optInt("color", 0), cover = optInt("cover", 0), coverImage = optString("coverImage", ""),
    isLocked = optBoolean("isLocked", false), bookmarkedPages = optString("bookmarkedPages", ""),
    docType = optString("docType", "NOTE"), mindMapData = optString("mindMapData", ""),
    workspace = optString("workspace", "Pessoal"),
    createdAt = optLong("createdAt", 0L),
    updatedAt = optLong("updatedAt", 0L),
    deletedAt = if (isNull("deletedAt")) null else optLong("deletedAt")
)

class DriveSyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = runCatching {
        DriveSync.syncNow(applicationContext)
        Result.success()
    }.getOrElse { Result.retry() }
}
