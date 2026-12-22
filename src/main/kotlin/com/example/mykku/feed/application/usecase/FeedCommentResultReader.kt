package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.comment.application.usecase.CommentResultReader
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.port.output.FeedBlockFilterPort
import com.example.mykku.feed.domain.entity.FeedComment
import org.springframework.stereotype.Component

@Component
class FeedCommentResultReader(
    private val commentResultReader: CommentResultReader,
    private val feedCommentTreeSource: FeedCommentTreeSource,
    private val feedBlockFilterPort: FeedBlockFilterPort,
    private val boardRepository: BoardRepository
) {
    fun readAll(
        comments: List<FeedComment>,
        viewerPk: Long?,
        hiddenMemberPks: Set<Long>,
        hiddenBoardIds: Set<BoardId>
    ): List<CommentResult> {
        val source = feedCommentTreeSource.hidingCrossFeedReplies(comments) { hiddenBoardIds }
        return commentResultReader.readAll(comments.map { it.toSnapshot() }, viewerPk, hiddenMemberPks, source)
    }

    fun readOne(comment: FeedComment, viewerPk: Long?, scope: ViewerScope): CommentResult {
        val hiddenMemberPks = feedBlockFilterPort.getHiddenMemberIds(viewerPk)
        val source = feedCommentTreeSource.hidingCrossFeedReplies(listOf(comment)) {
            boardRepository.findIdsHiddenFrom(scope.visibilities)
        }
        return commentResultReader.readOne(comment.toSnapshot(), viewerPk, hiddenMemberPks, source)
    }
}
