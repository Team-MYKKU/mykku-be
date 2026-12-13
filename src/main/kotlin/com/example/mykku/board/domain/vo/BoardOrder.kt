package com.example.mykku.board.domain.vo

import com.example.mykku.board.exception.BoardOrderMismatchException

class BoardOrder private constructor(val positions: Map<BoardId, Int>) {

    fun positionOf(boardId: BoardId): Int = positions.getValue(boardId)

    companion object {
        fun of(requestedIds: List<Long>, existingIds: Collection<Long>): BoardOrder {
            val requested = requestedIds.toSet()
            val existing = existingIds.toSet()
            val duplicated = requestedIds.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            val missing = existing - requested
            val unknown = requested - existing
            if (duplicated.isNotEmpty() || missing.isNotEmpty() || unknown.isNotEmpty()) {
                throw BoardOrderMismatchException(missing.sorted(), duplicated.sorted(), unknown.sorted())
            }
            return BoardOrder(requestedIds.withIndex().associate { (index, id) -> BoardId.of(id) to index + 1 })
        }
    }
}
