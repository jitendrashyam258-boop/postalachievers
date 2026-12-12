package com.postalachievers.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import org.json.JSONObject

@Composable
fun BatchScreen(app: AppState, id: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("batch", id) { Api.get("batch", mapOf("id" to id)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        when (val s = l.state) {
            is Load.Ok -> {
                val d = s.v; val b = d.o("batch") ?: JSONObject(); val p = d.o("progress")
                val lec = p?.optInt("lectures") ?: 0; val done = p?.optInt("lectures_done") ?: 0
                val pct = if (lec > 0) done * 100 / lec else 0
                Box(Modifier.fillMaxWidth().height(230.dp)) {
                    NetImage(b.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = b.s("course_title") ?: "PA")
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Pa.Ink.copy(alpha = 0.35f), Pa.Indigo.copy(alpha = 0.96f)))))
                    Row(Modifier.statusBarsPadding().padding(10.dp)) {
                        IconButton(onClick = { app.back() }, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.2f))) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                        }
                    }
                    Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.s("category") ?: "", color = Pa.Saffron, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(b.s("course_title") ?: "", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(b.s("name") ?: "", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        ProgressRing(pct, 76.dp, 7.dp, Pa.Saffron, Color.White.copy(alpha = 0.25f), Color.White, "done")
                    }
                }
                val tabs = listOf("Lectures", "Full tests")
                Row(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pa.Soft).padding(4.dp)) {
                    tabs.forEachIndexed { i, t ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (tab == i) Color.White else Color.Transparent).clickable { tab = i }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(t, fontWeight = FontWeight.Bold, color = if (tab == i) Pa.Indigo else Pa.Muted)
                        }
                    }
                }
                if (tab == 0) LectureList(app, d.a("subjects").objs()) else FullTests(app, d.a("full_tests").objs())
            }
            is Load.Err -> { TopBar("Batch", { app.back() }); ErrorBox(s.e.message) { l.reload() } }
            Load.Loading -> { TopBar("Batch", { app.back() }); LoadingBox() }
        }
    }
}

@Composable
private fun LectureList(app: AppState, subjects: List<JSONObject>) {
    if (subjects.all { it.a("lectures").objs().isEmpty() }) {
        EmptyBox(Icons.Filled.VideoLibrary, "No lectures yet", "Lectures will appear here as soon as they go live.")
        return
    }
    var open by rememberSaveable { mutableStateOf(subjects.firstOrNull { s -> s.a("lectures").objs().any { !it.b("done") } }?.optInt("id") ?: subjects.firstOrNull()?.optInt("id") ?: 0) }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        subjects.forEachIndexed { si, s ->
            val lectures = s.a("lectures").objs()
            if (lectures.isEmpty()) return@forEachIndexed
            val sid = s.optInt("id"); val isOpen = open == sid
            val color = Pa.subject[si % Pa.subject.size]
            item(key = "s$sid") {
                val rot by animateFloatAsState(if (isOpen) 180f else 0f, label = "chev")
                PaCard(padding = 0.dp) {
                    Row(Modifier.fillMaxWidth().clickable { open = if (isOpen) -1 else sid }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(color), contentAlignment = Alignment.Center) {
                            Text((s.s("title") ?: "S").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.s("title") ?: "", style = CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${s.optInt("done")} of ${lectures.size} done", color = Pa.Muted, fontSize = 12.5.sp)
                        }
                        Icon(Icons.Filled.ExpandMore, null, tint = Pa.Muted, modifier = Modifier.rotate(rot))
                    }
                    AnimatedVisibility(isOpen) {
                        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                            lectures.forEachIndexed { i, l -> LectureRow(i + 1, l, color) { app.go("lecture/${l.optInt("id")}") } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LectureRow(n: Int, l: JSONObject, color: Color, onClick: () -> Unit) {
    val done = l.b("done")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (done) Pa.Teal else color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            if (done) Icon(Icons.Filled.Check, "Done", tint = Color.White, modifier = Modifier.size(18.dp))
            else Text("$n", color = color, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(l.s("title") ?: "", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = Pa.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 3.dp)) {
                l.i("duration_min")?.let { Meta(Icons.Filled.Schedule, "$it min") }
                if (l.b("has_notes")) Meta(Icons.Filled.Description, "Notes")
                if (l.optInt("tests") > 0) Meta(Icons.Filled.Quiz, "${l.optInt("tests")} test${if (l.optInt("tests") > 1) "s" else ""}")
            }
        }
        Icon(if (l.b("has_video")) Icons.Filled.PlayCircle else Icons.Filled.ChevronRight, null, tint = if (done) Pa.Teal else Pa.Indigo, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun Meta(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Pa.Muted, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(3.dp))
        Text(text, color = Pa.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun FullTests(app: AppState, tests: List<JSONObject>) {
    if (tests.isEmpty()) { EmptyBox(Icons.Filled.Quiz, "No full tests yet", "Full-length mock tests for this batch will appear here."); return }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(tests) { t -> TestRow(t, Pa.Coral) { app.go("test/${t.optInt("id")}") } }
    }
}
