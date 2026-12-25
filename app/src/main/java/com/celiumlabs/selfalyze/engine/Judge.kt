package com.celiumlabs.selfalyze.engine

import com.celiumlabs.selfalyze.chess.Move
import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.data.CALLS
import com.celiumlabs.selfalyze.data.Eval
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.LineCheck
import com.celiumlabs.selfalyze.data.PASS
import kotlin.math.abs
import kotlin.math.exp

/** Turns Stockfish's numbers into words. Pure functions, so every rule here can be tested. */
object Judge {
    /** A mate in n is stored as 10000 minus n. */
    const val MATE = 10_000

    /** Winning chances out of 100, on the curve Lichess uses. */
    fun win(cp: Int): Double = 50 + 50 * (2 / (1 + exp(-0.00368208 * cp.coerceIn(-1000, 1000))) - 1)

    fun bucket(win: Double) = when { win < 20 -> 0; win < 40 -> 1; win <= 60 -> 2; win <= 80 -> 3; else -> 4 }

    fun show(cp: Int): String = when {
        abs(cp) > 9000 -> (if (cp < 0) "-" else "") + "mate in ${maxOf(1, MATE - abs(cp))}"
        else -> { val t = Math.round(cp / 10.0) / 10.0; (if (t > 0) "+" else "") + String.format(java.util.Locale.US, "%.1f", if (t == 0.0) 0.0 else t) }
    }

    /** Your side of a White-sided score. */
    fun mine(g: Game, cp: Int) = if (g.userIsWhite) cp else -cp
    fun winAt(g: Game, ply: Int): Double? = g.evals.getOrNull(ply)?.let { win(mine(g, it.cp)) }

    /** How much winning chance a move of yours gave away, or null while Stockfish hasn't reached it. */
    fun loss(g: Game, ply: Int): Double? {
        val a = winAt(g, ply - 1) ?: return null
        val b = winAt(g, ply) ?: return null
        return (if (g.isMine(ply)) a - b else b - a).coerceAtLeast(0.0)
    }

    fun best(g: Game, ply: Int): String? = g.evals.getOrNull(ply - 1)?.pv?.firstOrNull()?.let { u -> san(g.positions[ply - 1], u) }

    fun san(p: Position, uci: String): String? = Move.fromUci(uci)?.takeIf { p.isLegal(it) }?.let { p.san(it) }

    fun sans(p: Position, pv: List<String>, max: Int = 8): List<String> {
        val out = ArrayList<String>(); var q = p
        for (u in pv.take(max)) { val m = Move.fromUci(u)?.takeIf { q.isLegal(it) } ?: break; out += q.san(m); q = q.play(m) }
        return out
    }

    /** The moves of yours that decided the game: each gave away a tenth of the winning chances or more. Biggest first. */
    fun turning(g: Game): List<Int> = (1..g.moves.size).filter { g.isMine(it) }
        .mapNotNull { p -> loss(g, p)?.takeIf { it >= 10 && best(g, p) != g.moves[p - 1] }?.let { p to it } }
        .sortedByDescending { it.second }.take(6).map { it.first }

    /** The last move of yours that could still have held a lost game. */
    fun lastHold(g: Game): Int? {
        if (g.outcome != "loss") return null
        return (g.moves.size downTo 1).firstOrNull { g.isMine(it) && (winAt(g, it - 1) ?: 0.0) >= 40 }
    }

    /** The positions along a line, starting from the one before its first move. */
    fun walk(from: Position, san: List<String>): List<Position> {
        val out = arrayListOf(from)
        for (s in san) { val p = out.last(); out += if (s == PASS) p.pass() ?: break else p.play(p.parseSan(s) ?: break) }
        return out
    }

    /**
     * Finds where a line of yours stops working. [evals] holds one score per position in the line.
     * Your own move has to give away a tenth of the winning chances to count. A reply you gave the other side
     * has to be further off, because the first choice is often one of several good moves.
     */
    fun line(g: Game, from: Position, san: List<String>, evals: List<Eval>): LineCheck {
        val fens = walk(from, san)
        val me = if (g.userIsWhite) 0 else 1
        val w = evals.map { win(mine(g, it.cp)) }
        val end = evals.last()
        val next = end.pv.firstOrNull()?.let { san(fens.last(), it) }.orEmpty()
        for (i in san.indices) {
            if (san[i] == PASS || san.getOrNull(i - 1) == PASS) continue
            val yours = fens[i].turn == me
            val loss = if (yours) w[i] - w[i + 1] else w[i + 1] - w[i]
            val best = evals[i].pv.firstOrNull()?.let { san(fens[i], it) } ?: continue
            if (loss >= (if (yours) 10 else 15) && bucket(w[i]) != bucket(w[i + 1]) && best != san[i])
                return LineCheck(i, yours, best, mine(g, evals[i].cp), mine(g, evals[i + 1].cp), mine(g, end.cp), next)
        }
        return LineCheck(-1, true, "", 0, 0, mine(g, end.cp), next)
    }

    fun stands(cp: Int): String = when (bucket(win(cp))) { 0 -> "losing for you"; 1 -> "worse for you"; 2 -> "level"; 3 -> "better for you"; else -> "winning for you" }

    /** One line, in Stockfish's red. */
    fun sayLine(c: LineCheck, call: Int): String = when {
        c.at >= 0 && c.yours -> "${c.better} was the move there. It keeps ${show(c.keeps)}. Yours drops to ${show(c.drops)}."
        c.at >= 0 -> "You gave them a weak reply. They have ${c.better}, and it\u2019s ${show(c.keeps)}, not ${show(c.drops)}."
        else -> {
            val real = bucket(win(c.end)); val wrong = call >= 0 && call != real
            (if (wrong) "Your moves hold. You said ${CALLS[call].lowercase()}. " else "This line holds. ") + "It ends ${stands(c.end)}, ${show(c.end)}." + if (c.next.isNotEmpty()) " Next comes ${c.next}." else ""
        }
    }

    /** The first thing the red pen says about a move, before it gives anything away. */
    fun head(g: Game, ply: Int, turning: List<Int> = turning(g)): String {
        val n = g.notes[ply]; val had = ply in g.had
        val loss = loss(g, ply) ?: return "Stockfish is still reading this move."
        val now = winAt(g, ply)!!; val real = bucket(now); val played = g.moves[ply - 1]; val best = best(g, ply)
        val wrongCall = n != null && n.call >= 0 && n.call != real
        val stands = stands(mine(g, g.evals[ply].cp))
        if (!g.isMine(ply)) return when {
            wrongCall -> "You said ${CALLS[n!!.call].lowercase()}. It\u2019s $stands."
            loss >= 10 -> "This was their mistake."
            else -> "You read this one right."
        }
        if (ply in turning) return when {
            !had && ply == turning.first() && g.outcome == "loss" && real <= 1 -> "This move lost the game, and you wrote nothing here."
            !had -> if (loss >= 18) "You wrote nothing here, and it was a big one." else "You wrote nothing here."
            n?.lines?.any { !it.after && it.san.firstOrNull() == best } == true -> "You looked at the right move and played another."
            wrongCall -> "Right place. But after $played it was $stands, and you said ${CALLS[n!!.call].lowercase()}."
            else -> "Right place. This one cost you."
        }
        return when {
            best == played -> "Nothing wrong here. $played was the best move."
            loss < 4 -> "Nothing wrong here. $played was good enough."
            wrongCall -> "$played was fine. But it\u2019s $stands, and you said ${CALLS[n!!.call].lowercase()}."
            else -> "It cost less than the others."
        }
    }

    /** Why the better move is better, read off Stockfish's own line after yours. */
    fun why(g: Game, ply: Int): String {
        val after = g.positions[ply]; val pv = g.evals.getOrNull(ply)?.pv.orEmpty()
        val line = sans(after, pv, 6)
        val good = sans(g.positions[ply - 1], g.evals[ply - 1].pv, 4).drop(1)
        val sb = StringBuilder("was the move.")
        if (good.isNotEmpty()) sb.append(" It goes on ${good.joinToString(" ")}.")
        if (line.isEmpty()) return sb.toString()
        val r = Move.fromUci(pv.first())!!
        val hit = after.captured(r); val cp = mine(g, g.evals[ply].cp)
        sb.append(" After ${g.moves[ply - 1]}, ${line.first()}")
        sb.append(
            when {
                cp < -9000 -> " starts a forced mate."
                hit != 0 -> " takes your ${Piece.name(hit)}" + (cost(after, pv)?.let { ", and you end up $it down." } ?: ".")
                else -> " is strong" + (cost(after, pv)?.let { ", and you lose $it." } ?: ".")
            },
        )
        if (line.size > 1) sb.append(" Then ${line.drop(1).joinToString(" ")}.")
        return sb.toString()
    }

    /** Material you lose along a line, counted only where the captures have stopped. Null when it's nothing. */
    private fun cost(from: Position, pv: List<String>): String? {
        val me = 1 - from.turn
        fun bal(p: Position) = p.material(me) - p.material(1 - me)
        var p = from; var quiet = from
        for (u in pv.take(9)) {
            val m = Move.fromUci(u)?.takeIf { p.isLegal(it) } ?: break
            val cap = p.isCapture(m); if (!cap) quiet = p
            p = p.play(m)
        }
        fun rooks(p: Position, side: Int) = p.board.count { it == Piece.make(Piece.ROOK, side) }
        val exchange = (rooks(from, me) - rooks(quiet, me)) - (rooks(from, 1 - me) - rooks(quiet, 1 - me)) == 1
        return when (val d = bal(from) - bal(quiet)) { in Int.MIN_VALUE..0 -> null; 1 -> "a pawn"; 2 -> if (exchange) "the exchange" else "two pawns"; 3 -> "a piece"; 4 -> "a piece and a pawn"; 5 -> "a rook"; in 6..8 -> "heavy material"; else -> if (d >= 9) "a queen" else null }
    }
}
