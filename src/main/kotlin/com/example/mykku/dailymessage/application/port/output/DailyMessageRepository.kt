package com.example.mykku.dailymessage.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDate

interface DailyMessageRepository {
    fun save(dailyMessage: DailyMessage): DailyMessage
    fun findById(id: DailyMessageId): DailyMessage?
    fun findByDateBeforeOrEqual(date: LocalDate, scope: ViewerScope, pageable: Pageable): Page<DailyMessage>
    fun findAll(pageable: Pageable): Page<DailyMessage>
    fun deleteById(id: DailyMessageId)
    fun findAllByDate(date: LocalDate): List<DailyMessage>
    fun updateVisibility(id: DailyMessageId, visibility: ContentVisibility): Boolean
    fun lockDate(date: LocalDate)
}
