package com.driver.ax1.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.driver.ax1.R

enum class Ax1ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "Sistem"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
}

enum class Ax1MaterialPalette(
    val id: String,
    val label: String,
    val swatchLight: Color,
    val swatchDark: Color,
    val light: ColorScheme,
    val dark: ColorScheme,
) {
    MONOCHROME(
        id = "monochrome",
        label = "Monochrome",
        swatchLight = Color(0xFF1F2124),
        swatchDark = Color(0xFFE2E2E6),
        light = lightColorScheme(
            primary = Color(0xFF1A1C1E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE2E4E9),
            onPrimaryContainer = Color(0xFF141618),
            secondary = Color(0xFF53565C),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE8EAEE),
            onSecondaryContainer = Color(0xFF1F2126),
            tertiary = Color(0xFF3E5F7A),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFFAFAFC),
            onBackground = Color(0xFF141618),
            surface = Color(0xFFF3F4F6),
            onSurface = Color(0xFF141618),
            surfaceVariant = Color(0xFFE8E9ED),
            onSurfaceVariant = Color(0xFF555860),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F6F8),
            surfaceContainer = Color(0xFFEEEEF1),
            surfaceContainerHigh = Color(0xFFE6E7EB),
            surfaceContainerHighest = Color(0xFFDFDFE5),
            outline = Color(0xFFC5C7CE),
            outlineVariant = Color(0xFFDCDDE3),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFFF0F1F4),
            onPrimary = Color(0xFF141518),
            primaryContainer = Color(0xFF33363C),
            onPrimaryContainer = Color(0xFFF1F2F6),
            secondary = Color(0xFFC6C8CE),
            onSecondary = Color(0xFF282A2F),
            secondaryContainer = Color(0xFF2B2D33),
            onSecondaryContainer = Color(0xFFE2E4E9),
            tertiary = Color(0xFFA7C8E6),
            onTertiary = Color(0xFF10334C),
            background = Color(0xFF101114),
            onBackground = Color(0xFFECEEF2),
            surface = Color(0xFF17181C),
            onSurface = Color(0xFFECEEF2),
            surfaceVariant = Color(0xFF22242A),
            onSurfaceVariant = Color(0xFF9EA2AB),
            surfaceContainerLowest = Color(0xFF0C0D10),
            surfaceContainerLow = Color(0xFF16171B),
            surfaceContainer = Color(0xFF1B1D22),
            surfaceContainerHigh = Color(0xFF24262C),
            surfaceContainerHighest = Color(0xFF2E3037),
            outline = Color(0xFF43464E),
            outlineVariant = Color(0xFF2B2E35),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    ),
    OCEAN(
        id = "ocean",
        label = "Ocean Blue",
        swatchLight = Color(0xFF1B6EF3),
        swatchDark = Color(0xFFA8C7FA),
        light = lightColorScheme(
            primary = Color(0xFF1B6EF3),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD3E3FD),
            onPrimaryContainer = Color(0xFF041E49),
            secondary = Color(0xFF535F70),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD7E3F7),
            onSecondaryContainer = Color(0xFF101C2B),
            tertiary = Color(0xFF6B5778),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFF8F9FD),
            onBackground = Color(0xFF191C20),
            surface = Color(0xFFF2F4F9),
            onSurface = Color(0xFF191C20),
            surfaceVariant = Color(0xFFE1E5EF),
            onSurfaceVariant = Color(0xFF44474E),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F5FA),
            surfaceContainer = Color(0xFFECEFF6),
            surfaceContainerHigh = Color(0xFFE6E9F0),
            surfaceContainerHighest = Color(0xFFDFE3EA),
            outline = Color(0xFF74777F),
            outlineVariant = Color(0xFFC4C7D0),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFFA8C7FA),
            onPrimary = Color(0xFF062E6F),
            primaryContainer = Color(0xFF0842A0),
            onPrimaryContainer = Color(0xFFD3E3FD),
            secondary = Color(0xFFBBC7DB),
            onSecondary = Color(0xFF253140),
            secondaryContainer = Color(0xFF334054),
            onSecondaryContainer = Color(0xFFD7E3F7),
            tertiary = Color(0xFFD6BEE4),
            onTertiary = Color(0xFF3B2948),
            background = Color(0xFF0F131A),
            onBackground = Color(0xFFE2E5EC),
            surface = Color(0xFF151921),
            onSurface = Color(0xFFE2E5EC),
            surfaceVariant = Color(0xFF222833),
            onSurfaceVariant = Color(0xFF9EA6B4),
            surfaceContainerLowest = Color(0xFF0B0E14),
            surfaceContainerLow = Color(0xFF151921),
            surfaceContainer = Color(0xFF1B2029),
            surfaceContainerHigh = Color(0xFF242A34),
            surfaceContainerHighest = Color(0xFF2E3541),
            outline = Color(0xFF48505E),
            outlineVariant = Color(0xFF2C3340),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    ),
    EMERALD(
        id = "emerald",
        label = "Emerald",
        swatchLight = Color(0xFF006C4C),
        swatchDark = Color(0xFF6CDCA7),
        light = lightColorScheme(
            primary = Color(0xFF006C4C),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF89F8C7),
            onPrimaryContainer = Color(0xFF002114),
            secondary = Color(0xFF4D6357),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFCFE9D9),
            onSecondaryContainer = Color(0xFF092016),
            tertiary = Color(0xFF3D6373),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFF6FBF7),
            onBackground = Color(0xFF171D1A),
            surface = Color(0xFFEFF5F1),
            onSurface = Color(0xFF171D1A),
            surfaceVariant = Color(0xFFDEE6E0),
            onSurfaceVariant = Color(0xFF404943),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF0F6F2),
            surfaceContainer = Color(0xFFE9F0EC),
            surfaceContainerHigh = Color(0xFFE3EAE6),
            surfaceContainerHighest = Color(0xFFDDE4E0),
            outline = Color(0xFF707973),
            outlineVariant = Color(0xFFC0C9C2),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFF6CDCA7),
            onPrimary = Color(0xFF003826),
            primaryContainer = Color(0xFF005138),
            onPrimaryContainer = Color(0xFF89F8C7),
            secondary = Color(0xFFB3CCBE),
            onSecondary = Color(0xFF1F352B),
            secondaryContainer = Color(0xFF2E473B),
            onSecondaryContainer = Color(0xFFCFE9D9),
            tertiary = Color(0xFFA5CCDF),
            onTertiary = Color(0xFF073543),
            background = Color(0xFF0E1512),
            onBackground = Color(0xFFDFE6E1),
            surface = Color(0xFF141C18),
            onSurface = Color(0xFFDFE6E1),
            surfaceVariant = Color(0xFF1F2A25),
            onSurfaceVariant = Color(0xFF99A79F),
            surfaceContainerLowest = Color(0xFF0A100D),
            surfaceContainerLow = Color(0xFF141C18),
            surfaceContainer = Color(0xFF1A231E),
            surfaceContainerHigh = Color(0xFF222C27),
            surfaceContainerHighest = Color(0xFF2B3630),
            outline = Color(0xFF44524B),
            outlineVariant = Color(0xFF29352F),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    ),
    VIOLET(
        id = "violet",
        label = "Violet",
        swatchLight = Color(0xFF5B4FCF),
        swatchDark = Color(0xFFC7BFFF),
        light = lightColorScheme(
            primary = Color(0xFF5B4FCF),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE4DFFF),
            onPrimaryContainer = Color(0xFF180064),
            secondary = Color(0xFF5D5C72),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE2E0F9),
            onSecondaryContainer = Color(0xFF1A1A2C),
            tertiary = Color(0xFF79536A),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFFAF8FE),
            onBackground = Color(0xFF1B1B21),
            surface = Color(0xFFF4F2F9),
            onSurface = Color(0xFF1B1B21),
            surfaceVariant = Color(0xFFE5E1EE),
            onSurfaceVariant = Color(0xFF474650),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F2FA),
            surfaceContainer = Color(0xFFEFECF5),
            surfaceContainerHigh = Color(0xFFE9E6EF),
            surfaceContainerHighest = Color(0xFFE3DFE9),
            outline = Color(0xFF787681),
            outlineVariant = Color(0xFFC8C5D1),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFFC7BFFF),
            onPrimary = Color(0xFF2B1B9C),
            primaryContainer = Color(0xFF4336B5),
            onPrimaryContainer = Color(0xFFE4DFFF),
            secondary = Color(0xFFC6C4DC),
            onSecondary = Color(0xFF2F2E42),
            secondaryContainer = Color(0xFF3E3D53),
            onSecondaryContainer = Color(0xFFE2E0F9),
            tertiary = Color(0xFFE9B9D3),
            onTertiary = Color(0xFF46263A),
            background = Color(0xFF121218),
            onBackground = Color(0xFFE5E2EC),
            surface = Color(0xFF181820),
            onSurface = Color(0xFFE5E2EC),
            surfaceVariant = Color(0xFF24232E),
            onSurfaceVariant = Color(0xFFA2A0B0),
            surfaceContainerLowest = Color(0xFF0D0D13),
            surfaceContainerLow = Color(0xFF181820),
            surfaceContainer = Color(0xFF1E1E27),
            surfaceContainerHigh = Color(0xFF272632),
            surfaceContainerHighest = Color(0xFF31303D),
            outline = Color(0xFF4B4A59),
            outlineVariant = Color(0xFF302E3C),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    ),
    AMBER(
        id = "amber",
        label = "Amber",
        swatchLight = Color(0xFF8B5000),
        swatchDark = Color(0xFFFFB86B),
        light = lightColorScheme(
            primary = Color(0xFF8B5000),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFDCBC),
            onPrimaryContainer = Color(0xFF2D1600),
            secondary = Color(0xFF725A42),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFEDDBE),
            onSecondaryContainer = Color(0xFF281806),
            tertiary = Color(0xFF58633A),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFFFFBF7),
            onBackground = Color(0xFF201B16),
            surface = Color(0xFFF9F3EC),
            onSurface = Color(0xFF201B16),
            surfaceVariant = Color(0xFFEDE1D5),
            onSurfaceVariant = Color(0xFF50453A),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAF4ED),
            surfaceContainer = Color(0xFFF4EDE6),
            surfaceContainerHigh = Color(0xFFEEE7DF),
            surfaceContainerHighest = Color(0xFFE8E1D9),
            outline = Color(0xFF827568),
            outlineVariant = Color(0xFFD4C4B6),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFFFFB86B),
            onPrimary = Color(0xFF4A2800),
            primaryContainer = Color(0xFF6A3B00),
            onPrimaryContainer = Color(0xFFFFDCBC),
            secondary = Color(0xFFE1C1A3),
            onSecondary = Color(0xFF402C18),
            secondaryContainer = Color(0xFF4F3922),
            onSecondaryContainer = Color(0xFFFEDDBE),
            tertiary = Color(0xFFBFCC9A),
            onTertiary = Color(0xFF2A3411),
            background = Color(0xFF17120D),
            onBackground = Color(0xFFECE2D9),
            surface = Color(0xFF1E1812),
            onSurface = Color(0xFFECE2D9),
            surfaceVariant = Color(0xFF2C241D),
            onSurfaceVariant = Color(0xFFACA094),
            surfaceContainerLowest = Color(0xFF120D09),
            surfaceContainerLow = Color(0xFF1E1812),
            surfaceContainer = Color(0xFF251E17),
            surfaceContainerHigh = Color(0xFF2F271F),
            surfaceContainerHighest = Color(0xFF3A3128),
            outline = Color(0xFF564A3E),
            outlineVariant = Color(0xFF382F26),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    ),
    CRIMSON(
        id = "crimson",
        label = "Crimson",
        swatchLight = Color(0xFFB3261E),
        swatchDark = Color(0xFFF2B8B5),
        light = lightColorScheme(
            primary = Color(0xFFB3261E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFF9DEDC),
            onPrimaryContainer = Color(0xFF410E0B),
            secondary = Color(0xFF775654),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFFDAD6),
            onSecondaryContainer = Color(0xFF2C1513),
            tertiary = Color(0xFF705B2E),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFFFF8F7),
            onBackground = Color(0xFF211A19),
            surface = Color(0xFFFAF1F0),
            onSurface = Color(0xFF211A19),
            surfaceVariant = Color(0xFFF0DFDD),
            onSurfaceVariant = Color(0xFF534341),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFBF2F1),
            surfaceContainer = Color(0xFFF5ECEB),
            surfaceContainerHigh = Color(0xFFEFE6E5),
            surfaceContainerHighest = Color(0xFFE9E0DF),
            outline = Color(0xFF857371),
            outlineVariant = Color(0xFFD8C2BF),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        ),
        dark = darkColorScheme(
            primary = Color(0xFFF2B8B5),
            onPrimary = Color(0xFF601410),
            primaryContainer = Color(0xFF8C1D18),
            onPrimaryContainer = Color(0xFFF9DEDC),
            secondary = Color(0xFFE7BDB9),
            onSecondary = Color(0xFF442927),
            secondaryContainer = Color(0xFF563835),
            onSecondaryContainer = Color(0xFFFFDAD6),
            tertiary = Color(0xFFDFC38C),
            onTertiary = Color(0xFF3E2E04),
            background = Color(0xFF181111),
            onBackground = Color(0xFFEDE0DF),
            surface = Color(0xFF201818),
            onSurface = Color(0xFFEDE0DF),
            surfaceVariant = Color(0xFF2E2222),
            onSurfaceVariant = Color(0xFFB09E9C),
            surfaceContainerLowest = Color(0xFF120C0C),
            surfaceContainerLow = Color(0xFF201818),
            surfaceContainer = Color(0xFF271E1E),
            surfaceContainerHigh = Color(0xFF322727),
            surfaceContainerHighest = Color(0xFF3D3131),
            outline = Color(0xFF594645),
            outlineVariant = Color(0xFF3B2D2C),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        ),
    );

    companion object {
        fun fromId(id: String?): Ax1MaterialPalette =
            entries.firstOrNull { it.id == id } ?: OCEAN
    }
}

val Ax1SansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)

val Ax1MonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
)

val Ax1Typography = Typography(
    headlineSmall = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Ax1SansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

val Ax1Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

data class Ax1ThemePreferences(
    val mode: Ax1ThemeMode = Ax1ThemeMode.DARK,
    val palette: Ax1MaterialPalette = Ax1MaterialPalette.OCEAN,
    val dynamicColor: Boolean = false,
)

object Ax1ThemePrefs {
    private const val PREF_NAME = "ax1_theme_prefs"
    private const val KEY_MODE = "mode"
    private const val KEY_PALETTE = "palette"
    private const val KEY_DYNAMIC = "dynamic_color"

    fun load(context: Context): Ax1ThemePreferences {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val modeId = sp.getString(KEY_MODE, Ax1ThemeMode.DARK.id)
        val mode = Ax1ThemeMode.entries.firstOrNull { it.id == modeId } ?: Ax1ThemeMode.DARK
        val palette = Ax1MaterialPalette.fromId(sp.getString(KEY_PALETTE, Ax1MaterialPalette.OCEAN.id))
        val dynamic = sp.getBoolean(KEY_DYNAMIC, false)
        return Ax1ThemePreferences(mode = mode, palette = palette, dynamicColor = dynamic)
    }

    fun save(context: Context, prefs: Ax1ThemePreferences) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, prefs.mode.id)
            .putString(KEY_PALETTE, prefs.palette.id)
            .putBoolean(KEY_DYNAMIC, prefs.dynamicColor)
            .apply()
    }
}

@Composable
fun Ax1MaterialTheme(
    palette: Ax1MaterialPalette,
    darkTheme: Boolean,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> palette.dark
        else -> palette.light
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Ax1Typography,
        shapes = Ax1Shapes,
        content = content,
    )
}
