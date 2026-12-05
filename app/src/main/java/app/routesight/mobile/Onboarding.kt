package app.routesight.mobile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class Slide(val kicker: String, val title: String, val body: String)

private val slides = listOf(
    Slide("Transfer desk", "Every handoff, accounted for", "Track each product from pickup through staging to its final bin, with a timestamp and operator on every checkpoint."),
    Slide("Live routing", "Follow the shortest open route", "Routes redraw around racks and closed aisles, so the cart always takes the quickest walkable path."),
    Slide("Verify on the spot", "Scan labels, attach photos", "Confirm codes at the shelf, scan product labels and match packaging photos with the on-device visual search."),
    Slide("Private by design", "Works fully offline", "Everything runs and stays on this phone. No account, no network, no waiting for signal on the warehouse floor."),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Onboarding(done: () -> Unit) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == slides.lastIndex
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(forest, Color(0xff0b2a22))))
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(12.dp))
                Text(t("RouteSight"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = done, colors = ButtonDefaults.textButtonColors(contentColor = mint)) { Text(t("Skip")) }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction)
                SlidePage(slides[page], page, offset)
            }
            Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Dots(pager)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { if (last) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = forest),
                    modifier = Modifier.height(52.dp).animateContentSize(),
                ) {
                    AnimatedContent(last, transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                    }, label = "cta") { end ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (end) t("Get started") else t("Next"), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp)); Glyph("Next", forest, 16.dp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Dots(pager: PagerState) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(slides.size) { i ->
            val selected = pager.currentPage == i
            val width by animateDpAsState(if (selected) 26.dp else 8.dp, spring(dampingRatio = .7f, stiffness = 380f), label = "dot")
            Box(Modifier.height(8.dp).width(width).background(if (selected) mint else Color.White.copy(alpha = .3f), CircleShape))
        }
    }
}

@Composable
private fun SlidePage(slide: Slide, index: Int, offset: Float) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 300.dp).aspectRatio(1.15f)
                .graphicsLayer {
                    translationX = offset * size.width * .45f
                    alpha = 1f - offset.absoluteValue.coerceIn(0f, 1f) * .8f
                    val s = 1f - offset.absoluteValue.coerceIn(0f, 1f) * .15f
                    scaleX = s; scaleY = s
                }
                .background(Color.White.copy(alpha = .06f), RoundedCornerShape(28.dp)).padding(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (index) {
                0 -> FloorOverview(Cell(12, 4), null, height = 190)
                1 -> RouteSlide()
                2 -> ScanFrame(Modifier.fillMaxSize())
                else -> OfflineArt(Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(32.dp))
        Column(
            Modifier.graphicsLayer { translationX = offset * size.width * .2f; alpha = 1f - offset.absoluteValue.coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(t(slide.kicker).uppercase(), color = mint, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.5.sp)
            Text(t(slide.title), color = Color.White, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(t(slide.body), color = Color.White.copy(alpha = .78f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Route that redraws around a closure every few seconds. */
@Composable
private fun RouteSlide() {
    val closures = listOf<Cell?>(null, Cell(6, 4), null, Cell(8, 4))
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(2600); step = (step + 1) % closures.size } }
    val closed = closures[step]
    val path = remember(closed) { Warehouse.route(Warehouse.dock, Cell(12, 4), closed) }
    Box(Modifier.clip(RoundedCornerShape(16.dp))) { FloorMap(path, closed) }
}

/** Phone with a check, surrounded by a crossed-out signal: offline by design. */
@Composable
fun OfflineArt(modifier: Modifier = Modifier) {
    val breathe by rememberInfiniteTransition(label = "offline")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    Canvas(modifier) {
        val u = size.minDimension / 100
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(mint.copy(alpha = .10f + .08f * breathe), u * (40 + 4 * breathe), c)
        val phone = Size(34 * u, 58 * u)
        drawRoundRect(Color.White, c - Offset(phone.width / 2, phone.height / 2), phone, CornerRadius(6 * u), style = Stroke(2.4f * u))
        drawLine(Color.White, c + Offset(-5 * u, 24 * u), c + Offset(5 * u, 24 * u), 2.4f * u, cap = StrokeCap.Round)
        drawCircle(mint, 10 * u, c - Offset(0f, 4 * u))
        drawLine(forest, c + Offset(-5 * u, -4 * u), c + Offset(-1.5f * u, 0f), 2.4f * u, cap = StrokeCap.Round)
        drawLine(forest, c + Offset(-1.5f * u, 0f), c + Offset(5 * u, -8 * u), 2.4f * u, cap = StrokeCap.Round)
        val s = c + Offset(30 * u, -28 * u)
        for (r in listOf(5f, 9f, 13f)) drawArc(Color.White.copy(alpha = .55f), 225f, 90f, false, s - Offset(r * u, r * u - 6 * u), Size(2 * r * u, 2 * r * u), style = Stroke(2f * u, cap = StrokeCap.Round))
        drawLine(Color(0xffffbb66), s + Offset(-14 * u, -10 * u), s + Offset(14 * u, 14 * u), 2.6f * u, cap = StrokeCap.Round)
    }
}
