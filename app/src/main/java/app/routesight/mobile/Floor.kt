package app.routesight.mobile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** Animated progress (0..1) that replays whenever [path] changes. */
@Composable
private fun routeProgress(path: List<Cell>): Float {
    val progress = remember(path) { Animatable(0f) }
    LaunchedEffect(path) { progress.animateTo(1f, tween(700 + path.size * 30, easing = FastOutSlowInEasing)) }
    return progress.value
}

@Composable
private fun pulse(): Float = rememberInfiniteTransition(label = "pulse")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "pulse-ring").value

/** Top-down floor plan. The route draws itself from the blue start to the orange destination. */
@Composable
fun FloorMap(path: List<Cell>, closed: Cell?) {
    val drawn = routeProgress(path)
    val ring = pulse()
    val cross by animateFloatAsState(if (closed != null) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 320f), label = "closure")
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(13f / 9f).background(Color(0xffe1e7dd), RoundedCornerShape(10.dp))
            .semantics { contentDescription = "Warehouse floor. Route: " + path.joinToString(" to ") { it.code } },
    ) {
        val w = size.width / 13; val h = size.height / 9
        fun center(c: Cell) = Offset((c.x + .5f) * w, (c.y + .5f) * h)
        Warehouse.rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch -> drawRect(if (ch == '#') rack else floorTile, Offset(x * w + 1, y * h + 1), Size(w - 2, h - 2)) }
        }
        val segments = path.zipWithNext()
        val reach = drawn * segments.size
        var head = path.firstOrNull()?.let(::center)
        segments.forEachIndexed { i, (a, b) ->
            val f = (reach - i).coerceIn(0f, 1f)
            if (f > 0f) {
                val end = center(a) + (center(b) - center(a)) * f
                drawLine(forest, center(a), end, w * .16f, cap = StrokeCap.Round)
                head = end
            }
        }
        path.firstOrNull()?.let { drawCircle(sky, w * .29f, center(it)) }
        path.lastOrNull()?.let { end ->
            if (drawn > .98f) drawCircle(amber.copy(alpha = (1f - ring) * .7f), w * (.3f + .55f * ring), center(end), style = Stroke(w * .07f))
            drawCircle(amber, w * .29f, center(end))
        }
        if (drawn < 1f && segments.isNotEmpty()) head?.let { drawCircle(Color.White, w * .17f, it); drawCircle(forest, w * .1f, it) }
        closed?.let { c ->
            val p = center(c); val v = w * .27f * cross
            drawCircle(rust.copy(alpha = .16f * cross), w * .45f, p)
            drawLine(rust, p - Offset(v, v), p + Offset(v, v), 5f, cap = StrokeCap.Round)
            drawLine(rust, p + Offset(v, -v), p + Offset(-v, v), 5f, cap = StrokeCap.Round)
        }
    }
}

/** Isometric overview used on the transfer desk hero card and the intro slides. */
@Composable
fun FloorOverview(target: Cell, closed: Cell?, height: Int = 118) {
    val route = remember(target, closed) { Warehouse.route(Warehouse.dock, target, closed) }
    val drawn = routeProgress(route)
    val ring = pulse()
    Canvas(Modifier.fillMaxWidth().height(height.dp).semantics { contentDescription = "Floor overview from dock A05 to " + target.code }) {
        val unit = min(size.width / 22f, size.height / 12f)
        val origin = Offset(size.width / 2 - 2 * unit, size.height * .08f)
        fun project(x: Float, y: Float, z: Float = 0f) = origin + Offset((x - y) * unit, (x + y) * unit * .45f - z * unit)
        fun face(color: Color, p0: Offset, p1: Offset, p2: Offset, p3: Offset) =
            drawPath(Path().apply { moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close() }, color)
        face(Color(0xff3b6557), project(0f, 0f), project(13f, 0f), project(13f, 9f), project(0f, 9f))
        for (x in 0..13) drawLine(Color(0xff608275), project(x.toFloat(), 0f), project(x.toFloat(), 9f), .8f)
        for (y in 0..9) drawLine(Color(0xff608275), project(0f, y.toFloat()), project(13f, y.toFloat()), .8f)
        fun center(c: Cell) = project(c.x + .5f, c.y + .5f)
        val segments = route.zipWithNext(); val reach = drawn * segments.size
        segments.forEachIndexed { i, (a, b) ->
            val f = (reach - i).coerceIn(0f, 1f)
            if (f > 0f) drawLine(mint, center(a), center(a) + (center(b) - center(a)) * f, unit * .22f, cap = StrokeCap.Round)
        }
        for (y in Warehouse.rows.indices) for (x in Warehouse.rows[y].indices) if (Warehouse.rows[y][x] == '#') {
            val a = x + .06f; val b = y + .06f; val c = x + .94f; val d = y + .94f; val hgt = .58f
            face(Color(0xff799a88), project(a, d), project(c, d), project(c, d, hgt), project(a, d, hgt))
            face(Color(0xff56806c), project(c, b), project(c, d), project(c, d, hgt), project(c, b, hgt))
            face(Color(0xffa7c5b3), project(a, b, hgt), project(c, b, hgt), project(c, d, hgt), project(a, d, hgt))
        }
        drawCircle(Color.White, unit * .31f, center(Warehouse.dock))
        drawCircle(Color(0xffffbb66).copy(alpha = (1f - ring) * .6f), unit * (.45f + .7f * ring), center(target), style = Stroke(unit * .1f))
        drawCircle(Color(0xffffbb66), unit * .45f, center(target))
    }
}

@Composable
fun FloorControl(jobs: List<Job>, history: Map<String, List<Scan>>, closure: String, select: (String) -> Unit) {
    Title(t("Floor control"), t("Choose an aisle closure to update every transfer route."))
    Panel(Modifier.enter(1)) {
        AnimatedContent(closure, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "closure-name") {
            Text(t(it), style = MaterialTheme.typography.titleLarge)
        }
        FloorMap(emptyList(), Warehouse.closures[closure])
        Text(t("Dark blocks are storage racks. A red cross marks a closed aisle."), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    Warehouse.closures.entries.forEachIndexed { i, (name, cell) ->
        ClosureOption(name, cell?.code, closure == name, Modifier.enter(i + 2)) { select(name) }
    }
    Text(t("Scheduled pickup impact"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    val closed = Warehouse.closures[closure]
    val rows = jobs.filter { history[it.id].isNullOrEmpty() }.map { j ->
        Triple(j, Warehouse.route(Warehouse.dock, j.pick, null), Warehouse.route(Warehouse.dock, j.pick, closed))
    }
    val longest = rows.maxOfOrNull { it.third.size }?.coerceAtLeast(1) ?: 1
    val extra = rows.sumOf { (j, base, path) -> if (path.isEmpty()) 0.0 else (path.size - base.size) * 2.5 * j.trips }
    Panel(Modifier.enter(7)) {
        Text(
            if (rows.isEmpty()) t("No unstarted pickups are scheduled.") else t("Extra walking for scheduled trips: %s m", "%.1f".format(extra)),
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        rows.forEach { (j, base, path) ->
            val fraction by animateFloatAsState(if (path.isEmpty()) 1f else path.size.toFloat() / longest, tween(650, easing = FastOutSlowInEasing), label = "impact")
            val delta = (path.size - base.size) * 2.5 * j.trips
            Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(j.item, fontWeight = FontWeight.SemiBold)
                        Text(t("%s  ·  Dock A05 → %s  ·  %d trip(s)", j.id, j.pick.code, j.trips), style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                    when {
                        path.isEmpty() -> Pill(t("Blocked"), rust.copy(alpha = .14f), rust)
                        delta > 0 -> Pill("+${"%.1f".format(delta)} m", amber.copy(alpha = .18f), Color(0xff8a4f12))
                        else -> Pill(t("%d moves", path.size - 1))
                    }
                }
                Box(Modifier.fillMaxWidth().height(6.dp).background(track, CircleShape)) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(if (path.isEmpty()) rust else accent, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun ClosureOption(name: String, code: String?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val container by animateColorAsState(if (selected) mint.copy(alpha = if (AppSettings.dark) .18f else .45f) else surface, label = "closure-bg")
    val edge by animateColorAsState(if (selected) accent else hairline, label = "closure-edge")
    Surface(
        onClick = onClick, interactionSource = source, color = container, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, edge), modifier = modifier.fillMaxWidth().pressScale(source),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).background(if (selected) forest else Color.Transparent, CircleShape)
                .then(if (selected) Modifier else Modifier.background(chip, CircleShape)), contentAlignment = Alignment.Center) {
                if (selected) Glyph("Check", Color.White, 14.dp)
            }
            Spacer(Modifier.width(12.dp))
            Text(t(name) + (code?.let { " · $it" } ?: ""), Modifier.weight(1f), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
