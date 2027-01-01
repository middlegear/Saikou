package ani.saikou.settings.appearance

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.saikou.R
import com.google.android.material.color.DynamicColors

internal enum class Accent(val label: Int, val color: Int, val overlay: Int) {
    Pink(R.string.theme_pink, R.color.pink_200, 0),
    Blue(R.string.theme_blue, R.color.accent_blue, R.style.AccentBlue),
    Teal(R.string.theme_teal, R.color.accent_teal, R.style.AccentTeal),
    Purple(R.string.theme_purple, R.color.accent_purple, R.style.AccentPurple),
    Orange(R.string.theme_orange, R.color.accent_orange, R.style.AccentOrange)
}

internal data class Palette(val material: Boolean = false, val amoled: Boolean = true, val accent: Accent = Accent.Pink)

internal object MaterialPalette {
    var current by mutableStateOf(Palette())
        private set

    private fun preferences(context: Context) =
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun initialize(context: Context) {
        val prefs = preferences(context)
        val material = prefs.getBoolean("material_palette", false)
        val accent = prefs.getString("accent", null)
        current = Palette(material, prefs.getBoolean("amoled", !material),
            Accent.entries.firstOrNull { it.name == accent } ?: Accent.Pink)
    }

    fun save(context: Context, palette: Palette) {
        preferences(context).edit()
            .putBoolean("material_palette", palette.material)
            .putBoolean("amoled", palette.amoled)
            .putString("accent", palette.accent.name)
            .apply()
        current = palette
    }

    fun applyTo(activity: Activity) {
        val palette = current
        when {
            palette.material && DynamicColors.isDynamicColorAvailable() ->
                DynamicColors.applyToActivityIfAvailable(activity)
            palette.material -> activity.theme.applyStyle(R.style.MaterialPaletteOverlay, true)
            palette.accent.overlay != 0 -> activity.theme.applyStyle(palette.accent.overlay, true)
        }
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night == Configuration.UI_MODE_NIGHT_YES) {
            activity.theme.applyStyle(if (palette.amoled) R.style.AmoledBackground else R.style.DarkBackground, true)
        }
    }
}
