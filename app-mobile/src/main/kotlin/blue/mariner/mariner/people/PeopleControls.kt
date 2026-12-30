package blue.mariner.mariner.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTextField
import blue.mariner.mariner.discovery.DiscoveryChoice
import blue.mariner.mariner.discovery.DiscoveryMenuButton

/** Accessible sort, direction and role controls for the people directory. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeopleFilterControls(
    controls: PeopleControlUi,
    onSortChange: (PeopleSortOption) -> Unit,
    onDirectionChange: (PeopleSortDirection) -> Unit,
    onRoleInputChange: (String) -> Unit,
    onApplyRoles: () -> Unit,
    onClearRoles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val creditsLabel = stringResource(R.string.people_sortCredits)
    val nameLabel = stringResource(R.string.people_sortName)
    val recentLabel = stringResource(R.string.people_sortRecent)
    val sortOptions = listOf(
        DiscoveryChoice(
            PeopleSortOption.Credits.wire,
            creditsLabel,
            controls.sort == PeopleSortOption.Credits
        ),
        DiscoveryChoice(
            PeopleSortOption.Name.wire,
            nameLabel,
            controls.sort == PeopleSortOption.Name
        ),
        DiscoveryChoice(
            PeopleSortOption.Recent.wire,
            recentLabel,
            controls.sort == PeopleSortOption.Recent
        )
    )
    val currentSortLabel = when (controls.sort) {
        PeopleSortOption.Credits -> creditsLabel
        PeopleSortOption.Name -> nameLabel
        PeopleSortOption.Recent -> recentLabel
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.people_sortLabel),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
            )
            DiscoveryMenuButton(
                currentText = currentSortLabel,
                options = sortOptions,
                onSelect = { wire ->
                    PeopleSortOption.entries.firstOrNull { it.wire == wire }?.let(onSortChange)
                },
                label = stringResource(R.string.people_sortLabel)
            )
        }
        val directionLabel = stringResource(R.string.people_directionLabel)
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup().semantics {
                contentDescription = directionLabel
            },
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xl)
        ) {
            PeopleDirectionButton(
                direction = PeopleSortDirection.Asc,
                selected = controls.effectiveDirection == PeopleSortDirection.Asc,
                enabled = controls.directionSelectable,
                onClick = onDirectionChange
            )
            PeopleDirectionButton(
                direction = PeopleSortDirection.Desc,
                selected = controls.effectiveDirection == PeopleSortDirection.Desc,
                enabled = controls.directionSelectable,
                onClick = onDirectionChange
            )
        }
        if (!controls.directionSelectable) {
            Text(
                text = stringResource(R.string.people_recentDirectionNote),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        MarinerTextField(
            value = controls.roleInput,
            onValueChange = onRoleInputChange,
            label = stringResource(R.string.people_roleFilterLabel),
            placeholder = stringResource(R.string.people_roleFilterPlaceholder),
            imeAction = ImeAction.Done,
            onImeAction = onApplyRoles,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.people_roleFilterGuidance),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
        if (controls.roleInput.isEmpty() && !controls.isFiltered) return@Column
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerPrimaryButton(
                text = stringResource(R.string.people_applyRoles),
                onClick = onApplyRoles,
                enabled = controls.parsedRoleInput() != controls.appliedRoles
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.people_clearRoles),
                onClick = onClearRoles
            )
        }
    }
}

@Composable
private fun PeopleDirectionButton(
    direction: PeopleSortDirection,
    selected: Boolean,
    enabled: Boolean,
    onClick: (PeopleSortDirection) -> Unit
) {
    val label = if (direction == PeopleSortDirection.Asc) {
        stringResource(R.string.people_directionAsc)
    } else {
        stringResource(R.string.people_directionDesc)
    }
    Row(
        modifier = Modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = { onClick(direction) }
            ),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, enabled = enabled, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MarinerPalette.OnSurface else MarinerPalette.OnSurfaceVariant
        )
    }
}
