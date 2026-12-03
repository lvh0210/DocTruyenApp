package com.doctruyen.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.TextUtils
import android.util.Base64
import com.doctruyen.data.remote.ExtensionEngine
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipInputStream

data class ParsedChapter(
    val index: Int,
    val title: String,
    val contentHtml: String
)

data class ParsedBook(
    val title: String,
    val author: String,
    val format: String,
    val chapters: List<ParsedChapter>
)

object LocalBookParser {

    fun parseBook(context: Context, filePath: String, formatHint: String = ""): ParsedBook {
        val ext = detectFormat(context, filePath, formatHint)
        return when (ext) {
            "EPUB" -> parseEpub(context, filePath)
            "TXT" -> parseTxt(context, filePath)
            "PDF" -> parsePdf(context, filePath)
            "HTML", "HTM" -> parseHtml(context, filePath)
            "ZIP" -> parseZip(context, filePath)
            else -> parseTxt(context, filePath)
        }
    }

    private fun detectFormat(context: Context, filePath: String, formatHint: String): String {
        val hint = formatHint.uppercase(Locale.ROOT).trim()
        if (hint in setOf("EPUB", "TXT", "PDF", "ZIP", "HTML", "HTM")) return hint
        val lower = filePath.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".epub") -> "EPUB"
            lower.endsWith(".pdf") -> "PDF"
            lower.endsWith(".zip") -> "ZIP"
            lower.endsWith(".html") || lower.endsWith(".htm") -> "HTML"
            lower.endsWith(".txt") -> "TXT"
            else -> {
                val mime = try {
                    if (filePath.startsWith("content://")) context.contentResolver.getType(Uri.parse(filePath)) else null
                } catch (_: Exception) { null }
                when {
                    mime?.contains("epub") == true -> "EPUB"
                    mime?.contains("pdf") == true -> "PDF"
                    mime?.contains("zip") == true -> "ZIP"
                    mime?.contains("html") == true -> "HTML"
                    else -> "TXT"
                }
            }
        }
    }

    private fun openInputStream(context: Context, filePath: String): InputStream? {
        return try {
            if (filePath.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(filePath))
            } else {
                val file = File(filePath)
                if (file.exists() && file.canRead()) file.inputStream() else null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun openPdfDescriptor(context: Context, filePath: String): ParcelFileDescriptor? {
        return try {
            if (filePath.startsWith("content://")) {
                context.contentResolver.openFileDescriptor(Uri.parse(filePath), "r")
            } else {
                val file = File(filePath)
                if (file.exists() && file.canRead()) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } else null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // =========================================================================
    // EPUB PARSER
    // =========================================================================
    private fun parseEpub(context: Context, filePath: String): ParsedBook {
        val entries = LinkedHashMap<String, ByteArray>()
        openInputStream(context, filePath)?.use { input ->
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/')
                        if (name.endsWith(".xml", true) ||
                            name.endsWith(".opf", true) ||
                            name.endsWith(".ncx", true) ||
                            name.endsWith(".html", true) ||
                            name.endsWith(".xhtml", true) ||
                            name.endsWith(".htm", true)
                        ) {
                            entries[name] = zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        if (entries.isEmpty()) {
            return ParsedBook(
                title = "Lỗi đọc EPUB",
                author = "Tệp Máy",
                format = "EPUB",
                chapters = listOf(ParsedChapter(0, "Không thể mở tệp", "<p>Không thể đọc được nội dung tệp EPUB này hoặc tệp bị hỏng.</p>"))
            )
        }

        // 1. Find OPF path from META-INF/container.xml
        val containerBytes = entries["META-INF/container.xml"]
        var opfPath = containerBytes?.let { extractOpfPath(String(it, Charsets.UTF_8)) } ?: ""
        if (opfPath.isEmpty() || opfPath !in entries) {
            opfPath = entries.keys.firstOrNull { it.endsWith(".opf", true) } ?: ""
        }

        var bookTitle = ""
        var bookAuthor = "Tệp Máy"
        val manifest = HashMap<String, String>() // id -> resolved path
        val spineIds = ArrayList<String>()
        var ncxPath = ""

        if (opfPath.isNotEmpty() && entries[opfPath] != null) {
            val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
            val opfXml = String(entries[opfPath]!!, Charsets.UTF_8)
            parseOpf(opfXml, opfDir, manifest, spineIds) { title, author, ncx ->
                if (title.isNotEmpty()) bookTitle = title
                if (author.isNotEmpty()) bookAuthor = author
                if (ncx.isNotEmpty()) ncxPath = ncx
            }
        }

        // 2. Parse TOC (toc.ncx) for chapter titles
        val tocTitles = HashMap<String, String>() // path -> title
        if (ncxPath.isNotEmpty() && entries[ncxPath] != null) {
            val ncxDir = if (ncxPath.contains('/')) ncxPath.substringBeforeLast('/') + "/" else ""
            parseNcx(String(entries[ncxPath]!!, Charsets.UTF_8), ncxDir, tocTitles)
        }

        // 3. Build ordered chapter list
        val orderedPaths = ArrayList<String>()
        for (id in spineIds) {
            val path = manifest[id]
            if (path != null && path in entries && path !in orderedPaths) {
                orderedPaths.add(path)
            }
        }

        // Fallback if spine was empty
        if (orderedPaths.isEmpty()) {
            orderedPaths.addAll(
                entries.keys.filter {
                    it.endsWith(".xhtml", true) || it.endsWith(".html", true) || it.endsWith(".htm", true)
                }.sorted()
            )
        }

        val chapters = ArrayList<ParsedChapter>()
        var idx = 0
        for (path in orderedPaths) {
            val rawBytes = entries[path] ?: continue
            val rawHtml = String(rawBytes, Charsets.UTF_8)
            val bodyHtml = extractBodyHtml(rawHtml)
            val plainLen = bodyHtml.replace(Regex("<[^>]*>"), "").trim().length
            if (plainLen == 0) continue

            val chTitle = tocTitles[path]
                ?: extractHtmlTitle(rawHtml).ifEmpty { "Chương ${idx + 1}" }
            chapters.add(ParsedChapter(idx, chTitle, bodyHtml))
            idx++
        }

        if (chapters.isEmpty()) {
            chapters.add(ParsedChapter(0, "Nội dung trống", "<p>Tệp EPUB không có chương văn bản nào.</p>"))
        }

        return ParsedBook(
            title = bookTitle.ifEmpty { guessTitleFromPath(filePath) },
            author = bookAuthor,
            format = "EPUB",
            chapters = chapters
        )
    }

    private fun extractOpfPath(containerXml: String): String {
        return try {
            val match = Regex("""full-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(containerXml)
            match?.groupValues?.get(1) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseOpf(
        xml: String,
        opfDir: String,
        manifest: MutableMap<String, String>,
        spineIds: MutableList<String>,
        onMeta: (title: String, author: String, ncxPath: String) -> Unit
    ) {
        var title = ""
        var author = ""
        var ncxId = ""
        var ncxHref = ""

        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var currentTag = ""
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.lowercase(Locale.ROOT)
                        when (currentTag) {
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id") ?: ""
                                val href = parser.getAttributeValue(null, "href") ?: ""
                                val mediaType = parser.getAttributeValue(null, "media-type") ?: ""
                                if (id.isNotEmpty() && href.isNotEmpty()) {
                                    val cleanHref = Uri.decode(href.substringBefore('#'))
                                    val resolved = resolveZipPath(opfDir, cleanHref)
                                    manifest[id] = resolved
                                    if (mediaType.contains("ncx", true) || cleanHref.endsWith(".ncx", true)) {
                                        ncxHref = resolved
                                    }
                                }
                            }
                            "itemref" -> {
                                val idref = parser.getAttributeValue(null, "idref") ?: ""
                                if (idref.isNotEmpty()) spineIds.add(idref)
                            }
                            "spine" -> {
                                ncxId = parser.getAttributeValue(null, "toc") ?: ""
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim() ?: ""
                        if (text.isNotEmpty()) {
                            if (currentTag == "title" && title.isEmpty()) title = text
                            if (currentTag == "creator" && author.isEmpty()) author = text
                        }
                    }
                    XmlPullParser.END_TAG -> currentTag = ""
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val resolvedNcx = if (ncxId.isNotEmpty() && manifest[ncxId] != null) manifest[ncxId]!! else ncxHref
        onMeta(title, author, resolvedNcx)
    }

    private fun parseNcx(xml: String, ncxDir: String, tocTitles: MutableMap<String, String>) {
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var inNavLabel = false
            var inText = false
            var currentLabel = ""

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.lowercase(Locale.ROOT)
                        if (name == "navlabel") {
                            inNavLabel = true
                            currentLabel = ""
                        } else if (name == "text" && inNavLabel) {
                            inText = true
                        } else if (name == "content") {
                            val src = parser.getAttributeValue(null, "src") ?: ""
                            if (src.isNotEmpty() && currentLabel.isNotEmpty()) {
                                val cleanSrc = Uri.decode(src.substringBefore('#'))
                                val resolved = resolveZipPath(ncxDir, cleanSrc)
                                tocTitles.putIfAbsent(resolved, currentLabel.trim())
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inText) {
                            currentLabel += parser.text ?: ""
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name.lowercase(Locale.ROOT)
                        if (name == "text") inText = false
                        else if (name == "navlabel") inNavLabel = false
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) { }
    }

    private fun resolveZipPath(baseDir: String, relPath: String): String {
        val combined = (baseDir + relPath).replace('\\', '/')
        val parts = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        return parts.joinToString("/")
    }

    // =========================================================================
    // TXT PARSER
    // =========================================================================
    private fun parseTxt(context: Context, filePath: String): ParsedBook {
        val bytes = openInputStream(context, filePath)?.use { it.readBytes() }
            ?: return ParsedBook(
                title = guessTitleFromPath(filePath),
                author = "Tệp Máy",
                format = "TXT",
                chapters = listOf(ParsedChapter(0, "Lỗi mở tệp", "<p>Không thể đọc tệp văn bản này. Vui lòng kiểm tra quyền truy cập bộ nhớ.</p>"))
            )

        val text = decodeTextBytes(bytes)
        val chapters = splitTxtIntoChapters(text)

        return ParsedBook(
            title = guessTitleFromPath(filePath),
            author = "Tệp Máy",
            format = "TXT",
            chapters = chapters
        )
    }

    private fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        // Heuristic: if replacement char '\uFFFD' appears often, try Windows-1258 / CP1252
        val badCount = utf8.take(2000).count { it == '\uFFFD' }
        return if (badCount > 5) {
            try {
                String(bytes, Charset.forName("windows-1258"))
            } catch (_: Exception) {
                String(bytes, Charsets.ISO_8859_1)
            }
        } else {
            utf8
        }
    }

    private fun splitTxtIntoChapters(text: String): List<ParsedChapter> {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val chapterRegex = Regex(
            """(?im)^[ \t]*((?:Chương|Hồi|Quyển|Chapter|Part|Phần)\s+\d+[^\n]{0,80})$"""
        )
        val matches = chapterRegex.findAll(normalized).toList()

        if (matches.size >= 2) {
            val result = ArrayList<ParsedChapter>()
            // Prologue before first chapter if substantial
            val preamble = normalized.substring(0, matches.first().range.first).trim()
            if (preamble.length > 80) {
                result.add(ParsedChapter(0, "Mở đầu", textToHtml(preamble)))
            }
            for (i in matches.indices) {
                val title = matches[i].groupValues[1].trim()
                val start = matches[i].range.last + 1
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else normalized.length
                val body = normalized.substring(start, end).trim()
                result.add(ParsedChapter(result.size, title, textToHtml(body)))
            }
            return result
        }

        // Fallback: split by ~12,000 chars at paragraph boundaries
        val chunkSize = 12000
        if (normalized.length <= chunkSize) {
            return listOf(ParsedChapter(0, "Toàn bộ nội dung", textToHtml(normalized)))
        }

        val chunks = ArrayList<ParsedChapter>()
        var pos = 0
        var partIdx = 1
        while (pos < normalized.length) {
            var end = (pos + chunkSize).coerceAtMost(normalized.length)
            if (end < normalized.length) {
                val nl = normalized.lastIndexOf('\n', end)
                if (nl > pos + chunkSize / 2) end = nl
            }
            val slice = normalized.substring(pos, end).trim()
            if (slice.isNotEmpty()) {
                chunks.add(ParsedChapter(chunks.size, "Phần $partIdx", textToHtml(slice)))
                partIdx++
            }
            pos = end + 1
        }
        return chunks.ifEmpty { listOf(ParsedChapter(0, "Nội dung trống", "<p>Tệp văn bản trống.</p>")) }
    }

    private fun textToHtml(text: String): String {
        val sb = StringBuilder()
        for (line in text.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) {
                sb.append("<p>").append(TextUtils.htmlEncode(trimmed)).append("</p>\n")
            }
        }
        return sb.toString().ifEmpty { "<p></p>" }
    }

    // =========================================================================
    // PDF PARSER (renders 5 pages per section via Android PdfRenderer)
    // =========================================================================
    private fun parsePdf(context: Context, filePath: String): ParsedBook {
        val pfd = openPdfDescriptor(context, filePath)
            ?: return ParsedBook(
                title = guessTitleFromPath(filePath),
                author = "PDF",
                format = "PDF",
                chapters = listOf(ParsedChapter(0, "Lỗi mở PDF", "<p>Không thể mở tệp PDF này.</p>"))
            )

        return try {
            val renderer = PdfRenderer(pfd)
            val totalPages = renderer.pageCount
            val pagesPerChapter = 5
            val chapters = ArrayList<ParsedChapter>()
            val numSections = ((totalPages + pagesPerChapter - 1) / pagesPerChapter).coerceAtLeast(1)

            for (sec in 0 until numSections) {
                val startPage = sec * pagesPerChapter + 1
                val endPage = ((sec + 1) * pagesPerChapter).coerceAtMost(totalPages)
                val title = if (numSections == 1) "Tài liệu PDF ($totalPages trang)" else "Trang $startPage - $endPage / $totalPages"
                // Store lazy marker so pages are rendered only when that section is opened
                chapters.add(ParsedChapter(sec, title, "PDF_SECTION:$startPage:$endPage"))
            }
            renderer.close()
            pfd.close()

            ParsedBook(
                title = guessTitleFromPath(filePath),
                author = "PDF ($totalPages trang)",
                format = "PDF",
                chapters = chapters
            )
        } catch (e: Exception) {
            e.printStackTrace()
            try { pfd.close() } catch (_: Exception) {}
            ParsedBook(
                title = guessTitleFromPath(filePath),
                author = "PDF",
                format = "PDF",
                chapters = listOf(ParsedChapter(0, "Lỗi đọc PDF", "<p>Không thể phân tích tệp PDF: ${e.message}</p>"))
            )
        }
    }

    fun renderPdfSectionHtml(context: Context, filePath: String, marker: String): String {
        val parts = marker.split(':')
        if (parts.size != 3) return "<p>Dữ liệu trang PDF không hợp lệ.</p>"
        val startPage = parts[1].toIntOrNull() ?: 1
        val endPage = parts[2].toIntOrNull() ?: startPage

        val pfd = openPdfDescriptor(context, filePath) ?: return "<p>Không thể mở tệp PDF.</p>"
        return try {
            val renderer = PdfRenderer(pfd)
            val sb = StringBuilder()
            val targetWidth = 1080
            for (pageNum in startPage..endPage) {
                val idx = pageNum - 1
                if (idx !in 0 until renderer.pageCount) continue
                val page = renderer.openPage(idx)
                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val baos = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                bitmap.recycle()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                sb.append("<div style='margin-bottom:12px;text-align:center;'>")
                sb.append("<div style='font-size:12px;opacity:0.6;margin-bottom:4px;'>— Trang $pageNum —</div>")
                sb.append("<img src='data:image/jpeg;base64,$b64' style='width:100%;height:auto;border-radius:6px;'/>")
                sb.append("</div>\n")
            }
            renderer.close()
            pfd.close()
            sb.toString()
        } catch (e: Exception) {
            e.printStackTrace()
            try { pfd.close() } catch (_: Exception) {}
            "<p>Lỗi hiển thị trang PDF: ${e.message}</p>"
        }
    }

    // =========================================================================
    // HTML & ZIP PARSERS
    // =========================================================================
    private fun parseHtml(context: Context, filePath: String): ParsedBook {
        val bytes = openInputStream(context, filePath)?.use { it.readBytes() }
            ?: return ParsedBook(guessTitleFromPath(filePath), "Tệp Máy", "HTML", listOf(ParsedChapter(0, "Lỗi", "<p>Không thể mở tệp HTML.</p>")))
        val raw = decodeTextBytes(bytes)
        val extracted = ExtensionEngine.extractChapterContent(raw)
        val body = extracted.contentHtml.ifEmpty { extractBodyHtml(raw) }
        val title = extracted.title.ifEmpty { guessTitleFromPath(filePath) }
        return ParsedBook(title, "Tệp Máy", "HTML", listOf(ParsedChapter(0, title, body)))
    }

    private fun parseZip(context: Context, filePath: String): ParsedBook {
        val chapters = ArrayList<ParsedChapter>()
        openInputStream(context, filePath)?.use { input ->
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        if (name.endsWith(".txt", true)) {
                            val txt = decodeTextBytes(zis.readBytes())
                            val chTitle = name.substringAfterLast('/').substringBeforeLast('.')
                            chapters.add(ParsedChapter(chapters.size, chTitle, textToHtml(txt)))
                        } else if (name.endsWith(".html", true) || name.endsWith(".htm", true)) {
                            val html = decodeTextBytes(zis.readBytes())
                            val chTitle = extractHtmlTitle(html).ifEmpty { name.substringAfterLast('/').substringBeforeLast('.') }
                            chapters.add(ParsedChapter(chapters.size, chTitle, extractBodyHtml(html)))
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return if (chapters.isNotEmpty()) {
            ParsedBook(guessTitleFromPath(filePath), "ZIP", "ZIP", chapters)
        } else {
            ParsedBook(
                guessTitleFromPath(filePath),
                "ZIP",
                "ZIP",
                listOf(ParsedChapter(0, "Không có nội dung", "<p>Tệp ZIP không chứa tệp .txt hoặc .html nào.</p>"))
            )
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================
    private fun extractBodyHtml(rawHtml: String): String {
        var body = rawHtml
        val bodyMatch = Regex("(?is)<body[^>]*>(.*?)</body>").find(rawHtml)
        if (bodyMatch != null) {
            body = bodyMatch.groupValues[1]
        }
        body = body.replace(Regex("(?is)<script.*?</script>"), "")
        body = body.replace(Regex("(?is)<style.*?</style>"), "")
        body = body.replace(Regex("(?is)<svg.*?</svg>"), "")
        return body.trim()
    }

    private fun extractHtmlTitle(rawHtml: String): String {
        val hMatch = Regex("(?is)<h[12][^>]*>(.*?)</h[12]>").find(rawHtml)
        if (hMatch != null) {
            val t = hMatch.groupValues[1].replace(Regex("<[^>]*>"), "").trim()
            if (t.isNotEmpty()) return t
        }
        val tMatch = Regex("(?is)<title[^>]*>(.*?)</title>").find(rawHtml)
        return tMatch?.groupValues?.get(1)?.replace(Regex("<[^>]*>"), "")?.trim() ?: ""
    }

    private fun guessTitleFromPath(path: String): String {
        val last = path.substringAfterLast('/').substringAfterLast(':')
        return last.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifEmpty { "Sách Offline" }
    }
}
