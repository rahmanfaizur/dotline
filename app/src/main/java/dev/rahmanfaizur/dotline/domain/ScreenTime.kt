package dev.rahmanfaizur.dotline.domain

/** One app coming to the front ([resumed]) or leaving it, at [timeMs]. */
data class AppEvent(val packageName: String, val resumed: Boolean, val timeMs: Long)

/** Time on screen today: the total and the apps that took most of it. */
data class ScreenTime(val totalMs: Long, val top: List<Pair<String, Long>>)

object ScreenTimeMath {
    /**
     * Adds up how long each app was in front between [startMs] and [nowMs] from its open/close events
     * (in time order). An app already open at [startMs] counts from then; one still open counts to now.
     * Apps in [skip] (Dotline itself) are left out.
     */
    fun of(events: List<AppEvent>, startMs: Long, nowMs: Long, skip: Set<String> = emptySet(), topN: Int = 3): ScreenTime {
        val total = HashMap<String, Long>()
        var current: String? = null
        var since = startMs
        fun add(pkg: String, until: Long) {
            if (pkg !in skip) total[pkg] = (total[pkg] ?: 0L) + (until - since).coerceAtLeast(0)
        }
        for (e in events) {
            if (e.timeMs < startMs || e.timeMs > nowMs) continue
            if (e.resumed) {
                current?.let { add(it, e.timeMs) }
                current = e.packageName
                since = e.timeMs
            } else if (e.packageName == current || (current == null && since == startMs && total.isEmpty())) {
                // Leaving the app in front; or the first thing we see is an app that was open before the day began.
                add(e.packageName, e.timeMs)
                current = null
                since = e.timeMs
            }
        }
        current?.let { add(it, nowMs) }
        val sorted = total.entries.filter { it.value > 0 }.sortedByDescending { it.value }
        return ScreenTime(sorted.sumOf { it.value }, sorted.take(topN).map { it.key to it.value })
    }

    /** "2:14" for 2 h 14 min, or "45m" under an hour. */
    fun short(ms: Long): String {
        val m = ms / 60_000
        return when {
            m >= 60 -> "%d:%02d".format(m / 60, m % 60)
            m == 0L && ms > 0 -> "<1m"
            else -> "${m}m"
        }
    }
}
