package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventWinnersResult
import com.example.mykku.event.application.dto.GetEventWinnersQuery

interface GetEventWinnersUseCase {
    fun execute(query: GetEventWinnersQuery): EventWinnersResult
}
