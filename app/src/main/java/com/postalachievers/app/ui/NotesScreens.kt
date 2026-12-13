package com.postalachievers.app.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun NotesLibraryScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("notes") { Api.get("notes") }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Notes library", { app.back() }, color = Pa.TealDark)
        LoadView(l) { d ->
            val groups = d.a("groups").objs()
            if (groups.isEmpty()) EmptyBox(Icons.Filled.Description, "No notes yet", "PDF notes added to your lectures will appear here.")
            else LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                groups.forEach { g ->
                    item { SectionHeader(g.s("course") ?: g.s("batch") ?: "") }
                    items(g.a("items").objs()) { n ->
                        PaCard(onClick = { app.go("notes/${n.optInt("lecture_id")}") }, padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(Pa.TealSoft), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PictureAsPdf, null, tint = Pa.TealDark) }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(n.s("title") ?: "", style = CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(n.s("subject"), n.s("lecture")).joinToString(" · "), color = Pa.Muted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Filled.ChevronRight, null, tint = Pa.Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Opened PDF kept only in app-private storage while it is on screen. */
private class PdfDoc(val file: File, val fd: ParcelFileDescriptor, val renderer: PdfRenderer, val bytes: ByteArray) {
    val lock = Mutex()
    fun close() { try { renderer.close() } catch (e: Exception) {}; try { fd.close() } catch (e: Exception) {}; file.delete() }
}

@Composable
fun NotesViewerScreen(app: AppState, lectureId: Int) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    var wm by remember { mutableStateOf<NotesWm?>(null) }
    LaunchedEffect(Unit) { wm = NotesWatermark.load(app.config) }
    val l = rememberLoad("pdf", lectureId) {
        val bytes = Api.bytes("notes_pdf", mapOf("id" to lectureId))
        withContext(Dispatchers.IO) {
            val dir = File(ctx.noBackupFilesDir, "notes").apply { mkdirs() }
            val f = File(dir, "n_${System.nanoTime()}.pdf")
            f.writeBytes(bytes)
            val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            try { PdfDoc(f, fd, PdfRenderer(fd), bytes) } catch (e: Exception) { fd.close(); f.delete(); throw ApiException("bad_pdf", "This notes file could not be opened.") }
        }
    }
    val doc = (l.state as? Load.Ok)?.v
    DisposableEffect(doc) { onDispose { doc?.close() } }

    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var saving by remember { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val d = doc; val w = wm
        if (uri == null || d == null || w == null) return@rememberLauncherForActivityResult
        saving = true
        scope.launch {
            val msg = try {
                ctx.contentResolver.openOutputStream(uri)?.use { NotesWatermark.export(ctx, d.bytes, w, it) } ?: throw Exception()
                "Notes saved with the Postal Achievers watermark ✓"
            } catch (e: Throwable) { "Could not save the notes. Please try again." }
            saving = false
            snack.showSnackbar(msg)
        }
    }

    var zoom by remember { mutableIntStateOf(0) }
    val zooms = listOf(1f, 1.5f, 2f, 3f)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Color(0xFF2B2940))) {
        TopBar("Notes", { app.back() }, subtitle = doc?.let { "${it.renderer.pageCount} pages" }, color = Pa.TealDark) {
            if (doc != null) {
                if (wm?.download == true) IconButton(onClick = { if (!saving) saver.launch("Postal-Achievers-notes-$lectureId.pdf") }) {
                    if (saving) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    else Icon(Icons.Filled.Download, "Download notes", tint = Color.White)
                }
                IconButton(onClick = { if (zoom > 0) zoom-- }, enabled = zoom > 0) { Icon(Icons.Filled.ZoomOut, "Zoom out", tint = Color.White.copy(alpha = if (zoom > 0) 1f else 0.4f)) }
                IconButton(onClick = { if (zoom < zooms.lastIndex) zoom++ }, enabled = zoom < zooms.lastIndex) { Icon(Icons.Filled.ZoomIn, "Zoom in", tint = Color.White.copy(alpha = if (zoom < zooms.lastIndex) 1f else 0.4f)) }
            }
        }
        val w = wm
        when (val s = l.state) {
            Load.Loading -> LoadingBox()
            is Load.Err -> Box(Modifier.background(Pa.Mist)) { ErrorBox(s.e.message) { l.reload() } }
            is Load.Ok -> if (w == null) LoadingBox() else {
                val d = s.v
                val scale = zooms[zoom]
                BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                    val pageWidth = maxWidth * scale
                    val widthPx = with(LocalDensity.current) { pageWidth.toPx().toInt() }
                    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                        LazyColumn(Modifier.width(pageWidth).fillMaxHeight(), contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(d.renderer.pageCount) { i -> PdfPage(d, i, widthPx, w) }
                        }
                    }
                }
            }
        }
    }
    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
    }
}

@Composable
private fun PdfPage(doc: PdfDoc, index: Int, widthPx: Int, wm: NotesWm) {
    val bmp by produceState<Bitmap?>(null, doc, index, widthPx) {
        value = withContext(Dispatchers.IO) {
            doc.lock.withLock {
                try {
                    doc.renderer.openPage(index).use { p ->
                        val w = widthPx.coerceIn(600, 1800)
                        val h = (w.toFloat() * p.height / p.width).toInt()
                        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        NotesWatermark.stamp(b, wm)
                        b
                    }
                } catch (e: Exception) { null }
            }
        }
    }
    val b = bmp
    if (b == null) Box(Modifier.fillMaxWidth().aspectRatio(0.707f).clip(RoundedCornerShape(6.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Pa.Teal, strokeWidth = 3.dp)
    } else {
        Image(b.asImageBitmap(), "Page ${index + 1}", contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height).clip(RoundedCornerShape(6.dp)).background(Color.White))
    }
}
