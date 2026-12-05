package com.daniellucas.dlnotes.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.daniellucas.dlnotes.MainActivity
import java.util.concurrent.TimeUnit

private const val REVIEW_CHANNEL_ID = "dlnotes_review_reminders"

class ReviewReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val noteId = inputData.getString("note_id").orEmpty()
        val noteTitle = inputData.getString("note_title").orEmpty().ifBlank { "Sua nota" }
        val days = inputData.getInt("days", 1)
        val ctx = applicationContext

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return Result.success()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                REVIEW_CHANNEL_ID,
                "Lembretes de Revisão Espaçada",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notificações da curva do esquecimento (1, 3, 7, 15 e 30 dias)"
            }
            nm.createNotificationChannel(ch)
        }

        val launchIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_note_id", noteId)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            noteId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(ctx, REVIEW_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Hora de revisar ($days ${if (days == 1) "dia" else "dias"})")
            .setContentText(noteTitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText("Revisão espaçada agendada para: $noteTitle. Toque para abrir no DL Notes."))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        nm.notify((noteId.hashCode() xor days), notification)
        return Result.success()
    }
}

object ReviewReminderScheduler {
    fun schedule(ctx: Context, noteId: String, noteTitle: String, days: Int) {
        val data = Data.Builder()
            .putString("note_id", noteId)
            .putString("note_title", noteTitle)
            .putInt("days", days)
            .build()
        val req = OneTimeWorkRequestBuilder<ReviewReminderWorker>()
            .setInitialDelay(days.toLong().coerceAtLeast(1L), TimeUnit.DAYS)
            .setInputData(data)
            .addTag("review_${noteId}_$days")
            .build()
        WorkManager.getInstance(ctx).enqueue(req)
    }
}
