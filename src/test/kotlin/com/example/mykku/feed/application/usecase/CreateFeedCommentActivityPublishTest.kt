package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.comment.application.dto.CommentAuthorResult
import com.example.mykku.comment.application.dto.CommentResult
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
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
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
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 댓글 작성 활동 이벤트 발행 단위 테스트")
class CreateFeedCommentActivityPublishTest {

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
    @DisplayName("피드 댓글을 작성하면 COMMENT_CREATE 이벤트를 발행한다")
    fun publishesCommentCreate() {
        stubCreation()

        useCase.execute(command(parentCommentId = null), member())

        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.COMMENT_CREATE))
    }

    @Test
    @DisplayName("작성 내용·피드 id·인자로 받은 회원의 PK로 저장하고 readOne 결과를 그대로 돌려준다")
    fun `execute - 인자로 받은 회원의 PK로 저장하고 readOne 결과를 돌려준다`() {
        val expected = stubCreation()

        val result = useCase.execute(command(parentCommentId = null), member())

        val saved = captureSavedComment()
        assertThat(saved.content).isEqualTo(CONTENT)
        assertThat(saved.feedId).isEqualTo(FeedId.of(FEED_ID))
        assertThat(saved.memberPk).isEqualTo(MEMBER_PK)
        assertThat(saved.parentCommentId).isNull()
        assertThat(result).isSameAs(expected)
    }

    @Test
    @DisplayName("같은 피드 댓글 id를 parentCommentId로 주면 save에 넘긴 답글의 parentCommentId와 feedId가 그 값이다")
    fun `execute - 답글이면 save에 넘긴 FeedComment에 부모 댓글 id와 피드 id가 담긴다`() {
        stubCreation()
        stubParent(feedId = FEED_ID)

        useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member())

        val saved = captureSavedComment()
        assertThat(saved.parentCommentId).isEqualTo(FeedCommentId.of(PARENT_COMMENT_ID))
        assertThat(saved.feedId).isEqualTo(FeedId.of(FEED_ID))
    }

    @Test
    @DisplayName("다른 피드 댓글 id를 parentCommentId로 주면 save에 넘긴 답글의 feedId는 부모 댓글의 피드다 (BUG-03)")
    fun `execute - 다른 피드 댓글이 부모면 save에 넘긴 FeedComment의 피드는 부모 댓글의 피드다`() {
        stubCreation()
        stubParent(feedId = OTHER_FEED_ID)
        whenever(feedVisibilityGuard.isCommentVisible(FeedCommentId.of(PARENT_COMMENT_ID), ViewerScope.GENERAL))
            .thenReturn(true)

        useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member())

        val saved = captureSavedComment()
        assertThat(saved.parentCommentId).isEqualTo(FeedCommentId.of(PARENT_COMMENT_ID))
        assertThat(saved.feedId).isEqualTo(FeedId.of(OTHER_FEED_ID))
    }

    @Test
    @DisplayName("없는 댓글 id를 parentCommentId로 주면 save에 넘긴 댓글은 경로 피드의 최상위 댓글이다")
    fun `execute - 없는 부모면 save에 넘긴 FeedComment는 경로 피드의 최상위 댓글이다`() {
        stubCreation()

        useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member())

        val saved = captureSavedComment()
        assertThat(saved.parentCommentId).isNull()
        assertThat(saved.feedId).isEqualTo(FeedId.of(FEED_ID))
    }

    @Test
    @DisplayName("답글을 작성해도 COMMENT_CREATE 이벤트를 발행하고 readOne 결과를 그대로 돌려준다")
    fun `execute - 답글도 COMMENT_CREATE 이벤트를 발행하고 readOne 결과를 돌려준다`() {
        val expected = stubCreation()
        stubParent(feedId = FEED_ID)

        val result = useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member())

        assertThat(captureSavedComment().parentCommentId).isEqualTo(FeedCommentId.of(PARENT_COMMENT_ID))
        verify(activityEventPublisher).publish(ActivityEvent(MEMBER_PK, ActivityType.COMMENT_CREATE))
        assertThat(result).isSameAs(expected)
    }

    @Test
    @DisplayName("프로필을 완료하지 않은 회원이면 부모 댓글 id가 있어도 MB201이고 피드·부모 조회·저장·이벤트 발행·결과 조회를 하지 않는다")
    fun `execute - 프로필을 완료하지 않은 회원은 MB201이고 어떤 포트도 부르지 않는다`() {
        val exception = assertThrows<MemberException> {
            useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member(nickname = null))
        }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        verifyNoInteractions(
            feedRepository,
            feedCommentRepository,
            activityEventPublisher,
            feedCommentResultReader,
            notificationEventPublisher
        )
    }

    @Test
    @DisplayName("피드가 없으면 부모 댓글 id가 있어도 FD001이고 부모 조회·저장·이벤트 발행·결과 조회를 하지 않는다")
    fun `execute - 피드가 없으면 FD001이고 저장과 이벤트 발행을 하지 않는다`() {
        whenever(feedRepository.findByIdOrThrow(FeedId.of(FEED_ID))).thenThrow(FeedException.feedNotFound())

        val exception = assertThrows<FeedException> {
            useCase.execute(command(parentCommentId = PARENT_COMMENT_ID), member())
        }

        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        verifyNoInteractions(
            feedCommentRepository,
            activityEventPublisher,
            feedCommentResultReader,
            notificationEventPublisher
        )
    }

    private fun stubCreation(): CommentResult {
        val savedComment = savedComment()
        val result = commentResult()
        whenever(feedRepository.findByIdOrThrow(FeedId.of(FEED_ID))).thenReturn(feed())
        whenever(feedCommentRepository.save(any())).thenReturn(savedComment)
        whenever(feedCommentResultReader.readOne(savedComment, MEMBER_PK, ViewerScope.GENERAL)).thenReturn(result)
        return result
    }

    private fun stubParent(feedId: Long) {
        val parent = FeedComment.reconstitute(PARENT_COMMENT_ID, "부모", 0, feedId, null, MEMBER_PK, NOW, NOW)
        whenever(feedCommentRepository.findById(FeedCommentId.of(PARENT_COMMENT_ID))).thenReturn(parent)
    }

    private fun captureSavedComment(): FeedComment {
        val captor = argumentCaptor<FeedComment>()
        verify(feedCommentRepository).save(captor.capture())
        return captor.firstValue
    }

    private fun command(parentCommentId: Long?): CreateFeedCommentCommand = CreateFeedCommentCommand(
        feedId = FEED_ID,
        content = CONTENT,
        parentCommentId = parentCommentId
    )

    private fun feed(): Feed =
        Feed.reconstitute(
            id = FEED_ID,
            title = "제목",
            content = "내용",
            likeCount = 0,
            commentCount = 0,
            boardId = 1L,
            memberPk = MEMBER_PK,
            createdAt = NOW,
            updatedAt = NOW
        )

    private fun savedComment(): FeedComment =
        FeedComment.reconstitute(
            id = SAVED_COMMENT_ID,
            content = CONTENT,
            likeCount = 0,
            feedId = FEED_ID,
            parentCommentId = null,
            memberPk = MEMBER_PK,
            createdAt = NOW,
            updatedAt = NOW
        )

    private fun commentResult(): CommentResult =
        CommentResult(
            id = SAVED_COMMENT_ID,
            content = CONTENT,
            author = CommentAuthorResult("tester", "테스터", "", null),
            likeCount = 0,
            isLiked = false,
            replies = emptyList(),
            replyCount = 0,
            createdAt = NOW,
            updatedAt = NOW
        )

    private fun member(nickname: String? = "테스터"): Member =
        Member.reconstitute(
            id = MEMBER_PK,
            memberId = "tester",
            nickname = nickname,
            roleId = null,
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "social-1",
            email = "tester@test.com",
            password = null,
            emailVerified = true,
            createdAt = NOW
        )

    companion object {
        private const val FEED_ID = 2L
        private const val OTHER_FEED_ID = 3L
        private const val MEMBER_PK = 1L
        private const val PARENT_COMMENT_ID = 7L
        private const val SAVED_COMMENT_ID = 5L
        private const val CONTENT = "댓글"
        private val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
