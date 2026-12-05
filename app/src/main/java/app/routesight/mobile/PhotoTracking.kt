package app.routesight.mobile

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max

/** A stored photo: resized JPEG, legacy 8×8 colour signature and [ProductVision] features. */
class ProductPhoto(val jpeg: ByteArray, val signature: ByteArray, val features: ByteArray)

/** Recognition features from any bitmap: reduced to 64×64 and described by [ProductVision]. */
fun visionFeatures(bitmap: Bitmap): ByteArray {
    val n = ProductVision.SIZE
    val small = Bitmap.createScaledBitmap(bitmap, n, n, true)
    val px = IntArray(n * n); small.getPixels(px, 0, n, 0, 0, n, n)
    return ProductVision.toBytes(ProductVision.features(px, n, n))
}
fun featuresFromJpeg(jpeg: ByteArray): ByteArray =
    visionFeatures(requireNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)))

/** Resizes a photo for storage and computes an 8×8 colour-layout signature (192 bytes). Runs fully on device. */
fun encodeProductPhoto(bitmap: Bitmap): ProductPhoto {
    val scale = minOf(1f, 640f / max(bitmap.width, bitmap.height))
    val thumb = Bitmap.createScaledBitmap(bitmap, max(1, (bitmap.width * scale).toInt()), max(1, (bitmap.height * scale).toInt()), true)
    val sample = Bitmap.createScaledBitmap(thumb, 8, 8, true)
    val signature = ByteArray(192)
    for (y in 0..7) for (x in 0..7) {
        val pixel = sample.getPixel(x, y)
        val offset = (y * 8 + x) * 3
        for (i in 0..2) signature[offset + i] = (pixel ushr ((2 - i) * 8)).toByte()
    }
    val bytes = ByteArrayOutputStream().use { require(thumb.compress(Bitmap.CompressFormat.JPEG, 78, it)); it.toByteArray() }
    return ProductPhoto(bytes, signature, visionFeatures(thumb))
}
fun photoDistance(a: ByteArray, b: ByteArray): Int = a.indices.sumOf { abs((a[it].toInt() and 255) - (b[it].toInt() and 255)) }

/** 100 for identical signatures; an average channel difference of half the range or more scores 0. */
fun photoSimilarity(a: ByteArray, b: ByteArray): Int {
    val limit = a.size * 127.5
    return (100 * (1 - photoDistance(a, b) / limit)).toInt().coerceIn(0, 100)
}

/** Decodes a picked or captured image at a bounded size, honouring EXIF rotation on API 28+. */
fun loadBitmap(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap {
    return if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val w = info.size.width; val h = info.size.height
            val s = minOf(1f, maxSide.toFloat() / max(w, h))
            decoder.setTargetSize(max(1, (w * s).toInt()), max(1, (h * s).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) }
        require(opt.outWidth > 0 && opt.outHeight > 0)
        opt.inJustDecodeBounds = false
        opt.inSampleSize = 1
        while (max(opt.outWidth, opt.outHeight) / opt.inSampleSize > maxSide * 2) opt.inSampleSize *= 2
        requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) })
    }
}

private fun readPhoto(resolver: ContentResolver, uri: Uri): ProductPhoto = encodeProductPhoto(loadBitmap(resolver, uri, 1280))

/** "Take photo" (camera app) and gallery buttons. Both stay offline: the camera app hands the image straight back. */
@Composable
fun PhotoPicker(label: String, onPhoto: suspend (ProductPhoto) -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val current by rememberUpdatedState(onPhoto)
    val shot = remember { captureUri(context) }
    fun use(uri: Uri) = scope.launch {
        busy = true; error = ""
        try { current(withContext(Dispatchers.IO) { readPhoto(resolver, uri) }) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Could not use this photo. Try a different image." }
        finally { busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) use(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) use(shot) }
    fun shoot() {
        try { camera.launch(shot) } catch (e: ActivityNotFoundException) { error = "No camera app is available on this device." }
    }
    // The app declares CAMERA for live scanning, so Android requires the grant before handing off to the camera app too.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { shoot() } else { error = "Camera permission is off. Choose a saved photo instead." }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !busy) { Text(if (busy) t("Reading photo…") else label) }
        TextButton(onClick = {
            if (hasCamera(context)) shoot() else permission.launch(android.Manifest.permission.CAMERA)
        }, enabled = !busy) { Text(t("Take photo")) }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error.isNotEmpty()) Text(t(error), color = rust)
}

@Composable
fun StoredPhoto(db: Ledger, id: String, stage: Int, revision: Int) {
    val bitmap by produceState<Bitmap?>(null, db, id, stage, revision) {
        value = withContext(Dispatchers.IO) { db.photo(id, stage)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
    }
    AnimatedContent(bitmap, transitionSpec = { (fadeIn(tween(350)) + scaleIn(initialScale = .96f)) togetherWith fadeOut(tween(150)) }, label = "photo") { image ->
        if (image != null) Image(
            image.asImageBitmap(), if (stage < 0) "Product reference photo" else "Photo at " + Warehouse.stages[stage],
            Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit,
        )
    }
}

@Composable
fun PhotoSlot(db: Ledger, id: String, stage: Int, editable: Boolean, label: String) {
    var revision by remember { mutableIntStateOf(0) }
    StoredPhoto(db, id, stage, revision)
    if (editable) PhotoPicker(label) { photo -> withContext(Dispatchers.IO) { db.savePhoto(id, stage, photo) }; revision++ }
}

/** Animated viewfinder: corner brackets, a product cube and a sweeping scan line. */
@Composable
fun ScanFrame(modifier: Modifier = Modifier) {
    val sweep by rememberInfiniteTransition(label = "scan")
        .animateFloat(0.18f, 0.82f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scan-line")
    Canvas(modifier) {
        val u = size.minDimension / 100
        val ox = (size.width - 100 * u) / 2; val oy = (size.height - 100 * u) / 2
        fun p(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
        fun line(x: Int, y: Int, a: Int, b: Int, color: Color = mint) = drawLine(color, p(x.toFloat(), y.toFloat()), p(a.toFloat(), b.toFloat()), 2.2f * u, cap = StrokeCap.Round)
        for (x in listOf(8, 92)) for (y in listOf(12, 88)) {
            line(x, y, x + if (x == 8) 13 else -13, y); line(x, y, x, y + if (y == 12) 13 else -13)
        }
        line(26, 39, 50, 26); line(50, 26, 74, 39); line(74, 39, 50, 52); line(50, 52, 26, 39)
        line(26, 39, 26, 64); line(26, 64, 50, 78); line(50, 78, 74, 64); line(74, 64, 74, 39); line(50, 52, 50, 78)
        val y = 12 + 76 * sweep
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, mint.copy(alpha = .28f)), p(0f, y - 14).y, p(0f, y).y), p(10f, y - 14), androidx.compose.ui.geometry.Size(80 * u, 14 * u))
        drawLine(mint, p(10f, y), p(90f, y), 1.4f * u, cap = StrokeCap.Round)
    }
}

@Composable
fun VisualSearch(db: Ledger, jobs: List<Job>, history: Map<String, List<Scan>>, open: (String) -> Unit) {
    var results by remember { mutableStateOf<List<Match>?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var query by remember { mutableStateOf<ProductPhoto?>(null) }
    var learned by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Title(t("Find by photo"), t("Choose a product image to compare it with the reference photos saved on this device."))
    Panel(Modifier.enter(1)) {
        Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)).background(forest), contentAlignment = Alignment.Center) {
            val image = preview
            if (image != null) Image(image.asImageBitmap(), "Selected search image", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else ScanFrame(Modifier.size(140.dp))
        }
        PhotoPicker(if (preview == null) t("Choose search photo") else t("Compare another photo")) { photo ->
            val result = withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(photo.jpeg, 0, photo.jpeg.size) to db.matchProducts(photo.features) }
            preview = result.first; results = result.second; query = photo; learned = null
        }
        Text(t("Matching runs on this phone and compares colour, shape and layout. Nothing is uploaded."), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    val found = results
    if (found.isNullOrEmpty()) Panel(Modifier.enter(2)) {
        Text(t("Build your reference library"), style = MaterialTheme.typography.titleLarge)
        Text(if (found == null) t("Open a transfer and add up to %d photos of its packaging from different angles. Every match you confirm here is learned as another reference.", MAX_REFERENCES)
             else t("No reference photos yet. Open a transfer and add a product reference photo."))
        jobs.firstOrNull()?.let { TextButton(onClick = { open(it.id) }) { Text("Open " + it.item) } }
    } else {
        Text(t("Closest visual matches"), style = MaterialTheme.typography.titleLarge)
        Text(t("Check the packaging and label before confirming. Confirming teaches the app this photo for next time."), color = muted)
        found.forEachIndexed { i, m ->
            jobs.find { it.id == m.job }?.let { j ->
                key(m.job) {
                    Panel(Modifier.enter(i)) {
                        ReferenceThumbs(db, j.id, 0)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(j.item, style = MaterialTheme.typography.titleMedium)
                                Text(t("%s  ·  %d reference photo(s)", j.id, m.references), color = muted, style = MaterialTheme.typography.bodySmall)
                            }
                            val strong = m.score >= 80
                            Pill("${t(ProductVision.verdict(m.score))} · ${m.score}%",
                                if (strong) mint else if (m.score >= 62) Color(0xfffff1d6) else chip,
                                if (strong) forest else if (m.score >= 62) Color(0xff8a4f12) else muted)
                        }
                        val bar by animateFloatAsState(m.score / 100f, tween(800, delayMillis = 120 * i, easing = FastOutSlowInEasing), label = "score")
                        LinearProgressIndicator(progress = { bar }, modifier = Modifier.fillMaxWidth(), color = accent, trackColor = track)
                        val last = history[j.id].orEmpty().lastOrNull()
                        Text(last?.let { handoff(it.stage, it.location) } ?: t("Awaiting pickup at %s", j.pick.code), fontWeight = FontWeight.SemiBold)
                        Text(t("Assigned final bin   ·   %s", j.bin.code), color = muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (learned == j.id) Pill(t("✓ Learned")) else FilledTonalButton(onClick = {
                                query?.let { photo ->
                                    scope.launch {
                                        withContext(Dispatchers.IO) { db.addReference(j.id, photo, learned = true) }
                                        learned = j.id
                                    }
                                }
                            }) { Text(t("Confirm match")) }
                            TextButton(onClick = { open(j.id) }) { Text(t("Open transfer")) }
                        }
                    }
                }
            }
        }
    }
}

/** Up to [MAX_REFERENCES] reference photos of a product, newest last. Learned ones are marked. */
@Composable
fun ReferenceThumbs(db: Ledger, job: String, revision: Int, onRemove: ((Long) -> Unit)? = null) {
    val refs by produceState<List<Pair<Reference, Bitmap?>>>(emptyList(), db, job, revision) {
        value = withContext(Dispatchers.IO) {
            db.references(job).map { r -> r to BitmapFactory.decodeByteArray(r.image, 0, r.image.size) }
        }
    }
    if (refs.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        refs.forEach { (r, bmp) ->
            key(r.id) {
                Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(chip)) {
                    if (bmp != null) Image(bmp.asImageBitmap(), if (r.learned) "Learned reference photo" else "Reference photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (r.learned) Text(t("Learned"), color = forest, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).background(mint, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp))
                    if (onRemove != null) Text(t("✕"), color = Color.White, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color(0x99000000), RoundedCornerShape(50))
                            .clickable { onRemove(r.id) }.padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
        }
        repeat(MAX_REFERENCES - refs.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Reference library editor shown on a transfer. */
@Composable
fun ReferenceLibrary(db: Ledger, job: String) {
    var revision by remember { mutableIntStateOf(0) }
    val count by produceState(0, db, job, revision) { value = withContext(Dispatchers.IO) { db.referenceCount(job) } }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("Product reference"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Pill(t("%d / %d photos", count, MAX_REFERENCES), chip, accent)
    }
    Text(t("Add the front, side and label from different angles. More views make photo search more accurate."), style = MaterialTheme.typography.bodySmall, color = muted)
    ReferenceThumbs(db, job, revision) { id -> scope.launch { withContext(Dispatchers.IO) { db.removeReference(id) }; revision++ } }
    PhotoPicker(if (count == 0) t("Set reference photo") else t("Add reference photo")) { photo ->
        withContext(Dispatchers.IO) { if (count == 0) db.savePhoto(job, -1, photo) else db.addReference(job, photo) }
        revision++
    }
}
