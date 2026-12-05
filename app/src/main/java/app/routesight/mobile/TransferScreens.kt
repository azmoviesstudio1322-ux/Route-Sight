package app.routesight.mobile

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun TransferScreen(
    j: Job, events: List<Scan>, closure: String, db: Ledger, labelVerified: Boolean,
    back: () -> Unit, finish: () -> Unit, scanLabel: () -> Unit, showLabel: () -> Unit,
    onConfirm: (Int, String) -> String?, onReview: (Int, String, String) -> Unit,
    audit: List<AuditEntry> = emptyList(), operator: String = "", onCorrect: (String, String) -> String? = { _, _ -> null },
) {
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val stage = events.size
    val target = j.stops.getOrNull(stage)
    val start = j.stops.getOrNull(stage - 1) ?: Warehouse.dock
    val closed = Warehouse.closures[closure]
    BackLink(t("All transfers"), back)
    Title(j.item, j.id + "   ·   " + (events.lastOrNull()?.let { t("Last confirmed at %s", it.location) } ?: t("Awaiting first pickup")))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(1)) {
        if (stage == 0) {
            if (labelVerified) Pill(t("✓ Label verified")) else FilledTonalButton(onClick = scanLabel) {
                Glyph("Scan", forest, 18.dp); Spacer(Modifier.width(8.dp)); Text(t("Scan product label"))
            }
        }
        TextButton(onClick = showLabel) { Text(t("Show label")) }
    }
    Panel(Modifier.enter(2)) {
        Text(t("Transfer itinerary"), style = MaterialTheme.typography.titleMedium)
        j.stops.forEachIndexed { i, c ->
            val pop = remember { Animatable(if (i < stage - 1) 1f else 0f) }
            LaunchedEffect(i < stage) { pop.animateTo(if (i < stage) 1f else 0f, spring(dampingRatio = .4f, stiffness = 400f)) }
            Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (i == stage) 10.dp else 8.dp).background(if (i == stage) amber else track, CircleShape))
                    if (pop.value > 0.01f) Box(
                        Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.background(forest, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Glyph("Check", Color.White, 14.dp) }
                }
                Spacer(Modifier.width(10.dp))
                Text(t(Warehouse.stages[i]), Modifier.weight(1f), fontWeight = if (i == stage) FontWeight.SemiBold else FontWeight.Normal)
                Text(c.code, fontWeight = FontWeight.Bold, color = accent)
            }
        }
    }
    if (target != null) {
        val route = remember(start, target, closed) { Warehouse.route(start, target, closed) }
        Stat(target.code, t("Next checkpoint · %s", t(Warehouse.stages[stage])), Modifier.fillMaxWidth().enter(3))
        Text(t("From %s", start.code) + "   ·   " + (if (route.isEmpty()) t("Route blocked") else t("%d moves / %s m", route.size - 1, "${(route.size - 1) * 2.5}")) + "   ·   " + t(closure), color = muted)
        FloorMap(route, closed)
        if (route.isNotEmpty()) Text(t("Follow the green line from the blue start to the orange destination."), fontSize = 13.sp, color = muted)
        else Text(t("The selected aisle closure blocks this checkpoint. Open Floor to change it."), color = rust)
        var input by rememberSaveable(j.id, stage) { mutableStateOf("") }
        var error by rememberSaveable(j.id, stage) { mutableStateOf("") }
        var reported by rememberSaveable(j.id, stage) { mutableStateOf("") }
        var reviewed by rememberSaveable(j.id, stage) { mutableStateOf(false) }
        var shakes by remember { mutableIntStateOf(0) }
        val shake = shakeOffset(shakes)
        var scanning by remember { mutableStateOf(false) }
        if (scanning) ScannerDialog(t("Scan shelf code"), t("%s at %s", t(Warehouse.stages[stage]), target.code), { scanning = false }) { code ->
            val value = code.trim().uppercase().removePrefix("LOC:").take(12)
            scanFeedback(view, Warehouse.parse(value) == target)
            input = value; error = ""; reported = ""; scanning = false
        }
        OutlinedTextField(
            input, { input = it.uppercase(); error = ""; reported = ""; reviewed = false },
            Modifier.fillMaxWidth().graphicsLayer { translationX = shake },
            label = { Text(t("Location code on the physical label")) }, singleLine = true, isError = error.isNotEmpty(),
            trailingIcon = { IconButton(onClick = { scanning = true }) { Glyph("Scan", accent, 22.dp) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
        )
        if (error.isNotBlank()) Text(tm(error), color = rust)
        AnimatedVisibility(reported.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            MismatchCard(j, stage, target.code, reported, reviewed,
                checkAgain = { input = ""; error = ""; reported = "" },
                requestReview = { onReview(stage, target.code, reported); reviewed = true })
        }
        key(j.id, stage) { PhotoSlot(db, j.id, stage, true, "Attach checkpoint photo") }
        Button(
            onClick = {
                focus.clearFocus()
                val e = onConfirm(stage, input)
                scanFeedback(view, e == null)
                if (e != null) {
                    error = e; shakes++
                    if (Warehouse.parse(input) != target) reported = input.trim().uppercase().ifEmpty { "—" }
                }
            },
            enabled = input.isNotBlank() && route.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(t("Confirm " + Warehouse.stages[stage].lowercase())) }
    } else {
        Stat(j.bin.code, t("Placement confirmed"), Modifier.fillMaxWidth().enter(3))
        Text(t("All three handoffs are recorded. The product’s last confirmed location is bin %s.", j.bin.code))
        Button(onClick = finish, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(t("Return to transfer desk")) }
    }
    Panel { ReferenceLibrary(db, j.id) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("Movement history"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (events.isNotEmpty()) CorrectionLauncher(events.last(), operator, onCorrect)
    }
    if (events.isEmpty() && audit.isEmpty()) Text(t("The first confirmed pickup will appear here."), color = muted)
    val timeline: List<Pair<Long, Any>> = (events.map { it.time to it as Any } + audit.map { it.time to it as Any }).sortedByDescending { it.first }
    timeline.forEachIndexed { i, (_, item) ->
        Row(Modifier.enter(i + 4)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 20.dp, end = 10.dp)) {
                Box(Modifier.size(12.dp).background(if (item is AuditEntry) amber else if (i == 0) accent else Color(0xff9bb0a3), CircleShape))
            }
            when (item) {
                is Scan -> Panel {
                    Text(handoff(item.stage, item.location), fontWeight = FontWeight.Bold)
                    Text(DateFormat.getDateTimeInstance().format(Date(item.time)) + if (item.operator.isBlank()) "" else "  ·  ${item.operator}", color = muted)
                    StoredPhoto(db, j.id, item.stage, 0)
                }
                is AuditEntry -> Surface(color = if (AppSettings.dark) Color(0xff2f2414) else Color(0xfffff6e8), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, if (AppSettings.dark) Color(0xff5a4424) else Color(0xfff0d7ae)), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t(item.action), color = if (AppSettings.dark) Color(0xffffc98a) else Color(0xff8a4f12), style = MaterialTheme.typography.labelLarge)
                        Text(item.detail, fontWeight = FontWeight.SemiBold)
                        Text(DateFormat.getDateTimeInstance().format(Date(item.time)) + if (item.operator.isBlank()) "" else "  ·  by ${item.operator}", color = muted)
                    }
                }
            }
        }
    }
}

/** Supervisor correction: reopens the latest checkpoint; name and reason go into the history. */
@Composable
private fun CorrectionLauncher(last: Scan, operator: String, onCorrect: (String, String) -> String?) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(t("Correct last record")) }
    if (open) {
        var name by rememberSaveable { mutableStateOf(operator) }
        var reason by rememberSaveable { mutableStateOf("") }
        var error by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(t("Correct %s record", t(Warehouse.stages[last.stage]).lowercase())) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("This reopens “%s” so it can be confirmed again. The original time and your reason stay in the history.", handoff(last.stage, last.location)), color = muted)
                    OutlinedTextField(name, { name = it.take(48); error = "" }, label = { Text(t("Supervisor name")) }, singleLine = true)
                    OutlinedTextField(reason, { reason = it.take(160); error = "" }, label = { Text(t("Reason")) }, minLines = 2)
                    if (error.isNotEmpty()) Text(tm(error), color = rust)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val e = onCorrect(name, reason)
                    if (e == null) { open = false } else { error = e }
                }) { Text(t("Reopen checkpoint")) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
fun NewTransfer(back: () -> Unit, save: (Job) -> Unit) {
    var item by rememberSaveable { mutableStateOf("") }
    var pick by rememberSaveable { mutableStateOf("") }
    var drop by rememberSaveable { mutableStateOf("") }
    var bin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var shakes by remember { mutableIntStateOf(0) }
    val shake = shakeOffset(shakes)
    BackLink(t("Transfer desk"), back)
    Title(t("Create transfer"), t("Use the printed floor codes for each handoff. For example, M05 → I05 → E09."))
    @Composable
    fun field(v: String, label: String, index: Int, code: Boolean, change: (String) -> Unit) {
        val valid = !code || v.isBlank() || Warehouse.parse(v) != null
        val support: (@Composable () -> Unit)? = if (code && v.isNotBlank()) {
            { Text(if (valid) t("Walkable floor square") else t("Not a walkable code (A01–M09, outside racks)")) }
        } else null
        OutlinedTextField(
            v, change, Modifier.fillMaxWidth().enter(index), label = { Text(t(label)) }, singleLine = true, isError = !valid,
            supportingText = support,
            keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
    }
    field(item, "Product name", 1, false) { item = it.take(72) }
    field(pick, "Pickup location", 2, true) { pick = it.uppercase().take(3) }
    field(drop, "Drop-off location", 3, true) { drop = it.uppercase().take(3) }
    field(bin, "Final placement bin", 4, true) { bin = it.uppercase().take(3) }
    val cells = listOf(pick, drop, bin).mapNotNull(Warehouse::parse)
    if (cells.size == 3 && cells.distinct().size == 3) {
        val route = cells.zipWithNext().flatMapIndexed { i, (a, b) -> Warehouse.route(a, b, null).let { if (i == 0) it else it.drop(1) } }
        Panel(Modifier.enter(5)) {
            Text(t("Route preview"), style = MaterialTheme.typography.titleMedium)
            FloorMap(route, null)
            Text("$pick → $drop → $bin   ·   " + t("%d moves", (route.size - 1).coerceAtLeast(0)), color = muted)
        }
    }
    if (error.isNotEmpty()) Text(t(error), color = rust, modifier = Modifier.graphicsLayer { translationX = shake })
    Button(onClick = {
        if (item.isBlank() || cells.size != 3 || cells.distinct().size != 3) { error = "Enter a product name and three distinct walkable locations."; shakes++ }
        else save(Job("TR-" + UUID.randomUUID().toString(), item.trim(), cells[0], cells[1], cells[2]))
    }, modifier = Modifier.height(48.dp)) { Text(t("Save transfer")) }
}
