package de.rimuru.avertly.alarm

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Where an alarm would reach the user's ears: in a call (device or VoIP, also a voice message held
 * to the ear) or with headphones and the like connected. See
 * docs/technical/app/alarming.md#safe-for-the-ears.
 */
data class Listening(val inCall: Boolean = false, val headphones: Boolean = false) {
    /** How the alarm sounds: never at full volume at the ear. */
    val output: Output
        get() =
            when {
                inCall -> Output.CALL
                headphones -> Output.SPEAKER
                else -> Output.NORMAL
            }

    enum class Output {
        /** Android's own route. */
        NORMAL,
        /** Only the device's speaker; headphones get nothing, their music pauses. */
        SPEAKER,
        /** A quiet tone in the call audio and vibration, nothing on the speaker. */
        CALL,
    }

    companion object {
        /** Modes apps set for calls; screening and redirects are calls too. */
        @SuppressLint("InlinedApi")
        private val CALL_MODES =
            setOf(
                AudioManager.MODE_IN_CALL,
                AudioManager.MODE_IN_COMMUNICATION,
                AudioManager.MODE_CALL_SCREENING,
                AudioManager.MODE_CALL_REDIRECT,
                AudioManager.MODE_COMMUNICATION_REDIRECT,
            )

        /**
         * Outputs that may sit in or on the ears, or whose loudness Avertly cannot judge: a car or
         * a speaker over Bluetooth looks like headphones without the "Nearby devices" permission.
         */
        @SuppressLint("InlinedApi")
        private val EAR_OUTPUTS =
            setOf(
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID,
            )

        fun of(audio: AudioManager): Listening =
            Listening(
                inCall = audio.mode in CALL_MODES,
                headphones =
                    audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                        it.type in EAR_OUTPUTS
                    },
            )

        /** The device's own speaker, to route an alarm there; null below Android 9, which can't. */
        fun speaker(audio: AudioManager): AudioDeviceInfo? =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) null
            else
                audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
    }
}

/** Follows [Listening] while started: calls starting or ending, headphones coming and going. */
class ListeningWatcher(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val state = MutableStateFlow(Listening.of(audio))
    val listening: StateFlow<Listening> = state.asStateFlow()

    private val devices =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh()

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh()
        }
    // An AudioManager.OnModeChangedListener, a type that exists from Android 12 on only
    private var modeListener: Any? = null
    private var polling: Job? = null

    fun start(scope: CoroutineScope) {
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnModeChangedListener { refresh() }
            audio.addOnModeChangedListener({ it.run() }, listener)
            modeListener = listener
        } else {
            // No listener for the audio mode before Android 12; reading it is cheap
            polling = scope.launch {
                while (isActive) {
                    refresh()
                    delay(POLL_MILLIS)
                }
            }
        }
        refresh()
    }

    fun stop() {
        audio.unregisterAudioDeviceCallback(devices)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (modeListener as? AudioManager.OnModeChangedListener)?.let(
                audio::removeOnModeChangedListener
            )
        }
        modeListener = null
        polling?.cancel()
        polling = null
    }

    private fun refresh() {
        state.value = Listening.of(audio)
    }

    private companion object {
        const val POLL_MILLIS = 1000L
    }
}
