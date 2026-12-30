package dev.finall.hyperkeepass.vault

import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickUnlockPolicyTest {

    @Test
    fun resolveAvailableMethodPrefersBiometricThenFallsBackToDeviceCredential() {
        assertEquals(
            QuickUnlockMethod.BIOMETRIC,
            QuickUnlockPolicy.resolveAvailableMethod(
                biometricStrongStatus = BiometricManager.BIOMETRIC_SUCCESS,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        assertEquals(
            QuickUnlockMethod.DEVICE_CREDENTIAL,
            QuickUnlockPolicy.resolveAvailableMethod(
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        assertEquals(
            QuickUnlockMethod.DEVICE_CREDENTIAL,
            QuickUnlockPolicy.resolveAvailableMethod(
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        assertEquals(
            QuickUnlockMethod.NONE,
            QuickUnlockPolicy.resolveAvailableMethod(
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            ),
        )
    }

    @Test
    fun resolveBoundMethodPreservesLegacyBiometricAndSupportsDeviceCredential() {
        // Legacy binding without stored mode defaults to biometric
        assertEquals(
            QuickUnlockMethod.BIOMETRIC,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = true,
                storedMode = null,
                biometricStrongStatus = BiometricManager.BIOMETRIC_SUCCESS,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        // Legacy biometric binding becomes unavailable when biometric is removed
        assertEquals(
            QuickUnlockMethod.NONE,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = true,
                storedMode = null,
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        // Device credential binding stays valid on devices without biometrics
        assertEquals(
            QuickUnlockMethod.DEVICE_CREDENTIAL,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = true,
                storedMode = QuickUnlockPolicy.MODE_DEVICE_CREDENTIAL,
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        // Device credential binding also stays usable if biometrics are enrolled later
        assertEquals(
            QuickUnlockMethod.DEVICE_CREDENTIAL,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = true,
                storedMode = QuickUnlockPolicy.MODE_DEVICE_CREDENTIAL,
                biometricStrongStatus = BiometricManager.BIOMETRIC_SUCCESS,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
        // Device credential binding becomes unavailable if screen lock is removed
        assertEquals(
            QuickUnlockMethod.NONE,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = true,
                storedMode = QuickUnlockPolicy.MODE_DEVICE_CREDENTIAL,
                biometricStrongStatus = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            ),
        )
        // Missing stored material always resolves to NONE
        assertEquals(
            QuickUnlockMethod.NONE,
            QuickUnlockPolicy.resolveBoundMethod(
                hasStoredCredential = false,
                storedMode = QuickUnlockPolicy.MODE_DEVICE_CREDENTIAL,
                biometricStrongStatus = BiometricManager.BIOMETRIC_SUCCESS,
                deviceCredentialStatus = BiometricManager.BIOMETRIC_SUCCESS,
            ),
        )
    }

    @Test
    fun deviceCredentialDisablesNegativeButtonAndBiometricInvalidation() {
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
            QuickUnlockPolicy.allowedAuthenticatorsFor(QuickUnlockMethod.BIOMETRIC),
        )
        assertEquals(
            BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            QuickUnlockPolicy.allowedAuthenticatorsFor(QuickUnlockMethod.DEVICE_CREDENTIAL),
        )
        assertEquals(
            KeyProperties.AUTH_BIOMETRIC_STRONG,
            QuickUnlockPolicy.keyAuthTypeFor(QuickUnlockMethod.BIOMETRIC),
        )
        assertEquals(
            KeyProperties.AUTH_DEVICE_CREDENTIAL,
            QuickUnlockPolicy.keyAuthTypeFor(QuickUnlockMethod.DEVICE_CREDENTIAL),
        )
        assertTrue(QuickUnlockPolicy.shouldSetNegativeButton(QuickUnlockMethod.BIOMETRIC))
        assertFalse(QuickUnlockPolicy.shouldSetNegativeButton(QuickUnlockMethod.DEVICE_CREDENTIAL))
        assertTrue(QuickUnlockPolicy.shouldInvalidateOnBiometricEnrollment(QuickUnlockMethod.BIOMETRIC))
        assertFalse(QuickUnlockPolicy.shouldInvalidateOnBiometricEnrollment(QuickUnlockMethod.DEVICE_CREDENTIAL))
    }
}
