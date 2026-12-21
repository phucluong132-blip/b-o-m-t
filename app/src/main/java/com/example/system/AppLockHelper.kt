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

enum class AppLockAvailability {
    READY,
    NO_SECURITY_CREDENTIAL
}

/**
 * Lightweight zero-dependency App Lock helper using platform BiometricPrompt (API 28+)
 * with BIOMETRIC_WEAK | DEVICE_CREDENTIAL on API 30+ and KeyguardManager fallback on older Android.
 */
object AppLockHelper {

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
