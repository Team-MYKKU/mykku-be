package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.ChangeNoticeStatusCommand
import com.example.mykku.notice.application.port.input.ChangeNoticeStatusUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class ChangeNoticeStatusUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : ChangeNoticeStatusUseCase {

    @Transactional
    override fun execute(command: ChangeNoticeStatusCommand): AdminNoticeResult {
        val id = NoticeId.of(command.noticeId)
        val now = NoticeTime.now(clock)
        if (change(id, command.status, now) == 0) throw NoticeException.noticeNotFound()
        return AdminNoticeResult.from(noticeRepository.findById(id) ?: throw NoticeException.noticeNotFound())
    }

    private fun change(id: NoticeId, status: NoticeStatus, now: LocalDateTime): Int = when (status) {
        NoticeStatus.PUBLISHED -> noticeRepository.publish(id, now)
        NoticeStatus.DRAFT -> noticeRepository.unpublish(id, now)
        NoticeStatus.TESTER_ONLY -> noticeRepository.shareWithTesters(id, now)
    }
}
