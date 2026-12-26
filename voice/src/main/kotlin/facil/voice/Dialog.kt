package facil.voice

import facil.voice.Command.*
import java.time.LocalDateTime

/** Something for the phone to do once the request is understood. */
sealed interface Action {
    data class PlaceCall(val person: Person, val video: Boolean) : Action
    data class DialNumber(val number: String) : Action
    data class SendMessage(val person: Person, val text: String) : Action
    data class ReadMessages(val from: Person?) : Action
    data class Remind(val text: String, val at: LocalDateTime, val daily: Boolean) : Action
    data class OpenApp(val app: App) : Action
    /** Looks for [what] in whatever plays videos or music. */
    data class Play(val what: String) : Action
    /** A question for the internet. With a [topic], "what is" or "who was", the answer can be read out. */
    data class Ask(val question: String, val topic: String? = null) : Action
    /** Shows and reads out the number, one digit at a time. */
    data class TellNumber(val person: Person) : Action
    /** Opens a new page of the phone book with the name filled in. */
    data class AddPerson(val name: String) : Action
    data object AnswerCall : Action
    data object EndCall : Action
    /** Starts the countdown that calls family, or the emergency services if [emergency]. */
    data class StartHelp(val emergency: Boolean = false) : Action
    /** Things only the phone can do or knows, such as the volume or the battery. */
    data class Simple(val command: Command) : Action
}

/** [say] is spoken aloud; when [listen] is true the microphone opens again for the answer. */
data class Turn(val say: String?, val action: Action? = null, val listen: Boolean = false, val lang: Lang)

/** What the phone is doing, because "sí" means "answer" while it rings. */
enum class Phone { IDLE, RINGING, IN_CALL }

/**
 * Holds the conversation: asks for whatever is missing, and never sends a message or
 * dials an uncertain name without reading it back first.
 */
class Dialog(
    private val people: () -> People,
    var lang: Lang = Lang.ES,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val apps: () -> Apps = { Apps(emptyList()) },
) {
    private sealed interface Waiting {
        /** Needs a person; [then] carries on once there is one. */
        data class ForWho(val choices: List<Person>?, val then: (Person) -> Turn) : Waiting
        data class ForBody(val person: Person) : Waiting
        data class ForApp(val choices: List<App>?) : Waiting
        data class ForTime(val what: Words, val daily: Boolean) : Waiting
        data class ForTask(val at: LocalDateTime?, val daily: Boolean) : Waiting
        /** [change] handles "no, a Carlos" and returns null when it was not a correction. */
        data class ForYes(val question: String, val yes: () -> Turn, val no: () -> Turn, val change: (Words) -> Turn?) : Waiting
    }

    private var waiting: Waiting? = null
    /** True while a yes or no is expected, so the screen can show the two buttons. */
    val wantsYesNo get() = waiting is Waiting.ForYes

    private var misses = 0
    private var jokes = 0
    private var lastSaid: String? = null

    /** Who wrote last, so "contéstale que sí" knows where to go. */
    var lastSender: Person? = null
        set(value) { field = value; if (value != null) about = value }

    /** Who was last talked about, for "llámala" and "dile que sí". */
    var about: Person? = null

    /** The last person called or who called, for "llama otra vez" and "regrésale la llamada". */
    var lastCalled: Person? = null
    /** Also who is calling right now, while it rings; null for a number she does not have. */
    var lastCaller: Person? = null
        set(value) { field = value; if (value != null) about = value }

    /** Lets the phone start a conversation: "Le escribió Ana. ¿Se lo leo?" */
    fun offer(question: String, yes: () -> Turn): Turn {
        lastSaid = question
        return confirm(question, yes)
    }

    fun callTo(p: Person, video: Boolean = false) = call(p, video)

    /** Asks for the message, as when "Contestar" is touched. */
    fun writeTo(p: Person) = withBody(p, nothing).also { lastSaid = it.say }

    fun reset() { waiting = null; misses = 0 }

    /** The guess the last answer was based on, to show her what was understood. */
    var understood = ""
        private set

    fun hear(text: String, phone: Phone = Phone.IDLE) = hear(listOf(text), phone)

    /** [guesses] are what the recogniser thinks was said, most likely first. */
    fun hear(guesses: List<String>, phone: Phone = Phone.IDLE): Turn {
        val before = waiting
        val text = choose(guesses.filter { it.isNotBlank() }.ifEmpty { listOf("") }, phone)
        understood = text.ifEmpty { guesses.firstOrNull().orEmpty() }
        // Dictated words are hers, so only a plain "cancela" or "ayuda" is taken out of them.
        val heard = if (before is Waiting.ForBody || before is Waiting.ForTask) Grammar.parse(text) else parse(text)
        // The answer comes in the language of the question. Dictated words never switch it:
        // a message in English for a grandson does not mean the talk is in English now.
        if (before !is Waiting.ForBody && before !is Waiting.ForTask) {
            (heard.lang ?: Tongue.of(text).takeIf { heard.command == Unknown && before == null && agreed(it, guesses) })?.let { lang = it }
        }
        val turn = when {
            phone == Phone.RINGING -> whileRinging(text, heard.command)
            phone == Phone.IN_CALL && heard.command in setOf(HangUp, Cancel) -> done(null, Action.EndCall)
            before != null -> answerTo(before, text, heard.command)
            else -> run(heard.command, text)
        }
        if (turn.say != null) lastSaid = turn.say
        return turn
    }

    /** Leaving for a web page is a big step for someone who cannot see it well, so she is asked first,
     *  unless she [asked] for a search. */
    private fun lookUp(question: Words, asked: Boolean): Turn {
        val about = topic.find(question.key)?.let { question.from(it.range.last + 1).raw().trim('?', '.', ' ') }
        if (!about.isNullOrEmpty()) return done(say.lookingUp, Action.Ask(question.raw(), about))
        if (asked) return done(say.lookingUp, Action.Ask(question.raw()))
        return confirm(say.shallISearch, { done(say.lookingUp, Action.Ask(question.raw())) })
    }

    /** One ear hearing English in a mumble is not enough to start answering in English. */
    private fun agreed(lang: Lang?, guesses: List<String>) = guesses.count { Tongue.of(it) == lang } * 2 >= guesses.size

    /** "Ver" or "pon" with something that is no app was never about apps. */
    private fun parse(text: String): Heard {
        val heard = Grammar.parse(text)
        val c = heard.command
        return when {
            c is Open && c.loose && apps().find(c.app).apps.isEmpty() -> Hints.find(Words.of(text))
            c is Play && apps().find(c.what).sure -> Heard(Open(c.what), heard.lang)
            c == Unknown || c is Ask -> Hints.find(Words.of(text)).takeIf { it.command != Unknown } ?: nearly(text) ?: heard
            else -> heard
        }
    }

    /** One word on its own, heard a letter or two wrong: "cuelda" for "cuelga". */
    private fun nearly(text: String): Heard? {
        val said = Words.of(text)
        if (said.list.size <= 3) mumbledHelp.forEach { (sound, word) -> if (sound.matches(said.key.replace(" ", ""))) return Grammar.parse(word) }
        val word = said.list.singleOrNull()?.key ?: return null
        val best = alone.map { it to distance(word, it) }.filter { (w, d) -> d <= if (w.length < 7) 1 else 2 }.minByOrNull { it.second }
        return best?.let { Grammar.parse(it.first) }
    }

    /** Picks the guess that makes sense here, such as the one naming a real contact. */
    private fun choose(guesses: List<String>, phone: Phone): String {
        val w = waiting
        if (guesses.size == 1) return guesses[0]
        // One guess may come from a Spanish ear and the other from an English one: the right one reads like its language.
        if (phone == Phone.IDLE && (w is Waiting.ForBody || w is Waiting.ForTask)) return guesses.maxWith(compareBy(::fluency, { support(it, guesses) }))
        guesses.filter { parse(it).command == Help }.let { if (it.size * 2 >= guesses.size) return it.first() }
        if (w is Waiting.ForYes || phone == Phone.RINGING) {
            val answer = if (phone == Phone.RINGING) ::pickUp else ::yesNo
            val answers = guesses.mapNotNull { answer(it) }.distinct()
            // "Sí" and "no" both heard: better to ask again than to guess.
            if (answers.size > 1) return ""
            if (phone == Phone.RINGING && answers.size == 1) return guesses.first { answer(it) != null }
        }
        return guesses.maxWith(compareBy({ score(it, w) }, ::appWords, ::fluency, { support(it, guesses) }))
    }

    private fun fluency(text: String) = maxOf(Tongue.share(text, Lang.ES), Tongue.share(text, Lang.EN))

    /** How far the other guesses bear this one out, so a word only one of them heard loses. */
    private fun support(text: String, guesses: List<String>): Double {
        val all = guesses.map(Words::of)
        return Words.of(text).list.map { w -> all.count { w.key in it } }.average()
    }

    private fun score(text: String, w: Waiting?): Int {
        fun who(words: Words, pool: People) = when (val f = pool.find(words)) {
            is Who.Found -> if (f.sure) 4 else 2
            is Who.Several -> 3
            is Who.NotFound -> 1
        }
        if (w is Waiting.ForWho) who(Grammar.trim(Words.of(text)), w.choices?.let(::People) ?: people()).let { if (it > 1) return it }
        if (w is Waiting.ForApp) appScore(Grammar.trim(Words.of(text))).let { if (it > 1) return it }
        return when (val c = parse(text).command) {
            Unknown -> if (yesNo(text) != null) 3 else 0
            is Call -> if (c.who.isEmpty) 2 else who(c.who, people())
            is Send -> if (c.who.isEmpty) 2 else who(c.who, people())
            is Open -> if (c.app.isEmpty) 1 else appScore(c.app)
            else -> 4
        }
    }

    /** "Google Maps" says more than "Google", when one ear missed the end. */
    private fun appWords(text: String) = (parse(text).command as? Open)?.let { if (apps().find(it.app).sure) it.app.list.size else 0 } ?: 0

    private fun appScore(said: Words) = apps().find(said).let { if (it.apps.isEmpty()) 1 else if (it.sure) 4 else 2 }

    private fun yesNo(text: String): Boolean? {
        when (Grammar.parse(text).command) { Yes, Answer -> return true; No, HangUp -> return false; else -> {} }
        val w = Grammar.trim(Words.of(text))
        return when (w.list.firstOrNull()?.key) {
            "si", "claro", "yes", "andale", "dale" -> true.takeIf { w.list.size <= 4 && "no" !in w && "pero" !in w && "but" !in w }
            "no" -> false.takeIf { w.list.size <= 3 }
            else -> null
        }
    }

    /** Whether to take the call that is ringing: "Aswer" or "contesta la llamara" will do. */
    private fun pickUp(text: String): Boolean? {
        yesNo(text)?.let { return it }
        when (parse(text).command) { Yes, Answer -> return true; No, HangUp, Cancel -> return false; else -> {} }
        val w = Words.of(text)
        return true.takeIf { w.list.firstOrNull()?.key in setOf("contesta", "conteste", "answer") && w.list.size <= 4 && "no" !in w }
    }

    private fun whileRinging(text: String, c: Command): Turn = when {
        c == Help || c == Emergency -> run(c, text)
        c == WhoIsIt -> ask(say.itIs(lastCaller?.name) + " " + say.answerIt)
        pickUp(text) == false -> done(null, Action.EndCall)
        pickUp(text) == true -> done(null, Action.AnswerCall)
        else -> ask(say.answerIt)
    }

    private fun answerTo(w: Waiting, text: String, c: Command): Turn {
        if (c == Help || c == Emergency) {
            // "Me caí" can be the very message being dictated, but a real fall matters more.
            return run(c, text)
        }
        if (c == Cancel) return done(say.cancelled)
        if (c == Repeat && lastSaid != null) return ask(lastSaid!!)
        return when (w) {
            is Waiting.ForBody -> confirmMessage(w.person, bodyOnly(Words.of(text)))
            is Waiting.ForTime -> {
                val r = When.find(Words.of(timeLike(text)), now())
                if (r.at == null) missed(say.whatTime) else confirmReminder(w.what, r.at, w.daily || r.daily)
            }
            is Waiting.ForTask -> remind(Words.of(text), w.at, w.daily)
            is Waiting.ForYes -> {
                val yes = yesNo(text)
                // "No" may be followed by the correction: "no, a Carlos".
                val changed = if (yes != true) w.change(Grammar.trimStart(Words.of(text))) else null
                when {
                    yes == true -> { waiting = null; w.yes() }
                    changed != null -> changed
                    yes == false -> { waiting = null; w.no() }
                    c == Unknown -> missed(w.question)
                    else -> run(c, text)
                }
            }
            is Waiting.ForApp -> {
                val name = Grammar.trim(Words.of(text))
                w.choices?.let { nth(name, it) }?.let { return done(say.opening(it.name), Action.OpenApp(it)) }
                val pool = w.choices?.let(::Apps) ?: apps()
                val found = pool.find(name)
                when {
                    found.sure || (c == Unknown && found.apps.isNotEmpty()) -> open(name, pool)
                    c == Unknown -> missed(say.whichApp)
                    else -> run(c, text)
                }
            }
            is Waiting.ForWho -> {
                val pool = w.choices?.let(::People) ?: people()
                val name = Grammar.trim(Words.of(text))
                w.choices?.let { some -> nth(name, some) ?: bySurname(name, some) }?.let { waiting = null; return w.then(it) }
                when (val who = pool.find(name)) {
                    is Who.Found -> { waiting = null; withPerson(who, w.then) }
                    is Who.Several -> chooseFrom(who.people, w.then)
                    is Who.NotFound -> if (c == Unknown) missed(say.whoAgain) else run(c, text)
                }
            }
        }
    }

    private fun run(c: Command, text: String): Turn {
        waiting = null
        misses = if (c == Unknown) misses else 0
        return when (c) {
            is Call -> resolve(c.who, say.whoToCall, whole = true) { call(it, c.video) }
            CallThem -> about?.let { call(it, false) } ?: resolve(nothing, say.whoToCall) { call(it, false) }
            Redial -> lastCalled?.let { call(it, false) } ?: resolve(nothing, say.whoToCall) { call(it, false) }
            CallBack -> lastCaller?.let { call(it, false) } ?: done(say.noMissedCalls)
            is Dial -> confirm(say.dialThis(c.number), { done(say.dialling, Action.DialNumber(c.number)) })
            is Send -> send(c)
            is Reply -> lastSender?.let { withBody(it, c.body) } ?: resolve(nothing, say.whoToWrite) { withBody(it, c.body) }
            is ReadMessages ->
                if (c.from.isEmpty) done(null, Action.ReadMessages(null))
                else resolve(c.from, say.whoseMessages) { done(null, Action.ReadMessages(it)) }
            is Remind -> When.find(c.said, now()).let { remind(it.what, it.at, it.daily) }
            is Open -> open(c.app)
            is Play -> done(say.playing(c.what.raw()), Action.Play(c.what.raw()))
            is PutOn -> {
                val who = people().find(c.who)
                if (who is Who.Found && who.sure && who.wordsUsed == c.who.list.size) confirm(say.callThem(who.person.name), { call(who.person, false) })
                else if (apps().find(c.who).sure) open(c.who)
                else confirm(say.putOn(c.who.raw()), { done(say.playing(c.who.raw()), Action.Play(c.who.raw())) })
            }
            // "¿Dónde está mi hija?" is about the family, not the world.
            is Ask -> guess(Words.of(text), onlyFamily = true) ?: lookUp(c.question, asked = c.question.key != Words.of(text).key)
            is AskNumber -> resolve(c.who, say.whoAgain) { done(null, Action.TellNumber(it)) }
            is AddPerson -> c.name.raw().trimEnd('.').replaceFirstChar { it.uppercase() }.let { done(say.adding(it), Action.AddPerson(it)) }
            WhoIsIt -> done(say.nobodyCalling)
            Unwell -> confirm(say.sorryUnwell, { done(null, Action.StartHelp()) })
            Lonely -> confirm(say.keepCompany, { resolve(nothing, say.whoToCall) { call(it, false) } }, no = { done(say.welcome) }) { said ->
                (people().find(said.dropWhile { it in corrections || it == "si" || it == "llama" }) as? Who.Found)?.takeIf { it.sure }?.let { call(it.person, false) }
            }
            Joke -> done(say.jokes[jokes++ % say.jokes.size])
            WhoAreYou -> done(say.iAm).copy(listen = true)
            Love -> done(say.howKind)
            GoodNight -> done(say.goodNight)
            Help -> done(null, Action.StartHelp())
            Emergency -> done(null, Action.StartHelp(emergency = true))
            // Nothing is ringing, so "contesta" means the last message.
            Answer -> lastSender?.let { withBody(it, nothing) } ?: done(say.nobodyCalling)
            HangUp, Cancel, No, Dont -> done(say.cancelled)
            ImFine -> done(say.glad)
            Year -> done(say.year(now()))
            Time -> done(say.time(now()))
            Date -> done(say.today(now()))
            Tomorrow -> done(say.tomorrow(now().plusDays(1)))
            Hello -> done(say.hello(now().hour)).copy(listen = true)
            HowAreYou -> done(say.imWell).copy(listen = true)
            Thanks -> done(say.welcome)
            Repeat -> lastSaid?.let { done(it) } ?: done(say.examples).copy(listen = true)
            WhatCanISay -> done(say.examples).copy(listen = true)
            Yes -> missed(null)
            Unknown -> guess(Words.of(text)) ?: missed(null)
            else -> done(null, Action.Simple(c))
        }
    }

    private val nothing = Words(emptyList())

    private fun call(p: Person, video: Boolean): Turn {
        about = p
        lastCalled = p
        return done(say.calling(p.name, video), Action.PlaceCall(p, video))
    }

    private fun open(name: Words, pool: Apps = apps()): Turn {
        waiting = null
        if (name.isEmpty) return whichApp(null)
        val found = pool.find(name)
        val app = found.apps.singleOrNull()
        return when {
            found.apps.isEmpty() -> confirm(say.noSuchApp(name.raw().trimEnd('.', ',', '?', '!')), { done(null, Action.Simple(ShowApps)) }, change = ::otherApp)
            app == null -> whichApp(found.apps.take(3))
            found.sure -> done(say.opening(app.name), Action.OpenApp(app))
            else -> confirm(say.openIt(app.name), { done(say.opening(app.name), Action.OpenApp(app)) }, no = { whichApp(null) }, change = ::otherApp)
        }
    }

    private fun whichApp(choices: List<App>?): Turn {
        waiting = Waiting.ForApp(choices)
        return ask(choices?.let { some -> say.whichOne(some.map { it.name }) } ?: say.whichApp)
    }

    /** "No, YouTube". */
    private fun otherApp(said: Words): Turn? {
        val rest = said.dropWhile { it in corrections }
        return if (apps().find(rest).sure) open(rest) else null
    }

    /**
     * A sentence no rule fits, but which names somebody: "este, a mi hija, que la quiero
     * llamar". Only ever asks; nothing is done without a yes.
     */
    private fun guess(said: Words, onlyFamily: Boolean = false): Turn? {
        val trimmed = Grammar.trim(said)
        val bare = (people().find(trimmed.dropWhile { it in wishes }) as? Who.Found)
            ?.takeIf { it.sure && it.wordsUsed == trimmed.dropWhile { k -> k in wishes }.list.size }?.person
        val app = trimmed.dropWhile { it in wishes }
        if (!onlyFamily && bare == null && apps().find(app).sure) return open(app)
        val named = bare ?: said.list.indices.firstNotNullOfOrNull { (people().find(said.drop(it)) as? Who.Found)?.takeIf { f -> f.sure }?.person } ?: return null
        return when {
            messageHint.containsMatchIn(said.key) -> confirm(say.writeTo(named.name), { withBody(named, nothing) })
            onlyFamily && !familyHint.containsMatchIn(said.key) -> null
            bare != null || onlyFamily || callHint.containsMatchIn(said.key) || familyHint.containsMatchIn(said.key) -> confirm(say.callThem(named.name), { call(named, false) })
            else -> null
        }
    }

    private fun send(c: Send): Turn {
        fun shaped(body: Words) = if (c.question) asQuestion(body) else body
        if (c.who.isEmpty) {
            val p = about.takeIf { !c.body.isEmpty }
            return if (p != null) withBody(p, shaped(c.body)) else resolve(c.who, say.whoToWrite) { withBody(it, shaped(c.body)) }
        }
        // "Tell her I'm on my way" is for whoever was being talked about, as "dile que ya voy" is.
        afterThem(c)?.let {
            val body = shaped(it)
            return (about ?: lastSender)?.let { withBody(it, body) } ?: resolve(nothing, say.whoToWrite) { withBody(it, body) }
        }
        val who = people().find(c.who)
        // "Escríbele a Ana ya voy": with no "que", the rest of the sentence is the message.
        val used = (who as? Who.Found)?.wordsUsed ?: (who as? Who.Several)?.wordsUsed ?: 0
        var rest = c.who.drop(used)
        // "A mi hija María": the second name is the same person, not the message.
        if (who is Who.Found) rest = rest.drop(sameAgain(who.person, rest))
        // "Dile a María y a Carlos que…": one message is read back and sent at a time.
        val other = rest.list.firstOrNull()?.key in setOf("y", "and") && (people().find(rest.drop(1)) as? Who.Found)?.sure == true
        if (other && who is Who.Found) return handle(who) { withBody(it, shaped(c.body)) }.let { it.copy(say = "${say.oneByOne} ${it.say}") }
        val body = if (used == 0 || rest.isEmpty) c.body else joinBody(rest, c.body)
        return handle(who) { withBody(it, shaped(body)) }
    }

    /** The message in "tell her I'm on my way", or null when a name was said. */
    private fun afterThem(c: Send): Words? {
        if (c.who.list.firstOrNull()?.key !in setOf("her", "him", "them")) return null
        val rest = c.who.drop(1).let { if (it.list.firstOrNull()?.key == "know") it.drop(1) else it }
        return if (rest.isEmpty) c.body else joinBody(rest, c.body)
    }

    private fun sameAgain(p: Person, rest: Words): Int =
        (People(listOf(p)).find(rest) as? Who.Found)?.takeIf { it.sure }?.wordsUsed ?: 0

    /** Puts back the "que" that split "Ana ya voy | que me esperes". */
    private fun joinBody(rest: Words, body: Words) =
        if (body.isEmpty) rest else rest + Words(Word(if (lang == Lang.ES) "que" else "that", "que")) + body

    /** "Si ya comió" becomes "¿Ya comió?". */
    private fun asQuestion(body: Words): Words {
        if (body.isEmpty) return body
        val words = if (body.list[0].key in setOf("si", "if") && body.list.size > 1) body.drop(1).list else body.list
        val text = Words(words).raw().trim('¿', '?', '.').replaceFirstChar { it.uppercase() }
        return Words.of(if (lang == Lang.ES) "¿$text?" else "$text?")
    }

    /** Asked for the message, people often answer "dile que ya voy" instead of "ya voy". */
    private fun bodyOnly(said: Words): Words {
        val c = Grammar.parse(said.raw()).command
        if (c is Send && c.who.isEmpty && !c.body.isEmpty) return c.body
        if (c is Send) afterThem(c)?.takeIf { !it.isEmpty }?.let { return it }
        // Said on its own, "que ya llegué" is only "ya llegué". A wish gets its "que" back later.
        return if (lang == Lang.ES && said.list.size > 1 && said.list[0].raw.lowercase() == "que") said.drop(1) else said
    }

    private fun withBody(p: Person, body: Words): Turn {
        about = p
        if (!body.isEmpty) return confirmMessage(p, body)
        waiting = Waiting.ForBody(p)
        return ask(say.whatToSay(p.name))
    }

    private fun confirmMessage(p: Person, body: Words): Turn {
        about = p
        // "Que venga" is a wish and needs its "que"; "que ya voy" reads better without.
        val verb = body.list.dropWhile { it.key in clitics }.firstOrNull()
        // "Llegue" is a wish but "llegué" is not, and only the accent tells them apart.
        val wish = verb != null && verb.key in wishVerbs && 'é' !in verb.raw
        val text = (if (wish && lang == Lang.ES) "que ${body.raw()}" else body.raw()).trimEnd('.', ',').replaceFirstChar { it.uppercase() }
        return confirm(say.sendThis(p.name, text), { done(say.sent(p.name), Action.SendMessage(p, text)) }, no = {
            waiting = Waiting.ForBody(p)
            ask(say.sayItAgain)
        }) { changeMessage(p, Words.of(text), it) }
    }

    private fun changeMessage(p: Person, body: Words, said: Words): Turn? {
        val rest = said.dropWhile { it in corrections || it == "si" || it == "pero" }
        val corrected = rest.list.size < said.list.size
        extra.find(rest.key)?.let { return confirmMessage(p, Words.of(body.raw() + ",") + rest.from(it.range.last + 1)) }
        if (rest.key in rewrite) { waiting = Waiting.ForBody(p); return ask(say.sayItAgain) }
        val c = Grammar.parse(rest.raw()).command
        if (c is Send) return if (c.who.isEmpty && !c.body.isEmpty) confirmMessage(p, c.body) else null
        if (corrected || rest.list.firstOrNull()?.key in setOf("a", "para", "to")) {
            val toward = rest.dropWhile { it == "para" || it == "es" }
            val who = people().find(toward)
            if (who is Who.Found && who.wordsUsed == toward.list.size) return withPerson(who) { confirmMessage(it, body) }
        }
        return null
    }

    private fun remind(what: Words, at: LocalDateTime?, daily: Boolean): Turn = when {
        what.isEmpty -> { waiting = Waiting.ForTask(at, daily); ask(say.whatToRemember) }
        at == null -> { waiting = Waiting.ForTime(what, daily); ask(say.whatTime) }
        else -> confirmReminder(what, at, daily)
    }

    private fun confirmReminder(what: Words, at: LocalDateTime, daily: Boolean): Turn {
        val wake = what.list.first().key == Grammar.WAKE
        val text = (if (wake) Words(what.list.take(1)) else what.dropWhile { it == "de" || it == "que" }).raw()
        return confirm(say.remindThis(text, at, now(), daily, wake), { done(say.willRemind, Action.Remind(text, at, daily)) }, no = {
            waiting = Waiting.ForTime(what, daily)
            ask(say.whatTime)
        }) { said ->
            // "No, a las seis".
            When.find(said, now()).at?.let { confirmReminder(what, it, daily) }
        }
    }

    /** Asked "¿a qué hora?", an answer may be just "cinco" or "5:30". */
    private fun timeLike(text: String): String {
        val first = Words.of(text).list.firstOrNull()?.key ?: return text
        return if (first in setOf("a", "en", "al", "at", "in", "manana", "tomorrow", "dentro")) text
        else if (first == "las" || first == "la") "a $text" else if (lang == Lang.ES) "a las $text" else "at $text"
    }

    /** [whole]: the name should be all that was said, so leftover words make it uncertain. */
    private fun resolve(who: Words, question: String, whole: Boolean = false, then: (Person) -> Turn): Turn {
        if (who.isEmpty) {
            waiting = Waiting.ForWho(null, then)
            return ask(question)
        }
        val found = people().find(who)
        if (whole && found is Who.Found && found.wordsUsed < who.list.size) {
            val rest = who.drop(found.wordsUsed)
            // "Llama a Ana, que no me ha llamado" is still Ana.
            if (sameAgain(found.person, rest) < rest.list.size && rest.list[0].key !in because) return handle(found.copy(sure = false), then)
        }
        return handle(found, then)
    }

    private fun handle(who: Who, then: (Person) -> Turn): Turn = when (who) {
        is Who.Found -> withPerson(who, then)
        is Who.Several -> chooseFrom(who.people, then)
        is Who.NotFound -> {
            waiting = Waiting.ForWho(null, then)
            ask(if (who.said.isBlank()) say.whoAgain else say.dontKnow(who.said))
        }
    }

    private fun withPerson(who: Who.Found, then: (Person) -> Turn): Turn =
        if (who.sure) then(who.person)
        else confirm(say.didYouMean(who.person.name), { then(who.person) }, no = {
            waiting = Waiting.ForWho(null, then)
            ask(say.whoAgain)
        }) { said ->
            val rest = said.dropWhile { it in corrections }
            (people().find(rest) as? Who.Found)?.takeIf { it.sure && it.wordsUsed == rest.list.size }?.let { then(it.person) }
        }

    /** "El segundo", "la primera", "el último". */
    private fun <T> nth(said: Words, some: List<T>): T? {
        val i = said.list.filter { it.key !in setOf("el", "la", "al", "a", "the", "one", "numero", "number") }.singleOrNull()?.key ?: return null
        if (i in setOf("ultimo", "ultima", "last")) return some.last()
        return some.getOrNull(ordinals.indexOfFirst { i in it })
    }

    /** Asked which José, people answer "Ramírez". */
    private fun bySurname(said: Words, some: List<Person>): Person? {
        val heard = said.list.map { sound(it.key) }
        return some.filter { p -> p.name.split(' ').drop(1).any { part -> heard.any { distance(it, sound(fold(part))) <= if (it.length > 5) 1 else 0 } } }.singleOrNull()
    }

    private fun chooseFrom(some: List<Person>, then: (Person) -> Turn): Turn {
        waiting = Waiting.ForWho(some, then)
        return ask(say.whichOne(some.map { it.name }))
    }

    private fun confirm(question: String, yes: () -> Turn, no: () -> Turn = { done(say.cancelled) }, change: (Words) -> Turn? = { null }): Turn {
        waiting = Waiting.ForYes(question, yes, no, change)
        misses = 0
        return ask(question)
    }

    /** After three misses it stops asking, rather than trapping anyone in a loop. */
    private fun missed(question: String?): Turn {
        misses++
        if (misses >= 3) return done(say.giveUp)
        // The second time, an example helps more than being asked the same again.
        if (misses == 2 && question == null) return ask("${say.didntCatch} ${say.tryThis(people().all.firstOrNull()?.name)}")
        return ask(if (question == null) say.didntCatch else "${say.didntCatch} $question")
    }

    private fun ask(text: String) = Turn(text, listen = true, lang = lang)

    private fun done(text: String?, action: Action? = null): Turn {
        reset()
        return Turn(text, action, lang = lang)
    }

    private val say get() = if (lang == Lang.ES) Spanish else English

    private companion object {
        val topic = Regex("^(?:(?:sabes|dime|digame|me puedes decir|me dices) )?(?:que (?:es|son|significa)|quien (?:es|fue|era)|(?:cuentame|platicame|hablame) (?:de|sobre)|" +
            "(?:do you know |tell me )?(?:(?:what|who) (?:is|was|are|were)|whats|whos)|tell me about) (?:(?:el|la|los|las|un|una|the|an|a) )?(?=.)")

        /** Orders people give in a single word. */
        /** A cry for help as the recogniser writes it when it is short, weak or slurred: "en yuda", "sokoro", "hell".
         *  Taking too much for one costs a tap on Cancel; missing one could cost far more. */
        val mumbledHelp = listOf(
            Regex("(?:en|an|a)?(?:n|y|ll|ri|h)?[aeiouy]{0,3}[uy]da+(?:da)?(?:me)?") to "ayuda",
            Regex("[st][eo](?:c|k|qu)o(?:rr?|d|l)o(?:rr?o)?") to "socorro",
            Regex("hel[lp]?(?:me)?") to "help",
        )

        val alone = listOf("cuelga", "contesta", "regresa", "ayuda", "cancela", "repite", "inicio", "mensajes", "medicinas", "ajustes", "contactos",
            "answer", "cancel", "repeat", "messages", "settings", "contacts")

        fun Words.dropWhile(test: (String) -> Boolean) = Words(list.dropWhile { test(it.key) })

        val wishes = setOf("necesito", "quiero", "extrano", "busco", "a", "con", "donde", "esta", "i", "need", "want")
        val corrections = setOf("no", "mejor", "espera", "espere", "perdon", "quise", "decir", "digo", "era", "es", "wait", "sorry", "i", "meant")
        val rewrite = setOf("cambialo", "cambielo", "cambia", "cambiar", "corrigelo", "corrijalo", "cambiale", "cambiarlo", "otra vez", "borralo", "borrelo", "de nuevo", "change it")
        val extra = Regex("^(?:y )?(?:(?:agrega|agregale|agregue|agreguele|anade|anadele|add)(?: tambien)?|(?:ponle |pongale |dile |digale )?tambien|and also|also)(?: que| that)? ")
        val because = setOf("que", "porque", "para", "pues", "y", "because", "so", "and")
        val ordinals = listOf(setOf("primero", "primera", "primer", "uno", "first", "1"), setOf("segundo", "segunda", "dos", "second", "2"),
            setOf("tercero", "tercera", "tres", "third", "3"))
        val familyHint = Regex("\\b(?:donde (?:esta|anda)|como (?:esta|sigue|le va)|where is|wheres|how is|hows)\\b|^(?:busca|buscame|busqueme|find) (?:a )?")
        val callHint = Regex("\\b(?:llam|marc|habl|comunic|telefon|call|phone|veng|venir|viene|visit|se cayo|enferm|hospital)")
        val messageHint = Regex("\\b(?:mensaj|escrib|dile|digale|avis|mand|text|messag|recado)")
        val clitics = setOf("no", "me", "te", "le", "les", "nos", "lo", "la", "los", "las", "se", "ya")
        val wishVerbs = setOf("llame", "venga", "vengan", "traiga", "traigan", "compre", "pase", "pasen", "vaya", "haga", "diga", "mande",
            "espere", "hable", "conteste", "cuide", "recoja", "ayude", "lleve", "ponga", "salga", "coma", "tome", "llegue", "deje",
            "avise", "marque", "escriba", "visite", "abra", "cierre", "apure", "descanse", "maneje", "preocupe", "olvide")
    }
}
