package com.binarynest.nestnotebook.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** Signature Otter.ai brand accents sampled from the iOS design system. */
val OtterBlue = Color(0xFF1350FF)
val OtterBluePressed = Color(0xFF0B42E0)
val RecordingAccent = Color(0xFFE53935)
val OtterAiPurple = Color(0xFF7B4DFF)

// Otter.ai's light palette sampled from the iOS reference screenshots:
// #FFFFFF background, #F4F5F7 secondary surface, #E9EAEE dividers, #D0D3DA outlines,
// #1350FF accent and #DAE4FF accent container. The app stays on this theme for now.
@Composable
fun otterMintContainer(): Color = Color(0xFFD6F5E8)

@Composable
fun otterOnMintContainer(): Color = Color(0xFF0B5C41)

@Composable
fun otterMintAccent(): Color = Color(0xFF0E9F6E)

@Composable
fun recordingContainer(): Color = Color(0xFFFDE8E8)

@Composable
fun onRecordingContainer(): Color = Color(0xFFC62828)

@Composable
fun highlightContainer(): Color = Color(0xFFFFF3C4)

@Composable
fun highlightBorder(): Color = Color(0xFFE3B93A)

private val light = lightColorScheme(
    primary = OtterBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDAE4FF),
    onPrimaryContainer = Color(0xFF0A2E99),
    secondary = Color(0xFF4E5D78),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF4F5F7),
    onSecondaryContainer = Color(0xFF1E2A42),
    tertiary = OtterAiPurple,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1EBFF),
    onTertiaryContainer = Color(0xFF3A1A8C),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF4F5F7),
    onSurfaceVariant = Color(0xFF5F6B7A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F5F7),
    surfaceContainer = Color(0xFFF4F5F7),
    surfaceContainerHigh = Color(0xFFE9EAEE),
    surfaceContainerHighest = Color(0xFFE9EAEE),
    outline = Color(0xFFD0D3DA),
    outlineVariant = Color(0xFFE9EAEE),
    error = Color(0xFFD93025),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEB),
    onErrorContainer = Color(0xFF8C1D18),
)

private val dark = darkColorScheme(
    primary = Color(0xFF5B93FF),
    onPrimary = Color(0xFF061E54),
    primaryContainer = Color(0xFF19325C),
    onPrimaryContainer = Color(0xFFD8E4FC),
    secondary = Color(0xFF9FB0C7),
    onSecondary = Color(0xFF162230),
    secondaryContainer = Color(0xFF243244),
    onSecondaryContainer = Color(0xFFDCE5F2),
    tertiary = Color(0xFFB89CFF),
    onTertiary = Color(0xFF281066),
    tertiaryContainer = Color(0xFF322359),
    onTertiaryContainer = Color(0xFFEADDFF),
    background = Color(0xFF18222B),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF18222B),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF24303E),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF121A22),
    surfaceContainerLow = Color(0xFF1E2936),
    surfaceContainer = Color(0xFF232F3E),
    surfaceContainerHigh = Color(0xFF2B3849),
    surfaceContainerHighest = Color(0xFF334255),
    outline = Color(0xFF5A6B80),
    outlineVariant = Color(0xFF2F3D4F),
    error = Color(0xFFFF7A70),
    onError = Color(0xFF4A0D0B),
    errorContainer = Color(0xFF491B1B),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val lightSpeakerPalette = listOf(
    Color(0xFFE3ECFF) to Color(0xFF1350FF),
    Color(0xFFEEE6FF) to Color(0xFF6B38EB),
    Color(0xFFD6F5E8) to Color(0xFF0B6B4B),
    Color(0xFFFFF0D9) to Color(0xFFB25900),
    Color(0xFFFFE4E6) to Color(0xFFC81E3A),
    Color(0xFFDDF3FA) to Color(0xFF0B6285),
)

private val darkSpeakerPalette = listOf(
    Color(0xFF1A3261) to Color(0xFF8CB4FF),
    Color(0xFF34245C) to Color(0xFFC6AEFF),
    Color(0xFF133B2E) to Color(0xFF7BE5BE),
    Color(0xFF4A2E10) to Color(0xFFFFC178),
    Color(0xFF4F1D26) to Color(0xFFFF98A6),
    Color(0xFF143A4A) to Color(0xFF82D6F5),
)

private val NestTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.copy(lineHeight = 20.sp),
    )
}

/** Deterministic tonal container + foreground pair for speaker avatars. */
@Composable
fun speakerColors(speakerId: String): Pair<Color, Color> {
    val number = Regex("""(\d+)$""").find(speakerId)?.value?.toIntOrNull()
    val index = abs(number ?: speakerId.hashCode()) % lightSpeakerPalette.size
    return lightSpeakerPalette[index]
}

@Composable
fun NestTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = light,
        typography = NestTypography,
        content = content,
    )
}
