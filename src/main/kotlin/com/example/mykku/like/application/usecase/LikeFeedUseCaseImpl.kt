package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.like.application.dto.LikeFeedCommand
import com.example.mykku.like.application.dto.LikeFeedResult
import com.example.mykku.like.application.dto.UnlikeFeedCommand
import com.example.mykku.like.application.port.input.LikeFeedUseCase
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.like.exception.LikeException
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeFeedUseCaseImpl(
    private val likeFeedRepository: LikeFeedRepository,
    private val feedRepository: FeedRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val notificationEventPublisher: NotificationEventPublisher
) : LikeFeedUseCase {

    @Transactional
    override fun likeFeed(command: LikeFeedCommand): LikeFeedResult {
        requireNotLiked(command.memberId, command.feedId)
        val feed = findFeedOrThrow(command.feedId)

        val saved = likeFeedRepository.save(LikeFeedEntity.create(memberId = command.memberId, feedId = command.feedId))

        activityEventPublisher.publish(ActivityEvent(command.memberId, ActivityType.LIKE_PRESS))
        publishLikeNotification(command, feed)

        return LikeFeedResult(
            id = saved.requireId().value,
            feedId = saved.feedId
        )
    }

    @Transactional
    override fun unlikeFeed(command: UnlikeFeedCommand) {
        requireLiked(command.memberId, command.feedId)
        likeFeedRepository.deleteByMemberIdAndFeedId(command.memberId, command.feedId)
    }

    private fun requireNotLiked(memberId: Long, feedId: Long) {
        if (likeFeedRepository.existsByMemberIdAndFeedId(memberId, feedId)) {
            throw LikeException.likeFeedAlreadyLiked()
        }
    }

    private fun findFeedOrThrow(feedId: Long): Feed =
        feedRepository.findById(FeedId.of(feedId)) ?: throw FeedException.feedNotFound()

    private fun publishLikeNotification(command: LikeFeedCommand, feed: Feed) {
        val nickname = command.likerNickname ?: return
        notificationEventPublisher.publish(FeedLikedEvent(command.feedId, feed.memberId, command.memberId, nickname))
    }

    private fun requireLiked(memberId: Long, feedId: Long) {
        if (!likeFeedRepository.existsByMemberIdAndFeedId(memberId, feedId)) {
            throw LikeException.likeFeedNotFound()
        }
    }
}
