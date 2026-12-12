package com.postalachievers.app.ui

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/* ======================= SPLASH ======================= */
@Composable
fun SplashScreen(app: AppState) {
    var go by remember { mutableStateOf(false) }
    val logoScale by animateFloatAsState(if (go) 1f else 0.55f, spring(dampingRatio = 0.45f, stiffness = 180f), label = "logo")
    val textAlpha by animateFloatAsState(if (go) 1f else 0f, tween(700, delayMillis = 350), label = "txt")
    val textShift by animateFloatAsState(if (go) 0f else 24f, tween(700, delayMillis = 350, easing = FastOutSlowInEasing), label = "shift")
    val shapes by animateFloatAsState(if (go) 1f else 0f, tween(900, easing = FastOutSlowInEasing), label = "shapes")
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "a")
    val dots by spin.animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "d")
    var update by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        app.activity.lightStatusIcons(true)
        go = true
        val started = System.currentTimeMillis()
        val cfg = try { Api.get("config") } catch (e: ApiException) { null }
        app.config = cfg
        val wait = 1700 - (System.currentTimeMillis() - started)
        if (wait > 0) delay(wait)
        if (cfg != null && cfg.optInt("min_version", 0) > BuildConfig.VERSION_CODE) { update = true; return@LaunchedEffect }
        if (Session.loggedIn) app.nav.navigate("home") { popUpTo("splash") { inclusive = true } }
        else app.nav.navigate("login") { popUpTo("splash") { inclusive = true } }
    }

    if (update) {
        BlockScreen(Icons.Filled.SystemUpdate, "Update required", "A new version of Postal Achievers is available with important improvements. Please update to continue.", "Update now") {
            app.openUrl("https://play.google.com/store/apps/details?id=" + app.activity.packageName)
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Pa.Indigo), contentAlignment = Alignment.Center) {
        // floating brand shapes
        Box(Modifier.align(Alignment.TopEnd).offset(70.dp, (-60).dp).graphicsLayer { scaleX = shapes; scaleY = shapes }.size(260.dp).clip(CircleShape).background(Pa.Saffron))
        Box(Modifier.align(Alignment.CenterStart).offset((-30).dp, 170.dp).graphicsLayer { scaleX = shapes; scaleY = shapes; rotationZ = angle }.size(96.dp).clip(RoundedCornerShape(28.dp)).background(Pa.Coral))
        Box(Modifier.align(Alignment.BottomEnd).offset((-40).dp, (-120).dp).graphicsLayer { scaleX = shapes; scaleY = shapes }.size(54.dp).clip(CircleShape).background(Pa.Teal))
        Box(Modifier.align(Alignment.TopStart).offset(36.dp, 120.dp).graphicsLayer { scaleX = shapes; scaleY = shapes }.size(18.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.graphicsLayer { scaleX = logoScale; scaleY = logoScale }
                    .shadow(24.dp, RoundedCornerShape(40.dp), spotColor = Color.Black.copy(alpha = 0.4f))
                    .size(150.dp).clip(RoundedCornerShape(40.dp)).background(Color.White).padding(18.dp),
                contentAlignment = Alignment.Center
            ) { Image(painterResource(com.postalachievers.app.R.drawable.pa_logo), "Postal Achievers", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            Spacer(Modifier.height(28.dp))
            Column(Modifier.graphicsLayer { alpha = textAlpha; translationY = textShift * density }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Postal Achievers", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                Spacer(Modifier.height(6.dp))
                Text("Crack your postal exam", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                val on = dots.toInt() == i
                Box(Modifier.size(if (on) 22.dp else 8.dp, 8.dp).clip(RoundedCornerShape(99.dp)).background(if (on) Pa.Saffron else Color.White.copy(alpha = 0.4f)))
            }
        }
    }
}

/* ======================= BLOCK / SHIELD ======================= */
@Composable
fun BlockScreen(icon: ImageVector, title: String, message: String, button: String, onButton: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Pa.Ink).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(92.dp).clip(CircleShape).background(Pa.Saffron), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Pa.Ink, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(message, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(26.dp))
            BigButton(button, onButton, color = Pa.Saffron, textColor = Pa.Ink)
        }
    }
}

@Composable
fun ShieldOverlay(kind: String) {
    Box(Modifier.fillMaxSize().background(Pa.Ink).clickableNoRipple { }.padding(30.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (kind == "record") Icons.Filled.Videocam else Icons.Filled.Cast, null, tint = Pa.Saffron, modifier = Modifier.size(54.dp))
            Spacer(Modifier.height(16.dp))
            Text("Content hidden", color = Pa.Saffron, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text(
                if (kind == "record") "Screen recording is not allowed in Postal Achievers. Stop the recording to continue your lesson."
                else "Screen mirroring or casting is not allowed in Postal Achievers. Disconnect the other screen to continue.",
                color = Color.White, textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 22.sp
            )
        }
    }
}

/* ======================= LOGIN ======================= */
@Composable
private fun BrandHeader(title: String, subtitle: String) {
    Box(Modifier.fillMaxWidth().background(Pa.Indigo).statusBarsPadding().height(250.dp)) {
        Box(Modifier.align(Alignment.TopEnd).offset(50.dp, (-50).dp).size(190.dp).clip(CircleShape).background(Pa.Saffron))
        Box(Modifier.align(Alignment.TopEnd).offset((-80).dp, 120.dp).rotate(18f).size(68.dp).clip(RoundedCornerShape(20.dp)).background(Pa.Coral))
        Box(Modifier.align(Alignment.BottomEnd).offset((-24).dp, (-46).dp).size(42.dp).clip(CircleShape).background(Pa.Teal))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 26.dp, bottom = 44.dp, end = 120.dp)) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(6.dp)) {
                Image(painterResource(com.postalachievers.app.R.drawable.pa_logo), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(16.dp))
            Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        }
    }
}

@Composable
fun PaField(value: String, onChange: (String) -> Unit, label: String, icon: ImageVector, keyboard: KeyboardType = KeyboardType.Text,
            password: Boolean = false, ime: ImeAction = ImeAction.Next, onDone: (() -> Unit)? = null) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        leadingIcon = { Icon(icon, null, tint = Pa.Muted) },
        trailingIcon = if (password) { { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide password" else "Show password", tint = Pa.Muted) } } } else null,
        visualTransformation = if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ime),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pa.Indigo, unfocusedBorderColor = Pa.Line, focusedContainerColor = Color.White,
            unfocusedContainerColor = Color(0xFFF8F7FE), focusedLabelColor = Pa.Indigo, cursorColor = Pa.Indigo),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun LoginScreen(app: AppState) {
    var email by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(app.flash) }
    var unverified by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { app.flash = null; app.activity.lightStatusIcons(true) }

    fun submit() {
        if (busy) return
        focus.clearFocus(); error = null; info = null; unverified = null
        if (email.isBlank() || pass.isBlank()) { error = "Please enter your email and password."; return }
        busy = true
        scope.launch {
            try {
                val r = Api.post("login", JSONObject().put("email", email.trim()).put("password", pass)
                    .put("device_name", "${Build.MANUFACTURER} ${Build.MODEL}".trim()).put("app_version", BuildConfig.VERSION_NAME))
                Session.token = r.getString("token")
                Session.userJson = r.getJSONObject("user").toString()
                app.nav.navigate("home") { popUpTo(0) { inclusive = true } }
            } catch (e: ApiException) {
                when (e.code) {
                    "unverified" -> { unverified = email.trim(); error = e.message }
                    "terminated" -> error = "Your account has been terminated.\n" + (e.data?.optString("reason") ?: "") + "\nContact: " + (e.data?.optString("contact") ?: "")
                    else -> error = e.message
                }
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Pa.Indigo).verticalScroll(rememberScrollState()).imePadding()) {
        BrandHeader("Crack your\npostal exam.", "MTS · Postman · PA/SA · Inspector")
        Column(
            Modifier.fillMaxWidth().heightIn(min = (LocalConfiguration.current.screenHeightDp - 250).dp)
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color.White).padding(24.dp).navigationBarsPadding()
        ) {
            Text("Welcome back", style = MaterialTheme.typography.headlineSmall)
            Text("Login to continue your preparation", color = Pa.Muted, fontSize = 14.sp)
            Spacer(Modifier.height(20.dp))
            PaField(email, { email = it }, "Email", Icons.Filled.Email, KeyboardType.Email)
            Spacer(Modifier.height(12.dp))
            PaField(pass, { pass = it }, "Password", Icons.Filled.Lock, KeyboardType.Password, password = true, ime = ImeAction.Done) { submit() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { app.openUrl(app.config?.optString("forgot_url")?.takeIf { it.isNotBlank() } ?: (BuildConfig.SITE + "/forgot_password.php")) }) {
                    Text("Forgot password?", color = Pa.Indigo, fontWeight = FontWeight.Bold)
                }
            }
            error?.let { Notice(it, Pa.CoralSoft, Pa.CoralDark) }
            info?.let { Notice(it, Pa.TealSoft, Pa.TealDark) }
            unverified?.let { em ->
                TextButton(onClick = {
                    scope.launch { info = try { Api.post("resend", JSONObject().put("email", em)).optString("message") } catch (e: ApiException) { e.message }; error = null }
                }) { Text("Resend verification email", color = Pa.Indigo, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))
            BigButton("Login", { submit() }, loading = busy, icon = Icons.Filled.Login)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("New here?", color = Pa.Muted)
                TextButton(onClick = { app.go("register") }) { Text("Create an account", color = Pa.Indigo, fontWeight = FontWeight.ExtraBold) }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Pa.SaffronSoft).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, null, tint = Pa.SaffronText, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Your account works on your registered devices only. Screenshots and recordings are blocked to protect course content.", color = Pa.SaffronText, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
fun Notice(text: String, bg: Color, fg: Color) {
    Text(text, color = fg, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp))
}

/* ======================= REGISTER ======================= */
@Composable
fun RegisterScreen(app: AppState) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        error = null
        if (pass != pass2) { error = "Passwords do not match."; return }
        busy = true
        scope.launch {
            try {
                done = Api.post("register", JSONObject().put("name", name.trim()).put("email", email.trim()).put("phone", phone.trim()).put("password", pass)).optString("message")
            } catch (e: ApiException) { error = e.message } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Pa.Indigo).verticalScroll(rememberScrollState()).imePadding()) {
        BrandHeader("Join Postal\nAchievers", "Create your free student account")
        Column(Modifier.fillMaxWidth().heightIn(min = (LocalConfiguration.current.screenHeightDp - 250).dp).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color.White).padding(24.dp).navigationBarsPadding()) {
            if (done != null) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Pa.TealSoft).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MarkEmailRead, null, tint = Pa.TealDark, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text("Check your email", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
                Text(done!!, color = Pa.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(22.dp))
                BigButton("Go to login", { app.back() })
            } else {
                Text("Create account", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                PaField(name, { name = it }, "Full name", Icons.Filled.Person)
                Spacer(Modifier.height(10.dp))
                PaField(email, { email = it }, "Email", Icons.Filled.Email, KeyboardType.Email)
                Spacer(Modifier.height(10.dp))
                PaField(phone, { phone = it.filter { c -> c.isDigit() }.take(15) }, "Mobile number (optional)", Icons.Filled.Phone, KeyboardType.Phone)
                Spacer(Modifier.height(10.dp))
                PaField(pass, { pass = it }, "Password (min 8 characters)", Icons.Filled.Lock, KeyboardType.Password, password = true)
                Spacer(Modifier.height(10.dp))
                PaField(pass2, { pass2 = it }, "Confirm password", Icons.Filled.Lock, KeyboardType.Password, password = true, ime = ImeAction.Done) { submit() }
                Spacer(Modifier.height(8.dp))
                error?.let { Notice(it, Pa.CoralSoft, Pa.CoralDark) }
                Spacer(Modifier.height(8.dp))
                BigButton("Create account", { submit() }, loading = busy, icon = Icons.Filled.PersonAdd)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("Already registered?", color = Pa.Muted)
                    TextButton(onClick = { app.back() }) { Text("Login", color = Pa.Indigo, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
    }
}
