package com.celiumlabs.selfalyze.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.celiumlabs.selfalyze.R
import kotlin.math.cos
import kotlin.math.sin

/** Blue is always you. Red is always the engine. */
@Immutable
data class Ink(
    val bg: Color, val ink: Color, val mute: Color, val line: Color, val soft: Color, val you: Color, val eng: Color, val same: Color,
    val sqLight: Color, val sqDark: Color, val last: Color, val bar: Color, val night: Boolean,
)

val Day = Ink(
    bg = Color.White, ink = Color(0xFF14161C), mute = Color(0xFF626975), line = Color(0xFFDFE2EA), soft = Color(0xFFF3F5FB), you = Color(0xFF2340D6), eng = Color(0xFFD0341F), same = Color(0xFF14794A),
    sqLight = Color(0xFFE8ECF6), sqDark = Color(0xFFA9B5D6), last = Color(0x382340D6), bar = Color(0xFFC3C9D8), night = false,
)
val Night = Ink(
    bg = Color(0xFF101218), ink = Color(0xFFEFF0F3), mute = Color(0xFF9AA1B0), line = Color(0xFF2A2E3A), soft = Color(0xFF1A1D27), you = Color(0xFF97A8FF), eng = Color(0xFFFF7D6A), same = Color(0xFF5CCB93),
    sqLight = Color(0xFFAAB3CD), sqDark = Color(0xFF66719A), last = Color(0x705A74FF), bar = Color(0xFF3A4050), night = true,
)
val LocalInk = staticCompositionLocalOf { Day }
val ink: Ink @Composable get() = LocalInk.current

/** On the board, the pens keep their daylight colours, because the board is always light enough for them. */
val PenBlue = Color(0xFF2340D6)
val PenRed = Color(0xFFD0341F)
val Wax = Color(0xFFD63D2C)

val Schibsted = FontFamily(
    Font(R.font.schibsted_regular, FontWeight.Normal), Font(R.font.schibsted_medium, FontWeight.Medium), Font(R.font.schibsted_semibold, FontWeight.SemiBold),
    Font(R.font.schibsted_bold, FontWeight.Bold), Font(R.font.schibsted_extrabold, FontWeight.ExtraBold),
)

fun type(size: Double, weight: Int = 400, color: Color = Color.Unspecified, lh: Double = 1.42, track: Double = 0.0, align: TextAlign = TextAlign.Unspecified, deco: TextDecoration? = null) =
    TextStyle(fontFamily = Schibsted, fontSize = size.sp, fontWeight = FontWeight(weight), color = color, lineHeight = (size * lh).sp, letterSpacing = track.em, textAlign = align, textDecoration = deco)

@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: Double = 16.0, weight: Int = 400, color: Color = ink.ink, lh: Double = 1.42, track: Double = 0.0,
    align: TextAlign = TextAlign.Unspecified, deco: TextDecoration? = null, max: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, type(size, weight, color, lh, track, align, deco), overflow = TextOverflow.Ellipsis, maxLines = max)

@Composable
fun T(text: AnnotatedString, modifier: Modifier = Modifier, size: Double = 16.0, weight: Int = 400, color: Color = ink.ink, lh: Double = 1.42) =
    BasicText(text, modifier, type(size, weight, color, lh))

@Composable
fun Headline(text: String, modifier: Modifier = Modifier, size: Double = 23.0, color: Color = ink.ink) = T(text, modifier, size, 800, color, 1.14, -0.025)

/** A press that dims what's under the finger, with no ripple. */
@Composable
fun Modifier.tap(enabled: Boolean = true, label: String? = null, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val s = remember { MutableInteractionSource() }
    val down by s.collectIsPressedAsState()
    return this.clickable(s, null, enabled, label, role, onClick).alpha(if (!enabled) 0.3f else if (down) 0.55f else 1f)
}

// Drawings

object Icon {
    const val BACK = "M15 5l-7 7 7 7"
    const val NEXT = "M9 5l7 7-7 7"
    const val MIC = "M12 4a3 3 0 0 1 3 3v4a3 3 0 0 1-6 0V7a3 3 0 0 1 3-3zM6 11a6 6 0 0 0 12 0M12 17v3"
    const val CROSS = "M6 6l12 12M18 6L6 18"
}

@Composable
fun Glyph(d: String, size: Dp = 22.dp, color: Color = ink.ink, weight: Float = 1.9f) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(size)) { scale(this.size.width / 24f, Offset.Zero) { drawPath(path, color, style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
}

private fun waxPath(): Path {
    val pts = (0 until 22).map { i -> val a = i / 22.0 * 2 * Math.PI; val d = 46 + 3.4 * sin(i * 2.4) + 1.6 * cos(i * 5.0); Offset((50 + d * cos(a)).toFloat(), (50 + d * sin(a)).toFloat()) }
    fun mid(a: Offset, b: Offset) = (a + b) / 2f
    return Path().apply {
        mid(pts.last(), pts.first()).let { moveTo(it.x, it.y) }
        pts.forEachIndexed { i, p -> val m = mid(p, pts[(i + 1) % 22]); quadraticTo(p.x, p.y, m.x, m.y) }
        close()
    }
}
private val waxShape = waxPath()
private val horse = PathParser().parsePathString("M36 72h31c0-13-3-19-6-25-4-9-11-15-20-17l-1 6c-6 4-11 11-12 17l5 5c5-1 9-3 12-6 0 8-9 9-9 20z").toPath()

/** The wax seal that keeps Stockfish shut. The knight only shows when there's room for it. */
@Composable
fun Seal(size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    scale(this.size.width / 100f, Offset.Zero) {
        drawPath(waxShape, Wax)
        if (size > 40.dp) {
            drawCircle(Color(0xFFBF3022), 37f, Offset(50f, 50f)); drawCircle(Color(0xFFCD3828), 35f, Offset(50f, 50f))
            drawPath(horse, Color(0xEDFFFFFF)); drawCircle(Color(0xFFA92A1C), 1.9f, Offset(43f, 42f))
        }
    }
}
