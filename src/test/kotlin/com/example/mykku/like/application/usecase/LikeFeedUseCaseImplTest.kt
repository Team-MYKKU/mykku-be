package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.dto.LikeFeedResult
import com.example.mykku.like.application.dto.UnlikeFeedCommand
import com.example.mykku.like.application.port.output.LikeFeedRepository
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
import org.mockito.Mockito.lenient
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
class LikeFeedUseCaseImplTest {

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
    @DisplayName("피드 좋아요 - 좋아요가 없으면 저장한다")
    fun `likeFeed - 좋아요가 없으면 회원 ID와 피드 ID를 담아 save하고 저장된 id를 돌려준다`() {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)
        whenever(feedRepository.findById(FeedId.of(FEED_ID))).thenReturn(mock())
        whenever(likeFeedRepository.save(any())).thenReturn(savedLike())

        val result = likeFeedService.likeFeed(likeCommand())

        val saved = argumentCaptor<LikeFeedEntity>().apply { verify(likeFeedRepository).save(capture()) }.firstValue
        assertThat(saved.memberPk to saved.feedId).isEqualTo(MEMBER_ID to FEED_ID)
        assertThat(result).isEqualTo(LikeFeedResult(id = LIKE_ID, feedId = FEED_ID))
    }

    @Test
    @DisplayName("피드 좋아요 - 이미 좋아요한 피드")
    fun `likeFeed - 이미 좋아요했으면 LIKE_FEED_ALREADY_LIKED이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(true)

        val exception = assertThrows<LikeException> {
            likeFeedService.likeFeed(likeCommand())
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_ALREADY_LIKED)
        verify(likeFeedRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher, notificationEventPublisher)
        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 좋아요 - 없는 피드")
    fun `likeFeed - 중복이 아니고 피드가 없으면 FEED_NOT_FOUND이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(false)

        val exception = assertThrows<FeedException> {
            likeFeedService.likeFeed(likeCommand())
        }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        verify(likeFeedRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher, notificationEventPublisher)
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 좋아요하지 않은 피드")
    fun `unlikeFeed - 회원 ID와 피드 ID로 지운 행이 없으면 LIKE_FEED_NOT_FOUND이다`() {
        whenever(likeFeedRepository.deleteByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(0)

        val exception = assertThrows<LikeException> {
            likeFeedService.unlikeFeed(UnlikeFeedCommand(memberPk = MEMBER_ID, feedId = FEED_ID))
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_NOT_FOUND)
        verifyNoMoreInteractions(likeFeedRepository)
        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 좋아요 취소 - 정상 케이스")
    fun `unlikeFeed - 존재 확인 없이 회원 ID와 피드 ID로 한 번 지우고 지운 행이 있으면 끝난다`() {
        whenever(likeFeedRepository.deleteByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(1)

        likeFeedService.unlikeFeed(UnlikeFeedCommand(memberPk = MEMBER_ID, feedId = FEED_ID))

        verify(likeFeedRepository).deleteByMemberIdAndFeedId(MEMBER_ID, FEED_ID)
        verifyNoMoreInteractions(likeFeedRepository)
        verifyNoInteractions(feedRepository)
    }

    @Test
    @DisplayName("피드 좋아요 - ADMIN 범위는 저장소를 읽기 전에 거부한다(이미 좋아요한 피드여도 LK102가 아니다)")
    fun `likeFeed - ADMIN 범위는 데이터와 관계없이 먼저 거부한다`() {
        lenient().whenever(likeFeedRepository.existsByMemberIdAndFeedId(MEMBER_ID, FEED_ID)).thenReturn(true)

        assertThrows<IllegalStateException> { likeFeedService.likeFeed(likeCommand().copy(scope = ViewerScope.ADMIN)) }

        verifyNoInteractions(likeFeedRepository, feedRepository, boardRepository)
        verifyNoInteractions(activityEventPublisher, notificationEventPublisher)
    }

    private fun likeCommand() =
        LikeFeedCommand(memberPk = MEMBER_ID, feedId = FEED_ID, likerNickname = NICKNAME, scope = ViewerScope.GENERAL)

    private fun savedLike(): LikeFeedEntity =
        LikeFeedEntity.reconstitute(
            id = LIKE_ID,
            memberPk = MEMBER_ID,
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
