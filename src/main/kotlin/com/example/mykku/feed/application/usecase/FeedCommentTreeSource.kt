package com.example.mykku.feed.application.usecase

import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.comment.application.dto.CommentSnapshot
import com.example.mykku.comment.application.port.output.CommentTreeSource
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import org.springframework.stereotype.Component

@Component
class FeedCommentTreeSource(
    private val feedCommentRepository: FeedCommentRepository,
    private val likeFeedCommentRepository: LikeFeedCommentRepository,
    private val feedRepository: FeedRepository
) : CommentTreeSource {
    override fun findReplies(parentIds: List<Long>): List<CommentSnapshot> =
        findReplyComments(parentIds).map { it.toSnapshot() }

    override fun countLikes(commentIds: List<Long>): Map<Long, Int> =
        likeFeedCommentRepository.countByTargetIdIn(commentIds)

    override fun findLikedIds(viewerPk: Long, commentIds: List<Long>): Set<Long> =
        likeFeedCommentRepository.findLikedIds(viewerPk, commentIds)

    fun hidingCrossFeedReplies(parents: List<FeedComment>, hiddenBoardIds: () -> Set<BoardId>): CommentTreeSource =
        CrossFeedReplyVisibility(this, parents.associate { it.requireId().value to it.feedId }, hiddenBoardIds)

    internal fun findReplyComments(parentIds: List<Long>): List<FeedComment> =
        feedCommentRepository.findByParentCommentIds(parentIds.map { FeedCommentId.of(it) })

    internal fun findFeedIdsInBoards(feedIds: List<FeedId>, boardIds: Set<BoardId>): Set<FeedId> =
        feedRepository.findIdsInBoards(feedIds, boardIds)
}

private class CrossFeedReplyVisibility(
    private val source: FeedCommentTreeSource,
    private val parentFeedIds: Map<Long, FeedId>,
    private val hiddenBoardIds: () -> Set<BoardId>
) : CommentTreeSource by source {

    override fun findReplies(parentIds: List<Long>): List<CommentSnapshot> {
        val replies = source.findReplyComments(parentIds)
        val hiddenFeedIds = hiddenFeedIdsAmong(replies.filter(::isCrossFeed).map { it.feedId }.distinct())
        return replies.filterNot { it.feedId in hiddenFeedIds }.map { it.toSnapshot() }
    }

    private fun isCrossFeed(reply: FeedComment): Boolean = reply.feedId != parentFeedIds[reply.parentCommentId?.value]

    private fun hiddenFeedIdsAmong(crossFeedIds: List<FeedId>): Set<FeedId> {
        if (crossFeedIds.isEmpty()) return emptySet()
        val hidden = hiddenBoardIds()
        if (hidden.isEmpty()) return emptySet()
        return source.findFeedIdsInBoards(crossFeedIds, hidden)
    }
}

internal fun FeedComment.toSnapshot(): CommentSnapshot =
    CommentSnapshot(requireId().value, content, memberPk, createdAt, updatedAt, parentCommentId?.value)
