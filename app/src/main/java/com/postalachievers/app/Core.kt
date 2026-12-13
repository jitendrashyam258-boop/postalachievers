package com.postalachievers.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class PaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("pa_updates", getString(R.string.channel_updates), NotificationManager.IMPORTANCE_HIGH))
        }
        // never keep decrypted notes from a previous run
        File(noBackupFilesDir, "notes").deleteRecursively()
    }
}

/** Login session + permanent device id, stored encrypted (Android Keystore). */
object Session {
    private lateinit var prefs: SharedPreferences

    fun init(ctx: Context) {
        prefs = try {
            open(ctx)
        } catch (e: Exception) {
            try { ctx.deleteSharedPreferences("pa_secure"); open(ctx) } catch (e2: Exception) { ctx.getSharedPreferences("pa_plain", Context.MODE_PRIVATE) }
        }
    }

    private fun open(ctx: Context): SharedPreferences {
        val key = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(ctx, "pa_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }

    val deviceId: String
        get() {
            prefs.getString("device_id", null)?.let { return it }
            val b = ByteArray(16); SecureRandom().nextBytes(b)
            val id = b.joinToString("") { "%02x".format(it) }
            prefs.edit().putString("device_id", id).apply()
            return id
        }

    var token: String?
        get() = prefs.getString("token", null)
        set(v) { prefs.edit().putString("token", v).apply() }

    var userJson: String?
        get() = prefs.getString("user", null)
        set(v) { prefs.edit().putString("user", v).apply() }

    fun user(): JSONObject? = userJson?.let { try { JSONObject(it) } catch (e: Exception) { null } }

    fun put(key: String, value: String?) { prefs.edit().putString(key, value).apply() }
    fun get(key: String): String? = prefs.getString(key, null)

    fun clear() { prefs.edit().remove("token").remove("user").apply() }
    val loggedIn: Boolean get() = !token.isNullOrEmpty()
}

class ApiException(val code: String, override val message: String, val http: Int = 0, val data: JSONObject? = null) : Exception(message)

/** Raised when the server ends the session (logout elsewhere, device removed, account terminated). */
object AuthEvents {
    val flow = MutableStateFlow<ApiException?>(null)
    private val endCodes = setOf("login_required", "session_expired", "device_removed", "terminated")
    fun check(e: ApiException) {
        if (e.code in endCodes && Session.loggedIn) { Session.clear(); flow.value = e }
    }
}

object Api {
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val userAgent: String
        get() = "PostalAchieversApp/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MANUFACTURER} ${Build.MODEL})"

    private fun builder(action: String, query: Map<String, Any?>): Request.Builder {
        val url = BuildConfig.API_BASE.toHttpUrl().newBuilder().addQueryParameter("a", action)
        query.forEach { (k, v) -> if (v != null) url.addQueryParameter(k, v.toString()) }
        val b = Request.Builder().url(url.build())
            .header("User-Agent", userAgent)
            .header("X-Device-Id", Session.deviceId)
            .header("Accept", "application/json")
        Session.token?.let { b.header("X-Auth-Token", it) }
        return b
    }

    suspend fun get(action: String, query: Map<String, Any?> = emptyMap()): JSONObject = exec(builder(action, query).get().build())

    suspend fun post(action: String, body: JSONObject = JSONObject()): JSONObject =
        exec(builder(action, emptyMap()).post(body.toString().toRequestBody(JSON)).build())

    /** Raw bytes (PDF notes). */
    suspend fun bytes(action: String, query: Map<String, Any?>): ByteArray = withContext(Dispatchers.IO) {
        val resp = try { client.newCall(builder(action, query).get().build()).execute() } catch (e: IOException) { throw offline() }
        resp.use {
            val ct = it.header("Content-Type") ?: ""
            if (it.isSuccessful && ct.startsWith("application/pdf")) return@withContext it.body?.bytes() ?: ByteArray(0)
            throw parseError(it.body?.string() ?: "", it.code)
        }
    }

    /** Plain GET of a public file on the site (for example the notes watermark logo). */
    suspend fun fetchUrl(url: String): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).get().build()
        val resp = try { client.newCall(req).execute() } catch (e: IOException) { throw offline() }
        resp.use { if (it.isSuccessful) it.body?.bytes() ?: ByteArray(0) else throw ApiException("http", "Could not load file (${it.code}).", it.code) }
    }

    private fun offline() = ApiException("offline", "No internet connection. Please check your network and try again.")

    private fun parseError(text: String, http: Int): ApiException {
        val j = try { JSONObject(text) } catch (e: Exception) { null }
        val ex = if (j != null) ApiException(j.optString("code", "error"), j.optString("error", "Something went wrong."), http, j)
        else ApiException("bad_response", "The server is busy right now. Please try again in a moment.", http)
        AuthEvents.check(ex)
        return ex
    }

    private suspend fun exec(r: Request): JSONObject = withContext(Dispatchers.IO) {
        val resp = try { client.newCall(r).execute() } catch (e: IOException) { throw offline() }
        resp.use {
            val text = it.body?.string() ?: ""
            val j = try { JSONObject(text) } catch (e: Exception) { null }
            if (j == null || !j.optBoolean("ok")) throw parseError(text, it.code)
            j
        }
    }
}

/** Razorpay results travel from the Activity to the Compose screen through this bus. */
sealed class PayResult {
    data class Success(val orderId: String, val paymentId: String, val signature: String) : PayResult()
    data class Failure(val message: String) : PayResult()
}
object PaymentBus { val flow = MutableSharedFlow<PayResult>(extraBufferCapacity = 1) }

object Push {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun available(ctx: Context): Boolean = try { FirebaseApp.getApps(ctx).isNotEmpty() } catch (e: Throwable) { false }
    fun init(ctx: Context) {
        if (!available(ctx) || !Session.loggedIn) return
        try { FirebaseMessaging.getInstance().token.addOnSuccessListener { register(it) } } catch (e: Throwable) {}
    }
    fun register(token: String) {
        if (!Session.loggedIn) return
        scope.launch { try { Api.post("push_token", JSONObject().put("token", token)) } catch (e: Exception) {} }
    }
}

/** Basic checks for rooted / modified phones (root lets apps bypass screenshot blocking). */
object Integrity {
    fun isRooted(): Boolean {
        val paths = listOf("/system/app/Superuser.apk", "/sbin/su", "/system/bin/su", "/system/xbin/su", "/data/local/xbin/su",
            "/data/local/bin/su", "/system/sd/xbin/su", "/system/bin/failsafe/su", "/data/local/su", "/su/bin/su",
            "/system/xbin/daemonsu", "/sbin/.magisk", "/data/adb/magisk", "/cache/.disable_magisk", "/dev/.magisk.unblock")
        if (paths.any { try { File(it).exists() } catch (e: Exception) { false } }) return true
        if (Build.TAGS?.contains("test-keys") == true) return true
        return false
    }
}
