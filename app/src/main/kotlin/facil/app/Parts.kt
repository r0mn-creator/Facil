package facil.app

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun c(hex: Long) = Color(0xFF000000 or hex)

/** [main] is the colour of what matters most on a screen, [go] of what sets something off. */
class Paint(val bg: Color, val fg: Color, val main: Color, val on: Color, val go: Color, val onGo: Color, val dim: Color)

val Look.paint get() = when (this) {
    Look.YELLOW -> Paint(Color.Black, c(0xFFF6DC), c(0xFFD83D), Color.Black, c(0x7BE08A), Color.Black, c(0x2B2920))
    Look.WHITE -> Paint(Color.Black, Color.White, Color.White, Color.Black, c(0x7BE08A), Color.Black, c(0x2B2920))
    Look.CREAM -> Paint(c(0xFFF6DC), Color.Black, c(0x17324D), Color.White, c(0x14652A), Color.White, c(0xE2D6B0))
}
val red = c(0xD3261B)
val alarm = c(0xA3170E)

/** For apps, and for people without a picture. */
val tiles = listOf(c(0xFFD83D), c(0x7BE08A), c(0xFFB38A), c(0x9FD0FF), c(0xE3B7FF), c(0xFFF6DC))

/**
 * How the window is used: all in one column, two halves next to each other, or two above each other on a half-closed phone.
 * In DESK those two are wide and low, so things to touch go next to each other instead of becoming thin strips.
 */
enum class Split { ONE, SIDE, STACK, DESK }

/** [u] is a hundredth of the width of a column. Every size is given in it, so everything grows with the screen. */
class Room(val u: Dp, val split: Split, val gap: Dp)

val LocalRoom = staticCompositionLocalOf { Room(4.dp, Split.ONE, 0.dp) }
val LocalPaint = staticCompositionLocalOf { Look.YELLOW.paint }

val Number.u: Dp @Composable @ReadOnlyComposable get() = LocalRoom.current.u * this.toFloat()
val split @Composable @ReadOnlyComposable get() = LocalRoom.current.split
val paint @Composable @ReadOnlyComposable get() = LocalPaint.current

/**
 * One screen, as a list of pieces from top to bottom. When there are two halves, the pieces in
 * [first] (what is going on) go in one and the rest (what to touch) in the other, so nothing lies across a hinge.
 * [bar] comes last. [across] puts what to touch side by side when the half is wide and low.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Screen(first: Set<Int>, vararg pieces: @Composable ColumnScope.() -> Unit, across: Boolean = false, bar: (@Composable ColumnScope.() -> Unit)? = null) {
    val room = LocalRoom.current
    val (a, b) = pieces.toList().withIndex().partition { it.index in first }
    val column = @Composable { m: Modifier, l: List<@Composable ColumnScope.() -> Unit> ->
        Column(m, Arrangement.spacedBy(2.6.u, Alignment.CenterVertically), Alignment.CenterHorizontally) { l.forEach { it() } }
    }
    val side = Modifier.fillMaxSize().padding(vertical = 2.5.u, horizontal = maxOf(2.5.u, 16.dp))
    // The keyboard takes the lower half for itself, so everything else shares the upper one: the first pieces
    // take what they need. The halves stay where they are in the tree, or the field would lose its focus.
    val squeezed = WindowInsets.isImeVisible
    val between = Arrangement.spacedBy(if (squeezed) 2.6.u else room.gap)
    when {
        room.split == Split.ONE || b.isEmpty() || a.isEmpty() -> column(side, pieces.toList() + listOfNotNull(bar))
        room.split == Split.SIDE -> Row(side, Arrangement.spacedBy(room.gap)) {
            column(Modifier.weight(1f).fillMaxHeight(), a.map { it.value })
            column(Modifier.weight(1f).fillMaxHeight(), b.map { it.value } + listOfNotNull(bar))
        }
        room.split == Split.DESK -> Column(side, between) {
            column((if (squeezed) Modifier else Modifier.weight(1f)).fillMaxWidth(), a.map { it.value })
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(2.6.u)) {
                val m = Modifier.weight(1f).fillMaxHeight()
                if (across) b.forEach { column(m, listOf(it.value)) } else column(m, b.map { it.value })
                if (bar != null) column(Modifier.width(44.u).fillMaxHeight(), listOf(bar))
            }
        }
        else -> Column(side, between) {
            column((if (squeezed) Modifier else Modifier.weight(1f)).fillMaxWidth(), a.map { it.value })
            column(Modifier.weight(1f).fillMaxWidth(), b.map { it.value } + listOfNotNull(bar))
        }
    }
}

@Composable
fun Line(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(2.6.u), Alignment.CenterVertically, content)

val atkinson = FontFamily(Font(R.font.atkinson_regular, FontWeight.Normal), Font(R.font.atkinson_bold, FontWeight.Bold))

/** Text of [size] units, made smaller only when a word or the whole would not fit. */
@Composable
fun Words(text: String, size: Number, modifier: Modifier = Modifier, colour: Color = paint.fg, align: TextAlign = TextAlign.Center, lines: Int = 2, bold: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val most = size.u
    BoxWithConstraints(modifier, if (align == TextAlign.Start) Alignment.CenterStart else Alignment.Center) {
        val room = constraints
        val style = remember(text, most, room, bold, lines, density) {
            val longest = text.split(' ', '\n').maxByOrNull { it.length }.orEmpty()
            var px = with(density) { most.toPx() }
            fun style() = TextStyle(fontFamily = atkinson, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontSize = with(density) { px.toSp() }, lineHeight = 1.08.em,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
            fun fits(): Boolean {
                val s = style()
                if (measurer.measure(longest, s, maxLines = 1, softWrap = false).size.width > room.maxWidth) return false
                val all = measurer.measure(text, s, constraints = Constraints(maxWidth = room.maxWidth))
                return all.lineCount <= lines && (!room.hasBoundedHeight || all.size.height <= room.maxHeight)
            }
            val least = px * .4f
            while (px > least && !fits()) px *= .94f
            style()
        }
        BasicText(text, style = style.copy(color = colour, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) = Words(text, 12.5, modifier.fillMaxWidth(), paint.main)

@Composable
fun Draw(icon: Icon, size: Number, colour: Color, modifier: Modifier = Modifier) {
    val paths = remember(icon) { icon.shapes.map { PathParser().parsePathString(it.path).toPath().apply { if (it.stroke == 0f && icon.shapes.size == 1) fillType = PathFillType.EvenOdd } to it.stroke } }
    Canvas(modifier.size(size.u)) {
        val k = this.size.minDimension / 24
        scale(k, k, androidx.compose.ui.geometry.Offset.Zero) {
            rotate(icon.turn, androidx.compose.ui.geometry.Offset(12f, 12f)) {
                for ((p, w) in paths) if (w == 0f) drawPath(p, colour) else drawPath(p, colour, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

enum class Kind { MAIN, GO, LINE, STRONG, DIM, STOP, BLACK }

/** The colours of a button: inside, writing, edge. */
@Composable
private fun Kind.colours() = when (this) {
    Kind.MAIN -> Triple(paint.main, paint.on, null)
    Kind.GO -> Triple(paint.go, paint.onGo, null)
    Kind.LINE -> Triple(paint.bg, paint.fg, paint.fg)
    Kind.STRONG -> Triple(paint.bg, paint.main, paint.main)
    Kind.DIM -> Triple(paint.dim, paint.fg, null)
    Kind.STOP -> Triple(red, Color.White, null)
    Kind.BLACK -> Triple(Color.Black, Color.White, Color.White)
}

/** Anything to touch. It can be felt, and holding it down works as well as a tap, since hands are not always quick. */
@Composable
fun Modifier.touch(label: String? = null, act: () -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    return clickable(role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); act() }
        .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
}

/** A button. [tall] puts the icon above the words. [small] is a second, smaller line. */
@Composable
fun Key(
    text: String, icon: Icon? = null, modifier: Modifier = Modifier, kind: Kind = Kind.LINE, size: Number = 11.5, iconSize: Number = 17,
    tall: Boolean = false, small: String? = null, lines: Int = 2, fill: Color? = null, start: Boolean = false, before: (@Composable () -> Unit)? = null, act: () -> Unit,
) {
    val (bg, fg, edge) = if (fill != null) Triple(fill, Color.Black, null) else kind.colours()
    val shape = RoundedCornerShape(6.u)
    val m = modifier.fillMaxWidth().clip(shape).background(bg)
        .then(if (edge != null) Modifier.border(if (kind == Kind.BLACK) 1.8.u else 1.1.u, edge, shape) else Modifier)
        .touch(if (text.isEmpty()) small else null, act)
        .padding(horizontal = if (tall) 2.u else 4.u, vertical = 1.5.u)
    val words = @Composable { w: Modifier ->
        val align = if (start) TextAlign.Start else TextAlign.Center
        Column(w, Arrangement.Center, if (start) Alignment.Start else Alignment.CenterHorizontally) {
            if (text.isNotEmpty()) Words(text, size, Modifier.weight(1f, false), fg, align, lines)
            if (small != null && text.isNotEmpty()) Words(small, 6.8, Modifier, fg, align, 1)
        }
    }
    if (tall) Column(m, Arrangement.spacedBy(1.2.u, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        before?.invoke()
        if (icon != null) Draw(icon, iconSize, fg)
        words(Modifier.weight(1f, false))
    } else Row(m, Arrangement.spacedBy(3.4.u, if (start) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) {
        before?.invoke()
        if (icon != null) Draw(icon, iconSize, fg)
        words(Modifier.weight(1f, start))
    }
}

/** A smaller choice, such as a phrase to try or a setting. */
@Composable
fun Chip(text: String, chosen: Boolean, modifier: Modifier = Modifier, size: Number = 7.6, act: () -> Unit) {
    val shape = RoundedCornerShape(4.u)
    Box(modifier.clip(shape).background(if (chosen) paint.main else paint.bg).border(maxOf(.5.u, 2.dp), if (chosen) paint.main else paint.fg, shape).touch(act = act).padding(horizontal = 2.u, vertical = 1.u), Alignment.Center) {
        Words(text, size, colour = if (chosen) paint.on else paint.fg)
    }
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier, type: KeyboardOptions = KeyboardOptions.Default, done: (() -> Unit)? = null, change: (String) -> Unit) {
    val shape = RoundedCornerShape(4.u)
    val size = with(LocalDensity.current) { maxOf(8.u, 20.dp).toSp() }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(.8.u)) {
        Words(label, 6.4, Modifier.fillMaxWidth(), align = TextAlign.Start, lines = 1)
        BasicTextField(value, change, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true, keyboardOptions = type, keyboardActions = KeyboardActions { done?.invoke() ?: defaultKeyboardAction(androidx.compose.ui.text.input.ImeAction.Next) },
            textStyle = TextStyle(paint.fg, size, FontWeight.Bold, fontFamily = atkinson), cursorBrush = SolidColor(paint.main),
            decorationBox = { inner -> Box(Modifier.border(.9.u, paint.main, shape).heightIn(min = 16.u).padding(horizontal = 3.u, vertical = 1.5.u), Alignment.CenterStart) { inner() } })
    }
}

private val pictures = LruCache<String, Bitmap>(24)

@Composable
fun rememberPicture(uri: Uri?, size: Int): Bitmap? {
    if (uri == null) return null
    val context = LocalContext.current
    val key = "$uri/$size"
    return produceState(pictures[key], key) {
        if (value == null || pictures[key] == null) value = withContext(Dispatchers.IO) { context.picture(uri, size) }?.also { pictures.put(key, it) }
    }.value
}

/** Someone's photo, or a big first letter on their own colour. */
@Composable
fun Face(c: Contact, modifier: Modifier = Modifier, letter: Number = 30, sharp: Int = 480) = Face(c.name, c.id, rememberPicture(c.photo, sharp), modifier, letter)

@Composable
fun Face(name: String, id: String, photo: Bitmap?, modifier: Modifier = Modifier, letter: Number = 30) {
    Box(modifier.clip(RoundedCornerShape(5.u)).background(tiles[(id.hashCode() and 0xffff) % tiles.size]).clipToBounds(), Alignment.Center) {
        if (photo != null) Image(photo.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        else name.firstOrNull { it.isLetter() }?.let { Words("${it.uppercaseChar()}", letter, Modifier.semantics { contentDescription = "" }, Color.Black, lines = 1) }
            ?: Draw(Icons.people, letter.toFloat() * .8f, Color.Black)
    }
}
