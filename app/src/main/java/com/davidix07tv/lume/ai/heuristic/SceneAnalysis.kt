package com.davidix07tv.lume.ai.heuristic

import com.davidix07tv.lume.core.FrameSpec
import com.davidix07tv.lume.core.MathUtil
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.core.SceneAnalysis
import com.davidix07tv.lume.core.SubjectKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Analisi euristica on-device, pura Kotlin.
 *
 * Pipeline: saliency (dettaglio Sobel + unicità colore + saturazione + prior pelle/centro
 * + isolamento center-surround) → componenti connesse → rimozione bande orizzontali larghe
 * → box soggetto → controluce, direzione luce, Hough orizzonte, stabilità, composizione,
 * suggerimento di ritaglio e Spot Score con tetti di sicurezza.
 */
object SceneAnalysisCore {
    const val VERSION = "1.1.0"

    private const val GRID_COLS = 12
    private const val GRID_ROWS = 15
    private const val MOTION_STEADY = 0.042f
    private const val MOTION_RANGE = 0.07f
    private const val HORIZON_LIMIT_DEG = 3.2f

    fun analyze(
        argb: IntArray,
        width: Int,
        height: Int,
        previous: SceneAnalysis? = null
    ): SceneAnalysis {
        require(width > 0 && height > 0 && argb.size >= width * height)
        val n = width * height
        val luma = FloatArray(n)
        val sat = FloatArray(n)
        val skin = FloatArray(n)
        val red = FloatArray(n)
        val green = FloatArray(n)
        val blue = FloatArray(n)

        var sumLuma = 0f
        var sumSat = 0f
        var clippedHigh = 0
        var clippedLow = 0
        for (i in 0 until n) {
            val p = argb[i]
            val r = ((p ushr 16) and 0xFF) / 255f
            val g = ((p ushr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            red[i] = r
            green[i] = g
            blue[i] = b
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = y
            sumLuma += y
            val s = MathUtil.saturation(p)
            sat[i] = s
            sumSat += s
            if (y > 0.96f) clippedHigh++
            if (y < 0.04f) clippedLow++
            skin[i] = skinPrior(r, g, b)
        }
        val meanLuma = sumLuma / n
        val meanSat = sumSat / n
        val clippedHighlights = clippedHigh.toFloat() / n
        val clippedShadows = clippedLow.toFloat() / n
        val contrast = percentile(luma, 0.95f) - percentile(luma, 0.05f)

        // Gradiente Sobel per dettaglio locale e orientamento dei bordi.
        val gx = FloatArray(n)
        val gy = FloatArray(n)
        val edge = FloatArray(n)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                val tl = luma[i - width - 1]; val tc = luma[i - width]; val tr = luma[i - width + 1]
                val ml = luma[i - 1]; val mr = luma[i + 1]
                val bl = luma[i + width - 1]; val bc = luma[i + width]; val br = luma[i + width + 1]
                val dx = -tl + tr - 2f * ml + 2f * mr - bl + br
                val dy = -tl - 2f * tc - tr + bl + 2f * bc + br
                gx[i] = dx * 0.25f
                gy[i] = dy * 0.25f
                edge[i] = min(1f, sqrt(dx * dx + dy * dy) * 0.35f)
            }
        }

        // Mappa di saliency.
        val integral = FloatArray((width + 1) * (height + 1))
        for (y in 0 until height) {
            var rowSum = 0f
            for (x in 0 until width) {
                val i = y * width + x
                rowSum += edge[i]
                integral[(y + 1) * (width + 1) + x + 1] =
                    integral[y * (width + 1) + x + 1] + rowSum
            }
        }
        val saliency = FloatArray(n)
        var meanDetail = 0f
        var maxSaliency = 0f
        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                val detail = boxMean(integral, width, height, x - 2, y - 2, x + 2, y + 2)
                val surround = boxMean(integral, width, height, x - 8, y - 8, x + 8, y + 8)
                val isolation = MathUtil.clamp01((detail - surround * 0.65f) * 1.6f)

                val colorDist = min(1f, (abs(red[i] - 0.45f) + abs(green[i] - 0.45f) + abs(blue[i] - 0.45f)) / 1.2f)
                val cx = (x + 0.5f) / width - 0.5f
                val cy = (y + 0.5f) / height - 0.5f
                val centerPrior = kotlin.math.exp(-(cx * cx + cy * cy) / 0.16f)

                val s = MathUtil.clamp01(
                    0.40f * detail +
                        0.20f * colorDist +
                        0.12f * sat[i] +
                        0.14f * skin[i] +
                        0.14f * centerPrior
                ) * (0.82f + 0.36f * isolation)
                saliency[i] = s
                meanDetail += detail
                if (s > maxSaliency) maxSaliency = s
            }
        }
        meanDetail /= n

        // Lisciatura 3×3 della saliency per unire texture a strisce in un unico soggetto.
        val saliencySmooth = FloatArray(n)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var acc = 0f
                var cnt = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= height) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx < 0 || nx >= width) continue
                        acc += saliency[ny * width + nx]
                        cnt++
                    }
                }
                saliencySmooth[y * width + x] = acc / cnt
            }
        }
        // Soglia adattiva e rimozione di bande orizzontali larghe (cielo / pavimento).
        val threshold = max(0.25f, min(0.48f, 0.36f * maxSaliency + 0.11f))
        val mask = BooleanArray(n) { saliencySmooth[it] >= threshold }
        val rowDensity = FloatArray(height)
        for (y in 0 until height) {
            var c = 0
            for (x in 0 until width) if (mask[y * width + x]) c++
            rowDensity[y] = c.toFloat() / width
        }
        val band = IntArray(height)
        for (y in 0 until height) {
            band[y] = if (rowDensity[y] > 0.55f) 1 else 0
        }
        val bandWidth = (height * 0.12f).toInt().coerceAtLeast(2)
        var run = 0
        for (y in 0..height) {
            if (y < height && band[y] == 1) run++
            else {
                if (run >= bandWidth) {
                    for (k in y - run until y) {
                        for (x in 0 until width) mask[k * width + x] = false
                    }
                }
                run = 0
            }
        }

        val subjectBox = detectSubject(
            mask, saliency, skin, red, green, blue, width, height,
            meanLuma, meanSat
        )
        val subject = subjectBox?.rect
        val subjectCoverage = subject?.area ?: 0f
        val subjectKind = subjectBox?.kind ?: SubjectKind.NONE

        val light = lightMetrics(
            luma, red, green, blue, subject, width, height, meanLuma,
            clippedHighlights, clippedShadows, contrast
        )
        val horizon = horizonTilt(luma, width, height)

        // Stabilità: griglia a blocchi compensata per variazioni globali di esposizione.
        val grid = lumaGrid(luma, width, height)
        val motion = previous?.let { prev ->
            if (prev.grid.size == grid.size) {
                var delta = 0f
                for (i in grid.indices) delta += grid[i] - prev.grid[i]
                delta /= grid.size
                var acc = 0f
                for (i in grid.indices) acc += abs((grid[i] - delta) - prev.grid[i])
                acc / grid.size
            } else 0f
        } ?: 0f
        val stability = MathUtil.clamp01(1f - motion / MOTION_RANGE)

        // Composizione.
        val edgeClutter = borderClutter(edge, subject, width, height)
        val headroom = if (subject != null && subjectKind == SubjectKind.PERSON) {
            MathUtil.clamp01(subject.y)
        } else 0.5f
        val subjectClipped = if (subject != null) {
            subjectClipFraction(luma, subject, width, height, 0.94f)
        } else 0f
        val composition = compositionScore(
            subject, subjectKind, subjectCoverage, headroom, edgeClutter,
            subjectClipped, clippedHighlights
        )

        val lighting = light.quality
        val rawScore = (0.34f * lighting + 0.40f * composition + 0.26f * stability) * 100f

        val overexposed = meanLuma > 0.62f && clippedHighlights > 0.10f
        val lowLight = meanLuma < 0.24f ||
            (meanLuma < 0.30f && light.quality < 0.62f) ||
            (clippedShadows > 0.45f && meanLuma < 0.34f)

        val suggestedCrop = when {
            overexposed || lowLight || light.backlight > 0.62f || motion >= MOTION_STEADY -> null
            else -> proposeCrop(subject, subjectKind, subjectCoverage)
        }

        var note: String? = null
        if (overexposed) note = "Alte luci"
        else if (lowLight) note = "Luce scarsa"
        else if (light.backlight > 0.58f) note = "Controluce"

        var score = rawScore
        if (light.backlight > 0.55f) score = min(score, 72f)
        if (meanLuma < 0.18f) score = min(score, 66f)
        if (subjectClipped > 0.25f) score = min(score, 80f)
        if (abs(horizon.tiltDeg) > HORIZON_LIMIT_DEG && horizon.confidence > 0.45f) {
            score = min(score, 84f)
        }
        if (motion >= MOTION_STEADY) score = min(score, 78f)
        if (suggestedCrop != null) score = min(score, 82f)

        return SceneAnalysis(
            version = VERSION,
            meanLuma = meanLuma,
            clippedHighlights = clippedHighlights,
            clippedShadows = clippedShadows,
            contrast = contrast,
            colorfulness = meanSat,
            lightQuality = lighting,
            backlight = light.backlight,
            lightDirection = light.direction,
            horizonTiltDeg = horizon.tiltDeg,
            horizonConfidence = horizon.confidence,
            subject = subject,
            subjectKind = subjectKind,
            subjectCoverage = subjectCoverage,
            subjectClipped = subjectClipped,
            edgeClutter = edgeClutter,
            headroom = headroom,
            composition = composition,
            lighting = lighting,
            stability = stability,
            motion = motion,
            spotScore = MathUtil.clamp((score + 0.5f).toInt(), 0, 100),
            suggestedCrop = suggestedCrop,
            note = note,
            grid = grid
        )
    }

    private data class SubjectBox(val rect: NormRect, val kind: SubjectKind, val skinRatio: Float)

    private fun skinPrior(r: Float, g: Float, b: Float): Float {
        if (r <= g || r <= b || r < 0.22f) return 0f
        val rg = (r - g) / r
        val rb = (r - b) / r
        if (rg < 0.04f || rg > 0.42f || rb < 0.06f || rb > 0.55f) return 0f
        return MathUtil.clamp01(1f - abs(rg - 0.18f) * 3f) * MathUtil.clamp01(1f - abs(rb - 0.24f) * 2.5f)
    }

    private fun boxMean(
        integral: FloatArray, width: Int, height: Int,
        x0: Int, y0: Int, x1: Int, y1: Int
    ): Float {
        val l = MathUtil.clamp(x0, 0, width)
        val t = MathUtil.clamp(y0, 0, height)
        val r = MathUtil.clamp(x1 + 1, 0, width)
        val b = MathUtil.clamp(y1 + 1, 0, height)
        if (r <= l || b <= t) return 0f
        val stride = width + 1
        val sum = integral[b * stride + r] - integral[t * stride + r] -
            integral[b * stride + l] + integral[t * stride + l]
        return sum / ((r - l) * (b - t))
    }

    private fun detectSubject(
        mask: BooleanArray, saliency: FloatArray, skin: FloatArray,
        red: FloatArray, green: FloatArray, blue: FloatArray,
        width: Int, height: Int, meanLuma: Float, meanSat: Float
    ): SubjectBox? {
        val n = width * height
        val visited = BooleanArray(n)
        val queue = IntArray(n)
        val minArea = max(12, (n * 0.008f).toInt())
        var best: SubjectBox? = null
        var bestWeight = 0f

        for (start in 0 until n) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var minX = width; var maxX = 0; var minY = height; var maxY = 0
            var area = 0
            var sumS = 0f
            var sumSkin = 0f

            while (head < tail) {
                val p = queue[head++]
                val x = p % width
                val y = p / width
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                area++
                sumS += saliency[p]
                sumSkin += skin[p]
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= height) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx < 0 || nx >= width || (dx == 0 && dy == 0)) continue
                        val q = ny * width + nx
                        if (mask[q] && !visited[q]) {
                            visited[q] = true
                            queue[tail++] = q
                        }
                    }
                }
            }
            if (area < minArea) continue
            val bw = (maxX - minX + 1).toFloat() / width
            val bh = (maxY - minY + 1).toFloat() / height
            // Esclude strisce orizzontali/verticali lunghe e piatte.
            if (bw > 0.88f && bh < 0.09f) continue
            if (bh > 0.88f && bw < 0.06f) continue
            val aspect = bw * FrameSpec.VIEW_ASPECT / bh // aspect reale in pixel
            if (aspect > 4.5f && bh < 0.12f) continue

            val cx = (minX + maxX + 1f) / (2f * width)
            val cy = (minY + maxY + 1f) / (2f * height)
            val centerBonus = 1f - 0.35f * MathUtil.dist(cx, cy, 0.5f, 0.5f)
            val avgS = sumS / area
            val skinRatio = sumSkin / area
            // Un premio per i volti/soggetti con colore pelle o saturazione distinguibile.
            val colorBonus = 1f + 0.25f * skinRatio + 0.12f * min(1f, abs(meanLuma - 0.5f))
            val weight = (sumS / n) * 4f + avgS * 0.35f + MathUtil.clamp01(area.toFloat() / n * 8f) * 0.2f
            val weighted = weight * centerBonus * colorBonus
            if (weighted <= bestWeight) continue
            bestWeight = weighted

            val pad = 0.015f
            val rect = NormRect(
                MathUtil.clamp01(minX.toFloat() / width - pad),
                MathUtil.clamp01(minY.toFloat() / height - pad),
                MathUtil.clamp01(bw + 2f * pad),
                MathUtil.clamp01(bh + 2f * pad)
            ).clamp01()
            val kind = if (skinRatio > 0.16f || (skinRatio > 0.08f && aspect in 0.28f..0.75f)) {
                SubjectKind.PERSON
            } else SubjectKind.OBJECT
            best = SubjectBox(rect, kind, skinRatio)
        }
        // Nessun componente significativo: niente soggetto, la guida chiederà di inquadrarne uno.
        if (best == null && meanSat > 0.05f) return null
        return best
    }

    /** Percentile [q] (0..1) di un array: ordinamento completo, frame piccoli (144x180). */
    private fun percentile(values: FloatArray, q: Float): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.copyOf()
        sorted.sort()
        val idx = MathUtil.clamp((q * (sorted.size - 1)).toInt(), 0, sorted.size - 1)
        return sorted[idx]
    }

    private data class LightMetrics(val quality: Float, val backlight: Float, val direction: Float)

    private fun lightMetrics(
        luma: FloatArray, red: FloatArray, green: FloatArray, blue: FloatArray,
        subject: NormRect?, width: Int, height: Int,
        meanLuma: Float, clippedHigh: Float, clippedLow: Float, contrast: Float
    ): LightMetrics {
        val region = subject ?: NormRect(0.30f, 0.25f, 0.40f, 0.50f)
        var sSum = 0f; var sCnt = 0
        var rSum = 0f; var rCnt = 0
        for (y in 0 until height) {
            val ny = (y + 0.5f) / height
            for (x in 0 until width) {
                val nx = (x + 0.5f) / width
                val i = y * width + x
                val inside = nx in region.x..region.right && ny in region.y..region.bottom
                val inRing = nx in (region.x - 0.12f)..(region.right + 0.12f) &&
                    ny in (region.y - 0.12f)..(region.bottom + 0.12f)
                if (inside) { sSum += luma[i]; sCnt++ }
                else if (inRing) { rSum += luma[i]; rCnt++ }
            }
        }
        val subjectLuma = if (sCnt > 0) sSum / sCnt else meanLuma
        val ringLuma = if (rCnt > 0) rSum / rCnt else meanLuma
        val backlight = MathUtil.clamp01((ringLuma - subjectLuma) / 0.28f)

        // Direzione della luce: quadrante più luminoso.
        val l = meanOf(luma, width, height, 0f, 0f, 0.5f, 1f)
        val r = meanOf(luma, width, height, 0.5f, 0f, 1f, 1f)
        val t = meanOf(luma, width, height, 0f, 0f, 1f, 0.5f)
        val b = meanOf(luma, width, height, 0f, 0.5f, 1f, 1f)
        val dx = r - l
        val dy = b - t
        val direction = (Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble()))).toFloat()

        val exposureArg = (meanLuma - 0.52f) / 0.30f
        val exposure = kotlin.math.exp(-(exposureArg * exposureArg).toDouble()).toFloat()
        val clipPenalty = MathUtil.clamp01(clippedHigh * 3.2f + clippedLow * 1.6f)
        val contrastQuality = MathUtil.smoothstep(0.08f, 0.38f, contrast)
        val quality = MathUtil.clamp01(
            0.45f * exposure + 0.30f * contrastQuality + 0.25f * (1f - clipPenalty) -
                0.18f * backlight
        )
        return LightMetrics(quality, backlight, direction)
    }

    private fun meanOf(
        values: FloatArray, width: Int, height: Int,
        x0: Float, y0: Float, x1: Float, y1: Float
    ): Float {
        var sum = 0f
        var cnt = 0
        for (y in (y0 * height).toInt() until (y1 * height).toInt()) {
            for (x in (x0 * width).toInt() until (x1 * width).toInt()) {
                sum += values[y * width + x]
                cnt++
            }
        }
        return if (cnt > 0) sum / cnt else 0f
    }

    private data class Horizon(val tiltDeg: Float, val confidence: Float)

    /**
     * Hough 2D (angolo, intercetta) su bordi quasi orizzontali (±15°).
     * La seconda dimensione allinea i bordi di una linea inclinata anche quando
     * la rasterizzazione produce gradoni orizzontali; angolo negativo = lato destro più basso.
     */
    private fun horizonTilt(luma: FloatArray, width: Int, height: Int): Horizon {
        val n = width * height
        val smooth = FloatArray(n)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var acc = 0f
                var cnt = 0
                for (dy in -2..2) {
                    val ny = y + dy
                    if (ny < 0 || ny >= height) continue
                    for (dx in -2..2) {
                        val nx = x + dx
                        if (nx < 0 || nx >= width) continue
                        acc += luma[ny * width + nx]
                        cnt++
                    }
                }
                smooth[y * width + x] = acc / cnt
            }
        }
        val angles = IntRange(-15, 15).toList()
        val slopes = FloatArray(angles.size) { Math.tan(Math.toRadians(angles[it].toDouble())).toFloat() }
        val binSize = 6f
        val bOffset = (height + width * Math.tan(Math.toRadians(15.0)) + 10f).toInt()
        val binCount = (2 * bOffset / binSize).toInt() + 2
        val accumulator = Array(angles.size) { FloatArray(binCount) }
        var total = 0f

        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                val i = y * width + x
                val tl = smooth[i - width - 1]; val tc = smooth[i - width]; val tr = smooth[i - width + 1]
                val ml = smooth[i - 1]; val mr = smooth[i + 1]
                val bl = smooth[i + width - 1]; val bc = smooth[i + width]; val br = smooth[i + width + 1]
                val gx = (-tl + tr - 2f * ml + 2f * mr - bl + br) * 0.25f
                val gy = (-tl - 2f * tc - tr + bl + 2f * bc + br) * 0.25f
                val mag = min(1f, Math.hypot(gx.toDouble(), gy.toDouble()).toFloat() * 0.70f)
                if (mag < 0.06f || abs(gy) < abs(gx) * 1.25f) continue
                for (ai in slopes.indices) {
                    val b = y - slopes[ai] * x
                    val bi = MathUtil.clamp(((b + bOffset) / binSize).toInt(), 0, binCount - 1)
                    accumulator[ai][bi] += mag
                }
                total += mag
            }
        }
        if (total < 10f) return Horizon(0f, 0f)
        var bestA = 0
        var bestB = 0
        var bestV = 0f
        for (ai in accumulator.indices) {
            for (bi in 0 until binCount) {
                val v = accumulator[ai][bi]
                if (v > bestV) { bestV = v; bestA = ai; bestB = bi }
            }
        }
        var wSum = 0f
        var aSum = 0f
        for (da in -1..1) {
            val a2 = bestA + da
            if (a2 in accumulator.indices) {
                val w = accumulator[a2][bestB]
                wSum += w
                aSum += w * angles[a2]
            }
        }
        if (wSum <= 0f) return Horizon(0f, 0f)
        val tilt = aSum / wSum
        val confidence = MathUtil.clamp01((bestV / total) * 2.5f) * MathUtil.smoothstep(10f, 40f, total)
        return Horizon(tilt, confidence)
    }

    private fun lumaGrid(luma: FloatArray, width: Int, height: Int): FloatArray {
        val out = FloatArray(GRID_COLS * GRID_ROWS)
        for (gy in 0 until GRID_ROWS) {
            val y0 = gy * height / GRID_ROWS
            val y1 = (gy + 1) * height / GRID_ROWS
            for (gx in 0 until GRID_COLS) {
                val x0 = gx * width / GRID_COLS
                val x1 = (gx + 1) * width / GRID_COLS
                var sum = 0f; var cnt = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) { sum += luma[y * width + x]; cnt++ }
                }
                out[gy * GRID_COLS + gx] = if (cnt > 0) sum / cnt else 0f
            }
        }
        return out
    }

    private fun borderClutter(
        edge: FloatArray, subject: NormRect?, width: Int, height: Int
    ): Float {
        var sum = 0f
        var cnt = 0
        val band = 0.11f
        for (y in 0 until height) {
            val ny = (y + 0.5f) / height
            for (x in 0 until width) {
                val nx = (x + 0.5f) / width
                val border = nx < band || nx > 1f - band || ny < band || ny > 1f - band
                if (!border) continue
                if (subject != null && subject.contains(nx, ny)) continue
                sum += edge[y * width + x]
                cnt++
            }
        }
        return if (cnt > 0) MathUtil.clamp01(sum / cnt * 2.4f) else 0f
    }

    private fun subjectClipFraction(
        luma: FloatArray, rect: NormRect, width: Int, height: Int, threshold: Float
    ): Float {
        var clipped = 0
        var cnt = 0
        for (y in (rect.y * height).toInt() until (rect.bottom * height).toInt()) {
            for (x in (rect.x * width).toInt() until (rect.right * width).toInt()) {
                if (luma[y * width + x] > threshold) clipped++
                cnt++
            }
        }
        return if (cnt > 0) clipped.toFloat() / cnt else 0f
    }

    private fun compositionScore(
        subject: NormRect?,
        kind: SubjectKind,
        coverage: Float,
        headroom: Float,
        clutter: Float,
        subjectClipped: Float,
        clippedHigh: Float
    ): Float {
        if (subject == null || kind == SubjectKind.NONE) {
            return MathUtil.clamp01(0.28f - 0.18f * clutter)
        }
        // Terzi o centro: distanza minima dalle linee di terzo e dal centro.
        val dx = minOf(
            abs(subject.cx - 1f / 3f), abs(subject.cx - 2f / 3f),
            abs(subject.cx - 0.5f)
        )
        val dy = minOf(
            abs(subject.cy - 1f / 3f), abs(subject.cy - 2f / 3f),
            abs(subject.cy - 0.5f)
        )
        val placement = MathUtil.clamp01(1f - max(dx, dy) / 0.20f) * 0.7f +
            MathUtil.clamp01(1f - MathUtil.dist(subject.cx, subject.cy, 0.5f, 0.5f) / 0.45f) * 0.3f

        // Dimensione ideale del soggetto: ~14%–32% del frame.
        val size = when {
            coverage < 0.03f -> 0.25f + coverage / 0.03f * 0.35f
            coverage < 0.12f -> 0.60f + (coverage - 0.03f) / 0.09f * 0.35f
            coverage <= 0.36f -> 0.95f - abs(coverage - 0.22f) * 0.8f
            else -> MathUtil.clamp01(0.95f - (coverage - 0.36f) * 1.4f)
        }

        val head = if (kind == SubjectKind.PERSON) {
            MathUtil.clamp01(1f - abs(headroom - 0.18f) / 0.30f)
        } else 1f

        val touchesEdge = if (
            subject.x < 0.01f || subject.y < 0.01f ||
            subject.right > 0.99f || subject.bottom > 0.99f
        ) 0.18f else 0f

        val clipPenalty = subjectClipped * 0.55f + clippedHigh * 0.30f
        val clutterPenalty = clutter * 0.30f
        return MathUtil.clamp01(
            0.40f * placement + 0.32f * size + 0.14f * head + 0.14f * (1f - clutter) -
                touchesEdge - clipPenalty - clutterPenalty
        )
    }

    /** Ritaglio 4:5 più stretto per soggetto piccolo o soggetto alto con cielo. */
    private fun proposeCrop(
        subject: NormRect?, kind: SubjectKind, coverage: Float
    ): NormRect? {
        if (subject == null) return null
        val pixelAspect = subject.w * FrameSpec.VIEW_ASPECT / subject.h
        val tallCrown = kind == SubjectKind.OBJECT && pixelAspect < 0.7f &&
            subject.h > 0.48f && subject.y < 0.22f
        val smallSubject = coverage < 0.19f
        if (!smallSubject && !tallCrown) return null

        val targetCoverage = if (tallCrown) 0.44f else 0.32f
        val factor = sqrt((coverage / targetCoverage).toDouble()).toFloat()
        val f = MathUtil.clamp(factor, 0.34f, 0.88f)
        if (f > 0.86f) return null
        val cx = if (tallCrown) subject.cx else subject.cx
        val cy = if (tallCrown) MathUtil.clamp01(subject.cy + subject.h * 0.16f) else subject.cy
        val crop = NormRect(cx - f / 2f, cy - f / 2f, f, f).clamp01()
        if (crop.w < f * 0.98f || crop.h < f * 0.98f) return null
        return crop
    }
}
