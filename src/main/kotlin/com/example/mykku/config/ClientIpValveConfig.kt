package com.example.mykku.config

import org.apache.catalina.valves.RemoteIpValve
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ClientIpValveConfig {

    @Bean
    fun clientIpValveCustomizer(): WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
        return WebServerFactoryCustomizer { factory -> factory.addEngineValves(clientIpValve()) }
    }

    private fun clientIpValve(): RemoteIpValve {
        val valve = RemoteIpValve()
        valve.remoteIpHeader = FORWARDED_FOR_HEADER
        valve.protocolHeader = null
        valve.hostHeader = null
        valve.portHeader = null
        return valve
    }

    private companion object {
        const val FORWARDED_FOR_HEADER = "X-Forwarded-For"
    }
}
