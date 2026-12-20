package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.GetVisibleNoticeQuery
import com.example.mykku.notice.application.dto.NoticeDetailResult

interface GetVisibleNoticeUseCase {
    fun execute(query: GetVisibleNoticeQuery): NoticeDetailResult
}
