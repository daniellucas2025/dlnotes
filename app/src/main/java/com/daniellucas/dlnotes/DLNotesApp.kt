package com.daniellucas.dlnotes

import android.app.Application
import androidx.work.*
import com.daniellucas.dlnotes.data.NotesDb
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class DLNotesApp : Application() {
    val db by lazy { NotesDb.get(this) }

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "purge-trash", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PurgeTrashWorker>(1, TimeUnit.DAYS).build()
        )
    }
}

/** Remove definitivamente notas na lixeira há mais de 30 dias. */
class PurgeTrashWorker(ctx: android.content.Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val days = com.daniellucas.dlnotes.data.SettingsRepo(applicationContext).flow.first().trashDays
        if (days > 0) {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
            val db = NotesDb.get(applicationContext)
            db.notes().purgeTrash(cutoff)
            db.folders().purgeTrash(cutoff)
        }
        return Result.success()
    }
}
