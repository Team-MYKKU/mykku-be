package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.comment.application.dto.CommentAuthorResult
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.dto.CreateFeedCommentCommand
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import com.example.mykku.notification.application.event.FeedCommentedEvent
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.argThat
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 댓글 알림 발행 단위 테스트 - 받는 회원이 볼 수 있는 댓글·답글만 FeedCommentedEvent로 낸다 (명세 D2·D14·D19)")
class CreateFeedCommentNotificationPublishTest {

    @Mock
    private lateinit var feedRepository: FeedRepository

    @Mock
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Mock
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Mock
    private lateinit var feedCommentResultReader: FeedCommentResultReader

    @Mock
    private lateinit var notificationEventPublisher: NotificationEventPublisher

    @Mock
    private lateinit var feedVisibilityGuard: FeedVisibilityGuard

    @InjectMocks
    private lateinit var useCase: CreateFeedCommentUseCaseImpl

    @Test
    fun `최상위 댓글이면 저장된 원문과 피드 작성자로 부모 작성자 없이 이벤트를 낸다`() {
        stubCreation(savedParentId = null)

        useCase.execute(command(parentCommentId = null), member())

        verify(notificationEventPublisher).publish(event(parentAuthorId = null))
    }

    @Test
    fun `같은 피드 최상위 댓글에 단 답글이면 부모 댓글 작성자 PK를 담아 이벤트를 낸다`() {
        stubCreation(savedParentId = PARENT_ID)
        stubParent(comment(PARENT_ID, feedId = FEED_ID, parentId = null, authorId = PARENT_AUTHOR_ID))

        useCase.execute(command(parentCommentId = PARENT_ID), member())

        verify(notificationEventPublisher).publish(event(parentAuthorId = PARENT_AUTHOR_ID))
    }

    @Test
    fun `작성자가 탈퇴한 최상위 댓글에 단 답글이면 부모 작성자 없이 이벤트를 낸다`() {
        stubCreation(savedParentId = PARENT_ID)
        stubParent(comment(PARENT_ID, feedId = FEED_ID, parentId = null, authorId = null))

        useCase.execute(command(parentCommentId = PARENT_ID), member())

        verify(notificationEventPublisher).publish(event(parentAuthorId = null))
    }

    @Test
    fun `답글을 부모로 준 답글은 목록에 보이지 않으므로 이벤트를 내지 않는다`() {
        stubCreation(savedParentId = PARENT_ID)
        stubParent(comment(PARENT_ID, feedId = FEED_ID, parentId = GRANDPARENT_ID, authorId = PARENT_AUTHOR_ID))

        useCase.execute(command(parentCommentId = PARENT_ID), member())

        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `다른 피드의 댓글을 부모로 준 답글은 부모 댓글의 피드에 저장하고 요청한 피드와 달라 이벤트를 내지 않는다 (BUG-03)`() {
        stubCreation(savedParentId = PARENT_ID, savedFeedId = OTHER_FEED_ID)
        stubParent(comment(PARENT_ID, feedId = OTHER_FEED_ID, parentId = null, authorId = PARENT_AUTHOR_ID))
        whenever(feedVisibilityGuard.isCommentVisible(FeedCommentId.of(PARENT_ID), ViewerScope.GENERAL))
            .thenReturn(true)

        useCase.execute(command(parentCommentId = PARENT_ID), member())

        verify(feedCommentRepository).save(argThat { parentCommentId == FeedCommentId.of(PARENT_ID) })
        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `없는 부모 id를 주면 부모를 한 번만 읽고 경로 피드의 최상위 댓글로 저장해 최상위 댓글로 이벤트를 낸다`() {
        stubCreation(savedParentId = null)

        useCase.execute(command(parentCommentId = MISSING_PARENT_ID), member())

        verify(feedCommentRepository).findById(FeedCommentId.of(MISSING_PARENT_ID))
        verify(feedCommentRepository).save(argThat { feedId == FeedId(FEED_ID) && parentCommentId == null })
        verify(notificationEventPublisher).publish(event(parentAuthorId = null))
    }

    @Test
    fun `프로필을 완료하지 않은 회원이면 MB201이고 어떤 포트도 부르지 않는다`() {
        val exception = assertThrows<MemberException> {
            useCase.execute(command(parentCommentId = null), member(nickname = null))
        }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        verifyNoInteractions(feedRepository, feedCommentRepository, activityEventPublisher, notificationEventPublisher)
    }

    @Test
    fun `피드가 없으면 FD001이고 이벤트를 내지 않는다`() {
        whenever(feedRepository.findByIdOrThrow(FeedId.of(FEED_ID))).thenThrow(FeedException.feedNotFound())

        val exception = assertThrows<FeedException> { useCase.execute(command(parentCommentId = null), member()) }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        verifyNoInteractions(notificationEventPublisher)
    }

    @Test
    fun `내용이 1000자를 넘으면 FD105이고 저장도 이벤트도 없다`() {
        whenever(feedRepository.findByIdOrThrow(FeedId.of(FEED_ID))).thenReturn(feed())
        val content = "가".repeat(FeedLimits.COMMENT_CONTENT_MAX_LENGTH + 1)
        val tooLong = command(parentCommentId = null).copy(content = content)

        val exception = assertThrows<FeedException> { useCase.execute(tooLong, member()) }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_COMMENT_CONTENT_TOO_LONG)
        verifyNoInteractions(feedCommentRepository, notificationEventPublisher)
    }

    private fun stubCreation(savedParentId: Long?, savedFeedId: Long = FEED_ID) {
        val saved = comment(SAVED_ID, feedId = savedFeedId, parentId = savedParentId, authorId = MEMBER_PK)
        whenever(feedRepository.findByIdOrThrow(FeedId.of(FEED_ID))).thenReturn(feed())
        whenever(feedCommentRepository.save(argThat { feedId == FeedId(savedFeedId) && memberPk == MEMBER_PK }))
            .thenReturn(saved)
        whenever(feedCommentResultReader.readOne(saved, MEMBER_PK, ViewerScope.GENERAL)).thenReturn(result())
    }

    private fun stubParent(parent: FeedComment) {
        whenever(feedCommentRepository.findById(FeedCommentId.of(PARENT_ID))).thenReturn(parent)
    }

    private fun event(parentAuthorId: Long?): FeedCommentedEvent =
        FeedCommentedEvent(
            FEED_ID, FEED_AUTHOR_ID, MEMBER_PK, NICKNAME, SAVED_CONTENT, parentAuthorId,
            contentVisibility = ContentVisibility.PUBLIC
        )

    private fun command(parentCommentId: Long?): CreateFeedCommentCommand =
        CreateFeedCommentCommand(feedId = FEED_ID, content = REQUESTED_CONTENT, parentCommentId = parentCommentId)

    private fun feed(): Feed = Feed.reconstitute(
        id = FEED_ID, title = "제목", content = FEED_CONTENT, likeCount = 0, commentCount = 0, boardId = 1L,
        memberPk = FEED_AUTHOR_ID, createdAt = NOW, updatedAt = NOW
    )

    private fun comment(id: Long, feedId: Long, parentId: Long?, authorId: Long?): FeedComment =
        FeedComment.reconstitute(
            id = id, content = SAVED_CONTENT, likeCount = 0, feedId = feedId, parentCommentId = parentId,
            memberPk = authorId, createdAt = NOW, updatedAt = NOW
        )

    private fun result(): CommentResult = CommentResult(
        id = SAVED_ID, content = SAVED_CONTENT, author = CommentAuthorResult("tester", NICKNAME, "", null),
        likeCount = 0, isLiked = false, replies = emptyList(), replyCount = 0, createdAt = NOW, updatedAt = NOW
    )

    private fun member(nickname: String? = NICKNAME): Member = Member.reconstitute(
        id = MEMBER_PK, memberId = "tester", nickname = nickname, roleId = null, profileImage = "",
        provider = SocialProvider.GOOGLE, socialId = "social-1", email = "tester@test.com", password = null,
        emailVerified = true, createdAt = NOW
    )

    private companion object {
        const val FEED_ID = 2L
        const val OTHER_FEED_ID = 3L
        const val FEED_AUTHOR_ID = 7L
        const val MEMBER_PK = 1L
        const val PARENT_ID = 20L
        const val GRANDPARENT_ID = 19L
        const val MISSING_PARENT_ID = 999L
        const val PARENT_AUTHOR_ID = 11L
        const val SAVED_ID = 21L
        const val NICKNAME = "댓글덕후"
        const val REQUESTED_CONTENT = "요청한 댓글"
        const val SAVED_CONTENT = "저장된 댓글"
        const val FEED_CONTENT = "피드 본문"
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
