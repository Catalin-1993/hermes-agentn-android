package com.mobilefork.hermesagent.approval

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

internal enum class PersonCheck { Passed, Refused, NoLock }

/** Stands in for the phone's own question in the tests, which have no fingerprint to give. */
@androidx.annotation.VisibleForTesting
internal var personCheckForTest: (() -> PersonCheck)? = null

/** Asks for the fingerprint, the face or the phone's PIN, with Android's own window, and says how it went. */
@Composable
internal fun rememberPersonCheck(title: String, onResult: (PersonCheck) -> Unit): () -> Unit {
    val context = LocalContext.current
    val result by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        result(if (it.resultCode == Activity.RESULT_OK) PersonCheck.Passed else PersonCheck.Refused)
    }
    return remember(context, title) {
        {
            val lock = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            val test = personCheckForTest
            when {
                test != null -> result(test())
                !lock.isDeviceSecure -> result(PersonCheck.NoLock)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> BiometricPrompt.Builder(context)
                    .setTitle(title)
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build()
                    .authenticate(
                        CancellationSignal(), context.mainExecutor,
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(done: BiometricPrompt.AuthenticationResult) = result(PersonCheck.Passed)
                            override fun onAuthenticationError(code: Int, message: CharSequence) = result(PersonCheck.Refused)
                        },
                    )
                else -> {
                    @Suppress("DEPRECATION")
                    val ask = lock.createConfirmDeviceCredentialIntent(title, null)
                    if (ask == null) result(PersonCheck.NoLock) else launcher.launch(ask)
                }
            }
        }
    }
}
