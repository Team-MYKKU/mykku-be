package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("AdminDailyMessageViewController 목록 화면 통합 테스트")
class AdminDailyMessageListViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private var firstId = 0L
    private var secondId = 0L
    private var thirdId = 0L

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        firstId = saveDailyMessage(LocalDate.of(2026, 8, 23), LocalDateTime.of(2025, 2, 3, 9, 34, 56))
        secondId = saveDailyMessage(LocalDate.of(2026, 8, 25), LocalDateTime.of(2025, 1, 2, 3, 4, 5))
        thirdId = saveDailyMessage(LocalDate.of(2026, 8, 24), LocalDateTime.of(2025, 3, 4, 22, 45, 59))
    }

    @Test
    @DisplayName("목록 화면은 날짜 내림차순으로 행을 그리고, 생성일시 칸에 행마다 저장된 created_at을 yyyy-MM-dd HH:mm으로 보여 준다")
    fun `listPage - 행마다 저장된 생성 시각을 분 단위로 그린다`() {
        val body = listBody(emptyMap())

        assertThat(editIds(body)).containsExactly(secondId, thirdId, firstId)
        assertThat(createdAtCells(body)).containsExactly("2025-01-02 03:04", "2025-03-04 22:45", "2025-02-03 09:34")
    }

    @Test
    @DisplayName("page와 size로 자른 페이지도 날짜 내림차순 순서로 자르고 그 행의 생성일시를 보여 준다")
    fun `listPage - page와 size로 자른다`() {
        val body = listBody(mapOf("page" to 1, "size" to 2))

        assertThat(editIds(body)).containsExactly(firstId)
        assertThat(createdAtCells(body)).containsExactly("2025-02-03 09:34")
    }

    private fun saveDailyMessage(date: LocalDate, createdAt: LocalDateTime): Long {
        val entity = DailyMessageJpaEntity(title = "덕담 $date", content = "내용", date = date)
        val id = dailyMessageJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE daily_message SET created_at = ? WHERE id = ?", createdAt, id)
        return id
    }

    private fun listBody(params: Map<String, Any>): String {
        return RestAssured.given()
            .sessionId(adminSessionId)
            .queryParams(params)
            .`when`()
            .get("/admin/dailymessage")
            .then()
            .statusCode(200)
            .extract().asString()
    }

    private fun editIds(body: String): List<Long> {
        return EDIT_LINK.findAll(body).map { it.groupValues[1].toLong() }.toList()
    }

    private fun createdAtCells(body: String): List<String> {
        return CREATED_AT_CELL.findAll(body).map { it.groupValues[1] }.toList()
    }

    companion object {
        private val EDIT_LINK = Regex("href=\"/admin/dailymessage/(\\d+)/edit\"")
        private val CREATED_AT_CELL = Regex("<td>(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2})</td>")
    }
}
