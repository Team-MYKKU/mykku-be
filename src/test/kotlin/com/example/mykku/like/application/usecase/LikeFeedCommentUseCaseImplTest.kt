package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommentCommand
import com.example.mykku.like.application.dto.LikeFeedCommentResult
import com.example.mykku.like.application.dto.UnlikeFeedCommentCommand
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.like.exception.LikeException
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
@DisplayName("피드 댓글 좋아요 서비스 단위 테스트")
class LikeFeedCommentUseCaseImplTest {

    @Mock
    private lateinit var likeFeedCommentRepository: LikeFeedCommentRepository

    @Mock
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @InjectMocks
    private lateinit var likeFeedCommentService: LikeFeedCommentUseCaseImpl

    @Test
    @DisplayName("피드 댓글 좋아요 - 좋아요가 없으면 저장한다")
    fun `likeFeedComment - 좋아요가 없으면 회원 ID와 댓글 ID를 담아 save하고 저장된 id를 돌려준다`() {
        whenever(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)).thenReturn(false)
        whenever(feedCommentRepository.findById(FeedCommentId.of(COMMENT_ID))).thenReturn(mock())
        whenever(likeFeedCommentRepository.save(any())).thenReturn(savedLike())

        val result = likeFeedCommentService.likeFeedComment(likeCommand())

        val saved = argumentCaptor<LikeFeedCommentEntity>().apply { verify(likeFeedCommentRepository).save(capture()) }
            .firstValue
        assertThat(saved.memberPk to saved.feedCommentId).isEqualTo(MEMBER_ID to COMMENT_ID)
        assertThat(result)
            .isEqualTo(LikeFeedCommentResult(id = LIKE_ID, feedCommentId = COMMENT_ID))
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 이미 좋아요한 댓글")
    fun `likeFeedComment - 이미 좋아요했으면 LIKE_FEED_COMMENT_ALREADY_LIKED이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)).thenReturn(true)

        val exception = assertThrows<LikeException> { likeFeedCommentService.likeFeedComment(likeCommand()) }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_COMMENT_ALREADY_LIKED)
        verify(likeFeedCommentRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher)
        verifyNoInteractions(feedCommentRepository)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - 없는 댓글")
    fun `likeFeedComment - 중복이 아니고 댓글이 없으면 FEED_COMMENT_NOT_FOUND이고 save와 이벤트 발행을 하지 않는다`() {
        whenever(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)).thenReturn(false)

        val exception = assertThrows<FeedException> {
            likeFeedCommentService.likeFeedComment(
                LikeFeedCommentCommand(memberPk = MEMBER_ID, feedCommentId = COMMENT_ID, scope = ViewerScope.GENERAL)
            )
        }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_COMMENT_NOT_FOUND)
        verify(likeFeedCommentRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 좋아요하지 않은 댓글")
    fun `unlikeFeedComment - 회원 ID와 댓글 ID로 지운 행이 없으면 LIKE_FEED_COMMENT_NOT_FOUND이다`() {
        whenever(likeFeedCommentRepository.deleteByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)).thenReturn(0)

        val exception = assertThrows<LikeException> { likeFeedCommentService.unlikeFeedComment(unlikeCommand()) }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_FEED_COMMENT_NOT_FOUND)
        verifyNoMoreInteractions(likeFeedCommentRepository)
        verifyNoInteractions(feedCommentRepository)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 취소 - 정상 케이스")
    fun `unlikeFeedComment - 존재 확인 없이 회원 ID와 댓글 ID로 한 번 지우고 지운 행이 있으면 끝난다`() {
        whenever(likeFeedCommentRepository.deleteByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)).thenReturn(1)

        likeFeedCommentService.unlikeFeedComment(unlikeCommand())

        verify(likeFeedCommentRepository).deleteByMemberIdAndFeedCommentId(MEMBER_ID, COMMENT_ID)
        verifyNoMoreInteractions(likeFeedCommentRepository)
        verifyNoInteractions(feedCommentRepository)
    }

    @Test
    @DisplayName("피드 댓글 좋아요 - ADMIN 범위는 저장소를 읽기 전에 거부한다(게시판 없는 고아 댓글이어도 저장·발행이 없다)")
    fun `likeFeedComment - ADMIN 범위는 데이터와 관계없이 먼저 거부한다`() {
        lenient().whenever(feedCommentRepository.findById(FeedCommentId.of(COMMENT_ID))).thenReturn(mock())
        lenient().whenever(likeFeedCommentRepository.save(any())).thenReturn(savedLike())

        assertThrows<IllegalStateException> {
            likeFeedCommentService.likeFeedComment(likeCommand().copy(scope = ViewerScope.ADMIN))
        }

        verifyNoInteractions(likeFeedCommentRepository, feedCommentRepository, activityEventPublisher)
    }

    private fun likeCommand() =
        LikeFeedCommentCommand(memberPk = MEMBER_ID, feedCommentId = COMMENT_ID, scope = ViewerScope.GENERAL)

    private fun unlikeCommand() = UnlikeFeedCommentCommand(memberPk = MEMBER_ID, feedCommentId = COMMENT_ID)

    private fun savedLike(): LikeFeedCommentEntity =
        LikeFeedCommentEntity.reconstitute(
            id = LIKE_ID,
            memberPk = MEMBER_ID,
            feedCommentId = COMMENT_ID,
            createdAt = SAVED_AT,
            updatedAt = SAVED_AT
        )

    private companion object {
        const val MEMBER_ID = 7L
        const val COMMENT_ID = 43L
        const val LIKE_ID = 101L
        val SAVED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
    }
}
