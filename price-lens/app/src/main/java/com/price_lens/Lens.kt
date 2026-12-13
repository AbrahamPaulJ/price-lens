package com.price_lens

import android.annotation.SuppressLint
import android.graphics.Rect
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

private fun Rect.share(w: Int, h: Int) = Box(left.toFloat() / w, top.toFloat() / h, right.toFloat() / w, bottom.toFloat() / h)

/** Reads a photo (shared from another app or picked from the gallery) for both prices and QR codes. The whole picture counts.
 *  [done] gets the text (null when the photo could not be read) and every QR code's content. */
fun readPhoto(context: android.content.Context, uri: android.net.Uri, done: (String?, List<String>) -> Unit) {
    val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrElse { android.util.Log.w("PriceLens", "photo could not be opened: $it"); done(null, emptyList()); return }
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); val scanner = BarcodeScanning.getClient()
    val text = reader.process(image); val codes = scanner.process(image)
    Tasks.whenAllComplete(text, codes).addOnCompleteListener {
        val words = if (text.isSuccessful) text.result.text else null
        val found = if (codes.isSuccessful) codes.result.mapNotNull { it.rawValue } else emptyList()
        reader.close()
        if (found.isNotEmpty()) { scanner.close(); done(words, found); return@addOnCompleteListener }
        // No code at full size is not yet "no code": a photo of a screen reads only once it is made smaller. Off the main thread.
        Thread {
            val again = runCatching { secondLook(context, uri, scanner) }.getOrElse { android.util.Log.w("PriceLens", "second look failed: $it"); null }
            android.util.Log.i("PriceLens", "photo: no code at full size; second look " + (if (again != null) "read one" else "found none"))
            scanner.close()
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(words, listOfNotNull(again)) }
        }.start()
    }
}

/** The photo opened at no more than about 2,000 dots on its long side (a camera photo is 12 million and more). */
private fun small(context: android.content.Context, uri: android.net.Uri): android.graphics.Bitmap? {
    val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, size) }
    if (size.outWidth <= 0 || size.outHeight <= 0) return null
    var sample = 1; while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= 1600) sample *= 2
    return context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) }
}

/** A photo's code, looked for again in smaller copies: first our own reader at each size ([Codes]), then the first reader
 *  on two small copies. Null when there is still none. */
private fun secondLook(context: android.content.Context, uri: android.net.Uri, scanner: com.google.mlkit.vision.barcode.BarcodeScanner): String? {
    val picture = small(context, uri) ?: return null
    val w = picture.width; val h = picture.height
    val dots = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
    Codes.read(dots, w, h)?.let { return it }
    for (long in listOf(1200, 800)) {
        val n = Math.round(maxOf(w, h) / long.toFloat()); if (n < 2) continue
        val copy = android.graphics.Bitmap.createBitmap(Codes.shrink(dots, w, h, n), w / n, h / n, android.graphics.Bitmap.Config.ARGB_8888)
        runCatching { Tasks.await(scanner.process(InputImage.fromBitmap(copy, 0))) }.getOrNull()?.firstNotNullOfOrNull { it.rawValue }?.let { return it }
    }
    return null
}

/** The camera. About twice a second one frame is read for text AND for QR codes, together, on the phone itself; [onFrame] gets
 *  the lines and the codes with their places in the upright picture, and the picture's width over its height. */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun Lens(torch: Boolean, onFrame: (List<TextLine>, List<Pair<String, Box?>>, Float) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val frameSeen = rememberUpdatedState(onFrame)
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    LaunchedEffect(camera, torch) { runCatching { camera?.cameraControl?.enableTorch(torch) } }
    DisposableEffect(owner) {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); val scanner = BarcodeScanning.getClient()
        val worker = Executors.newSingleThreadExecutor(); var last = 0L
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            // The picture on screen and the picture that is read have the same shape (4:3), so an outline lands on what it marks.
            val shape = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build().also { it.surfaceProvider = view.surfaceProvider }
            // A sharper picture than the default 640x480: small printed prices are only a few pixels tall at that size, and blur is where misreadings come from.
            val sharp = ResolutionSelector.Builder().setAspectRatioStrategy(shape).setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val analysis = ImageAnalysis.Builder().setResolutionSelector(sharp).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(worker) { frame ->
                val media = frame.image
                if (media == null || System.currentTimeMillis() - last < 450) { frame.close(); return@setAnalyzer }
                last = System.currentTimeMillis()
                val rot = frame.imageInfo.rotationDegrees; val image = InputImage.fromMediaImage(media, rot)
                // Upright size of the frame: the readers give places in the upright picture.
                val w = if (rot % 180 == 0) frame.width else frame.height; val h = if (rot % 180 == 0) frame.height else frame.width
                val text = reader.process(image); val codes = scanner.process(image)
                Tasks.whenAllComplete(text, codes).addOnCompleteListener {
                    val lines = if (text.isSuccessful) text.result.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { TextLine(l.text, it.share(w, h)) } } else emptyList()
                    val found = if (codes.isSuccessful) codes.result.mapNotNull { c -> c.rawValue?.let { it to c.boundingBox?.share(w, h) } } else emptyList()
                    frame.close()
                    frameSeen.value(lines, found, w.toFloat() / h)
                }
            }
            provider.unbindAll()
            camera = runCatching { provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }.getOrNull()
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { future.get().unbindAll() }; reader.close(); scanner.close(); worker.shutdown() }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
