package facil.voice

/** What to do to a piece of writing after she has spoken into the keyboard. */
sealed interface Edit {
    data class Add(val text: String) : Edit
    /** The whole text again, with a word changed. */
    data class Change(val text: String) : Edit
    /** Takes away what was said last. */
    data object Erase : Edit
    data object Restart : Edit
    data object Done : Edit
}

/**
 * Turns speech into writing for any app. Everything she says is written down, except a few short
 * commands, and those only once there is something to use them on: "Listo" can also be an answer.
 */
object Dictation {
    /** Which kind of text goes in the field. */
    enum class Kind { TEXT, SEARCH, NUMBER, ADDRESS }

    private const val ERASE = "(?:borra|borrar|borralo|borrala|borre|borrelo|erase|delete)(?: (?:eso|esto|lo ultimo|that|this|it))?"
    private val erase = Regex("^$ERASE$")
    private val restart = Regex("^(?:(?:empieza|empezar|empiece|borra|borralo|borrar)(?: todo)? )?(?:otra vez|de nuevo)$|^borra(?:r|lo)? todo$|^(?:start over|start again|try again|erase everything|delete everything)$")
    private val done = Regex("^(?:ya )?(?:listo|lista|termine|ya termine)$|^(?:i m |im )?(?:done|finished)$")
    private val change = Regex("^(?:cambia|cambiar|cambie|change|replace) (.+) (?:por|to|for|with) (.+)$")

    /** Of the things she may have said, the one that sounds most like a language. The first hears best, so it wins a tie. */
    fun best(guesses: List<String>): String? {
        fun sense(s: String) = maxOf(Tongue.share(s, Lang.ES), Tongue.share(s, Lang.EN))
        return guesses.firstOrNull()?.let { first -> guesses.maxBy { sense(it) + if (it == first) .15f else 0f } }
    }

    /** [before] is what is already written in front of the cursor. Null when nothing was heard. */
    fun hear(guesses: List<String>, before: String, kind: Kind = Kind.TEXT): Edit? {
        if (before.isNotBlank()) for (g in guesses) {
            val said = Words.of(g)
            when {
                erase.matches(said.key) -> return Edit.Erase
                restart.matches(said.key) -> return Edit.Restart
                done.matches(said.key) -> return Edit.Done
            }
            change.find(said.key)?.let { m ->
                val from = m.groupValues[1]
                val to = said.from(m.groups[2]!!.range.first).raw().trimEnd('.', ',')
                swap(before, from, to)?.let { return Edit.Change(it) }
            }
        }
        val text = when (kind) {
            Kind.NUMBER -> guesses.map(::digits).maxByOrNull { it.length }
            Kind.ADDRESS -> best(guesses)?.let(::address)
            Kind.SEARCH -> best(guesses)?.trim('.', ' ', '¿', '?')
            Kind.TEXT -> best(guesses)?.let(::figures)?.let(::asked)
        }
        return text?.takeIf { it.isNotBlank() }?.let { Edit.Add(if (kind == Kind.TEXT || kind == Kind.SEARCH) join(before, it) else it) }
    }

    /** The ears often open a question without closing it. */
    private fun asked(text: String) = if (text.lastIndexOf('¿') > text.lastIndexOf('?')) text.trimEnd('.', ' ') + "?" else text

    /** [text] with a space in front where one is needed, and no capital in the middle of a sentence. */
    fun join(before: String, text: String): String {
        val last = before.trimEnd().lastOrNull()
        val inside = last != null && last !in ".!?…" && !before.endsWith('\n')
        val first = text.substringBefore(' ')
        val low = inside && common(first) && first != "I"
        return (if (before.isEmpty() || before.last().isWhitespace() || before.last() in "¿¡(\"@/") "" else " ") + if (low) text.replaceFirstChar { it.lowercase() } else text
    }

    /** Words that only have a capital because they came first. The rest may be names, and keep theirs. */
    private val plain = Tongue.spanish + Tongue.english + ("otra otro otras otros vez entonces despues antes ahora mientras aunque pues " +
        "espero creo digo dile dime vamos vengo viene llego llega nuestra nuestro ese esa eso ese aquel cada desde hasta entre sin sobre " +
        "segun tan tanto todos todas tal vez quizas mejor peor solo solamente tambien tampoco nunca nadie alguien estamos estan somos " +
        "tenemos podemos queremos haz mira oye cambia cuando cuanto cuantos then after before now while maybe see also never let tell call").split(' ')
    private fun common(word: String) = fold(word) in plain

    /** The last [from] in [text] made into [to], or null when it is not there. */
    fun swap(text: String, from: String, to: String): String? {
        val spots = Regex("[\\p{L}\\p{N}]+").findAll(text).toList()
        val want = from.split(' ').map(::sound)
        val at = spots.windowed(want.size).lastOrNull { w -> w.map { sound(fold(it.value)) } == want } ?: return null
        val old = at.first().value
        val new = if (old.first().isUpperCase()) to.replaceFirstChar { it.uppercase() }
            else if (common(to.substringBefore(' ')) || fold(to) in days) to.replaceFirstChar { it.lowercase() } else to
        return text.replaceRange(at.first().range.first, at.last().range.last + 1, new)
    }
    private val days = "lunes martes miercoles jueves viernes sabado domingo".split(' ').toSet()

    private val email = listOf("arroba" to "@", "at" to "@", "punto" to ".", "dot" to ".", "guion bajo" to "_", "underscore" to "_", "guion" to "-", "dash" to "-", "diagonal" to "/", "slash" to "/")

    /** "maria arroba gmail punto com" */
    private fun address(said: String): String =
        email.fold(said.lowercase()) { s, (word, sign) -> s.replace(Regex("(?<= |^)$word(?= |$)"), sign) }
            .let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+|\\s+|[,;?!¿¡]"), "") }.trimEnd('.')

    /* ---- Numbers ---- */

    private val values: Map<String, Int> = buildMap {
        fun all(from: Int, step: Int, words: String) = words.split(' ').forEachIndexed { i, w -> w.split('/').forEach { put(it, from + i * step) } }
        all(0, 1, "cero/zero/oh uno/un/una/one dos/two tres/three cuatro/four cinco/five seis/six siete/seven ocho/eight nueve/nine diez/ten once/eleven doce/twelve trece/thirteen " +
            "catorce/fourteen quince/fifteen dieciseis/sixteen diecisiete/seventeen dieciocho/eighteen diecinueve/nineteen veinte/twenty " +
            "veintiuno/veintiun veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve")
        all(30, 10, "treinta/thirty cuarenta/forty cincuenta/fifty sesenta/sixty setenta/seventy ochenta/eighty noventa/ninety cien/ciento")
        all(200, 100, "doscientos/doscientas trescientos/trescientas cuatrocientos quinientos seiscientos setecientos ochocientos novecientos")
    }
    private val english = "twenty thirty forty fifty sixty seventy eighty ninety".split(' ').toSet()

    /**
     * A number as people say one aloud, in groups: "cincuenta y cinco, doce, treinta y cuatro" is
     * 551234. Anything that is not a number is left out.
     */
    fun digits(said: String): String {
        val out = StringBuilder()
        var held = -1
        var joined = false
        fun close() { if (held >= 0) out.append(held); held = -1; joined = false }
        var last = ""
        for (w in Words.of(said.replace('-', ' ')).list) {
            val v = values[w.key]
            when {
                w.key == "y" || w.key == "and" -> { joined = true; continue }
                w.key.all { it.isDigit() } -> { close(); out.append(w.key) }
                v == null -> close()
                // A hundred takes anything smaller, a ten only a unit: after "y" in Spanish, straight away in English.
                held >= 100 && held % 100 == 0 && v < 100 && v > 0 -> held += v
                held >= 20 && held % 10 == 0 && v in 1..9 && (joined || last in english) -> held += v
                else -> { close(); held = v }
            }
            joined = false
            last = w.key
        }
        close()
        return out.toString()
    }

    /** Long numbers in a sentence as figures. Short ones stay the way they were heard. */
    private fun figures(text: String): String {
        val words = text.split(' ')
        val out = ArrayList<String>()
        var i = 0
        while (i < words.size) {
            var j = i
            while (j < words.size && fold(words[j]).let { it in values || it.isNotEmpty() && it.all(Char::isDigit) || j > i && it == "y" }) j++
            while (j > i && fold(words[j - 1]) == "y") j--
            val run = words.subList(i, j).joinToString(" ")
            val number = digits(run)
            if (number.length >= LONG) { out += number + run.takeLastWhile { it in ".,?!" }; i = j }
            else { out += words.subList(i, maxOf(j, i + 1)); i = maxOf(j, i + 1) }
        }
        return out.joinToString(" ")
    }

    /** [text] the way it should be read aloud: long numbers one figure at a time. */
    fun aloud(text: String) = text.replace(Regex("\\d{$LONG,}")) { it.value.toList().joinToString(", ") }

    private const val LONG = 7
}
