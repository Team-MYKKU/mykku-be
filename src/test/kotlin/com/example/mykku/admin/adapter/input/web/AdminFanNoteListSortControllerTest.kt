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
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 덕질노트 목록 - JPA가 적용할 수 없는 정렬은 500 대신 sort 없는 목록과 같은 기본 정렬(createdAt 내림차순) 200이다 (BUG-42)")
class AdminFanNoteListSortControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private val names = mutableMapOf<Long, String>()

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        names.clear()
        save("A", "나", LocalDate.of(2026, 2, 1), LocalDateTime.of(2025, 1, 2, 9, 0))
        save("B", "다", LocalDate.of(2026, 3, 1), LocalDateTime.of(2025, 3, 4, 9, 0))
        save("C", "가", LocalDate.of(2026, 1, 1), LocalDateTime.of(2025, 2, 3, 9, 0))
    }

    @ParameterizedTest(name = "sort={0}")
    @ValueSource(
        strings = [
            "foo", "foo,desc", "createdAt,foo", "TITLE", "ID", "productiondate", "created_at", "_title", ".title",
            "pages", "class", "Class", "createdAt.year", "createdAtYear", "createdAt_year", "title.bytes", "title.empty"
        ]
    )
    fun `없는 속성이나 값 속성의 하위 경로로 정렬하면 sort 없이 부른 목록과 같은 순서로 200이다`(sort: String) {
        assertThat(order(listSorted(sort))).isEqualTo(order(listSorted())).isEqualTo(DEFAULT_ORDER)
    }

    @ParameterizedTest(name = "sort=[{0}]")
    @ValueSource(
        strings = [
            "_", "__", "_.", "._", "._.", "\\Q\\E", "\\Q.\\E", "\\Qtitle\\E", " _", "title_ ", "title. ", "title_\t"
        ]
    )
    fun `경로 조각이 없거나 공백·역슬래시가 든 정렬도 500 대신 sort 없이 부른 목록과 같은 순서로 200이다`(sort: String) {
        assertThat(order(listSorted(sort))).isEqualTo(DEFAULT_ORDER)
    }

    @Test
    fun `경로 조각이나 낙타 표기 단어가 1000개를 넘는 정렬도 500 대신 기본 정렬 200이다`() {
        assertThat(order(listSorted(List(1001) { "title" }.joinToString(".")))).isEqualTo(DEFAULT_ORDER)
        assertThat(order(listSorted("title" + "X".repeat(1000)))).isEqualTo(DEFAULT_ORDER)
    }

    @Test
    fun `sort 여러 개 중 하나라도 없는 속성이면 있는 속성 정렬도 버리고 기본 정렬이다`() {
        assertThat(order(listSorted("title", "foo"))).isEqualTo(DEFAULT_ORDER)
        assertThat(order(listSorted("foo", "title,desc"))).isEqualTo(DEFAULT_ORDER)
    }

    @Test
    fun `기본 정렬로 바꿀 때도 요청한 page와 size는 그대로 쓴다`() {
        assertThat(order(listSorted(mapOf("page" to 1, "size" to 1), "foo"))).containsExactly("C")
        assertThat(order(listSorted(mapOf("page" to 2, "size" to 1), "foo", "title"))).containsExactly("A")
        assertThat(order(listSorted(mapOf("page" to 0, "size" to 2), "createdAt.year"))).containsExactly("B", "C")
    }

    @Test
    fun `page·size는 지금처럼 Spring Data가 맞춰 해석해 음수 page는 첫 페이지이고 C103·C104를 내지 않는다`() {
        assertThat(order(listSorted(mapOf("page" to -1, "size" to 1)))).containsExactly("B")
        assertThat(order(listSorted(mapOf("page" to 0, "size" to 0)))).isNotEmpty()
    }

    @ParameterizedTest(name = "sort={0} -> {1}")
    @CsvSource(
        delimiter = '|',
        value = [
            "title|CAB", "Title|CAB", "title.|CAB", "title_|CAB", "title..|CAB", "title,desc|BAC", "title,DESC|BAC",
            "title,asc,ignorecase|CAB", "title,createdAt,desc|BAC", "title,,desc|BAC", "createdAt,asc|ACB",
            "productionDate,desc|BAC", "productionDate,asc,ignorecase|CAB", "id,desc|CBA", "Id|ABC", "desc|BCA",
            ",desc|BCA"
        ]
    )
    fun `엔티티 속성 정렬은 지금처럼 요청한 순서로 200이다`(sort: String, expected: String) {
        assertThat(order(listSorted(sort)).joinToString("")).isEqualTo(expected)
    }

    @Test
    fun `sort 여러 개가 모두 있는 속성이면 지금처럼 앞의 키가 같은 행을 뒤의 키로 가른다`() {
        save("D", "라", LocalDate.of(2026, 2, 1), LocalDateTime.of(2025, 4, 5, 9, 0))

        assertThat(order(listSorted("productionDate,desc", "title")).joinToString("")).isEqualTo("BADC")
        assertThat(order(listSorted("productionDate,desc", "title,desc")).joinToString("")).isEqualTo("BDAC")
    }

    @Test
    fun `page×size가 Int 최대값을 넘는 요청은 이 항목 범위 밖이라 지금처럼 500 C402다`() {
        ErrorResponseBytes.assertExact(page(OVERFLOW_PAGE), CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(page(OVERFLOW_PAGE - 1).statusCode).isEqualTo(200)
    }

    private fun save(name: String, title: String, productionDate: LocalDate, createdAt: LocalDateTime) {
        val id = fanNoteJpaRepository.save(FanNoteJpaEntity(title = title, productionDate = productionDate)).id!!
        jdbcTemplate.update("UPDATE fan_note SET created_at = ? WHERE id = ?", createdAt, id)
        names[id] = name
    }

    private fun listSorted(vararg sorts: String): Response = listSorted(emptyMap(), *sorts)

    private fun listSorted(params: Map<String, Int>, vararg sorts: String): Response {
        var spec = RestAssured.given().sessionId(adminSessionId).queryParams(params)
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
    }
}
