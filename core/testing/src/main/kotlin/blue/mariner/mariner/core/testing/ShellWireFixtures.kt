package blue.mariner.mariner.core.testing

/**
 * Deterministic wire fixtures for production shell launch smoke tests.
 *
 * Shapes follow the local mariner-server OpenAPI 0.4.3 required fields for
 * auth/login, auth/me, home, items/{id}, me/preferences, locale/boot.js and
 * theme/boot.js. Values are intentionally small so the composed Home feed has
 * one movie Featured item for detail navigation and no artwork fetches; the
 * password contains a space to cover preserved login payload whitespace.
 */
object ShellWireFixtures {
    const val SESSION_TOKEN = "session-token"
    const val DEVICE_TOKEN = "device-token"
    const val USERNAME = "alex"
    const val PASSWORD = "correct horse"
    const val ITEM_ID = "item-1"
    const val ITEM_TITLE = "Arrival"
    const val SILENT_ORBIT_ID = "item-2"
    const val SILENT_ORBIT_TITLE = "The Silent Orbit"
    const val LAST_LIGHTHOUSE_ID = "item-3"
    const val LAST_LIGHTHOUSE_TITLE = "The Last Lighthouse"

    val USER_JSON: String = """
        {
          "id": "user-1",
          "username": "alex",
          "display_name": "Alex",
          "is_admin": false,
          "profile": {
            "id": "profile-1",
            "display_name": "Alex",
            "kind": "standard",
            "avatar_key": null,
            "max_content_rating": null,
            "theme_id": null,
            "created_at": 1704067200,
            "updated_at": 1704067300
          },
          "created_at": 1704067200,
          "updated_at": 1704067300
        }
    """.trimIndent()

    val LOGIN_RESPONSE_JSON: String = """
        {
          "token": "$SESSION_TOKEN",
          "user": ${compact(USER_JSON)}
        }
    """.trimIndent()

    val ITEM_SUMMARY_JSON: String = """
        {
          "id": "$ITEM_ID",
          "library_id": "library-1",
          "path": "/movies/arrival.mkv",
          "size": 123456789,
          "mtime": 1704067200,
          "missing_since": null,
          "created_at": 1704067200,
          "updated_at": 1704067300,
          "title": "$ITEM_TITLE",
          "year": 2016,
          "runtime": 116,
          "overview": "A linguist meets visitors.",
          "poster_url": null,
          "backdrop_url": null,
          "art_chain_resolved": false,
          "needs_review": false,
          "release_date": "2016-11-11",
          "vote_average": 7.6,
          "content_rating": "PG-13",
          "status": "Released",
          "original_language": "en",
          "original_country": "US",
          "has_overrides": false,
          "favorited": false,
          "position_seconds": null,
          "duration_seconds": null
        }
    """.trimIndent()

    val SHOW_SUMMARY_JSON: String = """
        {
          "id": "show-1",
          "library_id": "library-1",
          "title": "Sample Show",
          "year": 2020,
          "overview": "A sample show.",
          "poster_url": null,
          "backdrop_url": null,
          "needs_review": false,
          "created_at": 1704067200,
          "updated_at": 1704067300
        }
    """.trimIndent()

    val ITEM_DETAIL_JSON: String = """
        {
          "id": "$ITEM_ID",
          "library_id": "library-1",
          "path": "/movies/arrival.mkv",
          "size": 123456789,
          "mtime": 1704067200,
          "missing_since": null,
          "created_at": 1704067200,
          "updated_at": 1704067300,
          "title": "$ITEM_TITLE",
          "year": 2016,
          "runtime": 116,
          "overview": "A linguist meets visitors.",
          "poster_url": null,
          "backdrop_url": null,
          "art_chain_resolved": false,
          "needs_review": false,
          "release_date": "2016-11-11",
          "vote_average": 7.6,
          "content_rating": "PG-13",
          "status": "Released",
          "original_language": "en",
          "original_country": "US",
          "has_overrides": false,
          "trailers": [],
          "companies": [],
          "genres": [
            {"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}
          ],
          "cast": [],
          "crew": [],
          "favorited": false
        }
    """.trimIndent()

    val HOME_RESPONSE_JSON: String = """
        {
          "libraries": [
            {
              "id": "library-1",
              "name": "Movies",
              "type": "movie",
              "path": "/movies",
              "scan_status": "idle",
              "enrichment_status": "idle",
              "enrichment_done": 0,
              "enrichment_total": 0,
              "enrichment_failed": 0,
              "enrichment_episodes_written": 0,
              "probe_status": "idle",
              "probe_done": 0,
              "probe_total": 0,
              "probe_failed": 0,
              "item_count": 1,
              "trickplay_enabled": false,
              "created_at": 1704067200,
              "updated_at": 1704067300
            }
          ],
          "featured": [
            {"kind": "tv", "show": ${compact(SHOW_SUMMARY_JSON)}, "episode_count": 1},
            {"kind": "movie", "item": ${compact(ITEM_SUMMARY_JSON)}}
          ],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
    """.trimIndent()

    val SILENT_ORBIT_SUMMARY_JSON: String = """
        {
          "id": "$SILENT_ORBIT_ID",
          "library_id": "library-1",
          "path": "/movies/silent-orbit.mkv",
          "size": 123456789,
          "mtime": 1704067200,
          "missing_since": null,
          "created_at": 1704067200,
          "updated_at": 1704067300,
          "title": "$SILENT_ORBIT_TITLE",
          "year": 2016,
          "runtime": 110,
          "overview": "A quiet orbit hides a signal.",
          "poster_url": null,
          "backdrop_url": null,
          "art_chain_resolved": false,
          "needs_review": false,
          "release_date": "2016-05-20",
          "vote_average": 7.4,
          "content_rating": "PG-13",
          "status": "Released",
          "original_language": "en",
          "original_country": "US",
          "has_overrides": false,
          "favorited": false,
          "position_seconds": 120.0,
          "duration_seconds": 720.0
        }
    """.trimIndent()

    val LAST_LIGHTHOUSE_SUMMARY_JSON: String = """
        {
          "id": "$LAST_LIGHTHOUSE_ID",
          "library_id": "library-1",
          "path": "/movies/last-lighthouse.mkv",
          "size": 123456789,
          "mtime": 1704067200,
          "missing_since": null,
          "created_at": 1704067200,
          "updated_at": 1704067300,
          "title": "$LAST_LIGHTHOUSE_TITLE",
          "year": 2016,
          "runtime": 104,
          "overview": "A keeper watches the last light.",
          "poster_url": null,
          "backdrop_url": null,
          "art_chain_resolved": false,
          "needs_review": false,
          "release_date": "2016-09-16",
          "vote_average": 7.2,
          "content_rating": "PG-13",
          "status": "Released",
          "original_language": "en",
          "original_country": "US",
          "has_overrides": false,
          "favorited": false,
          "position_seconds": 60.0,
          "duration_seconds": 600.0
        }
    """.trimIndent()

    val SHELVED_HOME_RESPONSE_JSON: String = """
        {
          "libraries": [
            {
              "id": "library-1",
              "name": "Movies",
              "type": "movie",
              "path": "/movies",
              "scan_status": "idle",
              "enrichment_status": "idle",
              "enrichment_done": 0,
              "enrichment_total": 0,
              "enrichment_failed": 0,
              "enrichment_episodes_written": 0,
              "probe_status": "idle",
              "probe_done": 0,
              "probe_total": 0,
              "probe_failed": 0,
              "item_count": 3,
              "trickplay_enabled": false,
              "created_at": 1704067200,
              "updated_at": 1704067300
            }
          ],
          "featured": [
            {"kind": "tv", "show": ${compact(SHOW_SUMMARY_JSON)}, "episode_count": 1},
            {"kind": "movie", "item": ${compact(ITEM_SUMMARY_JSON)}}
          ],
          "continue_watching": [
            ${compact(SILENT_ORBIT_SUMMARY_JSON)},
            ${compact(LAST_LIGHTHOUSE_SUMMARY_JSON)}
          ],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
    """.trimIndent()

    val UPDATED_SHOW_SUMMARY_JSON: String = """
        {
          "id": "show-2",
          "library_id": "library-1",
          "title": "Updated Show",
          "year": 2021,
          "overview": "An updated sample show.",
          "poster_url": null,
          "backdrop_url": null,
          "needs_review": false,
          "created_at": 1704067200,
          "updated_at": 1704067300
        }
    """.trimIndent()

    val UPDATED_HOME_RESPONSE_JSON: String = """
        {
          "libraries": [
            {
              "id": "library-1",
              "name": "Movies",
              "type": "movie",
              "path": "/movies",
              "scan_status": "idle",
              "enrichment_status": "idle",
              "enrichment_done": 0,
              "enrichment_total": 0,
              "enrichment_failed": 0,
              "enrichment_episodes_written": 0,
              "probe_status": "idle",
              "probe_done": 0,
              "probe_total": 0,
              "probe_failed": 0,
              "item_count": 1,
              "trickplay_enabled": false,
              "created_at": 1704067200,
              "updated_at": 1704067300
            }
          ],
          "featured": [
            {"kind": "tv", "show": ${compact(UPDATED_SHOW_SUMMARY_JSON)}, "episode_count": 1},
            {"kind": "tv", "show": ${compact(SHOW_SUMMARY_JSON)}, "episode_count": 1},
            {"kind": "movie", "item": ${compact(ITEM_SUMMARY_JSON)}}
          ],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
    """.trimIndent()

    val POPULATED_LIBRARY_ENTRIES_JSON: String =
        """{"items":[{"kind":"movie","item":${compact(ITEM_SUMMARY_JSON)}},""" +
            """{"kind":"movie","item":${compact(SILENT_ORBIT_SUMMARY_JSON)}}],""" +
            """"total":2,"offset":0,"limit":24,"next_cursor":null}"""

    const val SEARCH_PERSON_ID = "person-1"
    const val SEARCH_PERSON_NAME = "Ada Lovelace"
    const val SEARCH_FILLER_COUNT = 8

    fun searchResponseJson(query: String, type: String?, offset: Int, limit: Int): String {
        val normalized = query.trim().lowercase()
        val effectiveLimit = if (limit > 0) limit else 20
        if (normalized != "arrival") {
            return searchJson(
                items = "[]",
                people = "[]",
                total = 0,
                offset = offset,
                limit = effectiveLimit
            )
        }
        if (type?.trim()?.lowercase() == "tv") {
            val items = if (offset == 0) "[${searchShowEntryJson()}]" else "[]"
            return searchJson(
                items = items,
                people = "[]",
                total = 1,
                offset = offset,
                limit = effectiveLimit
            )
        }
        val entries = searchMovieEntries()
        val page = entries.drop(offset.coerceAtLeast(0)).take(effectiveLimit)
        val items = page.joinToString(separator = ",") { it.second }
        val people = if (offset == 0) "[${searchPersonJson()}]" else "[]"
        return searchJson(
            items = "[$items]",
            people = people,
            total = entries.size,
            offset = offset,
            limit = effectiveLimit
        )
    }

    private fun searchJson(
        items: String,
        people: String,
        total: Int,
        offset: Int,
        limit: Int
    ): String =
        """{"items":$items,"people":$people,"suggestion":null,"total":$total,"offset":$offset,"limit":$limit}"""

    private fun searchMovieEntries(): List<Pair<String, String>> {
        val fillers = (1..SEARCH_FILLER_COUNT).map { index ->
            val id = "result-$index"
            id to searchMovieEntryJson(
                id = id,
                title = "Harbor Result $index",
                year = 2016
            )
        }
        return fillers + listOf(
            ITEM_ID to compact(ITEM_SUMMARY_JSON).let {
                """{"kind":"movie","item":$it}"""
            }
        )
    }

    private fun searchMovieEntryJson(id: String, title: String, year: Int): String = compact(
        """
            {
              "kind": "movie",
              "item": {
                "id": "$id",
                "library_id": "library-1",
                "path": "/movies/$id.mkv",
                "size": 123456789,
                "mtime": 1704067200,
                "missing_since": null,
                "created_at": 1704067200,
                "updated_at": 1704067300,
                "title": "$title",
                "year": $year,
                "runtime": 100,
                "overview": "A search fixture result.",
                "poster_url": null,
                "backdrop_url": null,
                "art_chain_resolved": false,
                "needs_review": false,
                "release_date": "2016-01-01",
                "vote_average": 7.0,
                "content_rating": "PG-13",
                "status": "Released",
                "original_language": "en",
                "original_country": "US",
                "has_overrides": false,
                "favorited": false,
                "position_seconds": null,
                "duration_seconds": null
              }
            }
        """.trimIndent()
    )

    private fun searchShowEntryJson(): String =
        """{"kind":"tv","show":${compact(SHOW_SUMMARY_JSON)},"episode_count":1}"""

    private fun searchPersonJson(): String = compact(
        """
            {
              "id": "$SEARCH_PERSON_ID",
              "name": "$SEARCH_PERSON_NAME",
              "headshot_url": null,
              "credit_count": 4,
              "provider_id": null,
              "created_at": 1704067200,
              "updated_at": 1704067300
            }
        """.trimIndent()
    )

    val PREFERENCES_RESPONSE_JSON: String = """
        {
          "preferences": [
            {
              "key": "onboarding.tour_completed",
              "value": true,
              "source": "default",
              "kind": "bool",
              "section": "onboarding",
              "options": [],
              "hidden": false
            }
          ]
        }
    """.trimIndent()

    val STATS_RESPONSE_JSON: String = """
        {
          "total_watched_seconds": 0,
          "total_completed_items": 0,
          "total_plays": 0,
          "monthly": []
        }
    """.trimIndent()

    const val THEME_NAME = "Fixture Theme"

    val THEMES_RESPONSE_JSON: String = """
        [
          {
            "id": "fixture-theme",
            "name": "$THEME_NAME",
            "description": "Deterministic shell fixture theme",
            "source": "custom",
            "active": true
          }
        ]
    """.trimIndent()

    val LOGOUT_RESPONSE_JSON: String = """{"status":"logged_out"}"""

    const val LOCALE_BOOT_SCRIPT: String =
        "window.__MARINER_LOCALE__={" +
            "\"serverDefault\":\"en\"," +
            "\"acceptLanguage\":\"en-US\"," +
            "\"profileLanguage\":\"\"" +
            "};"

    val THEME_BOOT_SCRIPT: String = """
        (function(){var t={"schema":1,"id":"mariner-dark","name":"Mariner Dark","description":"Default","tokens":{"background":"#0b1622","color-scheme":"dark","on-primary":"#ffffff"},"layout":{"nav":"rail","navSet":"full","targets":"standard","density":"comfortable","content":"wide","hero":"cinema","cards":"poster","motion":"full","chrome":"glass","focus":"subtle","typeScale":"large"},"capabilities":{"showRatingText":true}};var r=document.documentElement;window.__MARINER_THEME_ENGINE__=true;window.__MARINER_THEME__=t;})();
    """.trimIndent()

    private fun compact(json: String): String = json.lineSequence()
        .joinToString(separator = " ") { it.trim() }
        .replace(Regex("\\s+"), " ")
}
