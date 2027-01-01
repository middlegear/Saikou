package ani.saikou.settings.appearance

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.saikou.R
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors

internal enum class Accent(val label: Int, val color: Int, val overlay: Int) {
    Pink(R.string.theme_pink, R.color.pink_200, 0),
    Blue(R.string.theme_blue, R.color.accent_blue, R.style.AccentBlue),
    Teal(R.string.theme_teal, R.color.accent_teal, R.style.AccentTeal),
    Purple(R.string.theme_purple, R.color.accent_purple, R.style.AccentPurple),
    Orange(R.string.theme_orange, R.color.accent_orange, R.style.AccentOrange),
    Red(R.string.theme_red, R.color.accent_red, R.style.AccentRed),
    Amber(R.string.theme_amber, R.color.accent_amber, R.style.AccentAmber),
    Green(R.string.theme_green, R.color.accent_green, R.style.AccentGreen),
    Cyan(R.string.theme_cyan, R.color.accent_cyan, R.style.AccentCyan),
    Indigo(R.string.theme_indigo, R.color.accent_indigo, R.style.AccentIndigo)
}

internal data class Palette(val material: Boolean = false, val amoled: Boolean = true, val accent: Accent = Accent.Pink)

internal val Context.panelBackground: Int
    get() = MaterialColors.getColor(this, R.attr.saikouPanelColor, "Saikou panel")

internal object MaterialPalette {
    var current by mutableStateOf(Palette())
        private set

    private fun preferences(context: Context) =
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun initialize(context: Context) {
        val prefs = preferences(context)
        val material = prefs.getBoolean("material_palette", false)
        val accent = prefs.getString("accent", null)
        current = Palette(material, !material && prefs.getBoolean("amoled", true),
            Accent.entries.firstOrNull { it.name == accent } ?: Accent.Pink)
    }

    fun switchMaterial(context: Context, enabled: Boolean) =
        save(context, current.copy(material = enabled, amoled = false))

    fun switchAmoled(context: Context, enabled: Boolean) =
        save(context, if (enabled && current.material) Palette() else current.copy(amoled = enabled))

    fun selectAccent(context: Context, accent: Accent) =
        save(context, current.copy(material = false, accent = accent))

    private fun save(context: Context, palette: Palette) {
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
        if (palette.material) activity.theme.applyStyle(R.style.MaterialSurfaces, true)
        if (night == Configuration.UI_MODE_NIGHT_YES) {
            when {
                palette.amoled -> activity.theme.applyStyle(R.style.AmoledBackground, true)
                !palette.material -> activity.theme.applyStyle(R.style.DarkBackground, true)
            }
        }
    }
}
