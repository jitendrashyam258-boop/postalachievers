package com.postalachievers.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import kotlinx.coroutines.launch
import org.json.JSONObject

/* ======================= ALERTS ======================= */
@Composable
fun AlertsScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    var nonce by remember { mutableIntStateOf(0) }
    val l = rememberLoad("alerts", nonce) { Api.get("notifications") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(l.state) { (l.state as? Load.Ok)?.v?.let { app.unread = it.optInt("unread") } }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Notifications", subtitle = if (app.unread > 0) "${app.unread} unread" else "You're all caught up", color = Pa.Teal) {
            if (app.unread > 0) TextButton(onClick = {
                scope.launch { try { app.unread = Api.post("notifications_read").optInt("unread"); nonce++ } catch (e: ApiException) {} }
            }) { Text("Mark all read", color = Color.White, fontWeight = FontWeight.Bold) }
        }
        LoadView(l) { d ->
            val list = d.a("items").objs()
            if (list.isEmpty()) EmptyBox(Icons.Filled.NotificationsNone, "No notifications", "Class updates, new lectures and test alerts will appear here.")
            else LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.optInt("id") }) { n ->
                    var read by remember(n.optInt("id")) { mutableStateOf(n.b("read")) }
                    PaCard(color = if (read) Color.White else Pa.IndigoSoft, padding = 14.dp, onClick = {
                        if (!read) { read = true; scope.launch { try { app.unread = Api.post("notifications_read", JSONObject().put("id", n.optInt("id"))).optInt("unread") } catch (e: ApiException) {} } }
                        app.openLink(n.s("url"))
                    }) {
                        Row {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(if (read) Pa.Soft else Pa.Indigo), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Campaign, null, tint = if (read) Pa.Muted else Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(n.s("title") ?: "", style = CardTitle, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (!read) Box(Modifier.size(9.dp).clip(CircleShape).background(Pa.Coral))
                                }
                                n.s("body")?.let { Text(it, color = Pa.Ink.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 3.dp)) }
                                Text(ago(n.s("created_at")), color = Pa.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ======================= PROFILE ======================= */
@Composable
fun ProfileScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    var nonce by remember { mutableIntStateOf(0) }
    val l = rememberLoad("profile", nonce) { Api.get("profile") }
    val scope = rememberCoroutineScope()
    var showAbout by remember { mutableStateOf(false) }
    var askLogout by remember { mutableStateOf(false) }
    var removeDev by remember { mutableStateOf<JSONObject?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Pa.Mist)) {
        LoadView(l) { d ->
            val u = d.o("user") ?: JSONObject()
            val st = d.o("stats") ?: JSONObject()
            LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                item {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(Pa.Indigo)) {
                        Box(Modifier.align(Alignment.TopEnd).offset(50.dp, (-50).dp).size(170.dp).clip(CircleShape).background(Pa.Coral))
                        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(86.dp).clip(RoundedCornerShape(28.dp)).background(Pa.Saffron), contentAlignment = Alignment.Center) {
                                Text(u.s("initials") ?: "S", color = Pa.Ink, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(u.s("name") ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text(u.s("email") ?: "", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                            u.s("phone")?.let { Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp) }
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HeroStat("${st.optInt("lectures_done")}", "Lectures done", Modifier.weight(1f))
                                HeroStat("${st.optInt("tests_taken")}", "Tests taken", Modifier.weight(1f))
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.padding(16.dp)) {
                        msg?.let { Notice(it, Pa.TealSoft, Pa.TealDark) }
                        PaCard(padding = 6.dp) {
                            MenuRow(Icons.Filled.Leaderboard, "My results", Pa.Amber) { app.go("results") }
                            MenuRow(Icons.Filled.Description, "Notes library", Pa.Teal) { app.go("notesLib") }
                            MenuRow(Icons.Filled.School, "All courses", Pa.Coral) { app.tab("courses") }
                            MenuRow(Icons.Filled.LockReset, "Change password", Pa.Indigo) { app.openUrl(app.config?.s("forgot_url") ?: (BuildConfig.SITE + "/forgot_password.php")) }
                        }
                        val devices = d.a("devices").objs()
                        SectionHeader("Logged-in devices" + (d.i("device_limit")?.let { " · limit $it" } ?: ""))
                        PaCard(padding = 6.dp) {
                            if (devices.isEmpty()) Text("No devices", color = Pa.Muted, modifier = Modifier.padding(12.dp))
                            devices.forEach { dv ->
                                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (dv.b("current")) Pa.TealSoft else Pa.Soft), contentAlignment = Alignment.Center) {
                                        Icon(if ((dv.s("name") ?: "").contains("App")) Icons.Filled.PhoneAndroid else Icons.Filled.Computer, null, tint = if (dv.b("current")) Pa.TealDark else Pa.Muted)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(dv.s("name") ?: "Device", fontWeight = FontWeight.SemiBold, color = Pa.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (dv.b("current")) "This phone" else "Active ${ago(dv.s("last_seen"))}", color = if (dv.b("current")) Pa.TealDark else Pa.Muted, fontSize = 12.sp)
                                    }
                                    if (!dv.b("current")) TextButton(onClick = { removeDev = dv }) { Text("Remove", color = Pa.CoralDark, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        val orders = d.a("orders").objs()
                        if (orders.isNotEmpty()) {
                            SectionHeader("Purchases")
                            PaCard(padding = 6.dp) {
                                orders.forEach { o ->
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(o.s("items") ?: "", fontWeight = FontWeight.SemiBold, color = Pa.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text("${o.s("order_no") ?: ""} · ${niceDate(o.s("paid_at"), false)}", color = Pa.Muted, fontSize = 12.sp)
                                        }
                                        Text(money(o.d("total")), fontWeight = FontWeight.ExtraBold, color = Pa.Ink)
                                    }
                                }
                            }
                        }
                        SectionHeader("Help")
                        PaCard(padding = 6.dp) {
                            val email = app.config?.s("support_email")
                            if (email != null) MenuRow(Icons.Filled.Email, "Email support", Pa.Indigo) { app.openUrl("mailto:$email") }
                            MenuRow(Icons.Filled.Info, "About Postal Achievers", Pa.Indigo) { showAbout = true }
                            MenuRow(Icons.Filled.Gavel, "Terms & Conditions", Pa.Muted) { app.openUrl(app.config?.s("terms_url") ?: (BuildConfig.SITE + "/terms.php")) }
                            MenuRow(Icons.Filled.PrivacyTip, "Privacy Policy", Pa.Teal) { app.openUrl(app.config?.s("privacy_url") ?: (BuildConfig.SITE + "/privacy.php")) }
                            MenuRow(Icons.Filled.PersonRemove, "Delete my account", Pa.CoralDark) { app.openUrl(app.config?.s("delete_account_url") ?: (BuildConfig.SITE + "/privacy.php#delete-account")) }
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlineButton("Logout", { askLogout = true }, Modifier.fillMaxWidth(), color = Pa.CoralDark, icon = Icons.AutoMirrored.Filled.Logout)
                        Text("Version ${BuildConfig.VERSION_NAME}", color = Pa.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
                    }
                }
            }
        }
    }

    if (showAbout) AlertDialog(onDismissRequest = { showAbout = false }, containerColor = Color.White,
        title = { Text("About Postal Achievers") },
        text = { Text("Postal Achievers is an independent, private coaching app for India Post departmental exams. It is NOT a government app and is not affiliated with, authorised by or endorsed by India Post, the Department of Posts or any government entity.\n\nExam rules, pattern and syllabus come from the official India Post website. Always confirm the latest information there:\n$OFFICIAL_SOURCE") },
        confirmButton = { Button(onClick = { showAbout = false }, colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) { Text("OK") } },
        dismissButton = { TextButton(onClick = { app.openUrl(OFFICIAL_SOURCE) }) { Text("Open official source", color = Pa.Indigo) } })
    if (askLogout) AlertDialog(onDismissRequest = { askLogout = false }, containerColor = Color.White,
        title = { Text("Logout?") }, text = { Text("You will need your email and password to login again on this phone.") },
        confirmButton = { Button(onClick = {
            askLogout = false
            scope.launch { try { Api.post("logout") } catch (e: Exception) {}; Session.clear(); app.toLogin(null) }
        }, colors = ButtonDefaults.buttonColors(containerColor = Pa.Coral)) { Text("Logout") } },
        dismissButton = { TextButton(onClick = { askLogout = false }) { Text("Cancel", color = Pa.Indigo) } })
    removeDev?.let { dv ->
        AlertDialog(onDismissRequest = { removeDev = null }, containerColor = Color.White,
            title = { Text("Remove device?") }, text = { Text("\"${dv.s("name")}\" will be logged out of your account.") },
            confirmButton = { Button(onClick = {
                removeDev = null
                scope.launch { msg = try { Api.post("device_remove", JSONObject().put("id", dv.optInt("id"))).s("message") } catch (e: ApiException) { e.message }; nonce++ }
            }, colors = ButtonDefaults.buttonColors(containerColor = Pa.Coral)) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removeDev = null }) { Text("Cancel", color = Pa.Indigo) } })
    }
}

@Composable
private fun HeroStat(v: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) }
        Spacer(Modifier.width(12.dp))
        Text(label, fontWeight = FontWeight.SemiBold, color = Pa.Ink, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, null, tint = Pa.Muted)
    }
}

private const val OFFICIAL_SOURCE = "https://www.indiapost.gov.in/documents/recruitmentrules"
