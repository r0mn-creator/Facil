package facil.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.util.Log
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import facil.voice.Lang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Speaks, one thing at a time: something new cuts off what came before. */
class Mouth(private val context: Context, private val pack: Pack, private val scope: CoroutineScope) {
    private val voices = HashMap<Lang, OfflineTts>()
    private val busy = Mutex()
    private var job: Job? = null
    private var system: TextToSpeech? = null
    private var systemReady = false
    private var after: Pair<String, () -> Unit>? = null

    private fun part(l: Lang) = if (l == Lang.ES) Pack.Part.SAY_ES else Pack.Part.SAY_EN

    init {
        val any = context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()
        if (any && !pack.complete) system = TextToSpeech(context) { systemReady = it == TextToSpeech.SUCCESS }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) { scope.launch { after?.takeIf { it.first == id }?.second?.invoke() } }
                @Deprecated("") override fun onError(id: String) = onDone(id)
            })
        }
    }

    suspend fun load(l: Lang): OfflineTts? = busy.withLock { voice(l) }

    fun say(text: String, lang: Lang, rate: Float, done: () -> Unit = {}) {
        hush()
        when {
            text.isBlank() -> done()
            pack.has(part(lang)) -> job = scope.launch {
                runCatching { busy.withLock { play(text, lang, rate) } }
                if (isActive) done()
            }
            systemReady -> system!!.run {
                val id = "${System.nanoTime()}"
                after = id to done
                language = if (lang == Lang.ES) Locale("es", "MX") else Locale.US
                setSpeechRate(rate)
                speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            }
            // Nothing to speak with yet: leave time to read it.
            else -> job = scope.launch { delay(1200); done() }
        }
    }

    fun hush() {
        job?.cancel()
        job = null
        after = null
        system?.stop()
    }

    private suspend fun voice(l: Lang): OfflineTts? = voices[l] ?: if (!pack.has(part(l))) null else withContext(Dispatchers.IO) {
        val dir = pack.dir(part(l))
        val model = dir.listFiles()!!.first { it.name.endsWith(".onnx") }
        OfflineTts(null, OfflineTtsConfig(OfflineTtsModelConfig(
            vits = OfflineTtsVitsModelConfig(model = model.path, tokens = File(dir, "tokens.txt").path, dataDir = File(dir, "espeak-ng-data").path),
            numThreads = 2,
        ))).also { voices[l] = it }
    }

    /** Sentence by sentence, so the first words come at once even when the text is long. */
    private suspend fun play(text: String, lang: Lang, rate: Float) = withContext(Dispatchers.Default) {
        val tts = voice(lang) ?: return@withContext
        val hz = tts.sampleRate()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(hz).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setBufferSizeInBytes(hz * 4 / 2).build()
        try {
            var total = 0
            track.play()
            for (s in text.split(sentence).filter { it.isNotBlank() }) {
                if (!isActive) break
                val began = System.nanoTime()
                val a = tts.generate(s, 0, rate).samples + FloatArray(hz / 5)
                if (BuildConfig.DEBUG) Log.d("Facil", "%.1f s of voice in %d ms".format(a.size / hz.toFloat(), (System.nanoTime() - began) / 1_000_000))
                var at = 0
                while (at < a.size && isActive) at += track.write(a, at, minOf(hz / 10, a.size - at), AudioTrack.WRITE_BLOCKING).also { if (it < 0) return@withContext }
                total += at
            }
            // A sound shorter than the buffer only starts once the track is told that is all.
            track.stop()
            var still = 0
            var last = -1
            while (isActive && track.playbackHeadPosition < total && still < 10) {
                val p = track.playbackHeadPosition
                still = if (p == last) still + 1 else 0
                last = p
                delay(30)
            }
        } finally {
            withContext(NonCancellable) { track.pause(); track.flush(); track.release() }
        }
    }

    private companion object { val sentence = Regex("(?<=[.!?…])\\s+") }
}
