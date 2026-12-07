package casa.moller.tandem.core.model.recipe

/**
 * Which earlier steps a step builds on, for the recipe as a table ("Bygger på" in the editor).
 *
 * Tandoor has no field for it, so Tandem keeps it as an HTML comment at the end of the step's text:
 * `<!-- tandem:bygger-på=1,3 -->`, the numbers being 1-based step positions in step order. Tandoor's
 * web never shows it: `render_instructions` cleans the rendered Markdown with bleach, which strips
 * comments. Only the raw text in Tandoor's own editor shows the line. The data layer takes the
 * comment off when it reads a step ([parse]) and puts it back when it writes one ([write]), so the
 * rest of the app never sees it.
 *
 * Null means not chosen: the step builds on the step before it (the simple table). An empty list
 * means it builds on no earlier step (it starts something new, like a sauce made on the side).
 */
object StepFlow {
    /** [text] without the comment, and the step numbers it held (null when there was none). */
    data class Parsed(val text: String, val buildsOn: List<Int>?)

    private val Marker = Regex("""\s*<!--\s*tandem:bygger-på=([0-9,\s]*)-->\s*""")

    /** Takes the comment off [instruction]. Without one, the text comes back exactly as it was. */
    fun parse(instruction: String): Parsed {
        val last = Marker.findAll(instruction).lastOrNull() ?: return Parsed(instruction, null)
        val numbers = last.groupValues[1].split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }
        return Parsed(text = Marker.replace(instruction, "\n\n").trim(), buildsOn = numbers.distinct().sorted())
    }

    /** [text] with [buildsOn] as the comment at its end; [text] unchanged when [buildsOn] is null. */
    fun write(text: String, buildsOn: List<Int>?): String {
        if (buildsOn == null) return text
        val marker = "<!-- tandem:bygger-på=${buildsOn.distinct().sorted().joinToString(",")} -->"
        return if (text.isBlank()) marker else "${text.trimEnd()}\n\n$marker"
    }
}

/**
 * [this] after a change of the step list, with every [DraftStep.buildsOn] renumbered by
 * [newNumber] (an old step number to its new one, or null for a step that is gone). A reference to
 * a step that is no longer earlier is dropped; a choice that loses every step it had goes back to
 * "the step before" (null), while an explicit "no earlier step" (empty) stays as it is.
 */
fun List<DraftStep>.renumberBuildsOn(newNumber: (Int) -> Int?): List<DraftStep> = mapIndexed { index, step ->
    val chosen = step.buildsOn ?: return@mapIndexed step
    val kept = chosen.mapNotNull(newNumber).filter { it < index + 1 }.distinct().sorted()
    step.copy(buildsOn = if (chosen.isNotEmpty() && kept.isEmpty()) null else kept)
}

/** [this] without the step at [index] (0-based), the other steps' choices renumbered. */
fun List<DraftStep>.withoutStep(index: Int): List<DraftStep> {
    val gone = index + 1
    return filterIndexed { position, _ -> position != index }.renumberBuildsOn { number ->
        when {
            number == gone -> null
            number > gone -> number - 1
            else -> number
        }
    }
}

/** [this] with the step at [index] swapped with its neighbour above ([up]) or below. */
fun List<DraftStep>.withStepMoved(index: Int, up: Boolean): List<DraftStep> {
    val target = if (up) index - 1 else index + 1
    if (index !in indices || target !in indices) return this
    val swapped = toMutableList().apply {
        val step = this[index]
        this[index] = this[target]
        this[target] = step
    }
    val (a, b) = index + 1 to target + 1
    return swapped.renumberBuildsOn { number ->
        when (number) {
            a -> b
            b -> a
            else -> number
        }
    }
}
