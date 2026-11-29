package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.nio.charset.StandardCharsets

@DisplayName("어드민 템플릿 외부 CDN 리소스 SRI")
class AdminTemplateSriTest : BaseControllerTest() {

    @Value("\${spring.thymeleaf.prefix}")
    private lateinit var templatePrefix: String

    @Test
    @DisplayName("모든 어드민 템플릿의 외부 link·script는 아는 CDN 주소이고 그 파일의 sha384 integrity와 crossorigin=anonymous를 단다")
    fun `모든 템플릿의 외부 리소스에 SRI`() {
        val tags = adminTemplates().flatMap { (name, html) -> externalTags(html).map { name to it } }

        assertThat(tags.map { it.first }.distinct()).hasSizeGreaterThanOrEqualTo(MIN_TEMPLATES_WITH_CDN)
        tags.forEach { (name, tag) ->
            val url = EXTERNAL_URL.find(tag)!!.groupValues[1]
            assertThat(EXPECTED_INTEGRITY).`as`("$name: 해시를 고정한 CDN 주소인지 ($url)").containsKey(url)
            assertThat(tag).`as`(name)
                .contains("integrity=\"${EXPECTED_INTEGRITY[url]}\"")
                .contains("crossorigin=\"anonymous\"")
        }
    }

    @Test
    @DisplayName("렌더링한 로그인 화면에도 integrity와 crossorigin이 그대로 실린다")
    fun `렌더링 결과에 SRI`() {
        val html = RestAssured.given().`when`().get("/admin/login").then().statusCode(200).extract().asString()

        assertThat(html)
            .contains("href=\"$BOOTSTRAP_CSS\" rel=\"stylesheet\" integrity=\"${EXPECTED_INTEGRITY[BOOTSTRAP_CSS]}\"")
            .contains("src=\"$BOOTSTRAP_JS\" integrity=\"${EXPECTED_INTEGRITY[BOOTSTRAP_JS]}\"")
            .contains("crossorigin=\"anonymous\"")
    }

    private fun adminTemplates(): List<Pair<String, String>> {
        return PathMatchingResourcePatternResolver().getResources("${templatePrefix}admin/**/*.html")
            .map { it.url.path.substringAfter("templates/") to it.getContentAsString(StandardCharsets.UTF_8) }
    }

    private fun externalTags(html: String): List<String> {
        return TAG.findAll(html).map { it.value }.filter { EXTERNAL_URL.containsMatchIn(it) }.toList()
    }

    companion object {
        private const val MIN_TEMPLATES_WITH_CDN = 24
        private const val BOOTSTRAP_CSS = "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css"
        private const val BOOTSTRAP_JS = "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/js/bootstrap.bundle.min.js"
        private const val BOOTSTRAP_ICONS =
            "https://cdn.jsdelivr.net/npm/bootstrap-icons@1.10.0/font/bootstrap-icons.css"
        private val EXPECTED_INTEGRITY = mapOf(
            BOOTSTRAP_CSS to "sha384-9ndCyUaIbzAi2FUVXJi0CjmCapSmO7SnpJef0486qhLnuZ2cdeRhO02iuK6FUUVM",
            BOOTSTRAP_JS to "sha384-geWF76RCwLtnZ8qwWowPQNguL3RmwHVBC9FhGdlKrxdiJJigb/j/68SIy3Te4Bkz",
            BOOTSTRAP_ICONS to "sha384-l4UPAMHGzl7zwogLW4nOwaU2XTk6oiM1jhCRQstZEndoIiA2I5bg6fST3wzBSRBD"
        )
        private val TAG = Regex("<(?:link|script)\\b[^>]*>")
        private val EXTERNAL_URL = Regex("(?:href|src)=\"(https?://[^\"]+)\"")
    }
}
