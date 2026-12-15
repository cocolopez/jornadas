package com.perez.jornadas

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val AR = Locale("es", "AR")
private val palette = listOf(
    Color(0xFF5B6CE0), Color(0xFFE8654B), Color(0xFFE2A12B),
    Color(0xFF3DAA6D), Color(0xFFC65BA8), Color(0xFF3BA3D9)
)
private val DOW = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
private fun colorOf(i: Int) = palette[i % palette.size]
private fun money(d: Double): String = NumberFormat.getCurrencyInstance(AR).format(d)
private fun moneyShort(d: Double): String =
    NumberFormat.getCurrencyInstance(AR).apply { maximumFractionDigits = 0; minimumFractionDigits = 0 }.format(d)
private fun String.toAmount(): Double? = trim().replace(',', '.').toDoubleOrNull()
private fun fmtInput(d: Double): String = when {
    d == 0.0 -> ""
    d % 1.0 == 0.0 -> d.toLong().toString()
    else -> d.toString()
}
private fun fmtMult(m: Double): String = if (m % 1.0 == 0.0) m.toLong().toString() else m.toString().replace('.', ',')
private fun specialDateText(s: SpecialDay): String {
    val mn = java.time.Month.of(s.month).getDisplayName(TextStyle.FULL, AR)
    return "${s.day} de $mn" + if (s.year == 0) " · todos los años" else " de ${s.year}"
}
private fun String.cap() = replaceFirstChar { it.uppercase() }
private fun monthTitle(m: YearMonth) = m.month.getDisplayName(TextStyle.FULL, AR).cap() + " " + m.year
/** Suma de los viáticos de una persona en una lista de viáticos. */
private fun sumExp(list: List<Expense>, pid: Long): Double = list.filter { it.personId == pid }.sumOf { it.amount }
private fun fmtMin(m: Int): String = "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
private fun fmtMinInput(m: Int?): String = if (m == null) "" else fmtMin(m)
private fun fmtHours(h: Double): String =
    (if (h % 1.0 == 0.0) h.toLong().toString() else String.format(AR, "%.1f", h)) + " h"

/** Lee una hora escrita rápido: 9, 9:30, 9.30 o 1430. Devuelve minutos desde las 00:00, o null si no se entiende. */
private fun parseTime(text: String): Int? {
    val s = text.trim().replace('.', ':').replace(',', ':').replace('h', ':').trimEnd(':')
    if (s.isEmpty()) return null
    var h = 0
    var m = 0
    if (s.contains(':')) {
        val p = s.split(":")
        h = p[0].toIntOrNull() ?: return null
        m = p.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
    } else when (s.length) {
        1, 2 -> h = s.toIntOrNull() ?: return null
        3 -> { h = s.substring(0, 1).toIntOrNull() ?: return null; m = s.substring(1).toIntOrNull() ?: return null }
        4 -> { h = s.substring(0, 2).toIntOrNull() ?: return null; m = s.substring(2).toIntOrNull() ?: return null }
        else -> return null
    }
    if (h !in 0..24 || m !in 0..59) return null
    return h * 60 + m
}

/** Un turno en una línea: "9:00–12:00 Escuela Norte". */
private fun shiftLabel(s: Shift, places: List<Place>): String {
    val place = places.firstOrNull { it.id == s.placeId }?.name
    val time = if (s.startMin != null && s.endMin != null) "${fmtMin(s.startMin)}–${fmtMin(s.endMin)}" else null
    return listOfNotNull(time, place).joinToString(" ").ifEmpty { "Turno" }
}

/** Entrada suave: la tarjeta aparece subiendo y con fundido, una detrás de otra. */
@Composable
private fun Modifier.appear(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(index * 60L); a.animateTo(1f, tween(380)) }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 40f }
}

/** Ícono según el tipo de viático (colectivo, Uber/remis, tren, nafta, comida...). */
private fun iconForConcept(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        "cole" in n || "bus" in n -> Icons.Rounded.DirectionsBus
        "uber" in n || "remis" in n || "taxi" in n || "cabify" in n || "didi" in n -> Icons.Rounded.LocalTaxi
        "tren" in n || "subte" in n || "sube" in n -> Icons.Rounded.Train
        "nafta" in n || "combust" in n || "gnc" in n -> Icons.Rounded.LocalGasStation
        "comida" in n || "almuerzo" in n || "cena" in n || "vianda" in n -> Icons.Rounded.Restaurant
        "auto" in n || "peaje" in n || "cochera" in n -> Icons.Rounded.DirectionsCar
        else -> Icons.Rounded.ReceiptLong
    }
}

/** Resumen en texto para mandar por WhatsApp o mail. */
private fun summaryText(title: String, persons: List<Person>, days: List<Workday>, ex: List<Expense>): String {
    val sb = StringBuilder(title).append("\n")
    persons.forEach { p ->
        val ws = days.filter { it.personId == p.id }
        if (ws.isEmpty()) return@forEach
        val pay = ws.sumOf { it.pay }
        val mine = ex.filter { it.personId == p.id }
        val e = mine.sumOf { it.amount }
        sb.append("\n").append(p.name).append(": ").append(ws.size).append(if (ws.size == 1) " día" else " días").append("\n")
        sb.append("  Pago: ").append(money(pay)).append("\n")
        sb.append("  Viáticos: ").append(money(e)).append("\n")
        mine.groupBy { it.concept }.forEach { (c, l) -> sb.append("    · ").append(c).append(": ").append(money(l.sumOf { it.amount })).append("\n") }
        sb.append("  Total: ").append(money(pay + e)).append("\n")
    }
    sb.append("\nTOTAL: ").append(money(days.sumOf { it.pay } + ex.sumOf { it.amount }))
    return sb.toString()
}
private fun dateTitle(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", AR)).cap()

/* ---------- Raíz: header, pestañas animadas y pantalla de entrada ---------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppRoot(vm: MainVM) {
    val pager = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var splash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1500); splash = false }
    // Cuando se borra algo aparece un aviso con "Deshacer"
    LaunchedEffect(Unit) {
        vm.notices.collectLatest { n ->
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(
                n.text,
                actionLabel = if (n.undoable) "Deshacer" else null,
                duration = if (n.undoable) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) vm.undo()
        }
    }

    val tabs = listOf(
        Triple("Calendario", Icons.Rounded.CalendarMonth, "Marcá tus días de trabajo"),
        Triple("Planilla", Icons.Rounded.TableChart, "Pago y viáticos de cada día"),
        Triple("Resumen", Icons.Rounded.Assessment, "Totales por persona"),
        Triple("Personas", Icons.Rounded.Group, "Quién trabaja y sus tarifas")
    )
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = { AppHeader(tabs[pager.currentPage].third) },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Surface(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(30.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp, shadowElevation = 12.dp
                ) {
                NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp, windowInsets = WindowInsets(0.dp)) {
                    tabs.forEachIndexed { i, t ->
                        val sel = pager.currentPage == i
                        val sc by animateFloatAsState(
                            if (sel) 1.18f else 1f, spring(dampingRatio = 0.5f, stiffness = 400f), label = "tabIcon"
                        )
                        NavigationBarItem(
                            selected = sel,
                            onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            icon = { Icon(t.second, null, Modifier.graphicsLayer { scaleX = sc; scaleY = sc }) },
                            label = { Text(t.first) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
                }
            }
        ) { pad ->
            HorizontalPager(state = pager, modifier = Modifier.padding(pad).fillMaxSize()) { page ->
                // Al deslizar, la página que sale se achica y se desvanece un poco
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val off = abs(pager.getOffsetFractionForPage(page)).coerceIn(0f, 1f)
                        alpha = 1f - 0.4f * off
                        scaleX = 1f - 0.05f * off
                        scaleY = 1f - 0.05f * off
                    }
                ) {
                    when (page) {
                        0 -> CalendarScreen(vm) { scope.launch { pager.animateScrollToPage(3) } }
                        1 -> PlanillaScreen(vm)
                        2 -> SummaryScreen(vm)
                        else -> PeopleScreen(vm)
                    }
                }
            }
        }
        AnimatedVisibility(visible = splash, exit = fadeOut(tween(450))) { Splash() }
    }
}

/* ---------- Piezas reutilizables ---------- */

@Composable
fun Avatar(name: String, color: Color, size: Dp = 36.dp) {
    Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 9.dp) {
    val s = remember { Animatable(0f) }
    LaunchedEffect(Unit) { s.animateTo(1f, spring(dampingRatio = 0.5f)) }
    Box(Modifier.size(size).graphicsLayer { scaleX = s.value; scaleY = s.value }.background(color, CircleShape))
}

@Composable
private fun animatedMoney(v: Double, short: Boolean = false): String {
    val a by animateFloatAsState(v.toFloat(), tween(600), label = "money")
    val fmt = { x: Double -> if (short) moneyShort(x) else money(x) }
    return if (a == v.toFloat()) fmt(v) else fmt(a.toDouble())
}

/** Tarjeta blanca con esquinas grandes y sombra suave. */
@Composable
fun SoftCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        content = content
    )
}

@Composable
fun StatPill(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.18f)).padding(10.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
        Spacer(Modifier.height(6.dp))
        Text(value, color = tint, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Text(label, color = tint.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
    }
}

/** Texto blanco sobre colores oscuros y oscuro sobre colores claros, para que siempre se lea. */
private fun onColorOf(c: Color): Color = if (c.luminance() > 0.30f) Color(0xFF1E211F) else Color.White

/** Tarjeta con el total de una persona, pintada con el color que tiene asignado. */
@Composable
fun PersonTotalCard(name: String, color: Color, daysCount: Int, pay: Double, exp: Double, modifier: Modifier = Modifier) {
    val fg = onColorOf(color)
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.8f))))
            .decorCircles()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(fg.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                Text(name.trim().take(1).uppercase(), color = fg, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = fg, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (daysCount == 1) "1 día" else "$daysCount días",
                    color = fg.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall
                )
            }
            Text(animatedMoney(pay + exp), color = fg, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill(Icons.Rounded.Payments, "Pago", animatedMoney(pay, short = true), Modifier.weight(1f), fg)
            StatPill(Icons.Rounded.ReceiptLong, "Viáticos", animatedMoney(exp, short = true), Modifier.weight(1f), fg)
        }
    }
}

@Composable
fun MiniStat(icon: ImageVector, label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.12f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = accent)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
fun Line(label: String, value: String, bold: Boolean = false, icon: ImageVector? = null) {
    val w = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, Modifier.weight(1f), fontWeight = w)
        Text(value, fontWeight = w)
    }
}

@Composable
fun MoneyLine(label: String, v: Double, bold: Boolean = false, icon: ImageVector? = null) =
    Line(label, animatedMoney(v), bold, icon)

/* ---------- Encabezado de mes ---------- */

@Composable
fun MonthHeader(vm: MainVM) {
    val m by vm.month.collectAsState()
    var pick by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { vm.month.value = m.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, "Mes anterior") }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { pick = true }) {
                AnimatedContent(targetState = m, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "title") {
                    Text(monthTitle(it), style = MaterialTheme.typography.titleLarge)
                }
            }
            AnimatedVisibility(visible = m != YearMonth.now()) {
                IconButton(onClick = { vm.month.value = YearMonth.now() }) { Icon(Icons.Rounded.Today, "Ir a hoy") }
            }
        }
        FilledTonalIconButton(onClick = { vm.month.value = m.plusMonths(1) }) { Icon(Icons.Rounded.ChevronRight, "Mes siguiente") }
    }
    if (pick) MonthPicker(m, { pick = false }) { vm.month.value = it; pick = false }
}

@Composable
fun MonthPicker(current: YearMonth, onDismiss: () -> Unit, onPick: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(current.year) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { year-- }) { Icon(Icons.Rounded.ChevronLeft, "Año anterior") }
                Text(year.toString())
                IconButton(onClick = { year++ }) { Icon(Icons.Rounded.ChevronRight, "Año siguiente") }
            }
        },
        text = {
            Column {
                for (r in 0..3) Row(Modifier.fillMaxWidth()) {
                    for (c in 0..2) {
                        val mo = r * 3 + c + 1
                        val sel = year == current.year && mo == current.monthValue
                        val label = java.time.Month.of(mo).getDisplayName(TextStyle.SHORT, AR).cap()
                        val mod = Modifier.weight(1f).padding(2.dp)
                        if (sel) FilledTonalButton(onClick = { onPick(YearMonth.of(year, mo)) }, modifier = mod, contentPadding = PaddingValues(0.dp)) { Text(label) }
                        else TextButton(onClick = { onPick(YearMonth.of(year, mo)) }, modifier = mod, contentPadding = PaddingValues(0.dp)) { Text(label) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

/* ---------- Calendario ---------- */

@Composable
fun CalendarScreen(vm: MainVM, onGoToPeople: () -> Unit) {
    val m by vm.month.collectAsState()
    val persons by vm.persons.collectAsState()
    val days by vm.workdays.collectAsState()
    val selecting by vm.selecting.collectAsState()
    val selected by vm.selected.collectAsState()
    val assignees by vm.assignees.collectAsState()
    val specials by vm.specials.collectAsState()
    val ex by vm.expenses.collectAsState()
    var sheetDate by remember { mutableStateOf<LocalDate?>(null) }
    val haptic = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (persons.isEmpty()) {
                SoftCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Group, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("¡Bienvenido!", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Primero agregá a las personas que trabajan, con su pago por día. Después marcás los días acá.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoToPeople) {
                            Icon(Icons.Rounded.PersonAdd, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Agregar personas")
                        }
                    }
                }
            }
            AnimatedVisibility(visible = !selecting) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.startSelecting(null) }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.SelectAll, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Elegir días", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            // La semana de hoy (lunes a domingo) repite lo que había la semana anterior
                            val t = LocalDate.now()
                            val monday = t.minusDays((t.dayOfWeek.value - 1).toLong())
                            vm.repeatPreviousWeek((0..6).map { monday.plusDays(it.toLong()).toEpochDay() })
                        },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Repeat, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Repetir semana", maxLines = 1)
                    }
                }
            }
            MonthHeader(vm)
            Row(Modifier.fillMaxWidth()) {
                listOf("L", "M", "M", "J", "V", "S", "D").forEachIndexed { k, letter ->
                    Text(letter, Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                        color = if (k >= 5) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AnimatedContent(
                targetState = m,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(260)) { it * dir / 4 } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally(tween(200)) { -it * dir / 4 } + fadeOut(tween(160)))
                },
                label = "month"
            ) { mm ->
                Column {
                    val offset = mm.atDay(1).dayOfWeek.value - 1
                    val len = mm.lengthOfMonth()
                    val rows = (offset + len + 6) / 7
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth()) {
                            for (c in 0..6) {
                                val n = r * 7 + c - offset + 1
                                if (n in 1..len) {
                                    val d = mm.atDay(n)
                                    val e = d.toEpochDay()
                                    DayCell(
                                        d, persons, days.filter { it.date == e }, e in selected, specials.any { it.matches(d) }, Modifier.weight(1f),
                                        onClick = {
                                            if (selecting) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.toggleSelected(e) }
                                            else sheetDate = d
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (selecting) vm.toggleSelected(e) else vm.startSelecting(e)
                                        }
                                    )
                                } else Spacer(Modifier.weight(1f).height(58.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (persons.isNotEmpty()) {
                Text("Total del mes por persona", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
            }
            persons.forEachIndexed { i, p ->
                val ws = days.filter { it.personId == p.id }
                PersonTotalCard(
                    p.name, colorOf(i), ws.size,
                    ws.sumOf { it.pay }, sumExp(ex, p.id), Modifier.appear(i)
                )
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(if (selecting) 480.dp else 16.dp))
        }

        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200))
        ) { SelectionPanel(vm, persons, m, selected, assignees) }
    }

    sheetDate?.let { d -> DaySheet(vm, d, persons, days.filter { it.date == d.toEpochDay() }) { sheetDate = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DayCell(
    date: LocalDate, persons: List<Person>, works: List<Workday>, selected: Boolean, special: Boolean,
    modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit
) {
    val has = works.isNotEmpty()
    val isToday = date == LocalDate.now()
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    // Rebota al apretar y queda un poquito más chica cuando está elegida
    val scale by animateFloatAsState(
        when { pressed -> 0.92f; selected -> 0.96f; else -> 1f },
        spring(dampingRatio = 0.55f, stiffness = 600f), label = "cellScale"
    )
    // Si va una sola persona la celda toma su color; si van varias, el color de la marca
    val soloIdx = if (works.size == 1) persons.indexOfFirst { it.id == works[0].personId } else -1
    val tint = when {
        selected -> cs.secondaryContainer
        soloIdx >= 0 -> colorOf(soloIdx).copy(alpha = 0.26f).compositeOver(cs.surfaceContainer)
        has -> cs.primaryContainer
        else -> cs.surfaceContainer
    }
    val bg by animateColorAsState(tint, tween(250), label = "cellBg")
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.height(58.dp).padding(2.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape).background(bg)
            .then(if (selected) Modifier.border(2.dp, cs.secondary, shape) else Modifier)
            .combinedClickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).background(if (isToday) cs.primary else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    date.dayOfMonth.toString(),
                    color = if (isToday) cs.onPrimary else cs.onSurface,
                    fontWeight = if (has || isToday || selected) FontWeight.Bold else FontWeight.Normal,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (special) Icon(Icons.Rounded.Star, null, Modifier.size(11.dp), tint = cs.tertiary)
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            works.forEach { w ->
                key(w.personId) {
                    val i = persons.indexOfFirst { it.id == w.personId }
                    if (i >= 0) Dot(colorOf(i), 8.dp)
                }
            }
        }
    }
}

@Composable
fun SelectionPanel(vm: MainVM, persons: List<Person>, month: YearMonth, selected: Set<Long>, assignees: Set<Long>) {
    val concepts by vm.concepts.collectAsState()
    var more by remember { mutableStateOf(false) }
    var pay by remember { mutableStateOf("") }
    var exp by remember { mutableStateOf("") }
    var concept by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val monthDays = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val ready = selected.isNotEmpty() && assignees.isNotEmpty()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp, shadowElevation = 16.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 470.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Paso 1: qué días
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (selected.isEmpty()) "Tocá los días" else "${selected.size} días elegidos",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClick = { vm.setSelected(monthDays.map { it.toEpochDay() }.toSet()) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Todo el mes") }
                TextButton(onClick = { vm.setSelected(emptySet()) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Ninguno") }
                IconButton(onClick = { vm.exitSelecting() }) { Icon(Icons.Rounded.Close, "Salir de la selección") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Todos los", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                DOW.forEachIndexed { idx, name ->
                    val ofDow = monthDays.filter { it.dayOfWeek.value == idx + 1 }.map { it.toEpochDay() }
                    val all = ofDow.isNotEmpty() && ofDow.all { it in selected }
                    FilterChip(
                        selected = all,
                        onClick = { vm.setSelected(if (all) selected - ofDow.toSet() else selected + ofDow) },
                        label = { Text(name) }
                    )
                }
            }
            // Paso 2: quién
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("¿Quién va?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                persons.forEachIndexed { i, p ->
                    FilterChip(
                        selected = p.id in assignees, onClick = { vm.toggleAssignee(p.id) }, label = { Text(p.name) },
                        leadingIcon = {
                            if (p.id in assignees) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                            else Box(Modifier.size(10.dp).background(colorOf(i), CircleShape))
                        }
                    )
                }
            }
            // Paso 3: acción principal
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.assign(pay.toAmount()) }, enabled = ready, modifier = Modifier.weight(1.4f)) {
                    Icon(Icons.Rounded.PersonAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Asignar")
                }
                OutlinedButton(onClick = { vm.unassign() }, enabled = ready, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PersonRemove, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Quitar")
                }
            }
            // Paso 4: lo menos frecuente, escondido
            TextButton(onClick = { more = !more }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Icon(if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (more) "Menos opciones" else "Más opciones: pago, viáticos, repetir, borrar")
            }
            AnimatedVisibility(visible = more) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(pay, { pay = it }, label = { Text("Pago por persona (opcional)") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                        supportingText = { Text("Se usa al tocar Asignar. Vacío = el pago habitual de cada persona.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Text("Viático para las personas elegidas", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        concepts.forEach { c ->
                            FilterChip(
                                selected = concept == c.name,
                                onClick = {
                                    concept = if (concept == c.name) null else c.name
                                    if (concept != null && c.defaultAmount > 0.0) exp = fmtInput(c.defaultAmount)
                                },
                                label = { Text(c.name) },
                                leadingIcon = { Icon(iconForConcept(c.name), null, Modifier.size(18.dp)) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(exp, { exp = it }, label = { Text("Monto") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.ReceiptLong, null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { concept?.let { c -> exp.toAmount()?.let { a -> vm.addExpenseToSelected(c, a) } } },
                            enabled = ready && concept != null && exp.toAmount() != null
                        ) { Text("Agregar") }
                    }
                    OutlinedButton(
                        onClick = { vm.repeatPreviousWeek(selected.toList()) },
                        enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Repeat, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Repetir la semana anterior en estos días")
                    }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Borrar los días elegidos")
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        icon = { Icon(Icons.Rounded.DeleteSweep, null) },
        title = { Text("¿Borrar " + (if (selected.size == 1) "el día elegido?" else "los ${selected.size} días elegidos?")) },
        text = { Text("Se quita a todas las personas de esos días, con sus viáticos. Después podés deshacerlo desde el aviso.") },
        confirmButton = { TextButton(onClick = { vm.clearSelectedDays(); confirmClear = false }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } }
    )
}

@Composable
fun TotalCard(days: List<Workday>, expenses: List<Expense>, title: String = "Total del mes", modifier: Modifier = Modifier) {
    val pay = days.sumOf { it.pay }
    val exp = expenses.sumOf { it.amount }
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(LocalBrand.current.brush).decorCircles().padding(20.dp)) {
        Text(title, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
        Text(animatedMoney(pay + exp), color = Color.White, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill(Icons.Rounded.CalendarMonth, "Días", days.size.toString(), Modifier.weight(1f))
            StatPill(Icons.Rounded.Payments, "Pago", animatedMoney(pay, short = true), Modifier.weight(1.3f))
            StatPill(Icons.Rounded.ReceiptLong, "Viáticos", animatedMoney(exp, short = true), Modifier.weight(1.3f))
        }
    }
}

/* ---------- Edición de un día ---------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySheet(vm: MainVM, date: LocalDate, persons: List<Person>, works: List<Workday>, onClose: () -> Unit) {
    val allEx by vm.allExpenses.collectAsState()
    val e = date.toEpochDay()
    val dayEx = allEx.filter { it.date == e }
    val allSh by vm.allShifts.collectAsState()
    val daySh = allSh.filter { it.date == e }
    val specials by vm.specials.collectAsState()
    val sp = specials.firstOrNull { it.matches(date) }
    var specialDialog by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(dateTitle(date), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            AssistChip(
                onClick = { specialDialog = true },
                label = { Text(if (sp != null) "${sp.label} ×${fmtMult(sp.multiplier)}" else "Pago especial para este día") },
                leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary) }
            )
            Spacer(Modifier.height(8.dp))
            if (specialDialog) SpecialDayDialog(
                initial = sp ?: SpecialDay(label = "Día especial", month = date.monthValue, day = date.dayOfMonth, year = date.year, multiplier = 2.0),
                onDismiss = { specialDialog = false },
                onDelete = { vm.deleteSpecial(it); specialDialog = false },
                onSave = { s, apply -> vm.saveSpecial(s, apply); specialDialog = false }
            )
            if (persons.isEmpty()) Text("Primero agregá personas en la pestaña Personas.")
            persons.forEachIndexed { i, p ->
                PersonDayRow(vm, date, p, colorOf(i), works.firstOrNull { it.personId == p.id }, dayEx.filter { it.personId == p.id }, daySh.filter { it.personId == p.id })
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            MoneyLine("Total del día", works.sumOf { it.pay } + dayEx.sumOf { it.amount }, bold = true)
        }
    }
}

@Composable
fun PersonDayRow(vm: MainVM, date: LocalDate, p: Person, color: Color, w: Workday?, items: List<Expense>, shifts: List<Shift>) {
    val concepts by vm.concepts.collectAsState()
    val places by vm.places.collectAsState()
    val pps by vm.personPlaces.collectAsState()
    val myPlaces = places.filter { pl -> pps.any { it.personId == p.id && it.placeId == pl.id } }
    var other by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.toggle(p, date, w == null) }) {
        Checkbox(checked = w != null, onCheckedChange = { vm.toggle(p, date, it) })
        Avatar(p.name, color, 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(p.name, style = MaterialTheme.typography.titleMedium)
    }
    AnimatedVisibility(visible = w != null) {
        if (w != null) {
            var pay by remember(w.id) { mutableStateOf(fmtInput(w.pay)) }
            var note by remember(w.id) { mutableStateOf(w.note) }
            LaunchedEffect(w.pay) { if ((pay.toAmount() ?: 0.0) != w.pay) pay = fmtInput(w.pay) }
            // Si los turnos tienen pago, el pago del día es la suma de los turnos y no se edita acá
            val derived = shifts.sumOf { it.pay } > 0.0
            fun save() = vm.saveWorkday(w.copy(pay = if (derived) w.pay else (pay.toAmount() ?: 0.0), note = note))
            Column(Modifier.animateContentSize().padding(start = 12.dp, bottom = 10.dp)) {
                if (derived) {
                    OutlinedTextField(note, { note = it; save() }, label = { Text("Nota") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Place, null) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Payments, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("Pago del día (suma de turnos)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(money(w.pay), style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(pay, { pay = it; save() }, label = { Text("Pago del día") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(note, { note = it; save() }, label = { Text("Nota") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Place, null) }, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Turnos: horario y lugar, cada uno con su pago
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(6.dp))
                    Text("Turnos", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    val hh = shifts.sumOf { shiftHours(it.startMin, it.endMin) }
                    if (hh > 0.0) Text(fmtHours(hh), style = MaterialTheme.typography.labelLarge)
                }
                shifts.sortedWith(compareBy({ it.startMin ?: Int.MAX_VALUE }, { it.id })).forEach { s ->
                    key(s.id) { ShiftRow(vm, s, myPlaces) }
                }
                AssistChip(
                    onClick = { vm.addShift(p.id, w.date, if (myPlaces.size == 1) myPlaces[0].id else null) },
                    label = { Text("+ Turno") },
                    leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp)) }
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ReceiptLong, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(6.dp))
                    Text("Viáticos", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(money(items.sumOf { it.amount }), style = MaterialTheme.typography.labelLarge)
                }
                items.forEach { ex -> ExpenseRow(vm, ex) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    concepts.forEach { c ->
                        AssistChip(
                            onClick = { vm.addExpense(p.id, w.date, c.name, c.defaultAmount) },
                            label = { Text("+ ${c.name}") },
                            leadingIcon = { Icon(iconForConcept(c.name), null, Modifier.size(18.dp)) }
                        )
                    }
                    AssistChip(onClick = { other = true }, label = { Text("+ Otro") })
                }
            }
        }
    }
    if (other && w != null) NameAmountDialog(
        title = "Otro viático", nameLabel = "Concepto (ej. Taxi)", amountLabel = "Monto",
        onDismiss = { other = false },
        onSave = { name, amount -> vm.addExpense(p.id, w.date, name, amount); other = false }
    )
}

/** Un turno: lugar, desde y hasta, y su pago. El pago se calcula con la tarifa del lugar pero se puede cambiar a mano. */
@Composable
fun ShiftRow(vm: MainVM, s: Shift, myPlaces: List<Place>) {
    var from by remember(s.id) { mutableStateOf(fmtMinInput(s.startMin)) }
    var to by remember(s.id) { mutableStateOf(fmtMinInput(s.endMin)) }
    var pay by remember(s.id) { mutableStateOf(fmtInput(s.pay)) }
    LaunchedEffect(s.pay) { if ((pay.toAmount() ?: 0.0) != s.pay) pay = fmtInput(s.pay) }
    val hours = shiftHours(s.startMin, s.endMin)
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (myPlaces.isEmpty()) Text(
                    "Esta persona no tiene lugares: agregalos en Personas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                myPlaces.forEach { pl ->
                    FilterChip(
                        selected = s.placeId == pl.id,
                        onClick = { vm.updateShift(s.copy(placeId = if (s.placeId == pl.id) null else pl.id), true) },
                        label = { Text(pl.name) },
                        leadingIcon = { Icon(Icons.Rounded.Place, null, Modifier.size(18.dp)) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    from, { from = it; vm.updateShift(s.copy(startMin = parseTime(it)), true) },
                    label = { Text("Desde") }, placeholder = { Text("9") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    to, { to = it; vm.updateShift(s.copy(endMin = parseTime(it)), true) },
                    label = { Text("Hasta") }, placeholder = { Text("12") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                )
                Text(
                    if (hours > 0.0) fmtHours(hours) else "—",
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.width(52.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    pay, { pay = it; vm.updateShift(s.copy(pay = it.toAmount() ?: 0.0), false) },
                    label = { Text("Pago del turno") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { vm.deleteShift(s) }) { Icon(Icons.Rounded.Delete, "Quitar turno") }
            }
        }
    }
}

/** Un viático de un día: concepto, monto editable y botón para borrarlo. */
@Composable
fun ExpenseRow(vm: MainVM, ex: Expense) {
    var amt by remember(ex.id) { mutableStateOf(fmtInput(ex.amount)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(iconForConcept(ex.concept), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Text(ex.concept, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            amt, { amt = it; vm.saveExpense(ex.copy(amount = it.toAmount() ?: 0.0)) },
            singleLine = true, placeholder = { Text("Monto") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(140.dp)
        )
        IconButton(onClick = { vm.deleteExpense(ex) }) { Icon(Icons.Rounded.Delete, "Quitar viático") }
    }
}

/** Diálogo simple con un nombre y un monto (para "Otro viático" y para nuevos tipos de viático). */
@Composable
fun NameAmountDialog(
    title: String, nameLabel: String, amountLabel: String,
    onDismiss: () -> Unit, onSave: (String, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.ReceiptLong, null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(nameLabel) }, singleLine = true)
                OutlinedTextField(
                    amount, { amount = it }, label = { Text(amountLabel) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), amount.toAmount() ?: 0.0) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/* ---------- Resumen ---------- */

@Composable
fun SummaryScreen(vm: MainVM) {
    val persons by vm.persons.collectAsState()
    val monthDays by vm.workdays.collectAsState()
    val allDays by vm.allWorkdays.collectAsState()
    val monthEx by vm.expenses.collectAsState()
    val allEx by vm.allExpenses.collectAsState()
    var all by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    var export by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    val days = if (all) allDays else monthDays
    val ex = if (all) allEx else monthEx
    val monthSel by vm.month.collectAsState()
    val monthSh by vm.shifts.collectAsState()
    val allSh by vm.allShifts.collectAsState()
    val places by vm.places.collectAsState()
    val sh = if (all) allSh else monthSh
    val chartMonths = remember(monthSel, all) {
        val end = if (all) YearMonth.now() else monthSel
        (5 downTo 0).map { end.minusMonths(it.toLong()) }
    }
    val chartParts = remember(allDays, allEx, persons, chartMonths) {
        chartMonths.map { ym ->
            persons.map { p ->
                allDays.filter { it.personId == p.id && YearMonth.from(LocalDate.ofEpochDay(it.date)) == ym }.sumOf { it.pay } +
                    allEx.filter { it.personId == p.id && YearMonth.from(LocalDate.ofEpochDay(it.date)) == ym }.sumOf { it.amount }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !all, onClick = { all = false }, label = { Text("Este mes") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = all, onClick = { all = true }, label = { Text("Todo el historial") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                val title = if (all) "Resumen de todos los días" else "Resumen de " + monthTitle(vm.month.value)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, summaryText(title, persons, days, ex))
                }
                ctx.startActivity(Intent.createChooser(send, "Compartir resumen"))
            }) { Icon(Icons.Rounded.Share, "Compartir resumen") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { export = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.FileDownload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Exportar Excel")
            }
            OutlinedButton(onClick = { showImport = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.FileUpload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Importar")
            }
        }
        if (!all) MonthHeader(vm) else Spacer(Modifier.height(12.dp))
        TotalCard(days, ex, if (all) "Total de todos los días" else "Total del mes", Modifier.appear(0))
        Spacer(Modifier.height(16.dp))
        if (persons.isNotEmpty() && chartParts.any { row -> row.any { it > 0.0 } }) {
            MonthsChartCard(chartMonths, persons, chartParts, if (all) YearMonth.now() else monthSel, Modifier.appear(1))
            Spacer(Modifier.height(16.dp))
        }
        persons.forEachIndexed { i, p ->
            val ws = days.filter { it.personId == p.id }
            val pay = ws.sumOf { it.pay }
            val exp = sumExp(ex, p.id)
            SoftCard(Modifier.fillMaxWidth().padding(bottom = 12.dp).appear(i + 1)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name, colorOf(i), 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (ws.size == 1) "1 día" else "${ws.size} días",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(animatedMoney(pay + exp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniStat(Icons.Rounded.Payments, "Pago", animatedMoney(pay, short = true), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        MiniStat(Icons.Rounded.ReceiptLong, "Viáticos", animatedMoney(exp, short = true), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    }
                    // Viáticos por tipo (colectivo, uber...)
                    val byConcept = ex.filter { it.personId == p.id }.groupBy { it.concept }
                        .map { it.key to it.value.sumOf { e -> e.amount } }.sortedByDescending { it.second }
                    if (byConcept.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        byConcept.forEach { (c, v) -> Line(c, money(v), icon = iconForConcept(c)) }
                    }
                    // Horas y total por lugar de trabajo
                    val mySh = sh.filter { it.personId == p.id }
                    val hrs = mySh.sumOf { shiftHours(it.startMin, it.endMin) }
                    if (hrs > 0.0) {
                        Spacer(Modifier.height(8.dp))
                        Line("Horas trabajadas", fmtHours(hrs), icon = Icons.Rounded.Schedule)
                    }
                    mySh.filter { it.placeId != null }.groupBy { it.placeId }.forEach { (pid, l) ->
                        val nm = places.firstOrNull { it.id == pid }?.name ?: return@forEach
                        val h = l.sumOf { shiftHours(it.startMin, it.endMin) }
                        Line(nm + (if (h > 0.0) " · " + fmtHours(h) else ""), money(l.sumOf { it.pay }), icon = Icons.Rounded.Place)
                    }
                    if (all && ws.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 12.dp))
                        Text("Mes por mes", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        ws.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.date)) }
                            .entries.sortedByDescending { it.key }
                            .forEach { (ym, list) ->
                                val mp = list.sumOf { it.pay }
                                val me = ex.filter { it.personId == p.id && YearMonth.from(LocalDate.ofEpochDay(it.date)) == ym }.sumOf { it.amount }
                                Line(monthTitle(ym) + " · " + list.size + (if (list.size == 1) " día" else " días"), money(mp + me))
                            }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (export) ExportDialog(vm, startAll = all) { export = false }
    if (showImport) ImportDialog(vm) { showImport = false }
}

/* ---------- Personas ---------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PeopleScreen(vm: MainVM) {
    val persons by vm.persons.collectAsState()
    var editing by remember { mutableStateOf<Person?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Person?>(null) }
    var placesFor by remember { mutableStateOf<Person?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PlacesCard(vm) }
            item { ConceptsCard(vm) }
            item { SpecialDaysCard(vm) }
            item { AppearanceCard(vm) }
            if (persons.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Group, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(12.dp))
                    Text("Todavía no hay personas", style = MaterialTheme.typography.titleMedium)
                    Text("Agregá a quien trabaja para empezar a marcar días.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            items(persons, key = { it.id }) { p ->
                val i = persons.indexOf(p)
                val rates = p.weekdayRates().mapIndexedNotNull { k, r -> r?.let { "${DOW[k]} ${moneyShort(it)}" } }
                SoftCard(Modifier.fillMaxWidth().animateItemPlacement()) {
                    Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name, colorOf(i), 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Payments, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("Base " + money(p.dailyPay) + "/día", style = MaterialTheme.typography.bodySmall)
                            }
                            if (rates.isNotEmpty()) Text(
                                rates.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { placesFor = p }) { Icon(Icons.Rounded.Place, "Lugares y tarifas") }
                        IconButton(onClick = { editing = p }) { Icon(Icons.Rounded.Edit, "Editar") }
                        IconButton(onClick = { deleting = p }) { Icon(Icons.Rounded.Delete, "Borrar") }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Rounded.PersonAdd, null) },
            text = { Text("Agregar") },
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }

    if (adding) PersonDialog(null, { adding = false }) { p, _ -> vm.savePerson(p, false); adding = false }
    placesFor?.let { pf -> PersonPlacesDialog(vm, pf) { placesFor = null } }
    editing?.let { e -> PersonDialog(e, { editing = null }) { p, apply -> vm.savePerson(p, apply); editing = null } }
    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Rounded.Delete, null) },
            title = { Text("¿Borrar a ${d.name}?") },
            text = { Text("También se borran todos los días cargados de esta persona.") },
            confirmButton = { TextButton(onClick = { vm.deletePerson(d); deleting = null }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun PersonDialog(p: Person?, onDismiss: () -> Unit, onSave: (Person, Boolean) -> Unit) {
    var name by remember { mutableStateOf(p?.name ?: "") }
    var pay by remember { mutableStateOf(fmtInput(p?.dailyPay ?: 0.0)) }
    val rates = remember {
        mutableStateListOf<String>().also { l ->
            (p?.weekdayRates() ?: List<Double?>(7) { null }).forEach { l.add(if (it == null) "" else fmtInput(it)) }
        }
    }
    var apply by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (p == null) Icons.Rounded.PersonAdd else Icons.Rounded.Edit, null) },
        title = { Text(if (p == null) "Nueva persona" else "Editar persona") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Person, null) })
                OutlinedTextField(pay, { pay = it }, label = { Text("Pago base por día") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("Pago según el día de la semana", style = MaterialTheme.typography.titleSmall)
                Text("Por ejemplo, todos los viernes un monto y todos los sábados otro. Vacío = pago base.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DOW.indices.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { k ->
                            OutlinedTextField(
                                rates[k], { rates[k] = it }, label = { Text(DOW[k]) }, singleLine = true,
                                placeholder = { Text(pay) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (p != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { apply = !apply }) {
                    Checkbox(apply, { apply = it })
                    Text("Aplicar estos pagos también a los días ya cargados", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(
                    (p ?: Person(name = "")).copy(
                        name = name.trim(), dailyPay = pay.toAmount() ?: 0.0,
                        weekdayPays = rates.joinToString(",") { it.toAmount()?.toString() ?: "" }
                    ),
                    apply
                )
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/* ---------- Planilla: cada día con su pago y su viático editable ---------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlanillaScreen(vm: MainVM) {
    val persons by vm.persons.collectAsState()
    val days by vm.workdays.collectAsState()
    val ex by vm.expenses.collectAsState()
    val specials by vm.specials.collectAsState()
    var sheetDate by remember { mutableStateOf<LocalDate?>(null) }
    val dates = remember(days) { days.map { it.date }.distinct().sorted() }
    val shifts by vm.shifts.collectAsState()
    val places by vm.places.collectAsState()

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { MonthHeader(vm) }
        AnimatedVisibility(visible = days.isNotEmpty()) {
            CompactTotal(days, ex, Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp))
        }
        LazyColumn(
            Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (dates.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.TableChart, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(12.dp))
                    Text("No hay días cargados en este mes", style = MaterialTheme.typography.titleMedium)
                    Text("Marcalos en el Calendario; acá ves el pago y los viáticos de cada uno. Tocá un día para editarlo.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            items(dates, key = { it }) { e ->
                val d = LocalDate.ofEpochDay(e)
                val works = days.filter { it.date == e }
                SoftCard(Modifier.fillMaxWidth().animateItemPlacement()) {
                    Column(Modifier.clickable { sheetDate = d }.padding(14.dp)) {
                        Text(d.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", AR)).cap(), style = MaterialTheme.typography.titleSmall)
                        specials.firstOrNull { it.matches(d) }?.let { sp ->
                            Text("★ ${sp.label} ×${fmtMult(sp.multiplier)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                        }
                        Spacer(Modifier.height(6.dp))
                        works.forEach { w ->
                            val i = persons.indexOfFirst { it.id == w.personId }
                            if (i >= 0) {
                                val items = ex.filter { it.personId == w.personId && it.date == e }
                                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Avatar(persons[i].name, colorOf(i), 30.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(persons[i].name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Pago " + moneyShort(w.pay) +
                                                (if (items.isNotEmpty()) " · " + items.joinToString(" · ") { "${it.concept} ${moneyShort(it.amount)}" } else ""),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val sh = shifts.filter { it.personId == w.personId && it.date == e }.sortedBy { it.startMin ?: Int.MAX_VALUE }
                                        if (sh.isNotEmpty()) Text(
                                            sh.joinToString(" · ") { shiftLabel(it, places) },
                                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(moneyShort(w.pay + items.sumOf { it.amount }), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    sheetDate?.let { d -> DaySheet(vm, d, persons, days.filter { it.date == d.toEpochDay() }) { sheetDate = null } }
}

@Composable
fun ExportDialog(vm: MainVM, startAll: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val m by vm.month.collectAsState()
    val persons by vm.persons.collectAsState()
    var all by remember { mutableStateOf(startAll) }
    var personId by remember { mutableStateOf<Long?>(persons.singleOrNull()?.id) }   // null = todas
    val who = persons.firstOrNull { it.id == personId }
    val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    val who0 = who?.name?.replace(Regex("[^A-Za-z0-9ÁÉÍÓÚáéíóúÑñ_-]"), "_") ?: "Jornadas"
    val fileName = who0 + "_" + (if (all) "historial" else m.toString()) + ".xlsx"
    val bytes = { vm.buildExport(if (all) null else m, personId) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes()) }
                Toast.makeText(ctx, "Archivo guardado", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, "No se pudo guardar el archivo", Toast.LENGTH_LONG).show()
            }
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FileDownload, null) },
        title = { Text("Exportar a Excel") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Una hoja por cada mes, con cada día, su pago, los viáticos por tipo y los totales del mes.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text("¿De quién?", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (persons.size > 1) FilterChip(selected = personId == null, onClick = { personId = null }, label = { Text("Todas") })
                    persons.forEach { p ->
                        FilterChip(selected = personId == p.id, onClick = { personId = p.id }, label = { Text(p.name) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Período", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth().clickable { all = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !all, onClick = { all = false })
                    Text("Solo " + monthTitle(m))
                }
                Row(Modifier.fillMaxWidth().clickable { all = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = all, onClick = { all = true })
                    Text("Todo el historial (una hoja por mes)")
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    try {
                        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                        val f = File(dir, fileName)
                        f.writeBytes(bytes())
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Compartir planilla"))
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "No se pudo compartir el archivo", Toast.LENGTH_LONG).show()
                    }
                    onDismiss()
                }) { Text("Compartir") }
                TextButton(onClick = { saver.launch(fileName) }) { Text("Guardar") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/* ---------- Días especiales (pago multiplicado) ---------- */

@Composable
fun SpecialDaysCard(vm: MainVM) {
    val specials by vm.specials.collectAsState()
    var editing by remember { mutableStateOf<SpecialDay?>(null) }
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text("Días especiales", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Feriados u otros días con pago distinto, por ejemplo doble. Se aplica solo al marcar esos días.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            specials.sortedWith(compareBy({ it.month }, { it.day }, { it.year })).forEach { s ->
                Row(Modifier.fillMaxWidth().clickable { editing = s }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, style = MaterialTheme.typography.titleSmall)
                        Text(specialDateText(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(
                            "×" + fmtMult(s.multiplier), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = { vm.deleteSpecial(s) }) { Icon(Icons.Rounded.Delete, "Quitar") }
                }
            }
            if (specials.isEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { editing = SpecialDay(label = "Navidad", month = 12, day = 25, year = 0, multiplier = 2.0) }, label = { Text("+ Navidad ×2") })
                AssistChip(onClick = { editing = SpecialDay(label = "Año Nuevo", month = 1, day = 1, year = 0, multiplier = 2.0) }, label = { Text("+ Año Nuevo ×2") })
            }
            TextButton(onClick = {
                val t = LocalDate.now()
                editing = SpecialDay(label = "Día especial", month = t.monthValue, day = t.dayOfMonth, year = 0, multiplier = 2.0)
            }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Agregar día especial")
            }
        }
    }
    editing?.let { s ->
        SpecialDayDialog(
            initial = s, onDismiss = { editing = null },
            onDelete = { vm.deleteSpecial(it); editing = null },
            onSave = { sd, apply -> vm.saveSpecial(sd, apply); editing = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpecialDayDialog(initial: SpecialDay, onDismiss: () -> Unit, onDelete: (SpecialDay) -> Unit, onSave: (SpecialDay, Boolean) -> Unit) {
    var label by remember { mutableStateOf(initial.label) }
    var date by remember {
        val y = if (initial.year == 0) LocalDate.now().year else initial.year
        val ym = YearMonth.of(y, initial.month)
        mutableStateOf(ym.atDay(minOf(initial.day, ym.lengthOfMonth())))
    }
    var yearly by remember { mutableStateOf(initial.year == 0) }
    var mult by remember { mutableStateOf(fmtMult(initial.multiplier)) }
    var apply by remember { mutableStateOf(true) }
    var picker by remember { mutableStateOf(false) }
    val m = mult.toAmount()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Star, null) },
        title = { Text(if (initial.id == 0L) "Día especial" else "Editar día especial") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, label = { Text("Nombre (ej. Navidad)") }, singleLine = true)
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(date.format(DateTimeFormatter.ofPattern(if (yearly) "d 'de' MMMM" else "d 'de' MMMM yyyy", AR)))
                }
                Row(Modifier.fillMaxWidth().clickable { yearly = !yearly }, verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = yearly, onCheckedChange = { yearly = it })
                    Spacer(Modifier.width(10.dp))
                    Text("Se repite todos los años")
                }
                Text("El pago se multiplica por", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1.5, 2.0, 3.0).forEach { k ->
                        FilterChip(selected = m == k, onClick = { mult = fmtMult(k) }, label = { Text("×" + fmtMult(k)) })
                    }
                }
                OutlinedTextField(
                    mult, { mult = it }, label = { Text("Multiplicador") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Row(Modifier.fillMaxWidth().clickable { apply = !apply }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(apply, { apply = it })
                    Text("Aplicar al pago de los días ya cargados en esa fecha", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = m != null && m > 0.0, onClick = {
                onSave(
                    SpecialDay(
                        id = initial.id, label = label.trim().ifBlank { "Día especial" },
                        month = date.monthValue, day = date.dayOfMonth, year = if (yearly) 0 else date.year,
                        multiplier = m ?: 2.0
                    ),
                    apply
                )
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (initial.id != 0L) TextButton(onClick = { onDelete(initial) }) { Text("Quitar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )

    if (picker) {
        val st = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picker = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picker = false
                }) { Text("Listo") }
            },
            dismissButton = { TextButton(onClick = { picker = false }) { Text("Cancelar") } }
        ) { DatePicker(state = st) }
    }
}

/* ---------- Importar una planilla exportada por la app ---------- */

@Composable
fun ImportDialog(vm: MainVM, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            onDismiss()
        } else {
            val data = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null }
            if (data == null) {
                Toast.makeText(ctx, "No se pudo abrir el archivo", Toast.LENGTH_LONG).show()
                onDismiss()
            } else {
                vm.importXlsx(data) { msg -> Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show(); onDismiss() }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FileUpload, null) },
        title = { Text("Importar desde Excel") },
        text = {
            Text(
                "Elegí una planilla con el formato de la app (una hoja por mes). Se cargan los días con su pago, los viáticos por tipo, las tarifas de cada persona y los días especiales. " +
                    "Lo que ya existe en esas fechas se actualiza; no se borra nada.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = { TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Elegir archivo") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/* ---------- Tipos de viático ---------- */

@Composable
fun ConceptsCard(vm: MainVM) {
    val concepts by vm.concepts.collectAsState()
    var adding by remember { mutableStateOf(false) }
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ReceiptLong, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Tipos de viático", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Colectivo, Uber, remis… Los viáticos se cargan por día y por persona. El monto habitual se completa solo al agregar ese tipo a un día, y después lo podés cambiar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            concepts.forEach { c -> ConceptRow(vm, c) }
            TextButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Agregar tipo de viático")
            }
        }
    }
    if (adding) NameAmountDialog(
        title = "Nuevo tipo de viático", nameLabel = "Nombre (ej. Cole línea)", amountLabel = "Monto habitual (opcional)",
        onDismiss = { adding = false },
        onSave = { name, amount -> vm.saveConcept(ExpenseConcept(name, amount)); adding = false }
    )
}

@Composable
fun ConceptRow(vm: MainVM, c: ExpenseConcept) {
    var amt by remember(c.name) { mutableStateOf(fmtInput(c.defaultAmount)) }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(iconForConcept(c.name), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            amt, { amt = it; vm.saveConcept(c.copy(defaultAmount = it.toAmount() ?: 0.0)) },
            singleLine = true, placeholder = { Text("Habitual") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(140.dp)
        )
        IconButton(onClick = { vm.deleteConcept(c) }) { Icon(Icons.Rounded.Delete, "Quitar tipo de viático") }
    }
}

/** Total del mes en una sola línea, para dejarlo siempre a la vista arriba de la lista. */
@Composable
fun CompactTotal(days: List<Workday>, expenses: List<Expense>, modifier: Modifier = Modifier) {
    val pay = days.sumOf { it.pay }
    val exp = expenses.sumOf { it.amount }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Total del mes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                Text(
                    "Pago " + moneyShort(pay) + " · Viáticos " + moneyShort(exp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
            Text(animatedMoney(pay + exp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/* ---------- Gráfico de los últimos meses ---------- */

/** Monto corto para poner arriba de una barra: 850k, 1,2M. */
private fun compactMoney(d: Double): String = when {
    d >= 1_000_000 -> String.format(AR, "%.1fM", d / 1_000_000)
    d >= 1_000 -> String.format(AR, "%.0fk", d / 1_000)
    d > 0 -> d.toLong().toString()
    else -> ""
}

/**
 * Barras apiladas: una por mes, con un tramo del color de cada persona (pago + viáticos).
 * parts[mes][persona] = total de esa persona en ese mes.
 */
@Composable
fun MonthsChartCard(
    months: List<YearMonth>, persons: List<Person>, parts: List<List<Double>>,
    highlight: YearMonth, modifier: Modifier = Modifier
) {
    val totals = parts.map { it.sum() }
    val maxTotal = (totals.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    SoftCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BarChart, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Últimos 6 meses", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(170.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom
            ) {
                months.forEachIndexed { idx, ym ->
                    val total = totals[idx]
                    val frac by animateFloatAsState(
                        if (started) (total / maxTotal).toFloat() else 0f,
                        tween(700, delayMillis = idx * 70), label = "bar"
                    )
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text(compactMoney(total), style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Column(
                            Modifier.width(28.dp).height(110.dp * frac)
                                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                .graphicsLayer { alpha = if (ym == highlight) 1f else 0.55f }
                        ) {
                            persons.indices.reversed().forEach { pi ->
                                val v = parts[idx][pi]
                                if (v > 0.0 && total > 0.0) Box(Modifier.fillMaxWidth().weight((v / total).toFloat()).background(colorOf(pi)))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            ym.month.getDisplayName(TextStyle.SHORT, AR).cap().trimEnd('.'),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (ym == highlight) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                persons.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(colorOf(i), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(p.name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/* ---------- Apariencia ---------- */

@Composable
fun AppearanceCard(vm: MainVM) {
    val pid by vm.paletteId.collectAsState()
    val mode by vm.themeMode.collectAsState()
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Palette, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Apariencia", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Elegí los colores de la app. Se guarda en este celu.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppPalettes.forEach { p ->
                    val sel = p.id == pid
                    val sc by animateFloatAsState(if (sel) 1.08f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "swatch")
                    Column(Modifier.clickable { vm.setPalette(p.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(60.dp).graphicsLayer { scaleX = sc; scaleY = sc }
                                .clip(CircleShape).background(Brush.linearGradient(p.brand))
                                .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            if (sel) Icon(Icons.Rounded.Check, null, tint = Color.White)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            p.name, style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Automático", "light" to "Claro", "dark" to "Oscuro").forEach { (k, label) ->
                    FilterChip(selected = mode == k, onClick = { vm.setThemeMode(k) }, label = { Text(label) })
                }
            }
        }
    }
}

/* ---------- Lugares de trabajo ---------- */

@Composable
fun PlacesCard(vm: MainVM) {
    val places by vm.places.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Place?>(null) }
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Lugares de trabajo", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Una persona puede trabajar en varios lugares con pagos distintos (por hora o fijo por turno). Cargalos acá y después tocá el pin de cada persona para ponerle su tarifa en cada lugar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            places.forEach { pl ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(pl.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { deleting = pl }) { Icon(Icons.Rounded.Delete, "Quitar lugar") }
                }
            }
            TextButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Agregar lugar")
            }
        }
    }
    if (adding) NameDialog(
        title = "Nuevo lugar de trabajo", label = "Nombre (ej. Escuela Norte)",
        onDismiss = { adding = false }, onSave = { vm.addPlace(it); adding = false }
    )
    deleting?.let { pl ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Rounded.Delete, null) },
            title = { Text("¿Quitar ${pl.name}?") },
            text = { Text("Se pierden las tarifas de ese lugar. Los turnos ya cargados quedan, pero sin lugar.") },
            confirmButton = { TextButton(onClick = { vm.deletePlace(pl); deleting = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun NameDialog(title: String, label: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Place, null) },
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** Dónde trabaja una persona y cuánto cobra en cada lugar. Los cambios se guardan al instante. */
@Composable
fun PersonPlacesDialog(vm: MainVM, p: Person, onDismiss: () -> Unit) {
    val places by vm.places.collectAsState()
    val pps by vm.personPlaces.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Place, null) },
        title = { Text("Lugares de ${p.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (places.isEmpty()) Text("Primero agregá lugares de trabajo en la tarjeta \"Lugares de trabajo\".")
                else Text(
                    "Tildá los lugares donde trabaja y poné cuánto cobra en cada uno.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                places.forEach { pl -> PlaceRateRow(vm, p, pl, pps.firstOrNull { it.personId == p.id && it.placeId == pl.id }) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
        dismissButton = { TextButton(onClick = { vm.repriceShiftsOf(p) }) { Text("Recalcular turnos cargados") } }
    )
}

@Composable
fun PlaceRateRow(vm: MainVM, p: Person, pl: Place, pp: PersonPlace?) {
    var amt by remember(pl.id, pp != null) { mutableStateOf(fmtInput(pp?.rate ?: 0.0)) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable {
                if (pp == null) vm.setPersonPlace(p.id, pl.id, "hour", 0.0) else vm.removePersonPlace(p.id, pl.id)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = pp != null,
                onCheckedChange = { on ->
                    if (on) vm.setPersonPlace(p.id, pl.id, "hour", amt.toAmount() ?: 0.0) else vm.removePersonPlace(p.id, pl.id)
                }
            )
            Icon(Icons.Rounded.Place, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text(pl.name, style = MaterialTheme.typography.titleSmall)
        }
        if (pp != null) {
            Row(Modifier.padding(start = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = pp.mode == "hour", onClick = { vm.setPersonPlace(p.id, pl.id, "hour", pp.rate) }, label = { Text("Por hora") })
                FilterChip(selected = pp.mode == "day", onClick = { vm.setPersonPlace(p.id, pl.id, "day", pp.rate) }, label = { Text("Fijo por turno") })
            }
            OutlinedTextField(
                amt, { amt = it; vm.setPersonPlace(p.id, pl.id, pp.mode, it.toAmount() ?: 0.0) },
                label = { Text(if (pp.mode == "hour") "Pago por hora" else "Pago por turno") }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp)
            )
        }
    }
}
