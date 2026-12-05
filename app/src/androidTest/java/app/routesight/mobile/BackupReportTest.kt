package app.routesight.mobile

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class BackupReportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun isolated(name: String) = Ledger(object : android.content.ContextWrapper(context) {
        override fun getDatabasePath(n: String) = context.getDatabasePath("test-$name-$n")
        override fun openOrCreateDatabase(n: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?, h: android.database.DatabaseErrorHandler?) =
            context.openOrCreateDatabase("test-$name-$n", mode, f, h)
    })

    @Test fun backupRestoresExactStateAndRejectsBadFiles() {
        context.deleteDatabase("test-backup-routesight.db")
        val db = isolated("backup")
        try {
            val a = Warehouse.jobs.first()
            assertNull(db.record(a, 0, a.pick.code, null, "Asha"))
            val backup = ByteArrayOutputStream().also { Backup.export(db, it) }.toByteArray()
            assertTrue(backup.size > 4096)
            // Change data after the backup, then restore: the change must disappear.
            assertNull(db.record(a, 1, a.drop.code, null, "Asha"))
            assertEquals(2, db.scans(a.id).size)
            assertNull(Backup.restore(db, ByteArrayInputStream(backup)))
            assertEquals(1, db.scans(a.id).size)
            assertEquals("Asha", db.scans(a.id).single().operator)
            // Garbage and a non-RouteSight database are refused, and data is untouched.
            assertEquals("This file is not a RouteSight backup.", Backup.restore(db, ByteArrayInputStream("hello".toByteArray())))
            val other = File(context.cacheDir, "other.db").apply { delete() }
            android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(other, null).use { it.execSQL("CREATE TABLE notes(x)") }
            assertEquals("This file is not a RouteSight backup.", Backup.restore(db, other.inputStream()))
            assertEquals(1, db.scans(a.id).size)
            assertEquals(Warehouse.jobs.size, db.jobs().size)
        } finally { db.close(); context.deleteDatabase("test-backup-routesight.db") }
    }

    @Test fun shiftReportIsAValidMultiSectionPdf() {
        context.deleteDatabase("test-report-routesight.db")
        val db = isolated("report")
        try {
            val jobs = db.jobs()
            jobs.take(3).forEach { j -> assertNull(db.record(j, 0, j.pick.code, null, "Ravi")) }
            assertNull(db.undo(jobs[0].id, 0, "Ravi"))
            val history = jobs.associate { it.id to db.scans(it.id) }
            val audits = jobs.associate { it.id to db.audit(it.id) }
            val now = System.currentTimeMillis()
            val stats = ShiftStats.compute(jobs, history, audits, 0, now)
            assertEquals(2, stats.handoffsToday); assertEquals(1, stats.undosToday)
            val out = ByteArrayOutputStream()
            val pages = writeShiftReport(out, stats, jobs, history, audits, emptyList(), "Ravi", now)
            val bytes = out.toByteArray()
            assertEquals("%PDF", String(bytes, 0, 4))
            val file = File(context.cacheDir, "report.pdf").apply { writeBytes(bytes) }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { r -> assertEquals(pages, r.pageCount); assertTrue(r.pageCount >= 1) }
            }
        } finally { db.close(); context.deleteDatabase("test-report-routesight.db") }
    }
}
