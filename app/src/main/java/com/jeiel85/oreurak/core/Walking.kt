package com.jeiel85.oreurak.core

import kotlin.random.Random

/** A card taken from the table: from [spot], of [rank], put on the card [under]; the spots in [freed] lay under it alone and are open now. */
class Took(val spot: Int, val rank: Int, val under: Int, val freed: List<Int>)
/** A card turned from the pile: of [rank], put on the card [under]. Where [lapped] is true the pile had run out and was made anew from the cards put down. */
class Turned(val rank: Int, val under: Int, val lapped: Boolean)

/** One trail being walked: the cards taken and turned so far. [log] is an earlier [Walking.log]. */
class Walking(val trail: Trail, log: String = "") {
    private var cards = trail.cards
    private var first = trail.pile
    private val gone = BooleanArray(trail.spots.size)
    /** The pile still to be turned, the next card first, and the cards put down, the last on top. */
    private val pile = ArrayList<Int>()
    private val down = ArrayList<Int>()
    private val moves = ArrayList<String>()
    /** How often the pile ran out and was made anew. */
    var laps = 0; private set
    /** How many cards have been taken from the table since a card was last turned, and the most that ever were. */
    var streak = 0; private set
    var best = 0; private set

    /** For the tests alone: the trail's table with other [cards] on it and another [pile]. */
    internal constructor(trail: Trail, cards: IntArray, pile: IntArray) : this(trail) { this.cards = cards; first = pile; reset() }

    init {
        reset()
        // A log is used only when every move in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { move -> if (move == "d") turn() != null else move.toIntOrNull()?.let { take(it) } != null }) reset()
    }

    fun reset() { gone.fill(false); pile.clear(); pile += first.drop(1); down.clear(); down += first[0]; moves.clear(); laps = 0; streak = 0; best = 0 }

    /** The card on [spot], whether it is still there, and whether it lies open: nothing lies on it any more. */
    fun at(spot: Int) = cards[spot]
    fun there(spot: Int) = spot in gone.indices && !gone[spot]
    fun open(spot: Int) = there(spot) && trail.on[spot].all { gone[it] }
    /** The card last put down. */
    val top get() = down.last()
    /** How many cards are still on the table, and how many in the pile. */
    val left get() = gone.count { !it }
    val piled get() = pile.size
    val log get() = moves.joinToString(",")
    /** How many cards have been taken or turned. */
    val count get() = moves.size
    val done get() = gone.all { it }

    /** Whether the card on [spot] can be taken: it lies open, and is one more or one less than the card last put down. */
    fun can(spot: Int) = !done && open(spot) && Trail.fits(cards[spot], top)

    /** Takes the card on [spot] and puts it down. Null when it cannot be taken. */
    fun take(spot: Int): Took? {
        if (!can(spot)) return null
        val under = top
        gone[spot] = true; down += cards[spot]; streak++; if (streak > best) best = streak; moves += "$spot"
        return Took(spot, cards[spot], under, trail.spots.indices.filter { !gone[it] && spot in trail.on[it] && open(it) })
    }

    /** Turns the next card of the pile. A pile that has run out is first made anew from the cards put down, all but the top one. Null when the trail is walked. */
    fun turn(): Turned? {
        if (done) return null
        val under = top; val lapped = pile.isEmpty()
        if (lapped) {
            laps++
            pile += down.dropLast(1); down.subList(0, down.size - 1).clear()
            pile.shuffle(Random(trail.number * 7919L + 109 + laps))
            // When nothing in the new pile goes with an open card, a star card comes first: any card can be put on it, so there is always a way on.
            val open = trail.spots.indices.filter { open(it) }.map { cards[it] }
            if (pile.none { p -> p == Trail.STAR || open.any { Trail.fits(it, p) } }) pile.add(0, Trail.STAR)
        }
        val rank = pile.removeAt(0); down += rank; streak = 0; moves += "d"
        return Turned(rank, under, lapped)
    }

    /** Takes the last move back; false when there is none, or the trail is walked. */
    fun undo(): Boolean {
        if (moves.isEmpty() || done) return false
        val keep = moves.dropLast(1); reset()
        for (move in keep) if (move == "d") turn() else take(move.toInt())
        return true
    }

    /** The longest run of cards that can be taken one after another from here, looking no further than [far]. */
    private fun run(top: Int, far: Int): Int {
        if (far == 0) return 0
        var most = 0
        for (s in gone.indices) if (!gone[s] && trail.on[s].all { gone[it] } && Trail.fits(cards[s], top)) { gone[s] = true; val n = 1 + run(cards[s], far - 1); gone[s] = false; if (n > most) most = n }
        return most
    }

    /** A good move: the spot whose card begins the longest run, or -1 to turn the pile when no card can be taken; null when the trail is walked. */
    fun hint(): Int? {
        if (done) return null
        var best = -1; var most = 0
        for (s in gone.indices) if (can(s)) { gone[s] = true; val n = 1 + run(cards[s], 7); gone[s] = false; if (n > most) { most = n; best = s } }
        return best
    }
}
