package com.celiumlabs.selfalyze.data

import org.json.JSONObject
import java.io.File

/** Everything lives in the app's own folder on the phone. One file per game. */
class Store(private val dir: File) {
    private val games = File(dir, "games").apply { mkdirs() }

    private fun file(id: String) = File(games, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    /** Writes to a second file first, so a crash can never leave half a game behind. */
    private fun put(f: File, text: String) = synchronized(this) {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }

    fun loadGames(): List<Game> = games.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { f -> runCatching { Json.game(f.readText()) }.getOrNull()?.takeIf { it.moves.isNotEmpty() } }
        .sortedByDescending { it.playedAt }

    fun save(g: Game) = put(file(g.id), Json.write(g))
    fun delete(id: String) { file(id).delete() }

    fun loadCards(): List<Card> = runCatching { Json.cards(File(dir, "cards.json").readText()) }.getOrDefault(emptyList())
    fun save(cards: List<Card>) = put(File(dir, "cards.json"), Json.write(cards))

    fun account(): Account? = runCatching { JSONObject(File(dir, "account.json").readText()).let { Account(it.getString("site"), it.getString("username")) } }.getOrNull()
    fun save(a: Account) = put(File(dir, "account.json"), JSONObject().put("site", a.site).put("username", a.username).toString())
}
