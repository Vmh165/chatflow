package com.chatflow.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import kotlinx.coroutines.delay

@Composable
fun ChatFlowSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.5.dp,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeWidth = strokeWidth,
    )
}

@Composable
fun CenteredLoading(
    loading: Boolean = true,
    message: String? = null,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val visible = rememberLoadingVisibility(loading)
    if (visible) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChatFlowSpinner(size = 30.dp, strokeWidth = 3.dp)
                if (message != null) {
                    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun InlineLoading(
    loading: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth(),
    minHeight: Dp = 64.dp,
) {
    val visible = rememberLoadingVisibility(loading)
    if (visible) {
        Box(modifier.heightIn(min = minHeight), contentAlignment = Alignment.Center) {
            ChatFlowSpinner()
        }
    }
}

@Composable
fun LoadingButtonContent(
    label: String,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val visible = rememberLoadingVisibility(loading)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(label, modifier = Modifier.alpha(if (visible) 0f else 1f), maxLines = 1)
        if (visible) {
            ChatFlowSpinner(modifier = Modifier.align(Alignment.Center), size = 18.dp, strokeWidth = 2.dp)
        }
    }
}

@Composable
fun rememberLoadingVisibility(
    loading: Boolean,
    showDelayMillis: Long = 120L,
    minimumVisibleMillis: Long = 0L,
): Boolean {
    var visible by remember { mutableStateOf(false) }
    var shownAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(loading) {
        if (loading) {
            if (!visible) delay(showDelayMillis)
            visible = true
            shownAt = SystemClock.uptimeMillis()
        } else if (visible) {
            val remaining = minimumVisibleMillis - (SystemClock.uptimeMillis() - shownAt)
            if (remaining > 0L) delay(remaining)
            visible = false
        }
    }
    return visible
}
