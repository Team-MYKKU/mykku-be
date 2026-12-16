package com.example.mykku.feed.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.comment.application.dto.CommentResult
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
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CreateFeedCommentUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val feedCommentResultReader: FeedCommentResultReader,
    private val notificationEventPublisher: NotificationEventPublisher
) : CreateFeedCommentUseCase {

    override fun execute(command: CreateFeedCommentCommand, member: Member): CommentResult {
        member.requireProfileCompleted()
        val feed = feedRepository.findByIdOrThrow(FeedId.of(command.feedId))

        val comment = FeedComment.create(
            content = command.content,
            feedId = feed.requireId(),
            memberId = member.id.value,
            parentCommentId = command.parentCommentId?.let { FeedCommentId.of(it) }
        )
        val savedComment = feedCommentRepository.save(comment, feed.requireId(), member.id.value)

        activityEventPublisher.publish(ActivityEvent(member.id.value, ActivityType.COMMENT_CREATE))
        publishCommentNotification(feed, member, savedComment)

        return feedCommentResultReader.readOne(savedComment, member.id.value)
    }

    private fun publishCommentNotification(feed: Feed, member: Member, savedComment: FeedComment) {
        val nickname = member.nickname ?: return
        val parentId = savedComment.parentCommentId
        val parent = parentId?.let { feedCommentRepository.findById(it) }
        if (parentId != null && !isTopLevelCommentOf(parent, feed)) return
        val event = FeedCommentedEvent(
            feedId = feed.requireId().value,
            feedAuthorId = feed.memberId,
            commenterId = member.id.value,
            commenterNickname = nickname,
            commentContent = savedComment.content,
            parentCommentAuthorId = parent?.memberId
        )
        notificationEventPublisher.publish(event)
    }

    private fun isTopLevelCommentOf(parent: FeedComment?, feed: Feed): Boolean =
        parent != null && parent.parentCommentId == null && parent.feedId == feed.requireId()
}
