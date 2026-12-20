package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.comment.application.dto.CommentPageResult
import com.example.mykku.dailymessage.application.port.input.GetDailyMessageCommentsUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageBlockFilterPort
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetDailyMessageCommentsUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository,
    private val dailyMessageCommentRepository: DailyMessageCommentRepository,
    private val dailyMessageCommentResultReader: DailyMessageCommentResultReader,
    private val dailyMessageBlockFilterPort: DailyMessageBlockFilterPort
) : GetDailyMessageCommentsUseCase {

    override fun execute(dailyMessageId: Long, memberPk: Long?, pageable: Pageable): CommentPageResult {
        val id = DailyMessageId.of(dailyMessageId)
        dailyMessageRepository.findById(id)
            ?: throw DailyMessageException.dailyMessageNotFound()

        val hiddenMemberPks = dailyMessageBlockFilterPort.getHiddenMemberIds(memberPk)
        val page = dailyMessageCommentRepository
            .findByDailyMessageIdAndParentCommentIsNull(id, hiddenMemberPks, pageable)
        val comments = dailyMessageCommentResultReader.readAll(page.content, memberPk, hiddenMemberPks)
        return CommentPageResult.of(page, comments)
    }
}
