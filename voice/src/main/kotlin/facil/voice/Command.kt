package facil.voice

enum class Lang { ES, EN }

/** What she asked for. Names are still raw words here; [Dialog] works out who they are. */
sealed interface Command {
    data class Call(val who: Words, val video: Boolean) : Command
    data class Send(val who: Words, val body: Words) : Command
    /** Answers whoever wrote last. */
    data class Reply(val body: Words) : Command
    data class ReadMessages(val from: Words) : Command
    data object Answer : Command
    data object HangUp : Command
    data object Help : Command
    data object TookMedicine : Command
    data object AskMedicine : Command
    data object Time : Command
    data object Date : Command
    data object Battery : Command
    data object Louder : Command
    data object Quieter : Command
    data object Repeat : Command
    data object Home : Command
    data object WhatCanISay : Command
    data object Yes : Command
    data object No : Command
    data object Cancel : Command
    data object Unknown : Command
}

data class Heard(val command: Command, val lang: Lang?)
