package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.AdminNoticeListResult
import com.example.mykku.notice.application.dto.ListAdminNoticesQuery

interface ListAdminNoticesUseCase {
    fun execute(query: ListAdminNoticesQuery): AdminNoticeListResult
}
