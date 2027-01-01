package info.skyblond.nsp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.ui.graphics.Color

/** Deep teal-blue neutral palettes (light / dark) used when dynamic colour is unavailable. */
internal val AppLightColorScheme: ColorScheme = expressiveLightColorScheme().copy(
    primary = Color(0xFF0F5A66),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA6F3FF),
    onPrimaryContainer = Color(0xFF001F24),
    inversePrimary = Color(0xFF89D3E0),
    secondary = Color(0xFF2F636D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC5F6FF),
    onSecondaryContainer = Color(0xFF1A4A54),
    tertiary = Color(0xFF3E5B7E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5E3FF),
    onTertiaryContainer = Color(0xFF263F60),
    background = Color(0xFFF6FAFA),
    onBackground = Color(0xFF171D1E),
    surface = Color(0xFFF6FAFA),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF4F5),
    surfaceContainer = Color(0xFFE9EFF0),
    surfaceContainerHigh = Color(0xFFE3E9EA),
    surfaceContainerHighest = Color(0xFFDDE4E5),
    outline = Color(0xFF6F797A),
    outlineVariant = Color(0xFFBFC8CA)
)

internal val AppDarkColorScheme: ColorScheme = darkColorScheme().copy(
    primary = Color(0xFF8BD2DF),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF0F4F5A),
    onPrimaryContainer = Color(0xFFA6F3FF),
    inversePrimary = Color(0xFF0F5A66),
    secondary = Color(0xFFA9CED6),
    onSecondary = Color(0xFF003740),
    secondaryContainer = Color(0xFF234F58),
    onSecondaryContainer = Color(0xFFC5F6FF),
    tertiary = Color(0xFFA9C7EE),
    onTertiary = Color(0xFF0E2F4E),
    tertiaryContainer = Color(0xFF284563),
    onTertiaryContainer = Color(0xFFD5E3FF),
    background = Color(0xFF101414),
    onBackground = Color(0xFFDFE3E4),
    surface = Color(0xFF101414),
    onSurface = Color(0xFFDFE3E4),
    surfaceVariant = Color(0xFF3F484A),
    onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF0B0F10),
    surfaceContainerLow = Color(0xFF181C1D),
    surfaceContainer = Color(0xFF1C2021),
    surfaceContainerHigh = Color(0xFF262B2B),
    surfaceContainerHighest = Color(0xFF313636),
    outline = Color(0xFF899394),
    outlineVariant = Color(0xFF3F484A)
)
