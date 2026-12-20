package com.example.mykku.feed.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Connection
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("고정 지정·해제의 게시판 행 쓰기 잠금 통합 테스트(지정 2가지, 해제 1가지)")
class PinBoardFeedLockTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private lateinit var adminSessionId: String
    private lateinit var board: BoardJpaEntity
    private lateinit var first: FeedJpaEntity
    private lateinit var second: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        fillConnectionPool(3)
        adminSessionId = getAdminSessionId()
        board = createAndSaveBoard(title = "공지 게시판")
        first = feedJpaRepository.save(FeedJpaEntity(title = "첫 공지", content = "본문", board = board))
        second = feedJpaRepository.save(FeedJpaEntity(title = "둘째 공지", content = "본문", board = board))
    }

    @Test
    @DisplayName("다른 트랜잭션이 게시판 행을 잡고 고정을 바꾸는 동안 지정은 기다렸다가, 실제로 바뀐 행의 앞 고정 글을 로그에 남긴다")
    fun `지정은 게시판 행 잠금을 기다리고 실제 앞 고정을 기록한다`() {
        val messages = LogCapture(PinBoardFeedUseCaseImpl::class.java).use { logs ->
            dataSource.connection.use { blocker ->
                begin(blocker, "UPDATE board SET pinned_feed_id = ${first.id} WHERE id = ${board.id}")
                val pinning = CompletableFuture.supplyAsync { pin(second) }
                awaitLockWait()
                blocker.commit()
                assertThat(pinning.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(200)
            }
            logs.messages(Level.INFO)
        }

        assertThat(messages)
            .containsExactly("admin pin feed boardId=${board.id}, feedId=${second.id}, previousFeedId=${first.id}")
    }

    @Test
    @DisplayName("해제도 게시판 행 잠금을 기다렸다가 바뀐 고정 글로 조건을 보고, 실제로 바뀐 행의 앞 고정 글을 로그에 남긴다")
    fun `해제는 게시판 행 잠금을 기다리고 바뀐 고정으로 조건을 본다`() {
        val messages = LogCapture(PinBoardFeedUseCaseImpl::class.java).use { logs ->
            dataSource.connection.use { blocker ->
                begin(blocker, "UPDATE board SET pinned_feed_id = ${first.id} WHERE id = ${board.id}")
                val unpinning = CompletableFuture.supplyAsync { unpin(expectedFeedId = first.id!!) }
                awaitLockWait()
                blocker.commit()
                assertThat(unpinning.get(30, TimeUnit.SECONDS).statusCode()).isEqualTo(200)
            }
            logs.messages(Level.INFO)
        }

        assertThat(messages).containsExactly("admin unpin feed boardId=${board.id}, previousFeedId=${first.id}")
    }

    @Test
    @DisplayName("지정이 기다리는 동안 게시판이 지워지면 잠금을 얻은 뒤 다시 읽어 404 BO001이고, 없는 게시판에 200을 주지 않는다")
    fun `기다리는 동안 게시판이 지워지면 404`() {
        dataSource.connection.use { blocker ->
            begin(blocker, "DELETE FROM feed WHERE board_id = ${board.id}")
            blocker.createStatement().use { it.executeUpdate("DELETE FROM board WHERE id = ${board.id}") }
            val pinning = CompletableFuture.supplyAsync { pin(second) }
            awaitLockWait()
            blocker.commit()
            val response = pinning.get(30, TimeUnit.SECONDS)

            assertThat(response.statusCode()).isEqualTo(404)
            assertThat(response.jsonPath().getString("code")).isEqualTo(BoardErrorCode.BOARD_NOT_FOUND.code)
        }
    }

    private fun begin(connection: Connection, statement: String) {
        connection.autoCommit = false
        connection.createStatement().use { it.executeUpdate(statement) }
    }

    private fun pin(feed: FeedJpaEntity): ExtractableResponse<Response> = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("feedId" to feed.id))
        .`when`()
        .put("/admin/api/v1/boards/${board.id}/pinned-feed")
        .then()
        .extract()

    private fun unpin(expectedFeedId: Long): ExtractableResponse<Response> = RestAssured.given()
        .sessionId(adminSessionId)
        .queryParam("expectedFeedId", expectedFeedId)
        .`when`()
        .delete("/admin/api/v1/boards/${board.id}/pinned-feed")
        .then()
        .extract()

    private fun awaitLockWait() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (waitingBoardLocks() == 0) {
            check(System.nanoTime() < deadline) { "board 행 잠금을 기다리는 고정 요청이 10초 안에 나타나지 않았습니다" }
            Thread.sleep(20)
        }
    }

    private fun waitingBoardLocks(): Int = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'board' AND LOCK_STATUS = 'WAITING'",
        Int::class.java
    )!!
}
