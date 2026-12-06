package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.security.MessageDigest

@DisplayName("어드민 데일리 메시지 생성 화면 HTML 바이트 고정")
class AdminDailyMessageCreatePageBytesTest : BaseControllerTest() {

    @Test
    @DisplayName("현재 동작 - 생성 화면은 200 text/html;charset=UTF-8이고 HTML 전체가 지금 템플릿 바이트 그대로다 (BUG-07)")
    fun `createPage - 현재 동작 - HTML 전체 바이트 고정`() {
        val html = RestAssured.given()
            .sessionId(getAdminSessionId())
            .redirects().follow(false)
            .`when`()
            .get("/admin/dailymessage/create")
            .then()
            .statusCode(200)
            .contentType("text/html;charset=UTF-8")
            .extract().asString()

        assertThat(sha256(html.replace("\r\n", "\n"))).`as`(html).isEqualTo(CREATE_PAGE_SHA256)
    }

    private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CREATE_PAGE_SHA256 = "aae2ff176f614add6d786e5cbfdd1a8fc8a1ecd2e390428409e3197dfa9812d0"
    }
}
