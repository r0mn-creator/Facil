package facil.voice

import facil.voice.Command.*

/** Something for the phone to do once she has been understood. */
sealed interface Action {
    data class PlaceCall(val person: Person, val video: Boolean) : Action
    data class SendMessage(val person: Person, val text: String) : Action
    data class ReadMessages(val from: Person?) : Action
    data object AnswerCall : Action
    data object EndCall : Action
    data object StartHelp : Action
    /** Commands with no conversation, such as the time or the volume. */
    data class Simple(val command: Command) : Action
}

/** [say] is spoken aloud; when [listen] is true the microphone opens again for her answer. */
data class Turn(val say: String?, val action: Action? = null, val listen: Boolean = false, val lang: Lang)

/** What the phone is doing, because "sí" means "answer" while it rings. */
enum class Phone { IDLE, RINGING, IN_CALL }

/**
 * Holds the conversation: asks for whatever is missing, and never sends a message or
 * dials an uncertain name without reading it back first.
 */
class Dialog(private val people: () -> People, var lang: Lang = Lang.ES) {

    private sealed interface Waiting {
        /** Needs a person; [then] carries on once there is one. */
        data class ForWho(val choices: List<Person>?, val then: (Person) -> Turn) : Waiting
        data class ForBody(val person: Person) : Waiting
        data class ForYes(val question: String, val yes: () -> Turn, val no: () -> Turn) : Waiting
    }

    private var waiting: Waiting? = null
    private var misses = 0
    private var lastSaid: String? = null

    /** Who wrote last, so "contéstale que sí" knows where to go. */
    var lastSender: Person? = null

    fun reset() { waiting = null; misses = 0 }

    fun hear(text: String, phone: Phone = Phone.IDLE): Turn {
        val heard = Grammar.parse(text)
        val before = waiting
        // A dictated message can hold words from either language, so it never switches hers.
        if (before !is Waiting.ForBody) heard.lang?.let { lang = it }
        val turn = when {
            phone == Phone.RINGING -> whileRinging(heard.command)
            phone == Phone.IN_CALL && heard.command in setOf(HangUp, Cancel) -> done(null, Action.EndCall)
            before != null -> answerTo(before, text, heard.command)
            else -> run(heard.command)
        }
        if (turn.say != null) lastSaid = turn.say
        return turn
    }

    private fun whileRinging(c: Command): Turn = when (c) {
        Answer, Yes -> done(null, Action.AnswerCall)
        HangUp, No, Cancel -> done(null, Action.EndCall)
        Help -> run(c)
        else -> ask(say.answerIt)
    }

    private fun answerTo(w: Waiting, text: String, c: Command): Turn {
        if (c == Help) return run(c)
        if (c == Cancel) return done(say.cancelled)
        if (c == Repeat && lastSaid != null) return ask(lastSaid!!)
        return when (w) {
            is Waiting.ForBody -> confirmMessage(w.person, Words.of(text))
            is Waiting.ForYes -> when (c) {
                Yes -> { waiting = null; w.yes() }
                No -> { waiting = null; w.no() }
                Unknown -> missed(w.question)
                else -> run(c)
            }
            is Waiting.ForWho -> {
                val pool = w.choices?.let(::People) ?: people()
                when (val who = pool.find(Grammar.trim(Words.of(text)))) {
                    is Who.Found -> { waiting = null; withPerson(who, w.then) }
                    is Who.Several -> chooseFrom(who.people, w.then)
                    is Who.NotFound -> if (c == Unknown) missed(say.whoAgain) else run(c)
                }
            }
        }
    }

    private fun run(c: Command): Turn {
        waiting = null
        misses = if (c == Unknown) misses else 0
        return when (c) {
            is Call -> resolve(c.who, say.whoToCall, whole = true) { p ->
                done(say.calling(p.name, c.video), Action.PlaceCall(p, c.video))
            }
            is Send -> send(c)
            is Reply -> {
                val p = lastSender
                when {
                    p == null -> resolve(Words(emptyList()), say.whoToWrite) { withBody(it, c.body) }
                    else -> withBody(p, c.body)
                }
            }
            is ReadMessages ->
                if (c.from.isEmpty) done(null, Action.ReadMessages(null))
                else resolve(c.from, say.whoseMessages) { done(null, Action.ReadMessages(it)) }
            Help -> done(null, Action.StartHelp)
            // Nothing is ringing, so "contesta" means the last message.
            Answer -> lastSender?.let { withBody(it, Words(emptyList())) } ?: done(say.nobodyCalling)
            HangUp, Cancel, No -> done(say.cancelled)
            Yes -> missed(null)
            Repeat -> done(lastSaid ?: say.nothingToRepeat)
            WhatCanISay -> done(say.examples)
            Unknown -> missed(null)
            else -> done(null, Action.Simple(c))
        }
    }

    private fun send(c: Send): Turn {
        if (c.who.isEmpty) return resolve(c.who, say.whoToWrite) { withBody(it, c.body) }
        val who = people().find(c.who)
        // "Escríbele a Ana ya voy": with no "que", the rest of the sentence is the message.
        val used = (who as? Who.Found)?.wordsUsed ?: (who as? Who.Several)?.wordsUsed ?: 0
        val rest = c.who.drop(used)
        val body = if (used == 0 || rest.isEmpty) c.body else joinBody(rest, c.body)
        return handle(who) { withBody(it, body) }
    }

    /** Puts back the "que" that split "Ana ya voy | que me esperes". */
    private fun joinBody(rest: Words, body: Words) =
        if (body.isEmpty) rest else Words(rest.list + Word(if (lang == Lang.ES) "que" else "that", "que") + body.list)

    private fun withBody(p: Person, body: Words): Turn {
        if (!body.isEmpty) return confirmMessage(p, body)
        waiting = Waiting.ForBody(p)
        return ask(say.whatToSay(p.name))
    }

    private fun confirmMessage(p: Person, body: Words): Turn {
        val text = body.raw().replaceFirstChar { it.uppercase() }
        return confirm(say.sendThis(p.name, text), { done(say.sent(p.name), Action.SendMessage(p, text)) }) {
            waiting = Waiting.ForBody(p)
            ask(say.sayItAgain)
        }
    }

    /** [whole]: the name should be all that was said, so leftover words make it uncertain. */
    private fun resolve(who: Words, question: String, whole: Boolean = false, then: (Person) -> Turn): Turn {
        if (who.isEmpty) {
            waiting = Waiting.ForWho(null, then)
            return ask(question)
        }
        val found = people().find(who)
        return handle(if (whole && found is Who.Found && found.wordsUsed < who.list.size) found.copy(sure = false) else found, then)
    }

    private fun handle(who: Who, then: (Person) -> Turn): Turn = when (who) {
        is Who.Found -> withPerson(who, then)
        is Who.Several -> chooseFrom(who.people, then)
        is Who.NotFound -> {
            waiting = Waiting.ForWho(null, then)
            ask(say.dontKnow(who.said))
        }
    }

    private fun withPerson(who: Who.Found, then: (Person) -> Turn): Turn =
        if (who.sure) then(who.person)
        else confirm(say.didYouMean(who.person.name), { then(who.person) }) {
            waiting = Waiting.ForWho(null, then)
            ask(say.whoAgain)
        }

    private fun chooseFrom(some: List<Person>, then: (Person) -> Turn): Turn {
        waiting = Waiting.ForWho(some, then)
        return ask(say.whichOne(some.map { it.name }))
    }

    private fun confirm(question: String, yes: () -> Turn, no: () -> Turn): Turn {
        waiting = Waiting.ForYes(question, yes, no)
        return ask(question)
    }

    /** After three misses it stops asking, rather than trapping her in a loop. */
    private fun missed(question: String?): Turn {
        misses++
        if (misses >= 3) return done(say.giveUp)
        return ask(if (question == null) say.didntCatch else "${say.didntCatch} $question")
    }

    private fun ask(text: String) = Turn(text, listen = true, lang = lang)

    private fun done(text: String?, action: Action? = null): Turn {
        reset()
        return Turn(text, action, lang = lang)
    }

    private val say get() = if (lang == Lang.ES) Spanish else English
}
