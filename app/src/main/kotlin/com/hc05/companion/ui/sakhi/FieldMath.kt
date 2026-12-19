package com.hc05.companion.ui.sakhi

/** Exact sums that need no AI, kept free of Android so they can be unit tested. */

private const val DAY_MILLIS = 86_400_000L

/** A pregnancy lasts 280 days counted from the first day of the last period (Naegele's rule). */
private const val PREGNANCY_DAYS = 280

/** The four check-up windows, in weeks, as written in the app's draft ANC-01.1 summary. */
val ANC_VISIT_WINDOWS: List<IntRange> = listOf(0..12, 14..26, 28..34, 36..40)

data class PregnancyDates(
    val weeks: Int,
    val days: Int,
    val dueDateMillis: Long,
    /** The window she is in, or the next one; null once all four have passed. */
    val checkUp: IntRange?,
    val checkUpIsNow: Boolean
)

/** Null when the date is in the future or too long ago to be a current pregnancy. */
fun pregnancyFromLastPeriod(lastPeriodMillis: Long, todayMillis: Long): PregnancyDates? {
    val elapsed = Math.floorDiv(todayMillis, DAY_MILLIS) - Math.floorDiv(lastPeriodMillis, DAY_MILLIS)
    if (elapsed < 0 || elapsed > 300) return null
    val weeks = (elapsed / 7).toInt()
    val window = ANC_VISIT_WINDOWS.firstOrNull { weeks <= it.last }
    return PregnancyDates(
        weeks = weeks,
        days = (elapsed % 7).toInt(),
        dueDateMillis = lastPeriodMillis + PREGNANCY_DAYS * DAY_MILLIS,
        checkUp = window,
        checkUpIsNow = window != null && weeks >= window.first
    )
}

/**
 * The sentence handed to the safety engine for a BP reading, or null when the numbers cannot be a
 * reading. The engine, not this screen, decides whether it is a danger sign.
 */
fun bloodPressureFacts(upper: Int, lower: Int, pregnant: Boolean): String? {
    if (upper !in 60..300 || lower !in 30..200 || upper <= lower) return null
    return (if (pregnant) "pregnant " else "") + "BP $upper/$lower"
}

/** Sakhi brings a missed case back after 2 days, then once more after 7. */
data class Review(val stage: Int, val dueAtMillis: Long)

object PracticeSchedule {

    fun afterAnswer(previous: Review?, correct: Boolean, nowMillis: Long): Review? = when {
        !correct -> Review(stage = 1, dueAtMillis = nowMillis + 2 * DAY_MILLIS)
        previous == null -> null
        // Right again, but before it was due: the plan does not change.
        nowMillis < previous.dueAtMillis -> previous
        previous.stage == 1 -> Review(stage = 2, dueAtMillis = nowMillis + 7 * DAY_MILLIS)
        else -> null
    }

    /** A case that is due comes first; otherwise the cases are taken in order. */
    fun nextCase(current: Int, count: Int, reviews: Map<Int, Review>, nowMillis: Long): Int =
        reviews.entries
            .filter { (case, review) -> case != current && case < count && review.dueAtMillis <= nowMillis }
            .minByOrNull { it.value.dueAtMillis }
            ?.key
            ?: ((current + 1) % count)

    fun encode(reviews: Map<Int, Review>): String =
        reviews.entries.joinToString(";") { "${it.key}:${it.value.stage}:${it.value.dueAtMillis}" }

    fun decode(text: String): Map<Int, Review> = text.split(';').mapNotNull { entry ->
        val parts = entry.split(':')
        val case = parts.getOrNull(0)?.toIntOrNull()
        val stage = parts.getOrNull(1)?.toIntOrNull()
        val due = parts.getOrNull(2)?.toLongOrNull()
        if (case == null || stage == null || due == null) null else case to Review(stage, due)
    }.toMap()
}
