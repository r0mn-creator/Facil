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
        asksToSend("María", "Me llame mañana", "Dile a María que me llame mañana")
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
        assertEquals(Action.StartHelp, d.hear("ayuda").action)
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
}
