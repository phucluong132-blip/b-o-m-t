package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.system.AppLockAvailability
import com.example.system.AppLockHelper
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.VeloTheme

@Composable
fun AppLockOverlay(
    availability: AppLockAvailability,
    pinHash: String,
    onRequestBiometric: () -> Unit,
    onUnlockedByPin: () -> Unit,
    onRequestResetPinViaDeviceAuth: () -> Unit,
    onDisableLockAfterReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val hasBackupPin = pinHash.isNotBlank()
    val hasDeviceSecurity = availability == AppLockAvailability.READY

    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("app_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        VeloGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_ldp_logo),
                        contentDescription = strings.appTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                }
                Text(
                    text = strings.appLockPromptTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = strings.appLockPromptSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (hasBackupPin) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            val digits = raw.filter { it in '0'..'9' }.take(AppLockHelper.MAX_PIN_LENGTH)
                            pinInput = digits
                            pinError = null
                            if (digits.length >= AppLockHelper.MIN_PIN_LENGTH && AppLockHelper.verifyPin(digits, pinHash)) {
                                pinInput = ""
                                onUnlockedByPin()
                            }
                        },
                        label = { Text(strings.appLockPinInputLabel) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { msg -> { Text(msg, color = veloColors.crimson) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_pin_input")
                    )
                    Button(
                        onClick = {
                            if (AppLockHelper.verifyPin(pinInput, pinHash)) {
                                pinError = null
                                pinInput = ""
                                onUnlockedByPin()
                            } else {
                                pinError = strings.appLockPinWrongError
                            }
                        },
                        enabled = pinInput.length >= AppLockHelper.MIN_PIN_LENGTH,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = veloColors.emerald,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("app_lock_pin_unlock_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.appLockPinUnlockButton, maxLines = 1)
                    }
                }

                if (hasDeviceSecurity) {
                    if (hasBackupPin) {
                        OutlinedButton(
                            onClick = onRequestBiometric,
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("app_lock_unlock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = strings.appLockUnlockButton,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.appLockUnlockButton, maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = onRequestBiometric,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = veloColors.emerald,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("app_lock_unlock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = strings.appLockUnlockButton,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.appLockUnlockButton, maxLines = 1)
                        }
                    }
                }

                if (hasBackupPin) {
                    TextButton(
                        onClick = { showForgotDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_lock_forgot_pin_button")
                    ) {
                        Text(
                            text = strings.appLockForgotPinButton,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text(strings.appLockForgotPinDialogTitle) },
            text = {
                Text(
                    text = if (hasDeviceSecurity) {
                        strings.appLockForgotPinBodyBiometric
                    } else {
                        strings.appLockForgotPinBodyNoBiometric
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showForgotDialog = false
                        if (hasDeviceSecurity) {
                            onRequestResetPinViaDeviceAuth()
                        } else {
                            onDisableLockAfterReset()
                        }
                    }
                ) {
                    Text(
                        text = if (hasDeviceSecurity) strings.appLockUnlockButton else strings.appLockResetConfirmButton,
                        color = veloColors.emerald
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}
