package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventDetailResult
import com.example.mykku.event.application.dto.GetEventQuery

interface GetEventUseCase {
    fun execute(query: GetEventQuery): EventDetailResult
}
