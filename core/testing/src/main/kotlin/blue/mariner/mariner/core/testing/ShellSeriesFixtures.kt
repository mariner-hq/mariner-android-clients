package blue.mariner.mariner.core.testing

/**
 * Deterministic show, season and episode fixture payloads for production shell
 * navigation smoke tests. Shapes follow the local mariner-server OpenAPI 0.4.3
 * contracts for show detail, season detail, paged season items and episode
 * item detail with no artwork URLs so journeys issue no artwork fetches.
 */
object ShellSeriesFixtures {
    const val SHOW_ID = "show-1"
    const val SHOW_TITLE = "Sample Show"
    const val SEASON_ID = "season-1"
    const val SEASON_TITLE = "Season 1"
    const val EPISODE_ID = "episode-1"
    const val EPISODE_TITLE = "The Quiet Signal"

    val SHOW_DETAIL_JSON: String = """
        {
          "show": {
            "id": "$SHOW_ID",
            "library_id": "library-1",
            "title": "$SHOW_TITLE",
            "overview": "A sample show.",
            "year": 2020,
            "poster_url": null,
            "backdrop_url": null,
            "needs_review": false,
            "content_rating": "TV-14",
            "status": "Returning Series",
            "original_language": "en",
            "original_country": "US",
            "original_network": "Mariner Network",
            "score": 8.4,
            "mariner_score": 80.0,
            "mariner_popularity": 88.5,
            "first_aired": 1704067200,
            "last_aired": 1735689600,
            "next_aired": 1767225600,
            "average_runtime": 45
          },
          "seasons": [
            {
              "id": "$SEASON_ID",
              "show_id": "$SHOW_ID",
              "season_number": 1,
              "name": "$SEASON_TITLE",
              "overview": "The first season.",
              "year": 2020,
              "air_date": 1704067200,
              "poster_url": null,
              "backdrop_url": null,
              "needs_review": false
            }
          ],
          "cast": [],
          "crew": [],
          "trailers": [],
          "companies": [],
          "genres": [
            {"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}
          ]
        }
    """.trimIndent()

    val SEASON_DETAIL_JSON: String = """
        {
          "season": {
            "id": "$SEASON_ID",
            "show_id": "$SHOW_ID",
            "season_number": 1,
            "name": "$SEASON_TITLE",
            "overview": "The first season.",
            "year": 2020,
            "air_date": 1704067200,
            "poster_url": null,
            "backdrop_url": null,
            "needs_review": false
          },
          "show": {
            "id": "$SHOW_ID",
            "title": "$SHOW_TITLE"
          },
          "cast": [],
          "crew": [],
          "trailers": [],
          "genres": [
            {"id": "genre-1", "key": "science_fiction", "name": "Science fiction"}
          ]
        }
    """.trimIndent()

    val SEASON_ITEMS_JSON: String = """
        {
          "items": [
            {
              "id": "$EPISODE_ID",
              "title": "$EPISODE_TITLE",
              "year": 2020,
              "overview": "A signal arrives from the harbor.",
              "poster_url": null,
              "backdrop_url": null,
              "position_seconds": null,
              "duration_seconds": 2700.0,
              "episode_number": 1,
              "season_number": 1,
              "show_title": "$SHOW_TITLE",
              "favorited": false,
              "album_id": null,
              "missing_since": null
            }
          ],
          "total": 1,
          "offset": 0,
          "limit": 24,
          "next_cursor": null
        }
    """.trimIndent()

    val EPISODE_DETAIL_JSON: String = """
        {
          "id": "$EPISODE_ID",
          "library_id": "library-1",
          "title": "$EPISODE_TITLE",
          "year": 2020,
          "runtime": 45,
          "overview": "A signal arrives from the harbor.",
          "poster_url": null,
          "backdrop_url": null,
          "art_chain_resolved": false,
          "needs_review": false,
          "content_rating": "TV-14",
          "status": "Released",
          "original_language": "en",
          "original_country": "US",
          "has_overrides": false,
          "season_id": "$SEASON_ID",
          "episode_number": 1,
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
}
