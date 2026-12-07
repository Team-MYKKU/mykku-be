package com.example.mykku.admin.adapter.input.web

import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.regex.Pattern

@DisplayName("어드민 템플릿 외부 CDN 리소스 SRI")
class AdminTemplateSriTest : BaseAdminScreenTest() {

    @Test
    @DisplayName("모든 어드민 템플릿의 외부 script·stylesheet link는 해시를 고정한 CDN 주소이고 sha384 integrity와 crossorigin을 단다")
    fun `모든 템플릿의 외부 리소스에 SRI`() {
        val tags = templateSources().flatMap { (name, html) -> externalTags(html).map { name to it } }

        assertThat(tags.map { it.first }.distinct()).containsExactlyInAnyOrder(HEAD_FRAGMENT, SCRIPTS_FRAGMENT)
        assertThat(tags.map { externalUrl(it.second) }).containsExactlyInAnyOrderElementsOf(EXPECTED_INTEGRITY.keys)
        tags.forEach { (name, tag) -> assertSri(name, tag) }
    }

    @Test
    @DisplayName(
        "렌더링한 어드민 화면 25개는 head·scripts 프래그먼트의 CDN 태그(로그인은 Bootstrap CSS·JS 2개, 나머지는 " +
            "아이콘 CSS까지 3개)를 integrity·crossorigin과 함께 싣는다"
    )
    fun `렌더링한 어드민 화면 25개에 SRI`() {
        val sessionId = getAdminSessionId()
        val screens = seedScreenPaths().mapValues { (_, path) -> renderScreen(sessionId, path) }

        assertThat(screens.keys).hasSize(SCREEN_COUNT).containsExactlyInAnyOrderElementsOf(screenSources().keys)
        screens.forEach { (name, html) ->
            val tags = externalTags(html)
            assertThat(tags.map { externalUrl(it) }).`as`(name).containsExactlyInAnyOrderElementsOf(expectedUrls(name))
            tags.forEach { assertSri(name, it) }
        }
    }

    @Test
    @DisplayName("외부 태그를 찾을 때 대소문자·작은따옴표·th:src의 @{} 주소·//로 시작하는 주소도 잡고, preconnect 같은 link는 빼고 본다")
    fun `외부 태그 찾기 규칙`() {
        val html = """
            <SCRIPT SRC='https://a.example/x.js'></SCRIPT>
            <script th:src="@{https://b.example/y.js}"></script>
            <link rel="stylesheet" href="//c.example/z.css">
            <link rel="preconnect" href="https://d.example">
            <script src="/admin/local.js"></script>
        """

        assertThat(externalTags(html).map { EXTERNAL_URL.find(it)!!.groupValues[1] })
            .containsExactly("https://a.example/x.js", "https://b.example/y.js", "//c.example/z.css")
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

    private fun assertSri(name: String, tag: String) {
        val url = externalUrl(tag)
        assertThat(EXPECTED_INTEGRITY).`as`("$name: 해시를 고정한 CDN 주소인지 ($url)").containsKey(url)
        assertThat(tag).`as`(name).containsPattern(attribute("integrity", EXPECTED_INTEGRITY.getValue(url)))
        assertThat(tag).`as`(name).containsPattern(attribute("crossorigin", "anonymous"))
    }

    private fun expectedUrls(screen: String): Set<String> {
        if (screen == LOGIN_SCREEN) return setOf(BOOTSTRAP_CSS, BOOTSTRAP_JS)
        return EXPECTED_INTEGRITY.keys
    }

    private fun externalTags(html: String): List<String> {
        return TAG.findAll(html).map { it.value }
            .filter { EXTERNAL_URL.containsMatchIn(it) && needsIntegrity(it) }
            .toList()
    }

    private fun externalUrl(tag: String): String = EXTERNAL_URL.find(tag)!!.groupValues[1]

    private fun needsIntegrity(tag: String): Boolean {
        if (!tag.startsWith("<link", ignoreCase = true)) return true
        return REL.find(tag)?.groupValues?.get(1)?.lowercase() in SRI_LINK_RELS
    }

    private fun attribute(name: String, value: String): Pattern =
        Pattern.compile("$name\\s*=\\s*[\"']${Pattern.quote(value)}[\"']", Pattern.CASE_INSENSITIVE)

    companion object {
        private const val HEAD_FRAGMENT = "admin/layout/head"
        private const val SCRIPTS_FRAGMENT = "admin/layout/scripts"
        private const val LOGIN_SCREEN = "admin/login"
        private const val BOOTSTRAP_CSS = "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css"
        private const val BOOTSTRAP_JS = "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/js/bootstrap.bundle.min.js"
        private const val BOOTSTRAP_ICONS =
            "https://cdn.jsdelivr.net/npm/bootstrap-icons@1.10.0/font/bootstrap-icons.css"
        private val EXPECTED_INTEGRITY = mapOf(
            BOOTSTRAP_CSS to "sha384-9ndCyUaIbzAi2FUVXJi0CjmCapSmO7SnpJef0486qhLnuZ2cdeRhO02iuK6FUUVM",
            BOOTSTRAP_JS to "sha384-geWF76RCwLtnZ8qwWowPQNguL3RmwHVBC9FhGdlKrxdiJJigb/j/68SIy3Te4Bkz",
            BOOTSTRAP_ICONS to "sha384-l4UPAMHGzl7zwogLW4nOwaU2XTk6oiM1jhCRQstZEndoIiA2I5bg6fST3wzBSRBD"
        )
        private val TAG = Regex("<(?:link|script)\\b[^>]*>", RegexOption.IGNORE_CASE)
        private val EXTERNAL_URL =
            Regex("(?:href|src)\\s*=\\s*[\"'](?:@\\{)?((?:https?:)?//[^\"'}]+)", RegexOption.IGNORE_CASE)
        private val REL = Regex("rel\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        private val SRI_LINK_RELS = setOf("stylesheet", "preload", "modulepreload")
    }
}
