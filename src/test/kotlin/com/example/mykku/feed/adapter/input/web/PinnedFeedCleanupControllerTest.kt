package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.application.dto.ReorderBoardsCommand
import com.example.mykku.board.application.dto.UpdateBoardCommand
import com.example.mykku.board.application.port.input.ReorderBoardsUseCase
import com.example.mykku.board.application.port.input.UpdateBoardUseCase
import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.application.port.input.AdminDeleteFeedUseCase
import com.example.mykku.feed.application.port.input.MoveFeedsToBoardUseCase
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("고정 글을 지우거나 옮기는 경로 뒤에 고정이 남지 않는지 통합 테스트")
class PinnedFeedCleanupControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var boardRepository: BoardRepository

    @Autowired
    private lateinit var adminDeleteFeedUseCase: AdminDeleteFeedUseCase

    @Autowired
    private lateinit var updateBoardUseCase: UpdateBoardUseCase

    @Autowired
    private lateinit var reorderBoardsUseCase: ReorderBoardsUseCase

    @Autowired
    private lateinit var moveFeedsToBoardUseCase: MoveFeedsToBoardUseCase

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var author: MemberJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var target: BoardJpaEntity
    private lateinit var pinned: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        author = createAndSaveMember(memberId = "author", email = "a@example.com", socialId = "a")
        target = createAndSaveBoard(title = "옮길 게시판")
        board = createAndSaveBoard(title = "공지 게시판")
        pinned = saveFeed(board, "공지 글")
        saveFeed(board, "다른 글")
        pin(board, pinned)
    }

    @Test
    @DisplayName("앱에서 작성자가 고정 글을 지우면 그 게시판의 고정이 풀리고 고정 글 조회는 빈 배열이다")
    fun `앱 삭제 뒤 고정이 풀린다`() {
        RestAssured.given().headers(createAuthHeaders(author.id))
            .`when`().delete("/api/v1/feeds/${pinned.id}")
            .then().statusCode(200)

        assertNotPinned(board)
    }

    @Test
    @DisplayName("어드민 단건 삭제·ID 일괄 삭제·조건 일괄 삭제 뒤 고정이 풀린다")
    fun `어드민 삭제 경로 뒤 고정이 풀린다`() {
        adminDelete("/admin/api/v1/feeds/${pinned.id}")
        assertNotPinned(board)

        val byIds = saveFeed(board, "ID로 지울 공지").also { pin(board, it) }
        adminBulkDelete("""{"feedIds":[${byIds.id}]}""")
        assertNotPinned(board)

        saveFeed(board, "조건으로 지울 공지").also { pin(board, it) }
        adminBulkDelete("""{"keyword":"조건으로"}""")
        assertNotPinned(board)
    }

    @Test
    @DisplayName("고정 글이 있는 게시판을 글째로 지워도(feedAction=DELETE) 200이고 게시판이 사라진다")
    fun `고정 글이 있는 게시판을 글째 지운다`() {
        adminDelete("/admin/api/v1/boards/${board.id}?feedAction=DELETE")

        assertThat(boardJpaRepository.existsById(board.id!!)).isFalse()
        assertThat(feedJpaRepository.existsById(pinned.id!!)).isFalse()
    }

    @Test
    @DisplayName("고정 글이 있는 게시판의 글을 옮기고 지우면(feedAction=MOVE) 옮겨 받은 게시판의 고정은 그대로다")
    fun `글을 옮기고 게시판을 지워도 받은 게시판 고정은 그대로다`() {
        val targetPinned = saveFeed(target, "받는 게시판 공지").also { pin(target, it) }

        adminDelete("/admin/api/v1/boards/${board.id}?feedAction=MOVE&targetBoardId=${target.id}")

        assertThat(boardJpaRepository.existsById(board.id!!)).isFalse()
        assertThat(pinnedFeedIdOf(target)).isEqualTo(targetPinned.id)
        assertThat(feedJpaRepository.findById(pinned.id!!).get().board.id).isEqualTo(target.id)
    }

    @Test
    @DisplayName("글을 다른 게시판으로 옮기면(MoveFeedsToBoardUseCase) 원래 게시판의 고정을 푼다")
    fun `글을 옮기면 원래 게시판 고정을 푼다`() {
        val moved = moveFeedsToBoardUseCase.execute(board.id!!, target.id!!)

        assertThat(moved).isEqualTo(2)
        assertThat(pinnedFeedIdOf(board)).isNull()
        assertThat(pinnedFeedIdOf(target)).isNull()
    }

    @Test
    @DisplayName("한 트랜잭션에서 게시판을 읽고 고정 글을 지워 flush한 뒤 게시판을 고쳐도 옛 고정 글 ID를 다시 쓰지 않는다")
    fun `같은 트랜잭션의 남은 게시판 엔티티가 옛 고정을 다시 쓰지 않는다`() {
        TransactionTemplate(transactionManager).executeWithoutResult {
            boardRepository.findById(BoardId.of(board.id!!))
            adminDeleteFeedUseCase.execute(pinned.id!!)
            entityManager.flush()
            updateBoardUseCase.execute(UpdateBoardCommand(board.id!!, "새 이름", null))
        }

        assertThat(boardJpaRepository.findById(board.id!!).get().title).isEqualTo("새 이름")
        assertNotPinned(board)
    }

    @Test
    @DisplayName("순서 저장 트랜잭션이 게시판을 읽은 뒤 다른 트랜잭션이 고정 글을 지워도 순서 저장은 성공하고 고정은 풀린 채다")
    fun `다른 트랜잭션이 고정 글을 지워도 순서 저장은 옛 고정을 쓰지 않는다`() {
        val requiresNew = TransactionTemplate(transactionManager)
            .apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }

        TransactionTemplate(transactionManager).executeWithoutResult {
            boardRepository.findAll()
            requiresNew.executeWithoutResult { adminDeleteFeedUseCase.execute(pinned.id!!) }
            reorderBoardsUseCase.execute(ReorderBoardsCommand(listOf(board.id!!, target.id!!)))
        }

        assertThat(boardRepository.findAll().map { it.id.value }).containsExactly(board.id, target.id)
        assertNotPinned(board)
    }

    private fun assertNotPinned(target: BoardJpaEntity) {
        assertThat(pinnedFeedIdOf(target)).isNull()
        RestAssured.given().`when`().get("/api/v1/boards/${target.id}/feeds/pinned")
            .then().statusCode(200).extract().jsonPath().getList<Any>("data.feeds").let { assertThat(it).isEmpty() }
    }

    private fun adminDelete(path: String) {
        RestAssured.given().sessionId(adminSessionId).`when`().delete(path).then().statusCode(200)
    }

    private fun adminBulkDelete(body: String) {
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body)
            .`when`().post("/admin/api/v1/boards/${board.id}/feeds/bulk-delete")
            .then().statusCode(200)
    }

    private fun saveFeed(target: BoardJpaEntity, title: String): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = title, content = "본문", board = target, member = author))

    private fun pin(target: BoardJpaEntity, feed: FeedJpaEntity) {
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", feed.id, target.id)
    }

    private fun pinnedFeedIdOf(target: BoardJpaEntity): Long? = jdbcTemplate.queryForObject(
        "SELECT pinned_feed_id FROM board WHERE id = ?",
        Long::class.javaObjectType,
        target.id
    )
}
