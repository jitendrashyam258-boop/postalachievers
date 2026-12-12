package com.postalachievers.app.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.postalachievers.app.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.random.Random

/** Receives events from assets/player.html. Called on a WebView thread, so everything is posted to the main thread. */
class PlayerBridge(private val onFullscreen: (Boolean) -> Unit, private val onEnded: () -> Unit, private val onNearEnd: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun fullscreen(on: Boolean) { main.post { onFullscreen(on) } }
    @JavascriptInterface fun ended() { main.post { onEnded() } }
    @JavascriptInterface fun nearEnd() { main.post { onNearEnd() } }
    @JavascriptInterface fun state(s: String) {}
}

@Composable
fun LectureScreen(app: AppState, id: Int) {
    val l = rememberLoad("lecture", id) { Api.get("lecture", mapOf("id" to id)) }
    var fs by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { app.activity.setFullscreen(false) } }
    LaunchedEffect(fs) { app.activity.setFullscreen(fs); if (!fs) app.activity.lightStatusIcons(true) }
    BackHandler(enabled = fs) { fs = false }

    Box(Modifier.fillMaxSize().background(if (fs) Color.Black else Pa.Mist)) {
        when (val s = l.state) {
            is Load.Ok -> LectureContent(app, s.v, fs, { fs = it }, l.reload)
            is Load.Err -> Column { TopBar("Lecture", { app.back() }); ErrorBox(s.e.message) { l.reload() } }
            Load.Loading -> Column { TopBar("Lecture", { app.back() }); LoadingBox() }
        }
    }
}

@Composable
private fun LectureContent(app: AppState, d: JSONObject, fs: Boolean, setFs: (Boolean) -> Unit, reload: () -> Unit) {
    val lec = d.o("lecture") ?: JSONObject()
    val lid = lec.optInt("id")
    var done by remember(lid) { mutableStateOf(lec.b("done")) }
    var busy by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val video = lec.o("video")

    fun mark(v: Boolean, auto: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                Api.post("progress", JSONObject().put("lecture_id", lid).put("done", v)); done = v
                if (v) snack.showSnackbar(if (auto) "Nice! Lecture marked as completed." else "Marked as completed ✓")
            } catch (e: ApiException) { snack.showSnackbar(e.message) } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!fs) TopBar(lec.s("title") ?: "Lecture", { app.back() }, subtitle = listOfNotNull(lec.s("subject"), lec.i("position")?.let { "Lecture $it of ${lec.optInt("count")}" }).joinToString(" · "))
        if (!fs) Spacer(Modifier.height(12.dp))
        Box(
            (if (fs) Modifier.fillMaxSize() else Modifier.padding(horizontal = 12.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)))
                .background(Color.Black)
        ) {
            when (video?.s("type")) {
                null -> NoVideo("No video for this lecture", "Read the notes or take the test below.")
                "link" -> NoVideo("Video opens outside the app", "This lecture's video is hosted on another site.", "Open video") { app.openUrl(video.s("src") ?: "") }
                else -> {
                    VideoPlayer(video, fs, setFs, onEnded = { if (!done) mark(true, true) }, onNearEnd = { if (!done) mark(true, true) })
                    Watermark(d.s("watermark") ?: "")
                }
            }
        }
        if (!fs) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(lec.s("title") ?: "", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                lec.s("subject")?.let { Meta(Icons.Filled.Bookmark, it) }
                lec.i("duration_min")?.let { Meta(Icons.Filled.Schedule, "$it min") }
            }
            Spacer(Modifier.height(14.dp))
            if (done) BigButton("Completed · tap to undo", { mark(false) }, color = Pa.TealSoft, textColor = Pa.TealDark, loading = busy, icon = Icons.Filled.CheckCircle)
            else BigButton("Mark as completed", { mark(true) }, color = Pa.Teal, loading = busy, icon = Icons.Filled.Check)
            lec.s("description")?.let {
                Spacer(Modifier.height(16.dp))
                PaCard { Text("About this lecture", style = CardTitle); Spacer(Modifier.height(6.dp)); Text(it, color = Pa.Muted, fontSize = 14.sp, lineHeight = 21.sp) }
            }
            lec.o("notes")?.let { n ->
                Spacer(Modifier.height(12.dp))
                PaCard(onClick = { app.go("notes/$lid") }, color = Pa.TealSoft) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Pa.Teal), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Description, null, tint = Color.White) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.s("title") ?: "Notes", style = CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("PDF notes · open in app", color = Pa.TealDark, fontSize = 12.5.sp)
                        }
                        Icon(Icons.Filled.ChevronRight, null, tint = Pa.TealDark)
                    }
                }
            }
            val tests = d.a("tests").objs()
            if (tests.isNotEmpty()) {
                SectionHeader("Practice tests")
                tests.forEach { t -> Box(Modifier.padding(bottom = 10.dp)) { TestRow(t, Pa.Coral) { app.go("test/${t.optInt("id")}") } } }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val prev = lec.i("prev_id"); val next = lec.i("next_id")
                OutlineButton("Previous", { prev?.let { app.nav.navigate("lecture/$it") { popUpTo("lecture/{id}") { inclusive = true } } } }, Modifier.weight(1f), icon = Icons.Filled.SkipPrevious, enabled = prev != null)
                Button(onClick = { next?.let { app.nav.navigate("lecture/$it") { popUpTo("lecture/{id}") { inclusive = true } } } }, enabled = next != null,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) {
                    Text("Next", fontWeight = FontWeight.Bold); Spacer(Modifier.width(6.dp)); Icon(Icons.Filled.SkipNext, null, Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { SnackbarHost(snack, Modifier.navigationBarsPadding().padding(12.dp)) }
}

@Composable
private fun NoVideo(title: String, msg: String, button: String? = null, onClick: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().background(Pa.Ink).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.VideocamOff, null, tint = Pa.Saffron, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        Text(msg, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
        if (button != null) { Spacer(Modifier.height(10.dp)); Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = Pa.Saffron, contentColor = Pa.Ink)) { Text(button, fontWeight = FontWeight.Bold) } }
    }
}

@Composable
private fun BoxScope.Watermark(text: String) {
    if (text.isBlank()) return
    var pos by remember { mutableStateOf(0.1f to 0.15f) }
    LaunchedEffect(text) { while (true) { delay(6500); pos = Random.nextFloat() * 0.55f to (0.08f + Random.nextFloat() * 0.75f) } }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val x by animateDpAsState(maxWidth * pos.first, tween(900), label = "wx")
        val y by animateDpAsState(maxHeight * pos.second, tween(900), label = "wy")
        Text(text, modifier = Modifier.offset(x, y), color = Color.White.copy(alpha = 0.42f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
            style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 4f)), maxLines = 1)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VideoPlayer(video: JSONObject, fs: Boolean, setFs: (Boolean) -> Unit, onEnded: () -> Unit, onNearEnd: () -> Unit) {
    val ctx = LocalContext.current
    val ended by rememberUpdatedState(onEnded)
    val near by rememberUpdatedState(onNearEnd)
    var custom by remember { mutableStateOf<View?>(null) }
    var customCb by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val web = remember {
        WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportMultipleWindows(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.userAgentString = settings.userAgentString + " " + Api.userAgent.substringBefore(" (")
            isLongClickable = false
            setOnLongClickListener { true }
            isHapticFeedbackEnabled = false
            addJavascriptInterface(PlayerBridge({ setFs(it) }, { ended() }, { near() }), "PABridge")
            webViewClient = object : WebViewClient() {
                // never leave the player page (blocks "Watch on YouTube", share links, etc.)
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = request?.isForMainFrame == true
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) { custom = view; customCb = callback; setFs(true) }
                override fun onHideCustomView() { custom = null; customCb = null; setFs(false) }
            }
            val cfg = JSONObject().put("type", video.s("type")).put("id", video.s("id") ?: "").put("src", video.s("src") ?: "").put("message", video.s("message") ?: "")
            val html = ctx.assets.open("player.html").bufferedReader().use { it.readText() }.replace("__CFG__", cfg.toString())
            loadDataWithBaseURL("https://postalachievers.in/", html, "text/html", "utf-8", null)
        }
    }
    LaunchedEffect(fs) {
        web.evaluateJavascript("window.PA&&PA.setFs($fs)", null)
        if (!fs && custom != null) customCb?.onCustomViewHidden()
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { web.evaluateJavascript("window.PA&&PA.pause()", null); web.onPause() }
                Lifecycle.Event.ON_RESUME -> web.onResume()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            (web.parent as? ViewGroup)?.removeView(web)
            web.stopLoading(); web.loadUrl("about:blank"); web.removeJavascriptInterface("PABridge"); web.destroy()
        }
    }
    AndroidView(factory = { FrameLayout(it).apply { (web.parent as? ViewGroup)?.removeView(web); addView(web) } }, modifier = Modifier.fillMaxSize())
    custom?.let { v ->
        AndroidView(factory = { FrameLayout(it).apply { setBackgroundColor(android.graphics.Color.BLACK); (v.parent as? ViewGroup)?.removeView(v); addView(v, FrameLayout.LayoutParams(-1, -1)) } },
            modifier = Modifier.fillMaxSize())
    }
}
