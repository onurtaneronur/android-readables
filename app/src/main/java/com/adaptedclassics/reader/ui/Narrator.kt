package com.adaptedclassics.reader.ui

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.adaptedclassics.reader.data.Recording
import java.util.Locale

/**
 * Reads a chapter aloud, paragraph by paragraph: from the chapter's recording when there is one,
 * otherwise with the phone's text-to-speech engine.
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
    /** True when the chapter is played from a recording rather than the phone voice. */
    var recorded by mutableStateOf(false)
        private set

    private var player: MediaPlayer? = null
    private var pausedAt: Int? = null
    private var timings: List<ClosedFloatingPointRange<Double>?> = emptyList()
    private val ticker = object : Runnable {
        override fun run() {
            val p = player ?: return
            val pos = p.currentPosition / 1000.0
            val i = timings.indexOfLast { it != null && it.start <= pos + 0.05 }
            if (i >= 0 && i != current) current = i
            if (speaking) main.postDelayed(this, 200)
        }
    }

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

    /** Sets the text to read, and the recording of it if there is one. Stops anything playing. */
    fun load(paragraphs: List<String>, languageTag: String, recording: Recording? = null) {
        stop()
        releasePlayer()
        this.paragraphs = paragraphs
        current = -1
        locale = languageTag.takeIf { it.isNotBlank() }?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        if (ready) applyLocale()
        if (recording != null && recording.paragraphs.size == paragraphs.size) {
            player = runCatching {
                MediaPlayer().apply {
                    setDataSource(recording.file.path)
                    prepare()
                    setOnCompletionListener {
                        main.removeCallbacks(ticker)
                        speaking = false
                        pausedAt = null
                        current = -1
                    }
                }
            }.getOrNull()
            timings = recording.paragraphs
        }
        recorded = player != null
    }

    /** Plays from paragraph [from], or resumes where playback was paused when [from] is null. */
    fun play(from: Int? = null) {
        val p = player
        if (p != null) {
            val resumeAt = pausedAt.takeIf { from == null }
            pausedAt = null
            val start = (from ?: current.coerceAtLeast(0)).coerceIn(0, timings.lastIndex)
            val i = (start..timings.lastIndex).firstOrNull { timings[it] != null } ?: return
            p.seekTo(resumeAt ?: (timings[i]!!.start * 1000).toInt())
            p.start()
            // Set the speed only while playing: on a paused player it would start playback.
            runCatching { p.playbackParams = p.playbackParams.setSpeed(rate) }
            current = i
            speaking = true
            main.removeCallbacks(ticker)
            main.post(ticker)
            return
        }
        if (!ready || paragraphs.isEmpty()) return
        val start = (from ?: current.coerceAtLeast(0)).coerceIn(0, paragraphs.lastIndex)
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
        main.removeCallbacks(ticker)
        player?.takeIf { it.isPlaying }?.let {
            it.pause()
            pausedAt = it.currentPosition
        }
        tts.stop()
        speaking = false
    }

    fun stop() {
        pause()
        pausedAt = null
        current = -1
    }

    fun skip(delta: Int) {
        if (paragraphs.isEmpty()) return
        var i = current.coerceAtLeast(0) + delta
        while (i in paragraphs.indices && paragraphs[i].isBlank()) i += delta
        if (i !in paragraphs.indices) return
        pausedAt = null
        if (speaking) play(i) else current = i
    }

    fun changeRate(value: Float) {
        rate = value
        val p = player
        if (p != null) {
            if (speaking) runCatching { p.playbackParams = p.playbackParams.setSpeed(value) }
        } else if (speaking) {
            play(current)
        }
    }

    fun shutdown() {
        pause()
        releasePlayer()
        tts.shutdown()
    }

    private fun releasePlayer() {
        main.removeCallbacks(ticker)
        player?.release()
        player = null
        timings = emptyList()
        recorded = false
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
