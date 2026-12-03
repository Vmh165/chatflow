package com.chatflow.android.feature.chat

import com.chatflow.android.feature.social.SocialActionDestination
import com.chatflow.android.feature.social.SocialActionNotice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect

internal suspend fun collectSocialActionNotices(
    notices: Flow<SocialActionNotice>,
    activeTab: () -> Int,
    showSnackbar: suspend (SocialActionNotice) -> Unit,
    consume: (Long) -> Unit,
) {
    notices.collect { notice ->
        val expectedTab = when (notice.destination) {
            SocialActionDestination.SEARCH -> 1
            SocialActionDestination.FRIENDS -> 2
        }
        if (activeTab() != expectedTab) {
            consume(notice.id)
        } else {
            try {
                showSnackbar(notice)
            } finally {
                consume(notice.id)
            }
        }
    }
}
