package com.celiumlabs.selfalyze.engine

import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.chess.Position

/** Finds the moves you mention in a note, typed ("should have played Ne7+") or said out loud ("knight to e7"). */
object Words {
    private val written = Regex("""(?<![A-Za-z0-9])(O-O-O|O-O|0-0-0|0-0|[KQRBNkqrn]?[a-h]?[1-8]?x?[a-h][1-8](?:=?[QRBN])?)(?![A-Za-z0-9])""")
    private val spoken = Regex("""\b(king|queen|rook|bishop|knight|night|horse|pawn)\s+(?:(?:to|takes|take|captures|x|goes to|moves to|back to)\s+)?([a-h])\s?([1-8])\b""", RegexOption.IGNORE_CASE)
    /** A bare square after one of these is a place, not a pawn move: "the bishop on e5". */
    private val place = Regex("""(?:^|\s)(?:on|to|at|from|of|by|near|square|squares|the)\s+$""", RegexOption.IGNORE_CASE)
    private val pieces = mapOf("king" to Piece.KING, "queen" to Piece.QUEEN, "rook" to Piece.ROOK, "bishop" to Piece.BISHOP, "knight" to Piece.KNIGHT, "night" to Piece.KNIGHT, "horse" to Piece.KNIGHT, "pawn" to Piece.PAWN)

    private val sorry = Regex("""\b(mistakes?|blunder(?:ed|s)?|inaccura\w*|error|bad|wrong|terrible|awful|horrible|dubious|careless|should(?:n['\u2019]?t| not)? (?:have|be|play|of)|shouldve|should['\u2019]ve|could have|better was|was better|is better|better to|missed|didn['\u2019]?t see|did not see|overlooked|forgot|regret|oops|threw|lost the|loses|losing move|instead|too slow|too passive|weakened|weakens|hangs|hung|ghalat|galat|ghalti|galti)\b""", RegexOption.IGNORE_CASE)
    private val denied = Regex("""\b(?:not|no|isn['\u2019]?t|wasn['\u2019]?t|don['\u2019]?t think|never|nothing)\s+(?:\w+\s+){0,2}$""", RegexOption.IGNORE_CASE)

    /** True when a note says the move was a mistake, and doesn't say it wasn't. */
    fun regrets(text: String) = sorry.findAll(text).any { !denied.containsMatchIn(text.substring(0, it.range.first)) }

    private fun bare(s: String) = s.replace(Regex("[x+#=]"), "")

    fun moves(text: String, from: Position): List<String> {
        if (text.isBlank()) return emptyList()
        val legal by lazy { from.legalMoves().map { it to from.san(it) } }
        val out = LinkedHashSet<String>()
        for (m in written.findAll(text)) {
            val w = m.value.replace('0', 'O')
            if (w.length == 2 && place.containsMatchIn(text.substring(0, m.range.first))) continue
            val hit = legal.filter { bare(it.second) == bare(w) }.ifEmpty { if (w.length > 2 && w[0] in "kqrnb") legal.filter { bare(it.second) == bare(w).replaceFirstChar(Char::uppercase) } else emptyList() }
            hit.singleOrNull()?.let { out += it.second }
        }
        for (m in spoken.findAll(text)) {
            // "The knight on e7" names a piece that is there already.
            val to = m.groupValues[2].lowercase() + m.groupValues[3]; val type = pieces.getValue(m.groupValues[1].lowercase())
            legal.filter { (mv, _) -> Piece.type(from[mv.from]) == type && com.celiumlabs.selfalyze.chess.Sq.name(mv.to) == to }.map { it.second }.distinct().singleOrNull()?.let { out += it }
        }
        return out.toList()
    }
}
