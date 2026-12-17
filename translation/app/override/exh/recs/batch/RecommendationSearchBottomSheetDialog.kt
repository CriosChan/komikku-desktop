package exh.recs.batch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.AdaptiveSheet
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// Desktop version: Compose instead of recommendation_search_bottom_sheet.xml
@Composable
fun RecommendationSearchBottomSheetDialog(
    onDismissRequest: () -> Unit,
    onSearchRequest: () -> Unit,
) {
    val preferences = remember { Injekt.get<SourcePreferences>() }
    var flags by remember { mutableIntStateOf(preferences.recommendationSearchFlags.get()) }
    fun toggle(flag: Int) {
        flags = flags xor flag
        preferences.recommendationSearchFlags.set(flags)
    }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(SYMR.strings.rec_services_to_search), style = MaterialTheme.typography.titleSmall)
            FlagRow(SYMR.strings.rec_group_source, SearchFlags.hasIncludeSources(flags)) { toggle(SearchFlags.INCLUDE_SOURCES) }
            FlagRow(SYMR.strings.rec_group_tracker, SearchFlags.hasIncludeTrackers(flags)) { toggle(SearchFlags.INCLUDE_TRACKERS) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(MR.strings.action_settings), style = MaterialTheme.typography.titleSmall)
            FlagRow(SYMR.strings.rec_hide_library_entries, SearchFlags.hasHideLibraryResults(flags)) {
                toggle(SearchFlags.HIDE_LIBRARY_RESULTS)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Button(
                onClick = onSearchRequest,
                enabled = SearchFlags.hasIncludeSources(flags) || SearchFlags.hasIncludeTrackers(flags),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(SYMR.strings.rec_search))
            }
        }
    }
}

@Composable
private fun FlagRow(label: StringResource, checked: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(stringResource(label))
    }
}
