package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.data.ThemeChoice
import kotlin.math.abs

// Nest's own look: a green-teal, the amber of the nest in the app icon, and warm paper greys.
// Every pair of text and background here is checked for contrast in ThemeTest.

/** Colours with a meaning that Material's scheme has no place for. */
@Immutable
class NestColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val recording: Color,
    val onRecording: Color,
    val recordingContainer: Color,
    val onRecordingContainer: Color,
    val highlight: Color,
    val highlightBorder: Color,
    /** The word being spoken during playback. */
    val spokenWord: Color,
    val onSpokenWord: Color,
    /** Background and text of each speaker's initials. */
    val speakers: List<Pair<Color, Color>>,
)

internal val lightScheme = lightColorScheme(
    primary = Color(0xFF0F6A5F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFEAE4),
    onPrimaryContainer = Color(0xFF0A3F38),
    secondary = Color(0xFF5E5749),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFE9DF),
    onSecondaryContainer = Color(0xFF332E25),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE2B8),
    onTertiaryContainer = Color(0xFF4A2C00),
    background = Color(0xFFFBF8F3),
    onBackground = Color(0xFF1F1B16),
    surface = Color(0xFFFBF8F3),
    onSurface = Color(0xFF1F1B16),
    surfaceVariant = Color(0xFFEFE9DF),
    onSurfaceVariant = Color(0xFF5C554B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4EFE7),
    surfaceContainer = Color(0xFFEFE9DF),
    surfaceContainerHigh = Color(0xFFE8E1D5),
    surfaceContainerHighest = Color(0xFFE0D8CA),
    outline = Color(0xFF857C6F),
    outlineVariant = Color(0xFFE2DACD),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE3E0),
    onErrorContainer = Color(0xFF7D1712),
)

// Cards use surfaceContainerLowest, so here it is a little lighter than the background, not darker.
internal val darkScheme = darkColorScheme(
    primary = Color(0xFF7FD1C1),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF17493F),
    onPrimaryContainer = Color(0xFFC5EFE5),
    secondary = Color(0xFFCFC5B4),
    onSecondary = Color(0xFF353024),
    secondaryContainer = Color(0xFF3A352C),
    onSecondaryContainer = Color(0xFFEBE1CF),
    tertiary = Color(0xFFF2B968),
    onTertiary = Color(0xFF472A00),
    tertiaryContainer = Color(0xFF5A3A0A),
    onTertiaryContainer = Color(0xFFFFE2B8),
    background = Color(0xFF161412),
    onBackground = Color(0xFFEDE6DC),
    surface = Color(0xFF161412),
    onSurface = Color(0xFFEDE6DC),
    surfaceVariant = Color(0xFF2A2622),
    onSurfaceVariant = Color(0xFFB5AC9F),
    surfaceContainerLowest = Color(0xFF1E1B18),
    surfaceContainerLow = Color(0xFF24211D),
    surfaceContainer = Color(0xFF2A2622),
    surfaceContainerHigh = Color(0xFF332F2A),
    surfaceContainerHighest = Color(0xFF3D3832),
    outline = Color(0xFF8F8678),
    outlineVariant = Color(0xFF3B3631),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5C1A16),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val lightNestColors = NestColors(
    success = Color(0xFF2E7D4F),
    successContainer = Color(0xFFD9EEDD),
    onSuccessContainer = Color(0xFF1B5E3A),
    recording = Color(0xFFC62828),
    onRecording = Color(0xFFFFFFFF),
    recordingContainer = Color(0xFFFCE4E1),
    onRecordingContainer = Color(0xFFA31F1F),
    highlight = Color(0xFFFFF0C2),
    highlightBorder = Color(0xFFD9A62E),
    spokenWord = Color(0xFFB5DED5),
    onSpokenWord = Color(0xFF0A3F38),
    speakers = listOf(
        Color(0xFFCFEAE4) to Color(0xFF0A5249),
        Color(0xFFFFE2B8) to Color(0xFF7A4700),
        Color(0xFFE9E1F5) to Color(0xFF5B3A91),
        Color(0xFFFADDD9) to Color(0xFF9C2B22),
        Color(0xFFDCE7F5) to Color(0xFF234F85),
        Color(0xFFE6EBCF) to Color(0xFF4C5A12),
    ),
)

internal val darkNestColors = NestColors(
    success = Color(0xFF6FCF97),
    successContainer = Color(0xFF1F3D2B),
    onSuccessContainer = Color(0xFFA9DDB9),
    recording = Color(0xFFFF8A80),
    onRecording = Color(0xFF4A0505),
    recordingContainer = Color(0xFF4A1F1C),
    onRecordingContainer = Color(0xFFFFC9C3),
    highlight = Color(0xFF40340F),
    highlightBorder = Color(0xFF8F7222),
    spokenWord = Color(0xFF2A6357),
    onSpokenWord = Color(0xFFE0FFF7),
    speakers = listOf(
        Color(0xFF17493F) to Color(0xFF9FE3D5),
        Color(0xFF52370F) to Color(0xFFFFCF8A),
        Color(0xFF3C2E57) to Color(0xFFD5C1F7),
        Color(0xFF54241F) to Color(0xFFFFB9B0),
        Color(0xFF213B5A) to Color(0xFFAFCFF7),
        Color(0xFF3A4214) to Color(0xFFD3DF93),
    ),
)

private val LocalNestColors = staticCompositionLocalOf { lightNestColors }

val nestColors: NestColors
    @Composable get() = LocalNestColors.current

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

/** The same speaker always gets the same background and text colour. */
@Composable
fun speakerColors(speakerId: String): Pair<Color, Color> {
    val number = Regex("""(\d+)$""").find(speakerId)?.value?.toIntOrNull()
    val palette = nestColors.speakers
    return palette[abs(number ?: speakerId.hashCode()) % palette.size]
}

@Composable
fun isDark(choice: ThemeChoice): Boolean = when (choice) {
    ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
}

@Composable
fun NestTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalNestColors provides if (dark) darkNestColors else lightNestColors) {
        MaterialTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            typography = NestTypography,
            content = content,
        )
    }
}
