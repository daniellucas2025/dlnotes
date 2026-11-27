package com.daniellucas.dlnotes.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

private const val LOCK_PREFS = "dlnotes_security"
private const val KEY_LOCK_HASH = "note_lock_hash"

private fun hashLockPassword(password: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(password.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

fun hasNoteLockPassword(ctx: Context): Boolean =
    !ctx.getSharedPreferences(LOCK_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_LOCK_HASH, null).isNullOrBlank()

fun saveNoteLockPassword(ctx: Context, password: String) {
    ctx.getSharedPreferences(LOCK_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_LOCK_HASH, hashLockPassword(password))
        .apply()
}

fun verifyNoteLockPassword(ctx: Context, password: String): Boolean {
    val saved = ctx.getSharedPreferences(LOCK_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_LOCK_HASH, null) ?: return false
    return saved == hashLockPassword(password)
}

@Composable
fun CreateNotePasswordDialog(
    onCreated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Criar senha para notas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Defina uma senha para proteger e abrir suas notas bloqueadas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; error = null },
                    label = { Text("Nova senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    label = { Text("Confirmar senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    pass.length < 4 -> error = "Use pelo menos 4 caracteres."
                    pass != confirm -> error = "As senhas não conferem."
                    else -> {
                        saveNoteLockPassword(ctx, pass)
                        onCreated()
                    }
                }
            }) { Text("Salvar e bloquear") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun VerifyNotePasswordDialog(
    title: String = "Nota bloqueada",
    confirmLabel: String = "Desbloquear",
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Digite a senha criada para acessar esta nota.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; error = null },
                    label = { Text("Senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (verifyNoteLockPassword(ctx, pass)) {
                    onVerified()
                } else {
                    error = "Senha incorreta."
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ChangeOrRecoverNotePasswordDialog(
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var currentPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var recoveredViaDevice by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val km = remember { ctx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager }
    val deviceSecure = remember { km?.isDeviceSecure == true }
    val deviceAuthLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            recoveredViaDevice = true
            error = null
        } else {
            error = "Autenticação do aparelho cancelada."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (recoveredViaDevice) "Redefinir senha" else "Alterar senha das notas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!recoveredViaDevice) {
                    OutlinedTextField(
                        value = currentPass,
                        onValueChange = { currentPass = it; error = null },
                        label = { Text("Senha atual") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (deviceSecure) {
                        TextButton(
                            onClick = {
                                @Suppress("DEPRECATION")
                                val intent = km?.createConfirmDeviceCredentialIntent(
                                    "DL Notes",
                                    "Confirme sua identidade para redefinir a senha das notas"
                                )
                                if (intent != null) deviceAuthLauncher.launch(intent)
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text("Esqueci a senha (usar PIN/Biometria do aparelho)", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                } else {
                    Text(
                        "Identidade confirmada! Defina sua nova senha abaixo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it; error = null },
                    label = { Text("Nova senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = { confirmPass = it; error = null },
                    label = { Text("Confirmar nova senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !recoveredViaDevice && !verifyNoteLockPassword(ctx, currentPass) -> error = "Senha atual incorreta."
                    newPass.length < 4 -> error = "Use pelo menos 4 caracteres na nova senha."
                    newPass != confirmPass -> error = "As novas senhas não conferem."
                    else -> {
                        saveNoteLockPassword(ctx, newPass)
                        onChanged()
                    }
                }
            }) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
