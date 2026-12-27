package facil.app

import android.content.Context
import facil.voice.Lang
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Something to be reminded of. [day] is null when it is every day. */
data class Med(val id: Int, val name: String, val time: LocalTime, val day: LocalDate? = null, val takenOn: LocalDate? = null) {
    fun taken(today: LocalDate = LocalDate.now()) = takenOn != null && (day != null || takenOn == today)

    fun next(from: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        if (day != null) return day.atTime(time).takeIf { it > from && takenOn == null }
        val today = from.toLocalDate().atTime(time)
        return if (today > from && takenOn != from.toLocalDate()) today else today.plusDays(1)
    }
}

enum class Look { YELLOW, WHITE, CREAM }
enum class HomeStyle { LIST, SQUARES, FAMILY }

/** What Fácil remembers by itself. People and texts stay where Android keeps them. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("facil", Context.MODE_PRIVATE)

    /** Null until chosen on the first run. */
    var lang: Lang?
        get() = p.getString("lang", null)?.let(Lang::valueOf)
        set(v) = p.edit().putString("lang", v?.name).apply()
    var ready by Flag("ready", false)
    /** How far the setup got: Android restarts the app when it becomes the home app, in the middle of it. */
    var stage: Stage
        get() = runCatching { Stage.valueOf(p.getString("stage", null)!!) }.getOrDefault(Stage.VOICE)
        set(v) = p.edit().putString("stage", v.name).apply()
    /** The voices may come over the phone's own internet, which can cost money. */
    var mobile by Flag("mobile", false)
    /** The contact id of who Help calls first. */
    var first: String
        get() = p.getString("first", "")!!
        set(v) = p.edit().putString("first", v).apply()
    /** The keyboard says each word once it is typed. */
    var echo by Flag("echo", true)
    var look: Look
        get() = Look.valueOf(p.getString("look", "YELLOW")!!)
        set(v) = p.edit().putString("look", v.name).apply()
    var style: HomeStyle
        get() = HomeStyle.valueOf(p.getString("style", "LIST")!!)
        set(v) = p.edit().putString("style", v.name).apply()
    var rate: Float
        get() = p.getFloat("rate", .85f)
        set(v) = p.edit().putFloat("rate", v).apply()

    var meds: List<Med>
        get() = JSONArray(p.getString("meds", "[]")).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                fun day(k: String) = o.optString(k).takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
                Med(o.getInt("id"), o.getString("name"), LocalTime.parse(o.getString("time")), day("day"), day("taken"))
            }
        }
        set(v) = p.edit().putString("meds", JSONArray(v.map {
            JSONObject().put("id", it.id).put("name", it.name).put("time", it.time.toString())
                .put("day", it.day?.toString() ?: "").put("taken", it.takenOn?.toString() ?: "")
        }).toString()).apply()

    /** What she calls someone: "mi hija, Mari". By contact id. */
    fun aliases(id: String) = p.getString("aka:$id", "")!!
    fun setAliases(id: String, v: String) = p.edit().putString("aka:$id", v.trim()).apply()

    /** Texts up to this moment have been read, by conversation. */
    fun readUpTo(key: String) = p.getLong("read:$key", 0)
    fun setReadUpTo(key: String, v: Long) = p.edit().putLong("read:$key", v).apply()

    /** Missed calls before this moment no longer matter. */
    var missedSeen: Long
        get() = p.getLong("missed", 0)
        set(v) = p.edit().putLong("missed", v).apply()

    fun timesOpened(app: String) = p.getInt("app:$app", 0)
    fun opened(app: String) = p.edit().putInt("app:$app", timesOpened(app) + 1).apply()

    private inner class Flag(val key: String, val default: Boolean) {
        operator fun getValue(o: Any?, k: Any?) = p.getBoolean(key, default)
        operator fun setValue(o: Any?, k: Any?, v: Boolean) = p.edit().putBoolean(key, v).apply()
    }
}
