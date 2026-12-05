package com.price_lens

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import android.util.Size
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/** Reads every price in a photo (shared from another app or picked from the gallery). The whole picture counts, not just the box. */
fun readPhoto(context: android.content.Context, uri: android.net.Uri, done: (String?) -> Unit) {
    val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrElse { android.util.Log.w("PriceLens", "photo could not be opened: $it"); done(null); return }
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    reader.process(image).addOnSuccessListener { android.util.Log.i("PriceLens", "photo text: ${it.text.replace('\n', '|').take(300)}"); done(it.text) }.addOnFailureListener { android.util.Log.w("PriceLens", "photo not read: $it"); done(null) }.addOnCompleteListener { reader.close() }
}

/** Only the lines in the aiming box, and big enough to be a price people would point at: small or stray text is where misreadings come from. */
fun inBox(t: com.google.mlkit.vision.text.Text, w: Int, h: Int): String = t.textBlocks.flatMap { it.lines }.filter { l ->
    val b = l.boundingBox ?: return@filter false
    b.centerX() in (w * BOX_LEFT).toInt()..(w * (1 - BOX_LEFT)).toInt() && b.centerY() in (h * BOX_TOP).toInt()..(h * (1 - BOX_TOP)).toInt() && b.height() >= h * 0.008
}.joinToString("\n") { it.text }
/** The aiming box, as a share of the picture: drawn on screen with the same numbers. */
const val BOX_LEFT = 0.12f; const val BOX_TOP = 0.30f

/** The camera. In price mode it reads text twice a second; in code mode it looks for a QR code. Everything happens on the phone. */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun Lens(codes: Boolean, onText: (String) -> Unit, onCode: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val wantCodes = rememberUpdatedState(codes); val text = rememberUpdatedState(onText); val code = rememberUpdatedState(onCode)
    val view = PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    DisposableEffect(owner) {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); val scanner = BarcodeScanning.getClient()
        val worker = Executors.newSingleThreadExecutor(); var last = 0L
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            // A sharper picture than the default 640x480: small printed prices are only a few pixels tall at that size, and blur is where misreadings come from.
            val sharp = ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val analysis = ImageAnalysis.Builder().setResolutionSelector(sharp).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(worker) { frame ->
                val media = frame.image
                if (media == null || System.currentTimeMillis() - last < 450) { frame.close(); return@setAnalyzer }
                last = System.currentTimeMillis()
                val rot = frame.imageInfo.rotationDegrees; val image = InputImage.fromMediaImage(media, rot)
                // Upright size of the frame, to know where the aiming box is.
                val w = if (rot % 180 == 0) frame.width else frame.height; val h = if (rot % 180 == 0) frame.height else frame.width
                if (wantCodes.value) scanner.process(image).addOnSuccessListener { l -> l.firstNotNullOfOrNull { it.rawValue }?.let { code.value(it) } }.addOnCompleteListener { frame.close() }
                else reader.process(image).addOnSuccessListener { t -> text.value(inBox(t, w, h)) }.addOnCompleteListener { frame.close() }
            }
            provider.unbindAll()
            provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { future.get().unbindAll() }; reader.close(); scanner.close(); worker.shutdown() }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
