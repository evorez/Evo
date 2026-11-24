package com.arenalauncher.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arenalauncher.app.PrefsManager
import com.arenalauncher.app.browser.BrowserExtrasHelper
import com.arenalauncher.app.data.BookmarkHtmlHelper
import com.arenalauncher.app.data.db.BookmarkEntity
import com.arenalauncher.app.data.db.BrowserDatabase
import com.arenalauncher.app.data.db.HistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = BrowserDatabase.getInstance(application).browserDao()
    private val prefs = PrefsManager(application)

    data class UrlSuggestion(
        val text: String,
        val url: String?,
        val source: String
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = dao.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarkFolders: StateFlow<List<String>> = dao.observeBookmarkFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = dao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val frequentlyVisited: StateFlow<List<HistoryEntity>> = dao.observeFrequentlyVisited()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun recordVisit(title: String, url: String, isIncognito: Boolean) {
        if (isIncognito || url.isBlank() || url.startsWith("about:")) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.getHistoryByUrl(url)
            if (existing != null) {
                dao.upsertHistory(
                    existing.copy(
                        title = title.ifBlank { existing.title },
                        visitedAt = System.currentTimeMillis(),
                        visitCount = existing.visitCount + 1
                    )
                )
            } else {
                dao.upsertHistory(
                    HistoryEntity(
                        title = title.ifBlank { url },
                        url = url,
                        visitedAt = System.currentTimeMillis(),
                        visitCount = 1
                    )
                )
            }
        }
    }

    fun saveBookmark(title: String, url: String, folder: String = "General") {
        if (url.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertBookmark(
                BookmarkEntity(
                    title = title.ifBlank { url },
                    url = url,
                    folder = folder.ifBlank { "General" }
                )
            )
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteBookmarkById(id)
        }
    }

    fun removeBookmarkByUrl(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteBookmarkByUrl(url)
        }
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(Dispatchers.IO) {
        dao.getBookmarkByUrl(url) != null
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteHistoryById(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearAllHistory()
        }
    }

    suspend fun exportBookmarksHtml(): String = withContext(Dispatchers.IO) {
        BookmarkHtmlHelper.exportToNetscapeHtml(dao.getAllBookmarks())
    }

    fun importBookmarksHtml(html: String, onDone: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = BookmarkHtmlHelper.parseNetscapeHtml(html)
            parsed.forEach { dao.upsertBookmark(it) }
            withContext(Dispatchers.Main) {
                onDone(parsed.size)
            }
        }
    }

    suspend fun getCombinedSuggestions(query: String): List<UrlSuggestion> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()

        val result = mutableListOf<UrlSuggestion>()
        val seen = HashSet<String>()

        dao.searchBookmarks(q).take(3).forEach { b ->
            if (seen.add(b.url)) {
                result.add(UrlSuggestion(b.title, b.url, "Bookmark"))
            }
        }
        dao.searchHistorySuggestions(q).take(3).forEach { h ->
            if (seen.add(h.url)) {
                result.add(UrlSuggestion(h.title, h.url, "History"))
            }
        }
        BrowserExtrasHelper.fetchWebSuggestions(q, prefs.searchEngine).forEach { s ->
            if (seen.add(s.lowercase())) {
                result.add(UrlSuggestion(s, null, prefs.searchEngine.label))
            }
        }
        result.take(8)
    }
}
