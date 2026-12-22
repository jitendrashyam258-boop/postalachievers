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
import java.util.function.Consumer

class MainActivity : ComponentActivity() {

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
}
