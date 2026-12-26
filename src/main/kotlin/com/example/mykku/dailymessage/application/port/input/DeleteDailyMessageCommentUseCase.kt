package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.dailymessage.application.dto.DeleteDailyMessageCommentCommand

interface DeleteDailyMessageCommentUseCase {
    fun execute(command: DeleteDailyMessageCommentCommand)
}
