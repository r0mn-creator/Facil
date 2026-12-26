package facil.app

import android.view.HapticFeedbackConstants
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import facil.voice.Lang

/** The microphone lies above the letters on a narrow screen and next to them on a wide one. */
@Composable
fun Keyboard.Keys() {
    val screen = LocalConfiguration.current
    val w = screen.screenWidthDp
    val h = screen.screenHeightDp
    val wide = w > h || w > h * .75f && w >= 600
    val height = if (wide) minOf(400f, h * .6f) else minOf(h * .665f, 560f)
    // Sizes here are in dp.
    CompositionLocalProvider(LocalPaint provides look.paint, LocalRoom provides Room(1.dp, Split.ONE, 0.dp), LocalDensity provides Density(LocalDensity.current.density, 1f)) {
        Column(Modifier.fillMaxWidth().background(paint.bg).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            Spacer(Modifier.fillMaxWidth().height(4.dp).background(paint.main))
            if (wide) Row(Modifier.fillMaxWidth().height(height.dp).padding(8.dp)) {
                Board(Modifier.weight(3.3f).fillMaxHeight())
                Mic(true, Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxWidth().height(height.dp).padding(8.dp)) {
                Mic(false, Modifier.fillMaxWidth().height((height * .23f).dp))
                Board(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** Lights up while it is held. It hears until the finger is lifted, also when that has slid off the button. */
@Composable
private fun Keyboard.Mic(tall: Boolean, modifier: Modifier) {
    val s = Strings(lang)
    if (field.secret) return Box(modifier.padding(GAP), Alignment.Center) { Words(s.secret, 30, colour = paint.main, lines = 3) }
    val label = if (listening) s.hearing else s.holdTalk
    val level by level.collectAsState()
    val on = if (listening) paint.onGo else paint.on
    Box(modifier
        .semantics { role = Role.Button; contentDescription = label; onClick { if (listening) release() else press(); true } }
        .pointerInput(this) {
            awaitEachGesture {
                awaitFirstDown(false)
                press()
                try { do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed }) } finally { release() }
            }
        }
        .padding(GAP).background(if (listening) paint.go else paint.main, RoundedCornerShape(20.dp)).padding(8.dp), Alignment.Center) {
        val icon = @Composable { size: Int -> Draw(Icons.mic, size, on, Modifier.scale(if (listening) 1f + level * .18f else 1f)) }
        if (tall) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { icon(104); Words(label, 31, colour = on, lines = 3) }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { icon(72); Words(label, 40, Modifier.weight(1f, false), on) }
    }
}

@Composable
private fun Keyboard.Board(modifier: Modifier) {
    val s = Strings(lang)
    val last = when (field.action) { EditorInfo.IME_ACTION_SEARCH -> s.find; EditorInfo.IME_ACTION_GO -> s.enter; else -> s.ready }
    val sign = field.sign
    Column(modifier) {
        if (sign != null) {
            for (r in listOf("123", "456", "789")) Letters(this@Board, r, 44)
            Row(Modifier.weight(1f)) {
                K(sign, 44) { type(sign) }
                K("0", 44) { type("0") }
                K(s.delete, 40, icon = Icons.back, again = true) { delete() }
            }
            Row(Modifier.weight(1f)) { K(last, 34, go = true) { finish() } }
        } else {
            Letters(this@Board, "1234567890", 32)
            if (signs) {
                Letters(this@Board, "¿?¡!@#$%&*", 32)
                Letters(this@Board, "()-_/:;\"'+", 32)
            } else {
                Letters(this@Board, "qwertyuiop", 34)
                Letters(this@Board, if (lang == Lang.ES) "asdfghjklñ" else "asdfghjkl'", 34)
            }
            Row(Modifier.weight(1f)) {
                if (!signs) K(s.shift, 34, 1.5f, icon = Icons.shift, lit = shift != Shift.OFF, edge = shift == Shift.LOCKED) { shift() }
                else if (field.lines) K(s.line, 24, 1.5f) { type("\n") }
                else Spacer(Modifier.weight(1.5f))
                for (c in if (signs) "=€~[]<>" else "zxcvbnm") Letter(this@Board, c, 34)
                K(s.delete, 34, 1.5f, icon = Icons.back, again = true) { delete() }
            }
            Row(Modifier.weight(1f)) {
                K(if (signs) "abc" else "?!", 24, 1.5f, name = if (signs) s.letters else s.signs) { signs() }
                K(",", 34) { type(",") }
                K(s.space, 24, 4.4f) { type(" ") }
                K(".", 34) { type(".") }
                K(last, 25, 2.1f, go = true) { finish() }
            }
        }
    }
}

@Composable
private fun ColumnScope.Letters(keyboard: Keyboard, keys: String, size: Int) = Row(Modifier.weight(1f)) { for (c in keys) Letter(keyboard, c, size) }

/** Held down, a vowel gets its accent. */
@Composable
private fun RowScope.Letter(keyboard: Keyboard, c: Char, size: Int) {
    val accent = "aáeéiíoóuúnñ".let { all -> all.indexOf(c).takeIf { it >= 0 && it % 2 == 0 }?.let { all[it + 1].toString() } }
    val shown = if (keyboard.shift == Shift.OFF) "$c" else c.uppercase()
    K(shown, size, held = accent?.let { { keyboard.type(it) } }) { keyboard.type("$c") }
}

/**
 * One key. All of its cell can be touched, the space between the keys too, and a finger that slips a little still types it.
 * [again] repeats while it is held, [held] is what holding it does instead.
 */
@Composable
private fun RowScope.K(
    label: String, size: Int, weight: Float = 1f, icon: Icon? = null, name: String = label, go: Boolean = false, lit: Boolean = false, edge: Boolean = false,
    again: Boolean = false, held: (() -> Unit)? = null, act: () -> Unit,
) {
    val view = LocalView.current
    val now by rememberUpdatedState(act)
    val hold by rememberUpdatedState(held)
    var down by remember { mutableStateOf(false) }
    val inside = when { down || lit -> paint.main; go -> paint.go; else -> paint.dim }
    val on = when { down || lit -> paint.on; go -> paint.onGo; else -> paint.fg }
    val shape = RoundedCornerShape(11.dp)
    Box(Modifier.weight(weight).fillMaxHeight()
        .semantics { role = Role.Button; contentDescription = name; onClick { now(); true } }
        .pointerInput(again) {
            keyPress({ down = it; if (it) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }, again, { hold }) { now() }
        }
        .padding(GAP).background(inside, shape).then(if (edge) Modifier.border(4.dp, paint.fg, shape) else Modifier).padding(horizontal = 2.dp), Alignment.Center) {
        if (icon != null) Draw(icon, size, on) else Words(label, size, colour = on, lines = 1)
    }
}

private suspend fun PointerInputScope.keyPress(down: (Boolean) -> Unit, again: Boolean, held: () -> (() -> Unit)?, act: () -> Unit) = awaitEachGesture {
    val first = awaitFirstDown(false)
    down(true)
    var spent = false
    var left = false
    try {
        if (again) { act(); spent = true }
        var wait = LONG
        while (true) {
            val e = if (!spent || again) withTimeoutOrNull(wait) { awaitPointerEvent() } else awaitPointerEvent()
            if (e == null) {
                // Held long enough to mean something else.
                if (again) { act(); wait = REPEAT } else { held()?.let { it(); down(true) }?.also { spent = true } ?: run { wait = Long.MAX_VALUE / 4 } }
                continue
            }
            val c = e.changes.firstOrNull { it.id == first.id } ?: break
            val slip = c.position - first.position
            if (slip.getDistance() > maxOf(size.width, size.height) * 1.2f) left = true
            if (!c.pressed) { if (!spent && !left && !c.isConsumed) act(); break }
        }
    } finally { down(false) }
}

private val GAP: Dp = 2.5.dp
private const val LONG = 450L
private const val REPEAT = 90L
