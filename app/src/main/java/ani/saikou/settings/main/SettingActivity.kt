package ani.saikou.settings.main

import androidx.compose.material.icons.automirrored.rounded.HelpOutline

import android.content.Intent
import android.graphics.drawable.Animatable
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.saikou.R
import ani.saikou.compose.*
import ani.saikou.initActivity
import ani.saikou.setSafeOnClickListener
import ani.saikou.settings.about.AboutSettingsActivity
import ani.saikou.settings.appearance.ThemeSettingsActivity
import ani.saikou.settings.appearance.MaterialPalette
import ani.saikou.settings.accounts.AccountsActivity
import ani.saikou.settings.anime.AnimeSettingsActivity
import ani.saikou.settings.common.CommonSettingsActivity
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsFrame
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.faq.FAQActivity
import ani.saikou.settings.manga.MangaSettingsActivity
import ani.saikou.snackString
import ani.saikou.updater.UpdateActivity

class SettingActivity : AppCompatActivity() {
    private val initialPalette = MaterialPalette.current

    override fun onResume() {
        super.onResume()
        if (initialPalette != MaterialPalette.current) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initActivity(this)
        setContent {
            SaikouTheme {
                SettingsHome(
                    back = { onBackPressedDispatcher.onBackPressed() },
                    open = { startActivity(Intent(this, it)) },
                    checkUpdates = { UpdateActivity.launch(this, forceCheck = true) }
                )
            }
        }
    }
}

@Composable
private fun SettingsHome(
    back: () -> Unit,
    open: (Class<*>) -> Unit,
    checkUpdates: () -> Unit
) {
    SettingsFrame(R.string.settings, back, {
        AndroidView(
            modifier = Modifier.size(96.dp),
            factory = { context ->
                AppCompatImageView(context).apply {
                    setImageResource(R.drawable.anim_splash)
                    contentDescription = context.getString(R.string.settings_home_logo)
                    (drawable as? Animatable)?.start()
                    setSafeOnClickListener {
                        (drawable as? Animatable)?.start()
                        resources.getStringArray(R.array.tips).randomOrNull()
                            ?.let { snackString(it) }
                    }
                    setOnLongClickListener { checkUpdates(); true }
                }
            }
        )
    }) {
        SettingsGroup(R.string.general) {
            Destination(Icons.Rounded.Person, R.string.accounts) {
                open(AccountsActivity::class.java)
            }
            Destination(Icons.Rounded.Palette, R.string.theme) {
                open(ThemeSettingsActivity::class.java)
            }
            Destination(Icons.Rounded.Tune, R.string.common) {
                open(CommonSettingsActivity::class.java)
            }
        }
        SettingsGroup(R.string.settings_home_media) {
            Destination(Icons.Rounded.MovieFilter, R.string.anime) {
                open(AnimeSettingsActivity::class.java)
            }
            Destination(Icons.Rounded.AutoStories, R.string.manga) {
                open(MangaSettingsActivity::class.java)
            }
        }
        SettingsGroup(R.string.settings_home_app) {
            Destination(Icons.Rounded.SystemUpdate, R.string.settings_home_updates) {
                open(UpdateActivity::class.java)
            }
            Destination(Icons.AutoMirrored.Rounded.HelpOutline, R.string.faq_heading) {
                open(FAQActivity::class.java)
            }
            Destination(Icons.Rounded.Info, R.string.about) {
                open(AboutSettingsActivity::class.java)
            }
        }
    }
}
