package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.board.adapter.output.persistence.repository.BoardJpaRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.adapter.output.persistence.entity.LikeBoardJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeBoardJpaRepository
import com.example.mykku.like.application.port.output.LikeBoardRepository
import com.example.mykku.like.application.port.output.LikedBoard
import com.example.mykku.like.domain.entity.LikeBoardEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.exception.MemberException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class LikeBoardRepositoryAdapter(
    private val likeBoardJpaRepository: LikeBoardJpaRepository,
    private val memberJpaRepository: MemberJpaRepository,
    private val boardJpaRepository: BoardJpaRepository
) : LikeBoardRepository {

    override fun save(likeBoard: LikeBoardEntity): LikeBoardEntity {
        val member = memberJpaRepository.findByIdOrNull(likeBoard.memberPk)
            ?: throw MemberException.memberNotFound()
        // 게시판 존재는 LikeBoardUseCaseImpl이 같은 트랜잭션에서 먼저 읽어 확인한다
        val board = boardJpaRepository.getReferenceById(likeBoard.boardId)

        val jpaEntity = LikeBoardJpaEntity.fromDomain(likeBoard, member, board)
        return likeBoardJpaRepository.save(jpaEntity).toDomain()
    }

    override fun existsByMemberIdAndBoardId(memberPk: Long, boardId: Long): Boolean {
        return likeBoardJpaRepository.existsByMemberIdAndBoardId(memberPk, boardId)
    }

    override fun deleteByMemberIdAndBoardId(memberPk: Long, boardId: Long): Int {
        return likeBoardJpaRepository.bulkDeleteByMemberIdAndBoardId(memberPk, boardId)
    }

    override fun findAllByMemberPkExcludingBoards(
        memberPk: Long,
        excludedBoardIds: Set<BoardId>,
        pageable: Pageable
    ): Page<LikedBoard> {
        return findLikes(memberPk, excludedBoardIds, pageable)
            .map { jpaEntity ->
                LikedBoard(
                    id = requirePersistedId(jpaEntity.id, "LikeBoardJpaEntity"),
                    title = jpaEntity.board.title,
                    logo = jpaEntity.board.logo
                )
            }
    }

    private fun findLikes(
        memberPk: Long,
        excludedBoardIds: Set<BoardId>,
        pageable: Pageable
    ): Page<LikeBoardJpaEntity> {
        if (excludedBoardIds.isEmpty()) return likeBoardJpaRepository.findAllByMemberId(memberPk, pageable)
        val boardIds = excludedBoardIds.map { it.value }
        return likeBoardJpaRepository.findAllByMemberIdAndBoardIdNotIn(memberPk, boardIds, pageable)
    }
}
