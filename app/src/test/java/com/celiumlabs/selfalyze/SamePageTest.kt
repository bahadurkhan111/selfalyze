package com.celiumlabs.selfalyze

import com.celiumlabs.selfalyze.data.CalcLine
import com.celiumlabs.selfalyze.data.Eval
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.LineCheck
import com.celiumlabs.selfalyze.data.Note
import com.celiumlabs.selfalyze.engine.Judge
import com.celiumlabs.selfalyze.engine.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When you and Stockfish say the same thing, the app has to say so. */
class SamePageTest {
    // White plays 3. a3 (ply 5), a mistake here: +4.0 becomes -1.0. Stockfish wanted Bb5.
    private val evals = listOf(Eval(30, listOf("e2e4")), Eval(30, listOf("e7e5")), Eval(30, listOf("g1f3")), Eval(30, listOf("b8c6")), Eval(400, listOf("f1b5")), Eval(-100, listOf("g8f6")), Eval(-100, listOf("b1c3")))
    private fun game(notes: Map<Int, Note> = emptyMap(), turn: Int = 0, checks: Map<String, LineCheck> = emptyMap(), white: Boolean = true) =
        Game(id = "t", playedAt = 1, white = "a", black = "b", outcome = "loss", moves = "e4 e5 Nf3 Nc6 a3 Nf6".split(" "), userIsWhite = white, notes = notes, had = notes.keys, turn = turn, evals = evals, opened = true, checked = true, lineChecks = checks)
    private fun say(ply: Int, n: Note, at: Int = ply, checks: Map<String, LineCheck> = emptyMap()) = Judge.head(game(mapOf(at to n), checks = checks), ply)

    @Test fun theMistakeIsTheOneExpected() { assertEquals(listOf(5), Judge.turning(game())); assertEquals("Bb5", Judge.best(game(), 5)) }

    @Test fun playingTheSameMoveIsAgreeing() = assertEquals(Judge.Say("You and Stockfish both want Bb5.", true), say(5, Note(lines = listOf(CalcLine(listOf("Bb5", "a6"))))))
    @Test fun writingTheSameMoveIsAgreeing() = assertEquals(Judge.Say("You wrote Bb5, and that\u2019s Stockfish\u2019s move too.", true), say(5, Note("Should have been bishop to b5")))
    @Test fun sayingItWasAMistakeIsAgreeing() {
        val yes = Judge.Say("You and Stockfish agree: this was a mistake.", true)
        assertEquals(yes, say(5, Note("too slow, bad move"))); assertEquals(yes, say(5, Note(mark = "??")))
    }
    @Test fun aNoteOnTheReplyCounts() {
        assertTrue(say(5, Note("my last move was a mistake"), 6).same)
        assertEquals("You and Stockfish agree about 3. a3.", Judge.head(game(mapOf(6 to Note("my last move was a mistake"))), 6).text)
        assertEquals(setOf(5), Judge.found(game(mapOf(6 to Note("a3 was a blunder")))))
    }
    @Test fun droppingTheBarWhereItDroppedCounts() = assertEquals(setOf(5), Judge.found(game(mapOf(5 to Note(call = 1)))))
    @Test fun readingTheScoreIsNotCallingItAMistake() = assertEquals(Judge.Say("You and Stockfish both say level. Before a3 you stood better.", true), say(5, Note("Fine for me.", 2)))
    @Test fun aGoodAlternativeCounts() {
        val c = mapOf("5 Bc4" to LineCheck(-1, true, "", 400, 390, 390, ""))
        assertEquals(Judge.Say("You wanted Bc4, and Stockfish says that\u2019s good too.", true), say(5, Note(lines = listOf(CalcLine(listOf("Bc4")))), checks = c))
    }

    @Test fun beingWrongIsStillWrong() {
        assertFalse(say(5, Note("I like my position")).same)
        assertFalse(say(5, Note(call = 4)).same); assertEquals(emptySet<Int>(), Judge.found(game(mapOf(5 to Note(call = 4)))))
        assertEquals("You wrote nothing here, and it was a big one.", Judge.head(game(mapOf(2 to Note("hm"))), 5).text.replace("This move lost the game, and you wrote nothing here.", "You wrote nothing here, and it was a big one."))
        assertFalse(say(5, Note("this is not a mistake")).same)
        assertEquals(emptySet<Int>(), Judge.found(game(mapOf(5 to Note("strong", mark = "!")))))
    }

    @Test fun theBarForgivesTheEdges() {
        // 59 is level and 61 is better, but nobody can see that difference.
        assertTrue(Judge.agrees(2, 61.0)); assertTrue(Judge.agrees(3, 55.0)); assertTrue(Judge.agrees(3, 87.0))
        assertFalse(Judge.agrees(3, 45.0)); assertFalse(Judge.agrees(2, 80.0)); assertFalse(Judge.agrees(0, 50.0))
    }

    @Test fun theTurningPointCanBeOneMoveOff() {
        assertEquals("You and Stockfish agree: it turned on 3. a3.", Judge.turned(game(turn = 6), listOf(5))!!.text)
        assertEquals("You said it turned on 1. e4. Stockfish says 3. a3.", Judge.turned(game(turn = 1), listOf(5))!!.text)
    }

    @Test fun findsMovesInOrdinaryWords() {
        val p = game().positions[4]
        fun of(t: String) = Words.moves(t, p)
        assertEquals(listOf("Bb5"), of("Bb5 was better")); assertEquals(listOf("Bb5"), of("maybe bb5!")); assertEquals(listOf("Nxe5"), of("what about Ne5?"))
        assertEquals(listOf("d4"), of("should play d4")); assertEquals(emptyList<String>(), of("my pawn on d4 would hang")); assertEquals(listOf("Nxe5"), of("Knight takes e5"))
        assertEquals(emptyList<String>(), of("I felt fine here, 10 minutes left"))
        assertTrue(Words.regrets("I should have castled")); assertFalse(Words.regrets("wasn\u2019t a mistake")); assertFalse(Words.regrets("I like it"))
    }
}
