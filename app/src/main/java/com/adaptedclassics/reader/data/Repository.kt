package com.adaptedclassics.reader.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
class Repository(private val context: Context) {

    private val root = File(context.filesDir, "site")
    private val books = ConcurrentHashMap<String, BookDetail>()

    @Volatile private var library: Library? = null

    suspend fun library(refresh: Boolean = false): Library {
        if (!refresh) library?.let { return it }
        val url = SITE_URL + "index.html"
        return SiteParser.library(fetch(url, isPage = { "class=\"card" in it }), url).also { library = it }
    }

    suspend fun book(url: String, refresh: Boolean = false): BookDetail {
        if (!refresh) books[url]?.let { return it }
        return SiteParser.book(fetch(url, isPage = { "toc" in it }), url).also { books[url] = it }
    }

    suspend fun chapter(url: String): Chapter =
        SiteParser.chapter(fetch(url, isPage = { "parallel" in it }, chapter = true), url)

    fun isCached(url: String): Boolean = cacheFile(url).exists()

    /** Downloads every chapter that is not on the device yet. Returns the chapters that are missing on the site. */
    suspend fun downloadAll(
        book: BookDetail,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Set<String> {
        val missing = mutableSetOf<String>()
        book.chapters.forEachIndexed { i, ref ->
            try {
                fetch(ref.url, isPage = { "parallel" in it }, chapter = true)
            } catch (e: NotPublishedException) {
                missing += ref.url
            } catch (e: IOException) {
                // Network problem: keep going so one bad chapter does not stop the rest.
            }
            onProgress(i + 1, book.chapters.size)
        }
        return missing
    }

    /**
     * Returns the page from the site, or the copy on the device when the site cannot be reached.
     * Without a working connection the copy is used straight away, without waiting for a timeout.
     * [isPage] checks that the answer really is the site's page (and not, say, a Wi-Fi login page)
     * before it replaces the copy. Only a chapter is treated as unpublished when the site says 404.
     */
    private suspend fun fetch(url: String, isPage: (String) -> Boolean, chapter: Boolean = false): String =
        withContext(Dispatchers.IO) {
            val file = cacheFile(url)
            val saved = { if (file.exists()) file.readText() else null }
            // No working connection: use the copy at once instead of waiting for a timeout.
            // (With no copy, still try: some networks are wrongly reported as not working.)
            if (!online()) saved()?.let { return@withContext it }
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", "AdaptedClassicsAndroid/1.0")
                }
                try {
                    val code = conn.responseCode
                    if (code == HttpURLConnection.HTTP_NOT_FOUND && chapter) {
                        file.delete()
                        throw NotPublishedException(url)
                    }
                    if (code !in 200..299) throw IOException("HTTP $code for $url")
                    val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    if (!isPage(text)) throw IOException("Unexpected page for $url")
                    file.parentFile?.mkdirs()
                    val tmp = File(file.path + ".tmp")
                    tmp.writeText(text)
                    tmp.renameTo(file)
                    text
                } finally {
                    conn.disconnect()
                }
            } catch (e: NotPublishedException) {
                throw e
            } catch (e: Exception) {
                saved() ?: throw (e as? IOException ?: IOException(e))
            }
        }

    /** True when the phone has a connection that can reach the internet. */
    private fun online(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    private fun cacheFile(url: String): File {
        val path = URI(url).path.orEmpty().trimStart('/').ifEmpty { "index.html" }
        return File(root, path)
    }

    companion object {
        const val SITE_URL = "https://adapted-classics.webloyt.cloud/"
    }
}
