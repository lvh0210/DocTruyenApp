package com.doctruyen.ui.reader

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.IBinder
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.doctruyen.data.local.AppDatabase
import com.doctruyen.data.local.LocalBookParser
import com.doctruyen.data.local.ParsedBook
import com.doctruyen.data.model.BookItem
import com.doctruyen.data.remote.ExtensionEngine
import com.doctruyen.service.TtsPlaybackService
import com.doctruyen.ui.theme.AppColors
import com.doctruyen.ui.web.WebBrowseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReaderActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BOOK_ID = "extra_book_id"
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_FORMAT = "extra_format"
        const val EXTRA_CHAPTER_INDEX = "extra_chapter_index"

        const val EXTRA_BOOK_TITLE = "extra_book_title"
        const val EXTRA_CHAPTER_TITLE = "extra_chapter_title"
        const val EXTRA_CONTENT_HTML = "extra_content_html"
        const val EXTRA_SOURCE_URL = "extra_source_url"
        const val EXTRA_NEXT_URL = "extra_next_url"
        const val EXTRA_PREV_URL = "extra_prev_url"
    }

    private lateinit var rootLayout: LinearLayout
    private lateinit var webView: WebView
    private lateinit var loadingOverlay: ProgressBar
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvProgressInfo: TextView
    private lateinit var btnMenu: Button
    private lateinit var btnToc: Button
    private lateinit var btnTts: Button
    private lateinit var btnSpeed: Button
    private lateinit var btnPrev: Button
    private lateinit var btnNext: Button
    private lateinit var btnTheme: Button
    private lateinit var btnFontDec: Button
    private lateinit var btnFontInc: Button

    private var isControlsVisible = true
    private var fontSizeSp = 18
    private var currentTheme = "dark" // dark, sepia, light
    private var ttsSpeed = 1.0f

    // Book state
    private var bookId: Long = 0L
    private var filePath = ""
    private var bookFormat = ""
    private var bookTitle = "DocTruyen"
    private var chapterTitle = "Chương 1"
    private var contentHtml = ""
    private var nextUrl = ""
    private var prevUrl = ""
    private var sourceUrl = ""

    // Offline chapters state
    private var parsedBook: ParsedBook? = null
    private var currentChapterIndex = 0
    private val isOfflineMode: Boolean get() = filePath.isNotEmpty()

    private var ttsService: TtsPlaybackService? = null
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as TtsPlaybackService.LocalBinder
            ttsService = binder.getService()
            isBound = true
            ttsService?.setSpeechRate(ttsSpeed)
            ttsService?.onChapterComplete = {
                runOnUiThread { loadNextChapter() }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            ttsService = null
            isBound = false
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        bookId = intent.getLongExtra(EXTRA_BOOK_ID, 0L)
        filePath = intent.getStringExtra(EXTRA_FILE_PATH) ?: ""
        bookFormat = intent.getStringExtra(EXTRA_FORMAT) ?: ""
        currentChapterIndex = intent.getIntExtra(EXTRA_CHAPTER_INDEX, 0).coerceAtLeast(0)

        bookTitle = intent.getStringExtra(EXTRA_BOOK_TITLE) ?: "DocTruyen"
        chapterTitle = intent.getStringExtra(EXTRA_CHAPTER_TITLE) ?: "Đang tải..."
        contentHtml = intent.getStringExtra(EXTRA_CONTENT_HTML) ?: ""
        nextUrl = intent.getStringExtra(EXTRA_NEXT_URL) ?: ""
        prevUrl = intent.getStringExtra(EXTRA_PREV_URL) ?: ""
        sourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL) ?: ""

        val prefs = getSharedPreferences("reader_prefs", Context.MODE_PRIVATE)
        fontSizeSp = prefs.getInt("key_font_size", 18)
        currentTheme = prefs.getString("key_theme", "dark") ?: "dark"
        ttsSpeed = prefs.getFloat("key_tts_speed", 1.0f)

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getThemeBgColor())
        }

        // 1. Top Bar
        topBar = createTopBar()
        rootLayout.addView(topBar)

        // 2. Reader Area (WebView + Loading Overlay)
        val readerFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f)
        }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                builtInZoomControls = bookFormat.equals("PDF", ignoreCase = true)
                displayZoomControls = false
            }
            setBackgroundColor(Color.TRANSPARENT)
        }

        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                toggleControls()
                return false
            }
        })
        webView.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false
        }

        loadingOverlay = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER)
        }

        readerFrame.addView(webView)
        readerFrame.addView(loadingOverlay)
        rootLayout.addView(readerFrame)

        // 3. Bottom Bar
        bottomBar = createBottomBar()
        rootLayout.addView(bottomBar)

        setContentView(rootLayout)

        // Bind TTS Service
        val serviceIntent = Intent(this, TtsPlaybackService::class.java)
        bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE)

        // Load content according to mode
        when {
            isOfflineMode -> loadOfflineBook()
            contentHtml.isNotEmpty() -> {
                saveOnlineProgress()
                renderHtmlContent()
            }
            sourceUrl.isNotEmpty() -> loadOnlineChapterFromUrl(sourceUrl)
            else -> {
                contentHtml = "<p>Không có nội dung để hiển thị.</p>"
                renderHtmlContent()
            }
        }
    }

    private fun loadOfflineBook() {
        loadingOverlay.visibility = View.VISIBLE
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                LocalBookParser.parseBook(this@ReaderActivity, filePath, bookFormat)
            }
            parsedBook = parsed
            if (parsed.title.isNotEmpty() && (bookTitle == "DocTruyen" || bookTitle.isEmpty())) {
                bookTitle = parsed.title
            }
            if (bookFormat.isEmpty()) bookFormat = parsed.format

            if (currentChapterIndex >= parsed.chapters.size) {
                currentChapterIndex = (parsed.chapters.size - 1).coerceAtLeast(0)
            }
            showOfflineChapter(currentChapterIndex)
        }
    }

    private fun showOfflineChapter(index: Int) {
        val book = parsedBook ?: return
        if (book.chapters.isEmpty()) return
        currentChapterIndex = index.coerceIn(0, book.chapters.size - 1)
        val chap = book.chapters[currentChapterIndex]
        chapterTitle = chap.title
        tvTitle.text = "$bookTitle • $chapterTitle"
        btnToc.visibility = View.VISIBLE

        val percent = (((currentChapterIndex + 1).toFloat() / book.chapters.size) * 100).toInt().coerceIn(0, 100)
        tvProgressInfo.text = "Chương ${currentChapterIndex + 1}/${book.chapters.size} • $percent%"
        tvProgressInfo.visibility = View.VISIBLE

        if (chap.contentHtml.startsWith("PDF_SECTION:")) {
            loadingOverlay.visibility = View.VISIBLE
            lifecycleScope.launch {
                contentHtml = withContext(Dispatchers.IO) {
                    LocalBookParser.renderPdfSectionHtml(this@ReaderActivity, filePath, chap.contentHtml)
                }
                loadingOverlay.visibility = View.GONE
                renderHtmlContent()
                saveOfflineProgress(book.chapters.size, percent)
            }
        } else {
            loadingOverlay.visibility = View.GONE
            contentHtml = chap.contentHtml
            renderHtmlContent()
            saveOfflineProgress(book.chapters.size, percent)
        }
    }

    private fun loadOnlineChapterFromUrl(targetUrl: String) {
        loadingOverlay.visibility = View.VISIBLE
        lifecycleScope.launch {
            val html = withContext(Dispatchers.IO) { ExtensionEngine.fetchUrlContent(targetUrl) }
            loadingOverlay.visibility = View.GONE
            if (html.isNotEmpty()) {
                val extracted = ExtensionEngine.extractChapterContent(html, targetUrl)
                if (extracted.contentHtml.isNotBlank()) {
                    chapterTitle = extracted.title.ifEmpty { chapterTitle }
                    contentHtml = extracted.contentHtml
                    sourceUrl = targetUrl
                    nextUrl = extracted.nextUrl
                    prevUrl = extracted.prevUrl
                    tvTitle.text = "$bookTitle • $chapterTitle"
                    renderHtmlContent()
                    saveOnlineProgress()
                    return@launch
                }
            }
            // Fallback to WebBrowseActivity if direct fetch was blocked (e.g., Cloudflare)
            Toast.makeText(this@ReaderActivity, "Đang mở qua trình duyệt Web...", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this@ReaderActivity, WebBrowseActivity::class.java).apply {
                putExtra(WebBrowseActivity.EXTRA_URL, targetUrl)
            })
            finish()
        }
    }

    private fun createTopBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(getThemeSurfaceColor())

            btnMenu = Button(this@ReaderActivity).apply {
                text = "🏠 Menu"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#38BDF8"))
                background = AppColors.pillBackground(Color.parseColor("#1E293B"), Color.parseColor("#334155"), dp(1), dp(18).toFloat())
                setPadding(dp(10), dp(4), dp(10), dp(4))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                    rightMargin = dp(8)
                }
                setOnClickListener { finish() }
            }
            addView(btnMenu)

            val titleCol = LinearLayout(this@ReaderActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f)
            }

            tvTitle = TextView(this@ReaderActivity).apply {
                text = "$bookTitle • $chapterTitle"
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(getThemeTextColor())
                isSingleLine = true
            }
            titleCol.addView(tvTitle)

            tvProgressInfo = TextView(this@ReaderActivity).apply {
                text = ""
                textSize = 11f
                setTextColor(AppColors.ACCENT_BLUE_LIGHT)
                visibility = View.GONE
            }
            titleCol.addView(tvProgressInfo)
            addView(titleCol)

            btnToc = Button(this@ReaderActivity).apply {
                text = "📑 Mục lục"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(getThemeTextColor())
                background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
                setPadding(dp(10), dp(4), dp(10), dp(4))
                visibility = if (isOfflineMode) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                    leftMargin = dp(6)
                }
                setOnClickListener { showTableOfContents() }
            }
            addView(btnToc)
        }
    }

    private fun createBottomBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(getThemeSurfaceColor())

            // Row 1: Prev, TTS, Next
            val row1 = LinearLayout(this@ReaderActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

                btnPrev = Button(this@ReaderActivity).apply {
                    text = "« Trước"
                    textSize = 13f
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(40), 1.0f).apply { rightMargin = dp(6) }
                    setOnClickListener { loadPrevChapter() }
                }
                addView(btnPrev)

                btnTts = Button(this@ReaderActivity).apply {
                    text = "▶ Đọc TTS"
                    textSize = 13.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    background = AppColors.pillBackground(AppColors.ACCENT_BLUE, 0, 0, dp(18).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(40), 1.3f).apply { rightMargin = dp(6) }
                    setOnClickListener { toggleTts() }
                }
                addView(btnTts)

                btnNext = Button(this@ReaderActivity).apply {
                    text = "Sau »"
                    textSize = 13f
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(40), 1.0f)
                    setOnClickListener { loadNextChapter() }
                }
                addView(btnNext)
            }
            addView(row1)

            // Row 2: Theme, Speed, Font-, Font+
            val row2 = LinearLayout(this@ReaderActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }

                btnTheme = Button(this@ReaderActivity).apply {
                    text = "🎨 Nền"
                    textSize = 12f
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.0f).apply { rightMargin = dp(6) }
                    setOnClickListener { cycleTheme() }
                }
                addView(btnTheme)

                btnSpeed = Button(this@ReaderActivity).apply {
                    text = "🔊 ${ttsSpeed}x"
                    textSize = 12f
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.9f).apply { rightMargin = dp(6) }
                    setOnClickListener { cycleTtsSpeed() }
                }
                addView(btnSpeed)

                btnFontDec = Button(this@ReaderActivity).apply {
                    text = "A-"
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.75f).apply { rightMargin = dp(6) }
                    setOnClickListener { changeFontSize(-2) }
                }
                addView(btnFontDec)

                btnFontInc = Button(this@ReaderActivity).apply {
                    text = "A+"
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(getThemeTextColor())
                    background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.75f)
                    setOnClickListener { changeFontSize(+2) }
                }
                addView(btnFontInc)
            }
            addView(row2)
        }
    }

    private fun showTableOfContents() {
        val book = parsedBook ?: return
        if (book.chapters.isEmpty()) return
        val titles = book.chapters.mapIndexed { idx, ch ->
            val prefix = if (idx == currentChapterIndex) "▶ " else ""
            "$prefix${idx + 1}. ${ch.title}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("📑 Mục lục (${book.chapters.size} chương)")
            .setSingleChoiceItems(titles, currentChapterIndex) { dialog, which ->
                dialog.dismiss()
                showOfflineChapter(which)
                if (ttsService?.isCurrentlyPlaying() == true) {
                    ttsService?.startSpeaking(contentHtml, chapterTitle, bookTitle)
                }
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun renderHtmlContent() {
        val bgHex = when (currentTheme) {
            "light" -> "#FFFFFF"
            "sepia" -> "#FBF0D9"
            else -> "#0A0D14"
        }
        val textHex = when (currentTheme) {
            "light" -> "#0F172A"
            "sepia" -> "#3E2723"
            else -> "#E2E8F0"
        }

        val fullHtml = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0">
                <style>
                    body {
                        background-color: $bgHex;
                        color: $textHex;
                        font-family: -apple-system, Roboto, sans-serif;
                        font-size: ${fontSizeSp}px;
                        line-height: 1.8;
                        padding: 16px;
                        margin: 0;
                        word-wrap: break-word;
                    }
                    h2 {
                        font-size: ${fontSizeSp + 4}px;
                        color: #38BDF8;
                        margin-bottom: 20px;
                        border-bottom: 1px solid #334155;
                        padding-bottom: 8px;
                    }
                    p {
                        margin-bottom: 14px;
                        text-indent: 1.2em;
                    }
                    img {
                        max-width: 100%;
                        height: auto;
                    }
                </style>
            </head>
            <body>
                <h2>$chapterTitle</h2>
                $contentHtml
                <div style="height: 60px;"></div>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL("file:///android_asset/reader/", fullHtml, "text/html", "UTF-8", null)
        webView.scrollTo(0, 0)
    }

    private fun toggleControls() {
        isControlsVisible = !isControlsVisible
        val vis = if (isControlsVisible) View.VISIBLE else View.GONE
        topBar.visibility = vis
        bottomBar.visibility = vis
    }

    private fun toggleTts() {
        ttsService?.let { service ->
            if (service.isCurrentlyPlaying()) {
                service.pauseSpeaking()
                btnTts.text = "▶ Đọc TTS"
            } else {
                service.startSpeaking(contentHtml, chapterTitle, bookTitle)
                btnTts.text = "⏸ Tạm Dừng"
            }
        } ?: run {
            Toast.makeText(this, "Đang khởi tạo TTS, vui lòng thử lại...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleTtsSpeed() {
        ttsSpeed = when {
            ttsSpeed < 1.2f -> 1.25f
            ttsSpeed < 1.45f -> 1.5f
            ttsSpeed < 1.9f -> 2.0f
            else -> 1.0f
        }
        getSharedPreferences("reader_prefs", Context.MODE_PRIVATE)
            .edit().putFloat("key_tts_speed", ttsSpeed).apply()
        ttsService?.setSpeechRate(ttsSpeed)
        btnSpeed.text = "🔊 ${ttsSpeed}x"
    }

    private fun loadNextChapter() {
        if (isOfflineMode) {
            val book = parsedBook ?: return
            if (currentChapterIndex + 1 < book.chapters.size) {
                showOfflineChapter(currentChapterIndex + 1)
                if (ttsService?.isCurrentlyPlaying() == true) {
                    ttsService?.startSpeaking(contentHtml, chapterTitle, bookTitle)
                }
            } else {
                Toast.makeText(this, "Đã tới chương cuối cùng!", Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (nextUrl.isNotEmpty()) {
            loadingOverlay.visibility = View.VISIBLE
            lifecycleScope.launch {
                val html = withContext(Dispatchers.IO) { ExtensionEngine.fetchUrlContent(nextUrl) }
                loadingOverlay.visibility = View.GONE
                if (html.isNotEmpty()) {
                    val extracted = ExtensionEngine.extractChapterContent(html, nextUrl)
                    chapterTitle = extracted.title.ifEmpty { "Chương tiếp" }
                    contentHtml = extracted.contentHtml
                    sourceUrl = nextUrl
                    nextUrl = extracted.nextUrl
                    prevUrl = extracted.prevUrl

                    tvTitle.text = "$bookTitle • $chapterTitle"
                    renderHtmlContent()
                    saveOnlineProgress()

                    if (ttsService?.isCurrentlyPlaying() == true) {
                        ttsService?.startSpeaking(contentHtml, chapterTitle, bookTitle)
                    }
                } else {
                    Toast.makeText(this@ReaderActivity, "Không thể tải chương tiếp theo", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(this, "Đã tới chương mới nhất!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadPrevChapter() {
        if (isOfflineMode) {
            if (currentChapterIndex > 0) {
                showOfflineChapter(currentChapterIndex - 1)
                if (ttsService?.isCurrentlyPlaying() == true) {
                    ttsService?.startSpeaking(contentHtml, chapterTitle, bookTitle)
                }
            } else {
                Toast.makeText(this, "Đã ở chương đầu tiên!", Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (prevUrl.isNotEmpty()) {
            loadingOverlay.visibility = View.VISIBLE
            lifecycleScope.launch {
                val html = withContext(Dispatchers.IO) { ExtensionEngine.fetchUrlContent(prevUrl) }
                loadingOverlay.visibility = View.GONE
                if (html.isNotEmpty()) {
                    val extracted = ExtensionEngine.extractChapterContent(html, prevUrl)
                    chapterTitle = extracted.title.ifEmpty { "Chương trước" }
                    contentHtml = extracted.contentHtml
                    sourceUrl = prevUrl
                    nextUrl = extracted.nextUrl
                    prevUrl = extracted.prevUrl

                    tvTitle.text = "$bookTitle • $chapterTitle"
                    renderHtmlContent()
                    saveOnlineProgress()
                } else {
                    Toast.makeText(this@ReaderActivity, "Không thể tải chương trước", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(this, "Đã tới chương đầu tiên!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleTheme() {
        currentTheme = when (currentTheme) {
            "dark" -> "sepia"
            "sepia" -> "light"
            else -> "dark"
        }
        getSharedPreferences("reader_prefs", Context.MODE_PRIVATE)
            .edit().putString("key_theme", currentTheme).apply()
        applyThemeToChrome()
        renderHtmlContent()
    }

    private fun applyThemeToChrome() {
        rootLayout.setBackgroundColor(getThemeBgColor())
        topBar.setBackgroundColor(getThemeSurfaceColor())
        bottomBar.setBackgroundColor(getThemeSurfaceColor())
        tvTitle.setTextColor(getThemeTextColor())
        val elevated = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
        val elevatedSmall = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
        btnPrev.setTextColor(getThemeTextColor())
        btnPrev.background = elevated
        btnNext.setTextColor(getThemeTextColor())
        btnNext.background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
        btnToc.setTextColor(getThemeTextColor())
        btnToc.background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(18).toFloat())
        btnTheme.setTextColor(getThemeTextColor())
        btnTheme.background = elevatedSmall
        btnSpeed.setTextColor(getThemeTextColor())
        btnSpeed.background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
        btnFontDec.setTextColor(getThemeTextColor())
        btnFontDec.background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
        btnFontInc.setTextColor(getThemeTextColor())
        btnFontInc.background = AppColors.pillBackground(getThemeElevatedColor(), 0, 0, dp(16).toFloat())
    }

    private fun changeFontSize(delta: Int) {
        fontSizeSp = (fontSizeSp + delta).coerceIn(12, 32)
        getSharedPreferences("reader_prefs", Context.MODE_PRIVATE)
            .edit().putInt("key_font_size", fontSizeSp).apply()
        renderHtmlContent()
    }

    private fun saveOfflineProgress(totalChapters: Int, percent: Int) {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getInstance(this@ReaderActivity)
            if (bookId > 0) {
                db.updateProgress(bookId, currentChapterIndex, chapterTitle, percent)
            } else {
                val book = BookItem(
                    title = bookTitle,
                    author = parsedBook?.author ?: "Tệp Máy",
                    filePath = filePath,
                    format = bookFormat.ifEmpty { "TXT" },
                    totalChapters = totalChapters,
                    currentChapterIndex = currentChapterIndex,
                    currentChapterTitle = chapterTitle,
                    progressPercent = percent,
                    isOnline = false,
                    lastReadTime = System.currentTimeMillis()
                )
                bookId = db.insertOrUpdateBook(book)
            }
        }
    }

    private fun saveOnlineProgress() {
        if (sourceUrl.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getInstance(this@ReaderActivity)
            val book = BookItem(
                id = bookId,
                title = bookTitle,
                author = "Online",
                format = "WEB",
                currentChapterTitle = chapterTitle,
                sourceUrl = sourceUrl,
                isOnline = true,
                lastReadTime = System.currentTimeMillis()
            )
            val id = db.insertOrUpdateBook(book)
            if (bookId <= 0) bookId = id
        }
    }

    private fun getThemeBgColor() = when (currentTheme) {
        "light" -> AppColors.LIGHT_BG
        "sepia" -> Color.parseColor("#F5E6C8")
        else -> AppColors.DARK_BG
    }

    private fun getThemeSurfaceColor() = when (currentTheme) {
        "light" -> AppColors.LIGHT_SURFACE
        "sepia" -> Color.parseColor("#EED9B3")
        else -> AppColors.DARK_SURFACE
    }

    private fun getThemeElevatedColor() = when (currentTheme) {
        "light" -> AppColors.LIGHT_SURFACE_ELEVATED
        "sepia" -> Color.parseColor("#E4CC9F")
        else -> AppColors.DARK_SURFACE_ELEVATED
    }

    private fun getThemeTextColor() = when (currentTheme) {
        "light" -> AppColors.LIGHT_TEXT_PRIMARY
        "sepia" -> Color.parseColor("#3E2723")
        else -> AppColors.DARK_TEXT_PRIMARY
    }

    private fun dp(dpValue: Int): Int {
        return (dpValue * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
        super.onDestroy()
    }
}
