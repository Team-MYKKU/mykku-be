package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.comment.application.dto.CommentSnapshot
import com.example.mykku.comment.application.port.output.CommentTreeSource
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentRepository
import org.springframework.stereotype.Component

@Component
class DailyMessageCommentTreeSource(
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val likeDailyMessageCommentRepository: LikeDailyMessageCommentRepository
) : CommentTreeSource {
    override fun findReplies(parentIds: List<Long>): List<CommentSnapshot> =
        dailyMessageCommentRepository.findByParentCommentIds(parentIds).map { it.toSnapshot() }

    override fun countLikes(commentIds: List<Long>): Map<Long, Int> =
        likeDailyMessageCommentRepository.countByTargetIdIn(commentIds)

    override fun findLikedIds(viewerPk: Long, commentIds: List<Long>): Set<Long> =
        likeDailyMessageCommentRepository.findLikedIds(viewerPk, commentIds)
}

internal fun DailyMessageComment.toSnapshot(): CommentSnapshot =
    CommentSnapshot(id.value, content, memberPk, createdAt, updatedAt, parentCommentId?.value)
