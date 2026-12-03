package com.chatflow.android.data.backend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.chatflow.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object BackendImageLoader {
    private const val TAG = "BackendImageLoader"
    private val memoryCache = LruCache<String, Bitmap>(64)

    fun getCached(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return memoryCache.get(url)
    }

    fun putCache(url: String, bitmap: Bitmap) {
        if (url.isNotBlank()) {
            memoryCache.put(url, bitmap)
        }
    }

    fun clearCache(url: String? = null) {
        if (url.isNullOrBlank()) {
            memoryCache.evictAll()
        } else {
            memoryCache.remove(url)
        }
    }

    suspend fun loadBitmap(context: Context, url: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext null
        memoryCache.get(url)?.let { return@withContext it }

        val client = BackendApiClient(
            BuildConfig.CHATFLOW_API_BASE_URL,
            BackendSessionStore(context.applicationContext),
        )
        val bytes = runCatching {
            when {
                // Confirmed download path: use getBytes() which builds from BASE_URL
                url.startsWith("/api/") -> {
                    Log.d(TAG, "loadBitmap: GET $url (via getBytes)")
                    client.getBytes(url).bytes
                }
                // Full URL same-origin (avatar etc.)
                url.startsWith("http://") || url.startsWith("https://") -> {
                    Log.d(TAG, "loadBitmap: GET $url (via getBytesFromSameOriginUrl)")
                    client.getBytesFromSameOriginUrl(url).bytes
                }
                // Fallback: treat as path relative to base
                else -> {
                    val path = "/api/chat/files/${url.substringAfterLast('/')}"
                    Log.d(TAG, "loadBitmap: fallback GET $path (bare filename: $url)")
                    client.getBytes(path).bytes
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "loadBitmap failed for url=$url: ${e.message}")
        }.getOrNull() ?: return@withContext null

        if (bytes.isEmpty()) {
            Log.w(TAG, "loadBitmap: empty response for $url")
            return@withContext null
        }
        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.onFailure { e ->
            Log.e(TAG, "loadBitmap: BitmapFactory failed for $url: ${e.message}")
        }.getOrNull()

        if (bitmap != null) {
            Log.d(TAG, "loadBitmap: SUCCESS ${bitmap.width}x${bitmap.height} for $url")
            memoryCache.put(url, bitmap)
        } else {
            Log.w(TAG, "loadBitmap: decodeByteArray returned null for $url (${bytes.size} bytes)")
        }
        bitmap
    }
}

@Composable
fun rememberRemoteBitmap(url: String?): Bitmap? {
    if (url.isNullOrBlank()) return null
    val context = LocalContext.current.applicationContext
    val bitmapState = remember(url) { mutableStateOf(BackendImageLoader.getCached(url)) }

    LaunchedEffect(url) {
        if (bitmapState.value == null) {
            val loaded = BackendImageLoader.loadBitmap(context, url)
            bitmapState.value = loaded
        }
    }

    return bitmapState.value
}

data class RemoteBitmapState(
    val bitmap: Bitmap? = null,
    val isLoading: Boolean = false,
    val isError: Boolean = false,
    val onRetry: () -> Unit = {},
)

@Composable
fun rememberRemoteBitmapState(url: String?): RemoteBitmapState {
    if (url.isNullOrBlank()) return RemoteBitmapState()
    val context = LocalContext.current.applicationContext
    var reloadTrigger by remember(url) { mutableStateOf(0) }
    var bitmap by remember(url, reloadTrigger) { mutableStateOf(BackendImageLoader.getCached(url)) }
    var isLoading by remember(url, reloadTrigger) { mutableStateOf(bitmap == null) }
    var isError by remember(url, reloadTrigger) { mutableStateOf(false) }

    LaunchedEffect(url, reloadTrigger) {
        if (bitmap == null) {
            isLoading = true
            isError = false
            val loaded = BackendImageLoader.loadBitmap(context, url)
            bitmap = loaded
            isLoading = false
            isError = (loaded == null)
        } else {
            isLoading = false
            isError = false
        }
    }

    return RemoteBitmapState(
        bitmap = bitmap,
        isLoading = isLoading,
        isError = isError,
        onRetry = {
            BackendImageLoader.clearCache(url)
            reloadTrigger++
        }
    )
}
