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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.data.ThemeChoice
import kotlin.math.abs

// iOS-inspired grouped design system: #F2F2F7 cool grouped canvas with pure white inset cards in light mode,
// true black #000000 canvas with #1C1C1E elevated cards in dark mode, paired with Notewren Cobalt (#094DFF)
// and bundled Inter + JetBrains Mono typography. Every text/surface pair is verified in ThemeTest.

val InterFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val MonoFont = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
)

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
    primaryContainer = Color(0xFFE4EDFF),
    onPrimaryContainer = Color(0xFF062B8F),
    secondary = Color(0xFF4B5565),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9EDF5),
    onSecondaryContainer = Color(0xFF1C2434),
    tertiary = Color(0xFF7C2AE8),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF4C1D95),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF2F2F7),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF4A4E5A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F2F7),
    surfaceContainer = Color(0xFFE5E5EA),
    surfaceContainerHigh = Color(0xFFDCDCE2),
    surfaceContainerHighest = Color(0xFFD1D1D6),
    outline = Color(0xFF6E717C),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFCC1F1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEECEB),
    onErrorContainer = Color(0xFF8A1410),
)

// True black iOS dark mode with #1C1C1E elevated inset grouped containers.
internal val darkScheme = darkColorScheme(
    primary = Color(0xFF78ABFF),
    onPrimary = Color(0xFF001A4D),
    primaryContainer = Color(0xFF132A52),
    onPrimaryContainer = Color(0xFFDDEAFF),
    secondary = Color(0xFF9EA0AA),
    onSecondary = Color(0xFF18191D),
    secondaryContainer = Color(0xFF26262A),
    onSecondaryContainer = Color(0xFFE5E5EA),
    tertiary = Color(0xFFD09BFF),
    onTertiary = Color(0xFF380D6B),
    tertiaryContainer = Color(0xFF341B54),
    onTertiaryContainer = Color(0xFFF0DBFF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFA8A8B2),
    surfaceContainerLowest = Color(0xFF1C1C1E),
    surfaceContainerLow = Color(0xFF121214),
    surfaceContainer = Color(0xFF2C2C2E),
    surfaceContainerHigh = Color(0xFF363639),
    surfaceContainerHighest = Color(0xFF444448),
    outline = Color(0xFF8E8E93),
    outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF857D),
    onError = Color(0xFF520704),
    errorContainer = Color(0xFF4D1715),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val lightNestColors = NestColors(
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    recording = Color(0xFFD12026),
    onRecording = Color(0xFFFFFFFF),
    recordingContainer = Color(0xFFFEECEC),
    onRecordingContainer = Color(0xFF8E1418),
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
        displayLarge = base.displayLarge.copy(fontFamily = InterFont, fontWeight = FontWeight.Bold),
        displayMedium = base.displayMedium.copy(fontFamily = InterFont, fontWeight = FontWeight.Bold),
        displaySmall = base.displaySmall.copy(
            fontFamily = InterFont,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
        ),
        headlineLarge = base.headlineLarge.copy(
            fontFamily = InterFont,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        ),
        headlineMedium = base.headlineMedium.copy(
            fontFamily = InterFont,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.45).sp,
        ),
        headlineSmall = base.headlineSmall.copy(
            fontFamily = InterFont,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.35).sp,
        ),
        titleLarge = base.titleLarge.copy(
            fontFamily = InterFont,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
        ),
        titleMedium = base.titleMedium.copy(
            fontFamily = InterFont,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.15).sp,
        ),
        titleSmall = base.titleSmall.copy(
            fontFamily = InterFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.05).sp,
        ),
        bodyLarge = base.bodyLarge.copy(
            fontFamily = InterFont,
            fontSize = 15.5.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.Normal,
        ),
        bodyMedium = base.bodyMedium.copy(
            fontFamily = InterFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal,
        ),
        bodySmall = base.bodySmall.copy(
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
        ),
        labelLarge = base.labelLarge.copy(
            fontFamily = InterFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        labelMedium = base.labelMedium.copy(
            fontFamily = InterFont,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        ),
        labelSmall = base.labelSmall.copy(
            fontFamily = InterFont,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.1.sp,
        ),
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
