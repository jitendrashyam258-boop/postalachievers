package com.postalachievers.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/* ======================= TESTS TAB ======================= */
@Composable
fun TestsScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    var batch by rememberSaveable { mutableIntStateOf(0) }
    val l = rememberLoad("tests", batch) { Api.get("tests", if (batch > 0) mapOf("batch" to batch) else emptyMap()) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Mock tests", subtitle = "Practise, track and improve", color = Pa.Coral) {
            IconButton(onClick = { app.go("results") }) { Icon(Icons.Filled.Leaderboard, "My results", tint = Color.White) }
        }
        LoadView(l) { d ->
            val batches = d.a("batches").objs()
            if (batches.isEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    EmptyBox(Icons.Filled.Quiz, "No tests yet", "Join a course to get lecture-wise and full-length mock tests.")
                    BigButton("Explore courses", { app.tab("courses") }, color = Pa.Coral)
                }
                return@LoadView
            }
            val cur = d.optInt("batch_id")
            val lw = d.a("lecture_wise").objs(); val full = d.a("full").objs()
            LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                if (batches.size > 1) item {
                    LazyRow(contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(batches) { b ->
                            val on = b.optInt("batch_id") == cur
                            FilterChip(on, { batch = b.optInt("batch_id") }, { Text(b.s("name") ?: "", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pa.Coral, selectedLabelColor = Color.White, containerColor = Color.White),
                                shape = RoundedCornerShape(99.dp))
                        }
                    }
                }
                item {
                    val total = d.optInt("total"); val taken = d.optInt("taken")
                    Box(Modifier.padding(16.dp)) {
                        PaCard(color = Pa.Ink) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProgressRing(if (total > 0) taken * 100 / total else 0, 74.dp, 7.dp, Pa.Saffron, Color.White.copy(alpha = 0.15f), Color.White)
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    Text("$taken of $total tests taken", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                    Text("Every attempt makes you sharper. Keep going!", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                if (full.isNotEmpty()) {
                    item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader("Full-length mock tests") } }
                    items(full) { t -> Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { TestRow(t, Pa.Coral) { app.go("test/${t.optInt("id")}") } } }
                }
                lw.forEachIndexed { i, g ->
                    item { Box(Modifier.padding(horizontal = 16.dp)) { SectionHeader(g.s("subject") ?: "Lecture tests") } }
                    items(g.a("tests").objs()) { t -> Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { TestRow(t, Pa.subject[i % 4]) { app.go("test/${t.optInt("id")}") } } }
                }
                if (full.isEmpty() && lw.isEmpty()) item { EmptyBox(Icons.Filled.HourglassEmpty, "Tests coming soon", "Mock tests for this batch will appear here once they go live.") }
            }
        }
    }
}

/* ======================= TEST INTRO ======================= */
@Composable
fun TestIntroScreen(app: AppState, id: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("test", id) { Api.get("test", mapOf("id" to id)) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Mock test", { app.back() }, color = Pa.Coral)
        LoadView(l) { d ->
            val t = d.o("test") ?: JSONObject()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                PaCard {
                    Text(t.s("title") ?: "", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        InfoBox("${t.optInt("questions")}", "Questions", Pa.Indigo, Modifier.weight(1f))
                        InfoBox("${t.optInt("duration_min")}", "Minutes", Pa.Coral, Modifier.weight(1f))
                        InfoBox(marks(t.d("total_marks")), "Marks", Pa.Teal, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                PaCard {
                    Text("Before you start", style = CardTitle)
                    Spacer(Modifier.height(8.dp))
                    Rule("The timer starts as soon as you begin and cannot be paused.")
                    Rule("The test is submitted automatically when time runs out.")
                    Rule("You can move between questions and change answers before submitting.")
                    if (t.b("negative")) Rule("Wrong answers have negative marking. Skip if you are not sure.", Pa.CoralDark)
                }
                val hist = d.a("history").objs()
                if (hist.isNotEmpty()) {
                    SectionHeader("Your attempts")
                    hist.forEach { r -> Box(Modifier.padding(bottom = 8.dp)) { ResultRow(r.put("title", "Attempt · ${niceDate(r.s("submitted_at"))}")) { app.go("result/${r.optInt("attempt_id")}") } } }
                }
                Spacer(Modifier.height(18.dp))
                BigButton(
                    when { t.b("resumable") -> "Resume test"; hist.isNotEmpty() -> "Attempt again"; else -> "Start test" },
                    { app.nav.navigate("run/$id") }, color = Pa.Coral, icon = Icons.Filled.PlayArrow, enabled = t.optInt("questions") > 0
                )
                if (t.optInt("questions") == 0) Text("Questions are not added to this test yet.", color = Pa.Muted, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun InfoBox(v: String, label: String, c: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.1f)).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, color = c, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
        Text(label, color = Pa.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun Rule(text: String, color: Color = Pa.Ink) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(Pa.Coral))
        Spacer(Modifier.width(10.dp))
        Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/* ======================= TEST RUNNER ======================= */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestRunnerScreen(app: AppState, id: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("run", id) { Api.post("test_start", JSONObject().put("id", id)) }
    when (val s = l.state) {
        Load.Loading -> Column(Modifier.fillMaxSize().background(Pa.Mist)) { TopBar("Starting test…", { app.back() }, color = Pa.Coral); LoadingBox() }
        is Load.Err -> Column(Modifier.fillMaxSize().background(Pa.Mist)) { TopBar("Mock test", { app.back() }, color = Pa.Coral); ErrorBox(s.e.message) { l.reload() } }
        is Load.Ok -> Runner(app, s.v)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Runner(app: AppState, d: JSONObject) {
    val att = d.o("attempt") ?: JSONObject()
    val aid = att.optInt("id")
    val qs = d.a("questions").objs()
    val key = "ans_$aid"
    val answers = remember {
        mutableStateMapOf<Int, String>().apply {
            Session.get(key)?.let { try { val j = JSONObject(it); j.keys().forEach { k -> put(k.toInt(), j.getString(k)) } } catch (e: Exception) {} }
        }
    }
    val marked = remember { mutableStateListOf<Int>() }
    var idx by rememberSaveable { mutableIntStateOf(0) }
    val endAt = remember { System.currentTimeMillis() + att.optInt("remaining_sec") * 1000L }
    var left by remember { mutableLongStateOf(att.optInt("remaining_sec").toLong()) }
    var confirm by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var palette by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save() { val j = JSONObject(); answers.forEach { (k, v) -> j.put(k.toString(), v) }; Session.put(key, j.toString()) }
    fun submit() {
        if (submitting) return
        submitting = true; confirm = false; err = null
        scope.launch {
            try {
                val j = JSONObject(); answers.forEach { (k, v) -> j.put(k.toString(), v) }
                val r = Api.post("test_submit", JSONObject().put("attempt", aid).put("answers", j))
                Session.put(key, null)
                app.nav.navigate("result/${r.optInt("attempt_id", aid)}") { popUpTo("test/{id}") { inclusive = false } ; launchSingleTop = true }
            } catch (e: ApiException) { err = e.message; submitting = false }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            left = ((endAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            if (left <= 0) { submit(); break }
            delay(500)
        }
    }
    BackHandler { leave = true }

    if (qs.isEmpty()) { ErrorBox("Questions are not added to this test yet.") { app.back() }; return }
    val q = qs[idx.coerceIn(0, qs.lastIndex)]
    val qid = q.optInt("id")
    val low = left <= 60
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        Surface(color = Pa.Coral, shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { leave = true }, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.16f))) { Icon(Icons.Filled.Close, "Leave", tint = Color.White) }
                    Spacer(Modifier.width(10.dp))
                    Text(att.s("title") ?: "", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Row(Modifier.clip(RoundedCornerShape(99.dp)).background(if (low) Pa.Ink else Color.White).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, null, tint = if (low) Pa.Saffron else Pa.Coral, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("%d:%02d".format(left / 60, left % 60), color = if (low) Pa.Saffron else Pa.Ink, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                BarProgress(answers.size * 100 / qs.size, Pa.Saffron, 6.dp, Color.White.copy(alpha = 0.25f))
                Text("${answers.size} of ${qs.size} answered", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("Question ${idx + 1} / ${qs.size}", Pa.IndigoSoft, Pa.Indigo)
                Spacer(Modifier.width(8.dp))
                Pill("+${marks(q.d("marks"))}" + (if (q.d("negative") > 0) "  −${marks(q.d("negative"))}" else ""), Pa.Soft, Pa.Muted)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { if (marked.contains(qid)) marked.remove(qid) else marked.add(qid) }) {
                    Icon(if (marked.contains(qid)) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "Mark for review", tint = Pa.Amber)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(q.s("text") ?: "", fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = Pa.Ink)
            Spacer(Modifier.height(18.dp))
            q.a("options").objs().forEach { o ->
                val k = o.s("key") ?: ""; val on = answers[qid] == k
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (on) Pa.IndigoSoft else Color.White).border(2.dp, if (on) Pa.Indigo else Pa.Line, RoundedCornerShape(16.dp))
                        .clickable { if (on) answers.remove(qid) else answers[qid] = k; save() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) Pa.Indigo else Pa.Soft), contentAlignment = Alignment.Center) {
                        Text(k, color = if (on) Color.White else Pa.Muted, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(o.s("text") ?: "", color = Pa.Ink, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                }
            }
            if (answers.containsKey(qid)) TextButton(onClick = { answers.remove(qid); save() }) { Text("Clear answer", color = Pa.Muted) }
            err?.let { Notice(it, Pa.CoralSoft, Pa.CoralDark) }
        }
        Row(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { palette = true }, modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(Pa.Soft)) { Icon(Icons.Filled.GridView, "All questions", tint = Pa.Indigo) }
            OutlineButton("Prev", { if (idx > 0) idx-- }, Modifier.weight(1f), enabled = idx > 0)
            if (idx < qs.lastIndex) Button(onClick = { idx++ }, modifier = Modifier.weight(1.3f).heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) { Text("Next", fontWeight = FontWeight.Bold) }
            else Button(onClick = { confirm = true }, modifier = Modifier.weight(1.3f).heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Pa.Coral)) {
                if (submitting) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp)) else Text("Submit", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (palette) ModalBottomSheet(onDismissRequest = { palette = false }, containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
            Text("All questions", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                Legend(Pa.Indigo, "Answered"); Legend(Pa.Amber, "Marked"); Legend(Pa.Line, "Not answered")
            }
            LazyVerticalGrid(GridCells.Adaptive(52.dp), modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(qs) { i, x ->
                    val xid = x.optInt("id")
                    val bg = when { marked.contains(xid) -> Pa.Amber; answers.containsKey(xid) -> Pa.Indigo; else -> Pa.Soft }
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(bg).then(if (i == idx) Modifier.border(2.dp, Pa.Coral, RoundedCornerShape(14.dp)) else Modifier)
                        .clickable { idx = i; palette = false }, contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = if (bg == Pa.Soft) Pa.Ink else Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            BigButton("Submit test", { palette = false; confirm = true }, color = Pa.Coral)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = Color.White,
        title = { Text("Submit test?") },
        text = { Text("You answered ${answers.size} of ${qs.size} questions." + (if (answers.size < qs.size) " ${qs.size - answers.size} are still unanswered." else "") + " You cannot change answers after submitting.") },
        confirmButton = { Button(onClick = { submit() }, colors = ButtonDefaults.buttonColors(containerColor = Pa.Coral)) { Text("Submit") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep going", color = Pa.Indigo) } })
    if (leave) AlertDialog(onDismissRequest = { leave = false }, containerColor = Color.White,
        title = { Text("Leave the test?") },
        text = { Text("The timer keeps running. Your answers are saved on this phone and you can resume until time runs out.") },
        confirmButton = { TextButton(onClick = { leave = false; app.back() }) { Text("Leave", color = Pa.CoralDark) } },
        dismissButton = { Button(onClick = { leave = false }, colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) { Text("Stay") } })
}

@Composable
private fun Legend(c: Color, t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(c)); Spacer(Modifier.width(5.dp)); Text(t, fontSize = 12.sp, color = Pa.Muted) }
}

/* ======================= RESULT ======================= */
@Composable
fun ResultScreen(app: AppState, attempt: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("result", attempt) { Api.get("result", mapOf("attempt" to attempt)) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Result", { app.back() }, color = Pa.Indigo)
        LoadView(l) { d ->
            val r = d.o("result") ?: JSONObject()
            val review = d.a("review").objs()
            val pct = r.optInt("pct")
            val shown = review.filter {
                when (filter) { 1 -> it.b("is_correct"); 2 -> it.s("chosen") != null && !it.b("is_correct"); 3 -> it.s("chosen") == null; else -> true }
            }
            LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    PaCard(color = Pa.Indigo) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProgressRing(pct, 104.dp, 10.dp, Pa.Saffron, Color.White.copy(alpha = 0.2f), Color.White, "score")
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(when { pct >= 80 -> "Excellent! 🏆"; pct >= 60 -> "Great job! 🎉"; pct >= 40 -> "Good effort 👍"; else -> "Keep practising 💪" }, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                                Text(r.s("title") ?: "", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(8.dp))
                                Text("${marks(r.d("score"))} / ${marks(r.d("total"))} marks", color = Pa.Saffron, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("${r.optInt("correct")}", "Correct", Pa.Teal, Modifier.weight(1f))
                        StatTile("${r.optInt("wrong")}", "Wrong", Pa.Coral, Modifier.weight(1f))
                        StatTile("${r.optInt("skipped")}", "Skipped", Pa.Muted, Modifier.weight(1f))
                        StatTile("#${r.optInt("rank")}", "of ${r.optInt("players")}", Pa.Amber, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineButton("Retry", { app.nav.navigate("test/${r.optInt("test_id")}") { popUpTo("result/{id}") { inclusive = true } } }, Modifier.weight(1f), icon = Icons.Filled.Replay)
                        r.i("lecture_id")?.let { lid -> OutlineButton("Lecture", { app.go("lecture/$lid") }, Modifier.weight(1f), icon = Icons.Filled.PlayCircle) }
                    }
                }
                item {
                    SectionHeader("Review answers")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(listOf("All", "Correct", "Wrong", "Skipped")) { i, t ->
                            FilterChip(filter == i, { filter = i }, { Text(t) }, shape = RoundedCornerShape(99.dp),
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pa.Indigo, selectedLabelColor = Color.White, containerColor = Color.White))
                        }
                    }
                }
                if (shown.isEmpty()) item { Text("Nothing here.", color = Pa.Muted, modifier = Modifier.padding(8.dp)) }
                items(shown) { q -> ReviewCard(review.indexOf(q) + 1, q) }
            }
        }
    }
}

@Composable
private fun ReviewCard(n: Int, q: JSONObject) {
    val chosen = q.s("chosen"); val correct = q.s("correct")
    PaCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Q$n", color = Pa.Indigo, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            when {
                chosen == null -> Pill("Skipped", Pa.Soft, Pa.Muted)
                q.b("is_correct") -> Pill("Correct +${marks(q.d("marks_awarded"))}", Pa.TealSoft, Pa.TealDark)
                else -> Pill("Wrong ${marks(q.d("marks_awarded"))}", Pa.CoralSoft, Pa.CoralDark)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(q.s("text") ?: "", fontWeight = FontWeight.SemiBold, color = Pa.Ink, fontSize = 15.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        q.a("options").objs().forEach { o ->
            val k = o.s("key")
            val isC = k == correct; val isMine = k == chosen
            val bg = when { isC -> Pa.TealSoft; isMine -> Pa.CoralSoft; else -> Color.Transparent }
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(bg)
                .border(1.dp, if (isC || isMine) Color.Transparent else Pa.Line, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$k.", fontWeight = FontWeight.ExtraBold, color = if (isC) Pa.TealDark else if (isMine) Pa.CoralDark else Pa.Muted)
                Spacer(Modifier.width(8.dp))
                Text(o.s("text") ?: "", color = Pa.Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (isC) Icon(Icons.Filled.CheckCircle, "Correct answer", tint = Pa.Teal, modifier = Modifier.size(18.dp))
                else if (isMine) Icon(Icons.Filled.Cancel, "Your answer", tint = Pa.Coral, modifier = Modifier.size(18.dp))
            }
        }
        q.s("explanation")?.let {
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pa.SaffronSoft).padding(12.dp)) {
                Text("Explanation", color = Pa.SaffronText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(it, color = Pa.Ink, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
fun ResultsListScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("results") { Api.get("results") }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("My results", { app.back() }, color = Pa.Amber)
        LoadView(l) { d ->
            val rs = d.a("results").objs()
            if (rs.isEmpty()) EmptyBox(Icons.Filled.Leaderboard, "No results yet", "Take a mock test and your scores will appear here.")
            else LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(rs) { r -> ResultRow(r) { app.go("result/${r.optInt("attempt_id")}") } }
            }
        }
    }
}
