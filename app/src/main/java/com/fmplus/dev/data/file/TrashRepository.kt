package com.fmplus.dev.data.file

import android.content.Context
import com.fmplus.dev.data.model.TrashItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Корзина: файлы физически переносятся в приватный каталог приложения
 * (external files dir / trash), метаданные хранятся в index.json.
 */
class TrashRepository(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()

    private val trashDir: File
        get() {
            val base = appContext.getExternalFilesDir(null) ?: appContext.filesDir
            return File(base, "trash").apply { if (!exists()) mkdirs() }
        }

    private val indexFile: File get() = File(trashDir, "index.json")

    fun load(): List<TrashItem> = synchronized(lock) {
        val text = try {
            if (indexFile.exists()) indexFile.readText() else "[]"
        } catch (_: Throwable) {
            "[]"
        }
        val list = decode(text).filter { File(trashDir, it.trashFile).exists() }
        if (list.size != decode(text).size) save(list)
        list.sortedByDescending { it.deletedAt }
    }

    /** Перемещает файл или папку в корзину. */
    fun moveToTrash(file: File): Result<TrashItem> = runCatching {
        synchronized(lock) {
            if (!file.exists()) throw IOException("Файл не найден: ${file.absolutePath}")
            if (file.absolutePath.startsWith(trashDir.absolutePath)) throw IOException("Элемент уже в корзине")
            val id = "${System.currentTimeMillis()}_${System.nanoTime()}"
            val storedName = "${id}_${file.name}"
            val stored = File(trashDir, storedName)
            val isDir = file.isDirectory
            val size = if (isDir) directorySize(file) else file.length()
            if (!file.renameTo(stored)) {
                // Другая файловая система или нет прав на rename — копируем и удаляем
                FileRepository.copyRecursive(file, stored)
                if (!FileRepository.deleteRecursive(file)) {
                    FileRepository.copyRecursive(stored, file)
                    deleteQuietly(stored)
                    throw IOException("Не удалось удалить исходный файл")
                }
            }
            val item = TrashItem(
                id = id,
                name = file.name,
                originalPath = file.absolutePath,
                trashFile = storedName,
                size = size,
                deletedAt = System.currentTimeMillis(),
                isDirectory = isDir
            )
            val list = loadInternal().toMutableList()
            list.add(item)
            save(list)
            item
        }
    }

    /** Восстанавливает элемент по исходному пути (при конфликте — с новым именем). */
    fun restore(item: TrashItem): Result<File> = runCatching {
        synchronized(lock) {
            val stored = File(trashDir, item.trashFile)
            if (!stored.exists()) throw IOException("Файл в корзине не найден")
            val original = File(item.originalPath)
            val parent = original.parentFile ?: throw IOException("Некорректный исходный путь")
            if (!parent.exists() && !parent.mkdirs()) throw IOException("Не удалось создать папку ${parent.absolutePath}")
            val target = if (original.exists()) FileRepository.uniqueTarget(parent, original.name) else original
            if (!stored.renameTo(target)) {
                FileRepository.copyRecursive(stored, target)
                deleteQuietly(stored)
            }
            val list = loadInternal().toMutableList()
            list.removeAll { it.id == item.id }
            save(list)
            target
        }
    }

    fun deleteForever(item: TrashItem): Result<Unit> = runCatching {
        synchronized(lock) {
            val stored = File(trashDir, item.trashFile)
            if (stored.exists() && !FileRepository.deleteRecursive(stored)) {
                throw IOException("Не удалось удалить «${item.name}»")
            }
            val list = loadInternal().toMutableList()
            list.removeAll { it.id == item.id }
            save(list)
        }
    }

    fun empty(): Result<Int> = runCatching {
        synchronized(lock) {
            val list = loadInternal()
            var count = 0
            for (item in list) {
                val stored = File(trashDir, item.trashFile)
                if (stored.exists() && FileRepository.deleteRecursive(stored)) count++
            }
            save(emptyList())
            count
        }
    }

    fun totalSize(): Long = load().sumOf { it.size }

    // ------------------------------------------------------------- внутреннее

    private fun loadInternal(): List<TrashItem> {
        val text = try {
            if (indexFile.exists()) indexFile.readText() else "[]"
        } catch (_: Throwable) {
            "[]"
        }
        return decode(text).filter { File(trashDir, it.trashFile).exists() }
    }

    private fun save(items: List<TrashItem>) {
        try {
            indexFile.writeText(encode(items))
        } catch (_: Throwable) {
        }
    }

    private fun directorySize(dir: File): Long = try {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Throwable) {
        0L
    }

    private fun deleteQuietly(f: File) {
        try {
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun encode(items: List<TrashItem>): String {
            val arr = JSONArray()
            items.forEach { t ->
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("name", t.name)
                        .put("originalPath", t.originalPath)
                        .put("trashFile", t.trashFile)
                        .put("size", t.size)
                        .put("deletedAt", t.deletedAt)
                        .put("isDirectory", t.isDirectory)
                )
            }
            return arr.toString()
        }

        fun decode(json: String): List<TrashItem> = try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                TrashItem(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    originalPath = o.optString("originalPath"),
                    trashFile = o.optString("trashFile"),
                    size = o.optLong("size"),
                    deletedAt = o.optLong("deletedAt"),
                    isDirectory = o.optBoolean("isDirectory")
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
