package de.rimuru.avertly.domain.push

/** Remembers message and alarm IDs for replay protection and stale alarms. */
interface PushState {
    /** Records [id]; returns false if it was seen before. */
    suspend fun markSeen(id: String, now: Long): Boolean

    suspend fun isEnded(alarmId: String, now: Long): Boolean

    suspend fun markEnded(alarmId: String, now: Long)
}

/** Unix seconds. */
fun interface Clock {
    fun now(): Long
}
