package com.celiumlabs.selfalyze

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.celiumlabs.selfalyze.chess.Move
import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.chess.Sq
import com.celiumlabs.selfalyze.data.CalcLine
import com.celiumlabs.selfalyze.data.Eval
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.Note
import com.celiumlabs.selfalyze.data.PASS
import com.celiumlabs.selfalyze.engine.Judge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where you are inside one of your lines: the move it replaces, which line, and how many moves in. */
data class Branch(val ply: Int, val line: Int, val at: Int)

/** One game on the board. Playing a move writes it down; nothing here ever moves the board itself. */
class Desk(private val app: App, val id: String) {
    val g: Game get() = app.game(id) ?: gone
    private val gone = Game(id = id, playedAt = 0, white = "", black = "", outcome = "draw", moves = listOf("e4"))

    var ply by mutableIntStateOf(0)
    var br by mutableStateOf<Branch?>(null)
    var pick by mutableIntStateOf(-1)
    /** You touched the side that has just moved, so your next move replaces that one. */
    var instead by mutableStateOf(false)
    var freeze by mutableStateOf(false)
    var fade by mutableStateOf(false)
    var typing by mutableStateOf(false)
    var sheet by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var answer by mutableStateOf<Pair<String, Eval>?>(null)
    var failed by mutableStateOf(false)
    /** Goes up once when the engine is opened, to play the red pen once. */
    var reveal by mutableIntStateOf(0)
    /** Goes up when the page should bring the current move into view. */
    var jump by mutableIntStateOf(0)
    var top by mutableStateOf(false)
    var promote by mutableStateOf<Pair<Int, Int>?>(null)

    private var asking: Job? = null
    private var testing: Job? = null

    val line: CalcLine? get() = br?.let { g.notes[it.ply]?.lines?.getOrNull(it.line) }
    val path: List<String> get() = br?.let { b -> line?.san?.take(b.at) } ?: emptyList()
    val base: Position get() = br?.let { g.positions[it.ply - 1] } ?: if (instead) g.positions[ply - 1] else g.positions[ply]
    /** The position in your head, which is not always the one on the board. */
    val here: Position get() = if (br == null) base else Judge.walk(base, path).last()
    val frozen: Boolean get() = freeze && br != null
    /** The move that a note, a verdict or a mark goes on. */
    val on: Int get() = br?.ply ?: ply
    val call: Int get() = if (br != null) line?.call ?: -1 else g.notes[ply]?.call ?: -1

    private fun note(p: Int, f: (Note) -> Note) = app.update(id) { g ->
        val n = f(g.notes[p] ?: Note())
        g.copy(notes = if (n.isEmpty) g.notes - p else g.notes + (p to n))
    }

    private fun clear() { pick = -1; instead = false; promote = null }

    /** Back leaves whatever is open on top first. */
    fun back(): Boolean = when {
        typing -> { typing = false; true }
        sheet -> { sheet = false; true }
        br != null -> { br = null; freeze = false; clear(); true }
        else -> false
    }

    fun goTo(p: Int, scroll: Boolean = true) { br = null; freeze = false; clear(); ply = p.coerceIn(0, g.moves.size); top = false; if (scroll) jump++ }

    fun step(n: Int) {
        clear(); top = false
        val b = br
        if (b != null) {
            val size = line?.san?.size ?: 0
            when {
                n > 0 && b.at < size -> br = b.copy(at = b.at + 1)
                n > 0 -> { br = null; freeze = false }
                b.at > 1 -> br = b.copy(at = b.at - 1)
                else -> { br = null; freeze = false; ply = b.ply - 1 }
            }
            if (br != null) ask()
        } else ply = (ply + n).coerceIn(0, g.moves.size)
        jump++
    }

    fun jumpTo(b: Branch) { clear(); br = b; ply = b.ply; top = false; ask() }

    // The board

    /** A finger on a square. [drop] is true when a piece was dragged there. */
    fun touch(s: Int, drop: Boolean) {
        if (sheet) return
        if (g.opened && br == null && !instead && (g.levels[ply] ?: 0) > 0 && correction(ply)) instead = true
        val p = here
        if (pick >= 0 && pick != s) {
            if (p.isPromotion(pick, s)) { promote = pick to s; return }
            p.find(pick, s)?.let { m -> pick = -1; add(p.san(m)); return }
            if (frozen) { say("${Sq.name(pick)} to ${Sq.name(s)} isn\u2019t possible there. Your picture slipped."); pick = -1; return }
        }
        if (drop) return
        if (pick == s) { clear(); return }
        if (frozen) { pick = s; return }
        if (p[s] != 0 && Piece.colorOf(p[s]) == p.turn) { pick = s; return }
        // You touched the side that just moved: you want another move instead of that one.
        if (br == null && ply > 0 && !instead) {
            val b = g.positions[ply - 1]; val m = b.parseSan(g.moves[ply - 1])!!
            val q = if (m.to == s) m.from else s
            if (b[q] != 0 && Piece.colorOf(b[q]) == b.turn) { instead = true; pick = q; say("Instead of ${g.label(ply)}"); return }
        }
        clear()
    }

    fun promoteTo(type: Int) {
        val (a, b) = promote ?: return
        val p = here; promote = null; pick = -1
        p.find(a, b, type)?.let { add(p.san(it)) }
    }

    fun correction(p: Int) = p > 0 && g.isMine(p) && Judge.best(g, p) != null && Judge.best(g, p) != g.moves[p - 1]

    private fun add(san: String) {
        val b = br; top = false
        if (b == null) {
            val p = if (instead) ply else ply + 1
            instead = false
            if (p > g.moves.size) { say("The game ended here."); return }
            if (san == g.moves[p - 1]) { ply = p; jump++; return }
            var li = 0
            note(p) { n ->
                li = n.lines.indexOfFirst { it.san.firstOrNull() == san }
                if (li >= 0) n else { li = n.lines.size; n.copy(lines = n.lines + CalcLine(listOf(san), after = g.opened)) }
            }
            br = Branch(p, li, 1); ply = p
        } else {
            val l = line ?: return
            if (l.san.getOrNull(b.at) == san) br = b.copy(at = b.at + 1)
            // Lines Stockfish has already marked stay as they were. A new idea becomes a new line.
            else if (b.at == l.san.size && (!g.opened || l.after)) { note(b.ply) { n -> n.copy(lines = n.lines.toMutableList().also { it[b.line] = l.copy(san = l.san + san, call = -1) }) }; br = b.copy(at = b.at + 1) }
            else {
                val next = l.san.take(b.at) + san
                var li = 0
                note(b.ply) { n ->
                    li = n.lines.indexOfFirst { it.san.take(next.size) == next }
                    if (li >= 0) n else { li = n.lines.size; n.copy(lines = n.lines + CalcLine(next, after = g.opened)) }
                }
                br = Branch(b.ply, li, next.size)
            }
        }
        jump++; ask()
    }

    fun pass() {
        val p = here; pick = -1
        if (p.inCheck() || p.legalMoves().isEmpty() || br == null && ply >= g.moves.size) return
        add(PASS)
        if (!g.opened) say(if (here.turn == (if (g.userIsWhite) 0 else 1)) "They passed. What do you want to play?" else "You passed. What do they want to play?")
    }

    fun toggleFreeze() { freeze = !freeze; pick = -1; if (freeze) say("The pieces stay put now. Enter your line in your head.") }

    fun deleteLine() {
        val b = br ?: return
        note(b.ply) { n -> n.copy(lines = n.lines.filterIndexed { i, _ -> i != b.line }) }
        br = null; freeze = false; ply = b.ply; clear()
    }

    // Your words

    fun setCall(c: Int) {
        if (g.opened) return
        val b = br
        if (b != null) note(b.ply) { n -> n.copy(lines = n.lines.mapIndexed { i, l -> if (i == b.line) l.copy(call = c) else l }) }
        else if (ply > 0) note(ply) { it.copy(call = c) }
    }
    fun setText(t: String) { if (ply > 0) { if (writingRule) app.update(id) { g -> g.copy(rules = if (t.isBlank()) g.rules - ply else g.rules + (ply to t)) } else if (!g.opened) note(ply) { it.copy(text = t) } } }
    fun setMark(m: String) { if (ply > 0 && !g.opened) note(ply) { it.copy(mark = if (it.mark == m) "" else m) } }
    val writingRule: Boolean get() = g.opened && (g.levels[ply] ?: 0) > 1
    val text: String get() = if (writingRule) g.rules[ply].orEmpty() else g.notes[ply]?.text.orEmpty()
    fun listen() { if (!app.phone.listen { s -> setText(listOf(text, s).filter { it.isNotBlank() }.joinToString(" ")); jump++ }) say("This phone has no speech typing.") }

    // Opening the engine

    fun openSheet() {
        if (!app.engine.available) { say("Stockfish isn\u2019t in this build."); return }
        br = null; freeze = false; fade = false; typing = false; clear()
        if (g.turn > 0) ply = g.turn
        sheet = true
    }

    fun open() {
        sheet = false; top = true
        app.update(id) { it.copy(opened = true, turn = ply, had = it.notes.filterValues { n -> n.isYours }.keys) }
        reveal++; jump++; app.collect(id); test()
    }

    fun show(p: Int) { goTo(p, false); app.update(id) { it.copy(levels = it.levels + (p to minOf(2, (it.levels[p] ?: 0) + 1))) } }
    fun missed(p: Int, how: Int) = app.update(id) { it.copy(misses = if (it.misses[p] == how) it.misses - p else it.misses + (p to how)) }

    /** The moves with red on them, the biggest first. */
    fun marks(): List<Int> = Judge.turning(g).let { t -> val f = Judge.found(g, t); t.filter { it !in f } + t.filter { it in f } + g.had.filter { it !in t }.sorted() }
    fun nextMark() { val l = marks(); if (l.isNotEmpty()) goTo(l[(l.indexOf(on) + 1) % l.size]) }

    /** Stockfish answers whatever is on the board. */
    private fun ask() {
        asking?.cancel()
        if (!g.opened || br == null) return
        val p = here; val key = p.fen()
        if (answer?.first == key) return
        asking = app.scope.launch {
            try { answer = key to app.engine.look(p, 20, 1000) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
        }
    }
    val answerHere: Eval? get() = answer?.takeIf { br != null && it.first == here.fen() }?.second

    /** Walks every line you wrote before opening the engine. */
    fun test() {
        if (testing?.isActive == true) return
        testing = app.scope.launch {
            try {
                // Moves you only wrote or said are tried as well, so a good idea in words counts like one on the board.
                val inWords = Judge.turning(g).flatMap { p -> Judge.said(g, p).map { p to CalcLine(listOf(it)) } }
                for ((p, l) in g.notes.flatMap { (p, n) -> n.lines.map { p to it } } + inWords) {
                    val key = App.key(p, l.san)
                    if (l.after || key in g.lineChecks) continue
                    val from = g.positions[p - 1]; val walk = Judge.walk(from, l.san)
                    val evals = walk.map { app.engine.look(it, 18, 800) }.toMutableList()
                    // The position before the move has a score on the page already. Two scores for one position would look like two opinions.
                    g.evals.getOrNull(p - 1)?.let { evals[0] = it }
                    // Never call a line broken on a quick look: search the two positions again, longer.
                    var seen = -1
                    for (k in 0 until 4) {
                        val c = Judge.line(g, from, l.san, evals); if (c.at < 0 || c.at == seen) break
                        seen = c.at
                        for (i in listOf(c.at, c.at + 1)) if (i > 0 || p > g.evals.size) evals[i] = app.engine.look(walk[i], 24, 3000)
                    }
                    val c = Judge.line(g, from, l.san, evals)
                    app.update(id) { it.copy(lineChecks = it.lineChecks + (key to c)) }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
        }
    }

    fun say(t: String) { toast = t }

    fun uci(e: Eval): Move? = e.pv.firstOrNull()?.let { Move.fromUci(it) }
}
