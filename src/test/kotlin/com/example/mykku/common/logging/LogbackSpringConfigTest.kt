package com.example.mykku.common.logging

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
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

    private fun loggerLevels(profile: String): Map<String, String> {
        val block = elements(document.documentElement, "springProfile").single { it.getAttribute("name") == profile }
        return elements(block, "logger").associate { it.getAttribute("name") to it.getAttribute("level") }
    }

    private fun elements(parent: Element, tag: String): List<Element> {
        val nodes = parent.getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private companion object {
        const val SPRING = "org.springframework"
        const val MYKKU = "com.example.mykku"
        val document: Document = LogbackSpringConfigTest::class.java.classLoader
            .getResourceAsStream("logback-spring.xml")
            .use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
    }
}
