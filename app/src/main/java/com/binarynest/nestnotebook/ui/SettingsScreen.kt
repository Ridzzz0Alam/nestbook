package com.binarynest.nestnotebook.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import android.text.format.Formatter
import android.provider.Settings as AndroidSettings
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.LlmMessage
import com.binarynest.nestnotebook.core.ProviderPreset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.data.ThemeChoice
import com.binarynest.nestnotebook.nest
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(nav: Navigator) {
    val settings = LocalContext.current.nest.settings
    var provider by remember { mutableStateOf(settings.provider) }
    var scribeConfigured by remember { mutableStateOf(settings.scribeKey.isNotEmpty()) }
    var choosing by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopBar("Settings", nav.back, showDivider = true) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SettingsCard(
                sectionLabel = "TRANSCRIPTION",
                title = "ElevenLabs Scribe",
                subtitle = "Speech-to-text with automatic speaker labels",
                badge = if (scribeConfigured) "Configured" else null,
            ) {
                KeyField("ElevenLabs API key", settings.scribeKey) {
                    settings.scribeKey = it
                    scribeConfigured = it.isNotBlank()
                }
            }

            SettingsCard(
                sectionLabel = "AI FOR NOTES & CHAT",
                title = "AI Provider",
                subtitle = "Choose your preferred provider and model",
                badge = null,
            ) {
                Box {
                    OutlinedButton(
                        onClick = { choosing = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(provider.label, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painterResource(R.drawable.ic_chevron_down),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        ProviderPreset.entries.forEach { p ->
                            DropdownMenuItem(text = { Text(p.label) }, onClick = {
                                choosing = false
                                provider = p
                                settings.provider = p
                            })
                        }
                    }
                }
                // A new key makes the fields below start again with the chosen provider's own values.
                androidx.compose.runtime.key(provider) { ProviderSettings(provider) }
            }

            SettingsCard(
                sectionLabel = "APPEARANCE",
                title = "Theme",
                subtitle = "Light or dark colours",
                badge = null,
            ) {
                val theme by settings.theme.collectAsStateWithLifecycle()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChoice.entries.forEach { choice ->
                        FilterChip(
                            selected = theme == choice,
                            onClick = { settings.setTheme(choice) },
                            label = { Text(choice.label) },
                            colors = chipColors(),
                        )
                    }
                }
            }

            SettingsCard(
                sectionLabel = "PLAYBACK",
                title = "Skip buttons",
                subtitle = "How far the back and forward buttons jump",
                badge = null,
            ) {
                var skip by remember { mutableStateOf(settings.skipSeconds) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { option ->
                        FilterChip(
                            selected = skip == option,
                            onClick = {
                                skip = option
                                settings.skipSeconds = option
                            },
                            label = { Text("$option s") },
                            colors = chipColors(),
                        )
                    }
                }
            }

            SettingsCard(
                sectionLabel = "TRASH",
                title = "Delete automatically",
                subtitle = "How long deleted things can still be restored. Checked when the app starts and when you open Trash.",
                badge = null,
            ) {
                var days by remember { mutableStateOf(settings.trashDays) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 30, 90, 0).forEach { option ->
                        FilterChip(
                            selected = days == option,
                            onClick = {
                                days = option
                                settings.trashDays = option
                            },
                            label = { Text(if (option == 0) "Never" else "$option days") },
                            colors = chipColors(),
                        )
                    }
                }
            }

            NotificationSettings()
            StorageSettings()

            SettingsCard(
                sectionLabel = "CONTEXT & PRIVACY",
                title = "Source Budget",
                subtitle = "Control how much transcript text is sent per AI request",
                badge = null,
            ) {
                var limit by remember { mutableStateOf(settings.maxSourceChars.toString()) }
                OutlinedTextField(
                    limit,
                    { text ->
                        limit = text.filter { it.isDigit() }.take(7)
                        limit.toIntOrNull()?.takeIf { it >= 5_000 }?.let { settings.maxSourceChars = it }
                    },
                    Modifier.fillMaxWidth(),
                    label = { Text("Most source text per question (characters)") },
                    supportingText = { Text("A 90-minute lecture is very roughly 100,000. Lower this if a model says the request is too long, or to spend less.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Keys are encrypted with Android Keystore and stay on this phone. Recordings go only to ElevenLabs, and transcripts and notes only to the AI provider you choose here, when you ask for it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            TextButton(onClick = { nav.tour() }) { Text("Show the tour again") }
        }
    }
}

@Composable
private fun NotificationSettings() {
    val context = LocalContext.current
    val settings = context.nest.settings
    var on by remember { mutableStateOf(settings.notifyTranscript) }
    SettingsCard(
        sectionLabel = "NOTIFICATIONS",
        title = "Transcript ready",
        subtitle = "Tells you when a transcription finishes or fails",
        badge = null,
    ) {
        Row(
            Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) {
                on = it
                settings.notifyTranscript = it
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Notify me", Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = null)
        }
        TextButton(onClick = {
            context.startActivity(
                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text("Android notification settings") }
    }
}

@Composable
private fun StorageSettings() {
    val context = LocalContext.current
    val use by rememberQuery { storageUse() }
    SettingsCard(sectionLabel = "STORAGE", title = "On this phone", subtitle = "Space used by your recordings", badge = null) {
        use?.let { u ->
            listOf("Recordings" to u.recordings, "Of which in Trash" to u.trashed, "Free on this phone" to u.free).forEach { (label, bytes) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Formatter.formatShortFileSize(context, bytes), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    sectionLabel: String,
    title: String,
    subtitle: String,
    badge: String?,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            sectionLabel,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (badge != null) {
                        StatusPill(
                            text = badge,
                            containerColor = nestColors.successContainer,
                            contentColor = nestColors.onSuccessContainer,
                            icon = R.drawable.ic_check,
                        )
                    }
                }
                content()
            }
        }
    }
}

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
    val settings = LocalContext.current.nest.settings
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf(settings.model(provider)) }
    var url by remember { mutableStateOf(settings.customBaseUrl) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TestResult?>(null) }

    fun attempt(block: () -> TestResult?) {
        busy = true
        result = null
        scope.launch {
            result = withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (_: IOException) {
                    TestResult(false, "No answer from the provider. Check the address and your connection.")
                } catch (e: Exception) {
                    TestResult(false, e.message ?: "That didn't work.")
                }
            }
            busy = false
        }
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
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f),
                onClick = {
                    attempt {
                        val base = settings.baseUrl(provider)
                        check(base.startsWith("https://")) { "The address must start with https://" }
                        models = provider.create(base, settings.llmKey(provider), "").listModels()
                        if (models!!.isEmpty()) TestResult(false, "The provider sent no models. Type the name yourself.") else null
                    }
                },
            ) { Text("Choose model", fontWeight = FontWeight.SemiBold) }
            NestPrimaryButton(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                onClick = {
                    attempt {
                        val answer = settings.activeLlm().complete("Answer with one word.", listOf(LlmMessage(true, "Say OK.")))
                        TestResult(true, "Connected. The model replied: ${answer.trim().take(60)}")
                    }
                },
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
        ModelSheet(list, selectedModel = model, onDismiss = { models = null }) {
            models = null
            model = it
            settings.setModel(provider, it)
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
