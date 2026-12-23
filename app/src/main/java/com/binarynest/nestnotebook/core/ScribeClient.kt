package com.binarynest.nestnotebook.core

import java.io.File

data class ScribeWord(
    val text: String,
    val startMs: Long?,
    val endMs: Long?,
    val speaker: String?,
    val isSpacing: Boolean,
)

data class ScribeResult(val languageCode: String?, val text: String, val words: List<ScribeWord>)

/** Transcribes a finished audio file with ElevenLabs Scribe. */
class ScribeClient(
    private val apiKey: String,
    private val baseUrl: String = "https://api.elevenlabs.io",
    private val model: String = "scribe_v3",
) {
    fun transcribe(
        file: File,
        language: String,
        keyterms: List<String>,
        diarize: Boolean,
        onProgress: (Float) -> Unit = {},
    ): ScribeResult {
        val fields = buildList {
            add("model_id" to model)
            add("timestamps_granularity" to "word")
            add("tag_audio_events" to "false")
            add("diarize" to diarize.toString())
            if (language.isNotBlank()) add("language_code" to language)
            keyterms.forEach { add("keyterms" to it) }
        }
        val extension = file.extension.ifEmpty { "m4a" }
        val body = Http.postFile(
            url = "$baseUrl/v1/speech-to-text",
            headers = mapOf("xi-api-key" to apiKey),
            fields = fields,
            file = file,
            fileName = "audio.$extension",
            onProgress = onProgress,
        )
        return parse(body)
    }

    companion object {
        fun parse(body: String): ScribeResult {
            val root = parseJson(body).obj() ?: throw IllegalArgumentException("Unexpected answer from Scribe")
            val words = root["words"].arr().orEmpty().mapNotNull { item ->
                val o = item.obj() ?: return@mapNotNull null
                if (o["type"].str() == "audio_event") return@mapNotNull null
                ScribeWord(
                    text = o["text"].str().orEmpty(),
                    startMs = o["start"].num()?.let { (it * 1000).toLong() },
                    endMs = o["end"].num()?.let { (it * 1000).toLong() },
                    speaker = o["speaker_id"].str(),
                    isSpacing = o["type"].str() == "spacing",
                )
            }
            return ScribeResult(root["language_code"].str(), root["text"].str().orEmpty(), words)
        }
    }
}

/** Applies Scribe's documented limits so that one bad term doesn't fail a whole transcription. */
object Keyterms {
    private val forbidden = Regex("""[<>{}\[\]\\]""")

    fun clean(raw: String): List<String> = raw.lineSequence()
        .flatMap { it.splitToSequence(',', ';') }
        .map { it.replace(forbidden, "").trim().replace(Regex("\\s+"), " ") }
        .filter { it.isNotEmpty() && it.length < 50 && it.split(' ').size <= 5 }
        .distinct()
        .take(1000)
        .toList()
}
