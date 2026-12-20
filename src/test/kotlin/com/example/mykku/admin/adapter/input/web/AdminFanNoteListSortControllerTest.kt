package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 덕질노트 목록 - 엔티티에 없는 정렬은 500 대신 sort 없는 목록과 같은 기본 정렬(createdAt 내림차순) 200이다 (BUG-42)")
class AdminFanNoteListSortControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var names: Map<Long, String>

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        names = mapOf(
            save("나", LocalDate.of(2026, 2, 1), LocalDateTime.of(2025, 1, 2, 9, 0)) to "A",
            save("다", LocalDate.of(2026, 3, 1), LocalDateTime.of(2025, 3, 4, 9, 0)) to "B",
            save("가", LocalDate.of(2026, 1, 1), LocalDateTime.of(2025, 2, 3, 9, 0)) to "C"
        )
    }

    @ParameterizedTest(name = "sort={0}")
    @ValueSource(
        strings = [
            "foo", "foo,desc", "createdAt,foo", "TITLE", "ID", "productiondate", "created_at", "_title", ".title",
            "pages", "class", "createdAt.year", "createdAtYear", "createdAt_year", "title.bytes", "title.empty"
        ]
    )
    fun `없는 속성이나 값 속성의 하위 경로로 정렬하면 sort 없이 부른 목록과 같은 순서로 200이다`(sort: String) {
        assertThat(order(listSorted(sort))).isEqualTo(order(listSorted())).isEqualTo(DEFAULT_ORDER)
    }

    @Test
    fun `sort 여러 개 중 하나라도 없는 속성이면 있는 속성 정렬도 버리고 기본 정렬이다`() {
        assertThat(order(listSorted("title", "foo"))).isEqualTo(DEFAULT_ORDER)
        assertThat(order(listSorted("foo", "title,desc"))).isEqualTo(DEFAULT_ORDER)
    }

    @ParameterizedTest(name = "sort={0} -> {1}")
    @MethodSource("appliedSorts")
    fun `엔티티 속성 정렬은 지금처럼 요청한 순서로 200이다`(sort: String, expected: String) {
        assertThat(order(listSorted(sort)).joinToString("")).isEqualTo(expected)
    }

    @Test
    fun `sort 여러 개가 모두 있는 속성이면 지금처럼 차례로 적용한다`() {
        assertThat(order(listSorted("productionDate,desc", "id"))).containsExactly("B", "A", "C")
        assertThat(order(listSorted("id,desc", "title"))).containsExactly("C", "B", "A")
    }

    @Test
    fun `page×size가 Int 최대값을 넘는 요청은 이 항목 범위 밖이라 지금처럼 500 C402다`() {
        ErrorResponseBytes.assertExact(page(OVERFLOW_PAGE), CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(page(OVERFLOW_PAGE - 1).statusCode).isEqualTo(200)
    }

    private fun save(title: String, productionDate: LocalDate, createdAt: LocalDateTime): Long {
        val id = fanNoteJpaRepository.save(FanNoteJpaEntity(title = title, productionDate = productionDate)).id!!
        jdbcTemplate.update("UPDATE fan_note SET created_at = ? WHERE id = ?", createdAt, id)
        return id
    }

    private fun listSorted(vararg sorts: String): Response {
        var spec = RestAssured.given().sessionId(adminSessionId)
        sorts.forEach { spec = spec.queryParam("sort", it) }
        return spec.`when`().get(PATH)
    }

    private fun page(page: Int): Response =
        RestAssured.given().sessionId(adminSessionId)
            .queryParam("page", page)
            .queryParam("size", OVERFLOW_SIZE)
            .`when`().get(PATH)

    private fun order(response: Response): List<String> {
        assertThat(response.statusCode).isEqualTo(200)
        return EDIT_LINK.findAll(response.asString()).map { names.getValue(it.groupValues[1].toLong()) }.toList()
    }

    companion object {
        private const val PATH = "/admin/fannote"
        private const val OVERFLOW_PAGE = 1_073_742
        private const val OVERFLOW_SIZE = 2000
        private val DEFAULT_ORDER = listOf("B", "C", "A")
        private val EDIT_LINK = Regex("href=\"/admin/fannote/(\\d+)/edit\"")

        @JvmStatic
        fun appliedSorts(): List<Array<String>> = listOf(
            arrayOf("title", "CAB"),
            arrayOf("Title", "CAB"),
            arrayOf("title.", "CAB"),
            arrayOf("title_", "CAB"),
            arrayOf("title..", "CAB"),
            arrayOf("title,desc", "BAC"),
            arrayOf("title,DESC", "BAC"),
            arrayOf("title,asc,ignorecase", "CAB"),
            arrayOf("title,createdAt,desc", "BAC"),
            arrayOf("title,,desc", "BAC"),
            arrayOf("createdAt,asc", "ACB"),
            arrayOf("productionDate,desc", "BAC"),
            arrayOf("productionDate,asc,ignorecase", "CAB"),
            arrayOf("id,desc", "CBA"),
            arrayOf("Id", "ABC"),
            arrayOf("desc", "BCA"),
            arrayOf(",desc", "BCA")
        )
    }
}
