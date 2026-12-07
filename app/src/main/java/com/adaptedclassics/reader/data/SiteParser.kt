package com.adaptedclassics.reader.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** Turns the pages of the Adapted Classics site into app models. */
object SiteParser {

    fun library(html: String, url: String): Library {
        val doc = Jsoup.parse(html, url)
        val books = doc.select("article.card").mapNotNull { card ->
            val link = card.selectFirst("a[href]") ?: return@mapNotNull null
            BookSummary(
                title = card.selectFirst("h3")?.text().orEmpty(),
                author = card.selectFirst(".author")?.text().orEmpty().removePrefix("by ").trim(),
                tags = card.select(".tags li").map { it.text() },
                blurb = card.children()
                    .filter { it.tagName() == "p" && !it.hasClass("author") }
                    .joinToString("\n\n") { it.text() },
                url = link.absUrl("href"),
            )
        }
        return Library(
            title = doc.selectFirst("h1")?.text() ?: "Adapted Classics",
            lead = doc.selectFirst(".lead")?.text().orEmpty(),
            books = books,
        )
    }

    fun book(html: String, url: String): BookDetail {
        val doc = Jsoup.parse(html, url)
        val head = doc.selectFirst("header.book-head")
        val about = doc.select("section.about").map { section ->
            AboutSection(
                heading = section.selectFirst("h2")?.text().orEmpty(),
                paragraphs = section.children().flatMap { child ->
                    when (child.tagName()) {
                        "p" -> listOf(child.text())
                        "ol", "ul" -> child.select("li").mapIndexed { i, li -> "${i + 1}. ${li.text()}" }
                        else -> emptyList()
                    }
                }.filter { it.isNotBlank() },
            )
        }
        val spelling = doc.selectFirst("table.spelling")?.let { table ->
            SpellingTable(
                caption = table.selectFirst("caption")?.text().orEmpty(),
                header = table.select("thead th").map { it.text() },
                rows = table.select("tbody tr").map { tr -> tr.children().map { it.text() } },
            )
        }
        val chapters = doc.select("ol.toc li a[href]").map { a ->
            ChapterRef(
                num = a.selectFirst(".num")?.text().orEmpty(),
                title = a.selectFirst(".ttl")?.text() ?: a.text(),
                url = a.absUrl("href"),
            )
        }
        return BookDetail(
            url = url,
            title = head?.selectFirst("h1")?.text() ?: doc.title(),
            kicker = head?.selectFirst(".kicker")?.text().orEmpty(),
            byline = head?.selectFirst(".byline")?.text().orEmpty(),
            lede = head?.selectFirst(".lede")?.text().orEmpty(),
            about = about,
            spelling = spelling,
            contentsNote = doc.selectFirst(".contents .note")?.text(),
            chapters = chapters,
        )
    }

    fun chapter(html: String, url: String): Chapter {
        val doc = Jsoup.parse(html, url)
        val h1 = doc.selectFirst(".chapter-head h1")
        fun label(id: String, fallback: String) =
            doc.selectFirst("label[for=$id]")?.text()?.takeIf { it.isNotBlank() } ?: fallback

        val pairs = doc.select(".parallel .pair").map { pair ->
            ParagraphPair(
                original = pair.selectFirst(".orig")?.let(::segments),
                adaptation = pair.selectFirst(".adapt")?.let(::segments),
            )
        }
        val words = doc.select("aside.words .word").map { w ->
            val dt = w.selectFirst("dt")
            val dd = w.selectFirst("dd")
            WordEntry(
                term = dt?.without(".pos")?.text().orEmpty(),
                pos = dt?.selectFirst(".pos")?.text().orEmpty(),
                definition = dd?.without(".ex")?.text().orEmpty(),
                example = dd?.selectFirst(".ex")?.text(),
            )
        }
        return Chapter(
            url = url,
            language = doc.selectFirst("html")?.attr("lang").orEmpty(),
            kicker = doc.selectFirst(".chapter-head .kicker")?.text().orEmpty(),
            num = h1?.selectFirst(".num")?.text().orEmpty(),
            title = h1?.without(".num")?.text() ?: doc.title(),
            modernTitle = doc.selectFirst(".chapter-head .modern-title strong")?.text(),
            labels = ViewLabels(
                original = label("view-orig", "Original"),
                adaptation = label("view-adapt", "Adaptation"),
                both = label("view-both", "Both"),
                originalColumn = doc.selectFirst(".colheads .label-orig")?.text() ?: "Original",
                adaptationColumn = doc.selectFirst(".colheads .label-adapt")?.text() ?: "Adaptation",
            ),
            pairs = pairs,
            wordsHeading = doc.selectFirst("aside.words h2")?.text() ?: "Words to learn",
            words = words,
            colophon = doc.select("footer.colophon p").map { it.text() },
        )
    }

    /** Splits a paragraph into plain, italic and glossed runs. */
    internal fun segments(paragraph: Element): List<Segment> {
        val out = mutableListOf<Segment>()
        walk(paragraph, italic = false, out = out)
        return tidy(out)
    }

    private fun walk(node: Node, italic: Boolean, out: MutableList<Segment>) {
        for (child in node.childNodes()) {
            when (child) {
                is TextNode -> out += Segment(child.text(), italic)
                is Element -> when {
                    child.hasClass("w") -> {
                        val tip = child.selectFirst(".tip")
                        out += Segment(child.without(".tip").text(), italic, tip?.let(::gloss))
                    }
                    child.hasClass("tip") -> Unit
                    child.tagName() == "br" -> out += Segment("\n", italic)
                    child.tagName() in setOf("em", "i", "cite") -> walk(child, true, out)
                    else -> walk(child, italic, out)
                }
            }
        }
    }

    private fun gloss(tip: Element) = Gloss(
        term = tip.selectFirst("b")?.text().orEmpty(),
        pos = tip.selectFirst("i")?.text().orEmpty(),
        definition = tip.without("b, i").text().trim(),
    )

    /** Merges neighbouring plain runs and trims the paragraph's outer whitespace. */
    private fun tidy(segments: List<Segment>): List<Segment> {
        val merged = mutableListOf<Segment>()
        for (s in segments) {
            if (s.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && last.gloss == null && s.gloss == null && last.italic == s.italic) {
                merged[merged.lastIndex] = last.copy(text = last.text + s.text)
            } else {
                merged += s
            }
        }
        if (merged.isNotEmpty()) {
            merged[0] = merged[0].copy(text = merged[0].text.trimStart())
            merged[merged.lastIndex] = merged.last().copy(text = merged.last().text.trimEnd())
        }
        return merged.filter { it.text.isNotEmpty() }
    }

    private fun Element.without(selector: String): Element =
        clone().also { it.select(selector).remove() }
}
