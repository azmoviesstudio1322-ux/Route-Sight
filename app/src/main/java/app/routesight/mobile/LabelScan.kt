package app.routesight.mobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.common.BitMatrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Private file the camera app writes into (shared through this app's FileProvider only). */
fun captureUri(context: Context): Uri {
    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
    return FileProvider.getUriForFile(context, context.packageName + ".files", File(dir, "capture.jpg"))
}

/** Decodes a code from an image, retrying once rotated by 90° for sideways 1D barcodes. */
fun decodeImage(context: Context, uri: Uri): String? {
    val bitmap = loadBitmap(context.contentResolver, uri, 1600)
    fun read(b: Bitmap): String? {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return LabelCodec.decode(b.width, b.height, px)
    }
    return read(bitmap) ?: read(Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f) }, true))
}

/** Reads a code from a saved image (gallery / files). Live camera scanning is [LiveScanner]. */
class CodeScanner(val gallery: () -> Unit, val busy: Boolean)

@Composable
fun rememberCodeScanner(onCode: (String) -> Unit, onError: (String) -> Unit): CodeScanner {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val code by rememberUpdatedState(onCode)
    val fail by rememberUpdatedState(onError)
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val text = withContext(Dispatchers.IO) { runCatching { decodeImage(context, uri) }.getOrNull() }
            busy = false
            if (text != null) code(text.trim()) else fail("No readable code found in that image. Try a sharper, flatter photo.")
        }
    }
    return CodeScanner(gallery = { gallery.launch("image/*") }, busy = busy)
}

/** Concept screen 14: confirm the product label before pickup. */
@Composable
fun ScanLabelScreen(job: Job, stageName: String, back: () -> Unit, verified: (String) -> Unit) {
    var manual by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var shakes by remember { mutableIntStateOf(0) }
    val shake = shakeOffset(shakes)
    fun verifyCode(value: String) {
        if (LabelCodec.matchesTransfer(value, job.id)) verified(job.id)
        else { message = "Label reads “${value.take(40)}”. This transfer expects ${job.id}."; shakes++ }
    }
    val scanner = rememberCodeScanner(onCode = ::verifyCode, onError = { message = it; shakes++ })
    val view = LocalView.current
    BackLink(t("Back to transfer"), back)
    Title(t("Scan product label"), "${job.item}   /   $stageName")
    LiveScanner(
        Modifier.fillMaxWidth().aspectRatio(.9f).enter(1).graphicsLayer { translationX = shake },
        hint = t("Centre the printed label in the frame"),
    ) { code -> scanFeedback(view, LabelCodec.matchesTransfer(code, job.id)); verifyCode(code) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("Expected label"), color = muted, modifier = Modifier.weight(1f))
        LabelPreview(job.id, Modifier.width(170.dp))
    }
    AnimatedVisibility(message.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Text(tm(message), color = rust)
    }
    OutlinedButton(onClick = scanner.gallery, enabled = !scanner.busy, modifier = Modifier.fillMaxWidth()) { Text(if (scanner.busy) t("Reading image…") else t("Read from a saved photo")) }
    if (scanner.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    AnimatedContent(manual, label = "manual") { open ->
        if (!open) TextButton(onClick = { manual = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Enter code manually")) }
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                typed, { typed = it; message = "" }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t("Product or transfer ID")) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (typed.isNotBlank()) verifyCode(typed) }),
            )
            Button(onClick = { verifyCode(typed) }, enabled = typed.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(t("Verify label")) }
        }
    }
}

/** Draws a ZXing bit matrix. 1D codes fill the height. */
@Composable
fun CodeImage(matrix: BitMatrix?, modifier: Modifier, description: String) {
    Canvas(modifier.semantics { contentDescription = description }) {
        val m = matrix ?: return@Canvas
        val cw = size.width / m.width
        if (m.height == 1) {
            for (x in 0 until m.width) if (m.get(x, 0)) drawRect(Color.Black, Offset(x * cw, 0f), Size(cw + .5f, size.height))
        } else {
            val ch = size.height / m.height
            for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(Color.Black, Offset(x * cw, y * ch), Size(cw + .5f, ch + .5f))
        }
    }
}

@Composable
fun LabelPreview(id: String, modifier: Modifier = Modifier) {
    val bars = remember(id) { runCatching { LabelCodec.encode(id, BarcodeFormat.CODE_128) }.getOrNull() }
    Column(modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t("PRODUCT LABEL"), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = ink)
        CodeImage(bars, Modifier.fillMaxWidth().height(34.dp), "Barcode for $id")
        Text(id, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = ink, maxLines = 1, fontFamily = FontFamily.Monospace)
    }
}

/** Renders a printable 1200×700 label: product, route, Code 128 and QR. */
fun renderLabel(job: Job): Bitmap {
    val bmp = Bitmap.createBitmap(1200, 700, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(android.graphics.Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    fun text(s: String, x: Float, y: Float, sizePx: Float, bold: Boolean = false) {
        paint.textSize = sizePx; paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT; c.drawText(s, x, y, paint)
    }
    text("ROUTESIGHT · PRODUCT LABEL", 60f, 90f, 34f, true)
    text(job.item.take(30), 60f, 170f, 58f, true)
    text("Pickup ${job.pick.code}   →   Drop-off ${job.drop.code}   →   Bin ${job.bin.code}", 60f, 230f, 32f)
    val bars = LabelCodec.encode(job.id, BarcodeFormat.CODE_128)
    val bw = 700f / bars.width
    for (x in 0 until bars.width) if (bars.get(x, 0)) c.drawRect(60 + x * bw, 290f, 60 + (x + 1) * bw, 520f, paint)
    text(job.id, 60f, 580f, if (job.id.length > 20) 22f else 40f, true)
    val qr = LabelCodec.encode(job.id, BarcodeFormat.QR_CODE)
    val q = 340f / qr.width
    for (y in 0 until qr.height) for (x in 0 until qr.width) if (qr.get(x, y)) c.drawRect(800 + x * q, 260 + y * q, 800 + (x + 1) * q, 260 + (y + 1) * q, paint)
    return bmp
}

@Composable
fun LabelScreen(job: Job, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val qr = remember(job.id) { runCatching { LabelCodec.encode(job.id, BarcodeFormat.QR_CODE) }.getOrNull() }
    val bars = remember(job.id) { runCatching { LabelCodec.encode(job.id, BarcodeFormat.CODE_128) }.getOrNull() }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { renderLabel(job).compress(Bitmap.CompressFormat.PNG, 100, it) }
                }.fold({ "Label image saved. Print it at 100% scale." }, { "Could not save the label. Choose another destination." })
            }
        }
    }
    BackLink(t("Back to transfer"), back)
    Title(t("Product label"), t("Print and attach this label so pickup can be confirmed by scanning."))
    Surface(color = Color.White, shape = RoundedCornerShape(20.dp), shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth().enter(1)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("PRODUCT LABEL"), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = muted)
            Text(job.item, style = MaterialTheme.typography.headlineSmall, color = ink)
            Text("${job.pick.code} → ${job.drop.code} → ${job.bin.code}", color = forest, fontWeight = FontWeight.SemiBold)
            CodeImage(bars, Modifier.fillMaxWidth().height(72.dp), "Barcode for ${job.id}")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(job.id, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ink)
                CodeImage(qr, Modifier.size(104.dp), "QR code for ${job.id}")
            }
        }
    }
    Button(onClick = { save.launch("RouteSight-label-${job.id.take(14)}.png") }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(t("Save label image")) }
    AnimatedVisibility(status.isNotEmpty()) { Text(t(status), color = accent) }
}

/** Concept screen 15: shown when the reported location differs from the assignment. */
@Composable
fun MismatchCard(job: Job, stage: Int, expected: String, reported: String, reviewed: Boolean, checkAgain: () -> Unit, requestReview: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(rust, CircleShape)); Spacer(Modifier.width(8.dp))
            Text(t("Location check"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text("${job.item.take(22)}  /  ${t(Warehouse.stages[stage])}", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (stage == 2) t("Assigned final bin") else t("Assigned location"), Modifier.weight(1f))
            Text(expected, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ink)
        }
        HorizontalDivider(color = hairline)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(t("Reported location"), Modifier.weight(1f))
            Text(reported, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = rust)
        }
        Text(t("Check the shelf label before %s.", t(Warehouse.stages[stage]).lowercase()), color = muted)
        Button(onClick = checkAgain, modifier = Modifier.fillMaxWidth()) { Text(t("Check again")) }
        AnimatedContent(reviewed, transitionSpec = { (fadeIn() + scaleIn(tween(260), .9f)) togetherWith fadeOut() }, label = "review") { sent ->
            if (sent) Row(Modifier.fillMaxWidth().background(mint.copy(alpha = .5f), RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("Check", forest, 18.dp); Spacer(Modifier.width(8.dp))
                Text(t("Review requested. It is listed under Profile until resolved."), color = forest)
            } else FilledTonalButton(onClick = requestReview, modifier = Modifier.fillMaxWidth()) { Text(t("Request a review")) }
        }
    }
}
