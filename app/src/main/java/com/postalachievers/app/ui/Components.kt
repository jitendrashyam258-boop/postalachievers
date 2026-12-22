package com.postalachievers.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.postalachievers.app.Api
import com.postalachievers.app.ApiException

/* ---------------- loading helper ---------------- */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val v: T) : Load<T>
    data class Err(val e: ApiException) : Load<Nothing>
}

class Loader<T>(val state: Load<T>, val reload: () -> Unit)

@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> T): Loader<T> {
    var nonce by remember { mutableIntStateOf(0) }
    var state by remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(*keys, nonce) {
        if (state !is Load.Ok) state = Load.Loading
        val next: Load<T> = try { Load.Ok(block()) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: ApiException) { Load.Err(e) } catch (e: Exception) { Load.Err(ApiException("error", "Something went wrong. Please try again.")) }
        // A failed background refresh keeps what is already on screen.
        if (next is Load.Ok || state !is Load.Ok) state = next
    }
    return Loader(state) { nonce++ }
}

/** Reloads when the student comes back to the app, so a newly added course shows at once. */
@Composable
fun RefreshOnResume(l: Loader<*>) {
    var first by remember { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (first) first = false else l.reload()
    }
}

@Composable
fun <T> LoadView(l: Loader<T>, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    when (val s = l.state) {
        is Load.Loading -> LoadingBox(modifier)
        is Load.Err -> ErrorBox(s.e.message, modifier) { l.reload() }
        is Load.Ok -> content(s.v)
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Pa.Indigo, strokeWidth = 3.dp)
    }
}

@Composable
fun ErrorBox(msg: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Pa.CoralSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.CloudOff, null, tint = Pa.CoralDark, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(msg, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = Pa.Ink)
        Spacer(Modifier.height(18.dp))
        Button(onClick = onRetry, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Pa.Indigo)) {
            Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Try again")
        }
    }
}

@Composable
fun EmptyBox(icon: ImageVector, title: String, msg: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(68.dp).clip(CircleShape).background(Pa.IndigoSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Pa.Indigo, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(msg, style = MaterialTheme.typography.bodyMedium, color = Pa.Muted, textAlign = TextAlign.Center)
    }
}

/* ---------------- headers ---------------- */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, subtitle: String? = null, color: Color = Pa.Indigo, actions: @Composable RowScope.() -> Unit = {}) {
    Surface(color = color, shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 10.dp).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.16f))) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Spacer(Modifier.width(10.dp))
            } else Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) Text(action, color = Pa.Indigo, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(6.dp))
    }
}

/* ---------------- building blocks ---------------- */
@Composable
fun PaCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = Color.White, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().shadow(6.dp, shape, ambientColor = Pa.Ink.copy(alpha = 0.06f), spotColor = Pa.Ink.copy(alpha = 0.08f))
            .clip(shape).background(color).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding),
        content = content
    )
}

@Composable
fun Pill(text: String, bg: Color = Pa.IndigoSoft, fg: Color = Pa.Indigo, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(modifier.clip(RoundedCornerShape(99.dp)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Pa.Indigo, textColor: Color = Color.White,
              enabled: Boolean = true, loading: Boolean = false, icon: ImageVector? = null) {
    Button(
        onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor, disabledContainerColor = color.copy(alpha = 0.45f), disabledContentColor = textColor.copy(alpha = 0.8f)),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
    ) {
        if (loading) CircularProgressIndicator(color = textColor, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        else {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Pa.Indigo, icon: ImageVector? = null, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(2.dp, Pa.Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = color)
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun ProgressRing(pct: Int, size: Dp, stroke: Dp = 8.dp, color: Color = Pa.Indigo, track: Color = Pa.Line, textColor: Color = Pa.Ink, label: String? = null) {
    val target = (pct.coerceIn(0, 100)) / 100f
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val p by animateFloatAsState(if (started) target else 0f, tween(1100), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val d = this.size.minDimension - s
            val tl = Offset(s / 2, s / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
            drawArc(color, -90f, 360f * p, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$pct%", color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = (size.value / 4.6f).sp)
            if (label != null) Text(label, color = textColor.copy(alpha = 0.7f), fontSize = (size.value / 10f).sp)
        }
    }
}

@Composable
fun BarProgress(pct: Int, color: Color = Pa.Indigo, height: Dp = 8.dp, track: Color = Pa.Line) {
    val p by animateFloatAsState((pct.coerceIn(0, 100)) / 100f, tween(900), label = "bar")
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(99.dp)).background(track)) {
        Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(RoundedCornerShape(99.dp)).background(color))
    }
}

@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, placeholderText: String = "") {
    if (url.isNullOrBlank()) {
        Box(modifier.background(Pa.Indigo), contentAlignment = Alignment.BottomStart) {
            Box(Modifier.align(Alignment.TopEnd).offset(30.dp, (-30).dp).size(120.dp).clip(CircleShape).background(Pa.Saffron))
            Text(placeholderText.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, modifier = Modifier.padding(16.dp))
        }
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).addHeader("User-Agent", Api.userAgent).build(),
            contentDescription = null, contentScale = contentScale, modifier = modifier.background(Pa.Soft)
        )
    }
}

@Composable
fun StatTile(value: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.shadow(4.dp, RoundedCornerShape(18.dp), ambientColor = Pa.Ink.copy(alpha = 0.05f), spotColor = Pa.Ink.copy(alpha = 0.06f))
            .clip(RoundedCornerShape(18.dp)).background(Color.White)
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(accent))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Pa.Ink, maxLines = 1)
            Text(label, fontSize = 12.sp, color = Pa.Muted, maxLines = 1)
        }
    }
}

fun money(v: Double): String = if (v % 1.0 == 0.0) "₹" + "%,d".format(v.toLong()) else "₹" + "%,.2f".format(v)
fun marks(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')
