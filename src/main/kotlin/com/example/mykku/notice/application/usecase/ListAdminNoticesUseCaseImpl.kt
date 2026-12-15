package com.example.mykku.notice.application.usecase

import com.example.mykku.notice.application.dto.AdminNoticeListResult
import com.example.mykku.notice.application.dto.AdminNoticePageResult
import com.example.mykku.notice.application.dto.ListAdminNoticesQuery
import com.example.mykku.notice.application.port.input.ListAdminNoticesUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class ListAdminNoticesUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : ListAdminNoticesUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: ListAdminNoticesQuery): AdminNoticeListResult {
        val now = NoticeTime.now(clock)
        val notices = AdminNoticePageResult.of(noticeRepository.findAllForAdmin(query.pageable))
        return AdminNoticeListResult(notices, noticeRepository.countVisiblePinned(now))
    }
}
