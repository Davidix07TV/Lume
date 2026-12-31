# Lume

[![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Android](https://img.shields.io/badge/Android-8%2B%20%7C%20SDK%2035-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Jetpack Compose](https://img.shields.io/badge/Compose-BOM%202024.10.01-4285F4)](https://developer.android.com/jetpack/compose)
[![CameraX](https://img.shields.io/badge/CameraX-1.4.0-4285F4)](https://developer.android.com/media/camera/camerax)
[![Privacy](https://img.shields.io/badge/privacy-on--device%20only-2E7D32)](docs/ARCHITECTURE.md)

**Una fotocamera Android "privacy-first" con guida AI in tempo reale.**
Il mirino valuta l'inquadratura con uno **Spot Score 0–100**, suggerisce cosa correggere e,
quando lo scatto è pronto, dice *«Scatta ora»* con una vibrazione leggera. Se il soggetto è
lontano, l'app **zooma da sola su di lui** (come nel [video della issue #1](https://github.com/Davidix07TV/Lume/issues/1))
e mette a fuoco sul soggetto. Poi migliori la foto sul dispositivo, confronti prima/dopo e
salvi in galleria. Solo fotocamera reale: nessuna scena finta, nessun fallback.

> Ispirata al concept di [issue #1](https://github.com/Davidix07TV/Lume/issues/1).
> Nessuna rete, nessun permesso Internet, nessuna analytics: tutto resta sul telefono.

---

## In breve

| Caratteristica | Dettaglio |
| --- | --- |
| Guida live | Spot Score 0–100, anello punteggio, hint in italiano |
| Overlay | Griglia a terzi, livella orizzonte, parentesi sul soggetto, cornice guida gialla, una istruzione alla volta con freccia |
| Scan ✦ | Tocchi ✦: l'app trova la cornice migliore, la disegna sul mirino e zooma da sola sul soggetto |
| Cornice tua | Trascini sul mirino per disegnare la shot che vuoi: la guida ti ci porta (sposta/zoom/fermati), poi scatti |
| Zoom automatico | Soggetto stabile per 5 frame → zoom animato sul soggetto via `SCALER_CROP_REGION` + zoom equivalente, autofocus sul soggetto |
| Pill zoom | 1× 2× 3× 4×: quella suggerita dall'analisi resta evidenziata in giallo |
| Miglioramento | 4 preset on-device: Auto, Naturale, Vivido, Bianco e Nero |
| Anteprima | Stile stampa, confronto Prima/Dopo trascinabile, salvataggio e condivisione |
| Fotocamera | Tre stream CameraX 4:3 allineati al viewport 4:5, zoom 1×–4×, torcia, tap-to-focus |
| Minimo | Android 8.0 (API 26), target/compile SDK 35, portrait |

---

## Come funziona lo Spot Score

Il punteggio è una media pesata di tre componenti, con tetti di sicurezza:

| Componente | Peso | Cosa misura |
| --- | ---: | --- |
| Luce | 34% | Esposizione, contrasto, clip, controluce |
| Composizione | 40% | Terzi, dimensione soggetto, headroom, clutter bordi, tagli |
| Stabilità | 26% | Differenza griglia 12×15 compensata per cambi di esposizione |

| Condizione | Tetto | Messaggio |
| --- | ---: | --- |
| Controluce | 72 | Evita il controluce |
| Scena molto scura | 66 | Cerca più luce |
| Soggetto bruciato | 80 | — |
| Orizzonte inclinato > 3.2° | 84 | Ruota a sinistra / destra |
| Frame mosso | 78 | Tieni fermo |
| Ritaglio in sospeso | 82 | Zoom automatico |
| Alte luci (sovraesposto) | nessun crop | Attenua la luce · nota «Alte luci» |

La guida usa isteresi per non tremolare: EMA sul punteggio (α = 0.35), 2 frame
consecutivi per cambiare hint, ingresso in `READY` a ≥ 86 e uscita sotto 82.
Lo **zoom automatico** parte dopo 5 frame consecutivi con lo stesso soggetto
(centro fermo entro 0.12 e dimensione stabile), solo a 1× e solo se il frame è
fermo e senza controluce forte: la camera si avvicina da sola, poi la guida
ricalcola il punteggio sulla nuova inquadratura. Cooldown di 12 s dopo ogni
zoom automatico e dopo ogni zoom manuale, così l'app non litiga con l'utente.
In Impostazioni puoi spegnere lo zoom automatico.

---

## Come Framed: Scan, cornice, una istruzione alla volta

Ispirata all'esperienza di [Framed](https://shootframed.com) (e al video della
[issue #1](https://github.com/Davidix07TV/Lume/issues/1)), ma implementata da zero
in Kotlin, senza marchio né asset dell'app originale:

1. **Scan ✦** — Tocchi il pulsante giallo ✦. L'analisi legge la scena e propone la
   cornice: posizione, dimensione e zoom suggerito. La cornice si disegna sul mirino
   (rettangolo giallo film, tacche agli angoli, datum tratteggiato, mirino centrale)
   e la camera si avvicina da sola al soggetto con un'animazione dolce.
2. **Una istruzione alla volta** — La pillola in giallo dice una cosa sola per volta,
   con la freccia: *← Spostati a sinistra*, *⟲ Ruota a sinistra*, *Zoom automatico · 2×*…
   Quando sei allineato, lo scatto si illumina di giallo, vibra e dice *«Scatta ora»*.
3. **La tua cornice** — Trascini sul mirino per disegnare la shot che hai in mente.
   La guida ti porta dentro quella cornice (centra il soggetto, poi regola la
   distanza) finché non sei allineato.
4. **Pill di zoom** — 1×, 2×, 3×, 4× sempre visibili: la pill suggerita dall'analisi
   è evidenziata con il bordo giallo.
5. **Sviluppo** — Dopo lo scatto scegli il look (preset), confronti prima/dopo e
   salvi: la stampa resta 4:5.

---

## Architettura

| Modulo | Responsabilità | Dipendenze Android |
| --- | --- | --- |
| `core/` | Modelli, contratti dei provider, preset, matematica | no |
| `ai/heuristic/` | `SceneAnalysisCore` (saliency, componenti, Hough, score) ed `EnhanceCore` | no |
| `camera/` | `YuvSampler`, `ReframeCrop`, `FrameConverter`, `CameraEngine` | solo `CameraEngine`/`FrameConverter` |
| `guidance/` | `GuidanceEngine`: fasi, hint, isteresi, cooldown | no |
| `data/` | `ImageCodec`, `PhotoStore`, `SettingsStore`, `MediaExporter` | sì |
| `ui/` | Compose Material 3 tema scuro, mirino, anteprima, sheet, ViewModel | sì |

Dettagli completi in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Compilare e testare

Servono JDK 17, Android SDK 35 e Gradle 8.10.2 (wrapper incluso).

```bash
export JAVA_HOME="$HOME/lume-tools/jdk17"
export ANDROID_HOME="$HOME/lume-tools/android-sdk"

./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

### Build automatica (GitHub Actions)

Il workflow [`.github/workflows/build-app.yml`](.github/workflows/build-app.yml)
builda l'app a ogni push su `main`/`arena/**`, a ogni pull request e a mano
(**Actions → Build Lume → Run workflow**): installa JDK 17 e Android SDK 35,
esegue `:app:testDebugUnitTest :app:assembleDebug` e pubblica l'APK debug come
artifact `lume-debug-apk` (più i report dei test), disponibile dalla pagina
del run nella sezione *Artifacts*.

I provider sono selezionabili a compile time (default `heuristic`):

```bash
./gradlew :app:assembleDebug -Plume.sceneAnalyzer=heuristic -Plume.enhancer=heuristic
```

I test JVM coprono `SceneAnalysisCore`, `EnhanceCore`, `GuidanceEngine`
(zoom automatico, cooldown, isteresi), `ReframeCrop` (incluso il percorso di
animazione) e `YuvSampler`.

---

## Privacy

| Domanda | Risposta |
| --- | --- |
| L'app ha accesso a Internet? | No: nessun permesso `INTERNET` nel manifest. |
| Le foto lasciano il dispositivo? | No: salvate in `filesDir/photos/`, export solo locale via MediaStore. |
| Ci sono analytics o telemetry? | No. |
| I dati vanno nel backup cloud? | No: `allowBackup=false` e regole di esclusione dedicate. |
| Perché la fotocamera frontale è specchiata? | Anteprima e analisi sono specchiate; il JPEG salvato resta non specchiato. |

---

## FAQ

**Che cos'è lo Spot Score?**
Una stima 0–100 della qualità dell'inquadratura: luce, composizione e stabilità.
Non è una valutazione estetica assoluta, ma un suggerimento per migliorare lo scatto.

**Perché lo zoom automatico non parte quando ho già zoombato a mano?**
Lo zoom automatico lavora da 1×: se zoombi tu (pinch o pulsanti), l'app si ferma
per 12 s e poi valuta la nuova inquadratura. Puoi anche spegnerlo in Impostazioni.

**Come fa l'app a capire dove zoomare?**
L'analisi euristica trova il soggetto per saliency (componenti connesse): se è
piccolo e resta fermo nella stessa posizione per 5 frame, la camera stringe la
crop region su di lui con un'animazione dolce e mette a fuoco sul soggetto.

**Cosa succede se il telefono non accetta la `SCALER_CROP_REGION`?**
L'app ricade sullo zoom centrale equivalente, senza interrompere la sessione.

---

## Stato di verifica

- Verificato: logica pura Kotlin (test JVM e simulazione numerica delle euristiche),
  struttura del progetto, risorse e configurazione Gradle.
- Non ancora verificato su dispositivo fisico: accettazione HAL di `SCALER_CROP_REGION`,
  allineamento anteprima/JPEG dopo il pan, mirror frontale, tap-to-focus compensato,
  export MediaStore e vibrazioni.

---

## Licenza

AGPL-3.0-only — vedi [LICENSE](LICENSE).
