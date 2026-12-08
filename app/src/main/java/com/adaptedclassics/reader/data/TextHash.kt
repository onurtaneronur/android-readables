package com.adaptedclassics.reader.data

import java.security.MessageDigest

/**
 * Fingerprint of a chapter's paragraphs, identical to the `text_hash` written by tools/make_audio.py:
 * whitespace collapsed to single spaces, paragraphs joined by newlines, SHA-256, first 16 hex digits.
 */
object TextHash {
    fun of(texts: List<String>): String {
        val normalized = texts.joinToString("\n", transform = ::collapse)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    /** Like Python's `" ".join(text.split())`. */
    private fun collapse(text: String): String = buildString {
        var pendingSpace = false
        for (c in text) {
            if (c.isWhitespace()) {
                pendingSpace = isNotEmpty()
            } else {
                if (pendingSpace) append(' ')
                pendingSpace = false
                append(c)
            }
        }
    }
}
