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
import com.example.mykku.like.application.port.output.LikeFeedPort
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.like.exception.LikeException
import com.example.mykku.notification.application.event.FeedLikedEvent
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeFeedService(
    private val likeFeedPort: LikeFeedPort,
    private val feedRepository: FeedRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val notificationEventPublisher: NotificationEventPublisher
) : LikeFeedUseCase {

    @Transactional
    override fun likeFeed(command: LikeFeedCommand): LikeFeedResult {
        validateNotAlreadyLiked(command.memberId, command.feedId)
        val feed = findFeedOrThrow(command.feedId)

        val saved = likeFeedPort.save(LikeFeedEntity.create(memberId = command.memberId, feedId = command.feedId))

        activityEventPublisher.publish(ActivityEvent(command.memberId, ActivityType.LIKE_PRESS))
        publishLikeNotification(command, feed)

        return LikeFeedResult(
            id = saved.requireId().value,
            memberId = saved.memberId,
            feedId = saved.feedId
        )
    }

    @Transactional
    override fun unlikeFeed(command: UnlikeFeedCommand) {
        validateAlreadyLiked(command.memberId, command.feedId)
        likeFeedPort.deleteByMemberIdAndFeedId(command.memberId, command.feedId)
    }

    @Transactional(readOnly = true)
    override fun isLiked(memberId: Long, feedId: Long): Boolean {
        return likeFeedPort.existsByMemberIdAndFeedId(memberId, feedId)
    }

    @Transactional(readOnly = true)
    override fun getLikedFeedIds(memberId: Long, feedIds: List<Long>): Set<Long> {
        return likeFeedPort.findByMemberIdAndFeedIdIn(memberId, feedIds)
            .map { it.feedId }
            .toSet()
    }

    @Transactional
    override fun deleteAllByFeedId(feedId: Long) {
        likeFeedPort.deleteAllByFeedId(feedId)
    }

    private fun validateNotAlreadyLiked(memberId: Long, feedId: Long) {
        if (likeFeedPort.existsByMemberIdAndFeedId(memberId, feedId)) {
            throw LikeException.likeFeedAlreadyLiked()
        }
    }

    private fun findFeedOrThrow(feedId: Long): Feed =
        feedRepository.findById(FeedId.of(feedId)) ?: throw FeedException.feedNotFound()

    private fun publishLikeNotification(command: LikeFeedCommand, feed: Feed) {
        val nickname = command.likerNickname ?: return
        notificationEventPublisher.publish(FeedLikedEvent(command.feedId, feed.memberId, command.memberId, nickname))
    }

    private fun validateAlreadyLiked(memberId: Long, feedId: Long) {
        if (!likeFeedPort.existsByMemberIdAndFeedId(memberId, feedId)) {
            throw LikeException.likeFeedNotFound()
        }
    }
}
