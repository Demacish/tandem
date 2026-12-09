package casa.moller.tandem.feature.recipes.detail

import casa.moller.tandem.core.domain.recipe.IngredientDisplay
import casa.moller.tandem.core.domain.recipe.IngredientRow
import casa.moller.tandem.core.ui.markdown.Markdown
import casa.moller.tandem.core.ui.markdown.MarkdownBlock
import casa.moller.tandem.core.ui.markdown.MarkdownInline

/**
 * The words of a printed recipe in the UI's language, written by the screen from its resources
 * ([RecipePrintDocument]).
 *
 * @property language the UI's language tag ("sv"), for hyphenation in the page.
 * @property servings "4 portioner": used when the recipe has no `servings_text` of its own.
 * @property times the times as the screen shows them ("Aktiv 20 min", "Totalt 25 min").
 * @property pan "Skalat för 20 cm form (× 0,69)" while another tin than the recipe's is chosen.
 * @property stepTimes a step's time ("5 min") by step id, for steps that have one.
 * @property stepRecipes "Se receptet Pizzadeg" by step id, for steps that include another recipe.
 * @property brokenTemplate what the screen says under a step whose template Tandoor could not read.
 * @property source the word before the recipe's source address ("Källa:").
 */
data class RecipePrintLabels(
    val language: String,
    val servings: String,
    val ingredients: String,
    val steps: String,
    val brokenTemplate: String,
    val source: String,
    val times: List<String> = emptyList(),
    val pan: String? = null,
    val stepTimes: Map<Long, String> = emptyMap(),
    val stepRecipes: Map<Long, String> = emptyMap(),
)

/**
 * "Skriv ut eller spara som PDF": the recipe as an HTML page for Android's print framework (a
 * WebView's print adapter, [RecipePrinter]). The page is built from what the screen shows right now,
 * like [RecipeShareText]: the servings, the tin and each row's chosen unit, the amounts already
 * scaled and written as the app writes them (decimal comma, fraction glyphs), also in the steps' text
 * after the words that name them ([StepItem.shownInstruction]). Title, servings, times, the
 * ingredients with their section headers, numbered steps with their own ingredients and the notes,
 * then the recipe's source. A4 with print CSS.
 *
 * Self-contained, so it prints offline: no script, no external file, the photo (if the screen
 * found it in the image cache) inline as a `data:` URI. Every text from the recipe is escaped. The
 * server's address is not in it.
 */
internal object RecipePrintDocument {

    /** The page; [imageDataUri] is the recipe's photo as a `data:` URI, or null for none. */
    fun html(state: RecipeDetailUiState, labels: RecipePrintLabels, imageDataUri: String? = null): String = buildString {
        append("<!DOCTYPE html>\n<html lang=\"").append(escape(labels.language)).append("\">\n<head>\n")
        append("<meta charset=\"utf-8\">\n<title>").append(escape(state.header?.name.orEmpty())).append("</title>\n")
        append("<style>").append(CSS).append("</style>\n</head>\n<body>\n")
        header(state, labels, imageDataUri)
        ingredients(state, labels)
        steps(state, labels)
        state.sourceUrl?.takeIf { it.isNotBlank() }?.let { source ->
            append("<p class=\"source\">").append(escape(labels.source)).append(' ').append(escape(source)).append("</p>\n")
        }
        append("</body>\n</html>\n")
    }

    private fun StringBuilder.header(state: RecipeDetailUiState, labels: RecipePrintLabels, imageDataUri: String?) {
        val header = state.header
        append("<header>\n<div class=\"heading\">\n")
        append("<h1>").append(escape(header?.name.orEmpty())).append("</h1>\n")
        header?.description?.takeIf { it.isNotBlank() }?.let { description ->
            append("<p class=\"description\">").append(escapeLines(description.trim())).append("</p>\n")
        }
        val facts = listOfNotNull(servings(state, labels)) + labels.times
        if (facts.isNotEmpty()) {
            append("<p class=\"facts\">")
            facts.forEachIndexed { index, fact ->
                if (index > 0) append("<span class=\"dot\"> · </span>")
                append("<span>").append(escape(fact)).append("</span>")
            }
            append("</p>\n")
        }
        labels.pan?.let { append("<p class=\"pan\">").append(escape(it)).append("</p>\n") }
        append("</div>\n")
        // Only an inline image: the page loads nothing from the network or the device.
        if (imageDataUri != null && imageDataUri.startsWith("data:image/")) {
            append("<img class=\"photo\" alt=\"\" src=\"").append(escape(imageDataUri)).append("\">\n")
        }
        append("</header>\n")
    }

    /** "4 portioner", or the servings with the recipe's own word ("12 bullar"), like the share text. */
    private fun servings(state: RecipeDetailUiState, labels: RecipePrintLabels): String? = state.servings?.let { shown ->
        if (shown.text.isBlank()) labels.servings else "${shown.amountText} ${shown.text}"
    }

    /** The overview, or every step's rows when the recipe only shows its ingredients per step (like the share text). */
    private fun StringBuilder.ingredients(state: RecipeDetailUiState, labels: RecipePrintLabels) {
        val rows = state.ingredients.ifEmpty { state.steps.flatMap { it.ingredients } }
        val groups = IngredientDisplay.groups(rows).filter { it.header != null || it.items.isNotEmpty() }
        if (groups.isEmpty()) return
        val itemCount = groups.sumOf { it.items.size }
        append("<section class=\"ingredients\">\n<h2>").append(escape(labels.ingredients)).append("</h2>\n")
        append("<div class=\"").append(if (itemCount > TWO_COLUMNS_FROM) "groups cols" else "groups").append("\">\n")
        for (group in groups) {
            append("<div class=\"group\">\n")
            group.header?.let { append("<h3>").append(escape(it.title)).append("</h3>\n") }
            if (group.items.isNotEmpty()) itemList(group.items, state, cssClass = "items")
            append("</div>\n")
        }
        append("</div>\n</section>\n")
    }

    private fun StringBuilder.steps(state: RecipeDetailUiState, labels: RecipePrintLabels) {
        val steps = state.steps.filter { step ->
            step.name.isNotBlank() || step.instruction.isNotBlank() || step.ingredients.isNotEmpty() || step.stepRecipe != null
        }
        if (steps.isEmpty()) return
        append("<section class=\"steps\">\n<h2>").append(escape(labels.steps)).append("</h2>\n")
        steps.forEach { step(it, state, labels) }
        append("</section>\n")
    }

    private fun StringBuilder.step(step: StepItem, state: RecipeDetailUiState, labels: RecipePrintLabels) {
        append("<div class=\"step\">\n<div class=\"num\">").append(step.number).append("</div>\n<div class=\"body\">\n")
        val time = labels.stepTimes[step.id]
        if (step.name.isNotBlank() || time != null) {
            append("<h3>")
            if (step.name.isNotBlank()) append(escape(step.name.trim()))
            if (time != null) append("<span class=\"time\">").append(escape(time)).append("</span>")
            append("</h3>\n")
        }
        // Each step with its own ingredients, also when the screen folds them away.
        val items = step.ingredients.filterIsInstance<IngredientRow.Item>()
        if (items.isNotEmpty()) itemList(items, state, cssClass = "step-items")
        // The text the screen shows: the ingredients' amounts after the words that name them ("Mängden i steget").
        if (step.instruction.isNotBlank()) {
            append("<div class=\"text\">").append(markdown(step.shownInstruction)).append("</div>\n")
        }
        if (step.hasBrokenTemplate) append("<p class=\"hint\">").append(escape(labels.brokenTemplate)).append("</p>\n")
        labels.stepRecipes[step.id]?.let { append("<p class=\"hint\">").append(escape(it)).append("</p>\n") }
        append("</div>\n</div>\n")
    }

    /** Rows in the unit the screen shows for each ([RecipeDetailUiState.unitChoices]), the note after the food. */
    private fun StringBuilder.itemList(items: List<IngredientRow.Item>, state: RecipeDetailUiState, cssClass: String) {
        append("<ul class=\"").append(cssClass).append("\">\n")
        for (item in items) {
            val shown = item.unitAt(state.unitChoices[item.id] ?: 0)
            val quantity = listOfNotNull(shown?.amount, shown?.unit).filter { it.isNotEmpty() }.joinToString(" ")
            append("<li><span class=\"qty\">").append(escape(quantity)).append("</span><span class=\"food\">")
            append(escape(item.food))
            if (item.note.isNotEmpty()) {
                append("<span class=\"note\">").append(if (item.food.isEmpty()) "" else ", ").append(escape(item.note)).append("</span>")
            }
            append("</span></li>\n")
        }
        append("</ul>\n")
    }

    /** A step's Markdown (core:ui [Markdown], as the screen reads it) as HTML; links only to http, https and mailto. */
    fun markdown(text: String): String = buildString {
        for (block in Markdown.parse(text)) {
            when (block) {
                is MarkdownBlock.Paragraph -> tag("p", block.inlines)

                is MarkdownBlock.Heading -> tag("p class=\"md-heading\"", block.inlines, close = "p")

                is MarkdownBlock.ListBlock -> {
                    append(if (block.ordered) "<ol start=\"${block.start}\">" else "<ul>")
                    block.items.forEach { item -> tag("li", item) }
                    append(if (block.ordered) "</ol>" else "</ul>")
                }
            }
        }
    }

    private fun StringBuilder.tag(open: String, content: List<MarkdownInline>, close: String = open) {
        append('<').append(open).append('>')
        inlines(content)
        append("</").append(close).append('>')
    }

    private fun StringBuilder.inlines(content: List<MarkdownInline>) {
        for (inline in content) {
            when (inline) {
                is MarkdownInline.Text -> append(escape(inline.text))
                is MarkdownInline.Code -> append("<code>").append(escape(inline.text)).append("</code>")
                is MarkdownInline.Strong -> tag("strong", inline.children)
                is MarkdownInline.Emphasis -> tag("em", inline.children)
                is MarkdownInline.Link -> tag("a href=\"${escape(inline.url)}\"", inline.children, close = "a")
                MarkdownInline.LineBreak -> append("<br>")
            }
        }
    }

    /** [text] safe as HTML text or an attribute value. */
    fun escape(text: String): String = buildString(text.length) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

    /** Escaped, with the text's own line breaks kept (a description written over several lines). */
    private fun escapeLines(text: String): String = text.lines().joinToString("<br>") { escape(it.trim()) }

    /** With more ingredients than this the overview stands in two columns, so a long list keeps to one page. */
    private const val TWO_COLUMNS_FROM = 8

    /**
     * A4 with the margins of a printed cookbook page. System fonts (they have every fraction glyph
     * the amounts use); the app's tomato red only as an accent, so it prints well in black and white.
     */
    private val CSS: String =
        """
        @page { size: A4; margin: 16mm 16mm 18mm 16mm; }
        * { box-sizing: border-box; }
        html { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
        body { margin: 0; color: #1C1714; background: #FFFFFF; font-family: sans-serif; font-size: 10.5pt; line-height: 1.45; }
        header { display: flex; gap: 14pt; align-items: flex-start; margin-bottom: 4pt; }
        .heading { flex: 1; min-width: 0; }
        h1 { font-size: 22pt; line-height: 1.15; margin: 0 0 6pt; font-weight: 700; }
        .description { margin: 0 0 6pt; color: #4A403A; }
        .facts { margin: 0; font-weight: 600; }
        .dot { color: #C2410C; font-weight: 400; }
        .pan { margin: 3pt 0 0; color: #4A403A; font-style: italic; }
        .photo { flex: none; width: 62mm; height: 46mm; object-fit: cover; border-radius: 6pt; }
        h2 { font-size: 11pt; letter-spacing: 0.06em; text-transform: uppercase; color: #8C2F08; margin: 16pt 0 8pt;
             padding-bottom: 3pt; border-bottom: 0.75pt solid #E6D8CE; break-after: avoid; }
        h3 { font-size: 10.5pt; margin: 0 0 3pt; break-after: avoid; }
        ul { list-style: none; margin: 0; padding: 0; }
        .groups.cols { column-count: 2; column-gap: 18pt; }
        .group { margin-bottom: 8pt; }
        .group h3 { margin-top: 2pt; }
        .items li, .step-items li { display: grid; grid-template-columns: 5.2em 1fr; column-gap: 6pt; padding: 1.5pt 0;
                                    break-inside: avoid; }
        .qty { font-weight: 600; font-variant-numeric: tabular-nums; }
        .note { color: #5C524C; font-style: italic; }
        .step { display: flex; gap: 10pt; margin: 0 0 11pt; break-inside: avoid; }
        .num { flex: none; width: 19pt; height: 19pt; border-radius: 50%; background: #C2410C; color: #FFFFFF;
               font-weight: 700; font-size: 9.5pt; line-height: 19pt; text-align: center; margin-top: 1pt; }
        .body { flex: 1; min-width: 0; }
        .time { font-weight: 400; color: #5C524C; margin-left: 8pt; }
        .step-items { background: #F7F1EB; border-radius: 5pt; padding: 4pt 8pt; margin: 2pt 0 5pt; font-size: 9.5pt; }
        .text { hyphens: auto; }
        .text p { margin: 0 0 4pt; }
        .text ol, .text ul { margin: 0 0 4pt; padding-left: 16pt; }
        .text ul { list-style: disc; }
        .md-heading { font-weight: 700; }
        .hint { margin: 2pt 0 0; font-size: 9pt; color: #5C524C; font-style: italic; }
        a { color: inherit; }
        .source { margin-top: 18pt; font-size: 8.5pt; color: #5C524C; word-break: break-all; }
        """.trimIndent()
}
