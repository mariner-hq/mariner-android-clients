package blue.mariner.mariner.discovery

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import java.io.File
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GenreLabelsParityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `all 32 server canonical keys map to localized resources in every catalog locale`() {
        val catalog = loadCatalog()
        val locales = catalog.getValue("locales").jsonArray
        assertEquals(
            listOf("en", "ar", "de", "es", "fr", "pt"),
            locales.map { it.jsonObject.getValue("code").jsonPrimitive.content }
        )
        for (locale in locales) {
            val code = locale.jsonObject.getValue("code").jsonPrimitive.content
            val genres = locale.jsonObject.getValue("values").jsonObject
                .getValue("genres").jsonObject
            for (key in SERVER_KEYS) {
                val catalogKey = CATALOG_KEYS.getValue(key)
                val label = genres[catalogKey]?.jsonPrimitive?.content
                assertTrue("$code missing genre $catalogKey", !label.isNullOrBlank())
            }
        }
    }

    @Test
    fun `GenreLabels resolves every canonical key through catalog resources not fallback`() {
        SERVER_KEYS.forEach { serverKey ->
            val catalogKey = CATALOG_KEYS.getValue(serverKey)
            val resId = context.resources.getIdentifier(
                "genres_$catalogKey",
                "string",
                context.packageName
            )
            assertTrue("missing resource genres_$catalogKey", resId != 0)
            val expected = context.getString(resId)
            val actual = GenreLabels(context).label(serverKey, "Provider fallback")
            assertEquals("$serverKey should use canonical resource", expected, actual)
        }
    }

    @Test
    fun `all six locales render canonical genre labels from their own catalog`() {
        val catalog = loadCatalog()
        val locales = catalog.getValue("locales").jsonArray
        for (locale in locales) {
            val code = locale.jsonObject.getValue("code").jsonPrimitive.content
            val genres = locale.jsonObject.getValue("values").jsonObject
                .getValue("genres").jsonObject
            val localizedContext = contextForLocale(code)
            val labels = GenreLabels(localizedContext)
            for (serverKey in SERVER_KEYS) {
                val catalogKey = CATALOG_KEYS.getValue(serverKey)
                val expected = genres.getValue(catalogKey).jsonPrimitive.content
                assertEquals(code, expected, labels.label(serverKey, "Provider fallback"))
            }
        }
        val arabic = GenreLabels(contextForLocale("ar"))
        assertNotEquals(
            context.getString(R.string.genres_action),
            arabic.label("action", "Action")
        )
        assertEquals("تشويق", arabic.label("suspense", "Suspense"))
        val portuguese = GenreLabels(contextForLocale("pt"))
        assertEquals("Programa de competição", portuguese.label("game_show", "Game Show"))
    }

    private fun contextForLocale(code: String): Context {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(code))
        }
        return context.createConfigurationContext(configuration)
    }

    private fun loadCatalog(): kotlinx.serialization.json.JsonObject {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "localization/catalog.json")
            if (candidate.isFile) {
                val parsed = Json.parseToJsonElement(candidate.readText()).jsonObject
                return parsed
            }
            dir = dir.parentFile
        }
        error("Could not locate localization/catalog.json")
    }

    private companion object {
        val SERVER_KEYS = listOf(
            "action",
            "adventure",
            "animation",
            "comedy",
            "crime",
            "documentary",
            "drama",
            "family",
            "fantasy",
            "history",
            "horror",
            "music",
            "mystery",
            "romance",
            "science_fiction",
            "tv_movie",
            "thriller",
            "war",
            "western",
            "action_adventure",
            "kids",
            "news",
            "reality",
            "sci_fi_fantasy",
            "soap",
            "talk",
            "war_politics",
            "suspense",
            "mini_series",
            "anime",
            "children",
            "game_show"
        )
        val CATALOG_KEYS = mapOf(
            "action" to "action",
            "adventure" to "adventure",
            "animation" to "animation",
            "comedy" to "comedy",
            "crime" to "crime",
            "documentary" to "documentary",
            "drama" to "drama",
            "family" to "family",
            "fantasy" to "fantasy",
            "history" to "history",
            "horror" to "horror",
            "music" to "music",
            "mystery" to "mystery",
            "romance" to "romance",
            "science_fiction" to "scienceFiction",
            "tv_movie" to "tvMovie",
            "thriller" to "thriller",
            "war" to "war",
            "western" to "western",
            "action_adventure" to "actionAdventure",
            "kids" to "kids",
            "news" to "news",
            "reality" to "reality",
            "sci_fi_fantasy" to "sciFiFantasy",
            "soap" to "soap",
            "talk" to "talk",
            "war_politics" to "warPolitics",
            "suspense" to "suspense",
            "mini_series" to "miniSeries",
            "anime" to "anime",
            "children" to "children",
            "game_show" to "gameShow"
        )
    }
}
