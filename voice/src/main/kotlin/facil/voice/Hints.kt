package facil.voice

import facil.voice.Command.*

/**
 * Catches what no [Grammar] rule fits by the words that matter, so "oye, ¿y qué horas
 * serán?" still tells the time. Only for things that do no harm if misheard: calls and
 * messages never come from here.
 */
object Hints {
    /** One word from each of [all] must be there, and none from [never]. */
    private class Hint(val lang: Lang, val command: Command, val all: List<Set<String>>, val never: Set<String>)

    private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()
    private fun es(c: Command, vararg all: String, never: String = "") = Hint(Lang.ES, c, all.map(::words), words(never))
    private fun en(c: Command, vararg all: String, never: String = "") = Hint(Lang.EN, c, all.map(::words), words(never))

    private const val PILLS = "pastilla pastillas pastillita pastillitas medicina medicinas medicamento medicamentos"
    private const val LIGHT = "luz lucecita linterna lampara lamparita foco"

    private val hints = listOf(
        es(TookMedicine, "tome tomado", PILLS, never = "si no cuando que olvido"),
        es(AskMedicine, "no", "tome tomado", PILLS),
        es(AskMedicine, "que cual cuales cuando toca tocan falta faltan olvido si acuerdo", PILLS, never = "comprar compra"),
        es(LightOff, "apaga apagame apagale apague apagar quita", LIGHT),
        es(LightOn, "oscuro oscuridad", never = "color"),
        es(LightOn, "prende prendeme prendele prenda prender enciende enciendeme encender pon ponme necesito quiero", LIGHT),
        es(WhoCalled, "quien quienes alguien", "llamo llamaron marco marcaron hablo hablaron llamando marcando", never = "escribio"),
        es(WhoCalled, "llamadas", "perdidas tengo hay"),
        es(ReadMessages(Words(emptyList())), "mensaje mensajes mensajito mensajitos recado recados",
            "lee leeme leame leer ver nuevo nuevos llego llegaron tengo hay escuchar oir dime quien que", never = "manda mandar mandale enviar borra"),
        es(ReadMessages(Words(emptyList())), "leeme leame leemelo leamelo"),
        es(ReadMessages(Words(emptyList())), "que quien", "escribieron mandaron escribio", "me"),
        es(Tomorrow, "que", "dia fecha", "manana", never = "viene llega"),
        es(Date, "que cual", "dia fecha", "es hoy estamos", never = "viene llega cumpleanos cita"),
        es(Time, "que dime digame dices dice sabes sabe dame", "hora horas", never = "a viene llega abre abren cierra cierran cita"),
        es(Weather, "clima llover lluvia lloviendo llueve temperatura nublado"),
        es(Weather, "frio calor", "hace hara afuera", never = "tengo"),
        es(Battery, "pila bateria", never = "comprar compra pilas"),
        es(Slower, "despacio despacito lento lentito", never = "corre internet"),
        es(Faster, "rapido rapidito", "habla hable hablame hableme"),
        es(Quieter, "oye escucha esta", "fuerte recio", never = "no mas"),
        es(Louder, "fuerte recio alto", "habla hable hablame hableme mas"),
        es(ReadMessages(Words(emptyList())), "leelo leemelo leelos leemelos lealo leamelo"),
        es(Louder, "no", "oigo escucho oye escucha"),
        es(Louder, "sube subele subale ponle pongale mas", "volumen poquito tantito mas"),
        es(Quieter, "baja bajale bajele", "volumen poquito tantito mas"),
        es(Quieter, "bajito quedito quedo", "habla hable hablame hableme mas"),
        es(Repeat, "repite repiteme repita repitame"),
        es(Repeat, "que", "dijiste"),
        es(WhereAmI, "donde", "estoy"),
        es(Home, "inicio principio", "lleva llevame lleveme regresa regresame ve vete ir vuelve volver"),
        es(Home, "salte sal salir salirme salgase regresate regresame"),
        es(Cancel, "no", "quiero necesito", "nada"),
        es(Cancel, "dejame", "paz"),
        es(Cancel, "equivoque"),
        es(Open(Words.of("fotos")), "foto fotos retrato retratos", "ver mira mirar ensename muestrame abre", never = "manda mandale toma"),
        es(GoodNight, "apagate duermete descansa"),
        es(Joke, "chiste chistes chistecito"),
        es(ShowApps, "aplicaciones apps"),
        es(TakePhoto, "tomame tomar toma tomale tomarme tomarle sacar saca sacame", "foto fotos fotito selfie retrato"),
        es(Lonely, "aburrida aburrido triste sola solo solita solito", "estoy siento"),

        en(TookMedicine, "took taken", "pill pills medicine medication", never = "did if not"),
        en(AskMedicine, "pill pills medicine medication", "what when which did should"),
        en(LightOff, "off", "light flashlight"),
        en(LightOn, "on need", "light flashlight"),
        en(WhoCalled, "who anyone anybody", "called"),
        en(ReadMessages(Words(emptyList())), "message messages texts", "read any new have see hear", never = "send write"),
        en(Time, "what tell", "time", never = "at does will"),
        en(Tomorrow, "what", "day date", "tomorrow"),
        en(Date, "what", "day date", "is today"),
        en(Weather, "weather rain raining temperature"),
        en(Battery, "battery"),
        en(Slower, "slower slowly"),
        en(Louder, "louder"),
        en(Louder, "cant", "hear"),
        en(Quieter, "quieter"),
        en(Repeat, "repeat"),
        en(Joke, "joke"),
        en(TakePhoto, "take", "photo picture selfie"),
        en(Lonely, "bored sad lonely", "im am feel"),
    )

    fun find(said: Words): Heard {
        if (said.list.size > LONGEST) return Heard(Unknown, null)
        val keys = said.list.map { it.key }
        val hit = hints.firstOrNull { h -> h.all.all { some -> keys.any { it in some } } && keys.none { it in h.never } }
            ?: hints.firstOrNull { h -> h.all.all { some -> keys.any { k -> some.any { near(it, k) } } } && keys.none { it in h.never } }
            ?: return Heard(Unknown, null)
        val asked = hit.command == TookMedicine && said.list.any { '¿' in it.raw || '?' in it.raw }
        return Heard(if (asked) AskMedicine else hit.command, hit.lang)
    }

    /** Heard slightly wrong. Short words are too alike for this. */
    private fun near(word: String, heard: String) =
        word == heard || (word.length >= 6 && heard.length >= 5 && word[0] == heard[0] && distance(sound(word), sound(heard)) <= 1)

    /** A longer sentence is a story, not a request. */
    private const val LONGEST = 9
}
