package com.example.mykku.dailymessage.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import org.springframework.data.domain.Pageable
import java.time.LocalDate

data class GetDailyMessagesQuery(
    val date: LocalDate,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetDailyMessageQuery(
    val id: Long,
    val memberPk: Long?,
    val scope: ViewerScope
)

data class GetDailyMessageCommentsQuery(
    val dailyMessageId: Long,
    val memberPk: Long?,
    val pageable: Pageable,
    val scope: ViewerScope
)
