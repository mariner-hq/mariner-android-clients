package blue.mariner.mariner.core.offline

import java.io.File
import java.security.MessageDigest

/**
 * Deterministic offline storage layout partitioned by server and account.
 * Identifiers are hashed into directory names and every resolved path is
 * constrained to its owning root.
 */
object OfflineStoragePaths {
    private const val MAX_COMPONENT_LENGTH = 96
    private val SAFE_ALPHABET = Regex("^[a-z0-9-]+$")

    fun accountDirectory(root: File, serverKey: String, accountId: String): File {
        val canonicalRoot = root.canonicalFile
        val directory = File(
            canonicalRoot,
            "v2-${sha256(serverKey)}-${sha256(accountId)}"
        ).canonicalFile
        require(directory.parentFile == canonicalRoot) {
            "Account directory escaped the downloads root"
        }
        return directory
    }

    fun itemDirectory(accountDirectory: File, itemId: String): File {
        val canonicalAccount = accountDirectory.canonicalFile
        val directory = File(canonicalAccount, storageName(itemId)).canonicalFile
        require(isWithin(canonicalAccount, directory)) {
            "Item directory escaped the account directory"
        }
        return directory
    }

    fun relativeDownloadPath(itemId: String, downloadId: String, container: String): String {
        val directory = storageName(itemId)
        val base = safeComponent(downloadId.ifBlank { itemId })
        val extension = safeExtension(container)
        return "$directory/media-$base.$extension"
    }

    fun resolveRelativePath(accountDirectory: File, relativePath: String): File {
        require(relativePath.isNotBlank()) { "Offline relative path must not be blank" }
        require(!relativePath.startsWith("/") && !relativePath.contains('\\')) {
            "Offline relative path must be relative"
        }
        require(!relativePath.contains('\u0000')) { "Offline relative path contains NUL" }
        val segments = relativePath.split('/')
        require(segments.all { it.isNotEmpty() && it != "." && it != ".." }) {
            "Offline relative path contains unsafe segments"
        }
        val canonicalAccount = accountDirectory.canonicalFile
        val candidate = File(canonicalAccount, relativePath).canonicalFile
        require(isWithin(canonicalAccount, candidate)) {
            "Offline relative path escaped the account directory"
        }
        return candidate
    }

    fun safeExtension(container: String): String {
        val cleaned = container.trim().lowercase().trimStart('.')
            .filter { char -> char in 'a'..'z' || char in '0'..'9' }
            .take(8)
        return cleaned.ifEmpty { "bin" }
    }

    fun storageName(raw: String): String {
        if (raw.length < MAX_COMPONENT_LENGTH && SAFE_ALPHABET.matches(raw)) return raw
        return "id_${sha256(raw)}"
    }

    fun safeComponent(raw: String): String {
        val mapped = raw.map { char ->
            if (char.isLetterOrDigit() || char == '-' || char == '_' || char == '.') char else '_'
        }.joinToString("")
        val trimmed = mapped.trim('.')
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return "item"
        val collapsed = trimmed.replace(Regex("\\.{2,}"), "_")
        return collapsed.take(MAX_COMPONENT_LENGTH)
    }

    fun hashedKey(raw: String): String = sha256(raw)

    fun isWithin(root: File, candidate: File): Boolean {
        val rootPath = root.canonicalFile.path.trimEnd(File.separatorChar) + File.separatorChar
        return candidate.canonicalFile.path.startsWith(rootPath)
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
