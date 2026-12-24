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
import androidx.compose.runtime.produceState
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
    // Decrypting a key is slow, so not while the screen slides in. Null until it is known.
    val hasScribeKey by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { settings.scribeKey.isNotEmpty() } }
    val hasAi by produceState<Boolean?>(null) {
        value = withContext(Dispatchers.IO) { settings.llmKey(settings.provider).isNotEmpty() && settings.model(settings.provider).isNotEmpty() }
    }

    SettingsList("Settings", nav) {
        WorkspaceHeader(
            email = backup.email,
            subtitle = when {
                backup.email != null && backup.problem != null -> "Backup needs attention"
                backup.email != null -> "Backed up to Drive"
                else -> "Stored on device"
            },
            onClick = { nav.settings(SettingsPage.BACKUP) },
        )
        SectionBand("Setup")
        RowGroup(
            { LinkRow("Transcription", hasScribeKey?.let { if (it) "ElevenLabs" else "Not set up" }) { nav.settings(SettingsPage.TRANSCRIPTION) } },
            { LinkRow("AI & chat", hasAi?.let { if (it) settings.provider.label else "Not set up" }) { nav.settings(SettingsPage.AI) } },
            { LinkRow("Spending", spent?.let { Money.format(it.total) }) { nav.settings(SettingsPage.SPENDING) } },
        )
        SectionBand("Preferences")
        RowGroup(
            {
                SwitchRow("Transcript alerts", notify) {
                    notify = it
                    settings.notifyTranscript = it
                }
            },
            {
                SwitchRow("Auto-explain marked moments", explain) {
                    explain = it
                    settings.explainMarks = it
                }
            },
            { LinkRow("Theme", theme.label) { nav.settings(SettingsPage.THEME) } },
            { LinkRow("Skip interval", skipLabel(settings.skipSeconds)) { nav.settings(SettingsPage.SKIP) } },
            {
                LinkRow("System notifications") {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            },
        )
        NoteBand("Auto-explain sends \"I'm lost\" marks to your AI provider after transcription.")
        SectionBand("Storage")
        RowGroup(
            {
                LinkRow("Google Drive backup", if (backup.email == null) "Off" else if (backup.problem != null) "Attention" else "On") {
                    nav.settings(SettingsPage.BACKUP)
                }
            },
            {
                LinkRow("Device storage", use?.let { Formatter.formatShortFileSize(context, it.recordings) }) {
                    nav.settings(SettingsPage.STORAGE)
                }
            },
            { LinkRow("Auto-empty trash", trashLabel(settings.trashDays)) { nav.settings(SettingsPage.TRASH) } },
            { LinkRow("Trash") { nav.trash() } },
        )
        SectionBand("Help")
        RowGroup({ LinkRow("App tour") { nav.tour() } })
        NoteBand("API keys are encrypted on-device with Android Keystore.")
    }
}

@Composable
private fun WorkspaceHeader(email: String?, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = rowColor(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val badgeText = email?.trim()?.take(1)?.uppercase() ?: "N"
            Surface(
                shape = CircleShape,
                color = if (email != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                contentColor = if (email != null) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(62.dp),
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
    }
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
                    Choice(ThemeChoice.SYSTEM, ThemeChoice.SYSTEM.label, "Matches device"),
                    Choice(ThemeChoice.LIGHT, ThemeChoice.LIGHT.label, "Light grouped"),
                    Choice(ThemeChoice.DARK, ThemeChoice.DARK.label, "True black dark"),
                ),
            )
        }
        SettingsPage.SKIP -> {
            var skip by remember { mutableStateOf(settings.skipSeconds) }
            ChoicePage(
                "Skip interval", nav, skip,
                onPick = {
                    skip = it
                    settings.skipSeconds = it
                },
                listOf(5, 10, 15, 30).map { Choice(it, skipLabel(it), null) },
                note = "Jump distance for back and forward playback buttons.",
            )
        }
        SettingsPage.TRASH -> {
            var days by remember { mutableStateOf(settings.trashDays) }
            ChoicePage(
                "Auto-empty trash", nav, days,
                onPick = {
                    days = it
                    settings.trashDays = it
                },
                listOf(7, 30, 90).map { Choice(it, trashLabel(it), null) } +
                    Choice(0, trashLabel(0), "Keep until manually emptied"),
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
            )
        }
        SettingsPage.TRANSCRIPTION -> SettingsList("Transcription", nav) {
            DetailBlock("ElevenLabs Scribe", "Transcribes audio with speaker labels using your API key.") {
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
    SettingsList("AI & chat", nav) {
        SectionBand("Provider")
        RowGroup({ LinkRow("AI provider", provider.label) { nav.settings(SettingsPage.PROVIDER) } })
        BandGap()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = rowColor(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Column(Modifier.padding(18.dp)) { ProviderSettings(provider) }
        }
        BandGap()
        DetailBlock(
            "Context limit",
            "Max transcript characters sent per request.",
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
                label = { Text("Max characters") },
                isError = tooLow,
                supportingText = if (tooLow) {
                    { Text("Minimum 5,000.") }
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
        DetailBlock("Device storage", "Deleted recordings are also removed from Drive backup.")
        use?.let { u ->
            RowGroup(
                { ValueRow("Recordings", Formatter.formatShortFileSize(context, u.recordings)) },
                { ValueRow("In trash", Formatter.formatShortFileSize(context, u.trashed)) },
                { ValueRow("Available", Formatter.formatShortFileSize(context, u.free)) },
            )
        }
        BandGap()
        RowGroup({ LinkRow("Trash") { nav.trash() } })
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
            label = { Text("Chat model (optional)") },
            supportingText = { Text("Defaults to main model if empty.") },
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
