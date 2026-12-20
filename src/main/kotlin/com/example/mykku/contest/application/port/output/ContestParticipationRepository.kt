package com.example.mykku.contest.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface ContestParticipationRepository {
    fun save(participation: ContestParticipation): ContestParticipation
    fun findById(id: ContestParticipationId): ContestParticipation?
    fun findAllByIdIn(ids: List<ContestParticipationId>): List<ContestParticipation>
    /** 콘테스트가 없으면 빈 페이지다. 콘테스트 존재 확인(CN001)은 호출하는 UseCase가 먼저 한다. */
    fun findByContestId(contestId: ContestId, pageable: Pageable): Page<ContestParticipation>
    fun findByFeedId(feedId: Long): List<ContestParticipation>
    fun findContestsByMemberIdAndVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<Contest>
    fun existsByMemberIdAndContestIdAndFeedId(memberPk: Long, contestId: ContestId, feedId: Long): Boolean
    fun deleteAllByIds(ids: List<ContestParticipationId>)
    fun countByContestIds(contestIds: List<ContestId>): Map<Long, Int>
}
