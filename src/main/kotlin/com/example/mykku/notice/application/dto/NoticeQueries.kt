package com.example.mykku.notice.application.dto

import org.springframework.data.domain.Pageable

data class ListAdminNoticesQuery(
    val pageable: Pageable
)

data class ListVisibleNoticesQuery(
    val pageable: Pageable
)
