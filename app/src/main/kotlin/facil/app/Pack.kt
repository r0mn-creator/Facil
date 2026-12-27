package facil.app

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The voices and ears that live on the phone. Fetched once, on the first run; after that nothing
 * she says leaves the phone, and it works without internet.
 */
class Pack(private val context: Context, private val scope: CoroutineScope) {
    enum class Part(val kind: String, val dir: String, val size: Long, val sha: String) {
        SAY_ES("tts-models", "vits-piper-es_MX-claude-high-int8", 21216685, "0f9fc9c07d2e17bdc0f5f33a657addae92085da85704cb86a861e59d32f3bbfa"),
        SAY_EN("tts-models", "vits-piper-en_US-amy-medium-int8", 21028122, "bd23c0aa629eb3719448582f45ede49e8fa6a679061fed5eab16a6a6fd8e7e82"),
        HEAR_ES("asr-models", "sherpa-onnx-nemo-fast-conformer-ctc-es-1424-int8", 103489263, "75053ea480a95eb9df7831cf085e016dbde34fb99d017a85faec964bef395b6f"),
        HEAR_BOTH("asr-models", "sherpa-onnx-nemo-fast-conformer-ctc-en-de-es-fr-14288-int8", 102875642, "ea7434ecff117272a70b8a60b70cfc2f04b9b07553aa0ecb91065b69c7b91ec5"),
        /** Makes half the mistakes of the others, and is far bigger. Everything works without it. */
        HEAR_BEST("asr-models", "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8", 488140948, "45894326b0394a80b928be7f80dad937e94275acd0ebbd8de356c95f4d539f9d"),
    }

    private val root = File(context.filesDir, "speech")
    private var job: Job? = null

    /** From 0 to 1 while fetching, and null when there is nothing going on. */
    val progress = MutableStateFlow<Float?>(null)

    fun dir(p: Part) = File(root, p.dir)
    fun has(p: Part) = dir(p).isDirectory
    private val needed = Part.entries - Part.HEAR_BEST
    val complete get() = needed.all(::has)
    private val room get() = context.filesDir.usableSpace > 700_000_000
    /** The voices are missing and there is nowhere to put them. */
    val full get() = !complete && progress.value == null && !room
    /** Really on the internet, not only joined to a Wi-Fi that still wants something. */
    val online get() = context.getSystemService(ConnectivityManager::class.java).run {
        getNetworkCapabilities(activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }
    val metered get() = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    /** [ready] is called as each part arrives. Picks up where it left off. */
    fun fetch(ready: (Part) -> Unit) {
        if (complete || job?.isActive == true || !room) return
        job = scope.launch(Dispatchers.IO) {
            val total = needed.sumOf { it.size }.toFloat()
            var before = 0L
            for (p in needed) {
                if (!has(p)) {
                    progress.value = before / total
                    var tries = 0
                    while (runCatching { fetch(p) { progress.value = (before + it) / total } }.isFailure) {
                        if (++tries == 5 || !online) { progress.value = null; return@launch }
                        delay(3000L * tries)
                    }
                    ready(p)
                }
                before += p.size
            }
            progress.value = null
            better(ready)
        }
    }

    /** Brings the big ear without a word, once the rest is here, if this phone has the room and is on Wi-Fi. */
    fun improve(ready: (Part) -> Unit) {
        if (!complete || job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { better(ready) }
    }

    private fun better(ready: (Part) -> Unit) {
        val p = Part.HEAR_BEST
        val bad = File(root, "${p.dir}.bad")
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem
        if (has(p) || bad.exists() || metered || memory < 7_000_000_000 || context.filesDir.usableSpace < 2_000_000_000) return
        try {
            fetch(p) {}
            ready(p)
        } catch (_: Damaged) {
            // Too big to bring over and over.
            bad.createNewFile()
        } catch (_: IOException) {}
    }

    private class Damaged : IOException("damaged")

    private fun fetch(p: Part, at: (Long) -> Unit) {
        root.mkdirs()
        val file = File(root, "${p.dir}.part")
        if (file.length() > p.size) file.delete()
        if (file.length() < p.size) {
            val c = URL("https://github.com/k2-fsa/sherpa-onnx/releases/download/${p.kind}/${p.dir}.tar.bz2").openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            val from = file.length()
            if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
            val more = c.responseCode == HttpURLConnection.HTTP_PARTIAL
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            var got = if (more) from else 0
            c.inputStream.use { i ->
                java.io.FileOutputStream(file, more).use { o ->
                    val b = ByteArray(1 shl 16)
                    while (true) {
                        val n = i.read(b)
                        if (n < 0) break
                        o.write(b, 0, n)
                        got += n
                        at(got)
                    }
                }
            }
        }
        if (sha(file) != p.sha) { file.delete(); throw Damaged() }
        unpack(file, p)
        file.delete()
    }

    private fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    /** Into a side folder first, so a half-unpacked part is never taken for a whole one. */
    private fun unpack(file: File, p: Part) {
        val side = File(root, "new").apply { deleteRecursively(); mkdirs() }
        TarArchiveInputStream(BZip2CompressorInputStream(file.inputStream().buffered(1 shl 16))).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val out = File(side, e.name)
                if (!out.canonicalPath.startsWith(side.canonicalPath + File.separator)) continue
                if (e.isDirectory || e.name.contains("test_wavs")) continue
                out.parentFile!!.mkdirs()
                out.outputStream().use { tar.copyTo(it) }
            }
        }
        if (!File(side, p.dir).renameTo(dir(p))) throw IOException("cannot move")
        side.deleteRecursively()
    }
}
