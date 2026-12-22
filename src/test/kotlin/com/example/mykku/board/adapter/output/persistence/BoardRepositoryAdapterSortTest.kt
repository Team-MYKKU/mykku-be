package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.board.adapter.output.persistence.repository.BoardJpaRepository
import org.junit.jupiter.api.DisplayName
import com.example.mykku.board.domain.vo.BoardId
import org.junit.jupiter.api.Test
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.Sort
import java.time.Clock

@DisplayName("BoardRepositoryAdapter 게시판 목록 정렬 단위 테스트")
class BoardRepositoryAdapterSortTest {

    private val boardJpaRepository: BoardJpaRepository = mock()
    private val adapter = BoardRepositoryAdapter(boardJpaRepository, Clock.systemDefaultZone())

    @Test
    @DisplayName("게시판 목록은 표시 순서 오름차순, 표시 순서가 같으면 id 오름차순으로 DB에 요청한다")
    fun `findAll은 display_order ASC, id ASC로 정렬한다`() {
        val expected = Sort.by(Sort.Order.asc("displayOrder"), Sort.Order.asc("id"))
        whenever(boardJpaRepository.findAll(expected)).thenReturn(emptyList())

        adapter.findAll()

        verify(boardJpaRepository).findAll(expected)
    }

    @Test
    @DisplayName("순서 저장 UPDATE는 요청한 순서와 상관없이 게시판 id 오름차순으로 돌아 잠금 순서가 늘 같다(값은 요청 순서대로)")
    fun `updateDisplayOrders는 id 오름차순으로 UPDATE한다`() {
        adapter.updateDisplayOrders(linkedMapOf(BoardId(30L) to 1, BoardId(10L) to 2, BoardId(20L) to 3))

        inOrder(boardJpaRepository) {
            verify(boardJpaRepository).updateDisplayOrder(10L, 2)
            verify(boardJpaRepository).updateDisplayOrder(20L, 3)
            verify(boardJpaRepository).updateDisplayOrder(30L, 1)
        }
    }
}
