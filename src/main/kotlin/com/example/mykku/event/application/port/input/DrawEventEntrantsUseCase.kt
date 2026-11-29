package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.DrawEventEntrantsQuery
import com.example.mykku.event.application.dto.DrawEventEntrantsResult

interface DrawEventEntrantsUseCase {
    fun execute(query: DrawEventEntrantsQuery): DrawEventEntrantsResult
}
