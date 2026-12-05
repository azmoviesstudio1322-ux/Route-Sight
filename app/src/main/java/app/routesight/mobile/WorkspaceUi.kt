package app.routesight.mobile

import android.content.SharedPreferences
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

val destinations = listOf("Work", "Floor", "Photo", "Profile")

@Composable
fun Brand() {
    Row(
        Modifier.fillMaxWidth().background(forest)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.route_mark), null, Modifier.size(38.dp))
        Text(t("RouteSight"), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(mint, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(t("Northline hub"), color = mint, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun NavBar(current: String, wide: Boolean, go: (String) -> Unit) {
    if (wide) NavigationRail(containerColor = surface, windowInsets = WindowInsets(0)) {
        Spacer(Modifier.height(8.dp))
        destinations.forEach {
            NavigationRailItem(
                selected = it == current, onClick = { go(it) }, icon = { Glyph(it, if (it == current) forest else accent) }, label = { Text(t(it)) },
                colors = NavigationRailItemDefaults.colors(indicatorColor = mint),
            )
        }
    } else NavigationBar(containerColor = surface, tonalElevation = 0.dp) {
        destinations.forEach {
            NavigationBarItem(
                selected = it == current, onClick = { go(it) }, icon = { Glyph(it, if (it == current) forest else accent) }, label = { Text(t(it)) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = mint),
            )
        }
    }
}

@Composable
fun Queue(jobs: List<Job>, history: Map<String, List<Scan>>, closed: Cell?, open: (String) -> Unit, audits: Map<String, List<AuditEntry>> = emptyMap(), selected: String? = null, create: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    val complete = history.values.count { it.size == 3 }
    val active by animateIntAsState(jobs.size - complete, tween(700), label = "active")
    val placed by animateIntAsState(complete, tween(700), label = "placed")
    Box(
        Modifier.fillMaxWidth().enter(0).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(forest, forestLight, forest))),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("Transfer desk"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 32.sp)
            Text(t("%d active transfers   /   %d placed", active, placed), color = mint)
            jobs.firstOrNull { history[it.id].isNullOrEmpty() }?.let { next ->
                FloorOverview(next.pick, closed)
                Text(t("Next pickup   ·   Dock A05 → %s", next.pick.code), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(2.dp))
            Button(onClick = create, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = forest)) { Text(t("Create transfer")) }
        }
    }
    Text(t("Transfer queue"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 6.dp))
    var scanning by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    if (scanning) ScannerDialog(t("Find by shelf code"), t("Scan a shelf or bin label"), { scanning = false }) { code ->
        val value = code.trim().uppercase().removePrefix("LOC:").take(24)
        scanFeedback(view, true); query = value; scanning = false
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(t("Search product, transfer ID or shelf code")) }, singleLine = true,
        shape = RoundedCornerShape(14.dp), trailingIcon = { IconButton(onClick = { scanning = true }) { Glyph("Scan", accent, 22.dp) } })
    Warehouse.parse(query.trim())?.let { cell -> ShelfLookup(cell, jobs, history, open) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("All", "Active", "Placed").forEach { f ->
            val check: (@Composable () -> Unit)? = if (filter == f) { { Glyph("Check", forest, 16.dp) } } else null
            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(t(f)) }, leadingIcon = check)
        }
    }
    val q = query.trim()
    val visible = jobs.filter { j ->
        val done = history[j.id].orEmpty().size == 3
        (filter == "All" || (filter == "Placed") == done) &&
            (j.item.contains(q, true) || j.id.contains(q, true) || j.stops.any { it.code.equals(q, true) })
    }
    AnimatedVisibility(visible.isEmpty()) { Text(t("No transfers match this view."), color = muted) }
    visible.forEachIndexed { i, j -> key(j.id, filter) { JobCard(j, history[j.id].orEmpty().size, i, j.id == selected) { open(j.id) } } }
    HistoryExport(jobs, history, audits)
}

@Composable
private fun JobCard(j: Job, stage: Int, index: Int, selected: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, interactionSource = source, shape = RoundedCornerShape(18.dp), color = surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else hairline), modifier = Modifier.fillMaxWidth().enter(index + 1).pressScale(source),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(j.id, style = MaterialTheme.typography.labelMedium, color = accent, modifier = Modifier.weight(1f), maxLines = 1)
                if (stage == 3) Pill(t("Placed")) else Pill(t(Warehouse.stages[stage]), chip, accent)
            }
            Text(j.item, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(if (stage == 3) t("Placed at %s", j.bin.code) else t("%s at %s", t(Warehouse.stages[stage]), j.stops[stage].code), color = accent)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) {
                    val fill by animateFloatAsState(if (it < stage) 1f else 0f, tween(600, delayMillis = 200 + it * 120, easing = FastOutSlowInEasing), label = "seg")
                    Box(Modifier.weight(1f).height(5.dp).background(track, CircleShape)) {
                        Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(accent, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
fun Profile(
    prefs: SharedPreferences, name: String, save: (String) -> Unit, jobs: List<Job>, history: Map<String, List<Scan>>,
    reviews: List<Review>, resolve: (Long) -> Unit, go: (String) -> Unit, audits: Map<String, List<AuditEntry>> = emptyMap(),
    ledger: Ledger? = null, onRestored: () -> Unit = {},
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(name) }
    var role by remember { mutableStateOf(prefs.getString("role", "Warehouse operator") ?: "Warehouse operator") }
    var roleDraft by rememberSaveable { mutableStateOf(role) }
    Title(t("Operator profile"), t("Your workspace and handoff records on this device."))
    Panel(Modifier.enter(1)) {
        Box(Modifier.size(56.dp).background(mint, CircleShape), contentAlignment = Alignment.Center) {
            AnimatedContent(name.take(1).uppercase(), label = "avatar") { Text(it, fontWeight = FontWeight.Bold, color = forest, fontSize = 24.sp) }
        }
        AnimatedContent(editing, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "edit") { edit ->
            if (edit) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft, { draft = it.take(48) }, label = { Text(t("Display name")) }, singleLine = true)
                OutlinedTextField(roleDraft, { roleDraft = it.take(48) }, label = { Text(t("Role")) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = draft.isNotBlank() && roleDraft.isNotBlank(), onClick = {
                        role = roleDraft.trim(); prefs.edit().putString("role", role).apply(); save(draft.trim()); editing = false
                    }) { Text(t("Save profile")) }
                    TextButton(onClick = { editing = false }) { Text(t("Cancel")) }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.headlineSmall)
                Text("$role  ·  Northline hub", color = muted)
                TextButton(onClick = { draft = name; roleDraft = role; editing = true }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(t("Edit profile")) }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.enter(2)) {
        CountStat(history.values.sumOf { it.size }, "Handoffs on device", Modifier.weight(1f))
        CountStat(history.values.count { it.size == 3 }, "Transfers placed", Modifier.weight(1f))
    }
    if (reviews.isNotEmpty()) Panel(Modifier.enter(3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Discrepancy reviews"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Pill(t("%d open", reviews.size), rust.copy(alpha = .14f), rust)
        }
        reviews.forEach { r ->
            key(r.id) {
                val item = jobs.find { it.id == r.job }?.item ?: r.job
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("$item  ·  ${t(Warehouse.stages[r.stage])}", fontWeight = FontWeight.SemiBold)
                    Text(t("Assigned %s, reported %s", r.expected, r.reported), color = rust)
                    Text(DateFormat.getDateTimeInstance().format(Date(r.time)) + if (r.operator.isBlank()) "" else "  ·  ${r.operator}", style = MaterialTheme.typography.bodySmall, color = muted)
                    TextButton(onClick = { resolve(r.id) }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(t("Mark resolved")) }
                }
                HorizontalDivider(color = hairline)
            }
        }
    }
    Panel(Modifier.enter(4)) {
        Text(t("Workspace tools"), style = MaterialTheme.typography.titleLarge)
        listOf("Dashboard" to "Shift dashboard", "Photo" to "Find a product by photo", "Floor" to "Floor control", "Practice" to "Map practice", "Guide" to "Operator guide",
            "Intro" to "Replay introduction", "Work" to "Transfer desk").forEach { (route, label) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { go(route) }.padding(vertical = 12.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(t(label), Modifier.weight(1f)); Glyph("Next", accent, 16.dp)
            }
            HorizontalDivider(color = hairline)
        }
        HistoryExport(jobs, history, audits)
    }
    Panel(Modifier.enter(5)) { SettingsPanel(prefs) }
    if (ledger != null) Panel(Modifier.enter(6)) { BackupPanel(ledger, onRestored) }
    Panel(Modifier.enter(7)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph("Offline", accent, 22.dp); Spacer(Modifier.width(10.dp))
            Text(t("Works fully offline"), style = MaterialTheme.typography.titleMedium)
        }
        Text(t("Transfers, photos, matching and label scanning run on this phone. RouteSight has no internet permission, so nothing leaves the device unless you export it."), color = muted)
    }
}


/** What is at a shelf now and what is headed there, from the last confirmed handoffs. */
@Composable
fun ShelfLookup(cell: Cell, jobs: List<Job>, history: Map<String, List<Scan>>, open: (String) -> Unit) {
    val here = jobs.filter { history[it.id].orEmpty().lastOrNull()?.location == cell.code }
    val coming = jobs.filter { j -> val n = history[j.id].orEmpty().size; n < 3 && j.stops[n] == cell }
    Panel(Modifier.enter(0)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Shelf %s", cell.code), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Pill(if (Warehouse.rows[cell.y][cell.x] == '#') t("Rack") else t("Floor square"), chip, accent)
        }
        Text(t("Products here now"), style = MaterialTheme.typography.labelLarge, color = muted)
        if (here.isEmpty()) Text(t("Nothing is confirmed at this location."), color = muted)
        here.forEach { j -> ShelfRow(j, t("Last confirmed here"), open) }
        Text(t("Heading here next"), style = MaterialTheme.typography.labelLarge, color = muted)
        if (coming.isEmpty()) Text(t("No transfer is due here next."), color = muted)
        coming.forEach { j -> ShelfRow(j, t("Next: %s", t(Warehouse.stages[history[j.id].orEmpty().size])), open) }
    }
}

@Composable
private fun ShelfRow(j: Job, note: String, open: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open(j.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(j.item, fontWeight = FontWeight.SemiBold)
            Text("${j.id}  ·  $note", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Glyph("Next", accent, 16.dp)
    }
}

/** Display, language and feedback preferences. Applied instantly and remembered. */
@Composable
fun SettingsPanel(prefs: SharedPreferences) {
    fun save() = AppSettings.save(prefs)
    Text(t("Display and feedback"), style = MaterialTheme.typography.titleLarge)
    Text(t("Theme"), style = MaterialTheme.typography.labelLarge, color = muted)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
            FilterChip(selected = AppSettings.theme == key, onClick = { AppSettings.theme = key; save() }, label = { Text(t(label)) })
        }
    }
    Text(t("Language"), style = MaterialTheme.typography.labelLarge, color = muted)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("en" to "English", "hi" to "हिन्दी").forEach { (key, label) ->
            FilterChip(selected = AppSettings.language == key, onClick = { AppSettings.language = key; save() }, label = { Text(label) })
        }
    }
    SettingSwitch(t("Large text"), t("Bigger text on every screen, for gloves and dim aisles."), AppSettings.largeText) { AppSettings.largeText = it; save() }
    SettingSwitch(t("Vibration"), t("One buzz for a correct code, two for a wrong one."), AppSettings.vibrate) { AppSettings.vibrate = it; save() }
    SettingSwitch(t("Scan sound"), t("Beep when a label or code is read."), AppSettings.sound) { AppSettings.sound = it; save() }
}

@Composable
private fun SettingSwitch(title: String, detail: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { change(!checked) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Switch(checked = checked, onCheckedChange = change)
    }
}
