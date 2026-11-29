package com.example.mykku.config

import org.apache.catalina.valves.RemoteIpValve
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory

@DisplayName("접속 주소 밸브 설정 - X-Forwarded-For만 읽고 scheme·host·port는 건드리지 않는다 (OPS-15)")
class ClientIpValveConfigTest {

    @Test
    fun `Tomcat 엔진 밸브로 RemoteIpValve 하나만 더하고 컨텍스트 밸브는 더하지 않는다`() {
        val factory = customizedFactory()

        assertThat(factory.engineValves).singleElement().isInstanceOf(RemoteIpValve::class.java)
        assertThat(factory.contextValves).isEmpty()
    }

    @Test
    fun `X-Forwarded-For만 읽고 Proto·Host·Port 헤더는 읽지 않는다`() {
        val valve = customizedValve()

        assertThat(valve.remoteIpHeader).isEqualTo("X-Forwarded-For")
        assertThat(valve.protocolHeader).isNull()
        assertThat(valve.hostHeader).isNull()
        assertThat(valve.portHeader).isNull()
    }

    @Test
    fun `내부 프록시 대역·신뢰 프록시·프록시 헤더·요청 속성·로컬 이름과 포트 처리는 Tomcat 기본값 그대로다`() {
        val valve = customizedValve()
        val defaults = RemoteIpValve()

        assertThat(valve.internalProxies).isEqualTo(defaults.internalProxies).isNotBlank()
        assertThat(valve.trustedProxies).isNull()
        assertThat(valve.proxiesHeader).isEqualTo(defaults.proxiesHeader)
        assertThat(valve.requestAttributesEnabled).isEqualTo(defaults.requestAttributesEnabled)
        assertThat(listOf(valve.isChangeLocalName, valve.isChangeLocalPort)).containsOnly(false)
    }

    @Test
    fun `Tomcat 기본 protocolHeader는 X-Forwarded-Proto라 명시적으로 꺼야 scheme·secure가 그대로다`() {
        assertThat(RemoteIpValve().protocolHeader).isEqualTo("X-Forwarded-Proto")
    }

    private fun customizedFactory(): TomcatServletWebServerFactory {
        val factory = TomcatServletWebServerFactory()
        ClientIpValveConfig().clientIpValveCustomizer().customize(factory)
        return factory
    }

    private fun customizedValve(): RemoteIpValve = customizedFactory().engineValves.single() as RemoteIpValve
}
