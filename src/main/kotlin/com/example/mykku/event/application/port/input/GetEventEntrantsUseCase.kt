package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventEntrantsResult
import com.example.mykku.event.application.dto.GetEventEntrantsQuery

interface GetEventEntrantsUseCase {
    fun execute(query: GetEventEntrantsQuery): EventEntrantsResult
}
