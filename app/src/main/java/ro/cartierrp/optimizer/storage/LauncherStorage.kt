package ro.cartierrp.optimizer.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

interface LauncherStorage {
    val displayPath: String
    val isSafBacked: Boolean

    fun exists(relativePath: String): Boolean
    fun isDirectory(relativePath: String): Boolean
    fun listNames(relativePath: String): List<String>
    fun readBytes(relativePath: String): ByteArray?
    fun writeBytes(relativePath: String, bytes: ByteArray)
    fun delete(relativePath: String): Boolean
    fun mkdirs(relativePath: String)
}

fun normalizeRelativePath(path: String): List<String> =
    path.replace('\\', '/')
        .split('/')
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "." && it != ".." }

class DirectFileStorage(
    val rootDir: File,
    override val displayPath: String = rootDir.absolutePath,
) : LauncherStorage {
    override val isSafBacked: Boolean = false

    private fun resolve(relativePath: String): File {
        val segments = normalizeRelativePath(relativePath)
        var current = rootDir
        for (segment in segments) {
            current = File(current, segment)
        }
        return current
    }

    override fun exists(relativePath: String): Boolean = resolve(relativePath).exists()

    override fun isDirectory(relativePath: String): Boolean = resolve(relativePath).isDirectory

    override fun listNames(relativePath: String): List<String> {
        val dir = resolve(relativePath)
        if (!dir.isDirectory) return emptyList()
        return dir.list()?.sorted().orEmpty()
    }

    override fun readBytes(relativePath: String): ByteArray? {
        val file = resolve(relativePath)
        if (!file.isFile) return null
        return file.readBytes()
    }

    override fun writeBytes(relativePath: String, bytes: ByteArray) {
        val file = resolve(relativePath)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(bytes)
        if (file.exists() && !file.delete()) {
            tmp.delete()
            throw IOException("Nu s-a putut inlocui fisierul: ${file.absolutePath}")
        }
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
    }

    override fun delete(relativePath: String): Boolean {
        val target = resolve(relativePath)
        if (!target.exists()) return false
        return if (target.isDirectory) {
            target.deleteRecursively()
        } else {
            target.delete()
        }
    }

    override fun mkdirs(relativePath: String) {
        val dir = resolve(relativePath)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Nu s-a putut crea folderul: ${dir.absolutePath}")
        }
    }
}

class SafTreeStorage(
    private val context: Context,
    val treeUri: Uri,
) : LauncherStorage {
    private val rootDoc: DocumentFile = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IOException("URI SAF invalid: $treeUri")

    private val docCache = HashMap<String, DocumentFile?>()

    override val displayPath: String
        get() = rootDoc.name?.let { "SAF: $it" } ?: treeUri.toString()

    override val isSafBacked: Boolean = true

    private fun cacheKey(relativePath: String): String =
        normalizeRelativePath(relativePath).joinToString("/")

    private fun invalidateCache(relativePath: String) {
        val key = cacheKey(relativePath)
        if (key.isEmpty()) {
            docCache.clear()
            return
        }
        val prefix = "$key/"
        docCache.keys.removeAll { it == key || it.startsWith(prefix) }
    }

    private fun findDoc(relativePath: String): DocumentFile? {
        val segments = normalizeRelativePath(relativePath)
        if (segments.isEmpty()) return rootDoc
        val key = segments.joinToString("/")
        if (docCache.containsKey(key)) return docCache[key]

        var current: DocumentFile = rootDoc
        var built = ""
        for (segment in segments) {
            built = if (built.isEmpty()) segment else "$built/$segment"
            if (docCache.containsKey(built)) {
                val cached = docCache[built] ?: return null
                current = cached
            } else {
                val next = current.findFile(segment)
                docCache[built] = next
                if (next == null) return null
                current = next
            }
        }
        return current
    }

    private fun ensureDir(segments: List<String>): DocumentFile {
        var current: DocumentFile = rootDoc
        var built = ""
        for (segment in segments) {
            built = if (built.isEmpty()) segment else "$built/$segment"
            val existing = if (docCache.containsKey(built)) docCache[built] else current.findFile(segment)
            current = when {
                existing != null && existing.isDirectory -> {
                    docCache[built] = existing
                    existing
                }
                existing != null -> throw IOException("Calea '$segment' exista ca fisier, nu ca folder.")
                else -> {
                    val created = current.createDirectory(segment)
                        ?: throw IOException("Nu s-a putut crea folderul SAF: $segment")
                    docCache[built] = created
                    created
                }
            }
        }
        return current
    }

    override fun exists(relativePath: String): Boolean = findDoc(relativePath)?.exists() == true

    override fun isDirectory(relativePath: String): Boolean = findDoc(relativePath)?.isDirectory == true

    override fun listNames(relativePath: String): List<String> {
        val dir = if (relativePath.isBlank()) rootDoc else findDoc(relativePath)
        if (dir == null || !dir.isDirectory) return emptyList()
        return dir.listFiles().mapNotNull { it.name }.sorted()
    }

    override fun readBytes(relativePath: String): ByteArray? {
        val doc = findDoc(relativePath) ?: return null
        if (!doc.isFile) return null
        return context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() }
            ?: throw IOException("Nu s-a putut deschide fluxul de citire SAF pentru $relativePath")
    }

    override fun writeBytes(relativePath: String, bytes: ByteArray) {
        val segments = normalizeRelativePath(relativePath)
        if (segments.isEmpty()) throw IOException("Cale relativa goala")
        val fileName = segments.last()
        val parentDoc = ensureDir(segments.dropLast(1))
        val existing = parentDoc.findFile(fileName)
        if (existing != null && existing.isDirectory) {
            throw IOException("Nu se poate suprascrie folderul '$fileName' cu un fisier")
        }
        val target = existing
            ?: parentDoc.createFile("application/octet-stream", fileName)
            ?: throw IOException("Nu s-a putut crea fisierul SAF: $relativePath")

        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IOException("Nu s-a putut scrie fisierul SAF: $relativePath")
        docCache[segments.joinToString("/")] = target
    }

    override fun delete(relativePath: String): Boolean {
        val doc = findDoc(relativePath) ?: return false
        val ok = doc.delete()
        if (ok) invalidateCache(relativePath)
        return ok
    }

    override fun mkdirs(relativePath: String) {
        ensureDir(normalizeRelativePath(relativePath))
    }
}
