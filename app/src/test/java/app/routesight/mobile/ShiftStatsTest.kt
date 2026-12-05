package app.routesight.mobile

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ShiftStatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 5).atStartOfDay(zone).toInstant().toEpochMilli()
    private val h = 3_600_000L; private val m = 60_000L

    @Test fun summarisesTodaysShift() {
        val (a, b, c) = Warehouse.jobs
        val history = mapOf(
            a.id to listOf(Scan(0, "M05", day + 9 * h, "Asha"), Scan(1, "I05", day + 9 * h + 20 * m, "Asha"), Scan(2, "E09", day + 10 * h, "Ravi")),
            b.id to listOf(Scan(0, "I04", day + 9 * h + 30 * m, "Ravi"), Scan(1, "I05", day + 10 * h, "Ravi")),
            c.id to listOf(Scan(0, "I07", day - 5 * h, "Night")), // yesterday: not counted today
        )
        val audits = mapOf(a.id to listOf(AuditEntry(1, a.id, 0, "Undo", "x", "Asha", day + 9 * h + m), AuditEntry(2, a.id, 0, "Correction", "y", "Lead", day - h)))
        val s = ShiftStats.compute(Warehouse.jobs, history, audits, 2, day + 11 * h, zone)
        assertEquals(5, s.handoffsToday)
        assertEquals(1, s.placedToday)
        assertEquals(Warehouse.jobs.size - 1, s.active)
        assertEquals(3, s.hourly[9]); assertEquals(2, s.hourly[10]); assertEquals(5, s.hourly.sum())
        assertEquals(25.0, s.stageMinutes[0]!!, 0.01)   // (20 + 30) / 2
        assertEquals(40.0, s.stageMinutes[1]!!, 0.01)
        assertEquals(1, s.undosToday); assertEquals(0, s.correctionsToday); assertEquals(2, s.openReviews)
        assertEquals(mapOf("Asha" to 2, "Ravi" to 3), s.operators)
        assertEquals(c.id, s.waiting.first().job.id)     // started yesterday, waiting longest
        assertEquals(16 * h, s.waiting.first().sinceMs)
        assertTrue(s.waiting.first().started)
        assertTrue(s.waiting.drop(2).none { it.started })  // never-started transfers come after started ones
    }

    @Test fun emptyShift() {
        val s = ShiftStats.compute(Warehouse.jobs, emptyMap(), emptyMap(), 0, day + h, zone)
        assertEquals(0, s.handoffsToday); assertNull(s.stageMinutes[0]); assertEquals(5, s.waiting.size)
        assertEquals("<1 min", ShiftStats.duration(30_000)); assertEquals("2 h 5 min", ShiftStats.duration(125 * m))
    }
}
