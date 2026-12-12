package com.chatflow.android.feature.chat

import com.chatflow.android.feature.social.SocialActionDestination
import com.chatflow.android.feature.social.SocialActionNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SocialActionNoticePresenterTest {
    @Test
    fun matchingNoticeIsShownAndConsumedOnceWithoutReplay() = runBlocking {
        val events = MutableSharedFlow<SocialActionNotice>(extraBufferCapacity = 2)
        val shown = mutableListOf<SocialActionNotice>()
        val consumed = mutableListOf<Long>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val notice = SocialActionNotice(1, SocialActionDestination.SEARCH, "sent", isError = false)
        try {
            val collector = scope.launch {
                collectSocialActionNotices(events, { 1 }, { shown += it }, { consumed += it })
            }
            events.tryEmit(notice)
            assertEquals(listOf(notice), shown)
            assertEquals(listOf(1L), consumed)

            collector.cancel()
            val recomposedCollector = scope.launch {
                collectSocialActionNotices(events, { 1 }, { shown += it }, { consumed += it })
            }
            assertEquals("the no-replay event must not show again", 1, shown.size)
            recomposedCollector.cancel()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun noticeForInactiveTabIsConsumedWithoutShowing() = runBlocking {
        val events = MutableSharedFlow<SocialActionNotice>(extraBufferCapacity = 2)
        val shown = mutableListOf<SocialActionNotice>()
        val consumed = mutableListOf<Long>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val collector = scope.launch {
                collectSocialActionNotices(events, { 2 }, { shown += it }, { consumed += it })
            }
            events.tryEmit(SocialActionNotice(2, SocialActionDestination.SEARCH, "sent", isError = false))
            assertEquals(emptyList<SocialActionNotice>(), shown)
            assertEquals(listOf(2L), consumed)
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }
}
