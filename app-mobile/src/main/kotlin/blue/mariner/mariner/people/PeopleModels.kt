package blue.mariner.mariner.people

import blue.mariner.mariner.discovery.DiscoveryEntryUi

/** One localized person row with initials avatar text. */
data class PeopleItemUi(
    val id: String,
    val name: String,
    val initials: String,
    val creditCount: Long,
    val creditCountLabel: String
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

/** Immutable people screen state. */
data class PeopleUiState(val state: PeopleState = PeopleState.Loading)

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
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : PersonCreditsState
}

/** Immutable person detail state with route-name fallback and independent errors. */
data class PersonDetailUiState(
    val personId: String = "",
    val routeName: String = "",
    val person: PersonRecordState = PersonRecordState.Loading,
    val credits: PersonCreditsState = PersonCreditsState.Loading
) {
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
