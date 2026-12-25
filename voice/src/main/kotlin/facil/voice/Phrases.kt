package facil.voice

import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Everything said in a conversation. Spanish uses "usted". */
interface Phrases {
    val whoToCall: String
    val whoToWrite: String
    val whoseMessages: String
    val whoAgain: String
    val whichApp: String
    val answerIt: String
    val nobodyCalling: String
    val noMissedCalls: String
    val dialling: String
    val cancelled: String
    val didntCatch: String
    val giveUp: String
    val sayItAgain: String
    val examples: String
    val whatToRemember: String
    val whatTime: String
    val willRemind: String
    val imWell: String
    val welcome: String
    val iAm: String
    val howKind: String
    val goodNight: String
    val sorryUnwell: String
    val keepCompany: String
    val lookingUp: String
    val shallISearch: String
    val noAnswer: String
    fun reads(title: String, text: String): String
    val jokes: List<String>
    fun playing(what: String): String
    fun putOn(what: String): String
    fun adding(name: String): String
    fun itIs(name: String?): String
    fun tryThis(name: String?): String
    val glad: String
    val oneByOne: String
    fun year(at: LocalDateTime): String
    fun hello(hour: Int): String
    fun calling(name: String, video: Boolean): String
    fun callThem(name: String): String
    fun writeTo(name: String): String
    fun dialThis(number: String): String
    fun whatToSay(name: String): String
    fun sendThis(name: String, text: String): String
    fun sent(name: String): String
    fun didYouMean(name: String): String
    fun whichOne(names: List<String>): String
    fun dontKnow(said: String): String
    fun opening(name: String): String
    fun openIt(name: String): String
    fun noSuchApp(said: String): String
    fun time(at: LocalDateTime): String
    fun today(day: LocalDateTime): String
    fun tomorrow(day: LocalDateTime): String
    fun remindThis(what: String, at: LocalDateTime, now: LocalDateTime, daily: Boolean, wake: Boolean): String

    /** Ends a sentence once, whatever the message already ended with. */
    fun ended(text: String) = if (text.last() in ".?!") text else "$text."
    /** Digits with gaps, so a voice reads them one at a time. */
    fun spelled(number: String) = number.toList().joinToString(" ")
}

object Spanish : Phrases {
    override val whoToCall = "¿A quién quiere llamar?"
    override val whoToWrite = "¿A quién le quiere escribir?"
    override val whoseMessages = "¿De quién?"
    override val whoAgain = "¿Me repite el nombre?"
    override val whichApp = "¿Qué quiere abrir?"
    override val answerIt = "¿Quiere contestar? Diga sí o no."
    override val nobodyCalling = "Nadie está llamando."
    override val noMissedCalls = "No tiene llamadas perdidas."
    override val dialling = "Marcando."
    override val cancelled = "Está bien, cancelado."
    override val didntCatch = "No le entendí."
    override val giveUp = "No le pude entender. Toque Hablar para intentar otra vez."
    override val sayItAgain = "Está bien. Dígame el mensaje otra vez."
    override val examples = "Puede decir: llama a, y un nombre. Lee mis mensajes. Dile a, un nombre, y el mensaje. Recuérdame, y a qué hora. Abre, y una aplicación. Ponme, y una canción. O diga: ayuda. ¿Qué necesita?"
    override val whatToRemember = "¿Qué quiere que le recuerde?"
    override val whatTime = "¿A qué hora?"
    override val willRemind = "Listo. Yo le aviso."
    override val imWell = "Muy bien, gracias. ¿En qué le ayudo?"
    override val welcome = "De nada. Aquí estoy."
    override val iAm = "Soy su ayudante. Puedo llamar, mandar mensajes, poner música y recordarle sus medicinas. ¿Qué necesita?"
    override val howKind = "Qué bonito. Aquí estoy para usted."
    override val goodNight = "Que descanse. Aquí estoy si me necesita."
    override val sorryUnwell = "Lo siento mucho. ¿Quiere que llame a su familia?"
    override val keepCompany = "Aquí estoy con usted. ¿Quiere llamar a alguien?"
    override val lookingUp = "Déjeme buscarlo."
    override val shallISearch = "Eso no lo sé. ¿Se lo busco en internet?"
    override val noAnswer = "No encontré la respuesta."
    override fun reads(title: String, text: String) = "Encontré esto en Wikipedia, sobre $title. $text"
    override val jokes = listOf("¿Qué le dijo un pez a otro pez? Nada.", "¿Por qué está triste el libro de matemáticas? Porque tiene muchos problemas.",
        "¿Qué hace una abeja en el gimnasio? ¡Zumba!")
    override fun playing(what: String) = "Buscando $what."
    override fun putOn(what: String) = "¿Le pongo $what?"
    override fun adding(name: String) = "Vamos a guardar a $name."
    override fun itIs(name: String?) = if (name == null) "No conozco ese número." else "Es $name."
    override fun tryThis(name: String?) = "Puede decir: " + (if (name == null) "" else "llama a $name, o ") + "lee mis mensajes."
    override val glad = "Qué bueno. Aquí estoy."
    override val oneByOne = "Vamos uno por uno."
    override fun year(at: LocalDateTime) = "Estamos en el año ${at.year}."
    override fun hello(hour: Int) = greeting(hour) + ". ¿Qué necesita?"
    override fun calling(name: String, video: Boolean) = if (video) "Haciendo videollamada con $name." else "Llamando a $name."
    override fun callThem(name: String) = "¿Quiere llamar a $name?"
    override fun writeTo(name: String) = "¿Quiere escribirle a $name?"
    override fun dialThis(number: String) = "¿Marco el ${spelled(number)}?"
    override fun whatToSay(name: String) = "¿Qué le quiere decir a $name?"
    override fun sendThis(name: String, text: String) = "Mensaje para $name: ${ended(text)} ¿Lo mando?"
    override fun sent(name: String) = "Mandando el mensaje a $name."
    override fun didYouMean(name: String) = "¿Quiso decir $name?"
    override fun whichOne(names: List<String>) = "¿Cuál: ${names.dropLast(1).joinToString(", ")} o ${names.last()}?"
    override fun dontKnow(said: String) = "No encuentro a ${if (said.lowercase().startsWith("mi ")) "su " + said.drop(3) else said}. ¿Me repite el nombre?"
    override fun opening(name: String) = "Abriendo $name."
    override fun openIt(name: String) = "¿Abro $name?"
    override fun noSuchApp(said: String) = "No tengo $said. ¿Quiere ver sus aplicaciones?"
    override fun time(at: LocalDateTime) = (if (at.hour % 12 == 1) "Es " else "Son ") + clock(at) + "."
    override fun today(day: LocalDateTime) = "Hoy es ${date(day)}."
    override fun tomorrow(day: LocalDateTime) = "Mañana es ${date(day)}."
    override fun remindThis(what: String, at: LocalDateTime, now: LocalDateTime, daily: Boolean, wake: Boolean): String {
        val day = if (daily) "todos los días " else if (at.toLocalDate() > now.toLocalDate()) "mañana " else ""
        return if (wake) "Le despierto ${day}a ${clock(at)}. ¿Está bien?" else "Le recuerdo: $what, ${day}a ${clock(at)}. ¿Está bien?"
    }

    fun greeting(hour: Int) = when (hour) { in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches" }

    private val days = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private fun date(d: LocalDateTime) =
        "${days[d.dayOfWeek.value - 1]}, ${if (d.dayOfMonth == 1) "primero" else d.dayOfMonth.toString()} de ${months[d.monthValue - 1]}"

    fun clock(t: LocalDateTime): String {
        val h = (t.hour + 11) % 12 + 1
        val minutes = when (t.minute) { 0 -> ""; 15 -> " y cuarto"; 30 -> " y media"; else -> " y ${t.minute}" }
        val part = when (t.hour) { in 0..4 -> "de la madrugada"; in 5..11 -> "de la mañana"; in 12..18 -> "de la tarde"; else -> "de la noche" }
        return (if (h == 1) "la una" else "las $h") + "$minutes $part"
    }
}

object English : Phrases {
    override val whoToCall = "Who do you want to call?"
    override val whoToWrite = "Who do you want to write to?"
    override val whoseMessages = "From whom?"
    override val whoAgain = "Please say the name again."
    override val whichApp = "What do you want to open?"
    override val answerIt = "Do you want to answer? Say yes or no."
    override val nobodyCalling = "Nobody is calling."
    override val noMissedCalls = "You have no missed calls."
    override val dialling = "Dialling."
    override val cancelled = "Okay, cancelled."
    override val didntCatch = "I didn't understand."
    override val giveUp = "I couldn't understand. Touch Talk to try again."
    override val sayItAgain = "Okay. Tell me the message again."
    override val examples = "You can say: call, and a name. Read my messages. Tell, a name, and the message. Remind me, and the time. Open, and an app. Play, and a song. Or say: help. What do you need?"
    override val whatToRemember = "What should I remind you about?"
    override val whatTime = "At what time?"
    override val willRemind = "Done. I'll let you know."
    override val imWell = "Very well, thank you. How can I help?"
    override val welcome = "You're welcome. I'm here."
    override val iAm = "I'm your helper. I can call, send messages, play music and remind you of your medicine. What do you need?"
    override val howKind = "How kind. I'm here for you."
    override val goodNight = "Sleep well. I'm here if you need me."
    override val sorryUnwell = "I'm so sorry. Do you want me to call your family?"
    override val keepCompany = "I'm here with you. Do you want to call someone?"
    override val lookingUp = "Let me look it up."
    override val shallISearch = "I don't know that. Should I look it up on the internet?"
    override val noAnswer = "I couldn't find the answer."
    override fun reads(title: String, text: String) = "I found this on Wikipedia, about $title. $text"
    override val jokes = listOf("What do you call a fish with no eyes? A fsh.", "Why is the maths book sad? It has too many problems.",
        "What do you call a sleeping bull? A bulldozer.")
    override fun playing(what: String) = "Looking for $what."
    override fun putOn(what: String) = "Should I play $what?"
    override fun adding(name: String) = "Let's save $name."
    override fun itIs(name: String?) = if (name == null) "I don't know that number." else "It's $name."
    override fun tryThis(name: String?) = "You can say: " + (if (name == null) "" else "call $name, or ") + "read my messages."
    override val glad = "Good. I'm here."
    override val oneByOne = "One at a time."
    override fun year(at: LocalDateTime) = "It's ${at.year}."
    override fun hello(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" } + ". What do you need?"
    override fun calling(name: String, video: Boolean) = if (video) "Video calling $name." else "Calling $name."
    override fun callThem(name: String) = "Do you want to call $name?"
    override fun writeTo(name: String) = "Do you want to write to $name?"
    override fun dialThis(number: String) = "Should I dial ${spelled(number)}?"
    override fun whatToSay(name: String) = "What do you want to tell $name?"
    override fun sendThis(name: String, text: String) = "Message to $name: ${ended(text)} Should I send it?"
    override fun sent(name: String) = "Sending the message to $name."
    override fun didYouMean(name: String) = "Did you mean $name?"
    override fun whichOne(names: List<String>) = "Which one: ${names.dropLast(1).joinToString(", ")} or ${names.last()}?"
    override fun dontKnow(said: String) = "I can't find $said. Please say the name again."
    override fun opening(name: String) = "Opening $name."
    override fun openIt(name: String) = "Should I open $name?"
    override fun noSuchApp(said: String) = "I don't have $said. Do you want to see your apps?"
    override fun time(at: LocalDateTime) = "It's ${clock(at)}."
    override fun today(day: LocalDateTime) = "Today is ${date(day)}."
    override fun tomorrow(day: LocalDateTime) = "Tomorrow is ${date(day)}."
    override fun remindThis(what: String, at: LocalDateTime, now: LocalDateTime, daily: Boolean, wake: Boolean): String {
        val day = if (daily) "every day " else if (ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate()) > 0) "tomorrow " else ""
        return if (wake) "I'll wake you ${day}at ${clock(at)}. Okay?" else "I'll remind you: $what, ${day}at ${clock(at)}. Okay?"
    }

    private fun name(s: String) = s.lowercase().replaceFirstChar { it.uppercase() }
    private fun date(d: LocalDateTime) = "${name(d.dayOfWeek.name)}, ${name(d.month.name)} ${d.dayOfMonth}"
    private fun clock(t: LocalDateTime): String {
        val h = (t.hour + 11) % 12 + 1
        val minutes = if (t.minute == 0) "" else ":%02d".format(t.minute)
        return "$h$minutes " + if (t.hour < 12) "AM" else "PM"
    }
}
