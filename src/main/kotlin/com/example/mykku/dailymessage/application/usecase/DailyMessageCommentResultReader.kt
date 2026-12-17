package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.comment.application.usecase.CommentResultReader
import com.example.mykku.dailymessage.application.port.output.DailyMessageBlockFilterPort
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import org.springframework.stereotype.Component

@Component
class DailyMessageCommentResultReader(
    private val commentResultReader: CommentResultReader,
    private val dailyMessageCommentTreeSource: DailyMessageCommentTreeSource,
    private val dailyMessageBlockFilterPort: DailyMessageBlockFilterPort
) {
    fun readAll(
        comments: List<DailyMessageComment>,
        viewerId: Long?,
        hiddenMemberIds: Set<Long>
    ): List<CommentResult> = commentResultReader.readAll(
        comments.map { it.toSnapshot() },
        viewerId,
        hiddenMemberIds,
        dailyMessageCommentTreeSource
    )

    fun readOne(comment: DailyMessageComment, viewerId: Long?): CommentResult {
        val hiddenMemberIds = dailyMessageBlockFilterPort.getHiddenMemberIds(viewerId)
        return commentResultReader.readOne(
            comment.toSnapshot(),
            viewerId,
            hiddenMemberIds,
            dailyMessageCommentTreeSource
        )
    }
}
