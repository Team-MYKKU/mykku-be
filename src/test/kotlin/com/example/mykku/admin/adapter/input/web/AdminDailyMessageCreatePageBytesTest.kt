package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.util.KstTime
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDate

@DisplayName("어드민 데일리 메시지 생성 화면 HTML 바이트 고정")
class AdminDailyMessageCreatePageBytesTest : BaseControllerTest() {

    @Autowired
    private lateinit var clock: Clock

    @Test
    @DisplayName(
        "현재 동작 - 생성 화면은 200 text/html;charset=UTF-8이고 CSP nonce와 기본 날짜(요청 전후의 KST 날짜)를 가린 " +
            "HTML 전체가 지금 템플릿 바이트 그대로다 (BUG-07, SEC-16)"
    )
    fun `createPage - 현재 동작 - HTML 전체 바이트 고정`() {
        val before = kstToday()
        val html = AdminCspNonces.mask(createPage().replace("\r\n", "\n"))
        val after = kstToday()
        val dates = DATE_VALUE.findAll(html).map { LocalDate.parse(it.groupValues[2]) }.toList()

        assertThat(dates).hasSize(1)
        assertThat(dates.single()).isIn(before, after)
        val masked = html.replace(DATE_VALUE) { "${it.groupValues[1]}value=\"$DATE_MASK\"" }
        assertThat(sha256(masked)).`as`(masked).isEqualTo(CREATE_PAGE_SHA256)
    }

    private fun createPage(): String {
        return RestAssured.given()
            .sessionId(getAdminSessionId())
            .redirects().follow(false)
            .`when`()
            .get("/admin/dailymessage/create")
            .then()
            .statusCode(200)
            .contentType("text/html;charset=UTF-8")
            .extract().asString()
    }

    private fun kstToday(): LocalDate = KstTime.now(clock).toLocalDate()

    private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CREATE_PAGE_SHA256 = "fd469a3fbad10f3586677e4f43dc5a6517989b754367fd56c37d5faf529f8a4d"
        private const val DATE_MASK = "<KST_TODAY>"
        private val DATE_VALUE = Regex("(id=\"date\"\\s+name=\"date\"\\s+)value=\"(\\d{4}-\\d{2}-\\d{2})\"")
    }
}
