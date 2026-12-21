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
        return trimmed.take(MAX_COMPONENT_LENGTH)
    }

    fun isWithin(root: File, candidate: File): Boolean {
        val rootPath = root.canonicalFile.path.trimEnd(File.separatorChar) + File.separatorChar
        return candidate.canonicalFile.path.startsWith(rootPath)
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
