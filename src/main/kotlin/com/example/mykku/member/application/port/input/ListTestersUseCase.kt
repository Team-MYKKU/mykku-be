package com.example.mykku.member.application.port.input

import com.example.mykku.member.application.dto.ListTestersQuery
import com.example.mykku.member.application.dto.TesterResult

interface ListTestersUseCase {
    fun execute(query: ListTestersQuery): List<TesterResult>
}
