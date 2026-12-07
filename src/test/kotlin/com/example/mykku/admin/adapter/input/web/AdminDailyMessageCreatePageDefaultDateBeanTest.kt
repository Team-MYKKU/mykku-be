package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.controller.AdminDailyMessageViewController
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.ui.ExtendedModelMap
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@DisplayName("데일리 메시지 생성 화면 컨트롤러 빈의 기본 날짜(defaultDate)")
class AdminDailyMessageCreatePageDefaultDateBeanTest : BaseControllerTest() {

    @Autowired
    private lateinit var controllerBean: AdminDailyMessageViewController

    @Autowired
    private lateinit var clock: Clock

    @Test
    @DisplayName("서버 컨트롤러 빈은 Clock 빈을 쓰고, 그 시계가 KST 08:30(UTC 전날 23:30)이면 defaultDate는 KST 당일이다 (BUG-07)")
    fun `createPage - 서버 빈 - KST 08시 30분이면 당일`() {
        val controller = AopTestUtils.getUltimateTargetObject<AdminDailyMessageViewController>(controllerBean)

        assertThat(ReflectionTestUtils.getField(controller, CLOCK_FIELD)).isSameAs(clock)
        val model = withClock(controller, KST_0830) { ExtendedModelMap().also { controller.createPage(it) } }

        assertThat(model["defaultDate"]).isEqualTo(LocalDate.of(2026, 12, 6))
        assertThat(ReflectionTestUtils.getField(controller, CLOCK_FIELD)).isSameAs(clock)
    }

    @Test
    @DisplayName(
        "서버 컨트롤러 빈의 시계가 KST 08:30(UTC 전날 23:30)이면 생성 화면 HTML의 date 입력 value가 KST 당일이고, " +
            "요청 뒤 시계는 Clock 빈으로 돌아온다 (BUG-07)"
    )
    fun `createPage - 화면 HTML - KST 08시 30분이면 date value가 당일`() {
        val controller = AopTestUtils.getUltimateTargetObject<AdminDailyMessageViewController>(controllerBean)
        val sessionId = getAdminSessionId()

        val html = withClock(controller, KST_0830) { createPageHtml(sessionId) }

        assertThat(DATE_VALUE.findAll(html).map { it.groupValues[1] }.toList()).containsExactly("2026-12-06")
        assertThat(ReflectionTestUtils.getField(controller, CLOCK_FIELD)).isSameAs(clock)
    }

    private fun createPageHtml(sessionId: String): String {
        return RestAssured.given().sessionId(sessionId).redirects().follow(false)
            .`when`().get("/admin/dailymessage/create")
            .then().statusCode(200)
            .extract().asString()
    }

    private fun <T> withClock(controller: AdminDailyMessageViewController, fixed: Clock, block: () -> T): T {
        val original = ReflectionTestUtils.getField(controller, CLOCK_FIELD)
        ReflectionTestUtils.setField(controller, CLOCK_FIELD, fixed)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(controller, CLOCK_FIELD, original)
        }
    }

    companion object {
        private const val CLOCK_FIELD = "clock"
        private val KST_0830: Clock = Clock.fixed(Instant.parse("2026-12-05T23:30:00Z"), ZoneOffset.UTC)
        private val DATE_VALUE = Regex("id=\"date\"\\s+name=\"date\"\\s+value=\"([^\"]*)\"")
    }
}
