package com.postalachievers.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.postalachievers.app.ui.AppRoot
import com.razorpay.Checkout
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import org.json.JSONObject
import java.util.function.Consumer

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {

    /** Non-null while the screen must be hidden: "record" or "mirror". */
    val shield = mutableStateOf<String?>(null)
    val pendingOpen = mutableStateOf<String?>(null)
    private var recording = false
    private var mirroring = false
    private var recCallback: Consumer<Int>? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkDisplays()
        override fun onDisplayRemoved(displayId: Int) = checkDisplays()
        override fun onDisplayChanged(displayId: Int) = checkDisplays()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        // 1) Android blocks screenshots + screen recording of this window, and hides it in "recent apps".
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        // 2) No debugger on release builds.
        if (!BuildConfig.DEBUG && (Debug.isDebuggerConnected() || Debug.waitingForDebugger())) { finishAffinity(); return }
        // 3) Ignore taps that come through other apps' overlays (tap-jacking).
        window.decorView.filterTouchesWhenObscured = true
        enableEdgeToEdge()
        try { Checkout.preload(applicationContext) } catch (e: Throwable) {}
        pendingOpen.value = intent?.getStringExtra("open")
        val rooted = !BuildConfig.DEBUG && Integrity.isRooted()
        setContent { AppRoot(activity = this, rooted = rooted) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("open")?.let { pendingOpen.value = it }
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                val cb = Consumer<Int> { state -> recording = state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE; updateShield() }
                recCallback = cb
                val st = windowManager.addScreenRecordingCallback(mainExecutor, cb)
                recording = st == WindowManager.SCREEN_RECORDING_STATE_VISIBLE
            } catch (e: Throwable) {}
        }
        try { getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, Handler(Looper.getMainLooper())) } catch (e: Throwable) {}
        checkDisplays()
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= 35) recCallback?.let { try { windowManager.removeScreenRecordingCallback(it) } catch (e: Throwable) {} }
        try { getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener) } catch (e: Throwable) {}
        super.onStop()
    }

    private fun checkDisplays() {
        mirroring = try {
            getSystemService(DisplayManager::class.java).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).isNotEmpty()
        } catch (e: Throwable) { false }
        updateShield()
    }

    private fun updateShield() {
        shield.value = when { recording -> "record"; mirroring -> "mirror"; else -> null }
    }

    /** Video full-screen: landscape + hide system bars. */
    fun setFullscreen(on: Boolean) {
        val ctl = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ctl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun lightStatusIcons(light: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !light
    }

    fun openCheckout(o: JSONObject) {
        val co = Checkout()
        co.setKeyID(o.getString("key"))
        val opts = JSONObject()
            .put("name", "Postal Achievers")
            .put("description", o.optString("description"))
            .put("order_id", o.getString("rzp_order_id"))
            .put("currency", o.optString("currency", "INR"))
            .put("amount", o.getLong("amount"))
            .put("theme", JSONObject().put("color", "#3B2FC9"))
            .put("prefill", JSONObject().put("name", o.optString("name")).put("email", o.optString("email")).put("contact", o.optString("contact")))
            .put("retry", JSONObject().put("enabled", true).put("max_count", 3))
        try { co.open(this, opts) } catch (e: Exception) { PaymentBus.flow.tryEmit(PayResult.Failure("Could not open the payment screen. Please try again.")) }
    }

    override fun onPaymentSuccess(paymentId: String?, data: PaymentData?) {
        val d = data
        if (d?.orderId != null && d.paymentId != null && d.signature != null) PaymentBus.flow.tryEmit(PayResult.Success(d.orderId, d.paymentId, d.signature))
        else PaymentBus.flow.tryEmit(PayResult.Failure("Payment done, but confirmation is pending. Pull to refresh in a minute."))
    }

    override fun onPaymentError(code: Int, response: String?, data: PaymentData?) {
        val msg = try { JSONObject(response ?: "").optJSONObject("error")?.optString("description") } catch (e: Exception) { null }
        PaymentBus.flow.tryEmit(PayResult.Failure(if (code == Checkout.PAYMENT_CANCELED) "Payment cancelled." else (msg?.takeIf { it.isNotBlank() } ?: "Payment failed. Please try again.")))
    }
}
