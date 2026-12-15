package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.port.input.GetNoticeForEditUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.exception.NoticeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetNoticeForEditUseCaseImpl(
    private val noticeRepository: NoticeRepository
) : GetNoticeForEditUseCase {

    @Transactional(readOnly = true)
    override fun execute(noticeId: Long): AdminNoticeResult {
        val notice = noticeRepository.findById(NoticeId.of(noticeId)) ?: throw NoticeException.noticeNotFound()
        return AdminNoticeResult.from(notice)
    }
}
