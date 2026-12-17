package com.example.mykku.notice.application.port.input

import com.example.mykku.notice.application.dto.ListVisibleNoticesQuery
import com.example.mykku.notice.application.dto.PagedNoticesResult

interface ListVisibleNoticesUseCase {
    fun execute(query: ListVisibleNoticesQuery): PagedNoticesResult
}
