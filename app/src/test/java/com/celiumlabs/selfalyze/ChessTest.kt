package com.celiumlabs.selfalyze

import com.celiumlabs.selfalyze.chess.Line
import com.celiumlabs.selfalyze.chess.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Perft counts from the Chess Programming Wiki prove the move generator is exactly right. */
class ChessTest {
    private fun perft(p: Position, depth: Int): Long {
        if (depth == 0) return 1
        val moves = p.legalMoves()
        if (depth == 1) return moves.size.toLong()
        var n = 0L
        for (m in moves) n += perft(p.play(m), depth - 1)
        return n
    }

    private fun check(fen: String, vararg counts: Long) {
        val p = Position.fromFen(fen)!!
        counts.forEachIndexed { i, c -> assertEquals("$fen depth ${i + 1}", c, perft(p, i + 1)) }
    }

    @Test fun startPosition() = check(Position.START_FEN, 20, 400, 8902, 197281)
    @Test fun kiwipete() = check("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 48, 2039, 97862)
    @Test fun position3() = check("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 14, 191, 2812, 43238)
    @Test fun position4() = check("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 6, 264, 9467)
    @Test fun position5() = check("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 44, 1486, 62379)

    @Test fun fenRoundTrip() {
        val f = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        assertEquals(f, Position.fromFen(f)!!.fen())
    }

    @Test fun sanRoundTrip() {
        val sans = "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Be7 Re1 b5 Bb3 d6 c3 O-O h3 Nb8 d4 Nbd7".split(" ")
        val line = Line.fromSans(sans)
        assertEquals(sans.size, line.moves.size)
        assertEquals(sans, line.sans)
    }

    @Test fun scholarsMate() {
        val line = Line.fromSans("e4 e5 Bc4 Nc6 Qh5 Nf6 Qxf7#".split(" "))
        assertEquals(7, line.moves.size)
        assertTrue(line.positions.last().isCheckmate())
        assertEquals("Qxf7#", line.sans.last())
    }

}
