package com.example.mykku.notice.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import org.springframework.data.domain.Pageable

data class ListAdminNoticesQuery(
    val pageable: Pageable
)

data class ListVisibleNoticesQuery(
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetVisibleNoticeQuery(
    val noticeId: Long,
    val scope: ViewerScope
)
