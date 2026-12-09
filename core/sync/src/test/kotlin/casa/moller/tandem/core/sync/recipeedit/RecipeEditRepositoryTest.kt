package casa.moller.tandem.core.sync.recipeedit

import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.data.DataProblem
import casa.moller.tandem.core.data.recipe.RecipeEditProblem
import casa.moller.tandem.core.database.entity.OutboxEntities
import casa.moller.tandem.core.database.entity.OutboxOps
import casa.moller.tandem.core.database.entity.OutboxState
import casa.moller.tandem.core.domain.recipe.IngredientDistribution
import casa.moller.tandem.core.domain.recipe.IngredientMove
import casa.moller.tandem.core.model.error.Outcome
import casa.moller.tandem.core.model.recipe.DraftIngredient
import casa.moller.tandem.core.model.recipe.DraftStep
import casa.moller.tandem.core.model.recipe.RecipeDraft
import casa.moller.tandem.core.model.recipe.RecipeEditStatus
import casa.moller.tandem.core.sync.account.ActiveSource
import casa.moller.tandem.core.sync.account.DEMO_ACCOUNT_ID
import casa.moller.tandem.core.sync.testing.SyncTestGraph
import casa.moller.tandem.core.sync.testing.SyncTestGraph.Companion.ACCOUNT_ID
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode

/**
 * The recipe editor's writes (#22, plan §8.9) against a stateful Tandoor answering in the recorded
 * shapes of BOTH 2.6.13 and 2.7.1 ([FakeRecipeEditTandoor]): a recipe created offline (in the list
 * at once, POSTed with foods and units by name, its temporary id rewritten), an edit PATCHed with
 * the step and ingredient ids (an omitted step is deleted, the stored copy is not overwritten by a
 * sync meanwhile), a conflict held back with the server's version shown and the edit kept, a
 * delete, the photo, guests and demo mode.
 */
@RunWith(AndroidJUnit4::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class RecipeEditRepositoryTest {
    private fun forEachVersion(block: suspend RecipeEditEnv.() -> Unit) = RecipeEditEnv.forEachVersion(block)

    private fun <T> ok(outcome: Outcome<T>): T {
        assertTrue("$outcome", outcome is Outcome.Success)
        return (outcome as Outcome.Success).value
    }

    private fun failure(outcome: Outcome<*>) = (outcome as? Outcome.Failure)?.error

    // ------------------------------------------------------------------ create

    @Test
    fun aRecipeCreatedOfflineIsInTheListAtOnceAndPostedWithFoodsAndUnitsByName() = forEachVersion {
        graph.network.online.value = false
        val id = ok(repo.createRecipe(newRecipe()))
        assertTrue("temporary id", id < 0)
        assertTrue("Fiskgratäng" in storedNames())
        val stored = checkNotNull(graph.recipes.observeStoredRecipe(id).first().recipe)
        assertEquals(2, stored.steps.size)
        assertEquals(listOf("torskfilé", null, "vispgrädde", "salt"), stored.steps[0].ingredients.map { it.food?.name })
        assertEquals(setOf("Husmanskost", "Fisk"), stored.keywords.map { it.name }.toSet())
        assertEquals(RecipeEditStatus.QUEUED, repo.observeEditStatus(id).first())
        val draft = checkNotNull(repo.observeDraft(id).first())
        assertEquals("Fiskgratäng", draft.name)
        assertEquals(setOf("Husmanskost", "Fisk"), draft.keywords.map { it.name }.toSet())
        assertEquals(listOf("torskfilé", null, "vispgrädde", "salt"), draft.steps[0].ingredients.map { it.food })

        graph.network.online.value = true
        drainAll()
        val post = tandoor.callsTo("POST", "/api/recipe/").single().second
        val body = Json.parseToJsonElement(post).jsonObject
        assertEquals("[$version] internal like the web", "true", body["internal"]?.jsonPrimitive?.content)
        val steps = body["steps"]!!.jsonArray
        assertEquals("the empty step is dropped", 2, steps.size)
        val first = steps[0].jsonObject["ingredients"]!!.jsonArray
        assertEquals("""{"name":"torskfilé"}""", first[0].jsonObject["food"].toString())
        assertEquals("""{"name":"g"}""", first[0].jsonObject["unit"].toString())
        assertEquals("true", first[1].jsonObject["is_header"]?.jsonPrimitive?.content)
        assertEquals("true", first[3].jsonObject["no_amount"]?.jsonPrimitive?.content)
        val keywords = body["keywords"]!!.jsonArray.map { it.toString() }
        assertEquals(listOf("""{"id":5,"name":"Husmanskost"}""", """{"name":"Fisk"}"""), keywords)

        val server = checkNotNull(tandoor.recipeNamed("Fiskgratäng"))
        val serverId = server["id"]!!.jsonPrimitive.long
        assertTrue("the temporary rows are gone", graph.real.recipeDao().getListItems(ACCOUNT_ID, listOf(id)).isEmpty())
        assertEquals(serverId, graph.real.idRewriteDao().resolve(ACCOUNT_ID, OutboxEntities.RECIPE_EDIT, id))
        // A screen still holding the temporary id sees the recipe under its server id.
        assertEquals(serverId, graph.recipes.observeStoredRecipe(id).first().recipe?.id)
        assertEquals(RecipeEditStatus.NONE, repo.observeEditStatus(id).first())
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aPhotoIsUploadedAfterTheRecipeAndItsCopyDeleted() = forEachVersion {
        val photo = File(graph.context.cacheDir, "recipe-photo-$version.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val id = ok(repo.createRecipe(newRecipe(photo = photo)))
        val rows = outbox()
        assertEquals(listOf(OutboxOps.CREATE, OutboxOps.RECIPE_IMAGE), rows.map { it.op })
        assertEquals(rows[0].id, rows[1].dependsOn)
        assertTrue(graph.recipes.observeStoredRecipe(id).first().recipe?.imageUrl?.startsWith("file://") == true)
        drainAll()
        val calls = tandoor.calls.map { it.first }
        val posted = calls.indexOfFirst { it.startsWith("POST /api/recipe/") }
        val uploaded = calls.indexOfFirst { it.startsWith("PUT /api/recipe/") }
        assertTrue("$calls", posted in 0 until uploaded)
        assertEquals(1, graph.drinkImages.deleted.size)
        val serverId = tandoor.recipeNamed("Fiskgratäng")!!["id"]!!.jsonPrimitive.long
        assertTrue(graph.recipes.observeStoredRecipe(serverId).first().recipe?.imageUrl?.contains("recipe_$serverId.jpg") == true)
    }

    @Test
    fun aMissingPhotoIsRefusedAndNothingIsSaved() = forEachVersion {
        val missing = File(graph.context.cacheDir, "not-there-${System.nanoTime()}.jpg")
        val result = repo.createRecipe(newRecipe(photo = missing))
        assertEquals(RecipeEditProblem.PHOTO_UNREADABLE.toError(), failure(result))
        assertFalse("Fiskgratäng" in storedNames())
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aNameIsRequired() = forEachVersion {
        assertEquals(RecipeEditProblem.NAME_EMPTY.toError(), failure(repo.createRecipe(RecipeDraft(name = "  "))))
        assertEquals(RecipeEditProblem.UNKNOWN_RECIPE.toError(), failure(repo.updateRecipe(NOT_STORED, newRecipe())))
    }

    // ------------------------------------------------------------------ edit

    @Test
    fun anEditIsPatchedWithTheStepAndIngredientIdsAndAnOmittedStepIsDeleted() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        assertEquals(listOf(1L, 2L, 3L), draft.steps.map { it.id })
        val edited = draft.copy(
            name = "Krämig svamppasta med timjan",
            steps = listOf(
                draft.steps[0].copy(
                    name = "Förbered allt",
                    ingredients = draft.steps[0].ingredients + DraftIngredient(amount = 1.0, unit = "tsk", food = "timjan"),
                ),
                draft.steps[2],
            ),
        )
        ok(repo.updateRecipe(PASTA, edited))
        // Shown at once, before anything was sent; a sync meanwhile keeps the edit.
        val local = checkNotNull(graph.recipes.observeStoredRecipe(PASTA).first().recipe)
        assertEquals("Krämig svamppasta med timjan", local.name)
        assertEquals(listOf("Förbered allt", "Sås"), local.steps.map { it.name })
        assertEquals(RecipeEditStatus.QUEUED, repo.observeEditStatus(PASTA).first())
        ok(graph.recipes.refreshRecipe(PASTA))
        assertEquals("Krämig svamppasta med timjan", graph.recipes.observeStoredRecipe(PASTA).first().recipe?.name)
        assertEquals("Krämig svamppasta med timjan", storedNames().first { it.startsWith("Krämig") })

        drainAll()
        val patch = Json.parseToJsonElement(tandoor.callsTo("PATCH", "/api/recipe/$PASTA/").single().second).jsonObject
        val steps = patch["steps"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf(1L, 3L), steps.map { it["id"]?.jsonPrimitive?.longOrNull })
        val ingredients = steps[0]["ingredients"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf(1L, 2L, 3L, null), ingredients.map { it["id"]?.jsonPrimitive?.longOrNull })
        assertEquals("""{"name":"timjan"}""", ingredients[3]["food"].toString())
        val keywords = patch["keywords"]!!.jsonArray.map { it.toString() }.toSet()
        val expected = setOf("""{"id":2,"name":"Pasta"}""", """{"id":3,"name":"Vegetariskt"}""")
        assertEquals("the server's keywords go by id, with the server's names", expected, keywords)
        assertEquals("the step without a file keeps it", 2, tandoor.stepsOf(PASTA).size)
        assertEquals(listOf(1L, 3L), tandoor.stepsOf(PASTA).map { it["id"]!!.jsonPrimitive.long })
        assertEquals(4, (tandoor.stepsOf(PASTA)[0]["ingredients"] as JsonArray).size)
        assertEquals(RecipeEditStatus.NONE, repo.observeEditStatus(PASTA).first())
        assertEquals("Krämig svamppasta med timjan", graph.recipes.observeStoredRecipe(PASTA).first().recipe?.name)
        assertTrue(outbox().isEmpty())
    }

    /** The table's "Bygger på" travels in the step's text as a comment, and comes back off it. */
    @Test
    fun aStepsBuildsOnIsSentInItsTextAndReadBackWithoutIt() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        val sauce = draft.steps[2]
        val edited = draft.copy(
            steps = listOf(draft.steps[0], draft.steps[1].copy(buildsOn = emptyList()), sauce.copy(buildsOn = listOf(2, 1))),
        )
        ok(repo.updateRecipe(PASTA, edited))
        val local = checkNotNull(graph.recipes.observeStoredRecipe(PASTA).first().recipe)
        assertEquals(listOf(null, emptyList(), listOf(1, 2)), local.steps.sortedBy { it.order }.map { it.buildsOn })
        assertEquals(sauce.instruction.trim(), local.steps.sortedBy { it.order }[2].instruction)

        drainAll()
        val patch = Json.parseToJsonElement(tandoor.callsTo("PATCH", "/api/recipe/$PASTA/").single().second).jsonObject
        val sent = patch["steps"]!!.jsonArray.map { it.jsonObject["instruction"]!!.jsonPrimitive.content }
        assertEquals("${sauce.instruction.trim()}\n\n<!-- tandem:bygger-på=1,2 -->", sent[2])
        assertEquals(draft.steps[0].instruction.trim(), sent[0])
        ok(graph.recipes.refreshRecipe(PASTA))
        val fetched = checkNotNull(graph.recipes.observeStoredRecipe(PASTA).first().recipe).steps.sortedBy { it.order }
        assertEquals(listOf(null, emptyList(), listOf(1, 2)), fetched.map { it.buildsOn })
        assertEquals(sauce.instruction.trim(), fetched[2].instruction)
        assertEquals(checkNotNull(repo.observeDraft(PASTA).first()).steps.map { it.buildsOn }, fetched.map { it.buildsOn })
    }

    @Test
    fun anEditOfARecipeChangedOnTheServerIsHeldBackAndKept() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        ok(repo.updateRecipe(PASTA, draft.copy(name = "Min svamppasta")))
        tandoor.partnerEdits(PASTA, "Partnern skrev om beskrivningen.")
        drainAll()

        assertTrue("no PATCH went out", tandoor.callsTo("PATCH", "/api/recipe/$PASTA/").isEmpty())
        val row = outbox().single()
        assertEquals(OutboxState.FAILED, row.state)
        assertEquals(RecipeEditPayloads.CONFLICT, row.lastError)
        assertEquals(RecipeEditStatus.CONFLICT, repo.observeEditStatus(PASTA).first())
        // The server's version is shown; the kept edit is what the editor opens.
        val shown = checkNotNull(graph.recipes.observeStoredRecipe(PASTA).first().recipe)
        assertEquals("[$version]", "Krämig svamppasta", shown.name)
        assertEquals("[$version]", "Partnern skrev om beskrivningen.", shown.description)
        assertEquals("Min svamppasta", repo.observeDraft(PASTA).first()?.name)

        // Saving the kept edit again sends it over the web's version (what the editor says it does).
        ok(repo.updateRecipe(PASTA, checkNotNull(repo.observeDraft(PASTA).first())))
        assertEquals(1, outbox().size)
        drainAll()
        assertEquals("Min svamppasta", tandoor.recipe(PASTA)?.get("name")?.jsonPrimitive?.content)
        val sentDescription = tandoor.recipe(PASTA)?.get("description")?.jsonPrimitive?.content
        assertEquals("the kept edit's description wins", draft.description, sentDescription)
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aChangeOfOnlyAStepOnTheWebIsFoundToo() = forEachVersion {
        // Plan §10 Fas 3 "Klart när": "även när bara ett steg ändrats" (a step PATCH leaves updated_at).
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        ok(repo.updateRecipe(PASTA, draft.copy(name = "Min svamppasta")))
        tandoor.partnerEditsStep(PASTA, "Partnern skrev om steget.")
        drainAll()

        assertTrue("no PATCH went out", tandoor.callsTo("PATCH", "/api/recipe/$PASTA/").isEmpty())
        assertEquals(RecipeEditStatus.CONFLICT, repo.observeEditStatus(PASTA).first())
        val shown = checkNotNull(graph.recipes.observeStoredRecipe(PASTA).first().recipe)
        assertEquals("[$version]", "Partnern skrev om steget.", shown.steps.minByOrNull { it.order }?.instruction)
        // Saved again from the web's version, it goes out.
        ok(repo.updateRecipe(PASTA, checkNotNull(repo.observeDraft(PASTA).first())))
        drainAll()
        assertEquals("Min svamppasta", tandoor.recipe(PASTA)?.get("name")?.jsonPrimitive?.content)
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun theRecipesPictureCanBeRemoved() = forEachVersion {
        tandoor.hasImage(PASTA)
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        assertTrue("[$version] ${draft.currentImageUrl}", draft.currentImageUrl?.contains("recipe_$PASTA") == true)
        ok(repo.updateRecipe(PASTA, draft.copy(keepImage = false)))
        // Gone on the device at once, removed on the server with an empty `image_url`.
        assertEquals(null, graph.recipes.observeStoredRecipe(PASTA).first().recipe?.imageUrl)
        assertEquals(listOf(OutboxOps.PATCH, OutboxOps.RECIPE_IMAGE), outbox().map { it.op })
        drainAll()
        val (_, sent) = tandoor.callsTo("PUT", "/api/recipe/$PASTA/image/").single()
        assertTrue(sent, sent.contains("name=\"image_url\""))
        assertEquals(JsonNull, tandoor.recipe(PASTA)?.get("image"))
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aKeptEditCanBeDiscarded() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        ok(repo.updateRecipe(PASTA, checkNotNull(repo.observeDraft(PASTA).first()).copy(name = "Min svamppasta")))
        tandoor.partnerEdits(PASTA, "Ändrad.")
        drainAll()
        assertEquals(RecipeEditStatus.CONFLICT, repo.observeEditStatus(PASTA).first())
        ok(repo.discardEdit(PASTA))
        assertEquals(RecipeEditStatus.NONE, repo.observeEditStatus(PASTA).first())
        assertEquals("Krämig svamppasta", repo.observeDraft(PASTA).first()?.name)
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun anEditOfARecipeNotSentYetMergesIntoItsCreate() = forEachVersion {
        graph.network.online.value = false
        val id = ok(repo.createRecipe(newRecipe()))
        ok(repo.updateRecipe(id, checkNotNull(repo.observeDraft(id).first()).copy(name = "Fiskgratäng med dill")))
        assertEquals(listOf(OutboxOps.CREATE), outbox().map { it.op })
        assertEquals("Fiskgratäng med dill", graph.recipes.observeStoredRecipe(id).first().recipe?.name)
        graph.network.online.value = true
        drainAll()
        assertEquals(1, tandoor.callsTo("POST", "/api/recipe/").size)
        assertTrue(tandoor.callsTo("PATCH", "/api/recipe/").isEmpty())
        assertTrue(tandoor.recipeNamed("Fiskgratäng med dill") != null)
    }

    // ------------------------------------------------------------------ "Fördela ingredienserna på stegen"

    /** The steps' ingredient ids as a payload has them. */
    private fun JsonObject.ingredientIds(): List<List<Long?>> = getValue("steps").jsonArray.map { step ->
        step.jsonObject.getValue("ingredients").jsonArray.map { it.jsonObject["id"]?.jsonPrimitive?.longOrNull }
    }

    /** Each step numbers its lines 0, 1, 2, … in the order they stand. */
    private fun assertLinesInOrder(body: JsonObject) = body.getValue("steps").jsonArray.forEach { step ->
        val lines = step.jsonObject.getValue("ingredients").jsonArray
        assertEquals(lines.indices.toList(), lines.map { it.jsonObject.getValue("order").jsonPrimitive.int })
    }

    @Test
    fun aLineMovedToAnotherStepIsPatchedOnceWithItsIdInItsNewStep() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        val draft = checkNotNull(repo.observeDraft(PASTA).first())
        val line = draft.steps[0].ingredients.indexOfFirst { it.id != null && !it.isHeader }
        val movedId = checkNotNull(draft.steps[0].ingredients[line].id)
        val last = draft.steps.lastIndex
        val steps = IngredientDistribution.apply(draft.steps, listOf(IngredientMove(from = 0, ingredient = line, to = last)))
        ok(repo.updateRecipe(PASTA, draft.copy(steps = steps)))
        drainAll()

        val patch = Json.parseToJsonElement(tandoor.callsTo("PATCH", "/api/recipe/$PASTA/").single().second).jsonObject
        val ids = patch.ingredientIds()
        assertEquals(draft.steps.map { it.id }, patch.getValue("steps").jsonArray.map { it.jsonObject["id"]?.jsonPrimitive?.longOrNull })
        assertEquals(steps.map { step -> step.ingredients.map { it.id } }, ids)
        assertEquals("last in its new step", movedId, ids[last].last())
        assertEquals("once", 1, ids.flatten().count { it == movedId })
        assertLinesInOrder(patch)
        val reopened = checkNotNull(RecipeEditPayloads.decode(patch.toString()))
        val linesOf: (List<DraftStep>) -> List<List<Pair<Long?, String?>>> = { list ->
            list.map { step -> step.ingredients.map { it.id to it.food } }
        }
        assertEquals(linesOf(steps), linesOf(reopened.steps))
    }

    @Test
    fun theProposedMovesKeepEveryIdAndStepThroughThePayload() {
        val draft = RecipeDraft(
            name = "Svamppasta",
            steps = listOf(
                DraftStep(
                    id = 11,
                    instruction = "Skiva svampen.",
                    ingredients = listOf(
                        DraftIngredient(id = 1, amount = 250.0, unit = "g", food = "champinjoner"),
                        DraftIngredient(id = 2, amount = 300.0, unit = "g", food = "tagliatelle"),
                        DraftIngredient(id = 3, food = "salt", noAmount = true),
                        DraftIngredient(id = 4, amount = 2.0, unit = "dl", food = "vispgrädde"),
                    ),
                ),
                DraftStep(
                    id = 12,
                    instruction = "Koka tagliatellen i rikligt saltat vatten.",
                    ingredients = listOf(DraftIngredient(id = 5, amount = 3.0, unit = "l", food = "vatten")),
                ),
                DraftStep(id = 13, instruction = "Stek champinjonerna. Häll i grädden."),
            ),
        )
        val moved = draft.copy(steps = IngredientDistribution.apply(draft.steps, IngredientDistribution().propose(draft.steps)))
        val body = RecipeEditPayloads.encode(moved)
        assertEquals(listOf(listOf<Long?>(3), listOf<Long?>(5, 2), listOf<Long?>(1, 4)), body.ingredientIds())
        assertLinesInOrder(body)
        val reopened = checkNotNull(RecipeEditPayloads.decode(body.toString()))
        assertEquals(listOf<Long?>(11, 12, 13), reopened.steps.map { it.id })
        assertEquals(moved.steps.map { it.ingredients }, reopened.steps.map { it.ingredients })
    }

    // ------------------------------------------------------------------ delete

    @Test
    fun aDeletedRecipeIsGoneAtOnceAndDeletedOnTheServer() = forEachVersion {
        ok(graph.recipes.refreshRecipe(PASTA))
        ok(repo.deleteRecipe(PASTA))
        assertFalse("Krämig svamppasta" in storedNames())
        drainAll()
        assertEquals(1, tandoor.callsTo("DELETE", "/api/recipe/$PASTA/").size)
        assertNull(tandoor.recipe(PASTA))
        assertTrue(outbox().isEmpty())
        // Already gone on the server: dropped, no error.
        ok(graph.recipes.refreshRecipe(PANCAKES))
        tandoor.removeOnServer(PANCAKES)
        ok(repo.deleteRecipe(PANCAKES))
        drainAll()
        assertEquals(1, tandoor.callsTo("DELETE", "/api/recipe/$PANCAKES/").size)
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun deletingARecipeNotSentYetSendsNothing() = forEachVersion {
        graph.network.online.value = false
        val id = ok(repo.createRecipe(newRecipe()))
        ok(repo.deleteRecipe(id))
        assertFalse("Fiskgratäng" in storedNames())
        assertTrue(outbox().isEmpty())
        graph.network.online.value = true
        drainAll()
        assertTrue(tandoor.callsTo("POST", "/api/recipe/").isEmpty() && tandoor.callsTo("DELETE", "/api/recipe/").isEmpty())
    }

    // ------------------------------------------------------------------ guests and demo mode

    @Test
    fun aGuestChangesNothing() = forEachVersion {
        graph.permissions.setGuest(true)
        assertEquals(DataProblem.READ_ONLY.toError(), failure(repo.createRecipe(newRecipe())))
        assertEquals(DataProblem.READ_ONLY.toError(), failure(repo.deleteRecipe(PASTA)))
        assertTrue(outbox().isEmpty())
        assertTrue("Krämig svamppasta" in storedNames())
    }

    @Test
    fun demoModeWritesTheDemoDatabaseWithoutTheNetwork(): Unit = runBlocking {
        val graph = SyncTestGraph()
        try {
            graph.sources.source.value = ActiveSource.Demo
            assertTrue(graph.demo.ensureSeeded() is Outcome.Success)
            val repo = graph.recipeEdits
            val id = ok(repo.createRecipe(newRecipe()))
            assertTrue(id > 0)
            assertEquals(RecipeEditStatus.NONE, repo.observeEditStatus(id).first())
            assertEquals("Fiskgratäng", graph.recipes.observeStoredRecipe(id).first().recipe?.name)
            ok(repo.updateRecipe(id, checkNotNull(repo.observeDraft(id).first()).copy(name = "Fiskgratäng med dill")))
            assertEquals("Fiskgratäng med dill", graph.recipes.observeStoredRecipe(id).first().recipe?.name)
            ok(repo.deleteRecipe(id))
            assertNull(graph.recipes.observeStoredRecipe(id).first().recipe)
            assertEquals(0, graph.demoDatabase.outboxDao().observeCount(DEMO_ACCOUNT_ID).first())
            assertTrue("demo mode sends nothing: ${graph.server.requests}", graph.server.requests.isEmpty())
        } finally {
            graph.close()
        }
    }

    private companion object {
        const val PASTA = 2L
        const val PANCAKES = 3L
        const val NOT_STORED = 4_242L
    }
}
