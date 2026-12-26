package com.example.mykku.board.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("BoardRepositoryAdapter 공개 상태 통합 테스트")
class BoardVisibilityRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var boardRepository: BoardRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑·저장")
    inner class Mapping {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("visibility 컬럼 값을 findById로 그대로 읽는다")
        fun `공개 상태를 읽는다`(visibility: ContentVisibility) {
            val id = saveBoard(visibility, order = 1)
            flushAndClear()

            assertThat(boardRepository.findById(BoardId(id))!!.visibility).isEqualTo(visibility)
        }

        @Test
        @DisplayName("생성 저장은 도메인의 공개 상태로 INSERT하고, 기존 게시판 저장(제목·로고 수정)은 공개 상태를 쓰지 않는다")
        fun `수정 저장은 공개 상태를 쓰지 않는다`() {
            val created = boardRepository.save(Board.create("새 게시판", "logo.png", 1, ContentVisibility.TESTER_ONLY))
            flushAndClear()
            val board = boardRepository.findById(created.id)!!
            jdbcTemplate.update("UPDATE board SET visibility = 'PRIVATE' WHERE id = ?", created.id.value)

            board.update("바뀐 제목", null)
            boardRepository.save(board)
            flushAndClear()

            assertThat(row(created.id.value)).containsEntry("visibility", "PRIVATE").containsEntry("title", "바뀐 제목")
        }
    }

    @Nested
    @DisplayName("updateVisibility 메서드는")
    inner class UpdateVisibility {

        @Test
        @DisplayName("그 행의 공개 상태만 바꾸고 참을 돌려주며, 같은 값으로 바꿔도 참이다")
        fun `바꾼다`() {
            val target = saveBoard(ContentVisibility.PUBLIC, order = 1)
            val other = saveBoard(ContentVisibility.PUBLIC, order = 2)

            assertThat(boardRepository.updateVisibility(BoardId(target), ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(boardRepository.updateVisibility(BoardId(target), ContentVisibility.TESTER_ONLY)).isTrue()

            assertThat(row(target)).containsEntry("visibility", "TESTER_ONLY")
            assertThat(row(other)).containsEntry("visibility", "PUBLIC")
        }

        @Test
        @DisplayName("없는 게시판이면 거짓이다")
        fun `없는 게시판`() {
            val other = saveBoard(ContentVisibility.PUBLIC, order = 1)

            assertThat(boardRepository.updateVisibility(BoardId(other + 1000), ContentVisibility.PRIVATE)).isFalse()
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 게시판을 바꾼 뒤 다시 읽으면 새 값이다(영속성 컨텍스트를 비운다)")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val id = BoardId(saveBoard(ContentVisibility.PUBLIC, order = 1))
            assertThat(boardRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PUBLIC)

            boardRepository.updateVisibility(id, ContentVisibility.PRIVATE)

            assertThat(boardRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }
    }

    @Nested
    @DisplayName("findAllVisibleTo 보는 범위")
    inner class ListScope {

        @Test
        @DisplayName("일반은 공개만, 테스터는 공개·테스터만, 어드민은 전부를 표시 순서·id 순으로 읽는다")
        fun `범위별 목록`() {
            val ids = listOf(
                saveBoard(ContentVisibility.PUBLIC, order = 3), saveBoard(ContentVisibility.TESTER_ONLY, order = 1),
                saveBoard(ContentVisibility.PRIVATE, order = 2), saveBoard(ContentVisibility.PUBLIC, order = 1)
            )

            assertThat(visibleIds(ViewerScope.GENERAL)).containsExactly(ids[3], ids[0])
            assertThat(visibleIds(ViewerScope.TESTER)).containsExactly(ids[1], ids[3], ids[0])
            assertThat(visibleIds(ViewerScope.ADMIN)).containsExactly(ids[1], ids[3], ids[2], ids[0])
            assertThat(boardRepository.findAll().map { it.id.value }).containsExactly(ids[1], ids[3], ids[2], ids[0])
        }

        private fun visibleIds(scope: ViewerScope): List<Long> =
            boardRepository.findAllVisibleTo(scope).map { it.id.value }
    }

    private fun saveBoard(visibility: ContentVisibility, order: Int): Long =
        boardJpaRepository.save(
            BoardJpaEntity(title = "게시판", logo = "logo.png", displayOrder = order, visibility = visibility)
        ).id!!

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title FROM board WHERE id = ?", id)
}
