package com.postalachievers.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.postalachievers.app.*
import kotlinx.coroutines.delay

private data class Tab(val route: String, val label: String, val on: ImageVector, val off: ImageVector)
private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("tests", "Tests", Icons.Filled.AssignmentTurnedIn, Icons.Outlined.AssignmentTurnedIn),
    Tab("courses", "Courses", Icons.Filled.School, Icons.Outlined.School),
    Tab("alerts", "Alerts", Icons.Filled.Notifications, Icons.Outlined.Notifications),
    Tab("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person),
)

/** Shared app state reachable from every screen. */
class AppState(val nav: NavHostController, val activity: MainActivity) {
    var unread by mutableIntStateOf(0)
    var config by mutableStateOf<org.json.JSONObject?>(null)
    var flash by mutableStateOf<String?>(null)
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun back() { if (!nav.popBackStack()) activity.finish() }
    fun tab(route: String) = nav.navigate(route) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true; restoreState = true
    }
    fun toLogin(message: String? = null) {
        flash = message
        nav.navigate("login") { popUpTo(0) { inclusive = true } }
    }
    fun openUrl(url: String) {
        try { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) {}
    }
    /** Links inside notifications: open the matching screen in the app. */
    fun openLink(url: String?) {
        if (url.isNullOrBlank()) return
        val u = Uri.parse(url)
        val id = u.getQueryParameter("id")?.toIntOrNull()
        val path = u.lastPathSegment ?: ""
        when {
            path.startsWith("lecture") && id != null -> go("lecture/$id")
            path.startsWith("batch") && id != null -> go("batch/$id")
            path.startsWith("test") && id != null -> go("test/$id")
            path.startsWith("mock_tests") -> tab("tests")
            path.startsWith("courses") -> tab("courses")
            path.startsWith("notes") -> go("notesLib")
            path.startsWith("notifications") -> tab("alerts")
            path.startsWith("terms") || path.startsWith("privacy") || path.startsWith("about") -> openUrl(url)
            path.startsWith("dashboard") -> tab("home")
            else -> {}
        }
    }
}

@Composable
fun AppRoot(activity: MainActivity, rooted: Boolean) {
    PaTheme {
        if (rooted) { BlockScreen(Icons.Filled.GppBad, "Device not supported",
            "For the security of our lectures and notes, Postal Achievers cannot run on rooted or modified phones.", "Exit") { activity.finishAffinity() }; return@PaTheme }

        val nav = rememberNavController()
        val app = remember { AppState(nav, activity) }
        val ended by AuthEvents.flow.collectAsState()
        var terminated by remember { mutableStateOf<ApiException?>(null) }

        LaunchedEffect(ended) {
            val e = ended ?: return@LaunchedEffect
            AuthEvents.flow.value = null
            if (e.code == "terminated") terminated = e else app.toLogin(e.message)
        }

        // open "Alerts" when the app was started from a push notification
        val pending by activity.pendingOpen
        LaunchedEffect(pending) {
            if (pending == "alerts" && Session.loggedIn) { delay(400); app.tab("alerts"); activity.pendingOpen.value = null }
        }

        val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val ctx = LocalContext.current
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        var pushStarted by remember { mutableStateOf(false) }
        LaunchedEffect(route) {
            if (route == "home" && !pushStarted && Session.loggedIn) {
                pushStarted = true
                Push.init(ctx)
                if (Build.VERSION.SDK_INT >= 33 && Push.available(ctx) &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (route == "login") pushStarted = false
        }

        val showBar = tabs.any { it.route == route }

        Box(Modifier.fillMaxSize().background(Pa.Mist)) {
            NavHost(nav, startDestination = "splash", modifier = Modifier.fillMaxSize(),
                enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 12 } }
            ) {
                composable("splash") { SplashScreen(app) }
                composable("login") { LoginScreen(app) }
                composable("register") { RegisterScreen(app) }
                composable("home") { HomeScreen(app) }
                composable("tests") { TestsScreen(app) }
                composable("courses") { CoursesScreen(app) }
                composable("alerts") { AlertsScreen(app) }
                composable("profile") { ProfileScreen(app) }
                composable("batch/{id}", listOf(navArgument("id") { type = NavType.IntType })) { BatchScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("lecture/{id}", listOf(navArgument("id") { type = NavType.IntType })) { LectureScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("notes/{id}", listOf(navArgument("id") { type = NavType.IntType })) { NotesViewerScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("notesLib") { NotesLibraryScreen(app) }
                composable("test/{id}", listOf(navArgument("id") { type = NavType.IntType })) { TestIntroScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("run/{id}", listOf(navArgument("id") { type = NavType.IntType })) { TestRunnerScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("result/{id}", listOf(navArgument("id") { type = NavType.IntType })) { ResultScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("results") { ResultsListScreen(app) }
                composable("course/{id}", listOf(navArgument("id") { type = NavType.IntType })) { CourseDetailScreen(app, it.arguments?.getInt("id") ?: 0) }
                composable("cart") { CartScreen(app) }
            }

            AnimatedVisibility(showBar, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                BottomBar(route, app.unread) { app.tab(it) }
            }

            val shield by activity.shield
            if (shield != null) ShieldOverlay(shield!!)
            terminated?.let { t ->
                BlockScreen(Icons.Filled.Block, "Account terminated",
                    (t.data?.optString("reason")?.takeIf { it.isNotBlank() } ?: "Your account has been terminated.") +
                        "\n\nTo get it restored, email the Postal Achievers team from your registered email: " + (t.data?.optString("contact") ?: ""),
                    "Back to login") { terminated = null; app.toLogin(null) }
            }
        }
    }
}

@Composable
private fun BottomBar(route: String?, unread: Int, onTab: (String) -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(26.dp), spotColor = Pa.Ink.copy(alpha = 0.35f))
            .clip(RoundedCornerShape(26.dp)).background(Pa.Ink).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { t ->
            val on = route == t.route
            val bg by animateColorAsState(if (on) Pa.Indigo else Color.Transparent, label = "tab")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(bg)
                    .clickableNoRipple { onTab(t.route) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BadgedBox(badge = { if (t.route == "alerts" && unread > 0) Badge(containerColor = Pa.Coral) { Text(if (unread > 9) "9+" else "$unread", fontSize = 10.sp) } }) {
                    Icon(if (on) t.on else t.off, t.label, tint = if (on) Color.White else Color(0xFFB9B6D6), modifier = Modifier.size(23.dp))
                }
                Spacer(Modifier.height(3.dp))
                Text(t.label, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = if (on) Color.White else Color(0xFFB9B6D6))
            }
        }
    }
}

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = composed {
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}
