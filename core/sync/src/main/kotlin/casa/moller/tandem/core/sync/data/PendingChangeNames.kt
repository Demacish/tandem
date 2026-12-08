package casa.moller.tandem.core.sync.data

import casa.moller.tandem.core.database.TandemDatabase
import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxEntity
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.model.sync.PendingAction
import casa.moller.tandem.core.sync.drink.DrinkPayloads
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * "Väntande ändringar": what an outbox row did and to what, for people. The name comes from the
 * payload when it carries one (a new entry, an edited recipe) and else from the phone's copy of the
 * object; null when neither has it (an object removed on the phone). One instance per listing: the
 * whole food and meal type lists are read at most once.
 */
internal class PendingChangeNames(private val database: TandemDatabase, private val accountId: String) {
    private val recipeNames = HashMap<Long, String?>()
    private var foods: Map<Long, String>? = null
    private var mealTypes: Map<Long, String>? = null
    private var keywords: Map<Long, String>? = null

    suspend fun nameOf(row: OutboxEntity): String? = payloadName(row) ?: storedName(row)

    private fun payloadName(row: OutboxEntity): String? {
        // A recipe row's payload names ids, a picture row's a file: neither carries the name.
        if (row.entity == OutboxEntities.RECIPE || row.op == OutboxOps.RECIPE_IMAGE) return null
        val body = parse(row.payload) ?: return null
        return body.text("name")
            ?: body.text("title")
            ?: (body["food"] as? JsonObject)?.text("name")
            ?: (body["recipe"] as? JsonObject)?.text("name")
    }

    private suspend fun storedName(row: OutboxEntity): String? {
        val id = row.localId ?: row.serverId ?: return null
        return when (row.entity) {
            OutboxEntities.SHOPPING_ENTRY -> database.shoppingDao().getEntriesByLocalIds(accountId, listOf(id)).firstOrNull()?.foodName
            OutboxEntities.SHOPPING_LIST_RECIPE -> database.shoppingDao().getListRecipe(accountId, id)?.let { it.recipeName ?: it.name }
            OutboxEntities.MEAL_PLAN -> database.mealPlanDao().get(accountId, id)?.let { it.title.ifBlank { it.recipeName.orEmpty() } }
            OutboxEntities.RECIPE_BOOK -> database.recipeBookDao().getBook(accountId, id)?.name
            OutboxEntities.RECIPE_BOOK_ENTRY -> database.recipeBookDao().getEntry(accountId, id)?.recipeId?.let { recipeName(it) }
            OutboxEntities.RECIPE, OutboxEntities.RECIPE_EDIT -> recipeName(id)
            OutboxEntities.INVENTORY_LOCATION -> database.pantryDao().getLocation(accountId, id)?.name
            OutboxEntities.INVENTORY_ENTRY -> database.pantryDao().getEntry(accountId, id)?.foodName
            OutboxEntities.FOOD_ALIAS -> database.foodAliasDao().get(accountId, id)?.foodName
            OutboxEntities.DRINK -> database.drinkDraftDao().get(accountId, id)?.name
            OutboxEntities.FOOD -> foodNames()[id]
            OutboxEntities.MEAL_TYPE -> mealTypeNames()[id]
            OutboxEntities.KEYWORD -> keywordNames()[id]
            else -> null
        }?.trim()?.ifEmpty { null }
    }

    private suspend fun recipeName(id: Long): String? = recipeNames.getOrPut(id) { database.shoppingDao().getRecipeName(accountId, id) }

    private suspend fun foodNames(): Map<Long, String> =
        foods ?: database.referenceDao().getFoods(accountId).associate { it.id to it.name }.also { foods = it }

    private suspend fun mealTypeNames(): Map<Long, String> =
        mealTypes ?: database.referenceDao().getMealTypes(accountId).associate { it.id to it.name }.also { mealTypes = it }

    private suspend fun keywordNames(): Map<Long, String> =
        keywords ?: database.drinkDraftDao().getKeywords(accountId).associate { it.id to it.name }.also { keywords = it }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** What row [row] does, for the row's text. */
        fun actionOf(row: OutboxEntity): PendingAction = when (row.op) {
            OutboxOps.VIEW_LOG -> PendingAction.VIEW

            OutboxOps.COOK_LOG -> PendingAction.COOKED

            OutboxOps.RECIPE_IMAGE -> PendingAction.PHOTO

            OutboxOps.CREATE -> PendingAction.ADD

            OutboxOps.DELETE -> PendingAction.REMOVE

            OutboxOps.BULK_CHECK -> when (parse(row.payload)?.flag("checked")) {
                true -> PendingAction.CHECK
                false -> PendingAction.UNCHECK
                null -> PendingAction.CHANGE
            }

            OutboxOps.RECIPE_KEYWORDS -> when (DrinkPayloads.changesOf(row.payload)?.wantToCook) {
                true -> PendingAction.ADD
                false -> PendingAction.REMOVE
                null -> PendingAction.CHANGE
            }

            else -> PendingAction.CHANGE
        }

        private fun parse(payload: String): JsonObject? = runCatching { json.parseToJsonElement(payload) }.getOrNull() as? JsonObject

        private fun JsonObject.text(field: String): String? =
            (this[field] as? JsonPrimitive)?.takeUnless { it is JsonNull || !it.isString }?.contentOrNull?.trim()?.ifEmpty { null }

        private fun JsonObject.flag(field: String): Boolean? = (this[field] as? JsonPrimitive)?.booleanOrNull
    }
}
