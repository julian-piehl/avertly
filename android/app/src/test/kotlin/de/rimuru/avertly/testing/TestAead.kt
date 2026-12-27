package de.rimuru.avertly.testing

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters

/**
 * A Tink AEAD without the Keystore, whose keyset can get lost, as the Keystore loses keys after
 * some system updates: what was encrypted before no longer opens, new data works.
 */
class TestAead : Aead {
    private var aead = newKeyset()

    fun loseKeyset() {
        aead = newKeyset()
    }

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
        aead.encrypt(plaintext, associatedData)

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray =
        aead.decrypt(ciphertext, associatedData)

    private companion object {
        fun newKeyset(): Aead {
            AeadConfig.register()
            return KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM)
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }
    }
}
