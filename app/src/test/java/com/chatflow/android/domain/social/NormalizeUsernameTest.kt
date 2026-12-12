package com.chatflow.android.domain.social

import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizeUsernameTest {
    @Test fun trimsSpacesAndLeadingAtAndIgnoresCase() {
        assertEquals("chat_user", normalizeUsername("  @ Chat_User  "))
    }

    @Test fun removesEmbeddedWhitespace() {
        assertEquals("chatuser", normalizeUsername("Chat User"))
    }
}
