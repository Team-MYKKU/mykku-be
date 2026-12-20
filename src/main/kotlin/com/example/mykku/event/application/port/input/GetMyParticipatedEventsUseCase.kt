package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.GetMyParticipatedEventsQuery
import com.example.mykku.event.application.dto.PagedMyParticipatedEventsResult

interface GetMyParticipatedEventsUseCase {
    fun execute(query: GetMyParticipatedEventsQuery): PagedMyParticipatedEventsResult
}
