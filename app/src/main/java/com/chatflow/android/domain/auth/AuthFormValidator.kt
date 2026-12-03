package com.chatflow.android.domain.auth

data class AuthFieldErrors(
    val username: String? = null,
    val displayName: String? = null,
    val email: String? = null,
    val password: String? = null,
) {
    val isValid: Boolean
        get() = username == null && displayName == null && email == null && password == null
}

object AuthFormValidator {
    private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun validate(displayName: String, email: String, password: String, isRegistration: Boolean, username: String = ""): AuthFieldErrors {
        val normalizedEmail = email.trim()
        return AuthFieldErrors(
            username = if (isRegistration && !Regex("^[a-zA-Z0-9_.-]{3,32}$").matches(username.trim())) {
                "Username cần từ 3 đến 32 ký tự: chữ, số, dấu chấm, gạch dưới hoặc gạch ngang."
            } else null,
            displayName = if (isRegistration && displayName.trim().isBlank()) {
                "Vui lòng nhập tên hiển thị."
            } else if (isRegistration && displayName.trim().length > 80) {
                "Tên hiển thị không được dài quá 80 ký tự."
            } else null,
            email = if (normalizedEmail.isBlank()) {
                if (isRegistration) "Vui lòng nhập email." else "Vui lòng nhập email hoặc username."
            } else if (!emailPattern.matches(normalizedEmail) &&
                (isRegistration || !USERNAME_PATTERN.matches(normalizedEmail))
            ) {
                if (isRegistration) "Email chưa đúng định dạng."
                else "Nhập email hợp lệ hoặc username từ 3 đến 32 ký tự."
            } else null,
            password = if (password.isBlank()) {
                "Vui lòng nhập mật khẩu."
            } else if (isRegistration && password.length < 8) {
                "Mật khẩu cần có ít nhất 8 ký tự."
            } else null,
        )
    }

    fun validateEmail(email: String): String? = when {
        email.trim().isBlank() -> "Vui lòng nhập email."
        !emailPattern.matches(email.trim()) -> "Email chưa đúng định dạng."
        else -> null
    }

    private val USERNAME_PATTERN = Regex("^[a-zA-Z0-9_.-]{3,32}$")
}
