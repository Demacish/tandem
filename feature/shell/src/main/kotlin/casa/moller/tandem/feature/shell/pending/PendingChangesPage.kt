package casa.moller.tandem.feature.shell.pending

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import casa.moller.tandem.feature.shell.R

// Mer → Väntande ändringar as the shell shows it. Kept apart from SettingsPages (like FastPushPage)
// so the shell's own tests show the stateless screen without Hilt.

/** The pending changes page. Production: [RoutePendingChangesPage]; shell tests pass a fixed state. */
@Stable
internal interface PendingChangesPage {
    @Composable
    fun PendingChanges(onNavigateBack: () -> Unit, onOpenRecipe: (Long) -> Unit, onOpenWeek: () -> Unit)
}

/** The real page with its [PendingChangesViewModel]. */
internal object RoutePendingChangesPage : PendingChangesPage {
    @Composable
    override fun PendingChanges(onNavigateBack: () -> Unit, onOpenRecipe: (Long) -> Unit, onOpenWeek: () -> Unit) {
        val viewModel: PendingChangesViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val resources = LocalResources.current
        LaunchedEffect(viewModel, snackbarHostState) {
            viewModel.effect.collect { effect ->
                val text = when (effect) {
                    is PendingChangesEffect.Counted -> resources.getQuantityString(effect.text, effect.count, effect.count)
                    PendingChangesEffect.Failed -> resources.getString(R.string.pending_message_failed)
                }
                snackbarHostState.showSnackbar(text)
            }
        }
        PendingChangesScreen(
            state = state,
            onAction = viewModel::onAction,
            onNavigateBack = onNavigateBack,
            onOpenRecipe = onOpenRecipe,
            onOpenWeek = onOpenWeek,
            snackbarHostState = snackbarHostState,
        )
    }
}
