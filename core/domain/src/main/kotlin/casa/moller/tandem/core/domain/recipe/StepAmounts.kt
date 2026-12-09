package casa.moller.tandem.core.domain.recipe

/**
 * "Mängden i steget": the words of a step's text that name an ingredient get its amount after them,
 * scaled and written like the ingredient list ("Stek champinjonerna (250 g) och löken (1 st) i
 * smöret (1 msk)."), so the step reads on its own also when the line is listed in another step (an
 * import with every line in step 1). Uses the matcher of "Fördela ingredienserna"
 * ([IngredientMentions]); deterministic and offline. [RecipeDisplay.build] asks for it.
 *
 * The rules:
 * - Every line of the recipe with a shown amount counts, in any step; headings, `no_amount` lines
 *   and lines without an amount never.
 * - A line gets its amount once per step, after the first words that name it.
 * - Words that several lines name get an amount only when one of them is the step's own line, or
 *   when they all have the same amount: "smöret" with 50 g in the dough and 25 g for the pan gets none.
 * - Nothing when the text already gives an amount there: a number in the words just before (in the
 *   same sentence, not a time or a temperature: "Koka 10 minuter, häll i grädden" still gets one) or
 *   right after ("grädde, 2 dl").
 * - Nothing in Markdown links, code, URLs or HTML. A parenthesis right after the words takes the
 *   amount first: "smöret (rumsvarmt)" becomes "smöret (1 msk, rumsvarmt)".
 *
 * One instance per recipe display: it remembers the words it has compared (not thread-safe).
 */
class StepAmounts(private val lines: List<Line>) {
    /**
     * One ingredient line: its [step] (0-based), the names to look for ([food] and its [pluralName],
     * or the [note] when there is no food) and its [amount] as the list shows it ("250 g", "¾ msk").
     */
    data class Line(val step: Int, val food: String?, val pluralName: String?, val note: String, val amount: String)

    private val matcher = IngredientMentions()

    private val names: List<IngredientMentions.Names?> = lines.map { line ->
        if (line.amount.isBlank()) {
            null
        } else {
            val food = line.food?.takeIf { it.isNotBlank() }
            matcher.names(food = food, pluralName = line.pluralName?.takeIf { it.isNotBlank() }, note = line.note)
        }
    }

    /** [text] (the instruction of step [step], templates rendered) with the amounts added; [text] itself when none fit. */
    fun annotate(step: Int, text: String): String {
        if (text.isBlank() || names.all { it == null }) return text
        val inserts = insertions(step, text)
        return if (inserts.isEmpty()) text else withInserts(text, inserts)
    }

    /** Where to add what: the first words that name each line, in reading order, longer names first. */
    private fun insertions(step: Int, text: String): Map<Int, String> {
        val protected = Protected.findAll(text).map { it.range }.toList()
        val byRange = LinkedHashMap<IntRange, MutableList<Int>>()
        matcher.namedRanges(text, names).forEach { (line, ranges) -> ranges.forEach { byRange.getOrPut(it) { mutableListOf() } += line } }
        val done = HashSet<Int>()
        val inserts = sortedMapOf<Int, String>()
        var covered = -1
        for (range in byRange.keys.sortedWith(compareBy({ it.first }, { -it.last }))) {
            if (range.first > covered) {
                covered = range.last
                insertion(step, text, range, byRange.getValue(range), protected, done)?.let { (at, insert) -> inserts[at] = insert }
            }
        }
        return inserts
    }

    /** The amount after the words at [range], or null; the line it chose is [done] unless the words are protected. */
    private fun insertion(
        step: Int,
        text: String,
        range: IntRange,
        candidates: List<Int>,
        protected: List<IntRange>,
        done: MutableSet<Int>,
    ): Pair<Int, String>? {
        val line = choose(step, candidates.filter { it !in done }) ?: return null
        if (protected.any { it.first <= range.last && range.first <= it.last }) return null
        done += line
        if (hasAmountNear(text, range)) return null
        val amount = lines[line].amount.trim()
        val after = range.last + 1
        val parenthesis = OpenParenthesis.find(text.substring(after))
        return if (parenthesis != null) after + parenthesis.range.last + 1 to "$amount, " else after to " ($amount)"
    }

    private fun withInserts(text: String, inserts: Map<Int, String>): String {
        val out = StringBuilder(text.length + inserts.values.sumOf { it.length })
        var from = 0
        for ((at, insert) in inserts) {
            out.append(text, from, at).append(insert)
            from = at
        }
        return out.append(text, from, text.length).toString()
    }

    /** The one line of [candidates] the words stand for: the only one, the step's own one, or any when all have the same amount. */
    private fun choose(step: Int, candidates: List<Int>): Int? = if (candidates.size <= 1) {
        candidates.firstOrNull()
    } else {
        candidates.filter { lines[it].step == step }.singleOrNull()
            ?: candidates.first().takeIf { candidates.map { lines[it].amount.trim() }.distinct().size == 1 }
    }

    /** A number in the words before [range] (same sentence) that is not a time or temperature, or one right after it. */
    private fun hasAmountNear(text: String, range: IntRange): Boolean {
        val start = maxOf(0, range.first - BEFORE)
        val sentence = text.substring(start, range.first).let { before ->
            val end = before.indexOfLast { it in SENTENCE_END }
            val decimal = end >= 0 && before[end] == '.' && before.getOrNull(end + 1)?.isDigit() == true
            if (end >= 0 && !decimal) before.substring(end + 1) else before
        }
        val before = NumberBefore.findAll(sentence).any { match -> match.groupValues[2].lowercase() !in NotAmounts }
        return before || NumberAfter.containsMatchIn(text.substring(range.last + 1, minOf(text.length, range.last + 1 + AFTER)))
    }

    private companion object {
        /** How far before the words a number still counts as their amount ("3 msk av den rivna parmesanen"). */
        const val BEFORE = 28

        /** How far after the words ("grädde, 2 dl"). */
        const val AFTER = 8

        const val SENTENCE_END = ".!?;:\n"

        /** Markdown links (text and target), code, autolinks and HTML, URLs: never inside. */
        val Protected = Regex("""\[[^\]\n]*]\([^)\n]*\)|`[^`\n]*`|<[^>\n]+>|https?://\S+""")

        /** A number, with the word after it ("10 minuter", "200 grader", "2 dl"). */
        val NumberBefore = Regex("""(\d+(?:[.,]\d+)?|[½⅓⅔¼¾⅛⅜⅝⅞])\s*([\p{L}°]*)""")

        /** A number right after the words: "grädde, 2 dl", "grädde (2 dl)", "grädde: 2 dl". */
        val NumberAfter = Regex("""^\s*[,:(–-]?\s*(\d|[½⅓⅔¼¾⅛⅜⅝⅞])""")

        /** A parenthesis that follows the words, without a number in it ("(rumsvarmt)"). */
        val OpenParenthesis = Regex("""^\s*\((?=\s*\D)""")

        /** Words after a number that make it a time, a temperature or a count of steps, not an amount. */
        val NotAmounts: Set<String> = setOf(
            "sek", "sekund", "sekunder", "min", "minut", "minuter", "minuten", "minuterna", "tim", "timme", "timmar", "timmen", "h",
            "dag", "dagar", "dygn", "grader", "grad", "°", "°c", "c", "steg", "gånger", "gång",
            "s", "sec", "second", "seconds", "minute", "minutes", "mins", "hour", "hours", "hr", "hrs", "day", "days",
            "degrees", "degree", "°f", "f", "times", "step", "steps",
        )
    }
}
