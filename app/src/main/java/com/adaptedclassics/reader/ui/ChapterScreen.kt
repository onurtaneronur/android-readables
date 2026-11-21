package com.adaptedclassics.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adaptedclassics.reader.data.BookDetail
import com.adaptedclassics.reader.data.Chapter
import com.adaptedclassics.reader.data.Gloss
import com.adaptedclassics.reader.data.NotPublishedException
import com.adaptedclassics.reader.data.ParagraphPair
import com.adaptedclassics.reader.data.Prefs
import com.adaptedclassics.reader.data.Repository
import com.adaptedclassics.reader.data.Segment
import com.adaptedclassics.reader.data.ViewMode
import com.adaptedclassics.reader.data.WordEntry

private val TextSizes = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 1.75f)

private sealed interface ChapterLoad {
    data object Loading : ChapterLoad
    data class Ready(val book: BookDetail, val chapter: Chapter) : ChapterLoad
    data class NotPublished(val book: BookDetail) : ChapterLoad
    data class Failed(val error: Throwable) : ChapterLoad
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterScreen(
    bookUrl: String,
    index: Int,
    repo: Repository,
    prefs: Prefs,
    onBack: () -> Unit,
    onGoTo: (Int) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<ChapterLoad>(ChapterLoad.Loading) }
    var mode by remember { mutableStateOf(prefs.viewMode) }
    var scale by remember { mutableFloatStateOf(prefs.fontScale) }
    var openGloss by remember { mutableStateOf<Gloss?>(null) }
    val listState = remember(index) { LazyListState() }

    LaunchedEffect(bookUrl, index, attempt) {
        state = ChapterLoad.Loading
        state = try {
            val book = repo.book(bookUrl)
            val ref = book.chapters[index]
            try {
                val chapter = repo.chapter(ref.url)
                prefs.setLastRead(bookUrl, ref.url)
                prefs.markRead(ref.url)
                prefs.setMissing(ref.url, false)
                ChapterLoad.Ready(book, chapter)
            } catch (e: NotPublishedException) {
                prefs.setMissing(ref.url, true)
                ChapterLoad.NotPublished(book)
            }
        } catch (e: Exception) {
            ChapterLoad.Failed(e)
        }
    }

    val book = when (val s = state) {
        is ChapterLoad.Ready -> s.book
        is ChapterLoad.NotPublished -> s.book
        else -> null
    }
    val ref = book?.chapters?.getOrNull(index)
    val hasPrev = index > 0
    val hasNext = book != null && index < book.chapters.lastIndex

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        ref?.let { "${it.num}. ${it.title}" }.orEmpty(),
                        fontFamily = FontFamily.Serif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Contents")
                    }
                },
                actions = {
                    val i = TextSizes.indexOfFirst { it >= scale - 0.001f }.coerceAtLeast(0)
                    TextButton(
                        onClick = { scale = TextSizes[i - 1]; prefs.fontScale = scale },
                        enabled = i > 0,
                    ) { Text("A−", fontSize = 15.sp) }
                    TextButton(
                        onClick = { scale = TextSizes[i + 1]; prefs.fontScale = scale },
                        enabled = i < TextSizes.lastIndex,
                    ) { Text("A+", fontSize = 19.sp) }
                },
            )
        },
    ) { padding ->
        when (val s = state) {
            ChapterLoad.Loading -> CenteredProgress(Modifier.padding(padding))
            is ChapterLoad.Failed -> ErrorMessage(
                title = "Couldn't load this chapter",
                detail = OFFLINE_HINT,
                modifier = Modifier.padding(padding),
                onAction = { attempt++ },
            )
            is ChapterLoad.NotPublished -> ErrorMessage(
                title = "Not published yet",
                detail = "This chapter is still being adapted. It will appear here as soon as it's on the website.",
                modifier = Modifier.padding(padding),
                actionLabel = if (hasNext) "Next chapter" else null,
                onAction = if (hasNext) ({ onGoTo(index + 1) }) else null,
            )
            is ChapterLoad.Ready -> ChapterBody(
                chapter = s.chapter,
                mode = mode,
                onMode = { mode = it; prefs.viewMode = it },
                scale = scale,
                padding = padding,
                listState = listState,
                prevTitle = if (hasPrev) s.book.chapters[index - 1].let { "${it.num}. ${it.title}" } else null,
                nextTitle = if (hasNext) s.book.chapters[index + 1].let { "${it.num}. ${it.title}" } else null,
                onPrev = { onGoTo(index - 1) },
                onNext = { onGoTo(index + 1) },
                onGloss = { openGloss = it },
            )
        }
    }

    openGloss?.let { g ->
        ModalBottomSheet(onDismissRequest = { openGloss = null }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        g.term,
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (g.pos.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            g.pos,
                            fontStyle = FontStyle.Italic,
                            color = LocalReaderColors.current.muted,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }
                Text(g.definition, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ChapterBody(
    chapter: Chapter,
    mode: ViewMode,
    onMode: (ViewMode) -> Unit,
    scale: Float,
    padding: PaddingValues,
    listState: LazyListState,
    prevTitle: String?,
    nextTitle: String?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onGloss: (Gloss) -> Unit,
) {
    val reader = LocalReaderColors.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 640.dp
        val maxContent = if (wide && mode == ViewMode.BOTH) 1100.dp else 720.dp

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 40.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Column(Modifier.widthIn(max = maxContent).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (chapter.kicker.isNotBlank()) {
                        Text(chapter.kicker, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    if (chapter.num.isNotBlank()) {
                        Text(chapter.num.uppercase(), style = MaterialTheme.typography.labelLarge, color = reader.muted)
                    }
                    Text(
                        chapter.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                    )
                    chapter.modernTitle?.takeIf { it != chapter.title }?.let {
                        Text("→ $it", fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = reader.muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    ModeSwitch(chapter, mode, onMode)
                    if (mode == ViewMode.BOTH) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Legend(reader.original, chapter.labels.originalColumn)
                            Legend(reader.adaptation, chapter.labels.adaptationColumn)
                        }
                    }
                }
            }

            items(chapter.pairs) { pair ->
                PairView(pair, mode, wide, scale, onGloss, Modifier.widthIn(max = maxContent).fillMaxWidth())
            }

            if (chapter.words.isNotEmpty()) {
                item {
                    WordList(chapter.wordsHeading, chapter.words, scale, Modifier.widthIn(max = 720.dp).fillMaxWidth())
                }
            }

            item {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (nextTitle != null) {
                        Button(onClick = onNext, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("Next: $nextTitle  →", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (prevTitle != null) {
                        OutlinedButton(onClick = onPrev, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("←  $prevTitle", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (chapter.colophon.isNotEmpty()) {
                item {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                        HorizontalDivider(color = reader.line)
                        Spacer(Modifier.height(12.dp))
                        chapter.colophon.forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = reader.muted)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSwitch(chapter: Chapter, mode: ViewMode, onMode: (ViewMode) -> Unit) {
    val options = listOf(
        ViewMode.ORIGINAL to chapter.labels.original,
        ViewMode.ADAPTATION to chapter.labels.adaptation,
        ViewMode.BOTH to chapter.labels.both,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = mode == value,
                onClick = { onMode(value) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                icon = {},
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(14.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalReaderColors.current.muted)
    }
}

@Composable
private fun PairView(
    pair: ParagraphPair,
    mode: ViewMode,
    wide: Boolean,
    scale: Float,
    onGloss: (Gloss) -> Unit,
    modifier: Modifier,
) {
    val reader = LocalReaderColors.current
    when (mode) {
        ViewMode.ORIGINAL -> pair.original?.let { Paragraph(it, scale, onGloss, modifier) }
        ViewMode.ADAPTATION -> pair.adaptation?.let { Paragraph(it, scale, onGloss, modifier) }
        ViewMode.BOTH -> if (wide) {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Striped(reader.original, Modifier.weight(1f)) {
                    pair.original?.let { Paragraph(it, scale, onGloss) }
                }
                Striped(reader.adaptation, Modifier.weight(1f)) {
                    pair.adaptation?.let { Paragraph(it, scale, onGloss) }
                }
            }
        } else {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.original?.let { Striped(reader.original) { Paragraph(it, scale, onGloss) } }
                pair.adaptation?.let { Striped(reader.adaptation) { Paragraph(it, scale, onGloss) } }
            }
        }
    }
}

@Composable
private fun Striped(color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun Paragraph(
    segments: List<Segment>,
    scale: Float,
    onGloss: (Gloss) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val text = remember(segments, accent) { annotate(segments, accent) { onGloss(it) } }
    Text(
        text,
        modifier = modifier,
        fontFamily = FontFamily.Serif,
        fontSize = 18.sp * scale,
        lineHeight = 29.sp * scale,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

private fun annotate(segments: List<Segment>, accent: Color, onGloss: (Gloss) -> Unit): AnnotatedString =
    buildAnnotatedString {
        segments.forEachIndexed { i, s ->
            val gloss = s.gloss
            if (gloss != null) {
                val style = SpanStyle(
                    color = accent,
                    textDecoration = TextDecoration.Underline,
                    fontStyle = if (s.italic) FontStyle.Italic else null,
                )
                val link = LinkAnnotation.Clickable(
                    tag = "gloss-$i",
                    styles = TextLinkStyles(style),
                    linkInteractionListener = LinkInteractionListener { onGloss(gloss) },
                )
                withLink(link) {
                    append(s.text)
                }
            } else if (s.italic) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.text) }
            } else {
                append(s.text)
            }
        }
    }

@Composable
private fun WordList(heading: String, words: List<WordEntry>, scale: Float, modifier: Modifier) {
    val reader = LocalReaderColors.current
    Surface(
        modifier = modifier.padding(top = 8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, reader.line),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                heading,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
            )
            words.forEach { w ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            w.term,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp * scale,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (w.pos.isNotBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Text(w.pos, fontStyle = FontStyle.Italic, fontSize = 13.sp * scale, color = reader.muted)
                        }
                    }
                    Text(w.definition, fontSize = 15.sp * scale, lineHeight = 22.sp * scale)
                    w.example?.let {
                        Text(
                            it,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 15.sp * scale,
                            color = reader.muted,
                        )
                    }
                }
            }
        }
    }
}
