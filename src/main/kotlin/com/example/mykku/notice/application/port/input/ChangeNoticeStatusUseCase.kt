package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.application.dto.ChangeNoticeStatusCommand

interface ChangeNoticeStatusUseCase {
    fun execute(command: ChangeNoticeStatusCommand): AdminNoticeResult
}
