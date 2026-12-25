package facil.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.provider.MediaStore
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import facil.voice.App
import facil.voice.Lang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** What Fácil asks of the phone and the internet: where she is, the weather, the apps, the pictures. */
class World(private val context: Context) {

    /** A place not older than a few minutes if there is one, or a new one if it comes soon enough. */
    @SuppressLint("MissingPermission")
    suspend fun where(wait: Long = 8000): Location? {
        if (!context.may(ACCESS_COARSE_LOCATION)) return null
        val lm = context.getSystemService(LocationManager::class.java)
        val on = lm.getProviders(true)
        val known = on.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 5 * 60_000) return known
        return withTimeoutOrNull(wait) {
            suspendCancellableCoroutine<Location?> { c ->
                val l = android.location.LocationListener { if (c.isActive) c.resume(it) }
                c.invokeOnCancellation { lm.removeUpdates(l) }
                for (p in on.filter { it != LocationManager.PASSIVE_PROVIDER })
                    runCatching { @Suppress("DEPRECATION") lm.requestSingleUpdate(p, l, Looper.getMainLooper()) }
            }
        } ?: known
    }

    @Suppress("DEPRECATION")
    suspend fun address(lang: Lang): String? {
        val at = where() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                Geocoder(context, if (lang == Lang.ES) Locale("es") else Locale.ENGLISH).getFromLocation(at.latitude, at.longitude, 1)?.firstOrNull()?.getAddressLine(0)
            }.getOrNull()
        }
    }

    /** From Open-Meteo, which needs no account. It is told roughly where she is, to about a kilometre. */
    suspend fun weather(s: Strings): String? {
        val at = where() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val f = Locale.getDefault().country == "US"
                val o = fetch("https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f".format(Locale.US, at.latitude, at.longitude) +
                    "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                    "&forecast_days=1&timezone=auto" + if (f) "&temperature_unit=fahrenheit" else "")
                val d = o.getJSONObject("daily")
                fun day(k: String) = d.getJSONArray(k).optDouble(0, 0.0).roundToInt()
                val now = o.getJSONObject("current")
                s.weather(now.getDouble("temperature_2m").roundToInt(), sky(now.getInt("weather_code"), s),
                    day("temperature_2m_max"), day("temperature_2m_min"), day("precipitation_probability_max"))
            }.getOrNull()
        }
    }

    /** The title and first sentences of the Wikipedia page that best fits [topic]. */
    suspend fun encyclopedia(topic: String, l: Lang): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val o = fetch("https://${if (l == Lang.ES) "es" else "en"}.wikipedia.org/w/api.php?action=query&generator=search&gsrlimit=1&prop=extracts" +
                "&exintro=1&explaintext=1&exsentences=2&format=json&formatversion=2&gsrsearch=" + Uri.encode(topic))
            val page = o.getJSONObject("query").getJSONArray("pages").getJSONObject(0)
            // Dates and spellings in brackets are for the eye; read aloud they only get in the way.
            val text = page.getString("extract").replace(Regex("\\s*\\([^()]*\\)"), "").replace("\u200b", "").trim()
                .lineSequence().first().split(Regex("(?<=[.!?»])\\s+(?=\\p{Lu})")).let { s -> if (s[0].length > 200) s[0] else s.take(2).joinToString(" ") }
            (page.getString("title") to text).takeIf { text.isNotEmpty() }
        }.getOrNull()
    }

    private fun fetch(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Facil/${BuildConfig.VERSION_NAME} (https://github.com/r0mn-creator/Facil)")
        return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
    }

    private fun sky(code: Int, s: Strings) = when (code) {
        0, 1 -> s.pick("cielo despejado", "clear sky")
        2 -> s.pick("algunas nubes", "some clouds")
        3 -> s.pick("nublado", "cloudy")
        45, 48 -> s.pick("con niebla", "foggy")
        in 71..77, 85, 86 -> s.pick("con nieve", "snowing")
        in 95..99 -> s.pick("con tormenta", "stormy")
        else -> s.pick("con lluvia", "rainy")
    }

    /** Everything that can be opened, Fácil's own screens first. */
    suspend fun apps(s: Strings, store: Store): List<App> = withContext(Dispatchers.IO) {
        val own = listOf(
            App("photos", s.photos, listOf("Fotos", "Photos", "Pictures", "Imágenes")),
            App("camera", s.pick("Cámara", "Camera"), listOf("Cámara", "Camera")),
            App("light", s.light, listOf("Linterna", "Flashlight")),
            App("weather", s.weather, listOf("Clima", "Tiempo", "Weather")),
            App("settings", s.set, listOf("Ajustes", "Configuración", "Settings")),
        )
        val pm = context.packageManager
        val found = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }.filter { it.activityInfo.packageName != context.packageName }
            .map {
                val id = it.activityInfo.packageName
                App(id, if (id == "com.android.settings") s.phoneSet else it.loadLabel(pm).toString())
            }
        val first = listOf("com.google.android.youtube", "com.whatsapp", "com.facebook.katana")
        (found + own).sortedWith(compareByDescending<App> { store.timesOpened(it.id) }
            .thenBy { first.indexOf(it.id).let { i -> if (i < 0) if (!it.own) 9 else 3 else i } }.thenBy { it.name.lowercase() })
    }

    /** Newest first. */
    suspend fun photos(): List<Uri> = withContext(Dispatchers.IO) {
        val all = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val out = ArrayList<Uri>()
        runCatching {
            context.contentResolver.query(all, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use {
                while (it.moveToNext() && out.size < 500) out += ContentUris.withAppendedId(all, it.getLong(0))
            }
        }
        out
    }
}
