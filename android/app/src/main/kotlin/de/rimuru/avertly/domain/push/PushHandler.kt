package de.rimuru.avertly.domain.push

import de.rimuru.avertly.data.crypto.EnvelopeCrypto
import de.rimuru.avertly.data.crypto.EnvelopeError
import de.rimuru.avertly.data.crypto.EnvelopeException
import de.rimuru.avertly.data.keys.KeyRing
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.PushMessage
import javax.inject.Inject

sealed interface PushDecision {
    data class Ring(val alarm: AlarmContent, val delaySeconds: Long) : PushDecision

    /** A normal notification: level info, or an alarm too old to ring. */
    data class Notify(val alarm: AlarmContent, val delaySeconds: Long) : PushDecision

    data class End(val alarmId: String) : PushDecision

    /** The user acknowledged on another of their devices; [device] names it. */
    class AcknowledgedElsewhere(val alarmId: String, val device: String) : PushDecision {
        override fun toString() = "AcknowledgedElsewhere(<redacted>)"
    }

    /** The one-time code sent to this device's Companion app after a pairing request. */
    class PairingCode(val code: String) : PushDecision {
        override fun toString() = "PairingCode(<redacted>)"
    }

    /** HA has a new key for this device: fetch and confirm it. */
    data object KeyRotation : PushDecision

    /** Own sounds changed in HA: load them before an alarm needs one. */
    data object SoundsChanged : PushDecision

    /** HA's silent end-to-end test: answer with a self-test report, show nothing. */
    data class Check(val checkId: String) : PushDecision

    data class Ignore(val reason: String) : PushDecision {
        /** Maybe a key this device missed: worth checking with HA. */
        val unknownKey: Boolean
            get() = reason == EnvelopeError.UNKNOWN_KID.code
    }
}

/** What happened to a push as one line: the outcome only, never the content. */
fun PushDecision.logLine(): String =
    when (this) {
        is PushDecision.Ring -> "ring (delay $delaySeconds s)"
        is PushDecision.Notify -> "notify (delay $delaySeconds s)"
        is PushDecision.End -> "end"
        is PushDecision.AcknowledgedElsewhere -> "acknowledged elsewhere"
        is PushDecision.PairingCode -> "pairing code"
        is PushDecision.KeyRotation -> "key rotation"
        is PushDecision.SoundsChanged -> "sounds changed"
        is PushDecision.Check -> "check"
        is PushDecision.Ignore -> "ignored: $reason"
    }

/** Turns a received broadcast into a decision, following docs/technical/system/protocol.md. */
class PushHandler
@Inject
constructor(private val keyRing: KeyRing, private val state: PushState, private val clock: Clock) {

    /**
     * [decrypted] gets the message as decrypted, for the development build's protocol, which can
     * also make it [lateSeconds] late.
     */
    suspend fun handle(
        extras: Map<String, String?>,
        decrypted: (String) -> Unit = {},
        lateSeconds: Long = 0,
    ): PushDecision {
        val plaintext =
            try {
                EnvelopeCrypto.decrypt(extras, keyRing.keys())
            } catch (e: EnvelopeException) {
                return PushDecision.Ignore(e.error.code)
            }
        decrypted(plaintext.decodeToString())
        val message =
            try {
                ProtocolJson.decodeFromString(PushMessage.serializer(), plaintext.decodeToString())
            } catch (_: IllegalArgumentException) {
                return PushDecision.Ignore("unsupported_payload")
            }
        val now = clock.now() + lateSeconds
        // Too old to be remembered as seen, so a replay could not be told apart
        if (message.ts !in now - MAX_MESSAGE_AGE..now + MAX_CLOCK_SKEW) {
            return PushDecision.Ignore("expired")
        }
        if (!state.markSeen(message.id, now)) return PushDecision.Ignore("replayed")
        return when (message) {
            is PushMessage.Alarm -> alarm(message, now)
            is PushMessage.Ended -> {
                state.markEnded(message.data.alarmId, now)
                PushDecision.End(message.data.alarmId)
            }
            is PushMessage.Acknowledged ->
                PushDecision.AcknowledgedElsewhere(message.data.alarmId, message.data.device)
            is PushMessage.Pairing -> PushDecision.PairingCode(message.data.code)
            is PushMessage.KeyRotation -> PushDecision.KeyRotation
            is PushMessage.SoundsChanged -> PushDecision.SoundsChanged
            is PushMessage.Check -> PushDecision.Check(message.data.checkId)
        }
    }

    private suspend fun alarm(message: PushMessage.Alarm, now: Long): PushDecision {
        val alarm = message.data
        if (state.isEnded(alarm.alarmId, now)) return PushDecision.Ignore("already_ended")
        val delay = maxOf(0, now - message.ts)
        return when {
            delay > MAX_AGE -> PushDecision.Notify(alarm, delay)
            alarm.level == Level.INFO -> PushDecision.Notify(alarm, delay)
            else -> PushDecision.Ring(alarm, delay)
        }
    }

    companion object {
        const val MAX_CLOCK_SKEW = 5 * 60L
        const val MAX_AGE = 60 * 60L

        /** Older messages are dropped; the sync brings back alarms still active. */
        const val MAX_MESSAGE_AGE = 24 * 60 * 60L

        /** From this delay on, the alarm screen shows how late the alarm is. */
        const val DELAYED_AFTER = 30L
    }
}
