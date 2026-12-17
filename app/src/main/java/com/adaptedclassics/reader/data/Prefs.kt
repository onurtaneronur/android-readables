package com.adaptedclassics.reader.data

import android.content.Context

/** Reading settings and progress, kept on the device. */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

    var viewMode: ViewMode
        get() = runCatching { ViewMode.valueOf(sp.getString("view", null)!!) }.getOrDefault(ViewMode.BOTH)
        set(value) = sp.edit().putString("view", value.name).apply()

    var fontScale: Float
        get() = sp.getFloat("fontScale", 1f)
        set(value) = sp.edit().putFloat("fontScale", value).apply()

    var speechRate: Float
        get() = sp.getFloat("speechRate", 1f)
        set(value) = sp.edit().putFloat("speechRate", value).apply()

    fun lastRead(bookUrl: String): String? = sp.getString("last:$bookUrl", null)

    fun setLastRead(bookUrl: String, chapterUrl: String) =
        sp.edit().putString("last:$bookUrl", chapterUrl).apply()

    /** Where the reader was in a chapter: the list item at the top of the screen and how far it was scrolled. */
    fun position(chapterUrl: String): Pair<Int, Int>? =
        sp.getString("pos:$chapterUrl", null)?.split(",")?.let { parts ->
            val item = parts.getOrNull(0)?.toIntOrNull() ?: return null
            item to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }

    fun setPosition(chapterUrl: String, item: Int, offset: Int) =
        sp.edit().putString("pos:$chapterUrl", "$item,$offset").apply()

    fun readChapters(): Set<String> = sp.getStringSet("read", emptySet()).orEmpty().toSet()

    fun markRead(chapterUrl: String) =
        sp.edit().putStringSet("read", readChapters() + chapterUrl).apply()

    fun missingChapters(): Set<String> = sp.getStringSet("missing", emptySet()).orEmpty().toSet()

    fun setMissing(chapterUrl: String, missing: Boolean) {
        val now = missingChapters()
        sp.edit().putStringSet("missing", if (missing) now + chapterUrl else now - chapterUrl).apply()
    }

    fun replaceMissing(forBook: Collection<String>, missing: Set<String>) {
        sp.edit().putStringSet("missing", (missingChapters() - forBook.toSet()) + missing).apply()
    }
}
