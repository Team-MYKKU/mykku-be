package com.example.mykku.notice.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.notice.application.dto.GetVisibleNoticeQuery
import com.example.mykku.notice.application.dto.NoticeDetailResult
import com.example.mykku.notice.application.port.input.GetVisibleNoticeUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.exception.NoticeException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetVisibleNoticeUseCaseImpl(
    private val clock: Clock,
    private val noticeRepository: NoticeRepository
) : GetVisibleNoticeUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetVisibleNoticeQuery): NoticeDetailResult {
        val scope = query.scope.requireViewer()
        val now = NoticeTime.now(clock)
        val notice = findVisible(NoticeId.of(query.noticeId), scope, now) ?: throw NoticeException.noticeNotFound()
        return NoticeDetailResult.from(notice)
    }

    private fun findVisible(id: NoticeId, scope: ViewerScope, now: LocalDateTime): Notice? = when (scope) {
        ViewerScope.TESTER -> noticeRepository.findVisibleToTestersById(id, now)
        else -> noticeRepository.findVisibleById(id, now)
    }
}
