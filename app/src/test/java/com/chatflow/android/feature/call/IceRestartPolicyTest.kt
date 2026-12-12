package com.chatflow.android.feature.call

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IceRestartPolicyTest {
    @Test
    fun restartAttemptsAreBoundedUntilMediaReconnects() {
        val policy = IceRestartPolicy(maxAttempts = 2)

        assertTrue(policy.canAttemptRestart())
        assertTrue(policy.reserveRestartAttempt())
        assertTrue(policy.canAttemptRestart())
        assertTrue(policy.reserveRestartAttempt())
        assertFalse(policy.canAttemptRestart())
        assertFalse(policy.reserveRestartAttempt())

        policy.onConnected()
        assertTrue(policy.canAttemptRestart())
        assertTrue(policy.reserveRestartAttempt())
    }
}
