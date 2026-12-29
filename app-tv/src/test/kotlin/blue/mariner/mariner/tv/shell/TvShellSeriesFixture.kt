package blue.mariner.mariner.tv.shell

import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellSeriesFixtures
import blue.mariner.mariner.core.testing.ShellWireFixtures
import org.json.JSONArray
import org.json.JSONObject

internal data class ShellSeason(
    val number: Int,
    val episodes: List<ShellEpisode>,
    val id: String = "season-$number",
    val title: String = "Season $number"
)

internal data class ShellEpisode(val id: String, val number: Int, val title: String)

internal fun shellSeasons(count: Int, episodesPerSeason: Int): List<ShellSeason> =
    (1..count).map { season ->
        ShellSeason(
            season,
            (1..episodesPerSeason).map { episode ->
                ShellEpisode("episode-$season-$episode", episode, "Episode $season-$episode")
            }
        )
    }

private fun ShellFixtureServer.feature(entry: String) {
    publishHomeResponse(
        """
        {
          "libraries": [],
          "featured": [$entry],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
        """.trimIndent()
    )
}

internal fun ShellFixtureServer.featureMovie() =
    feature("""{"kind": "movie", "item": ${ShellWireFixtures.ITEM_SUMMARY_JSON}}""")

internal fun ShellFixtureServer.featureShow(title: String, seasons: List<ShellSeason>) {
    val summary = JSONObject(ShellWireFixtures.SHOW_SUMMARY_JSON).put("title", title)
    feature("""{"kind": "tv", "show": $summary, "episode_count": 1}""")
    // The basic journey uses the shared server's default series responses.
    if (seasons.isEmpty()) return
    val show = JSONObject(ShellSeriesFixtures.SHOW_DETAIL_JSON)
    show.getJSONObject("show").put("title", title)
    val summaries = JSONArray()
    seasons.forEach { season ->
        val detail = JSONObject(ShellSeriesFixtures.SEASON_DETAIL_JSON)
        detail.getJSONObject("show").put("title", title)
        val seasonSummary = detail.getJSONObject("season")
            .put("id", season.id)
            .put("season_number", season.number)
            .put("name", season.title)
            .put("overview", "${season.title} overview.")
        summaries.put(seasonSummary)
        publishSeasonDetailResponse(season.id, detail.toString())
        publishEpisodes(title, season)
    }
    show.put("seasons", summaries)
    publishShowDetailResponse(ShellSeriesFixtures.SHOW_ID, show.toString())
}

private fun ShellFixtureServer.publishEpisodes(title: String, season: ShellSeason) {
    val page = JSONObject(ShellSeriesFixtures.SEASON_ITEMS_JSON)
    val template = page.getJSONArray("items").getJSONObject(0).toString()
    val items = JSONArray()
    season.episodes.forEach { episode ->
        val summary = JSONObject(template)
            .put("id", episode.id)
            .put("title", episode.title)
            .put("overview", "An episode from the harbor.")
            .put("episode_number", episode.number)
            .put("season_number", season.number)
            .put("show_title", title)
        items.put(summary)
        val detail = JSONObject(ShellSeriesFixtures.EPISODE_DETAIL_JSON)
            .put("id", episode.id)
            .put("title", episode.title)
            .put("season_id", season.id)
            .put("episode_number", episode.number)
        publishItemDetailResponse(episode.id, detail.toString())
    }
    page.put("items", items).put("total", season.episodes.size)
    publishSeasonItemsResponse(season.id, page.toString())
}
