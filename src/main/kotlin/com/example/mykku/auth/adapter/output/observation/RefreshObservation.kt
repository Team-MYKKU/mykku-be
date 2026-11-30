package com.example.mykku.auth.adapter.output.observation

import java.time.Duration

data class RefreshObservation(
    val tracked: Boolean,
    val ambiguous: Boolean,
    val family: String,
    val startedAt: Long?,
    val currentRefresh: String?,
    val loggedOutAt: Long?,
    val changedAt: Long?,
    val change: String?,
    val changedFamily: String?,
    val records: Long,
    val rotatedAt: Long?
) {

    fun rotatedAway(presentedHash: String): Boolean =
        tracked && currentRefresh != null && currentRefresh != presentedHash

    fun refreshedAfterLogout(): Boolean = loggedOutAt != null

    fun startedBeforeOtherCredentialChange(): Boolean =
        changedAt != null && startedAt != null && startedAt < changedAt && changedFamily != family

    fun olderThan(now: Long, assumedMaxAge: Duration): Boolean =
        startedAt != null && now - startedAt > assumedMaxAge.toMillis()

    fun ageSeconds(now: Long): Long? = startedAt?.let { (now - it) / MILLIS_PER_SECOND }

    fun sinceRotationMillis(now: Long): Long? = rotatedAt?.let { now - it }

    companion object {
        private const val MILLIS_PER_SECOND = 1_000L
        private const val TRACKED = 1L
        private const val AMBIGUOUS = 2L

        fun of(values: List<Any>): RefreshObservation = RefreshObservation(
            tracked = (values[0] as Number).toLong() == TRACKED,
            ambiguous = (values[0] as Number).toLong() == AMBIGUOUS,
            family = values[1] as String,
            startedAt = (values[2] as String).toLongOrNull(),
            currentRefresh = (values[3] as String).ifEmpty { null },
            loggedOutAt = (values[4] as String).toLongOrNull(),
            changedAt = (values[5] as String).toLongOrNull(),
            change = (values[6] as String).ifEmpty { null },
            changedFamily = (values[7] as String).ifEmpty { null },
            records = (values[8] as Number).toLong(),
            rotatedAt = (values[9] as String).toLongOrNull()
        )
    }
}
