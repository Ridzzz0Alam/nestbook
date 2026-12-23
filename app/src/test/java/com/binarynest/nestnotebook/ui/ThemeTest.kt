package com.binarynest.nestnotebook.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Test

/** Contrast after WCAG: 4.5 for text, 3 for icons and controls. */
class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun tooWeak(scheme: ColorScheme, nest: NestColors): List<String> = with(scheme) {
        val plain = mapOf(
            "background" to background, "card" to surfaceContainerLowest, "low" to surfaceContainerLow,
            "container" to surfaceContainer, "high" to surfaceContainerHigh,
        )
        val text = buildList {
            for ((name, back) in plain) {
                add(Triple("onSurface on $name", onSurface, back))
                add(Triple("onSurfaceVariant on $name", onSurfaceVariant, back))
            }
            for (name in listOf("background", "card", "low")) {
                add(Triple("primary on $name", primary, plain.getValue(name)))
                add(Triple("error on $name", error, plain.getValue(name)))
                add(Triple("recording on $name", nest.recording, plain.getValue(name)))
            }
            add(Triple("onPrimary", onPrimary, primary))
            add(Triple("onPrimaryContainer", onPrimaryContainer, primaryContainer))
            add(Triple("primary on its container", primary, primaryContainer))
            add(Triple("onSecondaryContainer", onSecondaryContainer, secondaryContainer))
            add(Triple("onTertiaryContainer", onTertiaryContainer, tertiaryContainer))
            add(Triple("onError", onError, error))
            add(Triple("onErrorContainer", onErrorContainer, errorContainer))
            add(Triple("onSuccessContainer", nest.onSuccessContainer, nest.successContainer))
            add(Triple("onRecording", nest.onRecording, nest.recording))
            add(Triple("onRecordingContainer", nest.onRecordingContainer, nest.recordingContainer))
            add(Triple("text on highlight", onSurface, nest.highlight))
            add(Triple("spoken word", nest.onSpokenWord, nest.spokenWord))
            nest.speakers.forEachIndexed { i, (back, front) -> add(Triple("speaker $i", front, back)) }
        }
        val controls = listOf(
            Triple("outline", outline, background),
            Triple("success", nest.success, background),
            Triple("recording icon", nest.recording, nest.recordingContainer),
        )
        text.filter { contrast(it.second, it.third) < 4.5f }.map { "${it.first} ${contrast(it.second, it.third)}" } +
            controls.filter { contrast(it.second, it.third) < 3f }.map { "${it.first} ${contrast(it.second, it.third)}" }
    }

    @Test
    fun lightIsReadable() = assertEquals(emptyList<String>(), tooWeak(lightScheme, lightNestColors))

    @Test
    fun darkIsReadable() = assertEquals(emptyList<String>(), tooWeak(darkScheme, darkNestColors))
}
