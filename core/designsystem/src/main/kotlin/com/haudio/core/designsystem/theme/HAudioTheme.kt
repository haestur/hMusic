package com.haudio.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.VisualStyle

public val LocalVisualStyle: ProvidableCompositionLocal<VisualStyle> =
    staticCompositionLocalOf { VisualStyle.MATERIAL_3 }

public val LocalIsDarkTheme: ProvidableCompositionLocal<Boolean> =
    staticCompositionLocalOf { false }

private val CobaltLight = lightColorScheme(
    primary = Color(0xFF1F5FA9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF555F71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD9E3F8),
    onSecondaryContainer = Color(0xFF121C2B),
    tertiary = Color(0xFF6F5675),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F9FF),
    onBackground = Color(0xFF181C22),
    surface = Color(0xFFF7F9FF),
    onSurface = Color(0xFF181C22),
)

private val CobaltDark = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF003063),
    primaryContainer = Color(0xFF00468B),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBDC7DC),
    onSecondary = Color(0xFF273141),
    secondaryContainer = Color(0xFF3E4758),
    onSecondaryContainer = Color(0xFFD9E3F8),
    tertiary = Color(0xFFDCBDE1),
    onTertiary = Color(0xFF3E2845),
    background = Color(0xFF101318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFE2E2E9),
)

private val EmeraldLight = lightColorScheme(
    primary = Color(0xFF0F6B54),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA2F2D5),
    onPrimaryContainer = Color(0xFF002117),
    secondary = Color(0xFF4B635A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE8DC),
    onSecondaryContainer = Color(0xFF072018),
    tertiary = Color(0xFF416277),
    onTertiary = Color(0xFFFFFFFF),
)

private val EmeraldDark = darkColorScheme(
    primary = Color(0xFF86D6BA),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF00513F),
    onPrimaryContainer = Color(0xFFA2F2D5),
    secondary = Color(0xFFB2CCC0),
    onSecondary = Color(0xFF1E352C),
    secondaryContainer = Color(0xFF344B42),
    onSecondaryContainer = Color(0xFFCDE8DC),
    tertiary = Color(0xFFA9CBE3),
    onTertiary = Color(0xFF0F3447),
)

private val AmberLight = lightColorScheme(
    primary = Color(0xFF8C4F00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCBE),
    onPrimaryContainer = Color(0xFF2D1600),
    secondary = Color(0xFF725A42),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFEDDBF),
    onSecondaryContainer = Color(0xFF291806),
    tertiary = Color(0xFF57633B),
    onTertiary = Color(0xFFFFFFFF),
)

private val AmberDark = darkColorScheme(
    primary = Color(0xFFFFB870),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF6A3B00),
    onPrimaryContainer = Color(0xFFFFDCBE),
    secondary = Color(0xFFE1C1A3),
    onSecondary = Color(0xFF402C18),
    secondaryContainer = Color(0xFF59422C),
    onSecondaryContainer = Color(0xFFFEDDBF),
    tertiary = Color(0xFFBECBA0),
    onTertiary = Color(0xFF2A3412),
)

private val CrimsonLight = lightColorScheme(
    primary = Color(0xFF9E273B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9DC),
    onPrimaryContainer = Color(0xFF400010),
    secondary = Color(0xFF765659),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9DC),
    onSecondaryContainer = Color(0xFF2C1518),
    tertiary = Color(0xFF775930),
    onTertiary = Color(0xFFFFFFFF),
)

private val CrimsonDark = darkColorScheme(
    primary = Color(0xFFFFB2B9),
    onPrimary = Color(0xFF630A20),
    primaryContainer = Color(0xFF80122A),
    onPrimaryContainer = Color(0xFFFFD9DC),
    secondary = Color(0xFFE5BDC0),
    onSecondary = Color(0xFF43292C),
    secondaryContainer = Color(0xFF5C3F42),
    onSecondaryContainer = Color(0xFFFFD9DC),
    tertiary = Color(0xFFE8C08E),
    onTertiary = Color(0xFF442C07),
)

private val VioletLight = lightColorScheme(
    primary = Color(0xFF5D43A6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF1A0062),
    secondary = Color(0xFF605B71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6DFF8),
    onSecondaryContainer = Color(0xFF1C192B),
    tertiary = Color(0xFF7C5267),
    onTertiary = Color(0xFFFFFFFF),
)

private val VioletDark = darkColorScheme(
    primary = Color(0xFFCDBEFC),
    onPrimary = Color(0xFF2F1275),
    primaryContainer = Color(0xFF452A8D),
    onPrimaryContainer = Color(0xFFE7DEFF),
    secondary = Color(0xFFCAC3DC),
    onSecondary = Color(0xFF322E41),
    secondaryContainer = Color(0xFF484458),
    onSecondaryContainer = Color(0xFFE6DFF8),
    tertiary = Color(0xFFEDB8D0),
    onTertiary = Color(0xFF482538),
)

private val MonochromeLight = lightColorScheme(
    primary = Color(0xFF2B2D31),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E4E9),
    onPrimaryContainer = Color(0xFF141518),
    secondary = Color(0xFF5A5D64),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E8EC),
    onSecondaryContainer = Color(0xFF191B1F),
    tertiary = Color(0xFF6C6F75),
    onTertiary = Color(0xFFFFFFFF),
)

private val MonochromeDark = darkColorScheme(
    primary = Color(0xFFE3E5EA),
    onPrimary = Color(0xFF1A1B1E),
    primaryContainer = Color(0xFF393B40),
    onPrimaryContainer = Color(0xFFF3F4F6),
    secondary = Color(0xFFC5C7CE),
    onSecondary = Color(0xFF2E3035),
    secondaryContainer = Color(0xFF44474D),
    onSecondaryContainer = Color(0xFFE3E5EA),
    tertiary = Color(0xFFB0B3BA),
    onTertiary = Color(0xFF282A2E),
)

private val HAudioTypography = Typography()

public object HAudioShapeTokens {
    public val SectionCard: RoundedCornerShape = RoundedCornerShape(20.dp)
    public val Artwork: RoundedCornerShape = RoundedCornerShape(12.dp)
    public val ListRow: RoundedCornerShape = RoundedCornerShape(14.dp)
    public val FormatBadge: RoundedCornerShape = RoundedCornerShape(8.dp)
    public val MiniPlayer: RoundedCornerShape = RoundedCornerShape(20.dp)
    public val DialogSheet: RoundedCornerShape = RoundedCornerShape(28.dp)
}

private val HAudioShapes = Shapes(
    extraSmall = HAudioShapeTokens.FormatBadge,
    small = HAudioShapeTokens.Artwork,
    medium = HAudioShapeTokens.SectionCard,
    large = HAudioShapeTokens.DialogSheet,
    extraLarge = RoundedCornerShape(32.dp),
)

public fun AccentPalette.previewSwatchColor(): Color = when (this) {
    AccentPalette.DYNAMIC -> Color(0xFF4F7AC7)
    AccentPalette.COBALT -> Color(0xFF1F5FA9)
    AccentPalette.EMERALD -> Color(0xFF0F6B54)
    AccentPalette.AMBER -> Color(0xFF8C4F00)
    AccentPalette.CRIMSON -> Color(0xFF9E273B)
    AccentPalette.VIOLET -> Color(0xFF5D43A6)
    AccentPalette.MONOCHROME -> Color(0xFF4A4D54)
}

@Composable
public fun HAudioTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    amoledBlack: Boolean = false,
    accentPalette: AccentPalette = AccentPalette.DYNAMIC,
    visualStyle: VisualStyle = VisualStyle.MATERIAL_3,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val baseScheme: ColorScheme = when (accentPalette) {
        AccentPalette.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) CobaltDark else CobaltLight
            }
        }

        AccentPalette.COBALT -> if (darkTheme) CobaltDark else CobaltLight
        AccentPalette.EMERALD -> if (darkTheme) EmeraldDark else EmeraldLight
        AccentPalette.AMBER -> if (darkTheme) AmberDark else AmberLight
        AccentPalette.CRIMSON -> if (darkTheme) CrimsonDark else CrimsonLight
        AccentPalette.VIOLET -> if (darkTheme) VioletDark else VioletLight
        AccentPalette.MONOCHROME -> if (darkTheme) MonochromeDark else MonochromeLight
    }

    val colorScheme = if (darkTheme && amoledBlack) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0D),
            surfaceContainer = Color(0xFF111116),
            surfaceContainerHigh = Color(0xFF18181F),
            surfaceContainerHighest = Color(0xFF21212A),
        )
    } else {
        baseScheme
    }

    CompositionLocalProvider(
        LocalVisualStyle provides visualStyle,
        LocalIsDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HAudioTypography,
            shapes = HAudioShapes,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = colorScheme.background,
                contentColor = colorScheme.onBackground,
                content = content,
            )
        }
    }
}
