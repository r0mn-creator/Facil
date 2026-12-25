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

    private const val ES_ASK = "(?:(?:(?:me |le )?(?:quiero|quisiera|necesito|deseo|puedes|puede|podrias|podria|gustaria|ocupo|sera que puedes|sera que me puedes|me urge|tengo ganas de|tengo que|se me antoja)(?: que)?|ayudame a|ayudeme a|vamos a|hay que|favor de|vas a|va a) )?(?:me |le )?"
    private const val EN_ASK = "(?:(?:i want(?: you)? to|i need(?: you)? to|i would like(?: you)? to|id like(?: you)? to|can you|could you|would you|help me|lets) )?"
    private const val ES_TELL = "(?:dile|digale|decirle|digas|diga|avisale|avisele|avisarle|avises|cuentale|cuentele|contarle)"
    private const val ES_ASKS = "(?:preguntale|preguntele|preguntarle|preguntes)"
    private const val ES_WRITE = "(?:(?:manda|mandale|mandele) a decir|manda|mandar|mande|mandes|mandale|mandele|mandarle|envia|enviar|envie|envies|enviale|enviele|enviarle|escribe|escribir|escriba|escribas|escribele|escribale|escribirle|pon|ponle|pongale|dejale|dejele)"
    private const val ES_NOTE = "(?:un |el |otro )?(?:mensaje|mensajito|texto|whatsapp|recado)"
    private const val ES_SAYING = "(?:que diga|diciendo|diciendole)(?: que)?|que"
    private const val ES_REPLY = "(?:contestale|contestele|contestarle|contestes|respondele|respondale|responderle|respondas|responde|responder|contesta|conteste|contestar)"
    private const val ES_CALL = "(?:llama|llamar|llame|llames|llamale|llamele|llamarle|llamame|llameme|marca|marcar|marque|marques|marcale|marquele|marcarle|marcame|hablar|hablame|hableme|hablarme|hables|hablale|hablele|hablarle|comunicame|comuniqueme|comunicas|comunica|comunicar|comuniques|telefonea|platicar|conversar|saludar|pasame|paseme|conectame|conecteme|enlazame|(?:echale|echame|echarle|hazle|hacerle|dale) (?:una (?:llamada|llamadita)|un (?:grito|telefonazo|fonazo)))"
    private const val ES_VIDEO = "(?:(?:haz|hacer|haga|hagas|hazle|hacerle|hagale|pon|inicia) )?(?:una |un )?(?:videollamada|video llamada|videollamar|video)"
    private const val ES_PILLS = "(?:pastillas?|pastillitas?|medicinas?|medicamentos?)"

    private const val ES_MEDIA = "(?:musica|cancion|canciones|misa|rosario|noticias|noticiero|novelas?|telenovelas?|peliculas?|videos?|radio|programa|partido|futbol|box|alabanzas|rancheras|boleros|corridos|cumbias|mariachi|caricaturas|serie|documental)"

    private val digitWords = listOf("cero zero", "uno one", "dos two", "tres three", "cuatro four", "cinco five", "seis six", "siete seven", "ocho eight", "nueve nine")
        .flatMapIndexed { i, both -> both.split(' ').map { it to i.toString() } }.toMap()
    private val DIGIT = "(?:\\d+|" + digitWords.keys.joinToString("|") + ")"
    /** Six digits or more, whether heard as figures or as words. */
    private val NUMBER = "\\d[\\d ]{5,}|$DIGIT(?: $DIGIT){5,}"

    private fun digits(m: MatchResult) = m.groups["number"]!!.value.split(' ').joinToString("") { digitWords[it] ?: it }

    private val rules: List<Rule> = buildList {
        fun es(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.ES, p, false, make))
        fun en(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.EN, p, false, make))
        fun esFree(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.ES, p, true, make))
        fun enFree(p: String, make: (Words, MatchResult) -> Command) = add(Rule(Lang.EN, p, true, make))
        fun es(c: Command, p: String) = es(p) { _, _ -> c }
        fun en(c: Command, p: String) = en(p) { _, _ -> c }
        fun send(w: Words, m: MatchResult) = Send(w.group(m, "who"), w.group(m, "body"))

        // "Háblame más fuerte" is about the voice, not a call to somebody.
        es(Louder, "^(?:habla|hable|hablame|hableme) (?:(?:un poco|poquito|mucho) )?(?:mas )?(?:fuerte|alto|recio)$")
        es(Slower, "^(?:habla|hable|hablame|hableme) (?:(?:un poco|poquito|mucho) )?(?:mas )?(?:despacio|despacito|lento)$")

        // "Ponme a mi hija" or "ponme a Pedro Infante", before "pon" is taken for writing.
        es("^$ES_ASK(?:pon|ponme|pongame|poner|ponerme|oir|escuchar) (?:a|al) (?!.*\\b(?:que|diciendo|mensaje|mensajito|texto|whatsapp|recado)\\b)(?<who>.+?)(?: (?:en el|al|por) telefono)?$") { w, m -> PutOn(w.group(m, "who")) }

        // Messages.
        esFree("^$ES_ASK(?:mandale|mandele|manda|mandarle|mandar|enviale|dale|dele) (?<body>(?:un |una |unos |muchos |muchas |mis )*(?:besos?|besitos?|abrazos?|saludos?|saluditos?|bendicion|bendiciones))(?: de mi parte)? (?:a|al) (?<who>.+)$", ::send)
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
        es("^(?:que|ya) (?:me )?(?:dijo|dice|escribio|mando|contesto|puso) (?<who>.+)$") { w, m -> ReadMessages(w.group(m, "who")) }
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
        esFree("^$ES_ASK(?:recuerdame|recuerdeme|recordarme|recuerdes|recuerde|acuerdame|acuerdeme|hazme acordar|avisame|aviseme|un recordatorio(?: para| de)?|(?:pon|ponme|poner|pongame)(?:me)?(?: un)? recordatorio(?: para| de)?)(?: que)?(?: (?<body>.+))?$") { w, m -> Remind(w.group(m, "body")) }
        esFree("^$ES_ASK(?:despiertame|despierteme|despertarme|(?:levantame|levanteme|levantarme)(?= (?:manana|temprano|todos|a las?|en))|(?:pon|ponme|poner|ponga|pongame)(?: una| la| el)? (?:alarma|despertador))(?<body>.*)$") { w, m ->
            Remind(Words(Word("Despertar", WAKE)).plus(w.group(m, "body")))
        }
        esFree("^$ES_ASK(?:apunta|apuntame|apunte|anota|anotame|anote)(?: que)? (?<body>.+)$") { w, m -> Remind(w.group(m, "body")) }
        esFree("^$ES_ASK(?:pon|ponme|pongame|poner)(?: un| el)? (?:temporizador|cronometro|timer)(?: (?:de|para|en))?(?: (?<body>.+))?$") { w, m ->
            Remind(Words(listOf(Word("temporizador", "temporizador"), Word("en", "en"))) + w.group(m, "body"))
        }
        enFree("^$EN_ASK(?:remind me)(?: to| that)?(?: (?<body>.+))?$") { w, m -> Remind(w.group(m, "body")) }
        enFree("^$EN_ASK(?:wake me up|set an alarm)(?<at> for)?(?<body>.*)$") { w, m ->
            val body = w.group(m, "body")
            // "An alarm for seven" is an alarm at seven.
            val at = if (m.groups["at"] != null && body.list.firstOrNull()?.key !in setOf("at", "in", "tomorrow")) Words(Word("at", "at")) else Words(emptyList())
            Remind(Words(Word("Wake up", WAKE)) + at + body)
        }

        // Asking for help. A countdown that can be cancelled follows, so this leans towards yes.
        es(Emergency, "^$ES_ASK(?:$ES_CALL|llamen)(?: (?:a|al))?(?: (?:la|las|los|el|una))? (?:emergencias?|911|9 1 1|nueve once|nueve uno uno|ambulancia|policia|bomberos)$")
        en(Emergency, "^$EN_ASK(?:call|dial|get)(?: the| an| a)? (?:emergency|911|9 1 1|nine one one|ambulance|police|fire department)$")
        es(Help, "^(?!.*\\bno (?:me cai|me siento mal|necesito ayuda|es una emergencia))(?!.*\\bme cai (?:bien|mal)\\b)(?:.*\\b)?(?:auxilio|socorro|emergencia|me cai|me he caido|me estoy cayendo|estoy (?:tirada|tirado|en el (?:piso|suelo))|necesito ayuda|me siento (?:muy |bien )?(?:mal|mareada|mareado|debil)|no me puedo (?:levantar|parar|mover)|no puedo (?:levantarme|pararme|moverme|respirar(?: bien)?)|no respiro(?: bien)?|me duele (?:mucho )?el pecho|me falta el aire|me estoy (?:ahogando|desmayando)|ayud[ae]me a (?:levantarme|pararme))\\b.*$")
        es(Help, "^(?:por favor )?(?:ayuda|ayudame|ayudeme|ayudenme)(?: (?:ayuda|ayudame|ayudeme|por favor|rapido|ya))*$")
        en(Help, "^(?!.*\\b(?:did not fall|didnt fall|dont need help))(?:.*\\b)?(?:i fell|i have fallen|ive fallen|i need help|emergency|i cant (?:get up|breathe|move)|my chest hurts|i feel (?:very )?(?:sick|bad|dizzy)|im on the floor)\\b.*$")
        en(Help, "^(?:please )?help(?: me)?(?: (?:help|me|please|now))*$")

        es(Help, "^(?:.*\\b)?(?:(?:huele|hay olor) (?:mucho |muy fuerte )?a (?:gas|quemado)|fuga de gas|hay (?:un )?(?:fuego|incendio|mucho humo)|se (?:esta|estan) (?:quemando|incendiando)|estoy sangrando|me sale (?:mucha )?sangre|hay (?:un |unos )?(?:ladron|ladrones|ratero|rateros)|se (?:metio|metieron) (?:a|en) (?:mi|la) casa|me estan robando|me (?:pegue|golpee) (?:en )?la cabeza|no siento (?:el|la|mi|un|una) (?:brazo|pierna|cara|mano|lado)|se me (?:durmio|paralizo|torcio) la (?:cara|boca)|me (?:esta dando|dio) un (?:infarto|derrame|ataque))\\b.*$")
        en(Help, "^(?:.*\\b)?(?:(?:i )?smell gas|theres a fire|the (?:house|kitchen) is on fire|im bleeding|someone broke in|theres a (?:thief|burglar)|i hit my head|i cant feel my (?:arm|leg|face|hand))\\b.*$")

        // Aches that are no emergency by themselves: it asks first.
        es(Unwell, "^(?:.*\\b)?(?:me duelen?|no me siento (?:muy )?bien|me siento (?:rara|raro|enferma|enfermo)|estoy (?:enferma|enfermo|mala|malita)|tengo (?:mucha |mucho )?(?:fiebre|calentura|dolor|nauseas|vomito|escalofrios)|me (?:corte|queme|lastime|torci|vomite)|necesito (?:un|una|al|ver al|ir al) (?:doctor|doctora|medico|hospital)|se me (?:bajo|subio) (?:el|la) (?:azucar|presion)|sangre en la nariz|(?:no puedo ver nada|ya no veo nada))\\b.*$")
        en(Unwell, "^(?:.*\\b)?(?:hurts|i dont feel (?:well|good)|im sick|i have (?:a )?(?:fever|headache|pain))\\b.*$")

        // Calls.
        es(WhoCalled, "^(?:quien (?:me )?(?:llamo|hablo|marco|estaba llamando)|(?:tengo )?llamadas perdidas|(?:alguien )?me (?:llamo|llamaron|hablaron)(?: alguien)?|quien era)$")
        es(CallBack, "^$ES_ASK(?:regresa|regresale|regresele|regresar|regresarle|devuelve|devuelvele|devuelvale|devolver)(?: la)? llamada$")
        es("^$ES_ASK(?:regresa|regresale|regresele|regresarle|devuelve|devuelvele|devuelvale|devolverle)(?: la)? llamada (?:a|al) (?<who>.+)$") { w, m -> Call(w.group(m, "who"), false) }
        es(Redial, "^(?:$ES_CALL|intenta|intentale|marcale)(?: otra vez| de nuevo)$|^(?:vuelve|vuelva|volver) a (?:llamar|marcar|intentar)(?:le)?$")
        es(CallThem, "^$ES_ASK(?:llamala|llamalo|llamela|llamelo|llamarla|llamarlo|marcale|llamale|llamele|hablale)$")
        es("^$ES_ASK$ES_CALL(?: (?:a|al))?(?: (?:el|numero))* (?<number>$NUMBER)$") { _, m -> Dial(digits(m)) }
        es("^$ES_ASK$ES_VIDEO(?: (?:a|al|con) (?<who>.+))?$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK(?:ver|verla|verlo|verle la (?:cara|carita)) a (?<who>.+)$") { w, m -> Call(w.group(m, "who"), true) }
        es("^$ES_ASK$ES_CALL(?: por telefono)?(?: (?:a|al|con))?(?: (?<who>.+?))?(?<video> (?:por|en|con) video(?:llamada)?)?$") { w, m ->
            Call(w.group(m, "who"), m.groups["video"] != null)
        }
        en(WhoCalled, "^(?:who called(?: me)?|missed calls|did (?:anyone|anybody) call)$")
        en(CallBack, "^(?:call (?:them |her |him )?back|return the call)$")
        en(Redial, "^(?:call|try|dial) again$|^redial$")
        en(CallThem, "^$EN_ASK(?:call) (?:her|him|them)$")
        en("^$EN_ASK(?:call|dial)(?: the)?(?: number)? (?<number>$NUMBER)$") { _, m -> Dial(digits(m)) }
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
        es(Time, "^$tell(?:(?:.{1,3} )?hora es|que horas son|la hora|que hora tienes)$")
        es(Tomorrow, "^${tell}que dia es manana$")
        es(Date, "^$tell(?:que dia es(?: hoy)?|a (?:que|cuanto|como) (?:dia )?estamos(?: hoy)?|que fecha es(?: hoy)?|la fecha|(?:en )?que mes (?:es|estamos))$")
        es(Year, "^$tell(?:en )?que ano (?:es|estamos)$")
        en(Year, "^what year is it$")
        es(Weather, "^$tell(?:que (?:tiempo|clima) hace(?: hoy)?|como (?:esta|va a estar) el (?:tiempo|clima)(?: hoy)?|el clima|va a llover(?: hoy)?|hace (?:frio|calor)(?: afuera)?)$")
        es(WhereAmI, "^${tell}(?:donde estoy|en donde estoy|(?:estoy|ando) (?:perdida|perdido)|me perdi|no se donde estoy|(?:llevame|quiero ir|quiero irme|como llego) a (?:mi )?casa)$")
        es(LightOn, "^$ES_ASK(?:prende|prenda|prender|enciende|encienda|encender|pon)(?: la| el)? (?:luz|linterna|lampara|foco)$")
        es(LightOff, "^$ES_ASK(?:apaga|apague|apagar|quita)(?: la| el)? (?:luz|linterna|lampara|foco)$")
        es(Battery, "^(?:cuanta |como esta la |la )?(?:bateria|pila)(?: tengo| queda| me queda| hay| tiene)?$")
        es(Slower, "^(?:habla |hable |mas |muy )*(?:despacio|lento|rapido hablas)$")
        es(Faster, "^(?:habla |hable )?mas rapido$")
        es(Louder, "^(?:habla |hable )?(?:mas (?:fuerte|alto|volumen|recio)|no (?:te |le |se )?(?:oigo|escucho|oye|escucha)(?: nada| bien)?|sube(?:le)?(?: el| al)?(?: volumen)?)$")
        es(Quieter, "^(?:habla |hable )?(?:mas (?:bajo|quedo|bajito|quedito)|menos volumen|baja(?:le)?(?: el| al)?(?: volumen)?)$")
        es(Repeat, "^(?:repite|repita|repitelo|repitalo|repetir|otra vez|que dijiste|que dijo|como|como dijo|como dices|que|mande|no (?:te |le )?(?:entendi|entiendo))$")
        es(Back, "^(?:(?:ir|ve|vete|vaya|vuelve|regresa|regresar|pagina|pantalla) )?(?:(?:para|hacia) )?atras$")
        es(Back, "^(?:regresa|regresar|regresate|vuelve|volver|(?:pantalla|pagina) anterior)$")
        es(Home, "^(?:inicio|(?:ir|ve|vaya|vuelve|regresa|regresar)(?: al?)?(?: inicio| casa| principio)?)$")
        es(WhatCanISay, "^(?:que (?:puedo|le puedo|te puedo) (?:decir|pedir)|que (?:puedes|puede|sabes) hacer|que le digo|que digo|no se que hacer|que hago|me puedes ayudar|me puede ayudar|puedes ayudarme|puede ayudarme|no entiendo nada|no le entiendo a esto|comandos|que puedo hacer|ayuda(?:me)? con (?:el telefono|esto|la tableta)|ayudeme con (?:el telefono|esto|la tableta)|como funciona(?: esto)?|no se que decir)$")
        es(Cancel, "^no (?:cancela|cancelalo|olvidalo|olvidelo|dejalo|dejelo|nada|ya no)$|^(?:cancela|cancelar|cancele|cancelalo|olvidalo|olvidelo|para|pare|detente|dejalo|dejelo|nada|ya no|callate|silencio|dejalo asi|ningun[oa]|ninguno de (?:ellos|esos))$")
        es(Yes, "^(?:si|claro|claro que si|correcto|esta bien|eso es|eso|asi es|asi esta bien|mandalo|mandelo|mandaselo|envialo|envielo|(?:esta|asi) muy bien|esta perfecto|perfecto|orale|sale|va|bueno si|asi mero|dale|andale|por supuesto|si si|si mandalo|si mandelo|si senor|si senorita|esa|ese)$")
        es(No, "^(?:no|no no|no gracias|incorrecto|asi no|no es|asi no es|no era eso|eso no|asi no era|borralo|borrelo|no lo mandes|no lo mande)$")
        es(Thanks, "^(?:muchas |muchisimas |mil )?gracias(?: .{1,12})?$|^(?:muy bien|que bueno|que dios te bendiga|dios te bendiga)$")
        es(HowAreYou, "^(?:como (?:estas|esta|te va|amaneciste)|que tal)(?: hoy)?$")
        es(Hello, "^(?:hola|buenos dias|buenas tardes|buenas noches|buenas|me (?:oyes|escuchas)|estas ahi|no veo(?: nada)?)$")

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
        en(Louder, "^(?:speak )?(?:louder|volume up|turn (?:it|the volume) up|turn up the volume|i cant hear(?: you)?)$")
        en(Quieter, "^(?:speak )?(?:quieter|softer|volume down|turn (?:it|the volume) down|turn down the volume)$")
        en(Repeat, "^(?:repeat|repeat that|say (?:it|that) again|again|what did you say|i didnt understand)$")
        en(Back, "^(?:go |take me )?back(?: one)?$")
        en(Home, "^(?:go )?home$")
        en(WhatCanISay, "^what can (?:i say|you do)$")
        en(Cancel, "^(?:no )?(?:cancel|cancel it|stop|never mind|nevermind|forget it)$")
        en(Yes, "^(?:yes|yeah|yep|sure|ok|okay|correct|thats right|send it|yes send it)$")
        en(No, "^(?:nope|wrong|dont send it|no thank you|no thanks)$")
        en(Thanks, "^thank(?:s| you)(?: very much| so much)?$")
        en(HowAreYou, "^how are you(?: today)?$")
        en(Hello, "^(?:hi|good (?:morning|afternoon|evening|night)|are you there)$")

        es(ImFine, "^(?:(?:ya )?estoy (?:muy )?bien|no necesito ayuda|no me paso nada|(?:ya )?no me siento mal|no me cai|no pasa nada|todo bien|ya paso)$")
        en(ImFine, "^(?:im (?:fine|okay|ok|all right)|i dont need help)$")
        es(MyNumber, "^(?:cual es|dime|digame) mi (?:numero|telefono)(?: de telefono)?$")
        en(MyNumber, "^(?:whats|what is) my (?:phone )?number$")
        es(BiggerText, "^$ES_ASK(?:.* )?(?:(?:letra|letras) (?:mas )?grandes?|(?:mas )?grandes? (?:la letra|las letras))$|^no (?:veo|alcanzo a ver)(?: bien)? (?:la pantalla|las letras|la letra)$")
        en(BiggerText, "^$EN_ASK(?:make the )?(?:text|letters) bigger$")
        es(StopPlaying, "^(?:pausa|pausala|ponle pausa|(?:para|pare|parale|quita|quitale|quite|apaga|apague|apagale|deten|callale)(?: a)?(?: la| el| esa| ese)? (?:musica|cancion|video|radio|novela|programa))$")
        en(StopPlaying, "^(?:pause|(?:stop|turn off) (?:the )?(?:music|song|video|radio))$")
        es(ShowReminders, "^(?:$ES_ASK(?:ver |dime |digame |leeme |cuales son )?(?:mis|los) recordatorios|que tengo (?:que hacer |pendiente )?(?:hoy|manana)|tengo (?:algo|alguna cita|cita)(?: pendiente)?(?: para)? (?:hoy|manana)|$ES_ASK(?:quita|quitame|quite|borra|borrame|cancela|apaga)(?: la| el| los| mi| mis| las)? (?:alarmas?|recordatorios?|despertador))$")
        en(ShowReminders, "^(?:$EN_ASK(?:show )?my reminders|what do i have (?:today|tomorrow)|(?:cancel|delete|turn off) (?:the |my )?(?:alarm|reminder)s?)$")
        es(Dont, "^(?:ya )?no (?:(?:me|le|les|lo|la|quiero|necesito|vayas|a|hay|que) )*(?:llam|marqu|marc|habl|mand|escrib|envi|dig|abr|pong)\\w*(?: .+)?$")
        en(Dont, "^(?:dont|do not|i dont want to) (?:call|text|send|write|tell|open|play)\\b.*$")

        // Company.
        es(Lonely, "^(?:me siento|estoy) (?:muy |bien |tan )?(?:sola|solo|solita|solito|triste|aburrida|aburrido|asustada|asustado|preocupada|preocupado)$|^tengo (?:mucho |mucha )?(?:miedo|hambre|sed|frio|sueno|calor)$|^no puedo dormir$")
        es(Joke, "^$ES_ASK(?:cuentame|cuenteme|dime|digame|contar|contarme) (?:un|otro) chiste$")
        es(WhoAreYou, "^(?:quien eres(?: tu)?|quien es usted|como te llamas|como se llama usted|cual es tu nombre|tu quien eres)$")
        es(Love, "^(?:te quiero(?: mucho)?|te amo|eres muy (?:buena|bueno|amable|lista|listo))$")
        es(GoodNight, "^(?:que descanses|que descanse|hasta manana|buenas noches (?:hasta manana|que descanses|que descanse)|ya me voy a dormir|me voy a dormir|hasta luego)$")
        en(Lonely, "^(?:im|i am|i feel) (?:so |very )?(?:lonely|sad|bored)$")
        en(Joke, "^$EN_ASK(?:tell me) (?:a|another) joke$")
        en(WhoAreYou, "^(?:who are you|whats your name|what is your name)$")
        en(Love, "^i love you$")
        en(GoodNight, "^(?:im going to (?:bed|sleep)|see you tomorrow|sleep well)$")

        // People, beyond calling them.
        es(WhoIsIt, "^(?:quien es|quien (?:esta )?(?:llama|llamando|habla|hablando)|quien me (?:llama|habla|esta llamando|esta hablando)|dime quien es|digame quien es)$")
        en(WhoIsIt, "^(?:who is it|whos calling|who is calling|whos that)$")
        es("^(?:cual es|dime|digame|dame|deme|no me se|no se)(?: el)? (?:numero|telefono)(?: de telefono)? (?:de|del) (?<who>.+)$") { w, m -> AskNumber(w.group(m, "who")) }
        en("^(?:what is|whats|give me|tell me) (?:the )?(?:phone )?number (?:of|for) (?<who>.+)$") { w, m -> AskNumber(w.group(m, "who")) }
        es("^$ES_ASK(?:agrega|agregar|agregue|agregame|guarda|guardar|guarde|guardame|registra)(?: (?:el|un|como))?(?: nuevo)?(?: (?:numero|telefono|contacto))?(?: (?:a|al|de|del))? (?!que\\b)(?<who>.+)$") { w, m -> AddPerson(w.group(m, "who")) }
        en("^$EN_ASK(?:add|save)(?: (?:a|the))?(?: new)?(?: (?:number|contact|person))?(?: (?:of|for))? (?!that\\b)(?<who>.+)$") { w, m -> AddPerson(w.group(m, "who")) }
        es(TakePhoto, "^$ES_ASK(?:toma|tomar|tome|tomame|tomeme|tomarme|saca|sacar|sacame)(?: (?:una|la|otra))? (?:foto|fotografia|selfie)$")
        en(TakePhoto, "^$EN_ASK(?:take)(?: (?:a|my|another))? (?:photo|picture|selfie)$")

        esFree("^$ES_ASK(?:abre|abreme|abrir|abra|pon) (?:youtube|you tube|yutub|yutube) (?:y )?(?:pon|ponme|busca|buscame|pongame|busqueme)(?: a)? (?<what>.+)$") { w, m -> Play(w.group(m, "what")) }
        esFree("^$ES_ASK(?:cuentame|cuenteme|leeme|rezame|reza|rezar|canta|cantame) (?<what>(?:un|una|el|la) .+)$") { w, m -> Play(w.group(m, "what")) }

        // Things to listen to or watch. Dialog opens an app instead when there is one by that name.
        esFree("^$ES_ASK(?:pon|ponme|pongame|poner|ponerme|busca|buscame|busqueme|ver|oir|escuchar|tocame|reproduce)(?: a ver)? (?<what>(?:\\w+ ){0,3}$ES_MEDIA(?: .+)?)$") { w, m -> Play(w.group(m, "what")) }
        esFree("^$ES_ASK(?:oir|escuchar|tocame|reproduce) (?<what>.+)$") { w, m -> Play(w.group(m, "what")) }
        enFree("^$EN_ASK(?:play|put on|watch|listen to|hear) (?<what>(?:\\w+ ){0,3}(?:music|songs?|news|mass|rosary|movies?|radio|videos?|soap opera|game)(?: .+)?)$") { w, m -> Play(w.group(m, "what")) }
        enFree("^$EN_ASK(?:play|listen to) (?<what>.+)$") { w, m -> Play(w.group(m, "what")) }

        // Apps come last, so "pon la luz" and "ver a María" keep their own meaning.
        es(ShowApps, "^$ES_ASK(?:(?:abre|abrir|abra|abreme|abrame|ver|muestra|muestrame|muestreme|ensename|enseneme|dime|digame) )?(?:(?:las|mis|todas|otras|que) )*(?:aplicaciones|apps|programas)(?: (?:tengo|hay))?$")
        en(ShowApps, "^$EN_ASK(?:(?:open|show me|show|see) )?(?:(?:the|my|all|other|what|which) )*apps(?: do i have)?$")
        es("^$ES_ASK(?:abre|abrir|abra|abras|abreme|abrame|abrirme|abremelo)(?: (?<app>.+))?$") { w, m -> Open(w.group(m, "app")) }
        en("^$EN_ASK(?:open|open up|launch)(?: (?<app>.+))?$") { w, m -> Open(w.group(m, "app")) }
        es("^$ES_ASK(?:pon|ponme|pongame|poner|inicia|usar|ver|ir a|ve a|vaya a|entrar a|entra a|entre a|metete a|muestrame|muestreme|ensename|enseneme) (?<app>.+)$") { w, m ->
            Open(w.group(m, "app"), loose = true)
        }
        // Questions about the world.
        esFree("^$ES_ASK(?:busca|buscame|busqueme|investiga|investigame|averigua) (?<q>.+)$") { w, m -> Ask(w.group(m, "q")) }
        esFree("^(?<q>(?:(?:sabes|dime|digame|me puedes decir|me dices) )?(?:como se (?:hace|hacen|dice|escribe|prepara|cocina|quita|usa)|cuanto (?:es|son|cuesta|vale|mide|pesa|dura|falta)|cuantos|cuantas|que (?:es|son|significa|quiere decir|paso con|santo)|quien (?:es|fue|era|gano|invento|canta)|cuando (?:es|fue|son|empieza|cae)|(?:en )?donde (?:queda|esta|hay|venden)|por que|para que sirven?|cual es|a que hora (?:abren?|cierran?|empieza|juega|pasan)|es buen[oa]|puedo (?:comer|tomar)|cuentame de|platicame de|hablame de|explicame) .+)$") { w, m -> Ask(w.group(m, "q")) }
        enFree("^$EN_ASK(?:look up|search for|search|find out) (?<q>.+)$") { w, m -> Ask(w.group(m, "q")) }
        enFree("^(?<q>(?:how (?:do|to|much|many|old|far|long)|what (?:is|are|does|happened)|who (?:is|was|won|sings)|when (?:is|was|does)|where (?:is|are|can)|why|is it|can i (?:eat|take)|tell me about) .+)$") { w, m -> Ask(w.group(m, "q")) }
        en("^$EN_ASK(?:start|play|put on|go to|show me|show|see|watch|use) (?<app>.+)$") { w, m -> Open(w.group(m, "app"), loose = true) }
    }

    /** Marks a reminder that is an alarm clock rather than something to do. */
    const val WAKE = "despertar"

    /** Polite or hesitant words around a command, which never change its meaning. */
    private val before = setOf("oye", "oiga", "mira", "mire", "este", "eh", "ay", "ah", "pues", "bueno", "ok", "hola", "hey", "please",
        "porfavor", "porfa", "um", "uh", "telefono", "facil", "entonces", "andale", "orale", "jarvis", "mijo", "mija", "mijito", "mijita")
    private val beforePairs = setOf("por favor", "a ver", "buenos dias", "buenas tardes", "buenas noches", "dios mio", "es que", "fijate que", "fijese que")
    private val beforeTriples = setOf("a ver si", "para ver si")
    private val after = setOf("porfavor", "porfa", "gracias", "please", "ahora", "ahorita", "now", "thanks", "mijo", "mija", "mijito", "mijita", "rapido", "ya", "pues", "oye", "tantito", "poquito", "bonito", "jarvis")
    private val afterPairs = setOf("por favor", "hace rato", "si puedes", "si puede", "de favor", "hace ratito")
    private val fillers = setOf("eh", "este", "um", "uh", "mmm", "em")

    fun trimStart(said: Words): Words {
        var list = said.list
        while (list.size > 1) {
            list = when {
                list.size > 3 && "${list[0].key} ${list[1].key} ${list[2].key}" in beforeTriples -> list.drop(3)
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
                list.size > 2 && "${list[list.size - 2].key} ${list.last().key}" in afterPairs -> list.dropLast(2)
                else -> break
            }
        }
        return Words(list)
    }

    /** Spellings the recogniser gives for words it did not quite catch. */
    private val misheard = mapOf("yama" to "llama", "yamar" to "llamar", "yamame" to "llamame", "yamale" to "llamale")

    /** Without hesitations and stuttered words: "llama eh llama a María". Names may really repeat: José José. */
    private fun smooth(said: Words): Words {
        val out = mutableListOf<Word>()
        said.list.filter { it.key !in fillers }.map { misheard[it.key]?.let { k -> Word(k, k) } ?: it }.forEach { if (out.lastOrNull()?.key != it.key || it.key[0].isDigit() || it.key in digitWords || it.raw[0].isUpperCase()) out += it }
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
