package com.example.mykku.common.logging

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.PatternLayout
import ch.qos.logback.classic.spi.LoggingEvent
import com.example.mykku.common.logging.RequestLogContext.REQUEST_ID_KEY
import com.example.mykku.common.logging.RequestLogContext.TRACE_ID_KEY
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.w3c.dom.Document
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

@DisplayName("logback-spring.xml 운영 프로필 설정")
class LogbackSpringConfigTest {

    @Test
    fun `dev 프로필은 Hibernate SQL·바인드 값 로거 없이 spring·mykku 로거만 INFO로 둔다`() {
        assertThat(loggerLevels("dev")).isEqualTo(mapOf(SPRING to "INFO", MYKKU to "INFO"))
    }

    @Test
    fun `prod 프로필도 Hibernate SQL·바인드 값 로거 없이 spring은 WARN, mykku는 INFO다`() {
        assertThat(loggerLevels("prod")).isEqualTo(mapOf(SPRING to "WARN", MYKKU to "INFO"))
    }

    @ParameterizedTest(name = "요청 ID·trace-id - {0}")
    @ValueSource(strings = ["CONSOLE_LOG_PATTERN_SIMPLE", "FILE_LOG_PATTERN"])
    fun `dev·prod 패턴은 메시지 바로 앞에 요청 ID와 trace-id를 찍는다`(propertyName: String) {
        val line = render(property(propertyName), mapOf(REQUEST_ID_KEY to "abc-123", TRACE_ID_KEY to TRACE_ID))

        assertThat(line).matches(LINE_PREFIX + "\\[abc-123\\|$TRACE_ID] probe message\\R")
    }

    @ParameterizedTest(name = "요청 밖 로그 - {0}")
    @ValueSource(strings = ["CONSOLE_LOG_PATTERN_SIMPLE", "FILE_LOG_PATTERN"])
    fun `dev·prod 패턴은 요청 밖 로그에 요청 ID unknown과 trace-id 하이픈을 찍는다`(propertyName: String) {
        val line = render(property(propertyName), emptyMap())

        assertThat(line).matches(LINE_PREFIX + "\\[unknown\\|-] probe message\\R")
    }

    @Test
    fun `local 콘솔 패턴도 메시지 바로 앞에 요청 ID와 trace-id를 찍는다`() {
        val pattern = elements(profile("local"), "pattern").single().textContent

        assertThat(pattern).endsWith("%clr(-){faint} $MDC_SEGMENT %msg%n")
    }

    private fun render(pattern: String, mdc: Map<String, String>): String {
        val context = LoggerContext()
        val layout = PatternLayout().apply {
            this.context = context
            this.pattern = pattern
            start()
        }
        val event = LoggingEvent(FQCN, context.getLogger(PROBE_LOGGER), Level.INFO, "probe message", null, null)
        event.setMDCPropertyMap(mdc)
        return layout.doLayout(event)
    }

    private fun property(name: String): String {
        return elements(document.documentElement, "property").single { it.getAttribute("name") == name }
            .getAttribute("value")
    }

    private fun loggerLevels(profile: String): Map<String, String> {
        return elements(profile(profile), "logger").associate { it.getAttribute("name") to it.getAttribute("level") }
    }

    private fun profile(name: String): Element {
        return elements(document.documentElement, "springProfile").single { it.getAttribute("name") == name }
    }

    private fun elements(parent: Element, tag: String): List<Element> {
        val nodes = parent.getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private companion object {
        const val SPRING = "org.springframework"
        const val MYKKU = "com.example.mykku"
        const val PROBE_LOGGER = "com.example.mykku.Probe"
        const val TRACE_ID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"
        const val MDC_SEGMENT = "[%X{$REQUEST_ID_KEY:-unknown}|%X{$TRACE_ID_KEY:--}]"
        const val TIMESTAMP = "\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}]"
        const val LINE_PREFIX = "$TIMESTAMP \\[[^\\]]+] INFO  $PROBE_LOGGER - "
        val FQCN: String = LogbackSpringConfigTest::class.java.name
        val document: Document = LogbackSpringConfigTest::class.java.classLoader
            .getResourceAsStream("logback-spring.xml")
            .use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
    }
}
