package com.example.mykku.fannote.adapter.output.persistence.repository

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface FanNoteJpaRepository : JpaRepository<FanNoteJpaEntity, Long> {

    fun findByVisibilityIn(visibilities: Set<ContentVisibility>, pageable: Pageable): Page<FanNoteJpaEntity>

    fun existsByVisibilityNotIn(visibilities: Set<ContentVisibility>): Boolean

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE fan_note SET visibility = :visibility, updated_at = :now WHERE id = :id",
        nativeQuery = true
    )
    fun updateVisibility(
        @Param("id") id: Long,
        @Param("visibility") visibility: String,
        @Param("now") now: LocalDateTime
    ): Int
}
