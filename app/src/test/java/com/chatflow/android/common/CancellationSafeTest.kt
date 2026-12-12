package com.chatflow.android.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CancellationSafeTest {
    @Test
    fun cancellationIsRethrownWithoutRunningFallback() {
        val cancellation = CancellationException("cancel test")
        var fallbackCalled = false

        val thrown = org.junit.Assert.assertThrows(CancellationException::class.java) {
            runBlocking {
                tryOrElsePropagatingCancellation<String?>({ throw cancellation }) {
                    fallbackCalled = true
                    null
                }
            }
        }

        assertSame(cancellation, thrown)
        assertEquals(false, fallbackCalled)
    }

    @Test
    fun ordinaryExceptionUsesFallback() = runBlocking {
        val result = tryOrElsePropagatingCancellation<String?>({ throw IllegalStateException() }) { null }
        assertEquals(null, result)
    }
}
