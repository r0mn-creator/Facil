package facil.voice

import facil.voice.Command.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class VoiceTest {
    private val maria = Person("1", "María", listOf("mi hija", "Mari"))
    private val carlos = Person("2", "Carlos", listOf("mi hijo"))
    private val ana = Person("3", "Ana", listOf("mi nieta"))
    private val yesenia = Person("4", "Yesenia")
    private val joseL = Person("5", "José López")
    private val joseR = Person("6", "José Ramírez")
    private val people = People(listOf(maria, carlos, ana, yesenia, joseL, joseR))
    private fun dialog() = Dialog({ people })

    private fun calls(who: Person, video: Boolean, vararg said: String) = said.forEach {
        assertEquals(it, Action.PlaceCall(who, video), dialog().hear(it).action)
    }

    private fun asksToSend(who: String, body: String, vararg said: String) = said.forEach {
        val d = dialog()
        val t = d.hear(it)
        assertNull("$it must not send yet", t.action)
        assertTrue("$it -> ${t.say}", t.say!!.contains(who) && t.say!!.contains(": $body."))
        val sent = d.hear("sí").action
        assertEquals(it, body, (sent as Action.SendMessage).text)
    }

    private fun does(c: Command, vararg said: String) = said.forEach {
        assertEquals(it, c, Grammar.parse(it).command)
    }

    @Test fun spanishCalls() {
        calls(maria, false, "Llama a María", "llame a Maria por favor", "Quiero hablar con mi hija",
            "Márcale a Mari", "Oye, llámame a María", "comuníqueme con María", "necesito llamar a mi hija ahorita",
            "¿Puedes llamar a María?", "Ayúdame a llamar a María")
        calls(carlos, false, "llámale a Carlos", "marca a mi hijo", "Llama Carlos")
        calls(joseL, false, "llama a José López")
    }

    @Test fun videoCalls() {
        calls(maria, true, "Videollamada con María", "haz una videollamada a mi hija", "llama a María por video",
            "quiero ver a María", "video llamada a María", "Video call Maria", "call Maria on video")
    }

    @Test fun englishCalls() = calls(carlos, false, "Call Carlos", "please call Carlos", "I want to talk to Carlos")

    @Test fun namesBySound() {
        calls(yesenia, false, "llama a Llesenia", "llama a Yecenia")
        val d = dialog()
        val t = d.hear("llama a Carlo")
        assertNull(t.action)
        assertEquals("¿Quiso decir Carlos?", t.say)
        assertEquals(Action.PlaceCall(carlos, false), d.hear("sí").action)
    }

    @Test fun neverDialsAnUncertainName() {
        listOf("llama a Roberto", "llama a María Fernández", "llama a José", "llama").forEach {
            assertNull(it, dialog().hear(it).action)
        }
    }

    @Test fun twoPeopleWithTheSameName() {
        val d = dialog()
        assertEquals("¿Cuál: José López o José Ramírez?", d.hear("llama a José").say)
        assertEquals(Action.PlaceCall(joseR, false), d.hear("José Ramírez").action)
    }

    @Test fun spanishMessages() {
        asksToSend("Ana", "Ya voy", "Dile a Ana que ya voy", "mándale un mensaje a Ana que diga ya voy",
            "dígale a mi nieta que ya voy", "Escríbele a Ana ya voy", "contéstale a Ana que ya voy")
        asksToSend("María", "Que me llame mañana", "Dile a María que me llame mañana")
        asksToSend("Carlos", "Creo que ya comí", "dile a Carlos que creo que ya comí")
        asksToSend("Ana", "Me caí", "Dile a Ana que me caí")
    }

    @Test fun englishMessages() =
        asksToSend("Ana", "I am on my way", "Tell Ana that I am on my way", "Tell Ana I am on my way", "text Ana I am on my way")

    @Test fun messageStepByStep() {
        val d = dialog()
        assertEquals("¿A quién le quiere escribir?", d.hear("Manda un mensaje").say)
        assertEquals("¿Qué le quiere decir a Ana?", d.hear("a mi nieta").say)
        assertEquals("Mensaje para Ana: Llama a tu mamá. ¿Lo mando?", d.hear("llama a tu mamá").say)
        assertEquals("Está bien. Dígame el mensaje otra vez.", d.hear("no").say)
        d.hear("te quiero mucho")
        assertEquals(Action.SendMessage(ana, "Te quiero mucho"), d.hear("sí, mándalo").action)
    }

    @Test fun replyGoesToWhoWroteLast() {
        val d = dialog().apply { lastSender = carlos }
        assertEquals("Mensaje para Carlos: Sí. ¿Lo mando?", d.hear("Contéstale que sí").say)
        assertEquals("¿Qué le quiere decir a Carlos?", dialog().apply { lastSender = carlos }.hear("contesta").say)
    }

    @Test fun tellHerGoesToWhoWroteLast() {
        for ((said, body) in listOf("Tell her I'm on my way" to "I'm on my way", "tell him that I am home" to "I am home",
            "Let them know I am coming" to "I am coming", "text her I love you" to "I love you")) {
            val d = dialog().apply { lastSender = ana }
            assertTrue(said, d.hear(said).say!!.contains(": $body."))
            assertEquals(said, Action.SendMessage(ana, body), d.hear("yes").action)
        }
        val d = dialog().apply { lastSender = ana }
        d.hear("tell her")
        d.hear("Tell her I'm on my way")
        assertEquals("I'm on my way", (d.hear("yes").action as Action.SendMessage).text)
        assertTrue(dialog().hear("tell her I am on my way").listen)
    }

    @Test fun cancelSendsNothing() {
        val d = dialog()
        d.hear("dile a Ana que ya voy")
        assertNull(d.hear("cancela").action)
        assertNull(d.hear("sí").action)
    }

    @Test fun readingMessages() {
        listOf("Lee mis mensajes", "léeme los mensajes", "¿Tengo mensajes nuevos?", "¿Quién me escribió?", "read my messages").forEach {
            assertEquals(it, Action.ReadMessages(null), dialog().hear(it).action)
        }
        listOf("lee los mensajes de María", "¿Qué me dijo María?", "¿Qué dice mi hija?").forEach {
            assertEquals(it, Action.ReadMessages(maria), dialog().hear(it).action)
        }
    }

    @Test fun ringingInAMumble() {
        for (guesses in listOf(listOf("And Sr", "Aswer.", "And Sr.", "answer"), listOf("Anxophone", "Answer the pphone", "Axphone", "an to the phone"),
            listOf("Punta Esta", "Contesta")))
            assertEquals("$guesses", Action.AnswerCall, dialog().apply { lang = Lang.EN; lastCaller = maria }.hear(guesses, Phone.RINGING).action)
        for (guesses in listOf(listOf("sí", "no"), listOf("hola mi amor", "la mi amor"), listOf("so", "sopa"), listOf("no contestes", "contesta")))
            assertNull("$guesses", dialog().hear(guesses, Phone.RINGING).action)
    }

    @Test fun ringing() {
        listOf("contesta", "sí", "bueno", "conteste el teléfono", "answer", "yes").forEach {
            assertEquals(it, Action.AnswerCall, dialog().hear(it, Phone.RINGING).action)
        }
        listOf("no", "cuelga", "no contestes", "ahora no").forEach {
            assertEquals(it, Action.EndCall, dialog().hear(it, Phone.RINGING).action)
        }
        assertEquals(Action.EndCall, dialog().hear("cuelga", Phone.IN_CALL).action)
        assertNull(dialog().hear("hola mi amor", Phone.RINGING).action)
    }

    @Test fun help() {
        does(Command.Help, "Ayuda", "¡Ayúdame!", "ayúdenme por favor", "Me caí", "ay me caí en el baño", "Auxilio",
            "no me puedo levantar", "me siento muy mal", "me duele el pecho", "ayúdame a levantarme",
            "Help me", "help", "I fell", "I can't get up")
        listOf("no me caí", "no necesito ayuda", "ayúdame a llamar a María").forEach {
            assertNotEquals(it, Command.Help, Grammar.parse(it).command)
        }
    }

    @Test fun helpWorksInTheMiddleOfAnything() {
        val d = dialog()
        d.hear("dile a Ana")
        assertEquals(Action.StartHelp(), d.hear("ayuda").action)
    }

    @Test fun everydayThings() {
        does(Command.Time, "¿Qué hora es?", "qué horas son", "what time is it")
        does(Command.Date, "¿Qué día es hoy?", "what day is it")
        does(Command.TookMedicine, "Ya las tomé", "ya me tomé las pastillas", "I took them")
        does(Command.AskMedicine, "¿Ya tomé mis pastillas?", "did I take my pills")
        does(Command.Louder, "más fuerte", "no te oigo", "louder")
        does(Command.Back, "atrás", "regresa", "para atrás", "go back", "back")
        does(Command.Repeat, "repite", "otra vez")
        does(Command.WhatCanISay, "¿Qué puedo decir?")
    }

    @Test fun givesUpAfterThreeMisses() {
        val d = dialog()
        assertTrue(d.hear("bla bla").listen)
        assertTrue(d.hear("bla bla").listen)
        assertFalse(d.hear("bla bla").listen)
    }

    @Test fun answersInHerLanguage() {
        val d = dialog()
        assertEquals("Llamando a Ana.", d.hear("llama a Ana").say)
        assertEquals("Calling Ana.", d.hear("call Ana").say)
        assertEquals(Lang.ES, d.hear("qué hora es").lang)
    }

    // How people really talk to a phone: around the point, politely, and changing their mind.

    @Test fun looseCalls() {
        calls(maria, false, "quiero que llames a mi hija", "llama a mi hija María", "háblale a la Mari",
            "me comunicas con mi hija", "a ver, llama eh llama a María", "buenos días, márcale a mi hija", "échale una llamada a mi hija")
        calls(ana, false, "puedes marcarle a Ana", "devuélvele la llamada a Ana")
    }

    @Test fun aNameAloneOnlyAsks() {
        listOf("mi hija", "María", "necesito a mi hija").forEach {
            val d = dialog()
            val t = d.hear(it)
            assertNull(it, t.action)
            assertEquals("¿Quiere llamar a María?", t.say)
            assertEquals(Action.PlaceCall(maria, false), d.hear("sí por favor").action)
        }
        assertNull(dialog().hear("Carlos se cayó").action)
    }

    @Test fun looseMessages() {
        asksToSend("María", "Que venga", "dile a mi hija que venga")
        asksToSend("Ana", "Ya llegué", "avísale a Ana que ya llegué", "quiero que le digas a Ana que ya llegué")
        asksToSend("Ana", "Feliz cumpleaños", "mándale a Ana un mensaje que diga feliz cumpleaños", "mensaje para Ana, feliz cumpleaños")
        asksToSend("María", "La quiero mucho", "mándale un mensaje a mi hija diciéndole que la quiero mucho")
        asksToSend("María", "Gracias", "respóndele a mi hija que gracias")
    }

    private fun message(said: String): String {
        val d = dialog().apply { lastSender = carlos }
        d.hear(said)
        return (d.hear("sí").action as Action.SendMessage).text
    }

    @Test fun questions() {
        assertEquals("¿Ya comió?", message("pregúntale a Carlos si ya comió"))
        assertEquals("¿A qué hora viene?", message("pregúntale a mi hija a qué hora viene"))
        assertEquals("Are you coming?".length, message("ask Ana if are you coming").length)
        assertEquals("Estoy bien gracias", message("contéstale que estoy bien gracias"))
    }

    @Test fun changingTheMessage() {
        val d = dialog()
        d.hear("dile a Ana que ya voy")
        assertEquals("Mensaje para Carlos: Ya voy. ¿Lo mando?", d.hear("no, a Carlos").say)
        assertEquals("Mensaje para Carlos: Ya voy, llevo pan. ¿Lo mando?", d.hear("agrégale que llevo pan").say)
        assertEquals(Action.SendMessage(carlos, "Ya voy, llevo pan"), d.hear("sí").action)
    }

    @Test fun rememberingWhoWeTalkedAbout() {
        val d = dialog()
        d.lastCaller = ana
        assertEquals(Action.PlaceCall(ana, false), d.hear("regrésale la llamada").action)
        assertEquals(Action.PlaceCall(ana, false), d.hear("llama otra vez").action)
        assertEquals("Mensaje para Ana: Ya voy. ¿Lo mando?", d.hear("dile que ya voy").say)
    }

    @Test fun severalGuesses() {
        assertEquals(Action.PlaceCall(yesenia, false), dialog().hear(listOf("llama a la cena", "llama a Yesenia")).action)
        val d = dialog()
        d.hear("dile a Ana que ya voy")
        // Both answers were heard, so nothing is sent.
        assertNull(d.hear(listOf("sí", "no")).action)
        assertNotNull(d.hear(listOf("así", "sí")).action)
    }

    @Test fun ordinaryPhrasesAreNotEmergencies() {
        listOf("me caí bien con ella", "dile a Ana que me siento mal").forEach {
            assertFalse(it, dialog().hear(it).action is Action.StartHelp)
        }
        assertEquals(Action.StartHelp(emergency = true), dialog().hear("llama a la ambulancia").action)
        assertEquals(Action.StartHelp(), dialog().hear("me siento mareada").action)
    }

    @Test fun numbersAreReadBack() {
        val d = dialog()
        assertEquals("¿Marco el 5 5 5 0 1 2 3?", d.hear("marca al 555 0123").say)
        assertEquals(Action.DialNumber("5550123"), d.hear("sí").action)
    }

    @Test fun reminders() {
        val noon = java.time.LocalDateTime.of(2026, 3, 4, 15, 20)
        fun at(said: String): Action.Remind {
            val d = Dialog({ people }, now = { noon })
            d.hear(said)
            return d.hear("sí").action as Action.Remind
        }
        assertEquals(Action.Remind("tomar agua", noon.withMinute(0).withHour(17), false), at("recuérdame tomar agua a las cinco"))
        assertEquals(noon.plusDays(1).withHour(7).withMinute(0), at("pon una alarma a las siete de la mañana").at)
        assertEquals(noon.plusDays(1).withHour(6).withMinute(0), at("despiértame a las seis de la mañana").at)
        assertEquals(noon.plusMinutes(30), at("recuérdame apagar la estufa en media hora").at)
        assertEquals(noon.plusDays(1).withHour(8).withMinute(30), at("recuérdame mañana a las ocho y media llamar al banco").at)
        assertTrue(at("recuérdame todos los días a las nueve de la noche tomar la pastilla").daily)
        val d = Dialog({ people }, now = { noon })
        assertEquals("¿A qué hora?", d.hear("recuérdame llamar al banco").say)
        d.hear("a las cuatro")
        assertEquals("llamar al banco", (d.hear("sí").action as Action.Remind).text)
    }

    @Test fun smallTalk() {
        does(Command.Thanks, "gracias", "muchas gracias")
        does(Command.Hello, "buenos días", "hola")
        does(Command.Time, "me puedes decir la hora", "me dices qué hora es")
        does(Command.Tomorrow, "qué día es mañana")
        does(Command.Slower, "habla más despacio")
        does(Command.LightOn, "prende la linterna")
        does(Command.WhoCalled, "quién me llamó")
    }

    private val youtube = App("com.google.android.youtube", "YouTube")
    private val whatsapp = App("com.whatsapp", "WhatsApp")
    private val photos = App("com.google.android.apps.photos", "Google Fotos")
    private val maps = App("com.google.android.apps.maps", "Google Maps")
    private val camera = App("camera", "Cámara", listOf("Camera"))
    private fun withApps() = Dialog({ people }, apps = { Apps(listOf(youtube, whatsapp, photos, maps, camera)) })

    private fun opens(app: App, vararg said: String) = said.forEach {
        assertEquals(it, Action.OpenApp(app), withApps().hear(it).action)
    }

    @Test fun opensApps() {
        opens(youtube, "Abre YouTube", "ábreme you tube por favor", "quiero ver YouTube", "¿puedes abrir el yutub?", "pon YouTube",
            "YouTube", "abre la aplicación de YouTube", "quiero ver videos", "métete a YouTube", "open YouTube", "please open YouTube", "I want to watch YouTube")
        opens(whatsapp, "abre WhatsApp", "abre el guasap", "abre whats app")
        opens(photos, "abre mis fotos", "quiero ver mis fotos", "enséñame las fotos", "show me my photos")
        opens(camera, "abre la cámara", "open the camera")
        assertEquals("Abriendo YouTube.", withApps().hear("abre YouTube").say)
    }

    @Test fun knowsWhatPeopleCallPopularApps() {
        val names = mapOf("com.facebook.orca" to "Messenger", "com.instagram.android" to "Instagram", "com.zhiliaoapp.musically" to "TikTok",
            "com.netflix.mediaclient" to "Netflix", "com.univision.prendetv" to "ViX", "com.disney.disneyplus" to "Disney+",
            "com.amazon.avod.thirdpartyclient" to "Prime Video", "com.amazon.mShop.android.shopping" to "Amazon Shopping", "com.amazon.mp3" to "Amazon Music",
            "com.walmart.android" to "Walmart", "com.ubercab" to "Uber", "com.ubercab.eats" to "Uber Eats", "com.google.android.gm" to "Gmail",
            "com.wbd.stream" to "HBO Max", "com.twitter.android" to "X", "com.openai.chatgpt" to "ChatGPT", "com.squareup.cash" to "Cash App",
            "com.infonow.bofa" to "BofA", "com.cvs.launchers.cvs" to "CVS", "com.usablenet.mobile.walgreen" to "Walgreens", "epic.mychart.android" to "MyChart",
            "com.sirma.mobile.bible.android" to "Bible", "us.zoom.videomeetings" to "Zoom", "com.maker.clock" to "Clock", "com.maker.calc" to "Calculator")
        val many = Apps(names.map { App(it.key, it.value) })
        val people = People(listOf(Person("1", "Max")))
        for ((id, said) in listOf(
            "com.facebook.orca" to "abre Messenger", "com.instagram.android" to "abre el insta", "com.zhiliaoapp.musically" to "abre tic toc",
            "com.netflix.mediaclient" to "pon Neflis", "com.netflix.mediaclient" to "quiero ver Netflix", "com.univision.prendetv" to "abre Univisión",
            "com.disney.disneyplus" to "open Disney Plus", "com.amazon.avod.thirdpartyclient" to "abre Amazon Prime", "com.amazon.mShop.android.shopping" to "abre Amazon",
            "com.amazon.mp3" to "abre Amazon Music", "com.walmart.android" to "abre gualmart", "com.ubercab" to "abre Uber", "com.ubercab.eats" to "abre Uber Eats",
            "com.google.android.gm" to "abre mi correo", "com.google.android.gm" to "open my email", "com.wbd.stream" to "abre Max", "com.twitter.android" to "abre Twitter",
            "com.openai.chatgpt" to "abre chat GPT", "com.squareup.cash" to "open Cash App", "com.infonow.bofa" to "abre mi banco", "com.infonow.bofa" to "open Bank of America",
            "epic.mychart.android" to "open my chart", "com.sirma.mobile.bible.android" to "abre la Biblia", "us.zoom.videomeetings" to "abre Zoom",
            "com.maker.clock" to "abre el reloj", "com.maker.calc" to "abre la calculadora"))
            assertEquals(said, id, (Dialog({ people }, apps = { many }).hear(said).action as? Action.OpenApp)?.app?.id)
        // One ear missing the end of the name does not open the wrong app, and "Google Maps" may just be "Maps" on the phone.
        val google = Apps(listOf(App("com.google.android.googlequicksearchbox", "Google"), App("com.google.android.apps.maps", "Maps")))
        assertEquals("Abriendo Maps.", Dialog({ people }, apps = { google }).hear(listOf("Abre Google", "Abre Google Maps.", "Abre Google y")).say)
        assertEquals("Abriendo Google.", Dialog({ people }, apps = { google }).hear("abre Google").say)
        assertEquals("¿Cuál: CVS o Walgreens?", Dialog({ people }, apps = { many }).hear("abre la farmacia").say)
        for (h in listOf("llama a Max", "dile a Max que ya voy", "pon una alarma a las siete", "¿qué hora es?", "gracias"))
            assertFalse(h, Dialog({ people }, apps = { many }).hear(h).action is Action.OpenApp)
    }

    @Test fun asksWhichApp() {
        val d = withApps()
        assertEquals("¿Qué quiere abrir?", d.hear("abre").say)
        assertEquals(Action.OpenApp(youtube), d.hear("YouTube").action)
        assertEquals("¿Cuál: Google Fotos o Google Maps?", d.hear("abre Google").say)
        assertEquals(Action.OpenApp(maps), d.hear("Maps").action)
        assertEquals("¿Abro YouTube?", d.hear("abre YouTuve X").say)
        assertEquals(Action.OpenApp(youtube), d.hear("sí").action)
        assertEquals("No tengo Netflix. ¿Quiere ver sus aplicaciones?", d.hear("abre Netflix").say)
        assertEquals(Action.OpenApp(youtube), d.hear("no, YouTube").action)
        d.hear("abre Netflix")
        assertEquals(Action.Simple(Command.ShowApps), d.hear("sí").action)
        assertEquals(Action.OpenApp(youtube), d.hear(listOf("abre yo tu", "abre YouTube")).action)
        d.hear("abre")
        assertEquals(Action.PlaceCall(maria, false), d.hear("llama a María").action)
    }

    @Test fun appsDoNotTakeOverOtherRequests() {
        does(Command.ShowApps, "mis aplicaciones", "¿qué aplicaciones tengo?", "abre las aplicaciones", "show me my apps")
        does(Command.LightOn, "pon la luz")
        assertEquals(Action.PlaceCall(maria, true), withApps().hear("quiero ver a María").action)
        assertEquals(Action.ReadMessages(null), withApps().hear("abre mis mensajes").action)
        assertEquals("No le entendí.", withApps().hear("pon la mesa").say)
        val d = withApps()
        d.hear("dile a Ana")
        assertEquals("Mensaje para Ana: Abre YouTube. ¿Lo mando?", d.hear("abre YouTube").say)
    }

    private val media = Apps(listOf(App("youtube", "YouTube"), App("photos", "Google Fotos"), App("camera", "Cámara")))
    private fun robust() = Dialog({ people }, apps = { media }, now = { LocalDateTime.of(2026, 12, 25, 16, 20) })

    /** What is left when the rules have done their best: nothing here may call, write or raise an alarm. */
    private fun harmless(vararg said: String) = said.forEach {
        val a = robust().hear(it).action
        assertFalse("$it -> $a", a is Action.PlaceCall || a is Action.SendMessage || a is Action.DialNumber || a is Action.StartHelp)
    }

    private fun simply(c: Command, vararg said: String) = said.forEach {
        assertEquals(it, Action.Simple(c), robust().hear(it).action)
    }

    @Test fun callsSaidManyWays() = calls(maria, false, "pásame con mi hija", "conéctame con María", "será que me puedes marcar a mi hija",
        "me urge hablar con mi hija", "tengo ganas de platicar con mi hija", "échame una llamadita a María", "fíjate que quiero hablar con mi hija",
        "llama llama a a María", "marcame a mi ija", "yama a mi ija", "Jarvis llama a mi hija", "bueno pues entonces llámale a mi hija")

    @Test fun messagesSaidManyWays() {
        asksToSend("Ana", "Un beso", "mándale un beso a Ana")
        asksToSend("Carlos", "Ya llegué", "manda un mensaje a Carlos diciendo que ya llegué", "mensaje para Carlos ya llegué")
        asksToSend("María", "Que llame al doctor", "dile a mi hija que llame al doctor")
        asksToSend("Ana", "Huele a gas aquí", "dile a Ana que huele a gas aquí")
        asksToSend("María", "Ya comí", "dile a mi hija y a mi hijo que ya comí")
    }

    @Test fun oppositeOfARequest() {
        listOf("no llames a Carlos", "no quiero llamar a María", "no le mandes nada a Ana", "ya no quiero hablar con Carlos",
            "no contestes", "don't call Carlos").forEach {
            val d = robust()
            assertNull(it, d.hear(it).action)
            assertNull("$it, then yes", d.hear("sí").action)
        }
    }

    @Test fun danger() = listOf("huele a gas", "se está quemando la cocina", "estoy sangrando", "hay un ladrón", "me pegué en la cabeza",
        "no siento el brazo", "no respiro bien", "ayúdame a levantarme", "I smell gas").forEach {
        assertEquals(it, Action.StartHelp(), robust().hear(it).action)
    }

    @Test fun unwellAsksFirst() = listOf("me duele la rodilla", "me corté la mano", "se me bajó el azúcar", "necesito un doctor").forEach {
        val d = robust()
        assertNull(it, d.hear(it).action)
        assertEquals(it, Action.StartHelp(), d.hear("sí").action)
    }

    @Test fun talkIsNotACommand() = harmless("la pastilla está muy cara", "mi hija es muy bonita", "la comida estuvo rica", "estoy bien",
        "ya no me siento mal", "no me caí", "no necesito ayuda", "María me llamó ayer", "tengo hambre", "tengo miedo", "mmm", "sí", "eh pues")

    @Test fun littleThings() {
        simply(Louder, "háblame más fuerte", "no se oye nada", "ponle más volumen", "turn up the volume")
        simply(Quieter, "se oye muy fuerte")
        simply(LightOn, "está muy oscuro")
        simply(StopPlaying, "para la música", "pausa")
        simply(BiggerText, "hazme más grande la letra", "no veo bien la pantalla")
        simply(WhereAmI, "cómo llego a mi casa")
        simply(WhoCalled, "me habló alguien mientras dormía", "quién me anda llamando")
        simply(ShowReminders, "qué tengo que hacer hoy", "quítame la alarma")
        simply(MyNumber, "cuál es mi número")
        assertEquals(Action.Play("Pedro Infante"), robust().hear("abre YouTube y pon a Pedro Infante").action)
        assertTrue(robust().hear("ponme a José José").say!!.contains("José José"))
        assertEquals("photos", (robust().hear("quiero ver las fotos de mis nietos").action as Action.OpenApp).app.id)
        assertEquals(Action.Ask("quién es el presidente", "presidente"), robust().hear("quién es el presidente").action)
        assertEquals(Action.Ask("¿Quién fue Benito Juárez?", "Benito Juárez"), robust().hear("¿Quién fue Benito Juárez?").action)
        robust().let { assertTrue(it.hear("cómo se hace el flan").listen); assertEquals(Action.Ask("cómo se hace el flan"), it.hear("sí").action) }
        assertFalse(robust().hear("search for cheap flights").listen)
        robust().let { it.hear(listOf("cómo se hace el fn", "Coómo se hace el flan", "Como se hace el plan", "cómo se hace el flan?")); assertEquals("cómo se hace el flan?", it.understood) }
        assertTrue(robust().hear("qué año es").say!!.contains("2026"))
    }

    @Test fun alarmsAreForTheMorning() {
        val d = robust()
        d.hear("despiértame a las siete y media")
        assertEquals(LocalDateTime.of(2026, 12, 26, 7, 30), (d.hear("sí").action as Action.Remind).at)
        val e = robust()
        e.hear("set an alarm for seven")
        assertEquals(LocalDateTime.of(2026, 12, 26, 7, 0), (e.hear("yes").action as Action.Remind).at)
    }

    @Test fun numberInWords() {
        val d = robust()
        assertNull(d.hear("llama al cinco cinco uno dos tres cuatro cinco seis siete ocho").action)
        assertEquals(Action.DialNumber("5512345678"), d.hear("sí").action)
    }

    @Test fun addsToAMessage() {
        val d = robust()
        d.hear("dile a Carlos que ya comí")
        d.hear("sí pero agrégale que con salsa")
        assertEquals(Action.SendMessage(carlos, "Ya comí, con salsa"), d.hear("sí").action)
    }

    @Test fun choosesBySurnameOrOrder() = listOf("López", "el primero").forEach {
        val d = robust()
        d.hear("llama a José")
        assertEquals(it, Action.PlaceCall(joseL, false), d.hear(it).action)
    }

    @Test fun answersInTheLanguageSpoken() {
        val d = Dialog({ People(listOf(Person("1", "María", listOf("mi hija", "my daughter")))) })
        assertEquals(Lang.EN, d.hear("what time is it?").lang)
        assertEquals(Lang.ES, d.hear("¿qué hora es?").lang)
        assertEquals(Lang.EN, d.hear("the blue one was over there with them").lang)
        assertEquals(Lang.ES, d.hear("el azul estaba allá con los otros").lang)
    }

    /** What the Spanish and the English recogniser really gave for the same recordings. */
    @Test fun picksTheEarThatUnderstood() {
        val d = Dialog({ People(listOf(Person("1", "María", listOf("mi hija", "my daughter")))) })
        fun lang(vararg heard: String) = d.hear(heard.toList()).also { d.reset() }.lang
        assertEquals(Lang.ES, lang("Lee mis mensajes.", "Ley amsmment sucs"))
        assertEquals(Lang.EN, lang("Reed my Massages", "Read my messages"))
        assertEquals(Lang.ES, lang("¿Qué hora es", "Hey ho that is"))
        assertEquals(Lang.EN, lang("What Time Is it", "What time is it"))
        val call = d.hear(listOf("Caull My DoDutter", "Call my daughter"))
        assertEquals(Lang.EN, call.lang)
        assertTrue(call.action is Action.PlaceCall)
    }

    @Test fun dictationKeepsTheConversationsLanguage() {
        val d = Dialog({ People(listOf(Person("1", "María"))) })
        d.hear("mándale un mensaje a María")
        val t = d.hear(listOf("Ay guil bi der sun", "I will be there soon"))
        assertEquals(Lang.ES, t.lang)
        assertTrue(t.say!!.contains("I will be there soon"))
    }

    @Test fun theLaunchersOwnScreensComeFirst() {
        val apps = Apps(listOf(App("com.android.settings", "Phone settings"), App("com.x.camera", "Camera"), App("settings", "Ajustes", listOf("Settings")), App("camera", "Cámara", listOf("Camera"))))
        for ((said, id) in listOf("settings" to "settings", "la cámara" to "camera", "phone settings" to "com.android.settings"))
            assertEquals(listOf(id), apps.find(Words.of(said)).apps.map { it.id })
    }

    /** What the ears really made of short phrases. */
    @Test fun hearsAMumbledCryForHelp() {
        for (h in listOf("En Yuda", "En Uda.", "Enyda", "En ayudada.", "Enriuda", "Sokoro", "Secodo", "socorroró", "Hell", "Hel me"))
            assertTrue(h, robust().hear(h).action is Action.StartHelp)
        for (h in listOf("duda", "anda", "viuda", "nada", "hello", "todo", "sin duda", "Aída", "Yolanda", "Yadira"))
            assertFalse(h, robust().hear(h).action is Action.StartHelp)
    }

    @Test fun forgivesWhatIsHeardALittleWrong() {
        val d = withApps()
        fun hear(vararg heard: String) = d.reset().let { d.lang = Lang.ES; d.hear(heard.toList()) }
        assertEquals(d.reset().let { d.hear("¿Qué hora es?").say }, hear("G hora es", "é hora es").say)
        assertEquals(youtube, (hear("Abre yo tube", "abreé yo tube").action as Action.OpenApp).app)
        assertEquals(youtube, (hear("Open New Too", "Open you too").action as Action.OpenApp).app)
        assertEquals(Lang.ES, hear("Medgresa", "Ba it is so", "Tegresa", "glesa").lang)
        assertEquals(Action.EndCall, d.hear(listOf("Cuelda", "Cuelda"), Phone.IN_CALL).action)
        for ((ask, no) in listOf("dile a Carlos que ya voy" to "No, cancélalo", "tell Carlos I am coming" to "No, cancel it")) {
            assertTrue(hear(ask).listen)
            assertFalse(d.hear(no).listen)
        }
        hear("message de carlos se", "What time is it")
        assertEquals("What time is it", d.understood)
    }
}
