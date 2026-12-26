package com.example.mykku.feed.adapter.output.persistence.repository

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.adapter.persistence.IdCountRow
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.adapter.output.persistence.FeedOwnerRow
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface FeedJpaRepository : JpaRepository<FeedJpaEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM FeedJpaEntity f WHERE f.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): FeedJpaEntity?

    @Query(value = "SELECT id AS id, member_id AS memberId FROM feed WHERE id = :id", nativeQuery = true)
    fun findOwnerById(@Param("id") id: Long): FeedOwnerRow?

    @Query("SELECT b.visibility FROM FeedJpaEntity f LEFT JOIN f.board b WHERE f.id = :feedId")
    fun findBoardVisibilityByFeedId(@Param("feedId") feedId: Long): ContentVisibility?

    @Query("""
        SELECT f FROM FeedJpaEntity f
        WHERE f.board = :board
        ORDER BY f.createdAt DESC, f.id ASC
    """)
    fun findAllByBoardOrderByCreatedAtDesc(
        @Param("board") board: BoardJpaEntity,
        pageable: Pageable
    ): Page<FeedJpaEntity>

    fun findAllByIdIn(ids: List<Long>): List<FeedJpaEntity>

    @Query("SELECT f.id FROM FeedJpaEntity f WHERE f.board.id = :boardId ORDER BY f.id")
    fun findIdsByBoardIdOrderByIdAsc(@Param("boardId") boardId: Long): List<Long>

    @Query("""
        SELECT f.board.id AS entityId, COUNT(f) AS countValue
        FROM FeedJpaEntity f
        WHERE f.board.id IN :boardIds
        GROUP BY f.board.id
    """)
    fun countGroupedByBoardIdIn(@Param("boardIds") boardIds: List<Long>): List<IdCountRow>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE feed SET board_id = :toBoardId WHERE board_id = :fromBoardId",
        nativeQuery = true
    )
    fun moveAllToBoard(@Param("fromBoardId") fromBoardId: Long, @Param("toBoardId") toBoardId: Long): Int

    @Query("""
        SELECT f FROM FeedJpaEntity f
        WHERE f.member.id = :memberId
        ORDER BY f.createdAt DESC
    """)
    fun findAllByMemberIdOrderByCreatedAtDesc(
        @Param("memberId") memberId: Long,
        pageable: Pageable
    ): Page<FeedJpaEntity>

    @Query("""
        SELECT f FROM FeedJpaEntity f
        WHERE f.member.id = :memberId
        AND f.board.id NOT IN :boardIds
        ORDER BY f.createdAt DESC
    """)
    fun findAllByMemberIdAndBoardIdNotInOrderByCreatedAtDesc(
        @Param("memberId") memberId: Long,
        @Param("boardIds") boardIds: List<Long>,
        pageable: Pageable
    ): Page<FeedJpaEntity>

    @Query("SELECT f.id FROM FeedJpaEntity f WHERE f.id IN :feedIds AND f.board.id IN :boardIds")
    fun findIdsByIdInAndBoardIdIn(
        @Param("feedIds") feedIds: List<Long>,
        @Param("boardIds") boardIds: List<Long>
    ): List<Long>

    @Query("""
        SELECT f FROM FeedJpaEntity f
        WHERE f.board = :board
        AND f.createdAt >= :since
        ORDER BY (SELECT COUNT(l) FROM LikeFeedJpaEntity l WHERE l.feed = f) DESC, f.createdAt DESC
    """)
    fun findPopularFeedsByBoardSince(
        @Param("board") board: BoardJpaEntity,
        @Param("since") since: LocalDateTime,
        pageable: Pageable
    ): List<FeedJpaEntity>
}
