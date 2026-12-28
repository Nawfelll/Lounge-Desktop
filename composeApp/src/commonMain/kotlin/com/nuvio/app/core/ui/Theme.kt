package com.nuvio.app.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.nuvio.app.isDesktop
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.dm_sans_variable
import org.jetbrains.compose.resources.Font

val LocalAppTheme = staticCompositionLocalOf { AppTheme.ROSE }
val LocalThemePalette = staticCompositionLocalOf { ThemeColors.Rose }

val MaterialTheme.themePalette: ThemeColorPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalThemePalette.current

internal val LocalNuvioPlatformDensity = staticCompositionLocalOf<Density> {
    error("Platform density is unavailable outside NuvioTheme")
}

val MaterialTheme.appTheme: AppTheme
    @Composable
    @ReadOnlyComposable
    get() = LocalAppTheme.current

private fun contentColorFor(background: Color): Color =
    if (background.luminance() > 0.5f) Color(0xFF111111) else Color(0xFFF5F7F8)

private fun buildColorScheme(palette: ThemeColorPalette, amoled: Boolean = false) = darkColorScheme(
    primary = palette.secondary,
    onPrimary = LoungeColors.contentOn(palette.secondary, palette.onSecondary),
    primaryContainer = palette.focusBackground,
    onPrimaryContainer = contentColorFor(palette.focusBackground),
    secondary = palette.secondaryVariant,
    onSecondary = LoungeColors.contentOn(palette.secondaryVariant, palette.onSecondaryVariant),
    background = if (amoled) Color.Black else palette.background,
    onBackground = Color(0xFFF5F7F8),
    surface = palette.backgroundElevated,
    onSurface = Color(0xFFF5F7F8),
    surfaceVariant = palette.backgroundCard,
    onSurfaceVariant = Color(0xFF969CA3),
    outline = Color(0xFF252A2A),
    error = LoungeColors.error,
    onError = LoungeColors.ink,
)

@OptIn(
    androidx.compose.ui.text.ExperimentalTextApi::class,
    org.jetbrains.compose.resources.ExperimentalResourceApi::class,
)
@Composable
private fun dmSansFont(weight: FontWeight) = Font(
    Res.font.dm_sans_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

@Composable
private fun dmSansFamily(): FontFamily {
    val regular = dmSansFont(FontWeight.Normal)
    val medium = dmSansFont(FontWeight.Medium)
    val semiBold = dmSansFont(FontWeight.SemiBold)
    val bold = dmSansFont(FontWeight.Bold)
    return remember(regular, medium, semiBold, bold) {
        FontFamily(regular, medium, semiBold, bold)
    }
}

private fun nuvioTypography(family: FontFamily) = Typography(
    displayLarge = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.pageDisplay,
        lineHeight = NuvioTokens.LineHeight.pageDisplay,
        fontWeight = FontWeight.Bold,
        letterSpacing = NuvioTokens.LetterSpacing.pageDisplay,
    ),
    displayMedium = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.displaySm,
        lineHeight = NuvioTokens.LineHeight.displaySm,
        fontWeight = FontWeight.Bold,
    ),
    displaySmall = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleLg,
        lineHeight = NuvioTokens.LineHeight.titleLg,
        fontWeight = FontWeight.Bold,
    ),
    headlineLarge = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.headline,
        lineHeight = NuvioTokens.LineHeight.headline,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = NuvioTokens.LetterSpacing.headline,
    ),
    headlineMedium = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleMd,
        lineHeight = NuvioTokens.LineHeight.titleMd,
        fontWeight = FontWeight.SemiBold,
    ),
    headlineSmall = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleSm,
        lineHeight = NuvioTokens.LineHeight.titleSm,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleSm,
        lineHeight = NuvioTokens.LineHeight.materialTitleLarge,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyLg,
        lineHeight = NuvioTokens.LineHeight.bodyMd,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyMd,
        lineHeight = NuvioTokens.LineHeight.bodyMd,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyApp,
        lineHeight = NuvioTokens.LineHeight.bodyApp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyMd,
        lineHeight = NuvioTokens.LineHeight.bodyMd,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodySm,
        lineHeight = NuvioTokens.LineHeight.bodySm,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyMd,
        lineHeight = NuvioTokens.LineHeight.bodySm,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.labelSm,
        lineHeight = NuvioTokens.LineHeight.labelXs,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = NuvioTokens.LetterSpacing.label,
    ),
    labelSmall = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.labelXs,
        lineHeight = NuvioTokens.LineHeight.labelXs,
        fontWeight = FontWeight.Medium,
    ),
)

private fun nuvioTypeTokens(family: FontFamily) = NuvioTypeScale(
    labelXs = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.labelXs,
        lineHeight = NuvioTokens.LineHeight.labelXs,
        fontWeight = FontWeight.SemiBold,
    ),
    labelSm = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.labelSm,
        lineHeight = NuvioTokens.LineHeight.labelSm,
        fontWeight = FontWeight.SemiBold,
    ),
    bodySm = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodySm,
        lineHeight = NuvioTokens.LineHeight.bodySm,
        fontWeight = FontWeight.Normal,
    ),
    bodyMd = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyMd,
        lineHeight = NuvioTokens.LineHeight.bodyMd,
        fontWeight = FontWeight.Normal,
    ),
    bodyLg = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.bodyLg,
        lineHeight = NuvioTokens.LineHeight.bodyLg,
        fontWeight = FontWeight.Normal,
    ),
    titleSm = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleSm,
        lineHeight = NuvioTokens.LineHeight.titleSm,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMd = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleMd,
        lineHeight = NuvioTokens.LineHeight.titleMd,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLg = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.titleLg,
        lineHeight = NuvioTokens.LineHeight.titleLg,
        fontWeight = FontWeight.SemiBold,
    ),
    displaySm = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.displaySm,
        lineHeight = NuvioTokens.LineHeight.displaySm,
        fontWeight = FontWeight.Bold,
    ),
    displayMd = TextStyle(
        fontFamily = family,
        fontSize = NuvioTokens.Type.displayMd,
        lineHeight = NuvioTokens.LineHeight.displayMd,
        fontWeight = FontWeight.Bold,
    ),
)

private val NuvioRippleConfiguration = RippleConfiguration(
    color = Color.Black,
)

private const val NuvioDesktopFontScale = 1.08f
private const val NuvioDesktopBaseWidthDp = 1280f
private const val NuvioDesktopBaseHeightDp = 820f
private const val NuvioDesktopMinUiScale = 1f
private const val NuvioDesktopMaxUiScale = 1.18f

internal fun desktopUiScaleForWindow(widthDp: Float, heightDp: Float): Float {
    if (!isDesktop || widthDp <= 0f || heightDp <= 0f) return NuvioDesktopMinUiScale

    val rawScale = minOf(
        widthDp / NuvioDesktopBaseWidthDp,
        heightDp / NuvioDesktopBaseHeightDp,
    )
    return rawScale.coerceIn(NuvioDesktopMinUiScale, NuvioDesktopMaxUiScale)
}

@Composable
fun NuvioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    appTheme: AppTheme = AppTheme.ROSE,
    amoled: Boolean = false,
    desktopUiScale: Float = NuvioDesktopMinUiScale,
    customThemeColors: CustomThemeColors = CustomThemeColors.Default,
    content: @Composable () -> Unit,
) {
    val palette = remember(appTheme, customThemeColors) {
        ThemeColors.getColorPalette(appTheme, customThemeColors)
    }
    val colorScheme = buildColorScheme(palette, amoled = amoled)
    val tokens = defaultNuvioThemeTokens(palette, amoled = amoled, colorScheme = colorScheme)

    val family = dmSansFamily()
    val typography = remember(family) { nuvioTypography(family) }
    val typeTokens = remember(family) { nuvioTypeTokens(family) }
    val density = LocalDensity.current
    val effectiveDesktopUiScale = if (isDesktop) {
        desktopUiScale.coerceIn(NuvioDesktopMinUiScale, NuvioDesktopMaxUiScale)
    } else {
        NuvioDesktopMinUiScale
    }
    CompositionLocalProvider(
        LocalNuvioPlatformDensity provides density,
        LocalDensity provides Density(
            density = density.density * effectiveDesktopUiScale,
            fontScale = if (isDesktop) NuvioDesktopFontScale else 1f,
        ),
        LocalNuvioThemeTokens provides tokens,
        LocalNuvioTypeScale provides typeTokens,
        LocalRippleConfiguration provides NuvioRippleConfiguration,
        LocalAppTheme provides appTheme,
        LocalThemePalette provides palette,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
        ) {
            SkeletonAnimationProvider(content = content)
        }
    }
}
