package blue.mariner.mariner.core.api

/**
 * Result of a successful login: the JSON auth response plus the server-issued
 * device token parsed from the `Set-Cookie` headers, not from the JSON body.
 */
data class LoginResult(val auth: AuthResponse, val deviceToken: String?) {
    override fun toString(): String =
        "LoginResult(auth=$auth, deviceToken=${if (deviceToken == null) "null" else "<redacted>"})"
}
