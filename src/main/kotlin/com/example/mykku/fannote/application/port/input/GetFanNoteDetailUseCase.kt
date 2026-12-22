package com.example.mykku.fannote.application.port.input

import com.example.mykku.fannote.application.dto.FanNoteDetailResult
import com.example.mykku.fannote.application.dto.GetFanNoteDetailQuery

interface GetFanNoteDetailUseCase {
    fun execute(query: GetFanNoteDetailQuery): FanNoteDetailResult
}
