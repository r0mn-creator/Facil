package facil.app

import android.Manifest.permission.*
import android.app.Application
import android.app.role.RoleManager
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import facil.voice.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

enum class At { LANG, SETUP, UNLOCK, HOME, BOOK, PERSON, EDIT, DIAL, CALLING, INCOMING, MSGS, CONV, ALERT, TALK, SENT, MEDS, MED, MEDADD, HELP, APPS, LIGHT, PHOTOS, SETTINGS }

/** The steps of the first run, in order. Those already done are passed over. */
enum class Stage { VOICE, PHONE, MESSAGES, CALLS, MIC, CONTACTS, PLACE, NOTICES, FAMILY, FIRST, HOME, KEYBOARD, READY }

/** A phone book page while it is being written. */
data class Draft(val id: String?, val name: String, val number: String, val aka: String, val family: Boolean, val photo: Bitmap? = null, val uri: Uri? = null)

/** What the activity does for the brain, since only an activity can. */
interface Hands {
    fun ask(permissions: List<String>, then: () -> Unit)
    fun ask(role: String, then: () -> Unit)
    fun appInfo()
    fun settings(page: String)
    fun pickPhoto()
    fun pickContact()
}

/** Everything that is going on: which screen, what was said, and what to do about it. Survives folding and turning. */
class Brain(private val app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private val book = Book(app, store)
    private val sms = Texts(app, store)
    private val world = World(app)
    private val speech = Speech.of(app)
    val pack = speech.pack
    val ears = speech.ears
    private val mouth = speech.mouth
    var hands: Hands? = null
    var resumed = false
    var focused = false

    var lang by mutableStateOf(store.lang ?: Lang.ES)
        private set
    var look by mutableStateOf(store.look)
        private set
    var style by mutableStateOf(store.style)
        private set
    var rate by mutableStateOf(store.rate)
        private set
    var echo by mutableStateOf(store.echo)
        private set

    // Android restarts the app when it becomes the home app, in the middle of setting up.
    var at by mutableStateOf(if (store.ready) At.HOME else if (store.lang != null) At.SETUP else At.LANG)
        private set
    var page by mutableIntStateOf(0)
        private set
    var who by mutableStateOf<Contact?>(null)
        private set
    var people by mutableStateOf<List<Contact>>(emptyList())
        private set
    var texts by mutableStateOf<List<Text>>(emptyList())
        private set
    var missed by mutableStateOf<Contact?>(null)
        private set
    var meds by mutableStateOf(store.meds)
        private set
    var apps by mutableStateOf<List<App>>(emptyList())
        private set
    var photos by mutableStateOf<List<Uri>?>(null)
        private set

    var number by mutableStateOf("")
        private set
    var draft by mutableStateOf<Draft?>(null)
    var med by mutableStateOf<Med?>(null)
        private set
    var due by mutableStateOf(false)
        private set
    var medName by mutableStateOf("")
    var medTime by mutableStateOf(LocalTime.of(8, 0))
    var count by mutableIntStateOf(0)
        private set
    /** Who help calls first: a name, or the emergency number. Null when nobody is marked as family. */
    var helper by mutableStateOf<String?>(null)
        private set
    var index by mutableIntStateOf(0)
        private set
    /** She touched delete once, and the button now asks if she means it. */
    var sure by mutableStateOf(false)
        private set
    var stage by mutableStateOf(store.stage)
        private set
    /** What this step asked for was refused, so it says what will be missing. */
    var refused by mutableStateOf(false)
        private set
    /** Android no longer asks, and only its settings can change it. */
    var barred by mutableStateOf(false)
        private set
    /** Something of the setup is left to do. */
    var missing by mutableStateOf(false)
        private set
    var keyboard by mutableStateOf(false)
        private set

    var heard by mutableStateOf("")
        private set
    var answer by mutableStateOf("")
        private set
    var yesNo by mutableStateOf(false)
        private set
    var typed by mutableStateOf("")
    var hints by mutableIntStateOf(0)
        private set
    /** The language of the talk going on, which follows hers and may differ from the one on the screens. */
    var talkLang by mutableStateOf(lang)
        private set

    val s get() = Strings(lang)
    val ts get() = Strings(talkLang)

    private val dialog = Dialog({ People(people.map { it.person }) }, lang, apps = { Apps(apps) })
    private var timer: Job? = null
    private var newestText = Long.MAX_VALUE

    private val changes = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(self: Boolean) { refresh() }
    }
    private var watching = emptySet<Uri>()

    private val network = object : ConnectivityManager.NetworkCallback() {
        /** Behind another app, the phone's settings too, Android cuts the internet off. */
        override fun onBlockedStatusChanged(n: Network, blocked: Boolean) { if (!blocked) bringVoice() }
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { bringVoice(); if (at == At.SETUP && stage == Stage.VOICE) checkRoles() }
    }

    init {
        viewModelScope.launch { Calls.now.collect(::callChanged) }
        app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network, Handler(Looper.getMainLooper()))
        refresh()
    }

    /* ---- What the phone knows ---- */

    private var loading: Job? = null

    fun refresh() {
        loading?.cancel()
        loading = viewModelScope.launch {
            // Changes come in bursts.
            delay(150)
            watch()
            val p = withContext(Dispatchers.IO) { runCatching { book.load() }.getOrDefault(emptyList()) }
            val t = withContext(Dispatchers.IO) { runCatching { sms.load() }.getOrDefault(emptyList()) }
            val m = withContext(Dispatchers.IO) { runCatching { book.missed() }.getOrNull() }
            people = p
            missed = m?.let { someone(it.first) }
            meds = store.meds
            val new = t.lastOrNull { it.fresh && it.date > newestText && person(it.key) != null }
            texts = t
            newestText = t.lastOrNull()?.date ?: 0
            if (new != null && resumed && at in idle) arrive(new.key)
            checkRoles()
            apps = world.apps(s, store)
        }
    }

    private fun watch() {
        val all = buildSet {
            if (app.may(READ_CONTACTS)) add(ContactsContract.Contacts.CONTENT_URI)
            if (app.may(READ_SMS)) add(Telephony.Sms.CONTENT_URI)
            if (app.may(READ_CALL_LOG)) add(CallLog.Calls.CONTENT_URI)
        }
        for (u in all - watching) app.contentResolver.registerContentObserver(u, true, changes)
        watching = all
    }

    private fun person(key: String) = people.find { tail(it.number) == key }
    /** Someone from the phone book, or a stand-in who goes by their number. */
    private fun someone(address: String) = person(tail(address)) ?: Contact(Person("", address), address)
    /** Who help calls comes first. */
    val family get() = people.filter { it.family }.sortedBy { it.id != store.first }
    private fun contact(p: Person) = people.find { it.id == p.id }

    val news get() = texts.filter { it.fresh && person(it.key) != null }
    fun talkWith(c: Contact) = texts.filter { it.key == tail(c.number) }
    /** One for each person with messages, newest first. */
    val threads get() = texts.asReversed().distinctBy { it.key }.map { someone(it.address) to it }
    fun fresh(c: Contact) = texts.count { it.fresh && it.key == tail(c.number) }
    val medsToday get() = meds.sortedBy { it.time }
    val nextMed get() = medsToday.firstOrNull { !it.taken() && (it.day == null || it.day <= LocalDate.now()) }

    fun time(t: LocalTime, l: Lang = lang) =
        "${(t.hour + 11) % 12 + 1}:%02d ".format(t.minute) + if (l == Lang.ES) (if (t.hour < 12) "a. m." else "p. m.") else (if (t.hour < 12) "AM" else "PM")

    /* ---- Moving about ---- */

    /** Screens on which something new may take over. */
    private val idle = setOf(At.HOME, At.BOOK, At.PERSON, At.MSGS, At.MEDS, At.APPS, At.SETTINGS, At.PHOTOS, At.SENT)

    /** A place she came through, with what it was showing. */
    private class Step(val at: At, val who: Contact?, val page: Int = 0, val index: Int = 0)

    /** Screens to come back to. The others are over once she leaves them. */
    private val places = setOf(At.BOOK, At.PERSON, At.DIAL, At.MSGS, At.CONV, At.MEDS, At.APPS, At.SETTINGS, At.PHOTOS)
    private val trail = ArrayDeque<Step>()
    private var here = Step(at, null)

    private fun go(to: At) {
        if (at in places && at != to) trail.addLast(Step(at, here.who, page, index))
        // Coming round to a screen again is not a step further from home.
        trail.indexOfFirst { it.at == to }.let { if (it >= 0) while (trail.size > it) trail.removeLast() }
        if (to == At.HOME) trail.clear()
        timer?.cancel()
        ears.stop()
        mouth.hush()
        if (at == At.LIGHT && to != At.LIGHT) torch(false)
        page = 0
        sure = false
        at = to
        here = Step(to, who)
    }

    private fun say(text: String, l: Lang = lang, then: () -> Unit = {}) = mouth.say(text, l, rate, then)

    fun home() { dialog.reset(); go(At.HOME) }

    /** Deleting takes two touches: the first only asks. */
    private fun certain(): Boolean {
        if (sure) return true
        sure = true
        say(s.askDelete)
        return false
    }

    /** One step back: the button on every screen and the back gesture of the phone. */
    fun back() {
        when (at) {
            At.LANG, At.HOME, At.CALLING, At.INCOMING -> return
            At.SETUP -> return Stage.entries.lastOrNull { it < stage && (it == Stage.FAMILY && app.may(READ_CONTACTS) || !isDone(it)) }?.let(::enter)
                ?: if (store.ready) home() else go(At.LANG)
            At.UNLOCK -> return enter(stage)
            At.EDIT -> if (guided) return enter(Stage.FAMILY)
            At.HELP -> return cancelHelp()
            At.MED -> if (due) return later()
            else -> if (page > 0 && at != At.PHOTOS) { mouth.hush(); page--; return }
        }
        dialog.reset()
        val to = trail.lastOrNull() ?: return home()
        who = to.who
        // Leaving a place on the way back must not add it to the way again.
        at = At.SENT
        go(to.at)
        page = to.page
        index = to.index
        when (at) {
            At.BOOK -> say(s.who)
            At.PERSON -> say(who?.name.orEmpty())
            At.MSGS -> say(s.msgs)
            At.MEDS -> say(s.meds)
            At.APPS -> say(s.appsT)
            else -> Unit
        }
    }

    fun more(by: Int = 1) { page += by }

    /* ---- First run and settings ---- */

    fun choose(l: Lang) {
        speak(l)
        bringVoice()
        setup()
    }

    private fun speak(l: Lang) {
        lang = l
        store.lang = l
        dialog.lang = l
        talkLang = l
        refresh()
    }

    private fun wanted(t: Stage) = when (t) {
        Stage.MESSAGES -> listOf(READ_SMS, SEND_SMS, RECEIVE_SMS)
        Stage.CALLS -> listOf(CALL_PHONE, READ_PHONE_STATE, READ_PHONE_NUMBERS, READ_CALL_LOG)
        Stage.MIC -> listOf(RECORD_AUDIO)
        Stage.CONTACTS -> listOf(READ_CONTACTS, WRITE_CONTACTS)
        Stage.PLACE -> listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)
        Stage.NOTICES -> if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()
        else -> emptyList()
    }

    private fun isDone(t: Stage): Boolean = when (t) {
        Stage.VOICE -> pack.complete || pack.online && (store.mobile || !pack.metered)
        // A tablet that cannot be a phone has nothing to do here.
        Stage.PHONE -> Calls.isPhoneApp(app) || Build.VERSION.SDK_INT >= 29 && !app.getSystemService(RoleManager::class.java).isRoleAvailable(RoleManager.ROLE_DIALER)
        // Newer phones hide other launchers from apps, so looking for the home app always finds this one.
        Stage.HOME -> if (Build.VERSION.SDK_INT >= 29) app.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        else app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == app.packageName
        Stage.PLACE -> app.may(ACCESS_COARSE_LOCATION)
        // The favourites that were already in the phone may be anyone, so the first time they are always shown.
        Stage.FAMILY -> !app.may(READ_CONTACTS) || (store.ready || stage > Stage.FAMILY) && people.any { it.family }
        Stage.FIRST -> people.count { it.family } < 2 || people.any { it.family && it.id == store.first }
        Stage.KEYBOARD -> Keyboard.chosen(app)
        Stage.READY -> false
        else -> app.may(*(wanted(t) - READ_PHONE_NUMBERS).toTypedArray())
    }

    private fun anyMissing() = Stage.entries.any { it !in setOf(Stage.VOICE, Stage.KEYBOARD, Stage.READY) && !isDone(it) }

    /** Looks again at what is allowed by now, and moves on from a step that got done, also when it was in Android's own settings. */
    fun checkRoles() {
        keyboard = Keyboard.chosen(app)
        missing = anyMissing()
        when {
            at == At.UNLOCK && resumed && looked -> unlocked()
            at != At.SETUP || stage == Stage.FAMILY || stage == Stage.FIRST -> Unit
            isDone(stage) -> next()
            // Android wants a keyboard allowed first and chosen after, and only listens to the window in front.
            stage == Stage.KEYBOARD && choosing && focused && Keyboard.allowed(app) -> {
                choosing = false
                viewModelScope.launch { delay(400); Keyboard.choose(app) }
            }
        }
    }

    private fun enter(t: Stage) {
        stage = t
        store.stage = t
        missing = anyMissing()
        refused = false
        barred = false
        choosing = false
        go(At.SETUP)
        val step = s.step(t)
        say("${step.title}. ${step.why}")
    }

    fun next() = enter(Stage.entries.first { it > stage && !isDone(it) })

    fun setup() = enter(Stage.entries.first { !isDone(it) })

    private var choosing = false
    private var askedAt = 0L

    /** The big button of a step. */
    fun allow() {
        val t = stage
        askedAt = SystemClock.elapsedRealtime()
        when (t) {
            Stage.VOICE -> hands?.settings(Settings.ACTION_WIFI_SETTINGS)
            Stage.PHONE, Stage.HOME ->
                if (barred) hands?.settings(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                else hands?.ask(if (t == Stage.PHONE) "android.app.role.DIALER" else "android.app.role.HOME") { asked(t) }
            Stage.KEYBOARD -> { choosing = !Keyboard.allowed(app); Keyboard.choose(app) }
            Stage.READY -> start()
            else -> if (barred) appInfo() else hands?.ask(wanted(t)) { asked(t) }
        }
    }

    private fun asked(t: Stage) {
        // The phone app is given everything about calls except this, without a window of its own.
        if (t == Stage.PHONE && Calls.isPhoneApp(app)) hands?.ask(listOf(READ_PHONE_NUMBERS)) {}
        checkRoles()
        refresh()
        if (at != At.SETUP || stage != t) return
        if (app.locked && (t == Stage.PHONE || t == Stage.MESSAGES)) {
            looked = false
            go(At.UNLOCK)
            return say("${s.locked}. ${s.unlock("").first()}")
        }
        refused = true
        // An answer faster than any finger came from Android itself.
        barred = SystemClock.elapsedRealtime() - askedAt < 400
        say(s.step(t).lost)
    }

    /** Went to the app's page in the settings, so on the way back it is worth asking again. */
    private var looked = false

    fun appInfo() { looked = true; hands?.appInfo() }

    /** Back from the settings of the phone: ask again for what was refused. */
    fun unlocked() { looked = false; go(At.SETUP); allow() }

    /** The phone app and the messages wait behind the same lock. */
    fun leaveLocked() { if (stage < Stage.MESSAGES) stage = Stage.MESSAGES; next() }

    fun pickKeyboard() { if (Keyboard.choose(app)) say(s.chooseKeyboard) }

    fun pickFamily() { hands?.pickContact() }

    fun picked(uri: Uri) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { runCatching { book.picked(uri) }.getOrNull() }
            people = withContext(Dispatchers.IO) { runCatching { book.load() }.getOrDefault(people) }
            people.find { it.id == id }?.let(::edit)
        }
    }

    fun first(c: Contact) { store.first = c.id; next() }

    fun start() {
        store.ready = true
        checkRoles()
        refresh()
        home()
        say(s.need)
        warm()
    }

    /** Brings the voices as soon as there is internet that costs nothing, and again whenever it was cut off. */
    private fun bringVoice() { if (store.lang != null && !pack.complete && pack.online && (store.mobile || !pack.metered)) fetchVoice() }

    /** She, or whoever is helping, wants them now, whatever the internet. */
    fun voiceAnyway() { store.mobile = true; bringVoice(); if (at == At.SETUP) checkRoles() }

    /** What there is to say about the voices while they are not here. */
    fun voiceNews(p: Float?) = when {
        p != null -> s.fetching((p * 100).toInt())
        pack.complete -> null
        pack.full -> s.noRoom
        else -> s.voiceWaits
    }

    private fun fetchVoice() = pack.fetch { warm() }

    /** Loads the voice ahead of time so the first answer does not lag. */
    fun warm() {
        viewModelScope.launch {
            runCatching { mouth.load(lang) }
            if (app.may(RECORD_AUDIO)) runCatching { ears.load() }
        }
        pack.improve { warm() }
    }

    fun rest() { if (!Keyboard.open) ears.unload() }

    fun away() { if (!Keyboard.open) ears.away() }

    /** Off the screen it neither listens nor talks, except to finish what it was saying as it opened an app. */
    fun quiet() { if (at !in setOf(At.INCOMING, At.CALLING, At.HELP)) { if (!ears.held) ears.stop(); if (at != At.HOME) mouth.hush() } }

    fun settings() = go(At.SETTINGS)
    fun pickLang(l: Lang) { speak(l); warm(); say(s.need) }
    fun pickStyle(v: HomeStyle) { style = v; store.style = v }
    fun pickLook(v: Look) { look = v; store.look = v }
    fun pickEcho(v: Boolean) { echo = v; store.echo = v }
    fun pickRate(v: Float) { rate = v; store.rate = v; say(s.need) }

    /* ---- Phone book ---- */

    /** The page being written belongs to the setup, and goes back to it. */
    var guided = false
        private set

    fun openBook() { go(At.BOOK); say("${s.call}. ${s.who}") }
    fun open(c: Contact) { who = c; go(At.PERSON); say(c.name) }

    fun edit(c: Contact?) {
        val go = {
            guided = at == At.SETUP
            draft = c?.let { Draft(it.id.ifEmpty { null }, if (it.id.isEmpty()) "" else it.name, it.number, store.aliases(it.id), it.family || guided, uri = it.photo) }
                ?: Draft(null, "", "", "", guided || people.none { it.family })
            go(At.EDIT)
        }
        if (app.may(READ_CONTACTS, WRITE_CONTACTS)) go() else hands?.ask(listOf(READ_CONTACTS, WRITE_CONTACTS)) { refresh(); go() }
    }

    fun photo(uri: Uri) {
        viewModelScope.launch {
            val b = withContext(Dispatchers.IO) { app.picture(uri, 720) } ?: return@launch
            draft = draft?.copy(photo = b)
        }
    }

    fun saveDraft() {
        val d = draft ?: return
        if (d.name.isBlank()) return say(s.name)
        viewModelScope.launch {
            // Two people by one name could not be told apart by voice.
            var name = d.name.trim()
            while (people.any { it.name.equals(name, true) && it.id != d.id }) name += " 2"
            val id = withContext(Dispatchers.IO) { runCatching { book.save(d.id, name, d.number.trim(), d.aka, d.family, d.photo) }.getOrNull() }
            people = withContext(Dispatchers.IO) { runCatching { book.load() }.getOrDefault(people) }
            if (guided) enter(Stage.FAMILY) else people.find { it.id == id }?.let(::open) ?: openBook()
        }
    }

    fun deleteDraft() {
        val id = draft?.id ?: return
        if (!certain()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { book.delete(id) } }
            people = people.filter { it.id != id }
            if (guided) enter(Stage.FAMILY) else openBook()
        }
    }

    /* ---- Calls ---- */

    fun dial() { number = ""; go(At.DIAL) }
    fun dial(from: Uri?) { dial(); number = from?.schemeSpecificPart.orEmpty() }
    fun key(c: Char) { number += c; say(if (c.isDigit()) "$c" else "") }
    fun erase() { number = number.dropLast(1) }
    fun dialNow() { if (number.isNotEmpty()) call(someone(number)) }

    fun callBack() { missed?.let { call(it) } }

    fun call(c: Contact, video: Boolean = false, words: String? = null, l: Lang = lang) {
        if (c.number.isEmpty()) return tell(Strings(l).noNumber, l)
        who = c
        if (c.id.isNotEmpty()) dialog.lastCalled = c.person
        if (missed?.let { tail(it.number) } == tail(c.number)) { store.missedSeen = System.currentTimeMillis(); missed = null }
        go(At.CALLING)
        val film = c.video.takeIf { video }
        val spoken = when {
            video && film == null -> Strings(l).noVideo(c.name)
            words != null -> words
            else -> Strings(l).call(if (c.id.isEmpty()) spaced(c.number) else c.name)
        }
        // Colgar works from the first word, before the call has even gone out.
        say(spoken, l) {
            if (at != At.CALLING) return@say
            if (film != null) {
                home()
                launch(Intent(Intent.ACTION_VIEW).setDataAndType(film.data, film.type).setPackage(film.app))
            } else {
                Calls.place(app, c.number)
                timer = viewModelScope.launch { delay(4000); if (Calls.now.value == null && at == At.CALLING) go(At.HOME) }
            }
        }
    }

    private fun spaced(n: String) = n.filter { it.isDigit() }.toList().joinToString(" ")

    fun hang() { if (Calls.now.value != null) Calls.end(); go(At.HOME) }
    fun answerCall() { mouth.hush(); ears.stop(); timer?.cancel(); Calls.answer() }
    fun speaker(on: Boolean) = Calls.speaker(on)

    private var before: CallNow? = null

    private fun callChanged(c: CallNow?) {
        val was = before
        before = c
        when {
            c == null -> if (was != null && at in setOf(At.CALLING, At.INCOMING)) { go(At.HOME); refresh() }
            c.ringing && was?.ringing != true -> ring(someone(c.number))
            !c.ringing && at != At.CALLING -> { who = someone(c.number); go(At.CALLING) }
        }
    }

    /** Lets it ring twice, then says who it is and listens for "contesta", over and over. */
    private fun ring(c: Contact) {
        who = c
        go(At.INCOMING)
        dialog.lastCaller = c.person.takeIf { c.id.isNotEmpty() }
        timer = viewModelScope.launch {
            delay(4500)
            runCatching { app.getSystemService(TelecomManager::class.java).silenceRinger() }
            announce(c)
        }
    }

    private fun announce(c: Contact) {
        if (at != At.INCOMING) return
        say("${if (c.id.isEmpty()) spaced(c.number) else c.name} ${s.isCalling}.") {
            if (!ears.can) { timer = viewModelScope.launch { delay(3000); announce(c) }; return@say }
            ears.listen(lang) { g ->
                if (at != At.INCOMING) return@listen
                val t = if (g.isEmpty()) null else dialog.hear(g, Phone.RINGING)
                when (t?.action) {
                    Action.AnswerCall -> answerCall()
                    Action.EndCall -> hang()
                    else -> announce(c)
                }
            }
        }
    }

    /* ---- Messages ---- */

    fun openMsgs() {
        go(At.MSGS)
        val n = news
        say(if (n.isEmpty()) "${s.none}." else "${s.newm(n.size)}. ${n.mapNotNull { person(it.key)?.name }.distinct().joinToString(", ")}.")
    }

    fun openTalk(c: Contact, byVoice: Boolean = false, l: Lang = lang) {
        val all = talkWith(c)
        if (all.isEmpty()) return write(c)
        who = c
        if (c.id.isNotEmpty()) dialog.lastSender = c.person
        go(At.CONV)
        index = all.indexOfFirst { it.fresh }.let { if (it < 0) all.lastIndex else it }
        read(byVoice, l)
    }

    fun turnPage(by: Int) { index = (index + by).coerceIn(0, talkWith(who!!).lastIndex); read() }

    /** Reads the message on screen and any new ones after it. Each is read in the language it was written in. */
    fun read(byVoice: Boolean = false, l: Lang = lang) {
        val c = who ?: return
        val m = talkWith(c).getOrNull(index) ?: return
        if (m.fresh) {
            store.setReadUpTo(m.key, m.date)
            texts = texts.map { if (it.key == m.key && it.date <= m.date) it.copy(fresh = false) else it }
        }
        Alerts.clear(app, Alerts.TEXT)
        val say = Strings(l)
        say("${if (m.mine) say.you else say.from(c.name)}:", l) {
            say(m.body, Tongue.of(m.body) ?: l) {
                if (at != At.CONV) return@say
                if (talkWith(c).getOrNull(index + 1)?.fresh == true) { index++; read(byVoice, l) }
                else if (byVoice && !m.mine && c.id.isNotEmpty()) {
                    dialog.lang = l
                    ask(dialog.offer(say.answerIt) { dialog.writeTo(c.person) }, show = false)
                }
            }
        }
    }

    fun write(c: Contact) {
        if (c.number.isEmpty()) return tell(s.noNumber)
        // Someone who is only a number can still be answered.
        if (c.id.isEmpty()) unknown = c
        begin()
        turn(dialog.writeTo(c.person))
    }
    private var unknown: Contact? = null

    private fun arrive(key: String) {
        val c = person(key) ?: return
        who = c
        go(At.ALERT)
        dialog.reset()
        dialog.lang = lang
        dialog.lastSender = c.person
        ask(dialog.offer("${s.newFrom} ${c.name}. ${s.readIt}") { Turn(null, Action.ReadMessages(c.person), lang = dialog.lang) }, show = false)
    }

    private fun send(p: Person, text: String, words: String?, l: Lang) {
        val c = contact(p) ?: unknown?.takeIf { it.person == p } ?: return tell(Strings(l).noNumber, l)
        if (!app.may(SEND_SMS)) { hands?.ask(listOf(READ_SMS, SEND_SMS, RECEIVE_SMS)) { if (app.may(SEND_SMS)) send(p, text, words, l) }; return }
        who = c
        go(At.SENT)
        sms.send(c.number, text) { ok ->
            if (!ok) return@send tell(Strings(l).notSent, l)
            refresh()
            say(words ?: "${Strings(l).sentTo} ${c.name}.", l)
            timer = viewModelScope.launch { delay(3500); if (at == At.SENT) go(At.HOME) }
        }
    }

    /* ---- Medicine and reminders ---- */

    fun openMeds() {
        go(At.MEDS)
        say(nextMed?.let { "${it.name}, ${s.at} ${time(it.time)}." } ?: "${s.allDone}.")
    }

    fun open(m: Med) { med = m; due = false; go(At.MED) }
    fun addMed() { medName = ""; medTime = LocalTime.of(8, 0); go(At.MEDADD) }

    fun saveMed() {
        if (medName.isBlank()) return say(s.mname)
        remember(medName.trim(), medTime, null)
        openMeds()
    }

    private fun remember(name: String, time: LocalTime, day: LocalDate?) {
        change(meds + Med((meds.maxOfOrNull { it.id } ?: 0) + 1, name, time, day))
    }

    private fun change(all: List<Med>) {
        (meds.map { it.id } - all.map { it.id }.toSet()).forEach { Reminders.cancel(app, it) }
        meds = all
        store.meds = all
        Reminders.schedule(app)
    }

    private fun take(m: Med) {
        change(meds.map { if (it.id == m.id) it.copy(takenOn = LocalDate.now()) else it })
        Alerts.clear(app, Alerts.MED)
    }

    fun took() { med?.let(::take); go(At.MEDS); say("${s.taken}.") }
    fun later() { Alerts.clear(app, Alerts.MED); go(if (due) At.HOME else At.MEDS) }
    fun deleteMed() { if (!certain()) return; med?.let { m -> change(meds.filter { it.id != m.id }) }; go(At.MEDS) }

    private fun ringMed(id: Int) {
        val m = meds.find { it.id == id } ?: return
        med = m
        due = true
        go(At.MED)
        dialog.reset()
        dialog.lang = lang
        ask(dialog.offer("${s.time4}: ${m.name}. ${s.tookIt}") { Turn(null, Action.Simple(Command.TookMedicine), lang = dialog.lang) }, show = false)
    }

    /* ---- Help ---- */

    fun help(emergency: Boolean = false, l: Lang = lang) {
        val say = Strings(l)
        dialog.reset()
        val family = family.filter { it.number.isNotEmpty() }
        go(At.HELP)
        helper = if (emergency) Calls.emergencyNumber(app) else family.firstOrNull()?.name
        count = 5
        if (helper == null) return say("${say.noFamily} ${say.call911}.", l)
        say("${say.hc} $helper. ${if (emergency) "" else say.where}", l)
        timer = viewModelScope.launch {
            while (count > 0) { delay(1000); count-- }
            if (!emergency) launch { tellFamily(family, say) }
            call(if (emergency) someone(helper!!) else family.first(), l = l)
        }
    }

    fun emergency() = help(true)

    /** The call goes out at once; where she is follows as soon as it is known. */
    private suspend fun tellFamily(family: List<Contact>, say: Strings) {
        val at = world.where()
        val text = say.helpText + if (at == null) "" else " ${say.iAmHere} https://maps.google.com/?q=${at.latitude},${at.longitude}"
        for (c in family) sms.send(c.number, text) {}
    }

    fun cancelHelp() { go(At.HOME); say(s.cancelled) }

    /* ---- Apps and the rest of the phone ---- */

    fun openApps() { go(At.APPS); say(s.appsT) }

    fun open(a: App, words: String? = null, l: Lang = lang) {
        store.opened(a.id)
        when (a.id) {
            "photos" -> openPhotos()
            "light" -> light()
            "settings" -> settings()
            "weather" -> { talkLang = l; act(Action.Simple(Command.Weather), null, l) }
            "camera" -> launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            else -> {
                val i = app.packageManager.getLaunchIntentForPackage(a.id) ?: return tell(Strings(l).cannotOpen(a.name), l)
                go(At.HOME)
                say(words ?: Strings(l).open(a.name), l)
                launch(i)
            }
        }
    }

    private fun launch(i: Intent) = runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun light() { go(At.LIGHT); torch(true) }

    private fun torch(on: Boolean) {
        val cm = app.getSystemService(CameraManager::class.java)
        runCatching { cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true }?.let { cm.setTorchMode(it, on) } }
    }

    private fun openPhotos() {
        val p = if (Build.VERSION.SDK_INT >= 33) READ_MEDIA_IMAGES else READ_EXTERNAL_STORAGE
        if (!app.may(p)) { hands?.ask(listOf(p)) { if (app.may(p)) openPhotos() }; return }
        go(At.PHOTOS)
        viewModelScope.launch { photos = world.photos() }
    }

    /* ---- Talking ---- */

    private fun begin() { dialog.reset(); dialog.lang = lang; heard = ""; typed = ""; yesNo = false }

    /** The big button. Touched again while it listens, it just starts over. */
    fun talk() {
        begin()
        if (!app.may(RECORD_AUDIO)) { hands?.ask(listOf(RECORD_AUDIO)) { if (app.may(RECORD_AUDIO)) talk() else tell(s.allowMic) }; return }
        ask(Turn(s.need, listen = true, lang = lang))
    }

    /** Speaks right away, for when the button on the talk screen is touched. */
    fun listen() { mouth.hush(); if (ears.can) hearken() else tell(s.noMic) }

    fun try_(text: String) { typed = ""; if (text.isNotBlank()) hear(listOf(text)) }
    fun moreHints() { hints++ }
    fun yes() = hear(listOf(ts.yes))
    fun no() = hear(listOf("no"))

    private fun hearken() = ears.listen(talkLang) { if (it.isNotEmpty()) hear(it) }

    private fun hear(guesses: List<String>) {
        ears.stop()
        val t = dialog.hear(guesses)
        heard = dialog.understood
        turn(t)
    }

    private fun turn(t: Turn) { talkLang = t.lang; if (t.action != null) act(t.action!!, t.say, t.lang) else ask(t) }

    /** Says something and listens for the answer. With [show] off, the screen that is up stays. */
    private fun ask(t: Turn, show: Boolean = true) {
        talkLang = t.lang
        answer = t.say ?: ts.need
        yesNo = dialog.wantsYesNo
        if (show) go(At.TALK)
        say(answer, t.lang) { if (ears.can && (t.listen || yesNo)) hearken() }
    }

    private fun tell(text: String, l: Lang = lang) = ask(Turn(text, lang = l))

    private fun act(a: Action, words: String?, l: Lang) {
        when (a) {
            is Action.PlaceCall -> contact(a.person)?.let { call(it, a.video, words, l) }
            is Action.DialNumber -> call(someone(a.number), words = words, l = l)
            is Action.SendMessage -> send(a.person, a.text, words, l)
            is Action.ReadMessages -> {
                val c = a.from?.let(::contact) ?: news.firstOrNull()?.let { person(it.key) }
                if (c == null || talkWith(c).isEmpty()) tell("${Strings(l).none}.", l) else openTalk(c, true, l)
            }
            is Action.Remind -> {
                remember(a.text.replaceFirstChar { it.uppercase() }, a.at.toLocalTime(), a.at.toLocalDate().takeIf { !a.daily })
                go(At.MEDS)
                say(words.orEmpty(), l)
            }
            is Action.OpenApp -> open(a.app, words, l)
            is Action.Play -> { go(At.HOME); say(words.orEmpty(), l) { play(a.what) } }
            is Action.Ask -> if (a.topic != null) find(phrases(l).noAnswer, l) { world.encyclopedia(a.topic!!, l)?.let { (title, text) -> phrases(l).reads(title, text) } } else { go(At.HOME); say(words.orEmpty(), l) { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(a.question)))) } }
            is Action.TellNumber -> contact(a.person)?.number.orEmpty().let {
                tell(if (it.isEmpty()) Strings(l).noNumber else Strings(l).numberOf(a.person.name, spaced(it)), l)
            }
            is Action.AddPerson -> { edit(null); draft = draft?.copy(name = a.name); say(words.orEmpty(), l) }
            Action.AnswerCall -> answerCall()
            Action.EndCall -> hang()
            is Action.StartHelp -> help(a.emergency, l)
            is Action.Simple -> simple(a.command, Strings(l), l)
        }
    }

    private fun play(what: String) {
        val q = Uri.encode(what)
        launch(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", what)) ||
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q")))
    }

    private fun simple(c: Command, say: Strings, l: Lang) {
        val audio = app.getSystemService(AudioManager::class.java)
        when (c) {
            Command.ShowApps -> openApps()
            Command.Battery -> tell(say.battery(app.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)), l)
            Command.Louder, Command.Quieter -> {
                val up = c == Command.Louder
                repeat(2) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                // Never all the way down: with no voice there would be no way back.
                if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                tell(if (up) say.louder else say.quieter, l)
            }
            Command.Slower -> { rate = (rate - .15f).coerceAtLeast(.55f); store.rate = rate; tell(say.slower, l) }
            Command.Faster -> { rate = (rate + .15f).coerceAtMost(1.3f); store.rate = rate; tell(say.faster, l) }
            Command.Home -> home()
            // Said while talking, it means back from the screen she was on before.
            Command.Back -> { if (at == At.TALK && trail.isNotEmpty()) back(); back() }
            Command.WhoCalled -> missed?.let {
                if (it.id.isNotEmpty()) dialog.lastCaller = it.person
                tell(say.called(if (it.id.isEmpty()) spaced(it.number) else it.name), l)
            } ?: tell(say.nobody, l)
            Command.Weather -> lookUp(say.noWeather, l) { world.weather(say) }
            Command.WhereAmI -> lookUp(say.nowhere, l) { world.address(l)?.let(say::youAreAt) }
            Command.LightOn -> light()
            Command.LightOff, Command.StopPlaying -> {
                if (c == Command.StopPlaying) for (e in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(e, KeyEvent.KEYCODE_MEDIA_PAUSE))
                torch(false)
                home()
            }
            Command.TakePhoto -> { go(At.HOME); launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
            Command.BiggerText -> { pickStyle(HomeStyle.LIST); pickLook(Look.YELLOW); home(); say(say.biggest, l) }
            Command.MyNumber -> tell(myNumber()?.let { say.pick("Su número es ${spaced(it)}.", "Your number is ${spaced(it)}.") } ?: say.noNumber, l)
            Command.ShowReminders -> openMeds()
            Command.TookMedicine -> {
                val m = med?.takeIf { at == At.MED } ?: nextMed
                if (m == null) tell(say.tookAll, l) else { take(m); tell(say.noted(m.name), l) }
            }
            Command.AskMedicine -> tell(nextMed?.let { "${say.still(it.name, time(it.time, l))}." } ?: "${say.allDone}.", l)
            else -> tell(say.need, l)
        }
    }

    /** For answers that take a moment. Nothing is said if she has moved on by then. */
    private fun lookUp(failed: String, l: Lang, find: suspend () -> String?) {
        if (!app.may(ACCESS_COARSE_LOCATION)) { hands?.ask(listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)) { if (app.may(ACCESS_COARSE_LOCATION)) lookUp(failed, l, find) }; return }
        find(failed, l, find)
    }

    private fun phrases(l: Lang) = if (l == Lang.ES) facil.voice.Spanish else facil.voice.English

    private fun find(failed: String, l: Lang, look: suspend () -> String?) {
        tell(Strings(l).looking, l)
        timer = viewModelScope.launch { val found = look(); if (at == At.TALK) tell(found ?: failed, l) }
    }

    @Suppress("DEPRECATION")
    private fun myNumber() = runCatching {
        if (Build.VERSION.SDK_INT >= 33) app.getSystemService(android.telephony.SubscriptionManager::class.java).getPhoneNumber(SmsManager.getDefaultSmsSubscriptionId())
        else app.getSystemService(android.telephony.TelephonyManager::class.java).line1Number
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /* ---- From outside ---- */

    fun arrived(i: Intent) {
        if (!store.ready) return
        val id = i.getStringExtra("id").orEmpty()
        when (i.action) {
            "text" -> viewModelScope.launch { loading?.join(); arrive(id) }
            "med" -> id.toIntOrNull()?.let(::ringMed)
            "call" -> Unit
            // The keyboard cannot ask for it itself.
            "mic" -> hands?.ask(listOf(RECORD_AUDIO)) { if (!app.may(RECORD_AUDIO)) tell(s.allowMic) }
            Intent.ACTION_DIAL -> dial(i.data)
            Intent.ACTION_VOICE_COMMAND -> talk()
            Intent.ACTION_MAIN -> if (i.hasCategory(Intent.CATEGORY_HOME) && Calls.now.value == null && at !in setOf(At.LANG, At.UNLOCK, At.HELP) && !(at == At.SETUP && stage == Stage.HOME)) home()
        }
    }

    override fun onCleared() {
        app.contentResolver.unregisterContentObserver(changes)
        app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        if (!ears.held) ears.stop()
        mouth.hush()
    }
}
