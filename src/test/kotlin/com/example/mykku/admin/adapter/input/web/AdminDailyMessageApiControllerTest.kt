package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.dto.dailymessage.DailyMessageCreateRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("AdminDailyMessageApiController 통합 테스트")
class AdminDailyMessageApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    private fun createDailyMessage(
        title: String = "테스트 제목",
        content: String = "테스트 내용",
        date: LocalDate = LocalDate.now()
    ): DailyMessageJpaEntity {
        return dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(
                title = title,
                content = content,
                date = date
            )
        )
    }

    @Test
    @DisplayName("데일리 메시지 생성 - 정상 케이스")
    fun `create - 정상적으로 데일리 메시지를 생성한다`() {
        val request = DailyMessageCreateRequest(
            title = "오늘의 메시지",
            content = "오늘도 덕질 파이팅!",
            date = LocalDate.of(2025, 1, 22)
        )

        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/dailymessages")
            .then()
            .statusCode(200)
            .body("message", equalTo("데일리 메시지가 생성되었습니다"))
            .body("data", notNullValue())
            .body("data.title", equalTo("오늘의 메시지"))
            .body("data.content", equalTo("오늘도 덕질 파이팅!"))
    }

    @Test
    @DisplayName("데일리 메시지 생성 - 응답 본문은 필드 순서까지 그대로이고 createdAt은 저장된 생성 시각이다")
    fun `create - 응답 본문 바이트`() {
        val request = DailyMessageCreateRequest(
            title = "오늘의 메시지",
            content = "오늘도 덕질 파이팅!",
            date = LocalDate.of(2025, 1, 22)
        )

        val body = RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/dailymessages")
            .then()
            .statusCode(200)
            .extract().asString()

        // createdAt은 저장 전 메모리 값(나노초)이 그대로 나가고, DB는 마이크로초로 반올림해 저장한다
        val saved = dailyMessageJpaRepository.findAll().single()
        val createdAt = Regex(""""createdAt":"([^"]+)"""").find(body)!!.groupValues[1]
        assertThat(body.replace(createdAt, "<createdAt>")).isEqualTo(
            """{"message":"데일리 메시지가 생성되었습니다","data":{"id":${saved.id},"title":"오늘의 메시지",""" +
                """"content":"오늘도 덕질 파이팅!","date":"2025-01-22","createdAt":"<createdAt>"}}"""
        )
        assertThat(Duration.between(LocalDateTime.parse(createdAt), saved.createdAt).abs())
            .isLessThanOrEqualTo(Duration.ofNanos(500))
    }

    @Test
    @DisplayName("데일리 메시지 생성 - 관리자 세션 없이 요청 시 실패")
    fun `create - 관리자 세션 없이 요청하면 실패한다`() {
        val request = DailyMessageCreateRequest(
            title = "오늘의 메시지",
            content = "오늘도 덕질 파이팅!",
            date = LocalDate.of(2025, 1, 22)
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/dailymessages")
            .then()
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("데일리 메시지 삭제 - 정상 케이스")
    fun `delete - 정상적으로 데일리 메시지를 삭제한다`() {
        val dailyMessage = createDailyMessage(
            title = "삭제할 메시지",
            content = "삭제될 내용입니다",
            date = LocalDate.of(2025, 1, 21)
        )

        RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .delete("/admin/api/v1/dailymessages/${dailyMessage.id}")
            .then()
            .statusCode(200)
            .body("message", equalTo("데일리 메시지가 삭제되었습니다"))

        assertThat(dailyMessageJpaRepository.existsById(dailyMessage.id!!)).isFalse()
    }

    @Test
    @DisplayName("데일리 메시지 삭제 - 관리자 세션 없이 요청 시 실패")
    fun `delete - 관리자 세션 없이 요청하면 실패한다`() {
        val dailyMessage = createDailyMessage()

        RestAssured.given()
            .`when`()
            .delete("/admin/api/v1/dailymessages/${dailyMessage.id}")
            .then()
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("데일리 메시지 삭제 - 존재하지 않는 메시지")
    fun `delete - 존재하지 않는 메시지를 삭제하면 실패한다`() {
        val nonExistentId = 99999L

        RestAssured.given()
            .sessionId(adminSessionId)
            .`when`()
            .delete("/admin/api/v1/dailymessages/$nonExistentId")
            .then()
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND.code))
    }

    @Test
    @DisplayName("데일리 메시지 생성 - 같은 날짜로 두 번 생성할 수 없다")
    fun `create - 같은 날짜의 메시지가 이미 있으면 실패한다`() {
        val date = LocalDate.of(2026, 8, 20)
        createDailyMessage(date = date)
        val request = DailyMessageCreateRequest(title = "중복 날짜", content = "내용", date = date)

        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/dailymessages")
            .then()
            .statusCode(409)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_DATE_ALREADY_EXISTS.code))
    }

    @Test
    @DisplayName("데일리 메시지 생성 - 제목이 255자를 넘으면 실패한다")
    fun `create - 제목이 컬럼 길이를 넘으면 400을 반환한다`() {
        val request = DailyMessageCreateRequest(
            title = "가".repeat(256),
            content = "내용",
            date = LocalDate.of(2026, 8, 21)
        )

        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/dailymessages")
            .then()
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }
}
