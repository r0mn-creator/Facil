package facil.app

import facil.voice.Lang

/** Everything written on the screens or said by them, in both languages. */
class Strings(val lang: Lang) {
    fun <T> pick(es: T, en: T) = if (lang == Lang.EN) en else es

    val call get() = pick("Llamar", "Call")
    val msgs get() = pick("Mensajes", "Messages")
    val meds get() = pick("Medicinas", "Medicine")
    val help get() = pick("Ayuda", "Help")
    val talk get() = pick("Hablar", "Talk")
    val back get() = pick("Atrás", "Back")
    val delSure get() = pick("Sí, borrar", "Yes, delete")
    val askDelete get() = pick("¿Lo borro? Toque otra vez para borrar.", "Delete it? Touch again to delete.")
    val phoneSet get() = pick("Ajustes del teléfono", "Phone settings")
    val home get() = pick("Inicio", "Home")
    val more get() = pick("Más", "More")
    val before get() = pick("Antes", "Before")
    val apps get() = pick("Apps", "Apps")
    val appsT get() = pick("Aplicaciones", "Apps")
    fun newm(n: Int) = pick(if (n == 1) "1 nuevo" else "$n nuevos", "$n new")
    val none get() = pick("Sin mensajes nuevos", "No new messages")
    fun missed(n: String) = pick("$n le llamó", "$n called you")
    val who get() = pick("¿A quién?", "Who?")
    val add get() = pick("Agregar", "Add")
    val dial get() = pick("Marcar", "Keypad")
    val video get() = pick("Video", "Video")
    val write get() = pick("Mensaje", "Message")
    val edit get() = pick("Cambiar", "Change")
    val calling get() = pick("Llamando a", "Calling")
    val incall get() = pick("En llamada", "On a call")
    val hang get() = pick("Colgar", "Hang up")
    val spk get() = pick("Altavoz", "Speaker")
    val spkOn get() = pick("Altavoz sí", "Speaker on")
    val isCalling get() = pick("está llamando", "is calling")
    val ans get() = pick("Contestar", "Answer")
    val no get() = pick("Ahora no", "Not now")
    val orSay get() = pick("O diga: “contesta”", "Or say: “answer”")
    val reply get() = pick("Contestar", "Reply")
    val rep get() = pick("Repetir", "Repeat")
    val older get() = pick("Anterior", "Older")
    val newer get() = pick("Siguiente", "Newer")
    fun from(n: String) = pick("De $n", "From $n")
    val you get() = pick("Usted escribió", "You wrote")
    val newFrom get() = pick("Mensaje nuevo de", "New message from")
    val read get() = pick("Leer", "Read it")
    val later get() = pick("Después", "Later")
    val sentTo get() = pick("Enviado a", "Sent to")
    val yes get() = pick("Sí", "Yes")
    val nope get() = pick("No", "No")
    val took get() = pick("Ya la tomé", "I took it")
    val medLater get() = pick("Más tarde", "Later")
    val time4 get() = pick("Es hora de su medicina", "Time for your medicine")
    val taken get() = pick("Tomada", "Taken")
    val next get() = pick("Falta", "Not yet")
    val at get() = pick("a las", "at")
    val mAdd get() = pick("Agregar", "Add")
    val allDone get() = pick("Todo listo por hoy", "All done for today")
    val hc get() = pick("Llamando a", "Calling")
    val where get() = pick("Su familia verá dónde está", "Your family will see where you are")
    val cancel get() = pick("Cancelar", "Cancel")
    val name get() = pick("Nombre", "Name")
    val num get() = pick("Teléfono", "Phone number")
    val aka get() = pick("¿Cómo le dice? (mi hija, Mari)", "What do you call them? (my son)")
    val save get() = pick("Guardar", "Save")
    val del get() = pick("Borrar", "Delete")
    val photo get() = pick("Poner foto", "Add a photo")
    val mname get() = pick("¿Qué medicina es?", "Which medicine?")
    val mtime get() = pick("¿A qué hora?", "What time?")
    val light get() = pick("Luz", "Light")
    val lightOff get() = pick("Apagar la luz", "Turn off the light")
    val photos get() = pick("Fotos", "Photos")
    val weather get() = pick("Clima", "Weather")
    val set get() = pick("Ajustes", "Settings")
    val hearing get() = pick("Escuchando", "Listening")
    val type get() = pick("Escriba, o use el micrófono del teclado", "Type, or use the keyboard’s microphone")
    val others get() = pick("Otras frases", "More phrases")
    val go get() = pick("Listo", "OK")
    /** One step of the setup: what it is, what it is for, and what will be missing without it. */
    class Said(val title: String, val why: String, val lost: String = "")
    fun step(t: Stage) = when (t) {
        Stage.VOICE -> pick(
            Said("Conecte el Wi-Fi", "Fácil necesita traer sus voces, unos 250 MB. Es una sola vez."),
            Said("Connect to Wi-Fi", "Fácil needs to bring its voices, about 250 MB. Only this once."))
        Stage.PHONE -> pick(
            Said("Llamadas", "Para llamar y contestar con botones grandes. Elija Fácil en la ventana que sale.", "Sin esto, las llamadas llegan a la app de antes, con botones pequeños."),
            Said("Phone calls", "To call and answer with big buttons. Choose Fácil in the window that opens.", "Without this, calls arrive in the old app, with small buttons."))
        Stage.MESSAGES -> pick(
            Said("Mensajes", "Para leerle los mensajes y mandar los suyos. Toque Permitir.", "Sin esto, Fácil no puede leer ni mandar mensajes, y Ayuda no puede avisar dónde está."),
            Said("Messages", "To read messages aloud and send yours. Touch Allow.", "Without this, Fácil can’t read or send messages, and Help can’t say where you are."))
        Stage.CALLS -> pick(
            Said("Hacer llamadas", "Para marcar con solo decir un nombre y decirle quién llamó. Toque Permitir.", "Sin esto, Fácil no puede llamar a nadie, tampoco en Ayuda."),
            Said("Making calls", "To dial when you say a name, and to tell you who called. Touch Allow.", "Without this, Fácil can’t call anyone, not even for Help."))
        Stage.MIC -> pick(
            Said("Micrófono", "Para escucharle. Lo que diga se queda en este teléfono. Toque Permitir.", "Sin esto, no se puede hablar con Fácil. Solo tocar los botones."),
            Said("Microphone", "To hear you. What you say stays on this phone. Touch Allow.", "Without this you can’t talk to Fácil, only touch the buttons."))
        Stage.CONTACTS -> pick(
            Said("Contactos", "Para llamar a su gente por su nombre. Toque Permitir.", "Sin esto, Fácil no conoce a nadie, y Ayuda no tiene a quién llamar."),
            Said("Contacts", "To call your people by name. Touch Allow.", "Without this Fácil knows nobody, and Help has no one to call."))
        Stage.PLACE -> pick(
            Said("Dónde está", "Para que su familia la encuentre si toca Ayuda, y para el clima. Toque Mientras se usa la app.", "Sin esto, Ayuda llama, pero no puede decir dónde está."),
            Said("Where you are", "So your family can find you when you touch Help, and for the weather. Touch While using the app.", "Without this Help still calls, but can’t say where you are."))
        Stage.NOTICES -> pick(
            Said("Avisos", "Para avisarle de sus medicinas y de los mensajes nuevos. Toque Permitir.", "Sin esto, Fácil no puede recordarle las medicinas."),
            Said("Reminders", "To remind you of your medicine and tell you about new messages. Touch Allow.", "Without this Fácil can’t remind you of your medicine."))
        Stage.FAMILY -> pick(
            Said("¿Quién es su familia?", "Ayuda les llama a ellos. Salen primero, con su foto."),
            Said("Who is your family?", "Help calls them. They come first, with their photo."))
        Stage.FIRST -> pick(
            Said("¿A quién llama Ayuda primero?", "Toque a esa persona."),
            Said("Who should Help call first?", "Touch that person."))
        Stage.HOME -> pick(
            Said("Pantalla de inicio", "Para que Fácil esté siempre al frente. Sus otras apps siguen ahí. Elija Fácil en la ventana que sale.", "Sin esto, hay que buscar Fácil cada vez entre las otras apps."),
            Said("Home screen", "So that Fácil is always in front. Your other apps stay. Choose Fácil in the window that opens.", "Without this, you have to look for Fácil among the other apps every time."))
        Stage.KEYBOARD -> pick(
            Said("Teclado con voz", "Letras grandes, y escribe lo que usted dice. Prenda el botón junto a Fácil, acepte y regrese. Luego elíjalo."),
            Said("Talking keyboard", "Large letters, and it types what you say. Turn on the switch next to Fácil, accept and come back. Then choose it."))
        Stage.READY -> pick(
            Said("Todo listo", "Toque Hablar y diga, por ejemplo: “¿qué hora es?”"),
            Said("All set", "Touch Talk and say, for example: “what time is it?”"))
    }
    val allow get() = pick("Permitir", "Allow")
    val choose get() = pick("Elegir Fácil", "Choose Fácil")
    val skip get() = pick("Seguir sin esto", "Go on without it")
    val goOn get() = pick("Seguir", "Next")
    val tryAgain get() = pick("Intentar otra vez", "Try again")
    val openWifi get() = pick("Abrir Wi-Fi", "Open Wi-Fi")
    val useMobile get() = pick("Usar datos del celular", "Use mobile data")
    val fromContacts get() = pick("Elegir de mis contactos", "Choose from my contacts")
    val newPerson get() = pick("Persona nueva", "New person")
    val voiceWaits get() = pick("La voz espera el Wi-Fi", "The voice is waiting for Wi-Fi")
    val noRoom get() = pick("No hay espacio para la voz", "No space left for the voice")
    val notDone get() = pick("Faltó algo. Está en Apps, Ajustes, Terminar de instalar.", "Something is left. It is in Apps, Settings, Finish setting up.")
    val locked get() = pick("Falta un paso", "One more step")
    fun unlock(entry: String) = pick(
        listOf("Android protege más a las apps que no vienen de su tienda. Se arregla una sola vez:", "1. Toque Abrir ajustes, y arriba a la derecha los tres puntos.", "2. Toque “$entry”.", "Luego regrese aquí. Fácil sigue solo."),
        listOf("Android is stricter with apps from outside its store. You fix it only once:", "1. Touch Open settings, then the three dots at the top right.", "2. Touch “$entry”.", "Then come back here. Fácil goes on by itself."))
    val appInfo get() = pick("Información de la app", "App info")
    val restricted get() = pick("Permitir configuración restringida", "Allow restricted settings")
    val openSettings get() = pick("Abrir ajustes", "Open settings")
    val didIt get() = pick("Ya lo hice", "I did it")
    val finish get() = pick("Terminar de instalar", "Finish setting up")
    val s4 get() = pick("Teclado", "Keyboard")
    val start get() = pick("Empezar", "Start")
    val empty get() = pick("No hay mensajes", "No messages")
    val language get() = pick("Idioma", "Language")
    val colour get() = pick("Colores", "Colours")
    val style get() = pick("Inicio", "Home")
    val voice get() = pick("Voz", "Voice")
    val slow get() = pick("Lenta", "Slow")
    val norm get() = pick("Normal", "Normal")
    val fast get() = pick("Rápida", "Fast")
    val L get() = pick("Lista", "List")
    val Q get() = pick("Cuadros", "Squares")
    val F get() = pick("Familia", "Family")
    val holdTalk get() = pick("Mantenga y hable", "Hold and talk")
    val holdHint get() = pick("Mantenga el botón mientras habla.", "Hold the button while you talk.")
    val noWords get() = pick("No le escuché. Inténtelo otra vez.", "I did not hear you. Please try again.")
    val erased get() = pick("Borrado.", "Erased.")
    val secret get() = pick("Escriba su clave", "Type your password")
    val space get() = pick("Espacio", "Space")
    val find get() = pick("Buscar", "Search")
    val shift get() = pick("Mayúscula", "Capital letter")
    val delete get() = pick("Borrar", "Delete")
    val line get() = pick("Línea", "Line")
    val enter get() = pick("Ir", "Go")
    val ready get() = pick("Listo", "Done")
    val again get() = pick("Empecemos otra vez.", "Let’s start again.")
    val notYet get() = pick("Todavía no puedo escuchar. Por ahora use las letras.", "I can’t listen yet. Use the letters for now.")
    val signs get() = pick("Signos", "Signs")
    val letters get() = pick("Letras", "Letters")
    val echo get() = pick("Teclado: decir cada palabra", "Keyboard: say each word")
    val off get() = pick("No", "No")
    val useKeyboard get() = pick("Usar el teclado Fácil", "Use the Fácil keyboard")
    val chooseKeyboard get() = pick("Toque Fácil para prenderlo. Luego regrese aquí.", "Touch Fácil to turn it on. Then come back here.")
    val need get() = pick("¿Qué necesita?", "What do you need?")
    val cb get() = pick("Regresar la llamada", "Call back")

    fun call(n: String) = pick("Llamando a $n", "Calling $n")
    fun battery(n: Int) = pick("Tiene $n por ciento de batería.", "The battery is at $n percent.")
    fun called(n: String) = pick("Le llamó $n. Diga: regresa la llamada.", "$n called. Say: call back.")
    fun numberOf(n: String, digits: String) = pick("El número de $n es $digits.", "The number for $n is $digits.")
    fun noted(n: String) = pick("Muy bien. Anoté: $n.", "Good. Noted: $n.")
    fun still(n: String, at: String) = pick("Le falta: $n, a las $at", "Still to take: $n, at $at")
    fun cannotOpen(n: String) = pick("No pude abrir $n.", "I could not open $n.")
    fun noVideo(n: String) = pick("No tengo videollamada con $n. Le llamo por teléfono.", "I have no video call for $n. I will phone instead.")
    fun youAreAt(n: String) = pick("Está en $n.", "You are at $n.")
    fun weather(now: Int, sky: String, high: Int, low: Int, rain: Int) = pick(
        "Ahora hay $now grados, $sky. La máxima es de $high y la mínima de $low." + if (rain >= 40) " Puede llover: lleve paraguas." else "",
        "It is $now degrees now, $sky. The high is $high and the low is $low." + if (rain >= 40) " It may rain, so take an umbrella." else "")
    fun fetching(percent: Int) = pick("Preparando la voz: $percent%", "Getting the voice ready: $percent%")
    fun open(n: String) = pick("Abriendo $n.", "Opening $n.")

    val readIt get() = pick("¿Se lo leo?", "Shall I read it?")
    val answerIt get() = pick("¿Quiere contestar?", "Do you want to reply?")
    val tookIt get() = pick("¿Ya la tomó?", "Have you taken it?")
    val louder get() = pick("Le subí el volumen.", "Louder now.")
    val quieter get() = pick("Le bajé el volumen.", "Quieter now.")
    val slower get() = pick("Hablo más despacio.", "I’ll speak slower.")
    val faster get() = pick("Hablo más rápido.", "I’ll speak faster.")
    val nobody get() = pick("Nadie le ha llamado.", "Nobody has called.")
    val noNumber get() = pick("No tengo ese número.", "I don’t have that number.")
    val biggest get() = pick("Esta es la letra más grande.", "This is the biggest text.")
    val tookAll get() = pick("Ya tomó todas por hoy.", "You took them all today.")
    val cancelled get() = pick("Cancelado.", "Cancelled.")
    val notSent get() = pick("No se pudo enviar el mensaje. Inténtelo otra vez.", "The message was not sent. Please try again.")
    val noWeather get() = pick("Ahora no puedo ver el clima. Revise el internet.", "I can’t get the weather now. Check the internet.")
    val nowhere get() = pick("No pude saber dónde está.", "I could not tell where you are.")
    val looking get() = pick("Un momento.", "One moment.")
    val fetch get() = pick("Traer la voz (250 MB)", "Get the voice (250 MB)")
    val noMic get() = pick("Todavía no puedo escuchar. Toque una frase o escriba.", "I can’t listen yet. Touch a phrase or type.")
    val allowMic get() = pick("Necesito permiso para usar el micrófono.", "I need permission to use the microphone.")
    val isFamily get() = pick("Es mi familia", "This is family")
    val call911 get() = pick("Llamar a emergencias", "Call emergency services")
    val noFamily get() = pick("Todavía no hay familia marcada.", "No family is marked yet.")
    val helpText get() = pick("Necesito ayuda. Por favor llámeme.", "I need help. Please call me.")
    val iAmHere get() = pick("Estoy aquí:", "I am here:")
    val noPhotos get() = pick("No hay fotos", "No photos")
    val opens get() = pick("Abriendo", "Opening")

    /** Things to try saying, shown a few at a time. */
    val examples get() = if (lang == Lang.ES) spanish else english

    private companion object {
        val spanish = listOf(
            "llama a mi hija",
            "abre YouTube",
            "lee mis mensajes",
            "dile a Carlos que ya comí",
            "¿quién me llamó?",
            "recuérdame la pastilla a las ocho de la noche",
            "necesito ayuda",
            "¿qué hora es?",
            "pregúntale a Ana si viene el domingo",
            "videollamada con Ana",
            "ya me tomé la pastilla",
            "prende la luz",
            "¿dónde estoy?",
            "despiértame mañana a las siete",
            "marca al 555 010 4477",
            "habla más despacio",
            "mis aplicaciones",
            "ponme a Pedro Infante",
            "huele a gas",
            "está muy oscuro",
            "háblame más fuerte",
            "me duele la rodilla",
            "cuéntame un chiste",
            "¿qué puedo decir?",
        )
        val english = listOf(
            "call my daughter",
            "open YouTube",
            "read my messages",
            "tell Carlos I already ate",
            "who called me?",
            "remind me to take the pill at eight pm",
            "help me",
            "what time is it?",
            "ask Ana if she is coming on Sunday",
            "video call Ana",
            "I took my pill",
            "turn on the light",
            "where am I?",
            "wake me up tomorrow at seven",
            "dial 555 010 4477",
            "speak slower",
            "show me my apps",
            "what can I say?",
        )
    }
}
