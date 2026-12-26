package facil.voice

/**
 * Tells Spanish from English by the little words nobody can avoid. Grammar rules already know
 * their language; this is for everything else: dictated messages, texts that arrive, and
 * sentences that were not understood but still deserve an answer in the right language.
 */
object Tongue {
    internal val spanish = ("el la los las un una unos unas de del al que y o en con por para pero como cuando donde quien cual si " +
        "ya muy mas mi mis tu tus su sus se le les lo te nos yo es esta este esto estoy estas son soy era fue hay ha he voy va " +
        "vas van tengo tiene quiero quiere puede puedo hoy manana ayer aqui ahi alla bien bueno gracias hola todo nada algo " +
        "mucho poco porque tambien siempre luego ahorita hijo hija mama papa abuela casa dia noche").split(' ').toSet()
    internal val english = ("the an of to and or in on at with for but how when where who which what if is are was were am be been " +
        "it its i im you your he she his her they them we us our this that these those there here have has had do does did " +
        "will would can could should want need go going get got not dont very more my yes thanks thank hello today tomorrow " +
        "yesterday good all some about because always later son daughter mom dad home day night please").split(' ').toSet()
    private val marks = Regex("[áéíóúñü¿¡]", RegexOption.IGNORE_CASE)

    /** How much of [text] sounds like [lang], from 0 to 1. */
    fun share(text: String, lang: Lang): Float {
        val words = Words.of(text).list
        if (words.isEmpty()) return 0f
        val known = if (lang == Lang.ES) spanish else english
        return words.count { it.key in known || (lang == Lang.ES && marks.containsMatchIn(it.raw)) } / words.size.toFloat()
    }

    /** Null when there is nothing to go by, as with a name or "OK". */
    fun of(text: String): Lang? {
        val es = share(text, Lang.ES)
        val en = share(text, Lang.EN)
        return if (es == en) null else if (es > en) Lang.ES else Lang.EN
    }
}
