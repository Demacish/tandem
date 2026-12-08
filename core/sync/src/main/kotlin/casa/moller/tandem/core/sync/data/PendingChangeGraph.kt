package casa.moller.tandem.core.sync.data

import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.model.diagnostics.OutboxProblem

/**
 * "Väntande ändringar": which outbox rows go together when the user throws one away. Pure, over
 * one account's rows.
 *
 * A row takes with it every row that (transitively) `depends_on` it, as `OutboxDao.deleteWithDependents`
 * does. A CREATE of an object made on the phone also takes every other row of that object (they can
 * never be sent without it) and, for a recipe, its `recipe` rows ("Klart!", "Vill laga", views),
 * which `OutboxDao.deleteUnsentObjects` removes anyway. A recipe edit in conflict takes the picture
 * change that came with it, as "Släng ändringen" on the recipe does (`OfflineFirstRecipeEditRepository.discard`).
 * A row being sent right now never goes.
 */
internal object PendingChangeGraph {

    /** The rows that go when [ids] are thrown away, [ids] included (in send order). */
    fun discardSet(rows: List<OutboxEntity>, ids: Collection<Long>): List<Long> {
        val byId = rows.associateBy { it.id }
        val chosen = LinkedHashSet<Long>()
        var level = ids.filter { byId[it]?.state?.let { state -> state != OutboxState.IN_FLIGHT } == true }
        while (level.isNotEmpty()) {
            chosen += level
            val added = level.mapNotNull { byId[it] }
            level = rows.filter { row -> row.id !in chosen && row.state != OutboxState.IN_FLIGHT && added.any { row.goesWith(it) } }
                .map { it.id }
        }
        return chosen.sorted()
    }

    /** True when this row cannot stay once [other] is thrown away. */
    private fun OutboxEntity.goesWith(other: OutboxEntity): Boolean {
        if (dependsOn == other.id) return true
        val createdOnPhone = other.op == OutboxOps.CREATE && (other.localId ?: 0L) < 0L
        if (createdOnPhone && entity == other.entity && localId == other.localId) return true
        if (createdOnPhone && isRecipeOf(other)) return true
        return other.isRecipeConflict() && op == OutboxOps.RECIPE_IMAGE && entity == OutboxEntities.RECIPE_EDIT && sameObject(other)
    }

    /** This row changes the recipe that [other], an edit row, creates or edits. */
    private fun OutboxEntity.isRecipeOf(other: OutboxEntity): Boolean =
        other.entity == OutboxEntities.RECIPE_EDIT && entity == OutboxEntities.RECIPE && serverId == other.localId

    private fun OutboxEntity.isRecipeConflict(): Boolean = entity == OutboxEntities.RECIPE_EDIT && op != OutboxOps.RECIPE_IMAGE &&
        state == OutboxState.FAILED && lastError?.let(OutboxHealth::problemOf) == OutboxProblem.CONFLICT

    private fun OutboxEntity.sameObject(other: OutboxEntity): Boolean =
        (localId != null && localId == other.localId) || (serverId != null && serverId == other.serverId)
}
