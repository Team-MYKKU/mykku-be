package com.example.mykku.board.application.usecase

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.application.dto.ReorderBoardsCommand
import com.example.mykku.board.application.dto.UpdateBoardCommand
import com.example.mykku.board.application.port.input.ReorderBoardsUseCase
import com.example.mykku.board.application.port.input.UpdateBoardUseCase
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("게시판 순서 저장의 트랜잭션·동시 수정 통합 테스트")
class ReorderBoardsTransactionTest : BaseControllerTest() {

    @Autowired
    private lateinit var reorderBoardsUseCase: ReorderBoardsUseCase

    @Autowired
    private lateinit var updateBoardUseCase: UpdateBoardUseCase

    @Autowired
    private lateinit var boardRepository: BoardRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var first: BoardJpaEntity
    private lateinit var second: BoardJpaEntity
    private lateinit var third: BoardJpaEntity

    @BeforeEach
    fun setUp() {
        first = createAndSaveBoard(title = "첫째")
        second = createAndSaveBoard(title = "둘째")
        third = createAndSaveBoard(title = "셋째")
    }

    @Test
    @DisplayName("마지막 게시판의 순서 UPDATE가 실패하면 앞서 바꾼 게시판 순서도 모두 되돌린다(한 트랜잭션)")
    fun `중간에 실패하면 모든 순서를 되돌린다`() {
        jdbcTemplate.execute(failingTriggerOn(second.id!!))
        try {
            assertThatThrownBy {
                reorderBoardsUseCase.execute(ReorderBoardsCommand(listOf(third.id!!, first.id!!, second.id!!)))
            }.isInstanceOf(RuntimeException::class.java)
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS $TRIGGER")
        }

        assertThat(displayOrders()).containsExactly(0, 0, 0)
    }

    @Test
    @DisplayName("순서 저장이 게시판을 읽은 뒤 다른 트랜잭션이 제목을 바꿔도 순서 저장은 그 제목을 덮어쓰지 않는다")
    fun `순서 저장은 다른 트랜잭션의 제목 변경을 덮어쓰지 않는다`() {
        fillConnectionPool(2)

        TransactionTemplate(transactionManager).executeWithoutResult {
            boardRepository.findAll()
            requiresNew().executeWithoutResult { rename(first, "새 첫째") }
            reorderBoardsUseCase.execute(ReorderBoardsCommand(listOf(third.id!!, second.id!!, first.id!!)))
        }

        assertThat(boardRepository.findAll().map { it.id.value to it.title })
            .containsExactly(third.id!! to "셋째", second.id!! to "둘째", first.id!! to "새 첫째")
    }

    @Test
    @DisplayName("제목 수정이 게시판을 읽은 뒤 다른 트랜잭션이 순서를 저장해도 제목 수정은 그 순서를 덮어쓰지 않는다")
    fun `제목 수정은 다른 트랜잭션의 순서 저장을 덮어쓰지 않는다`() {
        fillConnectionPool(2)

        TransactionTemplate(transactionManager).executeWithoutResult {
            boardRepository.findById(BoardId.of(first.id!!))
            requiresNew().executeWithoutResult {
                reorderBoardsUseCase.execute(ReorderBoardsCommand(listOf(third.id!!, second.id!!, first.id!!)))
            }
            rename(first, "새 첫째")
        }

        assertThat(boardRepository.findAll().map { it.id.value }).containsExactly(third.id, second.id, first.id)
    }

    @Test
    @DisplayName("검사를 지난 뒤 다른 트랜잭션이 게시판을 지우면 그 게시판은 건너뛰고, 응답도 지금 남은 게시판만 지금 순서로 준다")
    fun `검사 뒤 지워진 게시판은 응답에서 뺀다`() {
        fillConnectionPool(2)

        val result = TransactionTemplate(transactionManager).execute {
            boardRepository.findAll()
            requiresNew().executeWithoutResult { boardJpaRepository.deleteById(second.id!!) }
            reorderBoardsUseCase.execute(ReorderBoardsCommand(listOf(third.id!!, second.id!!, first.id!!)))
        }!!

        assertThat(result.map { it.id }).containsExactly(third.id, first.id)
        assertThat(boardRepository.findAll().map { it.id.value }).containsExactly(third.id, first.id)
    }

    private fun rename(board: BoardJpaEntity, title: String) {
        updateBoardUseCase.execute(UpdateBoardCommand(board.id!!, title, null))
    }

    private fun requiresNew(): TransactionTemplate = TransactionTemplate(transactionManager)
        .apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }

    private fun displayOrders(): List<Int?> =
        jdbcTemplate.queryForList("SELECT display_order FROM board ORDER BY id", Int::class.javaObjectType)

    private fun failingTriggerOn(boardId: Long): String =
        "CREATE TRIGGER $TRIGGER BEFORE UPDATE ON board FOR EACH ROW BEGIN " +
            "IF NEW.id = $boardId AND NEW.display_order <> OLD.display_order THEN " +
            "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'reorder failure probe'; END IF; END"

    private companion object {
        const val TRIGGER = "board_reorder_failure_probe"
    }
}
