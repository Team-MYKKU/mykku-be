package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("배포 헬스 체크 경로 liveness 통합 테스트")
class ActuatorLivenessControllerTest : BaseControllerTest() {

    @Test
    fun `GET liveness는 200과 status UP을 준다`() {
        val response = RestAssured.given()
            .`when`()
            .get(LIVENESS_PATH)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getString("status")).isEqualTo("UP")
    }

    @Test
    fun `HEAD liveness는 200을 준다`() {
        val response = RestAssured.given()
            .`when`()
            .head(LIVENESS_PATH)

        assertThat(response.statusCode).isEqualTo(200)
    }

    private companion object {
        const val LIVENESS_PATH = "/actuator/health/liveness"
    }
}
