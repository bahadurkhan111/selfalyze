package com.celiumlabs.selfalyze.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.celiumlabs.selfalyze.App
import com.celiumlabs.selfalyze.Place
import com.celiumlabs.selfalyze.R
import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.chess.Position
import com.celiumlabs.selfalyze.data.Card
import com.celiumlabs.selfalyze.data.Game
import com.celiumlabs.selfalyze.data.MISSES
import com.celiumlabs.selfalyze.engine.Judge
import com.celiumlabs.selfalyze.net.CHESSCOM
import com.celiumlabs.selfalyze.net.LICHESS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun Root(app: App, night: Boolean = isSystemInDarkTheme()) = CompositionLocalProvider(LocalInk provides if (night) Night else Day) {
    Box(Modifier.fillMaxSize().background(ink.bg), Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
            when (val p = app.place) {
                null -> {}
                Place.Welcome -> Welcome(app)
                Place.Connect -> Connect(app)
                Place.Paste -> Paste(app)
                Place.Games -> Games(app)
                Place.Notebook -> Notebook(app)
                Place.About -> About(app)
                is Place.Playing -> GameScreen(app, p.desk)
            }
        }
    }
}

@Composable
fun Button(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().heightIn(min = 54.dp).tap(enabled, onClick = onClick).background(ink.you, RoundedCornerShape(12.dp)).padding(horizontal = 20.dp), Alignment.Center) { T(text, size = 17.0, weight = 700, color = if (ink.night) Color(0xFF10131C) else Color.White) }

@Composable
private fun TextLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = RedLink(text, modifier, ink.you, onClick)

@Composable
private fun Welcome(app: App) = Column(Modifier.fillMaxSize().background(ink.bg)) {
    Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF2340D6)).clipToBounds()) {
        T("Selfalyze", Modifier.statusBarsPadding().padding(start = 24.dp, top = 22.dp), size = 20.0, weight = 800, color = Color.White, track = -0.02)
        Image(painterResource(R.drawable.art_think), null, Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.94f).padding(top = 80.dp), Alignment.BottomCenter, ContentScale.Fit)
    }
    Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 26.dp, bottom = 16.dp)) {
        Headline("You first.\nThen Stockfish.", size = 32.0)
        T("Write in blue what you saw. The engine corrects it in red.", Modifier.padding(top = 10.dp, bottom = 22.dp), color = ink.mute)
        Button("Bring in my games") { app.go(Place.Connect) }
        TextLink("Paste one game instead", Modifier.padding(top = 6.dp)) { app.go(Place.Paste) }
    }
}

@Composable
private fun Pick(options: List<String>, at: Int, onPick: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
    val c = ink
    options.forEachIndexed { i, s -> Box(Modifier.tap { onPick(i) }.drawBehind { if (i == at) drawLine(c.you, Offset(0f, size.height - 6.dp.toPx()), Offset(size.width, size.height - 6.dp.toPx()), 2.5.dp.toPx()) }.padding(vertical = 12.dp)) { T(s, size = 17.0, weight = 700, color = if (i == at) c.you else c.mute) } }
}

@Composable
private fun Connect(app: App) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
    val c = ink
    var site by remember { mutableIntStateOf(if (app.account?.site == LICHESS) 1 else 0) }
    var name by remember { mutableStateOf(app.account?.username.orEmpty()) }
    fun go() = app.connect(if (site == 1) LICHESS else CHESSCOM, name)
    Header("Your games", null, { app.back() })
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Headline("Where do you play?", Modifier.padding(top = 10.dp, bottom = 8.dp), size = 30.0)
        Pick(listOf(CHESSCOM, LICHESS), site) { site = it }
        Box(Modifier.fillMaxWidth().padding(top = 14.dp).drawBehind { drawLine(c.ink, Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx()) }.padding(vertical = 12.dp)) {
            if (name.isEmpty()) T("Your username", size = 20.0, color = c.mute)
            BasicTextField(name, { name = it.trim() }, Modifier.fillMaxWidth(), textStyle = type(20.0, 600, c.ink), singleLine = true, cursorBrush = SolidColor(c.you), keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }))
        }
        T(app.notice ?: "Only your username. No password, and nothing is posted.", Modifier.padding(top = 12.dp), size = 15.0, weight = if (app.notice != null) 600 else 400, color = if (app.notice != null) c.eng else c.mute)
    }
    Button(if (app.busy) "Fetching your last 30 games" else "Bring in my games", Modifier.padding(horizontal = 20.dp, vertical = 16.dp), !app.busy && name.isNotBlank()) { go() }
}

@Composable
private fun Paste(app: App) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
    val c = ink; val clip = LocalClipboardManager.current
    var side by remember { mutableIntStateOf(0) }; var wrong by remember { mutableStateOf<String?>(null) }
    Header("Paste a game", null, { app.back() })
    Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
        T("Notes and side lines in it become your blue notes, so a Lichess study works too.", Modifier.padding(top = 6.dp), color = c.mute)
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp).drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()); drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(vertical = 12.dp)) {
            if (app.pasted.isEmpty()) TextLink("Paste from clipboard") { app.pasted = clip.getText()?.text.orEmpty(); wrong = if (app.pasted.isBlank()) "There\u2019s nothing to paste." else null }
            else BasicTextField(app.pasted, { app.pasted = it; wrong = null }, Modifier.fillMaxSize(), textStyle = type(15.0, 500, c.ink, 1.5), cursorBrush = SolidColor(c.you))
        }
        wrong?.let { T(it, Modifier.padding(top = 10.dp), size = 15.0, weight = 600, color = c.eng) }
        Pick(listOf("I was White", "I was Black"), side) { side = it }
    }
    Button("Open this game", Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp), app.pasted.isNotBlank()) { wrong = app.paste(app.pasted, side == 0) }
}

@Composable
private fun Games(app: App) = LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    item {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            T("Selfalyze", size = 17.0, weight = 800, track = -0.02)
            Box(Modifier.tap { app.go(Place.Notebook) }.padding(vertical = 12.dp)) { val n = app.due.size; T(if (n > 0) "Notebook, $n due" else "Notebook", size = 15.0, weight = 700) }
        }
        Headline("Your games", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 8.dp), size = 30.0)
    }
    items(app.games, { it.id }) { g -> GameRow(g) { app.open(g.id) } }
    item {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            val a = app.account
            (app.notice ?: if (app.busy) "Looking for new games." else if (app.games.isEmpty()) "Your games will be listed here." else null)?.let { T(it, Modifier.padding(bottom = 6.dp), size = 15.0, color = ink.mute) }
            TextLink(if (a == null) "Bring in my games" else "Playing as ${a.username} on ${a.site}") { app.go(Place.Connect) }
            if (a != null && !app.busy) TextLink("Look for new games") { app.refresh() }
            TextLink("Paste a game") { app.go(Place.Paste) }
            TextLink("About and licences") { app.go(Place.About) }
        }
    }
}

@Composable
private fun GameRow(g: Game, onClick: () -> Unit) {
    val c = ink; val turning = remember(g.evals, g.opened) { if (g.opened) Judge.turning(g) else emptyList() }
    Column(Modifier.fillMaxWidth().tap(onClick = onClick).drawBehind { drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(start = 20.dp, end = 20.dp, top = 15.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            T(g.title, size = 17.0, weight = 700)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!g.opened) Seal(15.dp)
                T(if (g.opened) (if (!g.checked) "Being read" else if (turning.isEmpty()) "No big mistakes" else "${turning.count { it in g.had }} of ${turning.size} found") else if (g.noteCount == 0) "Not started" else if (g.noteCount == 1) "1 note" else "${g.noteCount} notes", size = 14.0, weight = 600)
            }
        }
        T("${g.family}, against ${if (g.opponentElo > 0) "${g.opponentElo}" else g.opponent}", size = 14.0, color = c.mute, max = 1)
        MiniRibbon(g, Modifier.padding(top = 8.dp))
    }
}

/** Positions you misread come back on the same board, in the same place. */
@Composable
private fun Notebook(app: App) = BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
    val c = ink; val side = min(maxWidth - 24.dp, maxHeight - 400.dp).coerceAtLeast(200.dp); val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf(app.due.firstOrNull()) }
    var pick by remember { mutableIntStateOf(-1) }; var tried by remember { mutableStateOf<String?>(null) }; var state by remember { mutableIntStateOf(0) }; var days by remember { mutableIntStateOf(0) }; var missed by remember { mutableStateOf(false) }
    val g = card?.let { app.game(it.gameId) }; val from = if (g != null) g.positions[card!!.ply - 1] else Position.start()
    fun next() { card = app.due.firstOrNull(); pick = -1; tried = null; state = 0; missed = false }
    fun play(k: Card, g: Game, s: Int) {
        val m = from.find(pick, s); pick = -1
        if (m == null) { if (from[s] != 0 && Piece.colorOf(from[s]) == from.turn) pick = s; return }
        val san = from.san(m); tried = san
        fun done(ok: Boolean) { state = if (ok) 2 else 3; if (ok) days = app.answered(k, !missed) else missed = true }
        if (san == Judge.best(g, k.ply)) { done(true); return }
        state = 1
        scope.launch {
            // Another move can be just as good, so Stockfish gets a say before it's called wrong.
            try { val e = app.engine.look(from.play(m), 20, 1500); done(Judge.winAt(g, k.ply - 1)!! - Judge.win(Judge.mine(g, e.cp)) < 5) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { done(false) }
        }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Header("Notebook", if (card == null) "${app.cards.size} positions kept" else "${app.due.size} due today", { app.back() })
        if (g != null) {
            val k = card!!; val m = tried?.takeIf { state >= 1 }?.let { from.parseSan(it) }
            Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                Box(Modifier.width(24.dp).height(side).background(c.soft))
                Board(if (m != null) from.play(m) else from, side, !g.userIsWhite, last = m?.let { listOf(it.from, it.to) } ?: emptyList(), pick = pick, to = if (pick >= 0) from.legalMoves().filter { it.from == pick }.map { it.to } else emptyList()) { s, drop ->
                    if (state == 3) { state = 0; tried = null }
                    if (state == 0) { if (pick >= 0 && pick != s) play(k, g, s) else if (!drop) pick = if (pick == s || from[s] == 0 || Piece.colorOf(from[s]) != from.turn) -1 else s }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
                Headline(when (state) { 1 -> "Checking $tried."; 2 -> if (tried == Judge.best(g, k.ply)) "$tried. You\u2019ve got it." else "$tried works too."; 3 -> "Not $tried. Look again."; else -> "You went wrong here." }, size = 25.0)
                T(when (state) { 2 -> "It comes back ${if (days == 1) "tomorrow" else "in $days days"}."; else -> "You\u2019re ${if (g.userIsWhite) "White" else "Black"}, move ${(k.ply + 1) / 2}. ${g.family}, ${day(g.playedAt)}." }, Modifier.padding(top = 6.dp), color = c.mute)
                if (state == 2) { g.rules[k.ply]?.let { T("Next time I will $it", Modifier.padding(top = 10.dp), weight = 500, color = c.you) }; Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { TextLink(if (app.due.isEmpty()) "Finish" else "Next one") { next() }; TextLink("See the game") { app.open(g.id, k.ply) } } }
                else if (state != 1) TextLink("Show me") { missed = true; app.answered(k, false); app.open(g.id, k.ply) }
                Findings(app)
            }
        } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(top = 14.dp, bottom = 18.dp)) {
                    Headline(if (app.cards.isEmpty()) "Nothing here yet." else "Nothing due today.", size = 30.0)
                    T(if (app.cards.isEmpty()) "Open the engine on a game. The positions you misread are kept here and come back to be played again." else app.cards.minOf { it.due }.let { d -> (d - app.today()).coerceAtLeast(1) }.let { if (it == 1L) "The next one comes back tomorrow." else "The next one comes back in $it days." }, Modifier.padding(top = 10.dp), color = c.mute)
                }
                if (!c.night) Image(painterResource(R.drawable.art_found), null, Modifier.width(130.dp))
            }
            Findings(app)
        }
    }
}

@Composable
private fun Findings(app: App) {
    val c = ink; val open = app.games.filter { it.opened && it.checked }
    val misses = MISSES.indices.map { i -> open.sumOf { g -> g.misses.values.count { it == i } } }
    val calls = open.flatMap { g -> g.notes.filter { (p, n) -> p in g.had && n.call >= 0 }.mapNotNull { (p, n) -> Judge.winAt(g, p)?.let { n.call to Judge.bucket(it) } } }
    val rules = open.flatMap { g -> g.rules.values }.distinct()
    @Composable fun row(a: String, b: String) = Column(Modifier.fillMaxWidth().drawBehind { drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(vertical = 10.dp)) { T(a, weight = 600, lh = 1.35); T(b, size = 14.0, color = c.mute, lh = 1.35) }
    if (misses.sum() > 0 || calls.size >= 3) {
        Column(Modifier.fillMaxWidth().padding(top = 18.dp).drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 14.dp)) {
            T("What keeps costing you", weight = 700)
            MISSES.indices.sortedByDescending { misses[it] }.filter { misses[it] > 0 }.forEach { i -> row(MISSES[i], if (misses.sum() == 1) "Once so far" else "${misses[i]} of ${misses.sum()} times") }
            for ((name, set) in listOf("better" to setOf(3, 4), "worse" to setOf(0, 1), "level" to setOf(2))) {
                val l = calls.filter { it.first in set }; if (l.size < 3) continue
                row("When you say you\u2019re $name", "Stockfish agrees ${l.count { it.second in set }} times out of ${l.size}")
            }
        }
    }
    if (rules.isNotEmpty()) Column(Modifier.padding(top = 18.dp, bottom = 20.dp), Arrangement.spacedBy(8.dp)) { T("Your own rules", weight = 700); rules.forEach { T("Next time I will $it", weight = 500, color = c.you, lh = 1.45) } }
}

@Composable
private fun About(app: App) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    Header("About", null, { app.back() })
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Headline("Selfalyze", Modifier.padding(top = 10.dp), size = 30.0)
        T("Your games, notes and lines stay on this phone, and in your phone\u2019s own backup if you keep one. The only thing it downloads is your public games.")
        T("Selfalyze is free software under the GNU General Public License, version 3. You can read, change and share its code.")
        TextLink("Get the source code") { app.phone.open("https://github.com/bahadurkhan111/selfalyze") }
        T("Stockfish 17.1 by the Stockfish developers, GPL version 3.\nMPChess pieces by Maxime Chupin, GPL version 3 or later.\nNotionists drawings by Zoish, public domain.\nSchibsted Grotesk by Bakken & B\u00e6ck and Henrik Kongsvoll, SIL Open Font License.\nOpening names from Lichess, public domain.", color = ink.mute, lh = 1.7)
        TextLink("Get Stockfish\u2019s source code") { app.phone.open("https://github.com/official-stockfish/Stockfish/tree/sf_17.1") }
        Spacer(Modifier.height(20.dp))
    }
}
