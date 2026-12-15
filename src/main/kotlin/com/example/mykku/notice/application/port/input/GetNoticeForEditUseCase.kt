package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.AdminNoticeResult

interface GetNoticeForEditUseCase {
    fun execute(noticeId: Long): AdminNoticeResult
}
