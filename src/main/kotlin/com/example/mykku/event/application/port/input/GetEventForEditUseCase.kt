package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventEditResult
import com.example.mykku.event.application.dto.GetEventForEditQuery

interface GetEventForEditUseCase {
    fun execute(query: GetEventForEditQuery): EventEditResult
}
