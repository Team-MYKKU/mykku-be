package com.example.mykku.like.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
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
    private val boardRepository: BoardRepository,
    private val activityEventPublisher: ActivityEventPublisher,
    private val notificationEventPublisher: NotificationEventPublisher
) : LikeFeedUseCase {

    @Transactional
    override fun likeFeed(command: LikeFeedCommand): LikeFeedResult {
        val scope = command.scope.requireViewer()
        requireNotLiked(command.memberPk, command.feedId)
        val feed = feedRepository.findById(FeedId.of(command.feedId)) ?: throw FeedException.feedNotFound()
        val visibility = requireVisibleBoard(feed, scope)

        val saved = likeFeedRepository.save(LikeFeedEntity.create(memberPk = command.memberPk, feedId = command.feedId))

        activityEventPublisher.publish(ActivityEvent(command.memberPk, ActivityType.LIKE_PRESS))
        publishLikeNotification(command, feed, visibility)

        return LikeFeedResult(
            id = saved.requireId().value,
            feedId = saved.feedId
        )
    }

    @Transactional
    override fun unlikeFeed(command: UnlikeFeedCommand) {
        if (likeFeedRepository.deleteByMemberIdAndFeedId(command.memberPk, command.feedId) == 0) {
            throw LikeException.likeFeedNotFound()
        }
    }

    private fun requireNotLiked(memberPk: Long, feedId: Long) {
        if (likeFeedRepository.existsByMemberIdAndFeedId(memberPk, feedId)) {
            throw LikeException.likeFeedAlreadyLiked()
        }
    }

    private fun requireVisibleBoard(feed: Feed, scope: ViewerScope): ContentVisibility {
        val board = boardRepository.findById(BoardId(feed.boardId))
        if (board?.isVisibleTo(scope) == false) throw FeedException.feedNotFound()
        return board?.visibility ?: ContentVisibility.PUBLIC
    }

    private fun publishLikeNotification(command: LikeFeedCommand, feed: Feed, visibility: ContentVisibility) {
        val nickname = command.likerNickname ?: return
        val event = FeedLikedEvent(command.feedId, feed.memberPk, command.memberPk, nickname, visibility)
        notificationEventPublisher.publish(event)
    }
}
