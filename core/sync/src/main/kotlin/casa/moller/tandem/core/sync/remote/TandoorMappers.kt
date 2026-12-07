package casa.moller.tandem.core.sync.remote

import casa.moller.tandem.core.database.dao.CookLogFact
import casa.moller.tandem.core.database.dao.CookStatistics
import casa.moller.tandem.core.database.dao.CookStatsRow
import casa.moller.tandem.core.database.dao.RecipeIndexEntry
import casa.moller.tandem.core.database.dao.RecipeOverviewWrite
import casa.moller.tandem.core.database.entity.CookLogEntity
import casa.moller.tandem.core.database.entity.CookLogState
import casa.moller.tandem.core.database.entity.FoodEntity
import casa.moller.tandem.core.database.entity.KeywordEntity
import casa.moller.tandem.core.database.entity.MealPlanEntity
import casa.moller.tandem.core.database.entity.MealTypeEntity
import casa.moller.tandem.core.database.entity.RecipeOverviewEntity
import casa.moller.tandem.core.database.entity.UnitEntity
import casa.moller.tandem.core.model.cooklog.CookLogDraft
import casa.moller.tandem.core.model.preferences.UserPreferences
import casa.moller.tandem.core.model.recipe.Food
import casa.moller.tandem.core.model.recipe.Ingredient
import casa.moller.tandem.core.model.recipe.Keyword
import casa.moller.tandem.core.model.recipe.MeasurementUnit
import casa.moller.tandem.core.model.recipe.NutritionPresence
import casa.moller.tandem.core.model.recipe.Recipe
import casa.moller.tandem.core.model.recipe.RecipeQuery
import casa.moller.tandem.core.model.recipe.RecipeSort
import casa.moller.tandem.core.model.recipe.Step
import casa.moller.tandem.core.model.recipe.StepFlow
import casa.moller.tandem.core.model.recipe.StepRecipeRef
import casa.moller.tandem.core.model.recipe.UnitConversion
import casa.moller.tandem.core.network.api.RecipeListQuery
import casa.moller.tandem.core.network.api.RecipeSortOrder
import casa.moller.tandem.core.network.dto.CookLogDto
import casa.moller.tandem.core.network.dto.FoodDto
import casa.moller.tandem.core.network.dto.IngredientDto
import casa.moller.tandem.core.network.dto.KeywordDto
import casa.moller.tandem.core.network.dto.MealPlanDto
import casa.moller.tandem.core.network.dto.MealTypeDto
import casa.moller.tandem.core.network.dto.RecipeDto
import casa.moller.tandem.core.network.dto.RecipeFlatDto
import casa.moller.tandem.core.network.dto.RecipeOverviewDto
import casa.moller.tandem.core.network.dto.StepDto
import casa.moller.tandem.core.network.dto.UnitDto
import casa.moller.tandem.core.network.dto.UserPreferenceDto
import casa.moller.tandem.core.network.json.TandoorDates
import kotlin.math.floor
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

// Tandoor DTOs (core:network) -> core:model and Room rows (core:database), plan 5.2 "mappers
// DTO <-> Entity <-> Model". Tolerant like the DTOs (plan 3.6): an object without an id is
// skipped, never a crash. Entity -> model mapping lives in core:database's mapper package.

private const val DAY_LENGTH = 10

/** Epoch milliseconds of a Tandoor date-time in any of its ISO-8601 shapes, or null. */
internal fun tandoorMillis(value: String?): Long? = TandoorDates.parseInstantOrNull(value)?.toEpochMilli()

/** A Tandoor date-time as [Instant], or null. */
internal fun tandoorInstant(value: String?): Instant? = tandoorMillis(value)?.let { Instant.fromEpochMilliseconds(it) }

/**
 * The calendar day of a Tandoor date-time in the offset it was sent with, the day the household
 * planned for (FACTS "Fas 1 g"): `2000-01-15T18:00:00+02:00` -> 2000-01-15. Null when unreadable.
 */
internal fun tandoorDay(value: String?): LocalDate? {
    val text = value?.trim() ?: return null
    if (text.length < DAY_LENGTH) return null
    return try {
        LocalDate.parse(text.substring(0, DAY_LENGTH))
    } catch (e: IllegalArgumentException) {
        null
    }
}

// ---------------------------------------------------------------- recipes

/** One `recipe/flat` element as an index entry (relative image paths resolved). */
internal fun RecipeFlatDto.toIndexEntry(images: ImageResolver): RecipeIndexEntry? {
    val recipeId = id ?: return null
    return RecipeIndexEntry(serverId = recipeId, name = name, imageUrl = images.resolve(image))
}

/** One `recipe/` list result as an overview row plus its keyword labels. */
internal fun RecipeOverviewDto.toOverviewWrite(accountId: String, images: ImageResolver): RecipeOverviewWrite? {
    val recipeId = id ?: return null
    return RecipeOverviewWrite(
        overview = RecipeOverviewEntity(
            accountId = accountId,
            serverId = recipeId,
            name = name,
            description = description?.takeIf { it.isNotBlank() },
            imageUrl = images.resolve(image),
            workingMinutes = workingTime.coerceAtLeast(0),
            waitingMinutes = waitingTime.coerceAtLeast(0),
            rating = rating,
            lastCookedEpochMillis = tandoorMillis(lastCooked),
            isNew = isNew,
            isPrivate = isPrivate,
            createdAtEpochMillis = tandoorMillis(createdAt),
            updatedAtEpochMillis = tandoorMillis(updatedAt),
        ),
        keywords = keywords.mapNotNull { keyword ->
            keyword.id?.let { KeywordEntity(accountId = accountId, id = it, name = keyword.label) }
        },
    )
}

/**
 * `GET /api/recipe/{id}/` as core:model's [Recipe]. Steps and ingredients keep the server's
 * values unchanged (notes, original text, every `conversions` entry: core:domain's web parity
 * depends on them, see `RecipeDisplay`).
 */
internal fun RecipeDto.toRecipe(images: ImageResolver): Recipe? {
    val recipeId = id ?: return null
    return Recipe(
        id = recipeId,
        name = name,
        description = description?.takeIf { it.isNotBlank() },
        imageUrl = images.resolve(image),
        servings = servings.coerceAtLeast(1),
        servingsText = servingsText,
        workingMinutes = workingTime.coerceAtLeast(0),
        waitingMinutes = waitingTime.coerceAtLeast(0),
        rating = rating,
        lastCooked = tandoorInstant(lastCooked),
        keywords = keywords.mapNotNull { it.toKeyword() },
        steps = steps.mapIndexed { index, step -> step.toStep(index, images) },
        sourceUrl = sourceUrl?.takeIf { it.isNotBlank() },
        isPrivate = isPrivate,
        showIngredientOverview = showIngredientOverview,
        nutrition = nutritionPresence(),
        diameter = diameter,
        diameterText = diameterText,
        createdAt = tandoorInstant(createdAt),
        updatedAt = tandoorInstant(updatedAt),
    )
}

private fun RecipeDto.nutritionPresence(): NutritionPresence = when {
    hasProperties -> NutritionPresence.PROPERTIES
    hasLegacyNutrition -> NutritionPresence.LEGACY
    else -> NutritionPresence.NONE
}

private fun StepDto.toStep(index: Int, images: ImageResolver): Step {
    // The table's "Bygger på" rides in the text as a comment (StepFlow); the app shows the text without it.
    val flow = StepFlow.parse(instruction)
    return Step(
        id = id ?: -(index + 1L),
        name = name,
        instruction = flow.text,
        timeMinutes = time.coerceAtLeast(0),
        order = order,
        ingredients = ingredients.mapIndexed { position, ingredient -> ingredient.toIngredient(position) },
        showAsHeader = showAsHeader,
        showIngredientsTable = showIngredientsTable,
        stepRecipe = stepRecipe?.let { StepRecipeRef(recipeId = it, name = stepRecipeName()) },
        imageUrl = images.resolve(filePreview()),
        buildsOn = flow.buildsOn,
    )
}

private fun IngredientDto.toIngredient(position: Int): Ingredient = Ingredient(
    id = id ?: -(position + 1L),
    food = food?.toFood(),
    unit = unit?.toUnit(),
    amount = amount,
    note = note,
    isHeader = isHeader,
    noAmount = noAmount,
    originalText = originalText,
    order = order,
    conversions = conversionList().map { UnitConversion(amount = it.amount, unitName = it.unit.orEmpty()) },
)

private fun FoodDto.toFood(): Food = Food(id = id ?: 0, name = name, pluralName = pluralName, onHand = onHand ?: false)

private fun UnitDto.toUnit(): MeasurementUnit = MeasurementUnit(id = id ?: 0, name = name, pluralName = pluralName, baseUnit = baseUnit)

internal fun KeywordDto.toKeyword(): Keyword? {
    val keywordId = id ?: return null
    return Keyword(id = keywordId, name = name.ifBlank { label }, description = description, parentId = parent)
}

// ---------------------------------------------------------------- small tables

internal fun KeywordDto.toEntity(accountId: String): KeywordEntity? {
    val keywordId = id ?: return null
    return KeywordEntity(
        accountId = accountId,
        id = keywordId,
        name = name.ifBlank { label },
        description = description,
        parentId = parent,
        fullName = fullName.takeIf { it.isNotBlank() },
    )
}

internal fun FoodDto.toEntity(accountId: String): FoodEntity? {
    val foodId = id ?: return null
    return FoodEntity(
        accountId = accountId,
        id = foodId,
        name = name,
        pluralName = pluralName,
        onHand = onHand ?: false,
        ignoreShopping = ignoreShopping,
        supermarketCategoryId = ((supermarketCategory as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull,
        // Fas S (hemma-data lane): what "Kan laga nu" counts besides on hand (FACTS "Fas S a").
        substituteOnHand = substituteOnHand,
        substituteIds = substituteIdsJson(substitute),
        recipeId = ((recipe as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull,
        // Fas S komplettering: the food tree (substitutes through children and siblings in stock).
        parentId = parent,
        substituteSiblings = substituteSiblings,
        substituteChildren = substituteChildren,
    )
}

/** The direct substitutes' ids of a food (`substitute: [{id, name, plural_name}]`) as the JSON array `food.substitute_ids` stores. */
internal fun substituteIdsJson(substitute: JsonElement?): String {
    val ids = (substitute as? JsonArray).orEmpty().mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull }
    return ids.distinct().joinToString(prefix = "[", postfix = "]", separator = ",")
}

/** `food.substitute_ids` back as ids (a broken value is no substitutes). */
internal fun substituteIdsOf(json: String): Set<Long> =
    json.trim().removePrefix("[").removeSuffix("]").split(',').mapNotNullTo(HashSet()) { it.trim().toLongOrNull() }

internal fun UnitDto.toEntity(accountId: String): UnitEntity? {
    val unitId = id ?: return null
    return UnitEntity(
        accountId = accountId,
        id = unitId,
        name = name,
        pluralName = pluralName,
        description = description,
        baseUnit = baseUnit,
    )
}

internal fun MealTypeDto.toEntity(accountId: String): MealTypeEntity? {
    val typeId = id ?: return null
    return MealTypeEntity(accountId = accountId, id = typeId, name = name, typeOrder = order, time = time, color = color)
}

/**
 * A meal plan entry, keyed by its server id. Days are taken in the offset the server sent
 * (FACTS "Fas 1 g"); entries without a readable `from_date` are skipped.
 */
internal fun MealPlanDto.toEntity(accountId: String): MealPlanEntity? {
    val entryId = id ?: return null
    val from = tandoorDay(fromDate) ?: return null
    val to = tandoorDay(toDate)?.takeIf { it >= from } ?: from
    return MealPlanEntity(
        accountId = accountId,
        localId = entryId,
        serverId = entryId,
        title = title,
        recipeId = recipe?.id,
        servings = servings,
        note = note,
        fromDate = from.toString(),
        toDate = to.toString(),
        fromRaw = fromDate,
        toRaw = toDate,
        mealTypeId = mealType?.id ?: 0,
        shopping = shopping,
        createdBy = createdBy,
        // Phase 2 (matsedel lane): the name before the recipe's overview is stored (absent without a recipe).
        recipeName = recipeName ?: recipe?.name,
    )
}

/** The preferences the app follows (plan 3.2). */
internal fun UserPreferenceDto.toModel(): UserPreferences = UserPreferences(
    useFractions = useFractions,
    ingredientDecimals = ingredientDecimals,
    defaultUnit = defaultUnit,
    useKj = useKj,
    showStepIngredients = showStepIngredients,
    defaultMealTypeId = defaultMealType?.id,
    shoppingAutoSyncSeconds = shoppingAutoSync,
    mealPlanAutoAddShopping = mealplanAutoaddShopping,
    mealPlanAutoExcludeOnHand = mealplanAutoexcludeOnhand,
    mealPlanAutoIncludeRelated = mealplanAutoincludeRelated,
    defaultDelayHours = defaultDelay,
    filterToSupermarket = filterToSupermarket,
    shoppingRecentDays = shoppingRecentDays,
    shoppingAddOnHand = shoppingAddOnhand,
    commentsEnabled = comments,
)

// ---------------------------------------------------------------- cook log

/**
 * "Times cooked", "last cooked" and the user's own rating per recipe, counted from the cook log
 * (FACTS "Fas 1 c": `last_cooked` is always null in 2.6.13, `-times_cooked` answers 500, and
 * lists carry `rating` only when sorted by it) with the shared rules of [CookStatistics]: the
 * rating is the average of the logged-in user's own rated entries, rounded half up like the
 * detail's `rating` (FACTS "Fas 1 d": 5, 4, 5 -> 5.0; 4 and no rating -> 4.0); other members'
 * entries are ignored (the log is space-wide).
 *
 * @param ownUserId the logged-in Tandoor user; null computes no ratings.
 */
internal fun List<CookLogDto>.toCookStats(ownUserId: Long? = null): List<CookStatsRow> = CookStatistics.of(
    mapNotNull { log ->
        log.recipe?.let { recipeId ->
            CookLogFact(
                recipeId = recipeId,
                cookedAtEpochMillis = tandoorMillis(log.createdAt),
                rating = log.rating,
                own = ownUserId != null && log.createdBy?.id == ownUserId,
            )
        }
    },
)

/** A server cook-log entry as a `cook_log` row (`local_id` = server id); null without id or recipe. */
internal fun CookLogDto.toEntity(accountId: String): CookLogEntity? {
    val serverId = id ?: return null
    return CookLogEntity(
        accountId = accountId,
        localId = serverId,
        serverId = serverId,
        recipeId = recipe ?: return null,
        // Tandoor 2.7 sends a decimal (8.0, or 2.5 typed in the web): half up, at least 1, like "Klart!".
        servings = CookLogDraft.servingsOf(servings),
        rating = rating,
        comment = comment,
        createdBy = createdBy?.id,
        cookedAtEpochMillis = tandoorMillis(createdAt),
        state = CookLogState.SYNCED,
    )
}

// ---------------------------------------------------------------- recipe search

/**
 * The server side of a recipe list query (plan 3.3): text, keywords and foods (all must match:
 * `keywords_and`, `foods_and`), rating and sort map to `GET /api/recipe/` filters;
 * [RecipeQuery.maxTotalMinutes] and [RecipeQuery.onlyOffline] have no server filter and are
 * applied locally afterwards. Sorting by
 * times cooked uses `-lastcooked`, because `-times_cooked` answers 500 on 2.6 (FACTS "Fas 1 c").
 */
internal fun RecipeQuery.toListQuery(): RecipeListQuery = RecipeListQuery(
    text = text.trim().takeIf { it.isNotEmpty() },
    keywordsAnd = keywordIds,
    foodsAnd = foodIds,
    ratingAtLeast = minRating?.let { floor(it).toInt() }?.coerceIn(0, MAX_RATING),
    sortOrder = when (sort) {
        RecipeSort.NAME -> RecipeSortOrder.NAME
        RecipeSort.RATING -> RecipeSortOrder.RATING_DESC
        RecipeSort.LAST_COOKED, RecipeSort.TIMES_COOKED -> RecipeSortOrder.LAST_COOKED_DESC
        RecipeSort.NEWEST -> RecipeSortOrder.CREATED_DESC
        RecipeSort.TOTAL_TIME -> null
    },
    pageSize = RecipeListQuery.MAX_PAGE_SIZE,
)

private const val MAX_RATING = 5
