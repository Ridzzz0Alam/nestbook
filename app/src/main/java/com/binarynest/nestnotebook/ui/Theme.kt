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

// Crisp Otter-inspired palette: pure white canvas, cool neutral surfaces, electric cobalt blue,
// and a deep cool navy-slate dark mode. Every text/surface pair is verified in ThemeTest.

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
    primary = Color(0xFF094DFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8F0FF),
    onPrimaryContainer = Color(0xFF062B8F),
    secondary = Color(0xFF4B5565),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEEF2F8),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF7C2AE8),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF4C1D95),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFF1F4F9),
    onSurfaceVariant = Color(0xFF4F5B6E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F8FC),
    surfaceContainer = Color(0xFFEEF2F7),
    surfaceContainerHigh = Color(0xFFE5EAF2),
    surfaceContainerHighest = Color(0xFFDCE2EC),
    outline = Color(0xFF7E8A9E),
    outlineVariant = Color(0xFFE4E8F1),
    error = Color(0xFFD92D20),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEECEB),
    onErrorContainer = Color(0xFF8A1C14),
)

// Cards and settings rows use surfaceContainerLowest, elevated subtly above the deep navy background.
internal val darkScheme = darkColorScheme(
    primary = Color(0xFF78A9FF),
    onPrimary = Color(0xFF041E5C),
    primaryContainer = Color(0xFF162C54),
    onPrimaryContainer = Color(0xFFDCE9FF),
    secondary = Color(0xFF9BA8BE),
    onSecondary = Color(0xFF182230),
    secondaryContainer = Color(0xFF233042),
    onSecondaryContainer = Color(0xFFDCE4F0),
    tertiary = Color(0xFFD09BFF),
    onTertiary = Color(0xFF380D6B),
    tertiaryContainer = Color(0xFF341B54),
    onTertiaryContainer = Color(0xFFF0DBFF),
    background = Color(0xFF121A24),
    onBackground = Color(0xFFF0F4FA),
    surface = Color(0xFF121A24),
    onSurface = Color(0xFFF0F4FA),
    surfaceVariant = Color(0xFF222E3E),
    onSurfaceVariant = Color(0xFF9FAEC4),
    surfaceContainerLowest = Color(0xFF1B2635),
    surfaceContainerLow = Color(0xFF141D28),
    surfaceContainer = Color(0xFF202C3C),
    surfaceContainerHigh = Color(0xFF28364A),
    surfaceContainerHighest = Color(0xFF32435A),
    outline = Color(0xFF78889F),
    outlineVariant = Color(0xFF2B3A4E),
    error = Color(0xFFFF8F87),
    onError = Color(0xFF520704),
    errorContainer = Color(0xFF4D1715),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val lightNestColors = NestColors(
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    recording = Color(0xFFDC2626),
    onRecording = Color(0xFFFFFFFF),
    recordingContainer = Color(0xFFFEE8E7),
    onRecordingContainer = Color(0xFF991B1B),
    highlight = Color(0xFFFEF3C7),
    highlightBorder = Color(0xFFF59E0B),
    spokenWord = Color(0xFFD6E6FF),
    onSpokenWord = Color(0xFF062B8F),
    speakers = listOf(
        Color(0xFFE5EEFF) to Color(0xFF0A3CD1),
        Color(0xFFFCE7F8) to Color(0xFF9D009D),
        Color(0xFFE0F2FE) to Color(0xFF0369A1),
        Color(0xFFDCFCE7) to Color(0xFF166534),
        Color(0xFFFEF3C7) to Color(0xFF92400E),
        Color(0xFFF3E8FF) to Color(0xFF6B21A8),
    ),
)

internal val darkNestColors = NestColors(
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF123822),
    onSuccessContainer = Color(0xFFA7F3D0),
    recording = Color(0xFFFF7A73),
    onRecording = Color(0xFF4A0505),
    recordingContainer = Color(0xFF451819),
    onRecordingContainer = Color(0xFFFFD1CE),
    highlight = Color(0xFF42330A),
    highlightBorder = Color(0xFFCA8A04),
    spokenWord = Color(0xFF1C3B70),
    onSpokenWord = Color(0xFFE0EDFF),
    speakers = listOf(
        Color(0xFF162E59) to Color(0xFF9BC2FF),
        Color(0xFF4A144A) to Color(0xFFF5AEF5),
        Color(0xFF12364A) to Color(0xFF8BD8FA),
        Color(0xFF133824) to Color(0xFF8CE6B0),
        Color(0xFF47300D) to Color(0xFFFCD082),
        Color(0xFF351D52) to Color(0xFFD9B8FF),
    ),
)

private val LocalNestColors = staticCompositionLocalOf { lightNestColors }

val nestColors: NestColors
    @Composable get() = LocalNestColors.current

private val NestTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp),
        titleLarge = base.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleMedium = base.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp),
        titleSmall = base.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.05).sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = base.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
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
