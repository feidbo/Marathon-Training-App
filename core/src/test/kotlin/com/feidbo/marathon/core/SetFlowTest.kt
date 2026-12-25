package com.feidbo.marathon.core

import org.junit.Test
import org.junit.Assert.assertEquals

class SetFlowTest {
    private val circuit = (0 until 3).flatMap { r -> listOf("a", "b", "c").map { SetRef(it, r) } }

    /** Ticks sets the way [pick] chooses them and returns what the app pointed to after each tick. */
    private fun run(ticks: List<SetRef>): List<SetRef?> {
        val done = mutableSetOf<SetRef>()
        var last: String? = null
        var suggested: SetRef? = circuit.first()
        var one = false
        return ticks.map { t ->
            done += t
            one = SetFlow.oneAtATime(one, last, t.exerciseId, suggested?.exerciseId, circuit.any { it.exerciseId == last && it !in done })
            last = t.exerciseId
            SetFlow.next(circuit.filter { it !in done }, last, one).also { suggested = it }
        }
    }

    @Test fun circuitPointsToTheNextExerciseThenTheNextRound() {
        assertEquals(circuit.drop(1) + null, run(circuit))
    }

    @Test fun allSetsOfOneExerciseFirstIsFollowedAfterTheSecondSet() {
        val straight = listOf("a", "b", "c").flatMap { e -> (0 until 3).map { SetRef(e, it) } }
        // The first tick still guesses the circuit; from the second on it follows you.
        assertEquals(listOf(SetRef("b", 0)) + straight.drop(2) + null, run(straight))
    }

    @Test fun movingOnEarlyGoesBackToTheCircuit() {
        val t = listOf(SetRef("a", 0), SetRef("a", 1), SetRef("b", 0))
        assertEquals(SetRef("c", 0), run(t).last())
    }
}
