package de.rimuru.avertly.data.crypto

import android.content.Context
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import de.rimuru.avertly.data.report.AppLog
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore

/**
 * The Tink AEAD everything stored encrypted goes through (tokens, keys, alarms), with its keyset
 * wrapped by a key in the Android Keystore (docs/technical/security.md#tokens-app).
 *
 * [keystore] is false when Tink could not use the Keystore and keeps the keyset unwrapped; the
 * self-test reports that instead of it going unnoticed.
 */
class StorageEncryption(val aead: Aead, keystore: Boolean) {
    var keystore = keystore
        internal set

    companion object {
        private const val TAG = "Avertly"
        private const val PREF_FILE = "avertly_keyset"
        private const val KEYSET = "keyset"
        private const val MASTER_KEY = "avertly_master_key"

        /**
         * A keyset or master key that can no longer be used (lost after a system update, or
         * damaged) is replaced: what was sealed with it counts as missing, as for single values,
         * instead of the app failing at every start, alarms included.
         */
        fun open(context: Context): StorageEncryption {
            AeadConfig.register()
            val manager =
                try {
                    manager(context)
                } catch (_: GeneralSecurityException) {
                    startOver(context)
                } catch (_: IOException) {
                    startOver(context)
                }
            return StorageEncryption(
                manager.keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java),
                manager.isUsingKeystore,
            )
        }

        private fun manager(context: Context): AndroidKeysetManager =
            AndroidKeysetManager.Builder()
                .withSharedPref(context, KEYSET, PREF_FILE)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri("android-keystore://$MASTER_KEY")
                .build()

        private fun startOver(context: Context): AndroidKeysetManager {
            AppLog.w(TAG, "Stored keyset unusable; starting over, stored secrets count as missing")
            context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).edit { remove(KEYSET) }
            try {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(MASTER_KEY)
            } catch (e: Exception) {
                // A new keyset under the old master key still works; only the old one is lost
                AppLog.w(TAG, "Old master key not deleted: ${e.javaClass.simpleName}")
            }
            return manager(context)
        }
    }
}
