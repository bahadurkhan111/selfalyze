package com.celiumlabs.selfalyze.engine

import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.data.Eval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File

interface Thinker {
    val available: Boolean
    /** One position, scored from White's side. */
    suspend fun look(p: Position, depth: Int = 16, ms: Int = 900): Eval
    fun stop()
}

/** Stockfish running on the phone as its own process, spoken to over UCI. One search at a time. */
class Engine(private val binary: File) : Thinker {
    private val lock = Mutex()
    private var process: Process? = null
    private var input: BufferedWriter? = null
    private var output: BufferedReader? = null
    private val cache = object : LinkedHashMap<String, Pair<Int, Eval>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Int, Eval>>) = size > 600
    }

    override val available: Boolean get() = binary.exists()

    private fun send(cmd: String) { input?.apply { write(cmd); newLine(); flush() } }

    private fun readUntil(prefix: String, onLine: (String) -> Unit = {}): String {
        val r = output ?: error("Stockfish isn\u2019t running")
        while (true) { val l = r.readLine() ?: error("Stockfish stopped"); onLine(l); if (l.startsWith(prefix)) return l }
    }

    private fun ensure() {
        if (process?.isAlive == true) return
        check(binary.exists()) { "Stockfish isn\u2019t in this build" }
        val p = ProcessBuilder(binary.absolutePath).redirectErrorStream(true).start()
        process = p; input = p.outputStream.bufferedWriter(); output = p.inputStream.bufferedReader()
        send("uci"); readUntil("uciok")
        send("setoption name Threads value ${(Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 4)}")
        send("setoption name Hash value 64")
        send("isready"); readUntil("readyok")
    }

    override suspend fun look(p: Position, depth: Int, ms: Int): Eval {
        if (p.isCheckmate()) return Eval(if (p.turn == 0) -Judge.MATE else Judge.MATE)
        if (p.isStalemate() || p.insufficientMaterial()) return Eval(0)
        val fen = p.fen()
        synchronized(cache) { cache[fen] }?.let { (d, e) -> if (d >= ms) return e }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    ensure()
                    send("position fen $fen"); send("go depth $depth movetime $ms")
                    var e = Eval(0)
                    val done = readUntil("bestmove") { l -> if (l.startsWith("info") && " pv " in l && "bound" !in l) info(l, p.whiteToMove)?.let { e = it } }
                    if (e.pv.isEmpty()) e = e.copy(pv = listOfNotNull(done.split(" ").getOrNull(1)?.takeIf { it != "(none)" }))
                    synchronized(cache) { cache[fen] = ms to e }
                    e
                } catch (t: Throwable) { stop(); throw t }
            }
        }
    }

    override fun stop() {
        runCatching { send("quit") }; runCatching { process?.destroy() }
        process = null; input = null; output = null
    }

    companion object {
        fun info(l: String, white: Boolean): Eval? {
            val t = l.split(" "); val s = t.indexOf("score"); val pv = t.indexOf("pv")
            if (s < 0 || pv < 0) return null
            val v = t.getOrNull(s + 2)?.toIntOrNull() ?: return null
            val cp = if (t[s + 1] == "mate") (if (v > 0) Judge.MATE - v else -Judge.MATE - v) else v
            return Eval(if (white) cp else -cp, t.subList(pv + 1, t.size).take(10))
        }
    }
}
