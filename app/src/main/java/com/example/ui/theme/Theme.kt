package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class AyeconetColors(
    val bubbleOutgoing: Color,
    val bubbleOutgoingBorder: Color,
    val bubbleIncoming: Color,
    val bubbleIncomingBorder: Color,
    val verifiedGreen: Color,
    val verifiedGreenContainer: Color,
    val goldAccent: Color,
    val goldHairline: Color,
    val subtleDivider: Color,
    val unreadBadge: Color,
    val unreadBadgeText: Color,
    val isDark: Boolean
)

val LocalAyeconetColors = staticCompositionLocalOf {
    AyeconetColors(
        bubbleOutgoing = ObsidianBubbleOutgoing,
        bubbleOutgoingBorder = ObsidianBubbleOutgoingBorder,
        bubbleIncoming = ObsidianBubbleIncoming,
        bubbleIncomingBorder = ObsidianBubbleIncomingBorder,
        verifiedGreen = VerifiedEmerald,
        verifiedGreenContainer = VerifiedEmeraldContainerDark,
        goldAccent = AyeconetGold,
        goldHairline = AyeconetGoldDeep,
        subtleDivider = ObsidianOutlineSubtle,
        unreadBadge = AyeconetGold,
        unreadBadgeText = OnGoldDark,
        isDark = true
    )
}

private val AyeconetDarkColorScheme = darkColorScheme(
    primary = AyeconetGold,
    onPrimary = OnGoldDark,
    primaryContainer = AyeconetGoldContainerDark,
    onPrimaryContainer = AyeconetGoldBright,
    secondary = VerifiedEmerald,
    onSecondary = Color(0xFF041A0D),
    secondaryContainer = VerifiedEmeraldContainerDark,
    onSecondaryContainer = VerifiedEmerald,
    tertiary = AyeconetGoldBright,
    onTertiary = OnGoldDark,
    background = ObsidianBackground,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = ObsidianTextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2E3340),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerRedContainerDark,
    onErrorContainer = Color(0xFFFFB4B4)
)

private val AyeconetLightColorScheme = lightColorScheme(
    primary = AyeconetGoldDark,
    onPrimary = Color.White,
    primaryContainer = AyeconetGoldContainerLight,
    onPrimaryContainer = Color(0xFF3E2D00),
    secondary = VerifiedEmeraldDark,
    onSecondary = Color.White,
    secondaryContainer = VerifiedEmeraldContainerLight,
    onSecondaryContainer = Color(0xFF06381D),
    tertiary = AyeconetGoldDeep,
    onTertiary = Color.White,
    background = IvoryBackground,
    onBackground = IvoryTextPrimary,
    surface = IvorySurface,
    onSurface = IvoryTextPrimary,
    surfaceVariant = IvorySurfaceElevated,
    onSurfaceVariant = IvoryTextSecondary,
    surfaceContainerLowest = IvorySurface,
    surfaceContainerLow = Color(0xFFFBF9F5),
    surfaceContainer = IvorySurfaceElevated,
    surfaceContainerHigh = IvorySurfaceHighest,
    surfaceContainerHighest = Color(0xFFDCD5C5),
    outline = IvoryOutline,
    outlineVariant = IvoryOutlineSubtle,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = DangerRedContainerLight,
    onErrorContainer = Color(0xFF410E0B)
)

val AyeconetShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AyeconetTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AyeconetDarkColorScheme else AyeconetLightColorScheme
    val extendedColors = if (darkTheme) {
        AyeconetColors(
            bubbleOutgoing = ObsidianBubbleOutgoing,
            bubbleOutgoingBorder = ObsidianBubbleOutgoingBorder,
            bubbleIncoming = ObsidianBubbleIncoming,
            bubbleIncomingBorder = ObsidianBubbleIncomingBorder,
            verifiedGreen = VerifiedEmerald,
            verifiedGreenContainer = VerifiedEmeraldContainerDark,
            goldAccent = AyeconetGold,
            goldHairline = AyeconetGoldDeep,
            subtleDivider = ObsidianOutlineSubtle,
            unreadBadge = AyeconetGold,
            unreadBadgeText = OnGoldDark,
            isDark = true
        )
    } else {
        AyeconetColors(
            bubbleOutgoing = IvoryBubbleOutgoing,
            bubbleOutgoingBorder = IvoryBubbleOutgoingBorder,
            bubbleIncoming = IvoryBubbleIncoming,
            bubbleIncomingBorder = IvoryBubbleIncomingBorder,
            verifiedGreen = VerifiedEmeraldDark,
            verifiedGreenContainer = VerifiedEmeraldContainerLight,
            goldAccent = AyeconetGoldDark,
            goldHairline = AyeconetGoldDeep,
            subtleDivider = IvoryOutlineSubtle,
            unreadBadge = AyeconetGoldDark,
            unreadBadgeText = Color.White,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalAyeconetColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AyeconetTypography,
            shapes = AyeconetShapes,
            content = content
        )
    }
}

object AyeconetThemeTokens {
    val colors: AyeconetColors
        @Composable
        get() = LocalAyeconetColors.current
}
