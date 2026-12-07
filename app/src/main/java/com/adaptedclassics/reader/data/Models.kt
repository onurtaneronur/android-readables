package com.adaptedclassics.reader.data

/** Front page of the site. */
data class Library(
    val title: String,
    val lead: String,
    val books: List<BookSummary>,
)

data class BookSummary(
    val title: String,
    val author: String,
    val tags: List<String>,
    val blurb: String,
    val url: String,
)

/** A book's own page: header, notes about the edition and its table of contents. */
data class BookDetail(
    val url: String,
    val title: String,
    val kicker: String,
    val byline: String,
    val lede: String,
    val about: List<AboutSection>,
    val spelling: SpellingTable?,
    val contentsNote: String?,
    val chapters: List<ChapterRef>,
)

data class AboutSection(val heading: String, val paragraphs: List<String>)

data class SpellingTable(
    val caption: String,
    val header: List<String>,
    val rows: List<List<String>>,
)

data class ChapterRef(val num: String, val title: String, val url: String)

/** One chapter: original and adaptation, paragraph by paragraph, plus its word list. */
data class Chapter(
    val url: String,
    /** BCP 47 tag from the page's <html lang>, used to pick the reading voice. */
    val language: String,
    val kicker: String,
    val num: String,
    val title: String,
    val modernTitle: String?,
    val labels: ViewLabels,
    val pairs: List<ParagraphPair>,
    val wordsHeading: String,
    val words: List<WordEntry>,
    val colophon: List<String>,
)

/** Labels taken from the page, so the switcher speaks the book's language. */
data class ViewLabels(
    val original: String,
    val adaptation: String,
    val both: String,
    val originalColumn: String,
    val adaptationColumn: String,
)

data class ParagraphPair(val original: List<Segment>?, val adaptation: List<Segment>?)

/** A run of text. When [gloss] is set, the run is a word explained in a tooltip on the site. */
data class Segment(
    val text: String,
    val italic: Boolean = false,
    val gloss: Gloss? = null,
)

data class Gloss(val term: String, val pos: String, val definition: String)

data class WordEntry(val term: String, val pos: String, val definition: String, val example: String?)

enum class ViewMode { ORIGINAL, ADAPTATION, BOTH }
