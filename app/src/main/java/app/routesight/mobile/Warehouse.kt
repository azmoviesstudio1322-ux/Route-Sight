package app.routesight.mobile

import java.util.ArrayDeque
import java.util.Locale

data class Cell(val x: Int, val y: Int) {
    val code get() = "${'A' + x}%02d".format(Locale.ROOT, y + 1)
}

data class Job(val id: String, val item: String, val pick: Cell, val drop: Cell, val bin: Cell, val trips: Int = 1) {
    val stops get() = listOf(pick, drop, bin)
}
data class Scan(val stage: Int, val location: String, val time: Long, val operator: String = "")

object Warehouse {
    val rows = listOf(".............", ".###.###.###.", ".###.###.#...", ".###.###.###.", ".............", ".###.###.###.", ".###.###.###.", ".###.###.###.", ".............")
    val dock = Cell(0, 4)
    val closures = linkedMapOf("Open floor" to null, "Central crossing" to Cell(6,4), "Packing spur" to Cell(11,2), "West cross-aisle" to Cell(1,4))
    val stages = listOf("Pickup", "Drop-off", "Placement")
    val verbs = listOf("Picked up", "Dropped off", "Placed")
    val jobs = listOf(
        Job("PK-1042","Cable harness kits",Cell(12,4),Cell(8,4),Cell(4,8),4),
        Job("PK-1043","Drive couplings",Cell(8,3),Cell(8,4),Cell(0,8),3),
        Job("PK-1044","Seal assemblies",Cell(8,6),Cell(8,8),Cell(12,8),2),
        Job("PK-1045","Sensor modules",Cell(10,2),Cell(12,4),Cell(12,8),2),
        Job("PK-1046","Tool inserts",Cell(4,2),Cell(4,4),Cell(4,8),3),
        Job("PK-1047","Bearing trays",Cell(0,7),Cell(0,8),Cell(4,8))
    )
    fun open(c: Cell) = rows.getOrNull(c.y)?.getOrNull(c.x) == '.'
    fun parse(value: String): Cell? {
        val code = value.trim().uppercase(Locale.ROOT)
        if (!Regex("[A-M]0[1-9]").matches(code)) return null
        return Cell(code[0] - 'A', code.drop(1).toInt() - 1).takeIf(::open)
    }
    fun route(start: Cell, end: Cell, closed: Cell?): List<Cell> {
        if (!open(start) || !open(end) || start == closed || end == closed) return emptyList()
        val parents = mutableMapOf<Cell, Cell?>(start to null)
        val queue = ArrayDeque<Cell>().apply { add(start) }
        while (queue.isNotEmpty()) {
            val here = queue.removeFirst()
            if (here == end) return generateSequence(end) { parents[it] }.toList().asReversed()
            val (x,y) = here
            for (next in listOf(Cell(x+1,y),Cell(x,y+1),Cell(x-1,y),Cell(x,y-1))) {
                if (open(next) && next != closed && next !in parents) {
                    parents[next] = here
                    queue.add(next)
                }
            }
        }
        return emptyList()
    }
    fun confirm(job: Job, stage: Int, input: String, closed: Cell?): String? {
        val target = job.stops.getOrNull(stage) ?: return "This transfer is complete."
        if (parse(input) != target) return "Location does not match. Check the label at ${target.code}."
        val from = job.stops.getOrNull(stage - 1) ?: dock
        if (route(from,target,closed).isEmpty()) return "No open route. Review the aisle closure."
        return null
    }
}
