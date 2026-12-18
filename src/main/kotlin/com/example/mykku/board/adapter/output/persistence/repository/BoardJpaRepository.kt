package com.example.mykku.board.adapter.output.persistence.repository

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface BoardJpaRepository : JpaRepository<BoardJpaEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BoardJpaEntity b WHERE b.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): BoardJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT b FROM BoardJpaEntity b ORDER BY b.displayOrder ASC, b.id ASC")
    fun findAllForShare(): List<BoardJpaEntity>

    @Query("SELECT MAX(b.displayOrder) FROM BoardJpaEntity b")
    fun findMaxDisplayOrder(): Int?

    @Modifying(clearAutomatically = true)
    @Query(value = "UPDATE board SET display_order = :displayOrder WHERE id = :boardId", nativeQuery = true)
    fun updateDisplayOrder(@Param("boardId") boardId: Long, @Param("displayOrder") displayOrder: Int): Int

    @Modifying
    @Query(value = "UPDATE board SET pinned_feed_id = :feedId WHERE id = :boardId", nativeQuery = true)
    fun updatePinnedFeedId(@Param("boardId") boardId: Long, @Param("feedId") feedId: Long?): Int

    @Modifying
    @Query(value = "UPDATE board SET pinned_feed_id = NULL WHERE pinned_feed_id = :feedId", nativeQuery = true)
    fun clearPinnedFeedId(@Param("feedId") feedId: Long): Int
}
