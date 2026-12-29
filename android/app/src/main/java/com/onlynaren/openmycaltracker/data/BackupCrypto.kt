package com.onlynaren.openmycaltracker.data

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The passphrase encryption the web app applies to backups (`src/db/crypto.ts`), on Android.
 *
 * Same envelope, same numbers: PBKDF2-HMAC-SHA256 over the passphrase with a 16-byte salt, a
 * 256-bit AES-GCM key, a 12-byte IV and a 128-bit tag, base64 for every binary field. A backup
 * encrypted in the web app restores here and the other way round. Backups written before the web
 * app raised the iteration count to 600k carry no (or a lower) `iterations` value and are read at
 * the old 120k, exactly as the web app reads them.
 *
 * Base64 comes from `java.util` rather than `android.util` on purpose: this is shared file data, and
 * keeping it off the Android framework is what lets a plain JVM unit test exercise the encrypted
 * path without an emulator. `minSdk` is 26, where `java.util.Base64` exists, and the standard
 * alphabet it writes is the one the web app's `btoa`/`atob` use.
 */
object BackupCrypto {
    private const val ITERATIONS = 600_000
    private const val LEGACY_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun isEncrypted(root: JSONObject): Boolean =
        root.optBoolean("encrypted", false) || root.has("ciphertext")

    fun encrypt(plainJson: String, passphrase: String): JSONObject {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt, ITERATIONS)
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupImportException("Could not encrypt this backup on this device")
        }
        return JSONObject().apply {
            put("encrypted", true)
            put("alg", "AES-GCM")
            put("kdf", "PBKDF2-SHA256")
            put("iterations", ITERATIONS)
            put("salt", toBase64(salt))
            put("iv", toBase64(iv))
            put("ciphertext", toBase64(ciphertext))
        }
    }

    /** Returns the plain backup JSON inside the envelope, or throws [BackupImportException]. */
    fun decrypt(envelope: JSONObject, passphrase: String): String {
        val salt = fromBase64(envelope.optString("salt", ""))
        val iv = fromBase64(envelope.optString("iv", ""))
        val ciphertext = fromBase64(envelope.optString("ciphertext", ""))
        if (salt.isEmpty() || iv.isEmpty() || ciphertext.isEmpty()) {
            throw BackupImportException("That encrypted backup is missing part of its contents")
        }
        val iterations = envelope.optInt("iterations", 0).let {
            if (it >= LEGACY_ITERATIONS) it else LEGACY_ITERATIONS
        }
        val key = deriveKey(passphrase, salt, iterations)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            throw BackupImportException("Wrong passphrase, or that backup is damaged")
        }
        return String(plain, Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } catch (e: Exception) {
            throw BackupImportException("This device cannot read encrypted backups")
        } finally {
            spec.clearPassword()
        }
    }

    private fun toBase64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun fromBase64(value: String): ByteArray {
        if (value.isEmpty()) return ByteArray(0)
        return try {
            // The MIME decoder tolerates the line breaks some older writers left in.
            Base64.getMimeDecoder().decode(value)
        } catch (e: Exception) {
            throw BackupImportException("That encrypted backup is damaged")
        }
    }
}
