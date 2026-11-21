package com.adaptedclassics.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.adaptedclassics.reader.data.Prefs
import com.adaptedclassics.reader.data.Repository
import com.adaptedclassics.reader.ui.BookScreen
import com.adaptedclassics.reader.ui.ChapterScreen
import com.adaptedclassics.reader.ui.ClassicsTheme
import com.adaptedclassics.reader.ui.LibraryScreen

sealed interface Route {
    data object Library : Route
    data class Book(val url: String) : Route
    data class Chapter(val bookUrl: String, val index: Int) : Route
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(applicationContext)
        val prefs = Prefs(applicationContext)
        setContent {
            ClassicsTheme { App(repo, prefs) }
        }
    }
}

@Composable
private fun App(repo: Repository, prefs: Prefs) {
    val stack = remember { mutableStateListOf<Route>(Route.Library) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1, onBack = back)

    when (val route = stack.last()) {
        Route.Library -> LibraryScreen(
            repo = repo,
            onOpenBook = { stack += Route.Book(it) },
        )
        is Route.Book -> BookScreen(
            url = route.url,
            repo = repo,
            prefs = prefs,
            onBack = back,
            onOpenChapter = { index -> stack += Route.Chapter(route.url, index) },
        )
        is Route.Chapter -> ChapterScreen(
            bookUrl = route.bookUrl,
            index = route.index,
            repo = repo,
            prefs = prefs,
            onBack = back,
            // Moving between chapters replaces the screen, so Back returns to the contents.
            onGoTo = { index -> stack[stack.lastIndex] = Route.Chapter(route.bookUrl, index) },
        )
    }
}
