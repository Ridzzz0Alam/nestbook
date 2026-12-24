package com.binarynest.nestnotebook.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.binarynest.nestnotebook.core.ActiveLlm
import com.binarynest.nestnotebook.core.ProviderPreset
import com.binarynest.nestnotebook.core.TokenPrice
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Encrypts API keys with a key that never leaves the phone's Android Keystore. */
private object Vault {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "nest_api_keys"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    /** Empty when the stored value can't be read any more; the person then enters the key again. */
    fun decrypt(stored: String): String = try {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH))
    } catch (_: GeneralSecurityException) {
        ""
    } catch (_: IllegalArgumentException) {
        ""
    }
}

/** Why marked moments aren't explained. With [ask], the person has to decide about going over the monthly limit. */
data class ExplainNote(val text: String, val ask: Boolean)

/** What a request is for. A cheaper model is often good enough for chat. */
enum class LlmPurpose { NOTES, CHAT }

enum class ThemeChoice(val label: String) { SYSTEM("Same as phone"), LIGHT("Light"), DARK("Dark") }

/** [email] is null while backup is off. [restored] is the result of the last restore, until it was read. */
data class BackupState(
    val email: String? = null,
    val lastAt: Long = 0,
    val problem: String? = null,
    val restored: String? = null,
    val wifiOnly: Boolean = true,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun secret(name: String): String = prefs.getString("key_$name", null)?.let(Vault::decrypt).orEmpty()

    private fun setSecret(name: String, value: String) {
        val editor = prefs.edit()
        if (value.isBlank()) editor.remove("key_$name") else editor.putString("key_$name", Vault.encrypt(value.trim()))
        editor.apply()
    }

    var scribeKey: String
        get() = secret("scribe")
        set(value) = setSecret("scribe", value)

    var provider: ProviderPreset
        get() = ProviderPreset.entries.firstOrNull { it.name == prefs.getString("provider", null) } ?: ProviderPreset.OPENROUTER
        set(value) = prefs.edit().putString("provider", value.name).apply()

    fun llmKey(p: ProviderPreset): String = secret(p.name)
    fun setLlmKey(p: ProviderPreset, value: String) = setSecret(p.name, value)

    fun model(p: ProviderPreset): String = prefs.getString("model_${p.name}", "").orEmpty()
    fun setModel(p: ProviderPreset, value: String) = prefs.edit().putString("model_${p.name}", value.trim()).apply()

    var customBaseUrl: String
        get() = prefs.getString("custom_url", "").orEmpty()
        set(value) = prefs.edit().putString("custom_url", value.trim()).apply()

    /** How much source text to send per request. Roughly 2 to 4 characters make one token. */
    var maxSourceChars: Int
        get() = prefs.getInt("max_source_chars", 240_000)
        set(value) = prefs.edit().putInt("max_source_chars", value).apply()

    private val mutableTheme =
        MutableStateFlow(ThemeChoice.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeChoice.SYSTEM)

    /** Observed by the screens, so that a change shows at once. */
    val theme: StateFlow<ThemeChoice> = mutableTheme.asStateFlow()

    fun setTheme(choice: ThemeChoice) {
        prefs.edit().putString("theme", choice.name).apply()
        mutableTheme.value = choice
    }

    var playbackSpeed: Float
        get() = prefs.getFloat("playback_speed", 1f)
        set(value) = prefs.edit().putFloat("playback_speed", value).apply()

    var skipSeconds: Int
        get() = prefs.getInt("skip_seconds", 10)
        set(value) = prefs.edit().putInt("skip_seconds", value).apply()

    private val positions = context.getSharedPreferences("positions", Context.MODE_PRIVATE)

    /** Where the person stopped listening to a recording; 0 starts from the beginning. */
    fun position(recordingId: Long): Long = positions.getLong("$recordingId", 0)

    fun setPosition(recordingId: Long, ms: Long) =
        positions.edit().run { if (ms > 0) putLong("$recordingId", ms) else remove("$recordingId") }.apply()

    /** Days before things in the trash are removed for good; 0 keeps them. */
    var trashDays: Int
        get() = prefs.getInt("trash_days", 30)
        set(value) = prefs.edit().putInt("trash_days", value).apply()

    private val mutableBackup = MutableStateFlow(
        BackupState(
            prefs.getString("backup_email", null), prefs.getLong("backup_last", 0), prefs.getString("backup_problem", null),
            prefs.getString("backup_restored", null), prefs.getBoolean("backup_wifi_only", true),
        ),
    )
    val backup: StateFlow<BackupState> = mutableBackup.asStateFlow()

    @Synchronized
    fun updateBackup(change: (BackupState) -> BackupState) {
        val new = change(mutableBackup.value)
        prefs.edit().putString("backup_email", new.email).putLong("backup_last", new.lastAt).putString("backup_problem", new.problem)
            .putString("backup_restored", new.restored).putBoolean("backup_wifi_only", new.wifiOnly).apply()
        mutableBackup.value = new
    }

    /** Tells this installation's backup apart from those of other phones. */
    val backupInstall: String
        @Synchronized get() = prefs.getString("backup_install", null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString("backup_install", it).apply() }

    /** Sound files deleted for good, which the next backup takes out of Drive. */
    @Synchronized
    fun removedAudio(): Set<String> = prefs.getStringSet("backup_removed", null).orEmpty().toSet()

    @Synchronized
    fun rememberRemovedAudio(names: List<String>) {
        if (backup.value.email != null && names.isNotEmpty()) prefs.edit().putStringSet("backup_removed", removedAudio() + names).apply()
    }

    @Synchronized
    fun forgetRemovedAudio(names: Set<String>) = prefs.edit().putStringSet("backup_removed", removedAudio() - names).apply()

    /** Newest first. */
    val recentSearches: List<String>
        get() = prefs.getString("recent_searches", "").orEmpty().split('\n').filter { it.isNotEmpty() }

    fun addRecentSearch(text: String) {
        val search = text.trim().replace('\n', ' ')
        if (search.length < 2) return
        val list = listOf(search) + recentSearches.filter { !it.equals(search, ignoreCase = true) }
        prefs.edit().putString("recent_searches", list.take(8).joinToString("\n")).apply()
    }

    fun clearRecentSearches() = prefs.edit().remove("recent_searches").apply()

    var notifyTranscript: Boolean
        get() = prefs.getBoolean("notify_transcript", true)
        set(value) = prefs.edit().putBoolean("notify_transcript", value).apply()

    /** Whether moments marked with "I'm lost" are explained as soon as there is a transcript. */
    var explainMarks: Boolean
        get() = prefs.getBoolean("explain_marks", true)
        set(value) = prefs.edit().putBoolean("explain_marks", value).apply()

    private val explain = context.getSharedPreferences("explain", Context.MODE_PRIVATE)
    private val mutableExplainNotes = MutableStateFlow(
        explain.all.mapNotNull { (key, value) ->
            val id = key.removePrefix(NOTE).takeIf { key.startsWith(NOTE) }?.toLongOrNull()
            if (id != null && value is String) id to ExplainNote(value.drop(1), value.startsWith(ASK)) else null
        }.toMap(),
    )

    /** By recording. */
    val explainNotes: StateFlow<Map<Long, ExplainNote>> = mutableExplainNotes.asStateFlow()

    @Synchronized
    fun setExplainNote(recordingId: Long, note: ExplainNote?) {
        explain.edit().run {
            if (note == null) remove("$NOTE$recordingId") else putString("$NOTE$recordingId", (if (note.ask) ASK else " ") + note.text)
        }.apply()
        mutableExplainNotes.value = mutableExplainNotes.value.let { if (note == null) it - recordingId else it + (recordingId to note) }
    }

    /** True while the app waits for an explanation, so that one which Android stopped isn't paid for twice. */
    fun explanationSent(recordingId: Long): Boolean = explain.getBoolean("sent_$recordingId", false)

    fun setExplanationSent(recordingId: Long, sent: Boolean) {
        // Written at once, because Android may stop the app at any moment.
        explain.edit().run { if (sent) putBoolean("sent_$recordingId", true) else remove("sent_$recordingId") }.commit()
    }

    var tourSeen: Boolean
        get() = prefs.getBoolean("tour_seen", false)
        set(value) = prefs.edit().putBoolean("tour_seen", value).apply()

    var setupDismissed: Boolean
        get() = prefs.getBoolean("setup_dismissed", false)
        set(value) = prefs.edit().putBoolean("setup_dismissed", value).apply()

    var consentSeen: Boolean
        get() = prefs.getBoolean("consent_seen", false)
        set(value) = prefs.edit().putBoolean("consent_seen", value).apply()

    fun baseUrl(p: ProviderPreset): String = if (p == ProviderPreset.CUSTOM) customBaseUrl else p.baseUrl

    /** The model for chat; empty means the same one as for notes. */
    fun chatModel(p: ProviderPreset): String = prefs.getString("chat_model_${p.name}", "").orEmpty()
    fun setChatModel(p: ProviderPreset, value: String) = prefs.edit().putString("chat_model_${p.name}", value.trim()).apply()

    fun modelFor(p: ProviderPreset, purpose: LlmPurpose): String =
        chatModel(p).takeIf { purpose == LlmPurpose.CHAT && it.isNotEmpty() } ?: model(p)

    /** @throws IllegalStateException with a message for the person when something is missing. */
    fun activeLlm(purpose: LlmPurpose): ActiveLlm {
        val p = provider
        val model = modelFor(p, purpose)
        check(llmKey(p).isNotEmpty()) { "Add your ${p.label} API key in Settings first." }
        check(model.isNotEmpty()) { "Choose a model for ${p.label} in Settings first." }
        check(baseUrl(p).startsWith("https://")) { "The provider address in Settings must start with https://" }
        return ActiveLlm(p, model, p.create(baseUrl(p), llmKey(p), model))
    }

    /** In millionths of a dollar; 0 means no limit. */
    var monthlyLimitMicros: Long
        get() = prefs.getLong("monthly_limit", 15_000_000)
        set(value) = prefs.edit().putLong("monthly_limit", value).apply()

    /** A price the person entered, which wins over the app's own list. */
    fun handPrice(p: ProviderPreset, model: String): TokenPrice? {
        val parts = prefs.getString("price_${p.name}_$model", null)?.split(';')?.mapNotNull { it.toLongOrNull() } ?: return null
        return if (parts.size == 2) TokenPrice(parts[0], parts[1]) else null
    }

    fun setHandPrice(p: ProviderPreset, model: String, price: TokenPrice?) =
        prefs.edit().putString("price_${p.name}_$model", price?.let { "${it.input};${it.output}" }).apply()

    /** The month, such as 2026-12, in which the person was told that most of the limit is used. */
    var warnedMonth: String
        get() = prefs.getString("warned_month", "").orEmpty()
        set(value) = prefs.edit().putString("warned_month", value).apply()

    /** The newest credit when the person was last told that little is left. */
    var warnedLowCredit: Long
        get() = prefs.getLong("warned_low_credit", 0)
        set(value) = prefs.edit().putLong("warned_low_credit", value).apply()

    var warnedExpiry: Set<Long>
        get() = prefs.getStringSet("warned_expiry", null).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = prefs.edit().putStringSet("warned_expiry", value.map { it.toString() }.toSet()).apply()

    /** The usage row of a transcription under way, so that work which Android restarts isn't counted twice; 0 is none. */
    fun openUsage(recordingId: Long): Long = prefs.getLong("usage_$recordingId", 0)

    fun setOpenUsage(recordingId: Long, id: Long) {
        // Written at once, because Android may stop the app at any moment.
        prefs.edit().run { if (id > 0) putLong("usage_$recordingId", id) else remove("usage_$recordingId") }.commit()
    }

    private companion object {
        const val NOTE = "note_"
        const val ASK = "?"
    }
}
