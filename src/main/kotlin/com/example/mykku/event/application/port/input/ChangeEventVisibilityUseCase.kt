package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.ChangeEventVisibilityCommand
import com.example.mykku.event.application.dto.EventVisibilityResult

interface ChangeEventVisibilityUseCase {
    fun execute(command: ChangeEventVisibilityCommand): EventVisibilityResult
}
