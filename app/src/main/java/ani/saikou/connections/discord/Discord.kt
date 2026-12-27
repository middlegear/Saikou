package ani.saikou.connections.discord

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import ani.saikou.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

object Discord {
    data class State(
        val name: String? = null,
        val avatar: String? = null,
        val enabled: Boolean = false,
        val busy: Boolean = false,
        val failed: Boolean = false
    ) {
        val canShare get() = enabled && name != null
    }

    private val current = MutableStateFlow(State())
    val state = current.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: SharedPreferences
    private var pending: Job? = null
    private val tokenLock = Mutex()

    fun initialize(context: Context) {
        context.getSharedPreferences(context.getString(R.string.preference_file_key), 0).edit {
            remove("discord_auth_token")
            remove("discord_rpc")
        }
        if (DiscordAuth.ID.isEmpty()) return
        prefs = context.getSharedPreferences("discord_social_" + DiscordAuth.ID, 0)
        // Avoid exposing more detail than a previously restricted account allowed.
        val restricted = prefs.getString("visibility", "FULL") != "FULL" ||
            prefs.getString("status", "ONLINE") == "INVISIBLE"
        if (prefs.contains("visibility") || prefs.contains("status")) {
            prefs.edit {
                if (restricted) putBoolean("enabled", false)
                remove("visibility")
                remove("status")
            }
        }
        current.value = State(
            name = prefs.getString("name", null),
            avatar = prefs.getString("avatar", null),
            enabled = prefs.getBoolean("enabled", false)
        )
    }

    fun enable(enabled: Boolean) {
        prefs.edit { putBoolean("enabled", enabled) }
        current.value = current.value.copy(enabled = enabled, failed = false)
    }

    fun login(activity: Activity) {
        if (current.value.busy || current.value.name != null) return
        val nonce = DiscordAuth.random()
        val verifier = DiscordAuth.random()
        current.value = State(busy = true)
        runCatching {
            prefs.edit {
                putString("nonce", nonce)
                putString("verifier", TokenStore.write(verifier))
                putLong("deadline", System.currentTimeMillis() + 180_000)
            }
            DiscordAuth.open(activity, nonce, verifier)
            pending = scope.launch {
                delay(180_000)
                failedLogin()
            }
        }.onFailure { failedLogin() }
    }

    internal fun callback(uri: Uri) {
        if (!uri.isHierarchical || uri.buildUpon().clearQuery().fragment(null).build().toString() != DiscordAuth.REDIRECT) return
        val expected = prefs.getString("nonce", null) ?: return
        if (uri.getQueryParameter("state") != expected) return
        pending?.cancel()
        val code = uri.getQueryParameter("code")
        val secret = prefs.getString("verifier", null)
        if (code.isNullOrBlank() || secret == null || System.currentTimeMillis() > prefs.getLong("deadline", 0)) {
            return failedLogin()
        }
        prefs.edit { remove("nonce"); remove("verifier"); remove("deadline") }
        current.value = State(busy = true)
        pending = scope.launch {
            try {
                val (token, profile) = withContext(Dispatchers.IO) {
                    val result = DiscordAuth.exchange(code, TokenStore.read(secret))
                    TokenStore.write(result.toString()) to DiscordAuth.profile(result.getString("access"))
                }
                prefs.edit {
                    putString("token", token)
                    putString("name", profile.first)
                    putString("avatar", profile.second)
                }
                current.value = State(profile.first, profile.second)
            } catch (e: Exception) {
                ensureActive()
                failedLogin()
            }
        }
    }

    private fun failedLogin() {
        prefs.edit { remove("nonce"); remove("verifier"); remove("deadline") }
        current.value = State(failed = true)
    }

    fun logout() {
        pending?.cancel()
        prefs.edit { clear() }
        current.value = State()
    }

    // Called on the RPC worker. A rotated token belongs only to the original login.
    internal suspend fun authorization(forceRefresh: Boolean): String? = tokenLock.withLock {
        if (!current.value.canShare) return null
        val saved = prefs.getString("token", null) ?: return null
        val token = JSONObject(TokenStore.read(saved))
        if (!forceRefresh && token.getLong("expiry") > System.currentTimeMillis() + 60_000) {
            return "Bearer " + token.getString("access")
        }
        val refreshed = try {
            DiscordAuth.exchange(refresh = token.getString("refresh"))
        } catch (e: DiscordAuth.Unauthorized) {
            withContext(Dispatchers.Main) {
                if (prefs.getString("token", null) == saved) {
                    logout()
                    failedLogin()
                }
            }
            return null
        }
        val encrypted = TokenStore.write(refreshed.toString())
        withContext(Dispatchers.Main) {
            if (prefs.getString("token", null) != saved) return@withContext null
            prefs.edit { putString("token", encrypted) }
            "Bearer " + refreshed.getString("access")
        }
    }
}
