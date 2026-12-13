package com.postalachievers.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.postalachievers.app.*
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
private fun PriceLine(c: JSONObject, big: Boolean = false) {
    val price = c.d("price"); val mrp = c.d("mrp")
    Row(verticalAlignment = Alignment.Bottom) {
        Text(if (price <= 0) "Free" else money(price), color = Pa.Ink, fontWeight = FontWeight.ExtraBold, fontSize = if (big) 26.sp else 18.sp)
        if (mrp > price) {
            Spacer(Modifier.width(6.dp))
            Text(money(mrp), color = Pa.Muted, fontSize = if (big) 15.sp else 13.sp, textDecoration = TextDecoration.LineThrough)
            Spacer(Modifier.width(6.dp))
            Text("${c.optInt("off_pct")}% off", color = Pa.TealDark, fontWeight = FontWeight.Bold, fontSize = if (big) 14.sp else 12.sp)
        }
    }
}

@Composable
private fun CartButton(app: AppState, count: Int) {
    BadgedBox(badge = { if (count > 0) Badge(containerColor = Pa.Saffron, contentColor = Pa.Ink) { Text("$count") } }, modifier = Modifier.padding(end = 6.dp)) {
        IconButton(onClick = { app.go("cart") }) { Icon(Icons.Filled.ShoppingCart, "Cart", tint = Color.White) }
    }
}

/* ======================= COURSES ======================= */
@Composable
fun CoursesScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("courses") { Api.get("courses") }
    var cat by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Courses", subtitle = "Expert batches for every postal exam", color = Pa.Indigo) {
            CartButton(app, (l.state as? Load.Ok)?.v?.optInt("cart_count") ?: 0)
        }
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
                items(list) { c -> CourseCard(c) { app.go("course/${c.optInt("id")}") } }
            }
        }
    }
}

@Composable
fun Modifier.horizontalScrollCompat(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))

@Composable
private fun CourseCard(c: JSONObject, onClick: () -> Unit) {
    PaCard(padding = 0.dp, onClick = onClick) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            NetImage(c.s("thumbnail"), Modifier.fillMaxSize(), placeholderText = c.s("title") ?: "PA")
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.b("featured")) Pill("★ Bestseller", Pa.Saffron, Pa.Ink)
                if (c.b("owned")) Pill("Enrolled", Pa.Teal, Color.White)
                if (c.b("coming_soon")) Pill("Coming soon", Pa.Ink, Color.White)
            }
            c.s("offer")?.let { Text(it, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Pa.Coral).padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
                Box(Modifier.weight(1f)) { if (c.b("coming_soon")) Text(c.s("launch_text") ?: "Launching soon", color = Pa.SaffronText, fontWeight = FontWeight.Bold) else PriceLine(c) }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Pa.Indigo)
            }
        }
    }
}

/* ======================= COURSE DETAIL ======================= */
@Composable
fun CourseDetailScreen(app: AppState, id: Int) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    val l = rememberLoad("course", id) { Api.get("course", mapOf("id" to id)) }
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
                        c.s("offer")?.let { Spacer(Modifier.height(12.dp)); Notice("🎁 $it", Pa.CoralSoft, Pa.CoralDark) }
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
                Row(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { if (!c.b("coming_soon")) PriceLine(c) }
                    val modifier = Modifier.width(190.dp)
                    when {
                        c.b("owned") -> BigButton("Go to My batches", { app.tab("home") }, modifier, color = Pa.Teal)
                        c.b("coming_soon") -> BigButton(c.s("launch_text") ?: "Coming soon", {}, modifier, enabled = false)
                        c.b("in_cart") -> BigButton("Go to cart", { app.go("cart") }, modifier, color = Pa.Indigo, icon = Icons.Filled.ShoppingCart)
                        else -> BigButton(if (c.d("price") <= 0) "Enrol free" else "Buy now", {
                            busy = true; err = null
                            scope.launch {
                                try { Api.post("cart_add", JSONObject().put("course_id", id)); app.go("cart") }
                                catch (e: ApiException) { err = e.message } finally { busy = false }
                            }
                        }, modifier, color = Pa.Coral, loading = busy)
                    }
                }
            }
        }
    }
}

/* ======================= CART + CHECKOUT ======================= */
@Composable
fun CartScreen(app: AppState) {
    LaunchedEffect(Unit) { app.activity.lightStatusIcons(true) }
    var applied by remember { mutableStateOf("") }
    var couponInput by remember { mutableStateOf("") }
    var nonce by remember { mutableIntStateOf(0) }
    val l = rememberLoad("cart", applied, nonce) { Api.get("cart", if (applied.isNotBlank()) mapOf("coupon" to applied) else emptyMap()) }
    val scope = rememberCoroutineScope()
    var paying by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        PaymentBus.flow.collect { r ->
            when (r) {
                is PayResult.Success -> try {
                    val v = Api.post("checkout_verify", JSONObject().put("razorpay_order_id", r.orderId).put("razorpay_payment_id", r.paymentId).put("razorpay_signature", r.signature))
                    success = v.s("message") ?: "Payment successful!"
                } catch (e: ApiException) { err = e.message } finally { paying = false }
                is PayResult.Failure -> { err = r.message; paying = false
                    try { if (Api.post("orders_sync").optInt("confirmed") > 0) success = "Payment confirmed! Your course is now in My batches." } catch (e: Exception) {} }
            }
        }
    }

    fun pay() {
        paying = true; err = null
        scope.launch {
            try {
                val o = Api.post("checkout", JSONObject().put("coupon", applied))
                if (o.b("free")) { success = o.s("message"); paying = false }
                else app.activity.openCheckout(o)
            } catch (e: ApiException) { err = e.message; paying = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Pa.Mist)) {
        TopBar("Your cart", { app.back() })
        if (success != null) {
            Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(96.dp).clip(CircleShape).background(Pa.TealSoft), contentAlignment = Alignment.Center) { Icon(Icons.Filled.CheckCircle, null, tint = Pa.Teal, modifier = Modifier.size(56.dp)) }
                Spacer(Modifier.height(18.dp))
                Text("You're enrolled! 🎉", style = MaterialTheme.typography.headlineSmall)
                Text(success!!, color = Pa.Muted, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(24.dp))
                BigButton("Start learning", { app.nav.navigate("home") { popUpTo(0) { inclusive = true } } }, color = Pa.Indigo)
            }
            return@Column
        }
        LoadView(l) { d ->
            val list = d.a("items").objs()
            if (list.isEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    EmptyBox(Icons.Filled.ShoppingCart, "Your cart is empty", "Pick a course to start your preparation.")
                    BigButton("Browse courses", { app.tab("courses") })
                }
                return@LoadView
            }
            Column(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list) { it2 ->
                        PaCard(padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NetImage(it2.s("thumbnail"), Modifier.size(84.dp, 56.dp).clip(RoundedCornerShape(12.dp)), placeholderText = it2.s("title") ?: "")
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(it2.s("title") ?: "", style = CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(money(it2.d("pay")), fontWeight = FontWeight.ExtraBold, color = Pa.Ink)
                                        if (it2.d("mrp") > it2.d("pay")) { Spacer(Modifier.width(6.dp)); Text(money(it2.d("mrp")), color = Pa.Muted, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough) }
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch { try { Api.post("cart_remove", JSONObject().put("course_id", it2.optInt("course_id"))); nonce++ } catch (e: ApiException) { err = e.message } }
                                }) { Icon(Icons.Filled.DeleteOutline, "Remove", tint = Pa.CoralDark) }
                            }
                        }
                    }
                    item {
                        PaCard {
                            Text("Have a coupon?", style = CardTitle)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(couponInput, { couponInput = it.uppercase().trim() }, placeholder = { Text("Enter code") }, singleLine = true,
                                    shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pa.Indigo, unfocusedBorderColor = Pa.Line))
                                Spacer(Modifier.width(8.dp))
                                if (applied.isNotBlank() && d.s("coupon") != null) TextButton(onClick = { applied = ""; couponInput = "" }) { Text("Remove", color = Pa.CoralDark, fontWeight = FontWeight.Bold) }
                                else Button(onClick = { applied = couponInput }, enabled = couponInput.isNotBlank(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Pa.Ink),
                                    modifier = Modifier.heightIn(min = 54.dp)) { Text("Apply", fontWeight = FontWeight.Bold) }
                            }
                            d.s("coupon")?.let { Text("✓ Coupon $it applied", color = Pa.TealDark, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                            d.s("coupon_error")?.let { Text(it, color = Pa.CoralDark, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                        }
                    }
                    item {
                        PaCard {
                            SumRow("Price", money(d.d("mrp_total")))
                            if (d.d("mrp_total") > d.d("subtotal")) SumRow("Discount", "− " + money(d.d("mrp_total") - d.d("subtotal")), Pa.TealDark)
                            if (d.d("coupon_discount") > 0) SumRow("Coupon", "− " + money(d.d("coupon_discount")), Pa.TealDark)
                            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Pa.Line)
                            SumRow("Total", money(d.d("total")), Pa.Ink, true)
                        }
                    }
                    err?.let { item { Notice(it, Pa.CoralSoft, Pa.CoralDark) } }
                }
                Column(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(16.dp)) {
                    BigButton(if (d.d("total") <= 0) "Enrol now" else "Pay ${money(d.d("total"))}", { pay() }, color = Pa.Coral, loading = paying, icon = Icons.Filled.Lock)
                    Text("Secure payment by Razorpay · UPI, cards, net banking", color = Pa.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun SumRow(label: String, value: String, color: Color = Pa.Muted, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = if (bold) Pa.Ink else Pa.Muted, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Normal, fontSize = if (bold) 17.sp else 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = if (bold) 17.sp else 14.sp)
    }
}
