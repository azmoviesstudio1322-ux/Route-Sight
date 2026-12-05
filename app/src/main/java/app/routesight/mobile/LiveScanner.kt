package app.routesight.mobile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

fun hasCamera(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * Success / error feedback honouring [AppSettings]: one short buzz and a beep for success,
 * a double buzz and a low tone for a wrong code.
 */
fun scanFeedback(view: View, success: Boolean) {
    if (AppSettings.vibrate) {
        val context = view.context
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        if (vibrator?.hasVibrator() == true) runCatching {
            vibrator.vibrate(
                if (success) VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
                else VibrationEffect.createWaveform(longArrayOf(0, 60, 90, 60), -1),
            )
        } else view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) (if (success) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT)
            else HapticFeedbackConstants.LONG_PRESS,
        )
    }
    if (AppSettings.sound) runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
        tone.startTone(if (success) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_NACK, 140)
        Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 400)
    }
}

/**
 * Live in-app viewfinder. Every camera frame's brightness plane is decoded on a background thread with
 * ZXing (QR, Code 128, Code 39, Data Matrix, EAN-13). Fully offline. [onCode] runs on the main thread;
 * the same code is not reported again for 1.5 s.
 */
@Composable
fun LiveScanner(modifier: Modifier = Modifier, active: Boolean = true, hint: String = t("Point at a label"), onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(hasCamera(context)) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        if (!granted) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph("Scan", mint, 40.dp)
                Text(if (asked) t("Camera permission is off. Allow it to scan live, or use a saved photo or manual entry below.")
                     else t("RouteSight needs the camera to read labels. Images never leave this phone."),
                    color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = forest)) {
                    Text(t("Allow camera"))
                }
            }
        } else CameraFeed(hint, active, onCode)
    }
}

@Composable
private fun BoxScope.CameraFeed(hint: String, active: Boolean, onCode: (String) -> Unit) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val current by rememberUpdatedState(onCode)
        val running = rememberUpdatedState(active)
        var camera by remember { mutableStateOf<Camera?>(null) }
        var torch by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var flash by remember { mutableIntStateOf(0) }
        val preview = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
        DisposableEffect(lifecycleOwner) {
            val worker = Executors.newSingleThreadExecutor()
            val main = Handler(Looper.getMainLooper())
            val cooling = AtomicBoolean(false)
            var disposed = false
            var frame = 0
            var provider: ProcessCameraProvider? = null
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (disposed) return@addListener
                val p = runCatching { future.get() }.getOrNull() ?: run { failed = true; return@addListener }
                provider = p
                val usePreview = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                        ).build(),
                    ).build()
                analysis.setAnalyzer(worker) { image ->
                    try {
                        if (running.value && !cooling.get()) {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                            val text = LabelCodec.decodeLuminance(bytes, plane.rowStride, image.width, image.height, tryRotated = frame++ % 2 == 1)?.trim()
                            if (!text.isNullOrEmpty() && cooling.compareAndSet(false, true)) {
                                main.post {
                                    if (!disposed) { flash++; current(text) }
                                }
                                main.postDelayed({ cooling.set(false) }, 1500)
                            }
                        }
                    } catch (e: Exception) {
                        // A bad frame is skipped; the next one is tried.
                    } finally { image.close() }
                }
                try {
                    p.unbindAll()
                    val selector = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    camera = p.bindToLifecycle(lifecycleOwner, selector, usePreview, analysis)
                } catch (e: Exception) { failed = true }
            }, ContextCompat.getMainExecutor(context))
            onDispose {
                disposed = true
                runCatching { provider?.unbindAll() }
                worker.shutdown()
                camera = null
            }
        }
        AndroidView({ preview }, Modifier.fillMaxSize())
        ViewfinderOverlay(Modifier.fillMaxSize(), flash)
        if (failed) Text(t("The camera could not start. Use a saved photo or enter the code."), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
        Text(hint, color = Color.White, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.BottomCenter).padding(14.dp).background(Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
        val cam = camera
        if (cam != null && cam.cameraInfo.hasFlashUnit()) {
            Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(44.dp).clip(CircleShape)
                .background(if (torch) mint else Color(0x99000000))) {
                TextButton(onClick = { torch = !torch; cam.cameraControl.enableTorch(torch) }, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(0.dp)) {
                    Text(t("💡"), color = if (torch) forest else Color.White)
                }
            }
        }
}

/** Dimmed surround, corner brackets, a sweeping line and a green flash on each successful read. */
@Composable
private fun ViewfinderOverlay(modifier: Modifier, flash: Int) {
    val sweep by rememberInfiniteTransition(label = "finder").animateFloat(0f, 1f,
        infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "finder-line")
    val glow = remember { Animatable(0f) }
    LaunchedEffect(flash) { if (flash > 0) { glow.snapTo(1f); glow.animateTo(0f, tween(600)) } }
    Canvas(modifier) {
        val w = size.width * .78f; val h = size.height * .52f
        val left = (size.width - w) / 2; val top = (size.height - h) / 2
        val shade = Color(0x77000000)
        drawRect(shade, Offset.Zero, GSize(size.width, top))
        drawRect(shade, Offset(0f, top + h), GSize(size.width, size.height - top - h))
        drawRect(shade, Offset(0f, top), GSize(left, h))
        drawRect(shade, Offset(left + w, top), GSize(size.width - left - w, h))
        val c = lerpColor(mint, Color(0xff3ddc84), glow.value)
        val arm = minOf(w, h) * .18f; val sw = 5.dp.toPx()
        for ((x, y, dx, dy) in listOf(listOf(left, top, 1f, 1f), listOf(left + w, top, -1f, 1f), listOf(left, top + h, 1f, -1f), listOf(left + w, top + h, -1f, -1f))) {
            drawLine(c, Offset(x, y), Offset(x + arm * dx, y), sw, cap = StrokeCap.Round)
            drawLine(c, Offset(x, y), Offset(x, y + arm * dy), sw, cap = StrokeCap.Round)
        }
        val ly = top + h * (.08f + .84f * sweep)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, mint.copy(alpha = .3f)), ly - 40f, ly), Offset(left + 8, ly - 40f), GSize(w - 16, 40f))
        drawLine(mint, Offset(left + 8, ly), Offset(left + w - 8, ly), 2.dp.toPx(), cap = StrokeCap.Round)
        if (glow.value > 0f) drawRect(Color(0xff3ddc84).copy(alpha = .25f * glow.value), Offset(left, top), GSize(w, h))
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f,
)

/** Full-screen live scanner used for shelf codes. */
@Composable
fun ScannerDialog(title: String, subtitle: String, onDismiss: () -> Unit, onCode: (String) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = forest, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Text(subtitle, color = mint)
                    }
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = mint)) { Text(t("Close")) }
                }
                LiveScanner(Modifier.fillMaxWidth().weight(1f), hint = t("Hold the shelf label inside the frame")) { onCode(it) }
                Text(t("Codes are read on this phone. Nothing is uploaded."), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
