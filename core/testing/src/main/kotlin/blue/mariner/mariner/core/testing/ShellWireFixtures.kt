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

    private val arrival = Movie(
        ITEM_ID,
        ITEM_TITLE,
        "arrival",
        116,
        "A linguist meets visitors.",
        "2016-11-11",
        7.6
    )
    val ITEM_SUMMARY_JSON: String = arrival.summary()
    val ITEM_DETAIL_JSON: String = arrival.detail()
    val SILENT_ORBIT_SUMMARY_JSON: String = Movie(
        SILENT_ORBIT_ID,
        SILENT_ORBIT_TITLE,
        "silent-orbit",
        110,
        "A quiet orbit hides a signal.",
        "2016-05-20",
        7.4
    ).summary(position = 120.0, duration = 720.0)
    val LAST_LIGHTHOUSE_SUMMARY_JSON: String = Movie(
        LAST_LIGHTHOUSE_ID,
        LAST_LIGHTHOUSE_TITLE,
        "last-lighthouse",
        104,
        "A keeper watches the last light.",
        "2016-09-16",
        7.2
    ).summary(position = 60.0, duration = 600.0)

    private class Movie(
        val id: String,
        val title: String,
        val file: String,
        val runtime: Int,
        val overview: String,
        val releaseDate: String,
        val rating: Double
    ) {
        fun summary(position: Double? = null, duration: Double? = null): String = json(
            """
                "favorited": false,
                "position_seconds": $position,
                "duration_seconds": $duration
            """
        )

        fun detail(): String = json(
            """
                "trailers": [],
                "companies": [],
                "genres": [
                  {"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}
                ],
                "cast": [],
                "crew": [],
                "favorited": false
            """
        )

        private fun json(fields: String): String = """
            {
              "id": "$id",
              "library_id": "library-1",
              "path": "/movies/$file.mkv",
              "size": 123456789,
              "mtime": 1704067200,
              "missing_since": null,
              "created_at": 1704067200,
              "updated_at": 1704067300,
              "title": "$title",
              "year": 2016,
              "runtime": $runtime,
              "overview": "$overview",
              "poster_url": null,
              "backdrop_url": null,
              "art_chain_resolved": false,
              "needs_review": false,
              "release_date": "$releaseDate",
              "vote_average": $rating,
              "content_rating": "PG-13",
              "status": "Released",
              "original_language": "en",
              "original_country": "US",
              "has_overrides": false,
            %s
            }
        """.trimIndent().format(fields.trimIndent().prependIndent("  "))
    }

    val SHOW_SUMMARY_JSON: String = showSummary(
        ShellSeriesFixtures.SHOW_ID,
        ShellSeriesFixtures.SHOW_TITLE,
        2020,
        "A sample show."
    )
    val UPDATED_SHOW_SUMMARY_JSON: String = showSummary(
        "show-2",
        "Updated Show",
        2021,
        "An updated sample show."
    )

    private fun showSummary(id: String, title: String, year: Int, overview: String): String = """
        {
          "id": "$id",
          "library_id": "library-1",
          "title": "$title",
          "year": $year,
          "overview": "$overview",
          "poster_url": null,
          "backdrop_url": null,
          "needs_review": false,
          "created_at": 1704067200,
          "updated_at": 1704067300
        }
    """.trimIndent()

    val HOME_RESPONSE_JSON: String = home()
    val SHELVED_HOME_RESPONSE_JSON: String = home(
        watching = listOf(SILENT_ORBIT_SUMMARY_JSON, LAST_LIGHTHOUSE_SUMMARY_JSON)
    )
    val UPDATED_HOME_RESPONSE_JSON: String = home(updated = true)

    private fun home(updated: Boolean = false, watching: List<String> = emptyList()): String {
        val featured = buildList {
            if (updated) add(UPDATED_SHOW_SUMMARY_JSON)
            add(SHOW_SUMMARY_JSON)
        }.joinToString(",\n    ") {
            """{"kind": "tv", "show": ${compact(it)}, "episode_count": 1}"""
        }
        val shelf = if (watching.isEmpty()) {
            "[]"
        } else {
            watching.joinToString(
                separator = ",\n    ",
                prefix = "[\n    ",
                postfix = "\n  ]",
                transform = ::compact
            )
        }
        return """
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
                  "item_count": ${1 + watching.size},
                  "trickplay_enabled": false,
                  "created_at": 1704067200,
                  "updated_at": 1704067300
                }
              ],
              "featured": [
                %s,
                {"kind": "movie", "item": ${compact(ITEM_SUMMARY_JSON)}}
              ],
              "continue_watching": %s,
              "up_next": [],
              "favorites": [],
              "recently_added": []
            }
        """.trimIndent().format(featured, shelf)
    }

    val POPULATED_LIBRARY_ENTRIES_JSON: String =
        """{"items":[{"kind":"movie","item":${compact(ITEM_SUMMARY_JSON)}},""" +
            """{"kind":"movie","item":${compact(SILENT_ORBIT_SUMMARY_JSON)}}],""" +
            """"total":2,"offset":0,"limit":24,"next_cursor":null}"""

    const val SEARCH_PERSON_ID = "person-1"
    const val SEARCH_PERSON_NAME = "Ada Lovelace"
    const val SEARCH_FILLER_COUNT = 8

    fun searchResponseJson(query: String, type: String?, offset: Int, limit: Int): String {
        val effectiveLimit = if (limit > 0) limit else 20
        val matches = query.trim().lowercase() == "arrival"
        val tv = type?.trim()?.lowercase() == "tv"
        val entries = when {
            !matches -> emptyList()
            tv -> listOf(searchShowEntryJson())
            else -> searchMovies
        }
        val page = if (tv && offset != 0) {
            emptyList()
        } else {
            entries.drop(offset.coerceAtLeast(0))
        }
        val items = page.take(effectiveLimit).joinToString(",", "[", "]")
        val people = if (matches && !tv && offset == 0) "[${searchPersonJson()}]" else "[]"
        return searchJson(items, people, entries.size, offset, effectiveLimit)
    }

    private fun searchJson(
        items: String,
        people: String,
        total: Int,
        offset: Int,
        limit: Int
    ): String =
        """{"items":$items,"people":$people,"suggestion":null,"total":$total,"offset":$offset,"limit":$limit}"""

    private val searchMovies = buildList {
        for (index in 1..SEARCH_FILLER_COUNT) {
            val id = "result-$index"
            val movie = Movie(
                id,
                "Harbor Result $index",
                id,
                100,
                "A search fixture result.",
                "2016-01-01",
                7.0
            )
            add("""{ "kind": "movie", "item": ${compact(movie.summary())} }""")
        }
        add("""{"kind":"movie","item":${compact(ITEM_SUMMARY_JSON)}}""")
    }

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
