package com.postalachievers.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import kotlinx.coroutines.launch
import org.json.JSONObject

/* ======================= COURSES ======================= */
@Composable
fun CoursesScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("courses") { Api.get("courses") }
    RefreshOnResume(l)
    var cat by remember { mutableStateOf<String?>(null) }
    var howTo by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Courses", subtitle = "Expert batches for every postal exam", color = Pa.Indigo)
        LoadView(l) { d ->
            val all = d.a("courses").objs()
            val cats = all.mapNotNull { it.s("category") }.distinct()
            val list = all.filter { cat == null || it.s("category") == cat }
            LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (cats.size > 1) item {
                    Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(cat == null, { cat = null }, { Text("All") }, shape = RoundedCornerShape(99.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pa.Indigo, selectedLabelColor = Color.White, containerColor = Color.White))
                        cats.forEach { c -> FilterChip(cat == c, { cat = c }, { Text(c) }, shape = RoundedCornerShape(99.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Pa.Indigo, selectedLabelColor = Color.White, containerColor = Color.White)) }
                    }
                }
                if (list.isEmpty()) item { EmptyBox(Icons.Filled.School, "No courses right now", "New batches are added regularly. Check back soon.") }
                items(list) { c ->
                    val open = { app.go("course/${c.optInt("id")}") }
                    CourseCard(c, onEnroll = { if (c.d("price") > 0) howTo = true else open() }, onClick = open)
                }
            }
        }
    }
    if (howTo) EnrollInfoDialog { howTo = false }
}

@Composable
fun Modifier.horizontalScrollCompat(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))

@Composable
private fun CourseCard(c: JSONObject, onEnroll: () -> Unit, onClick: () -> Unit) {
    PaCard(padding = 0.dp, onClick = onClick) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            NetImage(c.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = c.s("title") ?: "PA")
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.b("featured")) Pill("★ Bestseller", Pa.Saffron, Pa.Ink)
                if (c.b("owned")) Pill("Enrolled", Pa.Teal, Color.White)
                if (c.b("coming_soon")) Pill("Coming soon", Pa.Ink, Color.White)
            }
        }
        Column(Modifier.padding(14.dp)) {
            c.s("category")?.let { Text(it.uppercase(), color = Pa.Indigo, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, letterSpacing = 0.8.sp) }
            Text(c.s("title") ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            c.s("short_desc")?.let { Text(it, color = Pa.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                c.s("duration")?.let { Meta(Icons.Filled.Schedule, it) }
                c.s("language")?.let { Meta(Icons.Filled.Translate, it) }
            }
            c.s("validity")?.let { Box(Modifier.padding(top = 4.dp)) { Meta(Icons.Filled.HourglassBottom, it) } }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { if (c.b("coming_soon")) Text(c.s("launch_text") ?: "Launching soon", color = Pa.SaffronText, fontWeight = FontWeight.Bold) else Text(if (c.b("owned")) "Start learning" else if (c.d("price") <= 0) "Free course" else "View details", color = Pa.Indigo, fontWeight = FontWeight.Bold) }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Pa.Indigo)
            }
            if (!c.b("owned") && !c.b("coming_soon")) {
                Spacer(Modifier.height(12.dp))
                BigButton("Enroll Now", onEnroll, color = Pa.Coral)
            }
        }
    }
}

/* ======================= COURSE DETAIL ======================= */
@Composable
fun CourseDetailScreen(app: AppState, id: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("course", id) { Api.get("course", mapOf("id" to id)) }
    RefreshOnResume(l)
    var howTo by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        when (val s = l.state) {
            Load.Loading -> { TopBar("Course", { app.back() }); LoadingBox() }
            is Load.Err -> { TopBar("Course", { app.back() }); ErrorBox(s.e.message) { l.reload() } }
            is Load.Ok -> {
                val c = s.v.o("course") ?: JSONObject()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                        NetImage(c.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = c.s("title") ?: "PA")
                        Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))))
                        IconButton(onClick = { app.back() }, modifier = Modifier.statusBarsPadding().padding(10.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.25f))) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                        }
                    }
                    Column(Modifier.offset(y = (-24).dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Pa.Mist).padding(18.dp)) {
                        c.s("category")?.let { Pill(it, Pa.IndigoSoft, Pa.Indigo) }
                        Spacer(Modifier.height(8.dp))
                        Text(c.s("title") ?: "", style = MaterialTheme.typography.headlineSmall)
                        c.s("short_desc")?.let { Text(it, color = Pa.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                            c.s("duration")?.let { Meta(Icons.Filled.Schedule, it) }
                            c.s("language")?.let { Meta(Icons.Filled.Translate, it) }
                        }
                        c.s("validity")?.let { Spacer(Modifier.height(10.dp)); Pill(it, Pa.IndigoSoft, Pa.Indigo, icon = Icons.Filled.HourglassBottom) }
                        val feats = c.a("features").strings()
                        if (feats.isNotEmpty()) {
                            SectionHeader("What you get")
                            PaCard {
                                feats.forEach { f ->
                                    Row(Modifier.padding(vertical = 5.dp)) {
                                        Icon(Icons.Filled.CheckCircle, null, tint = Pa.Teal, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(f, fontSize = 14.5.sp, color = Pa.Ink)
                                    }
                                }
                            }
                        }
                        c.s("description")?.let { desc ->
                            SectionHeader("About the course")
                            PaCard { Text(desc.replace(Regex("<[^>]+>"), "").trim(), color = Pa.Ink, fontSize = 14.5.sp, lineHeight = 22.sp) }
                        }
                        err?.let { Spacer(Modifier.height(10.dp)); Notice(it, Pa.CoralSoft, Pa.CoralDark) }
                        Spacer(Modifier.height(20.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(16.dp)) {
                    when {
                        c.b("owned") -> BigButton("Go to My batches", { app.tab("home") }, color = Pa.Teal)
                        c.b("coming_soon") -> BigButton(c.s("launch_text") ?: "Coming soon", {}, enabled = false)
                        else -> BigButton("Enroll Now", {
                            if (c.d("price") > 0) howTo = true
                            else {
                                busy = true; err = null
                                scope.launch {
                                    try { if (enrolFree(id)) l.reload() else howTo = true }
                                    catch (e: ApiException) { err = e.message } finally { busy = false }
                                }
                            }
                        }, color = Pa.Coral, loading = busy)
                    }
                }
            }
        }
    }
    if (howTo) EnrollInfoDialog { howTo = false }
}

/** Nothing is sold inside the app: plain information only, no link (Google Play Payments policy). */
@Composable
private fun EnrollInfoDialog(onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, containerColor = Color.White,
        title = { Text("Course mein enroll kaise karein?") },
        text = { Text("Ye course lene ke liye hamari website postalachievers.in par jaayein aur isi account se login karein. Enroll hone ke baad course yahan app mein dikhega.") },
        confirmButton = { Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) { Text("Theek hai") } })
}

/**
 * Enrols in a free course. The cart is shared with the website, so when it also holds paid courses
 * no order is made here and the caller shows the website information instead.
 */
private suspend fun enrolFree(id: Int): Boolean {
    val cart = Api.post("cart_add", JSONObject().put("course_id", id))
    if (cart.d("total") > 0) {
        Api.post("cart_remove", JSONObject().put("course_id", id))
        return false
    }
    return Api.post("checkout", JSONObject()).b("free")
}
