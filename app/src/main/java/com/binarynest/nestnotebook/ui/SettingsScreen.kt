package com.binarynest.nestnotebook.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.Money
import com.binarynest.nestnotebook.core.MonthSpend
import com.binarynest.nestnotebook.core.OverLimitException
import com.binarynest.nestnotebook.core.ProviderPreset
import com.binarynest.nestnotebook.data.LlmPurpose
import com.binarynest.nestnotebook.data.ThemeChoice
import com.binarynest.nestnotebook.nest
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pages behind the rows on the settings screen. */
enum class SettingsPage { THEME, SKIP, TRANSCRIPTION, AI, PROVIDER, SPENDING, STORAGE, TRASH, BACKUP }

@Composable
fun SettingsScreen(nav: Navigator) {
    val context = LocalContext.current
    val settings = context.nest.settings
    val theme by settings.theme.collectAsStateWithLifecycle()
    val use by rememberQuery { storageUse() }
    val backup by settings.backup.collectAsStateWithLifecycle()
    val spent by remember {
        context.nest.repository.observeSpending { MonthSpend.of(usage(), credits(), System.currentTimeMillis(), ZoneId.systemDefault()) }
    }.collectAsStateWithLifecycle(initialValue = null)
    var notify by remember { mutableStateOf(settings.notifyTranscript) }
    var explain by remember { mutableStateOf(settings.explainMarks) }
    // Read again each time this screen is shown, so they are current after a visit to a page.
    val hasScribeKey = remember { settings.scribeKey.isNotEmpty() }
    val hasAi = remember { settings.llmKey(settings.provider).isNotEmpty() && settings.model(settings.provider).isNotEmpty() }

    SettingsList("Settings", nav) {
        WorkspaceHeader(
            email = backup.email,
            subtitle = when {
                backup.email != null && backup.problem != null -> "Google Drive backup needs attention"
                backup.email != null -> "Backed up to Google Drive"
                else -> "Stored locally on this device"
            },
            onClick = { nav.settings(SettingsPage.BACKUP) },
        )
        SectionBand("Setup")
        RowGroup(
            { LinkRow("Transcription", if (hasScribeKey) "ElevenLabs" else "Not set up") { nav.settings(SettingsPage.TRANSCRIPTION) } },
            { LinkRow("AI for notes and chat", if (hasAi) settings.provider.label else "Not set up") { nav.settings(SettingsPage.AI) } },
            { LinkRow("Spending", spent?.let { Money.format(it.total) + " this month" }) { nav.settings(SettingsPage.SPENDING) } },
        )
        SectionBand("Preferences")
        RowGroup({
            SwitchRow("Transcript notifications", notify) {
                notify = it
                settings.notifyTranscript = it
            }
        })
        NoteBand(if (notify) "You get a notification when a transcription finishes or fails" else "No notification when a transcription finishes or fails")
        RowGroup({
            SwitchRow("Explain marked moments automatically", explain) {
                explain = it
                settings.explainMarks = it
            }
        })
        NoteBand(
            if (explain) {
                "After a transcription, the passages where you pressed \"I'm lost\" go to your AI provider. Skipped when it would go over " +
                    "your monthly limit or the model's price isn't known"
            } else {
                "Moments where you pressed \"I'm lost\" are explained when you ask for it"
            },
        )
        RowGroup(
            { LinkRow("Theme", theme.label) { nav.settings(SettingsPage.THEME) } },
            { LinkRow("Skip buttons", skipLabel(settings.skipSeconds)) { nav.settings(SettingsPage.SKIP) } },
            {
                LinkRow("Android notification settings") {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            },
        )
        SectionBand("Storage")
        RowGroup(
            {
                LinkRow("Google Drive backup", if (backup.email == null) "Off" else if (backup.problem != null) "Needs attention" else "On") {
                    nav.settings(SettingsPage.BACKUP)
                }
            },
            {
                LinkRow("Recordings on this phone", use?.let { Formatter.formatShortFileSize(context, it.recordings) }) {
                    nav.settings(SettingsPage.STORAGE)
                }
            },
            { LinkRow("Empty trash automatically", trashLabel(settings.trashDays)) { nav.settings(SettingsPage.TRASH) } },
            { LinkRow("Open trash") { nav.trash() } },
        )
        SectionBand("Help")
        RowGroup({ LinkRow("Show the tour again") { nav.tour() } })
        NoteBand(
            "Keys are encrypted with Android Keystore and stay on this phone. Recordings go to ElevenLabs, and transcripts and notes " +
                "to the AI provider you choose here, when you ask for it or have marked a moment to explain. With backup on, copies also go to your own Google Drive.",
        )
    }
}

@Composable
private fun WorkspaceHeader(email: String?, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(rowColor())
            .clickableRow(onClick)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val badgeText = email?.trim()?.take(1)?.uppercase() ?: "N"
        Surface(
            shape = CircleShape,
            color = if (email != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            contentColor = if (email != null) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(badgeText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            email ?: "Notewren",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        StatusPill(
            text = subtitle,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    RowDivider()
}

@Composable
fun SettingsPageScreen(page: SettingsPage, nav: Navigator) {
    val settings = LocalContext.current.nest.settings
    when (page) {
        SettingsPage.THEME -> {
            val theme by settings.theme.collectAsStateWithLifecycle()
            ChoicePage(
                "Theme", nav, theme, settings::setTheme,
                listOf(
                    Choice(ThemeChoice.SYSTEM, ThemeChoice.SYSTEM.label, "Changes when your phone switches between light and dark"),
                    Choice(ThemeChoice.LIGHT, ThemeChoice.LIGHT.label, "Always crisp white"),
                    Choice(ThemeChoice.DARK, ThemeChoice.DARK.label, "Always cool dark navy, easier on the eyes at night"),
                ),
            )
        }
        SettingsPage.SKIP -> {
            var skip by remember { mutableStateOf(settings.skipSeconds) }
            ChoicePage(
                "Skip buttons", nav, skip,
                onPick = {
                    skip = it
                    settings.skipSeconds = it
                },
                listOf(5, 10, 15, 30).map { Choice(it, skipLabel(it), null) },
                note = "How far the back and forward buttons jump during playback",
            )
        }
        SettingsPage.TRASH -> {
            var days by remember { mutableStateOf(settings.trashDays) }
            ChoicePage(
                "Empty trash automatically", nav, days,
                onPick = {
                    days = it
                    settings.trashDays = it
                },
                listOf(7, 30, 90).map { Choice(it, trashLabel(it), "Things can be restored for $it days, then they are gone for good") } +
                    Choice(0, trashLabel(0), "Deleted things stay in the trash until you remove them"),
                note = "Checked when the app starts and when you open the trash",
            )
        }
        SettingsPage.PROVIDER -> {
            var provider by remember { mutableStateOf(settings.provider) }
            ChoicePage(
                "AI provider", nav, provider,
                onPick = {
                    provider = it
                    settings.provider = it
                },
                ProviderPreset.entries.map { p ->
                    Choice(p, p.label, if (settings.llmKey(p).isNotEmpty()) "Key saved" else null)
                },
                note = "Each provider keeps its own key and model",
            )
        }
        SettingsPage.TRANSCRIPTION -> SettingsList("Transcription", nav) {
            DetailBlock("ElevenLabs Scribe", "Turns recordings into text and tells speakers apart. You need your own key, and ElevenLabs charges for what you use.") {
                KeyField("ElevenLabs API key", settings.scribeKey) { settings.scribeKey = it }
            }
        }
        SettingsPage.AI -> AiPage(nav)
        SettingsPage.SPENDING -> SpendingPage(nav)
        SettingsPage.STORAGE -> StoragePage(nav)
        SettingsPage.BACKUP -> BackupPage(nav)
    }
}

@Composable
private fun AiPage(nav: Navigator) {
    val settings = LocalContext.current.nest.settings
    val provider = remember { settings.provider }
    SettingsList("AI for notes and chat", nav) {
        DetailBlock("Provider", "Writes your notes, answers questions and finds tasks. You need your own key.")
        LinkRow("AI provider", provider.label) { nav.settings(SettingsPage.PROVIDER) }
        RowDivider()
        Column(Modifier.background(rowColor()).padding(20.dp)) { ProviderSettings(provider) }
        BandGap()
        DetailBlock(
            "Source text",
            "How much transcript text is sent with each question. A 90-minute lecture is very roughly 100,000 characters. " +
                "Lower this if a model says the request is too long, or to spend less.",
        ) {
            var limit by remember { mutableStateOf(settings.maxSourceChars.toString()) }
            val tooLow = (limit.toIntOrNull() ?: 0) < MIN_SOURCE_CHARS
            OutlinedTextField(
                limit,
                { text ->
                    limit = text.filter { it.isDigit() }.take(7)
                    limit.toIntOrNull()?.takeIf { it >= MIN_SOURCE_CHARS }?.let { settings.maxSourceChars = it }
                },
                Modifier.fillMaxWidth(),
                label = { Text("Most characters per question") },
                isError = tooLow,
                supportingText = if (tooLow) {
                    { Text("At least 5,000. The last valid number is still used.") }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
    }
}

@Composable
private fun StoragePage(nav: Navigator) {
    val context = LocalContext.current
    val use by rememberQuery { storageUse() }
    SettingsList("Storage", nav) {
        DetailBlock("On this phone", "Recordings take the most space. What you delete here for good also leaves your backup.")
        use?.let { u ->
            RowGroup(
                { ValueRow("Recordings", Formatter.formatShortFileSize(context, u.recordings)) },
                { ValueRow("Of which in the trash", Formatter.formatShortFileSize(context, u.trashed)) },
                { ValueRow("Free on this phone", Formatter.formatShortFileSize(context, u.free)) },
            )
        }
        BandGap()
        RowGroup({ LinkRow("Open trash") { nav.trash() } })
    }
}

private const val MIN_SOURCE_CHARS = 5_000

private fun skipLabel(seconds: Int) = "$seconds seconds"

private fun trashLabel(days: Int) = if (days == 0) "Never" else "After $days days"

@Composable
private fun KeyField(label: String, stored: String, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(stored) }
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        text,
        {
            text = it
            onSave(it)
        },
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconAction(
                if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye,
                if (visible) "Hide key" else "Show key",
            ) { visible = !visible }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

private data class TestResult(val ok: Boolean, val text: String)

@Composable
private fun ProviderSettings(provider: ProviderPreset) {
    val app = LocalContext.current.nest
    val settings = app.settings
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf(settings.model(provider)) }
    var url by remember { mutableStateOf(settings.customBaseUrl) }
    var chatModel by remember { mutableStateOf(settings.chatModel(provider)) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    /** Which of the two models the open list is for. */
    var picking by remember { mutableStateOf(LlmPurpose.NOTES) }
    var overLimit by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TestResult?>(null) }

    fun attempt(block: () -> TestResult?) {
        busy = true
        result = null
        scope.launch {
            result = withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (e: OverLimitException) {
                    overLimit = e.over.text
                    null
                } catch (_: IOException) {
                    TestResult(false, "No answer from the provider. Check the address and your connection.")
                } catch (e: Exception) {
                    TestResult(false, e.message ?: "That didn't work.")
                }
            }
            busy = false
        }
    }

    fun chooseModel(purpose: LlmPurpose) = attempt {
        val base = settings.baseUrl(provider)
        check(base.startsWith("https://")) { "The address must start with https://" }
        picking = purpose
        models = provider.create(base, settings.llmKey(provider), "").listModels()
        if (models!!.isEmpty()) TestResult(false, "The provider sent no models. Type the name yourself.") else null
    }

    fun test(goOver: Boolean) = attempt {
        val replies = LlmPurpose.entries.map(settings::activeLlm).distinctBy { it.model }.map { llm ->
            val answer = app.spending.ask(llm, "Answer with one word.", listOf(LlmMessage(true, "Say OK.")), outputGuess = 100, goOver)
            "${llm.model} replied: ${answer.trim().take(60)}"
        }
        TestResult(true, "Connected. " + replies.joinToString("\n"))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (provider == ProviderPreset.CUSTOM) {
            OutlinedTextField(
                url,
                {
                    url = it
                    settings.customBaseUrl = it
                },
                Modifier.fillMaxWidth(),
                label = { Text("Address") },
                supportingText = { Text("For example https://api.example.com/v1") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        KeyField("${provider.label} API key", settings.llmKey(provider)) { settings.setLlmKey(provider, it) }
        OutlinedTextField(
            model,
            {
                model = it
                settings.setModel(provider, it)
            },
            Modifier.fillMaxWidth(),
            label = { Text("Model") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        OutlinedTextField(
            chatModel,
            {
                chatModel = it
                settings.setChatModel(provider, it)
            },
            Modifier.fillMaxWidth(),
            label = { Text("Model for chat (optional)") },
            supportingText = { Text("A cheaper model saves the most here. Empty uses the model above.") },
            trailingIcon = { IconAction(R.drawable.ic_search, "Choose a model for chat", enabled = !busy) { chooseModel(LlmPurpose.CHAT) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            NestTonalButton(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                onClick = { chooseModel(LlmPurpose.NOTES) },
            ) { Text("Choose model", fontWeight = FontWeight.SemiBold) }
            NestPrimaryButton(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                onClick = { test(goOver = false) },
            ) { Text("Test connection", fontWeight = FontWeight.SemiBold) }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Text("Waiting for the provider…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        result?.let { r ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (r.ok) nestColors.successContainer else MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (r.ok) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = nestColors.onSuccessContainer,
                        )
                    }
                    Text(
                        r.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (r.ok) nestColors.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }

    models?.takeIf { it.isNotEmpty() }?.let { list ->
        ModelSheet(list, selectedModel = if (picking == LlmPurpose.CHAT) chatModel else model, onDismiss = { models = null }) {
            models = null
            if (picking == LlmPurpose.CHAT) {
                chatModel = it
                settings.setChatModel(provider, it)
            } else {
                model = it
                settings.setModel(provider, it)
            }
        }
    }
    overLimit?.let { text ->
        OverLimitDialog(text, onCancel = { overLimit = null }) {
            overLimit = null
            test(goOver = true)
        }
    }
}

@Composable
private fun ModelSheet(models: List<String>, selectedModel: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filter by remember { mutableStateOf("") }
    val filtered = remember(models, filter) {
        val q = filter.trim()
        if (q.isEmpty()) models else models.filter { it.contains(q, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                "Choose a model (${filtered.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                placeholder = { Text("Filter models…") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = {
                    if (filter.isNotEmpty()) IconAction(R.drawable.ic_close, "Clear") { filter = "" }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(filtered, key = { it }) { name ->
                    val active = name == selectedModel
                    ListItem(
                        headlineContent = {
                            Text(
                                name,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        trailingContent = {
                            if (active) {
                                Icon(
                                    painterResource(R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickableRow { onPick(name) },
                    )
                }
            }
        }
    }
}
