package com.davidix07tv.lume.camera

import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.IntRect
import com.davidix07tv.lume.core.MathUtil
import com.davidix07tv.lume.core.NormRect
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Motore CameraX: tre stream (Preview, ImageCapture, ImageAnalysis) tutti 4:3 con
 * ResolutionSelector. Il viewport 4:5 ritaglia centralmente tutti e tre, quindi
 * analisi, mirino e JPEG vedono la stessa regione.
 */
class CameraEngine(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onAnalysis: (IntArray) -> Unit,
    private val onError: (String) -> Unit
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var cameraControl: CameraControl? = null
    private var cameraInfo: CameraInfo? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var previewView: PreviewView? = null
    private var activeArray: IntRect? = null
    private var currentDesired: NormRect? = null
    private var analysisBusy = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var zoomAnimation: Runnable? = null

    /** True mentre è in corso lo zoom automatico animato verso il soggetto. */
    var isAutoZooming: Boolean = false
        private set

    @Volatile
    private var lastRotation: Int = Surface.ROTATION_90

    var lensFacing: Int = CameraSelector.LENS_FACING_BACK
        private set
    var zoomRatio: Float = 1f
        private set
    var torchEnabled: Boolean = false
        private set
    val isReframed: Boolean get() = currentDesired != null

    fun start(view: PreviewView, onReady: (Boolean) -> Unit) {
        previewView = view
        view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        view.scaleType = PreviewView.ScaleType.FILL_CENTER
        ProcessCameraProvider.getInstance(context).addListener({
            try {
                val provider = ProcessCameraProvider.getInstance(context).get()
                cameraProvider = provider
                bind(provider, lensFacing)
                onReady(true)
            } catch (e: Exception) {
                onError("Avvio fotocamera non riuscito: ${e.message}")
                onReady(false)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun bind(provider: ProcessCameraProvider, facing: Int) {
        cancelAutoZoomAnimation()
        provider.unbindAll()
        val selectorBuilder = CameraSelector.Builder().requireLensFacing(facing)
        val selector = try {
            selectorBuilder.build().also { provider.hasCamera(it) }
        } catch (_: Exception) {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val ratioStrategy = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val commonSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(ratioStrategy)
            .build()
        val analysisSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(ratioStrategy)
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        preview = Preview.Builder()
            .setResolutionSelector(commonSelector)
            .build()
            .also { it.surfaceProvider = previewView?.surfaceProvider }

        imageCapture = ImageCapture.Builder()
            .setResolutionSelector(commonSelector)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()

        imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(analysisExecutor) { image ->
                    if (analysisBusy) {
                        image.close()
                        return@setAnalyzer
                    }
                    analysisBusy = true
                    try {
                        lastRotation = image.imageInfo.rotationDegrees
                        val mirror = facing == CameraSelector.LENS_FACING_FRONT
                        val argb = FrameConverter.toArgb(image, mirror)
                        onAnalysis(argb)
                    } catch (_: Exception) {
                        // Frame intermittente o chiuso: si ignora.
                    } finally {
                        image.close()
                        analysisBusy = false
                    }
                }
            }

        camera = provider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            imageCapture,
            imageAnalysis
        ).also {
            cameraControl = it.cameraControl
            cameraInfo = it.cameraInfo
            lensFacing = facing
            torchEnabled = false
            zoomRatio = 1f
            currentDesired = null
            activeArray = readActiveArray(it.cameraInfo)
        }
    }

    private fun readActiveArray(info: CameraInfo): IntRect? = try {
        val r = Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        r?.let { IntRect(it.left, it.top, it.right, it.bottom) }
    } catch (_: Exception) {
        null
    }

    fun takePicture(onSuccess: (ImageProxy) -> Unit, onError: (ImageCaptureException) -> Unit) {
        val capture = imageCapture ?: run {
            onError(ImageCaptureException(ImageCapture.ERROR_CAMERA_CLOSED, "Fotocamera non pronta", null))
            return
        }
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = onSuccess(image)
                override fun onError(exception: ImageCaptureException) = onError(exception)
            }
        )
    }

    fun setTorch(enabled: Boolean): Boolean {
        val control = cameraControl ?: return false
        return try {
            control.enableTorch(enabled).addListener({
                torchEnabled = enabled
            }, ContextCompat.getMainExecutor(context))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setZoom(ratio: Float) {
        cancelAutoZoomAnimation()
        val clamped = MathUtil.clamp(ratio, FrameSpec.ZOOM_MIN, FrameSpec.ZOOM_MAX)
        clearReframe()
        cameraControl?.setZoomRatio(clamped)
        zoomRatio = clamped
    }

    fun flipCamera(): Boolean {
        val provider = cameraProvider ?: return false
        val next = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else CameraSelector.LENS_FACING_BACK
        return try {
            bind(provider, next)
            true
        } catch (_: Exception) {
            bind(provider, lensFacing)
            false
        }
    }

    /** Applica SCALER_CROP_REGION con priorità ALWAYS_OVERRIDE + zoom equivalente. */
    fun applyReframe(crop: NormRect): Boolean {
        cancelAutoZoomAnimation()
        return applyDesired(ReframeCrop.desiredRect(crop))
    }

    /**
     * Zoom automatico animato verso [viewCrop] (frazioni del viewport 4:5):
     * la crop region si stringe in ~[durationMs] con easing smoothstep e lo zoom
     * equivalente cresce di pari passo, come una costruzione che si avvicina
     * gradualmente al soggetto invece di un taglio netto.
     * [onProgress] riceve lo zoom istantaneo per aggiornare la UI.
     */
    fun applyReframeSmooth(
        viewCrop: NormRect,
        durationMs: Long = 650L,
        onProgress: (Float) -> Unit = {},
        onDone: (Boolean) -> Unit = {}
    ) {
        cancelAutoZoomAnimation()
        val target = ReframeCrop.desiredRect(viewCrop)
        val info0 = imageAnalysis?.resolutionInfo
        if (cameraControl == null || info0 == null) {
            onDone(false)
            return
        }
        // Snapshot PRIMA dell'animazione: ResolutionInfo.cropRect puo' riflettere la
        // crop region gia' applicata agli step precedenti; riusarlo a ogni step
        // applicherebbe il restringimento due volte. Tutti gli step usano questa base.
        val baseCrop = IntRect(info0.cropRect.left, info0.cropRect.top, info0.cropRect.right, info0.cropRect.bottom)
        val baseRes = info0.resolution
        val from = currentDesired
        val steps = 18
        val intervalMs = (durationMs / steps).coerceAtLeast(16L)
        var step = 0
        var ok = true
        isAutoZooming = true
        val runnable = object : Runnable {
            override fun run() {
                step++
                val t = step.toFloat() / steps
                val desired = ReframeCrop.interpolate(from, target, t)
                ok = applyDesired(desired, baseCrop, baseRes) && ok
                onProgress(ReframeCrop.zoomFor(desired))
                if (step < steps) {
                    mainHandler.postDelayed(this, intervalMs)
                } else {
                    zoomAnimation = null
                    isAutoZooming = false
                    onDone(ok)
                }
            }
        }
        zoomAnimation = runnable
        mainHandler.post(runnable)
    }

    private fun applyDesired(
        desired: NormRect,
        fixedSensorCrop: IntRect? = null,
        fixedResolution: Size? = null
    ): Boolean {
        val control = cameraControl ?: return false
        val analysis = imageAnalysis ?: return false
        // Con lo snapshot passato dall'animazione non serve ResolutionInfo:
        // la sua cropRect puo' gia' includere gli step precedenti.
        val res: Size
        val sensorCrop: IntRect
        if (fixedSensorCrop != null && fixedResolution != null) {
            res = fixedResolution
            sensorCrop = fixedSensorCrop
        } else {
            val info = analysis.resolutionInfo ?: return false
            res = info.resolution
            sensorCrop = IntRect(info.cropRect.left, info.cropRect.top, info.cropRect.right, info.cropRect.bottom)
        }
        return try {
            val array = activeArray ?: sensorCrop
            val region = ReframeCrop.cropRegion(
                desired = desired,
                bufferWidth = res.width,
                bufferHeight = res.height,
                cropRect = sensorCrop,
                rotationDegrees = lastRotation,
                activeArray = array
            )
            val request = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.SCALER_CROP_REGION,
                    Rect(region.left, region.top, region.right, region.bottom)
                )
                .build()
            Camera2CameraControl.from(control).setCaptureRequestOptions(request)
            val zoom = ReframeCrop.zoomFor(desired)
            control.setZoomRatio(zoom)
            zoomRatio = zoom
            currentDesired = desired
            true
        } catch (_: Exception) {
            // HAL rifiuta la crop region: si torna allo zoom centrale.
            currentDesired = null
            try {
                Camera2CameraControl.from(control).clearCaptureRequestOptions()
            } catch (_: Exception) {
                // Nessuna opzione custom attiva.
            }
            cameraControl?.setZoomRatio(1f)
            zoomRatio = 1f
            false
        }
    }

    private fun cancelAutoZoomAnimation() {
        zoomAnimation?.let { mainHandler.removeCallbacks(it) }
        zoomAnimation = null
        isAutoZooming = false
    }

    fun clearReframe() {
        cameraControl?.let { control ->
            try {
                Camera2CameraControl.from(control).clearCaptureRequestOptions()
            } catch (_: Exception) {
                // Nessuna opzione custom attiva.
            }
        }
        currentDesired = null
    }

    /** Mappa un punto del viewport (0..1) nel buffer normalizzato, tenendo conto del crop. */
    fun viewToSensorNormalized(vx: Float, vy: Float): Pair<Float, Float> {
        val d = currentDesired ?: return MathUtil.clamp01(vx) to MathUtil.clamp01(vy)
        return MathUtil.clamp01(d.x + vx * d.w) to MathUtil.clamp01(d.y + vy * d.h)
    }

    /** Tap-to-focus/metering compensato per lo zoom attivo. */
    fun focusAtView(vx: Float, vy: Float) {
        val control = cameraControl ?: return
        val view = previewView ?: return
        val (sx, sy) = viewToSensorNormalized(vx, vy)
        val z = zoomRatio.coerceAtLeast(1f)
        val px = MathUtil.clamp01(0.5f + (sx - 0.5f) * z)
        val py = MathUtil.clamp01(0.5f + (sy - 0.5f) * z)
        val point = view.meteringPointFactory.createPoint(px * view.width, py * view.height)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        try {
            control.startFocusAndMetering(action)
        } catch (_: Exception) {
            // Dispositivo senza AF/AEPoint.
        }
    }

    fun shutdown() {
        cancelAutoZoomAnimation()
        cameraProvider?.unbindAll()
        analysisExecutor.shutdownNow()
        cameraProvider = null
        camera = null
        previewView = null
    }
}
