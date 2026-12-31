# Architettura di Lume

Lume è un'app fotocamera on-device in Kotlin / Jetpack Compose. La regola di progetto è
mantenere **tutti i nuclei algoritmici in Kotlin puro**, senza import Android, così da
poterli testare sulla JVM e sostituire i provider a compile time.

## 1. Mappe dei moduli

```
com.davidix07tv.lume
├── core/          Models, Contracts, Presets, MathUtil        [puro Kotlin]
├── ai/
│   ├── Providers.kt                                          [registry BuildConfig]
│   └── heuristic/ SceneAnalysisCore, EnhanceCore, wrapper    [puro Kotlin]
├── camera/
│   ├── YuvSampler, ReframeCrop                               [puro Kotlin]
│   └── FrameConverter, CameraEngine                          [CameraX / Android]
├── guidance/      GuidanceEngine                             [puro Kotlin]
├── data/          ImageCodec, PhotoStore, SettingsStore,
│                  MediaExporter                              [Android]
└── ui/            LumeActivity, LumeApp, CameraScreen,
                   ViewfinderOverlays, PreviewScreen, Sheets,
                   Components, LumeIcons, LumeViewModel,
                   theme/Theme                                [Compose]
```

## 2. Flusso dei dati

```
CameraX ImageAnalysis (640×480, 4:3)
        │ FrameConverter
        ▼
YuvSampler → ARGB 144×180 (crop 4:5, rotazione, stride, mirror)
        │
        ▼
SceneAnalyzerProvider.analyze(argb, 144, 180, previous) → SceneAnalysis
        │
        ▼
GuidanceEngine.update(analysis, zoomFactor, nowMs) → GuidanceState
        │
        ▼
ViewfinderOverlays (ScoreRing, griglia, livella, box, crop, hint)
```

Se il soggetto è stabile e lontano, `GuidanceEngine` emette `suggestedCrop` e il
`LumeViewModel` applica subito lo **zoom automatico reale** (`CameraEngine.applyReframeSmooth`:
crop region animata sul soggetto + zoom equivalente) e l'autofocus sul soggetto.
Nessuna scena simulata: l'analisi gira sempre sui frame della fotocamera reale.

Flusso stile Framed ([shootframed.com](https://shootframed.com)): il pulsante ✦
chiama `LumeViewModel.scan()`, che usa `GuidanceEngine.scanFrame` (crop suggerito o
riquadro attorno al soggetto) e zooma subito se serve; trascinare sul mirino
disegna una cornice (`customFrame`) guidata da `GuidanceEngine.frameInstruction`
(centro → dimensione → allineato = READY). Una istruzione alla volta, freccia
direzionale e giallo film (`LumeFilmYellow`) su pillola, cornice e scatto READY.
Le pill di zoom 1×/2×/3×/4× leggono `GuidanceState.suggestedZoom`.

Al tap sullo shutter: `ImageCapture` → `ImageCodec.captureToJpeg` (NV21, rotazione) →
crop 4:5 + scala max 1920 px → `ImageEnhancerProvider.enhance` → `PhotoStore.save`
(`original.jpg` q95, `enhanced.jpg` q93, `thumb.jpg`, `meta.json`) → `PreviewScreen`.

## 3. Allineamento dei tre stream

Preview, ImageCapture e ImageAnalysis usano `ResolutionSelector` con
`AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY`; l'analisi punta a `640×480`
con `FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER`. Il manifest impone portrait.
Il viewport 4:5 è il ritaglio centrale comune: `YuvSampler` applica lo stesso
crop 4:5 in spazio ruotato, `PreviewView` usa `FILL_CENTER` e `ImageCodec.crop45`
ritaglia la foto allo stesso modo. Analisi, mirino e JPEG coprono quindi la stessa
regione di scena.

## 4. Analisi euristica (`SceneAnalysisCore` v1.1.0)

1. **Saliency** su 144×180: dettaglio locale (Sobel + media 5×5), unicità colore,
   saturazione, prior pelle/centro, isolamento center-surround. Media 3×3 della
   saliency prima della soglia adattiva per non frammentare texture a strisce.
2. **Bande orizzontali larghe** (≥ 12% dell'altezza con densità > 55%) rimosse.
3. **Componenti connesse** 8-vicine, area minima 0.8%, filtro strisce piatte;
   il componente con peso maggiore diventa `subject` (`PERSON` / `OBJECT`), con
   `subjectCoverage` e `subjectClipped`.
4. **Luce**: media, clip alte/basse, contrasto (p95−p5), `backlight` dal confronto
   soggetto vs anello circostante, direzione dai quadranti, `lightQuality`.
5. **Orizzonte**: Hough 2D (angolo −15°…+15°, intercetta con bin da 6 px) su
   gradienti di luma lisciati 5×5. La seconda dimensione risolve i gradoni delle
   linee inclinate; angolo negativo = lato destro più basso.
6. **Stabilità**: griglia 12×15, differenza compensata per il cambio medio di
   esposizione; `stability = 1 − motion / 0.07`, `steady` se `motion < 0.042`.
7. **Composizione**: terzi/centro, dimensione ideale, headroom, clutter bordi,
   penalità di taglio sui bordi.
8. **Punteggio**: `0.34·luce + 0.40·composizione + 0.26·stabilità`, poi i tetti
   (controluce 72, molto scuro 66, soggetto bruciato 80, orizzonte > 3.2° → 84,
   mosso 78, crop in sospeso 82).
9. **Note**: sovraesposto (`meanLuma > 0.62` e `clippedHighlights > 0.10`) →
   «Alte luci» e nessun crop; bassa luce → «Luce scarsa»; controluce → «Controluce».
10. **Crop suggerito**: riquadro 4:5 più stretto (`w = h = f`) attorno al soggetto
    piccolo o a un soggetto alto con cielo; fattore `f = sqrt(coverage / target)`,
    target 0.32 (0.44 per il caso "crown"). Il fattore di zoom equivalente è `1/f`.

## 5. Guida (`GuidanceEngine`)

| Parametro | Valore |
| --- | --- |
| EMA punteggio | α = 0.35 |
| Isteresi hint | 2 frame consecutivi |
| READY | entra ≥ 86, esce < 82, vibrazione solo all'ingresso |
| SUGGEST (zoom automatico) | 5 frame consecutivi, stesso soggetto (centro entro 0.12, dimensione entro ×0.65–1.55), zoom < 1.02×, frame fermo, controluce basso, fuori cooldown |
| Scan ✦ | Immediata su richiesta: cornice da `scanFrame`, zoom animato se `frameZoom > zoom×1.15`; contatore in UI |
| Cornice tua | `frameInstruction`: scostamento centro > 0.10 → direzione; area soggetto/cornice < 0.40 → avanti/zoom, > 1.70 → indietro; altrimenti allineato (READY se score ≥ 82) |
| Cooldown | 12 s dopo zoom automatico e dopo zoom manuale (pinch/pulsanti) |
| Toggle | Impostazioni → "Zoom automatico sul soggetto" (default: attivo) |
| Fasi | `OFF`, `SEARCHING`, `SUGGEST`, `GUIDE`, `READY` |

Priorità degli hint: note di luce → controluce → movimento → inclinazione orizzonte →
assenza di soggetto → direzione (sinistra/destra, avanti/indietro, alza l'angolo).

## 6. Reframing (`ReframeCrop` + `CameraEngine`)

1. Il crop suggerito è espresso in frazioni WYSIWYG del viewport 4:5 (`w = h = f`).
2. `ReframeCrop.desiredRect` lo porta nel buffer 4:3 di analisi espandendo la larghezza
   attorno al centro fino ad avere pixel-aspect 4:3, con clamp in [0, 1].
3. `ReframeCrop.cropRegion` mappa i quattro angoli nell'active array del sensore usando
   `ResolutionInfo.resolution`, `ResolutionInfo.cropRect` e la rotazione, poi riallinea
   l'aspetto e fa clamp dentro `SENSOR_INFO_ACTIVE_ARRAY_SIZE`.
4. `CameraEngine.applyReframe` imposta `SCALER_CROP_REGION` tramite
   `Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(...)`
   (priorità `ALWAYS_OVERRIDE`) e chiama `setZoomRatio(1/f)`. Se l'HAL rifiuta o lo zoom
   viene limitato dal dispositivo, si torna allo zoom centrale.
4b. Lo zoom automatico usa `applyReframeSmooth`: 18 step in ~650 ms lungo
   `ReframeCrop.interpolate` (smoothstep) dal riquadro corrente al target, con
   callback di progresso per la pill zoom in UI. Zoom manuale, flip e shutdown
   annullano l'animazione (handler richiamato, contatore di generazione nel ViewModel).
4c. Durante l'animazione il ViewModel ignora i frame di analisi (transizione non
   valida per motion/score) e azzera `previousAnalysis` alla fine.
5. Zoom pill/pinch e flip cancellano le opzioni custom (`clearCaptureRequestOptions`).
6. Con crop attivo, `viewToSensorNormalized` mappa il tocco nel crop e `focusAtView`
   sposta il punto di metering: `pt' = clamp(0.5 + (P − 0.5) · zoom)`.
7. Autofocus automatico: se il centro del soggetto si sposta > 0.06 e sono passati
   ≥ 2.5 s dall'ultimo focus, il ViewModel chiama `focusAtView(cx, cy)` sul soggetto.
   Il tap dell'utente aggiorna la stessa memoria e ha precedenza per 2.5 s.

## 7. Persistenza e export

- `PhotoStore`: `filesDir/photos/<id>/{original,enhanced,thumb}.jpg` + `meta.json`.
- `SettingsStore`: SharedPreferences `lume_settings` (zoom automatico, griglia, livella,
  vibrazione, preset, id provider).
- `ImageCodec`: decodifica con `ExifInterface` (rotazione), crop 4:5, lato lungo
  massimo 1920 px, JPEG q95 originale / q93 migliorato.
- `MediaExporter`: `MediaStore` con `IS_PENDING` su API ≥ 29, `FileProvider` per
  la condivisione. Nessun permesso `INTERNET`.

## 8. Provider e test

`Providers` legge `BuildConfig.SCENE_ANALYZER_ID` e `BuildConfig.IMAGE_ENHANCER_ID`,
popolati da `-Plume.sceneAnalyzer` e `-Plume.enhancer` (default `heuristic`).
I test JVM sono in `app/src/test/java/com/davidix07tv/lume/`:
`SceneAnalysisTest`, `EnhanceCoreTest`, `GuidanceEngineTest`, `ReframeCropTest`,
`YuvSamplerTest`.

## 9. Limiti noti

- Nessuna verifica su dispositivo fisico o emulatore: accettazione HAL della crop
  region, allineamento pan anteprima/JPEG, mirror frontale, tap-to-focus, MediaStore,
  vibrazioni restano da validare su hardware.
- Fotocamera frontale: anteprima e analisi specchiate, JPEG salvato non specchiato.
- Suggerimenti di crop offerti solo a 1× (`zoomFactor < 1.02`).
- Lo zoom automatico parte solo da 1× (zoom < 1.02×) e con soggetto fermo:
  inquadrature in movimento o in controluce forte non vengono zoomate.
- La taratura dello zoom automatico (5 frame stabili, tolleranze 0.12 / ×0.65–1.55)
  va validata su dispositivo reale con soggetti lontani di tipo diverso.
