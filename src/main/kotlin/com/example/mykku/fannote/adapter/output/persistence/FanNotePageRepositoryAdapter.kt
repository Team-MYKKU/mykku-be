package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.fannote.adapter.output.persistence.entity.FanNotePageJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNotePageJpaRepository
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.domain.entity.FanNotePage
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.exception.FanNoteException
import org.springframework.stereotype.Component

@Component
class FanNotePageRepositoryAdapter(
    private val fanNotePageJpaRepository: FanNotePageJpaRepository,
    private val fanNoteJpaRepository: FanNoteJpaRepository
) : FanNotePageRepository {

    override fun saveAll(pages: List<FanNotePage>): List<FanNotePage> {
        if (pages.isEmpty()) return emptyList()

        val fanNoteId = pages.first().fanNoteId
        require(pages.all { it.fanNoteId == fanNoteId }) { "Pages must belong to one fan note: $fanNoteId" }
        val fanNoteJpaEntity = fanNoteJpaRepository.findById(fanNoteId)
            .orElseThrow { FanNoteException.fanNoteNotFound() }

        val jpaEntities = pages.map { page ->
            FanNotePageJpaEntity.fromDomain(page, fanNoteJpaEntity)
        }

        return fanNotePageJpaRepository.saveAll(jpaEntities)
            .map { it.toDomain() }
    }

    override fun findByFanNoteIdOrderByPageNumber(fanNoteId: FanNoteId): List<FanNotePage> {
        return fanNotePageJpaRepository.findByFanNoteIdOrderByPageNumber(fanNoteId.value)
            .map { it.toDomain() }
    }

    override fun deleteByFanNoteId(fanNoteId: FanNoteId) {
        fanNotePageJpaRepository.deleteByFanNoteId(fanNoteId.value)
    }
}
