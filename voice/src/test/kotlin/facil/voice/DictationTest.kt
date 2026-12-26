package facil.voice

import org.junit.Assert.*
import org.junit.Test

class DictationTest {
    private fun add(before: String, vararg said: String, kind: Dictation.Kind = Dictation.Kind.TEXT) =
        (Dictation.hear(said.toList(), before, kind) as Edit.Add).text

    @Test fun writesWhatIsSaid() {
        assertEquals("Hola, ¿cómo estás?", add("", "Hola, ¿cómo estás?"))
        assertEquals(" mi hija está aquí.", add("Hola", "Mi hija está aquí."))
        assertEquals(" María viene.", add("Creo que", "María viene."))
        assertEquals(" Mi hija viene.", add("Estoy bien.", "Mi hija viene."))
        assertEquals("ya voy", add("Que ", "Ya voy"))
        assertNull(Dictation.hear(emptyList(), "Hola"))
    }

    @Test fun picksTheLanguageThatWasSpoken() {
        assertEquals("I am on my way home", add("", "Ayamon mai güey jon", "I am on my way home"))
        assertEquals("Ya voy para la casa", add("", "Ya voy para la casa", "Ya voy para la kasa"))
    }

    @Test fun commandsNeedSomethingToWorkOn() {
        for (w in listOf("Listo.", "Borra", "Otra vez", "Done")) assertEquals(w, add("", w))
        for (w in listOf("Listo.", "listo", "Ya terminé", "Done")) assertEquals(w, Edit.Done, Dictation.hear(listOf(w), "Hola"))
        for (w in listOf("Borra", "Bórralo.", "borra eso", "Erase that")) assertEquals(w, Edit.Erase, Dictation.hear(listOf(w), "Hola"))
        for (w in listOf("Otra vez.", "empieza de nuevo", "Borra todo", "Start over")) assertEquals(w, Edit.Restart, Dictation.hear(listOf(w), "Hola"))
        assertEquals(" ya está listo para mañana", add("El pan", "ya está listo para mañana"))
        assertEquals(" otra vez me llamó", add("Mi hija", "Otra vez me llamó"))
    }

    @Test fun changesAWord() {
        fun change(before: String, said: String) = (Dictation.hear(listOf(said), before) as Edit.Change).text
        assertEquals("Nos vemos el lunes.", change("Nos vemos el domingo.", "Cambia domingo por lunes."))
        assertEquals("Nos vemos el lunes.", change("Nos vemos el domingo.", "cambia Domingo por Lunes"))
        assertEquals("Llama a Ana", change("Llama a Víctor", "Cambia Bictor por Ana"))
        assertEquals("See you on Monday", change("See you on Sunday", "Change Sunday to Monday"))
        // Not a command when the word is not there.
        assertEquals(" cambia el aceite por favor", add("Oye", "cambia el aceite por favor"))
    }

    @Test fun numbers() {
        assertEquals("5551234", Dictation.digits("cinco cinco cinco uno dos tres cuatro"))
        assertEquals("551234", Dictation.digits("cincuenta y cinco, doce, treinta y cuatro"))
        assertEquals("555021", Dictation.digits("quinientos cincuenta y cinco, cero, veintiuno"))
        assertEquals("5512", Dictation.digits("fifty five twelve"))
        assertEquals("5551234", Dictation.digits("555-1234"))
        assertEquals("5551234", add("", "Cinco cinco cinco uno dos tres cuatro.", kind = Dictation.Kind.NUMBER))
        assertEquals("Mi número es 5551234.", add("", "Mi número es cinco cinco cinco uno dos tres cuatro."))
        assertEquals("Tengo dos hijas y tres nietos", add("", "Tengo dos hijas y tres nietos"))
        assertEquals("Es 5, 5, 5, 1, 2, 3, 4", Dictation.aloud("Es 5551234"))
        assertNull(Dictation.hear(listOf("hola"), "", Dictation.Kind.NUMBER))
    }

    @Test fun searchesAndAddresses() {
        assertEquals("Pedro Infante", add("", "Pedro Infante.", kind = Dictation.Kind.SEARCH))
        assertEquals("maria@gmail.com", add("", "María arroba gmail punto com.", kind = Dictation.Kind.ADDRESS))
    }

    @Test fun questionsAreClosed() {
        assertEquals(Edit.Add("¿Qué hora es?"), Dictation.hear(listOf("¿Qué hora es"), ""))
        assertEquals(Edit.Add("Hola. ¿Cómo estás?"), Dictation.hear(listOf("Hola. ¿Cómo estás?"), ""))
        assertEquals(Edit.Add("receta de flan"), Dictation.hear(listOf("Receta de flan."), "", Dictation.Kind.SEARCH)?.let { (it as Edit.Add).copy(text = it.text.lowercase()) })
    }
}
