package app.routesight.mobile

import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Offline backup: the whole database (transfers, handoffs, photos, references, reviews, audit trail)
 * saved to a file the user chooses (Downloads, SD card, USB drive) and restored on any phone.
 */
object Backup {
    private val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /** Writes a consistent copy of the database. Returns the number of bytes written. */
    fun export(ledger: Ledger, out: OutputStream): Long {
        val db = ledger.writableDatabase
        // Fold any write-ahead log into the main file so the copy is complete.
        db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
        return File(db.path).inputStream().use { it.copyTo(out) }
    }

    /**
     * Replaces this phone's data with a backup. The file is checked first (SQLite header,
     * RouteSight tables, version no newer than this app); on any problem nothing is changed.
     * Older backups are upgraded on open. Returns null on success, or a message.
     */
    fun restore(ledger: Ledger, input: InputStream): String? {
        val dbFile = File(ledger.readableDatabase.path)
        val staged = File(dbFile.parentFile, "restore-staged.db")
        try {
            staged.outputStream().use { input.copyTo(it) }
            val head = ByteArray(16)
            val read = staged.inputStream().use { it.read(head) }
            if (read != 16 || !head.contentEquals(header)) return "This file is not a RouteSight backup."
            val check = runCatching {
                SQLiteDatabase.openDatabase(staged.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                        buildSet { while (c.moveToNext()) add(c.getString(0)) }
                    }
                    when {
                        !tables.containsAll(listOf("jobs", "scans")) -> "This file is not a RouteSight backup."
                        db.version > LEDGER_VERSION -> "This backup comes from a newer RouteSight. Update the app first."
                        else -> null
                    }
                }
            }.getOrElse { "The backup file is damaged and cannot be opened." }
            if (check != null) return check
            ledger.close()
            for (suffix in listOf("", "-wal", "-shm", "-journal")) File(dbFile.path + suffix).delete()
            if (!staged.renameTo(dbFile)) { staged.copyTo(dbFile, overwrite = true) }
            ledger.writableDatabase // reopen; upgrades an older backup to the current schema
            return null
        } finally {
            staged.delete()
        }
    }
}

@Composable
fun BackupPanel(ledger: Ledger, onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<android.net.Uri?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(context.contentResolver.openOutputStream(uri)).use { Backup.export(ledger, it) } }
                    .fold({ t("Backup saved (%d KB). Keep it somewhere safe.", (it + 1023) / 1024) }, { t("Could not save the backup. Choose another destination.") })
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pending = uri }
    Text(t("Backup and restore"), style = MaterialTheme.typography.titleLarge)
    Text(t("Save every transfer, photo and record to a file, or move them to another phone. Nothing goes online."), color = muted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { save.launch("RouteSight-backup-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.db") }) { Text(t("Save backup")) }
        OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text(t("Restore")) }
    }
    AnimatedVisibility(status.isNotEmpty()) { Text(status, color = if (status.startsWith("✓")) accent else muted) }
    pending?.let { uri ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(t("Replace data on this phone?")) },
            text = { Text(t("All transfers, photos and records on this phone will be replaced by the backup. Save a backup first if you need the current data.")) },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    scope.launch {
                        val error = withContext(Dispatchers.IO) {
                            runCatching { requireNotNull(context.contentResolver.openInputStream(uri)).use { Backup.restore(ledger, it) } }
                                .getOrElse { "The backup file could not be read." }
                        }
                        status = if (error == null) "✓ " + t("Backup restored.") else t(error)
                        if (error == null) onRestored()
                    }
                }) { Text(t("Replace data")) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(t("Cancel")) } },
        )
    }
}
