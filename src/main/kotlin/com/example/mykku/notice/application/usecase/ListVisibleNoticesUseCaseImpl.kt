package com.example.mykku.notice.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.notice.application.dto.ListVisibleNoticesQuery
import com.example.mykku.notice.application.dto.PagedNoticesResult
import com.example.mykku.notice.application.port.input.ListVisibleNoticesUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class ListVisibleNoticesUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : ListVisibleNoticesUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: ListVisibleNoticesQuery): PagedNoticesResult {
        val scope = query.scope.requireViewer()
        val now = NoticeTime.now(clock)
        val page = when (scope) {
            ViewerScope.TESTER -> noticeRepository.findVisibleToTesters(now, query.pageable)
            else -> noticeRepository.findVisible(now, query.pageable)
        }
        return PagedNoticesResult.of(page)
    }
}
