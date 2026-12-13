package com.example.mykku.board.adapter.output.persistence

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.domain.Sort

@DisplayName("BoardRepositoryAdapter 게시판 목록 정렬 단위 테스트")
class BoardRepositoryAdapterSortTest {

    private val boardJpaRepository: BoardJpaRepository = mock()
    private val adapter = BoardRepositoryAdapter(boardJpaRepository)

    @Test
    @DisplayName("게시판 목록은 표시 순서 오름차순, 표시 순서가 같으면 id 오름차순으로 DB에 요청한다")
    fun `findAll은 display_order ASC, id ASC로 정렬한다`() {
        val expected = Sort.by(Sort.Order.asc("displayOrder"), Sort.Order.asc("id"))
        whenever(boardJpaRepository.findAll(expected)).thenReturn(emptyList())

        adapter.findAll()

        verify(boardJpaRepository).findAll(expected)
    }
}
