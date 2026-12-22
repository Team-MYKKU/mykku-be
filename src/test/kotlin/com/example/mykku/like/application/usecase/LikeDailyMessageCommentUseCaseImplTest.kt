package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.like.application.dto.LikeDailyMessageCommentCommand
import com.example.mykku.like.application.dto.LikeDailyMessageCommentResult
import com.example.mykku.like.application.dto.UnlikeDailyMessageCommentCommand
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentRepository
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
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
@DisplayName("하루 덕담 댓글 좋아요 서비스 단위 테스트")
class LikeDailyMessageCommentUseCaseImplTest {

    @Mock
    private lateinit var likeDailyMessageCommentRepository: LikeDailyMessageCommentRepository

    @Mock
    private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @InjectMocks
    private lateinit var likeDailyMessageCommentService: LikeDailyMessageCommentUseCaseImpl

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 좋아요가 없으면 저장한다")
    fun `likeDailyMessageComment - 좋아요가 없으면 회원 ID와 댓글 ID를 담아 save하고 저장된 id를 돌려준다`() {
        stubExists(false)
        whenever(dailyMessageCommentRepository.findById(DailyMessageCommentId.of(COMMENT_ID))).thenReturn(mock())
        whenever(likeDailyMessageCommentRepository.save(any())).thenReturn(savedLike())

        val result = likeDailyMessageCommentService.likeDailyMessageComment(likeCommand())

        val saved = argumentCaptor<LikeDailyMessageCommentEntity>()
            .apply { verify(likeDailyMessageCommentRepository).save(capture()) }.firstValue
        assertThat(saved.memberPk to saved.dailyMessageCommentId).isEqualTo(MEMBER_ID to COMMENT_ID)
        assertThat(result).isEqualTo(
            LikeDailyMessageCommentResult(id = LIKE_ID, dailyMessageCommentId = COMMENT_ID)
        )
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 이미 좋아요한 댓글")
    fun `likeDailyMessageComment - 이미 좋아요했으면 LIKE_DAILY_MESSAGE_COMMENT_ALREADY_LIKED이고 save와 이벤트 발행을 하지 않는다`() {
        stubExists(true)

        val exception = assertThrows<LikeException> {
            likeDailyMessageCommentService.likeDailyMessageComment(likeCommand())
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_ALREADY_LIKED)
        verify(likeDailyMessageCommentRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher)
        verifyNoInteractions(dailyMessageCommentRepository)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - 없는 댓글")
    fun `likeDailyMessageComment - 중복이 아니고 댓글이 없으면 DAILY_MESSAGE_COMMENT_NOT_FOUND이고 save와 이벤트 발행을 하지 않는다`() {
        stubExists(false)

        val exception = assertThrows<DailyMessageException> {
            likeDailyMessageCommentService.likeDailyMessageComment(likeCommand())
        }

        assertThat(exception.errorCode).isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND)
        verify(likeDailyMessageCommentRepository, never()).save(any())
        verifyNoInteractions(activityEventPublisher)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 좋아요하지 않은 댓글")
    fun `unlikeDailyMessageComment - 회원 ID와 댓글 ID로 지운 행이 없으면 LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND이다`() {
        stubDeleted(0)

        val exception = assertThrows<LikeException> {
            likeDailyMessageCommentService.unlikeDailyMessageComment(unlikeCommand())
        }

        assertThat(exception.errorCode).isEqualTo(LikeErrorCode.LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND)
        verifyNoMoreInteractions(likeDailyMessageCommentRepository)
        verifyNoInteractions(dailyMessageCommentRepository)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 취소 - 정상 케이스")
    fun `unlikeDailyMessageComment - 존재 확인 없이 회원 ID와 댓글 ID로 한 번 지우고 지운 행이 있으면 끝난다`() {
        stubDeleted(1)

        likeDailyMessageCommentService.unlikeDailyMessageComment(unlikeCommand())

        verify(likeDailyMessageCommentRepository).deleteByMemberIdAndDailyMessageCommentId(MEMBER_ID, COMMENT_ID)
        verifyNoMoreInteractions(likeDailyMessageCommentRepository)
        verifyNoInteractions(dailyMessageCommentRepository)
    }

    @Test
    @DisplayName("하루 덕담 댓글 좋아요 - ADMIN 범위는 저장소를 읽기 전에 거부한다(덕담 없는 고아 댓글이어도 저장·발행이 없다)")
    fun `likeDailyMessageComment - ADMIN 범위는 데이터와 관계없이 먼저 거부한다`() {
        lenient().whenever(dailyMessageCommentRepository.findById(DailyMessageCommentId.of(COMMENT_ID)))
            .thenReturn(mock())
        lenient().whenever(likeDailyMessageCommentRepository.save(any())).thenReturn(savedLike())

        assertThrows<IllegalStateException> {
            likeDailyMessageCommentService.likeDailyMessageComment(likeCommand().copy(scope = ViewerScope.ADMIN))
        }

        verifyNoInteractions(likeDailyMessageCommentRepository, dailyMessageCommentRepository, activityEventPublisher)
    }

    private fun stubDeleted(rows: Int) {
        whenever(likeDailyMessageCommentRepository.deleteByMemberIdAndDailyMessageCommentId(MEMBER_ID, COMMENT_ID))
            .thenReturn(rows)
    }

    private fun stubExists(exists: Boolean) {
        whenever(likeDailyMessageCommentRepository.existsByMemberIdAndDailyMessageCommentId(MEMBER_ID, COMMENT_ID))
            .thenReturn(exists)
    }

    private fun likeCommand() =
        LikeDailyMessageCommentCommand(
            memberPk = MEMBER_ID,
            dailyMessageCommentId = COMMENT_ID,
            scope = ViewerScope.GENERAL
        )

    private fun unlikeCommand() =
        UnlikeDailyMessageCommentCommand(memberPk = MEMBER_ID, dailyMessageCommentId = COMMENT_ID)

    private fun savedLike(): LikeDailyMessageCommentEntity =
        LikeDailyMessageCommentEntity.reconstitute(
            id = LIKE_ID,
            memberPk = MEMBER_ID,
            dailyMessageCommentId = COMMENT_ID,
            createdAt = SAVED_AT,
            updatedAt = SAVED_AT
        )

    private companion object {
        const val MEMBER_ID = 7L
        const val COMMENT_ID = 44L
        const val LIKE_ID = 102L
        val SAVED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
    }
}
