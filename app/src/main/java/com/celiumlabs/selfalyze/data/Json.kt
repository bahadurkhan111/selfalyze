package com.celiumlabs.selfalyze.data

import org.json.JSONArray
import org.json.JSONObject

/** Games are stored as plain JSON, so a backup can be read by anything. */
object Json {
    private fun <T> arr(l: Iterable<T>, f: (T) -> Any = { it as Any }) = JSONArray().also { a -> l.forEach { a.put(f(it)) } }
    private fun strings(a: JSONArray?) = a?.let { (0 until it.length()).map { i -> it.getString(i) } } ?: emptyList()
    private fun ints(a: JSONArray?) = a?.let { (0 until it.length()).map { i -> it.getInt(i) } } ?: emptyList()
    private fun <T> byPly(o: JSONObject?, f: (JSONObject, String) -> T): Map<Int, T> =
        o?.keys()?.asSequence()?.mapNotNull { k -> k.toIntOrNull()?.let { it to f(o, k) } }?.toMap()?.toSortedMap() ?: emptyMap()
    private fun <T> map(m: Map<*, T>, f: (T) -> Any) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k.toString(), f(v)) } }

    private fun note(n: Note): JSONObject = JSONObject().put("text", n.text).put("call", n.call).put("mark", n.mark)
        .put("lines", arr(n.lines) { JSONObject().put("san", arr(it.san)).put("call", it.call).put("after", it.after) })

    private fun note(o: JSONObject) = Note(
        o.optString("text"), o.optInt("call", -1), o.optString("mark"),
        o.optJSONArray("lines")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { CalcLine(strings(it.optJSONArray("san")), it.optInt("call", -1), it.optBoolean("after")) } } } ?: emptyList(),
    )

    fun write(g: Game): String = JSONObject()
        .put("id", g.id).put("url", g.url).put("playedAt", g.playedAt).put("white", g.white).put("black", g.black)
        .put("whiteElo", g.whiteElo).put("blackElo", g.blackElo).put("userIsWhite", g.userIsWhite).put("outcome", g.outcome)
        .put("baseTime", g.baseTime).put("increment", g.increment).put("opening", g.opening)
        .put("moves", g.moves.joinToString(" ")).put("clocks", arr(g.clocks))
        .put("notes", map(g.notes) { note(it) }).put("turn", g.turn).put("opened", g.opened).put("had", arr(g.had))
        .put("evals", arr(g.evals) { JSONObject().put("cp", it.cp).put("pv", it.pv.joinToString(" ")) }).put("checked", g.checked)
        .put("levels", map(g.levels) { it }).put("misses", map(g.misses) { it }).put("rules", map(g.rules) { it })
        .put("lineChecks", map(g.lineChecks) {
            JSONObject().put("at", it.at).put("yours", it.yours).put("better", it.better).put("keeps", it.keeps).put("drops", it.drops).put("end", it.end).put("next", it.next)
        }).toString()

    fun game(text: String): Game {
        val o = JSONObject(text)
        return Game(
            id = o.getString("id"), url = o.optString("url"), playedAt = o.optLong("playedAt"), white = o.optString("white"), black = o.optString("black"),
            whiteElo = o.optInt("whiteElo"), blackElo = o.optInt("blackElo"), userIsWhite = o.optBoolean("userIsWhite", true), outcome = o.optString("outcome", "draw"),
            baseTime = o.optInt("baseTime"), increment = o.optInt("increment"), opening = o.optString("opening"),
            moves = o.optString("moves").split(" ").filter { it.isNotBlank() }, clocks = ints(o.optJSONArray("clocks")),
            notes = byPly(o.optJSONObject("notes")) { j, k -> note(j.getJSONObject(k)) }, turn = o.optInt("turn"), opened = o.optBoolean("opened"), had = ints(o.optJSONArray("had")).toSet(),
            evals = o.optJSONArray("evals")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Eval(it.getInt("cp"), it.optString("pv").split(" ").filter { u -> u.isNotBlank() }) } } } ?: emptyList(),
            checked = o.optBoolean("checked"), levels = byPly(o.optJSONObject("levels")) { j, k -> j.getInt(k) }, misses = byPly(o.optJSONObject("misses")) { j, k -> j.getInt(k) },
            rules = byPly(o.optJSONObject("rules")) { j, k -> j.getString(k) },
            lineChecks = o.optJSONObject("lineChecks")?.let { j ->
                j.keys().asSequence().associateWith { k -> j.getJSONObject(k).let { LineCheck(it.getInt("at"), it.optBoolean("yours"), it.optString("better"), it.optInt("keeps"), it.optInt("drops"), it.optInt("end"), it.optString("next")) } }
            } ?: emptyMap(),
        )
    }

    fun write(cards: List<Card>): String = arr(cards) { JSONObject().put("game", it.gameId).put("ply", it.ply).put("due", it.due).put("step", it.step) }.toString()
    fun cards(text: String): List<Card> = JSONArray(text).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Card(it.getString("game"), it.getInt("ply"), it.getLong("due"), it.optInt("step")) } } }
}
