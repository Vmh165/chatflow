package com.chatflow.android.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthFormValidatorTest {
    @Test
    fun registrationRequiresDisplayNameAndValidCredentials() {
        val errors = AuthFormValidator.validate(
            displayName = " ",
            email = "not-an-email",
            password = "123",
            isRegistration = true,
            username = "ab",
        )

        assertFalse(errors.isValid)
        assertEquals("Vui lòng nhập tên hiển thị.", errors.displayName)
        assertEquals("Email chưa đúng định dạng.", errors.email)
        assertEquals("Mật khẩu cần có ít nhất 8 ký tự.", errors.password)
    }

    @Test
    fun loginDoesNotRequireDisplayName() {
        val errors = AuthFormValidator.validate(
            displayName = "",
            email = "  linh@example.com ",
            password = "secret1",
            isRegistration = false,
        )

        assertTrue(errors.isValid)
    }

    @Test
    fun loginAcceptsTheBackendTestAccountUsernames() {
        for (username in listOf("testuser01", "testuser02")) {
            val errors = AuthFormValidator.validate(
                displayName = "",
                email = username,
                password = "test-password",
                isRegistration = false,
            )
            assertTrue("$username should be accepted as a login identifier", errors.isValid)
        }
    }

    @Test
    fun loginRejectsMalformedEmailAndUsername() {
        val errors = AuthFormValidator.validate(
            displayName = "",
            email = "invalid username!",
            password = "test-password",
            isRegistration = false,
        )
        assertEquals("Nhập email hợp lệ hoặc username từ 3 đến 32 ký tự.", errors.email)
    }

    @Test
    fun registrationRequiresBackendUsername() {
        val errors = AuthFormValidator.validate(
            displayName = "ChatFlow User",
            email = "user@example.com",
            password = "password123",
            isRegistration = true,
            username = "valid.user_1",
        )
        assertTrue(errors.isValid)
    }

    @Test
    fun passwordResetValidatesEmailOnly() {
        assertEquals("Vui lòng nhập email.", AuthFormValidator.validateEmail(" "))
        assertEquals("Email chưa đúng định dạng.", AuthFormValidator.validateEmail("bad"))
        assertEquals(null, AuthFormValidator.validateEmail("user@example.com"))
    }
}
