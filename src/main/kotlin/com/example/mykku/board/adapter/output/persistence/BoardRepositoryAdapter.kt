package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.adapter.output.persistence.repository.BoardJpaRepository
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import org.springframework.data.domain.Sort
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import java.time.Clock
import java.time.LocalDateTime

@Repository
class BoardRepositoryAdapter(
    private val boardJpaRepository: BoardJpaRepository,
    private val clock: Clock
) : BoardRepository {

    override fun save(board: Board): Board {
        if (board.id.value == 0L) {
            return boardJpaRepository.save(BoardJpaEntity.fromDomain(board)).toDomain()
        }
        val entity = boardJpaRepository.findByIdOrNull(board.id.value)
            ?: throw IllegalStateException("수정할 게시판 행이 없습니다: ${board.id.value}")
        entity.updateFromDomain(board)
        return boardJpaRepository.save(entity).toDomain()
    }

    override fun findById(id: BoardId): Board? {
        return boardJpaRepository.findById(id.value).orElse(null)?.toDomain()
    }

    override fun findByIdForUpdate(id: BoardId): Board? {
        return boardJpaRepository.findByIdForUpdate(id.value)?.toDomain()
    }

    override fun findByIds(ids: List<BoardId>): List<Board> {
        if (ids.isEmpty()) return emptyList()
        return boardJpaRepository.findAllById(ids.map { it.value }).map { it.toDomain() }
    }

    override fun findAll(): List<Board> {
        return boardJpaRepository.findAll(DISPLAY_ORDER).map { it.toDomain() }
    }

    override fun findAllVisibleTo(scope: ViewerScope): List<Board> {
        val entities = when (scope) {
            ViewerScope.ADMIN -> boardJpaRepository.findAll(DISPLAY_ORDER)
            else -> boardJpaRepository.findAllByVisibilityIn(scope.visibilities)
        }
        return entities.map { it.toDomain() }
    }

    override fun findIdsHiddenFrom(visibleTo: Set<ContentVisibility>): Set<BoardId> {
        return boardJpaRepository.findIdsByVisibilityNotIn(visibleTo).mapTo(HashSet()) { BoardId.of(it) }
    }

    override fun findAllCurrent(): List<Board> {
        return boardJpaRepository.findAllForShare().map { it.toDomain() }
    }

    override fun maxDisplayOrder(): Int {
        return boardJpaRepository.findMaxDisplayOrder() ?: 0
    }

    override fun updateDisplayOrders(positions: Map<BoardId, Int>) {
        positions.entries.sortedBy { it.key.value }
            .forEach { (id, displayOrder) -> boardJpaRepository.updateDisplayOrder(id.value, displayOrder) }
    }

    override fun updatePinnedFeed(id: BoardId, feedId: Long?) {
        boardJpaRepository.updatePinnedFeedId(id.value, feedId)
    }

    override fun clearPinnedFeed(feedId: Long) {
        boardJpaRepository.clearPinnedFeedId(feedId)
    }

    override fun delete(board: Board) {
        boardJpaRepository.deleteById(board.id.value)
    }

    override fun existsById(id: BoardId): Boolean {
        return boardJpaRepository.existsById(id.value)
    }

    override fun updateVisibility(id: BoardId, visibility: ContentVisibility): Boolean {
        return boardJpaRepository.updateVisibility(id.value, visibility.name, LocalDateTime.now(clock)) == 1
    }

    private companion object {
        val DISPLAY_ORDER: Sort = Sort.by(Sort.Order.asc("displayOrder"), Sort.Order.asc("id"))
    }
}
