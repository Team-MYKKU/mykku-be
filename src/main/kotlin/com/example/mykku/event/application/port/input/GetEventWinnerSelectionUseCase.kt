package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventWinnerSelectionResult
import com.example.mykku.event.application.dto.GetEventWinnerSelectionQuery

interface GetEventWinnerSelectionUseCase {
    fun execute(query: GetEventWinnerSelectionQuery): EventWinnerSelectionResult
}
