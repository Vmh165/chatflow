package com.chatflow.android.feature.common

import com.chatflow.android.data.backend.BackendAuthException
import java.io.IOException

fun Throwable.toUserFacingMessage(fallback: String): String = when (this) {
    is BackendAuthException -> when (code) {
        "INVALID_CREDENTIALS" -> "Username/email hoặc mật khẩu không chính xác."
        "IDENTIFIER_UNAVAILABLE" -> "Username hoặc email đã được sử dụng."
        "VALIDATION_ERROR" -> message ?: "Thông tin nhập chưa hợp lệ."
        "UNAUTHENTICATED" -> "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."
        "RATE_LIMITED" -> "Bạn thao tác quá nhanh. Hãy thử lại sau."
        "AUTH_NOT_CONFIGURED" -> "Dịch vụ đăng nhập đang được cấu hình. Hãy thử lại sau."
        else -> if (httpStatus >= 500) "Máy chủ ChatFlow đang gặp sự cố. Hãy thử lại sau." else message ?: fallback
    }
    is IOException -> "Không kết nối được backend ChatFlow. Kiểm tra địa chỉ máy chủ và mạng rồi thử lại."
    else -> message?.takeIf { it.isNotBlank() } ?: fallback
}
