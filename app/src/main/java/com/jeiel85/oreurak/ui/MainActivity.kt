package com.jeiel85.oreurak.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.oreurak.core.Walking
import com.jeiel85.oreurak.core.Trail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("trail", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val walking = remember(number) { Walking(Trail(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) SKIES[0] else walking.trail.sky
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (walking.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(walking, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("trail", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("오르막 다음엔 내리막이 와요.", "한 걸음 차이면 충분해요.", "막히면 더미가 다음 길을 내줘요.", "별 패는 어디로든 이어져요.", "천천히 걸어도 끝에 닿아요.")

/** A card on its way to the place of the card last put down: from the table, or turned from the pile ([turned]), over the card [under]. */
private class Fly(val rank: Int, val from: Offset, val under: Int, val turned: Boolean) { var t = 0f }
private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(walking: Walking, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val trail = walking.trail; val sky = trail.sky
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(walking.done) }
    // What is drawn runs a little behind what has happened: cards still in the air, cards still turning over (below 0 they wait for the card above to leave).
    val flies = remember { ArrayList<Fly>() }
    val flips = remember { HashMap<Int, Float>() }
    val motes = remember { ArrayList<Mote>() }
    // The card that last would not go (it shakes its head), and what the game has to say about the pile.
    var refused by remember { mutableIntStateOf(-1) }
    var nudge by remember { mutableFloatStateOf(1f) }
    var telling by remember { mutableStateOf("") }
    var told by remember { mutableIntStateOf(0) }
    LaunchedEffect(told) { if (told > 0) { delay(4500); telling = "" } }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the board only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 12 * px
        // On a screen wider than tall the table takes the whole height and the bars stand in the column beside it.
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, bar + 8 * px, w - gap, h - bar - 8 * px)
        val table = remember(w, h) { Table(trail, area, 76 * px) }
        val cw = table.cw; val ch = table.ch

        /** Takes the card on [spot], or has it shake its head when it does not go. */
        fun take(spot: Int): Boolean {
            val took = walking.take(spot)
            version++
            if (took == null) { refused = spot; nudge = 0f; sound.tok(.1f); return false }
            flies += Fly(took.rank, table.spot(spot), took.under, false)
            for (s in took.freed) flips[s] = -.6f
            sound.place(walking.streak - 1); if (walking.streak >= 5) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            save(walking.log)
            return true
        }
        /** Turns the next card of the pile. */
        fun turn() {
            val turned = walking.turn() ?: return
            version++
            flies += Fly(turned.rank, table.pile, turned.under, true)
            if (turned.lapped) { telling = if (turned.rank == Trail.STAR) "더미를 다시 섞었어요. 별 패에는 아무 패나 놓을 수 있어요" else "더미가 다 되어 다시 섞었어요"; told++ }
            sound.tok(.16f); save(walking.log)
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                val busy = flies.isNotEmpty() || flips.isNotEmpty()
                // The table is drawn anew only while something on it moves.
                if (busy || finished || motes.isNotEmpty() || nudge < 1f) time += dt
                flies.removeAll { f -> f.t += dt / .2f; f.t >= 1f }
                for (spot in flips.keys.toList()) { val v = flips.getValue(spot) + dt / .24f; if (v >= 1f) flips.remove(spot) else flips[spot] = v }
                if (nudge < 1f) nudge = (nudge + dt / .32f).coerceAtMost(1f)
                if (!finished && walking.done && flies.isEmpty()) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 26 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, h * (.1f + Random.nextFloat() * .7f)), Offset((Random.nextFloat() - .5f) * 24 * px, -(10 + Random.nextFloat() * 22) * px), 1f, (1.8f + Random.nextFloat() * 2.2f) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = if (version >= 0 && finished) "${trail.number}번째 산길을 다 걸었어요" else "${trail.number}번째 산길, ${trail.name}, 패 ${walking.left}장 남음"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished) return@awaitEachGesture
                down.consume(); var far = false; var taken = false; var up = down.position
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is taken for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    if ((change.position - down.position).getDistance() > maxOf(cw * .5f, viewConfiguration.touchSlop)) far = true
                    up = change.position; change.consume()
                    if (!change.pressed) break
                }
                if (far || taken) return@awaitEachGesture
                // A tap on the pile turns a card; a tap on a card of the table takes it when it lies open.
                if (table.onPile(up)) turn() else table.spotAt(up) { walking.there(it) }?.let { spot -> if (walking.open(spot)) take(spot) else { refused = spot; nudge = 0f; version++; sound.tok(.08f) } }
            }
        }) {
            time; version
            hills(sky)
            for (spot in trail.spots.indices) {
                if (!walking.there(spot)) continue
                var at = table.spot(spot); val flip = flips[spot]
                if (nudge < 1f && spot == refused) at += Offset(sin(nudge * 18.85f) * cw * .06f * (1f - nudge), 0f)
                if (flip != null) turning(walking.at(spot), sky, at, cw, flip.coerceAtLeast(0f)) else if (walking.open(spot)) face(walking.at(spot), at, cw) else back(sky, at, cw)
            }
            // The pile, a little stack while it holds cards, with how many it holds under it.
            val piled = walking.piled
            if (piled == 0) empty(sky, table.pile, cw) else for (k in minOf(2, piled - 1) downTo 0) back(sky, table.pile - Offset(k * cw * .035f, k * cw * .035f), cw)
            word(if (piled == 0) "다시 섞기" else "${piled}장", table.pile + Offset(cw / 2, ch + cw * .26f), cw * .24f, sky.ink)
            // The card last put down is the one under the first card still in the air.
            face(flies.firstOrNull()?.under ?: walking.top, table.down, cw)
            for (f in flies) {
                val ease = f.t * f.t * (3 - 2 * f.t); val at = f.from + (table.down - f.from) * ease
                if (f.turned) turning(f.rank, sky, at, cw, f.t) else face(f.rank, at, cw)
            }
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(Color.White.copy(alpha = .85f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.3f + f.beat) * 6 * px, 0f)) }
        }
        // The table as a screen reader meets it: every card by its row from the back and its place in the row, the pile, and the card last put down.
        if (version >= 0 && !finished) {
            for (spot in trail.spots.indices) {
                if (!walking.there(spot)) continue
                val place = "${trail.spots[spot].y + 1}줄 ${trail.spots.take(spot).count { it.y == trail.spots[spot].y } + 1}번째"; val open = walking.open(spot)
                val words = if (open) "$place 패 ${walking.at(spot)}" else "$place 덮인 패"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(table.spot(spot).x.roundToInt(), table.spot(spot).y.roundToInt()) }.size((cw / px).dp, (ch * (if (open) 1f else Table.STEP) / px).dp).semantics {
                    contentDescription = words
                    if (open) onClick("걷기") { take(spot); true }
                })
            }
            val pile = if (walking.piled == 0) "빈 더미, 누르면 다시 섞어요" else "더미 ${walking.piled}장"
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(table.pile.x.roundToInt(), table.pile.y.roundToInt()) }.size((cw / px).dp, (ch / px).dp).semantics { contentDescription = pile; onClick("한 장 넘기기") { turn(); true } })
            val top = "놓인 패 " + if (walking.top == Trail.STAR) "별" else "${walking.top}"
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(table.down.x.roundToInt(), table.down.y.roundToInt()) }.size((cw / px).dp, (ch / px).dp).semantics { contentDescription = top })
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${trail.number}번째 산길", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = sky.ink, maxLines = 1, softWrap = false)
                Text(if (version >= 0) "${walking.left}장 남음 · ${sky.name} ${trail.name}" else "", color = sky.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", sky.ink, setSound)
            Tool(Icons.Outlined.GridView, "걸은 산길 보기", sky.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val streak = if (version >= 0) walking.streak else 0
            Text(if (telling.isNotEmpty()) telling else if (streak >= 3) "${streak}장째 이어 걷는 중" else if (trail.number == 1) "놓인 패와 하나 차이 나는 패를 눌러 걷어요. 9와 1도 이웃이에요" else if (trail.number == 2) "걷을 패가 없으면 더미를 눌러 한 장 넘겨요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = sky.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", sky.ink) { if (walking.undo()) { flies.clear(); flips.clear(); telling = ""; version++; save(walking.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "하나 걸어 주기", sky.ink) { walking.hint()?.let { if (it < 0) turn() else take(it) } }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide && h / px >= 360) 60.dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).background(sky.ground.copy(alpha = .9f)).padding(24.dp)) {
                Text("${trail.spots.size}장을 모두\n걷었어요", color = sky.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text((if (walking.laps == 0) "더미를 ${walking.piled}장 남겼어요. " else "더미를 ${walking.laps}번 다시 섞었지만 괜찮아요. ") + "가장 길게 ${walking.best}장을 이어 걸었어요. " + WORDS[trail.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = sky.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(sky.ink, sky.ground)) { Text("다음 산길로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Sky, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 걸은 산길이\n없어요" else "다 걸은 산길\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Trail, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Trail(i).let { it to portrait(it) } } }
            val light = card?.first?.sky ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 산길" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Sky) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
