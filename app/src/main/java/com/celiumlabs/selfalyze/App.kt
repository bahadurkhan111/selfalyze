package com.celiumlabs.selfalyze

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.celiumlabs.selfalyze.chess.Pgn
import com.celiumlabs.selfalyze.data.Account
import com.celiumlabs.selfalyze.data.Card
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.PASS
import com.celiumlabs.selfalyze.data.STEPS
import com.celiumlabs.selfalyze.data.Store
import com.celiumlabs.selfalyze.engine.Judge
import com.celiumlabs.selfalyze.engine.Thinker
import com.celiumlabs.selfalyze.net.Importer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** What the phone itself has to do for the app. */
interface Phone {
    /** Opens the phone's own speech box, or false when it has none. */
    fun listen(onText: (String) -> Unit): Boolean
    fun share(name: String, text: String)
    fun open(url: String)
}

sealed interface Place {
    data object Welcome : Place
    data object Connect : Place
    data object Paste : Place
    data object Games : Place
    data object Notebook : Place
    data object About : Place
    data class Playing(val desk: Desk) : Place
}

/** The whole app's state. The screens only read it and call it. */
class App(val store: Store, val engine: Thinker, val importer: Importer, val phone: Phone, val scope: CoroutineScope) {
    val games = mutableStateListOf<Game>()
    val cards = mutableStateListOf<Card>()
    var account by mutableStateOf<Account?>(null)
    var place by mutableStateOf<Place?>(null)
    var busy by mutableStateOf(false)
    /** Shown at the foot of a list, and gone once it has been read. */
    var notice by mutableStateOf<String?>(null)
    var pasted by mutableStateOf("")

    private val dirty = HashSet<String>()
    private var saving: Job? = null
    private var reading: Job? = null

    fun start(): Job = scope.launch {
        val (g, c, a) = withContext(Dispatchers.IO) { Triple(store.loadGames(), store.loadCards(), store.account()) }
        games += g; cards += c; account = a
        if (place == null) place = if (a == null && g.isEmpty()) Place.Welcome else Place.Games
        if (a != null) refresh()
    }

    fun game(id: String): Game? = games.firstOrNull { it.id == id }

    fun update(id: String, f: (Game) -> Game) {
        val i = games.indexOfFirst { it.id == id }; if (i < 0) return
        val next = f(games[i]); if (next == games[i]) return
        games[i] = next
        dirty += id; saveSoon()
    }

    private fun saveSoon() {
        if (saving?.isActive == true) return
        saving = scope.launch { delay(400); flush() }
    }

    /** Writes everything that has changed. Also called when the app leaves the screen. */
    suspend fun flush() {
        val l = dirty.mapNotNull { game(it) }; dirty.clear()
        withContext(Dispatchers.IO) { l.forEach { store.save(it) } }
    }
    fun flushNow() { dirty.mapNotNull { game(it) }.forEach { store.save(it) }; dirty.clear() }

    // Getting games in

    fun connect(site: String, username: String) {
        if (busy || username.isBlank()) return
        busy = true; notice = null
        scope.launch {
            try {
                val l = importer.fetch(site, username, 30, games.map { it.id }.toSet())
                val a = Account(site, username.trim()); account = a
                withContext(Dispatchers.IO) { store.save(a) }
                add(l)
                notice = if (games.isEmpty()) "No games found for ${a.username} yet." else null
                place = Place.Games
            } catch (e: CancellationException) { throw e } catch (e: Exception) { notice = say(e) } finally { busy = false }
        }
    }

    fun refresh() {
        val a = account ?: return; if (busy) return
        busy = true
        scope.launch {
            try { add(importer.fetch(a.site, a.username, 30, games.map { it.id }.toSet())); notice = null }
            catch (e: CancellationException) { throw e } catch (e: Exception) { notice = say(e) } finally { busy = false }
        }
    }

    private fun say(e: Exception) = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException -> "No connection. Your saved games still work."
        else -> e.message ?: "Something went wrong. Try again."
    }

    private suspend fun add(l: List<Game>) {
        if (l.isEmpty()) return
        withContext(Dispatchers.IO) { l.forEach { store.save(it) } }
        Snapshot.withMutableSnapshot {
            val all = (games + l).distinctBy { it.id }.sortedByDescending { it.playedAt }
            games.clear(); games += all
        }
    }

    /** Returns what went wrong, or null when the game is open. */
    fun paste(text: String, white: Boolean?): String? {
        val g = importer.paste(text, white, account?.username) ?: return "I can\u2019t find a game in that. Paste the PGN, starting from move 1."
        val old = game(g.id)
        if (old == null) scope.launch { add(listOf(g)); pasted = ""; open(g.id) } else { pasted = ""; open(g.id) }
        return null
    }

    fun delete(id: String) {
        games.removeAll { it.id == id }; cards.removeAll { it.gameId == id }
        dirty -= id
        scope.launch(Dispatchers.IO) { store.delete(id); store.save(cards.toList()) }
    }

    // Moving around

    fun open(id: String, ply: Int? = null) {
        val g = game(id) ?: return
        val desk = Desk(this, id)
        desk.ply = ply ?: if (g.opened) Judge.turning(g).let { t -> val f = Judge.found(g, t); t.firstOrNull { it !in f } } ?: 0 else g.notes.keys.maxOrNull() ?: 0
        place = Place.Playing(desk)
        read(id)
        if (g.opened) desk.test()
    }

    fun go(p: Place) { (place as? Place.Playing)?.let { reading?.cancel() }; notice = null; place = p }

    val canGoBack: Boolean get() = place !is Place.Games && place !is Place.Welcome && place != null
    fun back() {
        val p = place
        if (p is Place.Playing && p.desk.back()) return
        go(if (p is Place.Connect && account == null && games.isEmpty()) Place.Welcome else if (p is Place.Paste && games.isEmpty() && account == null) Place.Welcome else Place.Games)
    }

    // Stockfish reads ahead while you think. Nothing it finds is shown until you open it.

    private fun read(id: String) {
        reading?.cancel()
        val g0 = game(id) ?: return
        if (g0.checked || !engine.available) return
        reading = scope.launch {
            try {
                for (i in g0.evals.size until g0.positions.size) {
                    val e = engine.look(g0.positions[i], 18, 700)
                    update(id) { if (it.evals.size == i) it.copy(evals = it.evals + e) else it }
                }
                // Look again, longer, at the moves that seem to have decided it, before saying so.
                val twice = HashSet<Int>()
                repeat(3) {
                    val g = game(id) ?: return@launch
                    val todo = Judge.turning(g).flatMap { listOf(it - 1, it) }.filter { twice.add(it) }
                    for (i in todo) { val e = engine.look(g.positions[i], 24, 3000); update(id) { x -> x.copy(evals = x.evals.toMutableList().also { l -> l[i] = e }) } }
                }
                update(id) { it.copy(checked = true) }
                collect(id)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { (place as? Place.Playing)?.desk?.takeIf { it.id == id }?.failed = true }
        }
    }

    /** Puts the positions you misread in the notebook, once the game has been opened and checked. */
    fun collect(id: String) {
        val g = game(id) ?: return
        if (!g.opened || !g.checked) return
        val have = cards.map { it.key }.toSet()
        // A position where you already played the better move has nothing left to teach.
        val l = Judge.turning(g).filter { p -> Judge.solved(g, p)?.let { Judge.played(g, p, it) } != true }.map { Card(id, it, today() + 1) }.filter { it.key !in have }
        if (l.isEmpty()) return
        cards += l; keepCards()
    }
    private fun keepCards() { val l = cards.toList(); scope.launch(Dispatchers.IO) { store.save(l) } }

    fun today() = LocalDate.now().toEpochDay()
    val due: List<Card> get() = cards.filter { it.due <= today() && game(it.gameId) != null }.sortedBy { it.due }

    /** Returns the days until it comes back. */
    fun answered(c: Card, right: Boolean): Int {
        val step = if (right) minOf(c.step + 1, STEPS.lastIndex) else 0
        val days = if (right) STEPS[step] else 1
        val i = cards.indexOfFirst { it.key == c.key }
        if (i >= 0) { cards[i] = c.copy(step = step, due = today() + days); keepCards() }
        return days
    }

    fun share(id: String) { game(id)?.let { phone.share("${it.white} - ${it.black}", Pgn.write(it)) } }

    /** Another of your games that reached the same position, latest first, with the ply where it did. */
    fun sameBefore(g: Game): Triple<Game, Int, Int>? {
        val mine = g.positions.take(41).mapIndexed { i, p -> p.key() to i }.drop(9).toMap()
        var best: Triple<Game, Int, Int>? = null; var count = 0; var deep = 0
        for (o in games) {
            if (o.id == g.id || o.userIsWhite != g.userIsWhite) continue
            val at = o.positions.take(41).withIndex().lastOrNull { it.value.key() in mine } ?: continue
            val p = mine.getValue(at.value.key())
            if (p > deep) { deep = p; count = 1; best = Triple(o, at.index, 1) } else if (p == deep) { count++ }
        }
        return best?.copy(third = count)
    }

    companion object { fun key(ply: Int, san: List<String>) = Judge.key(ply, san); const val pass = PASS }
}
