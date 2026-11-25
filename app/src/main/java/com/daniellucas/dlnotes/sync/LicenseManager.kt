package com.daniellucas.dlnotes.sync

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daniellucas.dlnotes.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

sealed class LicenseResult {
    data class Success(val email: String, val mode: String) : LicenseResult()
    data class Error(val message: String) : LicenseResult()
}

object LicenseManager {
    private const val PREFS = "dlnotes_license"
    private const val KEY_EMAIL = "license_email"
    private const val KEY_CODE = "license_code"
    private const val KEY_ACTIVE = "license_active"
    private const val OFFLINE_SECRET = "DLN_2026_OFFLINE_LICENSE_SECRET_KEY_V1"

    var unlockedState by mutableStateOf<Boolean?>(null)
        private set

    fun isLimitedMode(ctx: Context): Boolean {
        if (!BuildConfig.IS_LIMITED_TEST) return false
        val cached = unlockedState
        if (cached != null) return !cached
        val active = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ACTIVE, false)
        unlockedState = active
        return !active
    }

    fun getActivatedEmail(ctx: Context): String? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (p.getBoolean(KEY_ACTIVE, false)) p.getString(KEY_EMAIL, null) else null
    }

    fun deactivate(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        unlockedState = false
        syncLauncherAlias(ctx)
    }

    fun syncLauncherAlias(ctx: Context) {
        if (!BuildConfig.IS_LIMITED_TEST) return
        val pm = ctx.packageManager
        val activated = !isLimitedMode(ctx)
        val fullComp = android.content.ComponentName(ctx.packageName, "com.daniellucas.dlnotes.LauncherFull")
        val testComp = android.content.ComponentName(ctx.packageName, "com.daniellucas.dlnotes.LauncherTest")
        val targetFull = if (activated) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val targetTest = if (activated) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        runCatching {
            if (pm.getComponentEnabledSetting(fullComp) != targetFull) {
                pm.setComponentEnabledSetting(fullComp, targetFull, android.content.pm.PackageManager.DONT_KILL_APP)
            }
            if (pm.getComponentEnabledSetting(testComp) != targetTest) {
                pm.setComponentEnabledSetting(testComp, targetTest, android.content.pm.PackageManager.DONT_KILL_APP)
            }
        }
    }

    @SuppressLint("HardwareIds")
    fun getDeviceId(ctx: Context): String {
        return Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown-device"
    }

    /** Gera o código individual esperado para o e-mail (para validação offline / fallback). */
    fun computeOfflineCode(email: String): String {
        val normalized = email.trim().lowercase()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(OFFLINE_SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(normalized.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(it) }.take(12)
        return "DLN-${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
    }

    suspend fun activate(ctx: Context, rawEmail: String, rawCode: String): LicenseResult = withContext(Dispatchers.IO) {
        val email = rawEmail.trim().lowercase()
        val code = rawCode.trim()
        if (!email.contains("@") || !email.contains(".")) {
            return@withContext LicenseResult.Error("Informe um e-mail válido.")
        }
        if (code.length < 4) {
            return@withContext LicenseResult.Error("Código de ativação inválido.")
        }

        val serverUrl = BuildConfig.LICENSE_SERVER_URL.trim()
        val serverKey = BuildConfig.LICENSE_SERVER_KEY.trim()
        if (serverUrl.isNotBlank()) {
            // Validação Online via API REST (Supabase / servidor próprio)
            val online = validateOnline(ctx, serverUrl, serverKey, email, code)
            if (online is LicenseResult.Success) {
                saveActivated(ctx, email, code)
                return@withContext online
            } else if (online is LicenseResult.Error) {
                return@withContext online
            }
        }

        // Validação Offline individual por e-mail (HMAC-SHA256)
        val expected = computeOfflineCode(email)
        if (code.uppercase() == expected) {
            saveActivated(ctx, email, code.uppercase())
            LicenseResult.Success(email, "offline")
        } else {
            LicenseResult.Error("Código não corresponde a este e-mail.")
        }
    }

    private fun saveActivated(ctx: Context, email: String, code: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_EMAIL, email)
            .putString(KEY_CODE, code)
            .putBoolean(KEY_ACTIVE, true)
            .apply()
        unlockedState = true
        syncLauncherAlias(ctx)
    }

    private fun validateOnline(
        ctx: Context,
        baseUrl: String,
        apiKey: String,
        email: String,
        code: String,
    ): LicenseResult {
        return runCatching {
            val encodedEmail = URLEncoder.encode(email, "UTF-8")
            val encodedCode = URLEncoder.encode(code, "UTF-8")
            val queryUrl = "${baseUrl.trimEnd('/')}/rest/v1/licenses?email=ilike.$encodedEmail&code=ilike.$encodedCode&select=*"
            val conn = (URL(queryUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("apikey", apiKey)
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            if (conn.responseCode !in 200..299) {
                return@runCatching LicenseResult.Error("Erro no servidor de licenças (HTTP ${conn.responseCode}).")
            }
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            if (arr.length() == 0) {
                return@runCatching LicenseResult.Error("E-mail ou código não encontrado.")
            }
            val row = arr.getJSONObject(0)
            if (!row.optBoolean("active", false)) {
                return@runCatching LicenseResult.Error("Esta licença foi desativada.")
            }
            val maxDevices = row.optInt("max_devices", 2)
            val devArr = row.optJSONArray("devices") ?: JSONArray()
            val devices = (0 until devArr.length()).map { devArr.getString(it) }.toMutableList()
            val myDevice = getDeviceId(ctx)
            if (myDevice !in devices) {
                if (devices.size >= maxDevices) {
                    return@runCatching LicenseResult.Error("Limite de $maxDevices dispositivo(s) atingido para este código.")
                }
                devices.add(myDevice)
                val patchUrl = "${baseUrl.trimEnd('/')}/rest/v1/licenses?id=eq.${row.getLong("id")}"
                val patchConn = (URL(patchUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PATCH"
                    doOutput = true
                    setRequestProperty("apikey", apiKey)
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject().put("devices", JSONArray(devices)).toString()
                patchConn.outputStream.use { it.write(payload.toByteArray()) }
                patchConn.responseCode
            }
            LicenseResult.Success(email, "online")
        }.getOrElse {
            LicenseResult.Error("Sem conexão para validar licença: ${it.localizedMessage}")
        }
    }
}

@Composable
fun ActivateLicenseDialog(
    initialEmail: String = "",
    onActivated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(initialEmail) }
    var code by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("Ativar Licença por E-mail", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Informe seu e-mail e o código individual recebido para liberar todos os recursos do DL Notes.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Seu e-mail (ex: nome@gmail.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; errorMsg = null },
                    label = { Text("Código de ativação") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !loading && email.isNotBlank() && code.isNotBlank(),
                onClick = {
                    loading = true
                    errorMsg = null
                    scope.launch {
                        when (val res = LicenseManager.activate(ctx, email, code)) {
                            is LicenseResult.Success -> {
                                loading = false
                                onActivated()
                            }
                            is LicenseResult.Error -> {
                                loading = false
                                errorMsg = res.message
                            }
                        }
                    }
                }
            ) {
                Text(if (loading) "Validando..." else "Ativar")
            }
        },
        dismissButton = {
            if (!loading) TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
