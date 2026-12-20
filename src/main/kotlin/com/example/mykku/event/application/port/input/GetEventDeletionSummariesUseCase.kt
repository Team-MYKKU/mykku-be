package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventDeletionSummaryResult
import com.example.mykku.event.application.dto.GetEventDeletionSummariesQuery

interface GetEventDeletionSummariesUseCase {
    fun execute(query: GetEventDeletionSummariesQuery): Map<Long, EventDeletionSummaryResult>
}
