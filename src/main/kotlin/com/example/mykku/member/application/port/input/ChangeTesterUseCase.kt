package com.example.mykku.member.application.port.input

import com.example.mykku.member.application.dto.ChangeTesterCommand
import com.example.mykku.member.application.dto.TesterResult

interface ChangeTesterUseCase {
    fun execute(command: ChangeTesterCommand): TesterResult
}
