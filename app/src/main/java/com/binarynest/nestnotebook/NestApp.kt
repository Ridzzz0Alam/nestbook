package com.binarynest.nestnotebook

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import com.binarynest.nestnotebook.ai.AiJobs
import com.binarynest.nestnotebook.ai.Spending
import com.binarynest.nestnotebook.data.Repository
import com.binarynest.nestnotebook.data.Settings
import com.binarynest.nestnotebook.drive.BackupWorker
import com.binarynest.nestnotebook.record.AudioFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class NestApp : Application() {
    /** For work that must outlive a screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repository by lazy { Repository(this) }
    val settings by lazy { Settings(this) }
    val aiJobs by lazy { AiJobs(this) }
    val spending by lazy { Spending(this) }

    /** Sound files another app shared with this one, waiting for the person to choose a notebook. */
    val shared = MutableStateFlow<List<Uri>>(emptyList())

    /** The recording whose notification was tapped, until it is shown. */
    val opening = MutableStateFlow<Long?>(null)

    override fun onCreate() {
        super.onCreate()
        val notifications = getSystemService(NotificationManager::class.java)
        // Some phones keep notifications of low importance off the lock screen, where "I'm lost" is needed most.
        // Android doesn't let an app raise the importance of a channel, so this one replaces the first.
        notifications.deleteNotificationChannel("recording")
        notifications.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_RECORDING, "Recording", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
                NotificationChannel(CHANNEL_READY, "Transcript ready", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_BACKUP, "Backup", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_BACKUP_PROBLEM, "Backup problems", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_TRANSCRIPTION, "Transcription", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_SPENDING, "Spending", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
        repository.onAudioRemoved = settings::rememberRemovedAudio
        // Nothing can be recording yet in a new process, so these were cut off by a crash or a flat battery.
        recovery = scope.launch(Dispatchers.IO) {
            repository.unfinishedRecordings().forEach { AudioFiles.finish(repository, it) }
            repository.purgeTrash(settings.trashDays)
            spending.notifyIfNeeded()
        }
        scope.launch {
            repository.version.drop(1).collectLatest {
                delay(5_000)
                BackupWorker.soon(this@NestApp)
            }
        }
    }

    /** The recorder waits for this, so that recovery can't mistake a new recording for an old one. */
    lateinit var recovery: Job
        private set

    companion object {
        const val CHANNEL_RECORDING = "recording_silent"
        const val CHANNEL_BACKUP = "backup"
        const val CHANNEL_BACKUP_PROBLEM = "backup_problem"
        const val CHANNEL_READY = "ready"
        const val CHANNEL_TRANSCRIPTION = "transcription"
        const val CHANNEL_SPENDING = "spending"
    }
}

val Context.nest: NestApp get() = applicationContext as NestApp
