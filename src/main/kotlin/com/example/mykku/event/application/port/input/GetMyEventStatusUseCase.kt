package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.GetMyEventStatusQuery
import com.example.mykku.event.application.dto.MyEventStatusResult

interface GetMyEventStatusUseCase {
    fun execute(query: GetMyEventStatusQuery): MyEventStatusResult
}
