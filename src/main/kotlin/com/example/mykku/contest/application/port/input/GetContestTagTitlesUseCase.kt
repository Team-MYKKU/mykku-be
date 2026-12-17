package com.example.mykku.contest.application.port.input

interface GetContestTagTitlesUseCase {
    fun execute(titles: Collection<String>): Set<String>
}
