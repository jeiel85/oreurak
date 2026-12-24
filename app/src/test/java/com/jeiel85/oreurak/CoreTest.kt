package com.jeiel85.oreurak

import com.jeiel85.oreurak.core.Trail
import com.jeiel85.oreurak.core.Walking
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CoreTest {
    private val trails = (1..40).map { Trail(it) }
    /** Whether a card of [rank] goes on [top], worked out here: one apart, nine beside one, anything on a star. */
    private fun goes(rank: Int, top: Int) = top == 0 || (rank - top + 9) % 9 == 1 || (top - rank + 9) % 9 == 1
    private fun Walking.table() = trail.spots.indices.map { if (there(it)) at(it) else -1 }

    @Test fun `every trail is a hill of cards with a pile, the same each time`() {
        for (trail in trails) {
            val n = trail.spots.size
            assertTrue("trail ${trail.number} has $n cards", n in 9..28); assertTrue(trail.cards.all { it in 1..9 }); assertTrue(trail.pile.size >= 4 && trail.pile.all { it in 1..9 })
            // A card lies on the two (at an edge, the one) of the row behind that it overlaps; the front row lies open, at least four cards of it.
            for ((s, spot) in trail.spots.withIndex()) {
                assertEquals(trail.spots.indices.filter { trail.spots[it].y == spot.y + 1 && abs(trail.spots[it].x - spot.x) == 1 }, trail.on[s])
                if (spot.y < trail.tall - 1) assertTrue("spot $s of trail ${trail.number} lies under nothing", trail.on[s].isNotEmpty()) else assertTrue(trail.on[s].isEmpty())
                assertTrue(spot.x in 0..trail.wide - 2 && spot.y in 0 until trail.tall)
            }
            assertEquals(n, trail.spots.map { it.x to it.y }.toSet().size); assertTrue(trail.wide <= 14 && trail.tall <= 7)
            val w = Walking(trail); assertTrue(trail.spots.indices.count { w.open(it) } >= 4)
            assertEquals(trail.pile[0], w.top); assertEquals(trail.pile.size - 1, w.piled); assertEquals(n, w.left); assertEquals(0, w.count); assertFalse(w.done)
            val again = Trail(trail.number); assertArrayEquals(trail.cards, again.cards); assertArrayEquals(trail.pile, again.pile); assertEquals(trail.name, again.name)
        }
        assertEquals(9, trails[0].spots.size); assertEquals(28, trails[9].spots.size); assertEquals(Trail.SHAPES.size, trails.map { it.shape }.toSet().size)
        assertTrue(trails.drop(10).all { it.spots.size >= 15 })
    }

    @Test fun `every trail can be walked before its pile has been turned once`() {
        for (trail in trails) {
            val w = Walking(trail)
            // The walk it was made by: each card in its turn, with the pile turned until the card goes on.
            for (spot in trail.made) {
                while (!w.can(spot)) { assertTrue("trail ${trail.number}: the pile ran out before spot $spot", w.piled > 0); w.turn() }
                assertNotNull(w.take(spot))
            }
            assertTrue(w.done); assertEquals(0, w.laps); assertTrue("trail ${trail.number} leaves ${w.piled} cards", w.piled >= 3)
        }
    }

    @Test fun `an open card one more or one less can be taken, and what lay under it alone is open then`() {
        var takes = 0; var refused = 0; var turns = 0; var around = 0
        for (trail in trails) {
            val w = Walking(trail); val random = Random(trail.number); val n = trail.spots.size
            repeat(400) {
                if (w.done) return@repeat
                val was = w.table(); val top = w.top; val count = w.count; val piled = w.piled; val streak = w.streak
                val open = (0 until n).filter { s -> was[s] >= 0 && trail.on[s].all { was[it] < 0 } }
                for (s in 0 until n) { assertEquals(s in open, w.open(s)); assertEquals(s in open && goes(was[s], top), w.can(s)) }
                val fitting = open.filter { goes(was[it], top) }
                val spot = when (random.nextInt(4)) { 0 -> -1; 1 -> if (fitting.isEmpty()) -1 else fitting[random.nextInt(fitting.size)]; else -> random.nextInt(n) }
                if (spot < 0) {
                    val turned = w.turn()!!; turns++
                    assertEquals(top, turned.under); assertEquals(turned.rank, w.top); assertEquals(was, w.table()); assertEquals(0, w.streak); assertEquals(count + 1, w.count)
                    if (piled > 0) { assertFalse(turned.lapped); assertEquals(piled - 1, w.piled) } else assertTrue(turned.lapped)
                } else if (spot in open && goes(was[spot], top)) {
                    val took = w.take(spot)!!; takes++
                    if (abs(was[spot] - top) == 8) around++
                    assertEquals(spot, took.spot); assertEquals(was[spot], took.rank); assertEquals(top, took.under); assertEquals(was[spot], w.top); assertEquals(piled, w.piled); assertEquals(streak + 1, w.streak)
                    assertEquals(was.mapIndexed { s, c -> if (s == spot) -1 else c }, w.table())
                    // Open now, and not before: the spots this card lay on whose other cover is gone too.
                    assertEquals((0 until n).filter { s -> s !in open && s != spot && was[s] >= 0 && trail.on[s].all { it == spot || was[it] < 0 } }, took.freed)
                    assertTrue(took.freed.all { spot in trail.on[it] })
                } else { refused++; assertNull(w.take(spot)); assertEquals(was, w.table()); assertEquals(top, w.top); assertEquals(count, w.count) }
                assertTrue(w.best >= w.streak)
            }
            assertNull(w.take(-1)); assertNull(w.take(n)); assertFalse(w.open(-1)); assertFalse(w.can(n))
        }
        assertTrue("$takes takes ($around from nine to one or back), $refused refused, $turns turns", takes > 600 && refused > 1000 && turns > 500 && around > 20)
    }

    @Test fun `a pile that has run out is made anew, and a star card comes when nothing in it goes with an open card`() {
        // Turning the whole pile and once more: all that lay under the top card is the pile again, in another order.
        val trail = trails[3]; val w = Walking(trail); val k = trail.pile.size - 1
        repeat(k) { assertFalse(w.turn()!!.lapped) }
        assertEquals(0, w.piled); assertEquals(0, w.laps); assertEquals(trail.pile.last(), w.top)
        val turned = w.turn()!!
        assertTrue(turned.lapped); assertEquals(1, w.laps); assertEquals(trail.pile.last(), turned.under)
        val rest = ArrayList<Int>(); rest += turned.rank; while (w.piled > 0) rest += w.turn()!!.rank
        // The new pile holds the cards turned before, all but the one left on top, and a star card only where none of them went with an open card.
        val open = trail.spots.indices.filter { w.open(it) }.map { w.at(it) }; val old = trail.pile.dropLast(1)
        val star = old.none { p -> open.any { goes(it, p) } }
        assertEquals((old + if (star) listOf(0) else emptyList()).sorted(), rest.sorted()); assertNotEquals(old, rest)
        // Fives on the table and nothing but ones and twos in the pile: no card goes on. After the pile has run out a star card comes first, and any card goes on it.
        val stuck = Walking(trail, IntArray(trail.spots.size) { 5 }, intArrayOf(1, 2, 1, 2))
        assertTrue(trail.spots.indices.none { stuck.can(it) })
        repeat(3) { stuck.turn(); assertTrue(trail.spots.indices.none { stuck.can(it) }) }
        val came = stuck.turn()!!
        assertTrue(came.lapped); assertEquals(Trail.STAR, came.rank); assertEquals(Trail.STAR, stuck.top); assertEquals(3, stuck.piled)
        val free = trail.spots.indices.filter { stuck.open(it) }; assertTrue(free.isNotEmpty() && free.all { stuck.can(it) })
        assertNotNull(stuck.take(free[0])); assertEquals(5, stuck.top); assertTrue(trail.spots.indices.none { stuck.can(it) })
        // And so on to the end: with help the table is bared, however many times the pile runs out.
        while (!stuck.done && stuck.count < 5000) { val move = stuck.hint()!!; if (move < 0) stuck.turn() else stuck.take(move) }
        assertTrue(stuck.done); assertTrue(stuck.laps >= trail.spots.size / 2)
    }

    @Test fun `help walks every trail`() {
        val told = StringBuilder(); var lapped = 0
        for (trail in trails) {
            val w = Walking(trail)
            while (!w.done && w.count < 600) { val move = w.hint()!!; if (move < 0) { assertTrue(trail.spots.indices.none { w.can(it) }); assertNotNull(w.turn()) } else { assertTrue(w.can(move)); assertNotNull(w.take(move)) } }
            told.append("${trail.number}:${trail.spots.size}c+${trail.pile.size} ${w.count}m ${w.laps}l ${w.best}b ${w.piled}p; ")
            assertTrue("trail ${trail.number}: ${w.left} cards left after ${w.count} moves", w.done); if (w.laps > 0) lapped++
            assertNull(w.hint()); assertNull(w.turn()); assertTrue(trail.spots.indices.none { w.can(it) })
        }
        println(told); assertTrue("help ran the pile out on $lapped of ${trails.size} trails", lapped <= trails.size / 4)
    }

    @Test fun `taking back returns the trail move by move`() {
        val trail = trails[6]; val w = Walking(trail); val seen = ArrayList<List<Any>>()
        assertFalse(w.undo())
        fun state() = listOf(w.table(), w.top, w.piled, w.log, w.streak, w.best, w.laps)
        repeat(trail.pile.size + 14) { seen += state(); val move = if (it % 3 == 2) -1 else w.hint()!!; if (move < 0) w.turn() else w.take(move) }
        assertTrue(w.laps >= 1)
        for (was in seen.reversed()) { assertTrue(w.undo()); assertEquals(was, state()) }
        assertFalse(w.undo()); assertEquals(0, w.count)
    }

    @Test fun `a trail comes back from its log, and a log that could not have been walked is not used`() {
        val trail = trails[5]; val w = Walking(trail)
        repeat(12) { val move = w.hint()!!; if (move < 0) w.turn() else w.take(move) }
        val back = Walking(trail, w.log)
        assertEquals(w.log, back.log); assertEquals(w.table(), back.table()); assertEquals(w.top, back.top); assertEquals(w.piled, back.piled); assertEquals(w.streak, back.streak); assertEquals(w.best, back.best)
        assertTrue(w.log.split(",").all { it == "d" || it.toInt() in trail.spots.indices })
        val fresh = Walking(trail); val shut = trail.spots.indices.first { !fresh.open(it) }; val wrong = trail.spots.indices.firstOrNull { fresh.open(it) && !fresh.can(it) }
        for (bad in listOfNotNull("x", "-1", "${trail.spots.size}", "D", "$shut", wrong?.toString(), "${w.log},q")) { val made = Walking(trail, bad); assertEquals("log $bad", "", made.log); assertEquals(fresh.table(), made.table()); assertEquals(fresh.top, made.top) }
        val whole = Walking(trail); while (!whole.done) { val move = whole.hint()!!; if (move < 0) whole.turn() else whole.take(move) }
        assertTrue(Walking(trail, whole.log).done); assertEquals("", Walking(trail, whole.log + ",d").log)
    }
}
