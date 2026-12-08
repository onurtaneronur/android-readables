package com.adaptedclassics.reader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * A chapter read by the recorded voice, with where each paragraph starts and ends (seconds),
 * and a fingerprint of the text it was recorded from.
 */
class Recording(
    val file: File,
    val paragraphs: List<ClosedFloatingPointRange<Double>?>,
    val textHash: String?,
) {
    /** True when the recording was made from exactly these paragraphs. */
    fun matches(texts: List<String>): Boolean =
        paragraphs.size == texts.size && (textHash == null || textHash == TextHash.of(texts))
}

/**
 * Finds and downloads chapter recordings made by the "Make chapter audio" workflow.
 * For chapter `<book>/chapter-001.html` they live at `<AUDIO_BASE_URL>/audio-<book>/chapter-001-<part>.mp3`
 * next to a `.json` timing file. Everything downloaded is kept on the device for offline listening.
 */
class Recordings(context: Context) {

    private val root = File(context.filesDir, "audio")

    /** Returns the recording for this chapter, or null when there is none (the phone voice is used instead). */
    suspend fun find(chapterUrl: String, part: String): Recording? = withContext(Dispatchers.IO) {
        val segments = URI(chapterUrl).path.orEmpty().trim('/').split('/')
        if (segments.size < 2) return@withContext null
        val book = segments[segments.size - 2]
        val name = segments.last().removeSuffix(".html") + "-" + part
        val base = "$AUDIO_BASE_URL/audio-$book/$name"
        val jsonFile = File(root, "$book/$name.json")
        val mp3File = File(root, "$book/$name.mp3")

        val cachedJson = jsonFile.takeIf { it.exists() }?.readText()
        val json = try {
            download(base + ".json")?.decodeToString() ?: run {
                // No recording on the server (any more).
                jsonFile.delete()
                mp3File.delete()
                return@withContext null
            }
        } catch (e: IOException) {
            cachedJson ?: return@withContext null
        }

        try {
            if (json != cachedJson || !mp3File.exists()) {
                val bytes = download(base + ".mp3") ?: return@withContext null
                mp3File.parentFile?.mkdirs()
                val tmp = File(mp3File.path + ".part")
                tmp.writeBytes(bytes)
                tmp.renameTo(mp3File)
                jsonFile.writeText(json)
            }
        } catch (e: IOException) {
            if (!mp3File.exists() || cachedJson == null) return@withContext null
        }

        runCatching {
            Recording(mp3File, parseTimings(json), JSONObject(json).optString("text_hash").ifEmpty { null })
        }.getOrNull()
    }

    private fun parseTimings(json: String): List<ClosedFloatingPointRange<Double>?> {
        val list = JSONObject(json).getJSONArray("paragraphs")
        return (0 until list.length()).map { i ->
            list.optJSONObject(i)?.let { it.getDouble("start")..it.getDouble("end") }
        }
    }

    /** The body, or null on 404. Throws IOException when the network fails. */
    private fun download(url: String): ByteArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AdaptedClassicsAndroid/1.0")
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val AUDIO_BASE_URL = "https://github.com/onurtaneronur/android-readables/releases/download"
    }
}
