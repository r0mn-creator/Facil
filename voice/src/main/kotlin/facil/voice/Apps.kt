package facil.voice

/** An app she can open. [id] is its package name, or the launcher's own name for one of its screens. */
data class App(val id: String, val name: String, val aliases: List<String> = emptyList()) {
    /** A screen of the launcher, not a package. */
    val own get() = '.' !in id
}

class Apps(val all: List<App>) {

    /** [sure] is false when the name was only close, so the launcher asks before opening. */
    data class Found(val apps: List<App>, val sure: Boolean)

    /** Looks for a whole name first, then what people call it, then part of the name, then a near miss. */
    fun find(said: Words): Found {
        val words = said.list.map { it.key }.filter { it !in skip }
        if (words.isEmpty()) return Found(emptyList(), false)
        val heard = joined(words)

        fun those(test: (App) -> Boolean) = all.filter(test).takeIf { it.isNotEmpty() }
            // The launcher's own camera, photos and settings come before others of the same name.
            ?.let { some -> some.filter { it.own }.takeIf { it.size == 1 } ?: some }
        those { app -> labels(app).any { joined(it) == heard } }?.let { return Found(it, true) }
        those { app -> nicknames[app.id].orEmpty().any { joined(split(it)) == heard } }?.let { return Found(it, true) }
        those { app -> labels(app).any { it.containsAll(words) } }?.let { return Found(it, true) }
        everyday.find { words.singleOrNull() in it }?.let { same -> those { app -> labels(app).any { l -> l.any(same::contains) } } }?.let { return Found(it, true) }

        // "Google Maps" is often just "Maps" on the phone.
        if (words.size > 1 && words[0] == "google") find(said.drop(said.list.indexOfFirst { it.key == "google" } + 1)).let { if (it.sure) return it }

        val near = all.map { app -> app to (labels(app) + nicknames[app.id].orEmpty().map(::split)).minOf { miss(joined(it), heard) } }
            .filter { it.second < TOO_FAR }
        val best = near.minOfOrNull { it.second }
        return Found(near.filter { it.second == best }.map { it.first }, false)
    }

    private fun labels(app: App) = (listOf(app.name) + app.aliases).map(::split)

    private fun split(label: String) = label.split(' ').map(::fold).filter { it.isNotEmpty() && it !in skip }

    /** Without spaces, since "YouTube" is often heard as "you tube". */
    private fun joined(words: List<String>) = sound(words.joinToString(""))

    private fun miss(label: String, heard: String): Int {
        val d = distance(label, heard)
        return if (d <= (if (label.length <= 4) 0 else if (label.length <= 7) 1 else 2)) d else TOO_FAR
    }

    companion object {
        /** Lower is more widely used. */
        fun rank(id: String) = nicknames.keys.indexOf(id).let { if (it < 0) nicknames.size else it }

        private const val TOO_FAR = 99
        private val skip = setOf("a", "al", "de", "del", "el", "la", "los", "las", "mi", "mis", "un", "una", "app", "aplicacion", "programa",
            "my", "the", "to")

        /**
         * What people call well-known apps, whatever the app calls itself, and how a Spanish or an English ear spells it.
         * Any other app is still found by its own name. Only apps that are on the phone are ever offered.
         * The most used come first, and are listed first until she has her own favourites.
         */
        private val nicknames = linkedMapOf(
            "com.google.android.youtube" to listOf("yutub", "yutube", "yutu", "yo tube", "yo tuve", "you too", "youtu", "videos", "ver videos"),
            "com.whatsapp" to listOf("wasap", "guasap", "whats", "wats", "what's up"),
            "com.facebook.katana" to listOf("feis", "feisbuk", "face"),
            "com.facebook.lite" to listOf("facebook", "feis", "feisbuk", "face"),
            "com.facebook.orca" to listOf("mesenyer", "mesinyer", "facebook messenger"),
            "com.instagram.android" to listOf("insta", "instagran", "istagram"),
            "com.zhiliaoapp.musically" to listOf("tik tok", "tic tac", "tik toks"),
            "com.google.android.apps.photos" to listOf("fotos", "photos", "galeria", "gallery", "retratos"),
            "com.sec.android.gallery3d" to listOf("galeria", "gallery", "retratos"),
            "com.google.android.googlequicksearchbox" to listOf("google", "gugul", "gugel"),
            "com.android.chrome" to listOf("internet", "navegador", "browser", "google", "crom"),
            "com.sec.android.app.sbrowser" to listOf("internet", "navegador", "browser"),
            "org.mozilla.firefox" to listOf("internet", "navegador", "browser", "fairfox"),
            "com.google.android.apps.maps" to listOf("mapas", "mapa", "maps", "mats"),
            "com.waze" to listOf("weis", "wais", "gueis", "ways", "guase"),
            "com.google.android.gm" to listOf("correo", "email", "mail", "yimeil", "jimeil", "g mail"),
            "com.microsoft.office.outlook" to listOf("correo", "email", "mail", "autluk"),
            "com.yahoo.mobile.client.android.mail" to listOf("correo", "email", "mail", "yahoo", "yaju"),
            "com.netflix.mediaclient" to listOf("neflis", "netflis", "nesflis", "neflix"),
            "com.univision.prendetv" to listOf("vix", "vics", "univision", "bigs", "biks", "vie x", "by x"),
            "com.disney.disneyplus" to listOf("disney", "disney plus", "disni"),
            "com.amazon.avod.thirdpartyclient" to listOf("prime", "amazon prime", "praim", "praim video"),
            "com.hulu.plus" to listOf("julu", "hulu", "julo", "hulo", "holo"),
            "com.tubitv" to listOf("tubi", "tubi tv", "to be", "to by", "two by"),
            "tv.pluto.android" to listOf("pluto", "pluton"),
            "com.wbd.stream" to listOf("max", "hbo", "hache be o max", "ache veo max"),
            "com.peacocktv.peacockandroid" to listOf("peacock", "picoc"),
            "com.cbs.app" to listOf("paramount", "paramount plus", "paramaunt"),
            "com.roku.remote" to listOf("roku", "control de roku", "roco", "rok"),
            "com.spotify.music" to listOf("musica", "canciones", "music", "espotifai", "potifai"),
            "com.google.android.apps.youtube.music" to listOf("musica", "canciones", "music"),
            "com.amazon.mp3" to listOf("musica", "canciones", "music"),
            "com.pandora.android" to listOf("musica", "canciones", "music", "pandora"),
            "com.amazon.mShop.android.shopping" to listOf("amazon", "amason", "amazonas"),
            "com.walmart.android" to listOf("walmar", "gualmar", "gualmart", "wolmart"),
            "com.target.ui" to listOf("target", "targuet"),
            "com.einnovation.temu" to listOf("temu", "timu", "temo", "tamo", "tamu"),
            "com.ebay.mobile" to listOf("ibei", "e bay"),
            "com.mercadolibre" to listOf("mercado"),
            "com.ubercab" to listOf("uber", "iuber"),
            "com.ubercab.eats" to listOf("uber its", "uber comida"),
            "me.lyft.android" to listOf("lift"),
            "com.dd.doordash" to listOf("dor dash", "dordas"),
            "com.google.android.apps.tachyon" to listOf("meet", "mit", "duo", "google duo", "met", "mete"),
            "us.zoom.videomeetings" to listOf("zoom", "sum", "soon"),
            "org.telegram.messenger" to listOf("telegrama", "telegran"),
            "com.snapchat.android" to listOf("snap", "esnapchat"),
            "com.twitter.android" to listOf("twitter", "tuiter", "equis"),
            "com.pinterest" to listOf("pinteres"),
            "com.openai.chatgpt" to listOf("chat", "chat yipiti", "chat gepete", "chachipiti", "chaque te te"),
            "com.google.android.apps.bard" to listOf("geminis", "yeminai", "gemini"),
            "com.google.android.apps.translate" to listOf("traductor", "translator", "translate"),
            "com.google.android.calendar" to listOf("agenda"),
            "com.android.vending" to listOf("play store", "tienda", "plei stor", "store"),
            "com.paypal.android.p2pmobile" to listOf("peipal", "pei pal"),
            "com.squareup.cash" to listOf("cash", "cachap", "cash up", "cas up"),
            "com.venmo" to listOf("venmo"),
            "com.chase.sig.android" to listOf("banco", "bank", "chase", "cheis", "chase bank"),
            "com.infonow.bofa" to listOf("banco", "bank", "bank of america", "banco de america"),
            "com.wf.wellsfargomobile" to listOf("banco", "bank", "wells fargo", "wels fargo", "guels fargo", "pues fargo"),
            "com.westernunion.android.mtapp" to listOf("western union", "western", "wester union", "guester union", "vuestra union"),
            "com.remitly.androidapp" to listOf("remitli", "mitli", "remidli"),
            "com.cvs.launchers.cvs" to listOf("farmacia", "pharmacy", "cvs", "ce ve ese", "si vi es"),
            "com.usablenet.mobile.walgreen" to listOf("farmacia", "pharmacy", "walgreen", "gualgrins", "gualbrens"),
            "epic.mychart.android" to listOf("my chart", "mai chart"),
            "com.sirma.mobile.bible.android" to listOf("biblia", "bible"),
            "com.king.candycrushsaga" to listOf("candy", "candy crush", "candi croch"),
            "com.amazon.dee.app" to listOf("alexa", "alecsa"),
        )

        /** What every phone has, under a name that depends on its maker and language. */
        private val everyday = listOf("reloj clock", "calculadora calculator", "calendario calendar", "contactos contacts", "archivos files",
            "notas notes", "grabadora recorder", "galeria gallery", "correo email", "tienda store", "salud health", "juegos games")
            .map { it.split(' ') }
    }
}
