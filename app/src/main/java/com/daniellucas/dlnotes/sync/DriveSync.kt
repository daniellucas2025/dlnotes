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
    val remoteNotesUpdatedTick = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val syncMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedTokenAtMs: Long = 0L

    private data class RemoteFileMeta(
        val id: String,
        val modifiedTime: String,
        val md5Checksum: String,
    )

    sealed class AuthOutcome {
        data class Ready(val email: String?, val token: String) : AuthOutcome()
        data class NeedsConsent(val pendingIntent: PendingIntent) : AuthOutcome()
    }

    /** Solicita acesso direto à pasta privada do Drive + e-mail da conta em uma única tela do Google. */
    suspend fun signInAndAuthorize(activity: Activity): AuthOutcome {
        val auth = authorizeDrive(activity)
        val pending = auth.pendingIntent
        val token = auth.accessToken
        return when {
            auth.hasResolution() && pending != null -> AuthOutcome.NeedsConsent(pending)
            !token.isNullOrBlank() -> {
                val email = auth.toGoogleSignInAccount()?.email ?: fetchEmail(token)
                AuthOutcome.Ready(email, token)
            }
            else -> error("Não foi possível obter autorização da Conta Google. Tente novamente.")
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
        cachedToken = null
        cachedTokenAtMs = 0L
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
    }

    private suspend fun getValidToken(ctx: Context, forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        val existing = cachedToken
        if (!forceRefresh && !existing.isNullOrBlank() && (now - cachedTokenAtMs) < 10 * 60_000L) {
            return existing
        }
        val auth = authorizeDrive(ctx)
        if (auth.hasResolution() || auth.accessToken.isNullOrBlank()) {
            cachedToken = null
            cachedTokenAtMs = 0L
            error("Autorização do Google Drive expirada. Conecte novamente nas Configurações.")
        }
        val token = auth.accessToken ?: error("Autorização do Google Drive expirada. Conecte novamente nas Configurações.")
        cachedToken = token
        cachedTokenAtMs = now
        return token
    }

    /** Sincroniza notas e pastas com `appDataFolder` no Google Drive em poucos segundos (cache de metadados + hash determinístico). */
    suspend fun syncNow(ctx: Context, forceFullMediaCheck: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!syncMutex.tryLock()) {
            // Já existe uma sincronização em andamento: retorna contagem atual sem duplicar tráfego
            return@withContext NotesDb.get(ctx).notes().all().count { it.deletedAt == null }
        }
        syncProgress.value = 10
        try {
            var token = getValidToken(ctx)
            val db = NotesDb.get(ctx)
            val prefs = ctx.getSharedPreferences("dlnotes_sync_meta", Context.MODE_PRIVATE)

            val cachedBackupId = prefs.getString("backup_file_id", "") ?: ""
            val remoteMeta = try {
                fetchBackupMetaFast(token, cachedBackupId)
            } catch (e: Exception) {
                if (e.message?.contains("401") == true) {
                    token = getValidToken(ctx, forceRefresh = true)
                    fetchBackupMetaFast(token, cachedBackupId)
                } else throw e
            }
            if (remoteMeta != null && remoteMeta.id != cachedBackupId) {
                prefs.edit().putString("backup_file_id", remoteMeta.id).apply()
            }

            val lastRemoteMod = prefs.getString("last_remote_mod", "") ?: ""
            val lastRemoteMd5 = prefs.getString("last_remote_md5", "") ?: ""
            val remoteChanged = remoteMeta != null && (
                remoteMeta.modifiedTime != lastRemoteMod ||
                    (remoteMeta.md5Checksum.isNotBlank() && remoteMeta.md5Checksum != lastRemoteMd5)
                )

            val localFolders = db.folders().all().associateBy { it.id }.toMutableMap()
            val localNotes = db.notes().all().associateBy { it.id }.toMutableMap()

            // Baixa o backup remoto SOMENTE se outro aparelho realmente alterou o arquivo no Drive
            if (remoteMeta != null && remoteChanged) {
                syncProgress.value = 25
                val remote = downloadJson(token, remoteMeta.id)
                val rf = remote.optJSONArray("folders") ?: JSONArray()
                for (i in 0 until rf.length()) {
                    val f = rf.getJSONObject(i).toFolder()
                    val cur = localFolders[f.id]
                    if (cur == null || f.updatedAt > cur.updatedAt) {
                        db.folders().upsert(f); localFolders[f.id] = f
                    }
                }
                val rn = remote.optJSONArray("notes") ?: JSONArray()
                var anyNoteUpdated = false
                for (i in 0 until rn.length()) {
                    val n = rn.getJSONObject(i).toNote()
                    val cur = localNotes[n.id]
                    if (cur == null || n.updatedAt > cur.updatedAt) {
                        if (cur != null && cur.deletedAt == null && (cur.content != n.content || cur.strokes != n.strokes || cur.attachments != n.attachments)) {
                            com.daniellucas.dlnotes.data.NoteVersionHistoryStore.recordIfChanged(ctx, cur, force = true)
                        }
                        db.notes().upsert(n); localNotes[n.id] = n
                        anyNoteUpdated = true
                    }
                }
                if (anyNoteUpdated) {
                    remoteNotesUpdatedTick.value = System.currentTimeMillis()
                }
            }
            syncProgress.value = 40

            // Hash determinístico SEM syncedAt: evita reenvios desnecessários quando nada mudou localmente
            val foldersArr = JSONArray().apply {
                localFolders.values.sortedBy { it.id }.forEach { f ->
                    val clean = if (f.deletedAt != null && f.deletedAt < 0L) f.copy(name = "") else f
                    put(clean.toJson())
                }
            }
            val notesArr = JSONArray().apply {
                localNotes.values.sortedBy { it.id }.forEach { n ->
                    val clean = if (n.deletedAt != null && n.deletedAt < 0L) {
                        n.copy(title = "", content = "", plain = "", strokes = "", attachments = "", mindMapData = "", coverImage = "", tags = "")
                    } else n
                    put(clean.toJson())
                }
            }
            val deterministicBody = "${foldersArr}|${notesArr}"
            val payloadHash = sha256Hex(deterministicBody)
            val lastHash = prefs.getString("last_backup_hash", "") ?: ""

            var uploaded = false
            if (remoteMeta == null || payloadHash != lastHash) {
                val payload = JSONObject().apply {
                    put("version", 1)
                    put("syncedAt", System.currentTimeMillis())
                    put("folders", foldersArr)
                    put("notes", notesArr)
                }.toString()
                val updatedMeta = if (remoteMeta == null) {
                    createBackupFile(token, payload)
                } else {
                    updateBackupFile(token, remoteMeta.id, payload)
                }
                prefs.edit()
                    .putString("last_backup_hash", payloadHash)
                    .putString("backup_file_id", updatedMeta?.id ?: remoteMeta?.id ?: cachedBackupId)
                    .putString("last_remote_mod", updatedMeta?.modifiedTime ?: lastRemoteMod)
                    .putString("last_remote_md5", updatedMeta?.md5Checksum ?: lastRemoteMd5)
                    .apply()
                uploaded = true
            } else if (remoteChanged) {
                prefs.edit()
                    .putString("last_remote_mod", remoteMeta.modifiedTime)
                    .putString("last_remote_md5", remoteMeta.md5Checksum)
                    .apply()
            }
            syncProgress.value = 60

            // Sincroniza mídia (PDFs/imagens/áudios/capas) SOMENTE quando algum arquivo de mídia mudou ou falta localmente
            val localMediaKeys = collectReferencedLocalFiles(ctx, localNotes.values)
            val anyMediaMissingLocally = localMediaKeys.values.any { !it.exists() }
            val mediaManifestHash = sha256Hex(localMediaKeys.entries.sortedBy { it.key }.joinToString("|") { (k, f) ->
                "$k:${if (f.exists()) f.length() else -1L}"
            })
            val lastMediaHash = prefs.getString("last_media_hash", "") ?: ""
            if (forceFullMediaCheck || anyMediaMissingLocally || mediaManifestHash != lastMediaHash) {
                runCatching { syncMediaFiles(ctx, token, localNotes.values) }
                prefs.edit().putString("last_media_hash", mediaManifestHash).apply()
                mediaSyncTick.value = System.currentTimeMillis()
            }
            syncProgress.value = 100

            if (remoteChanged || uploaded) {
                val repo = SettingsRepo(ctx)
                repo.update(repo.flow.first().copy(lastSyncAt = System.currentTimeMillis()))
            }
            localNotes.values.count { it.deletedAt == null }
        } finally {
            syncProgress.value = null
            syncMutex.unlock()
        }
    }

    private fun sha256Hex(input: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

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

    private fun findBackupFileMeta(token: String): RemoteFileMeta? {
        val q = "name%3D%27$BACKUP_NAME%27%20or%20name%3D%27$LEGACY_BACKUP_NAME%27"
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id,name,modifiedTime,md5Checksum)"
        val body = http(url, "GET", token)
        val files = JSONObject(body).optJSONArray("files") ?: return null
        var fallback: RemoteFileMeta? = null
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val meta = RemoteFileMeta(
                id = f.getString("id"),
                modifiedTime = f.optString("modifiedTime", ""),
                md5Checksum = f.optString("md5Checksum", ""),
            )
            if (f.optString("name") == BACKUP_NAME) return meta
            if (fallback == null) fallback = meta
        }
        return fallback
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

    private fun fetchBackupMetaFast(token: String, cachedId: String): RemoteFileMeta? {
        if (cachedId.isNotBlank()) {
            val direct = runCatching {
                val resp = http(
                    "https://www.googleapis.com/drive/v3/files/$cachedId?fields=id,modifiedTime,md5Checksum,trashed",
                    "GET",
                    token
                )
                val o = JSONObject(resp)
                if (o.optBoolean("trashed", false)) null
                else RemoteFileMeta(o.getString("id"), o.optString("modifiedTime", ""), o.optString("md5Checksum", ""))
            }.getOrElse { e ->
                if (e.message?.contains("401") == true) throw e
                null
            }
            if (direct != null) return direct
        }
        return findBackupFileMeta(token)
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

    private fun createBackupFile(token: String, json: String): RemoteFileMeta? {
        val boundary = "dlnotes_${System.currentTimeMillis()}"
        val meta = """{"name":"$BACKUP_NAME","parents":["appDataFolder"]}"""
        val gz = gzipBytes(json)
        val head = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: application/gzip\r\n\r\n").toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        val payloadBytes = head + gz + tail
        val resp = httpBytes(
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,modifiedTime,md5Checksum",
            "POST",
            token,
            contentType = "multipart/related; boundary=$boundary",
            body = payloadBytes,
        )
        return runCatching {
            val o = JSONObject(resp)
            RemoteFileMeta(o.getString("id"), o.optString("modifiedTime", ""), o.optString("md5Checksum", ""))
        }.getOrNull()
    }

    private fun updateBackupFile(token: String, fileId: String, json: String): RemoteFileMeta? {
        val gz = gzipBytes(json)
        val resp = httpBytes(
            "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media&fields=id,modifiedTime,md5Checksum",
            "PATCH",
            token,
            contentType = "application/gzip",
            body = gz,
        )
        return runCatching {
            val o = JSONObject(resp)
            RemoteFileMeta(o.optString("id", fileId), o.optString("modifiedTime", ""), o.optString("md5Checksum", ""))
        }.getOrNull()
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

    private fun syncMediaFiles(ctx: Context, token: String, notes: Collection<Note>) {
        val remoteFiles = listAppDataFiles(token) // remoteName -> fileId
        val localFiles = collectReferencedLocalFiles(ctx, notes) // remoteKey ("attachments/x" or "covers/x") -> File
        val referencedRemoteNames = localFiles.keys.map { "media_${it.replace('/', '_')}" }.toSet()
        val orphanedIds = remoteFiles.filterKeys { it.startsWith("media_") && it !in referencedRemoteNames }.values.toList()
        val pending = localFiles.entries.filter { (remoteKey, file) ->
            val remoteName = "media_${remoteKey.replace('/', '_')}"
            val existingId = remoteFiles[remoteName]
            (file.exists() && file.length() > 0L && existingId == null) || (!file.exists() && existingId != null)
        }
        val total = (pending.size + orphanedIds.size).coerceAtLeast(1)
        var done = 0
        pending.forEach { (remoteKey, file) ->
            val remoteName = "media_${remoteKey.replace('/', '_')}"
            val existingId = remoteFiles[remoteName]
            if (file.exists() && file.length() > 0L && existingId == null) {
                uploadBinaryFile(token, remoteName, file)
            } else if (!file.exists() && existingId != null) {
                file.parentFile?.mkdirs()
                downloadBinaryFile(token, existingId, file)
                mediaSyncTick.value = System.currentTimeMillis()
            }
            done++
            syncProgress.value = (45 + (done * 50) / total).coerceIn(45, 95)
        }
        // Remove da nuvem anexos/PDFs de notas excluídas definitivamente da lixeira
        orphanedIds.forEach { fileId ->
            runCatching { http("https://www.googleapis.com/drive/v3/files/$fileId", "DELETE", token) }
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

    private fun listAppDataFiles(token: String): Map<String, String> {
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&pageSize=1000&fields=files(id,name)"
        val body = http(url, "GET", token)
        val arr = JSONObject(body).optJSONArray("files") ?: return emptyMap()
        val out = hashMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            out[f.getString("name")] = f.getString("id")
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

    private fun downloadBinaryFile(token: String, fileId: String, dest: java.io.File) {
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
        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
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
