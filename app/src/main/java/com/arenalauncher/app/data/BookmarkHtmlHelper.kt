package com.arenalauncher.app.data

import com.arenalauncher.app.data.db.BookmarkEntity
import java.util.regex.Pattern

object BookmarkHtmlHelper {

    fun exportToNetscapeHtml(bookmarks: List<BookmarkEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Arena Browser Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")

        val grouped = bookmarks.groupBy { it.folder.ifBlank { "General" } }
        for ((folder, items) in grouped) {
            sb.appendLine("    <DT><H3>${escapeHtml(folder)}</H3>")
            sb.appendLine("    <DL><p>")
            for (b in items) {
                val ts = (b.createdAt / 1000L).coerceAtLeast(1L)
                sb.appendLine("        <DT><A HREF=\"${escapeHtml(b.url)}\" ADD_DATE=\"$ts\">${escapeHtml(b.title)}</A>")
            }
            sb.appendLine("    </DL><p>")
        }

        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    fun parseNetscapeHtml(html: String): List<BookmarkEntity> {
        val result = mutableListOf<BookmarkEntity>()
        val h3Pattern = Pattern.compile("<H3[^>]*>(.*?)</H3>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        val linkPattern = Pattern.compile("<A\\s+[^>]*HREF=[\"']([^\"']+)[\"'][^>]*>(.*?)</A>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)

        var currentFolder = "Imported"
        for (line in html.lines()) {
            val h3Matcher = h3Pattern.matcher(line)
            if (h3Matcher.find()) {
                val f = stripTags(h3Matcher.group(1).orEmpty()).trim()
                if (f.isNotEmpty()) currentFolder = f
            }
            val linkMatcher = linkPattern.matcher(line)
            while (linkMatcher.find()) {
                val url = linkMatcher.group(1)?.trim().orEmpty()
                val title = stripTags(linkMatcher.group(2).orEmpty()).trim().ifBlank { url }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    result.add(
                        BookmarkEntity(
                            title = title,
                            url = url,
                            folder = currentFolder
                        )
                    )
                }
            }
        }
        return result
    }

    private fun stripTags(input: String): String =
        input.replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
