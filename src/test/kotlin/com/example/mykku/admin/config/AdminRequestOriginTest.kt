package com.example.mykku.admin.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockHttpServletRequest

@DisplayName("어드민 요청 출처 판정 - 쓰기 요청만, Sec-Fetch-Site 먼저, 없으면 Origin·Referer 호스트를 Host·허용 출처와 비교, 둘 다 없으면 허용 (SEC-25(1))")
class AdminRequestOriginTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["GET", "HEAD", "OPTIONS", "get"])
    fun `읽기 메서드는 교차 사이트 헤더가 있어도 교차 쓰기가 아니다`(method: String) {
        val request = request(method, "Sec-Fetch-Site" to "cross-site", "Origin" to EVIL)

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "")).isFalse()
    }

    @ParameterizedTest(name = "Sec-Fetch-Site [{0}] -> 교차 {1}")
    @CsvSource(
        "same-origin, false", "none, false", "Same-Origin, false",
        "same-site, true", "cross-site, true", "bogus, true"
    )
    fun `Sec-Fetch-Site가 있으면 그 값만 본다`(site: String, crossOrigin: Boolean) {
        val request = request("POST", "Sec-Fetch-Site" to site, "Origin" to SELF)

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "")).isEqualTo(crossOrigin)
    }

    @ParameterizedTest(name = "Origin [{0}] -> 교차 {1}")
    @CsvSource(
        "https://$HOST, false", "http://$HOST, false", "https://API.DEV.MYKKU.KR, false",
        "https://$HOST:8443, false", "https://evil.example, true", "https://admin.mykku.kr, true",
        "null, true", "'', true"
    )
    fun `Sec-Fetch-Site가 없으면 Origin 호스트를 Host 헤더와 비교하고 scheme·포트는 보지 않는다`(
        origin: String,
        crossOrigin: Boolean
    ) {
        val request = request("POST", "Origin" to origin)

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "")).isEqualTo(crossOrigin)
    }

    @Test
    fun `Origin이 없으면 Referer 호스트로 비교한다`() {
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request("DELETE", "Referer" to "$SELF/admin/x"), "")).isFalse()
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request("DELETE", "Referer" to "$EVIL/x"), "")).isTrue()
    }

    @Test
    fun `Origin이 Host와 달라도 허용 출처 설정과 같으면 교차가 아니다`() {
        val request = request("PUT", "Origin" to "https://admin.mykku.kr")

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://admin.mykku.kr")).isFalse()
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://other.mykku.kr")).isTrue()
    }

    @Test
    fun `Sec-Fetch-Site·Origin·Referer가 모두 없으면 교차가 아니다`() {
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request("PATCH"), "")).isFalse()
    }

    private fun request(method: String, vararg headers: Pair<String, String>): MockHttpServletRequest =
        MockHttpServletRequest(method, "/admin/api/v1/roles").apply {
            serverName = HOST
            addHeader("Host", HOST)
            headers.forEach { (name, value) -> addHeader(name, value) }
        }

    private companion object {
        const val HOST = "api.dev.mykku.kr"
        const val SELF = "https://$HOST"
        const val EVIL = "https://evil.example"
    }
}
