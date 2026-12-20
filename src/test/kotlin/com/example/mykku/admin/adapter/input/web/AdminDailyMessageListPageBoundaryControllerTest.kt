package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate

@DisplayName("어드민 데일리 메시지 목록 - page<0·size<1은 다른 어드민 목록과 같은 400 C103·C104 JSON이다 (BUG-42)")
class AdminDailyMessageListPageBoundaryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    private lateinit var adminSessionId: String
    private var messageId = 0L

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        val message = DailyMessageJpaEntity(title = "덕담", content = "내용", date = LocalDate.of(2026, 1, 1))
        messageId = dailyMessageJpaRepository.save(message).id!!
    }

    @ParameterizedTest(name = "page={0}")
    @ValueSource(ints = [-1, Int.MIN_VALUE])
    fun `page가 0보다 작으면 400 C103 JSON이다`(page: Int) {
        ErrorResponseBytes.assertExact(list(page, DEFAULT_SIZE), CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @ParameterizedTest(name = "size={0}")
    @ValueSource(ints = [0, -1, Int.MIN_VALUE])
    fun `size가 1보다 작으면 400 C104 JSON이다`(size: Int) {
        ErrorResponseBytes.assertExact(list(0, size), CommonErrorCode.INVALID_PAGE_SIZE)
    }

    @Test
    fun `page와 size가 함께 틀리면 다른 어드민 목록처럼 page의 400 C103이 먼저다`() {
        ErrorResponseBytes.assertExact(list(-1, 0), CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @Test
    fun `같은 잘못된 page·size에 어드민 신고 목록이 지금 내는 응답과 상태·Content-Type·본문 바이트가 같다`() {
        listOf(-1 to DEFAULT_SIZE, 0 to 0, -1 to 0).forEach { (page, size) ->
            val dailyMessage = list(page, size)
            val report = page("/admin/report", page, size)

            assertThat(dailyMessage.statusCode).isEqualTo(report.statusCode)
            assertThat(dailyMessage.contentType).isEqualTo(report.contentType)
            assertThat(body(dailyMessage)).isEqualTo(body(report))
        }
    }

    @ParameterizedTest(name = "size={0}")
    @ValueSource(ints = [1001, 5000])
    fun `size 상한은 두지 않아 1000을 넘어도 지금처럼 200 화면이다`(size: Int) {
        val response = list(0, size)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(body(response)).contains("href=\"/admin/dailymessage/$messageId/edit\"")
    }

    @Test
    fun `page×size가 Int 최대값을 넘는 요청은 이 항목 범위 밖이라 지금처럼 500 C402다`() {
        ErrorResponseBytes.assertExact(list(OVERFLOW_PAGE, OVERFLOW_SIZE), CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(list(OVERFLOW_PAGE - 1, OVERFLOW_SIZE).statusCode).isEqualTo(200)
    }

    private fun list(page: Int, size: Int): Response = page("/admin/dailymessage", page, size)

    private fun page(path: String, page: Int, size: Int): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get(path)

    private fun body(response: Response): String = String(response.asByteArray(), UTF_8)

    private companion object {
        const val DEFAULT_SIZE = 20
        const val OVERFLOW_PAGE = 2_147_484
        const val OVERFLOW_SIZE = 1000
    }
}
