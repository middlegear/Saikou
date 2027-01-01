package ani.saikou.compose

import ani.saikou.setLegacyBarColors



import android.app.Activity
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import ani.saikou.settings.appearance.MaterialPalette
import ani.saikou.settings.appearance.Accent
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.google.android.material.color.DynamicColors
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import ani.saikou.R
import ani.saikou.loadData

import ani.saikou.settings.UserInterfaceSettings

internal val LocalCustomPalette = staticCompositionLocalOf { false }

private val SaikouLightScheme = lightColorScheme(
    primary = primaryLight,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight,
    onPrimaryContainer = onPrimaryContainerLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    background = backgroundLight,
    onBackground = onBackgroundLight,
    surface = surfaceLight,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight,
    onSurfaceVariant = onSurfaceVariantLight
)

private val SaikouDarkScheme = darkColorScheme(
    primary = primaryDark,
    onPrimary = onPrimaryDark,
    primaryContainer = primaryContainerDark,
    onPrimaryContainer = onPrimaryContainerDark,
    secondary = secondaryDark,
    onSecondary = onSecondaryDark,
    background = backgroundDark,
    onBackground = onBackgroundDark,
    surface = surfaceDark,
    onSurface = onSurfaceDark,
    surfaceVariant = surfaceVariantDark,
    onSurfaceVariant = onSurfaceVariantDark
)

private val PoppinsFontFamily = FontFamily(
    Font(R.font.poppins_thin, FontWeight.Thin),
    Font(R.font.poppins, FontWeight.Normal),
    Font(R.font.poppins_semi_bold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

private val AppTypography = Typography(

    headlineLarge = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),


    titleLarge = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),


    bodyLarge = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),


    labelLarge = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = PoppinsFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun SaikouTheme(
    forceDarkTheme: Boolean? = null,
    content: @Composable () -> Unit
) {


    val isDark = forceDarkTheme ?: run {
        val uiSettings = remember { loadData<UserInterfaceSettings>("ui_settings", toast = false) }
        when (uiSettings?.darkMode) {
            true -> true
            false -> false
            null -> isSystemInDarkTheme()
        }
    }

    val context = LocalContext.current
    val palette = MaterialPalette.current
    val material = palette.material
    val custom = material || palette.accent != Accent.Pink || (isDark && !palette.amoled)
    val colorScheme = remember(context, palette, isDark) {
        val base = when {
            !material -> if (isDark) SaikouDarkScheme else SaikouLightScheme
            Build.VERSION.SDK_INT >= 31 && DynamicColors.isDynamicColorAvailable() ->
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            isDark -> darkColorScheme()
            else -> lightColorScheme()
        }
        val accented = if (material || palette.accent == Accent.Pink) base else {
            val primary = Color(ContextCompat.getColor(context, palette.accent.color))
            base.copy(primary = primary, primaryContainer = primary,
                onPrimary = if (isDark) Color.Black else Color.White,
                onPrimaryContainer = if (isDark) Color.Black else Color.White)
        }
        when {
            isDark && palette.amoled -> accented.copy(background = Color.Black, surface = Color.Black)
            material -> accented.copy(background = accented.surface)
            isDark -> accented.copy(background = Color(0xFF121212), surface = Color(0xFF121212))
            else -> accented
        }
    }
    val view = LocalView.current

    if (!view.isInEditMode && view.context is Activity) {
        val window = (view.context as Activity).window

        SideEffect {
            window.setLegacyBarColors(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)

            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(LocalCustomPalette provides custom) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
