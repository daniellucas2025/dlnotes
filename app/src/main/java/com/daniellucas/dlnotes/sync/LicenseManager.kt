package com.daniellucas.dlnotes.sync

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
                sendDailyUsagePing(ctx, force = true)
                return@withContext online
            } else if (online is LicenseResult.Error) {
                return@withContext online
            }
        }

        // Validação Offline individual por e-mail (HMAC-SHA256)
        val expected = computeOfflineCode(email)
        if (code.uppercase() == expected) {
            saveActivated(ctx, email, code.uppercase())
            sendDailyUsagePing(ctx, force = true)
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

    /**
     * Envia um ping anônimo leve (1x por dia) ao Supabase para contabilizar aparelhos ativos
     * (inclusive na versão Teste) usando o mesmo device_id do LicenseManager.
     */
    suspend fun sendDailyUsagePing(ctx: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = BuildConfig.LICENSE_SERVER_URL.trim().trimEnd('/')
            val apiKey = BuildConfig.LICENSE_SERVER_KEY.trim()
            if (baseUrl.isBlank() || apiKey.isBlank()) return@runCatching

            val prefs = ctx.getSharedPreferences("dlnotes_telemetry_prefs", Context.MODE_PRIVATE)
            val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val isActivated = !isLimitedMode(ctx)
            val pingSignature = "$todayKey|${BuildConfig.VERSION_NAME}|$isActivated"
            if (!force && prefs.getString("last_ping_sig", "") == pingSignature) return@runCatching

            val isTablet = ctx.resources.configuration.smallestScreenWidthDp >= 600
            val payload = JSONObject().apply {
                put("p_device_id", getDeviceId(ctx))
                put("p_app_version", BuildConfig.VERSION_NAME)
                put("p_edition", if (BuildConfig.IS_LIMITED_TEST) "teste" else "completo")
                put("p_is_activated", isActivated)
                put("p_device_type", if (isTablet) "tablet" else "celular")
            }.toString()

            val conn = (URL("$baseUrl/rest/v1/rpc/record_app_ping").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("apikey", apiKey)
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                prefs.edit().putString("last_ping_sig", pingSignature).apply()
            }
        }
    }

    private fun validateOnline(
        ctx: Context,
        baseUrl: String,
        apiKey: String,
        email: String,
        code: String,
    ): LicenseResult {
        val myDevice = getDeviceId(ctx)
        // 1) Tenta RPC segura no Supabase (/rest/v1/rpc/activate_license) — tabela trancada por RLS
        val rpcRes = runCatching {
            val rpcUrl = "${baseUrl.trimEnd('/')}/rest/v1/rpc/activate_license"
            val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("apikey", apiKey)
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = JSONObject()
                .put("p_email", email)
                .put("p_code", code)
                .put("p_device_id", myDevice)
                .toString()
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            if (status == 404) return@runCatching null // RPC ainda não instalada -> usa fallback abaixo
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                return@runCatching LicenseResult.Error("Erro no servidor de licenças (HTTP $status).")
            }
            val obj = JSONObject(text)
            if (obj.optBoolean("ok", false)) {
                LicenseResult.Success(email, "online_rpc")
            } else {
                LicenseResult.Error(obj.optString("message", "E-mail ou código inválido."))
            }
        }.getOrNull()
        if (rpcRes != null) return rpcRes

        // 2) Fallback compatível com tabela licenses direta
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
fun LicenseContactAndComparisonSection(
    prefillEmail: String = "",
    modifier: Modifier = Modifier,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showCompare by remember { mutableStateOf(false) }

    fun openUrl(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Beta vs. Versão Completa", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(
                        onClick = { showCompare = !showCompare },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(24.dp)
                    ) {
                        Text(if (showCompare) "Ocultar" else "Ver o que libera", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (showCompare) {
                    Text(
                        "• Notas e cadernos ilimitados (Beta: até 3 notas)\n" +
                            "• Todos os adesivos, capas e carimbos liberados\n" +
                            "• Exportação em PDF e pacotes sem restrições\n" +
                            "• Sincronização completa e atualizações prioritárias",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text(
            "Ainda não tem sua chave? Solicite acesso completo:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val emailPart = if (prefillEmail.isNotBlank()) " Meu e-mail: $prefillEmail" else ""
                    val msg = URLEncoder.encode(
                        "Olá! Testei o DL Notes Beta e gostaria de adquirir a chave de acesso completo.$emailPart",
                        "UTF-8"
                    )
                    openUrl("https://wa.me/5588997774322?text=$msg")
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("WhatsApp", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { openUrl("https://t.me/dlconcurseiro") },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("Telegram", style = MaterialTheme.typography.labelMedium)
            }
        }
        TextButton(
            onClick = { openUrl("https://daniellucas2025.github.io/#dlnotes") },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ver página do DL Notes (daniellucas2025.github.io)", style = MaterialTheme.typography.labelSmall)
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                HorizontalDivider(Modifier.padding(vertical = 2.dp))
                LicenseContactAndComparisonSection(prefillEmail = email.trim())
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
