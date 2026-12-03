package com.chatflow.android.data.backend

import okhttp3.Interceptor
import okhttp3.Response

internal class AuthInterceptor(private val accessToken: () -> String?) : Interceptor {
    constructor(sessions: BackendSessionStore) : this(sessions::accessToken)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = accessToken()
        val authenticated = if (token.isNullOrBlank()) request else request.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authenticated)
    }
}
