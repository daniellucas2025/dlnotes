package com.daniellucas.dlnotes.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.daniellucas.dlnotes.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val changelog: String,
    val apkUrl: String,
    val mandatory: Boolean = false,
)

object AppUpdater {
    fun getManifestUrl(@Suppress("UNUSED_PARAMETER") ctx: Context): String = BuildConfig.UPDATE_MANIFEST_URL

    suspend fun checkForUpdate(ctx: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val urlStr = getManifestUrl(ctx)
        if (urlStr.isBlank()) return@withContext null
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "DLNotes-Android/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val remoteCode = json.optInt("versionCode", 0)
            if (remoteCode <= BuildConfig.VERSION_CODE) return@runCatching null
            val apkUrl = if (BuildConfig.IS_LIMITED_TEST) {
                json.optString("apkLimitedUrl").ifBlank { json.optString("apkUrl") }
            } else {
                json.optString("apkFullUrl").ifBlank { json.optString("apkUrl") }
            }
            if (apkUrl.isBlank()) return@runCatching null
            AppUpdateInfo(
                versionCode = remoteCode,
                versionName = json.optString("versionName", remoteCode.toString()),
                changelog = json.optString("changelog", "Melhorias e correções."),
                apkUrl = apkUrl,
                mandatory = json.optBoolean("mandatory", false),
            )
        }.getOrNull()
    }

    suspend fun downloadAndInstall(
        ctx: Context,
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${ctx.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { ctx.startActivity(intent) }
            onError("Ative 'Permitir desta fonte' e toque em Atualizar novamente.")
            return
        }

        val apkFile = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(dir, "dlnotes-${info.versionName}.apk")
                val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                if (conn.responseCode !in 200..299) {
                    error("HTTP ${conn.responseCode}")
                }
                val total = conn.contentLengthLong.coerceAtLeast(1L)
                var downloaded = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                outFile
            }.getOrElse {
                withContext(Dispatchers.Main) { onError("Falha ao baixar: ${it.localizedMessage}") }
                null
            }
        } ?: return

        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { ctx.startActivity(installIntent) }.onFailure {
            onError("Não foi possível abrir o instalador de pacotes neste aparelho.")
        }
    }
}

@Composable
fun UpdatePromptDialog(
    info: AppUpdateInfo,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!info.mandatory && !downloading) onDismiss() },
        title = { Text("Nova versão ${info.versionName} disponível", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Novidades desta versão:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        info.changelog,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                if (downloading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("Baixando atualização... ${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                }
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !downloading,
                onClick = {
                    downloading = true
                    errorMsg = null
                    scope.launch {
                        AppUpdater.downloadAndInstall(
                            ctx = ctx,
                            info = info,
                            onProgress = { progress = it },
                            onError = { msg ->
                                downloading = false
                                errorMsg = msg
                            }
                        )
                    }
                }
            ) { Text("Atualizar agora") }
        },
        dismissButton = if (!info.mandatory && !downloading) {
            { TextButton(onClick = onDismiss) { Text("Depois") } }
        } else null
    )
}
