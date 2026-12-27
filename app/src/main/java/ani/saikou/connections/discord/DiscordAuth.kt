package ani.saikou.connections.discord

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import ani.saikou.BuildConfig
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

class DiscordCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.data?.let(Discord::callback)
        finish()
    }
}

internal object DiscordAuth {
    const val ID = BuildConfig.DISCORD_APPLICATION_ID
    const val REDIRECT = "discord-$ID:/authorize/callback"
    private const val API = "https://discord.com/api/v10"
    private const val SCOPES = "openid identify sdk.social_layer_presence"
    val http = OkHttpClient.Builder().followRedirects(false).build()

    private fun encode(data: ByteArray) =
        Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun random() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })

    fun open(activity: Activity, state: String, verifier: String) {
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val url = Uri.parse("https://discord.com/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("prompt", "consent").build()
        val app = url.buildUpon().scheme("discord").authority("action").build()
        val intent = Intent(Intent.ACTION_VIEW, app).setPackage("com.discord")
        if (intent.resolveActivity(activity.packageManager) != null) activity.startActivity(intent)
        else CustomTabsIntent.Builder().build().launchUrl(activity, url)
    }

    class Unauthorized : IOException()

    private fun execute(request: Request): String = http.newCall(request).execute().use {
        if (it.code == 401 || it.code == 400 && request.url.encodedPath.endsWith("/token")) throw Unauthorized()
        if (!it.isSuccessful) throw IOException("Discord HTTP ${it.code}")
        it.body.string()
    }

    fun exchange(code: String? = null, verifier: String? = null, refresh: String? = null): JSONObject {
        val form = FormBody.Builder().add("client_id", ID)
        if (refresh != null) {
            form.add("grant_type", "refresh_token").add("refresh_token", refresh)
        } else {
            form.add("grant_type", "authorization_code").add("code", requireNotNull(code))
                .add("redirect_uri", REDIRECT).add("code_verifier", requireNotNull(verifier))
        }
        val response = JSONObject(execute(Request.Builder().url("$API/oauth2/token").post(form.build()).build()))
        require(response.getString("token_type").equals("bearer", true))
        require("sdk.social_layer_presence" in response.optString("scope", SCOPES).split(' '))
        val access = response.getString("access_token")
        val next = response.optString("refresh_token", refresh.orEmpty())
        require(access.isNotBlank() && next.isNotBlank())
        return JSONObject().put("access", access).put("refresh", next)
            .put("expiry", System.currentTimeMillis() + response.getLong("expires_in") * 1000)
    }

    fun profile(access: String): Pair<String, String?> {
        val user = JSONObject(execute(Request.Builder().url("$API/users/@me")
            .header("Authorization", "Bearer $access").build()))
        val name = if (user.isNull("global_name")) user.getString("username") else user.getString("global_name")
        val avatar = if (user.isNull("avatar")) null else
            "https://cdn.discordapp.com/avatars/${user.getString("id")}/${user.getString("avatar")}.png"
        return name to avatar
    }
}
