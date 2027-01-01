package blue.mariner.mariner.discovery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.people.PersonInitialsAvatar

@Composable
internal fun DetailCreditsSection(
    title: String,
    credits: List<CreditUi>,
    collapsedLimit: Int = 8,
    onOpenPerson: ((String, String) -> Unit)? = null
) {
    if (credits.isEmpty()) return
    var expanded by rememberSaveable(credits) { mutableStateOf(false) }
    val state = rememberLazyListState()
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            DetailSectionTitle(title)
            if (credits.size > collapsedLimit) {
                val action = if (expanded) {
                    stringResource(R.string.detail_showFewerCredits)
                } else {
                    stringResource(R.string.detail_showAllCredits, credits.size)
                }
                MarinerSecondaryButton(
                    text = action,
                    modifier = Modifier.semantics { contentDescription = "$title: $action" },
                    onClick = {
                        expanded = !expanded
                        state.requestScrollToItem(if (expanded) collapsedLimit else 0)
                    }
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val baseWidth = MarinerSpacing.minTouchTarget * 2 + MarinerSpacing.md
            val width = (baseWidth * LocalDensity.current.fontScale.coerceAtLeast(1f))
                .coerceAtMost(maxWidth)
            LazyRow(
                state = state,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                // Multiple roles can share both the person id and the credit id.
                val count = if (expanded) credits.size else minOf(credits.size, collapsedLimit)
                items(count) { index ->
                    CreditCard(credits[index], onOpenPerson, Modifier.width(width))
                }
            }
        }
    }
}

@Composable
private fun CreditCard(
    credit: CreditUi,
    onOpenPerson: ((String, String) -> Unit)?,
    modifier: Modifier
) {
    val id = credit.destinationId
    val action = if (id != null && onOpenPerson != null) {
        Modifier.clickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.search_openPerson, credit.name)
        ) { onOpenPerson(id, credit.name) }
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(MarinerRadius.medium))
            .then(action)
            .padding(vertical = MarinerSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        PersonInitialsAvatar(
            initials = initialsFor(credit.name),
            headshotPath = credit.headshotPath,
            modifier = Modifier.size(MarinerSpacing.minTouchTarget + MarinerSpacing.xxl)
        )
        Text(
            text = credit.name,
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.OnSurface,
            textAlign = TextAlign.Center
        )
        credit.role?.let { role ->
            Text(
                text = role,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
