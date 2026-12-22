package com.example.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import java.security.MessageDigest

enum class AppLockAvailability {
    READY,
    NO_SECURITY_CREDENTIAL
}

/**
 * Lightweight zero-dependency App Lock helper using platform BiometricPrompt (API 28+)
 * with BIOMETRIC_WEAK | DEVICE_CREDENTIAL on API 30+ and KeyguardManager fallback on older Android.
 */
object AppLockHelper {
    private const val PIN_HASH_SALT = "ldp_vpn_lock_v3:"
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 6

    fun isValidPin(pin: String): Boolean {
        return pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    fun hashPin(pin: String): String {
        require(isValidPin(pin)) { "PIN must be 4-6 numeric digits" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((PIN_HASH_SALT + pin).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank() || !isValidPin(pin)) return false
        return MessageDigest.isEqual(
            hashPin(pin).toByteArray(Charsets.US_ASCII),
            storedHash.trim().lowercase().toByteArray(Charsets.US_ASCII)
        )
    }

    fun checkAvailability(context: Context): AppLockAvailability {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bm = context.getSystemService(BiometricManager::class.java)
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                if (bm != null && bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
                    AppLockAvailability.READY
                } else {
                    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    if (km?.isDeviceSecure == true) AppLockAvailability.READY
                    else AppLockAvailability.NO_SECURITY_CREDENTIAL
                }
            } else {
                val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                if (km?.isDeviceSecure == true) AppLockAvailability.READY
                else AppLockAvailability.NO_SECURITY_CREDENTIAL
            }
        } catch (_: Throwable) {
            AppLockAvailability.NO_SECURITY_CREDENTIAL
        }
    }

    fun promptAuthenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        cancelText: String,
        onSuccess: () -> Unit,
        onFallbackRequired: () -> Unit,
        onCancelledOrError: (String) -> Unit
    ): CancellationSignal? {
        if (checkAvailability(activity) != AppLockAvailability.READY) {
            onSuccess()
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            return try {
                val prompt = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    .build()
                prompt.authenticate(
                    signal,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE
                            ) {
                                onFallbackRequired()
                            } else {
                                onCancelledOrError(errString?.toString().orEmpty())
                            }
                        }

                        override fun onAuthenticationFailed() {
                            // BiometricPrompt stays open for retry; no action needed.
                        }
                    }
                )
                signal
            } catch (_: Throwable) {
                onFallbackRequired()
                null
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signal = CancellationSignal()
            return try {
                val prompt = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setNegativeButton(cancelText, ContextCompat.getMainExecutor(activity)) { _, _ ->
                        onCancelledOrError("")
                    }
                    .build()
                prompt.authenticate(
                    signal,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE
                            ) {
                                onFallbackRequired()
                            } else {
                                onCancelledOrError(errString?.toString().orEmpty())
                            }
                        }
                    }
                )
                signal
            } catch (_: Throwable) {
                onFallbackRequired()
                null
            }
        }

        onFallbackRequired()
        return null
    }

    @Suppress("DEPRECATION")
    fun buildDeviceCredentialFallbackIntent(
        context: Context,
        title: String,
        subtitle: String
    ): Intent? {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
            if (!km.isDeviceSecure) return null
            km.createConfirmDeviceCredentialIntent(title, subtitle)
        } catch (_: Throwable) {
            null
        }
    }
}
