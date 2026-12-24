package com.binarynest.nestnotebook.core

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorsTest {
    private fun audio(bytes: ByteArray) = File.createTempFile("nest", ".m4a").apply { deleteOnExit(); writeBytes(bytes) }

    @Test fun scribeSendsFileAndFields() {
        val answer = """{"language_code":"hu","text":"Jó napot","words":[
            {"text":"Jó","start":0.1,"end":0.3,"type":"word","speaker_id":"speaker_0","logprob":-0.1},
            {"text":" ","start":0.3,"end":0.35,"type":"spacing","speaker_id":"speaker_0","logprob":0},
            {"text":"(nevet)","start":0.35,"end":0.4,"type":"audio_event","logprob":0},
            {"text":"napot","start":0.4,"end":0.8,"type":"word","speaker_id":"speaker_0","logprob":-0.1}]}"""
        FakeServer(answer = answer).use { server ->
            val bytes = ByteArray(200_000) { (it * 31).toByte() }
            var progress = 0f
            val result = ScribeClient("secret", server.url).transcribe(audio(bytes), "hu", listOf("szórás", "várható érték"), true) { progress = it }
            assertEquals("POST /v1/speech-to-text HTTP/1.1", server.requestLine)
            assertEquals("secret", server.headers["xi-api-key"])
            val sent = server.bodyText
            assertTrue(sent.contains("name=\"model_id\"\r\n\r\nscribe_v3\r\n"))
            assertTrue(sent.contains("name=\"language_code\"\r\n\r\nhu\r\n"))
            assertTrue(sent.contains("name=\"diarize\"\r\n\r\ntrue\r\n"))
            assertTrue(sent.contains("name=\"keyterms\"\r\n\r\nszórás\r\n"))
            assertTrue(sent.contains("name=\"keyterms\"\r\n\r\nvárható érték\r\n"))
            // The audio arrives byte for byte.
            val latin = server.body.toString(Charsets.ISO_8859_1)
            assertTrue(latin.contains(bytes.toString(Charsets.ISO_8859_1)))
            assertEquals(1f, progress, 0.001f)
            assertEquals("hu", result.languageCode)
            assertEquals(3, result.words.size)
            assertEquals(400L, result.words.last().startMs)
        }
    }

    @Test fun automaticLanguageIsNotSent() {
        FakeServer(answer = """{"text":"","words":[]}""").use { server ->
            ScribeClient("k", server.url).transcribe(audio(byteArrayOf(1)), "", emptyList(), false)
            assertFalse(server.bodyText.contains("language_code"))
        }
    }

    @Test fun lostAnswerAfterUploadIsReportedAndSentOnce() {
        FakeServer(answer = null).use { server ->
            assertThrows(ResponseLostException::class.java) {
                ScribeClient("k", server.url).transcribe(audio(ByteArray(5000)), "", emptyList(), false)
            }
            Thread.sleep(200)
            assertEquals(1, server.requests)
        }
    }

    @Test fun noConnectionIsAnOrdinaryIoError() {
        assertThrows(IOException::class.java) {
            ScribeClient("k", "http://127.0.0.1:1").transcribe(audio(ByteArray(10)), "", emptyList(), false)
        }
    }

    @Test fun openAiCompatible() {
        FakeServer(answer = """{"choices":[{"message":{"role":"assistant","content":"Szia"},"finish_reason":"stop"}]}""").use { server ->
            val provider = ProviderPreset.OPENROUTER.create(server.url + "/v1/", " key ", "some/model")
            assertEquals("Szia", provider.complete("sys \"q\"", listOf(LlmMessage(true, "a\nb"), LlmMessage(false, "c"), LlmMessage(true, "d"))).text)
            assertEquals("POST /v1/chat/completions HTTP/1.1", server.requestLine)
            assertEquals("Bearer key", server.headers["authorization"])
            val sent = parseJson(server.bodyText).obj()!!
            assertEquals("some/model", sent["model"].str())
            assertEquals(listOf("system", "user", "assistant", "user"), sent["messages"].arr()!!.map { it.obj()!!["role"].str() })
            assertEquals("sys \"q\"", sent["messages"].arr()!![0].obj()!!["content"].str())
        }
    }

    @Test fun anthropic() {
        FakeServer(answer = """{"content":[{"type":"thinking","thinking":"x"},{"type":"text","text":"Hello"}],"stop_reason":"max_tokens"}""").use { server ->
            val answer = ProviderPreset.ANTHROPIC.create(server.url + "/v1", "key", "m").complete("s", listOf(LlmMessage(true, "q")))
            assertTrue(answer.text.startsWith("Hello"))
            assertTrue(answer.text.contains("cut off"))
            assertEquals(null, answer.usage)
            assertEquals("POST /v1/messages HTTP/1.1", server.requestLine)
            assertEquals("key", server.headers["x-api-key"])
            assertEquals("2023-06-01", server.headers["anthropic-version"])
            assertEquals("s", parseJson(server.bodyText).obj()!!["system"].str())
        }
    }

    @Test fun tokenCounts() {
        fun read(preset: ProviderPreset, answer: String) = FakeServer(answer = answer).use { server ->
            preset.create(server.url, "k", "m").complete("s", listOf(LlmMessage(true, "q"))).usage
        }
        fun openAi(usage: String) = read(ProviderPreset.OPENAI, """{"choices":[{"message":{"content":"x"}}]$usage}""")
        // The thinking tokens are only in the total.
        assertEquals(TokenUsage(10, 90), openAi(""","usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":100}"""))
        assertEquals(TokenUsage(10, 20), openAi(""","usage":{"prompt_tokens":10,"completion_tokens":20}"""))
        assertEquals(null, openAi(""","usage":null"""))
        assertEquals(null, openAi(""))
        val content = """{"content":[{"type":"text","text":"x"}]"""
        assertEquals(TokenUsage(7, 8), read(ProviderPreset.ANTHROPIC, """$content,"usage":{"input_tokens":7,"output_tokens":8}}"""))
        assertEquals(null, read(ProviderPreset.ANTHROPIC, "$content}"))
    }

    @Test fun modelList() {
        FakeServer(answer = """{"data":[{"id":"b"},{"id":"a"}]}""").use { server ->
            assertEquals(listOf("a", "b"), ProviderPreset.OPENAI.create(server.url, "k", "").listModels())
            assertEquals("GET /models HTTP/1.1", server.requestLine)
            assertEquals("NestNotebook (Android)", server.headers["user-agent"])
        }
    }

    @Test fun errorsAreReadable() {
        for ((status, body, expected) in listOf(
            // Desktop Java hides the body of a 401 for streamed requests; Android doesn't.
            Triple(401, "", "The API key was refused (401)."),
            Triple(402, """{"error":{"message":"Add credit"}}""", "The provider says there is no credit left (402): Add credit"),
            Triple(422, """{"detail":[{"loc":["body"],"msg":"field required","type":"x"}]}""", "The provider refused the request (422): field required"),
            Triple(400, """{"detail":{"status":"quota","message":"No credits"}}""", "The provider refused the request (400): No credits"),
            Triple(400, """[{"error":{"code":400,"message":"API key not valid"}}]""", "The provider refused the request (400): API key not valid"),
            Triple(502, "<html>oops</html>", "The provider has a problem right now (502)."),
        )) {
            FakeServer(status, body).use { server ->
                val e = assertThrows(ApiException::class.java) {
                    ProviderPreset.OPENAI.create(server.url, "k", "m").complete("s", listOf(LlmMessage(true, "q")))
                }
                assertEquals(expected, e.message)
            }
        }
    }

    @Test fun emptyElevenLabsBalanceIsNotCalledABadKey() {
        val expected = "Your ElevenLabs credit is used up. Add credit on their site, then try again."
        for (status in listOf(400, 401)) {
            assertEquals(expected, Http.describeError(status, """{"detail":{"status":"quota_exceeded","message":"0 credits remaining"}}"""))
        }
        assertEquals(expected, Http.describeError(401, """{"detail":{"type":"invalid_request","code":"quota_exceeded","message":"x"}}"""))
        assertEquals(
            "The API key was refused (401): Invalid API key",
            Http.describeError(401, """{"detail":{"status":"invalid_api_key","message":"Invalid API key"}}"""),
        )
        // Other providers must not be reported as ElevenLabs.
        assertEquals("Rate limit or quota reached (429): x", Http.describeError(429, """{"error":{"code":"quota_exceeded","message":"x"}}"""))
    }

    @Test fun redirectsAreNotFollowedWithTheKey() {
        FakeServer(answer = "{}").use { other ->
            FakeServer(302, "", "Location: ${other.url}/\r\n").use { server ->
                assertThrows(ApiException::class.java) { ProviderPreset.OPENAI.create(server.url, "k", "m").listModels() }
                assertEquals(0, other.requests)
            }
        }
    }

    @Test fun nonsenseAndEmptyAnswersAreErrors() {
        for (body in listOf("<html>", "[]", """{"choices":[]}""", """{"choices":[{"message":{"content":null}}]}""")) {
            FakeServer(answer = body).use { server ->
                assertThrows(ApiException::class.java) {
                    ProviderPreset.OPENAI.create(server.url, "k", "m").complete("s", listOf(LlmMessage(true, "q")))
                }
            }
        }
    }
}
