package com.evo.evorez.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evo.evorez.AdBlockEngine
import com.evo.evorez.PrefsManager
import com.evo.evorez.browser.BrowserExtrasHelper
import com.evo.evorez.data.BookmarkHtmlHelper
import com.evo.evorez.data.db.BookmarkEntity
import com.evo.evorez.data.db.BrowserDao
import com.evo.evorez.data.db.BrowserDatabase
import com.evo.evorez.data.db.HistoryEntity
import com.evo.evorez.profiles.ProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PrefsManager(application)
    private val activeProfileIdFlow = MutableStateFlow(ProfileManager.getActiveProfileId(application))

    private fun currentDao(): BrowserDao {
        return BrowserDatabase.getInstance(getApplication(), activeProfileIdFlow.value).browserDao()
    }

    fun switchProfile(profileId: String) {
        val clean = ProfileManager.sanitizeProfileId(profileId)
        if (activeProfileIdFlow.value != clean) {
            activeProfileIdFlow.value = clean
        }
    }

    data class UrlSuggestion(
        val text: String,
        val url: String?,
        val source: String
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = activeProfileIdFlow
        .flatMapLatest { pid -> BrowserDatabase.getInstance(getApplication(), pid).browserDao().observeBookmarks() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarkFolders: StateFlow<List<String>> = activeProfileIdFlow
        .flatMapLatest { pid -> BrowserDatabase.getInstance(getApplication(), pid).browserDao().observeBookmarkFolders() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = activeProfileIdFlow
        .flatMapLatest { pid -> BrowserDatabase.getInstance(getApplication(), pid).browserDao().observeHistory() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val frequentlyVisited: StateFlow<List<HistoryEntity>> = activeProfileIdFlow
        .flatMapLatest { pid -> BrowserDatabase.getInstance(getApplication(), pid).browserDao().observeFrequentlyVisited() }
        .map { rows -> dedupeFrequentlyVisited(rows) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun recordVisit(title: String, url: String, isIncognito: Boolean) {
        if (isIncognito || url.isBlank() || url.startsWith("about:")) return
        val normalizedUrl = normalizeVisitedUrl(url)
        val pid = activeProfileIdFlow.value
        viewModelScope.launch(Dispatchers.IO) {
            val dao = BrowserDatabase.getInstance(getApplication(), pid).browserDao()
            val existing = dao.getHistoryByUrl(normalizedUrl)
                ?: dao.getHistoryByUrl("$normalizedUrl/")
                ?: dao.getHistoryByUrl(url)
            if (existing != null) {
                dao.upsertHistory(
                    existing.copy(
                        url = normalizedUrl,
                        title = title.ifBlank { existing.title },
                        visitedAt = System.currentTimeMillis(),
                        visitCount = existing.visitCount + 1
                    )
                )
            } else {
                dao.upsertHistory(
                    HistoryEntity(
                        title = title.ifBlank { normalizedUrl },
                        url = normalizedUrl,
                        visitedAt = System.currentTimeMillis(),
                        visitCount = 1
                    )
                )
            }
        }
    }

    private fun normalizeVisitedUrl(rawUrl: String): String {
        val cleaned = AdBlockEngine.stripTrackingParams(rawUrl.trim(), prefs)
        return try {
            val uri = Uri.parse(cleaned)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return cleaned
            val host = uri.host?.lowercase(Locale.US) ?: return cleaned
            val path = uri.encodedPath.orEmpty()
            val normPath = if (path == "/") "" else path.trimEnd('/')
            val builder = uri.buildUpon()
                .scheme(scheme)
                .encodedAuthority(
                    if (uri.port != -1) "$host:${uri.port}" else host
                )
                .encodedPath(normPath)
                .fragment(null)
            builder.build().toString()
        } catch (_: Exception) {
            cleaned.substringBefore("#").trimEnd('/')
        }
    }

    private fun canonicalSiteKey(rawUrl: String): String {
        return try {
            val uri = Uri.parse(rawUrl)
            val host = uri.host?.lowercase(Locale.US)?.trimEnd('.').orEmpty()
            if (host.isNotBlank()) {
                host.removePrefix("www.").removePrefix("m.")
            } else {
                normalizeVisitedUrl(rawUrl).lowercase(Locale.US)
            }
        } catch (_: Exception) {
            rawUrl.lowercase(Locale.US).trimEnd('/')
        }
    }

    private fun dedupeFrequentlyVisited(rows: List<HistoryEntity>): List<HistoryEntity> {
        if (rows.isEmpty()) return emptyList()
        data class Bucket(
            var best: HistoryEntity,
            var totalCount: Int,
            var latestAt: Long
        )
        val buckets = LinkedHashMap<String, Bucket>()
        for (row in rows) {
            if (isSearchResultUrl(row.url)) continue
            val key = canonicalSiteKey(row.url)
            val current = buckets[key]
            if (current == null) {
                buckets[key] = Bucket(
                    best = row.copy(url = normalizeVisitedUrl(row.url)),
                    totalCount = row.visitCount,
                    latestAt = row.visitedAt
                )
            } else {
                current.totalCount += row.visitCount
                if (row.visitedAt > current.latestAt) {
                    current.latestAt = row.visitedAt
                }
                // Prefer root/shorter canonical URL with higher visitCount as representative card
                val normRowUrl = normalizeVisitedUrl(row.url)
                val parsedRow = Uri.parse(normRowUrl)
                val parsedBest = Uri.parse(current.best.url)
                val rowIsRoot = parsedRow.encodedPath.isNullOrEmpty() && parsedRow.encodedQuery.isNullOrEmpty()
                val bestIsRoot = parsedBest.encodedPath.isNullOrEmpty() && parsedBest.encodedQuery.isNullOrEmpty()
                if ((rowIsRoot && !bestIsRoot) ||
                    (rowIsRoot == bestIsRoot && row.visitCount > current.best.visitCount)
                ) {
                    current.best = row.copy(url = normRowUrl)
                }
            }
        }
        return buckets.values
            .map { it.best.copy(visitCount = it.totalCount, visitedAt = it.latestAt) }
            .sortedWith(compareByDescending<HistoryEntity> { it.visitCount }.thenByDescending { it.visitedAt })
            .take(8)
    }

    fun saveBookmark(title: String, url: String, folder: String = "General") {
        if (url.isBlank()) return
        val dao = currentDao()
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
        val dao = currentDao()
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteBookmarkById(id)
        }
    }

    fun removeBookmarkByUrl(url: String) {
        val dao = currentDao()
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteBookmarkByUrl(url)
        }
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(Dispatchers.IO) {
        currentDao().getBookmarkByUrl(url) != null
    }

    fun deleteHistoryItem(id: Long) {
        val dao = currentDao()
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteHistoryById(id)
        }
    }

    fun clearAllHistory() {
        val dao = currentDao()
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearAllHistory()
        }
    }

    fun clearHistorySince(cutoffMs: Long) {
        val dao = currentDao()
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteHistorySince(cutoffMs)
        }
    }

    suspend fun exportBookmarksHtml(): String = withContext(Dispatchers.IO) {
        BookmarkHtmlHelper.exportToNetscapeHtml(currentDao().getAllBookmarks())
    }

    fun importBookmarksHtml(html: String, onDone: (Int) -> Unit) {
        val dao = currentDao()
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

        val dao = currentDao()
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

    companion object {
        fun isSearchResultUrl(rawUrl: String): Boolean {
            if (rawUrl.isBlank()) return false
            return try {
                val uri = Uri.parse(rawUrl)
                val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.removePrefix("m.") ?: return false
                val path = uri.encodedPath.orEmpty().lowercase(Locale.US)
                val query = uri.encodedQuery.orEmpty().lowercase(Locale.US)
                val hasQueryParam = uri.getQueryParameter("q")?.isNotBlank() == true ||
                    uri.getQueryParameter("query")?.isNotBlank() == true ||
                    uri.getQueryParameter("p")?.isNotBlank() == true ||
                    uri.getQueryParameter("wd")?.isNotBlank() == true ||
                    uri.getQueryParameter("text")?.isNotBlank() == true ||
                    uri.getQueryParameter("search_query")?.isNotBlank() == true

                when {
                    (host == "google.com" || host.startsWith("google.")) &&
                        (path == "/search" || path.startsWith("/search/")) -> true
                    host == "duckduckgo.com" && (hasQueryParam || path.startsWith("/?q=")) -> true
                    host == "html.duckduckgo.com" && (hasQueryParam || path.startsWith("/html")) -> true
                    host == "bing.com" && path.startsWith("/search") -> true
                    host == "search.brave.com" && path.startsWith("/search") -> true
                    host == "startpage.com" && (path.contains("/search") || hasQueryParam) -> true
                    host.endsWith(".yahoo.com") && path.startsWith("/search") -> true
                    (host == "yandex.com" || host == "yandex.ru") && path.startsWith("/search") -> true
                    host == "ecosia.org" && path.startsWith("/search") -> true
                    host == "baidu.com" && path.startsWith("/s") && hasQueryParam -> true
                    host == "kagi.com" && path.startsWith("/search") -> true
                    host == "youtube.com" && path.startsWith("/results") -> true
                    else -> path == "/search" && (query.contains("q=") || query.contains("query="))
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
