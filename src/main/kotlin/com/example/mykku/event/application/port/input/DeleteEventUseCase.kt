package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.DeleteEventCommand

interface DeleteEventUseCase {
    fun execute(command: DeleteEventCommand)
}
