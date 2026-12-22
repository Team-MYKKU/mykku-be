package com.example.mykku.contest.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import com.example.mykku.contest.domain.vo.ContestStatusType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDateTime

interface ContestRepository {
    fun save(contest: Contest): Contest
    fun findById(id: ContestId): Contest?
    fun findByIdForUpdate(id: ContestId): Contest?
    fun findByStatusAndVisibilityInOrderByIdAsc(
        status: ContestStatusType,
        visibilities: Set<ContentVisibility>
    ): List<Contest>
    fun findByStatusAndExpiredAtAfterAndVisibilityIn(
        status: ContestStatusType,
        dateTime: LocalDateTime,
        visibilities: Set<ContentVisibility>
    ): List<Contest>
    fun findAllByIds(ids: List<ContestId>): List<Contest>
    fun findWithPagination(
        filter: ContestListFilter,
        sortType: ContestSortType,
        pageable: Pageable,
        currentTime: LocalDateTime,
        scope: ViewerScope
    ): Page<Contest>
    fun updateVisibility(id: ContestId, visibility: ContentVisibility): Boolean
    fun deleteById(id: ContestId)
}
