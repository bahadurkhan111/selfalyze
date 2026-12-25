package com.celiumlabs.selfalyze

import com.celiumlabs.selfalyze.chess.Pgn
import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.data.CalcLine
import com.celiumlabs.selfalyze.data.Eval
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.Json
import com.celiumlabs.selfalyze.data.LineCheck
import com.celiumlabs.selfalyze.data.Note
import com.celiumlabs.selfalyze.engine.Engine
import com.celiumlabs.selfalyze.engine.Judge
import com.celiumlabs.selfalyze.net.Importer
import com.celiumlabs.selfalyze.net.Openings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnalysisTest {
    private val importer = Importer(Openings { listOf("src/main/assets/openings.tsv", "app/src/main/assets/openings.tsv").map(::File).first { it.exists() }.inputStream() })

    @Test fun readsClocksCommentsMarksAndSideLines() {
        val g = Pgn.parse("""
            [White "a"]
            [Black "b"]

            1. e4 {[%clk 0:09:58.1]} 1... e5 $6 {[%clk 0:09:57]} 2. Nf3! {[%clk 0:09:50] [I say: Better] I like this. } (2. Bc4 Nc6 (2... Nf6 3. d3) 3. Qh5 { [I say: Winning] }) 2... Nc6 3. Bb5 a6 1-0

            [White "c"]

            1. d4 d5 *
        """.trimIndent())!!
        assertEquals("e4 e5 Nf3 Nc6 Bb5 a6".split(" "), g.moves)
        assertEquals(listOf(598, 597, 590, -1, -1, -1), g.clocks)
        assertEquals("?!", g.notes[2]!!.mark)
        assertEquals(Note("I like this.", 3, "!", listOf(CalcLine("Bc4 Nf6 d3".split(" ")), CalcLine("Bc4 Nc6 Qh5".split(" "), 4))), g.notes[3])
    }

    @Test fun rubbishIsNotAGame() { assertNull(Pgn.parse("hello there")); assertNull(Pgn.parse("")); assertNull(importer.paste("Qh9 zz", true, null)) }

    @Test fun anUnfinishedGameIsNotADraw() {
        fun outcome(pgn: String) = importer.paste(pgn, true, null)!!.outcome
        assertEquals("open", outcome("1. e4 e5 2. Nf3 *"))
        assertEquals("open", outcome("1. e4 e5 2. Nf3"))
        assertEquals("draw", outcome("1. e4 e5 2. Nf3 1/2-1/2"))
        assertEquals("loss", outcome("1. e4 e5 2. Nf3 0-1"))
        assertEquals("win", outcome("[Result \"1-0\"]\n\n1. e4 e5 2. Nf3 1-0"))
        val g = importer.paste("1. e4 e5 2. Nf3 *", false, null)!!
        assertEquals("Unfinished, you had Black", g.title)
        assertTrue(Pgn.write(g).contains("[Result \"*\"]"))
        assertEquals(g, Json.game(Json.write(g)))
    }

    @Test fun writesWhatItReads() {
        val g = game("e4 e5 Nf3 Nc6 Bb5").copy(notes = mapOf(2 to Note("Fine {really}", 2, "!?"), 3 to Note(lines = listOf(CalcLine(listOf("Bc4", "Nf6"), 1), CalcLine(listOf("--", "Nc6"))))))
        val r = Pgn.parse(Pgn.write(g))!!
        assertEquals(g.moves, r.moves)
        assertEquals("Fine really", r.notes[2]!!.text.replace("  ", " "))
        assertEquals(g.notes[3], r.notes[3])
    }

    @Test fun savesAndLoadsEverything() {
        val g = game("e4 e5 Nf3 Nc6 Bb5").copy(
            notes = mapOf(3 to Note("A \"quoted\" note\nwith a line", 4, "??", listOf(CalcLine(listOf("Bc4"), 0, true)))), opened = true, had = setOf(3), turn = 3, evals = listOf(Eval(20, listOf("e2e4", "e7e5")), Eval(-9998)),
            checked = true, levels = mapOf(3 to 2), misses = mapOf(3 to 1), rules = mapOf(3 to "look twice"), lineChecks = mapOf("3 Bc4" to LineCheck(0, true, "Nf3", 50, -80, -90, "Nf6")), clocks = listOf(10, 9, 8, 7, 6),
        )
        assertEquals(g, Json.game(Json.write(g)))
    }

    @Test fun scoresReadFromYourSide() {
        assertEquals("+3.8", Judge.show(380)); assertEquals("-0.3", Judge.show(-32)); assertEquals("0.0", Judge.show(-4)); assertEquals("mate in 2", Judge.show(9998)); assertEquals("-mate in 2", Judge.show(-9998))
        val black = game("e4 e5 Nf3 Nc6").copy(userIsWhite = false, evals = listOf(Eval(0), Eval(300)))
        assertTrue(Judge.winAt(black, 1)!! < 30)
        assertFalse(black.isMine(1)); assertTrue(black.isMine(2))
    }

    @Test fun engineLinesBecomeWhiteScores() {
        val l = "info depth 12 seldepth 18 multipv 1 score cp 35 nodes 100 nps 100 time 9 pv e7e5 g1f3"
        assertEquals(Eval(-35, listOf("e7e5", "g1f3")), Engine.info(l, false))
        assertEquals(-9997, Engine.info(l.replace("cp 35", "mate 3"), false)!!.cp)
        assertEquals(-9997, Engine.info(l.replace("cp 35", "mate -3"), true)!!.cp)
    }

    /** Move 9 of the game this app was designed on, with Stockfish 17.1's real numbers. */
    @Test fun findsWhereALineBreaks() {
        val g = game("e4 e5 Nf3 Nc6 Bb5 d6 d4 Bg4 dxe5 a6 Bxc6+ bxc6 exd6 Bxd6 O-O Nf6 Bg5 O-O")
        val from = g.positions[16]
        val e = listOf(Eval(277, listOf("e4e5")), Eval(386, listOf("g4f3")), Eval(553, listOf("d1d8")), Eval(-423, listOf("g4d1")), Eval(-432, listOf("e5c6")))
        val c = Judge.line(g, from, "e5 Bxe5 Nxe5 Bxd1".split(" "), e)
        assertEquals(2, c.at); assertTrue(c.yours); assertEquals("Qxd8+", c.better)
        assertEquals("Qxd8+ was the move there. It keeps +5.5. Yours drops to -4.2.", Judge.sayLine(c, 0))
        val ok = Judge.line(g, from, "e5 Bxe5 Qxd8+".split(" "), e.take(3) + Eval(536, listOf("a8d8")))
        assertEquals(-1, ok.at)
        assertEquals("Your moves hold. You said level. It ends winning for you, +5.4. Next comes Rxd8.", Judge.sayLine(ok, 2))
    }

    @Test fun aPassNeverCountsAsAMistake() {
        val g = game("e4 e5 Nf3 Nc6")
        val c = Judge.line(g, g.positions[4], listOf("--", "Nf6"), listOf(Eval(300, listOf("f1b5")), Eval(-300, listOf("d7d5")), Eval(-310, listOf("d2d4"))))
        assertEquals(-1, c.at)
    }

    @Test fun passingIsNotAllowedInCheck() { assertNull(Position.fromFen("4k3/8/8/8/8/8/4q3/4K3 w - - 0 1")!!.pass()) }

    @Test fun readsAChessComMonth() {
        val body = """{"games":[{"url":"https://www.chess.com/game/live/123","pgn":"[Event \"Live Chess\"]\n[White \"Me\"]\n[Black \"You\"]\n[Result \"0-1\"]\n\n1. e4 {[%clk 0:10:03]} 1... e5 {[%clk 0:10:01]} 2. Nf3 {[%clk 0:09:50]} 2... Nc6 {[%clk 0:09:58]} 3. Bb5 {[%clk 0:09:45]} 3... a6 {[%clk 0:09:50]} 0-1\n","time_control":"600+5","end_time":1700000000,"rules":"chess","time_class":"rapid","white":{"rating":1900,"result":"resigned","username":"Me"},"black":{"rating":1850,"result":"win","username":"You"}},{"rules":"chess960","pgn":"","white":{},"black":{}}]}"""
        val g = importer.chessComMonth(body, "me").single()
        assertEquals("cc-123", g.id); assertTrue(g.userIsWhite); assertEquals("loss", g.outcome); assertEquals(600, g.baseTime); assertEquals(5, g.increment); assertEquals("Ruy Lopez", g.family)
        assertEquals(listOf(2, 4, 18, 8, 10, 13), (1..6).map { g.secondsOn(it) })
    }

    @Test fun readsLichessGames() {
        val body = """{"id":"abcd1234","rated":true,"variant":"standard","speed":"rapid","perf":"rapid","createdAt":1700000000000,"lastMoveAt":1700000600000,"status":"resign","players":{"white":{"user":{"name":"You","id":"you"},"rating":1800},"black":{"user":{"name":"Me","id":"me"},"rating":1820}},"winner":"black","opening":{"eco":"C65","name":"Ruy Lopez: Berlin Defense","ply":6},"moves":"e4 e5 Nf3 Nc6 Bb5 Nf6","clocks":[60003,60003,59403,59803,58803,59203],"clock":{"initial":600,"increment":0,"totalTime":600}}
{"id":"x","variant":"atomic","status":"mate","players":{"white":{},"black":{}},"moves":"e4"}"""
        val g = importer.lichess(body, "me", emptySet()).single()
        assertFalse(g.userIsWhite); assertEquals("win", g.outcome); assertEquals("You", g.opponent); assertEquals(1800, g.opponentElo); assertEquals(6, g.secondsOn(3))
        assertTrue(importer.lichess(body, "me", setOf("li-abcd1234")).isEmpty())
    }

    private fun game(moves: String) = Game(id = "t", playedAt = 1, white = "a", black = "b", outcome = "win", moves = moves.split(" "))
}
