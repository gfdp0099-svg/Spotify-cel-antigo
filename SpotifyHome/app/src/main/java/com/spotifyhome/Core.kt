package com.spotifyhome

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Preferências simples (tokens e Client ID). */
object Store {
    private lateinit var p: SharedPreferences

    fun init(c: Context) {
        if (!::p.isInitialized) p = c.applicationContext.getSharedPreferences("s", Context.MODE_PRIVATE)
    }

    var clientId: String
        get() = p.getString("cid", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.SPOTIFY_CLIENT_ID
        set(v) = p.edit().putString("cid", v.trim()).apply()

    var access: String?
        get() = p.getString("at", null)
        set(v) = p.edit().putString("at", v).apply()

    var refresh: String?
        get() = p.getString("rt", null)
        set(v) = p.edit().putString("rt", v).apply()

    var expires: Long
        get() = p.getLong("exp", 0L)
        set(v) = p.edit().putLong("exp", v).apply()

    var verifier: String?
        get() = p.getString("ver", null)
        set(v) = p.edit().putString("ver", v).apply()

    /** Modo direto: apertar Home (ou ligar o aparelho) abre o app do Spotify. */
    var direct: Boolean
        get() = p.getBoolean("direct", true)
        set(v) = p.edit().putBoolean("direct", v).apply()

    /** Assistente de primeira configuração já concluído. */
    var setupDone: Boolean
        get() = p.getBoolean("setup", false)
        set(v) = p.edit().putBoolean("setup", v).apply()

    val loggedIn: Boolean get() = refresh != null

    fun logout() {
        p.edit().remove("at").remove("rt").remove("exp").apply()
    }
}

/** HTTP mínimo sobre HttpURLConnection (síncrono; chamar fora da thread principal). */
object Http {
    class Res(val code: Int, val body: String)

    fun call(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): Res? {
        var c: HttpURLConnection? = null
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            c = conn
            conn.requestMethod = method
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            Res(code, text)
        } catch (e: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }
}

/** OAuth 2.0 Authorization Code com PKCE (sem client secret no app). */
object Auth {
    const val REDIRECT = "spotifyhome://callback"
    private const val AUTH_URL = "https://accounts.spotify.com/authorize"
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val SCOPES = "user-read-private user-read-recently-played user-library-read " +
        "user-top-read user-follow-read playlist-read-private playlist-read-collaborative " +
        "user-read-playback-state user-modify-playback-state user-read-currently-playing"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun start(ctx: Context) {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        Store.verifier = verifier
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        val uri = Uri.parse(AUTH_URL).buildUpon()
            .appendQueryParameter("client_id", Store.clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .build()
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
    }

    fun handleRedirect(u: Uri, cb: (Boolean) -> Unit) {
        val code = u.getQueryParameter("code")
        if (code == null) {
            cb(false)
            return
        }
        Api.bg {
            val ok = exchange(code)
            Api.main.post { cb(ok) }
        }
    }

    private fun form(body: String) = Http.call(
        "POST", TOKEN_URL, mapOf("Content-Type" to "application/x-www-form-urlencoded"), body
    )

    private fun exchange(code: String): Boolean = save(
        form(
            "client_id=${enc(Store.clientId)}&grant_type=authorization_code&code=${enc(code)}" +
                "&redirect_uri=${enc(REDIRECT)}&code_verifier=${enc(Store.verifier ?: "")}"
        )
    )

    /** Token de acesso válido (renova com refresh token se preciso). Bloqueante. */
    @Synchronized
    fun token(): String? {
        val at = Store.access
        if (at != null && System.currentTimeMillis() < Store.expires - 60_000) return at
        val rt = Store.refresh ?: return null
        val ok = save(form("grant_type=refresh_token&refresh_token=${enc(rt)}&client_id=${enc(Store.clientId)}"))
        return if (ok) Store.access else null
    }

    private fun save(r: Http.Res?): Boolean {
        if (r == null || r.code !in 200..299) return false
        return try {
            val j = JSONObject(r.body)
            Store.access = j.getString("access_token")
            Store.expires = System.currentTimeMillis() + j.optLong("expires_in", 3600L) * 1000L
            val rt = j.optString("refresh_token", "")
            if (rt.isNotEmpty()) Store.refresh = rt
            true
        } catch (e: Exception) {
            false
        }
    }
}
