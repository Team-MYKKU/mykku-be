package com.example.mykku.board.application.port.output

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId

interface BoardRepository {
    fun save(board: Board): Board
    fun findById(id: BoardId): Board?
    fun findByIdForUpdate(id: BoardId): Board?
    fun findByIds(ids: List<BoardId>): List<Board>
    fun findAll(): List<Board>
    fun findAllCurrent(): List<Board>
    fun maxDisplayOrder(): Int
    fun updateDisplayOrders(positions: Map<BoardId, Int>)
    fun updatePinnedFeed(id: BoardId, feedId: Long?)
    fun clearPinnedFeed(feedId: Long)
    fun delete(board: Board)
    fun existsById(id: BoardId): Boolean
}
