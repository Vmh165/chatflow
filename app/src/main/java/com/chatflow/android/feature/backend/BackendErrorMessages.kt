package com.chatflow.android.feature.backend

import com.chatflow.android.data.backend.BackendAuthException
import com.chatflow.android.data.backend.BackendContractException
import com.chatflow.android.data.backend.BackendErrorKind
import com.chatflow.android.data.backend.BackendNetworkException

internal fun Throwable.toBackendUserMessage(fallback: String): String = when (this) {
    is BackendNetworkException -> "Không kết nối được backend. Kiểm tra mạng rồi thử lại."
    is BackendAuthException -> when {
        httpStatus == 401 -> "Phiên backend không hợp lệ hoặc đã hết hạn. Hãy đăng xuất rồi đăng nhập lại."
        httpStatus == 403 -> "Backend không cho phép thực hiện thao tác này."
        kind == BackendErrorKind.NOT_FOUND -> "Dữ liệu không còn tồn tại. Hãy làm mới danh sách."
        kind == BackendErrorKind.BUSINESS -> "Thao tác không thể hoàn tất do trạng thái hiện tại. Hãy làm mới dữ liệu."
        kind == BackendErrorKind.RATE_LIMIT -> "Bạn thao tác quá nhanh. Hãy đợi một lúc rồi thử lại."
        kind == BackendErrorKind.VALIDATION -> message?.takeIf { it.isNotBlank() }?.take(240)
            ?: "Thông tin gửi lên chưa hợp lệ. Hãy kiểm tra lại."
        httpStatus >= 500 -> "Backend đang gặp sự cố. Hãy thử lại sau."
        else -> fallback
    }
    is BackendContractException -> "Backend trả về dữ liệu không đúng định dạng. Hãy thử lại sau."
    else -> fallback
}
