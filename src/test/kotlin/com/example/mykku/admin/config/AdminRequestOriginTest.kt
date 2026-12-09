package com.example.mykku.admin.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockHttpServletRequest

@DisplayName(
    "어드민 요청 출처 판정 - 쓰기 요청만, 허용 출처와 정확히 같으면 통과, 그다음 Sec-Fetch-Site, " +
        "없으면 Origin·Referer의 호스트·포트를 Host와 비교, 모두 없으면 허용 (SEC-25(1))"
)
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
        "https://$HOST:443, false", "http://$HOST:80, false", "https://$HOST:8443, true", "http://$HOST:8080, true",
        "https://evil.example, true", "https://admin.mykku.kr, true", "null, true", "'', true"
    )
    fun `Sec-Fetch-Site가 없으면 Origin 호스트와 포트를 Host 헤더와 비교하고 scheme은 보지 않는다`(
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
    fun `Host 헤더에 포트가 있으면 같은 포트의 Origin만 같은 출처다`() {
        fun crossOrigin(origin: String) = AdminRequestOrigin.isCrossOriginWrite(
            request("POST", "Origin" to origin).apply { removeHeader("Host"); addHeader("Host", "localhost:8080") },
            ""
        )

        assertThat(crossOrigin("http://localhost:8080")).isFalse()
        assertThat(crossOrigin("http://localhost:8081")).isTrue()
        assertThat(crossOrigin("http://localhost")).isTrue()
    }

    @Test
    fun `Origin이 Host와 달라도 허용 출처 설정과 같으면 교차가 아니다`() {
        val request = request("PUT", "Origin" to "https://admin.mykku.kr")

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://admin.mykku.kr")).isFalse()
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://admin.mykku.kr/")).isFalse()
        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://other.mykku.kr")).isTrue()
    }

    @ParameterizedTest(name = "Sec-Fetch-Site [{0}]")
    @ValueSource(strings = ["same-site", "cross-site"])
    fun `허용 출처에서 온 쓰기는 브라우저가 보내는 Sec-Fetch-Site가 교차여도 통과한다`(site: String) {
        val fromAllowed = request("POST", "Sec-Fetch-Site" to site, "Origin" to "https://admin.mykku.kr")
        val fromOther = request("POST", "Sec-Fetch-Site" to site, "Origin" to "https://other.mykku.kr")

        assertThat(AdminRequestOrigin.isCrossOriginWrite(fromAllowed, "https://admin.mykku.kr")).isFalse()
        assertThat(AdminRequestOrigin.isCrossOriginWrite(fromOther, "https://admin.mykku.kr")).isTrue()
    }

    @ParameterizedTest(name = "Origin [{0}]")
    @ValueSource(strings = ["http://admin.mykku.kr", "https://admin.mykku.kr:8443", "https://evil.admin.mykku.kr"])
    fun `허용 출처는 scheme·호스트·포트가 모두 같아야 한다`(origin: String) {
        val request = request("POST", "Sec-Fetch-Site" to "cross-site", "Origin" to origin)

        assertThat(AdminRequestOrigin.isCrossOriginWrite(request, "https://admin.mykku.kr")).isTrue()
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
