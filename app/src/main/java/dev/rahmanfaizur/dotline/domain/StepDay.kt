package dev.rahmanfaizur.dotline.domain

/**
 * The step sensor counts from the last restart, so "today" needs a starting point. Dotline keeps
 * one small note: the day, the count where today began ([base]) and the last count seen.
 */
data class StepNote(val day: Long, val base: Long, val last: Long)

object StepDay {
    /** Steps today for a sensor [counter] read on [day] (epoch day), and the note to keep. */
    fun update(day: Long, counter: Long, note: StepNote?): Pair<Int, StepNote> {
        val base = when {
            note == null -> counter
            note.day == day && counter >= note.last -> note.base
            // Restarted today: the counter began again at 0, so carry on from today's steps so far.
            note.day == day -> -(note.last - note.base)
            // A new day: steps since the last reading count towards today (or from 0 after a restart).
            counter >= note.last -> note.last
            else -> 0L
        }
        val steps = (counter - base).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        return steps to StepNote(day, base, counter)
    }
}
