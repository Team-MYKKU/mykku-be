package com.example.mykku.fannote.application.port.input

import com.example.mykku.fannote.application.dto.ChangeFanNoteVisibilityCommand
import com.example.mykku.fannote.application.dto.FanNoteVisibilityResult

interface ChangeFanNoteVisibilityUseCase {
    fun execute(command: ChangeFanNoteVisibilityCommand): FanNoteVisibilityResult
}
