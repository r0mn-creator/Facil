package facil.voice

import facil.voice.Command.*

/**
 * Turns a sentence into a [Command]. Spanish is tried first. Both "tú" and "usted"
 * forms are accepted, since people talk to a phone either way.
 *
 * Order matters: messages come before calls and help, so "dile a Ana que me llame"
 * is a message and not a call.
 */
object Grammar {

    private class Rule(val lang: Lang, pattern: String, val make: (Words, MatchResult) -> Command) {
        val regex = Regex(pattern)
    }

    private val none = Words(emptyList())

    /** The words captured by the named group, or nothing if it did not take part. */
    private fun Words.group(m: MatchResult, name: String): Words {
        val g = m.groups[name]?.takeIf { it.value.isNotBlank() } ?: return none
        val count = g.value.trim().count { it == ' ' } + 1
        return Words(from(g.range.first).list.take(count))
    }

    private const val ES_ASK = "(?:(?:quiero|quisiera|necesito|deseo|puedes|puede|podrias|podria|me puedes|me puede|ayudame a|ayudeme a|vamos a|hay que) )?"
    private const val EN_ASK = "(?:(?:i want to|i need to|i would like to|id like to|can you|could you|help me|lets) )?"
    private const val ES_TELL = "(?:dile|digale|decirle|avisale|avisele|avisarle|escribele|escribale|escribirle|cuentale|preguntale|preguntele|preguntarle)"
    private const val ES_SEND = "(?:(?:manda|mandar|mande|mandale|mandele|mandarle|envia|enviar|envie|enviale|enviele|enviarle|escribe|escribir|escriba|escribele|escribale|pon|ponle|pongale)(?: un| el)?(?: mensaje| mensajito| texto| whatsapp| recado))"
    private const val ES_CALL = "(?:llama|llamar|llame|llamale|llamele|llamarle|llamame|llameme|marca|marcar|marque|marcale|marquele|marcame|hablar|hablale|hablele|hablarle|comunicame|comuniqueme|telefonea)"
    private const val ES_VIDEO = "(?:(?:haz|hacer|haga|hazle|hacerle|hagale|pon|inicia)(?: una| un)? )?(?:videollamada|video llamada|videollamar|video)"

    private val rules: List<Rule> = buildList {
        fun es(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.ES, p, make))
        fun en(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.EN, p, make))

        // Messages.
        es("^$ES_ASK(?:$ES_TELL|$ES_SEND)(?: (?:a|al|para) (?<who>.+?))?(?: (?:que diga|diciendo|diciendole|que) (?<body>.+))?$") { w, m ->
            Send(w.group(m, "who"), w.group(m, "body"))
        }
        es("^$ES_ASK(?:contestale|contestele|respondele|respondale|contestarle|responderle|responde|responder|contesta|conteste|contestar)(?: (?:al|el|ese) mensaje)?(?: (?:a|al) (?<who>.+?))?(?: que)? (?<body>.+)$") { w, m ->
            val who = w.group(m, "who")
            val body = w.group(m, "body")
            when {
                body.key in setOf("la llamada", "el telefono", "telefono") -> Answer
                who.isEmpty && body.key in setOf("el mensaje", "al mensaje") -> Reply(none)
                who.isEmpty -> Reply(body)
                else -> Send(who, body)
            }
        }
        es("^$ES_ASK(?:lee|leer|lea|leeme|leame|leerme|escuchar|oir|revisa|revisar|dime|digame)(?: los| mis| el| ultimo| nuevos| ultimos| un)* mensajes?(?: nuevos?)?(?: (?:de|del) (?<who>.+))?$") { w, m ->
            ReadMessages(w.group(m, "who"))
        }
        es("^(?:tengo|hay)(?: algun| algunos)?(?: mensajes?)(?: nuevos?)?(?: de (?<who>.+))?$") { w, m -> ReadMessages(w.group(m, "who")) }
        es("^(?:quien me (?:escribio|ha escrito|mando mensaje)|que me (?:escribieron|mandaron)|mensajes)$") { _, _ -> ReadMessages(none) }
        es("^que (?:me )?(?:dijo|dice|escribio|mando) (?<who>.+)$") { w, m -> ReadMessages(w.group(m, "who")) }

        en("^$EN_ASK(?:tell|text|message|ask|let)(?: (?<who>.+?))?(?: (?:that|know|saying) (?<body>.+))?$") { w, m ->
            Send(w.group(m, "who"), w.group(m, "body"))
        }
        en("^$EN_ASK(?:send|write)(?: a| an)?(?: text| message| text message)(?: to (?<who>.+?))?(?: (?:that says|saying|that) (?<body>.+))?$") { w, m ->
            Send(w.group(m, "who"), w.group(m, "body"))
        }
        en("^(?:reply|respond|answer)(?: the| that)?(?: message)?(?: (?:that|saying))? (?<body>.+)$") { w, m ->
            val body = w.group(m, "body")
            if (body.key in setOf("the phone", "the call", "phone", "call", "it")) Answer else Reply(body)
        }
        en("^$EN_ASK(?:read|check|hear)(?: me)?(?: my| the| new| last)* messages?(?: from (?<who>.+))?$") { w, m -> ReadMessages(w.group(m, "who")) }
        en("^(?:do i have|any)(?: any| new)* messages?$") { _, _ -> ReadMessages(none) }

        // Asking for help. A countdown she can cancel follows, so this leans towards yes.
        es("^(?!.*\\bno (?:me cai|necesito ayuda|es una emergencia))(?:.*\\b)?(?:auxilio|socorro|emergencia|me cai|me he caido|me estoy cayendo|necesito ayuda|me siento (?:muy )?mal|no me puedo (?:levantar|parar|mover)|no puedo (?:levantarme|pararme|moverme|respirar)|me duele el pecho|me falta el aire|llamen? a una ambulancia|ayud[ae]me a (?:levantarme|pararme))\\b.*$") { _, _ -> Help }
        es("^(?:por favor )?(?:ayuda|ayudame|ayudeme|ayudenme)(?: (?:ayuda|ayudame|ayudeme|por favor|rapido|ya))*$") { _, _ -> Help }
        en("^(?!.*\\b(?:did not fall|didnt fall|dont need help))(?:.*\\b)?(?:i fell|i have fallen|ive fallen|i need help|emergency|i cant (?:get up|breathe|move)|my chest hurts|i feel (?:very )?(?:sick|bad))\\b.*$") { _, _ -> Help }
        en("^(?:please )?help(?: me)?(?: (?:help|me|please|now))*$") { _, _ -> Help }

        // Calls.
        es("^$ES_ASK$ES_VIDEO(?: (?:a|al|con) (?<who>.+))?$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK(?:ver|verla|verlo) a (?<who>.+)$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK$ES_CALL(?: por telefono)?(?: (?:a|al|con))?(?: (?<who>.+?))?(?<video> (?:por|en|con) video(?:llamada)?)?$") { w, m ->
            Call(w.group(m, "who"), m.groups["video"] != null)
        }
        en("^$EN_ASK(?:video call|facetime|see)(?: (?<who>.+))?$") { w, m -> Call(w.group(m, "who"), true) }
        en("^$EN_ASK(?:call|phone|dial|ring|talk to|speak to|speak with)(?: (?<who>.+?))?(?<video> (?:on|by|with) video)?$") { w, m ->
            Call(w.group(m, "who"), m.groups["video"] != null)
        }
        es("^(?:contesta|conteste|contestar|contestale|responde|responda|descuelga|descuelgue|bueno|diga|acepta|aceptar)$") { _, _ -> Answer }
        es("^(?:cuelga|cuelgue|colgar|cuelgale|no contestes|no conteste|rechaza|rechazar|termina(?:r)?(?: la)? llamada|ahora no|adios)(?: la llamada| el telefono)?$") { _, _ -> HangUp }
        en("^(?:answer|pick up|hello|accept)$") { _, _ -> Answer }
        en("^(?:hang up|end call|end the call|decline|reject|dont answer|not now|goodbye)$") { _, _ -> HangUp }

        // Medicine.
        es("^(?:ya )?(?:me )?(?:las |la |lo |los )?(?:tome|he tomado)(?: ya)?(?: (?:mis?|las?|los?|el) (?:pastillas?|medicinas?|medicamentos?))?$") { w, m ->
            // Without accents "ya tomé" (I took) and a question look alike; the "¿" settles it.
            if (w.list.any { '¿' in it.raw || '?' in it.raw }) AskMedicine else TookMedicine
        }
        es("^(?:que|cual|cuales|cuando|a que hora)\\b.*\\b(?:pastillas?|medicinas?|medicamentos?)\\b.*$") { _, _ -> AskMedicine }
        en("^i (?:already )?(?:took|have taken) (?:it|them|my (?:pills?|medicine|medication))$") { _, _ -> TookMedicine }
        en("^(?:did i take|when do i take|what)\\b.*\\b(?:pills?|medicine|medication|them)\\b.*$") { _, _ -> AskMedicine }

        // Everything else.
        es("^(?:que hora es|que horas son|dime la hora|digame la hora|la hora|me (?:dices|das) la hora)$") { _, _ -> Time }
        es("^(?:que dia es(?: hoy)?|a que (?:dia )?estamos(?: hoy)?|que fecha es(?: hoy)?|(?:dime |digame )?la fecha)$") { _, _ -> Date }
        es("^(?:cuanta |como esta la |la )?(?:bateria|pila)(?: tengo| queda| me queda| hay)?$") { _, _ -> Battery }
        es("^(?:habla |hable )?(?:mas (?:fuerte|alto|volumen|recio)|no (?:te |le )?(?:oigo|escucho)|sube(?:le)?(?: el| al)?(?: volumen)?)$") { _, _ -> Louder }
        es("^(?:habla |hable )?(?:mas (?:bajo|quedo|bajito)|menos volumen|baja(?:le)?(?: el| al)?(?: volumen)?)$") { _, _ -> Quieter }
        es("^(?:repite|repita|repitelo|repitalo|repetir|otra vez|que dijiste|como|como dijo|que)$") { _, _ -> Repeat }
        es("^(?:inicio|(?:ir|ve|vaya|vuelve|regresa|regresar)(?: al?)?(?: inicio| casa| principio)?)$") { _, _ -> Home }
        es("^(?:que puedo decir|que puedes hacer|que puede hacer|que le digo|que digo|comandos)$") { _, _ -> WhatCanISay }
        es("^(?:cancela|cancelar|cancele|cancelalo|olvidalo|olvidelo|para|pare|detente|dejalo|dejelo|nada|ya no)$") { _, _ -> Cancel }
        es("^(?:si|claro|claro que si|correcto|esta bien|eso es|asi es|mandalo|mandelo|envialo|envielo|dale|andale|por supuesto|si si|si mandalo|si mandelo|si senor|si senorita)$") { _, _ -> Yes }
        es("^(?:no|no no|no gracias|incorrecto|asi no|no es|no lo mandes|no lo mande)$") { _, _ -> No }

        en("^(?:what time is it|whats the time|the time|tell me the time)$") { _, _ -> Time }
        en("^(?:what day is it(?: today)?|whats the date(?: today)?|what is the date(?: today)?|the date)$") { _, _ -> Date }
        en("^(?:hows the |how much |the )?battery(?: do i have| is left| left)?$") { _, _ -> Battery }
        en("^(?:speak )?(?:louder|volume up|turn it up|i cant hear(?: you)?)$") { _, _ -> Louder }
        en("^(?:speak )?(?:quieter|softer|volume down|turn it down)$") { _, _ -> Quieter }
        en("^(?:repeat|repeat that|say (?:it|that) again|again|what did you say)$") { _, _ -> Repeat }
        en("^(?:go )?home$") { _, _ -> Home }
        en("^what can (?:i say|you do)$") { _, _ -> WhatCanISay }
        en("^(?:cancel|stop|never mind|nevermind|forget it)$") { _, _ -> Cancel }
        en("^(?:yes|yeah|yep|sure|ok|okay|correct|thats right|send it|yes send it)$") { _, _ -> Yes }
        en("^(?:nope|wrong|dont send it|no thank you|no thanks)$") { _, _ -> No }
    }

    /** Polite or hesitant words around a command, which never change its meaning. */
    private val before = setOf("oye", "oiga", "mira", "este", "eh", "ay", "pues", "bueno", "ok", "hola", "hey", "please", "porfavor", "porfa", "um", "uh")
    private val after = setOf("porfavor", "porfa", "gracias", "please", "ahora", "ahorita", "now", "thanks")

    fun trim(said: Words): Words {
        var list = said.list
        while (list.size > 1) {
            list = when {
                list[0].key in before -> list.drop(1)
                list.size > 2 && list[0].key == "por" && list[1].key == "favor" -> list.drop(2)
                else -> break
            }
        }
        while (list.size > 1) {
            list = when {
                list.last().key in after && list.takeLast(2).first().key != "no" -> list.dropLast(1)
                list.size > 2 && list.last().key == "favor" && list[list.size - 2].key == "por" -> list.dropLast(2)
                else -> break
            }
        }
        return Words(list)
    }

    fun parse(text: String): Heard {
        val full = Words.of(text)
        if (full.isEmpty) return Heard(Unknown, null)
        val short = trim(full)
        for (rule in rules) {
            val m = rule.regex.matchEntire(short.key) ?: continue
            return Heard(rule.make(short, m), rule.lang.takeUnless { short.key == "no" })
        }
        return Heard(Unknown, null)
    }
}
