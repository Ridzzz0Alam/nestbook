package com.binarynest.nestnotebook.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.binarynest.nestnotebook.MainActivity
import com.binarynest.nestnotebook.NestApp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.BackupUnreadableException
import com.binarynest.nestnotebook.core.DriveBackup
import com.binarynest.nestnotebook.core.DriveClient
import com.binarynest.nestnotebook.core.DriveException
import com.binarynest.nestnotebook.nest
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Backs up to Google Drive, or restores from it when given a copy. Carries on when the app is closed. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext.nest
    private val restoreFrom = params.inputData.getString(KEY_COPY)

    override suspend fun doWork(): Result = oneAtATime.withLock {
        withContext(Dispatchers.IO) {
            try {
                run()
            } finally {
                mutableProgress.value = null
            }
        }
    }

    private suspend fun run(): Result {
        val settings = app.settings
        val email = settings.backup.value.email ?: return Result.success()
        show("Connecting to Google Drive…")
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            // Not allowed from the background. The work still runs, with Android's normal time limit.
            Log.w(TAG, "Running without a foreground notification", e)
        }
        var token: String? = null
        try {
            token = when (val answer = DriveAuth.request(app, email)) {
                is DriveAuth.Answer.Token -> answer.value
                is DriveAuth.Answer.Ask -> return failed("Sign in to Google again to keep your backup going.")
            }
            val client = DriveClient(token)
            val backup = DriveBackup(client, settings.backupInstall, device)
            if (restoreFrom != null) restore(client, backup, restoreFrom) else backUp(backup)
            return Result.success()
        } catch (e: DriveException) {
            Log.w(TAG, "Drive refused: ${e.status} ${e.reason}")
            return when {
                e.signInNeeded -> {
                    // Usually an old token. Google gives a new one next time.
                    runCatching { token?.let { DriveAuth.forget(app, it) } }
                    later("Google didn't accept the sign-in. Try signing in again.")
                }
                e.full -> failed("Your Google storage is full. Make room in Google Drive, or your new recordings won't be backed up.")
                e.temporary -> later("Google Drive is busy. Notewren will try again.")
                else -> failed("Google Drive refused: ${e.message}")
            }
        } catch (e: BackupUnreadableException) {
            return failed(e.message.orEmpty())
        } catch (e: IOException) {
            Log.w(TAG, "Connection or storage problem", e)
            return later(
                if (app.repository.audioDir.usableSpace < LITTLE_SPACE) "This phone is almost full." else "The connection to Google Drive was lost.",
            )
        } catch (e: IllegalStateException) {
            if (e is CancellationException) throw e
            return failed(e.message ?: "The backup didn't work.")
        } catch (e: RuntimeException) {
            // For example a database error. Silence would look like a working backup.
            Log.e(TAG, "Unexpected problem", e)
            return failed("Something went wrong: ${e.message}")
        }
    }

    private fun backUp(backup: DriveBackup) {
        val repository = app.repository
        val file = File.createTempFile("backup", null, app.cacheDir)
        try {
            var rounds = 0
            do {
                val version = repository.version.value
                val removed = app.settings.removedAudio()
                backup.backUp(file, repository.writeBackup(file), repository.audioDir, removed, ::show)
                app.settings.forgetRemovedAudio(removed)
                // Something changed during a long upload, so take that along too.
            } while (repository.version.value != version && ++rounds < 3)
        } finally {
            file.delete()
        }
        app.settings.updateBackup { it.copy(lastAt = System.currentTimeMillis(), problem = null) }
        NotificationManagerCompat.from(app).cancel(PROBLEM_ID)
    }

    private fun restore(client: DriveClient, backup: DriveBackup, copy: String) {
        val repository = app.repository
        val file = File.createTempFile("restore", null, app.cacheDir)
        try {
            show("Downloading transcripts and notes…")
            client.download(copy, file) { stopIfAsked() }
            val lost = backup.fetchAudio(repository.missingAudio(file), repository.audioDir, ::show)
            show("Putting everything back…")
            val added = repository.restoreBackup(file)
            val text = if (added.notebooks + added.recordings + added.notes == 0) {
                "Everything in that backup was already on this phone."
            } else {
                "Restored ${count(added.notebooks, "notebook")}, ${count(added.recordings, "recording")} and ${count(added.notes, "note")}."
            }
            val missing = if (lost > 0) " The sound of ${count(lost, "recording")} was not in Drive." else ""
            app.settings.updateBackup { it.copy(restored = text + missing, problem = null) }
        } finally {
            file.delete()
        }
    }

    private fun count(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"

    private fun stopIfAsked() {
        if (isStopped) throw CancellationException("Stopped by Android or the person")
    }

    private fun show(text: String) {
        stopIfAsked()
        mutableProgress.value = text
    }

    /** Tries again by itself, and only bothers the person when it keeps going wrong. */
    private fun later(problem: String): Result {
        if (runAttemptCount < MAX_ATTEMPTS) return Result.retry()
        val last = app.settings.backup.value.lastAt
        return failed(problem, tell = restoreFrom != null || System.currentTimeMillis() - last > TimeUnit.DAYS.toMillis(3))
    }

    private fun failed(problem: String, tell: Boolean = true): Result {
        // Tell once, not every day.
        val known = app.settings.backup.value.problem == problem
        app.settings.updateBackup { it.copy(problem = problem) }
        if (tell && !known) notifyProblem(problem)
        return Result.failure()
    }

    private fun open() = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun notifyProblem(problem: String) {
        val notification = NotificationCompat.Builder(app, NestApp.CHANNEL_BACKUP_PROBLEM)
            .setSmallIcon(R.drawable.ic_notes)
            .setContentTitle(if (restoreFrom != null) "Restore didn't finish" else "Backup needs attention")
            .setContentText(problem)
            .setStyle(NotificationCompat.BigTextStyle().bigText(problem))
            .setContentIntent(open())
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(app).notify(PROBLEM_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications are off", e)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = NotificationCompat.Builder(app, NestApp.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notes)
            .setContentTitle(if (restoreFrom != null) "Restoring from Google Drive" else "Backing up to Google Drive")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setContentIntent(open())
            .build()
        return ForegroundInfo(RUNNING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val TAG = "BackupWorker"
        private const val KEY_COPY = "copy"
        private const val SOON = "backup-soon"
        private const val DAILY = "backup-daily"
        private const val NOW = "backup-now"
        private const val RUNNING_ID = 900
        private const val PROBLEM_ID = 901
        private const val MAX_ATTEMPTS = 5
        private const val LITTLE_SPACE = 50_000_000L

        private val oneAtATime = Mutex()
        private val mutableProgress = MutableStateFlow<String?>(null)

        val device: String get() = "${Build.MANUFACTURER} ${Build.MODEL}"

        /** What it is doing right now, or that it waits for a connection. Null when there is nothing to do. */
        fun status(context: Context): Flow<String?> =
            combine(mutableProgress, WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NOW), context.nest.settings.backup) { doing, work, state ->
                doing ?: when {
                    work.none { it.state == WorkInfo.State.ENQUEUED } -> null
                    work.any { it.runAttemptCount > 0 } -> "Trying again soon…"
                    state.wifiOnly -> "Waiting for Wi-Fi…"
                    else -> "Waiting for a connection…"
                }
            }

        private fun network(context: Context) = Constraints.Builder()
            .setRequiredNetworkType(if (context.nest.settings.backup.value.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()

        /** Backs up now, or restores [copy]. */
        fun now(context: Context, copy: String? = null) {
            val request = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInputData(workDataOf(KEY_COPY to copy))
                .setConstraints(network(context))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }

        /** After a change. Waits a little, so that a series of changes becomes one backup. */
        fun soon(context: Context) {
            if (context.nest.settings.backup.value.email == null) return
            val request = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInitialDelay(5, TimeUnit.MINUTES)
                .setConstraints(network(context))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.KEEP, request)
        }

        /** Once a day as well, for anything that was missed. Call again when a setting changes. */
        fun daily(context: Context) {
            val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).setConstraints(network(context)).build()
            WorkManager.getInstance(context).run {
                enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.UPDATE, request)
                cancelUniqueWork(SOON)
            }
            soon(context)
        }

        fun stop(context: Context) = WorkManager.getInstance(context).run {
            listOf(NOW, SOON, DAILY).forEach(::cancelUniqueWork)
        }
    }
}
