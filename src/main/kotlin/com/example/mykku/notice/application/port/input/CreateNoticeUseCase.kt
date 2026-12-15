package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.CreateNoticeCommand

interface CreateNoticeUseCase {
    fun execute(command: CreateNoticeCommand): AdminNoticeResult
}
