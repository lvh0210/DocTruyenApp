package com.doctruyen.data.local

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.doctruyen.data.model.BookItem
import java.io.File
import java.util.Locale

object BookScanner {
    private val SUPPORTED_EXTENSIONS = setOf("epub", "txt", "pdf", "zip", "html", "htm", "fb2")

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun scanDownloads(context: Context): List<BookItem> {
        val booksMap = LinkedHashMap<String, BookItem>()

        // 1. Direct filesystem scan (works fully when All Files Access / READ_EXTERNAL_STORAGE is granted)
        val candidateDirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            File("/storage/emulated/0/Download"),
            File("/storage/emulated/0/Downloads"),
            context.getExternalFilesDir(null)
        )

        val visitedDirs = HashSet<String>()
        for (dir in candidateDirs) {
            val canonical = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
            if (canonical in visitedDirs) continue
            visitedDirs.add(canonical)
            if (dir.exists() && dir.canRead()) {
                scanDirectory(dir, booksMap, 0, 4)
            }
        }

        // 2. MediaStore fallback/complement (helps on Android 10+ even before All Files Access)
        scanMediaStore(context, booksMap)

        return booksMap.values.sortedByDescending { it.lastReadTime }
    }

    private fun scanDirectory(
        dir: File,
        result: MutableMap<String, BookItem>,
        currentDepth: Int,
        maxDepth: Int
    ) {
        if (currentDepth > maxDepth || !dir.canRead()) return
        val files = dir.listFiles() ?: return

        for (file in files) {
            if (file.isDirectory) {
                if (!file.name.startsWith(".")) {
                    scanDirectory(file, result, currentDepth + 1, maxDepth)
                }
            } else if (file.isFile && file.length() > 0) {
                val ext = file.extension.lowercase(Locale.ROOT)
                if (ext in SUPPORTED_EXTENSIONS) {
                    val canonical = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
                    if (canonical !in result) {
                        result[canonical] = createBookItem(
                            fileName = file.name,
                            path = file.absolutePath,
                            ext = ext,
                            lastModified = file.lastModified()
                        )
                    }
                }
            }
        }
    }

    private fun scanMediaStore(context: Context, result: MutableMap<String, BookItem>) {
        try {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.SIZE
            )

            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)

                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) ?: "" else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 1L
                    if (size <= 0) continue

                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext !in SUPPORTED_EXTENSIONS) continue

                    val resolvedPath = if (dataPath.isNotEmpty() && File(dataPath).canRead()) {
                        dataPath
                    } else if (idIdx >= 0) {
                        val id = cursor.getLong(idIdx)
                        android.content.ContentUris.withAppendedId(uri, id).toString()
                    } else continue

                    val key = if (dataPath.isNotEmpty()) {
                        try { File(dataPath).canonicalPath } catch (_: Exception) { resolvedPath }
                    } else resolvedPath

                    if (key !in result) {
                        val modTime = if (modIdx >= 0) cursor.getLong(modIdx) * 1000L else System.currentTimeMillis()
                        result[key] = createBookItem(
                            fileName = name.ifEmpty { File(resolvedPath).name },
                            path = resolvedPath,
                            ext = ext,
                            lastModified = modTime
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun createBookItem(
        fileName: String,
        path: String,
        ext: String,
        lastModified: Long
    ): BookItem {
        val nameWithoutExt = fileName.substringBeforeLast('.')
        val formattedTitle = nameWithoutExt.replace('_', ' ').replace('-', ' ').trim().ifEmpty { fileName }
        return BookItem(
            title = formattedTitle,
            author = "Tệp Máy",
            filePath = path,
            format = ext.uppercase(Locale.ROOT),
            lastReadTime = lastModified
        )
    }
}
