package com.davidix07tv.lume.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.davidix07tv.lume.ai.Providers
import com.davidix07tv.lume.camera.CameraEngine
import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.GuidanceHint
import com.davidix07tv.lume.core.GuidancePhase
import com.davidix07tv.lume.core.GuidanceState
import com.davidix07tv.lume.core.MathUtil
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.core.PhotoMeta
import com.davidix07tv.lume.core.SceneAnalysis
import com.davidix07tv.lume.data.DecodedImage
import com.davidix07tv.lume.data.ImageCodec
import com.davidix07tv.lume.data.MediaExporter
import com.davidix07tv.lume.data.PhotoStore
import com.davidix07tv.lume.data.SettingsStore
import com.davidix07tv.lume.guidance.GuidanceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CameraUiState(
    val guidance: GuidanceState = GuidanceState(),
    val zoom: Float = 1f,
    val torch: Boolean = false,
    val lens: String = "back",
    val autoZoom: Boolean = true,
    val autoZooming: Boolean = false,
    /** Cornice trovata dall'ultima scansione ✦ (sparisce quando lo zoom l'ha raggiunta). */
    val scanFrame: NormRect? = null,
    /** Cornice disegnata a mano trascinando sul mirino. */
    val customFrame: NormRect? = null,
    val scanCount: Int = 0,
    val showGrid: Boolean = true,
    val showLevel: Boolean = true,
    val haptic: Boolean = true,
    val cameraReady: Boolean = false,
    val permissionNeeded: Boolean = true,
    val capturing: Boolean = false
)

data class SelectedPhoto(
    val meta: PhotoMeta,
    val original: DecodedImage,
    val enhanced: DecodedImage,
    val compareSplit: Float = 0.5f,
    val showCompare: Boolean = false
)

enum class LumeSheet { NONE, PRESET, SETTINGS, GALLERY, DETAILS }

class LumeViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SettingsStore(application)
    private val photoStore = PhotoStore(application)
    private val exporter = MediaExporter(application)
    private val analyzer = Providers.sceneAnalyzer
    private val enhancer = Providers.imageEnhancer
    private val guidance = GuidanceEngine()

    private var cameraEngine: CameraEngine? = null
    private var previousAnalysis: SceneAnalysis? = null
    private var lastAnalysis: SceneAnalysis? = null
    private var customReadyActive = false
    private var lastEmitMs = 0L
    @Volatile
    private var autoZoomInProgress = false
    private var autoZoomGeneration = 0
    private var lastSubjectFocusAtMs = 0L
    private var lastFocusCx = -1f
    private var lastFocusCy = -1f

    private val _cameraUi = MutableStateFlow(
        CameraUiState(
            autoZoom = settings.autoZoom,
            showGrid = settings.showGrid,
            showLevel = settings.showLevel,
            haptic = settings.haptic
        )
    )
    val cameraUi: StateFlow<CameraUiState> = _cameraUi.asStateFlow()

    private val _gallery = MutableStateFlow(photoStore.list())
    val gallery: StateFlow<List<PhotoMeta>> = _gallery.asStateFlow()

    private val _selectedPhoto = MutableStateFlow<SelectedPhoto?>(null)
    val selectedPhoto: StateFlow<SelectedPhoto?> = _selectedPhoto.asStateFlow()

    private val _sheet = MutableStateFlow(LumeSheet.NONE)
    val sheet: StateFlow<LumeSheet> = _sheet.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    val preset: CapturePreset get() = settings.preset
    val presets: List<CapturePreset> get() = CapturePreset.entries

    fun attachCamera(view: PreviewView, lifecycleOwner: LifecycleOwner) {
        if (cameraEngine != null || _cameraUi.value.permissionNeeded) return
        cameraEngine = CameraEngine(
            context = getApplication(),
            lifecycleOwner = lifecycleOwner,
            onAnalysis = ::onCameraFrame,
            onError = { showToast(it) }
        ).also { engine ->
            engine.start(view) { ok ->
                _cameraUi.value = _cameraUi.value.copy(cameraReady = ok)
                if (ok) engine.focusAtView(0.5f, 0.5f)
            }
        }
    }

    private fun onCameraFrame(argb: IntArray) {
        // Durante lo zoom automatico i frame sono in transizione: niente analisi/guidance.
        if (autoZoomInProgress) return
        val analysis = analyzer.analyze(argb, FrameSpec.ANALYSIS_WIDTH, FrameSpec.ANALYSIS_HEIGHT, previousAnalysis)
        previousAnalysis = analysis
        lastAnalysis = analysis
        val hasCustomFrame = _cameraUi.value.customFrame != null
        var state = guidance.update(
            analysis,
            _cameraUi.value.zoom,
            System.currentTimeMillis(),
            // Con una cornice disegnata dall'utente comanda la guida dedicata, niente zoom automatico.
            autoZoomEnabled = settings.autoZoom && !hasCustomFrame
        )
        if (hasCustomFrame) state = applyCustomFrameGuidance(state, analysis)
        maybeHaptic(state)
        maybeFocusSubject(analysis)
        val now = System.currentTimeMillis()
        if (now - lastEmitMs >= 90L || state.phase != _cameraUi.value.guidance.phase) {
            lastEmitMs = now
            _cameraUi.value = _cameraUi.value.copy(guidance = state)
        }
        // Il motore di guida ha confermato un soggetto stabile e lontano:
        // la camera zooma da sola su di esso, proprio come nel video di riferimento.
        if (state.suggestedCrop != null) triggerAutoZoom(state)
    }

    /**
     * Guida per la cornice disegnata dall'utente (stile Framed): una istruzione
     * alla volta finché il soggetto non è dentro la cornice; allineato e con
     * punteggio sufficiente → READY con vibrazione. Le priorità di sicurezza
     * (luce, movimento, orizzonte) restano quelle del motore di guida.
     */
    private fun applyCustomFrameGuidance(state: GuidanceState, analysis: SceneAnalysis): GuidanceState {
        val frame = _cameraUi.value.customFrame ?: return state
        val safetyHint = state.hint in SAFETY_HINTS
        val hint = GuidanceEngine.frameInstruction(analysis.subject, frame, analysis.subjectCoverage)
        val aligned = hint == GuidanceHint.NONE && analysis.hasSubject
        if (aligned && analysis.spotScore >= CUSTOM_READY_SCORE) {
            val justBecame = !customReadyActive
            customReadyActive = true
            return state.copy(
                phase = GuidancePhase.READY,
                hint = GuidanceHint.READY,
                message = GuidanceHint.READY.label,
                suggestedCrop = null,
                ready = true,
                haptic = state.haptic || justBecame
            )
        }
        customReadyActive = false
        if (safetyHint || hint == GuidanceHint.NONE) return state.copy(suggestedCrop = null, ready = false)
        val message = if (hint == GuidanceHint.FORWARD && analysis.suggestedZoom > 1.05f) {
            "${GuidanceHint.REFINE.label} · ${formatZoomShort(analysis.suggestedZoom)}"
        } else {
            hint.label
        }
        return state.copy(
            phase = GuidancePhase.GUIDE,
            hint = if (hint == GuidanceHint.FORWARD) GuidanceHint.REFINE else hint,
            message = message,
            suggestedCrop = null,
            ready = false
        )
    }

    private fun formatZoomShort(zoom: Float): String {
        val z = MathUtil.clamp(zoom, 1f, FrameSpec.ZOOM_MAX)
        return if (kotlin.math.abs(z - z.toInt()) < 0.05f) "${z.toInt()}×" else "%.1f×".format(z)
    }

    /** Autofocus/metering automatici sul soggetto individuato dall'analisi. */
    private fun maybeFocusSubject(analysis: SceneAnalysis) {
        val subject = analysis.subject ?: return
        val now = System.currentTimeMillis()
        if (now - lastSubjectFocusAtMs < SUBJECT_FOCUS_INTERVAL_MS) return
        val moved = lastFocusCx < 0f ||
            MathUtil.dist(subject.cx, subject.cy, lastFocusCx, lastFocusCy) > 0.06f
        if (!moved) return
        lastSubjectFocusAtMs = now
        lastFocusCx = subject.cx
        lastFocusCy = subject.cy
        viewModelScope.launch(Dispatchers.Main) {
            cameraEngine?.focusAtView(subject.cx, subject.cy)
        }
    }

    /**
     * Applica lo zoom automatico reale: crop region animata sul soggetto
     * (CameraEngine.applyReframeSmooth). Se la crop region viene rifiutata
     * dall'HAL, si ripiega sullo zoom centrale allo stesso fattore.
     */
    private fun triggerAutoZoom(state: GuidanceState) {
        val crop = state.suggestedCrop ?: return
        guidance.onAutoZoomApplied()
        previousAnalysis = null
        _cameraUi.value = _cameraUi.value.copy(
            guidance = state.copy(suggestedCrop = null),
            autoZooming = true
        )
        animateZoomTo(crop)
    }

    /** Zoom animato verso [crop]. Usato sia dallo zoom continuo sia dalla scansione ✦. */
    private fun animateZoomTo(crop: NormRect) {
        if (autoZoomInProgress) return
        val engine = cameraEngine ?: return
        autoZoomInProgress = true
        val generation = ++autoZoomGeneration
        val targetZoom = MathUtil.clamp(
            1f / minOf(crop.w, crop.h).coerceAtLeast(0.05f),
            FrameSpec.ZOOM_MIN,
            FrameSpec.ZOOM_MAX
        )
        viewModelScope.launch(Dispatchers.Main) {
            engine.applyReframeSmooth(
                viewCrop = crop,
                onProgress = { z ->
                    if (generation == autoZoomGeneration) {
                        _cameraUi.value = _cameraUi.value.copy(zoom = z)
                    }
                },
                onDone = { ok ->
                    if (generation != autoZoomGeneration) return@applyReframeSmooth
                    autoZoomInProgress = false
                    if (!ok) engine.setZoom(targetZoom)
                    previousAnalysis = null
                    lastAnalysis = null
                    _cameraUi.value = _cameraUi.value.copy(
                        zoom = if (ok) engine.zoomRatio else targetZoom,
                        autoZooming = false,
                        // La cornice della scansione è stata raggiunta: via dal mirino.
                        scanFrame = null
                    )
                }
            )
        }
    }

    /**
     * Scansione ✦ (stile Framed): valuta l'ultimo frame, propone la cornice
     * migliore attorno al soggetto e, se serve avvicinarsi, zooma subito.
     */
    fun scan() {
        if (autoZoomInProgress) return
        val frame = lastAnalysis?.let { GuidanceEngine.scanFrame(it) }
        if (frame == null) {
            showToast("Nessun soggetto trovato: inquadra qualcosa e riprova")
            return
        }
        customReadyActive = false
        _cameraUi.value = _cameraUi.value.copy(
            scanFrame = frame,
            customFrame = null,
            scanCount = _cameraUi.value.scanCount + 1
        )
        val frameZoom = 1f / minOf(frame.w, frame.h).coerceAtLeast(0.05f)
        if (settings.autoZoom && frameZoom > _cameraUi.value.zoom * 1.15f) {
            // Tocco esplicito dell'utente: la scansione zooma subito, anche in cooldown.
            guidance.onAutoZoomApplied()
            previousAnalysis = null
            _cameraUi.value = _cameraUi.value.copy(autoZooming = true)
            animateZoomTo(frame)
        }
    }

    /** Cornice disegnata a mano trascinando sul mirino (coordinate viewport 0..1). */
    fun setCustomFrame(frame: NormRect) {
        val clamped = frame.clamp01()
        if (clamped.w < 0.12f || clamped.h < 0.12f) return
        customReadyActive = false
        guidance.reset()
        _cameraUi.value = _cameraUi.value.copy(customFrame = clamped, scanFrame = null)
    }

    fun clearCustomFrame() {
        customReadyActive = false
        _cameraUi.value = _cameraUi.value.copy(customFrame = null)
    }

    fun setAutoZoom(enabled: Boolean) {
        settings.autoZoom = enabled
        _cameraUi.value = _cameraUi.value.copy(autoZoom = enabled)
    }

    fun onPermissionGranted() {
        _cameraUi.value = _cameraUi.value.copy(permissionNeeded = false)
    }

    fun setZoom(ratio: Float) {
        val z = MathUtil.clamp(ratio, FrameSpec.ZOOM_MIN, FrameSpec.ZOOM_MAX)
        // Lo zoom manuale vince sempre: annulla l'animazione automatica e
        // sopprime nuovi zoom automatici per il cooldown della guida.
        autoZoomGeneration++
        autoZoomInProgress = false
        guidance.onManualZoom()
        guidance.reset()
        previousAnalysis = null
        lastAnalysis = null
        customReadyActive = false
        cameraEngine?.setZoom(z)
        _cameraUi.value = _cameraUi.value.copy(
            zoom = z, autoZooming = false, scanFrame = null, customFrame = null
        )
    }

    fun zoomBy(delta: Float) = setZoom(_cameraUi.value.zoom + delta)

    fun toggleTorch() {
        val next = !_cameraUi.value.torch
        if (cameraEngine?.setTorch(next) == true) {
            _cameraUi.value = _cameraUi.value.copy(torch = next)
        }
    }

    fun flipCamera() {
        autoZoomGeneration++
        autoZoomInProgress = false
        guidance.reset()
        previousAnalysis = null
        lastAnalysis = null
        customReadyActive = false
        lastFocusCx = -1f
        lastFocusCy = -1f
        lastSubjectFocusAtMs = 0L
        if (cameraEngine?.flipCamera() == true) {
            _cameraUi.value = _cameraUi.value.copy(
                zoom = 1f,
                autoZooming = false,
                scanFrame = null,
                customFrame = null,
                lens = if (cameraEngine?.lensFacing == CameraCharacteristics.LENS_FACING_FRONT) "front" else "back",
                torch = false
            )
        }
    }

    fun focusAt(vx: Float, vy: Float) {
        // Il tocco dell'utente comanda per un po': niente autofocus automatico subito dopo.
        lastSubjectFocusAtMs = System.currentTimeMillis()
        lastFocusCx = vx
        lastFocusCy = vy
        cameraEngine?.focusAtView(vx, vy)
    }

    fun setGrid(enabled: Boolean) {
        settings.showGrid = enabled
        _cameraUi.value = _cameraUi.value.copy(showGrid = enabled)
    }

    fun setLevel(enabled: Boolean) {
        settings.showLevel = enabled
        _cameraUi.value = _cameraUi.value.copy(showLevel = enabled)
    }

    fun setHaptic(enabled: Boolean) {
        settings.haptic = enabled
        _cameraUi.value = _cameraUi.value.copy(haptic = enabled)
    }

    fun setPreset(value: CapturePreset) {
        settings.preset = value
        val current = _selectedPhoto.value
        if (current != null) {
            val enhancedArgb = enhancer.enhance(
                current.original.argb, current.original.width, current.original.height, value
            )
            val prepared = ImageCodec.prepare(
                enhancedArgb, current.original.width, current.original.height,
                ImageCodec.QUALITY_ENHANCED
            )
            _selectedPhoto.value = current.copy(
                enhanced = DecodedImage(prepared.argb, prepared.width, prepared.height),
                meta = current.meta.copy(presetId = value.id)
            )
        }
    }

    fun capture() {
        if (_cameraUi.value.capturing) return
        _cameraUi.value = _cameraUi.value.copy(capturing = true)
        run {
            cameraEngine?.takePicture(
                onSuccess = { image ->
                    viewModelScope.launch(Dispatchers.Default) {
                        try {
                            val jpeg = ImageCodec.captureToJpeg(image, image.imageInfo.rotationDegrees)
                            val decoded = ImageCodec.decode(jpeg)
                            val guidanceSnapshot = _cameraUi.value.guidance
                            withContext(Dispatchers.Main) {
                                storePhoto(decoded, guidanceSnapshot)
                            }
                        } catch (e: Exception) {
                            showToast("Scatto non riuscito: ${e.message}")
                        } finally {
                            image.close()
                            withContext(Dispatchers.Main) {
                                _cameraUi.value = _cameraUi.value.copy(capturing = false)
                            }
                        }
                    }
                },
                onError = {
                    showToast("Scatto non riuscito")
                    _cameraUi.value = _cameraUi.value.copy(capturing = false)
                }
            )
        }
    }

    private fun storePhoto(decoded: DecodedImage, guidanceState: GuidanceState) {
        val preset = settings.preset
        val originalJpeg = ImageCodec.prepare(
            decoded.argb, decoded.width, decoded.height, ImageCodec.QUALITY_ORIGINAL
        ).jpeg
        val enhancedArgb = enhancer.enhance(decoded.argb, decoded.width, decoded.height, preset)
        val enhanced = ImageCodec.prepare(
            enhancedArgb, decoded.width, decoded.height, ImageCodec.QUALITY_ENHANCED
        )
        val thumb = ImageCodec.thumbnail(enhanced.argb, enhanced.width, enhanced.height)
        val meta = PhotoMeta(
            id = photoStore.newId(),
            createdAtMs = System.currentTimeMillis(),
            presetId = preset.id,
            score = guidanceState.score,
            hint = guidanceState.hint.label,
            lens = _cameraUi.value.lens,
            zoom = _cameraUi.value.zoom,
            analyzerVersion = analyzer.version
        )
        photoStore.save(originalJpeg, enhanced.jpeg, thumb, meta)
        _gallery.value = photoStore.list()
        _selectedPhoto.value = SelectedPhoto(
            meta = meta,
            original = decoded,
            enhanced = DecodedImage(enhanced.argb, enhanced.width, enhanced.height)
        )
        vibrateSoft()
    }

    fun loadThumb(id: String): ByteArray? = photoStore.loadJpeg(id, "thumb")

    fun openSheet(value: LumeSheet) { _sheet.value = value }
    fun closeSheet() { _sheet.value = LumeSheet.NONE }

    fun openPhoto(id: String) {
        val meta = photoStore.get(id) ?: return
        val orig = photoStore.loadJpeg(id, "original") ?: return
        val enh = photoStore.loadJpeg(id, "enhanced") ?: return
        _selectedPhoto.value = SelectedPhoto(
            meta = meta,
            original = ImageCodec.decode(orig),
            enhanced = ImageCodec.decode(enh)
        )
        _sheet.value = LumeSheet.NONE
    }

    fun closePhoto() { _selectedPhoto.value = null }

    fun setCompare(enabled: Boolean, split: Float = 0.5f) {
        val current = _selectedPhoto.value ?: return
        _selectedPhoto.value = current.copy(showCompare = enabled, compareSplit = split)
    }

    fun setCompareSplit(split: Float) {
        val current = _selectedPhoto.value ?: return
        _selectedPhoto.value = current.copy(compareSplit = MathUtil.clamp01(split))
    }

    fun saveSelectedPhoto() {
        val current = _selectedPhoto.value ?: return
        val jpeg = photoStore.loadJpeg(current.meta.id, "enhanced") ?: return
        val uri = exporter.exportToGallery(jpeg, exporter.timestampName())
        showToast(if (uri != null) "Salvato in galleria" else "Salvataggio non riuscito")
    }

    fun shareSelectedPhoto(context: Context) {
        val current = _selectedPhoto.value ?: return
        val file = photoStore.fileFor(current.meta.id, "enhanced") ?: return
        try {
            context.startActivity(Intent.createChooser(exporter.shareIntent(file), "Condividi foto"))
        } catch (_: Exception) {
            showToast("Nessuna app per condividere")
        }
    }

    fun deleteSelectedPhoto() {
        val current = _selectedPhoto.value ?: return
        photoStore.delete(current.meta.id)
        _selectedPhoto.value = null
        _gallery.value = photoStore.list()
        showToast("Foto eliminata")
    }

    fun clearToast() { _toast.value = null }

    private fun showToast(message: String) { _toast.value = message }

    private fun maybeHaptic(state: GuidanceState) {
        if (state.haptic && settings.haptic) vibrateSoft()
    }

    private fun vibrateSoft() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getApplication<Application>().getSystemService(VibratorManager::class.java)
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getApplication<Application>().getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(35L, 90))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(35L)
            }
        } catch (_: Exception) {
            // Dispositivo senza motore vibrazione.
        }
    }

    override fun onCleared() {
        autoZoomGeneration++
        cameraEngine?.shutdown()
        super.onCleared()
    }

    companion object {
        private const val SUBJECT_FOCUS_INTERVAL_MS = 2500L
        private const val CUSTOM_READY_SCORE = 82
        private val SAFETY_HINTS = setOf(
            GuidanceHint.AVOID_BACKLIGHT,
            GuidanceHint.MORE_LIGHT,
            GuidanceHint.LESS_LIGHT,
            GuidanceHint.HOLD_STILL,
            GuidanceHint.ROTATE_LEFT,
            GuidanceHint.ROTATE_RIGHT
        )
    }
}
