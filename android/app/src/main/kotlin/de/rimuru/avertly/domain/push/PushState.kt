package de.rimuru.avertly.domain.push

/** Remembers message and alarm IDs for replay protection and stale alarms. */
interface PushState {
    /** Records [id]; returns false if it was seen before. */
    suspend fun markSeen(id: String, now: Long): Boolean

    suspend fun isEnded(alarmId: String, now: Long): Boolean

    suspend fun markEnded(alarmId: String, now: Long)

    /**
     * Records that the notification of info alarm [alarmId] was shown; returns false if it was
     * before. Kept while the alarm is active, see [keepShown].
     */
    suspend fun markShown(alarmId: String): Boolean

    /** Forgets the shown alarms that are no longer [active]. */
    suspend fun keepShown(active: Set<String>)
}

/** Unix seconds. */
fun interface Clock {
    fun now(): Long
}
