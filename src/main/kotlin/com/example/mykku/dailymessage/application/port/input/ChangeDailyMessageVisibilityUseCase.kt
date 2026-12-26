package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.dailymessage.application.dto.ChangeDailyMessageVisibilityCommand
import com.example.mykku.dailymessage.application.dto.DailyMessageVisibilityResult

interface ChangeDailyMessageVisibilityUseCase {
    fun execute(command: ChangeDailyMessageVisibilityCommand): DailyMessageVisibilityResult
}
