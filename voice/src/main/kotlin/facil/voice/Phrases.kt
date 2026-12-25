package facil.voice

/** Everything the launcher says in a conversation. Spanish uses "usted". */
interface Phrases {
    val whoToCall: String
    val whoToWrite: String
    val whoseMessages: String
    val whoAgain: String
    val answerIt: String
    val nobodyCalling: String
    val cancelled: String
    val didntCatch: String
    val giveUp: String
    val sayItAgain: String
    val nothingToRepeat: String
    val examples: String
    fun calling(name: String, video: Boolean): String
    fun whatToSay(name: String): String
    fun sendThis(name: String, text: String): String
    fun sent(name: String): String
    fun didYouMean(name: String): String
    fun whichOne(names: List<String>): String
    fun dontKnow(said: String): String
}

object Spanish : Phrases {
    override val whoToCall = "¿A quién quiere llamar?"
    override val whoToWrite = "¿A quién le quiere escribir?"
    override val whoseMessages = "¿De quién?"
    override val whoAgain = "¿Me repite el nombre?"
    override val answerIt = "¿Quiere contestar? Diga sí o no."
    override val nobodyCalling = "Nadie está llamando."
    override val cancelled = "Está bien, cancelado."
    override val didntCatch = "No le entendí."
    override val giveUp = "No le pude entender. Toque Hablar para intentar otra vez."
    override val sayItAgain = "Está bien. Dígame el mensaje otra vez."
    override val nothingToRepeat = "Todavía no he dicho nada."
    override val examples = "Puede decir: llama a, y un nombre. Lee mis mensajes. Dile a, un nombre, y el mensaje. O diga: ayuda."
    override fun calling(name: String, video: Boolean) = if (video) "Haciendo videollamada con $name." else "Llamando a $name."
    override fun whatToSay(name: String) = "¿Qué le quiere decir a $name?"
    override fun sendThis(name: String, text: String) = "Mensaje para $name: $text. ¿Lo mando?"
    override fun sent(name: String) = "Mandando el mensaje a $name."
    override fun didYouMean(name: String) = "¿Quiso decir $name?"
    override fun whichOne(names: List<String>) = "¿Cuál: ${names.dropLast(1).joinToString(", ")} o ${names.last()}?"
    override fun dontKnow(said: String) = "No encuentro a $said. ¿Me repite el nombre?"
}

object English : Phrases {
    override val whoToCall = "Who do you want to call?"
    override val whoToWrite = "Who do you want to write to?"
    override val whoseMessages = "From whom?"
    override val whoAgain = "Please say the name again."
    override val answerIt = "Do you want to answer? Say yes or no."
    override val nobodyCalling = "Nobody is calling."
    override val cancelled = "Okay, cancelled."
    override val didntCatch = "I didn't understand."
    override val giveUp = "I couldn't understand. Touch Talk to try again."
    override val sayItAgain = "Okay. Tell me the message again."
    override val nothingToRepeat = "I haven't said anything yet."
    override val examples = "You can say: call, and a name. Read my messages. Tell, a name, and the message. Or say: help."
    override fun calling(name: String, video: Boolean) = if (video) "Video calling $name." else "Calling $name."
    override fun whatToSay(name: String) = "What do you want to tell $name?"
    override fun sendThis(name: String, text: String) = "Message to $name: $text. Should I send it?"
    override fun sent(name: String) = "Sending the message to $name."
    override fun didYouMean(name: String) = "Did you mean $name?"
    override fun whichOne(names: List<String>) = "Which one: ${names.dropLast(1).joinToString(", ")} or ${names.last()}?"
    override fun dontKnow(said: String) = "I can't find $said. Please say the name again."
}
