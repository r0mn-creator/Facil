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

    /** [free] rules carry her own words, so nothing is trimmed off the end of them. */
    private class Rule(val lang: Lang, pattern: String, val free: Boolean, val make: (Words, MatchResult) -> Command) {
        val regex = Regex(pattern)
    }

    private val none = Words(emptyList())

    /** The words captured by the named group, or nothing if it did not take part. */
    private fun Words.group(m: MatchResult, name: String): Words {
        val g = m.groups[name]?.takeIf { it.value.isNotBlank() } ?: return none
        val start = g.range.first + g.value.indexOfFirst { it != ' ' }
        return Words(from(start).list.take(g.value.trim().count { it == ' ' } + 1))
    }

    private const val ES_ASK = "(?:(?:(?:me |le )?(?:quiero|quisiera|necesito|deseo|puedes|puede|podrias|podria|gustaria)(?: que)?|ayudame a|ayudeme a|vamos a|hay que|tengo que|favor de|vas a|va a) )?(?:me |le )?"
    private const val EN_ASK = "(?:(?:i want(?: you)? to|i need(?: you)? to|i would like(?: you)? to|id like(?: you)? to|can you|could you|would you|help me|lets) )?"
    private const val ES_TELL = "(?:dile|digale|decirle|digas|diga|avisale|avisele|avisarle|avises|cuentale|cuentele|contarle)"
    private const val ES_ASKS = "(?:preguntale|preguntele|preguntarle|preguntes)"
    private const val ES_WRITE = "(?:manda|mandar|mande|mandes|mandale|mandele|mandarle|envia|enviar|envie|envies|enviale|enviele|enviarle|escribe|escribir|escriba|escribas|escribele|escribale|escribirle|pon|ponle|pongale|dejale|dejele)"
    private const val ES_NOTE = "(?:un |el |otro )?(?:mensaje|mensajito|texto|whatsapp|recado)"
    private const val ES_SAYING = "(?:que diga|diciendo|diciendole)(?: que)?|que"
    private const val ES_REPLY = "(?:contestale|contestele|contestarle|contestes|respondele|respondale|responderle|respondas|responde|responder|contesta|conteste|contestar)"
    private const val ES_CALL = "(?:llama|llamar|llame|llames|llamale|llamele|llamarle|llamame|llameme|marca|marcar|marque|marques|marcale|marquele|marcarle|marcame|hablar|hables|hablale|hablele|hablarle|comunicame|comuniqueme|comunicas|comunica|comunicar|comuniques|telefonea|(?:echale|echarle|hazle|hacerle|dale) una (?:llamada|llamadita))"
    private const val ES_VIDEO = "(?:(?:haz|hacer|haga|hagas|hazle|hacerle|hagale|pon|inicia) )?(?:una |un )?(?:videollamada|video llamada|videollamar|video)"
    private const val ES_PILLS = "(?:pastillas?|pastillitas?|medicinas?|medicamentos?)"

    private val rules: List<Rule> = buildList {
        fun es(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.ES, p, false, make))
        fun en(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.EN, p, false, make))
        fun esFree(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.ES, p, true, make))
        fun enFree(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.EN, p, true, make))
        fun es(c: Command, p: String) = es(p) { _, _ -> c }
        fun en(c: Command, p: String) = en(p) { _, _ -> c }
        fun send(w: Words, m: MatchResult) = Send(w.group(m, "who"), w.group(m, "body"))

        // Messages.
        esFree("^$ES_ASK$ES_WRITE (?:a|al) (?<who>.+?) $ES_NOTE(?: (?:$ES_SAYING) (?<body>.+))?$", ::send)
        esFree("^$ES_ASK(?:$ES_TELL|$ES_WRITE(?: $ES_NOTE)?|$ES_NOTE)(?: (?:a|al|para) (?<who>.+?))?(?: (?:$ES_SAYING) (?<body>.+))?$", ::send)
        esFree("^$ES_ASK$ES_ASKS(?: (?:a|al) (?<who>.+?))?(?<body> (?:si|que|como|cuando|donde|cuanto|cuantos|quien|cual|por que|a que|a donde|de que|con quien) .+)?$") { w, m ->
            Send(w.group(m, "who"), w.group(m, "body"), question = true)
        }
        es(Answer, "^$ES_ASK$ES_REPLY (?:la llamada|el telefono|telefono)$")
        esFree("^$ES_ASK$ES_REPLY(?: (?:al|el|ese|este) mensaje)$") { _, _ -> Reply(none) }
        esFree("^$ES_ASK$ES_REPLY (?:a|al) (?<who>.+?)(?: que (?<body>.+))?$", ::send)
        esFree("^$ES_ASK$ES_REPLY(?: (?:al|el|ese|este) mensaje)?(?: que)? (?<body>.+)$") { w, m -> Reply(w.group(m, "body")) }

        val esFrom = "(?: (?:de|del) (?<who>.+))?"
        es("^$ES_ASK(?:lee|leer|lea|leas|leeme|leame|leerme|escuchar|oir|revisa|revisar|dime|digame|ver|checa|checar|abre|abrir|abra|abreme|abrame)(?: los| mis| el| mi| ultimo| nuevos| ultimos| un)* mensajes?(?: nuevos?)?$esFrom$") { w, m -> ReadMessages(w.group(m, "who")) }
        es("^(?:tengo|hay|llego|llegaron)(?: algun| algunos| un)?(?: mensajes?)(?: nuevos?)?$esFrom$") { w, m -> ReadMessages(w.group(m, "who")) }
        es(ReadMessages(none), "^(?:quien (?:me )?(?:escribio|ha escrito|mando(?: un)? mensajes?)|que me (?:escribieron|mandaron)|(?:mis )?mensajes|(?:que dice|que decia)(?: el| ese)? mensaje|(?:$ES_ASK)(?:leelo|lealo|leerlo|leemelo|leamelo)|(?:hay|tengo)(?: algo| algun)? (?:nuevo|recado)|(?:alguien )?me (?:escribio|escribieron)(?: alguien)?)$")
        es("^(?:que|ya) (?:me )?(?:dijo|dice|escribio|mando|contesto) (?<who>.+)$") { w, m -> ReadMessages(w.group(m, "who")) }
        es("^me (?:escribio|contesto|mando mensaje) (?<who>.+)$") { w, m -> ReadMessages(w.group(m, "who")) }

        enFree("^$EN_ASK(?:tell|text|message|let)(?: (?<who>.+?))?(?: (?:that|know that|know|saying) (?<body>.+))?$", ::send)
        enFree("^$EN_ASK(?:ask)(?: (?<who>.+?))?(?: (?<body>(?:if|when|where|what|how|who|why) .+))?$") { w, m ->
            Send(w.group(m, "who"), w.group(m, "body"), question = true)
        }
        enFree("^$EN_ASK(?:send|write)(?: a| an)?(?: text| message| text message)(?: to (?<who>.+?))?(?: (?:that says|saying|that) (?<body>.+))?$", ::send)
        en(Answer, "^(?:answer|answer it|pick up|hello|accept|(?:answer|pick up)(?: the)? (?:phone|call))$")
        enFree("^(?:reply|respond|answer)(?: the| that)?(?: message)?(?: (?:that|saying))? (?<body>.+)$") { w, m -> Reply(w.group(m, "body")) }
        en("^$EN_ASK(?:read|check|hear|open)(?: me)?(?: my| the| new| last)* messages?(?: from (?<who>.+))?$") { w, m -> ReadMessages(w.group(m, "who")) }
        en(ReadMessages(none), "^(?:(?:do i have|any)(?: any| new)* messages?|who (?:texted|wrote)(?: me)?|read it)$")

        // Reminders.
        esFree("^$ES_ASK(?:recuerdame|recuerdeme|recordarme|recuerdes|recuerde|acuerdame|acuerdeme|avisame|aviseme|un recordatorio(?: para| de)?|(?:pon|ponme|poner|pongame)(?:me)?(?: un)? recordatorio(?: para| de)?)(?: que)?(?: (?<body>.+))?$") { w, m -> Remind(w.group(m, "body")) }
        esFree("^$ES_ASK(?:despiertame|despierteme|despertarme|(?:pon|ponme|poner|ponga|pongame)(?: una| la| el)? (?:alarma|despertador))(?<body>.*)$") { w, m ->
            Remind(Words(Word("Despertar", WAKE)).plus(w.group(m, "body")))
        }
        enFree("^$EN_ASK(?:remind me)(?: to| that)?(?: (?<body>.+))?$") { w, m -> Remind(w.group(m, "body")) }
        enFree("^$EN_ASK(?:wake me up|set an alarm)(?: for)?(?<body>.*)$") { w, m -> Remind(Words(Word("Wake up", WAKE)).plus(w.group(m, "body"))) }

        // Asking for help. A countdown that can be cancelled follows, so this leans towards yes.
        es(Emergency, "^$ES_ASK(?:$ES_CALL|llamen)(?: (?:a|al))?(?: (?:la|las|los|el|una))? (?:emergencias?|911|9 1 1|nueve once|nueve uno uno|ambulancia|policia|bomberos)$")
        en(Emergency, "^$EN_ASK(?:call|dial|get)(?: the| an| a)? (?:emergency|911|9 1 1|nine one one|ambulance|police|fire department)$")
        es(Help, "^(?!.*\\bno (?:me cai|necesito ayuda|es una emergencia))(?!.*\\bme cai (?:bien|mal)\\b)(?:.*\\b)?(?:auxilio|socorro|emergencia|me cai|me he caido|me estoy cayendo|estoy (?:tirada|tirado|en el (?:piso|suelo))|necesito ayuda|me siento (?:muy |bien )?(?:mal|mareada|mareado|debil)|no me puedo (?:levantar|parar|mover)|no puedo (?:levantarme|pararme|moverme|respirar)|me duele (?:mucho )?el pecho|me falta el aire|me estoy (?:ahogando|desmayando)|ayud[ae]me a (?:levantarme|pararme))\\b.*$")
        es(Help, "^(?:por favor )?(?:ayuda|ayudame|ayudeme|ayudenme)(?: (?:ayuda|ayudame|ayudeme|por favor|rapido|ya))*$")
        en(Help, "^(?!.*\\b(?:did not fall|didnt fall|dont need help))(?:.*\\b)?(?:i fell|i have fallen|ive fallen|i need help|emergency|i cant (?:get up|breathe|move)|my chest hurts|i feel (?:very )?(?:sick|bad|dizzy)|im on the floor)\\b.*$")
        en(Help, "^(?:please )?help(?: me)?(?: (?:help|me|please|now))*$")

        // Calls.
        es(WhoCalled, "^(?:quien (?:me )?(?:llamo|hablo|marco|estaba llamando)|(?:tengo )?llamadas perdidas|(?:alguien )?me (?:llamo|llamaron|hablaron)(?: alguien)?|quien era)$")
        es(CallBack, "^$ES_ASK(?:regresa|regresale|regresele|regresar|regresarle|devuelve|devuelvele|devuelvale|devolver)(?: la)? llamada$")
        es("^$ES_ASK(?:regresa|regresale|regresele|regresarle|devuelve|devuelvele|devuelvale|devolverle)(?: la)? llamada (?:a|al) (?<who>.+)$") { w, m -> Call(w.group(m, "who"), false) }
        es(Redial, "^(?:$ES_CALL|intenta|intentale|marcale)(?: otra vez| de nuevo)$|^(?:vuelve|vuelva|volver) a (?:llamar|marcar|intentar)(?:le)?$")
        es(CallThem, "^$ES_ASK(?:llamala|llamalo|llamela|llamelo|llamarla|llamarlo|marcale|llamale|llamele|hablale)$")
        es("^$ES_ASK$ES_CALL(?: (?:a|al))?(?: (?:el|numero))* (?<number>\\d[\\d ]{5,})$") { _, m -> Dial(m.groups["number"]!!.value.filter { it.isDigit() }) }
        es("^$ES_ASK$ES_VIDEO(?: (?:a|al|con) (?<who>.+))?$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK(?:ver|verla|verlo) a (?<who>.+)$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK$ES_CALL(?: por telefono)?(?: (?:a|al|con))?(?: (?<who>.+?))?(?<video> (?:por|en|con) video(?:llamada)?)?$") { w, m ->
            Call(w.group(m, "who"), m.groups["video"] != null)
        }
        en(WhoCalled, "^(?:who called(?: me)?|missed calls|did (?:anyone|anybody) call)$")
        en(CallBack, "^(?:call (?:them |her |him )?back|return the call)$")
        en(Redial, "^(?:call|try|dial) again$|^redial$")
        en(CallThem, "^$EN_ASK(?:call) (?:her|him|them)$")
        en("^$EN_ASK(?:call|dial)(?: the)?(?: number)? (?<number>\\d[\\d ]{5,})$") { _, m -> Dial(m.groups["number"]!!.value.filter { it.isDigit() }) }
        en("^$EN_ASK(?:video call|facetime|see)(?: (?<who>.+))?$") { w, m -> Call(w.group(m, "who"), true) }
        en("^$EN_ASK(?:call|phone|dial|ring|talk to|speak to|speak with)(?: (?<who>.+?))?(?<video> (?:on|by|with) video)?$") { w, m ->
            Call(w.group(m, "who"), m.groups["video"] != null)
        }
        es(Answer, "^(?:contesta|conteste|contestar|contestale|responde|responda|descuelga|descuelgue|bueno|diga|acepta|aceptar|contestala|contestela)$")
        es(HangUp, "^(?:cuelga|cuelgue|colgar|cuelgale|no contestes|no conteste|rechaza|rechazar|termina(?:r)?(?: la)? llamada|ahora no|adios|ya cuelga)(?: la llamada| el telefono)?$")
        en(HangUp, "^(?:hang up|end call|end the call|decline|reject|dont answer|not now|goodbye)$")

        // Medicine.
        es("^(?:ya )?(?:me )?(?:las |la |lo |los )?(?:tome|he tomado)(?: ya)?(?: (?:mis?|las?|los?|el) $ES_PILLS)?$") { w, _ ->
            // Without accents "ya tomé" (I took) and a question look alike; the "¿" settles it.
            if (w.list.any { '¿' in it.raw || '?' in it.raw }) AskMedicine else TookMedicine
        }
        es(AskMedicine, "^(?:que|cual|cuales|cuando|a que hora|me tocan?|ya me tocan?|tengo que tomar|dime)\\b.*\\b$ES_PILLS\\b.*$")
        en(TookMedicine, "^i (?:already )?(?:took|have taken) (?:it|them|my (?:pills?|medicine|medication))$")
        en(AskMedicine, "^(?:did i take|when do i take|what)\\b.*\\b(?:pills?|medicine|medication|them)\\b.*$")

        // Everything else.
        val tell = "(?:(?:me )?(?:dime|digame|dices|dice|das|da|puedes decir|puede decir|puedes dar|sabes|decir) )?"
        es(Time, "^$tell(?:que hora es|que horas son|la hora|que hora tienes)$")
        es(Tomorrow, "^${tell}que dia es manana$")
        es(Date, "^$tell(?:que dia es(?: hoy)?|a (?:que|cuanto|como) (?:dia )?estamos(?: hoy)?|que fecha es(?: hoy)?|la fecha)$")
        es(Weather, "^$tell(?:que (?:tiempo|clima) hace(?: hoy)?|como (?:esta|va a estar) el (?:tiempo|clima)(?: hoy)?|el clima|va a llover(?: hoy)?|hace (?:frio|calor)(?: afuera)?)$")
        es(WhereAmI, "^${tell}(?:donde estoy|en donde estoy|estoy perdida|estoy perdido|me perdi)$")
        es(LightOn, "^$ES_ASK(?:prende|prenda|prender|enciende|encienda|encender|pon)(?: la| el)? (?:luz|linterna|lampara|foco)$")
        es(LightOff, "^$ES_ASK(?:apaga|apague|apagar|quita)(?: la| el)? (?:luz|linterna|lampara|foco)$")
        es(Battery, "^(?:cuanta |como esta la |la )?(?:bateria|pila)(?: tengo| queda| me queda| hay| tiene)?$")
        es(Slower, "^(?:habla |hable |mas |muy )*(?:despacio|lento|rapido hablas)$")
        es(Faster, "^(?:habla |hable )?mas rapido$")
        es(Louder, "^(?:habla |hable )?(?:mas (?:fuerte|alto|volumen|recio)|no (?:te |le |se )?(?:oigo|escucho|oye|escucha)(?: nada| bien)?|sube(?:le)?(?: el| al)?(?: volumen)?)$")
        es(Quieter, "^(?:habla |hable )?(?:mas (?:bajo|quedo|bajito|quedito)|menos volumen|baja(?:le)?(?: el| al)?(?: volumen)?)$")
        es(Repeat, "^(?:repite|repita|repitelo|repitalo|repetir|otra vez|que dijiste|que dijo|como|como dijo|como dices|que|mande|no (?:te |le )?(?:entendi|entiendo))$")
        es(Home, "^(?:inicio|(?:ir|ve|vaya|vuelve|regresa|regresar)(?: al?)?(?: inicio| casa| principio)?)$")
        es(WhatCanISay, "^(?:que (?:puedo|le puedo|te puedo) (?:decir|pedir)|que (?:puedes|puede|sabes) hacer|que le digo|que digo|comandos|como funciona(?: esto)?|no se que decir)$")
        es(Cancel, "^(?:cancela|cancelar|cancele|cancelalo|olvidalo|olvidelo|para|pare|detente|dejalo|dejelo|nada|ya no|callate|silencio|dejalo asi)$")
        es(Yes, "^(?:si|claro|claro que si|correcto|esta bien|eso es|eso|asi es|asi esta bien|mandalo|mandelo|envialo|envielo|dale|andale|por supuesto|si si|si mandalo|si mandelo|si senor|si senorita|esa|ese)$")
        es(No, "^(?:no|no no|no gracias|incorrecto|asi no|no es|no lo mandes|no lo mande)$")
        es(Thanks, "^(?:muchas |mil )?gracias(?: .{1,12})?$|^(?:muy bien|que bueno|que dios te bendiga|dios te bendiga)$")
        es(HowAreYou, "^(?:como (?:estas|esta|te va|amaneciste)|que tal)(?: hoy)?$")
        es(Hello, "^(?:hola|buenos dias|buenas tardes|buenas noches|buenas|me (?:oyes|escuchas)|estas ahi|no veo(?: nada| bien)?|estoy sola|estoy solo)$")

        en(Time, "^(?:what time is it|whats the time|the time|tell me the time)$")
        en(Tomorrow, "^what day is (?:it )?tomorrow$")
        en(Date, "^(?:what day is it(?: today)?|whats the date(?: today)?|what is the date(?: today)?|the date)$")
        en(Weather, "^(?:hows the weather|whats the weather(?: like)?(?: today)?|will it rain(?: today)?|the weather)$")
        en(WhereAmI, "^(?:where am i|im lost)$")
        en(LightOn, "^(?:turn on (?:the )?(?:flash)?light|(?:flash)?light on)$")
        en(LightOff, "^(?:turn off (?:the )?(?:flash)?light|(?:flash)?light off)$")
        en(Battery, "^(?:hows the |how much |the )?battery(?: do i have| is left| left)?$")
        en(Slower, "^(?:speak |talk )?slower$|^slow down$")
        en(Faster, "^(?:speak |talk )?faster$")
        en(Louder, "^(?:speak )?(?:louder|volume up|turn it up|i cant hear(?: you)?)$")
        en(Quieter, "^(?:speak )?(?:quieter|softer|volume down|turn it down)$")
        en(Repeat, "^(?:repeat|repeat that|say (?:it|that) again|again|what did you say|i didnt understand)$")
        en(Home, "^(?:go )?home$")
        en(WhatCanISay, "^what can (?:i say|you do)$")
        en(Cancel, "^(?:cancel|stop|never mind|nevermind|forget it)$")
        en(Yes, "^(?:yes|yeah|yep|sure|ok|okay|correct|thats right|send it|yes send it)$")
        en(No, "^(?:nope|wrong|dont send it|no thank you|no thanks)$")
        en(Thanks, "^thank(?:s| you)(?: very much| so much)?$")
        en(HowAreYou, "^how are you(?: today)?$")
        en(Hello, "^(?:hi|good (?:morning|afternoon|evening|night)|are you there)$")

        // Apps come last, so "pon la luz" and "ver a María" keep their own meaning.
        es(ShowApps, "^$ES_ASK(?:(?:abre|abrir|abra|abreme|abrame|ver|muestra|muestrame|muestreme|ensename|enseneme|dime|digame) )?(?:(?:las|mis|todas|otras|que) )*(?:aplicaciones|apps|programas)(?: (?:tengo|hay))?$")
        en(ShowApps, "^$EN_ASK(?:(?:open|show me|show|see) )?(?:(?:the|my|all|other|what|which) )*apps(?: do i have)?$")
        es("^$ES_ASK(?:abre|abrir|abra|abras|abreme|abrame|abrirme|abremelo)(?: (?<app>.+))?$") { w, m -> Open(w.group(m, "app")) }
        en("^$EN_ASK(?:open|open up|launch)(?: (?<app>.+))?$") { w, m -> Open(w.group(m, "app")) }
        es("^$ES_ASK(?:pon|ponme|pongame|poner|inicia|usar|ver|ir a|ve a|vaya a|entrar a|entra a|entre a|metete a|muestrame|muestreme|ensename|enseneme) (?<app>.+)$") { w, m ->
            Open(w.group(m, "app"), loose = true)
        }
        en("^$EN_ASK(?:start|play|put on|go to|show me|show|see|watch|use) (?<app>.+)$") { w, m -> Open(w.group(m, "app"), loose = true) }
    }

    /** Marks a reminder that is an alarm clock rather than something to do. */
    const val WAKE = "despertar"

    /** Polite or hesitant words around a command, which never change its meaning. */
    private val before = setOf("oye", "oiga", "mira", "mire", "este", "eh", "ay", "ah", "pues", "bueno", "ok", "hola", "hey", "please",
        "porfavor", "porfa", "um", "uh", "telefono", "facil", "entonces", "mijo", "mija", "mijito", "mijita")
    private val beforePairs = setOf("por favor", "a ver", "buenos dias", "buenas tardes", "buenas noches", "dios mio")
    private val after = setOf("porfavor", "porfa", "gracias", "please", "ahora", "ahorita", "now", "thanks", "mijo", "mija", "mijito", "mijita", "rapido")
    private val fillers = setOf("eh", "este", "um", "uh", "mmm", "em")

    fun trimStart(said: Words): Words {
        var list = said.list
        while (list.size > 1) {
            list = when {
                list.size > 2 && "${list[0].key} ${list[1].key}" in beforePairs -> list.drop(2)
                list[0].key in before -> list.drop(1)
                else -> break
            }
        }
        return Words(list)
    }

    fun trim(said: Words): Words {
        var list = trimStart(said).list
        while (list.size > 1) {
            list = when {
                list.last().key in after && list[list.size - 2].key != "no" -> list.dropLast(1)
                list.size > 2 && list.last().key == "favor" && list[list.size - 2].key == "por" -> list.dropLast(2)
                else -> break
            }
        }
        return Words(list)
    }

    /** Without hesitations and stuttered words: "llama eh llama a María". */
    private fun smooth(said: Words): Words {
        val out = mutableListOf<Word>()
        said.list.filter { it.key !in fillers }.forEach { if (out.lastOrNull()?.key != it.key || it.key[0].isDigit()) out += it }
        return Words(out)
    }

    fun parse(text: String): Heard {
        val full = Words.of(text)
        if (full.isEmpty) return Heard(Unknown, null)
        return match(full)
    }

    private fun match(full: Words): Heard {
        val open = trimStart(full)
        val short = trim(smooth(full))
        // The whole sentence first: "buenos días" alone is a greeting, not something to trim.
        for (said in listOf(open to short, full to full, trimStart(smooth(full)) to short)) {
            for (rule in rules) {
                val w = if (rule.free) said.first else said.second
                val m = rule.regex.matchEntire(w.key) ?: continue
                return Heard(rule.make(w, m), rule.lang.takeUnless { w.key == "no" })
            }
        }
        return Heard(Unknown, null)
    }
}
