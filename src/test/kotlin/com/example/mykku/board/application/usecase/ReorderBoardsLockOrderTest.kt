package com.example.mykku.board.application.usecase

import com.example.mykku.BaseControllerTest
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
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("게시판 순서 저장의 잠금 순서 통합 테스트")
class ReorderBoardsLockOrderTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private lateinit var adminSessionId: String
    private lateinit var ids: List<Long>

    @BeforeEach
    fun setUp() {
        fillConnectionPool(4)
        adminSessionId = getAdminSessionId()
        ids = listOf("하나", "둘", "셋").map { createAndSaveBoard(title = it).id!! }
    }

    @Test
    @DisplayName("반대 순서를 보낸 순서 저장 두 개가 겹쳐도 같은 순서(게시판 id 오름차순)로 행을 잠가 둘 다 200이고, 나중에 잠금을 얻은 저장의 순서가 남는다")
    fun `겹친 순서 저장은 교착 없이 줄을 선다`() {
        dataSource.connection.use { blocker ->
            blocker.autoCommit = false
            blocker.createStatement().use { it.executeQuery("SELECT id FROM board WHERE id = ${ids[1]} FOR UPDATE") }
            val forward = CompletableFuture.supplyAsync { reorder(ids) }
            awaitWaitingBoardLocks(1)
            val backward = CompletableFuture.supplyAsync { reorder(ids.reversed()) }
            awaitWaitingBoardLocks(2)
            blocker.commit()
            val statuses = listOf(forward, backward).map { it.get(30, TimeUnit.SECONDS).statusCode() }

            assertThat(statuses).containsExactly(200, 200)
        }
        assertThat(appBoardIds()).containsExactlyElementsOf(ids.reversed())
    }

    private fun reorder(order: List<Long>): ExtractableResponse<Response> = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("boardIds" to order))
        .`when`()
        .put("/admin/api/v1/boards/order")
        .then()
        .extract()

    private fun appBoardIds(): List<Long> = RestAssured.given()
        .`when`()
        .get("/api/v1/boards")
        .then()
        .statusCode(200)
        .extract().jsonPath().getList<Int>("data.boards.id").map { it.toLong() }

    private fun awaitWaitingBoardLocks(count: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (waitingBoardLocks() < count) {
            check(System.nanoTime() < deadline) { "board 행 잠금을 기다리는 순서 저장 ${count}개가 10초 안에 나타나지 않았습니다" }
            Thread.sleep(20)
        }
    }

    private fun waitingBoardLocks(): Int = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM performance_schema.data_locks " +
            "WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'board' AND LOCK_STATUS = 'WAITING'",
        Int::class.java
    )!!
}
