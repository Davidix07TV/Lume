package com.davidix07tv.lume.data

import android.content.Context
import com.davidix07tv.lume.core.PhotoMeta
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Archivio locale: filesDir/photos/<id>/{original,enhanced,thumb}.jpg + meta.json. */
class PhotoStore(private val context: Context) {
    private val root: File get() = File(context.filesDir, "photos")

    fun save(
        original: ByteArray,
        enhanced: ByteArray,
        thumb: ByteArray,
        meta: PhotoMeta
    ): PhotoMeta {
        val dir = File(root, meta.id)
        dir.mkdirs()
        File(dir, "original.jpg").writeBytes(original)
        File(dir, "enhanced.jpg").writeBytes(enhanced)
        File(dir, "thumb.jpg").writeBytes(thumb)
        File(dir, "meta.json").writeText(serialize(meta))
        return meta
    }

    fun list(): List<PhotoMeta> = (root.listFiles() ?: emptyArray())
        .filter { it.isDirectory }
        .mapNotNull { readMeta(it) }
        .sortedByDescending { it.createdAtMs }

    fun get(id: String): PhotoMeta? = readMeta(File(root, id))

    fun loadJpeg(id: String, kind: String): ByteArray? {
        val file = File(File(root, id), "$kind.jpg")
        return if (file.exists()) file.readBytes() else null
    }

    fun fileFor(id: String, kind: String): File? {
        val file = File(File(root, id), "$kind.jpg")
        return if (file.exists()) file else null
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    fun newId(): String = UUID.randomUUID().toString().take(12)

    private fun readMeta(dir: File): PhotoMeta? {
        val file = File(dir, "meta.json")
        if (!file.exists()) return null
        return try {
            val j = JSONObject(file.readText())
            PhotoMeta(
                id = j.optString("id", dir.name),
                createdAtMs = j.optLong("createdAtMs", 0L),
                presetId = j.optString("presetId", "auto"),
                score = j.optInt("score", 0),
                hint = j.optString("hint", ""),
                lens = j.optString("lens", "back"),
                zoom = j.optDouble("zoom", 1.0).toFloat(),
                analyzerVersion = j.optString("analyzerVersion", "")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun serialize(m: PhotoMeta): String = JSONObject().apply {
        put("id", m.id)
        put("createdAtMs", m.createdAtMs)
        put("presetId", m.presetId)
        put("score", m.score)
        put("hint", m.hint)
        put("lens", m.lens)
        put("zoom", m.zoom.toDouble())
        put("analyzerVersion", m.analyzerVersion)
    }.toString()
}
