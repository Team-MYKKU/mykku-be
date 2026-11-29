package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("하루 덕담 목록의 기준일 필터·date 내림차순·page·size 통합 테스트")
class DailyMessageListPagingControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @BeforeEach
    fun saveDailyMessages() {
        saveDailyMessage("기준일 다음 날 덕담", BASE_DATE.plusDays(1))
        saveDailyMessage("사흘 전 덕담", THREE_DAYS_BEFORE)
        saveDailyMessage("기준일 덕담", BASE_DATE)
        saveDailyMessage("이레 전 덕담", SEVEN_DAYS_BEFORE)
    }

    @Test
    @DisplayName("하루 덕담 리스트 조회 - page=0·size=20이면 기준일 다음 날 덕담은 빠지고 기준일 당일을 포함한 3건이 date 내림차순이다")
    fun `getDailyMessages - 기준일 이하 덕담만 date 내림차순으로 준다`() {
        getDailyMessages(page = 0, size = 20)
            .statusCode(200)
            .body("data.content.date", contains("$BASE_DATE", "$THREE_DAYS_BEFORE", "$SEVEN_DAYS_BEFORE"))
            .body("data.content.title", contains("기준일 덕담", "사흘 전 덕담", "이레 전 덕담"))
            .body("data.number", equalTo(0))
            .body("data.size", equalTo(20))
            .body("data.last", equalTo(true))
    }

    @Test
    @DisplayName("하루 덕담 리스트 조회 - size=2의 page=0은 최근 2건이고 totalElements 3·totalPages 2·last=false다")
    fun `getDailyMessages - size 2 첫 페이지는 last가 false다`() {
        getDailyMessages(page = 0, size = 2)
            .statusCode(200)
            .body("data.content.date", contains("$BASE_DATE", "$THREE_DAYS_BEFORE"))
            .body("data.totalElements", equalTo(3))
            .body("data.totalPages", equalTo(2))
            .body("data.number", equalTo(0))
            .body("data.last", equalTo(false))
    }

    @Test
    @DisplayName("하루 덕담 리스트 조회 - size=2의 page=1은 남은 가장 이른 1건이고 totalElements 3·last=true다")
    fun `getDailyMessages - size 2 둘째 페이지는 last가 true다`() {
        getDailyMessages(page = 1, size = 2)
            .statusCode(200)
            .body("data.content.date", contains("$SEVEN_DAYS_BEFORE"))
            .body("data.totalElements", equalTo(3))
            .body("data.totalPages", equalTo(2))
            .body("data.number", equalTo(1))
            .body("data.last", equalTo(true))
    }

    private fun saveDailyMessage(title: String, date: LocalDate): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = title, content = "$title 내용", date = date))

    private fun getDailyMessages(page: Int, size: Int): ValidatableResponse =
        RestAssured.given()
            .queryParam("date", "$BASE_DATE")
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/daily-messages")
            .then()

    companion object {
        private val BASE_DATE = LocalDate.of(2025, 3, 10)
        private val THREE_DAYS_BEFORE = BASE_DATE.minusDays(3)
        private val SEVEN_DAYS_BEFORE = BASE_DATE.minusDays(7)
    }
}
