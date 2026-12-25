package com.celiumlabs.selfalyze.net

import com.celiumlabs.selfalyze.chess.Pgn
import com.celiumlabs.selfalyze.data.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

const val CHESSCOM = "Chess.com"
const val LICHESS = "Lichess"

class NotFound(message: String) : Exception(message)

/** Downloads your public games by username. No password, no login. */
class Importer(private val openings: Openings) {
    private fun get(url: String, accept: String = "application/json"): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "Selfalyze/1.0 (Android)")
        c.setRequestProperty("Accept", accept)
        c.connectTimeout = 15_000; c.readTimeout = 60_000
        try {
            when (val code = c.responseCode) {
                in 200..299 -> return c.inputStream.bufferedReader().use { it.readText() }
                404, 410 -> throw NotFound("Not found")
                429 -> error("The site is busy. Try again in a minute.")
                else -> error("The site answered with error $code. Try again later.")
            }
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")

    /** Your latest games, newest first, leaving out the ones already here. */
    suspend fun fetch(site: String, username: String, max: Int, known: Set<String>): List<Game> = withContext(Dispatchers.IO) {
        val u = username.trim()
        try { if (site == LICHESS) lichess(get("https://lichess.org/api/games/user/${enc(u)}?max=$max&moves=true&clocks=true&opening=true&perfType=bullet,blitz,rapid,classical,correspondence", "application/x-ndjson"), u, known) else chessCom(u, max, known) }
        catch (e: NotFound) { throw NotFound("There\u2019s no $site player called $u.") }
    }

    private fun chessCom(user: String, max: Int, known: Set<String>): List<Game> {
        val months = JSONObject(get("https://api.chess.com/pub/player/${enc(user.lowercase())}/games/archives")).optJSONArray("archives") ?: JSONArray()
        val out = ArrayList<Game>(); var seen = 0
        // The list only has months with games in them, so this stops early unless you play rarely.
        for (i in months.length() - 1 downTo 0) {
            if (seen >= max) break
            val l = chessComMonth(get(months.getString(i)), user)
            seen += l.size
            out += l
        }
        return out.sortedByDescending { it.playedAt }.take(max).filter { it.id !in known }
    }

    fun chessComMonth(body: String, user: String): List<Game> {
        val a = JSONObject(body).optJSONArray("games") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val g = a.getJSONObject(i)
            if (g.optString("rules") != "chess") return@mapNotNull null
            val p = Pgn.parse(g.optString("pgn")) ?: return@mapNotNull null
            if (p.tags["SetUp"] == "1" || p.moves.size < 4) return@mapNotNull null
            val w = g.getJSONObject("white"); val b = g.getJSONObject("black")
            val white = w.optString("username").equals(user, true)
            val r = (if (white) w else b).optString("result")
            val tc = g.optString("time_control")
            Game(
                id = "cc-" + g.optString("url").substringAfterLast('/').ifBlank { g.optString("uuid") }, url = g.optString("url"), playedAt = g.optLong("end_time") * 1000,
                white = w.optString("username"), black = b.optString("username"), whiteElo = w.optInt("rating"), blackElo = b.optInt("rating"), userIsWhite = white,
                outcome = when (r) { "win" -> "win"; "agreed", "repetition", "stalemate", "insufficient", "50move", "timevsinsufficient" -> "draw"; else -> "loss" },
                baseTime = if ("/" in tc) 0 else tc.substringBefore("+").toIntOrNull() ?: 0, increment = tc.substringAfter("+", "0").toIntOrNull() ?: 0,
                opening = openings.name(p.moves), moves = p.moves, clocks = p.clocks,
            )
        }
    }

    fun lichess(body: String, user: String, known: Set<String>): List<Game> = body.lineSequence().filter { it.isNotBlank() }.mapNotNull { l ->
        val g = JSONObject(l)
        if (g.optString("variant") != "standard" || g.has("initialFen")) return@mapNotNull null
        val id = "li-" + g.optString("id")
        if (id in known || g.optString("status") in setOf("aborted", "noStart", "created", "started")) return@mapNotNull null
        val moves = g.optString("moves").split(" ").filter { it.isNotBlank() }
        if (moves.size < 4) return@mapNotNull null
        val w = g.getJSONObject("players").getJSONObject("white"); val b = g.getJSONObject("players").getJSONObject("black")
        fun name(o: JSONObject) = o.optJSONObject("user")?.optString("name") ?: "Anonymous"
        val white = name(w).equals(user, true)
        val clock = g.optJSONObject("clock")
        Game(
            id = id, url = "https://lichess.org/" + g.optString("id"), playedAt = g.optLong("lastMoveAt", g.optLong("createdAt")),
            white = name(w), black = name(b), whiteElo = w.optInt("rating"), blackElo = b.optInt("rating"), userIsWhite = white,
            outcome = when (g.optString("winner")) { "" -> "draw"; "white" -> if (white) "win" else "loss"; else -> if (white) "loss" else "win" },
            baseTime = clock?.optInt("initial") ?: 0, increment = clock?.optInt("increment") ?: 0,
            opening = g.optJSONObject("opening")?.optString("name").orEmpty().ifBlank { openings.name(moves) }, moves = moves,
            clocks = g.optJSONArray("clocks")?.let { a -> (0 until minOf(a.length(), moves.size)).map { (a.getInt(it) + 50) / 100 } } ?: emptyList(),
        )
    }.toList()

    /** A pasted game. Any comments and side lines in it become your notes. */
    fun paste(text: String, white: Boolean?, username: String?): Game? {
        val p = Pgn.parse(text) ?: return null
        val w = p.tags["White"].orEmpty().ifBlank { "White" }; val b = p.tags["Black"].orEmpty().ifBlank { "Black" }
        val isWhite = white ?: !b.equals(username, true)
        val r = p.tags["Result"] ?: "*"
        val end = com.celiumlabs.selfalyze.engine.Judge.walk(com.celiumlabs.selfalyze.chess.Position.start(), p.moves).last()
        val won = when { r == "1-0" || (end.isCheckmate() && end.turn == 1) -> 0; r == "0-1" || end.isCheckmate() -> 1; r == "1/2-1/2" || end.isStalemate() || end.insufficientMaterial() -> 2; else -> -1 }
        val tc = p.tags["TimeControl"].orEmpty()
        val day = (p.tags["UTCDate"] ?: p.tags["Date"]).orEmpty().replace('.', '-')
        return Game(
            id = "pgn-" + Integer.toHexString((p.moves.joinToString(" ") + w + b + day).hashCode()), url = p.tags["Link"] ?: p.tags["Site"].orEmpty().takeIf { it.startsWith("https://") }.orEmpty(),
            playedAt = runCatching { java.time.LocalDate.parse(day).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrDefault(System.currentTimeMillis()),
            white = w, black = b, whiteElo = p.tags["WhiteElo"]?.toIntOrNull() ?: 0, blackElo = p.tags["BlackElo"]?.toIntOrNull() ?: 0, userIsWhite = isWhite,
            outcome = if (won < 0) "open" else if (won == 2) "draw" else if ((won == 0) == isWhite) "win" else "loss",
            baseTime = tc.substringBefore("+").toIntOrNull() ?: 0, increment = tc.substringAfter("+", "0").toIntOrNull() ?: 0,
            opening = openings.name(p.moves).ifBlank { p.tags["Opening"].orEmpty() }, moves = p.moves, clocks = p.clocks, notes = p.notes,
        )
    }
}

/** Opening names from the Lichess openings list, which is in the public domain. */
class Openings(private val source: () -> InputStream) {
    private val book: Map<String, String> by lazy {
        source().bufferedReader().useLines { l ->
            l.drop(1).mapNotNull { r -> r.split("\t").takeIf { it.size >= 3 }?.let { p -> clean(p[2].split(" ").filter { it.isNotBlank() && !it.endsWith(".") }) to p[1] } }.toMap()
        }
    }
    private fun clean(m: List<String>) = m.joinToString(" ") { it.replace(Regex("[+#!?]"), "") }
    fun name(moves: List<String>): String { for (n in minOf(moves.size, 36) downTo 1) book[clean(moves.take(n))]?.let { return it }; return "" }
}
