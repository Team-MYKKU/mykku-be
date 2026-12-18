package com.example.mykku.feed.application.usecase

import com.example.mykku.comment.application.dto.CommentSnapshot
import com.example.mykku.comment.application.port.output.CommentTreeSource
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import org.springframework.stereotype.Component

@Component
class FeedCommentTreeSource(
    private val feedCommentRepository: FeedCommentRepository,
    private val likeFeedCommentRepository: LikeFeedCommentRepository
) : CommentTreeSource {
    override fun findReplies(parentIds: List<Long>): List<CommentSnapshot> =
        feedCommentRepository.findByParentCommentIds(parentIds.map { FeedCommentId.of(it) }).map { it.toSnapshot() }

    override fun countLikes(commentIds: List<Long>): Map<Long, Int> =
        likeFeedCommentRepository.countByTargetIdIn(commentIds)

    override fun findLikedIds(viewerId: Long, commentIds: List<Long>): Set<Long> =
        likeFeedCommentRepository.findLikedIds(viewerId, commentIds)
}

internal fun FeedComment.toSnapshot(): CommentSnapshot =
    CommentSnapshot(requireId().value, content, memberPk, createdAt, updatedAt, parentCommentId?.value)
