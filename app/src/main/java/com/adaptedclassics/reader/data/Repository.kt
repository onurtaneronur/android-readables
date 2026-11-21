package com.adaptedclassics.reader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** The chapter exists in the table of contents but has not been published on the site yet. */
class NotPublishedException(url: String) : IOException("Not published yet: $url")

/**
 * Loads pages from the site, network first, and keeps a copy of every page on the device
 * so that anything read once (or downloaded) can be read again offline.
 */
class Repository(context: Context) {

    private val root = File(context.filesDir, "site")
    private val books = ConcurrentHashMap<String, BookDetail>()

    @Volatile private var library: Library? = null

    suspend fun library(refresh: Boolean = false): Library {
        if (!refresh) library?.let { return it }
        val url = SITE_URL + "index.html"
        return SiteParser.library(fetch(url), url).also { library = it }
    }

    suspend fun book(url: String, refresh: Boolean = false): BookDetail {
        if (!refresh) books[url]?.let { return it }
        return SiteParser.book(fetch(url), url).also { books[url] = it }
    }

    suspend fun chapter(url: String): Chapter = SiteParser.chapter(fetch(url), url)

    fun isCached(url: String): Boolean = cacheFile(url).exists()

    /** Downloads every chapter that is not on the device yet. Returns the chapters that are missing on the site. */
    suspend fun downloadAll(
        book: BookDetail,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Set<String> {
        val missing = mutableSetOf<String>()
        book.chapters.forEachIndexed { i, ref ->
            try {
                fetch(ref.url)
            } catch (e: NotPublishedException) {
                missing += ref.url
            } catch (e: IOException) {
                // Network problem: keep going so one bad chapter does not stop the rest.
            }
            onProgress(i + 1, book.chapters.size)
        }
        return missing
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val file = cacheFile(url)
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "AdaptedClassicsAndroid/1.0")
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    file.delete()
                    throw NotPublishedException(url)
                }
                if (code !in 200..299) throw IOException("HTTP $code for $url")
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                file.parentFile?.mkdirs()
                file.writeText(text)
                text
            } finally {
                conn.disconnect()
            }
        } catch (e: NotPublishedException) {
            throw e
        } catch (e: IOException) {
            if (file.exists()) file.readText() else throw e
        }
    }

    private fun cacheFile(url: String): File {
        val path = URI(url).path.orEmpty().trimStart('/').ifEmpty { "index.html" }
        return File(root, path)
    }

    companion object {
        const val SITE_URL = "https://adapted-classics.webloyt.cloud/"
    }
}
