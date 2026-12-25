package com.celiumlabs.selfalyze.chess

import com.celiumlabs.selfalyze.data.CALLS
import com.celiumlabs.selfalyze.data.CalcLine
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.Note
import com.celiumlabs.selfalyze.data.PASS

/** Reads a game with its clocks, comments and variations, and writes your analysis back out. */
object Pgn {
    data class Parsed(val tags: Map<String, String>, val moves: List<String>, val clocks: List<Int>, val notes: Map<Int, Note>)

    private val tagRe = Regex("""^\[(\w+)\s+"(.*)"]\s*$""")
    private val clkRe = Regex("""\[%clk\s+(\d+):(\d+):(\d+)(?:\.\d+)?]""")
    private val callRe = Regex("""\[I say: (\w+)]""")
    private val nags = mapOf("$1" to "!", "$2" to "?", "$3" to "!!", "$4" to "??", "$5" to "!?", "$6" to "?!")
    private val results = setOf("1-0", "0-1", "1/2-1/2", "*")

    private sealed interface Tok
    private data class Word(val s: String) : Tok
    private data class Comment(val s: String) : Tok
    private data object Open : Tok
    private data object Close : Tok

    private fun tokens(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '{' -> { val e = s.indexOf('}', i).let { if (it < 0) s.length else it }; out += Comment(s.substring(i + 1, e).trim()); i = e + 1 }
                c == ';' -> { val e = s.indexOf('\n', i).let { if (it < 0) s.length else it }; out += Comment(s.substring(i + 1, e).trim()); i = e }
                c == '(' -> { out += Open; i++ }
                c == ')' -> { out += Close; i++ }
                c.isWhitespace() -> i++
                else -> {
                    var j = i
                    while (j < s.length && !s[j].isWhitespace() && s[j] !in "{}();") j++
                    if (j == i) j++
                    out += Word(s.substring(i, j)); i = j
                }
            }
        }
        return out
    }

    /** The first game in [text], or null when there are no legal moves in it. */
    fun parse(text: String): Parsed? {
        val tags = LinkedHashMap<String, String>()
        val body = StringBuilder()
        for (raw in text.lines()) {
            val m = tagRe.find(raw.trim())
            // A second set of tags after the moves is another game.
            if (m != null) { if (body.isNotBlank()) break; tags[m.groupValues[1]] = m.groupValues[2] } else body.append(raw).append('\n')
        }
        val moves = ArrayList<String>()
        val clocks = ArrayList<Int>()
        val notes = LinkedHashMap<Int, Note>()
        fun edit(ply: Int, f: (Note) -> Note) { notes[ply] = f(notes[ply] ?: Note()) }

        /** One level of moves. [at] holds the position before each move, so a variation can step back to it. */
        class Level(var pos: Position, val root: Int) { var before = pos; val san = ArrayList<String>(); var call = -1; val kids = ArrayList<List<String>>() }
        val main = Level(Position.start(), 0)
        val stack = ArrayDeque<Level>().apply { addLast(main) }
        var skip = 0
        for (t in tokens(body.toString())) {
            val l = stack.last()
            when (t) {
                Open -> if (skip > 0 || (l.san.isEmpty())) skip++ else stack.addLast(Level(l.before, if (stack.size == 1) moves.size else l.root).also { n -> n.kids += if (stack.size == 1) emptyList() else l.kids.first() + l.san.dropLast(1) })
                Close -> if (skip > 0) skip-- else if (stack.size > 1) {
                    val v = stack.removeLast()
                    if (v.san.isNotEmpty()) edit(v.root) { n -> n.copy(lines = n.lines + CalcLine(v.kids.first() + v.san, v.call)) }
                }
                is Comment -> if (skip == 0) {
                    if (stack.size == 1) {
                        clkRe.find(t.s)?.let { m -> if (clocks.isNotEmpty()) clocks[clocks.size - 1] = m.groupValues[1].toInt() * 3600 + m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt() }
                        val call = callRe.find(t.s)?.let { m -> CALLS.indexOf(m.groupValues[1]) } ?: -1
                        val words = t.s.replace(Regex("""\[(%|I say)[^]]*]"""), "").replace(Regex("\\s+"), " ").trim()
                        if (moves.isNotEmpty() && (words.isNotEmpty() || call >= 0)) edit(moves.size) { n -> n.copy(text = listOf(n.text, words).filter { it.isNotBlank() }.joinToString(" "), call = if (call >= 0) call else n.call) }
                    } else callRe.find(t.s)?.let { m -> l.call = CALLS.indexOf(m.groupValues[1]) }
                }
                is Word -> if (skip == 0) {
                    if (t.s in results) { if (stack.size == 1) break else continue }
                    if (t.s.startsWith("$")) { if (stack.size == 1 && moves.isNotEmpty()) nags[t.s]?.let { m -> edit(moves.size) { n -> n.copy(mark = m) } }; continue }
                    val w = t.s.replace(Regex("^\\d+\\.+"), "")
                    if (w.isEmpty() || w.all { it == '.' }) continue
                    val next: Position
                    val san: String
                    if (w == PASS || w == "Z0") { next = l.pos.pass() ?: continue; san = PASS }
                    else { val m = l.pos.parseSan(w); if (m == null) { if (stack.size == 1) break else continue }; san = l.pos.san(m); next = l.pos.play(m) }
                    if (stack.size == 1 && san == PASS) break
                    l.before = l.pos; l.pos = next; l.san += san
                    if (stack.size == 1) {
                        moves += san; clocks += -1
                        Regex("[!?]{1,2}$").find(w)?.let { m -> edit(moves.size) { n -> n.copy(mark = m.value) } }
                    }
                }
            }
        }
        if (moves.isEmpty()) return null
        // Some PGNs only give the result after the last move.
        if (tags["Result"].let { it == null || it == "*" || it == "?" }) tokens(body.toString()).lastOrNull { it is Word && it.s in results }?.let { tags["Result"] = (it as Word).s }
        return Parsed(tags, moves, clocks, notes.filterValues { !it.isEmpty })
    }

    /** Numbers a run of moves the way a chess book does. */
    fun numbered(ply: Int, san: List<String>): String = san.mapIndexed { i, s ->
        val p = ply + i
        when { p % 2 == 1 -> "${(p + 1) / 2}. $s"; i == 0 -> "${p / 2}... $s"; else -> s }
    }.joinToString(" ")

    /** The game with your notes, verdicts and lines, in a form a Lichess study can open. */
    fun write(g: Game): String {
        val result = when { g.outcome == "open" -> "*"; g.outcome == "draw" -> "1/2-1/2"; (g.outcome == "win") == g.userIsWhite -> "1-0"; else -> "0-1" }
        val sb = StringBuilder()
        fun tag(k: String, v: String) { if (v.isNotBlank()) sb.append("[$k \"${v.replace("\"", "'")}\"]\n") }
        tag("Event", "Analysed in Selfalyze"); tag("Site", g.url)
        tag("Date", java.time.Instant.ofEpochMilli(g.playedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString().replace('-', '.'))
        tag("White", g.white); tag("Black", g.black); tag("Result", result)
        if (g.whiteElo > 0) tag("WhiteElo", "${g.whiteElo}"); if (g.blackElo > 0) tag("BlackElo", "${g.blackElo}")
        tag("Opening", g.opening)
        if (g.baseTime > 0) tag("TimeControl", if (g.increment > 0) "${g.baseTime}+${g.increment}" else "${g.baseTime}")
        sb.append('\n')
        var broke = true
        for ((i, s) in g.moves.withIndex()) {
            val ply = i + 1
            if (ply % 2 == 1) sb.append("${(ply + 1) / 2}. ") else if (broke) sb.append("${ply / 2}... ")
            broke = false
            sb.append(s)
            val n = g.notes[ply]
            nags.entries.firstOrNull { it.value == n?.mark }?.let { sb.append(' ').append(it.key) }
            val clock = g.clocks.getOrNull(i)?.takeIf { it >= 0 }?.let { String.format(java.util.Locale.US, "[%%clk %d:%02d:%02d]", it / 3600, it / 60 % 60, it % 60) }
            val call = n?.call?.takeIf { it >= 0 }?.let { "[I say: ${CALLS[it]}]" }
            val words = listOfNotNull(clock, call, n?.text?.replace(Regex("[{}\\r\\n]+"), " ")?.trim()?.ifBlank { null })
            if (words.isNotEmpty()) { sb.append(" { ").append(words.joinToString(" ")).append(" }"); broke = true }
            for (l in n?.lines.orEmpty()) {
                sb.append(" (").append(numbered(ply, l.san))
                if (l.call >= 0) sb.append(" { [I say: ${CALLS[l.call]}] }")
                sb.append(')'); broke = true
            }
            sb.append(' ')
        }
        return sb.append(result).append('\n').toString()
    }
}
