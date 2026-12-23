package com.binarynest.nestnotebook.ui

import android.app.Activity
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.core.BackupCopy
import com.binarynest.nestnotebook.core.DriveBackup
import com.binarynest.nestnotebook.core.DriveClient
import com.binarynest.nestnotebook.core.DriveException
import com.binarynest.nestnotebook.drive.BackupWorker
import com.binarynest.nestnotebook.drive.DriveAuth
import com.binarynest.nestnotebook.nest
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BackupPage(nav: Navigator) {
    val context = LocalContext.current
    val app = context.nest
    val settings = app.settings
    val scope = rememberCoroutineScope()
    val state by settings.backup.collectAsStateWithLifecycle()
    val statusFlow = remember { BackupWorker.status(app) }
    val status by statusFlow.collectAsStateWithLifecycle(null)
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var copies by remember { mutableStateOf<List<BackupCopy>?>(null) }
    var restoring by remember { mutableStateOf<BackupCopy?>(null) }
    var stopping by remember { mutableStateOf(false) }

    fun attempt(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w("BackupPage", "No connection", e)
                error = "No answer from Google. Check your connection and try again."
            } catch (e: DriveException) {
                error = "Google Drive refused: ${e.message}"
            } catch (e: IllegalStateException) {
                error = e.message
            } finally {
                busy = null
            }
        }
    }

    suspend fun findCopies(token: String) = withContext(Dispatchers.IO) {
        DriveBackup(DriveClient(token), settings.backupInstall, BackupWorker.device).copies()
    }

    suspend fun connected(token: String) {
        val email = withContext(Dispatchers.IO) { DriveClient(token).email() }
        check(email.isNotEmpty()) { "Google didn't say which account this is. Try again." }
        val found = findCopies(token)
        settings.updateBackup { it.copy(email = email, problem = null, lastAt = if (it.email == email) it.lastAt else 0) }
        // Offer the backup of an earlier phone or installation right away.
        copies = found.filter { !it.fromThisPhone }.ifEmpty { null }
        withContext(Dispatchers.IO) { BackupWorker.daily(app) }
        BackupWorker.now(app)
    }

    val screen = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK && result.data == null) {
            error = "Sign-in was cancelled."
            return@rememberLauncherForActivityResult
        }
        attempt("Signing in…") {
            when (val answer = withContext(Dispatchers.IO) { DriveAuth.fromScreen(app, result.data) }) {
                is DriveAuth.Answer.Token -> connected(answer.value)
                is DriveAuth.Answer.Ask -> error = "Google asked for permission again. Try once more."
            }
        }
    }

    fun signIn() = attempt("Signing in…") {
        when (val answer = withContext(Dispatchers.IO) { DriveAuth.request(app, state.email) }) {
            is DriveAuth.Answer.Token -> connected(answer.value)
            is DriveAuth.Answer.Ask -> screen.launch(IntentSenderRequest.Builder(answer.screen.intentSender).build())
        }
    }

    SettingsList("Google Drive backup", nav) {
        if (state.email == null) {
            DetailBlock(
                "Keep a copy in your Google Drive",
                "New recordings, transcripts, notes, tasks and chats are copied to a \"Nest Notebook\" folder in your Drive by themselves. " +
                    "If you lose this phone, sign in on a new one to get them back.",
            ) {
                NestPrimaryButton(onClick = ::signIn, enabled = busy == null, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("Sign in with Google", fontWeight = FontWeight.SemiBold)
                }
                BackupMessages(busy, error)
            }
            NoteBand(
                "Nest can only open files it put in your Drive itself, nothing else there. The copies are stored by Google and use your " +
                    "Google storage. Your API keys are never included.",
            )
            return@SettingsList
        }
        val doing = busy ?: status
        DetailBlock(
            when {
                doing != null -> "Working on it"
                state.problem != null -> "Backup needs attention"
                state.lastAt > 0 -> "Your notebooks are backed up"
                else -> "Not backed up yet"
            },
            if (state.lastAt > 0) "Last backup: ${dateAndTime(context, state.lastAt)}" else "The first backup can take a while.",
        ) {
            BackupMessages(doing, error ?: state.problem.takeIf { doing == null }, state.restored)
            if (state.problem != null) {
                NestPrimaryButton(onClick = ::signIn, enabled = doing == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign in and try again", fontWeight = FontWeight.SemiBold)
                }
            } else {
                NestPrimaryButton(
                    onClick = {
                        settings.updateBackup { it.copy(restored = null) }
                        BackupWorker.now(app)
                    },
                    enabled = doing == null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Back up now", fontWeight = FontWeight.SemiBold) }
            }
        }
        BandGap()
        RowGroup(
            { ValueRow("Account", state.email.orEmpty()) },
            {
                SwitchRow("Only on Wi-Fi", state.wifiOnly) { on ->
                    settings.updateBackup { it.copy(wifiOnly = on) }
                    BackupWorker.daily(app)
                }
            },
            {
                LinkRow("Restore from a backup") {
                    if (doing == null) attempt("Looking for backups…") {
                        when (val answer = withContext(Dispatchers.IO) { DriveAuth.request(app, state.email) }) {
                            is DriveAuth.Answer.Token -> copies = findCopies(answer.value).also {
                                check(it.isNotEmpty()) { "There is no backup in this Google Drive yet." }
                            }
                            is DriveAuth.Answer.Ask -> screen.launch(IntentSenderRequest.Builder(answer.screen.intentSender).build())
                        }
                    }
                }
            },
            { LinkRow("Turn off backup") { stopping = true } },
        )
        NoteBand("Backs up a few minutes after a change, and once a day. Your API keys are never included.")
    }

    copies?.let { list ->
        ModalBottomSheet(
            onDismissRequest = { copies = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(
                    "Restore from a backup",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).semantics { heading() },
                )
                RowDivider()
                list.forEach { copy ->
                    val made = runCatching { dateAndTime(context, Instant.parse(copy.modified).toEpochMilli()) }.getOrDefault("")
                    val name = copy.device.ifEmpty { "Another phone" } + if (copy.fromThisPhone) " (this phone)" else ""
                    LinkRow("$name\n$made", if (copy.recordings == 1) "1 recording" else "${copy.recordings} recordings") {
                        copies = null
                        restoring = copy
                    }
                    RowDivider()
                }
            }
        }
    }
    restoring?.let { copy ->
        ConfirmDialog(
            "Restore this backup?",
            "Everything in it that isn't on this phone is added. Nothing here is changed or removed. Things you deleted since then come back.",
            "Restore", onDismiss = { restoring = null },
        ) {
            settings.updateBackup { it.copy(restored = null) }
            BackupWorker.now(app, copy.fileId)
        }
    }
    if (stopping) {
        ConfirmDialog(
            "Turn off backup?",
            "New recordings and notes will only be on this phone. The copies already in your Google Drive stay there.",
            "Turn off", onDismiss = { stopping = false },
        ) {
            BackupWorker.stop(app)
            settings.updateBackup { it.copy(email = null, problem = null, restored = null) }
        }
    }
}

@Composable
private fun BackupMessages(doing: String?, error: String?, good: String? = null) {
    if (doing != null) {
        Row(
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            Text(doing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (error != null) Message(error, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
    if (good != null) Message(good, nestColors.successContainer, nestColors.onSuccessContainer)
}

@Composable
private fun Message(text: String, container: Color, content: Color) = Surface(
    shape = RoundedCornerShape(12.dp), color = container,
    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
) { Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = content) }
