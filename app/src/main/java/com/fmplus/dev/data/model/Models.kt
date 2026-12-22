package com.fmplus.dev.data.model

import android.os.Environment
import java.io.File
import java.util.Locale

/** Тип файла для подбора иконки и фильтрации категорий. */
enum class FileKind { FOLDER, IMAGE, AUDIO, VIDEO, DOCUMENT, APK, ARCHIVE, CODE, TEXT, OTHER }

data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val isHidden: Boolean = name.startsWith("."),
    val kind: FileKind = FileKinds.of(name, isDirectory)
) {
    val file: File get() = File(path)
    val extension: String get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
}

object FileKinds {
    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg", "ico", "tiff")
    private val audioExt = setOf("mp3", "wav", "ogg", "flac", "aac", "m4a", "opus", "wma", "mid", "midi")
    private val videoExt = setOf("mp4", "mkv", "avi", "mov", "3gp", "webm", "flv", "ts", "m4v", "wmv")
    private val docExt = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf",
        "fb2", "epub", "djvu", "csv", "md", "json", "xml", "yaml", "yml", "ini", "properties", "log"
    )
    private val codeExt = setOf(
        "kt", "kts", "java", "js", "ts", "jsx", "tsx", "html", "htm", "css", "sh", "bash", "zsh",
        "py", "c", "cpp", "h", "hpp", "cs", "go", "rs", "php", "rb", "sql", "gradle", "toml", "bat", "cmd", "ps1"
    )
    private val textExt = setOf("txt", "text", "conf", "cfg", "env", "srt", "nfo", "lst")
    private val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar", "apks", "apkm", "iso")

    fun of(name: String, isDirectory: Boolean): FileKind {
        if (isDirectory) return FileKind.FOLDER
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            in imageExt -> FileKind.IMAGE
            in audioExt -> FileKind.AUDIO
            in videoExt -> FileKind.VIDEO
            "apk", "xapk" -> FileKind.APK
            in archiveExt -> FileKind.ARCHIVE
            in codeExt -> FileKind.CODE
            in textExt -> FileKind.TEXT
            in docExt -> FileKind.DOCUMENT
            else -> FileKind.OTHER
        }
    }

    /** Файлы, которые имеет смысл открывать во встроенном редакторе. */
    fun isEditable(name: String): Boolean {
        val kind = of(name, false)
        return kind == FileKind.CODE || kind == FileKind.TEXT || kind == FileKind.DOCUMENT
    }
}

enum class SortMode(val label: String) {
    NAME_ASC("Имя (А → Я)"),
    NAME_DESC("Имя (Я → А)"),
    DATE_DESC("Дата (новые)"),
    DATE_ASC("Дата (старые)"),
    SIZE_DESC("Размер (большие)"),
    SIZE_ASC("Размер (маленькие)"),
    TYPE_ASC("Тип")
}

/** Категории для плиток главного экрана. */
enum class FileCategory(val title: String) {
    PHOTO("Фото"),
    AUDIO("Аудио"),
    VIDEO("Видео"),
    DOCS("Документы"),
    APPS("Программы"),
    RECENT("Новые файлы");

    fun matches(item: FileItem): Boolean {
        if (item.isDirectory) return false
        return when (this) {
            PHOTO -> item.kind == FileKind.IMAGE
            AUDIO -> item.kind == FileKind.AUDIO
            VIDEO -> item.kind == FileKind.VIDEO
            DOCS -> item.kind == FileKind.DOCUMENT || item.kind == FileKind.TEXT
            APPS -> item.kind == FileKind.APK
            RECENT -> System.currentTimeMillis() - item.lastModified <= 7L * 24 * 3600 * 1000
        }
    }

    companion object {
        fun fromName(name: String?): FileCategory? = values().firstOrNull { it.name == name }
    }
}

data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val trashFile: String,
    val size: Long,
    val deletedAt: Long,
    val isDirectory: Boolean
)

enum class RemoteType(val label: String, val defaultPort: Int, val scheme: String) {
    HTTP("HTTP / HTTPS (индекс, API)", 80, "http"),
    WEBDAV("WebDAV", 80, "http"),
    FTP("FTP", 21, "ftp"),
    FTPS("FTPS (FTP over TLS)", 21, "ftps"),
    SFTP("SFTP (SSH)", 22, "sftp"),
    SMB("SMB / Samba", 445, "smb")
}

data class RemoteProfile(
    val id: String,
    val name: String,
    val type: RemoteType,
    val host: String,
    val port: Int,
    val path: String = "/",
    val username: String = "",
    val password: String = "",
    val anonymous: Boolean = false
)

data class RemoteEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long
)

data class HttpResult(
    val code: Int,
    val message: String,
    val timeMs: Long,
    val headers: List<Pair<String, String>>,
    val body: String,
    val bodySize: Long
)

/** Результат выполнения системной команды (su / Shizuku / sh). */
data class ExecResult(val output: String, val exitCode: Int, val error: String? = null) {
    val ok: Boolean get() = error == null && exitCode == 0
}

data class StorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)

    /** Формат вида «42 ГБ / 64 ГБ» или «3 ГБ / 27,3 ГБ». */
    fun formatPair(): String = "${formatGb(usedBytes)} / ${formatGb(totalBytes)}"

    companion object {
        fun formatGb(bytes: Long): String {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            val s = if (gb < 10.0) String.format(Locale.US, "%.1f", gb) else String.format(Locale.US, "%.0f", gb)
            val clean = s.removeSuffix(".0")
            return clean.replace('.', ',') + " ГБ"
        }
    }
}

/** Основные пути хранилищ устройства. */
object Storages {
    val primaryRoot: String = Environment.getExternalStorageDirectory().absolutePath

    /** Корень съёмной SD-карты (или null, если её нет). */
    fun sdCardRoot(context: android.content.Context): String? {
        return try {
            val dirs = context.getExternalFilesDirs(null)
            if (dirs.size < 2 || dirs[1] == null) return null
            val path = dirs[1]!!.absolutePath
            val idx = path.indexOf("/Android/data/")
            val root = if (idx > 0) path.substring(0, idx) else path
            if (root == primaryRoot) null else root.takeIf { File(it).exists() && it != primaryRoot }
        } catch (_: Throwable) {
            null
        }
    }

    fun systemRoot(): String = "/"
}
