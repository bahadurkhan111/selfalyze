package com.celiumlabs.selfalyze.data

import com.celiumlabs.selfalyze.chess.Position

/** A move that passes the turn, to see what the other side wants. Never part of a real game. */
const val PASS = "--"

/** Who stands better, always from your side of the board. */
val CALLS = listOf("Losing", "Worse", "Level", "Better", "Winning")

/** A line you calculated. It replaces the move it hangs on. */
data class CalcLine(
    val san: List<String>,
    /** Your verdict at the end, an index into [CALLS], or -1. */
    val call: Int = -1,
    /** Played after the engine was opened, so it never counts as your own analysis. */
    val after: Boolean = false,
)

/** What you left on one move. */
data class Note(val text: String = "", val call: Int = -1, val mark: String = "", val lines: List<CalcLine> = emptyList()) {
    val isEmpty: Boolean get() = text.isBlank() && call < 0 && mark.isEmpty() && lines.isEmpty()
    /** True when something was written before the engine was opened. */
    val isYours: Boolean get() = text.isNotBlank() || call >= 0 || mark.isNotEmpty() || lines.any { !it.after }
}

/** What Stockfish found in one of your lines. Scores are from your side. */
data class LineCheck(val at: Int, val yours: Boolean, val better: String, val keeps: Int, val drops: Int, val end: Int, val next: String)

/** Stockfish's view of one position: the score from White's side and its best line in UCI. */
data class Eval(val cp: Int, val pv: List<String> = emptyList())

data class Game(
    val id: String,
    val url: String = "",
    val playedAt: Long,
    val white: String,
    val black: String,
    val whiteElo: Int = 0,
    val blackElo: Int = 0,
    val userIsWhite: Boolean = true,
    /** "win", "loss" or "draw" from your side, or "open" when the game has no result. */
    val outcome: String,
    val baseTime: Int = 0,
    val increment: Int = 0,
    val opening: String = "",
    val moves: List<String>,
    /** Clock after each move in seconds, -1 where unknown. */
    val clocks: List<Int> = emptyList(),
    /** Keyed by ply, where 1 is White's first move. */
    val notes: Map<Int, Note> = emptyMap(),
    /** The move you said the game turned on. */
    val turn: Int = 0,
    val opened: Boolean = false,
    /** The moves you had written something on when the engine was opened. */
    val had: Set<Int> = emptySet(),
    /** One per position, from the start to the end. Shorter while Stockfish is still reading. */
    val evals: List<Eval> = emptyList(),
    val checked: Boolean = false,
    /** How much of each correction you have opened: 0 the cost, 1 the move, 2 the reason. */
    val levels: Map<Int, Int> = emptyMap(),
    /** How you missed each one: an index into [MISSES]. */
    val misses: Map<Int, Int> = emptyMap(),
    val rules: Map<Int, String> = emptyMap(),
    val lineChecks: Map<String, LineCheck> = emptyMap(),
) {
    val opponent: String get() = if (userIsWhite) black else white
    val opponentElo: Int get() = if (userIsWhite) blackElo else whiteElo
    val yours: Int get() = if (userIsWhite) 1 else 0
    fun isMine(ply: Int) = ply % 2 == yours
    val title: String get() = if (outcome == "open") "Unfinished, you had " + (if (userIsWhite) "White" else "Black") else when (outcome) { "win" -> "Won"; "loss" -> "Lost"; else -> "Drew" } + if (userIsWhite) " as White" else " as Black"
    val family: String get() = opening.substringBefore(":").substringBefore(",").trim().ifBlank { "Unnamed opening" }
    val noteCount: Int get() = notes.values.count { it.isYours }

    /** Every position, from the start to the end. */
    val positions: List<Position> by lazy {
        val out = ArrayList<Position>(moves.size + 1)
        var p = Position.start(); out += p
        for (s in moves) { p = p.play(p.parseSan(s) ?: break); out += p }
        out
    }

    /** Seconds spent on a move, or -1 when the game carries no clocks. */
    fun secondsOn(ply: Int): Int {
        val now = clocks.getOrNull(ply - 1) ?: return -1
        val before = if (ply <= 2) baseTime else clocks.getOrNull(ply - 3) ?: return -1
        if (now < 0 || before <= 0) return -1
        return (before - now + increment).coerceAtLeast(0)
    }
    val hasClocks: Boolean get() = clocks.any { it >= 0 } && baseTime > 0

    fun label(ply: Int): String = "${(ply + 1) / 2}${if (ply % 2 == 1) "." else "..."} ${moves[ply - 1]}"
}

val MISSES = listOf("Didn\u2019t see it", "Miscalculated", "Misjudged")

/** A position you misread, coming back to be played again. */
data class Card(val gameId: String, val ply: Int, val due: Long, val step: Int = 0) {
    val key: String get() = "$gameId#$ply"
}

/** Days until a position comes back after each correct answer. */
val STEPS = listOf(1, 3, 9, 21, 60)

data class Account(val site: String, val username: String)
