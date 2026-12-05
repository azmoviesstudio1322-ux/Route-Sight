package app.routesight.mobile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun HistoryExport(jobs:List<Job>,history:Map<String,List<Scan>>,audits:Map<String,List<AuditEntry>> = emptyMap()) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember {mutableStateOf("")}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if(uri!=null) scope.launch {
            status=withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { out ->
                        out.appendLine("transfer,product,pickup,dropoff,planned_bin,event,confirmed_location,time_utc,operator")
                        fun quote(s:String):String {
                            val safe=if(s.trimStart().firstOrNull() in listOf('=','+','-','@')) "'"+s else s
                            return "\"" + safe.replace("\"","\"\"") + "\""
                        }
                        for(job in jobs) {
                            val events=history[job.id].orEmpty()
                            for(scan in events.ifEmpty {listOf(Scan(-1,"",0))}) {
                                val fields=listOf(job.id,job.item,job.pick.code,job.drop.code,job.bin.code,
                                    Warehouse.verbs.getOrNull(scan.stage) ?: "Awaiting pickup",scan.location,
                                    if(scan.stage<0) "" else Instant.ofEpochMilli(scan.time).toString(),scan.operator)
                                out.appendLine(fields.joinToString(","){quote(it)})
                            }
                            for(a in audits[job.id].orEmpty()) {
                                val fields=listOf(job.id,job.item,job.pick.code,job.drop.code,job.bin.code,a.action+": "+a.detail,"",Instant.ofEpochMilli(a.time).toString(),a.operator)
                                out.appendLine(fields.joinToString(","){quote(it)})
                            }
                        }
                    }
                }.fold({"Movement report saved."},{"Could not save the report. Choose another destination."})
            }
        }
    }
    TextButton(onClick={save.launch("RouteSight-transfers.csv")}) {Text(t("Export movement report"))}
    if(status.isNotEmpty()) Text(t(status))
}
