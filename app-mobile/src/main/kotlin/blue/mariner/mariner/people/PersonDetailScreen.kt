package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.discovery.DiscoveryActionRow
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.initialsFor

@Composable
fun PersonDetailRoute(
    personId: String,
    name: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    viewModel: PersonDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(personId, name) { viewModel.load(personId, name) }
    PersonDetailScreen(
        state = state,
        fallbackName = name,
        onBack = onBack,
        onRetryAll = {
            viewModel.retryPerson()
            viewModel.retryCredits()
        },
        onRetryPerson = viewModel::retryPerson,
        onRetryCredits = viewModel::retryCredits,
        onLoadMoreCredits = viewModel::loadMoreCredits,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}

@Composable
fun PersonDetailScreen(
    state: PersonDetailUiState,
    fallbackName: String,
    onBack: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryPerson: () -> Unit,
    onRetryCredits: () -> Unit,
    onLoadMoreCredits: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayName = state.displayName.ifBlank { fallbackName }.ifBlank {
        stringResource(R.string.detail_unknownPerson)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = displayName,
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when (state.presentation) {
            PersonDetailPresentation.Loading -> PersonDetailLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            PersonDetailPresentation.Failed -> PersonDetailError(
                message = state.standaloneErrorMessage
                    ?: stringResource(R.string.people_detailPersonLoadFailed),
                onRetry = onRetryAll,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            PersonDetailPresentation.Content -> PersonDetailContent(
                state = state,
                displayName = displayName,
                onRetryPerson = onRetryPerson,
                onRetryCredits = onRetryCredits,
                onLoadMoreCredits = onLoadMoreCredits,
                onOpenItem = onOpenItem,
                onOpenShow = onOpenShow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun PersonDetailLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.people_detailLoadingAccessibility)
        )
        Text(
            text = stringResource(R.string.people_detailLoading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PersonDetailError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MarinerMessage(
            title = stringResource(R.string.people_detailCouldNotLoad),
            message = message,
            actionText = stringResource(R.string.common_tryAgain),
            onAction = onRetry
        )
    }
}

@Composable
private fun PersonDetailContent(
    state: PersonDetailUiState,
    displayName: String,
    onRetryPerson: () -> Unit,
    onRetryCredits: () -> Unit,
    onLoadMoreCredits: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenShow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val separator = stringResource(R.string.common_listSeparator)
    val person = (state.person as? PersonRecordState.Loaded)?.person
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PersonInitialsAvatar(
                    initials = person?.initials ?: initialsFor(displayName),
                    large = true
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MarinerPalette.TextFoam
                    )
                    person?.let { loaded ->
                        Text(
                            text = loaded.creditCountLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                    }
                }
            }
        }
        (state.person as? PersonRecordState.Error)?.let { error ->
            item {
                MarinerInlineError(
                    message = error.message.ifBlank {
                        stringResource(R.string.people_detailPersonLoadFailed)
                    },
                    retryText = stringResource(R.string.common_tryAgain),
                    onRetry = onRetryPerson
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.people_detailCreditsTitle),
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
        }
        when (val credits = state.credits) {
            PersonCreditsState.Loading -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MarinerSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MarinerLoading(
                        contentDescription = stringResource(
                            R.string.people_detailLoadingAccessibility
                        )
                    )
                    Text(
                        text = stringResource(R.string.people_detailLoading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                }
            }
            is PersonCreditsState.Error -> item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
                ) {
                    Text(
                        text = stringResource(R.string.people_detailCreditsCouldNotLoad),
                        style = MaterialTheme.typography.titleMedium,
                        color = MarinerPalette.OnSurface
                    )
                    MarinerInlineError(
                        message = credits.message,
                        retryText = stringResource(R.string.people_detailCreditsRetry),
                        onRetry = onRetryCredits
                    )
                }
            }
            is PersonCreditsState.Loaded -> {
                if (credits.entries.isEmpty()) {
                    item {
                        MarinerMessage(
                            title = stringResource(R.string.people_detailNoCreditsTitle),
                            message = stringResource(R.string.people_detailNoCreditsMessage)
                        )
                    }
                } else {
                    items(
                        items = credits.entries,
                        key = { "${it.kind.name}-${it.id}" }
                    ) { entry ->
                        val subtitle = listOfNotNull(entry.subtitle, entry.metadata)
                            .joinToString(separator)
                            .takeIf { it.isNotEmpty() }
                        val title = entry.title.ifBlank {
                            stringResource(R.string.detail_untitled)
                        }
                        DiscoveryActionRow(
                            title = title,
                            subtitle = subtitle,
                            hasArtwork = entry.hasArtwork,
                            openDescription = stringResource(
                                R.string.people_openDescription,
                                title
                            ),
                            onClick = {
                                when (entry.kind) {
                                    DiscoveryEntryKind.Item -> onOpenItem(entry.id)
                                    DiscoveryEntryKind.Show -> onOpenShow(entry.id)
                                }
                            }
                        )
                    }
                }
                item {
                    PersonCreditsFooter(
                        loaded = credits,
                        onLoadMore = onLoadMoreCredits
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonCreditsFooter(loaded: PersonCreditsState.Loaded, onLoadMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MarinerSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            loaded.loadMoreError != null -> MarinerInlineError(
                message = loaded.loadMoreError,
                retryText = stringResource(R.string.common_tryAgain),
                onRetry = onLoadMore
            )
            loaded.hasMore -> MarinerSecondaryButton(
                text = stringResource(
                    if (loaded.isLoadingMore) {
                        R.string.common_loadingMore
                    } else {
                        R.string.common_loadMore
                    }
                ),
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
                enabled = !loaded.isLoadingMore
            )
            else -> Text(
                text = stringResource(R.string.people_detailEndOfList),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
