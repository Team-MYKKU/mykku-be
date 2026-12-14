package com.example.mykku.event.adapter.output.persistence.repository

import com.example.mykku.event.adapter.output.persistence.entity.EventImageJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface EventImageJpaRepository : JpaRepository<EventImageJpaEntity, Long> {
    fun findByEvent_IdIn(eventIds: List<Long>): List<EventImageJpaEntity>
    fun deleteAllByEvent_Id(eventId: Long)
}
