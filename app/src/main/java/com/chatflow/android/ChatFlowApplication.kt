package com.chatflow.android

import android.app.Application
import com.chatflow.android.data.backend.BackendAuthRepository
import com.chatflow.android.data.backend.BackendConversationRepository
import com.chatflow.android.data.backend.BackendGroupRepository
import com.chatflow.android.data.backend.BackendProfileRepository
import com.chatflow.android.data.backend.BackendSocialAdapter
import com.chatflow.android.data.backend.BackendSocialRepository
import com.chatflow.android.domain.auth.AuthRepository
import com.chatflow.android.domain.chat.ConversationRepository
import com.chatflow.android.domain.social.SocialRepository

class ChatFlowApplication : Application() {
    val authRepository: AuthRepository by lazy {
        BackendAuthRepository(this)
    }

    val conversationRepository: ConversationRepository by lazy {
        BackendConversationRepository(this)
    }

    val socialRepository: SocialRepository by lazy {
        BackendSocialAdapter(BackendSocialRepository(this))
    }

    val backendSocialRepository: BackendSocialRepository by lazy {
        BackendSocialRepository(this)
    }

    val backendProfileRepository: BackendProfileRepository by lazy {
        BackendProfileRepository(this)
    }

    val backendGroupRepository: BackendGroupRepository by lazy {
        BackendGroupRepository(this)
    }

    val backendNotificationRepository: com.chatflow.android.data.backend.BackendNotificationRepository by lazy {
        com.chatflow.android.data.backend.BackendNotificationRepository(this)
    }
}
