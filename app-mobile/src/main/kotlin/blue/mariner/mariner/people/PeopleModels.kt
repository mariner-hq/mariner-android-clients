package blue.mariner.mariner.people

import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft

/** One localized person row with initials avatar text. */
data class PeopleItemUi(
    val id: String,
    val name: String,
    val initials: String,
    val creditCount: Long,
    val creditCountLabel: String,
    val headshotPath: String? = null
)

/** People listing state. */
sealed interface PeopleState {
    data object Loading : PeopleState

    data class Error(val message: String) : PeopleState

    data class Loaded(
        val people: List<PeopleItemUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : PeopleState
}

/** Verified people-list sort fields and their default directions. */
enum class PeopleSortOption(val wire: String, val defaultDirection: PeopleSortDirection) {
    Credits("credits", PeopleSortDirection.Desc),
    Name("name", PeopleSortDirection.Asc),
    Recent("recent", PeopleSortDirection.Desc)
}

enum class PeopleSortDirection(val wire: String) {
    Asc("asc"),
    Desc("desc")
}

/** Immutable people filter/sort controls; null params omit server defaults. */
data class PeopleControlUi(
    val sort: PeopleSortOption = PeopleSortOption.Credits,
    val selectedDirection: PeopleSortDirection? = null,
    val roleInput: String = "",
    val appliedRoles: List<String> = emptyList()
) {
    val effectiveDirection: PeopleSortDirection?
        get() = if (sort == PeopleSortOption.Recent) {
            PeopleSortDirection.Desc
        } else {
            selectedDirection ?: sort.defaultDirection
        }

    val directionSelectable: Boolean
        get() = sort != PeopleSortOption.Recent

    val sortParam: String?
        get() = if (sort == PeopleSortOption.Credits) null else sort.wire

    val directionParam: String?
        get() = if (!directionSelectable) null else selectedDirection?.wire

    val roleParam: String?
        get() = appliedRoles.takeIf { it.isNotEmpty() }?.joinToString(",")

    val isFiltered: Boolean
        get() = appliedRoles.isNotEmpty()

    fun withSort(next: PeopleSortOption): PeopleControlUi =
        copy(sort = next, selectedDirection = null)

    fun withDirection(next: PeopleSortDirection): PeopleControlUi {
        if (!directionSelectable) return this
        return copy(
            selectedDirection = if (next == sort.defaultDirection) null else next
        )
    }

    fun parsedRoleInput(): List<String> = roleInput
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    fun applyRoles(): PeopleControlUi {
        val roles = parsedRoleInput()
        return copy(
            roleInput = roles.joinToString(", "),
            appliedRoles = roles
        )
    }

    fun clearRoles(): PeopleControlUi = copy(roleInput = "", appliedRoles = emptyList())
}

/** Immutable people screen state. */
data class PeopleUiState(
    val state: PeopleState = PeopleState.Loading,
    val controls: PeopleControlUi = PeopleControlUi()
)

/** Person record state independent from the credits page. */
sealed interface PersonRecordState {
    data object Loading : PersonRecordState

    data class Loaded(val person: PeopleItemUi) : PersonRecordState

    data class Error(val message: String) : PersonRecordState
}

/** Person credits state independent from the person record. */
sealed interface PersonCreditsState {
    data object Loading : PersonCreditsState

    data class Error(val message: String) : PersonCreditsState

    data class Loaded(
        val entries: List<DiscoveryEntryUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val offset: Long = 0,
        val nextCursor: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : PersonCreditsState
}

/** Immutable person detail state with route-name fallback and independent errors. */
data class PersonDetailUiState(
    val personId: String = "",
    val routeName: String = "",
    val person: PersonRecordState = PersonRecordState.Loading,
    val credits: PersonCreditsState = PersonCreditsState.Loading,
    val query: DiscoveryQueryUi = DiscoveryQueryUi(
        sort = DiscoverySortDraft.titleAsc(),
        layout = DiscoveryLayout.List
    )
) {
    val hasCreditFilters: Boolean
        get() = query.hasActiveFilters
    val displayName: String
        get() = (person as? PersonRecordState.Loaded)?.person?.name?.takeIf(String::isNotBlank)
            ?: routeName

    val hasUsableContent: Boolean
        get() = person is PersonRecordState.Loaded ||
            (credits as? PersonCreditsState.Loaded)?.entries?.isNotEmpty() == true

    val presentation: PersonDetailPresentation
        get() = when {
            hasUsableContent -> PersonDetailPresentation.Content
            person is PersonRecordState.Loading || credits is PersonCreditsState.Loading ->
                PersonDetailPresentation.Loading
            else -> PersonDetailPresentation.Failed
        }

    val standaloneErrorMessage: String?
        get() = when {
            presentation != PersonDetailPresentation.Failed -> null
            person is PersonRecordState.Error -> person.message
            credits is PersonCreditsState.Error -> credits.message
            else -> null
        }
}

/** Screen-level person detail presentation mirroring Apple's resilience rules. */
enum class PersonDetailPresentation {
    Loading,
    Content,
    Failed
}
