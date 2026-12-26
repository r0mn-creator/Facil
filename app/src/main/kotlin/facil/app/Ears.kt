package facil.app

import android.Manifest.permission.RECORD_AUDIO
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.util.Log
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import facil.voice.Lang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Listens for one sentence and gives back what it may have been, best guess first and an empty
 * list for silence. Uses the phone's own ears from [Pack], or Android's until those are there.
 *
 * Two of them listen at once, one that knows only Spanish and one that knows English too. The
 * first hears "Sí" and "Mari" far better, and [facil.voice.Dialog] picks whichever makes sense.
 * Phones with the room for it have a third, better than both at whole sentences.
 */
class Ears(private val context: Context, private val pack: Pack, private val scope: CoroutineScope) {
    private var job: Job? = null
    private var system: SpeechRecognizer? = null
    private val loading = Mutex()
    /** Set while a finger is on the keyboard's microphone. */
    @Volatile private var pressed = false
    private var models: List<OfflineRecognizer> = emptyList()
    private var best: OfflineRecognizer? = null
    private var growing: Job? = null
    private var leaving: Job? = null

    val listening = MutableStateFlow(false)
    /** How loud it is, from 0 to 1, so she can see that she is heard. */
    val level = MutableStateFlow(0f)

    private val own get() = pack.has(Pack.Part.HEAR_ES) && pack.has(Pack.Part.HEAR_BOTH)
    /** The keyboard is listening, wherever she is typing. */
    var held = false
        private set
    val can get() = context.may(RECORD_AUDIO) && (own || SpeechRecognizer.isRecognitionAvailable(context))

    suspend fun load() {
        leaving?.cancel()
        loading.withLock {
            if (own && models.isEmpty()) withContext(Dispatchers.IO) {
                models = listOf(Pack.Part.HEAR_ES, Pack.Part.HEAR_BOTH).map { recogniser(pack.dir(it)) }
            }
        }
        if (best == null && growing?.isActive != true && pack.has(Pack.Part.HEAR_BEST) && roomy()) growing = scope.launch { grow() }
    }

    /** The big ear takes seconds to load, so it joins in when it is ready and nobody waits for it. */
    private suspend fun grow() {
        val m = withContext(Dispatchers.IO) { runCatching { bigRecogniser(pack.dir(Pack.Part.HEAR_BEST)) }.getOrNull() } ?: return
        // The others may have been put away meanwhile.
        loading.withLock { if (models.isEmpty()) m.release() else best = m }
    }

    /** It needs over 1 GB. Without that to spare, Android would close other things, or this. */
    private fun roomy() = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem > 2_000_000_000

    /** She went somewhere else. Android never tells the home screen to give memory back, so the big ear goes by itself. */
    fun away() {
        leaving?.cancel()
        leaving = scope.launch {
            delay(60_000)
            if (!listening.value) loading.withLock { best?.release(); best = null }
        }
    }

    /** Gives the memory back while something else is in use. */
    fun unload() {
        if (listening.value) return
        scope.launch { loading.withLock { (models + listOfNotNull(best)).forEach { it.release() }; models = emptyList(); best = null } }
    }

    fun listen(lang: Lang, heard: (List<String>) -> Unit) {
        stop()
        if (!can) return heard(emptyList())
        listening.value = true
        if (own) job = scope.launch {
            val said = runCatching { load(); record()?.let { guess(it) } ?: emptyList() }.getOrDefault(emptyList())
            if (!isActive) return@launch
            listening.value = false
            heard(said)
        } else bySystem(lang, heard = heard)
    }

    /**
     * Listens for as long as she holds the button, however long she stops to think, until [release].
     * [soFar] gets the words as they come, and [heard] what it all was.
     */
    fun hold(lang: Lang, soFar: (String) -> Unit, heard: (List<String>) -> Unit) {
        stop()
        if (!can) return heard(emptyList())
        listening.value = true
        held = true
        pressed = true
        if (!own) return bySystem(lang, soFar) { held = false; heard(it) }
        job = scope.launch {
            val said = runCatching {
                val sound = Sound()
                val words = launch { load(); follow(sound, lang, soFar) }
                recordHeld(sound)
                listening.value = false
                words.cancelAndJoin()
                sound.all().takeIf(::spoken)?.let { load(); guess(it) } ?: emptyList()
            }.getOrDefault(emptyList())
            if (!isActive) return@launch
            held = false
            listening.value = false
            heard(said)
        }
    }

    fun release() {
        pressed = false
        system?.stopListening()
    }

    fun stop() {
        job?.cancel()
        job = null
        system?.destroy()
        system = null
        held = false
        pressed = false
        listening.value = false
        level.value = 0f
    }

    private suspend fun guess(audio: FloatArray): List<String> = loading.withLock {
        val began = System.nanoTime()
        coroutineScope {
            // Each ear listens twice, once with a moment of silence in front: short phrases come out
            // different, and what one hearing loses the other often gets.
            val late = FloatArray(RATE / 4) + audio
            val (spanish, both) = models
            (listOfNotNull(best?.let { it to audio }) + listOf(spanish to audio, both to late, spanish to late, both to audio)).map { (m, sound) ->
                async(Dispatchers.Default) { hear(m, sound) }
            }.awaitAll()
        }.filter { it.isNotEmpty() }.distinct().also {
            if (BuildConfig.DEBUG) Log.d("Facil", "%.1f s of speech in %d ms: %s".format(audio.size / RATE.toFloat(), (System.nanoTime() - began) / 1_000_000, it))
        }
    }

    /** Sound that is still coming in. */
    private class Sound {
        private var a = FloatArray(RATE * 10)
        var size = 0
            private set

        @Synchronized fun add(f: FloatArray) {
            if (size + f.size > a.size) a = a.copyOf(a.size * 2)
            f.copyInto(a, size)
            size += f.size
        }
        @Synchronized fun all() = a.copyOf(size)
    }

    /** Writes along while she talks. One ear is enough for that: it is all heard again at the end. */
    private suspend fun follow(sound: Sound, lang: Lang, soFar: (String) -> Unit) {
        var done = 0
        while (true) {
            delay(400)
            if (sound.size - done < RATE / 2) continue
            val audio = sound.all()
            done = audio.size
            val text = loading.withLock { withContext(Dispatchers.Default) { models.getOrNull(if (lang == Lang.ES) 0 else 1)?.let { hear(it, audio) } } }
            if (!text.isNullOrEmpty()) soFar(text)
        }
    }

    /** Until the button is let go and a moment more, since the finger is often faster than the last word. */
    @SuppressLint("MissingPermission")
    private suspend fun recordHeld(sound: Sound) = withContext(Dispatchers.IO) {
        val fake = recorded()
        val mic = if (fake == null) microphone() else null
        try {
            mic?.startRecording()
            val chunk = ShortArray(WINDOW)
            var left = (TAIL * RATE).toInt()
            while (isActive && left > 0 && sound.size < HELD * RATE) {
                val f = if (mic != null) {
                    val got = mic.read(chunk, 0, WINDOW)
                    if (got <= 0) break
                    FloatArray(got) { chunk[it] / 32768f }
                } else {
                    delay(WINDOW * 1000L / RATE)
                    FloatArray(WINDOW) { fake!!.getOrElse(sound.size + it) { 0f } }
                }
                sound.add(f)
                level.value = loud(f)
                if (!pressed) left -= f.size
            }
        } finally {
            level.value = 0f
            mic?.let { runCatching { it.stop() }; it.release() }
        }
    }

    /** Whether anybody spoke at all: given only noise, the ears make up words. */
    private fun spoken(audio: FloatArray): Boolean {
        val vad = voices()
        try {
            for (i in 0..audio.size - WINDOW step WINDOW) {
                vad.acceptWaveform(audio.copyOfRange(i, i + WINDOW))
                if (vad.isSpeechDetected() || !vad.empty()) return true
            }
            return false
        } finally { vad.release() }
    }

    private fun voices() = Vad(context.assets, VadModelConfig(SileroVadModelConfig("silero_vad.onnx", threshold = .45f,
        minSilenceDuration = PAUSE, minSpeechDuration = .15f, windowSize = WINDOW, maxSpeechDuration = LONGEST), sampleRate = RATE, numThreads = 1))

    @SuppressLint("MissingPermission")
    private fun microphone() = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE))

    private fun loud(f: FloatArray) = (sqrt(f.sumOf { (it * it).toDouble() } / f.size).toFloat() * 8).coerceAtMost(1f)

    private fun hear(m: OfflineRecognizer, sound: FloatArray): String {
        val s = m.createStream()
        s.acceptWaveform(sound, RATE)
        m.decode(s)
        return m.getResult(s).text.trim().also { s.release() }
    }

    /** The sentence, or null if nobody spoke. */
    @SuppressLint("MissingPermission")
    private suspend fun record(): FloatArray? = withContext(Dispatchers.IO) {
        val fake = recorded()
        val vad = voices()
        val mic = if (fake == null) microphone() else null
        try {
            mic?.startRecording()
            var all = FloatArray(RATE * 10)
            var n = 0
            var start = -1
            val chunk = ShortArray(WINDOW)
            while (isActive) {
                val f = if (mic != null) {
                    val got = mic.read(chunk, 0, WINDOW)
                    if (got <= 0) return@withContext null
                    FloatArray(got) { chunk[it] / 32768f }
                } else {
                    delay(WINDOW * 1000L / RATE)
                    FloatArray(WINDOW) { fake!!.getOrElse(n + it) { 0f } }
                }
                val got = f.size
                if (n + got > all.size) all = all.copyOf(all.size * 2)
                f.copyInto(all, n)
                n += got
                level.value = loud(f)
                vad.acceptWaveform(f)
                if (start < 0 && vad.isSpeechDetected()) start = maxOf(0, n - RATE / 2)
                val over = !vad.empty() || (start >= 0 && n - start > LONGEST * RATE)
                if (over) return@withContext all.copyOfRange(maxOf(0, start), n)
                if (start < 0 && n > PATIENCE * RATE) return@withContext null
            }
            null
        } finally {
            level.value = 0f
            mic?.let { runCatching { it.stop() }; it.release() }
            vad.release()
        }
    }

    /** For testing without speaking: 16-bit sound put in mic.raw is heard once in place of the microphone. */
    private fun recorded(): FloatArray? = File(context.filesDir, "mic.raw").takeIf { BuildConfig.DEBUG && it.exists() }?.let { f ->
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        f.delete()
        Log.d("Facil", "hearing a recording")
        FloatArray(b.remaining()) { b.get(it) / 32768f }
    }

    private fun recogniser(dir: File) = OfflineRecognizer(null, OfflineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
        modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(model = File(dir, "model.int8.onnx").path),
            tokens = File(dir, "tokens.txt").path,
            numThreads = 2,
        ),
    ))

    private fun bigRecogniser(dir: File) = OfflineRecognizer(null, OfflineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
        modelConfig = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(File(dir, "encoder.int8.onnx").path, File(dir, "decoder.int8.onnx").path, File(dir, "joiner.int8.onnx").path),
            tokens = File(dir, "tokens.txt").path,
            modelType = "nemo_transducer",
            numThreads = 4,
        ),
    ))

    private fun bySystem(lang: Lang, soFar: (String) -> Unit = {}, heard: (List<String>) -> Unit) {
        fun end(said: List<String>) { listening.value = false; level.value = 0f; heard(said) }
        system = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle) = end(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList())
                override fun onError(e: Int) = end(emptyList())
                override fun onRmsChanged(db: Float) { level.value = (db / 10).coerceIn(0f, 1f) }
                override fun onReadyForSpeech(b: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotEmpty() }?.let(soFar) }
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == Lang.ES) "es-MX" else "en-US")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
        }
    }

    private companion object {
        const val RATE = 16000
        const val WINDOW = 512
        /** Seconds of quiet that end a sentence. Longer than usual, for someone who stops to think. */
        const val PAUSE = 1.1f
        const val PATIENCE = 8
        const val LONGEST = 25f
        /** The most that is heard with the button held, and how long it goes on after it is let go. */
        const val HELD = 60
        const val TAIL = .35f
    }
}
