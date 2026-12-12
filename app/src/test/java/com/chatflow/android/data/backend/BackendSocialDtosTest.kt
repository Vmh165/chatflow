package com.chatflow.android.data.backend

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class BackendSocialDtosTest {
    @Test
    fun profileDtoPreservesBackendUuidAndParsesNullableFieldsAndIsoTimes() {
        val dto = BackendProfileDto.fromJson(JSONObject("""
            {"id":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321","username":"linh","email":"linh@example.test",
             "displayName":"Linh","avatarUrl":null,"bio":"Hello","phoneNumber":"+84123456789","status":"OFFLINE",
             "createdAt":"2026-10-30T10:15:30Z","updatedAt":null}
        """.trimIndent()))

        val profile = dto.toDomain()!!
        assertEquals("8b2f48b1-33d4-4c71-a6b5-1019cce0f321", profile.id)
        assertNull(profile.avatarUrl)
        assertEquals("Hello", profile.bio)
        assertEquals("+84123456789", profile.phoneNumber)
        assertEquals(InstantMillis.parse("2026-10-30T10:15:30Z"), profile.createdAtEpochMillis)
        assertNull(profile.updatedAtEpochMillis)
        assertEquals(profile.id, profile.toChatUser().uid)
        assertEquals("BACKEND", profile.toChatUser().provider.name)
    }

    @Test
    fun missingOptionalFieldsRemainNullAndMissingIdCannotBecomeDomainProfile() {
        val dto = BackendProfileDto.fromJson(JSONObject("""{"displayName":"Linh","avatarUrl":""}"""))
        assertNull(dto.id)
        assertNull(dto.username)
        assertNull(dto.avatarUrl)
        assertNull(dto.bio)
        assertNull(dto.phoneNumber)
        assertNull(dto.toDomain())
    }

    @Test
    fun profilePatchSendsOnlySupportedFieldsAndPreservesEmptyClearValues() {
        val body = BackendProfilePatchDto(
            displayName = "Updated",
            bio = "",
            phoneNumber = "",
        ).toJson()

        assertEquals("Updated", body.getString("displayName"))
        assertEquals("", body.getString("bio"))
        assertEquals("", body.getString("phoneNumber"))
        assertEquals(3, body.length())
        assertTrue(runCatching { BackendProfilePatchDto().toJson() }.isFailure)
    }

    @Test
    fun requestDtoMapsReceiverToExistingRecipientFieldAndUnknownStatusSafely() {
        val request = BackendFriendRequestDto.fromJson(JSONObject("""
            {"id":"7ab2bc46-31cc-419a-b088-ac4da4c31234","senderId":"8b2f48b1-33d4-4c71-a6b5-1019cce0f321",
             "receiverId":"4a13f1b8-204a-4ec3-8bea-7e785ec7c431","status":"PENDING",
             "createdAt":"bad timestamp","updatedAt":null}
        """.trimIndent())).toDomainOrNull()!!

        assertEquals("7ab2bc46-31cc-419a-b088-ac4da4c31234", request.id)
        assertEquals("4a13f1b8-204a-4ec3-8bea-7e785ec7c431", request.toDomain().recipientId)
        assertEquals("pending", request.status)
        assertNull(request.createdAtEpochMillis)
        assertNull(request.updatedAtEpochMillis)
    }

    @Test
    fun missingRequiredRequestIdsAreSkippedInsteadOfInvented() {
        val dto = BackendFriendRequestDto.fromJson(JSONObject("""{"status":null,"senderId":"sender"}"""))
        assertNull(dto.toDomainOrNull())
    }

    @Test
    fun nullableListEnvelopeMeansEmptyButMissingEnvelopeIsContractError() {
        assertEquals(emptyList<BackendFriend>(), BackendFriendListDto.fromJson(JSONObject("""{"friends":null}""")).friends)
        val failure = runCatching { BackendFriendListDto.fromJson(JSONObject("{}")) }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals(BackendContractException::class, failure!!::class)
    }

    private object InstantMillis {
        fun parse(value: String) = java.time.Instant.parse(value).toEpochMilli()
    }
}
