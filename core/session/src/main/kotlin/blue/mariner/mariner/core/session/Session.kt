package blue.mariner.mariner.core.session

/** Local session state for one signed-in Mariner account. */
data class Session(
    val sessionToken: String,
    val deviceToken: String?,
    val username: String,
    val isAdmin: Boolean
)
