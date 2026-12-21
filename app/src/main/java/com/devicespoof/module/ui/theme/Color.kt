/*
 * Copyright 2026 Mirage Contributors
 * Design system tokens adapted from Google's "Now in Android" (Apache License 2.0).
 */
package com.devicespoof.module.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Dark palette (Default)
val DarkCanvas = Color(0xFF0F1115)
val DarkSurface = Color(0xFF171A21)
val DarkSurfaceLow = Color(0xFF13161C)
val DarkSurfaceHigh = Color(0xFF1E232D)
val DarkSurfaceHighest = Color(0xFF262C38)
val DarkOnSurface = Color(0xFFF0F3F9)
val DarkOnSurfaceMuted = Color(0xFF98A2B5)
val DarkOutline = Color(0xFF384052)
val DarkOutlineSubtle = Color(0xFF242A36)
val DarkPrimary = Color(0xFF7C4DFF)
val DarkOnPrimary = Color(0xFFFFFFFF)
val DarkPrimaryContainer = Color(0xFF2C2150)
val DarkOnPrimaryContainer = Color(0xFFE7DEFF)
val DarkSecondary = Color(0xFF00E5FF)
val DarkSecondaryContainer = Color(0xFF0A323A)
val DarkOnSecondaryContainer = Color(0xFFB5F5FF)
val DarkOk = Color(0xFF3DDC84)
val DarkOkContainer = Color(0xFF132F21)
val DarkOnOkContainer = Color(0xFF9BF0BC)
val DarkWarn = Color(0xFFFFB020)
val DarkWarnContainer = Color(0xFF33250C)
val DarkOnWarnContainer = Color(0xFFFFD98A)
val DarkBad = Color(0xFFFF5C6C)
val DarkBadContainer = Color(0xFF38151A)
val DarkOnBadContainer = Color(0xFFFFB3BB)

// Light palette
val LightCanvas = Color(0xFFF5F6FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceLow = Color(0xFFF0F2F8)
val LightSurfaceHigh = Color(0xFFE8ECF4)
val LightSurfaceHighest = Color(0xFFDDE2EE)
val LightOnSurface = Color(0xFF14171F)
val LightOnSurfaceMuted = Color(0xFF565F73)
val LightOutline = Color(0xFFC4CBD9)
val LightOutlineSubtle = Color(0xFFE1E5EF)
val LightPrimary = Color(0xFF6533EE)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFEAE3FF)
val LightOnPrimaryContainer = Color(0xFF26006B)
val LightSecondary = Color(0xFF007E91)
val LightSecondaryContainer = Color(0xFFD3F5FA)
val LightOnSecondaryContainer = Color(0xFF003842)
val LightOk = Color(0xFF137A45)
val LightOkContainer = Color(0xFFD6F5E3)
val LightOnOkContainer = Color(0xFF06381D)
val LightWarn = Color(0xFFA36100)
val LightWarnContainer = Color(0xFFFDE9C4)
val LightOnWarnContainer = Color(0xFF3D2200)
val LightBad = Color(0xFFC42B37)
val LightBadContainer = Color(0xFFFFDCE0)
val LightOnBadContainer = Color(0xFF49050B)

val MirageDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkCanvas,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    background = DarkCanvas,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkOnSurfaceMuted,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = DarkBad,
    onError = Color.White,
    errorContainer = DarkBadContainer,
    onErrorContainer = DarkOnBadContainer
)

val MirageLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    background = LightCanvas,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightOnSurfaceMuted,
    surfaceContainerLowest = LightCanvas,
    surfaceContainerLow = LightSurfaceLow,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineSubtle,
    error = LightBad,
    onError = Color.White,
    errorContainer = LightBadContainer,
    onErrorContainer = LightOnBadContainer
)

@Immutable
data class MirageSemanticColors(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceLow: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val outlineSubtle: Color,
    val ok: Color,
    val okContainer: Color,
    val onOkContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val onWarnContainer: Color,
    val bad: Color,
    val badContainer: Color,
    val onBadContainer: Color
)

val DarkSemanticColors = MirageSemanticColors(
    isDark = true,
    canvas = DarkCanvas,
    surfaceLow = DarkSurfaceLow,
    surfaceHigh = DarkSurfaceHigh,
    surfaceHighest = DarkSurfaceHighest,
    outlineSubtle = DarkOutlineSubtle,
    ok = DarkOk,
    okContainer = DarkOkContainer,
    onOkContainer = DarkOnOkContainer,
    warn = DarkWarn,
    warnContainer = DarkWarnContainer,
    onWarnContainer = DarkOnWarnContainer,
    bad = DarkBad,
    badContainer = DarkBadContainer,
    onBadContainer = DarkOnBadContainer
)

val LightSemanticColors = MirageSemanticColors(
    isDark = false,
    canvas = LightCanvas,
    surfaceLow = LightSurfaceLow,
    surfaceHigh = LightSurfaceHigh,
    surfaceHighest = LightSurfaceHighest,
    outlineSubtle = LightOutlineSubtle,
    ok = LightOk,
    okContainer = LightOkContainer,
    onOkContainer = LightOnOkContainer,
    warn = LightWarn,
    warnContainer = LightWarnContainer,
    onWarnContainer = LightOnWarnContainer,
    bad = LightBad,
    badContainer = LightBadContainer,
    onBadContainer = LightOnBadContainer
)
