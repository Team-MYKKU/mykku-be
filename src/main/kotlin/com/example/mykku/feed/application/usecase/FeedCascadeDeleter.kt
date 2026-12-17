package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.comment.application.usecase.CommentSubtree
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedContestParticipationPort
import com.example.mykku.feed.application.port.output.FeedImageRef
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.like.application.port.output.LikeFeedCommentPort
import com.example.mykku.like.application.port.output.LikeFeedPort
import org.springframework.stereotype.Component

@Component
class FeedCascadeDeleter(
    private val boardRepository: BoardRepository,
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val feedCommentRepository: FeedCommentRepository,
    private val likeFeedPort: LikeFeedPort,
    private val likeFeedCommentPort: LikeFeedCommentPort,
    private val feedContestParticipationPort: FeedContestParticipationPort,
    private val imageCleanupPort: ImageCleanupPort
) {

    fun deleteFeed(feed: Feed) {
        val feedId = feed.requireId()
        val images = feedImageRepository.findRefsByFeedId(feedId)
        val commentLikeIds = likeFeedCommentPort.findIdsByFeedId(feedId.value)
        val comments = feedCommentRepository.findAllByFeedId(feedId)
        likeFeedCommentPort.deleteAllByIdsExactly(commentLikeIds)
        feedCommentRepository.deleteAllRepliesFirst(comments)
        deleteChildRows(feedId, images)
        boardRepository.clearPinnedFeed(feedId.value)
        feedRepository.delete(feed)
        imageCleanupPort.deleteAfterCommit(images.map { it.url })
    }

    fun deleteComment(comment: FeedComment) {
        val levels = CommentSubtree.levelsDeepestFirst(comment.requireId().value) { parentIds ->
            feedCommentRepository.findByParentCommentIds(parentIds.map { FeedCommentId.of(it) })
                .map { it.requireId().value }
        }
        likeFeedCommentPort.deleteAllByFeedCommentIdIn(levels.flatten())
        levels.forEach { ids -> feedCommentRepository.deleteAllByIds(ids.map { FeedCommentId.of(it) }) }
    }

    private fun deleteChildRows(feedId: FeedId, images: List<FeedImageRef>) {
        val likeIds = likeFeedPort.findIdsByFeedId(feedId.value)
        val contestRecords = feedContestParticipationPort.findRecordsByFeedId(feedId.value)
        val tagIds = feedTagRepository.findIdsByFeedId(feedId)
        likeFeedPort.deleteAllByIdsExactly(likeIds)
        feedContestParticipationPort.deleteRecords(contestRecords)
        feedTagRepository.deleteAllByIdsExactly(tagIds)
        feedImageRepository.deleteAllByIdsExactly(images.map { it.id })
    }
}
