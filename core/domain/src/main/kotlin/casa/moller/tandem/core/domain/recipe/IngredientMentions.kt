package casa.moller.tandem.core.domain.recipe

import java.text.Normalizer
import java.util.Locale

/**
 * Which ingredients a step's text names, for "Fördela ingredienserna på stegen"
 * ([IngredientDistribution]). Deterministic and offline: no dictionary, no AI, only the words of the
 * text and of the ingredients' names (the food's name and plural name, or the note of a line without
 * a food), compared with a few Swedish and English inflection rules ([lemmas]).
 *
 * A text word names an ingredient in one of three ways, from most to least sure:
 *
 * - [Strength.WHOLE]: the whole name, each word in any inflection ("löken" for "lök", "morötterna"
 *   for "morot", "smöret", "äggen", "grädden", "olive oil" for "olive oil", "salta" for "salt").
 * - [Strength.HEAD]: the last word of a name of several words ("löken" for "gul lök", "the oil"
 *   for "olive oil").
 * - [Strength.PART]: one part of a compound. The text's word ends with the ingredient ("rödlöken"
 *   for "lök") or starts with it ("vitlöksklyftorna" for "vitlök"), or the ingredient ends with the
 *   text's word ("grädden" for "vispgrädde", "oljan" for "olivolja") or starts with it
 *   ("kycklingen" for "kycklingfilé", "the garlic" for "garlic cloves"). A part is at least
 *   [MIN_PART] letters at the end and [MIN_PREFIX] at the start, and words in [STOP] never count as
 *   a part ("Skär i tärningar" never names "buljongtärning", "Lägg i" never "fläsklägg").
 *
 * A text word belongs only to the ingredients that name it most surely: "vitlöken" names "vitlök"
 * (whole) and not "lök" (part), "the olive oil" names "olive oil" and not "sesame oil". Ingredients
 * that name it equally surely share it ("the oil" with both oils).
 *
 * Deliberately not matched: participles ("saltad", "saltat", "saltade" and "salted" never name
 * "salt"), look-alikes ("grädda" (bake) and "grader" never name "grädde", "rosta" never "ost", "boil"
 * never "oil"), and a start of a word shorter than [MIN_PREFIX] letters ("pot" is no part of
 * "potatis").
 */
internal class IngredientMentions {
    // Not thread-safe: one instance per caller (the editor keeps one, on the main thread).
    /** How surely a text word names an ingredient. */
    enum class Strength { PART, HEAD, WHOLE }

    /** One ingredient as the matcher sees it: the words of each of its names, already folded. */
    class Names internal constructor(val names: List<List<String>>)

    private val lemmaCache = HashMap<String, Set<String>>()
    private val verbLemmaCache = HashMap<String, Set<String>>()

    /** [wordStrength] by name and text word: the editor asks again on every keystroke. */
    private val strengthCache = HashMap<List<String>, HashMap<String, Strength?>>()

    /** [sameWord] with verbs, by "word token". */
    private val wholeCache = HashMap<String, Boolean>()

    /** The names of a line to look for: [food] and [pluralName], or [note] when there is no food; null when nothing is left. */
    fun names(food: String?, pluralName: String?, note: String): Names? {
        val sources = if (food.isNullOrBlank()) listOf(note) else listOfNotNull(food, pluralName)
        val names = sources.map { words(it) }.filter { it.isNotEmpty() }.distinct()
        return if (names.isEmpty()) null else Names(names)
    }

    /**
     * The indices of [ingredients] that [text] names (a null entry is a heading or an empty line,
     * never named). Every ingredient is weighed against the others for each word ([Strength]).
     */
    fun mentioned(text: String, ingredients: List<Names?>): Set<Int> = named(words(withoutTemplates(text)), ingredients).keys

    /**
     * Where [text] names each of [ingredients] ("Mängden i steget", [StepAmounts]): for every
     * ingredient it names, the character ranges of the words that do, in reading order, weighed
     * like [mentioned]. [text] is taken as it is shown (templates already rendered).
     */
    fun namedRanges(text: String, ingredients: List<Names?>): Map<Int, List<IntRange>> {
        val tokens = Letters.findAll(text).flatMap { match -> words(match.value).map { it to match.range } }.toList()
        return named(tokens.map { it.first }, ingredients).mapValues { (_, positions) ->
            positions.map { tokens[it.first].second.first..tokens[it.last].second.last }
        }
    }

    /** For each ingredient [tokens] names, the token positions of the words that name it most surely, in order. */
    private fun named(tokens: List<String>, ingredients: List<Names?>): Map<Int, List<IntRange>> {
        if (tokens.isEmpty()) return emptyMap()
        val hits = ingredients.map { names -> if (names == null) emptyList() else hits(tokens, names) }
        val best = arrayOfNulls<Strength>(tokens.size)
        for (hit in hits.flatten()) {
            for (position in hit.positions) {
                val current = best[position]
                if (current == null || hit.strength > current) best[position] = hit.strength
            }
        }
        val named = LinkedHashMap<Int, List<IntRange>>()
        hits.forEachIndexed { index, found ->
            val won = found.filter { hit -> hit.positions.all { best[it] == hit.strength } }.map { it.positions }
            if (won.isNotEmpty()) named[index] = won.distinct().sortedWith(compareBy({ it.first }, { -it.last }))
        }
        return named
    }

    private class Hit(val positions: IntRange, val strength: Strength)

    private fun hits(tokens: List<String>, ingredient: Names): List<Hit> {
        val found = mutableListOf<Hit>()
        for (name in ingredient.names) {
            for (start in 0..tokens.size - name.size) {
                if (name.indices.all { sameWhole(name[it], tokens[start + it]) }) {
                    found += Hit(start until start + name.size, Strength.WHOLE)
                }
            }
            val strengths = strengthCache.getOrPut(name) { HashMap() }
            tokens.forEachIndexed { position, token ->
                val strength = if (token in strengths) strengths[token] else wordStrength(name, token).also { strengths[token] = it }
                if (strength != null) found += Hit(position..position, strength)
            }
        }
        return found
    }

    private fun sameWhole(word: String, token: String): Boolean =
        wholeCache.getOrPut("$word $token") { sameWord(word, token, verbs = true) }

    /** How surely the single text word [token] names [name] (null: not at all); the whole name is [hits]' job. */
    private fun wordStrength(name: List<String>, token: String): Strength? {
        val head = name.last()
        val headAlone = name.size > 1 && head !in STOP
        val modifier = name.first().takeIf { name.size > 1 && it.length >= MIN_PREFIX && it !in STOP }
        return when {
            headAlone && sameWord(head, token, verbs = true) -> Strength.HEAD
            isPart(head, token) || isModifier(modifier, token) -> Strength.PART
            else -> null
        }
    }

    /** [token] is the first word of a longer name ("kyckling" in "kyckling filé"), never a word in [STOP]. */
    private fun isModifier(modifier: String?, token: String): Boolean = modifier != null && token !in STOP && sameWord(modifier, token)

    /** [token] and the ingredient's last word [head] share a compound part (see the class). */
    private fun isPart(head: String, token: String): Boolean {
        if (head in STOP || token in STOP) return false
        // "rödlöken" for "lök": the text's compound ends with the ingredient.
        if (splits(token, MIN_PART).any { (_, tail) -> tail !in STOP && sameWord(head, tail) }) return true
        // "vitlöksklyftorna" for "vitlök": the text's compound starts with the ingredient ("saltade" is no compound).
        if (splits(token, MIN_PREFIX).any { (start, tail) -> isCompoundTail(tail) && startsAs(start) { sameWord(head, it) } }) return true
        // "grädden" for "vispgrädde": the ingredient's compound ends with the text's word.
        if (splits(head, MIN_PART).any { (_, tail) -> isFoodTail(tail) && sameWord(tail, token) }) return true
        // "kycklingen" for "kycklingfilé": the ingredient's compound starts with the text's word.
        return splits(head, MIN_PREFIX).any { (start, _) -> startsAs(start) { sameWord(it, token) } }
    }

    /**
     * The end of an ingredient's compound that may stand for it: at least [MIN_PREFIX] letters, or
     * one of [SHORT_HEADS] ("lök" in "vitlök", "ris" in "jasminris"). Any shorter end could be any
     * small word: "champinjo-ner" is no "ner".
     */
    private fun isFoodTail(tail: String): Boolean = tail !in STOP && (tail.length >= MIN_PREFIX || tail in SHORT_HEADS)

    /** The end of a text's compound is a word of its own, not an ending ("salt-ade", "salt-ning"). */
    private fun isCompoundTail(tail: String): Boolean = tail.length >= MIN_PREFIX && tail !in ENDINGS

    /**
     * A compound's first part, with and without a linking "s" ("vitlöks" → "vitlök"), fits [test];
     * never when either form is in [STOP] ("strös" is "strö").
     */
    private fun startsAs(part: String, test: (String) -> Boolean): Boolean {
        val forms = if (part.length > MIN_PREFIX && part.endsWith('s')) listOf(part, part.dropLast(1)) else listOf(part)
        return forms.none { it in STOP } && forms.any(test)
    }

    /** [word] cut in two, the first part at least [minStart] letters and the second at least [MIN_PART]. */
    private fun splits(word: String, minStart: Int): Sequence<Pair<String, String>> =
        (minStart..word.length - MIN_PART).asSequence().map { word.substring(0, it) to word.substring(it) }

    /**
     * [ingredientWord] and the text's [token] are the same word: one is an inflection of the other,
     * or both of the same base of at least [MIN_SHARED] letters. [verbs] also lets a verb made from a
     * noun count ("salta", "smöra", "peppra"); never for compound parts ("grädda" is no part of
     * "gräddfil").
     */
    private fun sameWord(ingredientWord: String, token: String, verbs: Boolean = false): Boolean {
        if (ingredientWord == token) return true
        val ours = lemmas(ingredientWord, verbs = false)
        val theirs = lemmas(token, verbs)
        return ingredientWord in theirs || token in ours || ours.any { it.length >= MIN_SHARED && it in theirs }
    }

    /** [word] and the bases it may be an inflection of (each at least [MIN_STEM] letters). */
    fun lemmas(word: String, verbs: Boolean): Set<String> {
        val cache = if (verbs) verbLemmaCache else lemmaCache
        return cache.getOrPut(word) { computeLemmas(word, verbs) }
    }

    private fun computeLemmas(word: String, verbs: Boolean): Set<String> = Lemmas(word).apply {
        swedishNouns()
        if (verbs) verbsFromNouns()
        englishPlurals()
    }.found

    /** The bases [word] may be an inflection of, collected rule by rule. */
    private class Lemmas(private val word: String) {
        val found: MutableSet<String> = linkedSetOf(word)

        private fun add(stem: String) {
            if (stem.length >= MIN_STEM) found += stem
        }

        private fun stripped(suffix: String): String? =
            if (word.endsWith(suffix) && word.length - suffix.length >= MIN_STEM) word.dropLast(suffix.length) else null

        fun swedishNouns() {
            // a-words: gurka, gurkan, gurkor, gurkorna; böna, bönor.
            stripped("orna")?.let { add(it + "a") }
            stripped("or")?.let { add(it + "a") }
            // -ar plurals: lökar, lökarna; bulle, bullar; mandel, mandlar.
            for (stem in listOfNotNull(stripped("arna"), stripped("ar"))) {
                add(stem)
                add(stem + "e")
                syncope(stem).forEach(::add)
            }
            // -er plurals: tomater, tomaterna; morot, morötter; nöt, nötter; and, änder.
            for (stem in listOfNotNull(stripped("erna"), stripped("er"))) {
                add(stem)
                umlautPlural(stem).forEach(::add)
            }
            // Definite forms: äpplena; löken, äggen, smöret, ägget; socker, sockret; vatten, vattnet.
            stripped("ena")?.let { add(it + "e") }
            for (stem in listOfNotNull(stripped("en"), stripped("et"))) {
                add(stem)
                syncope(stem).forEach(::add)
            }
            // Definite after a vowel or -el/-er: grädden, äpplet, gurkan, frön; mandeln, vinägern. Plural fröna.
            if (word.length > MIN_STEM && endsDefinite()) add(word.dropLast(1))
            stripped("na")?.takeIf { it.last().isVowel() }?.let(::add)
        }

        /** A verb made from a noun: salta, smöra, mjöla; peppra, sockra. */
        fun verbsFromNouns() {
            val stem = stripped("a")?.takeUnless { it.last().isVowel() } ?: return
            add(stem)
            syncope(stem).forEach(::add)
        }

        /** Berries, tomatoes, onions (not "glass"). */
        fun englishPlurals() {
            stripped("ies")?.let { add(it + "y") }
            stripped("es")?.let(::add)
            if (!word.endsWith("ss")) stripped("s")?.let(::add)
        }

        /** "grädden", "äpplet", "frön": -n or -t after a vowel; "mandeln", "vinägern": -n after l or r. */
        private fun endsDefinite(): Boolean {
            val before = word[word.length - 2]
            return when (word.last()) {
                'n' -> before.isVowel() || before == 'l' || before == 'r'
                't' -> before.isVowel()
                else -> false
            }
        }

        /** "sockr" → "socker", "mandl" → "mandel", "vattn" → "vatten", "peppr" → "peppar". */
        private fun syncope(stem: String): List<String> {
            val last = stem.last()
            if (stem.length < MIN_STEM || last !in "lrn" || stem[stem.length - 2].isVowel()) return emptyList()
            val start = stem.dropLast(1)
            return listOf("${start}e$last", "${start}a$last")
        }

        /** "morött" → "moröt", "morot"; "nött" → "nöt"; "änd" → "and". */
        private fun umlautPlural(stem: String): List<String> {
            val out = mutableListOf<String>()
            var base = stem
            if (base.last() == base[base.length - 2] && !base.last().isVowel()) {
                base = base.dropLast(1)
                out += base
            }
            val index = base.indexOfLast { it == 'ä' || it == 'ö' }
            if (index >= 0) out += base.replaceRange(index, index + 1, if (base[index] == 'ä') "a" else "o")
            return out
        }

        private fun Char.isVowel(): Boolean = this in VOWELS
    }

    companion object {
        /** The shortest base a suffix may leave ("ris" from "riset"). */
        const val MIN_STEM: Int = 3

        /** The shortest end of a compound that counts as a part ("lök" in "rödlök"). */
        const val MIN_PART: Int = 3

        /** The shortest start of a compound that counts as a part ("kyckling" in "kycklingfilé", not "pot" in "potatis"). */
        const val MIN_PREFIX: Int = 4

        /** Two inflections share a base of at least this length ("morot" for "morötter" and "moroten"). */
        const val MIN_SHARED: Int = 4

        private const val VOWELS = "aeiouyåäö"

        /**
         * Words that never count alone or as a compound part: cuts and shapes ("Skär i tärningar",
         * "buljongtärning"), cooking verbs that are also the end of a food ("Stek" and "fläskstek",
         * "Lägg" and "fläsklägg", "Strö" and "strösocker"), the sauce a recipe makes ("såsen" and
         * "sojasås"), "lager" (layer, and "lagerblad"), and descriptive words that start a name
         * ("large eggs", "fresh basil", "färsk basilika"), and small words that end or start a food
         * ("lika" in "basilika", "mellan" in "mellanmjölk"). They still match as a whole name.
         */
        val STOP: Set<String> = setOf(
            "bit", "bitar", "tärning", "tärningar", "skiva", "skivor", "strimla", "strimlor", "klyfta", "klyftor", "kub", "kuber",
            "ring", "ringar", "stav", "stavar", "stek", "lägg", "strö", "skal", "sås", "lager",
            "färsk", "färska", "fryst", "frysta", "torkad", "torkade", "hackad", "hackade", "riven", "rivna", "krossad", "krossade",
            "skivad", "skivade", "skalad", "skalade", "kokt", "kokta", "rökt", "rökta", "malen", "malet", "malda", "stor", "stora",
            "liten", "lilla", "små", "svart", "svarta", "vit", "vita", "röd", "röda", "gul", "gula", "grön", "gröna", "mörk", "ljus",
            "lätt", "extra", "fin", "fint", "grov", "hel", "hela", "halv", "kall", "kallt", "kalla", "varm", "varmt", "mjuk", "mjukt",
            "naturell", "osaltat", "osaltad", "saltad", "neutral", "lika", "mellan",
            "piece", "pieces", "slice", "slices", "cube", "cubes", "wedge", "wedges", "strip", "strips", "rings", "sauce",
            "dressing", "filling", "large", "small", "medium", "fresh", "dried", "frozen", "ground", "chopped", "minced", "sliced",
            "diced", "grated", "shredded", "crushed", "whole", "virgin", "light", "dark", "heavy", "sweet", "unsalted", "salted",
            "plain", "purpose", "boneless", "skinless", "smoked", "toasted", "roasted", "cooked", "canned", "brown", "white",
            "black", "green", "yellow", "red", "hot", "cold", "warm", "softened", "melted", "fine", "finely", "coarse", "raw", "baby",
        )

        /** Foods of three letters that end compounds: "vitlök", "jasminris", "parmesanost", "smördeg", "rödvin", "peanut". */
        private val SHORT_HEADS: Set<String> = setOf("lök", "ris", "ost", "deg", "vin", "ägg", "nut", "pea", "egg", "oil")

        /** Endings that make "salt" + "ade" look like a compound; they never count as its second part. */
        private val ENDINGS: Set<String> = setOf("ande", "ende", "ning", "ningen", "ningar", "else", "ings", "ness", "less", "aste", "ades")

        /** Every brace escaped: Android's regex engine (ICU) rejects a bare `}` that the JVM accepts. */
        private val Template = Regex("""\{\{.*?\}\}|\{%.*?%\}|<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)

        /** [text] without Tandoor's templates (`{{ scale(100) }}`, `{{ ingredients[0] }}`) and HTML comments. */
        fun withoutTemplates(text: String): String = Template.replace(text, " ")

        /** The words of [text]: letters only, lower case, accents dropped except on å, ä and ö ("crème" → "creme"). */
        fun words(text: String): List<String> {
            val folded = StringBuilder(text.length)
            for (char in text.lowercase(Locale.ROOT)) {
                if (char in KEPT || char.code < ASCII) {
                    folded.append(char)
                } else {
                    Normalizer.normalize(char.toString(), Normalizer.Form.NFD).filterTo(folded) { Character.getType(it) != MARK }
                }
            }
            return folded.split(NotLetter).filter { it.isNotEmpty() }
        }

        private const val KEPT = "åäö"
        private const val ASCII = 128
        private val MARK: Int = Character.NON_SPACING_MARK.toInt()
        private val NotLetter = Regex("""[^\p{L}]+""")
        private val Letters = Regex("""\p{L}+""")
    }
}
