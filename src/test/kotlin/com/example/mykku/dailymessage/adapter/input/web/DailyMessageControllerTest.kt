package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import java.time.LocalDate
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("DailyMessageController 통합 테스트")
class DailyMessageControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @ParameterizedTest(name = "{displayName} [sort={0}]")
    @ValueSource(strings = ["ASC", "DESC", "asc", "abc"])
    @DisplayName("하루 덕담 리스트 조회 - 구버전 파라미터 limit=10·sort는 무시해 둘을 뺀 요청과 같은 200 본문(size 20·number 0·date 내림차순)이다")
    fun `getDailyMessages - 구버전 파라미터 limit과 sort는 무시하고 200을 반환한다`(sort: String) {
        saveDailyMessage("이틀 전 덕담", TWO_DAYS_BEFORE)
        saveDailyMessage("기준일 덕담", BASE_DATE)
        saveDailyMessage("닷새 전 덕담", FIVE_DAYS_BEFORE)
        val withoutLegacy = getDailyMessages(mapOf("date" to "$BASE_DATE")).statusCode(200).extract().asString()

        getDailyMessages(mapOf("date" to "$BASE_DATE", "limit" to "10", "sort" to sort))
            .statusCode(200)
            .body("message", equalTo("하루 덕담 리스트 불러오기에 성공했습니다."))
            .body("data.size", equalTo(20))
            .body("data.number", equalTo(0))
            .body("data.content.date", contains("$BASE_DATE", "$TWO_DAYS_BEFORE", "$FIVE_DAYS_BEFORE"))
            .body(equalTo(withoutLegacy))
    }

    @Test
    @DisplayName("하루 덕담 상세 조회 - 정상 케이스")
    fun `getDailyMessage - 정상적으로 하루 덕담을 조회한다`() {
        // given
        val date = LocalDate.now()
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(
                title = "오늘의 덕담",
                content = "오늘도 좋은 하루 되세요!",
                date = date
            )
        )

        // when & then
        RestAssured.given()
            .`when`()
            .get("/api/v1/daily-messages/{id}", dailyMessage.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("하루 덕담 데이터 불러오기에 성공했습니다."))
            .body("data", notNullValue())
            .body("data.date", equalTo(date.toString()))
    }

    @Test
    @DisplayName("하루 덕담 상세 조회 - 존재하지 않는 ID")
    fun `getDailyMessage - 존재하지 않는 ID로 조회시 실패한다`() {
        // when & then
        RestAssured.given()
            .`when`()
            .get("/api/v1/daily-messages/{id}", 999L)
            .then()
            .statusCode(404)
            .body("code", equalTo(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND.code))
    }

    private fun saveDailyMessage(title: String, date: LocalDate): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = title, content = "$title 내용", date = date))

    private fun getDailyMessages(params: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .queryParams(params)
            .`when`()
            .get("/api/v1/daily-messages")
            .then()

    companion object {
        private val BASE_DATE = LocalDate.of(2025, 3, 10)
        private val TWO_DAYS_BEFORE = BASE_DATE.minusDays(2)
        private val FIVE_DAYS_BEFORE = BASE_DATE.minusDays(5)
    }
}
