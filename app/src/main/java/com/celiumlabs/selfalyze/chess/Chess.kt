package com.celiumlabs.selfalyze.chess

/**
 * A small, complete chess rules engine: legal move generation, FEN, SAN and UCI.
 * Squares are 0..63 with a1 = 0, h1 = 7, a8 = 56. Positions are immutable; [play] returns a new one.
 */
object Piece {
    const val NONE = 0
    const val PAWN = 1
    const val KNIGHT = 2
    const val BISHOP = 3
    const val ROOK = 4
    const val QUEEN = 5
    const val KING = 6
    const val BLACK = 8

    fun type(p: Int) = p and 7
    fun isWhite(p: Int) = p != 0 && (p and BLACK) == 0
    fun isBlack(p: Int) = (p and BLACK) != 0
    fun colorOf(p: Int) = if (isBlack(p)) 1 else 0
    fun make(type: Int, color: Int) = if (color == 1) type or BLACK else type

    /** Material value in pawns. */
    fun value(type: Int) = when (type) { PAWN -> 1; KNIGHT, BISHOP -> 3; ROOK -> 5; QUEEN -> 9; else -> 0 }

    fun letter(type: Int) = when (type) { KNIGHT -> 'N'; BISHOP -> 'B'; ROOK -> 'R'; QUEEN -> 'Q'; KING -> 'K'; else -> 'P' }

    fun name(type: Int) = when (type) { PAWN -> "pawn"; KNIGHT -> "knight"; BISHOP -> "bishop"; ROOK -> "rook"; QUEEN -> "queen"; KING -> "king"; else -> "" }

    fun fenChar(p: Int): Char {
        val c = letter(type(p))
        return if (isBlack(p)) c.lowercaseChar() else c
    }

    fun fromFenChar(c: Char): Int {
        val t = when (c.uppercaseChar()) { 'P' -> PAWN; 'N' -> KNIGHT; 'B' -> BISHOP; 'R' -> ROOK; 'Q' -> QUEEN; 'K' -> KING; else -> NONE }
        return if (t == NONE) NONE else make(t, if (c.isLowerCase()) 1 else 0)
    }
}

object Sq {
    fun file(s: Int) = s and 7
    fun rank(s: Int) = s shr 3
    fun of(file: Int, rank: Int) = rank * 8 + file
    fun name(s: Int) = "${'a' + file(s)}${'1' + rank(s)}"
    fun parse(n: String): Int {
        if (n.length != 2) return -1
        val f = n[0] - 'a'
        val r = n[1] - '1'
        return if (f in 0..7 && r in 0..7) of(f, r) else -1
    }
}

data class Move(val from: Int, val to: Int, val promo: Int = 0) {
    fun uci(): String = Sq.name(from) + Sq.name(to) + if (promo != 0) Piece.letter(promo).lowercaseChar().toString() else ""

    companion object {
        fun fromUci(u: String): Move? {
            if (u.length < 4) return null
            val f = Sq.parse(u.substring(0, 2))
            val t = Sq.parse(u.substring(2, 4))
            if (f < 0 || t < 0) return null
            val p = if (u.length > 4) when (u[4].lowercaseChar()) { 'n' -> Piece.KNIGHT; 'b' -> Piece.BISHOP; 'r' -> Piece.ROOK; 'q' -> Piece.QUEEN; else -> 0 } else 0
            return Move(f, t, p)
        }
    }
}

class Position private constructor(
    val board: IntArray,
    /** 0 = white to move, 1 = black. */
    val turn: Int,
    /** Bits: 1 = white O-O, 2 = white O-O-O, 4 = black O-O, 8 = black O-O-O. */
    val castling: Int,
    /** En passant target square, or -1. */
    val ep: Int,
    val halfmove: Int,
    val fullmove: Int,
) {
    operator fun get(sq: Int) = board[sq]

    val whiteToMove: Boolean get() = turn == 0

    /** Ply index from the start of the game implied by the move counters. */
    val ply: Int get() = (fullmove - 1) * 2 + turn

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        fun start() = fromFen(START_FEN)!!

        fun fromFen(fen: String): Position? = runCatching {
            val parts = fen.trim().split(Regex("\\s+"))
            val b = IntArray(64)
            val rows = parts[0].split("/")
            if (rows.size != 8) return null
            for ((i, row) in rows.withIndex()) {
                val rank = 7 - i
                var file = 0
                for (c in row) {
                    if (c.isDigit()) file += c - '0'
                    else {
                        if (file > 7) return null
                        b[Sq.of(file, rank)] = Piece.fromFenChar(c)
                        file++
                    }
                }
            }
            val turn = if (parts.getOrElse(1) { "w" } == "b") 1 else 0
            var cs = 0
            val c = parts.getOrElse(2) { "-" }
            if ('K' in c) cs = cs or 1
            if ('Q' in c) cs = cs or 2
            if ('k' in c) cs = cs or 4
            if ('q' in c) cs = cs or 8
            val ep = parts.getOrElse(3) { "-" }.let { if (it == "-") -1 else Sq.parse(it) }
            val hm = parts.getOrElse(4) { "0" }.toIntOrNull() ?: 0
            val fm = parts.getOrElse(5) { "1" }.toIntOrNull() ?: 1
            if (b.count { it == Piece.KING } != 1 || b.count { it == (Piece.KING or Piece.BLACK) } != 1) return null
            Position(b, turn, cs, ep, hm, fm.coerceAtLeast(1))
        }.getOrNull()

        private val knightSteps = intArrayOf(-17, -15, -10, -6, 6, 10, 15, 17)
        private val kingSteps = intArrayOf(-9, -8, -7, -1, 1, 7, 8, 9)
        private val diag = intArrayOf(-9, -7, 7, 9)
        private val ortho = intArrayOf(-8, -1, 1, 8)

        /** True if stepping from [from] by [d] stays on the board without wrapping round a file edge. */
        private fun ok(from: Int, d: Int): Boolean {
            val to = from + d
            if (to !in 0..63) return false
            return kotlin.math.abs(Sq.file(to) - Sq.file(from)) <= 2
        }
    }

    fun fen(): String {
        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = board[Sq.of(file, rank)]
                if (p == 0) empty++ else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(Piece.fenChar(p))
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        sb.append(if (turn == 0) " w " else " b ")
        val c = buildString {
            if (castling and 1 != 0) append('K')
            if (castling and 2 != 0) append('Q')
            if (castling and 4 != 0) append('k')
            if (castling and 8 != 0) append('q')
        }
        sb.append(c.ifEmpty { "-" }).append(' ')
        sb.append(if (ep >= 0) Sq.name(ep) else "-").append(' ').append(halfmove).append(' ').append(fullmove)
        return sb.toString()
    }

    /** Position part of the FEN only, for comparing positions. */
    fun key(): String = fen().split(" ").take(4).joinToString(" ")

    fun kingSquare(color: Int): Int = board.indexOf(Piece.make(Piece.KING, color))

    /** Is [sq] attacked by any piece of [by]? */
    fun attacked(sq: Int, by: Int): Boolean {
        // Pawns
        val pawn = Piece.make(Piece.PAWN, by)
        if (by == 0) {
            if (Sq.file(sq) > 0 && sq - 9 >= 0 && board[sq - 9] == pawn) return true
            if (Sq.file(sq) < 7 && sq - 7 >= 0 && board[sq - 7] == pawn) return true
        } else {
            if (Sq.file(sq) > 0 && sq + 7 <= 63 && board[sq + 7] == pawn) return true
            if (Sq.file(sq) < 7 && sq + 9 <= 63 && board[sq + 9] == pawn) return true
        }
        val knight = Piece.make(Piece.KNIGHT, by)
        for (d in knightSteps) if (ok(sq, d) && board[sq + d] == knight) return true
        val king = Piece.make(Piece.KING, by)
        for (d in kingSteps) if (ok(sq, d) && board[sq + d] == king) return true
        val bishop = Piece.make(Piece.BISHOP, by)
        val rook = Piece.make(Piece.ROOK, by)
        val queen = Piece.make(Piece.QUEEN, by)
        for (d in diag) {
            var s = sq
            while (ok(s, d) && kotlin.math.abs(Sq.file(s + d) - Sq.file(s)) == 1) {
                s += d
                val p = board[s]
                if (p != 0) { if (p == bishop || p == queen) return true; break }
            }
        }
        for (d in ortho) {
            var s = sq
            while (ok(s, d) && (d == 8 || d == -8 || Sq.rank(s + d) == Sq.rank(s))) {
                s += d
                val p = board[s]
                if (p != 0) { if (p == rook || p == queen) return true; break }
            }
        }
        return false
    }

    fun inCheck(): Boolean = attacked(kingSquare(turn), 1 - turn)

    private fun pseudo(): List<Move> {
        val out = ArrayList<Move>(48)
        val me = turn
        val them = 1 - turn
        for (from in 0..63) {
            val p = board[from]
            if (p == 0 || Piece.colorOf(p) != me) continue
            when (Piece.type(p)) {
                Piece.PAWN -> {
                    val dir = if (me == 0) 8 else -8
                    val startRank = if (me == 0) 1 else 6
                    val lastRank = if (me == 0) 7 else 0
                    val one = from + dir
                    fun add(to: Int) {
                        if (Sq.rank(to) == lastRank) {
                            for (pr in intArrayOf(Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT)) out += Move(from, to, pr)
                        } else out += Move(from, to)
                    }
                    if (one in 0..63 && board[one] == 0) {
                        add(one)
                        val two = one + dir
                        if (Sq.rank(from) == startRank && board[two] == 0) out += Move(from, two)
                    }
                    for (side in intArrayOf(-1, 1)) {
                        val f = Sq.file(from) + side
                        if (f !in 0..7) continue
                        val to = from + dir + side
                        if (to !in 0..63) continue
                        val t = board[to]
                        if ((t != 0 && Piece.colorOf(t) == them) || to == ep) add(to)
                    }
                }
                Piece.KNIGHT -> for (d in knightSteps) {
                    if (!ok(from, d)) continue
                    val t = board[from + d]
                    if (t == 0 || Piece.colorOf(t) == them) out += Move(from, from + d)
                }
                Piece.KING -> {
                    for (d in kingSteps) {
                        if (!ok(from, d)) continue
                        val t = board[from + d]
                        if (t == 0 || Piece.colorOf(t) == them) out += Move(from, from + d)
                    }
                    val home = if (me == 0) 4 else 60
                    if (from == home && !attacked(home, them)) {
                        val ks = if (me == 0) 1 else 4
                        val qs = if (me == 0) 2 else 8
                        val rook = Piece.make(Piece.ROOK, me)
                        if (castling and ks != 0 && board[home + 1] == 0 && board[home + 2] == 0 && board[home + 3] == rook &&
                            !attacked(home + 1, them) && !attacked(home + 2, them)
                        ) out += Move(home, home + 2)
                        if (castling and qs != 0 && board[home - 1] == 0 && board[home - 2] == 0 && board[home - 3] == 0 && board[home - 4] == rook &&
                            !attacked(home - 1, them) && !attacked(home - 2, them)
                        ) out += Move(home, home - 2)
                    }
                }
                else -> {
                    val dirs = when (Piece.type(p)) { Piece.BISHOP -> diag; Piece.ROOK -> ortho; else -> diag + ortho }
                    for (d in dirs) {
                        var s = from
                        while (true) {
                            if (!ok(s, d)) break
                            val isDiag = d == 9 || d == -9 || d == 7 || d == -7
                            if (isDiag && kotlin.math.abs(Sq.file(s + d) - Sq.file(s)) != 1) break
                            if (!isDiag && (d == 1 || d == -1) && Sq.rank(s + d) != Sq.rank(s)) break
                            s += d
                            val t = board[s]
                            if (t == 0) out += Move(from, s)
                            else {
                                if (Piece.colorOf(t) == them) out += Move(from, s)
                                break
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private var cachedLegal: List<Move>? = null

    fun legalMoves(): List<Move> {
        cachedLegal?.let { return it }
        val list = pseudo().filter { m ->
            val n = applyRaw(m)
            !n.attacked(n.kingSquare(turn), 1 - turn)
        }
        cachedLegal = list
        return list
    }

    fun isLegal(m: Move): Boolean = legalMoves().any { it == m }

    /** Finds the legal move from [from] to [to], picking [promo] (default queen) for promotions. */
    fun find(from: Int, to: Int, promo: Int = Piece.QUEEN): Move? {
        val c = legalMoves().filter { it.from == from && it.to == to }
        return c.firstOrNull { it.promo == 0 } ?: c.firstOrNull { it.promo == promo }
    }

    fun isPromotion(from: Int, to: Int) = legalMoves().any { it.from == from && it.to == to && it.promo != 0 }

    fun isCapture(m: Move): Boolean = board[m.to] != 0 || (Piece.type(board[m.from]) == Piece.PAWN && m.to == ep)

    /** The piece type a move captures, or 0. */
    fun captured(m: Move): Int = when {
        board[m.to] != 0 -> Piece.type(board[m.to])
        Piece.type(board[m.from]) == Piece.PAWN && m.to == ep -> Piece.PAWN
        else -> 0
    }

    private fun applyRaw(m: Move): Position {
        val b = board.copyOf()
        val p = b[m.from]
        val type = Piece.type(p)
        var cs = castling
        var newEp = -1
        val capture = b[m.to] != 0
        b[m.to] = if (m.promo != 0) Piece.make(m.promo, turn) else p
        b[m.from] = 0
        if (type == Piece.PAWN) {
            if (m.to == ep) b[if (turn == 0) m.to - 8 else m.to + 8] = 0
            if (kotlin.math.abs(m.to - m.from) == 16) newEp = (m.to + m.from) / 2
        }
        if (type == Piece.KING) {
            if (m.to - m.from == 2) { b[m.from + 1] = b[m.from + 3]; b[m.from + 3] = 0 }
            if (m.from - m.to == 2) { b[m.from - 1] = b[m.from - 4]; b[m.from - 4] = 0 }
            cs = cs and if (turn == 0) 3.inv() else 12.inv()
        }
        fun clear(sq: Int) {
            when (sq) { 0 -> cs = cs and 2.inv(); 7 -> cs = cs and 1.inv(); 56 -> cs = cs and 8.inv(); 63 -> cs = cs and 4.inv() }
        }
        clear(m.from); clear(m.to)
        val hm = if (type == Piece.PAWN || capture) 0 else halfmove + 1
        val fm = if (turn == 1) fullmove + 1 else fullmove
        return Position(b, 1 - turn, cs, newEp, hm, fm)
    }

    /** Plays a legal move. Throws if it isn't legal. */
    fun play(m: Move): Position {
        require(isLegal(m)) { "Illegal move ${m.uci()} in ${fen()}" }
        return applyRaw(m)
    }

    /** The same position with the other side to move, or null when that would leave a king in check. */
    fun pass(): Position? = if (inCheck()) null
    else Position(board, 1 - turn, castling, -1, halfmove + 1, if (turn == 1) fullmove + 1 else fullmove)

    /** Every square whose piece touches an enemy piece, plus both kings. Used to fade the rest of the board. */
    fun inTheFight(): Set<Int> {
        val keep = HashSet<Int>()
        for (s in 0..63) if (Piece.type(board[s]) == Piece.KING) keep += s
        for (side in 0..1) {
            val view = Position(board, side, 0, -1, 0, 1)
            for (m in view.pseudo()) if (board[m.to] != 0) { keep += m.from; keep += m.to }
        }
        return keep
    }

    fun isCheckmate() = inCheck() && legalMoves().isEmpty()
    fun isStalemate() = !inCheck() && legalMoves().isEmpty()

    fun insufficientMaterial(): Boolean {
        val pieces = board.filter { it != 0 && Piece.type(it) != Piece.KING }
        if (pieces.isEmpty()) return true
        if (pieces.size == 1 && Piece.type(pieces[0]) in listOf(Piece.KNIGHT, Piece.BISHOP)) return true
        return false
    }

    fun isGameOver() = legalMoves().isEmpty() || insufficientMaterial() || halfmove >= 100

    /** Non-pawn material of both sides in pawn units, used to tell the endgame apart. */
    fun nonPawnMaterial(): Int = board.sumOf { if (it == 0) 0 else Piece.type(it).let { t -> if (t == Piece.PAWN || t == Piece.KING) 0 else Piece.value(t) } }

    fun material(color: Int): Int = board.sumOf { if (it != 0 && Piece.colorOf(it) == color) Piece.value(Piece.type(it)) else 0 }

    // SAN

    fun san(m: Move): String {
        val p = board[m.from]
        val type = Piece.type(p)
        val sb = StringBuilder()
        if (type == Piece.KING && kotlin.math.abs(m.to - m.from) == 2) {
            sb.append(if (m.to > m.from) "O-O" else "O-O-O")
        } else {
            val cap = isCapture(m)
            if (type == Piece.PAWN) {
                if (cap) sb.append('a' + Sq.file(m.from)).append('x')
                sb.append(Sq.name(m.to))
                if (m.promo != 0) sb.append('=').append(Piece.letter(m.promo))
            } else {
                sb.append(Piece.letter(type))
                val others = legalMoves().filter { it.to == m.to && it.from != m.from && board[it.from] == p }
                if (others.isNotEmpty()) {
                    val sameFile = others.any { Sq.file(it.from) == Sq.file(m.from) }
                    val sameRank = others.any { Sq.rank(it.from) == Sq.rank(m.from) }
                    when {
                        !sameFile -> sb.append('a' + Sq.file(m.from))
                        !sameRank -> sb.append('1' + Sq.rank(m.from))
                        else -> sb.append(Sq.name(m.from))
                    }
                }
                if (cap) sb.append('x')
                sb.append(Sq.name(m.to))
            }
        }
        val next = applyRaw(m)
        if (next.inCheck()) sb.append(if (next.legalMoves().isEmpty()) '#' else '+')
        return sb.toString()
    }

    private fun norm(s: String) = s.replace("0-0-0", "O-O-O").replace("0-0", "O-O")
        .replace(Regex("[+#!?]"), "").replace("=", "").replace("e.p.", "").trim()

    /** Reads a move in SAN (or UCI as a fallback). Returns null if it isn't legal here. */
    fun parseSan(san: String): Move? {
        val target = norm(san)
        if (target.isEmpty()) return null
        for (m in legalMoves()) {
            if (norm(san(m)) == target) return m
        }
        // Lenient: pawn captures written without the file, or extra disambiguation.
        Move.fromUci(san.trim())?.let { if (isLegal(it)) return it }
        for (m in legalMoves()) {
            val s = norm(san(m))
            if (s.length < target.length && target.last() == s.last() && target.endsWith(s.takeLast(2)) && target.first() == s.first()) return m
        }
        return null
    }
}

/** A finished or ongoing game: the start position plus the moves played. */
class Line(val start: Position, val moves: List<Move>) {
    val positions: List<Position> by lazy {
        val out = ArrayList<Position>(moves.size + 1)
        var p = start
        out += p
        for (m in moves) { p = p.play(m); out += p }
        out
    }

    val sans: List<String> by lazy { moves.mapIndexed { i, m -> positions[i].san(m) } }

    companion object {
        /** Parses space-separated SAN moves, stopping at the first one that doesn't fit. */
        fun fromSans(sans: List<String>, start: Position = Position.start()): Line {
            val moves = ArrayList<Move>()
            var p = start
            for (s in sans) {
                val m = p.parseSan(s) ?: break
                moves += m
                p = p.play(m)
            }
            return Line(start, moves)
        }
    }
}
