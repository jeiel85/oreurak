package com.jeiel85.oreurak.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.oreurak.core.Trail
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The light a trail lies in. */
class Sky(val name: String, ground: Long, hill: Long, ink: Long, back: Long) { val ground = Color(ground); val hill = Color(hill); val ink = Color(ink); val back = Color(back) }
val SKIES = listOf(Sky("새벽", 0xFFEFF4FA, 0xFFDCE7F3, 0xFF2D4059, 0xFF7C9CC4), Sky("한낮", 0xFFF0F6EA, 0xFFDDEBD2, 0xFF2F4A2C, 0xFF7FB069), Sky("노을", 0xFFFCEFE3, 0xFFF6DCC6, 0xFF5B3520, 0xFFE28F5C), Sky("별밤", 0xFF171F33, 0xFF24304D, 0xFFE8EEFA, 0xFF5E6FA8))
val Trail.sky get() = SKIES[(number - 1) % SKIES.size]
/** A card is this much taller than wide. */
const val RATIO = 1.34f
/** The colour of every number, around the colour wheel, so that neighbours in number are neighbours in colour. */
private val TINT = listOf(0xFFE7B94C, 0xFFF28B82, 0xFFF6A960, 0xFFEFC94C, 0xFFA8D05F, 0xFF63C48B, 0xFF4FC3C7, 0xFF6FA8F0, 0xFF9A8CEB, 0xFFE58BD2).map { Color(it) }
private val PAPER = Color(0xFFFFFDF7)
private fun numerals() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
/** The paint the screen writes numbers with; a picture made off the screen brings its own. */
private val PAINT = numerals()

/** Where the cards of a trail lie in [area]: the hills, and under them the pile with the card last put down beside it. The same for the screen and the touches. */
class Table(val trail: Trail, area: Rect, most: Float) {
    /** In card heights: the hills, a gap, the row of the pile, and under it the count of the pile. A split screen can leave no room at all; the cards are then small, never of no size. */
    private val rows = (trail.tall - 1) * STEP + 2.7f
    val cw = minOf(area.width / (trail.wide / 2f + .25f), area.height / (rows * RATIO), most).coerceAtLeast(6f)
    val ch = cw * RATIO
    private val left = area.center.x - trail.wide * cw / 4
    private val top = area.center.y - rows * ch / 2
    /** The top left corner of the card on [spot], of the pile, and of the card last put down. */
    fun spot(spot: Int) = Offset(left + trail.spots[spot].x * cw / 2, top + trail.spots[spot].y * ch * STEP)
    val pile = Offset(area.center.x - cw * 1.15f, top + (rows - 1.3f) * ch)
    val down = Offset(area.center.x + cw * .15f, top + (rows - 1.3f) * ch)
    /** The spot under [p] whose card is in front, among those that [there] says still hold one. */
    fun spotAt(p: Offset, there: (Int) -> Boolean) = trail.spots.indices.lastOrNull { there(it) && Rect(spot(it), Size(cw, ch)).contains(p) }
    fun onPile(p: Offset) = Rect(pile, Size(cw, ch)).inflate(cw * .18f).contains(p)
    companion object { /** How far a row lies below the row behind it, in card heights. */ const val STEP = .5f }
}

/** A number, or any short word, with its middle at [at]. */
fun DrawScope.word(text: String, at: Offset, size: Float, colour: Color, paint: Paint = PAINT) {
    paint.textSize = size; paint.color = colour.toArgb()
    drawContext.canvas.nativeCanvas.drawText(text, at.x, at.y - (paint.ascent() + paint.descent()) / 2, paint)
}

private fun DrawScope.paper(at: Offset, cw: Float, fill: Color, edge: Color, alpha: Float) {
    val size = Size(cw, cw * RATIO); val round = CornerRadius(cw * .14f)
    drawRoundRect(Color.Black.copy(alpha = .16f * alpha), at + Offset(0f, cw * .035f), size, round)
    drawRoundRect(fill.copy(alpha = alpha), at, size, round); drawRoundRect(edge.copy(alpha = alpha), at, size, round, style = Stroke(cw * .035f))
}

/** A card lying open, its top left corner at [at]: its number in its colour, or a star. */
fun DrawScope.face(rank: Int, at: Offset, cw: Float, alpha: Float = 1f, paint: Paint = PAINT) {
    if (cw <= 0f || alpha <= 0f) return
    val tint = TINT[rank.mod(TINT.size)]; val ch = cw * RATIO; val mid = at + Offset(cw / 2, ch / 2); val dark = lerp(tint, Color.Black, .5f)
    paper(at, cw, lerp(tint, PAPER, if (rank == Trail.STAR) .45f else .7f), lerp(tint, Color.Black, .12f), alpha)
    if (rank == Trail.STAR) {
        drawPath(Path().apply { for (k in 0 until 10) { val a = k * PI.toFloat() / 5 - PI.toFloat() / 2; val r = cw * if (k % 2 == 0) .3f else .13f; val p = mid + Offset(cos(a) * r, sin(a) * r); if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }, dark.copy(alpha = alpha))
        return
    }
    word("$rank", mid - Offset(0f, ch * .04f), cw * .62f, dark.copy(alpha = alpha), paint)
    // A small hill under the number, as high as the number is.
    val base = at.y + ch * .9f; val peak = base - ch * (.05f + .012f * rank)
    drawPath(Path().apply { moveTo(at.x + cw * .3f, base); lineTo(at.x + cw * .5f, peak); lineTo(at.x + cw * .7f, base); close() }, tint.copy(alpha = alpha))
}

/** A card lying face down. */
fun DrawScope.back(sky: Sky, at: Offset, cw: Float, alpha: Float = 1f) {
    if (cw <= 0f || alpha <= 0f) return
    val ch = cw * RATIO
    paper(at, cw, sky.back, lerp(sky.back, Color.Black, .18f), alpha)
    drawRoundRect(Color.White.copy(alpha = .3f * alpha), at + Offset(cw * .1f, cw * .1f), Size(cw * .8f, ch - cw * .2f), CornerRadius(cw * .08f), style = Stroke(cw * .025f))
    drawPath(Path().apply { moveTo(at.x + cw * .22f, at.y + ch * .64f); lineTo(at.x + cw * .42f, at.y + ch * .4f); lineTo(at.x + cw * .54f, at.y + ch * .54f); lineTo(at.x + cw * .64f, at.y + ch * .44f); lineTo(at.x + cw * .8f, at.y + ch * .64f); close() }, Color.White.copy(alpha = .42f * alpha))
}

/** A card turning over where it lies: face down until [t] is half, open after. */
fun DrawScope.turning(rank: Int, sky: Sky, at: Offset, cw: Float, t: Float, paint: Paint = PAINT) {
    val wide = if (t < .5f) 1f - 2f * t else 2f * t - 1f
    withTransform({ scale(wide.coerceAtLeast(.02f), 1f, at + Offset(cw / 2, cw * RATIO / 2)) }) { if (t < .5f) back(sky, at, cw) else face(rank, at, cw, paint = paint) }
}

/** The place of the pile when it has run out: an empty frame with an arrow going round. */
fun DrawScope.empty(sky: Sky, at: Offset, cw: Float) {
    val ch = cw * RATIO; val mid = at + Offset(cw / 2, ch / 2); val r = cw * .22f; val ink = sky.ink.copy(alpha = .5f)
    drawRoundRect(sky.ink.copy(alpha = .3f), at, Size(cw, ch), CornerRadius(cw * .14f), style = Stroke(cw * .035f))
    drawArc(ink, -60f, 290f, false, mid - Offset(r, r), Size(r * 2, r * 2), style = Stroke(cw * .06f, cap = StrokeCap.Round))
    val tip = mid + Offset(cos(-PI.toFloat() / 3) * r, sin(-PI.toFloat() / 3) * r)
    drawPath(Path().apply { moveTo(tip.x + cw * .1f, tip.y - cw * .02f); lineTo(tip.x - cw * .06f, tip.y - cw * .1f); lineTo(tip.x - cw * .02f, tip.y + cw * .09f); close() }, ink)
}

/** Far hills along the bottom of the screen. */
fun DrawScope.hills(sky: Sky) {
    val w = size.width; val h = size.height
    drawPath(Path().apply { moveTo(0f, h); lineTo(0f, h * .86f); quadraticTo(w * .2f, h * .74f, w * .42f, h * .86f); quadraticTo(w * .66f, h * .97f, w * .82f, h * .82f); quadraticTo(w * .92f, h * .76f, w, h * .84f); lineTo(w, h); close() }, sky.hill.copy(alpha = .7f))
    drawPath(Path().apply { moveTo(0f, h); lineTo(0f, h * .93f); quadraticTo(w * .3f, h * .86f, w * .56f, h * .94f); quadraticTo(w * .8f, h, w, h * .9f); lineTo(w, h); close() }, sky.hill)
}

/** A trail as it lay at the start, all its cards open, as a picture for the album. */
fun portrait(trail: Trail, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val table = Table(trail, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .05f), side.toFloat()); val paint = numerals()
        hills(trail.sky)
        for (s in trail.spots.indices) face(trail.cards[s], table.spot(s), table.cw, paint = paint)
        back(trail.sky, table.pile, table.cw); face(trail.pile[0], table.down, table.cw, paint = paint)
    }
}
