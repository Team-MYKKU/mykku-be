package com.example.mykku.like.application.port.output

import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.like.domain.entity.LikeBoardEntity
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface LikeBoardRepository {
    fun save(likeBoard: LikeBoardEntity): LikeBoardEntity
    fun existsByMemberIdAndBoardId(memberPk: Long, boardId: Long): Boolean
    fun deleteByMemberIdAndBoardId(memberPk: Long, boardId: Long): Int
    fun findAllByMemberPkExcludingBoards(
        memberPk: Long,
        excludedBoardIds: Set<BoardId>,
        pageable: Pageable
    ): Page<LikedBoard>
}
