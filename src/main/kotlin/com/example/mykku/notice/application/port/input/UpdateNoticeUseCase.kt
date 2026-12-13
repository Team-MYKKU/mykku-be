package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.UpdateNoticeCommand

interface UpdateNoticeUseCase {
    fun execute(command: UpdateNoticeCommand): AdminNoticeResult
}
