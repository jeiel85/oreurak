package com.jeiel85.oreurak.core

import kotlin.math.abs
import kotlin.random.Random

/** A place on the table: [x] in half cards from the left, [y] in rows from the back. */
class Spot(val x: Int, val y: Int)

/**
 * Trail [number]: cards laid out as hills, and a pile to turn. A card that lies open can be taken when it is one more or one less than the card last put down
 * (nine and one are neighbours too); the trail is walked when the table is bare.
 * The number seeds everything, so a trail is the same for everyone. Every trail is made by walking it: the cards get their numbers along a walk that takes them all
 * before the pile has been turned once.
 */
class Trail(val number: Int) {
    val shape = if (number <= FIRST.size) FIRST[number - 1] else LATER[(number - FIRST.size - 1) % LATER.size]
    val spots: List<Spot> = SHAPES[shape].flatMapIndexed { y, xs -> xs.map { Spot(it, y) } }
    /** For every spot, the spots that lie on it: its card is face down, and cannot be taken, until those are gone. */
    val on: List<List<Int>> = spots.map { s -> spots.indices.filter { spots[it].y == s.y + 1 && abs(spots[it].x - s.x) == 1 } }
    /** The card on every spot, 1 to [RANKS]. */
    val cards = IntArray(spots.size)
    /** The pile in the order it is turned; its first card lies open at the start. */
    val pile: IntArray
    /** The walk the trail was made by: the spots in the order they were taken. */
    internal val made: IntArray
    /** How wide the table is, in half cards, and how many rows deep. */
    val wide = spots.maxOf { it.x } + 2
    val tall = SHAPES[shape].size
    val name get() = NAMES[shape]

    init {
        val random = Random(number * 7919L + 107)
        // The walk: each time any spot whose covers are all taken already.
        val order = ArrayList<Int>(); val taken = BooleanArray(spots.size)
        while (order.size < spots.size) { val free = spots.indices.filter { !taken[it] && on[it].all { c -> taken[c] } }; val s = free[random.nextInt(free.size)]; taken[s] = true; order += s }
        // Later trails are walked in shorter runs, with more cards turned between them, and have fewer cards to spare.
        val keep = (.84f - number * .012f).coerceAtLeast(.6f); val idle = (.05f + number * .012f).coerceAtMost(.3f); val spare = (7 - number / 5).coerceAtLeast(3)
        val turned = ArrayList<Int>(); var rank = 1 + random.nextInt(RANKS); turned += rank
        var i = 0; var up = random.nextBoolean()
        while (i < order.size) {
            var run = 1; while (random.nextFloat() < keep && run < 8) run++
            repeat(run) { if (i < order.size) { if (random.nextFloat() < .35f) up = !up; rank = beside(rank, up); cards[order[i++]] = rank } }
            if (i < order.size) {
                // Now and then a card is turned that goes with nothing.
                if (random.nextFloat() < idle) turned += 1 + random.nextInt(RANKS)
                rank = 1 + random.nextInt(RANKS); turned += rank
            }
        }
        repeat(spare) { turned += 1 + random.nextInt(RANKS) }
        pile = turned.toIntArray(); made = order.toIntArray()
    }

    companion object {
        const val RANKS = 9
        /** The star card: any card can be put on it. It comes only when the pile holds nothing that goes with an open card. */
        const val STAR = 0
        /** The card one more ([up]) or one less than [rank], around from nine to one. */
        fun beside(rank: Int, up: Boolean) = if (up) rank % RANKS + 1 else (rank + RANKS - 2) % RANKS + 1
        /** Whether [rank] can be put on [top]. */
        fun fits(rank: Int, top: Int) = top == STAR || rank == STAR || abs(rank - top) == 1 || abs(rank - top) == RANKS - 1
        val NAMES = listOf("작은 언덕", "나란한 능선", "두 언덕", "뾰족한 봉우리", "세 봉우리", "골짜기 낀 두 봉우리", "긴 산맥", "큰 산", "높은 두 봉우리", "가장 높은 산")
        /** The hills, each as its rows from the back, a row as the places of its cards in half cards from the left. A card lies on the two of the row behind that it overlaps. */
        val SHAPES = listOf(
            listOf(listOf(2, 4), listOf(1, 3, 5), listOf(0, 2, 4, 6)),
            listOf(listOf(1, 3, 5, 7), listOf(0, 2, 4, 6, 8)),
            listOf(listOf(2, 8), listOf(1, 3, 7, 9), listOf(0, 2, 4, 6, 8, 10)),
            listOf(listOf(4), listOf(3, 5), listOf(2, 4, 6), listOf(1, 3, 5, 7), listOf(0, 2, 4, 6, 8)),
            listOf(listOf(2, 6, 10), listOf(1, 3, 5, 7, 9, 11), listOf(0, 2, 4, 6, 8, 10, 12)),
            listOf(listOf(2, 8), listOf(1, 3, 7, 9), listOf(0, 2, 4, 6, 8, 10), listOf(1, 3, 5, 7, 9)),
            listOf(listOf(2, 4, 6, 8, 10), listOf(1, 3, 5, 7, 9, 11), listOf(0, 2, 4, 6, 8, 10, 12)),
            listOf(listOf(5), listOf(4, 6), listOf(3, 5, 7), listOf(2, 4, 6, 8), listOf(1, 3, 5, 7, 9), listOf(0, 2, 4, 6, 8, 10)),
            listOf(listOf(3, 9), listOf(2, 4, 8, 10), listOf(1, 3, 5, 7, 9, 11), listOf(0, 2, 4, 6, 8, 10, 12)),
            listOf(listOf(6), listOf(5, 7), listOf(4, 6, 8), listOf(3, 5, 7, 9), listOf(2, 4, 6, 8, 10), listOf(1, 3, 5, 7, 9, 11), listOf(0, 2, 4, 6, 8, 10, 12)))
        /** The first trails go through the hills from small to large; after them the larger ones come round again. */
        private val FIRST = listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        private val LATER = listOf(4, 3, 6, 5, 8, 7, 9)
    }
}
