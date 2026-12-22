package com.postalachievers.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import org.json.JSONObject

private var ordersSynced = false

fun parseColor(hex: String?, fallback: Color): Color = try {
    if (hex.isNullOrBlank()) fallback else Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
} catch (e: Exception) { fallback }

@Composable
fun HomeScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("home") { Api.get("dashboard") }
    RefreshOnResume(l)
    LaunchedEffect(l.state) {
        (l.state as? Load.Ok)?.v?.let { app.unread = it.optInt("unread") }
        if (!ordersSynced && l.state is Load.Ok) { ordersSynced = true; try { Api.post("orders_sync") } catch (e: Exception) {} }
    }
    Box(Modifier.fillMaxSize().background(Pa.Mist)) {
        LoadView(l) { d -> HomeContent(app, d) }
    }
}

@Composable
private fun HomeContent(app: AppState, d: JSONObject) {
    val user = d.o("user") ?: JSONObject()
    val stats = d.o("stats") ?: JSONObject()
    val batches = d.a("batches").objs()
    val next = d.o("next_lecture")
    val first = user.s("name")?.trim()?.split(" ")?.firstOrNull() ?: "Student"
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val greet = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
        item {
            // ---------- hero header ----------
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(Pa.Indigo)) {
                Box(Modifier.align(Alignment.TopEnd).offset(60.dp, (-40).dp).size(180.dp).clip(CircleShape).background(Pa.Saffron.copy(alpha = 0.95f)))
                Box(Modifier.align(Alignment.BottomStart).offset((-30).dp, 30.dp).size(110.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.07f)))
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 26.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { app.tab("profile") }, contentAlignment = Alignment.Center) {
                            Text(user.s("initials") ?: "S", color = Pa.Indigo, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(greet, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                            Text("Hi, $first 👋", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(Modifier.clip(RoundedCornerShape(99.dp)).background(Pa.Ink.copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocalFireDepartment, null, tint = Pa.Saffron, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${d.optInt("streak")} day${if (d.optInt("streak") == 1) "" else "s"}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    if (next != null) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).clickable { app.go("lecture/${next.optInt("id")}") }.padding(16.dp)) {
                            Pill("UP NEXT", Pa.SaffronSoft, Pa.SaffronText, icon = Icons.Filled.PlayCircle)
                            Spacer(Modifier.height(10.dp))
                            Text(next.s("title") ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(listOfNotNull(next.s("subject"), next.i("duration_min")?.let { "$it min" }).joinToString(" · "), color = Pa.Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Pa.Coral).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Continue learning", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (batches.isEmpty()) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(16.dp)) {
                            Text("Start your preparation", style = MaterialTheme.typography.titleMedium)
                            Text("Join a course to unlock video lectures, notes and mock tests.", color = Pa.Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            BigButton("Explore courses", { app.tab("courses") }, color = Pa.Coral, icon = Icons.Filled.School)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.EmojiEvents, null, tint = Pa.Amber, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.width(12.dp))
                            Column { Text("All caught up!", style = MaterialTheme.typography.titleMedium); Text("You have finished every open lecture. New ones will appear here.", color = Pa.Muted, fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${stats.optInt("lectures_done")}/${stats.optInt("lectures")}", "Lectures", Pa.Indigo, Modifier.weight(1f))
                StatTile("${stats.optInt("tests_done")}/${stats.optInt("tests")}", "Tests", Pa.Coral, Modifier.weight(1f))
                StatTile("${stats.optInt("avg_score")}%", "Avg score", Pa.Teal, Modifier.weight(1f))
            }
        }
        val banners = d.a("banners").objs()
        if (banners.isNotEmpty()) item {
            LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(banners) { b -> BannerCard(b) { app.openLink(b.s("link")) } }
            }
        }
        item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("My batches", if (batches.isNotEmpty()) "All courses" else null) { app.tab("courses") } } }
        if (batches.isEmpty()) item {
            Box(Modifier.padding(horizontal = 16.dp)) { PaCard { EmptyBox(Icons.Filled.MenuBook, "No batches yet", "Courses you join will show here with your progress.") } }
        }
        items(batches) { b -> Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { BatchCard(app, b) } }
        val expired = d.a("expired").objs()
        if (expired.isNotEmpty()) {
            item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("Expired courses") } }
            items(expired) { x -> Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { ExpiredCard(app, x) } }
        }

        item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("This week") } }
        item { Box(Modifier.padding(horizontal = 16.dp)) { WeekChart(d.a("week").objs()) } }

        val pending = d.a("pending_tests").objs()
        if (pending.isNotEmpty()) {
            item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("Tests waiting for you", "See all") { app.tab("tests") } } }
            items(pending) { t -> Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { TestRow(t, Pa.Coral) { app.go("test/${t.optInt("id")}") } } }
        }
        val recent = d.a("recent_results").objs()
        if (recent.isNotEmpty()) {
            item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("Recent results", "All results") { app.go("results") } } }
            items(recent) { r -> Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { ResultRow(r) { app.go("result/${r.optInt("attempt_id")}") } } }
        }
        item {
            Row(Modifier.padding(16.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile("Notes", Icons.Filled.Description, Pa.Teal, Modifier.weight(1f)) { app.go("notesLib") }
                QuickTile("Results", Icons.Filled.Leaderboard, Pa.Amber, Modifier.weight(1f)) { app.go("results") }
                QuickTile("Courses", Icons.Filled.School, Pa.Coral, Modifier.weight(1f)) { app.tab("courses") }
            }
        }
    }
}

@Composable
private fun BannerCard(b: JSONObject, onClick: () -> Unit) {
    val from = parseColor(b.s("bg_from"), Pa.Indigo); val to = parseColor(b.s("bg_to"), Pa.Coral)
    Box(Modifier.width(300.dp).height(140.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(from, to))).clickable(onClick = onClick)) {
        if (b.s("image") != null) NetImage(b.s("image"), Modifier.fillMaxSize())
        else Column(Modifier.padding(18.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(b.s("title") ?: "", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 2)
                b.s("subtitle")?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 2) }
            }
            b.s("cta")?.let { Pill(it, Color.White, Pa.Ink) }
        }
    }
}

@Composable
fun BatchCard(app: AppState, b: JSONObject) {
    val p = b.o("progress")
    val lec = p?.optInt("lectures") ?: 0; val done = p?.optInt("lectures_done") ?: 0
    val pct = if (lec > 0) done * 100 / lec else 0
    val bid = b.i("batch_id")
    PaCard(padding = 0.dp, onClick = { if (bid != null) app.go("batch/$bid") }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 7f)) {
            NetImage(b.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = b.s("course_title") ?: "PA")
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(b.s("category") ?: "Course", Color.White, Pa.Indigo)
                when (b.s("status")) {
                    "upcoming" -> Pill("Starts soon", Pa.Saffron, Pa.Ink)
                    "completed" -> Pill("Completed", Pa.Teal, Color.White)
                    else -> Pill("● Live", Pa.Coral, Color.White)
                }
            }
            Text(b.s("course_title") ?: "", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
        }
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.s("batch_name") ?: "", color = Pa.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                b.i("days_left")?.let { Text("$it days left", color = Pa.SaffronText, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BarProgress(pct) }
                Spacer(Modifier.width(10.dp))
                Text("$pct%", fontWeight = FontWeight.ExtraBold, color = Pa.Indigo, fontSize = 14.sp)
            }
            Text("$done of $lec lectures · ${p?.optInt("tests_done") ?: 0}/${p?.optInt("tests") ?: 0} tests", color = Pa.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            b.s("expires_at")?.let {
                val left = b.i("access_days_left") ?: 99
                Spacer(Modifier.height(8.dp))
                Pill((b.s("access_label") ?: "") + if (left <= 7) " · ${maxOf(0, left)} day${if (left == 1) "" else "s"} left" else "",
                    if (left <= 7) Pa.CoralSoft else Pa.IndigoSoft, if (left <= 7) Pa.CoralDark else Pa.Indigo, icon = Icons.Filled.HourglassBottom)
            }
            if (bid != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { app.go("batch/$bid") }, modifier = Modifier.weight(1f).heightIn(min = 46.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text(if (done > 0) "Continue" else "Start learning", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlineButton("Mock tests", { app.tab("tests") }, Modifier.weight(1f), icon = Icons.Filled.Quiz)
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text("Your batch will be assigned soon.", color = Pa.SaffronText, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ExpiredCard(app: AppState, x: JSONObject) {
    PaCard(padding = 12.dp, onClick = if (x.b("can_renew")) ({ app.go("course/${x.optInt("course_id")}") }) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp, 62.dp).clip(RoundedCornerShape(14.dp))) {
                NetImage(x.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = x.s("course_title") ?: "PA")
                Box(Modifier.fillMaxSize().background(Pa.Ink.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Lock, null, tint = Color.White) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(x.s("course_title") ?: "", style = CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(x.s("label") ?: "Access ended", color = Pa.CoralDark, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text("Your progress is saved.", color = Pa.Muted, fontSize = 12.sp)
            }
            if (x.b("can_renew")) {
                Spacer(Modifier.width(8.dp))
                Text("View", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Pa.Coral).padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
    }
}

@Composable
private fun WeekChart(week: List<JSONObject>) {
    val max = (week.maxOfOrNull { it.optInt("count") } ?: 0).coerceAtLeast(1)
    val total = week.sumOf { it.optInt("count") }
    PaCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$total", fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = Pa.Ink)
                Text("lectures and tests completed in 7 days", color = Pa.Muted, fontSize = 12.sp)
            }
            Icon(Icons.Filled.Insights, null, tint = Pa.Indigo)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            week.forEachIndexed { i, w ->
                val c = w.optInt("count"); val today = i == week.lastIndex
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    if (c > 0) Text("$c", fontSize = 11.sp, color = Pa.Muted, fontWeight = FontWeight.Bold)
                    Box(Modifier.width(22.dp).height((8 + 70f * c / max).dp).clip(RoundedCornerShape(8.dp))
                        .background(if (today) Pa.Coral else if (c > 0) Pa.Indigo else Pa.Line))
                    Spacer(Modifier.height(6.dp))
                    Text((w.s("day") ?: "").take(2), fontSize = 11.sp, color = if (today) Pa.Coral else Pa.Muted, fontWeight = if (today) FontWeight.ExtraBold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun TestRow(t: JSONObject, accent: Color = Pa.Indigo, onClick: () -> Unit) {
    PaCard(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Quiz, null, tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.s("title") ?: "", style = CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull("${t.optInt("questions")} Qs", "${t.optInt("duration_min")} min", t.s("lecture")).joinToString(" · "),
                    color = Pa.Muted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val best = t.i("best")
            if (best != null) Pill("Best $best%", Pa.TealSoft, Pa.TealDark) else Icon(Icons.Filled.ChevronRight, null, tint = Pa.Muted)
        }
    }
}

@Composable
fun ResultRow(r: JSONObject, onClick: () -> Unit) {
    val pct = r.optInt("pct")
    val c = when { pct >= 70 -> Pa.Teal; pct >= 40 -> Pa.Amber; else -> Pa.Coral }
    PaCard(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(pct, 50.dp, 5.dp, c)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.s("title") ?: "", style = CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${marks(r.d("score"))} / ${marks(r.d("total"))} marks · ${ago(r.s("submitted_at"))}", color = Pa.Muted, fontSize = 12.5.sp)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = Pa.Muted)
        }
    }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(color).clickable(onClick = onClick).padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
