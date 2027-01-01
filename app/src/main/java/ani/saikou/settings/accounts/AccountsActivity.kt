package ani.saikou.settings.accounts

import androidx.compose.material.icons.automirrored.rounded.HelpOutline

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import ani.saikou.settings.components.settingsAccent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import ani.saikou.BuildConfig
import ani.saikou.R
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.anilist.room.debrid.DebridRepository
import ani.saikou.connections.discord.Discord
import ani.saikou.connections.mal.MAL
import ani.saikou.settings.*
import ani.saikou.settings.components.ChoiceDialog
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsDialog
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsLabel
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.settingsPage
import ani.saikou.settings.components.settingsRow
import ani.saikou.startMainActivity
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import kotlinx.coroutines.launch

class AccountsActivity : AppCompatActivity() {
    private val debridRepository by lazy { DebridRepository(this) }

    private val restartMainActivity = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            startMainActivity(this@AccountsActivity)
        }
    }

    private val debridProviders = listOf(
        "Real-Debrid",
        "Premiumize",
        "AllDebrid",
        "DebridLink",
        "EasyDebrid",
        "Offcloud",
        "TorBox",
        "Put.io",
        "HighWay",
    )

    private var refresh by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        refresh++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, restartMainActivity)
        settingsPage(R.string.accounts, R.drawable.ic_round_person_24) {
            val discord by Discord.state.collectAsState()
            val account by remember { debridRepository.observeActive() }.collectAsState(initial = null)
            val provider = account?.provider
            var selecting by remember { mutableStateOf(false) }
            var credentials by remember { mutableStateOf<String?>(null) }
            var help by remember { mutableStateOf(false) }

            SettingsGroup(R.string.settings_connections) {
                key(refresh) {
                    val linked = Anilist.token != null
                    val mal = linked && MAL.token != null
                    Account(R.string.settings_anilist_label, R.drawable.ic_anilist,
                        if (linked) Anilist.username else null, if (linked) Anilist.avatar else null,
                        if (linked) R.string.logout else R.string.login) {
                        if (linked) {
                            Anilist.removeSavedToken(this)
                            restartMainActivity.isEnabled = true
                            refresh++
                        } else Anilist.loginIntent(this)
                    }
                    Account(R.string.myanimelist, R.drawable.ic_myanimelist,
                        if (!linked) getString(R.string.settings_mal_required) else if (mal) MAL.username else null,
                        if (mal) MAL.avatar else null,
                        if (!linked) null else if (mal) R.string.logout else R.string.login) {
                        if (mal) {
                            MAL.removeSavedToken(this)
                            restartMainActivity.isEnabled = true
                            refresh++
                        } else MAL.loginIntent(this)
                    }
                }
            }
            SettingsGroup(R.string.settings_services) {
                val configured = BuildConfig.DISCORD_APPLICATION_ID.isNotEmpty()
                val status = when {
                    !configured -> getString(R.string.discord_unconfigured)
                    discord.busy -> getString(R.string.discord_connecting)
                    discord.failed -> getString(R.string.discord_try_again)
                    else -> discord.name
                }
                val action = when {
                    !configured -> null
                    discord.busy -> R.string.cancel
                    discord.name != null -> R.string.logout
                    else -> R.string.login
                }
                Account(R.string.settings_discord_label, R.drawable.ic_discord, status, discord.avatar, action) {
                    if (discord.busy || discord.name != null) Discord.logout() else Discord.login(this)
                }
                if (configured && discord.name != null) {
                    SettingsToggle(R.string.discord_sharing, discord.enabled, onChange = { Discord.enable(it) })
                }
                Account(R.string.settings_debrid_label, R.drawable.ic_magnet, provider, null,
                    if (provider == null) R.string.login else R.string.logout, { selecting = true }) {
                    if (provider == null) selecting = true
                    else lifecycleScope.launch { debridRepository.remove(provider) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Destination(Icons.AutoMirrored.Rounded.HelpOutline, R.string.account_help) { help = true }
            if (help) {
                SettingsDialog(R.string.account_help, { help = false }) {
                    Text(getString(R.string.settings_account_info))
                }
            }
            if (selecting) {
                ChoiceDialog(R.string.settings_debrid_label, listOf(getString(R.string.none)) + debridProviders,
                    debridProviders.indexOf(provider) + 1, { selecting = false }) { index ->
                    lifecycleScope.launch {
                        val choice = debridProviders.getOrNull(index - 1)
                        when {
                            choice == null -> debridRepository.removeActive()
                            debridRepository.getAccount(choice) != null -> debridRepository.setActive(choice)
                            else -> credentials = choice
                        }
                    }
                }
            }
            credentials?.let { Credentials(it) { credentials = null } }
        }
    }

    @OptIn(ExperimentalGlideComposeApi::class)
    @Composable
    private fun Account(
        label: Int, logo: Int, detail: String?, avatar: String?, action: Int?,
        select: (() -> Unit)? = null, click: () -> Unit
    ) {
        val target = if (select != null) Modifier.clickable(onClick = select) else Modifier
        Row(Modifier.settingsRow().then(target).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (avatar.isNullOrBlank()) {
                Icon(painterResource(logo), null, Modifier.size(34.dp), tint = settingsAccent)
            } else {
                GlideImage(model = avatar, contentDescription = null,
                    modifier = Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            }
            SettingsLabel(label, detail, Modifier.weight(1f).padding(horizontal = 12.dp))
            if (action != null) {
                val accent = settingsAccent
                FilledTonalButton(onClick = click, contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = accent.copy(alpha = .12f),
                        contentColor = accent)) { Text(getString(action)) }
            }
        }
    }

    @Composable
    private fun Credentials(provider: String, close: () -> Unit) {
        val put = provider == "Put.io"
        var client by remember(provider) { mutableStateOf("") }
        var secret by remember(provider) { mutableStateOf("") }
        SettingsDialog(R.string.settings_debrid_label, close, save = {
            val value = secret.trim()
            val id = client.trim()
            lifecycleScope.launch {
                if (put) debridRepository.saveAndActivate(provider, clientId = id, token = value)
                else debridRepository.saveAndActivate(provider, apiKey = value)
            }
        }, valid = secret.isNotBlank() && (!put || client.isNotBlank())) {
            Text(provider)
            if (put) OutlinedTextField(client, { client = it }, singleLine = true,
                label = { Text(getString(R.string.settings_client_id)) })
            OutlinedTextField(secret, { secret = it }, singleLine = true,
                label = { Text(getString(if (put) R.string.settings_token else R.string.settings_api_key)) },
                visualTransformation = PasswordVisualTransformation())
        }
    }
}
