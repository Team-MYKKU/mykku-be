package com.example.mykku.like.adapter.output.persistence.repository

import com.example.mykku.like.adapter.output.persistence.entity.LikeBoardJpaEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface LikeBoardJpaRepository : JpaRepository<LikeBoardJpaEntity, Long> {
    @EntityGraph(attributePaths = ["member", "board"])
    fun findAllByMemberId(memberId: Long, pageable: Pageable): Page<LikeBoardJpaEntity>

    @EntityGraph(attributePaths = ["member", "board"])
    fun findAllByMemberIdAndBoardIdNotIn(
        memberId: Long,
        boardIds: Collection<Long>,
        pageable: Pageable
    ): Page<LikeBoardJpaEntity>

    fun existsByMemberIdAndBoardId(memberId: Long, boardId: Long): Boolean

    @Modifying
    @Query(
        value = "DELETE /*+ INDEX(like_board unique_like_board) */ FROM like_board " +
            "WHERE member_id = :memberId AND board_id = :boardId",
        nativeQuery = true
    )
    fun bulkDeleteByMemberIdAndBoardId(@Param("memberId") memberId: Long, @Param("boardId") boardId: Long): Int
}
