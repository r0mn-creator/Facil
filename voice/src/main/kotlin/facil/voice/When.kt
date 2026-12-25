package facil.voice

import java.time.LocalDateTime

/** A reminder pulled out of a sentence. [at] is null when no time was given. */
data class Reminder(val what: Words, val at: LocalDateTime?, val daily: Boolean)

/**
 * Finds times such as "a las cinco y media de la tarde", "en media hora" or "at 7 pm".
 * With no part of the day given, the next time the clock shows that hour is meant, except
 * that alarms and daily reminders from five to eleven are taken as the morning.
 */
object When {
    private val numbers: Map<String, Int> = buildMap {
        val es = "una dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte"
        val en = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty"
        es.split(' ').forEachIndexed { i, w -> put(w, i + 1) }
        en.split(' ').forEachIndexed { i, w -> put(w, i + 1) }
        putAll(mapOf("un" to 1, "uno" to 1, "a" to 1, "an" to 1, "veinticinco" to 25, "treinta" to 30, "cuarenta" to 40,
            "cincuenta" to 50, "thirty" to 30, "forty" to 40, "fifty" to 50, "media" to 30, "cuarto" to 15))
    }
    private val n = "(?:\\d{1,2}|" + numbers.keys.sortedByDescending { it.length }.joinToString("|") + ")"

    private val daily = Regex("\\b(?:todos los dias|cada dia|diario|diariamente|every day|daily)\\b")
    private val tomorrow = Regex("(?<!la )(?<!por la )\\b(?:manana|tomorrow)\\b")
    private val soon = Regex("\\b(?:en|dentro de|in) (?<n>media|half an|$n) (?<unit>horas?|minutos?|hours?|minutes?)(?<half> y media)?\\b")
    private val clock = Regex(
        "\\b(?:a las?|at|para las?) (?<h>\\d{1,2}|$n)(?::(?<m>\\d{2})| y (?<y>$n)| (?<e>\\d{2}|thirty|fifteen))?(?<less> menos (?<l>$n))?" +
            "(?: (?:de|en|por|in) (?:la|the) (?<part>manana|madrugada|tarde|noche|morning|afternoon|evening)| (?<ampm>am|pm|a m|p m))?\\b"
    )
    private val noon = Regex("\\b(?:al mediodia|a mediodia|at noon)\\b")

    private fun value(s: String) = s.toIntOrNull() ?: numbers.getValue(s)

    fun find(said: Words, now: LocalDateTime): Reminder {
        // Blanked rather than removed, so positions still match the original words.
        val key = StringBuilder(said.key)
        fun take(m: MatchResult) { for (i in m.range) if (key[i] != ' ') key[i] = '_' }

        val everyDay = daily.find(key)?.also(::take) != null
        val early = everyDay || said.list.firstOrNull()?.key == Grammar.WAKE
        val at = when {
            soon.find(key) != null -> {
                val m = soon.find(key.toString())!!
                take(m)
                val hours = m.groups["unit"]!!.value.startsWith("ho")
                val word = m.groups["n"]!!.value
                val minutes = if (word == "media" || word == "half an") 30
                    else value(word) * (if (hours) 60 else 1) + (if (m.groups["half"] != null && hours) 30 else 0)
                now.plusMinutes(minutes.toLong()).withSecond(0).withNano(0)
            }
            noon.find(key) != null -> { take(noon.find(key)!!); next(now, 12 * 60, true, dayAfter(key, ::take)) }
            clock.find(key) != null -> {
                val m = clock.find(key)!!
                minuteOfDay(m)?.let { (minute, exact) -> take(m); next(now, minute, exact || (early && minute in 5 * 60 until 12 * 60), dayAfter(key, ::take)) }
            }
            else -> null
        }
        val spans = key.split(' ')
        val what = said.list.filterIndexed { i, _ -> spans[i].any { it != '_' } }
        return Reminder(Words(what), at, everyDay)
    }

    private fun dayAfter(key: CharSequence, take: (MatchResult) -> Unit) = tomorrow.find(key)?.also(take) != null

    /** Minute of the day, and whether morning or afternoon was made clear. */
    private fun minuteOfDay(m: MatchResult): Pair<Int, Boolean>? {
        var h = value(m.groups["h"]!!.value)
        val past = m.groups["m"] ?: m.groups["y"] ?: m.groups["e"]
        val minute = (past?.let { value(it.value) } ?: 0) - (m.groups["l"]?.let { value(it.value) } ?: 0)
        if (h > 23 || minute > 59) return null
        val part = m.groups["part"]?.value ?: m.groups["ampm"]?.value?.replace(" ", "")
        when (part) {
            "tarde", "afternoon", "evening", "pm" -> if (h < 12) h += 12
            "noche" -> if (h == 12) h = 0 else if (h in 5..11) h += 12
            "manana", "madrugada", "morning", "am" -> if (h == 12) h = 0
        }
        return Math.floorMod(h * 60 + minute, 24 * 60) to (part != null || h > 12)
    }

    private fun next(now: LocalDateTime, minute: Int, exact: Boolean, tomorrow: Boolean): LocalDateTime {
        val day = now.toLocalDate().atStartOfDay()
        // "Mañana a las siete" with nothing else said is taken as the morning.
        if (tomorrow) return day.plusDays(1).plusMinutes(minute.toLong())
        val options = if (exact) listOf(minute) else listOf(minute % 720, minute % 720 + 720)
        return options.flatMap { listOf(day.plusMinutes(it.toLong()), day.plusDays(1).plusMinutes(it.toLong())) }
            .filter { it.isAfter(now) }.min()
    }
}
