package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface BoardJpaRepository : JpaRepository<BoardJpaEntity, Long> {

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
