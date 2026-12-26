package com.example.system

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Local 4-6 digit PIN lock manager (0 extra permissions, zero cloud recovery).
 * - Uses SHA-256 with random 16-byte salt ([SecureRandom]).
 * - Constant-time verification via [MessageDigest.isEqual].
 * - Locks out for 30 seconds after 5 consecutive failed attempts.
 * - Never logs raw PIN or hash.
 */
class PinLockManager(
    context: Context? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val memLock = Any()
    private var memSaltB64: String? = prefs?.getString(KEY_SALT, null)
    private var memHashB64: String? = prefs?.getString(KEY_HASH, null)
    private var memFailedCount: Int = prefs?.getInt(KEY_FAILED_COUNT, 0) ?: 0
    private var memLockedUntilMs: Long = prefs?.getLong(KEY_LOCKED_UNTIL, 0L) ?: 0L

    fun isPinEnabled(): Boolean = synchronized(memLock) {
        !memSaltB64.isNullOrBlank() && !memHashB64.isNullOrBlank()
    }

    fun getLockoutRemainingSec(): Int = synchronized(memLock) {
        val remMs = memLockedUntilMs - nowMsProvider()
        if (remMs <= 0L) 0 else ((remMs + 999L) / 1000L).toInt()
    }

    fun setPin(rawPin: String): Result<Unit> {
        if (!isValidPinFormat(rawPin)) {
            return Result.failure(IllegalArgumentException("Mã PIN phải gồm 4–6 chữ số."))
        }
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val hash = hashPin(rawPin, salt)
        val saltB64 = encodeB64(salt)
        val hashB64 = encodeB64(hash)
        synchronized(memLock) {
            memSaltB64 = saltB64
            memHashB64 = hashB64
            memFailedCount = 0
            memLockedUntilMs = 0L
            prefs?.edit {
                putString(KEY_SALT, saltB64)
                putString(KEY_HASH, hashB64)
                putInt(KEY_FAILED_COUNT, 0)
                putLong(KEY_LOCKED_UNTIL, 0L)
            }
        }
        return Result.success(Unit)
    }

    sealed interface VerifyOutcome {
        data object Success : VerifyOutcome
        data class WrongPin(val attemptsLeft: Int) : VerifyOutcome
        data class LockedOut(val remainingSec: Int) : VerifyOutcome
    }

    fun verifyPin(rawPin: String): VerifyOutcome = synchronized(memLock) {
        val now = nowMsProvider()
        if (memLockedUntilMs > now) {
            val rem = (((memLockedUntilMs - now) + 999L) / 1000L).toInt()
            return VerifyOutcome.LockedOut(rem)
        }
        val saltB64 = memSaltB64
        val hashB64 = memHashB64
        if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) {
            return VerifyOutcome.Success
        }
        val salt = decodeB64(saltB64)
        val expected = decodeB64(hashB64)
        val actual = hashPin(rawPin, salt)
        if (MessageDigest.isEqual(expected, actual)) {
            memFailedCount = 0
            memLockedUntilMs = 0L
            prefs?.edit {
                putInt(KEY_FAILED_COUNT, 0)
                putLong(KEY_LOCKED_UNTIL, 0L)
            }
            return VerifyOutcome.Success
        }
        memFailedCount++
        if (memFailedCount >= MAX_ATTEMPTS) {
            memLockedUntilMs = now + LOCKOUT_MS
            memFailedCount = 0
            prefs?.edit {
                putInt(KEY_FAILED_COUNT, 0)
                putLong(KEY_LOCKED_UNTIL, memLockedUntilMs)
            }
            return VerifyOutcome.LockedOut((LOCKOUT_MS / 1000L).toInt())
        }
        prefs?.edit { putInt(KEY_FAILED_COUNT, memFailedCount) }
        return VerifyOutcome.WrongPin(MAX_ATTEMPTS - memFailedCount)
    }

    fun clearPin() = synchronized(memLock) {
        memSaltB64 = null
        memHashB64 = null
        memFailedCount = 0
        memLockedUntilMs = 0L
        prefs?.edit { clear() }
    }

    companion object {
        private const val PREFS_NAME = "ldp_pin_lock"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_HASH = "pin_hash"
        private const val KEY_FAILED_COUNT = "pin_failed"
        private const val KEY_LOCKED_UNTIL = "pin_locked_until"
        const val SALT_BYTES = 16
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_MS = 30_000L

        fun isValidPinFormat(raw: String): Boolean = raw.length in 4..6 && raw.all { it in '0'..'9' }

        fun hashPin(pin: String, salt: ByteArray): ByteArray {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(salt)
            md.update(pin.toByteArray(Charsets.UTF_8))
            return md.digest()
        }

        private fun encodeB64(bytes: ByteArray): String =
            runCatching { Base64.encodeToString(bytes, Base64.NO_WRAP) }
                .getOrElse { java.util.Base64.getEncoder().encodeToString(bytes) }

        private fun decodeB64(b64: String): ByteArray =
            runCatching { Base64.decode(b64, Base64.NO_WRAP) }
                .getOrElse { java.util.Base64.getDecoder().decode(b64) }
    }
}
