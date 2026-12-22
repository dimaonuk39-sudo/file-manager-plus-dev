package com.fmplus.dev.data.net

import com.fmplus.dev.data.model.RemoteEntry
import com.fmplus.dev.data.model.RemoteProfile
import com.fmplus.dev.data.model.RemoteType
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPSClient
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Properties
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

/** Единый интерфейс удалённого хранилища. Все методы блокирующие. */
interface RemoteClient : Closeable {
    fun list(path: String): List<RemoteEntry>
    fun download(path: String, out: OutputStream)
    fun upload(remotePath: String, input: InputStream)
    fun delete(path: String, isDirectory: Boolean)
    fun mkdir(path: String)
    fun rename(oldPath: String, newPath: String)
}

object RemoteClients {

    fun open(profile: RemoteProfile): RemoteClient = when (profile.type) {
        RemoteType.HTTP, RemoteType.WEBDAV -> HttpRemoteClient(profile)
        RemoteType.FTP -> FtpRemoteClient(profile, ftps = false)
        RemoteType.FTPS -> FtpRemoteClient(profile, ftps = true)
        RemoteType.SFTP -> SftpRemoteClient(profile)
        RemoteType.SMB -> SmbRemoteClient(profile)
    }

    fun childPath(parent: String, name: String): String {
        val p = parent.trimEnd('/')
        return "$p/$name"
    }

    fun parentPath(path: String): String {
        val p = path.trimEnd('/')
        val idx = p.lastIndexOf('/')
        return if (idx <= 0) "/" else p.substring(0, idx)
    }
}

// ============================================================================
// HTTP / HTTPS / WebDAV
// ============================================================================

/**
 * Универсальный HTTP-клиент:
 *  - WebDAV (PROPFIND, MKCOL, MOVE, DELETE, PUT) для серверов с поддержкой DAV;
 *  - обычные веб-серверы и индексы каталогов (парсинг HTML-ссылок);
 *  - API, отдающие список файлов.
 */
class HttpRemoteClient(private val profile: RemoteProfile) : RemoteClient {

    private val scheme: String = when {
        profile.port == 443 || profile.port == 8443 -> "https"
        profile.type == RemoteType.WEBDAV && profile.port == 443 -> "https"
        else -> "http"
    }
    private val origin: String = "$scheme://${profile.host}:${profile.port}"
    private val client = HttpRepository.client
    private var davSupported: Boolean? = null

    private fun url(path: String): String {
        val p = if (path.startsWith("/")) path else "/$path"
        return origin + p
    }

    private fun builder(path: String): Request.Builder {
        val b = Request.Builder().url(url(path)).header("User-Agent", "FileManagerPlus-Dev/1.0")
        if (!profile.anonymous && profile.username.isNotBlank()) {
            b.header("Authorization", Credentials.basic(profile.username, profile.password))
        }
        return b
    }

    override fun list(path: String): List<RemoteEntry> {
        if (profile.type == RemoteType.WEBDAV || davSupported == true) {
            val davEntries = tryPropfind(path)
            if (davEntries != null) {
                davSupported = true
                return davEntries
            }
            if (profile.type == RemoteType.WEBDAV) throw IOException("Сервер не поддерживает WebDAV (PROPFIND)")
        }
        return listHtml(path)
    }

    /** Пытается получить листинг через WebDAV PROPFIND. null — если сервер не WebDAV. */
    private fun tryPropfind(path: String): List<RemoteEntry>? {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        val req = builder(path)
            .header("Depth", "1")
            .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 207) {
                val xml = resp.body?.string().orEmpty()
                val entries = parseMultiStatus(xml)
                davSupported = true
                return entries
            }
            if (resp.code == 401 || resp.code == 403) throw IOException("Доступ запрещён (HTTP ${resp.code}). Проверьте логин/пароль")
            if (resp.code == 404) throw IOException("Каталог не найден (HTTP 404)")
            return null
        }
    }

    private fun parseMultiStatus(xml: String): List<RemoteEntry> {
        val result = ArrayList<RemoteEntry>()
        try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
            val responses = doc.getElementsByTagNameNS("*", "response")
            for (i in 0 until responses.length) {
                val respEl = responses.item(i) as? Element ?: continue
                val hrefEl = firstChild(respEl, "href") ?: continue
                val rawHref = hrefEl.textContent.trim()
                val hrefPath = hrefToPath(rawHref)
                val cleanPath = hrefPath.trimEnd('/').ifEmpty { "/" }
                val name = cleanPath.substringAfterLast('/')
                val isDir = hasDescendant(respEl, "collection")
                val size = firstChild(respEl, "getcontentlength")?.textContent?.trim()?.toLongOrNull() ?: 0L
                val modified = parseHttpDate(firstChild(respEl, "getlastmodified")?.textContent?.trim())
                if (name.isEmpty()) continue // сам каталог
                result.add(RemoteEntry(name = decode(name), path = cleanPath, isDirectory = isDir || rawHref.endsWith("/"), size = size, lastModified = modified))
            }
        } catch (e: Exception) {
            throw IOException("Ошибка разбора ответа WebDAV: ${e.message}")
        }
        return result.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    private fun firstChild(parent: Element, localName: String): Element? {
        val nodes = parent.getElementsByTagNameNS("*", localName)
        return nodes.item(0) as? Element
    }

    private fun hasDescendant(parent: Element, localName: String): Boolean =
        parent.getElementsByTagNameNS("*", localName).length > 0

    private fun hrefToPath(href: String): String {
        var h = href
        if (h.startsWith("http://") || h.startsWith("https://")) {
            h = h.substringAfter("://").substringAfter('/', "")
            h = "/$h"
        }
        return decode(h)
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Throwable) {
        s
    }

    private fun parseHttpDate(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return try {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("GMT")
            fmt.parse(value)?.time ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    private val hrefRegex = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    /** Листинг обычного веб-сервера / индекса каталога по HTML-ссылкам. */
    private fun listHtml(path: String): List<RemoteEntry> {
        val req = builder(path).header("Accept", "text/html,application/xhtml+xml,*/*").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            val html = resp.body?.string().orEmpty()
            val currentPath = if (path.endsWith("/")) path else "$path/"
            val result = LinkedHashMap<String, RemoteEntry>()
            for (m in hrefRegex.findAll(html)) {
                var href = m.groupValues[1].trim().replace("&amp;", "&")
                if (href.isEmpty() || href.startsWith("#") || href.startsWith("?") ||
                    href.startsWith("mailto:", true) || href.startsWith("javascript:", true)
                ) continue
                val isDir = href.endsWith("/")
                if (href.startsWith("http://") || href.startsWith("https://")) {
                    val withoutScheme = href.substringAfter("://")
                    val hostPart = withoutScheme.substringBefore('/')
                    if (!origin.endsWith(hostPart)) continue
                    href = "/" + withoutScheme.substringAfter('/', "")
                }
                val absolute = if (href.startsWith("/")) href else currentPath + href
                val normalized = normalizePath(absolute)
                val clean = normalized.trimEnd('/').ifEmpty { "/" }
                if (clean == currentPath.trimEnd('/').ifEmpty { "/" }) continue
                // Показываем только непосредственных детей текущего каталога
                if (!clean.startsWith(currentPath)) continue
                val remainder = clean.removePrefix(currentPath)
                if (remainder.contains('/')) continue
                val name = decode(remainder)
                if (name.isEmpty() || name == "." || name == "..") continue
                result[clean] = RemoteEntry(
                    name = name,
                    path = clean,
                    isDirectory = isDir,
                    size = 0L,
                    lastModified = 0L
                )
            }
            if (result.isEmpty() && html.isBlank()) throw IOException("Пустой ответ сервера")
            return result.values.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        }
    }

    private fun normalizePath(path: String): String {
        val parts = ArrayList<String>()
        for (seg in path.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(seg)
            }
        }
        return "/" + parts.joinToString("/")
    }

    override fun download(path: String, out: OutputStream) {
        val req = builder(path).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            val body = resp.body ?: throw IOException("Пустой ответ")
            body.byteStream().use { it.copyTo(out) }
        }
    }

    override fun upload(remotePath: String, input: InputStream) {
        val bytes = input.readBytes()
        val req = builder(remotePath)
            .put(bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            davSupported = true
        }
    }

    override fun delete(path: String, isDirectory: Boolean) {
        val req = builder(path).delete().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            davSupported = true
        }
    }

    override fun mkdir(path: String) {
        val target = if (path.endsWith("/")) path else "$path/"
        val req = builder(target).method("MKCOL", null).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            davSupported = true
        }
    }

    override fun rename(oldPath: String, newPath: String) {
        val req = builder(oldPath)
            .header("Destination", url(if (newPath.endsWith("/")) newPath else newPath))
            .method("MOVE", null)
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            davSupported = true
        }
    }

    override fun close() {
        // OkHttpClient общий, закрывать не нужно
    }
}

// ============================================================================
// FTP / FTPS
// ============================================================================

class FtpRemoteClient(private val profile: RemoteProfile, ftps: Boolean) : RemoteClient {

    private val ftp: FTPClient = if (ftps) FTPSClient(false) else FTPClient()

    init {
        val port = if (profile.port <= 0) 21 else profile.port
        try {
            ftp.connectTimeout = 15000
            ftp.defaultTimeout = 15000
            ftp.dataTimeout = java.time.Duration.ofSeconds(30)
            ftp.controlEncoding = "UTF-8"
            ftp.connect(profile.host, port)
            val secure = ftp as? FTPSClient
            if (secure != null) {
                // Явный FTPS (AUTH TLS): согласуем защиту канала до и после логина
                runCatching { secure.execAUTH("TLS") }
                runCatching { secure.execPBSZ(0L) }
                runCatching { secure.execPROT("P") }
            }
            val user = if (profile.anonymous || profile.username.isBlank()) "anonymous" else profile.username
            val pass = if (profile.anonymous) "anonymous@" else profile.password
            if (!ftp.login(user, pass)) {
                val reply = ftp.replyString
                runCatching { ftp.disconnect() }
                throw IOException("Ошибка входа: ${reply.trim().ifBlank { "неверный логин или пароль" }}")
            }
            if (secure != null) {
                runCatching { secure.execPBSZ(0L) }
                runCatching { secure.execPROT("P") }
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
        } catch (e: IOException) {
            runCatching { if (ftp.isConnected) ftp.disconnect() }
            throw e
        }
    }

    override fun list(path: String): List<RemoteEntry> {
        val raw: Array<FTPFile>? = ftp.listFiles(path)
        val files: List<FTPFile> = raw?.toList()
            ?: throw IOException("Не удалось получить список: ${ftp.replyString.trim()}")
        return files.mapNotNull { f ->
            val name = f.name ?: return@mapNotNull null
            if (name == "." || name == "..") return@mapNotNull null
            RemoteEntry(
                name = name,
                path = RemoteClients.childPath(path, name),
                isDirectory = f.isDirectory,
                size = f.size,
                lastModified = f.timestamp?.timeInMillis ?: 0L
            )
        }.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    override fun download(path: String, out: OutputStream) {
        if (!ftp.retrieveFile(path, out)) throw IOException("Не удалось скачать: ${ftp.replyString.trim()}")
    }

    override fun upload(remotePath: String, input: InputStream) {
        if (!ftp.storeFile(remotePath, input)) throw IOException("Не удалось загрузить: ${ftp.replyString.trim()}")
    }

    override fun delete(path: String, isDirectory: Boolean) {
        val ok = if (isDirectory) ftp.removeDirectory(path) else ftp.deleteFile(path)
        if (!ok) throw IOException("Не удалось удалить: ${ftp.replyString.trim()}")
    }

    override fun mkdir(path: String) {
        if (!ftp.makeDirectory(path)) throw IOException("Не удалось создать папку: ${ftp.replyString.trim()}")
    }

    override fun rename(oldPath: String, newPath: String) {
        if (!ftp.rename(oldPath, newPath)) throw IOException("Не удалось переименовать: ${ftp.replyString.trim()}")
    }

    override fun close() {
        runCatching {
            if (ftp.isConnected) {
                ftp.logout()
                ftp.disconnect()
            }
        }
    }
}

// ============================================================================
// SFTP (SSH)
// ============================================================================

class SftpRemoteClient(private val profile: RemoteProfile) : RemoteClient {

    private val session: Session
    private val channel: ChannelSftp

    init {
        try {
            val jsch = JSch()
            val port = if (profile.port <= 0) 22 else profile.port
            val user = if (profile.anonymous || profile.username.isBlank()) "anonymous" else profile.username
            session = jsch.getSession(user, profile.host, port)
            if (!profile.anonymous) session.setPassword(profile.password)
            session.setConfig("StrictHostKeyChecking", "no")
            session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
            session.timeout = 20000
            session.connect(15000)
            channel = session.openChannel("sftp") as ChannelSftp
            channel.connect(15000)
        } catch (e: Exception) {
            throw IOException("SFTP: ${e.message ?: "ошибка подключения"}")
        }
    }

    override fun list(path: String): List<RemoteEntry> {
        val entries = channel.ls(path)
        val result = ArrayList<RemoteEntry>()
        for (e in entries) {
            val name = e.filename ?: continue
            if (name == "." || name == "..") continue
            val attrs = e.attrs
            result.add(
                RemoteEntry(
                    name = name,
                    path = RemoteClients.childPath(path, name),
                    isDirectory = attrs.isDir,
                    size = attrs.getSize(),
                    lastModified = attrs.getMTime().toLong() * 1000L
                )
            )
        }
        return result.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    override fun download(path: String, out: OutputStream) {
        channel.get(path, out)
    }

    override fun upload(remotePath: String, input: InputStream) {
        channel.put(input, remotePath, ChannelSftp.OVERWRITE)
    }

    override fun delete(path: String, isDirectory: Boolean) {
        if (isDirectory) channel.rmdir(path) else channel.rm(path)
    }

    override fun mkdir(path: String) {
        channel.mkdir(path)
    }

    override fun rename(oldPath: String, newPath: String) {
        channel.rename(oldPath, newPath)
    }

    override fun close() {
        runCatching { if (channel.isConnected) channel.disconnect() }
        runCatching { if (session.isConnected) session.disconnect() }
    }
}

// ============================================================================
// SMB / Samba (jcifs-ng)
// ============================================================================

class SmbRemoteClient(private val profile: RemoteProfile) : RemoteClient {

    private val ctx: CIFSContext
    private val base: String

    init {
        val port = if (profile.port <= 0) 445 else profile.port
        base = if (port == 445) "smb://${profile.host}" else "smb://${profile.host}:$port"
        ctx = try {
            val props = Properties()
            props.setProperty("jcifs.smb.client.minVersion", "SMB202")
            props.setProperty("jcifs.smb.client.maxVersion", "SMB311")
            props.setProperty("jcifs.smb.client.responseTimeout", "20000")
            props.setProperty("jcifs.smb.client.connTimeout", "15000")
            val baseCtx: CIFSContext = BaseContext(PropertyConfiguration(props))
            if (profile.anonymous) {
                baseCtx.withAnonymousCredentials()
            } else {
                val user = profile.username.ifBlank { "guest" }
                baseCtx.withCredentials(NtlmPasswordAuthenticator("", user, profile.password))
            }
        } catch (e: Exception) {
            throw IOException("SMB: ${e.message ?: "ошибка инициализации"}")
        }
    }

    private fun url(path: String): String {
        val p = if (path.startsWith("/")) path else "/$path"
        return base + p.replace(" ", "%20").replace("#", "%23")
    }

    override fun list(path: String): List<RemoteEntry> {
        val smb = SmbFile(url(path), ctx)
        val files = smb.listFiles()
        return files.asSequence().mapNotNull { f ->
            val name = f.name.trimEnd('/')
            if (name.isEmpty()) return@mapNotNull null
            RemoteEntry(
                name = name,
                path = RemoteClients.childPath(path, name),
                isDirectory = f.isDirectory,
                size = if (f.isDirectory) 0L else f.length(),
                lastModified = f.lastModified()
            )
        }.toList().sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    override fun download(path: String, out: OutputStream) {
        val f = SmbFile(url(path), ctx)
        try {
            f.inputStream.use { it.copyTo(out) }
        } finally {
            runCatching { f.close() }
        }
    }

    override fun upload(remotePath: String, input: InputStream) {
        val f = SmbFile(url(remotePath), ctx)
        try {
            f.outputStream.use { out -> input.copyTo(out) }
        } finally {
            runCatching { f.close() }
        }
    }

    override fun delete(path: String, isDirectory: Boolean) {
        val f = SmbFile(url(path), ctx)
        try {
            f.delete()
        } finally {
            runCatching { f.close() }
        }
    }

    override fun mkdir(path: String) {
        val f = SmbFile(url(path.trimEnd('/') + "/"), ctx)
        try {
            f.mkdir()
        } finally {
            runCatching { f.close() }
        }
    }

    override fun rename(oldPath: String, newPath: String) {
        val src = SmbFile(url(oldPath), ctx)
        val dst = SmbFile(url(newPath), ctx)
        try {
            src.renameTo(dst)
        } finally {
            runCatching { src.close() }
            runCatching { dst.close() }
        }
    }

    override fun close() {
        runCatching { ctx.close() }
    }
}
