package com.adaptedclassics.reader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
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
import com.adaptedclassics.reader.data.Recordings
import com.adaptedclassics.reader.data.Repository
import com.adaptedclassics.reader.data.Segment
import com.adaptedclassics.reader.data.ViewMode
import com.adaptedclassics.reader.data.WordEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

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
    val context = LocalContext.current
    val narrator = remember { Narrator(context, prefs.speechRate) }
    val recordings = remember { Recordings(context) }
    var findingRecording by remember { mutableStateOf(false) }
    DisposableEffect(narrator) { onDispose { narrator.shutdown() } }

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

    val loaded = (state as? ChapterLoad.Ready)?.chapter
    LaunchedEffect(loaded, mode) {
        if (loaded == null) {
            narrator.stop()
        } else {
            val texts = loaded.pairs.map { it.spokenText(mode) }
            // Show the phone voice straight away; switch to the recording once it has downloaded.
            narrator.load(texts, loaded.language)
            findingRecording = true
            val part = if (mode == ViewMode.ORIGINAL) "orig" else "adapt"
            val recording = runCatching { recordings.find(loaded.url, part) }.getOrNull()
            findingRecording = false
            // A recording is only used if it was made from exactly the text now on the site.
            val recordedTexts = loaded.pairs.map { pair ->
                (if (part == "orig") pair.original else pair.adaptation).orEmpty().joinToString("") { it.text }
            }
            if (recording != null && recording.matches(recordedTexts) && !narrator.speaking) {
                narrator.load(texts, loaded.language, recording)
            }
        }
    }
    LaunchedEffect(loaded) {
        if (loaded == null) return@LaunchedEffect
        // Go back to where the reader left this chapter, then keep remembering the place.
        prefs.position(loaded.url)?.let { (item, offset) -> listState.scrollToItem(item, offset) }
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collectLatest { (item, offset) ->
                delay(500)
                prefs.setPosition(loaded.url, item, offset)
            }
    }
    LaunchedEffect(narrator.current, narrator.speaking) {
        // Item 0 is the chapter heading; paragraph i is item i + 1.
        if (narrator.speaking && narrator.current >= 0) listState.animateScrollToItem(narrator.current + 1)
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
        bottomBar = { if (loaded != null) ReadAloudBar(
                narrator, findingRecording, onRate = { prefs.speechRate = it },
                // Nothing paused yet: start reading at the paragraph at the top of the screen.
                firstVisible = { (listState.firstVisibleItemIndex - 1).coerceIn(0, loaded.pairs.lastIndex.coerceAtLeast(0)) },
            ) },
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
                reading = narrator.current,
                onReadFrom = { narrator.play(it) },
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
    reading: Int,
    onReadFrom: (Int) -> Unit,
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

            itemsIndexed(chapter.pairs) { i, pair ->
                PairView(
                    pair, mode, wide, scale, onGloss,
                    highlighted = i == reading,
                    onLongPress = { onReadFrom(i) },
                    modifier = Modifier.widthIn(max = maxContent).fillMaxWidth(),
                )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PairView(
    pair: ParagraphPair,
    mode: ViewMode,
    wide: Boolean,
    scale: Float,
    onGloss: (Gloss) -> Unit,
    highlighted: Boolean,
    onLongPress: () -> Unit,
    modifier: Modifier,
) {
    val reader = LocalReaderColors.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .background(if (highlighted) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, shape)
            .combinedClickable(onClick = {}, onLongClick = onLongPress, onLongClickLabel = "Read aloud from here")
            .padding(6.dp),
    ) {
        PairContent(pair, mode, wide, scale, onGloss, reader, Modifier.fillMaxWidth())
    }
}

@Composable
private fun PairContent(
    pair: ParagraphPair,
    mode: ViewMode,
    wide: Boolean,
    scale: Float,
    onGloss: (Gloss) -> Unit,
    reader: ReaderColors,
    modifier: Modifier,
) {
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

/** What read-aloud says for a paragraph: the text on screen, preferring the adaptation in "both" mode. */
private fun ParagraphPair.spokenText(mode: ViewMode): String {
    val segments = when (mode) {
        ViewMode.ORIGINAL -> original
        ViewMode.ADAPTATION -> adaptation
        ViewMode.BOTH -> adaptation ?: original
    }
    return segments.orEmpty().joinToString("") { it.text }
}

private val SpeechRates = listOf(0.6f, 0.8f, 1f, 1.2f)

@Composable
private fun ReadAloudBar(
    narrator: Narrator,
    findingRecording: Boolean,
    onRate: (Float) -> Unit,
    firstVisible: () -> Int,
) {
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
            narrator.problem?.takeIf { !narrator.recorded && !findingRecording }?.let { msg ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent("com.android.settings.TTS_SETTINGS")
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) { Text("Settings") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        narrator.speaking -> if (narrator.recorded) "Playing recording" else "Reading aloud · phone voice"
                        narrator.current >= 0 -> "Paused"
                        findingRecording -> "Looking for a recording…"
                        narrator.recorded -> "Recorded voice · long-press a paragraph to start there"
                        else -> "Phone voice · long-press a paragraph to start there"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalReaderColors.current.muted,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { narrator.skip(-1) }, enabled = narrator.current > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous paragraph")
                }
                FilledIconButton(
                    onClick = {
                        when {
                            narrator.speaking -> narrator.pause()
                            narrator.current < 0 -> narrator.play(firstVisible())
                            else -> narrator.play()
                        }
                    },
                    enabled = narrator.ready || narrator.recorded,
                ) {
                    if (narrator.speaking) {
                        Icon(PauseIcon, contentDescription = "Pause")
                    } else {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Read aloud")
                    }
                }
                IconButton(onClick = { narrator.skip(1) }, enabled = narrator.current >= 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next paragraph")
                }
                TextButton(onClick = {
                    val i = SpeechRates.indexOfFirst { it >= narrator.rate - 0.01f }
                    val next = SpeechRates[(i + 1).mod(SpeechRates.size)]
                    narrator.changeRate(next)
                    onRate(next)
                }) {
                    Text("${narrator.rate.toString().removeSuffix(".0")}×")
                }
            }
        }
    }
}

private val PauseIcon: ImageVector = ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
        moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
    }
}.build()
