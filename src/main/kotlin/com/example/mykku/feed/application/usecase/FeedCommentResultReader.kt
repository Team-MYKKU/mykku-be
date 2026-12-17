package com.example.mykku.feed.application.usecase

import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.comment.application.usecase.CommentResultReader
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.domain.entity.FeedComment
import org.springframework.stereotype.Component

@Component
class FeedCommentResultReader(
    private val commentResultReader: CommentResultReader,
    private val feedCommentTreeSource: FeedCommentTreeSource,
    private val feedBlockFilterPort: FeedBlockFilterPort
) {
    fun readAll(comments: List<FeedComment>, viewerId: Long?, hiddenMemberIds: Set<Long>): List<CommentResult> =
        commentResultReader.readAll(comments.map { it.toSnapshot() }, viewerId, hiddenMemberIds, feedCommentTreeSource)

    fun readOne(comment: FeedComment, viewerId: Long?): CommentResult {
        val hiddenMemberIds = feedBlockFilterPort.getHiddenMemberIds(viewerId)
        return commentResultReader.readOne(comment.toSnapshot(), viewerId, hiddenMemberIds, feedCommentTreeSource)
    }
}
