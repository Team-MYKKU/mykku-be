package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessageQuery

interface GetDailyMessageUseCase {
    fun execute(query: GetDailyMessageQuery): DailyMessageResult
}
