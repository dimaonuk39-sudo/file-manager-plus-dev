package com.fmplus.dev.data.file

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.webkit.MimeTypeMap
import com.fmplus.dev.data.model.FileCategory
import com.fmplus.dev.data.model.FileItem
import com.fmplus.dev.data.model.FileKind
import com.fmplus.dev.data.model.FileKinds
import com.fmplus.dev.data.model.SortMode
import com.fmplus.dev.data.model.StorageInfo
import com.fmplus.dev.data.model.Storages
import com.fmplus.dev.data.root.RootManager
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Локальные файловые операции (java.io.File + Storage Access / root-fallback).
 * Все методы блокирующие — вызывать с Dispatchers.IO.
 */
object FileRepository {

    /** Включается из настроек: разрешить резервное выполнение операций через su. */
    @Volatile
    var rootEnabled: Boolean = false

    private val hiddenSystemNames = setOf(
        "lost+found", "LOST.DIR", "Android", "System Volume Information", "\$RECYCLE.BIN", ".android_secure"
    )

    // ---------------------------------------------------------------- листинг

    fun toItem(f: File): FileItem = FileItem(
        path = f.absolutePath,
        name = f.name.ifEmpty { f.absolutePath },
        isDirectory = f.isDirectory,
        size = if (f.isDirectory) 0L else f.length(),
        lastModified = f.lastModified(),
        isHidden = f.name.startsWith(".")
    )

    fun list(dir: File, showHidden: Boolean, showSystem: Boolean): List<FileItem> {
        val files = dir.listFiles() ?: return emptyList()
        val out = ArrayList<FileItem>(files.size)
        for (f in files) {
            val name = f.name
            if (name.isEmpty()) continue
            val hidden = name.startsWith(".")
            if (hidden) {
                if (!(showHidden || showSystem)) continue
            } else if (name in hiddenSystemNames && !showSystem) continue
            val isDir = f.isDirectory
            out.add(
                FileItem(
                    path = f.absolutePath,
                    name = name,
                    isDirectory = isDir,
                    size = if (isDir) 0L else f.length(),
                    lastModified = f.lastModified(),
                    isHidden = hidden,
                    kind = if (isDir) FileKind.FOLDER else FileKinds.of(name, false)
                )
            )
        }
        return out
    }

    private fun visible(item: FileItem, showHidden: Boolean, showSystem: Boolean): Boolean = when {
        item.name.startsWith(".") -> showHidden || showSystem
        item.name in hiddenSystemNames -> showSystem
        else -> true
    }

    fun sort(items: List<FileItem>, mode: SortMode): List<FileItem> {
        val comparator: Comparator<FileItem> = when (mode) {
            SortMode.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.DATE_DESC -> compareByDescending { it.lastModified }
            SortMode.DATE_ASC -> compareBy { it.lastModified }
            SortMode.SIZE_DESC -> compareByDescending { it.size }
            SortMode.SIZE_ASC -> compareBy { it.size }
            SortMode.TYPE_ASC -> compareBy<FileItem> { it.kind.ordinal }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        // Папки всегда идут первыми
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(comparator))
    }

    // ------------------------------------------------------------- хранилища

    fun storageInfo(path: String): StorageInfo? = try {
        val stat = StatFs(path)
        StorageInfo(totalBytes = stat.blockCountLong * stat.blockSizeLong, freeBytes = stat.availableBlocksLong * stat.blockSizeLong)
    } catch (_: Throwable) {
        null
    }

    fun primaryStorageInfo(): StorageInfo? = storageInfo(Storages.primaryRoot)

    fun sdCardInfo(context: Context): StorageInfo? = Storages.sdCardRoot(context)?.let { storageInfo(it) }

    fun sdCardRoot(context: Context): String? = Storages.sdCardRoot(context)

    // ------------------------------------------------------------ поиск/скан

    /**
     * Обходит дерево каталогов в ширину, не заходя в служебные и скрытые папки.
     * Возвращает плоский список найденных файлов (лимит protectedLimit).
     */
    private fun walk(
        roots: List<File>,
        showHidden: Boolean,
        showSystem: Boolean,
        maxFiles: Int = 500,
        onItem: (FileItem, File) -> Boolean
    ): List<FileItem> {
        val result = ArrayList<FileItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        roots.forEach { queue.add(it to 0) }
        var visited = 0
        // Служебные каталоги, обход которых только замедляет скан (Android/ целиком: data, obb, media и т.д.)
        val skipDirsLower = setOf(
            "android", "lost+found", "lost.dir", "\$recycle.bin", "system volume information", ".android_secure", ".thumbnails", ".trash"
        )
        while (queue.isNotEmpty() && visited < 25000 && result.size < maxFiles) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (f in children) {
                visited++
                val name = f.name
                if (name.isEmpty()) continue
                val hidden = name.startsWith(".")
                if (hidden) {
                    if (!(showHidden || showSystem)) continue
                } else if (name in hiddenSystemNames && !showSystem) continue
                if (f.isDirectory) {
                    if (depth < 10 && !hidden && name.lowercase(Locale.ROOT) !in skipDirsLower) {
                        queue.add(f to depth + 1)
                    }
                } else {
                    val item = FileItem(
                        path = f.absolutePath,
                        name = name,
                        isDirectory = false,
                        size = f.length(),
                        lastModified = f.lastModified(),
                        isHidden = hidden
                    )
                    if (onItem(item, f)) result.add(item)
                }
            }
        }
        return result
    }

    fun search(
        root: File,
        query: String,
        showHidden: Boolean,
        showSystem: Boolean
    ): List<FileItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        return walk(listOf(root), showHidden, showSystem, maxFiles = 300) { item, _ ->
            val matches = item.name.lowercase(Locale.ROOT).contains(q)
            matches
        }
    }

    /** Быстрый скан медиафайлов через MediaStore (фото/аудио/видео). */
    fun scanMediaStore(context: Context, category: FileCategory, showHidden: Boolean): List<FileItem> {
        val (uri, kind) = when (category) {
            FileCategory.PHOTO -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI to FileKind.IMAGE
            FileCategory.AUDIO -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to FileKind.AUDIO
            FileCategory.VIDEO -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI to FileKind.VIDEO
            else -> return emptyList()
        }
        val projection = arrayOf(
            android.provider.MediaStore.MediaColumns.DATA,
            android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
            android.provider.MediaStore.MediaColumns.SIZE,
            android.provider.MediaStore.MediaColumns.DATE_MODIFIED
        )
        val result = ArrayList<FileItem>()
        try {
            context.contentResolver.query(
                uri, projection, null, null, "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { c ->
                while (c.moveToNext() && result.size < 500) {
                    val path = c.getString(0) ?: continue
                    val f = File(path)
                    if (!f.exists()) continue
                    val name = c.getString(1) ?: f.name
                    if (name.startsWith(".") && !showHidden) continue
                    result.add(
                        FileItem(
                            path = path,
                            name = name,
                            isDirectory = false,
                            size = c.getLong(2),
                            lastModified = c.getLong(3) * 1000L,
                            isHidden = name.startsWith("."),
                            kind = kind
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return result
    }

    /**
     * Быстрый скан любых файлов (документы, программы, новые файлы) через единый индекс MediaStore.Files.
     * Работает за миллисекунды вместо обхода всего дерева каталогов.
     */
    fun scanFilesStore(context: Context, category: FileCategory, showHidden: Boolean): List<FileItem> {
        val uri = android.provider.MediaStore.Files.getContentUri("external")
        val colData = android.provider.MediaStore.Files.FileColumns.DATA
        val colName = android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME
        val colSize = android.provider.MediaStore.Files.FileColumns.SIZE
        val colDate = android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED
        val limit = if (category == FileCategory.RECENT) 200 else 500
        val nowSec = System.currentTimeMillis() / 1000L
        val selection: String?
        val selectionArgs: Array<String>?
        when (category) {
            FileCategory.RECENT -> {
                selection = "$colDate >= ?"
                selectionArgs = arrayOf((nowSec - 7L * 24 * 3600).toString())
            }
            FileCategory.APPS -> {
                selection = "LOWER($colName) LIKE ? OR LOWER($colName) LIKE ?"
                selectionArgs = arrayOf("%.apk", "%.xapk")
            }
            else -> {
                selection = null
                selectionArgs = null
            }
        }
        val result = ArrayList<FileItem>()
        try {
            context.contentResolver.query(
                uri,
                arrayOf(colData, colName, colSize, colDate),
                selection,
                selectionArgs,
                "$colDate DESC"
            )?.use { c ->
                while (c.moveToNext() && result.size < limit) {
                    val path = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".") && !showHidden) continue
                    val kind = FileKinds.of(name, false)
                    val item = FileItem(
                        path = path,
                        name = name,
                        isDirectory = false,
                        size = c.getLong(2),
                        lastModified = c.getLong(3) * 1000L,
                        isHidden = name.startsWith("."),
                        kind = kind
                    )
                    if (category.matches(item)) result.add(item)
                }
            }
        } catch (_: Throwable) {
        }
        return result
    }

    fun scanCategory(
        context: Context,
        category: FileCategory,
        showHidden: Boolean,
        showSystem: Boolean
    ): List<FileItem> {
        if (category == FileCategory.PHOTO || category == FileCategory.AUDIO || category == FileCategory.VIDEO) {
            val viaMediaStore = scanMediaStore(context, category, showHidden)
            if (viaMediaStore.isNotEmpty()) return viaMediaStore
        }
        if (category == FileCategory.DOCS || category == FileCategory.APPS || category == FileCategory.RECENT) {
            val viaFilesStore = scanFilesStore(context, category, showHidden)
            if (viaFilesStore.isNotEmpty()) {
                return if (category == FileCategory.RECENT) viaFilesStore.sortedByDescending { it.lastModified }
                else viaFilesStore.sortedByDescending { it.lastModified }
            }
        }
        val roots = buildList {
            File(Storages.primaryRoot).takeIf { it.exists() }?.let { add(it) }
            Storages.sdCardRoot(context)?.let { File(it) }?.takeIf { it.exists() }?.let { add(it) }
        }
        val found = walk(roots, showHidden, showSystem, maxFiles = if (category == FileCategory.RECENT) 200 else 500) { item, _ ->
            category.matches(item)
        }
        return when (category) {
            FileCategory.RECENT -> found.sortedByDescending { it.lastModified }.take(200)
            else -> found.sortedByDescending { it.lastModified }
        }
    }

    // ------------------------------------------------------------- операции

    private fun validName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && !name.contains('\u0000')

    fun createDir(parent: File, name: String): Result<File> = runCatching {
        require(validName(name)) { "Недопустимое имя папки" }
        val target = File(parent, name)
        if (target.exists()) throw IOException("Папка «$name» уже существует")
        if (!target.mkdirs()) {
            if (!rootEnabled) throw IOException("Не удалось создать папку (нет прав)")
            val res = RootManager.exec("mkdir -p '${escape(target.absolutePath)}'")
            if (!res.ok || !target.exists()) throw IOException(res.error ?: res.output.ifBlank { "Ошибка создания папки" })
        }
        target
    }

    fun createFile(parent: File, name: String): Result<File> = runCatching {
        require(validName(name)) { "Недопустимое имя файла" }
        val target = File(parent, name)
        if (target.exists()) throw IOException("Файл «$name» уже существует")
        try {
            if (!target.createNewFile()) throw IOException("Не удалось создать файл")
        } catch (e: IOException) {
            if (!rootEnabled) throw e
            val res = RootManager.exec("touch '${escape(target.absolutePath)}'")
            if (!res.ok) throw IOException(res.error ?: e.message)
        }
        target
    }

    fun rename(file: File, newName: String): Result<File> = runCatching {
        require(validName(newName)) { "Недопустимое имя" }
        val target = File(file.parentFile, newName)
        if (target.exists() && target.absolutePath != file.absolutePath) throw IOException("«$newName» уже существует")
        if (file.renameTo(target)) return@runCatching target
        if (rootEnabled) {
            val res = RootManager.exec("mv '${escape(file.absolutePath)}' '${escape(target.absolutePath)}'")
            if (res.ok && target.exists()) return@runCatching target
        }
        throw IOException("Не удалось переименовать")
    }

    /** Уникальное имя в каталоге: «file (1).txt». */
    fun uniqueTarget(dir: File, name: String): File {
        var target = File(dir, name)
        if (!target.exists()) return target
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (target.exists()) {
            target = File(dir, "$base ($i)$ext")
            i++
        }
        return target
    }

    fun copy(src: File, destDir: File): Result<File> = runCatching {
        if (!destDir.isDirectory) throw IOException("Целевая папка не существует")
        if (src.isDirectory && destDir.absolutePath.startsWith(src.absolutePath + "/")) {
            throw IOException("Нельзя копировать папку внутрь себя")
        }
        val target = uniqueTarget(destDir, src.name)
        copyRecursive(src, target)
        target
    }

    fun copyRecursive(src: File, dst: File) {
        if (src.isDirectory) {
            if (!dst.mkdirs() && !dst.isDirectory) throw IOException("Не удалось создать ${dst.absolutePath}")
            val children = src.listFiles() ?: emptyArray()
            for (child in children) copyRecursive(child, File(dst, child.name))
        } else {
            src.inputStream().use { input -> dst.outputStream().use { output -> input.copyTo(output) } }
            dst.setLastModified(src.lastModified())
        }
    }

    fun move(src: File, destDir: File): Result<File> = runCatching {
        if (!destDir.isDirectory) throw IOException("Целевая папка не существует")
        if (destDir.absolutePath == src.parentFile?.absolutePath) throw IOException("Элемент уже находится в этой папке")
        if (src.isDirectory && destDir.absolutePath.startsWith(src.absolutePath + "/")) {
            throw IOException("Нельзя переместить папку внутрь себя")
        }
        val target = uniqueTarget(destDir, src.name)
        if (src.renameTo(target)) return@runCatching target
        // Разные тома / нет прав — копируем и удаляем
        copyRecursive(src, target)
        if (!deleteRecursive(src) && rootEnabled) {
            RootManager.exec("rm -rf '${escape(src.absolutePath)}'")
        }
        target
    }

    fun deleteRecursive(file: File): Boolean {
        if (!file.exists()) return true
        if (file.isDirectory) {
            val children = file.listFiles()
            if (children != null) {
                for (c in children) if (!deleteRecursive(c)) return false
            }
            if (file.delete()) return true
        } else {
            if (file.delete()) return true
        }
        if (rootEnabled) {
            val res = RootManager.exec("rm -rf '${escape(file.absolutePath)}'")
            return res.ok && !file.exists()
        }
        return false
    }

    // ------------------------------------------------------------- редактор

    fun readText(file: File, maxBytes: Int = 2 * 1024 * 1024): String {
        val length = file.length()
        if (!file.exists()) throw IOException("Файл не найден")
        if (file.isDirectory) throw IOException("Это папка")
        if (length > maxBytes) throw IOException("Файл слишком большой для редактора (${formatSize(length)})")
        val bytes = file.readBytes()
        return String(bytes, Charsets.UTF_8)
    }

    fun writeText(file: File, text: String): Result<Unit> = runCatching {
        try {
            file.writeText(text, Charsets.UTF_8)
        } catch (e: IOException) {
            if (!rootEnabled) throw IOException("Нет прав на запись: ${e.message}")
            val tmp = File.createTempFile("fmplus_edit_", ".tmp")
            try {
                tmp.writeText(text, Charsets.UTF_8)
                val res = RootManager.exec("cp '${escape(tmp.absolutePath)}' '${escape(file.absolutePath)}' && chmod 644 '${escape(file.absolutePath)}'")
                if (!res.ok) throw IOException(res.error ?: res.output.ifBlank { "Не удалось сохранить через root" })
            } finally {
                tmp.delete()
            }
        }
    }

    // ---------------------------------------------------------- утилиты

    /** Экранирование одинарных кавычек для shell-команд. */
    fun escape(s: String): String = s.replace("'", "'\\''")

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "—"
        val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (idx == 0) "${bytes} ${units[idx]}"
        else String.format(Locale.US, "%.1f", value).replace('.', ',') + " " + units[idx]
    }

    private val dateFormat = ThreadLocal.withInitial { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")) }

    fun formatDate(ms: Long): String {
        if (ms <= 0) return "—"
        return dateFormat.get().format(Date(ms))
    }

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "*/*"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "json" -> "application/json"
            "md" -> "text/markdown"
            "sh" -> "application/x-sh"
            "kt", "kts" -> "text/x-kotlin"
            "log", "conf", "ini", "properties" -> "text/plain"
            else -> "*/*"
        }
    }

    fun exists(path: String): Boolean = File(path).exists()

    fun isExternalStorageManager(context: Context): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true
    }
}
