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
        viewerPk: Long?,
        hiddenMemberPks: Set<Long>
    ): List<CommentResult> = commentResultReader.readAll(
        comments.map { it.toSnapshot() },
        viewerPk,
        hiddenMemberPks,
        dailyMessageCommentTreeSource
    )

    fun readOne(comment: DailyMessageComment, viewerPk: Long?): CommentResult {
        val hiddenMemberPks = dailyMessageBlockFilterPort.getHiddenMemberIds(viewerPk)
        return commentResultReader.readOne(
            comment.toSnapshot(),
            viewerPk,
            hiddenMemberPks,
            dailyMessageCommentTreeSource
        )
    }
}
