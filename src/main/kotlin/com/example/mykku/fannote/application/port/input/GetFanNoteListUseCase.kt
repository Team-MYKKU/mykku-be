package com.example.mykku.fannote.application.port.input

import com.example.mykku.fannote.application.dto.FanNoteListResult
import com.example.mykku.fannote.application.dto.GetFanNoteListQuery
import org.springframework.data.domain.Page

interface GetFanNoteListUseCase {
    fun execute(query: GetFanNoteListQuery): Page<FanNoteListResult>
}
