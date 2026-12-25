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

    private companion object {
        const val TOO_FAR = 99
        val skip = setOf("a", "al", "de", "del", "el", "la", "los", "las", "mi", "mis", "un", "una", "app", "aplicacion", "programa",
            "my", "the", "to")

        /** What people call well-known apps, whatever the app calls itself. */
        val nicknames = mapOf(
            "com.google.android.youtube" to listOf("yutub", "yutube", "yutu", "yo tube", "yo tuve", "you too", "youtu", "videos", "ver videos"),
            "com.whatsapp" to listOf("wasap", "guasap", "whats", "wats"),
            "com.facebook.katana" to listOf("feis", "feisbuk", "face"),
            "com.google.android.apps.photos" to listOf("fotos", "photos", "galeria", "gallery", "retratos"),
            "com.android.chrome" to listOf("internet", "navegador", "browser", "google"),
            "com.google.android.apps.maps" to listOf("mapas", "mapa", "maps"),
            "com.spotify.music" to listOf("musica", "canciones", "music"),
            "com.google.android.apps.youtube.music" to listOf("musica", "canciones", "music"),
        )
    }
}
