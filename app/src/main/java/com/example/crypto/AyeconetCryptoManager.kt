package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Genuine client-side End-to-End Encryption engine for Ayeconet Instant Messenger.
 *
 * Cryptography:
 * - Identity Key Pair: EC P-256 (secp256r1) generated on device.
 * - Private Key At-Rest Protection: Wrapped with an AES-256-GCM master key inside Android Keystore.
 * - Direct / Self Key Agreement: ECDH + HKDF-SHA256 deriving per-chat 256-bit AES session keys.
 * - Group Chats: Random 256-bit AES group key wrapped individually per recipient via ECDH pairwise key.
 * - Message & Image Payload Cipher: AES-256-GCM with random 96-bit IV and 128-bit auth tag.
 */
data class EncryptedPayload(
    val ciphertext: String,
    val iv: String,
    val encVersion: String
)

data class IdentityKeyInfo(
    val publicKeyBase64: String,
    val fingerprint: String,
    val safetyNumber: String
)

class AyeconetCryptoManager(context: Context, private val userId: String) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val secureRandom = SecureRandom()

    private val keyPair: KeyPair by lazy { loadOrCreateIdentityKeyPair() }

    val publicKeyBase64: String
        get() = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)

    val identityFingerprint: String
        get() = computeFingerprint(keyPair.public.encoded)

    fun getIdentityKeyInfo(): IdentityKeyInfo {
        val pubBytes = keyPair.public.encoded
        return IdentityKeyInfo(
            publicKeyBase64 = Base64.encodeToString(pubBytes, Base64.NO_WRAP),
            fingerprint = computeFingerprint(pubBytes),
            safetyNumber = computeSafetyNumber(pubBytes, pubBytes)
        )
    }

    /**
     * Derives a 60-digit Signal/WhatsApp-style Safety Number from two public keys.
     * Order-independent so both participants see the exact same 60-digit code.
     */
    fun computePairSafetyNumber(peerPublicKeyBase64: String): String {
        return try {
            val myBytes = keyPair.public.encoded
            val peerBytes = Base64.decode(peerPublicKeyBase64, Base64.NO_WRAP)
            computeSafetyNumber(myBytes, peerBytes)
        } catch (_: Exception) {
            "00000 00000 00000 00000 00000 00000"
        }
    }

    /**
     * Computes a human-readable colon-separated SHA-256 fingerprint for a group key or public key.
     */
    fun computeKeyFingerprint(base64Key: String): String {
        return try {
            computeFingerprint(Base64.decode(base64Key, Base64.NO_WRAP))
        } catch (_: Exception) {
            "UNAVAILABLE"
        }
    }

    /**
     * Derives a deterministic 256-bit AES session key for a 1:1 or self chat using ECDH + HKDF-SHA256.
     */
    fun derivePairwiseKey(peerPublicKeyBase64: String, contextInfo: String): SecretKey {
        val peerPublicKey = decodeEcPublicKey(peerPublicKeyBase64)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(keyPair.private)
        agreement.doPhase(peerPublicKey, true)
        val sharedSecret = agreement.generateSecret()
        val salt = "Ayeconet-E2EE-Salt-v1".toByteArray(StandardCharsets.UTF_8)
        val info = contextInfo.toByteArray(StandardCharsets.UTF_8)
        val derivedBytes = hkdfSha256(ikm = sharedSecret, salt = salt, info = info, length = 32)
        return SecretKeySpec(derivedBytes, "AES")
    }

    /**
     * Generates a fresh random 256-bit AES group key.
     */
    fun generateGroupKey(): SecretKey {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return SecretKeySpec(bytes, "AES")
    }

    /**
     * Wraps a group key for a specific recipient using their pairwise ECDH key.
     */
    fun wrapGroupKey(
        groupKey: SecretKey,
        recipientPublicKeyBase64: String,
        chatId: String
    ): EncryptedPayload {
        val pairwiseKey = derivePairwiseKey(recipientPublicKeyBase64, "group-wrap:$chatId")
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, pairwiseKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val wrappedBytes = cipher.doFinal(groupKey.encoded)
        return EncryptedPayload(
            ciphertext = Base64.encodeToString(wrappedBytes, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            encVersion = ENC_VERSION_GROUP
        )
    }

    /**
     * Unwraps a received group key envelope using the sender's public key.
     */
    fun unwrapGroupKey(
        wrappedKeyBase64: String,
        ivBase64: String,
        senderPublicKeyBase64: String,
        chatId: String
    ): SecretKey? {
        return try {
            val pairwiseKey = derivePairwiseKey(senderPublicKeyBase64, "group-wrap:$chatId")
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val wrappedBytes = Base64.decode(wrappedKeyBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, pairwiseKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val keyBytes = cipher.doFinal(wrappedBytes)
            SecretKeySpec(keyBytes, "AES")
        } catch (_: Exception) {
            null
        }
    }

    fun encryptText(
        plaintext: String,
        sessionKey: SecretKey,
        encVersion: String = ENC_VERSION_DIRECT
    ): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, sessionKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return EncryptedPayload(
            ciphertext = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            encVersion = encVersion
        )
    }

    fun decryptText(
        ciphertextBase64: String,
        ivBase64: String,
        sessionKey: SecretKey
    ): String? {
        return try {
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, sessionKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(ciphertext)
            String(plain, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun encryptBytes(
        plainBytes: ByteArray,
        sessionKey: SecretKey,
        encVersion: String = ENC_VERSION_DIRECT
    ): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, sessionKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainBytes)
        return EncryptedPayload(
            ciphertext = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            encVersion = encVersion
        )
    }

    fun decryptBytes(
        ciphertextBase64: String,
        ivBase64: String,
        sessionKey: SecretKey
    ): ByteArray? {
        return try {
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, sessionKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Caches a decrypted group key encrypted with the local Android Keystore master key.
     */
    fun cacheGroupKey(chatId: String, groupKey: SecretKey) {
        val wrapped = wrapWithAndroidKeystore(groupKey.encoded)
        prefs.edit()
            .putString(prefKey("grp_ct_$chatId"), wrapped.first)
            .putString(prefKey("grp_iv_$chatId"), wrapped.second)
            .apply()
    }

    fun getCachedGroupKey(chatId: String): SecretKey? {
        val ct = prefs.getString(prefKey("grp_ct_$chatId"), null) ?: return null
        val iv = prefs.getString(prefKey("grp_iv_$chatId"), null) ?: return null
        val raw = unwrapWithAndroidKeystore(ct, iv) ?: return null
        return SecretKeySpec(raw, "AES")
    }

    private fun loadOrCreateIdentityKeyPair(): KeyPair {
        val pubB64 = prefs.getString(prefKey("id_pub"), null)
        val privCt = prefs.getString(prefKey("id_priv_ct"), null)
        val privIv = prefs.getString(prefKey("id_priv_iv"), null)

        if (pubB64 != null && privCt != null && privIv != null) {
            try {
                val privBytes = unwrapWithAndroidKeystore(privCt, privIv)
                if (privBytes != null) {
                    val pub = decodeEcPublicKey(pubB64)
                    val priv = decodeEcPrivateKey(privBytes)
                    return KeyPair(pub, priv)
                }
            } catch (_: Exception) {
                // Regenerate cleanly if device keystore was reset
            }
        }

        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val freshPair = generator.generateKeyPair()
        val wrappedPriv = wrapWithAndroidKeystore(freshPair.private.encoded)

        prefs.edit()
            .putString(prefKey("id_pub"), Base64.encodeToString(freshPair.public.encoded, Base64.NO_WRAP))
            .putString(prefKey("id_priv_ct"), wrappedPriv.first)
            .putString(prefKey("id_priv_iv"), wrappedPriv.second)
            .apply()

        return freshPair
    }

    private fun getOrCreateMasterWrapKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val alias = "ayeconet_master_wrap_v1"
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun wrapWithAndroidKeystore(plain: ByteArray): Pair<String, String> {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterWrapKey())
        val ct = cipher.doFinal(plain)
        return Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun unwrapWithAndroidKeystore(ctB64: String, ivB64: String): ByteArray? {
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            val spec = GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterWrapKey(), spec)
            cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP))
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeEcPublicKey(base64: String): PublicKey {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun decodeEcPrivateKey(bytes: ByteArray): PrivateKey {
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter: Byte = 1
        while (offset < length) {
            mac.reset()
            mac.update(t)
            mac.update(info)
            mac.update(counter)
            t = mac.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter++
        }
        return okm
    }

    private fun computeFingerprint(keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return digest.take(12).joinToString(":") { "%02X".format(it) }
    }

    private fun computeSafetyNumber(keyA: ByteArray, keyB: ByteArray): String {
        val aHex = keyA.joinToString("") { "%02x".format(it) }
        val bHex = keyB.joinToString("") { "%02x".format(it) }
        val ordered = if (aHex <= bHex) keyA + keyB else keyB + keyA
        val hash1 = MessageDigest.getInstance("SHA-256").digest(ordered)
        val hash2 = MessageDigest.getInstance("SHA-256").digest(hash1 + ordered)
        val combined = hash1 + hash2

        // Format into 12 groups of 5 digits (60-digit Signal/WhatsApp style)
        val groups = (0 until 12).map { index ->
            val start = index * 4
            val num = ((combined[start].toLong() and 0xFF) shl 24) or
                ((combined[start + 1].toLong() and 0xFF) shl 16) or
                ((combined[start + 2].toLong() and 0xFF) shl 8) or
                (combined[start + 3].toLong() and 0xFF)
            "%05d".format(num % 100000L)
        }
        return groups.chunked(4).joinToString("\n") { it.joinToString(" ") }
    }

    private fun prefKey(suffix: String): String = "${userId}_$suffix"

    companion object {
        private const val PREFS_NAME = "ayeconet_key_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128

        const val ENC_VERSION_DIRECT = "ECDH-P256-AES256GCM-v1"
        const val ENC_VERSION_GROUP = "GROUP-AES256GCM-v1"
    }
}
