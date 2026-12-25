package facil.voice

/** Someone she can call. [aliases] hold what she really says: "mi hija", "Mari", "la doctora". */
data class Person(val id: String, val name: String, val aliases: List<String> = emptyList())

sealed interface Who {
    /** [sure] is false when the name was only close, so the launcher asks before acting. */
    data class Found(val person: Person, val sure: Boolean, val wordsUsed: Int) : Who
    data class Several(val people: List<Person>, val wordsUsed: Int) : Who
    data class NotFound(val said: String) : Who
}

class People(val all: List<Person>) {

    private class Entry(val person: Person, val sounds: List<String>)

    private val entries = all.flatMap { p ->
        (listOf(p.name) + p.aliases).flatMap { label ->
            val words = label.split(' ').map { fold(it) }.filter { it.isNotEmpty() && it !in skip }
            // "María López" also answers to "María".
            listOf(words, words.take(1)).distinct().filter { it.isNotEmpty() }
        }.distinct().map { w -> Entry(p, w.map(::sound)) }
    }

    /**
     * Finds who [said] starts with. Extra words after the name are left for the
     * caller: in "dile a Ana ya voy", "ya voy" is the message.
     */
    fun find(said: Words): Who {
        val lead = said.list.takeWhile { it.key in skip }.size
        val sounds = said.list.drop(lead).map { sound(it.key) }
        if (sounds.isEmpty()) return Who.NotFound("")

        for (size in minOf(sounds.size, MAX_NAME_WORDS) downTo 1) {
            val heard = sounds.take(size)
            val hits = entries.filter { it.sounds == heard }.map { it.person }.distinct()
            if (hits.size == 1) return Who.Found(hits[0], true, lead + size)
            if (hits.size > 1) return Who.Several(hits, lead + size)
        }
        for (size in minOf(sounds.size, MAX_NAME_WORDS) downTo 1) {
            val heard = sounds.take(size).joinToString(" ")
            val near = entries.map { it to distance(it.sounds.joinToString(" "), heard) }
                .filter { (e, d) -> d <= allowed(e.sounds.joinToString(" ").length) }
            val best = near.minOfOrNull { it.second } ?: continue
            val hits = near.filter { it.second == best }.map { it.first.person }.distinct()
            return if (hits.size == 1) Who.Found(hits[0], false, lead + size) else Who.Several(hits, lead + size)
        }
        return Who.NotFound(said.raw())
    }

    private fun allowed(length: Int) = when {
        length <= 3 -> 0
        length <= 6 -> 1
        else -> 2
    }

    private companion object {
        const val MAX_NAME_WORDS = 4
        val skip = setOf("a", "al", "con", "mi", "el", "la", "my", "the", "to", "with")
    }
}
