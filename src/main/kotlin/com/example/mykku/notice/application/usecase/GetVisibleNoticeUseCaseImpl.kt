package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.NoticeDetailResult
import com.example.mykku.notice.application.port.input.GetVisibleNoticeUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.exception.NoticeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class GetVisibleNoticeUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : GetVisibleNoticeUseCase {

    @Transactional(readOnly = true)
    override fun execute(noticeId: Long): NoticeDetailResult {
        val now = NoticeTime.now(clock)
        val notice = noticeRepository.findVisibleById(NoticeId.of(noticeId), now)
            ?: throw NoticeException.noticeNotFound()
        return NoticeDetailResult.from(notice)
    }
}
