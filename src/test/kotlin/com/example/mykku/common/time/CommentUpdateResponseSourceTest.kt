package com.example.mykku.common.time

import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.UpdateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.usecase.DailyMessageCommentResultReader
import com.example.mykku.dailymessage.application.usecase.DailyMessageCommentVisibility
import com.example.mykku.dailymessage.application.usecase.UpdateDailyMessageCommentUseCaseImpl
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.feed.application.dto.UpdateFeedCommentCommand
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.usecase.FeedCommentResultReader
import com.example.mykku.feed.application.usecase.FeedVisibilityGuard
import com.example.mykku.feed.application.usecase.UpdateFeedCommentUseCaseImpl
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 댓글 수정 PUT 2종은 저장 결과가 아니라 저장 전에 도메인이 만든 updated(updatedAt = T1)로 응답을 만든다 (D22).
 * 저장 결과의 시각을 T1과 다르게 두고, 응답을 만드는 reader가 어느 객체를 받는지 본다.
 */
@DisplayName("댓글 수정 응답 출처 - 수정 PUT 2종은 저장 결과가 아니라 저장 전 도메인 값(T1)으로 응답을 만든다")
class CommentUpdateResponseSourceTest {

    @Test
    @DisplayName("피드 댓글 수정은 저장 결과(다른 updatedAt)가 아니라 updateContent 결과를 reader에 넘긴다")
    fun `피드 댓글 수정 응답 출처`() {
        val repository = mock<FeedCommentRepository>()
        val reader = mock<FeedCommentResultReader>()
        whenever(repository.findByIdOrThrow(any())).thenReturn(feedComment(PAST))
        whenever(repository.update(any())).thenReturn(feedComment(SAVED))
        whenever(reader.readOne(any(), anyOrNull(), any())).thenReturn(mock<CommentResult>())
        val useCase = UpdateFeedCommentUseCaseImpl(repository, reader, FeedVisibilityGuard(mock(), repository))

        DomainClock.withClock(T1_CLOCK) { useCase.execute(UpdateFeedCommentCommand(COMMENT_ID, "수정"), member()) }

        val captor = argumentCaptor<FeedComment>()
        verify(reader).readOne(captor.capture(), eq(MEMBER_ID), eq(ViewerScope.GENERAL))
        assertThat(captor.firstValue.updatedAt).isEqualTo(T1)
        assertThat(captor.firstValue.content).isEqualTo("수정")
    }

    @Test
    @DisplayName("덕담 댓글 수정은 저장 결과(다른 updatedAt)가 아니라 updateContent 결과를 reader에 넘긴다")
    fun `덕담 댓글 수정 응답 출처`() {
        val repository = mock<DailyMessageCommentRepository>()
        val reader = mock<DailyMessageCommentResultReader>()
        whenever(repository.findById(any())).thenReturn(dailyMessageComment(PAST))
        whenever(repository.save(any())).thenReturn(dailyMessageComment(SAVED))
        whenever(reader.readOne(any(), anyOrNull())).thenReturn(mock<CommentResult>())
        val useCase = updateUseCase(repository, reader)

        DomainClock.withClock(T1_CLOCK) {
            useCase.execute(UpdateDailyMessageCommentCommand(COMMENT_ID, MEMBER_ID, "수정", ViewerScope.GENERAL))
        }

        val captor = argumentCaptor<DailyMessageComment>()
        verify(reader).readOne(captor.capture(), eq(MEMBER_ID))
        assertThat(captor.firstValue.updatedAt).isEqualTo(T1)
        assertThat(captor.firstValue.content).isEqualTo("수정")
    }

    private fun updateUseCase(repository: DailyMessageCommentRepository, reader: DailyMessageCommentResultReader) =
        UpdateDailyMessageCommentUseCaseImpl(repository, reader, DailyMessageCommentVisibility(repository))

    private fun member(): Member =
        Member.createSocialMember(
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "s",
            email = "e@x.com"
        )

    private fun feedComment(updatedAt: LocalDateTime): FeedComment =
        FeedComment.reconstitute(
            id = COMMENT_ID,
            content = "원래",
            likeCount = 0,
            feedId = 1L,
            parentCommentId = null,
            memberPk = MEMBER_ID,
            createdAt = PAST,
            updatedAt = updatedAt
        )

    private fun dailyMessageComment(updatedAt: LocalDateTime): DailyMessageComment =
        DailyMessageComment.reconstitute(
            id = DailyMessageCommentId.of(COMMENT_ID),
            dailyMessageId = DailyMessageId.of(1L),
            memberPk = MEMBER_ID,
            content = "원래",
            likeCount = 0,
            parentCommentId = null,
            createdAt = PAST,
            updatedAt = updatedAt
        )

    private companion object {
        const val COMMENT_ID = 10L
        const val MEMBER_ID = 0L
        val PAST: LocalDateTime = LocalDateTime.of(2019, 1, 1, 0, 0)
        val SAVED: LocalDateTime = LocalDateTime.of(2021, 6, 1, 9, 0, 0, 111_111_000)
        val T1: LocalDateTime = LocalDateTime.of(2020, 1, 1, 12, 34, 56, 123_456_789)
        val T1_CLOCK: Clock = Clock.fixed(T1.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
