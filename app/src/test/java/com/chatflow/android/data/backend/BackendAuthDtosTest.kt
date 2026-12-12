package com.chatflow.android.data.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class BackendAuthDtosTest {
    @Test
    fun loginUsesContractLoginFieldForUsernameOrEmail() {
        val body = CredentialsRequestDto("sample_user", "password").toJson()

        assertEquals("sample_user", body.getString("login"))
        assertEquals("password", body.getString("password"))
        assertFalse(body.has("email"))
    }

    @Test
    fun registrationMapsAllContractFields() {
        val body = RegisterRequestDto("sample_user", "user@example.test", "password", "Sample User").toJson()

        assertEquals("sample_user", body.getString("username"))
        assertEquals("user@example.test", body.getString("email"))
        assertEquals("password", body.getString("password"))
        assertEquals("Sample User", body.getString("displayName"))
    }

    @Test
    fun authResponseRequiresTokenUserAndExpiration() {
        val response = AuthResponseDto.fromJson(JSONObject("""{
            "token":"opaque-token",
            "expiresIn":604800,
            "user":{"id":"user-id","username":"sample_user","email":"user@example.test","displayName":"Sample User"}
        }"""))

        assertEquals("user-id", response.user.id)
        assertEquals(604800L, response.expiresInSeconds)
        assertTrue(response.token.isNotBlank())
        assertTrue(runCatching {
            AuthResponseDto.fromJson(JSONObject("""{"token":"opaque-token","user":{"id":"user-id"}}"""))
        }.exceptionOrNull() is BackendContractException)
    }
}
