package facil.app

import android.Manifest.permission.RECORD_AUDIO
import android.annotation.SuppressLint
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
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import facil.voice.Lang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 */
class Ears(private val context: Context, private val pack: Pack, private val scope: CoroutineScope) {
    private var job: Job? = null
    private var system: SpeechRecognizer? = null
    private val loading = Mutex()
    private var models: List<OfflineRecognizer> = emptyList()

    val listening = MutableStateFlow(false)
    /** How loud it is, from 0 to 1, so she can see that she is heard. */
    val level = MutableStateFlow(0f)

    private val own get() = pack.has(Pack.Part.HEAR_ES) && pack.has(Pack.Part.HEAR_BOTH)
    val can get() = context.may(RECORD_AUDIO) && (own || SpeechRecognizer.isRecognitionAvailable(context))

    suspend fun load() = loading.withLock {
        if (own && models.isEmpty()) withContext(Dispatchers.IO) {
            models = listOf(Pack.Part.HEAR_ES, Pack.Part.HEAR_BOTH).map { recogniser(pack.dir(it)) }
        }
    }

    /** Gives the memory back while something else is in use. */
    fun unload() {
        if (listening.value) return
        scope.launch { loading.withLock { models.forEach { it.release() }; models = emptyList() } }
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
        } else bySystem(lang, heard)
    }

    fun stop() {
        job?.cancel()
        job = null
        system?.destroy()
        system = null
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
            listOf(spanish to audio, both to late, spanish to late, both to audio).map { (m, sound) ->
                async(Dispatchers.Default) {
                    val s = m.createStream()
                    s.acceptWaveform(sound, RATE)
                    m.decode(s)
                    m.getResult(s).text.trim().also { s.release() }
                }
            }.awaitAll()
        }.filter { it.isNotEmpty() }.distinct().also {
            if (BuildConfig.DEBUG) Log.d("Facil", "%.1f s of speech in %d ms: %s".format(audio.size / RATE.toFloat(), (System.nanoTime() - began) / 1_000_000, it))
        }
    }

    /** The sentence, or null if nobody spoke. */
    @SuppressLint("MissingPermission")
    private suspend fun record(): FloatArray? = withContext(Dispatchers.IO) {
        recorded()?.let { return@withContext it }
        val vad = Vad(context.assets, VadModelConfig(SileroVadModelConfig("silero_vad.onnx", threshold = .45f,
            minSilenceDuration = PAUSE, minSpeechDuration = .15f, windowSize = WINDOW, maxSpeechDuration = LONGEST), sampleRate = RATE, numThreads = 1))
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        try {
            mic.startRecording()
            var all = FloatArray(RATE * 10)
            var n = 0
            var start = -1
            val chunk = ShortArray(WINDOW)
            while (isActive) {
                val got = mic.read(chunk, 0, WINDOW)
                if (got <= 0) return@withContext null
                if (n + got > all.size) all = all.copyOf(all.size * 2)
                val f = FloatArray(got) { chunk[it] / 32768f }
                f.copyInto(all, n)
                n += got
                level.value = (sqrt(f.sumOf { (it * it).toDouble() } / got).toFloat() * 8).coerceAtMost(1f)
                vad.acceptWaveform(f)
                if (start < 0 && vad.isSpeechDetected()) start = maxOf(0, n - RATE / 2)
                val over = !vad.empty() || (start >= 0 && n - start > LONGEST * RATE)
                if (over) return@withContext all.copyOfRange(maxOf(0, start), n)
                if (start < 0 && n > PATIENCE * RATE) return@withContext null
            }
            null
        } finally {
            level.value = 0f
            runCatching { mic.stop() }
            mic.release()
            vad.release()
        }
    }

    /** For testing without speaking: 16-bit sound put in mic.raw is heard once in place of the microphone. */
    private fun recorded(): FloatArray? = File(context.filesDir, "mic.raw").takeIf { BuildConfig.DEBUG && it.exists() }?.let { f ->
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        f.delete()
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

    private fun bySystem(lang: Lang, heard: (List<String>) -> Unit) {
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
                override fun onPartialResults(b: Bundle?) = Unit
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == Lang.ES) "es-MX" else "en-US")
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
    }
}
