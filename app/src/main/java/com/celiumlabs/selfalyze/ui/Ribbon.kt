package com.celiumlabs.selfalyze.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.celiumlabs.selfalyze.data.CALLS
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.engine.Judge
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Where each of the five verdicts sits on a scale of 100. */
val STOPS = listOf(8, 29, 50, 71, 92)

fun time(s: Int) = if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s"

/** The game from left to right: how long you thought, and once the engine is open, how it went. */
private fun DrawScope.strip(g: Game, c: Ink, turning: List<Int>, draw: Float, top: Float, bottom: Float, pad: Float) {
    val n = g.moves.size; val h = size.height; val w = size.width
    fun x(p: Int) = pad + p.toFloat() / n * (w - 2 * pad)
    fun y(v: Double) = top + (h - top - bottom) * (1 - v / 100).toFloat()
    val open = g.opened; val found = if (open) Judge.found(g, turning) else emptySet(); val bw = minOf(2.8.dp.toPx(), (w - 2 * pad) / n * 0.62f)
    val longest = if (g.hasClocks) (1..n).maxOf { g.secondsOn(it) }.coerceIn(20, 240) else 1
    val room = h - bottom - 8.dp.toPx()
    for (p in 1..n) {
        val s = g.secondsOn(p)
        val t = if (!g.hasClocks || s < 0) 0.12f else sqrt(minOf(s, longest).toFloat() / longest)
        val bh = 3.dp.toPx() + t * (room - 7.dp.toPx())
        drawRoundRect((if (g.isMine(p)) c.ink else c.bar).copy(alpha = if (open) 1f - 0.78f * draw else 1f), Offset(x(p) - bw / 2, h - bottom - bh), Size(bw, bh), CornerRadius(bw / 2))
    }
    if (open && g.evals.size > 1) {
        val path = Path().apply { g.evals.forEachIndexed { i, e -> val v = y(Judge.win(Judge.mine(g, e.cp))); if (i == 0) moveTo(x(0), v) else lineTo(x(i), v) } }
        val area = Path().apply { addPath(path); lineTo(x(g.evals.size - 1), y(50.0)); lineTo(x(0), y(50.0)); close() }
        drawPath(area, c.eng.copy(alpha = 0.1f * draw))
        drawLine(c.line, Offset(pad, y(50.0)), Offset(w - pad, y(50.0)), 1.2.dp.toPx())
        val part = if (draw >= 1f) path else Path().also { o -> PathMeasure().apply { setPath(path, false); getSegment(0f, length * draw, o, true) } }
        drawPath(part, c.eng, style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))
    }
    for ((p, note) in g.notes) {
        if (!note.isYours) continue
        val e = g.evals.getOrNull(p)
        if (!open) drawCircle(c.you, 3.6.dp.toPx(), Offset(x(p), 6.dp.toPx()))
        else {
            val w = e?.let { Judge.win(Judge.mine(g, it.cp)) }; val same = w != null && (if (note.call >= 0) Judge.agrees(note.call, w) else p in found)
            // When you and Stockfish say the same, your dot sits on its line.
            val v = y(if (w != null && (same || note.call < 0)) w else STOPS[maxOf(0, note.call)].toDouble())
            if (e != null && note.call >= 0 && !same) drawLine(c.you, Offset(x(p), v), Offset(x(p), y(Judge.win(Judge.mine(g, e.cp)))), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.5.dp.toPx())))
            drawCircle(c.bg, 5.2.dp.toPx(), Offset(x(p), v)); drawCircle(if (same || p in found) c.same else c.you, 3.9.dp.toPx(), Offset(x(p), v))
        }
    }
    if (open && draw >= 1f) for (p in turning) if (p !in found || g.notes[p]?.isYours != true) {
        val o = Offset(x(p), y(Judge.winAt(g, p) ?: 50.0))
        drawCircle(c.bg, 5.dp.toPx(), o); drawCircle(if (p in found) c.same else c.eng, 5.dp.toPx(), o, style = Stroke(2.4.dp.toPx()))
    }
}

/** The same strip, small, for the list of games. */
@Composable
fun MiniRibbon(g: Game, modifier: Modifier = Modifier) {
    val c = ink; val t = remember(g.evals, g.opened) { if (g.opened) Judge.turning(g) else emptyList() }
    Canvas(modifier.fillMaxWidth().height(46.dp)) { strip(g, c, t, 1f, 5.dp.toPx(), 2.dp.toPx(), 2.dp.toPx()) }
}

/** Slide a thumb along it to move through the game. */
@Composable
fun Ribbon(g: Game, ply: Int, draw: Float, turning: List<Int>, modifier: Modifier = Modifier, onPly: (Int) -> Unit) {
    val c = ink; val n = g.moves.size; val feel = LocalHapticFeedback.current
    var held by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(ply); val go by rememberUpdatedState(onPly)
    Box(
        modifier.fillMaxWidth().height(58.dp).background(c.bg)
            .semantics {
                contentDescription = "Move through the game"; stateDescription = if (ply > 0) g.label(ply) else "Start"
                progressBarRangeInfo = ProgressBarRangeInfo(ply.toFloat(), 0f..n.toFloat(), n - 1)
                setProgress { go(it.roundToInt()); true }
            }
            .pointerInput(g.id, n) {
                val pad = 14.dp.toPx()
                fun set(x: Float) { val p = ((x - pad) / (size.width - 2 * pad) * n).roundToInt().coerceIn(0, n); if (p != now) { feel.performHapticFeedback(HapticFeedbackType.TextHandleMove); go(p) } }
                awaitEachGesture {
                    val d = awaitFirstDown(); d.consume(); held = true; set(d.position.x)
                    while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; e.consume(); if (!e.pressed) break; set(e.position.x) }
                    held = false
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            strip(g, c, turning, draw, 9.dp.toPx(), 7.dp.toPx(), 14.dp.toPx())
            val pad = 14.dp.toPx(); val x = pad + ply.toFloat() / n * (size.width - 2 * pad)
            drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(c.you, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            drawCircle(c.bg, 8.dp.toPx(), Offset(x, size.height - 3.dp.toPx())); drawCircle(c.you, 6.dp.toPx(), Offset(x, size.height - 3.dp.toPx()))
        }
        if (held) {
            val s = if (ply > 0) g.secondsOn(ply) else -1
            Box(Modifier.layout { m, k ->
                val b = m.measure(k.copy(minWidth = 0, minHeight = 0)); val pad = 14.dp.toPx(); val x = pad + ply.toFloat() / n * (k.maxWidth - 2 * pad)
                layout(0, 0) { b.place((x - b.width / 2f).roundToInt().coerceIn(8.dp.roundToPx(), maxOf(8.dp.roundToPx(), k.maxWidth - b.width - 8.dp.roundToPx())), -b.height - 4.dp.roundToPx()) }
            }.background(c.ink, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 4.dp)) {
                T((if (ply > 0) g.label(ply) else "Start") + if (s >= 0) ", ${time(s)}" else "", size = 13.0, weight = 600, color = c.bg)
            }
        }
    }
}

/** Your own evaluation bar. Stockfish's red mark only joins it once the engine is open. */
@Composable
fun EvalBar(call: Int, engine: Double?, locked: Boolean, side: Dp, nudge: Boolean, onCall: (Int) -> Unit, flip: Boolean = false) {
    val c = ink; val feel = LocalHapticFeedback.current
    var held by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(call); val set by rememberUpdatedState(onCall); val shut by rememberUpdatedState(locked)
    val unset = call < 0 && engine == null
    val ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    val same = call >= 0 && engine != null && Judge.agrees(call, engine)
    // Agreeing means one mark, not two that nearly touch.
    val v by animateFloatAsState(if (same) (engine!! / 100).toFloat() else (if (call >= 0) STOPS[call] else 50) / 100f, tween(220, easing = ease), label = "you")
    val e by animateFloatAsState(((engine ?: if (call >= 0) STOPS[call].toDouble() else 50.0) / 100).toFloat(), tween(260, easing = ease), label = "engine")
    Box(
        Modifier.width(24.dp).height(side)
            .semantics {
                contentDescription = "Who\u2019s better? Your own evaluation"; stateDescription = if (call < 0) "Not set" else CALLS[call]
                progressBarRangeInfo = ProgressBarRangeInfo((if (call < 0) 2 else call).toFloat(), 0f..4f, 3)
                setProgress { set(it.roundToInt().coerceIn(0, 4)); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(); if (shut) return@awaitEachGesture
                    fun at(y: Float) { val p = 100 - y / size.height * 100; val i = STOPS.indices.minBy { kotlin.math.abs(STOPS[it] - p) }; if (i != now) { feel.performHapticFeedback(HapticFeedbackType.TextHandleMove); set(i) } }
                    d.consume(); held = true; at(d.position.y)
                    while (true) { val m = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; m.consume(); if (!m.pressed) break; at(m.position.y) }
                    held = false
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            if (unset) drawRect(c.soft)
            else {
                val mine = if (flip) Color(0xFF14161C) else Color.White; val theirs = if (flip) Color.White else if (c.night) Color.Black else Color(0xFF14161C)
                drawRect(theirs); drawRect(mine, Offset(0f, h * (1 - e)), Size(w, h * e)); drawRect(c.line, style = Stroke(1.dp.toPx()))
            }
            if (engine != null && !same) drawRect(c.eng, Offset(0f, (h * (1 - e) - 3.dp.toPx()).coerceIn(0f, h - 6.dp.toPx())), Size(w, 6.dp.toPx()))
            if (call >= 0 || engine == null) {
                val y = h * (1 - v); val r = 7.dp.toPx(); val x = w + 6.dp.toPx(); val col = if (same) c.same else c.you.copy(alpha = if (call < 0) 0.45f else 1f)
                drawRoundRect(col, Offset(-r, y - r), Size(x + r, 2 * r), CornerRadius(r))
                val l = if (c.night) Color(0xFF10131C) else Color.White
                for (k in listOf(-2f, 2f)) drawLine(l, Offset(9.dp.toPx(), y + k.dp.toPx()), Offset(x - 9.dp.toPx(), y + k.dp.toPx()), 1.5.dp.toPx())
            }
        }
        if (held || nudge) Box(Modifier.layout { m, k ->
            val b = m.measure(androidx.compose.ui.unit.Constraints())
            layout(0, 0) { b.place(38.dp.roundToPx(), (k.maxHeight * (1 - v) - b.height / 2f).roundToInt().coerceIn(4.dp.roundToPx(), k.maxHeight - b.height - 4.dp.roundToPx())) }
        }.background(c.you, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp).align(Alignment.TopStart)) {
            T(if (call < 0) "Who\u2019s better?" else CALLS[call], size = 15.0, weight = 700, color = if (c.night) Color(0xFF10131C) else Color.White, max = 1)
        }
    }
}
