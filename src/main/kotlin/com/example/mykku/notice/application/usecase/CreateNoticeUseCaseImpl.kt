package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.CreateNoticeCommand
import com.example.mykku.notice.application.port.input.CreateNoticeUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.entity.Notice
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class CreateNoticeUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : CreateNoticeUseCase {

    @Transactional
    override fun execute(command: CreateNoticeCommand): AdminNoticeResult {
        val now = NoticeTime.now(clock)
        val notice = Notice.create(command.title, command.content, command.isPinned, command.status, now)
        return AdminNoticeResult.from(noticeRepository.save(notice))
    }
}
