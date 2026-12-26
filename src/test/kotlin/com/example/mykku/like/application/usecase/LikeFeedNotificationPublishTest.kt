package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.dto.UnlikeFeedCommand
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.like.exception.LikeException
import com.example.mykku.notification.application.event.FeedLikedEvent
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
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 좋아요 알림 발행 단위 테스트 - 저장 뒤 피드 작성자를 받는 회원으로 FeedLikedEvent를 낸다 (명세 D11·D14·D19)")
class LikeFeedNotificationPublishTest {

    @Mock
    private lateinit var likeFeedRepository: LikeFeedRepository

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var notificationEventPublisher: NotificationEventPublisher

    @InjectMocks
    private lateinit var likeFeedService: LikeFeedUseCaseImpl

    @Test
    fun `좋아요를 저장하면 피드 id·피드 작성자·좋아요한 회원 PK·닉네임으로 알림 이벤트를 낸다`() {
        stubLike(feed(authorId = AUTHOR_ID))

        likeFeedService.likeFeed(LikeFeedCommand(MEMBER_ID, FEED_ID, NICKNAME, scope = ViewerScope.GENERAL))

        verify(notificationEventPublisher).publish(FeedLikedEvent(
            FEED_ID, AUTHOR_ID, MEMBER_ID, NICKNAME, contentVisibility = ContentVisibility.PUBLIC
        ))
    }

    @Test
    fun `작성자가 탈퇴해 없는 피드도 작성자 null로 이벤트를 내고 거르는 일은 리스너에 맡긴다`() {
        stubLike(feed(authorId = null))

        likeFeedService.likeFeed(LikeFeedCommand(MEMBER_ID, FEED_ID, NICKNAME, scope = ViewerScope.GENERAL))

        verify(notificationEventPublisher).publish(FeedLikedEvent(
            FEED_ID, null, MEMBER_ID, NICKNAME, contentVisibility = ContentVisibility.PUBLIC
        ))
    }

    @Test
    fun `닉네임이 없는 명령(프로필 미완료 회원)이면 좋아요는 저장하고 알림 이벤트는 내지 않는다`() {
        stubLike(feed(authorId = AUTHOR_ID))

        likeFeedService.likeFeed(LikeFeedCommand(MEMBER_ID, FEED_ID, null, scope = ViewerScope.GENERAL))

        verify(likeFeedRepository).save(any())
        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `이미 좋아요한 피드면 LK102이고 알림 이벤트를 내지 않는다`() {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(true)

        val exception = assertThrows<LikeException> {
            likeFeedService.likeFeed(LikeFeedCommand(MEMBER_ID, FEED_ID, NICKNAME, scope = ViewerScope.GENERAL))
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_ALREADY_LIKED)
        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `없는 피드면 FD001이고 알림 이벤트를 내지 않는다`() {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)

        val exception = assertThrows<FeedException> {
            likeFeedService.likeFeed(LikeFeedCommand(MEMBER_ID, FEED_ID, NICKNAME, scope = ViewerScope.GENERAL))
        }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `좋아요 취소는 알림 이벤트를 내지 않는다`() {
        whenever(likeFeedRepository.deleteByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(1)

        likeFeedService.unlikeFeed(UnlikeFeedCommand(MEMBER_ID, FEED_ID))

        verifyNoInteractions(notificationEventPublisher)
    }

    private fun stubLike(feed: Feed) {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)
        whenever(feedRepository.findById(FeedId.of(FEED_ID))).thenReturn(feed)
        whenever(likeFeedRepository.save(any())).thenReturn(
            LikeFeedEntity.reconstitute(
                id = LIKE_ID, memberPk = MEMBER_ID, feedId = FEED_ID, createdAt = NOW, updatedAt = NOW
            )
        )
    }

    private fun feed(authorId: Long?): Feed =
        Feed.reconstitute(
            id = FEED_ID,
            title = "제목",
            content = "내용",
            likeCount = 0,
            commentCount = 0,
            boardId = 1L,
            memberPk = authorId,
            createdAt = NOW,
            updatedAt = NOW
        )

    private companion object {
        const val MEMBER_ID = 9L
        const val AUTHOR_ID = 7L
        const val FEED_ID = 42L
        const val LIKE_ID = 100L
        const val NICKNAME = "좋아요덕후"
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
    }
}
