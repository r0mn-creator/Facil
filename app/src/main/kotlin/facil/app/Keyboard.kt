package facil.app

import android.Manifest.permission.RECORD_AUDIO
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import facil.voice.Dictation
import facil.voice.Edit
import facil.voice.Lang
import facil.voice.Tongue
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** What can be typed in the field, which decides what the keyboard looks like. */
data class Field(
    val kind: Dictation.Kind = Dictation.Kind.TEXT,
    /** Only figures, with this sign next to them. */
    val sign: String? = null,
    /** A password: nothing is heard or said. */
    val secret: Boolean = false,
    val link: Boolean = false,
    val lines: Boolean = false,
    /** What the last key does besides closing the keyboard. */
    val action: Int = EditorInfo.IME_ACTION_NONE,
)

enum class Shift { OFF, ONCE, LOCKED }

/**
 * Fácil's voice in every app: an ordinary keyboard with a big microphone. It listens only while the microphone
 * is held, so nothing said around her ends up in the text. Nothing typed is kept or sent anywhere.
 */
class Keyboard : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    private val scope = MainScope()
    private val store by lazy { Store(this) }
    private val speech by lazy { Speech.of(this) }
    val level get() = speech.ears.level

    var lang by mutableStateOf(Lang.ES)
        private set
    var look by mutableStateOf(Look.YELLOW)
        private set
    var field by mutableStateOf(Field())
        private set
    var shift by mutableStateOf(Shift.OFF)
        private set
    var signs by mutableStateOf(false)
        private set
    var listening by mutableStateOf(false)
        private set

    /** What was in front of the cursor when she began to talk. */
    private var before = ""
    private var since = 0L
    /** The microphone has been let go, but what she said is not written yet. */
    private var waiting = false
    /** The words shown while she talks. */
    private var draft = ""
    /** What she has said into this field, so that "borra" takes away as much as she said. */
    private val said = ArrayDeque<String>()
    private var shifted = 0L

    private val text get() = Strings(lang)
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener {}.build()
    }

    /* ---- Coming and going ---- */

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onCreateInputView(): View {
        window.window!!.decorView.let { it.setViewTreeLifecycleOwner(this); it.setViewTreeSavedStateRegistryOwner(this) }
        return ComposeView(this).apply { setContent { Keys() } }
    }

    /** The app stays in view when the phone is on its side. */
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lang = store.lang ?: Lang.ES
        look = store.look
        field = field(info)
        if (!restarting) {
            forget()
            said.clear()
            signs = false
            shift = Shift.OFF
            scope.launch {
                if (!field.secret && may(RECORD_AUDIO)) runCatching { speech.ears.load() }
                if (!field.secret) runCatching { speech.mouth.load(lang) }
            }
        }
        capital()
    }

    override fun onFinishInputView(finishing: Boolean) { forget(); super.onFinishInputView(finishing) }

    override fun onWindowShown() { super.onWindowShown(); open = true; registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    override fun onWindowHidden() { open = false; if (!Alerts.onScreen) speech.ears.away(); registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP); super.onWindowHidden() }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND && !open && !Alerts.onScreen) speech.ears.unload()
    }

    override fun onDestroy() {
        forget()
        open = false
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        scope.cancel()
        super.onDestroy()
    }

    override fun onUpdateSelection(a: Int, b: Int, start: Int, end: Int, c: Int, d: Int) {
        super.onUpdateSelection(a, b, start, end, c, d)
        capital()
    }

    private fun field(i: EditorInfo): Field {
        val type = i.inputType and InputType.TYPE_MASK_CLASS
        val variation = i.inputType and InputType.TYPE_MASK_VARIATION
        val words = type == InputType.TYPE_CLASS_TEXT
        val action = (i.imeOptions and EditorInfo.IME_MASK_ACTION).takeIf { i.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 } ?: EditorInfo.IME_ACTION_NONE
        val sign = when (type) {
            InputType.TYPE_CLASS_PHONE -> "+"
            InputType.TYPE_CLASS_NUMBER -> "."
            InputType.TYPE_CLASS_DATETIME -> if (variation == InputType.TYPE_DATETIME_VARIATION_TIME) ":" else "/"
            else -> null
        }
        val link = words && variation == InputType.TYPE_TEXT_VARIATION_URI
        return Field(
            kind = when {
                sign != null -> Dictation.Kind.NUMBER
                words && variation in setOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) -> Dictation.Kind.ADDRESS
                link || action == EditorInfo.IME_ACTION_SEARCH -> Dictation.Kind.SEARCH
                else -> Dictation.Kind.TEXT
            },
            sign = sign,
            secret = words && variation in setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) ||
                type == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            link = link,
            lines = words && i.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0,
            // Another app's message is never sent from here: that is a button she has to see and press.
            action = action.takeIf { it == EditorInfo.IME_ACTION_SEARCH || it == EditorInfo.IME_ACTION_GO || i.packageName == packageName && it != EditorInfo.IME_ACTION_UNSPECIFIED }
                ?: EditorInfo.IME_ACTION_NONE,
        )
    }

    /* ---- Talking ---- */

    fun press() {
        if (field.secret || listening) return
        speech.mouth.hush()
        settle()
        if (!may(RECORD_AUDIO)) {
            say(text.allowMic)
            return startActivity(Intent(this, MainActivity::class.java).setAction("mic").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (!speech.ears.can) return say(text.notYet)
        val ic = currentInputConnection ?: return
        buzz(60)
        before = ic.getTextBeforeCursor(MOST, 0)?.toString().orEmpty()
        val chosen = !ic.getSelectedText(0).isNullOrEmpty()
        since = SystemClock.elapsedRealtime()
        listening = true
        audio.requestAudioFocus(focus)
        speech.ears.hold(lang, { if (!chosen) follow(it) }, ::heard)
    }

    fun release() {
        if (!listening) return
        listening = false
        if (SystemClock.elapsedRealtime() - since < TAP) {
            forget()
            return say(text.holdHint)
        }
        buzz(25)
        // It may have been heard to the end already, if she held it for very long.
        if (speech.ears.held) { waiting = true; speech.ears.release() }
    }

    private fun kind(words: String) =
        if (field.link && Regex("\\b(punto|dot)\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) Dictation.Kind.ADDRESS else field.kind

    private fun understand(guesses: List<String>) = Dictation.hear(guesses, before, kind(guesses.firstOrNull().orEmpty()))

    private fun follow(words: String) {
        if (!listening && !waiting) return
        draft = (understand(listOf(words)) as? Edit.Add)?.text.orEmpty()
        currentInputConnection?.setComposingText(draft, 1)
    }

    private fun heard(guesses: List<String>) {
        listening = false
        waiting = false
        audio.abandonAudioFocusRequest(focus)
        val ic = currentInputConnection ?: return
        val edit = understand(guesses)
        ic.beginBatchEdit()
        if (draft.isNotEmpty()) ic.setComposingText("", 1)
        ic.finishComposingText()
        draft = ""
        when (edit) {
            is Edit.Add -> { ic.commitText(edit.text, 1); said += edit.text }
            is Edit.Change -> { ic.deleteSurroundingText(before.length, 0); ic.commitText(edit.text, 1); said.clear() }
            Edit.Erase -> {
                val last = said.removeLastOrNull()?.takeIf { before.endsWith(it) } ?: before.trimEnd().let { before.substring(it.lastIndexOf(' ') + 1) }
                ic.deleteSurroundingText(last.length, 0)
            }
            Edit.Restart -> { ic.deleteSurroundingText(before.length, ic.getTextAfterCursor(MOST, 0)?.length ?: 0); said.clear() }
            Edit.Done, null -> Unit
        }
        ic.endBatchEdit()
        when (edit) {
            is Edit.Add -> read(edit.text)
            is Edit.Change -> read(edit.text)
            Edit.Erase -> say(text.erased)
            Edit.Restart -> say(text.again)
            Edit.Done -> requestHideSelf(0)
            null -> say(text.noWords)
        }
    }

    /** Keeps the words that are on the screen and stops waiting for better ones. */
    private fun settle() {
        if (!waiting) return
        currentInputConnection?.finishComposingText()
        if (draft.isNotEmpty()) said += draft
        draft = ""
        drop()
    }

    private fun forget() {
        if (!listening && !waiting) return
        if (draft.isNotEmpty()) currentInputConnection?.run { setComposingText("", 1); finishComposingText() }
        draft = ""
        drop()
    }

    private fun drop() {
        listening = false
        waiting = false
        if (speech.ears.held) speech.ears.stop()
        audio.abandonAudioFocusRequest(focus)
    }

    private fun say(what: String) = speech.mouth.say(what, lang, store.rate)
    private fun read(what: String) = speech.mouth.say(Dictation.aloud(what.trim()), Tongue.of(what) ?: lang, store.rate)

    private fun buzz(ms: Long) = getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))

    /* ---- Typing ---- */

    fun type(key: String) {
        if (listening) return
        settle()
        speech.mouth.hush()
        val ic = currentInputConnection ?: return
        ic.commitText(if (shift == Shift.OFF) key else key.uppercase(), 1)
        if (shift == Shift.ONCE) shift = Shift.OFF
        if (key == " " && store.echo && !field.secret)
            ic.getTextBeforeCursor(40, 0)?.trim()?.split(Regex("\\s+"))?.lastOrNull()?.takeIf { w -> w.any { it.isLetterOrDigit() } }?.let(::read)
        capital()
    }

    fun delete() {
        if (listening) return
        settle()
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    /** Once for one capital, twice quickly to keep them. */
    fun shift() {
        val now = SystemClock.elapsedRealtime()
        shift = when {
            shift == Shift.LOCKED -> Shift.OFF
            now - shifted < 500 -> Shift.LOCKED
            shift == Shift.ONCE -> Shift.OFF
            else -> Shift.ONCE
        }
        shifted = now
    }

    fun signs() { signs = !signs }

    /** The first letter of a sentence, where the app wants that. */
    private fun capital() {
        if (shift == Shift.LOCKED || field.sign != null) return
        val type = currentInputEditorInfo?.inputType ?: return
        val caps = type != InputType.TYPE_NULL && (currentInputConnection?.getCursorCapsMode(type) ?: 0) != 0
        if (caps) shift = Shift.ONCE else if (SystemClock.elapsedRealtime() - shifted > 500) shift = Shift.OFF
    }

    fun finish() {
        settle()
        if (field.action != EditorInfo.IME_ACTION_NONE) currentInputConnection?.performEditorAction(field.action)
        requestHideSelf(0)
    }

    companion object {
        private const val MOST = 5000
        /** Shorter than this is a tap, not talking. */
        private const val TAP = 350

        /** On the screen now. */
        @Volatile var open = false
            private set

        fun chosen(context: Context) =
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().startsWith(context.packageName + "/")

        fun allowed(context: Context) =
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == context.packageName }

        /** Android wants it allowed first and chosen after. True when it still has to be allowed. */
        fun choose(context: Context): Boolean {
            if (allowed(context)) { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker(); return false }
            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
    }
}
