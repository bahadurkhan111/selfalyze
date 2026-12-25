package com.celiumlabs.selfalyze.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.celiumlabs.selfalyze.R
import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.chess.Sq
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class Arrow(val from: Int, val to: Int, val color: Color)

private class Pc(val id: Int, val code: Int, val sq: Int)

fun pieceArt(code: Int): Int = when (code) {
    Piece.PAWN -> R.drawable.piece_wp; Piece.KNIGHT -> R.drawable.piece_wn; Piece.BISHOP -> R.drawable.piece_wb; Piece.ROOK -> R.drawable.piece_wr; Piece.QUEEN -> R.drawable.piece_wq; Piece.KING -> R.drawable.piece_wk
    Piece.PAWN or Piece.BLACK -> R.drawable.piece_bp; Piece.KNIGHT or Piece.BLACK -> R.drawable.piece_bn; Piece.BISHOP or Piece.BLACK -> R.drawable.piece_bb
    Piece.ROOK or Piece.BLACK -> R.drawable.piece_br; Piece.QUEEN or Piece.BLACK -> R.drawable.piece_bq; else -> R.drawable.piece_bk
}

private val slide = CubicBezierEasing(0.3f, 0.7f, 0.3f, 1f)

/** The one board in the app. Pieces slide when a position changes, and a piece can be tapped or dragged. */
@Composable
fun Board(
    pos: Position, side: Dp, flip: Boolean, modifier: Modifier = Modifier,
    last: List<Int> = emptyList(), hot: List<Int> = emptyList(), pick: Int = -1, to: List<Int> = emptyList(), keep: Set<Int>? = null,
    arrows: List<Arrow> = emptyList(), frozen: Boolean = false, onTouch: ((Int, Boolean) -> Unit)? = null,
) {
    val c = ink
    val px = with(LocalDensity.current) { side.toPx() }; val cell = px / 8
    fun spot(s: Int): Offset { val f = Sq.file(s); val r = Sq.rank(s); return if (flip) Offset((7 - f) * cell, r * cell) else Offset(f * cell, (7 - r) * cell) }

    // Match each piece to where it was, so a move slides and a jump through the game doesn't scatter them.
    val memory = remember { arrayOf(emptyList<Pc>()) }; val ids = remember { intArrayOf(0) }
    val board = pos.board.toList()
    val (pieces, many) = remember(board) {
        val old = memory[0].toMutableList(); val want = board.withIndex().filter { it.value != 0 }
        val out = ArrayList<Pc>(); val rest = ArrayList<IndexedValue<Int>>()
        for (w in want) { val i = old.indexOfFirst { it.sq == w.index && it.code == w.value }; if (i >= 0) out += old.removeAt(i) else rest += w }
        for (w in rest) {
            val o = old.filter { it.code == w.value }.minByOrNull { abs(Sq.file(it.sq) - Sq.file(w.index)) + abs(Sq.rank(it.sq) - Sq.rank(w.index)) }
            if (o != null) { old.remove(o); out += Pc(o.id, o.code, w.index) } else out += Pc(ids[0]++, w.value, w.index)
        }
        memory[0] = out
        out.sortedBy { it.id } to (rest.size > 3)
    }
    var drag by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    val touch by rememberUpdatedState(onTouch); val picked by rememberUpdatedState(pick); val still by rememberUpdatedState(frozen); val turned by rememberUpdatedState(flip)

    Box(
        modifier.size(side).clipToBounds().semantics { contentDescription = "Board. ${if (pos.whiteToMove) "White" else "Black"} to move" }
            .then(if (onTouch == null) Modifier else Modifier.pointerInput(side) {
                fun at(o: Offset): Int {
                    if (o.x < 0 || o.y < 0 || o.x >= px || o.y >= px) return -1
                    val f = (o.x / cell).toInt(); val r = (o.y / cell).toInt()
                    return if (turned) Sq.of(7 - f, r) else Sq.of(f, 7 - r)
                }
                awaitEachGesture {
                    val d = awaitFirstDown(); d.consume()
                    val from = at(d.position); if (from < 0) return@awaitEachGesture
                    touch?.invoke(from, false)
                    var moved = false
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                        e.consume()
                        if (!e.pressed) { if (moved) at(e.position).let { s -> if (s >= 0 && s != from) touch?.invoke(s, true) }; break }
                        if (at(e.position) != from) moved = true
                        if (moved && picked >= 0 && !still) drag = picked to e.position
                    }
                    drag = null
                }
            }),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sq = Size(cell, cell)
            drawRect(c.sqLight)
            for (s in 0..63) if ((Sq.file(s) + Sq.rank(s)) % 2 == 0) drawRect(c.sqDark, spot(s), sq)
            last.forEach { drawRect(c.last, spot(it), sq) }
            hot.forEach { drawRect(Color(0x42D0341F), spot(it), sq) }
            if (pick >= 0) drawRect(Color(0x662340D6), spot(pick), sq)
            to.forEach { drawCircle(Color(0xAA2340D6), cell * 0.13f, spot(it) + Offset(cell / 2, cell / 2)) }
        }
        for (p in pieces) key(p.id) {
            val held = drag?.takeIf { it.first == p.sq }
            val o by animateOffsetAsState(spot(p.sq), if (many) snap() else tween(170, easing = slide), label = "piece")
            val a by animateFloatAsState(if (keep != null && p.sq !in keep) 0.14f else 1f, tween(200), label = "fade")
            Image(
                painterResource(pieceArt(p.code)), null,
                Modifier.size(side / 8).graphicsLayer {
                    if (held != null) { translationX = held.second.x - cell / 2; translationY = held.second.y - cell * 0.95f; scaleX = 1.7f; scaleY = 1.7f }
                    else { translationX = o.x; translationY = o.y; scaleX = 1.13f; scaleY = 1.13f }
                    alpha = a
                },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            arrows.forEach { arrow(spot(it.from) + Offset(cell / 2, cell / 2), spot(it.to) + Offset(cell / 2, cell / 2), it.color, cell) }
            if (frozen) drawRect(c.you, style = Stroke(8.dp.toPx()))
        }
    }
}

private fun DrawScope.arrow(a: Offset, b: Offset, col: Color, cell: Float) {
    val t = atan2(b.y - a.y, b.x - a.x); val d = Offset(cos(t), sin(t)); val n = Offset(-d.y, d.x)
    val tip = b - d * (cell * 0.12f); val base = tip - d * (cell * 0.4f)
    drawLine(col, a + d * (cell * 0.26f), base, cell * 0.17f, StrokeCap.Round)
    drawPath(Path().apply { moveTo(tip.x, tip.y); (base + n * (cell * 0.25f)).let { lineTo(it.x, it.y) }; (base - n * (cell * 0.25f)).let { lineTo(it.x, it.y) }; close() }, col)
}
