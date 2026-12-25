package com.feidbo.marathon.core

/** One set of one exercise in a strength session. */
data class SetRef(val exerciseId: String, val set: Int)

/**
 * Which set comes next while logging. The routine is a circuit (one set of each exercise, then round again), but
 * finishing all sets of one exercise first is fine too: ticking a second set in a row of the same exercise, when the
 * circuit had pointed somewhere else, switches to staying on that exercise. Moving on early switches back.
 */
object SetFlow {
    /** Whether you're doing one exercise at a time, after ticking a set of [ticked]. [suggested] is what was shown as next. */
    fun oneAtATime(was: Boolean, last: String?, ticked: String, suggested: String?, lastHasSetsLeft: Boolean): Boolean = when {
        last == ticked && suggested != null && suggested != ticked -> true
        last != null && last != ticked && lastHasSetsLeft -> false
        else -> was
    }

    /** The next set in [left] (the sets still to do, in circuit order). */
    fun next(left: List<SetRef>, ticked: String?, oneAtATime: Boolean): SetRef? =
        left.firstOrNull { oneAtATime && it.exerciseId == ticked } ?: left.firstOrNull()
}
