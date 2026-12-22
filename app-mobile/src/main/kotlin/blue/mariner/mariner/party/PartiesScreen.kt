package blue.mariner.mariner.party

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerInlineError
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerMessage
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.party.PartySummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class PartiesViewModel @Inject constructor(private val partyDiscovery: PartyDiscovery) :
    ViewModel() {
    val uiState: StateFlow<PartyDiscoveryState> = partyDiscovery.state

    fun onVisible() {
        partyDiscovery.onVisible(SCREEN_KEY)
    }

    fun onHidden() {
        partyDiscovery.onHidden(SCREEN_KEY)
    }

    fun onForeground() {
        partyDiscovery.onForeground()
    }

    fun onBackground() {
        partyDiscovery.onBackground()
    }

    fun refresh() {
        viewModelScope.launch { partyDiscovery.refresh() }
    }

    private companion object {
        const val SCREEN_KEY = "parties"
    }
}

@Composable
fun PartiesRoute(
    onBack: () -> Unit,
    onOpenParty: (String) -> Unit,
    viewModel: PartiesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onVisible()
        viewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHidden()
        }
    }
    PartiesScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onRefresh = viewModel::refresh,
        onOpenParty = onOpenParty
    )
}

@Composable
fun PartiesScreen(
    state: PartyDiscoveryState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = onRetry,
    onOpenParty: (String) -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = stringResource(R.string.party_title),
            backContentDescription = stringResource(R.string.common_back),
            onBack = onBack
        )
        when {
            !state.hasLoaded && state.errorMessage != null -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MarinerSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MarinerMessage(
                    title = stringResource(R.string.party_couldNotLoad),
                    message = state.errorMessage,
                    actionText = stringResource(R.string.common_tryAgain),
                    onAction = onRetry
                )
            }
            !state.hasLoaded -> PartyListLoading()
            state.summaries.isEmpty() -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MarinerSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MarinerMessage(
                    title = stringResource(R.string.party_emptyTitle),
                    message = stringResource(R.string.party_emptyMessage)
                )
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(MarinerSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                if (state.errorMessage != null) {
                    item {
                        MarinerInlineError(
                            message = state.errorMessage,
                            retryText = stringResource(R.string.common_tryAgain),
                            onRetry = onRefresh
                        )
                    }
                }
                items(state.summaries, key = { it.id }) { summary ->
                    PartySummaryRow(summary = summary, onOpen = { onOpenParty(summary.id) })
                }
            }
        }
    }
}

@Composable
private fun PartyListLoading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.common_loading))
        Text(
            text = stringResource(R.string.common_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MarinerPalette.OnSurfaceVariant
        )
    }
}

@Composable
private fun PartySummaryRow(summary: PartySummary, onOpen: () -> Unit) {
    val creator = summary.createdByName.trim().ifEmpty {
        stringResource(R.string.party_unknownCreator)
    }
    val startedBy = stringResource(R.string.party_startedByFormat, creator)
    val watching = stringResource(R.string.party_watchingFormat, summary.seatCount)
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = MarinerSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PartyArtworkPlaceholder(
            modifier = Modifier.size(
                width = MarinerSpacing.minTouchTarget * 1.5f,
                height = MarinerSpacing.minTouchTarget * 2f
            ),
            posterUrl = summary.posterUrl
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = summary.itemTitle.trim().ifEmpty {
                    stringResource(R.string.detail_untitled)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.TextFoam
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PartyAvatar(name = creator, avatarKey = summary.createdByAvatarKey)
                Text(
                    text = startedBy,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PartyBadge(live = summary.isLive)
                Text(
                    text = watching,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.TextMuted
                )
            }
        }
        PartyChevron()
    }
}

@Composable
private fun PartyChevron() {
    val layoutDirection = LocalLayoutDirection.current
    Box(
        modifier = Modifier
            .size(MarinerSpacing.minTouchTarget)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(MarinerSpacing.lg)) {
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val width = size.width
            val height = size.height
            val tipX = if (isRtl) width * 0.2f else width * 0.8f
            val armX = if (isRtl) width * 0.44f else width * 0.56f
            val path = Path().apply {
                moveTo(armX, height * 0.2f)
                lineTo(tipX, height * 0.5f)
                lineTo(armX, height * 0.8f)
            }
            drawPath(
                path = path,
                color = MarinerPalette.TextMuted,
                style = Stroke(
                    width = MarinerSpacing.xs.toPx() / 2,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
