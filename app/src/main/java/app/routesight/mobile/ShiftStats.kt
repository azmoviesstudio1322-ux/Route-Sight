package app.routesight.mobile

import java.time.Instant
import java.time.ZoneId

/** A transfer that has waited longest since its last handoff (or since the shift began, if never started). */
data class Waiting(val job: Job, val nextStage: Int, val sinceMs: Long, val started: Boolean = true)

/**
 * Supervisor figures for one shift (today, local time). Pure Kotlin so it is unit tested on the JVM.
 * Stage times are measured between consecutive confirmations: pickup → drop-off and drop-off → placement.
 */
data class ShiftStats(
    val handoffsToday: Int,
    val placedToday: Int,
    val active: Int,
    val placedTotal: Int,
    /** Handoffs per hour of today, index 0..23. */
    val hourly: IntArray,
    /** Average minutes pickup→drop-off and drop-off→placement (null when no data). */
    val stageMinutes: List<Double?>,
    val waiting: List<Waiting>,
    val undosToday: Int,
    val correctionsToday: Int,
    val openReviews: Int,
    val operators: Map<String, Int>,
) {
    companion object {
        fun compute(
            jobs: List<Job>, history: Map<String, List<Scan>>, audits: Map<String, List<AuditEntry>>,
            openReviews: Int, now: Long, zone: ZoneId = ZoneId.systemDefault(),
        ): ShiftStats {
            val dayStart = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
            val today = { t: Long -> t in dayStart..now }
            val hourly = IntArray(24)
            val gaps = listOf(mutableListOf<Long>(), mutableListOf())
            val operators = sortedMapOf<String, Int>()
            var handoffs = 0; var placedToday = 0
            for (j in jobs) {
                val scans = history[j.id].orEmpty().sortedBy { it.stage }
                for (s in scans) if (today(s.time)) {
                    handoffs++
                    hourly[Instant.ofEpochMilli(s.time).atZone(zone).hour]++
                    if (s.stage == 2) placedToday++
                    val who = s.operator.ifBlank { "Unnamed" }
                    operators[who] = (operators[who] ?: 0) + 1
                }
                for (i in 1 until scans.size) {
                    val a = scans[i - 1]; val b = scans[i]
                    if (b.stage == a.stage + 1 && b.time >= a.time && today(b.time)) gaps[b.stage - 1].add(b.time - a.time)
                }
            }
            val waiting = jobs.mapNotNull { j ->
                val scans = history[j.id].orEmpty()
                if (scans.size == 3) null else Waiting(j, scans.size, now - (scans.maxOfOrNull { it.time } ?: dayStart).coerceAtMost(now), scans.isNotEmpty())
            }.sortedWith(compareByDescending<Waiting> { it.started }.thenByDescending { it.sinceMs }).take(5)
            val auditToday = audits.values.flatten().filter { today(it.time) }
            return ShiftStats(
                handoffsToday = handoffs, placedToday = placedToday,
                active = jobs.count { history[it.id].orEmpty().size < 3 },
                placedTotal = jobs.count { history[it.id].orEmpty().size == 3 },
                hourly = hourly,
                stageMinutes = gaps.map { g -> if (g.isEmpty()) null else g.average() / 60_000.0 },
                waiting = waiting,
                undosToday = auditToday.count { it.action == "Undo" },
                correctionsToday = auditToday.count { it.action == "Correction" },
                openReviews = openReviews,
                operators = operators,
            )
        }

        fun duration(ms: Long): String {
            val m = ms / 60_000
            return when { m < 1 -> "<1 min"; m < 60 -> "$m min"; else -> "${m / 60} h ${m % 60} min" }
        }
    }
}
