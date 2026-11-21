package com.adaptedclassics.reader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adaptedclassics.reader.data.BookDetail
import com.adaptedclassics.reader.data.Prefs
import com.adaptedclassics.reader.data.Repository
import com.adaptedclassics.reader.data.SpellingTable
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(
    url: String,
    repo: Repository,
    prefs: Prefs,
    onBack: () -> Unit,
    onOpenChapter: (Int) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load<BookDetail>>(Load.Loading) }
    LaunchedEffect(attempt) {
        state = Load.Loading
        state = try {
            Load.Ready(repo.book(url, refresh = attempt > 0))
        } catch (e: Exception) {
            Load.Failed(e)
        }
    }

    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        (state as? Load.Ready)?.value?.title.orEmpty(),
                        fontFamily = FontFamily.Serif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { attempt++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        when (val s = state) {
            Load.Loading -> CenteredProgress(Modifier.padding(padding))
            is Load.Failed -> ErrorMessage(
                title = "Couldn't load this book",
                detail = OFFLINE_HINT,
                modifier = Modifier.padding(padding),
                onAction = { attempt++ },
            )
            is Load.Ready -> BookContents(
                book = s.value,
                repo = repo,
                prefs = prefs,
                padding = padding,
                onOpenChapter = onOpenChapter,
            )
        }
    }
}

@Composable
private fun BookContents(
    book: BookDetail,
    repo: Repository,
    prefs: Prefs,
    padding: PaddingValues,
    onOpenChapter: (Int) -> Unit,
) {
    val reader = LocalReaderColors.current
    val scope = rememberCoroutineScope()
    val read = remember { prefs.readChapters() }
    var missing by remember { mutableStateOf(prefs.missingChapters()) }
    var aboutOpen by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var downloadedNote by remember { mutableStateOf<String?>(null) }

    val lastUrl = prefs.lastRead(book.url)
    val lastIndex = book.chapters.indexOfFirst { it.url == lastUrl }

    LazyColumn(
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 32.dp,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (book.kicker.isNotBlank()) {
                    Text(
                        book.kicker.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    book.title,
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(book.byline, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = reader.muted)
                Text(book.lede, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))

                if (book.chapters.isNotEmpty()) {
                    val resume = lastIndex >= 0
                    Button(
                        onClick = { onOpenChapter(if (resume) lastIndex else 0) },
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val ch = book.chapters[if (resume) lastIndex else 0]
                        Text(
                            if (resume) "Continue: ${ch.num}. ${ch.title}" else "Start with chapter ${ch.num}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val progress = download
                if (progress != null) {
                    Text(
                        "Downloading ${progress.first} of ${progress.second}…",
                        style = MaterialTheme.typography.bodySmall,
                        color = reader.muted,
                    )
                    LinearProgressIndicator(
                        progress = { progress.first.toFloat() / progress.second.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                download = 0 to book.chapters.size
                                val gone = repo.downloadAll(book) { done, total -> download = done to total }
                                prefs.replaceMissing(book.chapters.map { it.url }, gone)
                                missing = prefs.missingChapters()
                                download = null
                                downloadedNote = "Saved ${book.chapters.size - gone.size} chapters for offline reading."
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Download for offline reading") }
                    downloadedNote?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = reader.muted)
                    }
                }
            }
        }

        if (book.about.isNotEmpty() || book.spelling != null) {
            item {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 20.dp)) {
                    HorizontalDivider(color = reader.line)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { aboutOpen = !aboutOpen }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "About this edition",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Serif,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            if (aboutOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (aboutOpen) "Hide" else "Show",
                        )
                    }
                    if (aboutOpen) {
                        Column(
                            Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            book.about.forEach { section ->
                                Text(
                                    section.heading,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                section.paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            }
                            book.spelling?.let { SpellingCard(it) }
                        }
                    }
                    HorizontalDivider(color = reader.line)
                }
            }
        }

        item {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Contents",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                )
                book.contentsNote?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = reader.muted)
                }
            }
        }

        itemsIndexed(book.chapters, key = { _, ch -> ch.url }) { i, ch ->
            val unavailable = ch.url in missing
            val isLast = i == lastIndex
            Row(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .clickable { onOpenChapter(i) }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    ch.num,
                    modifier = Modifier.width(64.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (unavailable) reader.muted else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    ch.title,
                    modifier = Modifier.weight(1f),
                    fontFamily = FontFamily.Serif,
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (unavailable) reader.muted else MaterialTheme.colorScheme.onSurface,
                )
                when {
                    unavailable -> Text("soon", style = MaterialTheme.typography.labelSmall, color = reader.muted)
                    ch.url in read -> Icon(
                        Icons.Filled.Check,
                        contentDescription = "Read",
                        tint = reader.original,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpellingCard(table: SpellingTable) {
    val reader = LocalReaderColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, reader.line),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                table.caption,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
            )
            table.rows.forEach { row ->
                Column {
                    Row {
                        Text(
                            row.getOrElse(0) { "" },
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "  →  " + row.getOrElse(1) { "" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    row.getOrNull(2)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = reader.muted)
                    }
                }
            }
        }
    }
}
