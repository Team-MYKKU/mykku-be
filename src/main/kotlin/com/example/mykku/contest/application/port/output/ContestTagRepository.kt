package com.example.mykku.contest.application.port.output

import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestId

interface ContestTagRepository {
    fun saveAll(contestTags: List<ContestTag>): List<ContestTag>
    fun findByContestIds(contestIds: List<ContestId>): List<ContestTag>
    fun findPublicContestTagTitlesIn(titles: Collection<String>): Set<String>
    fun deleteAllByContestId(contestId: ContestId)
}
