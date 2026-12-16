package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.dto.LikeFeedResult
import com.example.mykku.like.application.dto.UnlikeFeedCommand
import com.example.mykku.like.application.port.output.LikeFeedPort
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.like.exception.LikeException
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 좋아요 서비스 단위 테스트")
class LikeFeedServiceTest {

    @Mock
    private lateinit var likeFeedPort: LikeFeedPort

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var notificationEventPublisher: NotificationEventPublisher

    @InjectMocks
    private lateinit var likeFeedService: LikeFeedService

    @Test
    @DisplayName("피드 좋아요 - 좋아요가 없으면 저장한다")
    fun `likeFeed - 좋아요가 없으면 회원 ID와 피드 ID를 담아 save하고 저장된 id를 돌려준다`() {
        whenever(likeFeedPort.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)
        whenever(feedRepository.findById(FeedId.of(FEED_ID))).thenReturn(mock())
        whenever(likeFeedPort.save(any())).thenReturn(savedLike())

        val result = likeFeedService.likeFeed(
            LikeFeedCommand(memberId = MEMBER_ID, feedId = FEED_ID, likerNickname = NICKNAME)
        )

        val saved = argumentCaptor<LikeFeedEntity>().apply { verify(likeFeedPort).save(capture()) }.firstValue
        assertThat(saved.memberId to saved.feedId).isEqualTo(MEMBER_ID to FEED_ID)
        assertThat(result).isEqualTo(LikeFeedResult(id = LIKE_ID, memberId = MEMBER_ID, feedId = FEED_ID))
    }

    @Test
    @DisplayName("피드 좋아요 - 이미 좋아요한 피드")
    fun `likeFeed - 이미 좋아요했으면 LIKE_FEED_ALREADY_LIKED이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedPort.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(true)

        val exception = assertThrows<LikeException> {
            likeFeedService.likeFeed(LikeFeedCommand(memberId = MEMBER_ID, feedId = FEED_ID, likerNickname = NICKNAME))
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_ALREADY_LIKED)
        verify(likeFeedPort, never()).save(any())
        verifyNoInteractions(activityEventPublisher, notificationEventPublisher)
        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 좋아요 - 없는 피드")
    fun `likeFeed - 중복이 아니고 피드가 없으면 FEED_NOT_FOUND이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedPort.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)

        val exception = assertThrows<FeedException> {
            likeFeedService.likeFeed(LikeFeedCommand(memberId = MEMBER_ID, feedId = FEED_ID, likerNickname = NICKNAME))
        }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        verify(likeFeedPort, never()).save(any())
        verifyNoInteractions(activityEventPublisher, notificationEventPublisher)
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 좋아요하지 않은 피드")
    fun `unlikeFeed - 좋아요가 없으면 LIKE_FEED_NOT_FOUND이고 deleteByMemberIdAndFeedId를 부르지 않는다`() {
        whenever(likeFeedPort.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)

        val exception = assertThrows<LikeException> {
            likeFeedService.unlikeFeed(UnlikeFeedCommand(memberId = MEMBER_ID, feedId = FEED_ID))
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_NOT_FOUND)
        verify(likeFeedPort, never()).deleteByMemberIdAndFeedId(any(), any())
        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 정상 케이스")
    fun `unlikeFeed - 좋아요가 있으면 회원 ID와 피드 ID로 deleteByMemberIdAndFeedId를 부른다`() {
        whenever(likeFeedPort.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(true)

        likeFeedService.unlikeFeed(UnlikeFeedCommand(memberId = MEMBER_ID, feedId = FEED_ID))

        verify(likeFeedPort).deleteByMemberIdAndFeedId(MEMBER_ID, FEED_ID)
        verifyNoMoreInteractions(likeFeedPort)
        verifyNoInteractions(feedRepository)
    }

    private fun savedLike(): LikeFeedEntity =
        LikeFeedEntity.reconstitute(
            id = LIKE_ID,
            memberId = MEMBER_ID,
            feedId = FEED_ID,
            createdAt = SAVED_AT,
            updatedAt = SAVED_AT
        )

    private companion object {
        const val MEMBER_ID = 7L
        const val FEED_ID = 42L
        const val LIKE_ID = 100L
        const val NICKNAME = "좋아요덕후"
        val SAVED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
    }
}
