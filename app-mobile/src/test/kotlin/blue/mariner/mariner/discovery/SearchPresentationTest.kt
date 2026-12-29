package blue.mariner.mariner.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPresentationTest {
    @Test
    fun `idle blank, loading and error map to presentation states`() {
        assertEquals(
            SearchPresentation.Discovery,
            SearchUiState().presentation()
        )
        assertEquals(
            SearchPresentation.Loading,
            SearchUiState(query = "arrival").presentation()
        )
        assertEquals(
            SearchPresentation.Loading,
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Loading("arrival")
            ).presentation()
        )
        val failed = SearchUiState(
            query = "arrival",
            result = SearchResultState.Error("arrival", "Offline")
        ).presentation() as SearchPresentation.Failed
        assertEquals("arrival", failed.query)
        assertEquals("Offline", failed.message)
    }

    @Test
    fun `scopes derive visible results, empty, tab empty and filtered states`() {
        val empty = SearchResultState.Success(query = "zzz")
        assertTrue(
            SearchUiState(query = "zzz", result = empty).presentation() is
                SearchPresentation.Empty
        )
        val moviesEmpty = SearchUiState(
            query = "zzz",
            scope = SearchScope.Movies,
            result = empty
        ).presentation() as SearchPresentation.TabEmpty
        assertEquals(SearchScope.Movies, moviesEmpty.scope)
        assertEquals(false, moviesEmpty.mediaExists)

        val musicOnlyWithMore = SearchResultState.Success(
            query = "zzz",
            total = 40,
            nextOffset = 20,
            hasMore = true
        )
        assertTrue(
            SearchUiState(
                query = "zzz",
                scope = SearchScope.All,
                result = musicOnlyWithMore
            ).presentation() is SearchPresentation.FilteredEmptyYet
        )

        val people = listOf(PersonUi("p1", "Jane Doe"))
        val peopleOnly = SearchResultState.Success(
            query = "jane",
            people = people,
            total = 1
        )
        val peopleWithMediaPaging = SearchResultState.Success(
            query = "jane",
            people = people,
            total = 60,
            nextOffset = 20,
            hasMore = true
        )
        val allPeopleWhilePaging = SearchUiState(
            query = "jane",
            result = peopleWithMediaPaging
        ).presentation() as SearchPresentation.Results
        assertTrue(allPeopleWhilePaging.items.isEmpty())
        assertEquals(people, allPeopleWhilePaging.people)
        assertEquals(1L, allPeopleWhilePaging.count)
        val allPeople = SearchUiState(
            query = "jane",
            result = peopleOnly
        ).presentation() as SearchPresentation.Results
        assertTrue(allPeople.items.isEmpty())
        assertEquals(people, allPeople.people)
        assertEquals(1L, allPeople.count)

        val peopleScope = SearchUiState(
            query = "jane",
            scope = SearchScope.People,
            result = peopleOnly
        ).presentation() as SearchPresentation.Results
        assertEquals(emptyList<DiscoveryEntryUi>(), peopleScope.items)
        assertEquals(people, peopleScope.people)
        assertEquals(1L, peopleScope.count)

        val peopleTabEmpty = SearchUiState(
            query = "arrival",
            scope = SearchScope.People,
            result = SearchResultState.Success(
                query = "arrival",
                items = listOf(
                    DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival")
                ),
                total = 1
            )
        ).presentation() as SearchPresentation.TabEmpty
        assertEquals(SearchScope.People, peopleTabEmpty.scope)
        assertTrue(peopleTabEmpty.mediaExists)
    }

    @Test
    fun `media scopes hide people and count only visible loaded results`() {
        val result = SearchResultState.Success(
            query = "arrival",
            items = listOf(
                DiscoveryEntryUi("m1", DiscoveryEntryKind.Item, "Arrival"),
                DiscoveryEntryUi("s1", DiscoveryEntryKind.Show, "Show")
            ),
            people = listOf(PersonUi("p1", "Jane Doe")),
            total = 25
        )
        val all = SearchUiState(query = "arrival", result = result)
            .presentation() as SearchPresentation.Results
        assertEquals(2, all.items.size)
        assertEquals(1, all.people.size)
        assertEquals(3L, all.count)

        val movies = SearchUiState(
            query = "arrival",
            scope = SearchScope.Movies,
            result = result
        ).presentation() as SearchPresentation.Results
        assertEquals(2, movies.items.size)
        assertTrue(movies.people.isEmpty())
        assertEquals(2L, movies.count)

        val countedAll = SearchUiState(query = "arrival", result = result.copy(total = 0))
            .presentation() as SearchPresentation.Results
        assertEquals(3L, countedAll.count)

        val countedMovies = SearchUiState(
            query = "arrival",
            scope = SearchScope.Movies,
            result = result.copy(total = 15)
        ).presentation() as SearchPresentation.Results
        assertEquals(2L, countedMovies.count)

        val countedPeople = SearchUiState(
            query = "arrival",
            scope = SearchScope.People,
            result = result.copy(total = 0)
        ).presentation() as SearchPresentation.Results
        assertEquals(1L, countedPeople.count)
    }
}
