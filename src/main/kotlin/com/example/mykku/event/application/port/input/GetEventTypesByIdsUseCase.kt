package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.GetEventTypesByIdsQuery
import com.example.mykku.event.domain.vo.EventType

interface GetEventTypesByIdsUseCase {
    fun execute(query: GetEventTypesByIdsQuery): Map<Long, EventType>
}
