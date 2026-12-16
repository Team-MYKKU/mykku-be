package com.example.mykku.comment.application.usecase

import com.example.mykku.comment.application.dto.CommentLikeStats
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.comment.application.dto.CommentSnapshot
import com.example.mykku.comment.application.port.output.CommentTreeSource
import org.springframework.stereotype.Component

@Component
class CommentResultReader(
    private val commentResultAssembler: CommentResultAssembler
) {
    fun readAll(
        comments: List<CommentSnapshot>,
        viewerId: Long?,
        hiddenMemberIds: Set<Long>,
        source: CommentTreeSource
    ): List<CommentResult> =
        read(comments.filterNot { it.isWrittenByAny(hiddenMemberIds) }, viewerId, hiddenMemberIds, source)

    fun readOne(
        comment: CommentSnapshot,
        viewerId: Long?,
        hiddenMemberIds: Set<Long>,
        source: CommentTreeSource
    ): CommentResult = read(listOf(comment), viewerId, hiddenMemberIds, source).single()

    private fun read(
        comments: List<CommentSnapshot>,
        viewerId: Long?,
        hiddenMemberIds: Set<Long>,
        source: CommentTreeSource
    ): List<CommentResult> {
        val parentIds = comments.filter { it.parentId == null }.map { it.id }
        val replies = source.findReplies(parentIds).filterNot { it.isWrittenByAny(hiddenMemberIds) }
        val likes = loadLikes(viewerId, (comments + replies).map { it.id }, source)
        val repliesByParentId = replies.groupBy { checkNotNull(it.parentId) }
        return commentResultAssembler.assemble(comments, repliesByParentId, likes)
    }

    private fun loadLikes(viewerId: Long?, ids: List<Long>, source: CommentTreeSource): CommentLikeStats {
        if (ids.isEmpty()) return CommentLikeStats.NONE
        val liked = viewerId?.let { source.findLikedIds(it, ids) } ?: emptySet()
        return CommentLikeStats(source.countLikes(ids), liked)
    }

    private fun CommentSnapshot.isWrittenByAny(memberIds: Set<Long>): Boolean =
        memberId != null && memberId in memberIds
}
