package com.example.mykku.admin.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("어드민 로그인 지연의 IP 키 - 공인 IPv4는 그대로, 공인 IPv6는 /64, 내부·사설·루프백이거나 주소가 아니면 키 없음(지연 없이 통과)")
class ClientIpKeyTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "203.0.113.7, 203.0.113.7",
        "' 198.51.100.1 ', 198.51.100.1",
        "2001:db8:1:2:3:4:5:6, 20010db800010002::/64",
        "2001:db8:1:2::ffff, 20010db800010002::/64"
    )
    fun `공인 주소는 키로 바뀐다`(remoteAddr: String, expected: String) {
        assertThat(ClientIpKey.of(remoteAddr)).isEqualTo(expected)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(
        strings = [
            "127.0.0.1", "0:0:0:0:0:0:0:1", "::1", "10.0.0.5", "172.18.0.2", "192.168.1.10", "169.254.1.1",
            "100.64.0.1", "100.127.255.255", "fc00::1", "fd12:3456::1", "fe80::1", "0.0.0.0"
        ]
    )
    fun `내부 프록시 대역·루프백 주소는 키가 없다`(remoteAddr: String) {
        assertThat(ClientIpKey.of(remoteAddr)).isNull()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", " ", "unknown", "example.com", "203.0.113.7, 10.0.0.1", "999.1.1.1"])
    fun `주소가 아니면 키가 없고 DNS 조회도 하지 않는다`(remoteAddr: String) {
        assertThat(ClientIpKey.of(remoteAddr)).isNull()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["100.63.255.255", "100.128.0.1", "172.32.0.1"])
    fun `내부 대역 바로 밖의 주소는 키가 있다`(remoteAddr: String) {
        assertThat(ClientIpKey.of(remoteAddr)).isEqualTo(remoteAddr)
    }
}
