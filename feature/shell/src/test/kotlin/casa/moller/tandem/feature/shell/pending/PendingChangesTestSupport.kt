package casa.moller.tandem.feature.shell.pending

import androidx.compose.runtime.Composable
import casa.moller.tandem.core.data.sync.PendingChangesRepository
import casa.moller.tandem.core.model.diagnostics.OutboxKind
import casa.moller.tandem.core.model.diagnostics.OutboxProblem
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.error.TandemError
import casa.moller.tandem.core.model.sync.PendingAction
import casa.moller.tandem.core.model.sync.PendingChange
import casa.moller.tandem.core.model.sync.PendingChanges
import casa.moller.tandem.core.model.sync.PendingStatus
import casa.moller.tandem.core.model.sync.SyncPause
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow

/** A [PendingChangesRepository] over a list the test sets: retry and discard change it like the real one. */
internal class FakePendingChangesRepository(initial: PendingChanges = PendingChanges(available = true)) : PendingChangesRepository {
    val changes = MutableStateFlow(initial)
    val calls = mutableListOf<String>()
    var failing = false

    override fun observeChanges() = changes

    override fun syncNow() {
        calls += "sync"
    }

    override suspend fun retry(id: Long): Outcome<Int> = requeue(listOf(id))

    override suspend fun retryAll(): Outcome<Int> = requeue(changes.value.changes.filter { it.canRetry }.map { it.id })

    override suspend fun discard(id: Long): Outcome<Int> {
        val change = changes.value.changes.firstOrNull { it.id == id } ?: return Outcome.Success(0)
        return remove(listOf(id) + change.discardsWith)
    }

    override suspend fun discardAll(): Outcome<Int> = remove(changes.value.changes.filter { it.canDiscard }.map { it.id })

    private fun requeue(ids: List<Long>): Outcome<Int> {
        calls += "retry:$ids"
        if (failing) return Outcome.Failure(TandemError.Unknown("test"))
        val chosen = changes.value.changes.filter { it.id in ids && it.canRetry }.map { it.id }.toSet()
        changes.value = changes.value.copy(
            changes = changes.value.changes.map { if (it.id in chosen) it.copy(status = PendingStatus.WAITING, problem = null) else it },
        )
        return Outcome.Success(chosen.size)
    }

    private fun remove(ids: List<Long>): Outcome<Int> {
        calls += "discard:$ids"
        if (failing) return Outcome.Failure(TandemError.Unknown("test"))
        val before = changes.value.changes.size
        changes.value = changes.value.copy(changes = changes.value.changes.filterNot { it.id in ids })
        return Outcome.Success(before - changes.value.changes.size)
    }
}

/** The page with a fixed state; records the actions. */
internal class FixedPendingChangesPage(private val state: PendingChangesUiState = PENDING_MIXED) : PendingChangesPage {
    val actions = mutableListOf<PendingChangesAction>()

    @Composable
    override fun PendingChanges(onNavigateBack: () -> Unit, onOpenRecipe: (Long) -> Unit, onOpenWeek: () -> Unit) {
        PendingChangesScreen(
            state = state,
            onAction = { actions += it },
            onNavigateBack = onNavigateBack,
            onOpenRecipe = onOpenRecipe,
            onOpenWeek = onOpenWeek,
        )
    }
}

/** 8 December 2026, 14:32 UTC and a few minutes before. */
private val MADE = Instant.parse("2026-12-08T14:32:00Z")

internal val CHANGE_MILK_CHECKED = PendingChange(
    id = 1,
    kind = OutboxKind.SHOPPING_ENTRY,
    action = PendingAction.CHECK,
    name = "Mjölk",
    createdAt = MADE,
    status = PendingStatus.NEEDS_ATTENTION,
    problem = OutboxProblem.BAD_REQUEST,
)

internal val CHANGE_LASAGNE_EDITED = PendingChange(
    id = 2,
    kind = OutboxKind.RECIPE_EDIT,
    action = PendingAction.CHANGE,
    name = "Lasagne",
    createdAt = Instant.parse("2026-12-08T14:35:00Z"),
    status = PendingStatus.CONFLICT,
    problem = OutboxProblem.CONFLICT,
    recipeId = 42,
)

internal val CHANGE_LIST_RECIPE = PendingChange(
    id = 3,
    kind = OutboxKind.SHOPPING_RECIPE,
    action = PendingAction.ADD,
    name = "Pannkakor",
    createdAt = Instant.parse("2026-12-08T14:40:00Z"),
    status = PendingStatus.WAITING,
    problem = OutboxProblem.SERVER_ERROR,
    nextAttempt = Instant.parse("2026-12-08T14:56:00Z"),
    discardsWith = listOf(4),
)

internal val CHANGE_EGGS_ADDED = PendingChange(
    id = 4,
    kind = OutboxKind.SHOPPING_ENTRY,
    action = PendingAction.ADD,
    name = "Ägg",
    createdAt = Instant.parse("2026-12-08T14:41:00Z"),
    status = PendingStatus.WAITING,
    waitsFor = 3,
)

internal val CHANGE_COOKED = PendingChange(
    id = 5,
    kind = OutboxKind.COOK_LOG,
    action = PendingAction.COOKED,
    name = "Lasagne",
    createdAt = Instant.parse("2026-12-08T14:45:00Z"),
    status = PendingStatus.SENDING,
)

internal val CHANGE_MEAL_CONFLICT = PendingChange(
    id = 6,
    kind = OutboxKind.MEAL_PLAN,
    action = PendingAction.CHANGE,
    name = "Tacos",
    createdAt = Instant.parse("2026-12-08T14:20:00Z"),
    status = PendingStatus.CONFLICT,
    problem = OutboxProblem.CONFLICT,
)

/** Two stopped (one refused, one conflict) and three on their way, one held back after a server error. */
internal val PENDING_MIXED = PendingChangesUiState(
    loading = false,
    available = true,
    stopped = listOf(CHANGE_MILK_CHECKED, CHANGE_LASAGNE_EDITED),
    waiting = listOf(CHANGE_LIST_RECIPE, CHANGE_EGGS_ADDED, CHANGE_COOKED),
)

/** Waiting while the sync is paused (no network), plus a meal conflict and a change without a name. */
internal val PENDING_PAUSED = PendingChangesUiState(
    loading = false,
    available = true,
    stopped = listOf(CHANGE_MEAL_CONFLICT),
    waiting = listOf(
        CHANGE_EGGS_ADDED.copy(waitsFor = null),
        PendingChange(
            id = 7,
            kind = OutboxKind.RECIPE_BOOK_ENTRY,
            action = PendingAction.REMOVE,
            name = null,
            createdAt = Instant.parse("2026-12-08T14:50:00Z"),
            status = PendingStatus.WAITING,
        ),
    ),
    pause = SyncPause.OFFLINE,
)

internal val PENDING_EMPTY = PendingChangesUiState(loading = false, available = true)

internal val PENDING_DEMO = PendingChangesUiState(loading = false, available = false)

/** "Släng" on the list recipe: the entry that waits for it goes too. */
internal val PENDING_DISCARD_ONE = PENDING_MIXED.copy(discard = DiscardPrompt.One(CHANGE_LIST_RECIPE, listOf(CHANGE_EGGS_ADDED)))

internal val PENDING_DISCARD_ALL = PENDING_MIXED.copy(discard = DiscardPrompt.All(count = 4))

/** The model behind [PENDING_MIXED], for the ViewModel. */
internal val MIXED_CHANGES = PendingChanges(
    available = true,
    changes = listOf(CHANGE_MILK_CHECKED, CHANGE_LASAGNE_EDITED, CHANGE_LIST_RECIPE, CHANGE_EGGS_ADDED, CHANGE_COOKED),
)
