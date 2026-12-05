package app.routesight.mobile

import kotlin.random.Random
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import java.util.PriorityQueue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

class RouteExercise(seed:Int, val variant:Boolean, val family:Int) {
    private val random=Random(seed)
    val width=random.nextInt(8,13)
    val height=random.nextInt(6,10)
    private val barrier=random.nextInt(2,width-2)
    private val passage=random.nextInt(1,height-1)
    private val bypass=(passage+random.nextInt(1,height))%height
    val start=Cell(0,passage)
    val goal=Cell(width-1,passage)
    fun open(c:Cell) = c.x in 0 until width && c.y in 0 until height &&
        (c.x!=barrier || (!variant && c.y==passage) || (family!=0 && c.y==bypass))

    // Including arrival direction makes minimum turns independent of path length.
    private data class State(val cell:Cell,val direction:Int)
    private data class Visit(val state:State,val cost:Int)
    fun answer():String {
        val initial=State(start,-1)
        val best=mutableMapOf(initial to 0)
        val frontier=PriorityQueue(compareBy<Visit>{it.cost})
        frontier.add(Visit(initial,0))
        val offsets=listOf(Cell(0,-1),Cell(1,0),Cell(0,1),Cell(-1,0))
        while(frontier.isNotEmpty()) {
            val (state,cost)=frontier.remove()
            if(cost!=best[state]) continue
            if(state.cell==goal) return if(family==0) "yes" else cost.toString()
            offsets.forEachIndexed { dir,delta->
                val next=State(Cell(state.cell.x+delta.x,state.cell.y+delta.y),dir)
                val weight=if(family!=2 || (state.direction!=-1 && state.direction!=dir)) 1 else 0
                if(open(next.cell) && cost+weight<(best[next] ?: Int.MAX_VALUE)) {
                    best[next]=cost+weight
                    frontier.add(Visit(next,cost+weight))
                }
            }
        }
        return "no"
    }
}

@Composable fun GeneratedPractice() {
    var seed by rememberSaveable {mutableIntStateOf(Random.nextInt())}
    var idx by rememberSaveable {mutableIntStateOf(0)}
    var input by rememberSaveable {mutableStateOf("")}
    var checked by rememberSaveable {mutableStateOf(false)}
    var score by rememberSaveable {mutableIntStateOf(0)}
    AnimatedContent(idx, transitionSpec = {
        (slideInHorizontally(tween(350)) { it / 2 } + fadeIn(tween(350))) togetherWith (slideOutHorizontally(tween(250)) { -it / 3 } + fadeOut(tween(200)))
    }, label = "generated-question") { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (shown == 6) {
                Stat("$score / 6", t("Correct answers"), Modifier.fillMaxWidth())
                Text(t("Session complete · %d of 6 correct.", score))
                Button(onClick = { idx = 0; seed = Random.nextInt(); score = 0; checked = false; input = "" }) { Text(t("Generate another set")) }
            } else {
                val family = shown / 2
                val board = remember(seed, shown) { RouteExercise(seed + family, shown % 2 == 1, family) }
                val expected = remember(board) { board.answer() }
                Text(t("Generated map %d of 6  ·  Pair %d", shown + 1, family + 1))
                LinearProgressIndicator(progress = { (shown + 1) / 6f }, modifier = Modifier.fillMaxWidth(), color = accent, trackColor = track)
                val reveal = remember(seed, shown) { Animatable(0f) }
                LaunchedEffect(seed, shown) { reveal.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
                Canvas(Modifier.fillMaxWidth().aspectRatio(board.width.toFloat() / board.height)) {
                    val w = size.width / board.width
                    val h = size.height / board.height
                    for (y in 0 until board.height) for (x in 0 until board.width) {
                        val c = Cell(x, y)
                        // Cells sweep in diagonally from the top-left corner.
                        val k = ((reveal.value * (board.width + board.height)) - (x + y)).coerceIn(0f, 1f)
                        if (k <= 0f) continue
                        val color = when (c) { board.start -> sky; board.goal -> amber; else -> if (board.open(c)) floorTile else forest }
                        val inset = (1f - k) * w * .3f
                        drawRect(color, Offset(x * w + 1 + inset, y * h + 1 + inset), Size(w - 2 - 2 * inset, h - 2 - 2 * inset))
                    }
                }
                Text(t(listOf("Can you reach orange from blue? Answer yes or no.", "How many moves does the shortest route take?", "What is the fewest number of turns on any route?")[family]))
                Text(t("Move one square horizontally or vertically. Green squares block travel."), color = muted)
                OutlinedTextField(input, { input = it }, singleLine = true, enabled = !checked, label = { Text(t("Your answer")) })
                val right = input.trim().equals(expected, true)
                AnimatedVisibility(checked, enter = fadeIn() + expandVertically()) {
                    Text(if (right) t("✓  Correct.") else t("The verified answer is %s.", expected), color = if (right) accent else rust)
                }
                Button(enabled = input.isNotBlank(), onClick = {
                    if (checked) { idx++; input = ""; checked = false }
                    else { checked = true; if (right) score++ }
                }) { Text(if (checked) t("Continue") else t("Check answer")) }
            }
        }
    }
}
