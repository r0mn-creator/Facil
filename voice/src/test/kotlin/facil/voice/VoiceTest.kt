package facil.voice

import org.junit.Assert.*
import org.junit.Test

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
}
