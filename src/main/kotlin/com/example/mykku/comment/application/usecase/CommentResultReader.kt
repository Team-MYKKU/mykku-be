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
        viewerPk: Long?,
        hiddenMemberPks: Set<Long>,
        source: CommentTreeSource
    ): List<CommentResult> =
        read(comments.filterNot { it.isWrittenByAny(hiddenMemberPks) }, viewerPk, hiddenMemberPks, source)

    fun readOne(
        comment: CommentSnapshot,
        viewerPk: Long?,
        hiddenMemberPks: Set<Long>,
        source: CommentTreeSource
    ): CommentResult = read(listOf(comment), viewerPk, hiddenMemberPks, source).single()

    private fun read(
        comments: List<CommentSnapshot>,
        viewerPk: Long?,
        hiddenMemberPks: Set<Long>,
        source: CommentTreeSource
    ): List<CommentResult> {
        val parentIds = comments.filter { it.parentId == null }.map { it.id }
        val replies = source.findReplies(parentIds).filterNot { it.isWrittenByAny(hiddenMemberPks) }
        val likes = loadLikes(viewerPk, (comments + replies).map { it.id }, source)
        val repliesByParentId = replies.groupBy { checkNotNull(it.parentId) }
        return commentResultAssembler.assemble(comments, repliesByParentId, likes)
    }

    private fun loadLikes(viewerPk: Long?, ids: List<Long>, source: CommentTreeSource): CommentLikeStats {
        if (ids.isEmpty()) return CommentLikeStats.NONE
        val liked = viewerPk?.let { source.findLikedIds(it, ids) } ?: emptySet()
        return CommentLikeStats(source.countLikes(ids), liked)
    }

    private fun CommentSnapshot.isWrittenByAny(memberPks: Set<Long>): Boolean =
        memberPk != null && memberPk in memberPks
}
