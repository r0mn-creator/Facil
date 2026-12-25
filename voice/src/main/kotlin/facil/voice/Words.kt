package facil.voice

import java.text.Normalizer

/** One spoken word: [raw] as recognised, [key] lower-case with no accents or punctuation. */
data class Word(val raw: String, val key: String)

/** A sentence that can be matched by [key] while still giving back the original words. */
class Words(val list: List<Word>) {
    constructor(word: Word) : this(listOf(word))

    val key: String = list.joinToString(" ") { it.key }

    /** The original words from character [start] of [key] onwards. */
    fun from(start: Int): Words {
        val skipped = key.substring(0, start).count { it == ' ' }
        return Words(list.drop(skipped))
    }

    fun drop(n: Int) = Words(list.drop(n))
    fun raw(): String = list.joinToString(" ") { it.raw }
    val isEmpty get() = list.isEmpty()
    operator fun plus(o: Words) = Words(list + o.list)
    operator fun contains(key: String) = list.any { it.key == key }

    companion object {
        fun of(text: String) = Words(
            text.trim().split(Regex("\\s+")).map { w -> Word(w, fold(w).let { misheard[it] ?: it }) }.filter { it.key.isNotEmpty() }
        )
    }
}

/** Words the recogniser always spells its own way. */
private val misheard = mapOf("leme" to "leeme", "lemelo" to "leemelo", "lemelos" to "leemelos")

private val marks = Regex("\\p{Mn}+")
private val notWord = Regex("[^a-z0-9:]")

fun fold(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(marks, "").replace(notWord, "")

/**
 * How a word sounds to a Spanish speaker. Recognisers spell names by guesswork
 * (Yesenia / Llesenia / Jesenia, Víctor / Bictor), so names are compared by sound.
 */
fun sound(key: String): String = key
    .replace("ph", "f").replace("qu", "k").replace("ch", "#")
    .replace(Regex("c(?=[ei])"), "s").replace("c", "k")
    .replace(Regex("g(?=[ei])"), "j")
    .replace("ll", "y").replace("v", "b").replace("z", "s").replace("h", "")
    .replace(Regex("(.)\\1+"), "$1")

/** Edit distance, for names that are nearly right. */
fun distance(a: String, b: String): Int {
    var prev = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        row[0] = i
        for (j in 1..b.length) {
            row[j] = minOf(prev[j] + 1, row[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        prev = row
    }
    return prev[b.length]
}
