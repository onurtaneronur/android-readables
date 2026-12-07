package com.adaptedclassics.reader.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Reads a chapter aloud, paragraph by paragraph, with the phone's text-to-speech engine.
 * State is exposed as Compose state so the reader can highlight and follow the paragraph being read.
 */
class Narrator(context: Context, initialRate: Float) {

    var ready by mutableStateOf(false)
        private set
    var speaking by mutableStateOf(false)
        private set
    /** Paragraph being read, or -1. Stays on the last one after a pause so playback can resume there. */
    var current by mutableIntStateOf(-1)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var rate by mutableStateOf(initialRate)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var paragraphs: List<String> = emptyList()
    private var locale: Locale = Locale.getDefault()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        main.post {
            ready = status == TextToSpeech.SUCCESS
            if (ready) applyLocale() else problem = "Text-to-speech isn't available on this phone."
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                main.post { current = id.substringBefore(':').toInt() }
            }

            override fun onDone(id: String) {
                if (id.endsWith(":end")) main.post { speaking = false; current = -1 }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String) {
                main.post { speaking = false }
            }

            override fun onError(id: String, errorCode: Int) {
                main.post { speaking = false }
            }
        })
    }

    /** Sets the text to read. Stops anything playing. */
    fun load(paragraphs: List<String>, languageTag: String) {
        stop()
        this.paragraphs = paragraphs
        current = -1
        locale = languageTag.takeIf { it.isNotBlank() }?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        if (ready) applyLocale()
    }

    fun play(from: Int = current.coerceAtLeast(0)) {
        if (!ready || paragraphs.isEmpty()) return
        val start = from.coerceIn(0, paragraphs.lastIndex)
        tts.stop()
        tts.setSpeechRate(rate)
        val queue = (start..paragraphs.lastIndex).filter { paragraphs[it].isNotBlank() }
        if (queue.isEmpty()) return
        val limit = (TextToSpeech.getMaxSpeechInputLength() - 100).coerceAtLeast(500)
        queue.forEachIndexed { qi, i ->
            val chunks = chunk(paragraphs[i], limit)
            chunks.forEachIndexed { ci, text ->
                val last = qi == queue.lastIndex && ci == chunks.lastIndex
                tts.speak(text, TextToSpeech.QUEUE_ADD, null, "$i:$ci" + if (last) ":end" else "")
            }
        }
        current = queue.first()
        speaking = true
    }

    fun pause() {
        tts.stop()
        speaking = false
    }

    fun stop() {
        pause()
        current = -1
    }

    fun skip(delta: Int) {
        if (paragraphs.isEmpty()) return
        var i = current.coerceAtLeast(0) + delta
        while (i in paragraphs.indices && paragraphs[i].isBlank()) i += delta
        if (i !in paragraphs.indices) return
        if (speaking) play(i) else current = i
    }

    fun changeRate(value: Float) {
        rate = value
        if (speaking) play(current)
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    private fun applyLocale() {
        val result = tts.setLanguage(locale)
        problem = if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            "No ${locale.getDisplayLanguage(Locale.ENGLISH)} voice is installed. Add one in the phone's text-to-speech settings."
        } else {
            null
        }
    }

    /** Splits long paragraphs at sentence ends so each piece fits the engine's input limit. */
    private fun chunk(text: String, limit: Int): List<String> {
        if (text.length <= limit) return listOf(text)
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (sentence in text.split(Regex("(?<=[.!?…;:])\\s+"))) {
            if (sb.isNotEmpty() && sb.length + sentence.length + 1 > limit) {
                out += sb.toString()
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(sentence)
            while (sb.length > limit) {
                out += sb.substring(0, limit)
                sb.delete(0, limit)
            }
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }
}
