package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.like.application.dto.LikeDailyMessageCommentCommand
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.dto.LikeFeedCommentCommand
import com.example.mykku.like.application.dto.UnlikeFeedCommand
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentRepository
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("좋아요 활동 이벤트 발행 단위 테스트")
class LikeActivityPublishTest {

    @Mock
    private lateinit var likeFeedRepository: LikeFeedRepository

    @Mock
    private lateinit var likeFeedCommentRepository: LikeFeedCommentRepository

    @Mock
    private lateinit var likeDailyMessageCommentRepository: LikeDailyMessageCommentRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var boardRepository: BoardRepository

    @Mock
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Mock
    private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository

    @Mock
    private lateinit var notificationEventPublisher: NotificationEventPublisher

    @Test
    @DisplayName("피드 좋아요는 LIKE_PRESS 이벤트를 발행한다")
    fun likeFeedPublishes() {
        val service = LikeFeedUseCaseImpl(
            likeFeedRepository, feedRepository, boardRepository, activityEventPublisher, notificationEventPublisher
        )
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(1L, 2L)).thenReturn(false)
        whenever(feedRepository.findById(FeedId.of(2L))).thenReturn(mock())
        whenever(likeFeedRepository.save(any())).thenReturn(savedLikeFeed())

        service.likeFeed(
            LikeFeedCommand(memberPk = 1L, feedId = 2L, likerNickname = "좋아요덕후", scope = ViewerScope.GENERAL)
        )

        verify(activityEventPublisher, times(1)).publish(ActivityEvent(1L, ActivityType.LIKE_PRESS))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("피드 좋아요 취소는 이벤트를 발행하지 않는다")
    fun unlikeFeedDoesNotPublish() {
        val service = LikeFeedUseCaseImpl(
            likeFeedRepository, feedRepository, boardRepository, activityEventPublisher, notificationEventPublisher
        )
        whenever(likeFeedRepository.deleteByMemberIdAndFeedId(1L, 2L)).thenReturn(1)

        service.unlikeFeed(UnlikeFeedCommand(memberPk = 1L, feedId = 2L))

        verify(activityEventPublisher, never()).publish(any())
    }

    @Test
    @DisplayName("피드 댓글 좋아요는 LIKE_PRESS 이벤트를 발행한다")
    fun likeFeedCommentPublishes() {
        val service =
            LikeFeedCommentUseCaseImpl(likeFeedCommentRepository, feedCommentRepository, activityEventPublisher)
        whenever(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(1L, 3L)).thenReturn(false)
        whenever(feedCommentRepository.findById(FeedCommentId.of(3L))).thenReturn(mock())
        whenever(likeFeedCommentRepository.save(any())).thenReturn(savedLikeFeedComment())

        service.likeFeedComment(LikeFeedCommentCommand(memberPk = 1L, feedCommentId = 3L, scope = ViewerScope.GENERAL))

        verify(activityEventPublisher, times(1)).publish(ActivityEvent(1L, ActivityType.LIKE_PRESS))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("하루덕담 댓글 좋아요는 LIKE_PRESS 이벤트를 발행한다")
    fun likeDailyMessageCommentPublishes() {
        val service = LikeDailyMessageCommentUseCaseImpl(
            likeDailyMessageCommentRepository,
            dailyMessageCommentRepository,
            activityEventPublisher
        )
        whenever(likeDailyMessageCommentRepository.existsByMemberIdAndDailyMessageCommentId(1L, 4L)).thenReturn(false)
        whenever(dailyMessageCommentRepository.findById(DailyMessageCommentId.of(4L))).thenReturn(mock())
        whenever(likeDailyMessageCommentRepository.save(any())).thenReturn(savedLikeDailyMessageComment())

        service.likeDailyMessageComment(
            LikeDailyMessageCommentCommand(memberPk = 1L, dailyMessageCommentId = 4L, scope = ViewerScope.GENERAL)
        )

        verify(activityEventPublisher, times(1)).publish(ActivityEvent(1L, ActivityType.LIKE_PRESS))
        verifyNoMoreInteractions(activityEventPublisher)
    }

    private fun savedLikeFeed(): LikeFeedEntity =
        LikeFeedEntity.reconstitute(
            id = 10L,
            memberPk = 1L,
            feedId = 2L,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )

    private fun savedLikeFeedComment(): LikeFeedCommentEntity =
        LikeFeedCommentEntity.reconstitute(
            id = 11L,
            memberPk = 1L,
            feedCommentId = 3L,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )

    private fun savedLikeDailyMessageComment(): LikeDailyMessageCommentEntity =
        LikeDailyMessageCommentEntity.reconstitute(
            id = 12L,
            memberPk = 1L,
            dailyMessageCommentId = 4L,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )
}
