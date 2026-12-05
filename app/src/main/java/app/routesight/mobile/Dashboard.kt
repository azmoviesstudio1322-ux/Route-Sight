package app.routesight.mobile

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ShiftDashboard(
    jobs: List<Job>, history: Map<String, List<Scan>>, audits: Map<String, List<AuditEntry>>, reviews: List<Review>,
    operator: String, open: (String) -> Unit,
) {
    val now = remember(history, audits) { System.currentTimeMillis() }
    val stats = remember(jobs, history, audits, reviews.size, now) { ShiftStats.compute(jobs, history, audits, reviews.size, now) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { writeShiftReport(it, stats, jobs, history, audits, reviews, operator, now) }
                }.fold({ t("Shift report saved as PDF.") }, { t("Could not save the report. Choose another destination.") })
            }
        }
    }
    Title(t("Shift dashboard"), t("Today on this device, updated live as handoffs are confirmed."))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.enter(1)) {
        CountStat(stats.handoffsToday, t("Handoffs today"), Modifier.weight(1f))
        CountStat(stats.placedToday, t("Placed today"), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.enter(2)) {
        CountStat(stats.active, t("Active transfers"), Modifier.weight(1f))
        CountStat(stats.openReviews, t("Open reviews"), Modifier.weight(1f))
    }
    Panel(Modifier.enter(3)) {
        Text(t("Handoffs by hour"), style = MaterialTheme.typography.titleMedium)
        HourlyChart(stats.hourly)
        Text(t("Each bar is one hour of today. Peak hour: %s", peakHour(stats.hourly)), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    Panel(Modifier.enter(4)) {
        Text(t("Average time between handoffs"), style = MaterialTheme.typography.titleMedium)
        val longest = stats.stageMinutes.filterNotNull().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        listOf(t("Pickup → drop-off"), t("Drop-off → placement")).forEachIndexed { i, label ->
            val minutes = stats.stageMinutes[i]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                Text(minutes?.let { t("%s min", "%.1f".format(it)) } ?: t("No data yet"), fontWeight = FontWeight.SemiBold)
            }
            Bar((minutes ?: 0.0) / longest, if (i == 0) sky else amber)
        }
    }
    Panel(Modifier.enter(5)) {
        Text(t("Waiting longest"), style = MaterialTheme.typography.titleMedium)
        if (stats.waiting.isEmpty()) Text(t("Every transfer is placed."), color = muted)
        stats.waiting.forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.job.item, fontWeight = FontWeight.SemiBold)
                    Text("${w.job.id}  ·  ${t("Next")}: ${t(Warehouse.stages[w.nextStage])} ${w.job.stops[w.nextStage].code}", style = MaterialTheme.typography.bodySmall, color = muted)
                }
                if (!w.started) Pill(t("Not started"), chip, muted)
                else Pill(ShiftStats.duration(w.sinceMs), if (w.sinceMs > 3_600_000) rust.copy(alpha = .15f) else chip, if (w.sinceMs > 3_600_000) rust else accent)
                TextButton(onClick = { open(w.job.id) }) { Text(t("Open")) }
            }
        }
    }
    Panel(Modifier.enter(6)) {
        Text(t("Quality"), style = MaterialTheme.typography.titleMedium)
        Row { Text(t("Undos today"), Modifier.weight(1f)); Text("${stats.undosToday}", fontWeight = FontWeight.Bold) }
        Row { Text(t("Supervisor corrections today"), Modifier.weight(1f)); Text("${stats.correctionsToday}", fontWeight = FontWeight.Bold) }
        Row { Text(t("Open discrepancy reviews"), Modifier.weight(1f)); Text("${stats.openReviews}", fontWeight = FontWeight.Bold) }
        if (stats.operators.isNotEmpty()) {
            HorizontalDivider(color = hairline)
            Text(t("Handoffs by operator"), style = MaterialTheme.typography.labelLarge)
            stats.operators.forEach { (who, n) -> Row { Text(who, Modifier.weight(1f)); Text("$n", fontWeight = FontWeight.Bold) } }
        }
    }
    Button(onClick = { save.launch("RouteSight-shift-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now))}.pdf") },
        modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(t("Export PDF report")) }
    AnimatedVisibility(status.isNotEmpty()) { Text(status, color = accent) }
}

private fun peakHour(h: IntArray): String {
    val max = h.maxOrNull() ?: 0
    if (max == 0) return "—"
    val i = h.indexOfFirst { it == max }
    return "%02d:00–%02d:00 (%d)".format(i, (i + 1) % 24, max)
}

@Composable
private fun Bar(fraction: Double, color: androidx.compose.ui.graphics.Color) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(fraction) { grow.animateTo(fraction.toFloat().coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxWidth().height(8.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(color, size = Size(size.width * grow.value, size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
}

/** 24 animated bars; the current hour is highlighted. */
@Composable
private fun HourlyChart(hourly: IntArray) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(hourly.sum()) { grow.snapTo(0f); grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val nowHour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val max = (hourly.maxOrNull() ?: 0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "Handoffs per hour: " + hourly.joinToString() }) {
        val gap = 3.dp.toPx(); val bw = (size.width - gap * 23) / 24
        val base = size.height - 16.dp.toPx()
        drawLine(hairline, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        for (i in 0 until 24) {
            val hgt = (base - 4.dp.toPx()) * hourly[i] / max * grow.value
            val x = i * (bw + gap)
            if (hourly[i] > 0) drawRoundRect(if (i == nowHour) amber else accent, Offset(x, base - hgt), Size(bw, hgt), CornerRadius(3.dp.toPx()))
            if (i % 6 == 0) drawContext.canvas.nativeCanvas.drawText("%02d".format(i), x, size.height - 2.dp.toPx(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.dp.toPx(); color = muted.toArgbInt() })
        }
    }
}

private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int =
    android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

/**
 * A4 shift report: summary, stage times, waiting transfers, every transfer with its status,
 * today's handoffs, and corrections/reviews. Built with Android's own PdfDocument (offline).
 */
fun writeShiftReport(
    out: OutputStream, stats: ShiftStats, jobs: List<Job>, history: Map<String, List<Scan>>,
    audits: Map<String, List<AuditEntry>>, reviews: List<Review>, operator: String, now: Long,
): Int {
    val pdf = PdfDocument()
    val pageW = 595; val pageH = 842; val margin = 40f
    val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = 0xff10392f.toInt() }
    val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = 0xff10392f.toInt() }
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = 0xff17201c.toInt() }
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8.5f; color = 0xff56645d.toInt() }
    val rule = Paint().apply { color = 0xffdce3d9.toInt(); strokeWidth = 1f }
    var pageNo = 0
    lateinit var page: PdfDocument.Page
    var y = 0f
    val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    fun newPage() {
        if (pageNo > 0) pdf.finishPage(page)
        pageNo++
        page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        y = margin
        page.canvas.drawText("RouteSight · Northline hub", margin, y, small)
        page.canvas.drawText("Page $pageNo", pageW - margin - 40, y, small)
        y += 18
    }
    fun need(h: Float) { if (y + h > pageH - margin) newPage() }
    fun line(text: String, p: Paint = body, gap: Float = 14f, x: Float = margin) { need(gap); page.canvas.drawText(text.take(110), x, y, p); y += gap }
    fun section(name: String) { need(34f); y += 8; page.canvas.drawText(name, margin, y, head); y += 6; page.canvas.drawLine(margin, y, pageW - margin, y, rule); y += 14 }
    fun row(cols: List<String>, xs: List<Float>, p: Paint = body) {
        need(14f); cols.forEachIndexed { i, c -> page.canvas.drawText(c.take(if (i == 0) 34 else 22), margin + xs[i], y, p) }; y += 14
    }

    newPage()
    page.canvas.drawText("Shift report", margin, y + 8, title); y += 28
    line("Generated ${fmt.format(Date(now))}" + (if (operator.isNotBlank()) " by $operator" else ""), small)
    section("Summary")
    line("Handoffs confirmed today: ${stats.handoffsToday}")
    line("Transfers placed today: ${stats.placedToday}   ·   placed overall: ${stats.placedTotal}")
    line("Active transfers: ${stats.active}   ·   open discrepancy reviews: ${stats.openReviews}")
    line("Undos today: ${stats.undosToday}   ·   supervisor corrections today: ${stats.correctionsToday}")
    line("Average pickup → drop-off: " + (stats.stageMinutes[0]?.let { "%.1f min".format(it) } ?: "no data"))
    line("Average drop-off → placement: " + (stats.stageMinutes[1]?.let { "%.1f min".format(it) } ?: "no data"))
    if (stats.operators.isNotEmpty()) line("Handoffs by operator: " + stats.operators.entries.joinToString { "${it.key} ${it.value}" })

    section("Waiting longest")
    if (stats.waiting.isEmpty()) line("Every transfer is placed.")
    stats.waiting.forEach { w -> line("${w.job.item} (${w.job.id}) · next ${Warehouse.stages[w.nextStage]} at ${w.job.stops[w.nextStage].code} · " + (if (w.started) "waiting ${ShiftStats.duration(w.sinceMs)}" else "not started")) }

    section("All transfers")
    val xs = listOf(0f, 190f, 300f, 400f)
    row(listOf("Product", "Transfer ID", "Status", "Last location"), xs, small)
    jobs.forEach { j ->
        val scans = history[j.id].orEmpty()
        val status = if (scans.size == 3) "Placed" else "Awaiting " + Warehouse.stages[scans.size].lowercase()
        row(listOf(j.item, j.id, status, scans.lastOrNull()?.location ?: "Dock A05"), xs)
    }

    section("Handoffs today")
    val zone = java.time.ZoneId.systemDefault()
    val dayStart = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    val todays = jobs.flatMap { j -> history[j.id].orEmpty().map { j to it } }
        .filter { (_, s) -> s.time in dayStart..now }
        .sortedBy { it.second.time }
    if (todays.isEmpty()) line("No handoffs today.")
    todays.forEach { (j, s) -> line("${fmt.format(Date(s.time))}  ·  ${Warehouse.verbs[s.stage]} at ${s.location}  ·  ${j.item}" + (if (s.operator.isNotBlank()) "  ·  ${s.operator}" else "")) }

    section("Corrections and reviews")
    val trail = audits.values.flatten().sortedBy { it.time }
    if (trail.isEmpty() && reviews.isEmpty()) line("None recorded.")
    trail.forEach { a -> line("${fmt.format(Date(a.time))}  ·  ${a.action}: ${a.detail}" + (if (a.operator.isNotBlank()) "  ·  ${a.operator}" else "")) }
    reviews.forEach { r -> line("${fmt.format(Date(r.time))}  ·  Review open: ${r.job} ${Warehouse.stages[r.stage]} assigned ${r.expected}, reported ${r.reported}") }

    pdf.finishPage(page)
    pdf.writeTo(out)
    pdf.close()
    return pageNo
}
