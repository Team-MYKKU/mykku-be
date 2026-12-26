package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.entity.FanNote
import com.example.mykku.fannote.domain.vo.FanNoteId
import org.springframework.dao.InvalidDataAccessApiUsageException
import org.springframework.data.core.PropertyPath
import org.springframework.data.core.PropertyReferenceException
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.repository.query.QueryUtils
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime

@Component
class FanNoteRepositoryAdapter(
    private val fanNoteJpaRepository: FanNoteJpaRepository,
    private val clock: Clock
) : FanNoteRepository {

    override fun save(fanNote: FanNote): FanNote {
        if (fanNote.id.value == 0L) {
            return fanNoteJpaRepository.save(FanNoteJpaEntity.fromDomain(fanNote)).toDomain()
        }
        val jpaEntity = fanNoteJpaRepository.findByIdOrNull(fanNote.id.value)
            ?: throw IllegalStateException("수정할 덕질노트 행이 없습니다: ${fanNote.id.value}")
        jpaEntity.updateFromDomain(fanNote)
        return fanNoteJpaRepository.save(jpaEntity).toDomain()
    }

    override fun findById(id: FanNoteId): FanNote? {
        return fanNoteJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findAll(pageable: Pageable, scope: ViewerScope): Page<FanNote> {
        val applicable = withApplicableSort(pageable)
        val page = fanNoteJpaRepository.findAll(applicable)
        if (scope == ViewerScope.ADMIN || hasNothingHiddenFrom(scope, page)) return page.map { it.toDomain() }
        return fanNoteJpaRepository.findByVisibilityIn(scope.visibilities, applicable).map { it.toDomain() }
    }

    private fun hasNothingHiddenFrom(scope: ViewerScope, page: Page<FanNoteJpaEntity>): Boolean =
        page.content.all { scope.canSee(it.visibility) } &&
            !fanNoteJpaRepository.existsByVisibilityNotIn(scope.visibilities)

    override fun existsById(id: FanNoteId): Boolean {
        return fanNoteJpaRepository.existsById(id.value)
    }

    override fun deleteById(id: FanNoteId) {
        fanNoteJpaRepository.deleteById(id.value)
    }

    override fun updateVisibility(id: FanNoteId, visibility: ContentVisibility): Boolean {
        return fanNoteJpaRepository.updateVisibility(id.value, visibility.name, LocalDateTime.now(clock)) == 1
    }

    private fun withApplicableSort(pageable: Pageable): Pageable {
        if (pageable.sort.all(::isApplicable)) return pageable
        return PageRequest.of(pageable.pageNumber, pageable.pageSize, ADMIN_LIST_DEFAULT_SORT)
    }

    private fun isApplicable(order: Sort.Order): Boolean = try {
        QueryUtils.checkSortExpression(order)
        !PropertyPath.from(order.property, FanNoteJpaEntity::class.java).hasNext()
    } catch (e: InvalidDataAccessApiUsageException) {
        false
    } catch (e: PropertyReferenceException) {
        false
    } catch (e: IllegalStateException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    private companion object {
        val ADMIN_LIST_DEFAULT_SORT: Sort = Sort.by(Sort.Direction.DESC, "createdAt")
    }
}
