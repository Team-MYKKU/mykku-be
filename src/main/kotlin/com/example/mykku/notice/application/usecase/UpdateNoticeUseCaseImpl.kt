package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.UpdateNoticeCommand
import com.example.mykku.notice.application.port.input.UpdateNoticeUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.exception.NoticeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class UpdateNoticeUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : UpdateNoticeUseCase {

    @Transactional
    override fun execute(command: UpdateNoticeCommand): AdminNoticeResult {
        val id = NoticeId.of(command.noticeId)
        val now = NoticeTime.now(clock)
        val updated = noticeRepository.updateContent(id, command.title, command.content, command.isPinned, now)
        if (updated == 0) throw NoticeException.noticeNotFound()
        return AdminNoticeResult.from(noticeRepository.findById(id) ?: throw NoticeException.noticeNotFound())
    }
}
