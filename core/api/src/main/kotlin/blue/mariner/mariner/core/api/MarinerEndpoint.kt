package blue.mariner.mariner.core.api

/** One typed server endpoint used by the contract manifest checks. */
interface MarinerEndpoint {
    val method: String
    val pathTemplate: String
}

/** Single catalog of endpoints implemented by the Android client. */
object MarinerEndpointCatalog {
    val all: List<MarinerEndpoint> = emptyList()
}
