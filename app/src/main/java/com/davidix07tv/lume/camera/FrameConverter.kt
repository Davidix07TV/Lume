package com.davidix07tv.lume.camera

import androidx.camera.core.ImageProxy

/** Ponte fra ImageProxy di CameraX e il campionatore puro Kotlin. */
object FrameConverter {
    fun toArgb(image: ImageProxy, mirror: Boolean = false): IntArray {
        val planes = image.planes
        require(planes.size >= 3) { "Formato YUV non supportato: ${planes.size} piani" }
        val y = planes[0]
        val u = planes[1]
        val v = planes[2]
        // Non azzerare position(): nei buffer semi-planar U e V condividono lo stesso
        // ByteBuffer con offset diversi (pixelStride = 2).
        val yBuf = y.buffer.duplicate()
        val uBuf = u.buffer.duplicate()
        val vBuf = v.buffer.duplicate()
        return YuvSampler.sample(
            yPlane = yBuf,
            uPlane = uBuf,
            vPlane = vBuf,
            lumaRowStride = y.rowStride,
            chromaRowStride = u.rowStride,
            chromaPixelStride = u.pixelStride,
            width = image.width,
            height = image.height,
            rotationDegrees = image.imageInfo.rotationDegrees,
            mirror = mirror
        )
    }
}
