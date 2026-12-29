package blue.mariner.mariner.discovery

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryLocalizationParityTest {
    @Test
    fun `all new discovery strings exist nonblank in all six locales without em dashes`() {
        val root = repositoryRoot()
        val catalogText = File(root, "localization/catalog.json").readText()
        assertFalse(catalogText.contains('\u2014'))
        val catalog = Json.parseToJsonElement(catalogText).jsonObject
        val locales = catalog.getValue("locales").jsonArray
        assertTrue(locales.size == 6)
        for (locale in locales) {
            val code = locale.jsonObject.getValue("code").jsonPrimitive.content
            val values = locale.jsonObject.getValue("values").jsonObject
            for ((section, keys) in requiredKeys) {
                val sectionObject = values.getValue(section).jsonObject
                for (key in keys) {
                    val value = sectionObject[key]?.jsonPrimitive?.content
                    assertTrue("$code.$section.$key missing or blank", !value.isNullOrBlank())
                }
            }
        }
    }

    @Test
    fun `new mobile strings are generated for every mobile locale and leave tv untouched`() {
        val root = repositoryRoot()
        val mobile = File(root, "app-mobile/src/main/res")
        val tv = File(root, "app-tv/src/main/res")
        val directories =
            listOf("values", "values-ar", "values-de", "values-es", "values-fr", "values-pt")
        for (directory in directories) {
            val mobileXml = File(mobile, "$directory/strings.xml").readText()
            assertTrue(
                "$directory mobile strings missing browse_filters",
                mobileXml.contains("name=\"browse_filters\"")
            )
            assertTrue(
                "$directory mobile strings missing people_roleFilterLabel",
                mobileXml.contains("name=\"people_roleFilterLabel\"")
            )
            assertTrue(
                "$directory mobile strings missing search_scopeMovies",
                mobileXml.contains("name=\"search_scopeMovies\"")
            )
            val tvXml = File(tv, "$directory/strings.xml").readText()
            assertFalse(
                "$directory tv strings unexpectedly changed",
                tvXml.contains("browse_filters")
            )
            assertFalse(
                "$directory tv strings unexpectedly changed",
                tvXml.contains("party_startingParty")
            )
        }
    }

    private fun repositoryRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "localization/catalog.json")
            if (candidate.isFile) return dir
            dir = dir.parentFile
        }
        error("Could not locate localization/catalog.json")
    }

    private companion object {
        val requiredKeys: Map<String, List<String>> = mapOf(
            "common" to listOf("close"),
            "errors" to listOf("invalidQuery"),
            "browse" to listOf(
                "refreshFailed",
                "refreshFailedCompact",
                "loadMoreFailed",
                "loadMoreFailedCompact",
                "retryRefresh",
                "retryLoadMore",
                "filters",
                "filtersWithCount",
                "sort",
                "sortPrimary",
                "sortThenBy",
                "sortFieldLabel",
                "sortAscending",
                "sortDescending",
                "toggleSortDirectionDescription",
                "sortAddTiebreaker",
                "sortReset",
                "sortUnknownToken",
                "removeSortDescription",
                "apply",
                "clearAll",
                "clearFilters",
                "appliedFilterCount",
                "removeFilterDescription",
                "gridView",
                "listView",
                "controlValueFormat",
                "noMatchesTitle",
                "noMatchesMessage",
                "validationIncomplete",
                "validationUnsupportedOperator",
                "validationInvalidValue",
                "validationProviderScore",
                "validationListTooLong",
                "validationGroupTooDeep",
                "validationGroupTooWide",
                "validationUnsupportedRule",
                "lookupFailed",
                "openDescription"
            ),
            "favorites" to listOf("noMatchesTitle", "noMatchesMessage"),
            "people" to listOf(
                "sortCredits",
                "sortName",
                "sortRecent",
                "sortLabel",
                "directionLabel",
                "directionAsc",
                "directionDesc",
                "recentDirectionNote",
                "roleFilterLabel",
                "roleFilterPlaceholder",
                "roleFilterGuidance",
                "applyRoles",
                "clearRoles",
                "noMatchesTitle",
                "noMatchesMessage",
                "detailNoMatchesTitle",
                "detailNoMatchesMessage"
            ),
            "party" to listOf("startingParty", "startingPartyFor"),
            "search" to listOf(
                "clearQuery",
                "scopeLabel",
                "scopeAll",
                "scopeMovies",
                "scopeTv",
                "scopePeople",
                "kindMovie",
                "kindTv",
                "tabEmptyTitle",
                "tabEmptyBody",
                "tabEmptyYetTitle",
                "tabEmptyYetBody",
                "noMediaFoundTitle",
                "noMediaFoundOne",
                "noMediaFoundMany",
                "viewPeople",
                "showAllResults",
                "openItem"
            )
        )
    }
}
