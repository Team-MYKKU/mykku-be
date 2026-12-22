package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.application.dto.CreateFeedCommentCommand
import com.example.mykku.feed.application.port.input.CreateFeedCommentUseCase
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.notification.application.event.FeedCommentedEvent
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CreateFeedCommentUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val feedCommentResultReader: FeedCommentResultReader,
    private val notificationEventPublisher: NotificationEventPublisher,
    private val feedVisibilityGuard: FeedVisibilityGuard
) : CreateFeedCommentUseCase {

    override fun execute(command: CreateFeedCommentCommand, member: Member): CommentResult {
        member.requireProfileCompleted()
        val feed = feedRepository.findByIdOrThrow(FeedId.of(command.feedId))
        val visibility = feedVisibilityGuard.requireVisibleBoard(feed, member.viewerScope())?.visibility
        val parent = findVisibleParent(command, feed, member)
        val comment = newComment(command, member, feed, parent)
        warnIfParentInOtherFeed(feed, parent, member)
        val savedComment = feedCommentRepository.save(comment)

        activityEventPublisher.publish(ActivityEvent(member.id.value, ActivityType.COMMENT_CREATE))
        publishCommentNotification(feed, member, savedComment, parent, visibility ?: ContentVisibility.PUBLIC)

        return feedCommentResultReader.readOne(savedComment, member.id.value, member.viewerScope())
    }

    private fun findVisibleParent(command: CreateFeedCommentCommand, feed: Feed, member: Member): FeedComment? {
        val parent = command.parentCommentId?.let { feedCommentRepository.findById(FeedCommentId.of(it)) }
        if (parent == null || parent.feedId == feed.requireId()) return parent
        return parent.takeIf { feedVisibilityGuard.isCommentVisible(it.requireId(), member.viewerScope()) }
    }

    private fun newComment(command: CreateFeedCommentCommand, member: Member, feed: Feed, parent: FeedComment?) =
        FeedComment.create(
            content = command.content,
            feedId = parent?.feedId ?: feed.requireId(),
            memberPk = member.id.value,
            parentCommentId = parent?.requireId()
        )

    private fun warnIfParentInOtherFeed(feed: Feed, parent: FeedComment?, member: Member) {
        if (parent == null || parent.feedId == feed.requireId()) return
        log.warn(
            CROSS_FEED_PARENT_REPLY,
            feed.requireId().value,
            parent.requireId().value,
            parent.feedId.value,
            member.id.value
        )
    }

    private fun publishCommentNotification(
        feed: Feed,
        member: Member,
        savedComment: FeedComment,
        parent: FeedComment?,
        visibility: ContentVisibility
    ) {
        val nickname = member.nickname ?: return
        if (parent != null && !isTopLevelCommentOf(parent, feed)) return
        val event = FeedCommentedEvent(
            feedId = feed.requireId().value,
            feedAuthorPk = feed.memberPk,
            commenterPk = member.id.value,
            commenterNickname = nickname,
            commentContent = savedComment.content,
            parentCommentAuthorPk = parent?.memberPk,
            contentVisibility = visibility
        )
        notificationEventPublisher.publish(event)
    }

    private fun isTopLevelCommentOf(parent: FeedComment, feed: Feed): Boolean =
        parent.parentCommentId == null && parent.feedId == feed.requireId()

    companion object {
        private val log = LoggerFactory.getLogger(CreateFeedCommentUseCaseImpl::class.java)
        private const val CROSS_FEED_PARENT_REPLY =
            "다른 피드의 댓글을 부모로 한 답글을 부모 댓글의 피드에 저장합니다: " +
                "feedId={}, parentCommentId={}, parentFeedId={}, memberId={}"
    }
}
