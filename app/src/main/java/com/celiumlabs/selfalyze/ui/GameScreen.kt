package com.celiumlabs.selfalyze.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.celiumlabs.selfalyze.App
import com.celiumlabs.selfalyze.Desk
import com.celiumlabs.selfalyze.Place
import com.celiumlabs.selfalyze.chess.Move
import com.celiumlabs.selfalyze.chess.Piece
import com.celiumlabs.selfalyze.data.PASS
import com.celiumlabs.selfalyze.engine.Judge
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun day(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().let { it.format(DateTimeFormatter.ofPattern(if (it.year == LocalDate.now().year) "d MMMM" else "d MMM yyyy", Locale.ENGLISH)) }

@Composable
fun Header(title: String, sub: String?, onBack: () -> Unit, right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(58.dp).padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).tap(label = "Back", onClick = onBack).semantics { contentDescription = "Back" }, Alignment.Center) { Glyph(Icon.BACK) }
        Column(Modifier.weight(1f)) {
            T(title, weight = 700, lh = 1.2, max = 1)
            if (sub != null) T(sub, size = 13.0, color = ink.mute, lh = 1.25, max = 1)
        }
        right()
    }
}

/** The one screen. The board, the ribbon, the page and the controls keep their places from start to finish. */
@Composable
fun GameScreen(app: App, desk: Desk) {
    val g = desk.g; val c = ink; val scroll = remember(desk) { androidx.compose.foundation.ScrollState(0) }
    val turning = remember(g.evals, g.opened) { if (g.opened) Judge.turning(g) else emptyList() }
    val draw = remember(desk) { Animatable(1f) }
    LaunchedEffect(desk.reveal) { if (desk.reveal > 0) { draw.snapTo(0f); draw.animateTo(1f, tween(1250, easing = CubicBezierEasing(0.5f, 0.1f, 0.3f, 1f))) } }
    var nudge by remember { mutableIntStateOf(0) }
    LaunchedEffect(nudge) { if (nudge > 0) { delay(1600); nudge = 0 } }
    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        val wide = maxWidth; val board = min(wide - 24.dp, maxHeight - 400.dp).coerceAtLeast(200.dp)
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Header(g.title, "${g.family}, ${day(g.playedAt)}", { desk.back(); app.go(Place.Games) }) {
                if (g.opened) Box(Modifier.tap { app.share(g.id) }.padding(vertical = 12.dp)) { T("Share", size = 15.0, weight = 700) }
                else Row(Modifier.tap { if (!desk.sheet) desk.openSheet() }.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Seal(20.dp); T("Open engine", size = 15.0, weight = 700, color = c.eng) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                Box(Modifier.width(24.dp + board).height(board)) {
                    GameBoard(desk, board, Modifier.offset(x = 24.dp))
                    val sf = if (!g.opened) null else if (desk.br != null) desk.answerHere?.let { Judge.win(Judge.mine(g, it.cp)) } else Judge.winAt(g, desk.ply)
                    EvalBar(desk.call, sf, g.opened || desk.ply == 0 || desk.sheet, board, nudge > 0, desk::setCall, !g.userIsWhite)
                    desk.promote?.let { Promotion(desk, Modifier.align(Alignment.Center).offset(x = 12.dp)) }
                }
            }
            Ribbon(g, desk.on, draw.value, turning) { p -> desk.goTo(p) }
            Page(app, desk, turning, scroll, { nudge++ }, Modifier.weight(1f))
            Dock(desk)
        }
        AnimatedVisibility(desk.sheet, Modifier.padding(top = 58.dp + board + 58.dp), enter = slideInVertically(tween(260)) { it / 5 } + fadeIn(tween(200)), exit = slideOutVertically(tween(180)) { it / 5 } + fadeOut(tween(150))) { SealSheet(desk) }
        if (desk.typing) Composer(desk, Modifier.align(Alignment.BottomCenter))
        LaunchedEffect(desk.toast) { if (desk.toast != null) { delay(2600); desk.toast = null } }
    }
}

@Composable
private fun GameBoard(desk: Desk, side: Dp, modifier: Modifier) {
    val g = desk.g; val c = ink; val here = desk.here; val br = desk.br
    fun spots(m: Move?) = m?.let { listOf(it.from, it.to) } ?: emptyList()
    val arrows = ArrayList<Arrow>(); var last = emptyList<Int>(); var hot = emptyList<Int>(); var shown = here
    if (br != null) {
        val walk = Judge.walk(desk.base, desk.path)
        val moves = desk.path.mapIndexed { i, s -> if (s == PASS) null else walk[i].parseSan(s) }
        if (desk.frozen) { shown = desk.base; moves.takeLast(2).forEachIndexed { i, m -> if (m != null) arrows += Arrow(m.from, m.to, if (i == minOf(moves.size, 2) - 1) PenBlue else Color(0xFF7F8DBD)) } }
        else last = spots(moves.lastOrNull())
        desk.answerHere?.let { desk.uci(it) }?.let { arrows += Arrow(it.from, it.to, PenRed) }
    } else if (!desk.instead && desk.ply > 0) {
        val before = g.positions[desk.ply - 1]; val played = before.parseSan(g.moves[desk.ply - 1])!!
        val lv = if (g.opened && desk.correction(desk.ply)) g.levels[desk.ply] ?: 0 else 0
        if (lv > 0) {
            shown = before; arrows += Arrow(played.from, played.to, PenBlue)
            Move.fromUci(g.evals[desk.ply - 1].pv.first())?.let { arrows += Arrow(it.from, it.to, PenRed) }
            if (lv > 1) g.evals.getOrNull(desk.ply)?.pv?.firstOrNull()?.let { Move.fromUci(it) }?.let { hot = spots(it) }
        } else last = spots(played)
    }
    val to = if (desk.pick >= 0 && !desk.frozen) here.legalMoves().filter { it.from == desk.pick }.map { it.to }.distinct() else emptyList()
    val keep = if (desk.fade) remember(shown.key()) { shown.inTheFight() } else null
    Board(shown, side, !g.userIsWhite, modifier, last, hot, desk.pick, to, keep, arrows, desk.frozen, desk::touch)
}

@Composable
private fun Promotion(desk: Desk, modifier: Modifier) {
    val c = ink; val black = desk.here.turn == 1
    Row(modifier.background(c.bg).padding(8.dp)) {
        for (t in listOf(Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT)) Box(Modifier.size(60.dp).tap(label = Piece.name(t)) { desk.promoteTo(t) }, Alignment.Center) {
            Image(painterResource(pieceArt(if (black) t or Piece.BLACK else t)), Piece.name(t), Modifier.size(52.dp))
        }
    }
}

@Composable
private fun Tool(text: String, modifier: Modifier, on: Boolean = false, enabled: Boolean = true, size: Double = 15.0, weight: Int = 600, onClick: () -> Unit) {
    val c = ink
    Box(modifier.height(48.dp).tap(enabled, onClick = onClick).drawBehind { if (on) { val w = 21.dp.toPx(); drawLine(c.you, Offset(this.size.width / 2 - w, this.size.height - 8.dp.toPx()), Offset(this.size.width / 2 + w, this.size.height - 8.dp.toPx()), 2.5.dp.toPx()) } }, Alignment.Center) {
        T(text, size = size, weight = weight, color = if (on) c.you else c.ink)
    }
}

/** Always the same two rows: what you can say or read about this move, and how to move or look. */
@Composable
private fun Dock(desk: Desk) {
    val g = desk.g; val c = ink; val br = desk.br
    Column(Modifier.fillMaxWidth().background(c.bg).drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }) {
        Box(Modifier.fillMaxWidth().heightIn(min = 47.dp).drawBehind { drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }) {
            val toast = desk.toast
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (g.opened && br != null) {
                    val a = desk.answerHere
                    T(when { desk.failed && a == null -> "Stockfish stopped. Open the game again."; a == null -> "Thinking"; a.pv.isEmpty() -> if (desk.here.isCheckmate()) "That\u2019s mate" else "The game ends here"; else -> "${Judge.show(Judge.mine(g, a.cp))}, then ${Judge.sans(desk.here, a.pv, 3).joinToString(" ")}" }, Modifier.weight(1f).padding(vertical = 12.dp), size = 15.0, weight = 600, color = c.eng, max = 1)
                    val next = a?.pv?.firstOrNull()?.let { Judge.san(desk.here, it) }
                    if (next != null) Box(Modifier.tap { Move.fromUci(a.pv.first())?.let { desk.pick = it.from; desk.touch(it.to, true); desk.promote?.let { p -> desk.promoteTo(Move.fromUci(a.pv.first())!!.promo) } } }.padding(12.dp)) { T("Play $next", size = 15.0, weight = 700, color = c.eng, max = 1) }
                } else if (g.opened && !desk.writingRule) {
                    T("Play any move to ask Stockfish.", Modifier.weight(1f).padding(vertical = 12.dp), size = 15.0, color = c.mute, max = 1)
                    if (desk.marks().isNotEmpty()) Box(Modifier.tap { desk.nextMark() }.padding(12.dp)) { T("Next mark", size = 15.0, weight = 700, color = c.eng) }
                } else if (br != null) {
                    T(if (desk.call >= 0) "Go back and play another move to branch." else "Drag the bar. Who\u2019s better at the end?", Modifier.weight(1f).padding(vertical = 12.dp), size = 15.0, weight = 500, color = c.you, max = 1)
                    Box(Modifier.size(47.dp).tap(label = "Delete this line") { desk.deleteLine() }.semantics { contentDescription = "Delete this line" }, Alignment.Center) { Glyph(Icon.CROSS, color = c.you) }
                } else {
                    val hint = when { desk.ply == 0 -> "Play through. Stop where you weren\u2019t sure."; desk.writingRule -> if (desk.text.isBlank()) "Next time I will..." else "Edit your rule"; desk.text.isNotBlank() -> "Edit your note"; g.isMine(desk.ply) -> "What were you thinking?"; else -> "What did you make of this?" }
                    Box(Modifier.weight(1f).tap(desk.ply > 0) { desk.typing = true }.padding(vertical = 12.dp)) { T(hint, color = c.mute, max = 1) }
                    if (desk.ply > 0) Box(Modifier.size(47.dp).tap(label = "Say it out loud") { desk.listen() }.semantics { contentDescription = "Say it out loud" }, Alignment.Center) { Glyph(Icon.MIC) }
                }
            }
            if (toast != null) Box(Modifier.matchParentSize().background(c.ink).padding(horizontal = 20.dp), Alignment.CenterStart) { T(toast, size = 14.5, weight = 600, color = c.bg, lh = 1.2, max = 2) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(64.dp).height(48.dp).tap(br != null || desk.ply > 0, "Previous move") { desk.step(-1) }.semantics { contentDescription = "Previous move" }, Alignment.Center) { Glyph(Icon.BACK, 27.dp, weight = 2.2f) }
            Tool("Pass", Modifier.weight(1f), enabled = !desk.here.inCheck() && !(br == null && desk.ply >= g.moves.size)) { desk.pass() }
            Tool("Fade", Modifier.weight(1f), desk.fade) { desk.fade = !desk.fade }
            Tool("Freeze", Modifier.weight(1f), desk.freeze, !g.opened) { desk.toggleFreeze() }
            Box(Modifier.width(64.dp).height(48.dp).tap(br != null || desk.ply < g.moves.size, "Next move") { desk.step(1) }.semantics { contentDescription = "Next move" }, Alignment.Center) { Glyph(Icon.NEXT, 27.dp, weight = 2.2f) }
        }
    }
}

/** Typing happens in its own strip above the keyboard, so the board stays where it was. */
@Composable
private fun Composer(desk: Desk, modifier: Modifier) {
    val c = ink; val g = desk.g; val rule = desk.writingRule; val focus = remember { FocusRequester() }
    var v by remember(desk.ply) { mutableStateOf(TextFieldValue(desk.text, TextRange(desk.text.length))) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier.fillMaxWidth().imePadding().navigationBarsPadding().background(c.bg).drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 72.dp, max = 124.dp).padding(vertical = 11.dp)) {
                if (v.text.isEmpty()) T(if (rule) "Next time I will..." else "What were you thinking on ${g.label(desk.ply)}?", color = c.mute, lh = 1.45)
                BasicTextField(v, { v = it; desk.setText(it.text) }, Modifier.fillMaxWidth().focusRequester(focus), textStyle = type(16.0, 500, c.you, 1.45), cursorBrush = SolidColor(c.you), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
            }
            Box(Modifier.tap { desk.typing = false; desk.jump++ }.padding(12.dp)) { T("Done", size = 15.0, weight = 700, color = c.you) }
        }
        if (!rule) Row(Modifier.fillMaxWidth().drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(horizontal = 8.dp)) {
            for (m in listOf("??", "?", "?!", "!?", "!", "!!")) Tool(m, Modifier.weight(1f), g.notes[desk.ply]?.mark == m, size = 20.0, weight = 800) { desk.setMark(m) }
        }
    }
}

/** One question, then the seal. The ribbon and the board above stay live, so you answer by sliding. */
@Composable
private fun SealSheet(desk: Desk) {
    val c = ink; val g = desk.g; val scope = rememberCoroutineScope(); val ring = remember { Animatable(0f) }; val feel = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(c.bg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Headline("Where did this game turn?", Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { T("Slide to the move. "); if (desk.ply > 0) T("You say ${g.label(desk.ply)}", weight = 700, color = c.you) }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(142.dp).scale(if (down) 0.96f else 1f).semantics { contentDescription = "Hold to seal your notes and open Stockfish"; onClick("Open Stockfish") { desk.open(); true } }.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume(); down = true
                    val job: Job = scope.launch { ring.animateTo(1f, tween(1000, easing = LinearEasing)); feel.performHapticFeedback(HapticFeedbackType.LongPress); desk.open() }
                    waitForUpOrCancellation(); down = false
                    if (ring.value < 1f) { job.cancel(); scope.launch { ring.animateTo(0f, tween(200)) } }
                }
            }, Alignment.Center,
        ) {
            Seal(118.dp)
            Canvas(Modifier.fillMaxSize()) { if (ring.value > 0f) drawArc(c.you, -90f, 360f * ring.value, false, Offset(2.5.dp.toPx(), 2.5.dp.toPx()), androidx.compose.ui.geometry.Size(size.width - 5.dp.toPx(), size.height - 5.dp.toPx()), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)) }
        }
        T("Hold to open Stockfish", Modifier.padding(top = 10.dp), weight = 700, align = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Box(Modifier.tap { desk.sheet = false }.padding(12.dp)) { T("Not yet", size = 15.0, weight = 600, color = c.mute) }
    }
}
