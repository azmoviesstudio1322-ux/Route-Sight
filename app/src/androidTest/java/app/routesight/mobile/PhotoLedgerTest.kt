package app.routesight.mobile

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*

class PhotoLedgerTest {
    @Test fun matchesReferenceAndKeepsHandoffEvidence() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val isolated=object:android.content.ContextWrapper(context) {
            override fun getDatabasePath(name:String)=context.getDatabasePath("test-photo-"+name)
            override fun openOrCreateDatabase(name:String,mode:Int,factory:android.database.sqlite.SQLiteDatabase.CursorFactory?,errorHandler:android.database.DatabaseErrorHandler?)=
                context.openOrCreateDatabase("test-photo-"+name,mode,factory,errorHandler)
        }
        val db=Ledger(isolated)
        try {
            fun photo(color:Int)=encodeProductPhoto(Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888).apply{eraseColor(color)})
            val red=photo(Color.RED);val blue=photo(Color.BLUE)
            val a=Warehouse.jobs.first();val b=Warehouse.jobs[1]
            db.savePhoto(a.id,-1,red);db.savePhoto(b.id,-1,blue)
            assertEquals(b.id,db.matches(blue.signature).first())
            db.savePhoto(a.id,0,blue)
            assertNull(db.record(a,0,a.pick.code,null,"Shift lead"))
            assertArrayEquals(blue.jpeg,db.photo(a.id,0))
            assertEquals("Shift lead",db.scans(a.id).single().operator)
            assertTrue(runCatching {db.savePhoto(a.id,0,red)}.isFailure)

            // Learning library: references feed matchProducts, capped at MAX_REFERENCES, learned ones dropped first.
            assertEquals(a.id, db.matchProducts(red.features).first().job)
            assertTrue(db.matchProducts(red.features).first().score >= 95)
            repeat(6) { db.addReference(b.id, blue, learned = it % 2 == 0) }
            assertEquals(MAX_REFERENCES, db.referenceCount(b.id))
            assertEquals(b.id, db.matchProducts(blue.features).first().job)
            assertTrue(db.references(b.id).count { !it.learned } >= 3)

            // Undo: only the latest checkpoint, only inside the window, and it leaves an audit entry.
            assertNotNull(db.undo(a.id, 1, "Shift lead"))
            assertNull(db.undo(a.id, 0, "Shift lead"))
            assertTrue(db.scans(a.id).isEmpty())
            assertEquals("Undo", db.audit(a.id).single().action)
            assertNull(db.record(a,0,a.pick.code,null,"Shift lead"))
            assertNotNull(db.undo(a.id, 0, "Shift lead", windowMs = -1))

            // Supervisor correction needs a name and a reason, reopens the checkpoint and is kept in history.
            assertNotNull(db.correct(a.id, "", "wrong shelf"))
            assertNotNull(db.correct(a.id, "Priya", ""))
            assertNull(db.correct(a.id, "Priya", "Picked from wrong shelf"))
            assertTrue(db.scans(a.id).isEmpty())
            val trail = db.audit(a.id)
            assertEquals(listOf("Undo", "Correction"), trail.map { it.action })
            assertTrue(trail.last().detail.contains("Picked from wrong shelf"))
            assertEquals("Priya", trail.last().operator)
        } finally {db.close();context.deleteDatabase("test-photo-routesight.db")}
    }
}
