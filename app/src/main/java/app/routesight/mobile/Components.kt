package app.routesight.mobile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Scrollable, width-limited page body shared by every screen. */
@Composable
fun ScreenColumn(wide: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 840.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = if (wide) 28.dp else 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Title(name: String, detail: String) {
    Column(Modifier.fillMaxWidth().enter(0), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, style = MaterialTheme.typography.headlineMedium, color = accent)
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = muted)
    }
}

/** Fades and lifts content in once when it first appears. [index] staggers lists. */
@Composable
fun Modifier.enter(index: Int = 0): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(420, delayMillis = (index * 55).coerceAtMost(330), easing = FastOutSlowInEasing),
        label = "enter",
    )
    return this.graphicsLayer { alpha = p; translationY = (1f - p) * 22.dp.toPx() }
}

/** Subtle shrink while pressed, for tappable cards. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }
}

/** Horizontal shake offset in px. Increment [trigger] to play it. */
@Composable
fun shakeOffset(trigger: Int): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) for (x in listOf(18f, -15f, 11f, -7f, 3f, 0f)) a.animateTo(x, tween(45))
    }
    return a.value
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = surface, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, hairline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Dark highlight tile. The value slides when it changes (e.g. next checkpoint). */
@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Brush.linearGradient(listOf(forest, forestLight)), RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
        AnimatedContent(value, transitionSpec = {
            (slideInVertically(tween(320)) { it } + fadeIn()) togetherWith (slideOutVertically(tween(240)) { -it } + fadeOut())
        }, label = "stat-value") { Text(it, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
        AnimatedContent(label, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "stat-label") {
            Text(it, color = mint)
        }
    }
}

/** Stat tile whose number counts up. */
@Composable
fun CountStat(value: Int, label: String, modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val shown by animateIntAsState(if (started) value else 0, tween(900, easing = FastOutSlowInEasing), label = "count")
    Column(modifier.background(Brush.linearGradient(listOf(forest, forestLight)), RoundedCornerShape(18.dp)).padding(16.dp)) {
        Text(shown.toString(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(label, color = mint)
    }
}

@Composable
fun BackLink(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(start = 4.dp, end = 12.dp)) {
        Glyph("Back", accent, 18.dp); Spacer(Modifier.width(6.dp)); Text(label)
    }
}

@Composable
fun Pill(text: String, container: Color = mint, content: Color = forest) {
    Text(
        text, color = content, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.background(container, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Small line icons drawn on a 24-unit grid, so the app needs no icon library. */
@Composable
fun Glyph(name: String, tint: Color, size: Dp = 23.dp) {
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, this.size.height / 24f, Offset.Zero) {
            val stroke = Stroke(1.8f, cap = StrokeCap.Round)
            fun line(vararg v: Int) {
                val p = Path().apply { moveTo(v[0].toFloat(), v[1].toFloat()); for (i in 2 until v.size step 2) lineTo(v[i].toFloat(), v[i + 1].toFloat()) }
                drawPath(p, tint, style = stroke)
            }
            when (name) {
                "Work" -> { line(2, 8, 12, 3, 22, 8, 12, 13, 2, 8, 2, 17, 12, 22, 22, 17, 22, 8); line(12, 13, 12, 22) }
                "Floor" -> { line(3, 5, 9, 2, 16, 5, 21, 3, 21, 19, 15, 22, 9, 19, 3, 21, 3, 5); line(9, 2, 9, 19); line(16, 5, 16, 21) }
                "Photo" -> { line(2, 7, 7, 7, 9, 4, 15, 4, 17, 7, 22, 7, 22, 20, 2, 20, 2, 7); drawCircle(tint, 4f, Offset(12f, 13f), style = stroke) }
                "Scan" -> { line(3, 8, 3, 3, 8, 3); line(16, 3, 21, 3, 21, 8); line(21, 16, 21, 21, 16, 21); line(8, 21, 3, 21, 3, 16); line(6, 12, 18, 12) }
                "Back" -> line(15, 4, 7, 12, 15, 20)
                "Next" -> line(9, 4, 17, 12, 9, 20)
                "Check" -> line(4, 12, 10, 18, 20, 6)
                "Offline" -> { line(4, 4, 20, 20); line(2, 9, 6, 6); line(9, 5, 22, 9); line(6, 13, 10, 11); line(14, 11, 18, 13); drawCircle(tint, 1.4f, Offset(12f, 18f)) }
                else -> { drawCircle(tint, 4f, Offset(12f, 7f), style = stroke); line(3, 21, 4, 17, 8, 14, 16, 14, 20, 17, 21, 21) }
            }
        }
    }
}
