package com.example.mykku.preference.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("PreferenceController 통합 테스트")
class PreferenceControllerTest : BaseControllerTest() {

    @Test
    @DisplayName("장르 취향 저장 - 정상 케이스")
    fun `updateGenrePreferences - 정상적으로 장르 취향을 저장한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateGenrePreferenceRequest(
            genreTypes = listOf(GenreType.KPOP, GenreType.BAND_ROCK)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/preferences/genre")
            .then()
            .statusCode(200)
            .body("message", equalTo("장르 취향이 성공적으로 저장되었습니다."))
    }

    @Test
    @DisplayName("장르 취향 조회 - 정상 케이스")
    fun `getGenrePreferences - 장르 취향을 조회한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateGenrePreferenceRequest(genreTypes = listOf(GenreType.KPOP, GenreType.GAME_ESPORTS))
        savePreferences(authHeader, "/api/v1/preferences/genre", request)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/preferences/genre")
            .then()
            .statusCode(200)
            .body("message", equalTo("장르 취향을 성공적으로 조회했습니다."))
            .body("data.genreTypes", hasSize<Any>(2))
            .body("data.genreTypes", hasItems("KPOP", "GAME_ESPORTS"))
    }

    @Test
    @DisplayName("굿즈 취향 저장 - 정상 케이스")
    fun `updateGoodsPreferences - 정상적으로 굿즈 취향을 저장한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateGoodsPreferenceRequest(
            goodsTypes = listOf(GoodsType.ITABAG, GoodsType.DESK_TERIOR)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/preferences/goods")
            .then()
            .statusCode(200)
            .body("message", equalTo("굿즈 취향이 성공적으로 저장되었습니다."))
    }

    @Test
    @DisplayName("굿즈 취향 조회 - 정상 케이스")
    fun `getGoodsPreferences - 굿즈 취향을 조회한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateGoodsPreferenceRequest(listOf(GoodsType.PHOTOCARD_HOLDER, GoodsType.NAME_BOARD))
        savePreferences(authHeader, "/api/v1/preferences/goods", request)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/preferences/goods")
            .then()
            .statusCode(200)
            .body("message", equalTo("굿즈 취향을 성공적으로 조회했습니다."))
            .body("data.goodsTypes", hasSize<Any>(2))
            .body("data.goodsTypes", hasItems("PHOTOCARD_HOLDER", "NAME_BOARD"))
    }

    @Test
    @DisplayName("분위기 취향 저장 - 정상 케이스")
    fun `updateMoodPreferences - 정상적으로 분위기 취향을 저장한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateMoodPreferenceRequest(
            moodTypes = listOf(MoodType.COZY, MoodType.KITSCH)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/preferences/mood")
            .then()
            .statusCode(200)
            .body("message", equalTo("분위기 취향이 성공적으로 저장되었습니다."))
    }

    @Test
    @DisplayName("분위기 취향 조회 - 정상 케이스")
    fun `getMoodPreferences - 분위기 취향을 조회한다`() {
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)
        val request = UpdateMoodPreferenceRequest(moodTypes = listOf(MoodType.FRESH, MoodType.Y2K))
        savePreferences(authHeader, "/api/v1/preferences/mood", request)

        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/preferences/mood")
            .then()
            .statusCode(200)
            .body("message", equalTo("분위기 취향을 성공적으로 조회했습니다."))
            .body("data.moodTypes", hasSize<Any>(2))
            .body("data.moodTypes", hasItems("FRESH", "Y2K"))
    }

    @Test
    @DisplayName("취향 저장 - 인증되지 않은 사용자")
    fun `updatePreferences - 인증되지 않은 사용자는 취향을 저장할 수 없다`() {
        val request = UpdateGenrePreferenceRequest(
            genreTypes = listOf(GenreType.KPOP)
        )

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/preferences/genre")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    private fun savePreferences(authHeader: String, path: String, request: Any) {
        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .post(path)
            .then()
            .statusCode(200)
    }
}
