package com.chatflow.android.common

import kotlinx.coroutines.CancellationException

internal suspend fun <T> tryOrElsePropagatingCancellation(
    block: suspend () -> T,
    onFailure: (Exception) -> T,
): T = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    onFailure(failure)
}
