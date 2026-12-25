package es.soutullo.blitter.android

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import es.soutullo.blitter.app.CameraDevice
import es.soutullo.blitter.app.Permission
import es.soutullo.blitter.app.Photo
import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Scan
import es.soutullo.blitter.receipt.Scanner
import es.soutullo.blitter.receipt.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads the words of an image with ML Kit. */
class TextReader {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(bitmap: Bitmap): Page = suspendCancellableCoroutine { next ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { next.resume(it.toPage(bitmap.width, bitmap.height)) }.addOnFailureListener { next.resumeWithException(it) }
    }

    /** [done] always runs, in [executor]; with null if it could not be read. */
    @ExperimentalGetImage
    fun read(image: ImageProxy, executor: Executor, done: (Page?) -> Unit) {
        val turned = image.imageInfo.rotationDegrees % 180 != 0
        val (width, height) = if (turned) image.height to image.width else image.width to image.height
        val media = image.image ?: return done(null)
        recognizer.process(InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees)).addOnCompleteListener(executor) { task ->
            done(if (task.isSuccessful) task.result.toPage(width, height) else null)
        }
    }

    private fun Text.toPage(width: Int, height: Int) = Page(
        textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e ->
            val b = e.boundingBox ?: return@mapNotNull null
            Word(e.text, b.left.toFloat() / width, b.top.toFloat() / height, b.right.toFloat() / width, b.bottom.toFloat() / height, e.confidence.takeIf { it > 0 } ?: 1f)
        },
        height.toFloat() / width,
    )
}

class AndroidCamera(private val files: PhotoFiles, private val reader: TextReader, private val log: ReadingLog?) : CameraDevice {

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    @Composable
    override fun Preview(modifier: Modifier, torch: Boolean, shots: Int, onRead: (Page?) -> Scan, onPhoto: (Photo?) -> Unit) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        val nowRead by rememberUpdatedState(onRead)
        val nowPhoto by rememberUpdatedState(onPhoto)
        val thread = remember { Executors.newSingleThreadExecutor() }
        // An image may still be being read when the screen closes. ML Kit crashes if nobody receives it.
        val worker = remember { Executor { task -> try { thread.execute(task) } catch (_: RejectedExecutionException) { task.run() } } }
        var camera by remember { mutableStateOf<Camera?>(null) }
        // The whole image that is read is on the screen, with the shape of a phone.
        val shape = AspectRatioStrategy(androidx.camera.core.AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        val capture = remember {
            ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build()
        }
        val view = remember {
            PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        }

        val session = remember { log?.start() }
        val preview = remember { androidx.camera.core.Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build() }
        val analysis = remember {
            ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder().setAspectRatioStrategy(shape)
                        .setResolutionStrategy(ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build(),
                ).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        }
        LaunchedEffect(owner) {
            var started = 0L
            var kept: Pair<Bitmap, Page>? = null
            analysis.setAnalyzer(worker) { image ->
                val now = SystemClock.elapsedRealtime()
                if (now - started < 1000 / Scanner.PER_SECOND) return@setAnalyzer image.close()
                started = now
                // The phone may turn while the camera is open.
                view.display?.rotation?.let { analysis.targetRotation = it; capture.targetRotation = it }
                reader.read(image, worker) { page ->
                    image.use {
                        val scan = runCatching { nowRead(page) }.onFailure { e -> Log.w(TAG, "Could not understand the image", e) }.getOrDefault(Scan.NOTHING)
                        session?.add(page, scan)
                        if (page == null || scan == Scan.NOTHING) return@use
                        // Once accepted, the screen waits for an answer, even if it is that it could not be saved.
                        val photo = if (scan == Scan.TAKE_KEPT) kept else runCatching { it.toBitmap().upright(it.imageInfo.rotationDegrees) to page }.onFailure { e -> Log.w(TAG, "Could not copy the image", e) }.getOrNull()
                        kept = photo.takeIf { scan == Scan.KEEP }
                        if (scan == Scan.KEEP) return@use
                        val saved = photo?.runCatching { Photo(files.save(first), second) }?.onFailure { e -> Log.w(TAG, "Could not save the photo", e) }?.getOrNull()
                        scope.launch { nowPhoto(saved) }
                    }
                }
            }
            try {
                val provider = ProcessCameraProvider.awaitInstance(context)
                provider.unbindAll()
                camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, capture)
                preview.surfaceProvider = view.surfaceProvider
            } catch (e: Exception) {
                Log.e(TAG, "Could not open the camera", e)
            }
        }
        DisposableEffect(owner) {
            onDispose {
                ProcessCameraProvider.getInstance(context).let { f -> f.addListener({ runCatching { f.get().unbind(preview, analysis, capture) } }, ContextCompat.getMainExecutor(context)) }
                thread.shutdown()
            }
        }
        LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }
        LaunchedEffect(shots) {
            if (shots == 0) return@LaunchedEffect
            val photo = runCatching { withTimeoutOrNull(MAX_SHOT) { capture.shoot(ContextCompat.getMainExecutor(context)) } }.onFailure { Log.w(TAG, "Could not take the photo", it) }.getOrNull()
            nowPhoto(photo?.let { readAndSave(it) }.also { session?.add(it?.page, null) })
        }
        AndroidView({ view }, modifier)
    }

    private suspend fun ImageCapture.shoot(executor: Executor): Bitmap = suspendCancellableCoroutine { next ->
        takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = image.use { next.resume(it.toBitmap().upright(it.imageInfo.rotationDegrees)) }
            override fun onError(exception: ImageCaptureException) = next.resumeWithException(exception)
        })
    }

    private suspend fun readAndSave(bitmap: Bitmap): Photo? = try {
        val page = reader.read(bitmap)
        withContext(Dispatchers.IO) { Photo(files.save(bitmap), page) }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the photo", e)
        null
    }

    @Composable
    override fun permission(ask: Boolean): Permission {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        fun check() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        var granted by remember { mutableStateOf(check()) }
        var asked by rememberSaveable { mutableStateOf(false) }
        val launcher = rememberLauncherForActivityResult(RequestPermission()) { granted = it }
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) granted = check() }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(ask) { if (ask && !granted && !asked) { asked = true; launcher.launch(Manifest.permission.CAMERA) } }
        return Permission(granted) {
            val activity = context as? Activity
            // After two refusals Android does not ask any more: it can only be changed in the settings of the phone.
            if (activity != null && asked && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA))
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else launcher.launch(Manifest.permission.CAMERA)
        }
    }

    /** A photo from another app or from the gallery. */
    suspend fun open(uri: Uri): Photo? = withContext(Dispatchers.IO) { files.open(uri) }?.let { readAndSave(it) }

    @Composable
    override fun gallery(onPhoto: (Photo?) -> Unit, onStart: () -> Unit): () -> Unit {
        val scope = rememberCoroutineScope()
        val nowPhoto by rememberUpdatedState(onPhoto)
        val launcher = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) {
                onStart()
                scope.launch { nowPhoto(open(uri)) }
            }
        }
        return { launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    }

    private companion object {
        const val TAG = "BlitterCamera"
        /** There is already another photo to go on with. */
        const val MAX_SHOT = 4_000L
    }
}
