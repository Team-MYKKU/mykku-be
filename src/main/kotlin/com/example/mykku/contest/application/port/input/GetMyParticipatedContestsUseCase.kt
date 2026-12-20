package com.example.mykku.contest.application.port.input

import com.example.mykku.contest.application.dto.GetMyParticipatedContestsQuery
import com.example.mykku.contest.application.dto.PagedContestsResult

interface GetMyParticipatedContestsUseCase {
    fun execute(query: GetMyParticipatedContestsQuery): PagedContestsResult
}
