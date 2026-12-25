package com.celiumlabs.selfalyze.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.celiumlabs.selfalyze.App
import com.celiumlabs.selfalyze.Branch
import com.celiumlabs.selfalyze.Desk
import com.celiumlabs.selfalyze.data.CALLS
import com.celiumlabs.selfalyze.data.CalcLine
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.MISSES
import com.celiumlabs.selfalyze.data.Note
import com.celiumlabs.selfalyze.data.PASS
import com.celiumlabs.selfalyze.engine.Judge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** One move you can tap. The current one is filled in. */
@Composable
private fun Move(text: String, current: Boolean, modifier: Modifier = Modifier, size: Double = 15.5, weight: Int = 500, color: androidx.compose.ui.graphics.Color = ink.ink, fill: androidx.compose.ui.graphics.Color = ink.ink, struck: Boolean = false, onClick: () -> Unit) {
    val c = ink
    Box(
        modifier.tap(onClick = onClick)
            .then(if (current && struck) Modifier.border(2.dp, c.you, RoundedCornerShape(5.dp)) else if (current) Modifier.background(fill, RoundedCornerShape(5.dp)) else Modifier)
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .then(if (struck) Modifier.drawWithContent { drawContent(); drawLine(c.eng, Offset(-1.dp.toPx(), this.size.height * 0.54f), Offset(this.size.width + 1.dp.toPx(), this.size.height * 0.5f), 2.5.dp.toPx(), StrokeCap.Round) } else Modifier),
    ) { T(text, size = size, weight = weight, color = if (current && !struck) c.bg else color, lh = 1.3, max = 1) }
}

private fun say(s: String) = if (s == PASS) "pass" else s

@Composable
fun RedLink(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = ink.eng, onClick: () -> Unit) =
    Box(modifier.tap(onClick = onClick).padding(vertical = 8.dp)) { T(text, weight = 700, color = color, deco = TextDecoration.Underline) }

/** The teacher's circle, drawn a little unevenly on purpose. */
private fun Modifier.circled(color: androidx.compose.ui.graphics.Color, draw: Float, odd: Boolean) = drawBehind {
    val l = -9.dp.toPx(); val t = -6.dp.toPx(); val w = size.width - 2 * l; val h = size.height - 2 * t
    fun x(v: Float) = l + v / 100 * w
    fun y(v: Float) = t + v / 40 * h
    val p = Path().apply {
        if (odd) { moveTo(x(80f), y(5f)); cubicTo(x(48f), y(-3f), x(6f), y(3f), x(3f), y(20f)); cubicTo(x(1f), y(36f), x(40f), y(41f), x(68f), y(38f)); cubicTo(x(95f), y(35f), x(103f), y(22f), x(94f), y(11f)); cubicTo(x(86f), y(3f), x(60f), y(2f), x(40f), y(5f)) }
        else { moveTo(x(14f), y(9f)); cubicTo(x(38f), y(-1f), x(92f), y(1f), x(97f), y(17f)); cubicTo(x(101f), y(34f), x(60f), y(41f), x(30f), y(38f)); cubicTo(x(6f), y(36f), x(-3f), y(24f), x(5f), y(13f)); cubicTo(x(11f), y(5f), x(40f), y(1f), x(66f), y(4f)) }
    }
    val o = if (draw >= 1f) p else Path().also { q -> PathMeasure().apply { setPath(p, false); getSegment(0f, length * draw, q, true) } }
    if (draw > 0f) drawPath(o, color, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
}

/** The whole game, set like an annotated chess book: your words in blue, Stockfish's in red. */
@Composable
fun Page(app: App, desk: Desk, turning: List<Int>, scroll: ScrollState, nudge: () -> Unit, modifier: Modifier = Modifier) {
    val g = desk.g; val c = ink
    val spots = remember(desk) { mutableStateMapOf<Int, Pair<Float, Boolean>>() }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    LaunchedEffect(desk.jump) {
        if (desk.jump == 0 && desk.on == 0 || desk.top) { if (desk.top) scroll.scrollTo(0); return@LaunchedEffect }
        if (desk.on == 0) { scroll.animateScrollTo(0); return@LaunchedEffect }
        val (y, block) = snapshotFlow { spots[desk.on] }.first { it != null }!!
        val target = (y - with(density) { (if (block) 0.dp else 27.dp).toPx() }).toInt().coerceAtLeast(0)
        if (kotlin.math.abs(target - scroll.value) > with(density) { 900.dp.toPx() }) scroll.scrollTo(target) else scroll.animateScrollTo(target, tween(180))
    }
    fun Modifier.spot(ply: Int, block: Boolean) = onGloballyPositioned { k -> root?.takeIf { it.isAttached }?.let { r -> val y = r.localPositionOf(k, Offset.Zero).y; 
        val old = spots[ply]
        if (old != y to block) {
            spots[ply] = y to block
            // Red text can arrive above the move you're reading. Keep that move where it is.
            if (old != null && ply == desk.on && !desk.top && scroll.value > 0 && !scroll.isScrollInProgress && kotlin.math.abs(old.first - y) > 1f) scroll.dispatchRawDelta(y - old.first)
        }
    } }

    Column(modifier.fillMaxWidth().verticalScroll(scroll)) {
        Column(Modifier.fillMaxWidth().onPlaced { root = it }.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)) {
            if (g.opened) Summary(app, desk, turning)
            var p = 1; var k = 0
            while (p <= g.moves.size) {
                if (isBlock(g, p, turning)) { val at = p; val i = k++; Block(desk, at, i, turning, Modifier.spot(at, true), nudge); p++; continue }
                val from = p
                while (p <= g.moves.size && !isBlock(g, p, turning)) p++
                val to = p
                FlowRow(Modifier.padding(horizontal = 0.dp)) {
                    for (q in from until to) {
                        Row(Modifier.spot(q, false), verticalAlignment = Alignment.CenterVertically) {
                            val n = if (q % 2 == 1) "${(q + 1) / 2}." else if (q == from) "${q / 2}..." else null
                            if (n != null) T(n, Modifier.padding(start = 3.dp), size = 14.0, color = c.mute, lh = 1.3)
                            Move(g.moves[q - 1], desk.ply == q && desk.br == null) { desk.goTo(q, false) }
                            Spacer(Modifier.padding(end = 3.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun isBlock(g: Game, p: Int, turning: List<Int>) = g.notes[p]?.isEmpty == false || (g.opened && p in turning)

@Composable
private fun Summary(app: App, desk: Desk, turning: List<Int>) {
    val g = desk.g; val c = ink; val hits = remember(g.evals, g.notes, g.lineChecks, turning) { Judge.found(g, turning) }; val found = hits.size; val missed = turning.filter { it !in hits }
    Column(Modifier.fillMaxWidth().drawBehind { drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(bottom = 12.dp)) {
        when {
            desk.failed && !g.checked -> { Headline("Stockfish stopped on this phone."); T("Close the game and open it again to carry on.", Modifier.padding(top = 6.dp), color = c.mute) }
            g.evals.size < g.positions.size -> { Headline("Stockfish is reading your game."); T("Move ${(g.evals.size + 1) / 2} of ${(g.moves.size + 1) / 2}. Its marks appear as it goes.", Modifier.padding(top = 6.dp), color = c.mute) }
            else -> {
                Headline(when { turning.isEmpty() -> "No move of yours decided this game."; turning.size == 1 -> if (found == 1) "You found the moment that decided this game." else "One moment decided this game, and you missed it."; found == turning.size -> "You found all ${turning.size} moments that decided this game."; else -> "You found $found of the ${turning.size} moments that decided this game." })
                val hold = Judge.lastHold(g)
                val say = listOfNotNull(
                    Judge.turned(g, turning)?.text,
                    if (turning.isEmpty() && g.outcome == "loss") "It slipped away a little at a time." else hold?.takeIf { turning.isNotEmpty() }?.let { "You could still hold until move ${(it + 1) / 2}." },
                    if (!g.checked) "Stockfish is looking again at the big ones." else null,
                )
                if (say.isNotEmpty()) T(say.joinToString(" "), Modifier.padding(top = 6.dp), color = c.mute)
                if (turning.isNotEmpty()) RedLink(when (missed.size) { 0 -> "Start with move ${(turning.first() + 1) / 2}"; 1 -> "See the one you missed"; else -> "See the biggest one you missed" }) { desk.goTo(missed.firstOrNull() ?: turning.first()) }
                val same = remember(g.id, app.games.size) { app.sameBefore(g) }
                if (same != null) RedLink("You\u2019ve been in this opening ${if (same.third == 1) "once" else "${same.third} times"} before. See the last one", color = c.ink) { app.open(same.first.id, same.second) }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Block(desk: Desk, p: Int, i: Int, turning: List<Int>, modifier: Modifier, nudge: () -> Unit) {
    val g = desk.g; val c = ink; val n = g.notes[p] ?: Note(); val lv = g.levels[p] ?: 0
    val loss = if (g.opened) Judge.loss(g, p) else null
    val marked = g.opened && (p in turning || p in g.had)
    val fixed = marked && loss != null && desk.correction(p) && (loss >= 4 || p in turning)
    val say = remember(g.evals, g.notes, g.lineChecks, turning, marked) { if (marked) Judge.head(g, p, turning) else null }
    // The red pen goes down the page once, when the engine is opened.
    val pen = remember(desk) { Animatable(1f) }; val words = remember(desk) { Animatable(1f) }
    LaunchedEffect(desk.reveal) { if (desk.reveal > 0) { pen.snapTo(0f); words.snapTo(0f); delay(1100L + minOf(i, 6) * 160L); pen.animateTo(1f, tween(500)); words.animateTo(1f, tween(400)) } }
    Column(modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Move(g.label(p) + n.mark, desk.ply == p && desk.br == null, if (fixed) Modifier.circled(if (say?.same == true) c.same else c.eng, pen.value, i % 2 == 1) else Modifier, size = 20.0, weight = 800) { desk.goTo(p, false) }
            Spacer(Modifier.weight(1f))
            if (marked && loss != null) {
                val a = Judge.mine(g, g.evals[p - 1].cp); val b = Judge.mine(g, g.evals[p].cp)
                T(if (fixed) "${Judge.show(a)} to ${Judge.show(b)}" else Judge.show(b), Modifier.alpha(words.value), size = 15.0, weight = 700, color = c.eng, align = TextAlign.End)
            } else if (n.call >= 0) T(CALLS[n.call], size = 15.0, weight = 700, color = c.you)
            else if (!g.opened) Box(Modifier.tap { desk.goTo(p, false); nudge() }.padding(vertical = 4.dp)) { T("Who\u2019s better?", size = 15.0, weight = 700, color = c.mute) }
        }
        if (n.text.isNotBlank()) T(n.text, Modifier.padding(start = 4.dp), weight = 500, color = c.you, lh = 1.5)
        // Where you agree comes first, right under your own words. What differs comes after it.
        if (say?.same == true) T(say.text, Modifier.padding(start = 4.dp).alpha(words.value), weight = 600, color = c.same, lh = 1.5)
        n.lines.forEachIndexed { li, l -> LineRow(desk, p, li, l) }
        if (marked) Column(Modifier.padding(start = 4.dp).alpha(words.value)) {
            if (say?.same == false) T(say.text, weight = 500, color = c.eng, lh = 1.5)
            if (fixed) {
                val best = Judge.best(g, p).orEmpty(); val num = g.label(p).substringBefore(' ')
                val known = remember(g.notes, g.evals) { best in Judge.said(g, p) }
                if (lv == 0) RedLink(if (known) "Show why" else "Show the move") { desk.show(p); if (known) desk.show(p) }
                else {
                    T(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append("$num $best") }; if (lv > 1) append(" " + Judge.why(g, p).let { if (known) it.replaceFirst("was the move.", "is right.") else it }) }, Modifier.padding(top = 4.dp), weight = 500, color = c.eng, lh = 1.5)
                    if (lv == 1) RedLink("Show why") { desk.show(p) }
                    else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            MISSES.forEachIndexed { j, m ->
                                val on = g.misses[p] == j
                                Box(Modifier.tap { desk.missed(p, j) }.drawBehind { if (on) drawLine(c.ink, Offset(0f, size.height - 4.dp.toPx()), Offset(size.width, size.height - 4.dp.toPx()), 2.dp.toPx()) }.padding(vertical = 9.dp)) { T(m, size = 15.0, weight = 600, color = if (on) c.ink else c.mute) }
                            }
                        }
                        g.rules[p]?.let { T("Next time I will $it", weight = 500, color = c.you, lh = 1.5) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineRow(desk: Desk, p: Int, li: Int, l: CalcLine) {
    val g = desk.g; val c = ink; val check = if (g.opened && !l.after) g.lineChecks[App.key(p, l.san)] else null
    val b = desk.br?.takeIf { it.ply == p && it.line == li }
    FlowRow(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        l.san.forEachIndexed { i, s ->
            val q = p + i; val struck = check?.at == i
            Move((if (q % 2 == 1) "${(q + 1) / 2}. " else if (i == 0) "${q / 2}... " else "") + say(s), b?.at == i + 1, Modifier.padding(end = 3.dp), weight = 600, color = c.you, fill = c.you, struck = struck) { desk.jumpTo(Branch(p, li, i + 1)) }
            if (struck) T(check!!.better, Modifier.padding(start = 3.dp, end = 5.dp, top = 3.dp), size = 15.5, weight = 800, color = c.eng, lh = 1.3)
        }
        if (l.call >= 0) T((if (check != null) "you said " else "") + CALLS[l.call].lowercase(), Modifier.padding(start = 4.dp, top = 4.dp), size = 14.0, color = c.mute, lh = 1.3)
    }
    if (g.opened && !l.after) {
        if (check != null) T((if (check.at > 0 && check.yours && l.san.first() == Judge.best(g, p)) "Your idea was right, but the line slips later. " else "") + Judge.sayLine(check, l.call), Modifier.padding(start = 4.dp), weight = 500, color = if (check.at < 0 && (l.call < 0 || Judge.agrees(l.call, Judge.win(check.end)))) c.same else c.eng, lh = 1.5)
        else T("Stockfish is walking this line.", Modifier.padding(start = 4.dp), color = c.mute)
    }
}
