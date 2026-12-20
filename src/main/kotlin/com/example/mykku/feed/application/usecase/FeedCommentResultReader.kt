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
    fun readAll(comments: List<FeedComment>, viewerPk: Long?, hiddenMemberPks: Set<Long>): List<CommentResult> =
        commentResultReader.readAll(comments.map { it.toSnapshot() }, viewerPk, hiddenMemberPks, feedCommentTreeSource)

    fun readOne(comment: FeedComment, viewerPk: Long?): CommentResult {
        val hiddenMemberPks = feedBlockFilterPort.getHiddenMemberIds(viewerPk)
        return commentResultReader.readOne(comment.toSnapshot(), viewerPk, hiddenMemberPks, feedCommentTreeSource)
    }
}
