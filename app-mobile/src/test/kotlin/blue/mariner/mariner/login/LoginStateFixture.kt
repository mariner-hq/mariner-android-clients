package blue.mariner.mariner.login

import org.junit.Assert.assertFalse

internal val invalidLoginServers = listOf(
    "ftp://media.example.com",
    "https://user:secret@media.example.com",
    "https://"
)

/** Never include the diagnostic or the sensitive input in an assertion failure. */
internal fun LoginUiState.assertRedacted(vararg sensitiveValues: String) {
    val diagnostic = toString()
    sensitiveValues.forEach { assertFalse(diagnostic.contains(it)) }
}
