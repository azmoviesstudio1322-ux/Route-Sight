package app.routesight.mobile

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** One saved reference photo of a product. */
class Reference(val id: Long, val job: String, val image: ByteArray, val learned: Boolean, val time: Long)
/** Visual search result: best score across a product's reference photos. */
data class Match(val job: String, val score: Int, val references: Int)
/** Undo or supervisor correction kept in the movement history. */
data class AuditEntry(val id: Long, val job: String, val stage: Int, val action: String, val detail: String, val operator: String, val time: Long)

/** A location mismatch an operator escalated for supervisor review. */
data class Review(val id: Long, val job: String, val stage: Int, val expected: String, val reported: String, val operator: String, val time: Long)

const val MAX_REFERENCES = 5
const val LEDGER_VERSION = 4
const val UNDO_WINDOW_MS = 15_000L

class Ledger(context: Context) : SQLiteOpenHelper(context, "routesight.db", null, LEDGER_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE jobs (id TEXT PRIMARY KEY, item TEXT NOT NULL, pickup TEXT NOT NULL, staging TEXT NOT NULL, bin TEXT NOT NULL, trips INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE scans (job TEXT NOT NULL REFERENCES jobs(id), stage INTEGER NOT NULL CHECK(stage BETWEEN 0 AND 2), location TEXT NOT NULL, stamp INTEGER NOT NULL, PRIMARY KEY(job,stage))")
        Warehouse.jobs.forEach { insert(db, it) }
        addEvidenceSchema(db)
        addReviewSchema(db)
        addLearningSchema(db)
    }
    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    private fun addEvidenceSchema(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE scans ADD COLUMN operator TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE TABLE photos(job TEXT NOT NULL REFERENCES jobs(id), stage INTEGER NOT NULL CHECK(stage BETWEEN -1 AND 2), image BLOB NOT NULL, signature BLOB NOT NULL, PRIMARY KEY(job,stage))")
    }
    private fun addReviewSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY AUTOINCREMENT, job TEXT NOT NULL REFERENCES jobs(id), stage INTEGER NOT NULL CHECK(stage BETWEEN 0 AND 2), expected TEXT NOT NULL, reported TEXT NOT NULL, operator TEXT NOT NULL, stamp INTEGER NOT NULL, resolved INTEGER NOT NULL DEFAULT 0)")
    }
    private fun addLearningSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE refs(id INTEGER PRIMARY KEY AUTOINCREMENT, job TEXT NOT NULL REFERENCES jobs(id), image BLOB NOT NULL, features BLOB NOT NULL, learned INTEGER NOT NULL DEFAULT 0, stamp INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX refs_job ON refs(job)")
        db.execSQL("CREATE TABLE audit(id INTEGER PRIMARY KEY AUTOINCREMENT, job TEXT NOT NULL REFERENCES jobs(id), stage INTEGER NOT NULL, action TEXT NOT NULL, detail TEXT NOT NULL, operator TEXT NOT NULL, stamp INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) addEvidenceSchema(db)
        if (old < 3) addReviewSchema(db)
        if (old < 4) {
            addLearningSchema(db)
            // Carry each existing reference photo into the new library, computing its recognition features.
            db.rawQuery("SELECT job,image FROM photos WHERE stage=-1", null).use { c ->
                while (c.moveToNext()) {
                    val jpeg = c.getBlob(1)
                    val features = runCatching { featuresFromJpeg(jpeg) }.getOrNull() ?: continue
                    db.execSQL("INSERT INTO refs(job,image,features,learned,stamp) VALUES(?,?,?,0,?)", arrayOf(c.getString(0), jpeg, features, System.currentTimeMillis()))
                }
            }
        }
    }

    fun photo(id: String, stage: Int): ByteArray? =
        readableDatabase.rawQuery("SELECT image FROM photos WHERE job=? AND stage=?", arrayOf(id, stage.toString())).use { if (it.moveToFirst()) it.getBlob(0) else null }
    fun savePhoto(id: String, stage: Int, photo: ProductPhoto) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            require(stage == -1 || scans(id).size == stage) { "This checkpoint is already closed." }
            db.execSQL("INSERT OR REPLACE INTO photos(job,stage,image,signature) VALUES(?,?,?,?)", arrayOf(id, stage, photo.jpeg, photo.signature))
            if (stage == -1) insertReference(db, id, photo, learned = false)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    /** Up to five transfers ranked by reference-photo similarity, best first, with a 0–100 score. */
    fun matchScores(signature: ByteArray): List<Pair<String, Int>> =
        readableDatabase.rawQuery("SELECT job,signature FROM photos WHERE stage=-1", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to photoSimilarity(signature, c.getBlob(1))) }
        }.sortedByDescending { it.second }.take(5)
    fun matches(signature: ByteArray): List<String> = matchScores(signature).map { it.first }

    // ---- Reference library (on-device recognition that learns from confirmed matches) ----

    private fun insertReference(db: SQLiteDatabase, job: String, photo: ProductPhoto, learned: Boolean) {
        db.execSQL("INSERT INTO refs(job,image,features,learned,stamp) VALUES(?,?,?,?,?)",
            arrayOf(job, photo.jpeg, photo.features, if (learned) 1 else 0, System.currentTimeMillis()))
        // Keep the newest MAX_REFERENCES. Learned photos are dropped before ones the operator added on purpose.
        db.execSQL("DELETE FROM refs WHERE job=? AND id NOT IN (SELECT id FROM refs WHERE job=? ORDER BY learned ASC, stamp DESC, id DESC LIMIT $MAX_REFERENCES)", arrayOf(job, job))
    }
    /** Adds a reference photo. [learned] marks photos taken from a confirmed search. */
    fun addReference(job: String, photo: ProductPhoto, learned: Boolean = false) {
        val db = writableDatabase
        db.beginTransaction()
        try { insertReference(db, job, photo, learned); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }
    fun references(job: String): List<Reference> =
        readableDatabase.rawQuery("SELECT id,job,image,learned,stamp FROM refs WHERE job=? ORDER BY stamp ASC, id ASC", arrayOf(job)).use { c ->
            buildList { while (c.moveToNext()) add(Reference(c.getLong(0), c.getString(1), c.getBlob(2), c.getInt(3) == 1, c.getLong(4))) }
        }
    fun removeReference(id: Long) { writableDatabase.execSQL("DELETE FROM refs WHERE id=?", arrayOf(id)) }
    fun referenceCount(job: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM refs WHERE job=?", arrayOf(job)).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    /** Ranks products by their best-matching reference photo. */
    fun matchProducts(features: ByteArray, limit: Int = 5): List<Match> {
        val query = ProductVision.fromBytes(features)
        val best = mutableMapOf<String, Int>(); val counts = mutableMapOf<String, Int>()
        readableDatabase.rawQuery("SELECT job,features FROM refs", null).use { c ->
            while (c.moveToNext()) {
                val job = c.getString(0)
                val score = ProductVision.similarity(query, ProductVision.fromBytes(c.getBlob(1)))
                best[job] = maxOf(best[job] ?: 0, score); counts[job] = (counts[job] ?: 0) + 1
            }
        }
        return best.entries.sortedByDescending { it.value }.take(limit).map { Match(it.key, it.value, counts[it.key] ?: 0) }
    }

    // ---- Undo and supervisor correction (kept in an audit trail, never silently erased) ----

    private fun reopenLatest(db: SQLiteDatabase, job: String, action: String, detail: (Scan) -> String, operator: String): String? {
        val last = scans(job).lastOrNull() ?: return "There is no confirmed checkpoint to change."
        db.execSQL("DELETE FROM scans WHERE job=? AND stage=?", arrayOf(job, last.stage))
        db.execSQL("INSERT INTO audit(job,stage,action,detail,operator,stamp) VALUES(?,?,?,?,?,?)",
            arrayOf(job, last.stage, action, detail(last), operator, System.currentTimeMillis()))
        return null
    }
    /** Reverses the latest confirmation if it is [stage] and was recorded within [windowMs]. */
    fun undo(job: String, stage: Int, operator: String, windowMs: Long = UNDO_WINDOW_MS): String? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val last = scans(job).lastOrNull()
            if (last == null || last.stage != stage) return "Only the latest checkpoint can be undone."
            if (System.currentTimeMillis() - last.time > windowMs) return "The undo window has passed. Ask a supervisor to correct it."
            reopenLatest(db, job, "Undo", { "${Warehouse.verbs[it.stage]} at ${it.location} undone" }, operator)?.let { return it }
            db.setTransactionSuccessful(); return null
        } finally { db.endTransaction() }
    }
    /** Supervisor correction: reopens the latest checkpoint and records who did it and why. */
    fun correct(job: String, supervisor: String, reason: String): String? {
        if (supervisor.isBlank()) return "Enter the supervisor's name."
        if (reason.trim().length < 4) return "Describe why the record is being corrected."
        val db = writableDatabase
        db.beginTransaction()
        try {
            reopenLatest(db, job, "Correction", { "${Warehouse.verbs[it.stage]} at ${it.location} reopened: ${reason.trim().take(160)}" }, supervisor.trim())?.let { return it }
            db.setTransactionSuccessful(); return null
        } finally { db.endTransaction() }
    }
    fun audit(job: String): List<AuditEntry> =
        readableDatabase.rawQuery("SELECT id,job,stage,action,detail,operator,stamp FROM audit WHERE job=? ORDER BY stamp ASC, id ASC", arrayOf(job)).use { c ->
            buildList { while (c.moveToNext()) add(AuditEntry(c.getLong(0), c.getString(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6))) }
        }

    private fun insert(db: SQLiteDatabase, j: Job) {
        db.execSQL("INSERT INTO jobs VALUES(?,?,?,?,?,?)", arrayOf(j.id, j.item, j.pick.code, j.drop.code, j.bin.code, j.trips))
    }
    fun add(j: Job) = insert(writableDatabase, j)
    fun jobs(): List<Job> = readableDatabase.rawQuery("SELECT * FROM jobs ORDER BY rowid", null).use { c ->
        buildList {
            while (c.moveToNext()) add(Job(c.getString(0), c.getString(1), Warehouse.parse(c.getString(2))!!, Warehouse.parse(c.getString(3))!!, Warehouse.parse(c.getString(4))!!, c.getInt(5)))
        }
    }
    fun scans(id: String): List<Scan> = readableDatabase.rawQuery("SELECT stage,location,stamp,operator FROM scans WHERE job=? ORDER BY stage", arrayOf(id)).use { c ->
        buildList { while (c.moveToNext()) add(Scan(c.getInt(0), c.getString(1), c.getLong(2), c.getString(3))) }
    }
    fun record(j: Job, stage: Int, input: String, closure: Cell?, operator: String = ""): String? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (scans(j.id).size != stage) return "This transfer has changed. Check its latest checkpoint."
            Warehouse.confirm(j, stage, input, closure)?.let { return it }
            db.insertOrThrow("scans", null, ContentValues().apply {
                put("job", j.id); put("stage", stage); put("location", j.stops[stage].code); put("stamp", System.currentTimeMillis())
                put("operator", operator)
            })
            db.setTransactionSuccessful()
            return null
        } finally { db.endTransaction() }
    }

    fun addReview(job: String, stage: Int, expected: String, reported: String, operator: String): Long =
        writableDatabase.insertOrThrow("reviews", null, ContentValues().apply {
            put("job", job); put("stage", stage); put("expected", expected); put("reported", reported.take(24))
            put("operator", operator); put("stamp", System.currentTimeMillis())
        })
    fun openReviews(): List<Review> =
        readableDatabase.rawQuery("SELECT id,job,stage,expected,reported,operator,stamp FROM reviews WHERE resolved=0 ORDER BY stamp DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(Review(c.getLong(0), c.getString(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6))) }
        }
    fun resolveReview(id: Long) {
        writableDatabase.execSQL("UPDATE reviews SET resolved=1 WHERE id=?", arrayOf(id))
    }
}
