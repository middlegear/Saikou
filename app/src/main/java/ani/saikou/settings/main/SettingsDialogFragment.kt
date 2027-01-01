package ani.saikou.settings.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import ani.saikou.BottomSheetDialogFragment
import ani.saikou.R
import ani.saikou.compose.SaikouTheme
import ani.saikou.connections.anilist.Anilist
import ani.saikou.download.DownloadsActivity
import ani.saikou.openLinkInBrowser
import ani.saikou.others.imagesearch.ImageSearchActivity
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.settingsBackground
import ani.saikou.settings.components.settingsAccent
import ani.saikou.settings.components.settingsRow
import ani.saikou.startMainActivity
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage

class SettingsDialogFragment : BottomSheetDialogFragment() {
    override fun onStart() {
        super.onStart()
        (requireView().parent as? android.view.View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    }

    private fun open(page: Class<*>) {
        startActivity(Intent(requireContext(), page))
        dismiss()
    }

    @OptIn(ExperimentalGlideComposeApi::class)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                SaikouTheme {
                    Surface(color = settingsBackground, contentColor = MaterialTheme.colorScheme.onBackground,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp)) {
                            val linked = Anilist.token != null
                            val accent = settingsAccent
                            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .32f), CircleShape))
                            Spacer(Modifier.height(16.dp))
                            Row(Modifier.clip(RoundedCornerShape(22.dp)).settingsRow()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(Anilist.username?.takeIf { linked } ?: getString(R.string.settings_anilist_label),
                                        style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(4.dp))
                                    FilledTonalButton(contentPadding = PaddingValues(horizontal = 18.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = accent.copy(alpha = .12f), contentColor = accent),
                                        onClick = {
                                        val activity = requireActivity()
                                        if (linked) Anilist.removeSavedToken(activity)
                                        dismiss()
                                        if (linked) startMainActivity(activity) else Anilist.loginIntent(activity)
                                    }) { Text(getString(if (linked) R.string.logout else R.string.login)) }
                                }
                                val avatar = Modifier.size(60.dp).clip(CircleShape)
                                if (linked && !Anilist.avatar.isNullOrBlank()) {
                                    GlideImage(model = Anilist.avatar, contentDescription = null,
                                        modifier = avatar, contentScale = ContentScale.Crop)
                                } else {
                                    Icon(Icons.Rounded.Person, null, avatar)
                                }
                            }
                            SettingsGroup(R.string.general) {
                                Destination(Icons.Rounded.ImageSearch, R.string.search_by_image) { open(ImageSearchActivity::class.java) }
                                Destination(Icons.Rounded.Download, R.string.downloads) { open(DownloadsActivity::class.java) }
                                Destination(Icons.Rounded.Person, R.string.anilist_settings) {
                                    openLinkInBrowser("https://anilist.co/settings/lists")
                                    dismiss()
                                }
                                Destination(Icons.Rounded.Settings, R.string.settings) { open(SettingActivity::class.java) }
                            }
                        }
                    }
                }
            }
        }
}
