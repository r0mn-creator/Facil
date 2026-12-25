package facil.voice

enum class Lang { ES, EN }

/** What was asked for. Names are still raw words here; [Dialog] works out who they are. */
sealed interface Command {
    data class Call(val who: Words, val video: Boolean) : Command
    /** "Llámala": whoever was last talked about. */
    data object CallThem : Command
    data class Dial(val number: String) : Command
    /** [question] is set for "pregúntale", so the text can be written as a question. */
    data class Send(val who: Words, val body: Words, val question: Boolean = false) : Command
    /** Answers whoever wrote last. */
    data class Reply(val body: Words) : Command
    data class ReadMessages(val from: Words) : Command
    data class Remind(val said: Words) : Command
    /** [loose] when the verb could mean other things ("pon", "ver"), so it only counts if there is such an app. */
    data class Open(val app: Words, val loose: Boolean = false) : Command
    data object ShowApps : Command
    /** Music, a film, the news: anything to look for and play. */
    data class Play(val what: Words) : Command
    /** "Ponme a…" is a singer, unless it is someone she knows. */
    data class PutOn(val who: Words) : Command
    /** A question about the world, for the phone to look up. */
    data class Ask(val question: Words) : Command
    data class AskNumber(val who: Words) : Command
    data class AddPerson(val name: Words) : Command
    data object TakePhoto : Command
    data object StopPlaying : Command
    data object BiggerText : Command
    /** Her own telephone number. */
    data object MyNumber : Command
    data object ShowReminders : Command
    data object Year : Command
    /** "No llames a Carlos": the opposite of a request, so nothing may come of it. */
    data object Dont : Command
    data object ImFine : Command
    /** While it rings: "¿quién es?" */
    data object WhoIsIt : Command
    /** Feeling ill, but not in a way that should start a call by itself. */
    data object Unwell : Command
    data object Lonely : Command
    data object Joke : Command
    data object WhoAreYou : Command
    data object Love : Command
    data object GoodNight : Command
    data object Answer : Command
    data object HangUp : Command
    data object WhoCalled : Command
    data object CallBack : Command
    data object Redial : Command
    data object Help : Command
    /** Asked for the emergency services by name. */
    data object Emergency : Command
    data object TookMedicine : Command
    data object AskMedicine : Command
    data object Time : Command
    data object Date : Command
    data object Tomorrow : Command
    data object Weather : Command
    data object WhereAmI : Command
    data object LightOn : Command
    data object LightOff : Command
    data object Battery : Command
    data object Louder : Command
    data object Quieter : Command
    data object Slower : Command
    data object Faster : Command
    data object Repeat : Command
    data object Home : Command
    data object Back : Command
    data object WhatCanISay : Command
    data object Hello : Command
    data object HowAreYou : Command
    data object Thanks : Command
    data object Yes : Command
    data object No : Command
    data object Cancel : Command
    data object Unknown : Command
}

data class Heard(val command: Command, val lang: Lang?)
