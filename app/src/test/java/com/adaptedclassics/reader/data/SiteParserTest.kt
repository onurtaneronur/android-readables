package com.adaptedclassics.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures are trimmed copies of the live pages' markup. */
class SiteParserTest {

    private val base = "https://adapted-classics.webloyt.cloud/"

    @Test
    fun library() {
        val html = """
            <header><h1>Adapted Classics</h1><p class="lead">Public-domain books.</p></header>
            <div class="cards">
              <article class="card">
                <h3>Dom Casmurro</h3>
                <p class="author">by Machado de Assis</p>
                <ul class="tags"><li>Portuguese</li><li>CEFR B2</li></ul>
                <p>Bento Santiago looks back on his life.</p>
                <a class="button" href="dom-casmurro/index.html">Open Dom Casmurro</a>
              </article>
            </div>
        """
        val lib = SiteParser.library(html, base + "index.html")
        assertEquals("Public-domain books.", lib.lead)
        val book = lib.books.single()
        assertEquals("Dom Casmurro", book.title)
        assertEquals("Machado de Assis", book.author)
        assertEquals(listOf("Portuguese", "CEFR B2"), book.tags)
        assertEquals("Bento Santiago looks back on his life.", book.blurb)
        assertEquals(base + "dom-casmurro/index.html", book.url)
    }

    @Test
    fun book() {
        val html = """
            <header class="book-head">
              <p class="kicker">Edição lado a lado</p>
              <h1>Dom Casmurro</h1>
              <p class="byline">Machado de Assis · 1899</p>
              <p class="lede">Um homem calado.</p>
            </header>
            <section class="about"><h2>Como ler</h2><ol class="steps"><li>Leia.</li><li>Compare.</li></ol></section>
            <table class="spelling"><caption>A grafia</caption>
              <thead><tr><th>No original</th><th>Hoje</th><th>Exemplos</th></tr></thead>
              <tbody><tr><th scope="row">y</th><td>i</td><td>mysterios → mistérios</td></tr></tbody>
            </table>
            <section class="contents"><p class="note">Em andamento.</p>
              <ol class="toc">
                <li><a href="chapter-001.html"><span class="num">I</span><span class="ttl">Do titulo</span></a></li>
                <li><a href="chapter-002.html"><span class="num">II</span><span class="ttl">Do livro</span></a></li>
              </ol>
            </section>
        """
        val book = SiteParser.book(html, base + "dom-casmurro/index.html")
        assertEquals("Dom Casmurro", book.title)
        assertEquals("Machado de Assis · 1899", book.byline)
        assertEquals(listOf("1. Leia.", "2. Compare."), book.about.single().paragraphs)
        assertEquals(listOf("y", "i", "mysterios → mistérios"), book.spelling!!.rows.single())
        assertEquals("Em andamento.", book.contentsNote)
        assertEquals(2, book.chapters.size)
        assertEquals("II", book.chapters[1].num)
        assertEquals(base + "dom-casmurro/chapter-002.html", book.chapters[1].url)
    }

    @Test
    fun chapter() {
        val html = """
            <html lang="pt-BR"><body>
            <header class="chapter-head">
              <p class="kicker">Dom Casmurro · Machado de Assis</p>
              <h1><span class="num">Capítulo I</span> Do titulo</h1>
              <p class="modern-title">Em grafia atual: <strong>Do título</strong></p>
            </header>
            <div class="view-switch">
              <label for="view-orig">Original</label>
              <label for="view-adapt">Português atual</label>
              <label for="view-both">Os dois</label>
            </div>
            <section class="parallel">
              <div class="colheads"><p class="label-orig">Original · 1899</p><p class="label-adapt">Português atual · B2</p></div>
              <div class="pair">
                <p class="orig">E acabou alcunhando-me <em>Dom Casmurro.</em> Os visinhos</p>
                <p class="adapt">um rapaz que eu <span class="w" tabindex="0">conheço de vista<span class="tip"><b>conhecer de vista</b><i>expressão</i><br>Saber quem é uma pessoa.</span></span> e cumprimento.</p>
              </div>
              <div class="pair"><p class="orig">—Já acabei.</p></div>
            </section>
            <aside class="words"><h2>Palavras para aprender</h2><dl>
              <div class="word"><dt>pegar <span class="pos">v.</span></dt>
                <dd>Ser aceito. <span class="ex">“ele afinal pegou”</span></dd></div>
            </dl></aside>
            <footer class="colophon"><p>Domínio público.</p></footer>
        """
        val ch = SiteParser.chapter(html, base + "dom-casmurro/chapter-001.html")
        assertEquals("pt-BR", ch.language)
        assertEquals("Capítulo I", ch.num)
        assertEquals("Do titulo", ch.title)
        assertEquals("Do título", ch.modernTitle)
        assertEquals("Português atual", ch.labels.adaptation)
        assertEquals("Os dois", ch.labels.both)
        assertEquals("Português atual · B2", ch.labels.adaptationColumn)
        assertEquals(2, ch.pairs.size)

        val orig = ch.pairs[0].original!!
        assertEquals("E acabou alcunhando-me Dom Casmurro. Os visinhos", orig.joinToString("") { it.text })
        assertTrue(orig.single { it.text == "Dom Casmurro." }.italic)

        val adapt = ch.pairs[0].adaptation!!
        assertEquals("um rapaz que eu conheço de vista e cumprimento.", adapt.joinToString("") { it.text })
        val word = adapt.single { it.gloss != null }
        assertEquals("conheço de vista", word.text)
        assertEquals(Gloss("conhecer de vista", "expressão", "Saber quem é uma pessoa."), word.gloss)

        assertNotNull(ch.pairs[1].original)
        assertNull(ch.pairs[1].adaptation)

        assertEquals(WordEntry("pegar", "v.", "Ser aceito.", "“ele afinal pegou”"), ch.words.single())
        assertEquals(listOf("Domínio público."), ch.colophon)
    }

    @Test
    fun textHashMatchesTheAudioScript() {
        // Value computed by tools/make_audio.py for the same paragraphs.
        val texts = listOf(
            "um rapaz que eu conheço de vista e\n   cumprimento\u00A0com o chapéu. Dom Casmurro!",
            "Linha um\nLinha dois",
            "",
        )
        assertEquals("681df005e1cbbf4c", TextHash.of(texts))
    }
}
