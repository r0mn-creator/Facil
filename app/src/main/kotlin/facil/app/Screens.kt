package facil.app

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.core.graphics.drawable.toBitmap
import facil.voice.App
import facil.voice.Lang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

typealias Piece = @Composable ColumnScope.() -> Unit

@Composable
fun Brain.Now() = when (at) {
    At.LANG -> LangScreen()
    At.SETUP -> SetupScreen()
    At.UNLOCK -> UnlockScreen()
    At.HOME -> HomeScreen()
    At.BOOK -> BookScreen()
    At.PERSON -> PersonScreen()
    At.EDIT -> EditScreen()
    At.DIAL -> DialScreen()
    At.CALLING -> CallingScreen()
    At.INCOMING -> IncomingScreen()
    At.MSGS -> MsgsScreen()
    At.CONV -> ConvScreen()
    At.ALERT -> AlertScreen()
    At.TALK -> TalkScreen()
    At.SENT -> SentScreen()
    At.MEDS -> MedsScreen()
    At.MED -> MedScreen()
    At.MEDADD -> MedAddScreen()
    At.HELP -> HelpScreen()
    At.APPS -> AppsScreen()
    At.LIGHT -> LightScreen()
    At.PHOTOS -> PhotosScreen()
    At.SETTINGS -> SettingsScreen()
}

/** Back, Home and Talk, in the same place on every screen. */
@Composable
private fun Brain.Bar() = Three(25,
    { Key(s.back, Icons.back, it, size = 9, iconSize = 12, tall = true, lines = 1) { back() } },
    { Key(s.home, Icons.home, it, size = 9, iconSize = 12, tall = true, lines = 1) { home() } },
    { Key(s.talk, Icons.mic, it, Kind.STRONG, 9, 12, tall = true, lines = 1) { talk() } })

/** Three buttons in a row, the last a little bigger, or above each other at the side of a wide, low half. */
@Composable
private fun Three(height: Number, a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit, c: @Composable (Modifier) -> Unit) {
    if (split == Split.DESK) Column(Modifier.fillMaxHeight(), Arrangement.spacedBy(2.6.u)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)); c(Modifier.weight(1.2f)) }
    else Line(Modifier.height(height.u)) { a(Modifier.weight(1f).fillMaxHeight()); b(Modifier.weight(1f).fillMaxHeight()); c(Modifier.weight(1.2f).fillMaxHeight()) }
}

/** Rows to a page in a list, few enough that each stays tall. */
private val rows @Composable @ReadOnlyComposable get() = if (split == Split.DESK) 2 else 3

/** A row button: icon over a word. */
@Composable
private fun RowScope.Small(text: String, icon: Icon, kind: Kind = Kind.LINE, weight: Float = 1f, big: Boolean = halves, act: () -> Unit) =
    Key(text, icon, Modifier.weight(weight).fillMaxHeight(), kind, if (big) 11 else 8.4, if (big) 18 else 10.5, tall = true, lines = 1, act = act)

/** Two halves leave room to spare next to a list, so what goes with it can be bigger. */
private val halves @Composable @ReadOnlyComposable get() = split == Split.SIDE || split == Split.DESK

/** The row of [Small] buttons that goes with a list. One that is [alone] does not stretch across a wide half. */
@Composable
private fun Foot(alone: Boolean = false, content: @Composable RowScope.() -> Unit) =
    Line((if (alone && split == Split.DESK) Modifier.fillMaxWidth(.6f) else Modifier).height(if (halves) 44.u else 25.u), content)

/** A page of a list from top to bottom, or next to each other in a wide, low half. */
@Composable
private fun <T> ColumnScope.Rows(here: List<T>, row: @Composable (T, Modifier) -> Unit) {
    if (split == Split.DESK) Line(Modifier.weight(1f)) {
        for (x in here) row(x, Modifier.weight(1f).fillMaxHeight())
        repeat(rows - here.size) { Spacer(Modifier.weight(1f)) }
    } else {
        for (x in here) row(x, Modifier.weight(1f))
        repeat(rows - here.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** So many to a page, going round to the start after the last. */
private fun <T> Brain.paged(all: List<T>, size: Int): List<T> {
    val pages = maxOf(1, (all.size + size - 1) / size)
    return all.drop(page.mod(pages) * size).take(size)
}

private fun words(l: Lang) = if (l == Lang.ES) Locale("es", "MX") else Locale.US

@Composable
private fun now(): LocalDateTime = produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(1000L * (60 - value.second)) } }.value

/* ---- First run ---- */

@Composable
private fun Brain.LangScreen() = Screen(setOf(0),
    { Words("Fácil", 24, Modifier.weight(.6f), paint.main) },
    { Key("Español", null, Modifier.weight(1f), Kind.MAIN, 19) { choose(Lang.ES) } },
    { Key("English", null, Modifier.weight(1f), Kind.MAIN, 19) { choose(Lang.EN) } },
    across = true)

@Composable
private fun Brain.SetupScreen() {
    val loading by pack.progress.collectAsState()
    val step = s.step(stage)
    val icon = when (stage) {
        Stage.VOICE -> Icons.speaker
        Stage.PHONE, Stage.CALLS -> Icons.phone
        Stage.MESSAGES -> Icons.message
        Stage.MIC -> Icons.mic
        Stage.CONTACTS, Stage.FAMILY -> Icons.people
        Stage.PLACE -> Icons.map
        Stage.NOTICES -> Icons.pill
        Stage.FIRST -> Icons.help
        Stage.HOME -> Icons.home
        Stage.KEYBOARD -> Icons.keyboard
        Stage.READY -> Icons.tick
    }
    val way: Piece = {
        Box(Modifier.fillMaxWidth().height(3.u).clip(RoundedCornerShape(1.5.u)).background(paint.dim)) {
            Box(Modifier.fillMaxWidth((stage.ordinal + 1f) / Stage.entries.size).fillMaxHeight().background(paint.main))
        }
        if (stage != Stage.VOICE) voiceNews(loading)?.let { Words(it, 6.6, Modifier.fillMaxWidth(), lines = 1) }
    }
    val people: Piece = { Column(Modifier.weight(1f), Arrangement.spacedBy(2.6.u)) { Faces(paged(family, 4)) { if (stage == Stage.FIRST) first(it) else edit(it) } } }
    when (stage) {
        Stage.FAMILY -> Screen(setOf(0, 1, 2), way, { Title(step.title) },
            { if (family.isEmpty()) Words(step.why, 10, Modifier.weight(1f), lines = 5) else people() },
            {
                Line(Modifier.height(34.u)) {
                    Key(s.fromContacts, Icons.people, Modifier.weight(1f).fillMaxHeight(), Kind.STRONG, 8, 13, true) { pickFamily() }
                    Key(s.newPerson, Icons.add, Modifier.weight(1f).fillMaxHeight(), Kind.STRONG, 8, 13, true) { edit(null) }
                }
            },
            {
                Foot {
                    Small(s.back, Icons.back) { back() }
                    if (family.size > 4) Small(s.more, Icons.people) { more() }
                    Small(if (family.isEmpty()) s.later else s.goOn, Icons.next, if (family.isEmpty()) Kind.LINE else Kind.GO) { next() }
                }
            })
        Stage.FIRST -> Screen(setOf(0, 1), way, { Title(step.title) }, people,
            {
                Foot {
                    Small(s.back, Icons.back) { back() }
                    if (family.size > 4) Small(s.more, Icons.people) { more() }
                }
            })
        else -> {
            val act = when {
                stage == Stage.VOICE -> s.openWifi
                stage == Stage.READY -> s.start
                barred -> s.openSettings
                refused -> s.tryAgain
                stage == Stage.PHONE || stage == Stage.HOME || stage == Stage.KEYBOARD -> s.choose
                else -> s.allow
            }
            val more = if (stage == Stage.READY && missing) s.notDone else null
            Screen(setOf(0, 1, 2), way,
                { Column(Modifier.weight(1f), Arrangement.spacedBy(3.u, Alignment.CenterVertically), Alignment.CenterHorizontally) { Draw(icon, 34, paint.main, Modifier.weight(1f, false).heightIn(max = 34.u).aspectRatio(1f)); Title(step.title) } },
                { Words(if (refused) step.lost else listOfNotNull(step.why, more).joinToString("\n"), 9, Modifier.weight(1.1f).fillMaxWidth(), lines = 7) },
                { Key(act, if (barred) Icons.gear else if (stage == Stage.READY) Icons.next else Icons.tick, Modifier.weight(.7f), Kind.GO, 14) { allow() } },
                { if (stage == Stage.VOICE && pack.online) Key(s.useMobile, null, Modifier.weight(.55f), Kind.STRONG, 11) { voiceAnyway() } },
                {
                    if (stage != Stage.READY) Line(Modifier.weight(.6f)) {
                        Small(s.back, Icons.back, weight = .8f) { back() }
                        Small(if (stage == Stage.VOICE) s.later else s.skip, Icons.next) { next() }
                    }
                })
        }
    }
}

/** The words of the phone's own settings, which may be in another language than Fácil's. */
@Composable
private fun lockWords(): Pair<String, String> {
    val context = LocalContext.current
    return remember {
        val own = runCatching { context.createPackageContext("com.android.settings", 0).resources }.getOrNull()
        fun find(name: String) = runCatching { own!!.getString(own.getIdentifier(name, "string", "com.android.settings")) }.getOrNull()
        val s = Strings(if (Locale.getDefault().language == "es") Lang.ES else Lang.EN)
        (find("application_info_label") ?: s.appInfo) to (find("app_restricted_settings_lockscreen_title") ?: s.restricted)
    }
}

@Composable
private fun Brain.UnlockScreen() {
    val (page, entry) = lockWords()
    Screen(setOf(0, 1),
        { Title(s.locked) },
        {
            // A drawing of the page she is sent to, with what to touch on it.
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.u)).background(Color.White).padding(3.u), Arrangement.spacedBy(2.u)) {
                Line {
                    Words(page, 7, Modifier.weight(1f), Color.Black, TextAlign.Start, 1, false)
                    Spot("1") { for (i in 0..2) Box(Modifier.size(1.5.u).background(Color.Black, CircleShape)) }
                }
                Row(Modifier.align(Alignment.End).clip(RoundedCornerShape(2.u)).background(Color(0xFFE4E4E4)).padding(2.u), Arrangement.spacedBy(2.u), Alignment.CenterVertically) {
                    Words(entry, 7, Modifier.weight(1f), Color.Black, TextAlign.End, 2, false)
                    Spot("2")
                }
            }
        },
        {
            Column(Modifier.weight(2.2f), Arrangement.SpaceEvenly) {
                for (step in s.unlock(entry)) Words(step, 7.6, Modifier.fillMaxWidth(), align = TextAlign.Start, lines = 3)
            }
        },
        { Key(s.openSettings, Icons.gear, Modifier.weight(.8f), Kind.GO, 12) { appInfo() } },
        {
            Line(Modifier.weight(.8f)) {
                Small(s.skip, Icons.next) { leaveLocked() }
                Small(s.didIt, Icons.tick, Kind.STRONG) { unlocked() }
            }
        })
}

/** A red number at the place to touch, next to what is there. */
@Composable
private fun Spot(n: String, there: (@Composable ColumnScope.() -> Unit)? = null) = Row(horizontalArrangement = Arrangement.spacedBy(2.u), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(9.u).background(red, CircleShape), Alignment.Center) { Words(n, 6.4, colour = Color.White, lines = 1) }
    if (there != null) Column(verticalArrangement = Arrangement.spacedBy(1.u), content = there)
}

/* ---- Home ---- */

@Composable
private fun Brain.HomeScreen() {
    val t = now()
    val fresh = news.size
    val family = family.ifEmpty { people }.take(4)
    val clock: Piece = {
        Line(Modifier.height(35.u)) {
            Column(Modifier.weight(1f)) {
                Words(time(t.toLocalTime()).substringBefore(' '), 23, Modifier, align = TextAlign.Start, lines = 1)
                Words(t.format(DateTimeFormatter.ofPattern(s.pick("EEEE d", "EEEE d"), words(lang))), 7.6, Modifier, align = TextAlign.Start, lines = 1)
            }
            Key(s.apps, Icons.more, Modifier.size(23.u), size = 6.6, iconSize = 10, tall = true, lines = 1) { openApps() }
        }
    }
    val called = missed?.let { s.missed(it.name) }
    val new = if (fresh > 0) s.newm(fresh) else null
    val next = nextMed?.let { "${it.name}, ${time(it.time)}" }
    val middle: Piece = {
        when (style) {
            HomeStyle.LIST -> {
                val keys = listOf<@Composable (Modifier) -> Unit>(
                    { Key(s.call, Icons.phone, it, Kind.GO, 14, start = true, small = called) { openBook() } },
                    { Key(s.msgs, Icons.message, it, if (fresh > 0) Kind.MAIN else Kind.STRONG, 14, start = true, small = new) { openMsgs() } },
                    { Key(s.meds, Icons.pill, it, Kind.LINE, 14, start = true, small = next, lines = 1) { openMeds() } },
                    { Key(s.help, Icons.help, it, Kind.STOP, 14, start = true) { help() } })
                if (split == Split.DESK) for (two in keys.chunked(2)) Line(Modifier.weight(1f)) { for (k in two) k(Modifier.weight(1f).fillMaxHeight()) }
                else for (k in keys) k(Modifier.weight(1f))
            }
            HomeStyle.SQUARES -> {
                Line(Modifier.weight(1f)) {
                    Key(s.call, Icons.phone, Modifier.weight(1f).fillMaxHeight(), Kind.GO, 9.2, 21, true, called, 1) { openBook() }
                    Key(s.msgs, Icons.message, Modifier.weight(1f).fillMaxHeight(), if (fresh > 0) Kind.MAIN else Kind.STRONG, 9.2, 21, true, new, 1) { openMsgs() }
                }
                Line(Modifier.weight(1f)) {
                    Key(s.meds, Icons.pill, Modifier.weight(1f).fillMaxHeight(), Kind.LINE, 9.2, 21, true, lines = 1) { openMeds() }
                    Key(s.help, Icons.help, Modifier.weight(1f).fillMaxHeight(), Kind.STOP, 9.2, 21, true, lines = 1) { help() }
                }
            }
            HomeStyle.FAMILY -> {
                Column(Modifier.weight(3f), Arrangement.spacedBy(2.6.u)) { Faces(family, true) { open(it) } }
                Line(Modifier.weight(.9f)) {
                    Key("", Icons.message, Modifier.weight(1f).fillMaxHeight(), if (fresh > 0) Kind.MAIN else Kind.STRONG, small = s.msgs) { openMsgs() }
                    Key("", Icons.pill, Modifier.weight(1f).fillMaxHeight(), small = s.meds) { openMeds() }
                    Key("", Icons.help, Modifier.weight(1f).fillMaxHeight(), Kind.STOP, small = s.help) { help() }
                }
            }
        }
    }
    val loading by pack.progress.collectAsState()
    val hint: Piece = {
        voiceNews(loading)?.let { Words(it, 6.6, Modifier.fillMaxWidth(), lines = 1) }
    }
    if (split == Split.DESK) Screen(setOf(0), {
        Line(Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) { clock() }
            Key(s.talk, Icons.mic, Modifier.weight(1f).fillMaxHeight(), Kind.STRONG, 18, 40, true) { talk() }
        }
    }, hint, middle)
    else if (split == Split.SIDE) Screen(setOf(0, 1), clock, { Key(s.talk, Icons.mic, Modifier.weight(1f), Kind.STRONG, 18, 40, true) { talk() } }, hint, middle)
    else Screen(setOf(0), clock, hint, middle, { Key(s.talk, Icons.mic, Modifier.height(28.u), Kind.STRONG, 14) { talk() } })
}

/** Up to four people, two by two. [extra] fills the first empty place. */
@Composable
private fun ColumnScope.Faces(who: List<Contact>, all: Boolean = false, extra: (@Composable (Modifier) -> Unit)? = null, act: (Contact) -> Unit) {
    val cells: List<Contact?> = who + if (extra != null) listOf(null) else emptyList()
    for (r in 0 until if (all) maxOf(1, (cells.size + 1) / 2) else 2) Line(Modifier.weight(1f)) {
        for (i in r * 2..r * 2 + 1) {
            val m = Modifier.weight(1f).fillMaxHeight()
            val c = cells.getOrNull(i)
            when {
                c != null -> Column(m.clip(RoundedCornerShape(6.u)).background(paint.dim).touch { act(c) }) {
                    Face(c, Modifier.weight(1f).fillMaxWidth())
                    Words(c.name, 9.6, Modifier.fillMaxWidth().padding(horizontal = 1.5.u, vertical = 1.u), lines = 1)
                }
                i < cells.size -> extra!!(m)
                else -> Spacer(m)
            }
        }
    }
}

/* ---- People ---- */

@Composable
private fun Brain.BookScreen() {
    val all: List<Contact?> = people + null
    Screen(setOf(0, 2),
        {
            val m = missed
            if (m == null) Title(s.who) else Key(s.missed(m.name), Icons.phone, if (split == Split.DESK) Modifier.fillMaxWidth(.6f).height(46.u) else Modifier.height(27.u), Kind.GO, 9.4, 13, small = s.cb) { callBack() }
        },
        {
            val here = paged(all, 4)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.6.u)) {
                Faces(here.filterNotNull(), extra = if (null in here) { m -> Key(s.add, Icons.add, m, size = 9.6, iconSize = 20, tall = true, lines = 1) { edit(null) } } else null) { open(it) }
            }
        },
        {
            Foot {
                Small(s.dial, Icons.keypad) { dial() }
                if (all.size > 4) Small(s.more, Icons.next, Kind.STRONG) { more() }
            }
        },
        bar = { Bar() })
}

@Composable
private fun Brain.PersonScreen() {
    val c = who ?: return
    Screen(setOf(0, 1),
        {
            Line(Modifier.height(22.u)) {
                Words(c.name, 14, Modifier.weight(2.2f), paint.main, TextAlign.Start)
                Key(s.edit, null, Modifier.weight(1f).fillMaxHeight(), size = 7.4, lines = 1) { edit(c) }
            }
        },
        { Face(c, Modifier.weight(1f).fillMaxWidth(), 60, 900) },
        { Key(s.call, Icons.phone, Modifier.weight(.55f), Kind.GO, 17, 22) { call(c) } },
        {
            Line(Modifier.weight(.5f)) {
                Small(s.write, Icons.message, Kind.STRONG) { if (talkWith(c).isEmpty()) write(c) else openTalk(c) }
                if (c.video != null) Small(s.video, Icons.video) { call(c, true) }
            }
        },
        across = true, bar = { Bar() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Brain.EditScreen() {
    val d = draft ?: return
    val typing = WindowInsets.isImeVisible
    val old = rememberPicture(d.uri, 480)
    val family = @Composable { m: Modifier -> Key(s.isFamily, if (d.family) Icons.tick else Icons.add, m, if (d.family) Kind.MAIN else Kind.LINE, 9.4, 13) { draft = d.copy(family = !d.family) } }
    Screen(setOf(0, 2),
        {
            if (!typing) Line(Modifier.weight(1f)) {
                Face(d.name, d.id.orEmpty(), d.photo ?: old, Modifier.weight(1f).fillMaxHeight(), 36)
                Key(s.photo, Icons.pictures, Modifier.weight(1f).fillMaxHeight(), tall = true, size = 9) { hands?.pickPhoto() }
                if (split == Split.DESK) family(Modifier.weight(1f).fillMaxHeight())
            }
        },
        {
            Column(if (typing) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier, Arrangement.spacedBy(1.8.u)) {
                Field(s.name, d.name, type = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next)) { draft = d.copy(name = it) }
                Field(s.num, d.number, type = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)) { draft = d.copy(number = it) }
                Field(s.aka, d.aka, type = KeyboardOptions(imeAction = ImeAction.Done)) { draft = d.copy(aka = it) }
            }
        },
        { if (!typing && split != Split.DESK) family(Modifier.height(27.u)) },
        {
            Line(Modifier.height(if (split == Split.DESK && !typing) 60.u else 24.u)) {
                Small(s.back, Icons.back, big = false) { back() }
                if (d.id != null && !typing && !guided) Small(if (sure) s.delSure else s.del, Icons.cross, Kind.STOP, big = false) { deleteDraft() }
                Small(s.save, Icons.tick, Kind.GO, big = false) { saveDraft() }
            }
        }, across = true)
}

@Composable
private fun Brain.DialScreen() = Screen(setOf(0, 2),
    { Box(Modifier.fillMaxWidth().height(17.u), Alignment.Center) { Words(number.ifEmpty { s.num }, 12.5, colour = if (number.isEmpty()) paint.fg else paint.main, lines = 1) } },
    {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.u)) {
            for (r in listOf("123", "456", "789", "*0#")) Line(Modifier.weight(1f)) {
                for (k in r) Key("$k", null, Modifier.weight(1f).fillMaxHeight(), Kind.DIM, 16, lines = 1) { key(k) }
            }
        }
    },
    {
        Foot {
            Small(s.del, Icons.prev) { erase() }
            Small(s.call, Icons.phone, Kind.GO, 1.45f) { dialNow() }
        }
    },
    bar = { Bar() })

/* ---- Calls ---- */

@Composable
private fun Brain.CallingScreen() {
    val c = who ?: return
    val call by Calls.now.collectAsState()
    val seconds by produceState(0L, call?.since, call?.active) { while (true) { value = call?.takeIf { it.active }?.let { (System.currentTimeMillis() - it.since) / 1000 } ?: 0; delay(500) } }
    Screen(setOf(0, 1),
        {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Words(if (call?.active == true) "${s.incall}  ${seconds / 60}:%02d".format(seconds % 60) else s.calling, 8, lines = 1)
                Words(c.name, 17, colour = paint.main)
            }
        },
        { Face(c, Modifier.weight(1f).fillMaxWidth(), 60, 900) },
        {
            val on = call?.speaker == true
            if (call != null) Key(if (on) s.spkOn else s.spk, Icons.speaker, Modifier.weight(.4f), if (on) Kind.MAIN else Kind.LINE, lines = 1) { speaker(!on) }
        },
        { Key(s.hang, Icons.cross, Modifier.weight(.7f), Kind.STOP, 17, 22) { hang() } }, across = true)
}

@Composable
private fun Brain.IncomingScreen() {
    val c = who ?: return
    Screen(setOf(0, 1),
        {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Words(c.name, 17, colour = paint.main)
                Words(s.isCalling, 9.4, lines = 1)
            }
        },
        { Face(c, Modifier.weight(.9f).fillMaxWidth(), 60, 900) },
        { Key(s.ans, Icons.phone, Modifier.weight(.9f), Kind.GO, 15, 24) { answerCall() } },
        { Words(s.orSay, 6.6, Modifier.fillMaxWidth(), lines = 1) },
        { Key(s.no, Icons.cross, Modifier.weight(.45f), Kind.STOP) { hang() } }, across = true)
}

/* ---- Messages ---- */

private fun Brain.moment(date: Long): String {
    val d = LocalDateTime.ofInstant(Instant.ofEpochMilli(date), ZoneId.systemDefault())
    val today = LocalDate.now()
    val day = when (d.toLocalDate()) {
        today -> null
        today.minusDays(1) -> s.pick("ayer", "yesterday")
        else -> d.format(DateTimeFormatter.ofPattern(if (d.toLocalDate() > today.minusDays(7)) "EEEE" else s.pick("d 'de' MMMM", "MMMM d"), words(lang)))
    }
    return listOfNotNull(day, time(d.toLocalTime())).joinToString(", ")
}

@Composable
private fun Brain.MsgsScreen() {
    val all = threads
    Screen(setOf(0, 2),
        { Title(s.msgs) },
        {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.6.u)) {
                val here = paged(all, rows)
                if (here.isEmpty()) Words(s.empty, 9.4, Modifier.weight(1f).fillMaxWidth())
                else Rows(here) { (c, t), m ->
                    val n = fresh(c)
                    Key(c.name, null, m, if (n > 0) Kind.MAIN else Kind.LINE, 11.5, small = if (n > 0) s.newm(n) else moment(t.date), start = true,
                        before = { Face(c, Modifier.size(19.u).clip(CircleShape), 11, 200) }) { openTalk(c) }
                }
            }
        },
        {
            Foot(all.size <= rows) {
                Small(s.write, Icons.add) { openBook() }
                if (all.size > rows) Small(s.more, Icons.next, Kind.STRONG) { more() }
            }
        },
        bar = { Bar() })
}

@Composable
private fun Brain.ConvScreen() {
    val c = who ?: return
    val all = talkWith(c)
    val m = all.getOrNull(index.coerceAtMost(all.lastIndex)) ?: return
    Screen(setOf(0, 1),
        {
            Line(Modifier.height(20.u)) {
                Face(c, Modifier.size(19.u).clip(CircleShape), 11, 200)
                Column(Modifier.weight(1f)) {
                    Words(if (m.mine) s.you else c.name, 10.5, colour = paint.main, align = TextAlign.Start, lines = 1)
                    Words(moment(m.date), 6.6, align = TextAlign.Start, lines = 1)
                }
                Key("", Icons.phone, Modifier.width(24.u).fillMaxHeight(), Kind.GO, iconSize = 13, small = s.call) { call(c) }
            }
        },
        {
            val scroll = remember(m.date) { androidx.compose.foundation.ScrollState(0) }
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(5.u)).background(paint.dim).padding(4.u).verticalScroll(scroll)) {
                BasicText(m.body, style = TextStyle(paint.fg, with(LocalDensity.current) { 11.4.u.toSp() }, FontWeight.Bold, fontFamily = atkinson, lineHeight = 1.25.em))
            }
        },
        { Key(s.reply, Icons.mic, Modifier.height(if (split == Split.DESK) 46.u else 25.u), Kind.GO, 13, 15, lines = 1) { write(c) } },
        {
            Line(Modifier.height(if (split == Split.DESK) 40.u else 25.u)) {
                if (index > 0) Small(s.older, Icons.prev, big = false) { turnPage(-1) }
                Small(s.rep, Icons.speaker, big = false) { read() }
                if (index < all.lastIndex) Small(s.newer, Icons.next, big = false) { turnPage(1) }
            }
        },
        bar = { Bar() })
}

@Composable
private fun Brain.AlertScreen() {
    val c = who ?: return
    Screen(setOf(0, 1),
        {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Words(s.newFrom, 9.4, lines = 1)
                Words(c.name, 17, colour = paint.main)
            }
        },
        { Face(c, Modifier.weight(1f).fillMaxWidth(), 60, 900) },
        { Key(s.read, Icons.speaker, Modifier.weight(.8f), Kind.MAIN, 17, 22) { openTalk(c) } },
        { Key(s.later, null, Modifier.weight(.4f), size = 12) { home() } }, across = true)
}

@Composable
private fun Brain.SentScreen() = Screen(emptySet(),
    { Box(Modifier.weight(1f), Alignment.Center) { Draw(Icons.tick, 50, paint.go) } },
    { Words(s.sentTo, 9.4, lines = 1) },
    { Words(who?.name.orEmpty(), 17, Modifier.weight(.7f), paint.main) })

/* ---- Talking ---- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Brain.TalkScreen() {
    val on by ears.listening.collectAsState()
    val level by ears.level.collectAsState()
    val typing = WindowInsets.isImeVisible
    // Names in the examples come from her own phone book.
    val phrases = remember(talkLang, people) {
        val names = people.map { it.name }.take(2)
        ts.examples.mapNotNull { e ->
            if ("Carlos" !in e && "Ana" !in e) e
            else if (names.isEmpty()) null else e.replace("Carlos", names[0]).replace("Ana", names.last())
        }
    }
    Screen(setOf(0, 1),
        {
            Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(3.u, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                if (heard.isNotEmpty()) Words("“$heard”", 7.6, lines = 3, bold = false)
                Words(answer, 13, Modifier.weight(1f, false).semantics { liveRegion = LiveRegionMode.Polite }, paint.main, lines = 7)
            }
        },
        {
            Field(ts.type, typed, type = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), done = { try_(typed) }) { typed = it }
        },
        {
            if (yesNo) Line(Modifier.weight(if (typing) .8f else 1f)) {
                Key(ts.yes, Icons.tick, Modifier.weight(1f).fillMaxHeight(), Kind.GO, 20, 30, true, lines = 1) { yes() }
                Key(ts.nope, Icons.cross, Modifier.weight(1f).fillMaxHeight(), Kind.STOP, 20, 30, true, lines = 1) { no() }
            } else if (!typing) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.u)) {
                val here = (0..2).map { phrases[(hints * 3 + it).mod(phrases.size)] }.map { p -> p to { try_(p) } } + (ts.others to { moreHints() })
                for (two in here.chunked(2)) Line(Modifier.height(if (split == Split.DESK) 40.u else 23.u)) { for ((p, act) in two) Chip(p, false, Modifier.weight(1f).fillMaxHeight(), act = act) }
            }
        },
        bar = if (typing) null else { {
            val swell by animateFloatAsState(if (on) 1f + level * .5f else 1f, label = "")
            Three(27,
                { Key(ts.back, Icons.back, it, size = 9, iconSize = 12, tall = true, lines = 1) { back() } },
                { Key(ts.home, Icons.home, it, size = 9, iconSize = 12, tall = true, lines = 1) { home() } },
                { Key(if (on) ts.hearing else ts.talk, null, it, if (on) Kind.MAIN else Kind.STRONG, 9, tall = true, lines = 1,
                    before = { Draw(Icons.mic, 12, if (on) paint.on else paint.main, Modifier.graphicsLayer { scaleX = swell; scaleY = swell }) }) { listen() } })
        } })
}

/* ---- Medicine ---- */

@Composable
private fun Brain.MedsScreen() {
    val all = medsToday
    Screen(setOf(0, 2),
        { Title(if (all.isNotEmpty() && nextMed == null) s.allDone else s.meds) },
        {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.6.u)) {
                Rows(paged(all, rows)) { m, place ->
                    val done = m.taken()
                    Key(m.name, if (done) Icons.tick else Icons.pill, place, if (done) Kind.LINE else Kind.MAIN, 11.5, 15,
                        small = "${time(m.time)} · ${if (done) s.taken else s.next}", start = true) { open(m) }
                }
            }
        },
        {
            Foot(all.size <= rows) {
                Small(s.mAdd, Icons.add) { addMed() }
                if (all.size > rows) Small(s.more, Icons.next, Kind.STRONG) { more() }
            }
        },
        bar = { Bar() })
}

@Composable
private fun Brain.MedScreen() {
    val m = med ?: return
    Screen(setOf(0),
        {
            Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(2.u, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Draw(Icons.pill, 42, paint.main)
                if (due) Words(s.time4, 9.4)
                Words(m.name, 14, Modifier.weight(1f, false), paint.main, lines = 3)
                Words(time(m.time), 9.4, lines = 1)
            }
        },
        { Key(s.took, Icons.tick, Modifier.weight(.6f), Kind.GO, 14) { took() } },
        { if (due) Key(s.medLater, null, Modifier.weight(.34f), lines = 1) { later() } else Key(if (sure) s.delSure else s.del, null, Modifier.weight(.34f), Kind.STOP, 11, lines = 1) { deleteMed() } },
        across = true, bar = if (due) null else { { Bar() } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Brain.MedAddScreen() {
    val typing = WindowInsets.isImeVisible
    Screen(setOf(0),
        { Field(s.mname, medName, type = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)) { medName = it } },
        {
            if (!typing) Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(2.6.u)) {
                Words(s.mtime, 9.4, Modifier.fillMaxWidth(), lines = 1)
                Words(time(medTime), 17, Modifier.fillMaxWidth(), paint.main, lines = 1)
                for ((name, step) in listOf(s.pick("Hora", "Hour") to 60L, s.pick("Minutos", "Minutes") to 5L)) Line(Modifier.weight(1f)) {
                    val m = Modifier.fillMaxHeight()
                    Key("−", null, m.weight(1f), size = 20, lines = 1) { medTime = medTime.minusMinutes(step) }
                    Words(name, 9, Modifier.weight(1f), lines = 1)
                    Key("+", null, m.weight(1f), size = 20, lines = 1) { medTime = medTime.plusMinutes(step) }
                }
            }
        },
        {
            Line(if (typing) Modifier.height(22.u) else Modifier.weight(.35f)) {
                Small(s.back, Icons.back) { back() }
                Small(s.save, Icons.tick, Kind.GO) { saveMed() }
            }
        }, across = true)
}

/* ---- Help ---- */

@Composable
private fun Brain.HelpScreen() = CompositionLocalProvider(LocalPaint provides Paint(alarm, Color.White, Color.White, Color.Black, Color.White, alarm, alarm)) {
    val h = helper
    if (h == null) Screen(setOf(0),
        { Words(s.noFamily, 13, Modifier.weight(.6f), lines = 4) },
        { Key(s.call911, Icons.phone, Modifier.weight(1f), Kind.MAIN, 15, 24, true) { emergency() } },
        { Key(s.cancel, Icons.cross, Modifier.weight(.55f), Kind.BLACK, 15) { cancelHelp() } }, across = true)
    else Screen(setOf(0, 1),
        { Words("${s.hc} $h", 14, Modifier.fillMaxWidth(), lines = 3) },
        { Words("$count", 62, Modifier.weight(1f), lines = 1) },
        { Words(s.where, 8.6, Modifier.fillMaxWidth(), lines = 3) },
        { Key(s.cancel, Icons.cross, Modifier.weight(.55f), Kind.BLACK, 15) { cancelHelp() } }, across = true)
}

/* ---- Apps ---- */

private val known = mapOf(
    "com.google.android.youtube" to (Icons.play to 2), "com.whatsapp" to (Icons.chat to 1), "photos" to (Icons.pictures to 4), "camera" to (Icons.camera to 3),
    "light" to (Icons.torch to 0), "weather" to (Icons.sun to 5), "com.facebook.katana" to (Icons.people to 3), "com.spotify.music" to (Icons.note to 1),
    "com.google.android.apps.maps" to (Icons.map to 2), "com.android.chrome" to (Icons.globe to 4), "settings" to (Icons.gear to 5),
)

@Composable
private fun Brain.AppTile(a: App, modifier: Modifier) {
    val k = known[a.id]
    val context = LocalContext.current
    val own by produceState<Bitmap?>(null, a.id) {
        if (k == null) value = withContext(Dispatchers.IO) { runCatching { context.packageManager.getApplicationIcon(a.id).toBitmap(192, 192) }.getOrNull() }
    }
    Key(a.name, k?.first, modifier, size = 8.4, iconSize = 19, tall = true, lines = 2, fill = tiles[k?.second ?: ((a.id.hashCode() and 0xffff) % tiles.size)],
        before = { own?.let { Image(it.asImageBitmap(), null, Modifier.size(19.u)) } }) { open(a) }
}

@Composable
private fun Brain.AppsScreen() {
    val pages = maxOf(1, (apps.size + 5) / 6)
    Screen(setOf(0, 2),
        { Title(s.appsT) },
        {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.6.u)) {
                val here = paged(apps, 6)
                val wide = if (split == Split.DESK) 3 else 2
                for (r in 0 until 6 / wide) Line(Modifier.weight(1f)) {
                    for (i in r * wide until (r + 1) * wide) here.getOrNull(i)?.let { AppTile(it, Modifier.weight(1f).fillMaxHeight()) } ?: Spacer(Modifier.weight(1f))
                }
            }
        },
        {
            if (pages > 1) Foot {
                Small(s.before, Icons.prev) { more(-1) }
                Small("${s.more} · ${page.mod(pages) + 1}/$pages", Icons.next, Kind.STRONG) { more() }
            }
        },
        bar = { Bar() })
}

@Composable
private fun Brain.LightScreen() = Box(Modifier.fillMaxSize().background(Color.White)) {
    Screen(emptySet(),
        { Spacer(Modifier.weight(1f)) },
        { Key(s.lightOff, null, Modifier.weight(.5f), Kind.BLACK, 14) { back() } })
}

@Composable
private fun Brain.PhotosScreen() {
    val all = photos
    val i = if (all.isNullOrEmpty()) 0 else page.mod(all.size)
    Screen(setOf(0),
        {
            val b = rememberPicture(all?.getOrNull(i), 1200)
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else if (all?.isEmpty() == true) Words(s.noPhotos, 12.5)
            }
        },
        {
            if (all != null && all.size > 1) Foot {
                Small(s.older, Icons.prev) { more(1) }
                Small(s.newer, Icons.next) { more(-1) }
            }
        },
        bar = { Bar() })
}

/* ---- Settings ---- */

@Composable
private fun Brain.SettingsScreen() {
    val group = @Composable { title: String, m: Modifier, options: List<Triple<String, Boolean, () -> Unit>> ->
        Column(m.fillMaxWidth(), Arrangement.spacedBy(1.2.u)) {
            Words(title, 6.8, Modifier.fillMaxWidth(), align = TextAlign.Start, lines = 1)
            Line(Modifier.weight(1f)) { for ((n, on, act) in options) Chip(n, on, Modifier.weight(1f).fillMaxHeight(), 7.4, act) }
        }
    }
    val loading by pack.progress.collectAsState()
    Screen(setOf(0, 1, 2),
        { if (split != Split.DESK) Title(s.set) },
        { group(s.language, Modifier.weight(1f), listOf(Triple("Español", lang == Lang.ES) { pickLang(Lang.ES) }, Triple("English", lang == Lang.EN) { pickLang(Lang.EN) })) },
        { group(s.style, Modifier.weight(1f), listOf(s.L to HomeStyle.LIST, s.Q to HomeStyle.SQUARES, s.F to HomeStyle.FAMILY).map { (n, v) -> Triple(n, style == v) { pickStyle(v) } }) },
        { group(s.colour, Modifier.weight(1f), listOf("A" to Look.YELLOW, "B" to Look.WHITE, "C" to Look.CREAM).map { (n, v) -> Triple(n, look == v) { pickLook(v) } }) },
        { group(s.voice, Modifier.weight(1f), listOf(s.slow to .7f, s.norm to .85f, s.fast to 1.05f).map { (n, v) -> Triple(n, rate == v) { pickRate(v) } }) },
        {
            if (keyboard) group(s.echo, Modifier.weight(1f), listOf(s.yes to true, s.off to false).map { (n, v) -> Triple(n, echo == v) { pickEcho(v) } })
            else group(s.s4, Modifier.weight(1f), listOf(Triple(s.useKeyboard, false) { pickKeyboard() }))
        },
        {
            // Side by side, so that the choices above never shrink into thin buttons.
            val p = loading
            if (missing || !pack.complete) Line(if (split == Split.DESK) Modifier.weight(1f) else Modifier.height(22.u)) {
                val m = Modifier.weight(1f).fillMaxHeight()
                if (missing) Key(s.finish, null, m, Kind.STRONG, 8) { setup() }
                if (!pack.complete) Key(if (p == null) s.fetch else s.fetching((p * 100).toInt()), null, m, Kind.STRONG, 8) { voiceAnyway() }
            }
        },
        across = true, bar = { Bar() })
}
