package blue.mariner.mariner.core.testing

import java.util.concurrent.ConcurrentHashMap

/**
 * Publishable detail response payloads used by production shell journeys with
 * multiple seasons, paged episodes, custom item ids and missing artwork.
 */
internal class ShellDetailPayloads {
    private val people = ConcurrentHashMap<String, String>()

    fun publishPerson(id: String, person: String, credits: String) {
        people["/api/v1/people/$id"] = person
        people["/api/v1/people/$id/credits"] = credits
    }

    fun person(path: String): String? = people[path]

    private val itemBodies = ConcurrentHashMap<String, String>().apply {
        put(ShellWireFixtures.ITEM_ID, ShellWireFixtures.ITEM_DETAIL_JSON)
        put(ShellSeriesFixtures.EPISODE_ID, ShellSeriesFixtures.EPISODE_DETAIL_JSON)
    }
    private val showBodies = ConcurrentHashMap<String, String>().apply {
        put(ShellSeriesFixtures.SHOW_ID, ShellSeriesFixtures.SHOW_DETAIL_JSON)
    }
    private val seasonBodies = ConcurrentHashMap<String, String>().apply {
        put(ShellSeriesFixtures.SEASON_ID, ShellSeriesFixtures.SEASON_DETAIL_JSON)
    }
    private val seasonItemsBodies = ConcurrentHashMap<String, String>().apply {
        put(ShellSeriesFixtures.SEASON_ID, ShellSeriesFixtures.SEASON_ITEMS_JSON)
    }

    fun publishItem(itemId: String, body: String) {
        itemBodies[itemId] = body
    }

    fun publishShow(showId: String, body: String) {
        showBodies[showId] = body
    }

    fun publishSeason(seasonId: String, body: String) {
        seasonBodies[seasonId] = body
    }

    fun publishSeasonItems(seasonId: String, body: String) {
        seasonItemsBodies[seasonId] = body
    }

    fun itemDetail(path: String): String? = lookup(path, "/api/v1/items/", itemBodies)

    fun showDetail(path: String): String? = lookup(path, "/api/v1/shows/", showBodies)

    fun seasonDetail(path: String): String? = lookup(path, "/api/v1/seasons/", seasonBodies)

    fun seasonItems(path: String): String? {
        val itemsId = path.removePrefix("/api/v1/seasons/")
            .takeIf {
                path.startsWith("/api/v1/seasons/") &&
                    it.endsWith("/items") &&
                    !it.removeSuffix("/items").contains('/')
            }
            ?.removeSuffix("/items")
            ?: return null
        return seasonItemsBodies[itemsId]
    }

    private fun lookup(
        path: String,
        prefix: String,
        bodies: ConcurrentHashMap<String, String>
    ): String? {
        val id = path.removePrefix(prefix)
            .takeIf { path.startsWith(prefix) && !it.contains('/') }
            ?: return null
        return bodies[id]
    }
}
